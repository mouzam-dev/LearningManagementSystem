// The family: its parents, its settings, and the children's devices.

import { noteErasure } from "./maintenance";
import { authenticate, require, requireParent } from "./access";
import { cleanCode, randomCode, randomKey, sha256 } from "./crypto";
import { Database } from "./db";
import type { Env } from "./env";
import { badRequest, clientAddress, empty, forbidden, HttpError, json, notFound, optionalText, readJson, text, uuid } from "./http";
import { enqueue } from "./jobs";

/** The words a parent agrees to before any child's results are kept. A new version asks again. */
export const CONSENT_VERSION = "2026-12";

const PAIRING_MINUTES = 10;
const INVITE_HOURS = 48;

function profile(row: { id: string; profile: string }) {
  return { id: row.id, ...(JSON.parse(row.profile) as object) };
}

export async function show(request: Request, env: Env, now: Date): Promise<Response> {
  const actor = await authenticate(request, env, now), db = new Database(env.DB);
  const family = await db.family(actor.familyId);
  if (!family) throw notFound();

  if (actor.kind === "device") {
    // A child's device learns only about its own child.
    const child = await db.child(actor.familyId, actor.childId);
    if (!child) throw new HttpError(401, "device_disconnected", "This device is no longer connected.");
    return json({ role: "child", device: { id: actor.deviceId }, child: profile(child), family: { recordings: !!family.recordings, videos: !!family.videos } });
  }

  const [account, members, children, devices] = await Promise.all([
    db.account(actor.accountId), db.members(actor.familyId), db.children(actor.familyId), db.devices(actor.familyId)]);
  return json({
    role: actor.role,
    account: account && { id: account.id, email: account.email, name: account.name, notifyLessons: !!account.notify_lessons, notifyWeekly: !!account.notify_weekly },
    family: {
      id: family.id, recordings: !!family.recordings, videos: !!family.videos, timeZone: family.time_zone,
      consentAt: family.consent_version === CONSENT_VERSION ? family.consent_at : null, consentVersion: CONSENT_VERSION,
    },
    members: members.map((member) => ({ id: member.account_id, role: member.role, name: member.name, email: member.email, me: member.account_id === actor.accountId })),
    children: children.map(profile),
    devices: devices.map((device) => ({ id: device.id, childId: device.child_id, name: device.name, platform: device.platform, connectedAt: device.created_at, lastSeenAt: device.last_seen_at })),
  });
}

/** The hour of the week, in UTC, when it is Sunday 18:00 in a time zone. Throws for a zone that does not exist. */
export function weeklySlot(timeZone: string, now: Date): number {
  const parts = new Intl.DateTimeFormat("en-US", { timeZone, hour12: false, weekday: "short", hour: "2-digit" }).formatToParts(now);
  const weekday = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"].indexOf(parts.find((part) => part.type === "weekday")?.value ?? "");
  const hour = Number(parts.find((part) => part.type === "hour")?.value ?? "0") % 24;
  if (weekday < 0) throw new RangeError("unknown weekday");
  const local = weekday * 24 + hour, utc = now.getUTCDay() * 24 + now.getUTCHours();
  return (((18 - (local - utc)) % 168) + 168) % 168;
}

export async function update(request: Request, env: Env, now: Date): Promise<Response> {
  const actor = await authenticate(request, env, now);
  require(actor, "family.manage");
  const body = await readJson(request), db = new Database(env.DB);
  const fields: Parameters<Database["updateFamily"]>[1] = {};
  if (typeof body.recordings === "boolean") fields.recordings = body.recordings;
  if (typeof body.videos === "boolean") fields.videos = body.videos;
  // A clip has no sound of its own and is watched with the voice, so video never goes without it.
  if (fields.videos) fields.recordings = true;
  else if (fields.recordings === false) fields.videos = false;
  if (body.timeZone !== undefined) {
    const zone = text(body.timeZone, "The time zone", 64);
    try {
      fields.weeklySlot = weeklySlot(zone, now);
      fields.timeZone = zone;
    } catch {
      throw badRequest("That time zone is not known.");
    }
  }
  if (body.consent === true) fields.consentVersion = CONSENT_VERSION;
  await db.updateFamily(actor.familyId, fields, now.toISOString());
  // The children's devices learn at once that recordings were turned on or off.
  if (fields.recordings !== undefined || fields.videos !== undefined) await enqueue(env, [{ type: "refresh", familyId: actor.familyId, childId: null, actor: actor.tag }]);
  return show(request, env, now);
}

/** Refuses until a parent has agreed to keep the children's results on the server. */
export async function requireConsent(db: Database, familyId: string): Promise<void> {
  const family = await db.family(familyId);
  if (!family || !family.consent_at || family.consent_version !== CONSENT_VERSION) {
    throw new HttpError(403, "consent_required", "A parent has to agree before children's results are kept.");
  }
}

// MARK: A second parent

export async function invite(request: Request, env: Env, now: Date): Promise<Response> {
  const actor = requireParent(await authenticate(request, env, now));
  require(actor, "family.manage");
  const db = new Database(env.DB), code = randomCode(10);
  const expires = new Date(now.getTime() + INVITE_HOURS * 3600 * 1000).toISOString();
  await db.putInvite(await sha256(`invite:${code}`), actor.familyId, actor.accountId, now.toISOString(), expires);
  return json({ code, expiresAt: expires });
}

