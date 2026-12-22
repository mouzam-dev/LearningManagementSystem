// Voice recordings, kept in R2. Nothing is sent unless a parent has turned recordings on for the family;
// until then only scores and missed items leave a child's device (issue #15).

import { authenticate, require } from "./access";
import { Database } from "./db";
import type { Env } from "./env";
import { badRequest, empty, forbidden, HttpError, json, notFound, uuid } from "./http";
import { enqueue } from "./jobs";

const MAX_BYTES = 10 * 1024 * 1024;

function bucket(env: Env): R2Bucket {
  if (!env.RECORDINGS) throw new HttpError(503, "not_configured", "Recordings are not available.");
  return env.RECORDINGS;
}

function fileName(value: string): string {
  if (!/^[0-9]{3}\.wav$/.test(value)) throw badRequest("That is not a recording's name.");
  return value;
}

const key = (family: string, child: string, attempt: string, name: string) => `families/${family}/${child}/${attempt}/${name}`;

export async function upload(request: Request, env: Env, now: Date, attemptId: string, name: string): Promise<Response> {
  const actor = await authenticate(request, env, now), db = new Database(env.DB);
  const attempt = await db.attempt(actor.familyId, uuid(attemptId, "The attempt"));
  if (!attempt) throw notFound("That attempt is not here yet.");
  require(actor, "recording.upload", attempt.child_id);
  const family = await db.family(actor.familyId);
  if (!family?.recordings) throw forbidden("Recordings are turned off for this family.", "recordings_off");
  const size = Number(request.headers.get("content-length") ?? "0");
  if (!request.body || size <= 0) throw badRequest("The recording is empty.");
  if (size > MAX_BYTES) throw new HttpError(413, "too_large", "The recording is too long.");
  const stored = await bucket(env).put(key(actor.familyId, attempt.child_id, attempt.id, fileName(name)), request.body, { httpMetadata: { contentType: "audio/wav" } });
  await db.putRecording(actor.familyId, attempt.child_id, attempt.id, name, stored.size, now.toISOString());
  return empty();
}

export async function list(request: Request, env: Env, now: Date, attemptId: string): Promise<Response> {
  const actor = await authenticate(request, env, now), db = new Database(env.DB);
  const rows = await db.recordings(actor.familyId, uuid(attemptId, "The attempt"));
  if (rows[0]) require(actor, "recording.read", rows[0].child_id);
  return json({ recordings: rows.map((row) => ({ name: row.name, size: row.size })) });
}

export async function download(request: Request, env: Env, now: Date, attemptId: string, name: string): Promise<Response> {
  const actor = await authenticate(request, env, now), db = new Database(env.DB);
  const row = (await db.recordings(actor.familyId, uuid(attemptId, "The attempt"))).find((recording) => recording.name === fileName(name));
  if (!row) throw notFound();
  require(actor, "recording.read", row.child_id);
  const object = await bucket(env).get(key(actor.familyId, row.child_id, attemptId.toLowerCase(), name));
  if (!object) throw notFound();
  return new Response(object.body, { headers: { "content-type": "audio/wav", "content-length": String(object.size), "cache-control": "private, no-store" } });
}

export async function remove(request: Request, env: Env, ctx: ExecutionContext, now: Date, attemptId: string): Promise<Response> {
  const actor = await authenticate(request, env, now), db = new Database(env.DB);
  require(actor, "recording.delete");
  const id = uuid(attemptId, "The attempt"), rows = await db.recordings(actor.familyId, id);
  await db.deleteRecordings(actor.familyId, id);
  if (rows[0]) await enqueue(env, [{ type: "purge", prefix: `families/${actor.familyId}/${rows[0].child_id}/${id}/` }], ctx);
  return empty();
}
