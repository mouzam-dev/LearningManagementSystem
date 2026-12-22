// Runs the Worker as Cloudflare would, with a database, buckets and stand-ins for Apple's and Google's push services, all local.

import { build } from "esbuild";
import { exportJWK, generateKeyPair, exportPKCS8, SignJWT } from "jose";
import { convertV4MiniflareOptions, Miniflare } from "miniflare";
import { createHash, randomUUID } from "node:crypto";
import { readFileSync, readdirSync } from "node:fs";
import { createServer } from "node:http";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
let script;

async function bundle() {
  if (!script) {
    const result = await build({ entryPoints: [join(root, "src/index.ts")], bundle: true, format: "esm", target: "es2022", write: false, conditions: ["worker", "browser"] });
    script = result.outputFiles[0].text;
  }
  return script;
}

export const id = () => randomUUID().toUpperCase(); // as iOS writes them
export const sha = (text) => createHash("sha256").update(text).digest("hex");

/** One running service. `options.vars` overrides settings; `options.queue` puts jobs through a queue. */
export async function start(options = {}) {
  // Apple's push service, standing in: it records what it was sent, and answers as told.
  const pushes = [], answers = new Map();
  const apns = createServer((request, response) => {
    let body = "";
    request.on("data", (chunk) => (body += chunk));
    request.on("end", () => {
      const token = request.url.split("/").pop();
      pushes.push({ token, headers: request.headers, body: JSON.parse(body) });
      const answer = answers.get(token) ?? { status: 200, body: {} };
      response.writeHead(answer.status, { "content-type": "application/json" }).end(JSON.stringify(answer.body));
    });
  });
  await new Promise((resolve) => apns.listen(0, "127.0.0.1", resolve));
  apns.unref(); // a failed start must not keep the tests from ending

  // Firebase, standing in the same way: it gives an access token, then takes messages.
  const messages = [], grants = [];
  const fcm = createServer((request, response) => {
    let body = "";
    request.on("data", (chunk) => (body += chunk));
    request.on("end", () => {
      const reply = (status, value) => response.writeHead(status, { "content-type": "application/json" }).end(JSON.stringify(value));
      if (request.url === "/token") {
        grants.push(new URLSearchParams(body));
        return reply(200, { access_token: "firebase-access", expires_in: 3600 });
      }
      const { message } = JSON.parse(body);
      messages.push({ token: message.token, url: request.url, headers: request.headers, message });
      const answer = answers.get(message.token) ?? { status: 200, body: {} };
      reply(answer.status, answer.body);
    });
  });
  await new Promise((resolve) => fcm.listen(0, "127.0.0.1", resolve));
  fcm.unref();

  // The keys that sign pretend Apple and Google tokens, and the key the service signs its pushes with.
  const signer = await generateKeyPair("RS256", { extractable: true });
  const jwk = { ...(await exportJWK(signer.publicKey)), kid: "test", alg: "RS256", use: "sig" };
  const pushKey = await generateKeyPair("ES256", { extractable: true });

  const firebaseKey = await generateKeyPair("RS256", { extractable: true });
  const firebase = { type: "service_account", project_id: "daura-test", client_email: "push@daura-test.iam.gserviceaccount.com", private_key: await exportPKCS8(firebaseKey.privateKey) };

  const mf = new Miniflare(convertV4MiniflareOptions({
    modules: true,
    script: await bundle(),
    compatibilityDate: "2026-12-01",
    d1Databases: ["DB"],
    r2Buckets: ["RECORDINGS", "EXPORTS"],
    ...(options.queue ? { queueProducers: { JOBS: "jobs" }, queueConsumers: { jobs: { maxBatchTimeout: 0 } } } : {}),
    bindings: {
      ENVIRONMENT: "test", APPLE_BUNDLE_ID: "com.mujassir.daura", GOOGLE_CLIENT_IDS: "google-client", EMAIL_FROM: "",
      SIZE_ALERT_BYTES: "4000000000", EXPORT_KEEP_DAYS: "30",
      APNS_KEY: await exportPKCS8(pushKey.privateKey), APNS_KEY_ID: "KEYID12345", APNS_TEAM_ID: "TEAM123456", ADMIN_TOKEN: "admin-secret",
      TEST_JWKS: JSON.stringify({ keys: [jwk] }), TEST_APNS_ORIGIN: `http://127.0.0.1:${apns.address().port}`,
      FCM_SERVICE_ACCOUNT: JSON.stringify(firebase), TEST_FCM_ORIGIN: `http://127.0.0.1:${fcm.address().port}`,
      ...options.vars,
    },
  }));

  const db = await mf.getD1Database("DB");
  await migrate(db);

  const app = {
    mf, db, pushes, messages, grants, answers,
    async stop() {
      await mf.dispose();
      await new Promise((resolve) => apns.close(resolve));
      await new Promise((resolve) => fcm.close(resolve));
    },

    /** A request to the API. Returns the status and the JSON, or the raw response with `raw`. */
    async call(method, path, { key, body, raw, headers } = {}) {
      const response = await mf.dispatchFetch(`https://family.test${path}`, {
        method,
        headers: { ...(key ? { authorization: `Bearer ${key}` } : {}), ...(body !== undefined && !(body instanceof Uint8Array) ? { "content-type": "application/json" } : {}), ...headers },
        body: body === undefined ? undefined : body instanceof Uint8Array ? body : JSON.stringify(body),
      });
      if (raw) return response;
      const text = await response.text();
      return { status: response.status, body: text ? JSON.parse(text) : null };
    },

    /** A token as Apple or Google would sign it. */
    async idToken(claims, { issuer = "https://appleid.apple.com", audience = "com.mujassir.daura" } = {}) {
      return new SignJWT(claims).setProtectedHeader({ alg: "RS256", kid: "test" }).setIssuer(issuer).setAudience(audience).setIssuedAt().setExpirationTime("5m").sign(signer.privateKey);
    },

    /** Signs a parent in by email and returns their key. */
    async parent(email, { consent = true } = {}) {
      await app.call("POST", "/v1/auth/email/start", { body: { email } });
      const mail = await db.prepare("SELECT value FROM system_state WHERE name = ?").bind(`test-mail:${email}`).first();
      const code = /\b(\d{6})\b/.exec(mail.value)[1];
      const signedIn = await app.call("POST", "/v1/auth/email/verify", { body: { email, code, deviceName: "Parent's iPhone" } });
      if (signedIn.status !== 200) throw new Error(`sign-in failed: ${JSON.stringify(signedIn.body)}`);
      if (consent) await app.call("PATCH", "/v1/family", { key: signedIn.body.token, body: { consent: true, timeZone: "Asia/Karachi" } });
      return signedIn.body.token;
    },

    sync(key, changes = [], cursor = 0) {
      return app.call("POST", "/v1/sync", { key, body: { cursor, changes } });
    },

    /** Adds a child for a parent and returns the child's id. */
    async child(key, name) {
      const childId = id();
      const result = await app.sync(key, [{ type: "child", id: childId, changedAt: new Date().toISOString(), data: { name, age: 7, relation: "son", stages: ["qaida"] } }]);
      if (result.body.rejected.length) throw new Error(JSON.stringify(result.body.rejected));
      return childId;
    },

    /** Connects a device to a child and returns the device's key. */
    async device(key, childId, name = "Child's iPad") {
      const pairing = await app.call("POST", `/v1/children/${childId}/pairing`, { key });
      const paired = await app.call("POST", "/v1/pair", { body: { code: pairing.body.code, name, platform: "iPadOS" } });
      if (paired.status !== 200) throw new Error(`pairing failed: ${JSON.stringify(paired.body)}`);
      return paired.body.key;
    },

    /** Lets work that follows a response finish. */
    async settle() {
      for (let round = 0; round < 20; round++) await new Promise((resolve) => setTimeout(resolve, 25));
    },
  };
  return app;
}

