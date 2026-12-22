import assert from "node:assert/strict";
import { after, before, test } from "node:test";
import { attempt, id, lesson, start } from "./harness.mjs";

let app, parent, ahmad, fatima, ahmadDevice;
before(async () => {
  app = await start();
  parent = await app.parent("parent@example.com");
  ahmad = await app.child(parent, "Ahmad");
  fatima = await app.child(parent, "Fatima");
  ahmadDevice = await app.device(parent, ahmad);
});
after(() => app.stop());

const types = (result, type) => result.body.changes.filter((change) => change.type === type);
const count = async (sql, ...values) => (await app.db.prepare(sql).bind(...values).first()).n;

test("nothing about children is kept until a parent agrees", async () => {
  const key = await app.parent("undecided@example.com", { consent: false });
  const refused = await app.sync(key, [{ type: "child", id: id(), changedAt: new Date().toISOString(), data: { name: "Sara" } }]);
  assert.equal(refused.status, 403);
  assert.equal(refused.body.error.code, "consent_required");
  assert.equal(await count("SELECT COUNT(*) AS n FROM children WHERE name = 'Sara'"), 0);
  await app.call("PATCH", "/v1/family", { key, body: { consent: true } });
  assert.equal((await app.sync(key)).status, 200);
});

test("a parent's lesson reaches the child's device, and only that child's", async () => {
  const forAhmad = lesson(ahmad), forFatima = lesson(fatima);
  const sent = await app.sync(parent, [forAhmad, forFatima]);
  assert.equal(sent.status, 200);
  assert.deepEqual(sent.body.rejected, []);

  const pulled = await app.sync(ahmadDevice);
  assert.deepEqual(types(pulled, "child").map((change) => change.id), [ahmad.toLowerCase()]);
  assert.deepEqual(types(pulled, "lesson").map((change) => change.id), [forAhmad.id.toLowerCase()]);
  assert.equal(types(pulled, "lesson")[0].data.plan.from, "p1-alif");
  assert.ok(!JSON.stringify(pulled.body).includes("Fatima"));
  assert.ok(pulled.body.cursor > 0);

  // Nothing new the second time.
  const again = await app.sync(ahmadDevice, [], pulled.body.cursor);
  assert.deepEqual(again.body.changes, []);
});

test("a result sent twice is kept once, and the parent sees it", async () => {
  const planned = lesson(ahmad);
  await app.sync(parent, [planned]);
  const before = (await app.sync(parent)).body.cursor;

  const done = attempt(planned.id);
  assert.deepEqual((await app.sync(ahmadDevice, [done])).body.rejected, []);
  // The device was offline and sends it again.
  assert.deepEqual((await app.sync(ahmadDevice, [done])).body.rejected, []);
  assert.deepEqual((await app.sync(ahmadDevice, [done, done])).body.rejected, []);

  assert.equal(await count("SELECT COUNT(*) AS n FROM attempts WHERE id = ?", done.id.toLowerCase()), 1);
  assert.equal(await count("SELECT COUNT(*) AS n FROM changes WHERE record_id = ?", done.id.toLowerCase()), 1);
  const summary = await app.db.prepare("SELECT attempts, seconds, passed FROM daily WHERE child_id = ? AND day = '2026-12-22' AND kind = 'qaida'").bind(ahmad.toLowerCase()).first();
  assert.deepEqual(summary, { attempts: 1, seconds: 95, passed: 1 });

  const seen = await app.sync(parent, [], before);
  const result = types(seen, "attempt").find((change) => change.id === done.id.toLowerCase());
  assert.equal(result.data.score, 0.8);
  assert.equal(result.data.lessonId, planned.id.toLowerCase());
  assert.deepEqual(result.data.missed, ["p1-jeem"]);
  assert.equal(result.data.result.items.length, 2);

  // A device is not sent its own changes back.
  const own = await app.sync(ahmadDevice, [], before);
  assert.equal(types(own, "attempt").length, 0);
});

