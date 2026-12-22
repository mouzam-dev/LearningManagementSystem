import assert from "node:assert/strict";
import { after, before, test } from "node:test";
import { attempt, lesson, sha, start } from "./harness.mjs";

let app;
before(async () => { app = await start(); });
after(() => app.stop());

const count = async (sql, ...values) => (await app.db.prepare(sql).bind(...values).first()).n;

test("connecting a device: a one-time code, then a key for that device only", async () => {
  const parent = await app.parent("pairing@example.com");
  const child = await app.child(parent, "Ahmad");

  const pairing = await app.call("POST", `/v1/children/${child}/pairing`, { key: parent });
  assert.equal(pairing.status, 200);
  assert.match(pairing.body.code, /^[2-9A-HJ-NP-Z]{8}$/);
  assert.equal(pairing.body.link, `daura://pair?code=${pairing.body.code}`);
  const minutes = (Date.parse(pairing.body.expiresAt) - Date.now()) / 60000;
  assert.ok(minutes > 9 && minutes <= 10);
  // The code itself is not kept.
  assert.equal(await count("SELECT COUNT(*) AS n FROM pairings WHERE code_hash = ?", pairing.body.code), 0);

  // The child types it in lower case with a dash; no email, no password.
  const typed = `${pairing.body.code.slice(0, 4)}-${pairing.body.code.slice(4)}`.toLowerCase();
  const paired = await app.call("POST", "/v1/pair", { body: { code: typed, name: "Ahmad's iPad", platform: "iPadOS" } });
  assert.equal(paired.status, 200);
  assert.match(paired.body.key, /^d_/);
  assert.equal(paired.body.child.name, "Ahmad");
  assert.equal(paired.body.family.recordings, false);

  // The code works once.
  assert.equal((await app.call("POST", "/v1/pair", { body: { code: pairing.body.code } })).status, 404);

  const asDevice = await app.call("GET", "/v1/family", { key: paired.body.key });
  assert.equal(asDevice.body.role, "child");
  assert.equal(asDevice.body.child.name, "Ahmad");
  assert.equal(asDevice.body.members, undefined);

  // The parent sees the device, and can disconnect it, such as when it is lost.
  const family = await app.call("GET", "/v1/family", { key: parent });
  assert.equal(family.body.devices.length, 1);
  assert.equal(family.body.devices[0].name, "Ahmad's iPad");
  assert.equal((await app.call("DELETE", `/v1/devices/${family.body.devices[0].id}`, { key: parent })).status, 204);
  const after = await app.call("GET", "/v1/family", { key: paired.body.key });
  assert.equal(after.status, 401);
  assert.equal(after.body.error.code, "device_disconnected");
  assert.equal((await app.call("GET", "/v1/family", { key: parent })).body.devices.length, 0);
});

test("a code that has run out, or was replaced, does not connect", async () => {
  const parent = await app.parent("expiry@example.com");
  const child = await app.child(parent, "Bilal");
  const first = (await app.call("POST", `/v1/children/${child}/pairing`, { key: parent })).body.code;
  const second = (await app.call("POST", `/v1/children/${child}/pairing`, { key: parent })).body.code;
  assert.equal((await app.call("POST", "/v1/pair", { body: { code: first } })).status, 404);

  await app.db.prepare("UPDATE pairings SET expires_at = '2020-01-01T00:00:00.000Z' WHERE code_hash = ?").bind(sha(`pair:${second}`)).run();
  assert.equal((await app.call("POST", "/v1/pair", { body: { code: second } })).status, 404);
  assert.equal((await app.call("POST", "/v1/pair", { body: { code: "ZZZZZZZZ" } })).status, 404);
});

test("guessing codes is slowed down", async () => {
  let last;
  for (let round = 0; round < 21; round++) last = await app.call("POST", "/v1/pair", { body: { code: "AAAAAAAA" }, headers: { "cf-connecting-ip": "203.0.113.9" } });
  assert.equal(last.status, 429);
});

test("a child's device cannot manage the family", async () => {
  const parent = await app.parent("limits@example.com");
  const child = await app.child(parent, "Hana"), sister = await app.child(parent, "Iman");
  const device = await app.device(parent, child);
  const family = (await app.call("GET", "/v1/family", { key: parent })).body;

  assert.equal((await app.call("PATCH", "/v1/family", { key: device, body: { recordings: true } })).status, 403);
  assert.equal((await app.call("POST", `/v1/children/${sister}/pairing`, { key: device })).status, 403);
  assert.equal((await app.call("POST", "/v1/family/invites", { key: device })).status, 403);
  assert.equal((await app.call("POST", "/v1/family/erase", { key: device, body: { confirm: true } })).status, 403);
  assert.equal((await app.call("DELETE", `/v1/devices/${family.devices[0].id}`, { key: device })).status, 403);
  assert.equal((await app.call("DELETE", "/v1/account", { key: device })).status, 403);

  // It sees its own progress, not a sister's.
  const overview = await app.call("GET", "/v1/overview?day=2026-12-22", { key: device });
  assert.deepEqual(overview.body.children.map((entry) => entry.name), ["Hana"]);

  // It can disconnect itself.
  assert.equal((await app.call("DELETE", "/v1/device", { key: device })).status, 204);
  assert.equal((await app.call("GET", "/v1/family", { key: device })).status, 401);
});

