// Ask AI in Daura. The app sends a question; this asks Claude where in the app it is covered, and sends back ids.
// It holds the key for Claude, keeps the cost within limits, and never writes a question to storage or a log.
import Anthropic from "@anthropic-ai/sdk";
import type { Counter } from "./counter";
import { exists, find, MOST_IN_ALL, type Talk } from "./find";

export { Counter } from "./counter";

interface Env {
  /** From Secrets Store; plain text in tests and in .dev.vars. */
  ANTHROPIC_API_KEY: SecretsStoreSecret | string;
  /** Only in tests: a stand-in for Claude. */
  ANTHROPIC_BASE_URL?: string;
  ENABLED: string;
  MODEL: string;
  DEVICE_LIMIT: string;
  ADDRESS_LIMIT: string;
  TOTAL_LIMIT: string;
  COUNTER: DurableObjectNamespace<Counter>;
}

const LONGEST = 300;
/** Earlier questions that may come with a new one. */
const EARLIER = 2;

const json = (value: unknown, status = 200) =>
  new Response(JSON.stringify(value), { status, headers: { "content-type": "application/json", "cache-control": "no-store" } });
const problem = (status: number, code: string) => json({ error: code }, status);

async function apiKey(env: Env): Promise<string> {
  if (typeof env.ANTHROPIC_API_KEY === "string") return env.ANTHROPIC_API_KEY;
  try {
    return await env.ANTHROPIC_API_KEY.get();
  } catch {
    console.error("The key could not be read from Secrets Store.");
    return "";
  }
}

/** Places the app has, from a list the app sent; null when it is not such a list. */
function known(value: unknown): string[] | null {
  if (value === undefined) return [];
  if (!Array.isArray(value) || value.length > MOST_IN_ALL || !value.every((id) => typeof id === "string")) return null;
  return value.filter(exists);
}

/** What came before the question, checked; null when it is not as the app sends it. */
function talk(body: { earlier?: unknown; shown?: unknown }): Talk | null {
  const shown = known(body.shown), given = body.earlier ?? [];
  if (!shown || !Array.isArray(given) || given.length > EARLIER) return null;
  const earlier = [];
  for (const turn of given) {
    const places = known(turn?.places);
    if (!places || typeof turn?.question !== "string" || !turn.question.trim() || turn.question.length > LONGEST) return null;
    earlier.push({ question: turn.question as string, places });
  }
  return { earlier, shown };
}

async function ask(request: Request, env: Env): Promise<Response> {
  if (env.ENABLED !== "true") return problem(503, "off");
  if (Number(request.headers.get("content-length") ?? 0) > 8000) return problem(413, "too_long");

  let body: { question?: unknown; device?: unknown; earlier?: unknown; shown?: unknown };
  try { body = (await request.json()) ?? {}; } catch { return problem(400, "bad_request"); }
  const question = typeof body.question === "string" ? body.question.trim() : "";
  const device = typeof body.device === "string" ? body.device : "";
  if (!question || !/^[0-9A-Fa-f-]{36}$/.test(device)) return problem(400, "bad_request");
  if (question.length > LONGEST) return problem(413, "too_long");

  const before = talk(body);
  if (!before) return problem(400, "bad_request");

  const key = await apiKey(env);
  if (!key) return problem(503, "off");

  const verdict = await env.COUNTER.get(env.COUNTER.idFromName("all")).take(device.toUpperCase(), request.headers.get("cf-connecting-ip") ?? "",
    { device: Number(env.DEVICE_LIMIT), address: Number(env.ADDRESS_LIMIT), total: Number(env.TOTAL_LIMIT) }, new Date().toISOString().slice(0, 10));
  if (verdict === "total") return problem(503, "busy");
  if (verdict !== "ok") return problem(429, "limit");

  const client = new Anthropic({ apiKey: key, baseURL: env.ANTHROPIC_BASE_URL, timeout: 12_000, maxRetries: 1 });
  try {
    const { places, more, broad, count } = await find(client, env.MODEL, question, before);
    return json({ places, more, broad, count });
  } catch (error) {
    // The kind of failure only: a message could repeat the question.
    console.error("Claude did not reply:", error instanceof Anthropic.APIError ? `${error.name} ${error.status ?? ""}` : (error as Error).name);
    return problem(502, "unavailable");
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const { pathname } = new URL(request.url);
    if (pathname === "/v1/ask") {
      if (request.method !== "POST") return problem(405, "bad_request");
      // Requests are not logged, so a failure nobody expected is logged here.
      return ask(request, env).catch((error) => {
        console.error("unhandled", error instanceof Error ? error.name : "");
        return problem(502, "unavailable");
      });
    }
    if (pathname === "/" || pathname === "/health") return json({ service: "daura-search", on: env.ENABLED === "true" });
    return problem(404, "not_found");
  },
} satisfies ExportedHandler<Env>;
