import { DurableObject } from "cloudflare:workers";

export type Limits = { device: number; address: number; total: number };
export type Verdict = "ok" | "device" | "address" | "total";

/**
 * Counts the day's questions. One object for the whole app, so that the daily total is exact.
 * It keeps no question, and neither a device's number nor an address: only a scramble of each, with a new secret every
 * day, and all of it is deleted when the next day starts.
 */
export class Counter extends DurableObject {
  constructor(ctx: DurableObjectState, env: unknown) {
    super(ctx, env as never);
    ctx.storage.sql.exec("CREATE TABLE IF NOT EXISTS hits (name TEXT PRIMARY KEY, n INTEGER NOT NULL) WITHOUT ROWID");
    ctx.storage.sql.exec("CREATE TABLE IF NOT EXISTS today (day TEXT NOT NULL, secret TEXT NOT NULL)");
  }

  async take(device: string, address: string, limits: Limits, day: string): Promise<Verdict> {
    const sql = this.ctx.storage.sql;
    let today = sql.exec<{ day: string; secret: string }>("SELECT day, secret FROM today").toArray()[0];
    if (!today || today.day !== day) {
      today = { day, secret: crypto.randomUUID() };
      sql.exec("DELETE FROM hits");
      sql.exec("DELETE FROM today");
      sql.exec("INSERT INTO today (day, secret) VALUES (?, ?)", today.day, today.secret);
    }
    const names = {
      device: await scramble(`${today.secret} device ${device}`),
      address: await scramble(`${today.secret} address ${address}`),
      total: "total",
    };
    for (const kind of ["total", "device", "address"] as const) {
      const n = sql.exec<{ n: number }>("SELECT n FROM hits WHERE name = ?", names[kind]).toArray()[0]?.n ?? 0;
      if (n >= limits[kind]) return kind;
    }
    for (const name of Object.values(names))
      sql.exec("INSERT INTO hits (name, n) VALUES (?, 1) ON CONFLICT (name) DO UPDATE SET n = n + 1", name);
    return "ok";
  }
}

async function scramble(text: string): Promise<string> {
  const hash = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(hash)].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}
