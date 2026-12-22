// What runs on a timer: weekly summaries, clearing expired codes, the daily export, and the database size check.

import { Database, EXPORT_TABLES, type Row } from "./db";
import type { Env } from "./env";
import { HttpError, json, readJson, day as dayField } from "./http";
import { enqueue } from "./jobs";
import { sameText } from "./crypto";
import { expireVideos } from "./recordings";

const ROWS_PER_FILE = 5000;

export async function scheduled(controller: ScheduledController, env: Env): Promise<void> {
  const now = new Date(controller.scheduledTime), db = new Database(env.DB);
  if (controller.cron === "20 2 * * *") {
    await exportAll(env, now);
    await checkSize(env, now);
    return;
  }
  await db.sweep(now);
  // Hourly, and apart from the export, so a failure of one does not stop the other.
  await expireVideos(env, now).catch((error) => console.error("videos not cleared", error));
  // Families whose Sunday evening it is now get their weekly summary.
  const families = await db.familiesInSlot(now.getUTCDay() * 24 + now.getUTCHours());
  await enqueue(env, families.map((family) => ({ type: "weekly" as const, familyId: family.id, at: now.toISOString() })));
}

/**
 * The second backup (issue #16): every table as lines of JSON in R2, under exports/<day>/. D1's own recovery is the
 * first. The manifest is written last, so an export without one did not finish.
 */
export async function exportAll(env: Env, now: Date): Promise<{ day: string; tables: Record<string, number> } | null> {
  if (!env.EXPORTS) {
    console.error("export skipped: no EXPORTS bucket");
    return null;
  }
  const db = new Database(env.DB), day = now.toISOString().slice(0, 10), tables: Record<string, number> = {}, files: string[] = [];
  for (const table of Object.keys(EXPORT_TABLES)) {
    let count = 0;
    for (let part = 0; ; part++) {
      const rows: Row[] = [];
      while (rows.length < ROWS_PER_FILE) {
        const page = await db.page(table, count + rows.length, 500);
        rows.push(...page);
        if (page.length < 500) break;
      }
      if (rows.length === 0 && part > 0) break;
      const name = `exports/${day}/${table}-${String(part).padStart(4, "0")}.ndjson`;
      await env.EXPORTS.put(name, rows.map((row) => JSON.stringify(row)).join("\n"));
      files.push(name);
      count += rows.length;
      if (rows.length < ROWS_PER_FILE) break;
    }
    tables[table] = count;
  }
  await env.EXPORTS.put(`exports/${day}/manifest.json`, JSON.stringify({ day, startedAt: now.toISOString(), finishedAt: new Date().toISOString(), tables, files }));
  await db.setState("last-export", day, now.toISOString());

  // Older exports go after a while.
  const keep = Number(env.EXPORT_KEEP_DAYS) || 30, oldest = new Date(now.getTime() - keep * 24 * 3600 * 1000).toISOString().slice(0, 10);
  const listed = await env.EXPORTS.list({ prefix: "exports/", limit: 1000 });
  const old = listed.objects.map((object) => object.key).filter((key) => (key.split("/")[1] ?? "9") < oldest);
  // A note of a deletion is needed only as long as an export from before it.
  const notes = await env.EXPORTS.list({ prefix: "erasures/", limit: 1000 });
  old.push(...notes.objects.map((object) => object.key).filter((key) => (key.split("/")[1] ?? "9").slice(0, 10) < oldest));
  if (old.length > 0) await env.EXPORTS.delete(old);
  return { day, tables };
}

interface Erasure { at: string; familyId?: string; wholeFamily?: boolean; accountId?: string }

/**
 * Notes a deletion beside the exports. An export from before it still holds the data until it expires; putting
 * that export back must not bring the data back, so `restore` deletes again whatever is noted here.
 */
export async function noteErasure(env: Env, erased: Omit<Erasure, "at">, now: Date): Promise<void> {
  if (!env.EXPORTS) return;
  const note: Erasure = { at: now.toISOString(), ...erased };
  await env.EXPORTS.put(`erasures/${note.at}-${crypto.randomUUID()}.json`, JSON.stringify(note));
}

