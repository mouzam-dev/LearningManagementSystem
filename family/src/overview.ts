// What a parent sees first: who practised today, scores, what was missed and streaks. It is read from the daily
// summaries and each child's last few attempts, never from the whole history (issue #16).

import { authenticate, childScope, require } from "./access";
import { Database, type DailyRow } from "./db";
import type { Env } from "./env";
import { day, json } from "./http";
import { dayBefore } from "./push";

/** Streaks are counted this far back. */
const STREAK_DAYS = 400;

function total(rows: DailyRow[]) {
  const attempts = rows.reduce((sum, row) => sum + row.attempts, 0);
  return {
    attempts,
    seconds: rows.reduce((sum, row) => sum + row.seconds, 0),
    score: attempts === 0 ? null : rows.reduce((sum, row) => sum + row.score_sum, 0) / attempts,
    passed: rows.reduce((sum, row) => sum + row.passed, 0),
  };
}

export async function overview(request: Request, env: Env, now: Date): Promise<Response> {
  const actor = await authenticate(request, env, now), db = new Database(env.DB);
  require(actor, "progress.read");
  // The day is the family's own: the app says which day it is where it is.
  const today = day(new URL(request.url).searchParams.get("day") ?? now.toISOString().slice(0, 10));
  const scope = childScope(actor);
  const [children, rows, devices] = await Promise.all([
    db.children(actor.familyId), db.daily(actor.familyId, dayBefore(today, STREAK_DAYS)), actor.kind === "parent" ? db.devices(actor.familyId) : []]);

  const result = await Promise.all(children.filter((child) => scope === null || child.id === scope).map(async (child) => {
    const mine = rows.filter((row) => row.child_id === child.id && row.day <= today);
    const practised = new Set(mine.map((row) => row.day));
    // Days in a row with practice, up to today, or up to yesterday while today has none yet.
    let streak = 0;
    for (let back = practised.has(today) ? 0 : 1; practised.has(dayBefore(today, back)); back++) streak++;
    const recent = await db.recentAttempts(actor.familyId, child.id, 3);
    const missed: { kind: string; item: string }[] = [];
    for (const attempt of recent) {
      for (const item of JSON.parse(attempt.missed) as string[]) {
        if (missed.length < 12 && !missed.some((other) => other.kind === attempt.kind && other.item === item)) missed.push({ kind: attempt.kind, item });
      }
    }
    return {
      id: child.id,
      name: child.name,
      today: { ...total(mine.filter((row) => row.day === today)), kinds: mine.filter((row) => row.day === today).map((row) => row.kind) },
      week: Array.from({ length: 7 }, (_, index) => {
        const date = dayBefore(today, 6 - index);
        return { day: date, seconds: mine.filter((row) => row.day === date).reduce((sum, row) => sum + row.seconds, 0) };
      }),
      streak,
      lastPractisedAt: recent[0]?.practised_at ?? null,
      last: recent[0] ? { attemptId: recent[0].id, lessonId: recent[0].lesson_id, kind: recent[0].kind, score: recent[0].score, passed: !!recent[0].passed } : null,
      missed,
      devices: devices.filter((device) => device.child_id === child.id).length,
    };
  }));
  return json({ day: today, children: result });
}
