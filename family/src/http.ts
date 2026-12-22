/** An error the app can show: a status, a code it can act on, and a sentence for people. */
export class HttpError extends Error {
  constructor(readonly status: number, readonly code: string, message: string) {
    super(message);
  }
}

export const badRequest = (message: string, code = "invalid") => new HttpError(400, code, message);
export const unauthorized = (code = "unauthorized", message = "Sign in again.") => new HttpError(401, code, message);
export const forbidden = (message = "This is not allowed.", code = "forbidden") => new HttpError(403, code, message);
export const notFound = (message = "Not found.") => new HttpError(404, "not_found", message);

export function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" },
  });
}

export const empty = () => new Response(null, { status: 204 });

export function errorResponse(error: unknown): Response {
  if (error instanceof HttpError) return json({ error: { code: error.code, message: error.message } }, error.status);
  console.error("unhandled", error instanceof Error ? error.stack ?? error.message : error);
  return json({ error: { code: "server_error", message: "Something went wrong. Try again." } }, 500);
}

/** Reads a JSON object, refusing anything larger than the limit. */
export async function readJson(request: Request, limit = 64 * 1024): Promise<Record<string, unknown>> {
  const length = Number(request.headers.get("content-length") ?? "0");
  if (length > limit) throw new HttpError(413, "too_large", "The request is too large.");
  const text = await request.text();
  if (text.length > limit) throw new HttpError(413, "too_large", "The request is too large.");
  let value: unknown;
  try {
    value = text ? JSON.parse(text) : {};
  } catch {
    throw badRequest("The request is not valid JSON.");
  }
  if (!isObject(value)) throw badRequest("The request must be a JSON object.");
  return value;
}

export function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

// Reading fields of a request, each with one clear complaint.

export function text(value: unknown, name: string, max: number, min = 1): string {
  if (typeof value !== "string") throw badRequest(`${name} is missing.`);
  const clean = value.trim();
  if (clean.length < min || clean.length > max) throw badRequest(`${name} must be ${min} to ${max} characters.`);
  return clean;
}

export function optionalText(value: unknown, name: string, max: number): string | null {
  return value === undefined || value === null || value === "" ? null : text(value, name, max);
}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;

/** Ids are made on the devices. iOS writes them in capitals; they are kept in lower case. */
export function uuid(value: unknown, name = "id"): string {
  const id = typeof value === "string" ? value.toLowerCase() : "";
  if (!UUID.test(id)) throw badRequest(`${name} is not a valid id.`);
  return id;
}

/** A time from a device, as UTC with milliseconds so that times compare as text. Never later than now. */
export function instant(value: unknown, name: string, now: Date): string {
  const time = typeof value === "string" ? Date.parse(value) : NaN;
  if (Number.isNaN(time)) throw badRequest(`${name} is not a valid time.`);
  return new Date(Math.min(time, now.getTime())).toISOString();
}

export function day(value: unknown, name = "day"): string {
  if (typeof value !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(value) || Number.isNaN(Date.parse(`${value}T00:00:00Z`))) {
    throw badRequest(`${name} must be a date such as 2026-01-31.`);
  }
  return value;
}

export function number(value: unknown, name: string, min: number, max: number): number {
  if (typeof value !== "number" || !Number.isFinite(value) || value < min || value > max) {
    throw badRequest(`${name} must be a number from ${min} to ${max}.`);
  }
  return value;
}

/** A JSON object kept as the app sent it, within a size. */
export function document(value: unknown, name: string, limit: number): string {
  if (!isObject(value)) throw badRequest(`${name} is missing.`);
  const kept = JSON.stringify(value);
  if (kept.length > limit) throw new HttpError(413, "too_large", `${name} is too large.`);
  return kept;
}

export function clientAddress(request: Request): string {
  return request.headers.get("cf-connecting-ip") ?? "unknown";
}
