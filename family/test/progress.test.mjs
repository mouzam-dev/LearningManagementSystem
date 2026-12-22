import assert from "node:assert/strict";
import { after, before, test } from "node:test";
import { attempt, id, lesson, start } from "./harness.mjs";

let app;
before(async () => { app = await start(); });
after(() => app.stop());

const registerPush = (key, token) => app.call("POST", "/v1/push", { key, body: { token, environment: "production" } });
const token = (letter) => letter.repeat(64);

test("the overview: who practised today, scores, missed items and streaks", async () => {
  const parent = await app.parent("overview@example.com");
  const ahmad = await app.child(parent, "Ahmad"), fatima = await app.child(parent, "Fatima");
  const device = await app.device(parent, ahmad);
  const planned = lesson(ahmad);
  await app.sync(parent, [planned, lesson(fatima)]);
  await app.sync(device, [
    attempt(planned.id, { data: { day: "2026-12-19", score: 0.5, passed: false, seconds: 60, missed: ["p1-ba"] } }),
    attempt(planned.id, { data: { day: "2026-12-20", score: 0.6, passed: false, seconds: 120, missed: ["p1-ba", "p1-ta"] } }),
    attempt(planned.id, { data: { day: "2026-12-21", score: 0.7, passed: true, seconds: 180, missed: ["p1-ta"], practisedAt: "2026-12-21T15:00:00Z" } }),
    // Not the day before the 19th, so the streak starts on the 19th.
    attempt(planned.id, { data: { day: "2026-12-16", score: 1, passed: true, seconds: 30, missed: [] } }),
  ]);

  // Today is the 22nd and nothing was practised yet: the streak still stands until the day is over.
  let overview = (await app.call("GET", "/v1/overview?day=2026-12-22", { key: parent })).body;
  let [first, second] = overview.children;
  assert.equal(first.name, "Ahmad");
  assert.equal(first.today.attempts, 0);
  assert.equal(first.streak, 3);
  assert.deepEqual(first.week.map((entry) => entry.seconds), [30, 0, 0, 60, 120, 180, 0]);
  assert.equal(first.devices, 1);
  assert.equal(second.name, "Fatima");
  assert.equal(second.streak, 0);
  assert.equal(second.lastPractisedAt, null);

  await app.sync(device, [attempt(planned.id, { data: { day: "2026-12-22", score: 0.9, passed: true, seconds: 240, missed: ["p1-jeem"] } })]);
  overview = (await app.call("GET", "/v1/overview?day=2026-12-22", { key: parent })).body;
  [first] = overview.children;
  assert.equal(first.today.attempts, 1);
  assert.equal(first.today.score, 0.9);
  assert.equal(first.today.passed, 1);
  assert.equal(first.streak, 4);
  assert.deepEqual(first.missed[0], { kind: "qaida", item: "p1-jeem" });
  assert.equal(first.last.passed, true);

  // A missed day breaks it.
  overview = (await app.call("GET", "/v1/overview?day=2026-12-24", { key: parent })).body;
  assert.equal(overview.children[0].streak, 0);
});

