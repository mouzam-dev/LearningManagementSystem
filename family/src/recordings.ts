// Voice recordings and camera clips, kept in R2. Nothing is sent unless a parent has turned it on for the family,
// each on its own; until then only scores and missed items leave a child's device (issue #15).

import { authenticate, require } from "./access";
import { Database } from "./db";
import type { Env } from "./env";
import { badRequest, empty, forbidden, HttpError, json, notFound, uuid } from "./http";
import { enqueue } from "./jobs";

const MAX_BYTES = 10 * 1024 * 1024, MAX_VIDEO_BYTES = 25 * 1024 * 1024;
/** Camera clips are deleted this many days after they were sent. The app's texts say so. */
export const VIDEO_DAYS = 30;

function bucket(env: Env): R2Bucket {
  if (!env.RECORDINGS) throw new HttpError(503, "not_configured", "Recordings are not available.");
  return env.RECORDINGS;
}

function fileName(value: string): string {
  if (!/^[0-9]{3}\.(m4a|wav|mp4)$/.test(value)) throw badRequest("That is not a recording's name.");
  return value;
}

const isVideo = (name: string) => name.endsWith(".mp4");
const contentType = (name: string) => (isVideo(name) ? "video/mp4" : name.endsWith(".m4a") ? "audio/mp4" : "audio/wav");

const key = (family: string, child: string, attempt: string, name: string) => `families/${family}/${child}/${attempt}/${name}`;

export async function upload(request: Request, env: Env, now: Date, attemptId: string, name: string): Promise<Response> {
  const actor = await authenticate(request, env, now), db = new Database(env.DB);
  const attempt = await db.attempt(actor.familyId, uuid(attemptId, "The attempt"));
  if (!attempt) throw notFound("That attempt is not here yet.");
  require(actor, "recording.upload", attempt.child_id);
  const family = await db.family(actor.familyId), video = isVideo(fileName(name));
  if (!family?.recordings) throw forbidden("Recordings are turned off for this family.", "recordings_off");
  if (video && !family.videos) throw forbidden("Videos are turned off for this family.", "videos_off");
  // Otherwise a device that starts over would send again what was already deleted.
  if (video && attempt.practised_at < videoLimit(now)) throw forbidden("That video is too old to be kept.", "video_expired");
  const size = Number(request.headers.get("content-length") ?? "0");
  if (!request.body || size <= 0) throw badRequest("The recording is empty.");
  if (size > (video ? MAX_VIDEO_BYTES : MAX_BYTES)) throw new HttpError(413, "too_large", "The recording is too long.");
  const stored = await bucket(env).put(key(actor.familyId, attempt.child_id, attempt.id, fileName(name)), request.body, { httpMetadata: { contentType: contentType(name) } });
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
  return new Response(object.body, { headers: { "content-type": contentType(name), "content-length": String(object.size), "cache-control": "private, no-store" } });
}

export async function remove(request: Request, env: Env, ctx: ExecutionContext, now: Date, attemptId: string): Promise<Response> {
  const actor = await authenticate(request, env, now), db = new Database(env.DB);
  require(actor, "recording.delete");
  const id = uuid(attemptId, "The attempt"), rows = await db.recordings(actor.familyId, id);
  await db.deleteRecordings(actor.familyId, id);
  if (rows[0]) await enqueue(env, [{ type: "purge", prefix: `families/${actor.familyId}/${rows[0].child_id}/${id}/` }], ctx);
  return empty();
}

const videoLimit = (now: Date) => new Date(now.getTime() - VIDEO_DAYS * 24 * 3600 * 1000).toISOString();

/** Deletes the camera clips that have been kept long enough. The files go first, so none is left without its row. */
export async function expireVideos(env: Env, now: Date): Promise<number> {
  const db = new Database(env.DB);
  let count = 0;
  for (let round = 0; round < 20; round++) {
    const old = await db.videosBefore(videoLimit(now));
    if (old.length === 0) break;
    await bucket(env).delete(old.map((file) => key(file.family_id, file.child_id, file.attempt_id, file.name)));
    await db.deleteRecordingFiles(old);
    count += old.length;
    if (old.length < 500) break;
  }
  return count;
}
