// Sync: a device sends what changed on it, and gets back what changed elsewhere. The app saves on the device first
// and sends when it is online, so anything may arrive late, twice or out of order (issue #16):
//
// - ids are made on the device, so sending a record again writes the same row, never a second one;
// - an attempt is written once and never changed;
// - for everything else the later change wins, by the time the device made it;
// - every accepted change goes in the change log, which other devices read from where they last stopped.

import { allowed, authenticate, childScope, type Actor } from "./access";
import { Database, type AttemptRow, type ChildRow, type CommentRow, type LessonRow, type TrackRow } from "./db";
import type { Env, Job } from "./env";
import { requireConsent } from "./family";
import { badRequest, day, document, HttpError, instant, isObject, json, number, readJson, text, uuid } from "./http";
import { enqueue } from "./jobs";

const KINDS = ["qaida", "nazra", "hifz"];
const TYPES = ["child", "lesson", "attempt", "track", "comment"] as const;
type Type = (typeof TYPES)[number];

const MAX_CHANGES = 100;
const PAGE = 300;

interface Incoming { type: Type; id: string; changedAt: string; deleted: boolean; data: Record<string, unknown> }
interface Rejected { type: string; id: string; reason: "forbidden" | "invalid" | "stale" | "deleted" | "gone"; message?: string }

/** Why a change was not taken. Carries what the device should be sent instead, if anything. */
class Refused extends Error {
  constructor(readonly reason: Rejected["reason"], message?: string, readonly correct?: { type: Type; id: string }) {
    super(message);
  }
}

export async function sync(request: Request, env: Env, ctx: ExecutionContext, now: Date): Promise<Response> {
  const actor = await authenticate(request, env, now), db = new Database(env.DB);
  const body = await readJson(request, 2 * 1024 * 1024);
  const cursor = body.cursor === undefined ? 0 : number(body.cursor, "The cursor", 0, Number.MAX_SAFE_INTEGER);
  const sent = body.changes === undefined ? [] : body.changes;
  if (!Array.isArray(sent) || sent.length > MAX_CHANGES) throw badRequest(`Send at most ${MAX_CHANGES} changes at a time.`);
  if (actor.kind === "parent") await requireConsent(db, actor.familyId);

  const applied = await apply(db, actor, sent, now);
  await enqueue(env, applied.jobs, ctx);
  // A device starting again (new, restored, or having lost its data) asks for everything, its own changes included.
  const pulled = await pull(db, actor, cursor, applied.corrections, body.full === true);
  const family = await db.family(actor.familyId);
  return json({ cursor: pulled.cursor, more: pulled.more, changes: pulled.changes, rejected: applied.rejected, family: { recordings: !!family?.recordings, videos: !!family?.videos } });
}

// MARK: Taking a device's changes

function parse(raw: unknown, now: Date): Incoming {
  if (!isObject(raw)) throw new Refused("invalid", "A change must be an object.");
  const type = raw.type as Type;
  if (!TYPES.includes(type)) throw new Refused("invalid", "Unknown kind of record.");
  let id: string;
  if (type === "track") {
    // A track's id is its child and its kind of practice.
    const [child, kind] = String(raw.id ?? "").split(":");
    if (!KINDS.includes(kind ?? "")) throw new Refused("invalid", "Unknown kind of practice.");
    id = `${uuid(child, "The child")}:${kind}`;
  } else {
    id = uuid(raw.id);
  }
  return { type, id, changedAt: instant(raw.changedAt, "The time of the change", now), deleted: raw.deleted === true, data: isObject(raw.data) ? raw.data : {} };
}

/** What a child's profile may hold, so nothing else is stored about a child. */
function childProfile(data: Record<string, unknown>) {
  const stages = Array.isArray(data.stages) ? data.stages.filter((stage) => KINDS.includes(stage as string)) : undefined;
  return {
    name: text(data.name, "The child's name", 80),
    age: data.age === undefined || data.age === null ? undefined : Math.round(number(data.age, "The age", 1, 120)),
    relation: data.relation === "son" || data.relation === "daughter" ? data.relation : undefined,
    stage: KINDS.includes(data.stage as string) ? data.stage : undefined,
    stages: stages && stages.length > 0 ? stages : undefined,
  };
}

