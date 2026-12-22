// Every query the service runs is in this file, so the database can change without touching anything else
// (issue #16). The SQL is plain: no SQLite functions, times passed in as text, ON CONFLICT for upserts.
// For Postgres, ?N placeholders become $N.

export type Row = Record<string, unknown>;
type Statement = D1PreparedStatement;

export interface AccountRow { id: string; email: string | null; name: string | null; notify_lessons: number; notify_weekly: number; created_at: string }
export interface FamilyRow { id: string; owner_id: string; consent_at: string | null; consent_version: string | null; recordings: number; videos: number; time_zone: string | null; weekly_slot: number | null; created_at: string }
export interface ChildRow { id: string; family_id: string; name: string; profile: string; updated_at: string; deleted_at: string | null }
export interface DeviceRow { id: string; family_id: string; child_id: string; name: string; platform: string | null; created_at: string; last_seen_at: string; revoked_at: string | null }
export interface LessonRow { id: string; family_id: string; child_id: string; kind: string; due_at: string | null; quick: number; plan: string; updated_at: string; deleted_at: string | null }
export interface AttemptRow { id: string; family_id: string; child_id: string; lesson_id: string; kind: string; part: string; practised_at: string; day: string; seconds: number; score: number; passed: number; right_count: number; total_count: number; missed: string; result: string; deleted_at: string | null }
export interface TrackRow { id: string; family_id: string; child_id: string; kind: string; track: string; updated_at: string }
export interface CommentRow { id: string; family_id: string; child_id: string; attempt_id: string; author_id: string; body: string; created_at: string; updated_at: string; deleted_at: string | null }
export interface ChangeRow { seq: number; child_id: string; kind: string; record_id: string; op: string }
export interface DailyRow { child_id: string; day: string; kind: string; attempts: number; seconds: number; score_sum: number; passed: number }
export interface PushTokenRow { token: string; account_id: string | null; session_id: string | null; device_id: string | null; environment: string; provider: string }

/** The tables of a family's data, for exports, restores and "delete my family's data". */
export const FAMILY_TABLES = ["children", "devices", "pairings", "invites", "lessons", "attempts", "tracks", "comments", "recordings", "changes", "daily", "push_tokens"] as const;
/** Every table, with the columns that order it, for the daily export. */
export const EXPORT_TABLES: Record<string, string> = {
  accounts: "id", identities: "provider, subject", families: "id", members: "family_id, account_id", children: "id",
  devices: "id", lessons: "id", attempts: "id", tracks: "id", comments: "id", recordings: "attempt_id, name",
  changes: "seq", daily: "child_id, day, kind", erasures: "id",
};

/** IN lists stay well under D1's limit of 100 values in one query. */
function chunks<T>(items: T[], size = 80): T[][] {
  const parts: T[][] = [];
  for (let index = 0; index < items.length; index += size) parts.push(items.slice(index, index + size));
  return parts;
}

const marks = (count: number, from = 1) => Array.from({ length: count }, (_, index) => `?${index + from}`).join(", ");

export class Database {
  constructor(private readonly d1: D1Database) {}

  private q(sql: string, ...values: unknown[]): Statement {
    return this.d1.prepare(sql).bind(...values);
  }

  private async first<T>(sql: string, ...values: unknown[]): Promise<T | null> {
    return (await this.q(sql, ...values).first<T>()) ?? null;
  }

  private async all<T>(sql: string, ...values: unknown[]): Promise<T[]> {
    return (await this.q(sql, ...values).all<T>()).results;
  }

  /** Runs statements together, a hundred at a time. A group is never split, so one change is written whole. */
  async write(groups: Statement[][]): Promise<void> {
    let batch: Statement[] = [];
    for (const group of groups) {
      if (batch.length > 0 && batch.length + group.length > 90) {
        await this.d1.batch(batch);
        batch = [];
      }
      batch.push(...group);
    }
    if (batch.length > 0) await this.d1.batch(batch);
  }

  // MARK: Accounts and sign-in

  accountByIdentity(provider: string, subject: string) {
    return this.first<AccountRow>(
      "SELECT a.* FROM accounts a JOIN identities i ON i.account_id = a.id WHERE i.provider = ?1 AND i.subject = ?2", provider, subject);
  }

  accountByEmail(email: string) {
    return this.first<AccountRow>("SELECT * FROM accounts WHERE email = ?1", email);
  }