export async function join(request: Request, env: Env, ctx: ExecutionContext, now: Date): Promise<Response> {
  const actor = requireParent(await authenticate(request, env, now));
  const body = await readJson(request), db = new Database(env.DB);
  if ((await db.hit(`join:${actor.accountId}`, 3600, now)) > 10) throw new HttpError(429, "too_many", "Too many tries. Wait a while, then try again.");
  // Joining leaves the family this account has now, so that one must have nothing to lose.
  if (actor.role === "owner" && ((await db.countChildren(actor.familyId)) > 0 || (await db.countMembers(actor.familyId)) > 1)) {
    throw new HttpError(409, "has_family", "This account already has a family with children. Delete its data first, then join.");
  }
  const invited = await db.takeInvite(await sha256(`invite:${cleanCode(body.code)}`), now.toISOString());
  if (!invited) throw new HttpError(404, "wrong_code", "That code is not right, or it has run out. Ask for a new one.");
  if (invited.family_id !== actor.familyId) {
    const old = actor.familyId, wasOwner = actor.role === "owner";
    await db.joinFamily(actor.accountId, invited.family_id, now.toISOString());
    if (wasOwner) {
      await eraseFamily(env, ctx, old, now);
      await db.deleteFamily(old);
    }
  }
  return empty();
}

export async function removeMember(request: Request, env: Env, now: Date, accountId: string): Promise<Response> {
  const actor = requireParent(await authenticate(request, env, now));
  const target = uuid(accountId, "The parent");
  // A second parent may leave; only the parent who made the family removes someone else.
  if (target !== actor.accountId) require(actor, "family.erase");
  if (target === actor.accountId && actor.role === "owner") throw forbidden("The parent who made the family cannot leave it. Delete the account instead.");
  await new Database(env.DB).removeMember(actor.familyId, target);
  return empty();
}

// MARK: Connecting a child's device

/** "Connect a device": a one-time code, shown as a QR code and as letters to type. */
export async function startPairing(request: Request, env: Env, now: Date, childId: string): Promise<Response> {
  const actor = requireParent(await authenticate(request, env, now));
  require(actor, "family.manage");
  const db = new Database(env.DB);
  await requireConsent(db, actor.familyId);
  const child = await db.child(actor.familyId, uuid(childId, "The child"));
  if (!child) throw notFound("That child is not in the family yet. Wait for it to be sent, then try again.");
  const code = randomCode(8), expires = new Date(now.getTime() + PAIRING_MINUTES * 60 * 1000).toISOString();
  await db.putPairing(await sha256(`pair:${code}`), actor.familyId, child.id, actor.accountId, now.toISOString(), expires);
  return json({ code, link: `daura://pair?code=${code}`, expiresAt: expires });
}

/** The child's device hands in the code and gets a key of its own. No email, no password. */
export async function pair(request: Request, env: Env, now: Date): Promise<Response> {
  const body = await readJson(request), db = new Database(env.DB);
  if ((await db.hit(`pair:${clientAddress(request)}`, 600, now)) > 20) throw new HttpError(429, "too_many", "Too many tries. Wait a while, then try again.");
  const code = cleanCode(body.code);
  if (code.length !== 8) throw new HttpError(404, "wrong_code", "That code is not right, or it has run out. Ask a parent for a new one.");
  const pairing = await db.takePairing(await sha256(`pair:${code}`), now.toISOString());
  if (!pairing) throw new HttpError(404, "wrong_code", "That code is not right, or it has run out. Ask a parent for a new one.");
  const [child, family] = await Promise.all([db.child(pairing.family_id, pairing.child_id), db.family(pairing.family_id)]);
  if (!child || !family) throw new HttpError(404, "wrong_code", "That code is not right, or it has run out. Ask a parent for a new one.");

  const key = randomKey("d"), id = crypto.randomUUID();
  const platform = optionalText(body.platform, "The platform", 20); // iOS, iPadOS or Android
  await db.createDevice(id, pairing.family_id, child.id, optionalText(body.name, "The device name", 80) ?? (platform === "Android" ? "Android phone" : "iPhone"),
    platform, await sha256(key), now.toISOString());
  return json({ key, device: { id }, child: profile(child), family: { recordings: !!family.recordings, videos: !!family.videos } });
}

/** A parent disconnects a device, such as a lost one: its key stops working at once. */
export async function disconnect(request: Request, env: Env, now: Date, deviceId: string): Promise<Response> {
  const actor = requireParent(await authenticate(request, env, now));
  require(actor, "family.manage");
  if (!(await new Database(env.DB).revokeDevice(actor.familyId, uuid(deviceId, "The device"), now.toISOString()))) throw notFound();
  return empty();
}

/** The device disconnects itself. */
export async function disconnectSelf(request: Request, env: Env, now: Date): Promise<Response> {
  const actor = await authenticate(request, env, now);
  if (actor.kind !== "device") throw forbidden();
  await new Database(env.DB).revokeDevice(actor.familyId, actor.deviceId, now.toISOString());
  return empty();
}

// MARK: Deleting

/**
 * "Delete my family's data": every child, lesson, result, recording and connected device. The parents stay signed in,
 * with an empty family. From stage 2 the `erasures` row is what deletes the same family from Supabase.
 */
export async function eraseFamily(env: Env, ctx: ExecutionContext, familyId: string, now: Date): Promise<void> {
  const db = new Database(env.DB);
  await db.eraseFamily(familyId, crypto.randomUUID(), now.toISOString());
  await noteErasure(env, { familyId }, now);
  await enqueue(env, [{ type: "purge", prefix: `families/${familyId}/` }], ctx);
}

export async function erase(request: Request, env: Env, ctx: ExecutionContext, now: Date): Promise<Response> {
  const actor = requireParent(await authenticate(request, env, now));
  require(actor, "family.erase");
  const body = await readJson(request);
  if (body.confirm !== true) throw badRequest("Say that you are sure.");
  await eraseFamily(env, ctx, actor.familyId, now);
  return empty();
}
