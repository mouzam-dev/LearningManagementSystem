import assert from "node:assert/strict";
import { after, before, test } from "node:test";
import { attempt, id, lesson, start } from "./harness.mjs";

let app;
before(async () => { app = await start(); });
after(() => app.stop());

const fcmToken = (name) => `${name}Xy-_9:APA91b${"AbCdEf0123".repeat(13)}`;
const register = (key, token, provider = "fcm") => app.call("POST", "/v1/push", { key, body: { token, provider, environment: "production" } });
const kept = async (token) => (await app.db.prepare("SELECT * FROM push_tokens WHERE token = ?").bind(token).first());

test("a notification token is checked by its own service's rules", async () => {
  const parent = await app.parent("android-token@example.com");
  assert.equal((await register(parent, fcmToken("One"))).status, 204);
  assert.equal((await kept(fcmToken("One"))).provider, "fcm", "kept with its capitals");
  // The iOS app names no provider: Apple's, in small letters as before.
  assert.equal((await app.call("POST", "/v1/push", { key: parent, body: { token: "AB".repeat(32), environment: "production" } })).status, 204);
  assert.equal((await kept("ab".repeat(32))).provider, "apns");
  assert.equal((await register(parent, fcmToken("One"), "apns")).status, 400);
  assert.equal((await register(parent, "has spaces in it ".repeat(5))).status, 400);
  assert.equal((await register(parent, fcmToken("One"), "other")).status, 400);
});

test("an Android phone and an iPhone in one family are both told, each through its own service", async () => {
  const mother = await app.parent("android-mother@example.com");
  const child = await app.child(mother, "Sara");
  const pairing = await app.call("POST", `/v1/children/${child}/pairing`, { key: mother });
  const paired = await app.call("POST", "/v1/pair", { body: { code: pairing.body.code, platform: "Android" } });
  const device = paired.body.key;
  const shown = (await app.call("GET", "/v1/family", { key: mother })).body.devices[0];
  assert.equal(shown.platform, "Android");
  assert.equal(shown.name, "Android phone");

  const father = await app.parent("android-father@example.com", { consent: false });
  await app.call("POST", "/v1/family/join", { key: father, body: { code: (await app.call("POST", "/v1/family/invites", { key: mother })).body.code } });
  await register(mother, fcmToken("Mother"));
  await app.call("POST", "/v1/push", { key: father, body: { token: "f".repeat(64), environment: "production" } });
  await register(device, fcmToken("Child"));

  // A new lesson wakes the child's phone: no text, normal priority, and one of its kind waiting.
  app.messages.length = app.pushes.length = 0;
  const planned = lesson(child);
  await app.sync(mother, [planned]);
  await app.settle();
  const [woken] = app.messages.filter((message) => message.token === fcmToken("Child"));
  assert.equal(woken.url, "/v1/projects/daura-test/messages:send");
  assert.equal(woken.headers.authorization, "Bearer firebase-access");
  assert.deepEqual(woken.message.data, { kind: "refresh" });
  assert.equal(woken.message.notification, undefined, "the app builds the notification");
  assert.equal(woken.message.android.priority, "NORMAL");
  assert.equal(woken.message.android.collapse_key, `refresh-${child.toLowerCase()}`);
  assert.ok(!app.messages.some((message) => message.token === fcmToken("Mother")), "the parent who planned it is not told");

  app.messages.length = app.pushes.length = 0;
  const done = attempt(planned.id);
  await app.sync(device, [done]);
  await app.settle();
  const alerts = app.messages.filter((message) => message.token === fcmToken("Mother"));
  assert.equal(alerts.length, 1);
  assert.equal(alerts[0].message.android.priority, "HIGH");
  assert.deepEqual(alerts[0].message.data, {
    kind: "attempt", childId: child.toLowerCase(), lessonId: planned.id.toLowerCase(), attemptId: done.id.toLowerCase(), practice: "qaida",
    title: "Sara finished a lesson", body: "Noorani Qaida · 80% · Passed",
  });
  // The iPhone hears exactly what it always did.
  assert.equal(app.pushes.length, 1);
  assert.deepEqual(app.pushes[0].body.aps, { alert: { title: "Sara finished a lesson", body: "Noorani Qaida · 80% · Passed" }, sound: "default", "content-available": 1 });
  assert.equal(app.grants.length, 1, "one access token serves them all");
  assert.equal(app.grants[0].get("grant_type"), "urn:ietf:params:oauth:grant-type:jwt-bearer");

  app.messages.length = 0;
  await app.sync(mother, [{ type: "comment", id: id(), changedAt: new Date().toISOString(), data: { attemptId: done.id, body: "Lovely reading" } }]);
  await app.settle();
  const note = app.messages.find((message) => message.token === fcmToken("Child"));
  assert.equal(note.message.data.kind, "comment");
  assert.equal(note.message.data.body, "Lovely reading");

  // The app was removed from the phone: its address is forgotten, and the others' stay.
  app.answers.set(fcmToken("Mother"), { status: 404, body: { error: { code: 404, status: "NOT_FOUND", details: [{ "@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", errorCode: "UNREGISTERED" }] } } });
  await app.sync(device, [attempt(planned.id)]);
  await app.settle();
  assert.equal(await kept(fcmToken("Mother")), null);
  assert.ok(await kept("f".repeat(64)));
  assert.ok(await kept(fcmToken("Child")));
});

test("Firebase being busy neither loses the phone's address nor alerts an iPhone twice", async () => {
  const mother = await app.parent("android-busy@example.com"), child = await app.child(mother, "Ali"), device = await app.device(mother, child);
  await register(mother, fcmToken("Busy"));
  await app.call("POST", "/v1/push", { key: mother, body: { token: "e".repeat(64) } });
  const planned = lesson(child);
  await app.sync(mother, [planned]);
  await app.settle();
  app.messages.length = app.pushes.length = 0;
  app.answers.set(fcmToken("Busy"), { status: 503, body: { error: { status: "UNAVAILABLE" } } });
  await app.sync(device, [attempt(planned.id)]);
  await new Promise((resolve) => setTimeout(resolve, 3600));
  assert.equal(app.messages.filter((message) => message.token === fcmToken("Busy")).length, 3);
  assert.equal(app.pushes.filter((push) => push.token === "e".repeat(64)).length, 1);
  assert.ok(await kept(fcmToken("Busy")));
});

test("without a Firebase key everything else works", async () => {
  const plain = await start({ vars: { FCM_SERVICE_ACCOUNT: "" } });
  try {
    const parent = await plain.parent("plain@example.com"), child = await plain.child(parent, "Ali"), device = await plain.device(parent, child);
    assert.equal((await plain.call("POST", "/v1/push", { key: parent, body: { token: fcmToken("Off"), provider: "fcm" } })).status, 204);
    const planned = lesson(child);
    await plain.sync(parent, [planned]);
    assert.deepEqual((await plain.sync(device, [attempt(planned.id)])).body.rejected, []);
    await plain.settle();
    assert.equal(plain.messages.length, 0);
  } finally {
    await plain.stop();
  }
});
