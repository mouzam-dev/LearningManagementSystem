// The records as the Android app writes them, sent through the service itself. `android-records.json` comes from the app's
// own code: `FamilyRecordsTest` in android-native/core/data writes it, and fails when the app's records change.
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { after, before, test } from "node:test";
import { start } from "./harness.mjs";

let app;
before(async () => { app = await start(); });
after(() => app.stop());

test("the service takes every record the Android app writes, and gives it back unchanged", async () => {
  const { changes } = JSON.parse(await readFile(new URL("./android-records.json", import.meta.url), "utf8"));
  const mother = await app.parent("android-records@example.com");
  const sent = await app.sync(mother, changes);
  assert.equal(sent.status, 200);
  assert.deepEqual(sent.body.rejected, []);

  const back = await app.call("POST", "/v1/sync", { key: mother, body: { cursor: 0, full: true, changes: [] } });
  const found = new Map(back.body.changes.map((change) => [`${change.type}:${change.id}`, change]));
  assert.equal(found.size, changes.length);
  for (const change of changes) {
    const kept = found.get(`${change.type}:${change.id}`);
    assert.ok(kept, `${change.type} ${change.id} is there`);
    for (const field of ["plan", "result", "track", "body", "stages"]) {
      if (field in change.data) assert.deepEqual(kept.data[field], change.data[field], `${change.type} ${field}`);
    }
  }

  const rows = await app.db.prepare("SELECT day FROM attempts ORDER BY id").all();
  assert.deepEqual(rows.results.map((row) => row.day), ["2026-12-20", "2026-12-20", "2026-12-20", "2026-12-20"]);
});
