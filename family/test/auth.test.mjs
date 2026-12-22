import assert from "node:assert/strict";
import { after, before, test } from "node:test";
import { sha, start } from "./harness.mjs";

let app;
before(async () => { app = await start(); });
after(() => app.stop());

const mailed = async (email) => /\b(\d{6})\b/.exec((await app.db.prepare("SELECT value FROM system_state WHERE name = ?").bind(`test-mail:${email}`).first()).value)[1];

test("a parent signs in with a code sent by email", async () => {
  assert.equal((await app.call("POST", "/v1/auth/email/start", { body: { email: "Amina@Example.com" } })).status, 204);
  const code = await mailed("amina@example.com");

  const wrong = await app.call("POST", "/v1/auth/email/verify", { body: { email: "amina@example.com", code: code === "000000" ? "111111" : "000000" } });
  assert.equal(wrong.status, 401);
  assert.equal(wrong.body.error.code, "wrong_code");

  const right = await app.call("POST", "/v1/auth/email/verify", { body: { email: "amina@example.com", code, name: "Amina" } });
  assert.equal(right.status, 200);
  assert.match(right.body.token, /^p_/);
  assert.equal(right.body.created, true);
  assert.equal(right.body.account.email, "amina@example.com");

  // A code works once.
  assert.equal((await app.call("POST", "/v1/auth/email/verify", { body: { email: "amina@example.com", code } })).status, 401);

  // Only a hash of the session's key is kept.
  const sessions = await app.db.prepare("SELECT token_hash FROM sessions").all();
  assert.ok(sessions.results.every((row) => !row.token_hash.includes(right.body.token)));

  const family = await app.call("GET", "/v1/family", { key: right.body.token });
  assert.equal(family.status, 200);
  assert.equal(family.body.role, "owner");
  assert.equal(family.body.family.consentAt, null);
  assert.deepEqual(family.body.children, []);
});

test("a code stops working after five wrong tries", async () => {
  await app.call("POST", "/v1/auth/email/start", { body: { email: "tries@example.com" } });
  const code = await mailed("tries@example.com"), wrong = code === "000000" ? "111111" : "000000";
  for (let round = 0; round < 5; round++) await app.call("POST", "/v1/auth/email/verify", { body: { email: "tries@example.com", code: wrong } });
  assert.equal((await app.call("POST", "/v1/auth/email/verify", { body: { email: "tries@example.com", code } })).status, 401);
});

test("asking for too many codes is refused", async () => {
  let last;
  for (let round = 0; round < 6; round++) last = await app.call("POST", "/v1/auth/email/start", { body: { email: "many@example.com" } });
  assert.equal(last.status, 429);
});

test("Sign in with Apple checks the token, who it is for and the nonce", async () => {
  const nonce = "a-random-nonce", claims = { sub: "apple-user-1", email: "omar@example.com", email_verified: "true", nonce: sha(nonce) };

  const good = await app.call("POST", "/v1/auth/apple", { body: { identityToken: await app.idToken(claims), nonce, name: "Omar" } });
  assert.equal(good.status, 200);
  assert.equal(good.body.account.name, "Omar");

  // Signing in again is the same account, not a second one.
  const again = await app.call("POST", "/v1/auth/apple", { body: { identityToken: await app.idToken(claims), nonce } });
  assert.equal(again.body.account.id, good.body.account.id);
  assert.equal(again.body.created, false);

  const otherApp = await app.call("POST", "/v1/auth/apple", { body: { identityToken: await app.idToken(claims, { audience: "com.someone.else" }), nonce } });
  assert.equal(otherApp.status, 401);
  const badNonce = await app.call("POST", "/v1/auth/apple", { body: { identityToken: await app.idToken(claims), nonce: "another" } });
  assert.equal(badNonce.status, 401);
  const forged = await app.call("POST", "/v1/auth/apple", { body: { identityToken: "eyJhbGciOiJub25lIn0.eyJzdWIiOiJ4In0.", nonce } });
  assert.equal(forged.status, 401);
});

test("the same checked email is the same parent with Google", async () => {
  const token = await app.idToken({ sub: "google-user-1", email: "omar@example.com", email_verified: true, name: "Omar F" }, { issuer: "https://accounts.google.com", audience: "google-client" });
  const signedIn = await app.call("POST", "/v1/auth/google", { body: { idToken: token } });
  assert.equal(signedIn.status, 200);
  assert.equal(signedIn.body.created, false);
  const accounts = await app.db.prepare("SELECT COUNT(*) AS n FROM accounts WHERE email = 'omar@example.com'").first();
  assert.equal(accounts.n, 1);
});

test("signing out ends the session, and no key means no access", async () => {
  const key = await app.parent("leaving@example.com");
  assert.equal((await app.call("POST", "/v1/auth/signout", { key })).status, 204);
  assert.equal((await app.call("GET", "/v1/family", { key })).status, 401);
  assert.equal((await app.call("GET", "/v1/family")).status, 401);
  assert.equal((await app.call("GET", "/v1/family", { key: "p_made-up" })).status, 401);
});

test("deleting the account deletes the family's data with it", async () => {
  const key = await app.parent("gone@example.com");
  const childId = await app.child(key, "Zayd");
  const device = await app.device(key, childId);
  assert.equal((await app.call("DELETE", "/v1/account", { key })).status, 204);
  assert.equal((await app.call("GET", "/v1/family", { key })).status, 401);
  assert.equal((await app.call("GET", "/v1/family", { key: device })).status, 401);
  assert.equal((await app.db.prepare("SELECT COUNT(*) AS n FROM children WHERE id = ?").bind(childId.toLowerCase()).first()).n, 0);
  assert.equal((await app.db.prepare("SELECT COUNT(*) AS n FROM devices WHERE child_id = ?").bind(childId.toLowerCase()).first()).n, 0);
  assert.equal((await app.db.prepare("SELECT COUNT(*) AS n FROM changes WHERE child_id = ?").bind(childId.toLowerCase()).first()).n, 0);
  assert.equal((await app.db.prepare("SELECT COUNT(*) AS n FROM accounts WHERE email = 'gone@example.com'").first()).n, 0);
});
