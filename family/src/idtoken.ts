// Sign in with Apple and with Google: the app gets a signed token from Apple or Google, and this checks it.

import { createLocalJWKSet, createRemoteJWKSet, jwtVerify, type JWTPayload, type JWTVerifyGetKey } from "jose";
import { sha256 } from "./crypto";
import type { Env } from "./env";
import { badRequest, HttpError } from "./http";

const apple = createRemoteJWKSet(new URL("https://appleid.apple.com/auth/keys"));
const google = createRemoteJWKSet(new URL("https://www.googleapis.com/oauth2/v3/certs"));

export interface Identity {
  provider: "apple" | "google" | "email";
  subject: string;
  /** Only an address the provider has checked; Apple may give a private relay address. */
  email: string | null;
  name: string | null;
}

function keys(env: Env, remote: JWTVerifyGetKey): JWTVerifyGetKey {
  return env.ENVIRONMENT === "test" && env.TEST_JWKS ? createLocalJWKSet(JSON.parse(env.TEST_JWKS)) : remote;
}

async function verify(token: unknown, getKey: JWTVerifyGetKey, issuer: string[], audience: string[]): Promise<JWTPayload> {
  if (typeof token !== "string" || token.length > 8192) throw badRequest("The sign-in token is missing.");
  try {
    return (await jwtVerify(token, getKey, { issuer, audience, algorithms: ["RS256", "ES256"] })).payload;
  } catch {
    throw new HttpError(401, "invalid_token", "That sign-in could not be checked. Try again.");
  }
}

const truthy = (value: unknown) => value === true || value === "true";

export async function verifyApple(env: Env, token: unknown, nonce: unknown): Promise<Identity> {
  const payload = await verify(token, keys(env, apple), ["https://appleid.apple.com"], [env.APPLE_BUNDLE_ID]);
  // The app makes a random nonce and sends its hash to Apple, so a token made for another sign-in cannot be used again here.
  if (typeof nonce !== "string" || payload.nonce !== (await sha256(nonce))) throw new HttpError(401, "invalid_token", "That sign-in could not be checked. Try again.");
  const email = typeof payload.email === "string" && truthy(payload.email_verified) ? payload.email.toLowerCase() : null;
  return { provider: "apple", subject: String(payload.sub), email, name: null };
}

export async function verifyGoogle(env: Env, token: unknown): Promise<Identity> {
  const audience = env.GOOGLE_CLIENT_IDS.split(",").map((id) => id.trim()).filter(Boolean);
  if (audience.length === 0) throw new HttpError(503, "not_configured", "Sign in with Google is not available.");
  const payload = await verify(token, keys(env, google), ["https://accounts.google.com", "accounts.google.com"], audience);
  const email = typeof payload.email === "string" && truthy(payload.email_verified) ? payload.email.toLowerCase() : null;
  return { provider: "google", subject: String(payload.sub), email, name: typeof payload.name === "string" ? payload.name.slice(0, 80) : null };
}