  account(id: string) {
    return this.first<AccountRow>("SELECT * FROM accounts WHERE id = ?1", id);
  }

  async createAccount(id: string, email: string | null, name: string | null, now: string) {
    await this.q("INSERT INTO accounts (id, email, name, created_at, updated_at) VALUES (?1, ?2, ?3, ?4, ?4)", id, email, name, now).run();
  }

  async linkIdentity(provider: string, subject: string, accountId: string, now: string) {
    await this.q("INSERT INTO identities (provider, subject, account_id, created_at) VALUES (?1, ?2, ?3, ?4) ON CONFLICT (provider, subject) DO NOTHING",
      provider, subject, accountId, now).run();
  }

  async updateAccount(id: string, fields: { name?: string | null; email?: string | null; notifyLessons?: boolean; notifyWeekly?: boolean }, now: string) {
    await this.q(
      `UPDATE accounts SET name = COALESCE(?2, name), email = COALESCE(?3, email),
         notify_lessons = COALESCE(?4, notify_lessons), notify_weekly = COALESCE(?5, notify_weekly), updated_at = ?6 WHERE id = ?1`,
      id, fields.name ?? null, fields.email ?? null,
      fields.notifyLessons === undefined ? null : Number(fields.notifyLessons),
      fields.notifyWeekly === undefined ? null : Number(fields.notifyWeekly), now).run();
  }

  async createSession(id: string, accountId: string, tokenHash: string, deviceName: string | null, now: string, expires: string) {
    await this.q("INSERT INTO sessions (id, account_id, token_hash, device_name, created_at, last_seen_at, expires_at) VALUES (?1, ?2, ?3, ?4, ?5, ?5, ?6)",
      id, accountId, tokenHash, deviceName, now, expires).run();
  }

  sessionByToken(tokenHash: string, now: string) {
    return this.first<{ id: string; account_id: string; last_seen_at: string; family_id: string | null; role: string | null }>(
      `SELECT s.id, s.account_id, s.last_seen_at, m.family_id, m.role FROM sessions s LEFT JOIN members m ON m.account_id = s.account_id
       WHERE s.token_hash = ?1 AND s.expires_at > ?2`, tokenHash, now);
  }

  async touchSession(id: string, now: string, expires: string) {
    await this.q("UPDATE sessions SET last_seen_at = ?2, expires_at = ?3 WHERE id = ?1", id, now, expires).run();
  }

  async deleteSession(id: string) {
    await this.d1.batch([this.q("DELETE FROM push_tokens WHERE session_id = ?1", id), this.q("DELETE FROM sessions WHERE id = ?1", id)]);
  }

  async putEmailCode(email: string, codeHash: string, now: string, expires: string) {
    await this.q(
      `INSERT INTO email_codes (email, code_hash, tries, expires_at, created_at) VALUES (?1, ?2, 0, ?3, ?4)
       ON CONFLICT (email) DO UPDATE SET code_hash = excluded.code_hash, tries = 0, expires_at = excluded.expires_at, created_at = excluded.created_at`,
      email, codeHash, expires, now).run();
  }

  /** Counts the try, then returns the code if it can still be used. */
  async tryEmailCode(email: string, now: string) {
    return this.first<{ code_hash: string; tries: number }>(
      "UPDATE email_codes SET tries = tries + 1 WHERE email = ?1 AND expires_at > ?2 RETURNING code_hash, tries", email, now);
  }

  async deleteEmailCode(email: string) {
    await this.q("DELETE FROM email_codes WHERE email = ?1", email).run();
  }

  /** Counts one more use of something within a window, and returns the count. */
  async hit(name: string, windowSeconds: number, now: Date): Promise<number> {
    const start = now.toISOString(), oldest = new Date(now.getTime() - windowSeconds * 1000).toISOString();
    const row = await this.first<{ hits: number }>(
      `INSERT INTO rate_limits (name, window_start, hits) VALUES (?1, ?2, 1)
       ON CONFLICT (name) DO UPDATE SET
         hits = CASE WHEN rate_limits.window_start < ?3 THEN 1 ELSE rate_limits.hits + 1 END,
         window_start = CASE WHEN rate_limits.window_start < ?3 THEN ?2 ELSE rate_limits.window_start END
       RETURNING hits`, name, start, oldest);
    return row?.hits ?? 1;
  }

  // MARK: Families

