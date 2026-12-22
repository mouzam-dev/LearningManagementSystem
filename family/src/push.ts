// Notifications: on iPhone and iPad through Apple's push service, on Android through Firebase (fcm.ts).

import { importPKCS8, SignJWT } from "jose";
import { authenticate } from "./access";
import { Database, type PushTokenRow } from "./db";
import type { Env, Job } from "./env";
import { sendFcm } from "./fcm";
import { badRequest, empty, readJson } from "./http";

/** A device tells where its notifications go. */
export async function register(request: Request, env: Env, now: Date): Promise<Response> {
  const actor = await authenticate(request, env, now);
  const body = await readJson(request);
  // The iOS app names no provider.
  const provider = body.provider ?? "apns";
  if (provider !== "apns" && provider !== "fcm") throw badRequest("Unknown kind of notification token.");
  const sent = typeof body.token === "string" ? body.token : "";
  // Apple's tokens are hexadecimal; in Firebase's, capitals matter.
  const token = provider === "apns" ? sent.toLowerCase() : sent;
  if (!(provider === "apns" ? /^[0-9a-f]{32,200}$/ : /^[A-Za-z0-9_:.-]{32,4096}$/).test(token)) throw badRequest("The notification token is not valid.");
  const environment = body.environment === "sandbox" ? "sandbox" : "production";
  const owner = actor.kind === "parent"
    ? { familyId: actor.familyId, accountId: actor.accountId, sessionId: actor.sessionId }
    : { familyId: actor.familyId, deviceId: actor.deviceId };
  await new Database(env.DB).putPushToken(token, owner, environment, now.toISOString(), provider);
  return empty();
}

export interface Notice {
  /** Shown to the person. Without it the push only wakes the app to fetch what changed. */
  alert?: { title: string; body: string };
  /** Replaces an earlier notice about the same thing. */
  collapse?: string;
  data: Record<string, string>;
}

let signed: { token: string; at: number; key: string } | undefined;

/** Apple asks for a signed token that is reused for up to an hour. */
async function providerToken(env: Env, now: number): Promise<string> {
  const id = `${env.APNS_TEAM_ID}:${env.APNS_KEY_ID}`;
  if (signed && signed.key === id && now - signed.at < 45 * 60 * 1000) return signed.token;
  const key = await importPKCS8(env.APNS_KEY!.replace(/\\n/g, "\n"), "ES256");
  const token = await new SignJWT({}).setProtectedHeader({ alg: "ES256", kid: env.APNS_KEY_ID! }).setIssuer(env.APNS_TEAM_ID!).setIssuedAt(Math.floor(now / 1000)).sign(key);
  signed = { token, at: now, key: id };
  return token;
}

/** Sends one notice to some devices. A device that no longer has the app is forgotten. */
export async function send(env: Env, db: Database, tokens: PushTokenRow[], notice: Notice): Promise<void> {
  const apple = tokens.filter((token) => token.provider !== "fcm"), android = tokens.filter((token) => token.provider === "fcm");
  // Each service gets its notices whatever becomes of the other's.
  const [toApple, toAndroid] = await Promise.allSettled([sendApns(env, db, apple, notice), sendFcm(env, db, android, notice)]);
  if (toApple.status === "rejected") throw toApple.reason;
  if (toAndroid.status === "rejected") {
    // Trying the whole job again would alert the iPhones a second time.
    if (apple.length === 0) throw toAndroid.reason;
    console.error("android push failed", toAndroid.reason instanceof Error ? toAndroid.reason.message : toAndroid.reason);
  }
}

async function sendApns(env: Env, db: Database, tokens: PushTokenRow[], notice: Notice): Promise<void> {
  if (tokens.length === 0) return;
  if (!env.APNS_KEY || !env.APNS_KEY_ID || !env.APNS_TEAM_ID) {
    console.log("push not set up; skipped", tokens.length);
    return;
  }
  const authorization = `bearer ${await providerToken(env, Date.now())}`;
  const payload = JSON.stringify({
    aps: notice.alert ? { alert: notice.alert, sound: "default", "content-available": 1 } : { "content-available": 1 },
    ...notice.data,
  });
  let retry = false;
  await Promise.all(tokens.map(async (target) => {
    const origin = env.TEST_APNS_ORIGIN ?? (target.environment === "sandbox" ? "https://api.sandbox.push.apple.com" : "https://api.push.apple.com");
    const response = await fetch(`${origin}/3/device/${target.token}`, {
      method: "POST",
      headers: {
        authorization,
        "apns-topic": env.APPLE_BUNDLE_ID,
        "apns-push-type": notice.alert ? "alert" : "background",
        "apns-priority": notice.alert ? "10" : "5",
        ...(notice.collapse ? { "apns-collapse-id": notice.collapse.slice(0, 64) } : {}),
      },
      body: payload,
    });
    if (response.ok) return;
    const reason = ((await response.json().catch(() => ({}))) as { reason?: string }).reason ?? "";
    if (response.status === 410 || ["BadDeviceToken", "Unregistered", "DeviceTokenNotForTopic"].includes(reason)) await db.deletePushToken(target.token);
    else if (response.status === 429 || response.status >= 500) retry = true;
    else console.error("push refused", response.status, reason);
  }));
  if (retry) throw new Error("push service busy");
}