test("a parent is alerted when a child finishes a lesson, and the child's device hears of new lessons", async () => {
  const mother = await app.parent("alerts@example.com");
  const child = await app.child(mother, "Ahmad"), device = await app.device(mother, child);
  const father = await app.parent("alerts-2@example.com", { consent: false });
  await app.call("POST", "/v1/family/join", { key: father, body: { code: (await app.call("POST", "/v1/family/invites", { key: mother })).body.code } });
  await app.call("PATCH", "/v1/account", { key: father, body: { notifyLessons: false } });
  assert.equal((await registerPush(mother, token("a"))).status, 204);
  await registerPush(father, token("b"));
  await registerPush(device, token("c"));
  assert.equal((await registerPush(mother, "not a token")).status, 400);

  // The mother plans a lesson: the child's device is woken to fetch it, without a banner.
  app.pushes.length = 0;
  const planned = lesson(child);
  await app.sync(mother, [planned]);
  await app.settle();
  const woken = app.pushes.filter((push) => push.token === token("c"));
  assert.equal(woken.length, 1);
  assert.equal(woken[0].headers["apns-push-type"], "background");
  assert.equal(woken[0].headers["apns-topic"], "com.mujassir.daura");
  assert.deepEqual(woken[0].body.aps, { "content-available": 1 });
  assert.match(woken[0].headers.authorization, /^bearer ey/);
  assert.ok(!app.pushes.some((push) => push.token === token("a")), "the parent who planned it is not told");

  // The child finishes it.
  app.pushes.length = 0;
  const done = attempt(planned.id);
  await app.sync(device, [done]);
  await app.sync(device, [done]); // sent again: no second alert
  await app.settle();
  const alerts = app.pushes.filter((push) => push.token === token("a"));
  assert.equal(alerts.length, 1);
  assert.equal(alerts[0].headers["apns-push-type"], "alert");
  assert.deepEqual(alerts[0].body.aps.alert, { title: "Ahmad finished a lesson", body: "Noorani Qaida · 80% · Passed" });
  assert.equal(alerts[0].body.attemptId, done.id.toLowerCase());
  // The father turned alerts off: his phone is brought up to date without a banner.
  const quiet = app.pushes.filter((push) => push.token === token("b"));
  assert.equal(quiet.length, 1);
  assert.equal(quiet[0].body.aps.alert, undefined);

  // A quick practice is not a lesson: no alert.
  app.pushes.length = 0;
  const quick = lesson(child, { data: { quick: true } });
  await app.sync(device, [quick, attempt(quick.id)]);
  await app.settle();
  assert.equal(app.pushes.filter((push) => push.body.aps.alert).length, 0);

  // A comment from a parent goes to the child's device.
  app.pushes.length = 0;
  await app.sync(mother, [{ type: "comment", id: id(), changedAt: new Date().toISOString(), data: { attemptId: done.id, body: "Lovely reading" } }]);
  await app.settle();
  const note = app.pushes.find((push) => push.token === token("c") && push.body.aps.alert);
  assert.equal(note.body.aps.alert.body, "Lovely reading");

  // A phone that no longer has the app is forgotten.
  app.answers.set(token("a"), { status: 410, body: { reason: "Unregistered" } });
  await app.sync(device, [attempt(planned.id)]);
  await app.settle();
  assert.equal((await app.db.prepare("SELECT COUNT(*) AS n FROM push_tokens WHERE token = ?").bind(token("a")).first()).n, 0);
});

test("notifications also go through a queue", async () => {
  const queued = await start({ queue: true });
  try {
    const parent = await queued.parent("queue@example.com");
    const child = await queued.child(parent, "Ahmad"), device = await queued.device(parent, child);
    await queued.call("POST", "/v1/push", { key: parent, body: { token: token("d") } });
    const planned = lesson(child);
    await queued.sync(parent, [planned]);
    await queued.sync(device, [attempt(planned.id)]);
    for (let round = 0; round < 40 && !queued.pushes.some((push) => push.body.aps.alert); round++) await queued.settle();
    assert.equal(queued.pushes.filter((push) => push.body.aps.alert).length, 1);
  } finally {
    await queued.stop();
  }
});