  async createFamily(id: string, ownerId: string, now: string) {
    await this.d1.batch([
      this.q("INSERT INTO families (id, owner_id, created_at, updated_at) VALUES (?1, ?2, ?3, ?3)", id, ownerId, now),
      this.q("INSERT INTO members (family_id, account_id, role, created_at) VALUES (?1, ?2, 'owner', ?3)", id, ownerId, now),
    ]);
  }

  family(id: string) {
    return this.first<FamilyRow>("SELECT * FROM families WHERE id = ?1", id);
  }

  members(familyId: string) {
    return this.all<{ account_id: string; role: string; name: string | null; email: string | null; created_at: string }>(
      `SELECT m.account_id, m.role, a.name, a.email, m.created_at FROM members m JOIN accounts a ON a.id = m.account_id
       WHERE m.family_id = ?1 ORDER BY m.created_at`, familyId);
  }

  async updateFamily(id: string, fields: { recordings?: boolean; videos?: boolean; timeZone?: string; weeklySlot?: number; consentVersion?: string }, now: string) {
    await this.q(
      `UPDATE families SET recordings = COALESCE(?2, recordings), time_zone = COALESCE(?3, time_zone), weekly_slot = COALESCE(?4, weekly_slot),
         consent_version = COALESCE(?5, consent_version), consent_at = CASE WHEN ?5 IS NULL THEN consent_at ELSE ?6 END, updated_at = ?6,
         videos = COALESCE(?7, videos)
       WHERE id = ?1`,
      id, fields.recordings === undefined ? null : Number(fields.recordings), fields.timeZone ?? null, fields.weeklySlot ?? null,
      fields.consentVersion ?? null, now, fields.videos === undefined ? null : Number(fields.videos)).run();
  }

  async putInvite(codeHash: string, familyId: string, by: string, now: string, expires: string) {
    await this.q("INSERT INTO invites (code_hash, family_id, created_by, expires_at, created_at) VALUES (?1, ?2, ?3, ?4, ?5)", codeHash, familyId, by, expires, now).run();
  }

  /** A code works once: reading it removes it. */
  takeInvite(codeHash: string, now: string) {
    return this.first<{ family_id: string }>("DELETE FROM invites WHERE code_hash = ?1 AND expires_at > ?2 RETURNING family_id", codeHash, now);
  }

  async countChildren(familyId: string): Promise<number> {
    return (await this.first<{ n: number }>("SELECT COUNT(*) AS n FROM children WHERE family_id = ?1 AND deleted_at IS NULL", familyId))?.n ?? 0;
  }

  async countMembers(familyId: string): Promise<number> {
    return (await this.first<{ n: number }>("SELECT COUNT(*) AS n FROM members WHERE family_id = ?1", familyId))?.n ?? 0;
  }

  /** Moves an account into a family as a second parent. */
  async joinFamily(accountId: string, familyId: string, now: string) {
    await this.d1.batch([
      this.q("DELETE FROM members WHERE account_id = ?1", accountId),
      this.q("INSERT INTO members (family_id, account_id, role, created_at) VALUES (?1, ?2, 'parent', ?3)", familyId, accountId, now),
      this.q("DELETE FROM push_tokens WHERE account_id = ?1", accountId),
    ]);
  }

  async removeMember(familyId: string, accountId: string) {
    await this.d1.batch([
      this.q("DELETE FROM members WHERE family_id = ?1 AND account_id = ?2 AND role <> 'owner'", familyId, accountId),
      this.q("DELETE FROM push_tokens WHERE family_id = ?1 AND account_id = ?2", familyId, accountId),
    ]);
  }

  // MARK: Children and their devices

  children(familyId: string) {
    return this.all<ChildRow>("SELECT * FROM children WHERE family_id = ?1 AND deleted_at IS NULL ORDER BY name", familyId);
  }

  /** Every child ever in the family, with those removed, to judge incoming changes. */
  childStates(familyId: string) {
    return this.all<{ id: string; updated_at: string; deleted_at: string | null }>("SELECT id, updated_at, deleted_at FROM children WHERE family_id = ?1", familyId);
  }

  child(familyId: string, id: string) {
    return this.first<ChildRow>("SELECT * FROM children WHERE family_id = ?1 AND id = ?2 AND deleted_at IS NULL", familyId, id);
  }