test("a child's device cannot plan, change or delete", async () => {
  const planned = lesson(ahmad), done = attempt(planned.id);
  await app.sync(parent, [planned]);
  await app.sync(ahmadDevice, [done]);
  const later = new Date(Date.now() + 1000).toISOString();

  const tried = await app.sync(ahmadDevice, [
    { ...lesson(ahmad), id: id() },                                                                    // plan a lesson
    { ...planned, changedAt: later, data: { ...planned.data, plan: { ...planned.data.plan, minimum: 0.1 } } }, // lower the pass score
    { type: "lesson", id: planned.id, changedAt: later, deleted: true },                                // delete a lesson
    { type: "attempt", id: done.id, changedAt: later, deleted: true },                                  // delete a result
    { type: "child", id: ahmad, changedAt: later, data: { name: "Someone else" } },                     // rename themselves
    { type: "comment", id: id(), changedAt: later, data: { attemptId: done.id, body: "Well done me" } }, // comment as a parent
    { type: "track", id: `${ahmad}:nazra`, changedAt: later, data: { track: { surah: 2, ayah: 1 } } },  // move where they are
  ]);
  assert.equal(tried.status, 200);
  assert.equal(tried.body.rejected.length, 7);
  assert.ok(tried.body.rejected.every((rejection) => rejection.reason === "forbidden"));

  // The device is sent what is really kept, so it puts things back.
  const kept = types(tried, "lesson").find((change) => change.id === planned.id.toLowerCase());
  assert.equal(kept.data.plan.minimum, 0.7);
  assert.equal(await count("SELECT COUNT(*) AS n FROM attempts WHERE id = ? AND deleted_at IS NULL", done.id.toLowerCase()), 1);
  assert.equal(await count("SELECT COUNT(*) AS n FROM children WHERE name = 'Someone else'"), 0);
});

test("a child's device may add a practice of its own, results, and the page it is on", async () => {
  const quick = lesson(ahmad, { data: { quick: true, plan: { quick: "Quick practice", chosen: ["p1-alif"] } } });
  const result = await app.sync(ahmadDevice, [quick, attempt(quick.id), { type: "track", id: `${ahmad}:qaida`, changedAt: new Date().toISOString(), data: { track: { page: 7, start: "p30-x" } } }]);
  assert.deepEqual(result.body.rejected, []);
  // Only the page is taken from the device, not where the parent said the child is.
  const track = JSON.parse((await app.db.prepare("SELECT track FROM tracks WHERE id = ?").bind(`${ahmad.toLowerCase()}:qaida`).first()).track);
  assert.deepEqual(track, { page: 7 });

  // Not for a brother or sister.
  const other = await app.sync(ahmadDevice, [lesson(fatima, { data: { quick: true } })]);
  assert.equal(other.body.rejected[0].reason, "forbidden");
});

test("one family cannot read or write another's", async () => {
  const mine = lesson(ahmad), done = attempt(mine.id);
  await app.sync(parent, [mine]);
  await app.sync(ahmadDevice, [done]);

  const stranger = await app.parent("stranger@example.com");
  const theirChild = await app.child(stranger, "Their child");
  const theirDevice = await app.device(stranger, theirChild);

  for (const key of [stranger, theirDevice]) {
    const pulled = await app.sync(key);
    assert.ok(!JSON.stringify(pulled.body).includes("Ahmad"));
    assert.ok(!JSON.stringify(pulled.body).includes(mine.id.toLowerCase()));
  }

  // Writing over our records by their ids: a lesson for our child, our lesson, an attempt on our lesson, our child.
  const later = new Date(Date.now() + 5000).toISOString();
  const attack = await app.sync(stranger, [
    lesson(ahmad),
    { ...mine, changedAt: later, data: { ...mine.data, childId: theirChild, plan: { stolen: true } } },
    { type: "lesson", id: mine.id, changedAt: later, deleted: true },
    attempt(mine.id),
    { type: "attempt", id: done.id, changedAt: later, deleted: true },
    { type: "child", id: ahmad, changedAt: later, data: { name: "Taken" } },
    { type: "child", id: ahmad, changedAt: later, deleted: true },
    { type: "track", id: `${ahmad}:qaida`, changedAt: later, data: { track: { page: 1 } } },
  ]);
  assert.equal(attack.body.rejected.length, 8);
  assert.ok(!JSON.stringify(attack.body).includes("p1-alif"), "nothing of ours comes back");
  assert.equal(await count("SELECT COUNT(*) AS n FROM children WHERE id = ? AND name = 'Ahmad' AND deleted_at IS NULL", ahmad.toLowerCase()), 1);
  assert.equal(await count("SELECT COUNT(*) AS n FROM lessons WHERE id = ? AND deleted_at IS NULL AND child_id = ?", mine.id.toLowerCase(), ahmad.toLowerCase()), 1);
  assert.equal(await count("SELECT COUNT(*) AS n FROM attempts WHERE id = ? AND deleted_at IS NULL", done.id.toLowerCase()), 1);

  // Nor through the other doors.
  assert.equal((await app.call("POST", `/v1/children/${ahmad}/pairing`, { key: stranger })).status, 404);
  const devices = (await app.call("GET", "/v1/family", { key: parent })).body.devices;
  assert.equal((await app.call("DELETE", `/v1/devices/${devices[0].id}`, { key: stranger })).status, 404);
  const overview = await app.call("GET", "/v1/overview?day=2026-12-22", { key: stranger });
  assert.deepEqual(overview.body.children.map((child) => child.name), ["Their child"]);
});

