// Who is asking, and what they may do. Every permission check is here (issue #16), and every query takes the
// family from the caller's own key, never from the request, so no request can reach another family's data.

import { sha256 } from "./crypto";
import { Database } from "./db";
import type { Env } from "./env";
import { forbidden, HttpError, unauthorized } from "./http";

export interface Parent {
  kind: "parent";
  accountId: string;
  sessionId: string;
  familyId: string;
  role: "owner" | "parent";
  /** Written with each change, so the device that made it is not sent it again. */
  tag: string;
}

export interface Device {
  kind: "device";
  deviceId: string;
  familyId: string;
  /** The one child this device belongs to. */
  childId: string;
  tag: string;
}

export type Actor = Parent | Device;

/**
 * What can be done, from the table in issue #15:
 *
 *                                         Parent   Child's device
 *   Plan or change lessons                  yes         no
 *   Practise                                yes         yes
 *   See progress                        all children   only their own
 *   Change the pass score, delete results   yes         no
 */
export type Action =
  | "family.read"        // the family, its parents, children and devices
  | "family.manage"      // settings, consent, connecting and disconnecting devices, inviting a parent
  | "family.erase"       // deleting the family's data, removing a parent
  | "child.write"        // adding, changing or removing a child
  | "lesson.write"       // planning, changing or deleting a lesson, with its pass score
  | "lesson.quick"       // a practice the child chose themselves
  | "attempt.add"        // practising
  | "attempt.delete"     // deleting a result
  | "track.write"        // where the child is, and how lessons are planned
  | "track.page"         // the page the child has open
  | "comment.write"      // a parent's comment on an attempt
  | "progress.read"      // lessons, results and summaries
  | "recording.upload"
  | "recording.read"
  | "recording.delete";

const DEVICE_MAY: ReadonlySet<Action> = new Set(["lesson.quick", "attempt.add", "track.page", "progress.read", "recording.upload", "recording.read"]);
const OWNER_ONLY: ReadonlySet<Action> = new Set(["family.erase"]);

/** Whether the caller may do this. With a child, whether they may do it for that child. */
export function allowed(actor: Actor, action: Action, childId?: string): boolean {
  if (actor.kind === "device") return DEVICE_MAY.has(action) && (childId === undefined || childId === actor.childId);
  return actor.role === "owner" || !OWNER_ONLY.has(action);
}

export function require(actor: Actor, action: Action, childId?: string): void {
  if (!allowed(actor, action, childId)) throw forbidden(actor.kind === "device" ? "Only a parent can do this." : "Only the parent who made the family can do this.");
}

export function requireParent(actor: Actor): Parent {
  if (actor.kind !== "parent") throw forbidden("Only a parent can do this.");
  return actor;
}

/** The child whose data a caller is limited to: a device sees only its own child, a parent every child. */
export function childScope(actor: Actor): string | null {
  return actor.kind === "device" ? actor.childId : null;
}

const SESSION_DAYS = 180;
export const sessionExpiry = (now: Date) => new Date(now.getTime() + SESSION_DAYS * 24 * 3600 * 1000).toISOString();

/** Reads the key from the request and finds the parent or the device it belongs to. */
export async function authenticate(request: Request, env: Env, now: Date): Promise<Actor> {
  const header = request.headers.get("authorization") ?? "";
  const key = header.startsWith("Bearer ") ? header.slice(7).trim() : "";
  if (!key) throw unauthorized();
  const db = new Database(env.DB), hash = await sha256(key), at = now.toISOString();
  const hourAgo = new Date(now.getTime() - 3600 * 1000).toISOString();

  if (key.startsWith("d_")) {
    const device = await db.deviceByKey(hash);
    // A parent disconnected this device, or removed the child: it goes back to being a device of its own.
    if (!device || device.revoked_at || device.child_gone) throw new HttpError(401, "device_disconnected", "This device is no longer connected.");
    if (device.last_seen_at < hourAgo) await db.touchDevice(device.id, at);
    return { kind: "device", deviceId: device.id, familyId: device.family_id, childId: device.child_id, tag: `d:${device.id}` };
  }

  if (key.startsWith("p_")) {
    const session = await db.sessionByToken(hash, at);
    if (!session) throw unauthorized();
    if (session.last_seen_at < hourAgo) await db.touchSession(session.id, at, sessionExpiry(now));
    let familyId = session.family_id, role = session.role;
    if (!familyId) {
      // An account always has a family: its own, until it joins another as a second parent.
      familyId = crypto.randomUUID();
      role = "owner";
      await db.createFamily(familyId, session.account_id, at);
    }
    return { kind: "parent", accountId: session.account_id, sessionId: session.id, familyId, role: role === "owner" ? "owner" : "parent", tag: `s:${session.id}` };
  }

  throw unauthorized();
}