const PRACTICE: Record<string, string> = { qaida: "Noorani Qaida", nazra: "Nazra Quran", hifz: "Hifz" };
const percent = (score: number) => `${Math.round(score * 100)}%`;

/** The device that made a change is not told about it. */
const others = (tokens: PushTokenRow[], actor: string) => tokens.filter((token) => `s:${token.session_id}` !== actor && `d:${token.device_id}` !== actor);

/** "Ahmad finished a lesson": to the parents, when a child's result arrives. */
export async function notifyAttempt(env: Env, db: Database, job: Extract<Job, { type: "attempt" }>): Promise<void> {
  const [attempt, child] = await Promise.all([db.attempt(job.familyId, job.attemptId), db.child(job.familyId, job.childId)]);
  if (!attempt || !child) return;
  const data = { kind: "attempt", childId: child.id, lessonId: attempt.lesson_id, attemptId: attempt.id, practice: attempt.kind };
  const body = `${PRACTICE[attempt.kind] ?? "Lesson"} · ${percent(attempt.score)}${attempt.passed ? " · Passed" : " · Not passed yet"}`;
  const title = attempt.part === "missed" ? `${child.name} practised the missed ones` : `${child.name} finished a lesson`;
  const wanting = others(await db.parentTokens(job.familyId, "notify_lessons"), job.actor);
  await send(env, db, wanting, { alert: { title, body }, data });
  // Parents with alerts turned off still have their screens brought up to date.
  const quiet = others(await db.parentTokens(job.familyId, null), job.actor).filter((token) => !wanting.some((other) => other.token === token.token));
  await send(env, db, quiet, { data });
}

/** A parent's comment: to the child's devices. */
export async function notifyComment(env: Env, db: Database, job: Extract<Job, { type: "comment" }>): Promise<void> {
  const comment = await db.comment(job.familyId, job.commentId);
  if (!comment) return;
  await send(env, db, await db.deviceTokens(job.familyId, job.childId), {
    alert: { title: "A note on your lesson", body: comment.body.length > 140 ? `${comment.body.slice(0, 139)}…` : comment.body },
    data: { kind: "comment", childId: job.childId, attemptId: comment.attempt_id },
  });
}

/** Lessons or settings changed: the devices fetch them without being opened. */
export async function notifyRefresh(env: Env, db: Database, job: Extract<Job, { type: "refresh" }>): Promise<void> {
  const tokens = [...(await db.deviceTokens(job.familyId, job.childId)), ...(await db.parentTokens(job.familyId, null))];
  await send(env, db, others(tokens, job.actor), { collapse: `refresh-${job.childId ?? "all"}`, data: { kind: "refresh" } });
}

/** The day `back` days before a day, as YYYY-MM-DD. */
export function dayBefore(day: string, back: number): string {
  return new Date(Date.parse(`${day}T00:00:00Z`) - back * 24 * 3600 * 1000).toISOString().slice(0, 10);
}

/** The calendar day in a time zone. */
export function localDay(timeZone: string | null, now: Date): string {
  try {
    return new Intl.DateTimeFormat("en-CA", { timeZone: timeZone ?? "UTC", year: "numeric", month: "2-digit", day: "2-digit" }).format(now);
  } catch {
    return now.toISOString().slice(0, 10);
  }
}

/** The weekly summary: one line for each child, from the daily summaries of the last seven days. */
export async function weeklySummary(db: Database, familyId: string, now: Date): Promise<string[]> {
  const family = await db.family(familyId);
  if (!family) return [];
  const today = localDay(family.time_zone, now), from = dayBefore(today, 6);
  const [children, rows] = await Promise.all([db.children(familyId), db.daily(familyId, from)]);
  return children.map((child) => {
    const mine = rows.filter((row) => row.child_id === child.id && row.day <= today);
    if (mine.length === 0) return `${child.name}: no practice this week`;
    const days = new Set(mine.map((row) => row.day)).size;
    const minutes = Math.max(1, Math.round(mine.reduce((sum, row) => sum + row.seconds, 0) / 60));
    const passed = mine.reduce((sum, row) => sum + row.passed, 0);
    return `${child.name}: ${days} ${days === 1 ? "day" : "days"}, ${minutes} min, ${passed} ${passed === 1 ? "lesson" : "lessons"} passed`;
  });
}

export async function notifyWeekly(env: Env, db: Database, familyId: string, now: Date): Promise<void> {
  const tokens = await db.parentTokens(familyId, "notify_weekly");
  if (tokens.length === 0) return;
  const lines = await weeklySummary(db, familyId, now);
  if (lines.length === 0) return;
  await send(env, db, tokens, { alert: { title: "This week in Daura", body: lines.join("\n") }, collapse: "weekly", data: { kind: "weekly" } });
}