test("the later change wins, and the earlier one is sent the newer", async () => {
  const second = await app.parent("parent@example.com"); // the same parent on another device
  const planned = lesson(ahmad, { changedAt: "2026-12-20T10:00:00Z" });
  await app.sync(parent, [planned]);

  const newer = { ...planned, changedAt: "2026-12-20T12:00:00Z", data: { ...planned.data, plan: { ...planned.data.plan, minimum: 0.6 } } };
  const older = { ...planned, changedAt: "2026-12-20T11:00:00Z", data: { ...planned.data, plan: { ...planned.data.plan, minimum: 0.9 } } };
  assert.deepEqual((await app.sync(second, [newer])).body.rejected, []);
  const late = await app.sync(parent, [older]);
  assert.equal(late.body.rejected[0].reason, "stale");
  assert.equal(types(late, "lesson").find((change) => change.id === planned.id.toLowerCase()).data.plan.minimum, 0.6);
});

test("deleting a lesson takes its results, and a device cannot send them back", async () => {
  const planned = lesson(ahmad), done = attempt(planned.id, { data: { day: "2026-12-01" } });
  await app.sync(parent, [planned]);
  await app.sync(ahmadDevice, [done]);
  const cursor = (await app.sync(ahmadDevice)).body.cursor;
  assert.equal(await count("SELECT COUNT(*) AS n FROM daily WHERE child_id = ? AND day = '2026-12-01'", ahmad.toLowerCase()), 1);

  await app.sync(parent, [{ type: "lesson", id: planned.id, changedAt: new Date().toISOString(), deleted: true }]);
  assert.equal(await count("SELECT COUNT(*) AS n FROM attempts WHERE id = ?", done.id.toLowerCase()), 0);
  assert.equal(await count("SELECT COUNT(*) AS n FROM daily WHERE child_id = ? AND day = '2026-12-01'", ahmad.toLowerCase()), 0);

  const told = await app.sync(ahmadDevice, [], cursor);
  assert.deepEqual(types(told, "lesson"), [{ type: "lesson", id: planned.id.toLowerCase(), deleted: true }]);

  const again = await app.sync(ahmadDevice, [attempt(planned.id)]);
  assert.equal(again.body.rejected[0].reason, "gone");
});

