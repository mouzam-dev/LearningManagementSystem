// Signing a parent in: with Apple, with Google, or with a code sent by email. Children never sign in;
// their devices are connected by a parent (family.ts).

import { noteErasure } from "./maintenance";
import { authenticate, requireParent, sessionExpiry } from "./access";
import { randomDigits, randomKey, sameText, sha256 } from "./crypto";
import { Database } from "./db";
import { sendCode } from "./email";
import type { Env } from "./env";
import { eraseFamily } from "./family";
import { badRequest, clientAddress, empty, HttpError, json, optionalText, readJson, text } from "./http";
import { verifyApple, verifyGoogle, type Identity } from "./idtoken";

const tooMany = () => new HttpError(429, "too_many", "Too many tries. Wait a while, then try again.");

function emailAddress(value: unknown): string {
  const email = text(value, "The email address", 254, 3).toLowerCase();
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) throw badRequest("That is not an email address.");
  return email;
}

/** Finds the account for a checked identity, or makes one, and starts a session on this device. */
async function signIn(env: Env, identity: Identity, name: string | null, deviceName: string | null, now: Date): Promise<Response> {
  const db = new Database(env.DB), at = now.toISOString();
  let account = await db.accountByIdentity(identity.provider, identity.subject);
  // The same checked email is the same parent, however they sign in.
  if (!account && identity.email) account = await db.accountByEmail(identity.email);
  let created = false;
  if (!account) {
    const id = crypto.randomUUID();
    await db.createAccount(id, identity.email, name ?? identity.name, at);
    await db.createFamily(crypto.randomUUID(), id, at);
    account = (await db.account(id))!;
    created = true;
  } else if ((!account.name && (name ?? identity.name)) || (!account.email && identity.email)) {
    await db.updateAccount(account.id, { name: account.name ? undefined : name ?? identity.name, email: account.email ? undefined : identity.email }, at);
    account = (await db.account(account.id))!;
  }
  await db.linkIdentity(identity.provider, identity.subject, account.id, at);

  const key = randomKey("p");
  await db.createSession(crypto.randomUUID(), account.id, await sha256(key), deviceName, at, sessionExpiry(now));
  return json({ token: key, created, account: { id: account.id, email: account.email, name: account.name } });
}

export async function apple(request: Request, env: Env, now: Date): Promise<Response> {
  const body = await readJson(request);
  const identity = await verifyApple(env, body.identityToken, body.nonce);
  return signIn(env, identity, optionalText(body.name, "The name", 80), optionalText(body.deviceName, "The device name", 80), now);
}

export async function google(request: Request, env: Env, now: Date): Promise<Response> {
  const body = await readJson(request);
  const identity = await verifyGoogle(env, body.idToken);
  return signIn(env, identity, null, optionalText(body.deviceName, "The device name", 80), now);
}

export async function emailStart(request: Request, env: Env, now: Date): Promise<Response> {
  const body = await readJson(request);
  const email = emailAddress(body.email), db = new Database(env.DB);
  if ((await db.hit(`code-to:${email}`, 3600, now)) > 5 || (await db.hit(`code-from:${clientAddress(request)}`, 3600, now)) > 20) throw tooMany();
  const code = randomDigits(6);
  await db.putEmailCode(email, await sha256(`${email}:${code}`), now.toISOString(), new Date(now.getTime() + 10 * 60 * 1000).toISOString());
  await sendCode(env, email, code);
  return empty();
}

export async function emailVerify(request: Request, env: Env, now: Date): Promise<Response> {
  const body = await readJson(request);
  const email = emailAddress(body.email), code = text(body.code, "The code", 12).replace(/\D/g, ""), db = new Database(env.DB);
  if ((await db.hit(`verify-from:${clientAddress(request)}`, 3600, now)) > 40) throw tooMany();
  const wrong = new HttpError(401, "wrong_code", "That code is not right, or it has run out. Ask for a new one.");
  const kept = await db.tryEmailCode(email, now.toISOString());
  if (!kept) throw wrong;
  if (kept.tries > 5) {
    await db.deleteEmailCode(email);
    throw wrong;
  }
  if (!sameText(kept.code_hash, await sha256(`${email}:${code}`))) throw wrong;
  await db.deleteEmailCode(email);
  return signIn(env, { provider: "email", subject: email, email, name: null },
    optionalText(body.name, "The name", 80), optionalText(body.deviceName, "The device name", 80), now);
}

export async function signOut(request: Request, env: Env, now: Date): Promise<Response> {
  const actor = requireParent(await authenticate(request, env, now));
  await new Database(env.DB).deleteSession(actor.sessionId);
  return empty();
}

export async function updateAccount(request: Request, env: Env, now: Date): Promise<Response> {
  const actor = requireParent(await authenticate(request, env, now));
  const body = await readJson(request), db = new Database(env.DB);
  await db.updateAccount(actor.accountId, {
    name: body.name === undefined ? undefined : text(body.name, "The name", 80),
    notifyLessons: typeof body.notifyLessons === "boolean" ? body.notifyLessons : undefined,
    notifyWeekly: typeof body.notifyWeekly === "boolean" ? body.notifyWeekly : undefined,
  }, now.toISOString());
  const account = (await db.account(actor.accountId))!;
  return json({ account: { id: account.id, email: account.email, name: account.name, notifyLessons: !!account.notify_lessons, notifyWeekly: !!account.notify_weekly } });
}

/**
 * Deletes the account (App Store guideline 5.1.1). The parent who made the family takes its data with them;
 * a second parent only leaves.
 */
export async function deleteAccount(request: Request, env: Env, ctx: ExecutionContext, now: Date): Promise<Response> {
  const actor = requireParent(await authenticate(request, env, now));
  const db = new Database(env.DB);
  if (actor.role === "owner") {
    await eraseFamily(env, ctx, actor.familyId, now);
    await db.deleteFamily(actor.familyId);
  }
  await db.deleteAccount(actor.accountId);
  await noteErasure(env, actor.role === "owner" ? { familyId: actor.familyId, wholeFamily: true, accountId: actor.accountId } : { accountId: actor.accountId }, now);
  return empty();
}