  async putPairing(codeHash: string, familyId: string, childId: string, by: string, now: string, expires: string) {
    await this.d1.batch([
      // A new code takes the place of one made before for the same child.
      this.q("DELETE FROM pairings WHERE family_id = ?1 AND child_id = ?2", familyId, childId),
      this.q("INSERT INTO pairings (code_hash, family_id, child_id, created_by, expires_at, created_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
        codeHash, familyId, childId, by, expires, now),
    ]);
  }

  takePairing(codeHash: string, now: string) {
    return this.first<{ family_id: string; child_id: string }>(
      "DELETE FROM pairings WHERE code_hash = ?1 AND expires_at > ?2 RETURNING family_id, child_id", codeHash, now);
  }

  async createDevice(id: string, familyId: string, childId: string, name: string, platform: string | null, keyHash: string, now: string) {
    await this.q("INSERT INTO devices (id, family_id, child_id, name, platform, key_hash, created_at, last_seen_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?7)",
      id, familyId, childId, name, platform, keyHash, now).run();
  }

  devices(familyId: string) {
    return this.all<DeviceRow>(
      "SELECT id, family_id, child_id, name, platform, created_at, last_seen_at, revoked_at FROM devices WHERE family_id = ?1 AND revoked_at IS NULL ORDER BY created_at", familyId);
  }

  deviceByKey(keyHash: string) {
    return this.first<DeviceRow & { child_gone: string | null }>(
      `SELECT d.id, d.family_id, d.child_id, d.name, d.platform, d.created_at, d.last_seen_at, d.revoked_at, c.deleted_at AS child_gone
       FROM devices d JOIN children c ON c.id = d.child_id WHERE d.key_hash = ?1`, keyHash);
  }

  async touchDevice(id: string, now: string) {
    await this.q("UPDATE devices SET last_seen_at = ?2 WHERE id = ?1", id, now).run();
  }

  /** Cancels a device's key. Returns whether there was one to cancel. */
  async revokeDevice(familyId: string, id: string, now: string): Promise<boolean> {
    const results = await this.d1.batch([
      this.q("UPDATE devices SET revoked_at = ?3 WHERE family_id = ?1 AND id = ?2 AND revoked_at IS NULL", familyId, id, now),
      this.q("DELETE FROM push_tokens WHERE family_id = ?1 AND device_id = ?2", familyId, id),
    ]);
    return (results[0]?.meta.changes ?? 0) > 0;
  }

  // MARK: Sync, reading

  private async byIds<T>(table: string, columns: string, familyId: string | null, ids: string[]): Promise<T[]> {
    if (ids.length === 0) return [];
    const statements = chunks([...new Set(ids)]).map((part) =>
      familyId === null
        ? this.q(`SELECT ${columns} FROM ${table} WHERE id IN (${marks(part.length)})`, ...part)
        : this.q(`SELECT ${columns} FROM ${table} WHERE family_id = ?1 AND id IN (${marks(part.length, 2)})`, familyId, ...part));
    return (await this.d1.batch<T>(statements)).flatMap((result) => result.results);
  }

  /**
   * Rows by id in whichever family they are, to judge incoming changes: a row of another family means the id is
   * not this caller's to write. Nothing read this way is sent to a device.
   */
  lookup<T>(table: "children" | "lessons" | "attempts" | "tracks" | "comments", ids: string[]) {
    return this.byIds<T>(table, "*", null, ids);
  }

  childrenByIds(familyId: string, ids: string[]) { return this.byIds<ChildRow>("children", "*", familyId, ids); }
  lessonsByIds(familyId: string, ids: string[]) { return this.byIds<LessonRow>("lessons", "*", familyId, ids); }
  attemptsByIds(familyId: string, ids: string[]) { return this.byIds<AttemptRow>("attempts", "*", familyId, ids); }
  tracksByIds(familyId: string, ids: string[]) { return this.byIds<TrackRow>("tracks", "*", familyId, ids); }
  commentsByIds(familyId: string, ids: string[]) { return this.byIds<CommentRow>("comments", "*", familyId, ids); }

  /** The attempts of some lessons: what goes with a lesson when it is deleted. */
  async attemptsOfLessons(familyId: string, lessonIds: string[]) {
    if (lessonIds.length === 0) return [];
    const statements = chunks(lessonIds).map((part) =>
      this.q(`SELECT id, lesson_id, child_id, day, kind FROM attempts WHERE family_id = ?1 AND lesson_id IN (${marks(part.length, 2)})`, familyId, ...part));
    return (await this.d1.batch<{ id: string; lesson_id: string; child_id: string; day: string; kind: string }>(statements)).flatMap((result) => result.results);
  }