test("a parent deletes a result, and comments on one", async () => {
  const planned = lesson(ahmad), first = attempt(planned.id, { data: { day: "2026-11-05", score: 0.4, passed: false } }), second = attempt(planned.id, { data: { day: "2026-11-05" } });
  await app.sync(parent, [planned]);
  await app.sync(ahmadDevice, [first, second]);
  const cursor = (await app.sync(ahmadDevice)).body.cursor;

  const comment = { type: "comment", id: id(), changedAt: new Date().toISOString(), data: { attemptId: second.id, body: "Much better. Watch the jeem." } };
  const changed = await app.sync(parent, [{ type: "attempt", id: first.id, changedAt: new Date().toISOString(), deleted: true }, comment]);
  assert.deepEqual(changed.body.rejected, []);
  const summary = await app.db.prepare("SELECT attempts, score_sum FROM daily WHERE child_id = ? AND day = '2026-11-05'").bind(ahmad.toLowerCase()).first();
  assert.deepEqual(summary, { attempts: 1, score_sum: 0.8 });

  const told = await app.sync(ahmadDevice, [first], cursor); // the device still has the deleted attempt
  assert.equal(told.body.rejected[0].reason, "deleted");
  assert.ok(types(told, "attempt").some((change) => change.id === first.id.toLowerCase() && change.deleted));
  assert.equal(types(told, "comment")[0].data.body, "Much better. Watch the jeem.");
});

test("removing a child removes everything about them and disconnects their device", async () => {
  const key = await app.parent("remover@example.com");
  const child = await app.child(key, "Yusuf"), device = await app.device(key, child);
  const planned = lesson(child);
  await app.sync(key, [planned]);
  await app.sync(device, [attempt(planned.id)]);

  await app.sync(key, [{ type: "child", id: child, changedAt: new Date().toISOString(), deleted: true }]);
  const left = async (table) => count(`SELECT COUNT(*) AS n FROM ${table} WHERE child_id = ?`, child.toLowerCase());
  for (const table of ["lessons", "attempts", "tracks", "daily", "comments"]) assert.equal(await left(table), 0, table);
  assert.equal(await count("SELECT COUNT(*) AS n FROM children WHERE id = ? AND name = '' AND deleted_at IS NOT NULL", child.toLowerCase()), 1);
  const gone = await app.sync(device);
  assert.equal(gone.status, 401);
  assert.equal(gone.body.error.code, "device_disconnected");
});

test("a long history comes in pages", async () => {
  const key = await app.parent("history@example.com");
  const child = await app.child(key, "Maryam");
  for (let batch = 0; batch < 4; batch++) {
    const result = await app.sync(key, Array.from({ length: 100 }, () => lesson(child)));
    assert.deepEqual(result.body.rejected, []);
  }
  const device = await app.device(key, child);
  let cursor = 0, lessons = 0, rounds = 0, more = true;
  while (more) {
    const page = await app.sync(device, [], cursor);
    lessons += types(page, "lesson").length;
    ({ cursor, more } = page.body);
    rounds++;
  }
  assert.equal(lessons, 400);
  assert.equal(rounds, 2);
  assert.equal((await app.sync(key, Array.from({ length: 101 }, () => lesson(child)))).status, 400);
});

test("a device starting again is sent its own changes too", async () => {
  const key = await app.parent("again@example.com");
  const child = await app.child(key, "Bilal");
  const planned = lesson(child);
  const sent = await app.sync(key, [planned]);
  assert.deepEqual((await app.sync(key, [], 0)).body.changes, [], "its own changes are not echoed");
  const all = await app.call("POST", "/v1/sync", { key, body: { cursor: 0, full: true, changes: [] } });
  assert.deepEqual(all.body.changes.map((change) => change.type).sort(), ["child", "lesson"]);
  assert.equal(all.body.cursor, sent.body.cursor);
});

test("what a device sends is checked", async () => {
  const planned = lesson(ahmad);
  await app.sync(parent, [planned]);
  const bad = await app.sync(ahmadDevice, [
    attempt(planned.id, { data: { score: 7 } }),
    attempt(planned.id, { data: { day: "yesterday" } }),
    { type: "attempt", id: "not-an-id", changedAt: new Date().toISOString(), data: {} },
    { type: "secrets", id: id(), changedAt: new Date().toISOString(), data: {} },
  ]);
  assert.equal(bad.status, 200);
  assert.deepEqual(bad.body.rejected.map((rejection) => rejection.reason), ["invalid", "invalid", "invalid", "invalid"]);
});