test("a second parent joins with a code and shares everything but deleting the family", async () => {
  const mother = await app.parent("mother@example.com");
  const child = await app.child(mother, "Khadija");
  const father = await app.parent("father@example.com", { consent: false });

  const invite = await app.call("POST", "/v1/family/invites", { key: mother });
  assert.match(invite.body.code, /^[2-9A-HJ-NP-Z]{10}$/);
  assert.equal((await app.call("POST", "/v1/family/join", { key: father, body: { code: "WRONGCODE2" } })).status, 404);
  assert.equal((await app.call("POST", "/v1/family/join", { key: father, body: { code: invite.body.code } })).status, 204);
  assert.equal((await app.call("POST", "/v1/family/join", { key: father, body: { code: invite.body.code } })).status, 404, "a code works once");

  const family = await app.call("GET", "/v1/family", { key: father });
  assert.equal(family.body.role, "parent");
  assert.deepEqual(family.body.children.map((entry) => entry.name), ["Khadija"]);
  assert.equal(family.body.members.length, 2);
  // His own empty family is gone.
  assert.equal(await count("SELECT COUNT(*) AS n FROM families"), await count("SELECT COUNT(DISTINCT family_id) AS n FROM members"));

  // He plans a lesson, and she sees it.
  const planned = lesson(child);
  assert.deepEqual((await app.sync(father, [planned])).body.rejected, []);
  assert.ok((await app.sync(mother)).body.changes.some((change) => change.id === planned.id.toLowerCase()));

  // Only the parent who made the family deletes its data or removes a parent.
  assert.equal((await app.call("POST", "/v1/family/erase", { key: father, body: { confirm: true } })).status, 403);
  const members = family.body.members;
  const motherId = members.find((member) => member.role === "owner").id, fatherId = members.find((member) => member.me).id;
  assert.equal((await app.call("DELETE", `/v1/family/members/${motherId}`, { key: father })).status, 403);

  assert.equal((await app.call("DELETE", `/v1/family/members/${fatherId}`, { key: mother })).status, 204);
  const alone = await app.call("GET", "/v1/family", { key: father });
  assert.equal(alone.body.role, "owner");
  assert.deepEqual(alone.body.children, []);
});

test("a parent with children of their own cannot join another family by accident", async () => {
  const one = await app.parent("one@example.com"), two = await app.parent("two@example.com");
  await app.child(two, "Theirs");
  const invite = await app.call("POST", "/v1/family/invites", { key: one });
  const refused = await app.call("POST", "/v1/family/join", { key: two, body: { code: invite.body.code } });
  assert.equal(refused.status, 409);
  assert.equal((await app.call("GET", "/v1/family", { key: two })).body.children.length, 1);
});

test("\"delete my family's data\" deletes all of it and leaves a note for stage 2", async () => {
  const parent = await app.parent("erase@example.com");
  const child = await app.child(parent, "Nuh"), device = await app.device(parent, child);
  const planned = lesson(child);
  await app.sync(parent, [planned]);
  await app.sync(device, [attempt(planned.id)]);
  await app.call("PATCH", "/v1/family", { key: parent, body: { recordings: true } });
  const done = attempt(planned.id);
  await app.sync(device, [done]);
  await app.call("PUT", `/v1/recordings/${done.id}/001.wav`, { key: device, body: new Uint8Array(2000) });
  const familyId = (await app.call("GET", "/v1/family", { key: parent })).body.family.id;

  assert.equal((await app.call("POST", "/v1/family/erase", { key: parent, body: {} })).status, 400, "it asks to be sure");
  assert.equal((await app.call("POST", "/v1/family/erase", { key: parent, body: { confirm: true } })).status, 204);
  await app.settle();

  for (const table of ["children", "devices", "lessons", "attempts", "tracks", "comments", "recordings", "changes", "daily", "push_tokens", "pairings"]) {
    assert.equal(await count(`SELECT COUNT(*) AS n FROM ${table} WHERE family_id = ?`, familyId), 0, table);
  }
  const bucket = await app.mf.getR2Bucket("RECORDINGS");
  assert.equal((await bucket.list({ prefix: `families/${familyId}/` })).objects.length, 0);
  assert.equal(await count("SELECT COUNT(*) AS n FROM erasures WHERE family_id = ?", familyId), 1);
  assert.equal((await app.sync(device)).status, 401);

  // The parent is still signed in, to an empty family, and is asked to agree again before starting over.
  const family = await app.call("GET", "/v1/family", { key: parent });
  assert.deepEqual(family.body.children, []);
  assert.equal(family.body.family.consentAt, null);
  assert.equal(family.body.family.recordings, false);
});