  /** The changes after a place in the log that someone else made, and where the log ends now. */
  async changesSince(familyId: string, childId: string | null, cursor: number, actor: string, limit: number) {
    const [changes, end] = await this.d1.batch<Row>([
      childId === null
        ? this.q("SELECT seq, child_id, kind, record_id, op FROM changes WHERE family_id = ?1 AND seq > ?2 AND actor <> ?3 ORDER BY seq LIMIT ?4", familyId, cursor, actor, limit)
        : this.q("SELECT seq, child_id, kind, record_id, op FROM changes WHERE family_id = ?1 AND seq > ?2 AND actor <> ?3 AND child_id = ?5 ORDER BY seq LIMIT ?4", familyId, cursor, actor, limit, childId),
      this.q("SELECT MAX(seq) AS seq FROM changes WHERE family_id = ?1", familyId),
    ]);
    return { changes: (changes?.results ?? []) as unknown as ChangeRow[], end: Number(end?.results[0]?.seq ?? 0) };
  }

  // MARK: Sync, writing. Each returns statements for `write`, so that one change is written whole.

  logChange(familyId: string, childId: string, kind: string, recordId: string, op: "put" | "delete", actor: string, now: string): Statement {
    return this.q("INSERT INTO changes (family_id, child_id, kind, record_id, op, actor, at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)",
      familyId, childId, kind, recordId, op, actor, now);
  }

  putChild(familyId: string, id: string, name: string, profile: string, at: string): Statement {
    return this.q(
      `INSERT INTO children (id, family_id, name, profile, created_at, updated_at) VALUES (?1, ?2, ?3, ?4, ?5, ?5)
       ON CONFLICT (id) DO UPDATE SET name = excluded.name, profile = excluded.profile, updated_at = excluded.updated_at
       WHERE children.family_id = excluded.family_id AND children.deleted_at IS NULL`, id, familyId, name, profile, at);
  }

  /** Removes a child with everything kept about them. The child's row stays, empty, so that devices learn of it. */
  deleteChild(familyId: string, id: string, at: string): Statement[] {
    const owned = (table: string) => this.q(`DELETE FROM ${table} WHERE family_id = ?1 AND child_id = ?2`, familyId, id);
    return [
      this.q("UPDATE children SET name = '', profile = '{}', updated_at = ?3, deleted_at = ?3 WHERE family_id = ?1 AND id = ?2", familyId, id, at),
      owned("lessons"), owned("attempts"), owned("tracks"), owned("comments"), owned("recordings"), owned("pairings"), owned("changes"),
      this.q("DELETE FROM daily WHERE family_id = ?1 AND child_id = ?2", familyId, id),
      this.q("DELETE FROM push_tokens WHERE family_id = ?1 AND device_id IN (SELECT id FROM devices WHERE family_id = ?1 AND child_id = ?2)", familyId, id),
      this.q("UPDATE devices SET revoked_at = ?3 WHERE family_id = ?1 AND child_id = ?2 AND revoked_at IS NULL", familyId, id, at),
    ];
  }

  putLesson(familyId: string, lesson: { id: string; childId: string; kind: string; due: string | null; quick: boolean; plan: string }, at: string): Statement {
    return this.q(
      `INSERT INTO lessons (id, family_id, child_id, kind, due_at, quick, plan, created_at, updated_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?8)
       ON CONFLICT (id) DO UPDATE SET due_at = excluded.due_at, quick = excluded.quick, plan = excluded.plan, updated_at = excluded.updated_at
       WHERE lessons.family_id = excluded.family_id AND lessons.deleted_at IS NULL`,
      lesson.id, familyId, lesson.childId, lesson.kind, lesson.due, Number(lesson.quick), lesson.plan, at);
  }

  deleteLesson(familyId: string, id: string, at: string): Statement[] {
    return [
      this.q("UPDATE lessons SET plan = '{}', updated_at = ?3, deleted_at = ?3 WHERE family_id = ?1 AND id = ?2", familyId, id, at),
      this.q("DELETE FROM comments WHERE family_id = ?1 AND attempt_id IN (SELECT id FROM attempts WHERE family_id = ?1 AND lesson_id = ?2)", familyId, id),
      this.q("DELETE FROM recordings WHERE family_id = ?1 AND attempt_id IN (SELECT id FROM attempts WHERE family_id = ?1 AND lesson_id = ?2)", familyId, id),
      this.q("DELETE FROM attempts WHERE family_id = ?1 AND lesson_id = ?2", familyId, id),
    ];
  }