async function apply(db: Database, actor: Actor, sent: unknown[], now: Date) {
  const rejected: Rejected[] = [], corrections: { type: Type; id: string }[] = [], jobs: Job[] = [];
  const at = now.toISOString(), family = actor.familyId;

  const incoming: Incoming[] = [];
  for (const raw of sent) {
    try {
      incoming.push(parse(raw, now));
    } catch (error) {
      const failed = isObject(raw) ? raw : {};
      rejected.push({ type: String(failed.type ?? ""), id: String(failed.id ?? ""), reason: "invalid", message: error instanceof Error ? error.message : undefined });
    }
  }
  // Children before their lessons, lessons before their attempts, attempts before the comments on them.
  incoming.sort((a, b) => TYPES.indexOf(a.type) - TYPES.indexOf(b.type));
  if (incoming.length === 0) return { rejected, corrections, jobs };

  // What is there now, read once for the whole request.
  const ids = (type: Type) => incoming.filter((change) => change.type === type).map((change) => change.id);
  const reference = (type: Type, field: string) =>
    incoming.filter((change) => change.type === type && !change.deleted && typeof change.data[field] === "string").map((change) => String(change.data[field]).toLowerCase());
  const [childStates, lessonRows, attemptRows, trackRows, commentRows, otherChildren] = await Promise.all([
    db.childStates(family),
    db.lookup<LessonRow>("lessons", [...ids("lesson"), ...reference("attempt", "lessonId")]),
    db.lookup<AttemptRow>("attempts", [...ids("attempt"), ...reference("comment", "attemptId")]),
    db.lookup<TrackRow>("tracks", ids("track")),
    db.lookup<CommentRow>("comments", ids("comment")),
    db.lookup<ChildRow>("children", ids("child")),
  ]);
  const children = new Map(childStates.map((child) => [child.id, { updated: child.updated_at, deleted: !!child.deleted_at }]));
  const foreign = new Set([...lessonRows, ...attemptRows, ...trackRows, ...commentRows, ...otherChildren].filter((row) => row.family_id !== family).map((row) => row.id));
  const mine = <T extends { id: string; family_id: string }>(rows: T[]) => new Map(rows.filter((row) => row.family_id === family).map((row) => [row.id, row]));
  const lessons = new Map([...mine(lessonRows)].map(([id, row]) => [id, { child: row.child_id, kind: row.kind, quick: !!row.quick, updated: row.updated_at, deleted: !!row.deleted_at }]));
  const attempts = new Map([...mine(attemptRows)].map(([id, row]) => [id, { child: row.child_id, lesson: row.lesson_id, kind: row.kind, day: row.day, deleted: !!row.deleted_at }]));
  const tracks = mine(trackRows), comments = mine(commentRows);
  const goingLessons = incoming.filter((change) => change.type === "lesson" && change.deleted && lessons.has(change.id)).map((change) => change.id);
  const goingAttempts = await db.attemptsOfLessons(family, goingLessons);

  const groups: D1PreparedStatement[][] = [];
  const refresh = new Set<string>();
  const check = (action: Parameters<typeof allowed>[1], child?: string) => {
    if (!allowed(actor, action, child)) throw new Refused("forbidden");
  };
  /** The later change wins. One made before what is kept is dropped, and the device is sent what is kept. */
  const newer = (change: Incoming, kept: string | undefined) => {
    if (kept !== undefined && kept > change.changedAt) throw new Refused("stale", undefined, change);
  };
  const liveChild = (id: string) => {
    const child = children.get(id);
    if (!child) throw new Refused("gone", "That child is not in the family.");
    if (child.deleted) throw new Refused("gone", "That child was removed.", { type: "child", id });
  };
  const log = (child: string, change: Incoming, op: "put" | "delete") => db.logChange(family, child, change.type, change.id, op, actor.tag, at);

  for (const change of incoming) {
    try {
      // An id that another family already uses is never theirs to write, and nothing is said about why.
      if (foreign.has(change.id)) throw new Refused("forbidden");
      const { id, data } = change;

      switch (change.type) {
        case "child": {
          check("child.write");
          const kept = children.get(id);
          if (change.deleted) {
            if (!kept || kept.deleted) break;
            groups.push([...db.deleteChild(family, id, at), log(id, change, "delete")]);
            jobs.push({ type: "purge", prefix: `families/${family}/${id}/` });
            kept.deleted = true;
            break;
          }
          if (kept?.deleted) throw new Refused("deleted", undefined, change);
          newer(change, kept?.updated);
          const profile = childProfile(data);
          groups.push([db.putChild(family, id, profile.name, JSON.stringify(profile), change.changedAt), log(id, change, "put")]);
          children.set(id, { updated: change.changedAt, deleted: false });
          break;
        }

        case "lesson": {
          const kept = lessons.get(id);
          if (change.deleted) {
            check("lesson.write");
            if (!kept || kept.deleted) break;
            const gone = goingAttempts.filter((attempt) => attempt.lesson_id === id);
            const days = new Map(gone.map((attempt) => [`${attempt.day}:${attempt.kind}`, attempt]));
            groups.push([...db.deleteLesson(family, id, at), log(kept.child, change, "delete"),
              ...[...days.values()].flatMap((attempt) => db.summarise(family, attempt.child_id, attempt.day, attempt.kind, at))]);
            for (const attempt of gone) {
              jobs.push({ type: "purge", prefix: `families/${family}/${attempt.child_id}/${attempt.id}/` });
              attempts.delete(attempt.id);
            }
            kept.deleted = true;
            refresh.add(kept.child);
            break;
          }
          const child = uuid(data.childId, "The child"), quick = data.quick === true;
          liveChild(child);
          // A child's device may add a practice the child chose; the lessons a parent planned are the parent's.
          if (!(quick && allowed(actor, "lesson.quick", child) && (!kept || kept.quick))) check("lesson.write", child);
          if (kept?.deleted) throw new Refused("deleted", undefined, change);
          if (kept && kept.child !== child) throw new Refused("invalid", "A lesson stays with its child.");
          newer(change, kept?.updated);
          if (!KINDS.includes(data.kind as string)) throw new Refused("invalid", "Unknown kind of practice.");
          const kind = kept?.kind ?? String(data.kind);
          const dueTime = data.due === undefined || data.due === null ? null : Date.parse(String(data.due));
          if (dueTime !== null && Number.isNaN(dueTime)) throw new Refused("invalid", "The lesson's day is not a valid time.");
          const due = dueTime === null ? null : new Date(dueTime).toISOString();
          groups.push([db.putLesson(family, { id, childId: child, kind, due, quick, plan: document(data.plan, "The lesson", 64 * 1024) }, change.changedAt), log(child, change, "put")]);
          lessons.set(id, { child, kind, quick, updated: change.changedAt, deleted: false });
          if (actor.kind === "parent") refresh.add(child);
          break;
        }

        case "attempt": {
          const kept = attempts.get(id);
          if (change.deleted) {
            check("attempt.delete");
            if (!kept || kept.deleted) break;
            groups.push([...db.deleteAttempt(family, id, at), log(kept.child, change, "delete"), ...db.summarise(family, kept.child, kept.day, kept.kind, at)]);
            jobs.push({ type: "purge", prefix: `families/${family}/${kept.child}/${id}/` });
            kept.deleted = true;
            refresh.add(kept.child);
            break;
          }
          if (kept?.deleted) throw new Refused("deleted", undefined, change);
          const lessonId = uuid(data.lessonId, "The lesson"), lesson = lessons.get(lessonId);
          if (!lesson || lesson.deleted) throw new Refused("gone", "That lesson was deleted.", lesson ? { type: "lesson", id: lessonId } : undefined);
          check("attempt.add", lesson.child);
          // Written once: the same attempt sent again changes nothing.
          if (kept) break;
          const missed = Array.isArray(data.missed) ? data.missed.filter((item) => typeof item === "string" && item.length <= 40).slice(0, 500) : [];
          const attempt = {
            id, childId: lesson.child, lessonId, kind: lesson.kind, part: data.part === "missed" ? "missed" : "full",
            practisedAt: instant(data.practisedAt, "The time of the attempt", now), day: day(data.day, "The day of the attempt"),
            seconds: number(data.seconds, "The time taken", 0, 86400), score: number(data.score, "The score", 0, 1), passed: data.passed === true,
            right: Math.round(number(data.right ?? 0, "The number right", 0, 100000)), total: Math.round(number(data.total ?? 0, "The number of items", 0, 100000)),
            missed: JSON.stringify(missed), result: document(data.result, "The result", 256 * 1024),
          };
          groups.push([db.insertAttempt(family, attempt, actor.tag, at), log(lesson.child, change, "put"), ...db.summarise(family, lesson.child, attempt.day, lesson.kind, at)]);
          attempts.set(id, { child: lesson.child, lesson: lessonId, kind: lesson.kind, day: attempt.day, deleted: false });
          // Parents hear about a lesson their child finished, not about a quick practice.
          if (!lesson.quick) jobs.push({ type: "attempt", familyId: family, childId: lesson.child, attemptId: id, actor: actor.tag });
          break;
        }

        case "track": {
          const [child = "", kind = ""] = id.split(":");
          if (change.deleted) break; // A track goes with its child.
          liveChild(child);
          const kept = tracks.get(id);
          if (!isObject(data.track)) throw new Refused("invalid", "The track is missing.");
          let track = data.track;
          if (actor.kind === "device") {
            // The child's device says which page is open, and nothing else about where the child is.
            if (!allowed(actor, "track.page", child) || kind !== "qaida") throw new Refused("forbidden");
            const page = typeof track.page === "number" ? Math.round(number(track.page, "The page", 0, 1000)) : undefined;
            track = { ...(kept ? (JSON.parse(kept.track) as object) : {}), ...(page === undefined ? {} : { page }) };
          } else {
            check("track.write", child);
            newer(change, kept?.updated_at);
          }
          const stored = document(track, "The track", 16 * 1024);
          groups.push([db.putTrack(family, id, child, kind, stored, change.changedAt), log(child, change, "put")]);
          tracks.set(id, { id, family_id: family, child_id: child, kind, track: stored, updated_at: change.changedAt });
          break;
        }

        case "comment": {
          check("comment.write");
          const kept = comments.get(id);
          if (change.deleted) {
            if (!kept || kept.deleted_at) break;
            groups.push([db.deleteComment(family, id, at), log(kept.child_id, change, "delete")]);
            break;
          }
          if (kept?.deleted_at) throw new Refused("deleted", undefined, change);
          newer(change, kept?.updated_at);
          const attemptId = uuid(data.attemptId, "The attempt"), attempt = attempts.get(attemptId);
          if (!attempt || attempt.deleted) throw new Refused("gone", "That attempt was deleted.");
          if (actor.kind !== "parent") throw new Refused("forbidden");
          groups.push([db.putComment(family, { id, childId: attempt.child, attemptId, authorId: actor.accountId, body: text(data.body, "The comment", 1000) }, change.changedAt),
            log(attempt.child, change, "put")]);
          if (!kept) jobs.push({ type: "comment", familyId: family, childId: attempt.child, commentId: id });
          break;
        }
      }
    } catch (error) {
      if (!(error instanceof Refused) && !(error instanceof HttpError)) throw error;
      const reason = error instanceof Refused ? error.reason : "invalid";
      rejected.push({ type: change.type, id: change.id, reason, message: error.message || undefined });
      // The device is sent what is kept instead, so that it stops holding something the server will not take.
      if (error instanceof Refused && error.correct) corrections.push({ type: error.correct.type, id: error.correct.id });
      else if (["forbidden", "stale", "deleted"].includes(reason) && !foreign.has(change.id)) corrections.push({ type: change.type, id: change.id });
    }
  }

  await db.write(groups);
  // The child's devices fetch what a parent changed without waiting to be opened.
  for (const childId of refresh) jobs.push({ type: "refresh", familyId: family, childId, actor: actor.tag });
  return { rejected, corrections, jobs };
}