test("the weekly summary goes out on the family's Sunday evening", async () => {
  const parent = await app.parent("weekly@example.com"); // in Asia/Karachi, five hours ahead of UTC
  const child = await app.child(parent, "Ahmad"), device = await app.device(parent, child);
  await app.child(parent, "Fatima");
  await registerPush(parent, token("e"));
  const planned = lesson(child);
  await app.sync(parent, [planned]);
  await app.sync(device, [
    attempt(planned.id, { data: { day: "2026-12-15", seconds: 600, passed: true } }),
    attempt(planned.id, { data: { day: "2026-12-17", seconds: 300, passed: false } }),
    attempt(planned.id, { data: { day: "2026-12-01", seconds: 900, passed: true } }), // an earlier week
  ]);
  await app.settle();
  const worker = await app.mf.getWorker();

  // Sunday 20 December 2026, 18:00 in Karachi is 13:00 UTC. An hour earlier nothing is sent.
  app.pushes.length = 0;
  await worker.scheduled({ cron: "0 * * * *", scheduledTime: new Date("2026-12-20T12:00:00Z") });
  await app.settle();
  assert.equal(app.pushes.length, 0);
  await worker.scheduled({ cron: "0 * * * *", scheduledTime: new Date("2026-12-20T13:00:00Z") });
  await app.settle();
  const summary = app.pushes.filter((push) => push.token === token("e"));
  assert.equal(summary.length, 1);
  assert.equal(summary[0].body.aps.alert.title, "This week in Daura");
  assert.match(summary[0].body.aps.alert.body, /Ahmad: 2 days, 15 min, 1 lesson passed/);
  assert.match(summary[0].body.aps.alert.body, /Fatima: no practice this week/);
});

test("recordings stay on the device until a parent turns them on", async () => {
  const parent = await app.parent("recordings@example.com");
  const child = await app.child(parent, "Ahmad"), device = await app.device(parent, child);
  const sister = await app.child(parent, "Fatima"), sisterDevice = await app.device(parent, sister);
  const planned = lesson(child), done = attempt(planned.id);
  await app.sync(parent, [planned]);
  await app.sync(device, [done]);
  const sound = new Uint8Array(4096).fill(7);

  const off = await app.call("PUT", `/v1/recordings/${done.id}/001.wav`, { key: device, body: sound });
  assert.equal(off.status, 403);
  assert.equal(off.body.error.code, "recordings_off");
  assert.equal((await app.sync(device)).body.family.recordings, false);

  await app.call("PATCH", "/v1/family", { key: parent, body: { recordings: true } });
  assert.equal((await app.sync(device)).body.family.recordings, true);
  assert.equal((await app.call("PUT", `/v1/recordings/${done.id}/001.wav`, { key: device, body: sound })).status, 204);
  assert.equal((await app.call("PUT", `/v1/recordings/${done.id}/..%2Fescape.wav`, { key: device, body: sound })).status, 400);

  assert.deepEqual((await app.call("GET", `/v1/recordings/${done.id}`, { key: parent })).body.recordings, [{ name: "001.wav", size: 4096 }]);
  const heard = await app.call("GET", `/v1/recordings/${done.id}/001.wav`, { key: parent, raw: true });
  assert.equal(heard.status, 200);
  assert.deepEqual(new Uint8Array(await heard.arrayBuffer()), sound);

  // Not for a sister's device, nor for another family.
  assert.equal((await app.call("GET", `/v1/recordings/${done.id}/001.wav`, { key: sisterDevice })).status, 403);
  assert.equal((await app.call("PUT", `/v1/recordings/${done.id}/002.wav`, { key: sisterDevice, body: sound })).status, 403);
  const stranger = await app.parent("recordings-stranger@example.com");
  assert.equal((await app.call("GET", `/v1/recordings/${done.id}/001.wav`, { key: stranger })).status, 404);
  assert.deepEqual((await app.call("GET", `/v1/recordings/${done.id}`, { key: stranger })).body.recordings, []);

  // Deleting the result deletes its recording.
  assert.equal((await app.call("DELETE", `/v1/recordings/${done.id}`, { key: device })).status, 403);
  await app.sync(parent, [{ type: "attempt", id: done.id, changedAt: new Date().toISOString(), deleted: true }]);
  await app.settle();
  const bucket = await app.mf.getR2Bucket("RECORDINGS");
  assert.equal((await bucket.list()).objects.filter((object) => object.key.includes(done.id.toLowerCase())).length, 0);
  assert.equal((await app.call("GET", `/v1/recordings/${done.id}/001.wav`, { key: parent })).status, 404);
});