  insertAttempt(familyId: string, a: {
    id: string; childId: string; lessonId: string; kind: string; part: string; practisedAt: string; day: string; seconds: number;
    score: number; passed: boolean; right: number; total: number; missed: string; result: string;
  }, actor: string, now: string): Statement {
    return this.q(
      `INSERT INTO attempts (id, family_id, child_id, lesson_id, kind, part, practised_at, day, seconds, score, passed, right_count, total_count, missed, result, actor, created_at)
       VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13, ?14, ?15, ?16, ?17) ON CONFLICT (id) DO NOTHING`,
      a.id, familyId, a.childId, a.lessonId, a.kind, a.part, a.practisedAt, a.day, a.seconds, a.score, Number(a.passed), a.right, a.total, a.missed, a.result, actor, now);
  }

  /** The attempt's row stays, empty, so that a device still holding it cannot send it back. */
  deleteAttempt(familyId: string, id: string, at: string): Statement[] {
    return [
      this.q("UPDATE attempts SET result = '{}', missed = '[]', deleted_at = ?3 WHERE family_id = ?1 AND id = ?2", familyId, id, at),
      this.q("DELETE FROM comments WHERE family_id = ?1 AND attempt_id = ?2", familyId, id),
      this.q("DELETE FROM recordings WHERE family_id = ?1 AND attempt_id = ?2", familyId, id),
    ];
  }

  /** Works out one child's day again from their attempts: the summary parent screens read. */
  summarise(familyId: string, childId: string, day: string, kind: string, now: string): Statement[] {
    return [
      this.q("DELETE FROM daily WHERE child_id = ?1 AND day = ?2 AND kind = ?3", childId, day, kind),
      this.q(
        `INSERT INTO daily (child_id, day, kind, family_id, attempts, seconds, score_sum, passed, updated_at)
         SELECT child_id, day, kind, family_id, COUNT(*), SUM(seconds), SUM(score), SUM(passed), ?5 FROM attempts
         WHERE family_id = ?4 AND child_id = ?1 AND day = ?2 AND kind = ?3 AND deleted_at IS NULL
         GROUP BY child_id, day, kind, family_id`, childId, day, kind, familyId, now),
    ];
  }

  putTrack(familyId: string, id: string, childId: string, kind: string, track: string, at: string): Statement {
    return this.q(
      `INSERT INTO tracks (id, family_id, child_id, kind, track, updated_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6)
       ON CONFLICT (id) DO UPDATE SET track = excluded.track, updated_at = excluded.updated_at WHERE tracks.family_id = excluded.family_id`,
      id, familyId, childId, kind, track, at);
  }

  putComment(familyId: string, c: { id: string; childId: string; attemptId: string; authorId: string; body: string }, at: string): Statement {
    return this.q(
      `INSERT INTO comments (id, family_id, child_id, attempt_id, author_id, body, created_at, updated_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?7)
       ON CONFLICT (id) DO UPDATE SET body = excluded.body, updated_at = excluded.updated_at
       WHERE comments.family_id = excluded.family_id AND comments.deleted_at IS NULL`,
      c.id, familyId, c.childId, c.attemptId, c.authorId, c.body, at);
  }

  deleteComment(familyId: string, id: string, at: string): Statement {
    return this.q("UPDATE comments SET body = '', updated_at = ?3, deleted_at = ?3 WHERE family_id = ?1 AND id = ?2", familyId, id, at);
  }

  // MARK: What parents see

  /** The daily summaries of a family from a day on. */
  daily(familyId: string, from: string) {
    return this.all<DailyRow>("SELECT child_id, day, kind, attempts, seconds, score_sum, passed FROM daily WHERE family_id = ?1 AND day >= ?2 ORDER BY day DESC", familyId, from);
  }

  /** A child's last few attempts, for when they last practised and what they missed. */
  recentAttempts(familyId: string, childId: string, limit: number) {
    return this.all<Pick<AttemptRow, "id" | "lesson_id" | "kind" | "practised_at" | "score" | "passed" | "missed">>(
      `SELECT id, lesson_id, kind, practised_at, score, passed, missed FROM attempts
       WHERE family_id = ?1 AND child_id = ?2 AND deleted_at IS NULL ORDER BY practised_at DESC LIMIT ?3`, familyId, childId, limit);
  }