// MARK: Sending a device what changed elsewhere

async function pull(db: Database, actor: Actor, cursor: number, corrections: { type: Type; id: string }[], full: boolean) {
  const scope = childScope(actor), family = actor.familyId;
  // Otherwise what the caller itself sent is left out: it has it.
  const { changes: rows, end } = await db.changesSince(family, scope, cursor, full ? "" : actor.tag, PAGE + 1);
  const more = rows.length > PAGE, page = rows.slice(0, PAGE);

  // Only where each record stands now matters, not every step on the way.
  const wanted = new Map<string, { type: Type; id: string }>();
  for (const row of page) wanted.set(`${row.kind}:${row.record_id}`, { type: row.kind as Type, id: row.record_id });
  for (const correction of corrections) wanted.set(`${correction.type}:${correction.id}`, correction);
  const ids = (type: Type) => [...wanted.values()].filter((item) => item.type === type).map((item) => item.id);

  const [children, lessons, attempts, tracks, comments] = await Promise.all([
    db.childrenByIds(family, ids("child")), db.lessonsByIds(family, ids("lesson")), db.attemptsByIds(family, ids("attempt")),
    db.tracksByIds(family, ids("track")), db.commentsByIds(family, ids("comment"))]);

  const found = new Map<string, unknown>();
  const put = (type: Type, id: string, child: string, deletedAt: string | null, changedAt: string, data: unknown) => {
    // A device is sent nothing about another child, whatever it asked about.
    if (scope !== null && child !== scope) return;
    found.set(`${type}:${id}`, deletedAt ? { type, id, deleted: true } : { type, id, changedAt, data });
  };
  for (const row of children) put("child", row.id, row.id, row.deleted_at, row.updated_at, JSON.parse(row.profile));
  for (const row of lessons) put("lesson", row.id, row.child_id, row.deleted_at, row.updated_at, { childId: row.child_id, kind: row.kind, due: row.due_at, quick: !!row.quick, plan: JSON.parse(row.plan) });
  for (const row of attempts) {
    put("attempt", row.id, row.child_id, row.deleted_at, row.practised_at, {
      lessonId: row.lesson_id, childId: row.child_id, kind: row.kind, part: row.part, practisedAt: row.practised_at, day: row.day, seconds: row.seconds,
      score: row.score, passed: !!row.passed, right: row.right_count, total: row.total_count, missed: JSON.parse(row.missed), result: JSON.parse(row.result),
    });
  }
  for (const row of tracks) put("track", row.id, row.child_id, null, row.updated_at, { childId: row.child_id, kind: row.kind, track: JSON.parse(row.track) });
  for (const row of comments) put("comment", row.id, row.child_id, row.deleted_at, row.updated_at, { attemptId: row.attempt_id, childId: row.child_id, body: row.body, authorId: row.author_id, createdAt: row.created_at });

  const changes: unknown[] = [];
  for (const type of TYPES) {
    for (const item of wanted.values()) {
      if (item.type !== type) continue;
      // A record in the log that is no longer kept went with its child or its lesson.
      changes.push(found.get(`${type}:${item.id}`) ?? { type, id: item.id, deleted: true });
    }
  }
  return { cursor: more ? page[page.length - 1]!.seq : Math.max(end, cursor), more, changes };
}
