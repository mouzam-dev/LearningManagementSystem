import { Database } from "./db";
import type { Env } from "./env";
import { HttpError } from "./http";

/** Sends the sign-in code, with Cloudflare's email sending. */
export async function sendCode(env: Env, to: string, code: string): Promise<void> {
  const subject = `${code} is your Daura sign-in code`;
  const text = `Your Daura sign-in code is ${code}.\n\nIt works for 10 minutes. If you did not ask for it, you can ignore this email.`;
  if (env.ENVIRONMENT === "test" && !env.EMAIL) {
    // Tests read the email from here instead of an inbox.
    await new Database(env.DB).setState(`test-mail:${to}`, text, new Date().toISOString());
    return;
  }
  if (!env.EMAIL || !env.EMAIL_FROM) throw new HttpError(503, "not_configured", "Signing in by email is not available.");
  try {
    await env.EMAIL.send({ from: { name: env.EMAIL_FROM_NAME || "Daura", email: env.EMAIL_FROM }, to, subject, text });
  } catch (error) {
    console.error("email failed", error instanceof Error ? error.message : error);
    throw new HttpError(502, "email_failed", "The code could not be sent. Check the address and try again.");
  }
}