  attempt(familyId: string, id: string) {
    return this.first<AttemptRow>("SELECT * FROM attempts WHERE family_id = ?1 AND id = ?2 AND deleted_at IS NULL", familyId, id);
  }

  lesson(familyId: string, id: string) {
    return this.first<LessonRow>("SELECT * FROM lessons WHERE family_id = ?1 AND id = ?2 AND deleted_at IS NULL", familyId, id);
  }

  comment(familyId: string, id: string) {
    return this.first<CommentRow>("SELECT * FROM comments WHERE family_id = ?1 AND id = ?2 AND deleted_at IS NULL", familyId, id);
  }

  // MARK: Notifications

  async putPushToken(token: string, owner: { familyId: string; accountId?: string; sessionId?: string; deviceId?: string }, environment: string, now: string,
    provider: "apns" | "fcm" = "apns") {
    await this.q(
      `INSERT INTO push_tokens (token, family_id, account_id, session_id, device_id, environment, updated_at, provider) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)
       ON CONFLICT (token) DO UPDATE SET family_id = excluded.family_id, account_id = excluded.account_id, session_id = excluded.session_id,
         device_id = excluded.device_id, environment = excluded.environment, updated_at = excluded.updated_at, provider = excluded.provider`,
      token, owner.familyId, owner.accountId ?? null, owner.sessionId ?? null, owner.deviceId ?? null, environment, now, provider).run();
  }

  async deletePushToken(token: string) {
    await this.q("DELETE FROM push_tokens WHERE token = ?1", token).run();
  }

  /** The parents' phones, for those who want this kind of alert. */
  parentTokens(familyId: string, wants: "notify_lessons" | "notify_weekly" | null) {
    const filter = wants === null ? "" : ` AND a.${wants} = 1`;
    return this.all<PushTokenRow>(
      `SELECT t.token, t.account_id, t.session_id, t.device_id, t.environment, t.provider FROM push_tokens t JOIN accounts a ON a.id = t.account_id
       WHERE t.family_id = ?1 AND t.account_id IS NOT NULL${filter}`, familyId);
  }

  /** The devices of one child, or of every child. */
  deviceTokens(familyId: string, childId: string | null) {
    return childId === null
      ? this.all<PushTokenRow>("SELECT token, account_id, session_id, device_id, environment, provider FROM push_tokens WHERE family_id = ?1 AND device_id IS NOT NULL", familyId)
      : this.all<PushTokenRow>(
        `SELECT t.token, t.account_id, t.session_id, t.device_id, t.environment, t.provider FROM push_tokens t JOIN devices d ON d.id = t.device_id
         WHERE t.family_id = ?1 AND d.child_id = ?2 AND d.revoked_at IS NULL`, familyId, childId);
  }

  familiesInSlot(slot: number) {
    return this.all<{ id: string }>("SELECT id FROM families WHERE weekly_slot = ?1", slot);
  }

  // MARK: Recordings

  async putRecording(familyId: string, childId: string, attemptId: string, name: string, size: number, now: string) {
    await this.q(
      `INSERT INTO recordings (attempt_id, name, family_id, child_id, size, created_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6)
       ON CONFLICT (attempt_id, name) DO UPDATE SET size = excluded.size`, attemptId, name, familyId, childId, size, now).run();
  }

  recordings(familyId: string, attemptId: string) {
    return this.all<{ name: string; size: number; child_id: string }>(
      "SELECT name, size, child_id FROM recordings WHERE family_id = ?1 AND attempt_id = ?2 ORDER BY name", familyId, attemptId);
  }

  async deleteRecordings(familyId: string, attemptId: string) {
    await this.q("DELETE FROM recordings WHERE family_id = ?1 AND attempt_id = ?2", familyId, attemptId).run();
  }

  /** Camera clips sent before a time, a few hundred at once. */
  videosBefore(before: string) {
    return this.all<{ family_id: string; child_id: string; attempt_id: string; name: string }>(
      "SELECT family_id, child_id, attempt_id, name FROM recordings WHERE created_at < ?1 AND name LIKE '%.mp4' ORDER BY created_at LIMIT 500", before);
  }