test("videos have their own switch, go with the voice, and are deleted after 30 days", async () => {
  const parent = await app.parent("videos@example.com");
  const child = await app.child(parent, "Ahmad"), device = await app.device(parent, child);
  const planned = lesson(child), done = attempt(planned.id), old = attempt(planned.id);
  const ago = (days) => new Date(Date.now() - days * 24 * 3600 * 1000).toISOString();
  done.data.practisedAt = ago(0);
  done.data.day = done.data.practisedAt.slice(0, 10);
  old.data.practisedAt = ago(40);
  old.data.day = old.data.practisedAt.slice(0, 10);
  await app.sync(parent, [planned]);
  await app.sync(device, [done, old]);
  const clip = new Uint8Array(4096).fill(9), film = `/v1/recordings/${done.id}/001.mp4`;
  const put = async (path) => app.call("PUT", path, { key: device, body: clip });
  const set = async (body) => (await app.call("PATCH", "/v1/family", { key: parent, body })).body.family;

  // Voice alone does not let a video through.
  let family = await set({ recordings: true });
  assert.deepEqual([family.recordings, family.videos], [true, false]);
  assert.equal((await put(film)).body.error.code, "videos_off");
  assert.equal((await app.call("PATCH", "/v1/family", { key: device, body: { videos: true } })).status, 403);

  // Turning the voice off turns video off; turning video on turns the voice on.
  await set({ videos: true });
  family = await set({ recordings: false });
  assert.deepEqual([family.recordings, family.videos], [false, false]);
  family = await set({ videos: true });
  assert.deepEqual([family.recordings, family.videos], [true, true]);
  assert.equal((await app.sync(device)).body.family.videos, true);

  assert.equal((await put(film)).status, 204);
  assert.equal((await put(`/v1/recordings/${done.id}/001.wav`)).status, 204);
  assert.equal((await put(`/v1/recordings/${done.id}/002.m4a`)).status, 204);
  assert.equal((await app.call("GET", `/v1/recordings/${done.id}/002.m4a`, { key: parent, raw: true })).headers.get("content-type"), "audio/mp4");
  assert.equal((await put(`/v1/recordings/${done.id}/001.mov`)).status, 400);
  assert.equal((await put(`/v1/recordings/${old.id}/001.mp4`)).body.error.code, "video_expired");
  const seen = await app.call("GET", film, { key: parent, raw: true });
  assert.equal(seen.headers.get("content-type"), "video/mp4");
  assert.deepEqual(new Uint8Array(await seen.arrayBuffer()), clip);
  const stranger = await app.parent("videos-stranger@example.com");
  assert.equal((await app.call("GET", film, { key: stranger })).status, 404);

  // Kept for 30 days; the voice stays.
  const worker = await app.mf.getWorker(), bucket = await app.mf.getR2Bucket("RECORDINGS");
  const names = async () => (await bucket.list()).objects.map((object) => object.key).filter((key) => key.includes(done.id.toLowerCase())).map((key) => key.slice(-7));
  await worker.scheduled({ cron: "0 * * * *", scheduledTime: new Date(Date.now() + 29 * 24 * 3600 * 1000) });
  assert.deepEqual(await names(), ["001.mp4", "001.wav", "002.m4a"]);
  await worker.scheduled({ cron: "0 * * * *", scheduledTime: new Date(Date.now() + 31 * 24 * 3600 * 1000) });
  assert.deepEqual(await names(), ["001.wav", "002.m4a"]);
  assert.deepEqual((await app.call("GET", `/v1/recordings/${done.id}`, { key: parent })).body.recordings.map((file) => file.name), ["001.wav", "002.m4a"]);
});
