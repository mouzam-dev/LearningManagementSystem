import assert from "node:assert/strict";
import { test } from "node:test";
import { attempt, lesson, start } from "./harness.mjs";

const admin = { key: "admin-secret" };

test("the daily export can be restored into an empty database", async () => {
  const app = await start();
  let files;
  try {
    const parent = await app.parent("export@example.com");
    const child = await app.child(parent, "Ahmad"), device = await app.device(parent, child);
    const planned = lesson(child), done = attempt(planned.id);
    await app.sync(parent, [planned]);
    await app.sync(device, [done]);
    // Two more parents, who delete their data and their account after the export is made.
    const leaving = await app.parent("leaving@example.com"), closing = await app.parent("closing@example.com");
    await app.child(leaving, "Gone");
    await app.child(closing, "Closed");

    assert.equal((await app.call("GET", "/admin/status")).status, 404, "hidden without the admin key");
    assert.equal((await app.call("GET", "/admin/status", { key: parent })).status, 404);

    const worker = await app.mf.getWorker();
    await worker.scheduled({ cron: "20 2 * * *", scheduledTime: new Date("2026-12-01T02:20:00Z") });
    await app.settle();
    const status = (await app.call("GET", "/admin/status", admin)).body;
    assert.equal(status.lastExport, "2026-12-01");
    assert.equal(status.rows.attempts, 1);
    assert.ok(status.bytes > 0);

    // It will not write over a database that has data.
    assert.equal((await app.call("POST", "/admin/restore", { ...admin, body: { day: "2026-12-01" } })).status, 409);

    assert.equal((await app.call("POST", "/v1/family/erase", { key: leaving, body: { confirm: true } })).status, 204);
    assert.equal((await app.call("DELETE", "/v1/account", { key: closing })).status, 204);

    const bucket = await app.mf.getR2Bucket("EXPORTS");
    files = await Promise.all([...(await bucket.list({ prefix: "exports/2026-12-01/" })).objects, ...(await bucket.list({ prefix: "erasures/" })).objects]
      .map(async (object) => [object.key, await (await bucket.get(object.key)).text()]));
    assert.equal(files.filter(([key]) => key.startsWith("erasures/")).length, 3); // closing an account notes its family too
    assert.ok(files.some(([key]) => key.endsWith("manifest.json")));
    // Keys are exported only as the hashes they are kept as, and sessions not at all.
    assert.ok(!files.some(([key]) => key.includes("sessions")));

    // A new, empty service: put the export back, and the family is there again.
    const fresh = await start();
    try {
      const target = await fresh.mf.getR2Bucket("EXPORTS");
      for (const [key, text] of files) await target.put(key, text);
      const restored = await fresh.call("POST", "/admin/restore", { ...admin, body: { day: "2026-12-01" } });
      assert.equal(restored.status, 200);
      assert.equal(restored.body.restored.attempts, 1);
      // The export holds all three children; what was deleted after it was made is deleted again.
      assert.equal(restored.body.restored.children, 3);
      assert.equal(restored.body.restored.erasedAgain, 3);
      const after = (await fresh.call("GET", "/admin/status", admin)).body.rows;
      assert.equal(after.children, 1);
      assert.equal(after.accounts, 2, "the closed account is gone; the one that only deleted its data stays");

      // The child's device still works with its key, and gets its lesson and result back.
      const pulled = await fresh.sync(device);
      assert.equal(pulled.status, 200);
      assert.ok(pulled.body.changes.some((change) => change.type === "lesson" && change.id === planned.id.toLowerCase()));
      // The parent signs in again and finds the same family.
      const again = await fresh.parent("export@example.com", { consent: false });
      const family = await fresh.call("GET", "/v1/family", { key: again });
      assert.deepEqual(family.body.children.map((entry) => entry.name), ["Ahmad"]);
      assert.ok(family.body.family.consentAt);
      // New changes go on after the restored ones.
      assert.deepEqual((await fresh.sync(again, [lesson(child)])).body.rejected, []);
    } finally {
      await fresh.stop();
    }
  } finally {
    await app.stop();
  }
});

test("a warning when the database reaches the size that calls for stage 2", async () => {
  const hooks = [];
  const { createServer } = await import("node:http");
  const server = createServer((request, response) => {
    let body = "";
    request.on("data", (chunk) => (body += chunk));
    request.on("end", () => { hooks.push(JSON.parse(body)); response.end("ok"); });
  });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  // A tiny limit stands in for 4 GB.
  const app = await start({ vars: { SIZE_ALERT_BYTES: "1000", ALERT_WEBHOOK: `http://127.0.0.1:${server.address().port}/hook` } });
  try {
    const first = (await app.call("POST", "/admin/export", admin)).body;
    assert.equal(first.size.warned, true);
    assert.equal(hooks.length, 1);
    assert.match(hooks[0].text, /Plan stage 2/);
    // Once a day is enough.
    const second = (await app.call("POST", "/admin/export", admin)).body;
    assert.equal(second.size.warned, false);
    assert.equal(hooks.length, 1);
  } finally {
    await app.stop();
    await new Promise((resolve) => server.close(resolve));
  }
});

test("expired codes and sessions are cleared", async () => {
  const app = await start();
  try {
    const parent = await app.parent("sweep@example.com");
    const child = await app.child(parent, "Ahmad");
    await app.call("POST", `/v1/children/${child}/pairing`, { key: parent });
    await app.call("POST", "/v1/family/invites", { key: parent });
    await app.call("POST", "/v1/auth/email/start", { body: { email: "never@example.com" } });
    await app.db.prepare("UPDATE sessions SET expires_at = '2020-01-01T00:00:00.000Z'").run();
    const worker = await app.mf.getWorker();
    await worker.scheduled({ cron: "0 * * * *", scheduledTime: new Date(Date.now() + 3 * 24 * 3600 * 1000) });
    await app.settle();
    for (const table of ["pairings", "invites", "email_codes", "sessions", "rate_limits"]) {
      assert.equal((await app.db.prepare(`SELECT COUNT(*) AS n FROM ${table}`).first()).n, 0, table);
    }
    assert.equal((await app.call("GET", "/v1/family", { key: parent })).status, 401);
  } finally {
    await app.stop();
  }
});