  async deleteRecordingFiles(files: { attempt_id: string; name: string }[]) {
    for (const part of chunks(files, 50)) await this.d1.batch(part.map((file) => this.q("DELETE FROM recordings WHERE attempt_id = ?1 AND name = ?2", file.attempt_id, file.name)));
  }

  // MARK: Deleting

  /** Deletes everything kept for a family: children, lessons, results, devices. Its parents stay signed in. */
  async eraseFamily(familyId: string, eraseId: string, now: string) {
    await this.d1.batch([
      ...FAMILY_TABLES.map((table) => this.q(`DELETE FROM ${table} WHERE family_id = ?1`, familyId)),
      this.q("UPDATE families SET recordings = 0, videos = 0, consent_at = NULL, consent_version = NULL, updated_at = ?2 WHERE id = ?1", familyId, now),
      this.q("INSERT INTO erasures (id, family_id, at) VALUES (?1, ?2, ?3)", eraseId, familyId, now),
    ]);
  }

  /** Removes the family itself, once its data is gone. Other parents are left without one, and get a new one when they next sign in. */
  async deleteFamily(familyId: string) {
    await this.d1.batch([
      this.q("DELETE FROM members WHERE family_id = ?1", familyId),
      this.q("DELETE FROM families WHERE id = ?1", familyId),
    ]);
  }

  async deleteAccount(accountId: string) {
    await this.d1.batch([
      this.q("DELETE FROM push_tokens WHERE account_id = ?1", accountId),
      this.q("DELETE FROM sessions WHERE account_id = ?1", accountId),
      this.q("DELETE FROM identities WHERE account_id = ?1", accountId),
      this.q("DELETE FROM members WHERE account_id = ?1", accountId),
      this.q("DELETE FROM accounts WHERE id = ?1", accountId),
    ]);
  }

  // MARK: Housekeeping

  /** Clears codes, sessions and counters that have run out. */
  async sweep(now: Date) {
    const at = now.toISOString(), dayAgo = new Date(now.getTime() - 24 * 3600 * 1000).toISOString();
    await this.d1.batch([
      this.q("DELETE FROM email_codes WHERE expires_at < ?1", at),
      this.q("DELETE FROM pairings WHERE expires_at < ?1", at),
      this.q("DELETE FROM invites WHERE expires_at < ?1", at),
      this.q("DELETE FROM sessions WHERE expires_at < ?1", at),
      this.q("DELETE FROM rate_limits WHERE window_start < ?1", dayAgo),
    ]);
  }

  /** The size of the database in bytes, which D1 reports with every query. */
  async size(): Promise<number> {
    return (await this.q("SELECT 1").run()).meta.size_after ?? 0;
  }

  async state(name: string): Promise<string | null> {
    return (await this.first<{ value: string }>("SELECT value FROM system_state WHERE name = ?1", name))?.value ?? null;
  }

  async setState(name: string, value: string, now: string) {
    await this.q("INSERT INTO system_state (name, value, updated_at) VALUES (?1, ?2, ?3) ON CONFLICT (name) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at",
      name, value, now).run();
  }

  async counts(): Promise<Record<string, number>> {
    const tables = ["accounts", "families", "children", "devices", "lessons", "attempts", "changes"];
    const results = await this.d1.batch<{ n: number }>(tables.map((table) => this.q(`SELECT COUNT(*) AS n FROM ${table}`)));
    return Object.fromEntries(tables.map((table, index) => [table, results[index]?.results[0]?.n ?? 0]));
  }

  /** One page of a table, in the order of its key, for the export. */
  page(table: string, offset: number, limit: number) {
    const order = EXPORT_TABLES[table];
    if (!order) throw new Error(`unknown table ${table}`);
    return this.all<Row>(`SELECT * FROM ${table} ORDER BY ${order} LIMIT ?1 OFFSET ?2`, limit, offset);
  }

  /** Puts exported rows back. Only into a table of the export, with the columns the rows came with. */
  async restore(table: string, rows: Row[]) {
    if (!EXPORT_TABLES[table]) throw new Error(`unknown table ${table}`);
    const statements = rows.map((row) => {
      const columns = Object.keys(row).filter((column) => /^[a-z_]+$/.test(column));
      return this.q(`INSERT INTO ${table} (${columns.join(", ")}) VALUES (${marks(columns.length)})`, ...columns.map((column) => row[column]));
    });
    for (const part of chunks(statements, 50)) await this.d1.batch(part);
  }
}