/** Puts an export back into an empty database. Refuses when anything is there, so it cannot overwrite a family. */
export async function restore(env: Env, day: string): Promise<Record<string, number>> {
  if (!env.EXPORTS) throw new HttpError(503, "not_configured", "There is no EXPORTS bucket.");
  const db = new Database(env.DB), counts = await db.counts();
  if (Object.values(counts).some((count) => count > 0)) throw new HttpError(409, "not_empty", "The database is not empty. Restore into a new one.");
  const manifest = await env.EXPORTS.get(`exports/${day}/manifest.json`);
  if (!manifest) throw new HttpError(404, "not_found", "There is no finished export for that day.");
  const { files, startedAt } = (await manifest.json()) as { files: string[]; startedAt?: string };
  const restored: Record<string, number> = {};
  for (const file of files) {
    const table = (file.split("/").pop() ?? "").replace(/-\d+\.ndjson$/, "");
    const object = await env.EXPORTS.get(file);
    if (!object) throw new HttpError(500, "export_broken", `The export is missing ${file}.`);
    const rows = (await object.text()).split("\n").filter(Boolean).map((line) => JSON.parse(line) as Row);
    await db.restore(table, rows);
    restored[table] = (restored[table] ?? 0) + rows.length;
  }

  // What was deleted after this export was made is deleted again.
  const since = startedAt ?? `${day}T00:00:00.000Z`;
  let erased = 0;
  for (let cursor: string | undefined; ; ) {
    const notes = await env.EXPORTS.list({ prefix: "erasures/", cursor });
    for (const object of notes.objects) {
      const note = (await (await env.EXPORTS.get(object.key))?.json()) as Erasure | undefined;
      if (!note || note.at <= since) continue;
      if (note.familyId) await db.eraseFamily(note.familyId, crypto.randomUUID(), note.at);
      if (note.familyId && note.wholeFamily) await db.deleteFamily(note.familyId);
      if (note.accountId) await db.deleteAccount(note.accountId);
      erased++;
    }
    if (!notes.truncated) break;
    cursor = notes.cursor;
  }
  restored.erasedAgain = erased;
  return restored;
}

/** Warns once a day while the database is at or over the size that calls for stage 2. */
export async function checkSize(env: Env, now: Date): Promise<{ bytes: number; warned: boolean }> {
  const db = new Database(env.DB), bytes = await db.size(), limit = Number(env.SIZE_ALERT_BYTES) || 4_000_000_000;
  const day = now.toISOString().slice(0, 10);
  await db.setState("size-bytes", String(bytes), now.toISOString());
  if (bytes < limit || (await db.state("size-alert")) === day) return { bytes, warned: false };
  await db.setState("size-alert", day, now.toISOString());
  const message = `Daura family database is ${(bytes / 1e9).toFixed(2)} GB, at or over the ${(limit / 1e9).toFixed(1)} GB mark. Plan stage 2 (issue #16): D1 stops at 10 GB.`;
  console.error(message);
  if (env.ALERT_WEBHOOK) {
    await fetch(env.ALERT_WEBHOOK, { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ text: message, content: message }) })
      .catch((error) => console.error("size alert not delivered", error));
  }
  return { bytes, warned: true };
}

// MARK: For whoever runs the service

function requireAdmin(request: Request, env: Env): void {
  const given = (request.headers.get("authorization") ?? "").replace(/^Bearer /, "");
  if (!env.ADMIN_TOKEN || !given || !sameText(given, env.ADMIN_TOKEN)) throw new HttpError(404, "not_found", "Not found.");
}

export async function status(request: Request, env: Env): Promise<Response> {
  requireAdmin(request, env);
  const db = new Database(env.DB);
  return json({ bytes: await db.size(), alertAt: Number(env.SIZE_ALERT_BYTES), lastExport: await db.state("last-export"), lastSizeAlert: await db.state("size-alert"), rows: await db.counts() });
}

export async function exportNow(request: Request, env: Env, now: Date): Promise<Response> {
  requireAdmin(request, env);
  return json({ export: await exportAll(env, now), size: await checkSize(env, now) });
}

export async function restoreNow(request: Request, env: Env): Promise<Response> {
  requireAdmin(request, env);
  const body = await readJson(request);
  return json({ restored: await restore(env, dayField(body.day)) });
}
