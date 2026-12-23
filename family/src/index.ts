// The family API for Daura (issues #15 and #16). The app talks only to this, so what is behind it can change.

import * as auth from "./auth";
import type { Env, Job } from "./env";
import * as family from "./family";
import { errorResponse, HttpError, json } from "./http";
import { consume } from "./jobs";
import * as maintenance from "./maintenance";
import { overview } from "./overview";
import * as push from "./push";
import * as recordings from "./recordings";
import { sync } from "./sync";

async function route(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
  const url = new URL(request.url), now = new Date();
  const path = url.pathname.replace(/\/+$/, "").split("/").slice(1);
  const on = (method: string, ...pattern: string[]) =>
    request.method === method && pattern.length === path.length && pattern.every((part, index) => part === "*" || part === path[index]);

  if (on("GET") || on("GET", "health")) return json({ service: "daura-family", ok: true });

  if (path[0] === "admin") {
    if (on("GET", "admin", "status")) return maintenance.status(request, env);
    if (on("POST", "admin", "export")) return maintenance.exportNow(request, env, now);
    if (on("POST", "admin", "restore")) return maintenance.restoreNow(request, env);
  }

  if (path[0] !== "v1") throw new HttpError(404, "not_found", "Not found.");
  const [, a, b, c] = path;

  // Signing in.
  if (on("GET", "v1", "auth", "options")) return json({ apple: true, google: env.GOOGLE_CLIENT_IDS.trim() !== "", email: !!env.EMAIL_FROM || env.ENVIRONMENT === "test" });
  if (on("POST", "v1", "auth", "apple")) return auth.apple(request, env, now);
  if (on("POST", "v1", "auth", "google")) return auth.google(request, env, now);
  if (on("POST", "v1", "auth", "email", "start")) return auth.emailStart(request, env, now);
  if (on("POST", "v1", "auth", "email", "verify")) return auth.emailVerify(request, env, now);
  if (on("POST", "v1", "auth", "signout")) return auth.signOut(request, env, now);
  if (on("PATCH", "v1", "account")) return auth.updateAccount(request, env, now);
  if (on("DELETE", "v1", "account")) return auth.deleteAccount(request, env, ctx, now);

  // The family, its parents and the children's devices.
  if (on("GET", "v1", "family")) return family.show(request, env, now);
  if (on("PATCH", "v1", "family")) return family.update(request, env, now);
  if (on("POST", "v1", "family", "erase")) return family.erase(request, env, ctx, now);
  if (on("POST", "v1", "family", "invites")) return family.invite(request, env, now);
  if (on("POST", "v1", "family", "join")) return family.join(request, env, ctx, now);
  if (on("DELETE", "v1", "family", "members", "*")) return family.removeMember(request, env, now, c!);
  if (on("POST", "v1", "children", "*", "pairing")) return family.startPairing(request, env, now, b!);
  if (on("POST", "v1", "pair")) return family.pair(request, env, now);
  if (on("DELETE", "v1", "devices", "*")) return family.disconnect(request, env, now, b!);
  if (on("DELETE", "v1", "device")) return family.disconnectSelf(request, env, now);

  // Lessons and results.
  if (on("POST", "v1", "sync")) return sync(request, env, ctx, now);
  if (on("GET", "v1", "overview")) return overview(request, env, now);
  if (on("POST", "v1", "push")) return push.register(request, env, now);

  if (a === "recordings") {
    if (on("PUT", "v1", "recordings", "*", "*")) return recordings.upload(request, env, now, b!, c!);
    if (on("GET", "v1", "recordings", "*", "*")) return recordings.download(request, env, now, b!, c!);
    if (on("GET", "v1", "recordings", "*")) return recordings.list(request, env, now, b!);
    if (on("DELETE", "v1", "recordings", "*")) return recordings.remove(request, env, ctx, now, b!);
  }

  throw new HttpError(404, "not_found", "Not found.");
}

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    try {
      return await route(request, env, ctx);
    } catch (error) {
      return errorResponse(error);
    }
  },

  async scheduled(controller: ScheduledController, env: Env, ctx: ExecutionContext): Promise<void> {
    ctx.waitUntil(maintenance.scheduled(controller, env).catch((error) => {
      console.error("scheduled work failed", controller.cron, error);
      throw error; // so Cloudflare counts the run as failed
    }));
  },

  async queue(batch: MessageBatch<Job>, env: Env): Promise<void> {
    await consume(batch, env);
  },
} satisfies ExportedHandler<Env, Job>;