async function migrate(db) {
  const folder = join(root, "migrations");
  for (const file of readdirSync(folder).sort()) {
    const sql = readFileSync(join(folder, file), "utf8").replace(/--.*$/gm, "");
    for (const statement of sql.split(";").map((part) => part.trim()).filter(Boolean)) await db.prepare(statement).run();
  }
}

// Records as the app sends them.

const now = () => new Date().toISOString();

export function lesson(childId, overrides = {}) {
  const lessonId = overrides.id ?? id();
  return {
    type: "lesson", id: lessonId, changedAt: overrides.changedAt ?? now(),
    data: { childId, kind: "qaida", due: "2026-12-22T12:00:00Z", quick: false, plan: { id: lessonId, from: "p1-alif", to: "p1-jeem", minimum: 0.7, repeats: 1, tries: 2 }, ...overrides.data },
  };
}

export function attempt(lessonId, overrides = {}) {
  return {
    type: "attempt", id: overrides.id ?? id(), changedAt: now(),
    data: {
      lessonId, part: "full", practisedAt: now(), day: "2026-12-22", seconds: 95, score: 0.8, passed: true, right: 4, total: 5, missed: ["p1-jeem"],
      result: { seconds: 95, items: [{ mark: "p1-alif", result: "right", tries: 1 }, { mark: "p1-jeem", result: "missed", tries: 2, recording: "001.wav" }] },
      ...overrides.data,
    },
  };
}
