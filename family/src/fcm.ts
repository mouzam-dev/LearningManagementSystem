// Notifications on Android, through Firebase Cloud Messaging (HTTP v1).
//
// Everything goes as a data message: the app builds the notification itself, so the text, the channel and what a tap
// opens are the same whether the app is open, in the background or closed.

import { importPKCS8, SignJWT } from "jose";
import type { Database, PushTokenRow } from "./db";
import type { Env } from "./env";
import type { Notice } from "./push";

interface ServiceAccount { project_id: string; client_email: string; private_key: string }

let access: { token: string; until: number; account: string } | undefined;

function serviceAccount(env: Env): ServiceAccount | null {
  if (!env.FCM_SERVICE_ACCOUNT) return null;
  try {
    const account = JSON.parse(env.FCM_SERVICE_ACCOUNT) as Partial<ServiceAccount>;
    if (account.project_id && account.client_email && account.private_key) return account as ServiceAccount;
  } catch {
    // Said below. The key itself never goes to the logs.
  }
  console.error("FCM_SERVICE_ACCOUNT is not a service account key");
  return null;
}

/** Google gives an access token for a signed request; it is used again until shortly before it ends. */
async function accessToken(env: Env, account: ServiceAccount): Promise<string> {
  const now = Date.now();
  if (access && access.account === account.client_email && now < access.until) return access.token;
  const key = await importPKCS8(account.private_key.replace(/\\n/g, "\n"), "RS256");
  const assertion = await new SignJWT({ scope: "https://www.googleapis.com/auth/firebase.messaging" })
    .setProtectedHeader({ alg: "RS256" }).setIssuer(account.client_email).setAudience("https://oauth2.googleapis.com/token")
    .setIssuedAt().setExpirationTime("1h").sign(key);
  const response = await fetch(`${env.TEST_FCM_ORIGIN ?? "https://oauth2.googleapis.com"}/token`, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion }).toString(),
  });
  if (!response.ok) throw new Error(`Google refused the service account: ${response.status}`);
  const answer = (await response.json()) as { access_token: string; expires_in: number };
  access = { token: answer.access_token, until: now + (answer.expires_in - 300) * 1000, account: account.client_email };
  return answer.access_token;
}

interface Refusal { error?: { status?: string; details?: { errorCode?: string }[] } }

/** Sends one notice to some Android phones. A phone that no longer has the app is forgotten. */
export async function sendFcm(env: Env, db: Database, tokens: PushTokenRow[], notice: Notice): Promise<void> {
  if (tokens.length === 0) return;
  const account = serviceAccount(env);
  if (!account) {
    console.log("android push not set up; skipped", tokens.length);
    return;
  }
  const authorization = `Bearer ${await accessToken(env, account)}`;
  const url = `${env.TEST_FCM_ORIGIN ?? "https://fcm.googleapis.com"}/v1/projects/${account.project_id}/messages:send`;
  const data = { ...notice.data, ...(notice.alert ? { title: notice.alert.title, body: notice.alert.body } : {}) };
  // High priority is only for what the person sees; Android holds it against an app that wakes phones for nothing.
  const android = { priority: notice.alert ? "HIGH" : "NORMAL", ...(notice.collapse ? { collapse_key: notice.collapse } : {}) };

  let waiting = tokens;
  for (let round = 0; ; round++) {
    const busy: PushTokenRow[] = [];
    await Promise.all(waiting.map(async (target) => {
      const response = await fetch(url, {
        method: "POST",
        headers: { authorization, "content-type": "application/json" },
        body: JSON.stringify({ message: { token: target.token, data, android } }),
      });
      if (response.ok) return void (await response.body?.cancel());
      const refusal = ((await response.json().catch(() => ({}))) as Refusal).error;
      const code = refusal?.details?.find((detail) => detail.errorCode)?.errorCode ?? refusal?.status ?? "";
      if (code === "UNREGISTERED" || code === "SENDER_ID_MISMATCH") await db.deletePushToken(target.token);
      else if (response.status === 429 || response.status >= 500) busy.push(target);
      else {
        if (response.status === 401) access = undefined;
        console.error("android push refused", response.status, code);
      }
    }));
    if (busy.length === 0) return;
    if (round === 2) throw new Error("push service busy");
    // Only the phones not reached are tried again, so nobody is alerted twice.
    waiting = busy;
    await new Promise((resolve) => setTimeout(resolve, (round + 1) * 1000));
  }
}
