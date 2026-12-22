// Work that follows a request: notifications and clearing recordings. It goes through a queue, so a slow push
// service never holds up a child's lesson. Without a queue it runs straight after the response instead.

import { Database } from "./db";
import type { Env, Job } from "./env";
import { notifyAttempt, notifyComment, notifyRefresh, notifyWeekly } from "./push";

export async function enqueue(env: Env, jobs: Job[], ctx?: ExecutionContext): Promise<void> {
  if (jobs.length === 0) return;
  if (env.JOBS) {
    for (let index = 0; index < jobs.length; index += 100) await env.JOBS.sendBatch(jobs.slice(index, index + 100).map((body) => ({ body })));
    return;
  }
  const work = Promise.all(jobs.map((job) => run(env, job).catch((error) => console.error("job failed", job.type, error))));
  if (ctx) ctx.waitUntil(work);
  else await work;
}

export async function run(env: Env, job: Job): Promise<void> {
  const db = new Database(env.DB);
  switch (job.type) {
    case "attempt": return notifyAttempt(env, db, job);
    case "comment": return notifyComment(env, db, job);
    case "refresh": return notifyRefresh(env, db, job);
    case "weekly": return notifyWeekly(env, db, job.familyId, new Date(job.at));
    case "purge": return purge(env, job.prefix);
  }
}

/** Deletes every recording under a prefix: a family's, a child's or an attempt's. */
async function purge(env: Env, prefix: string): Promise<void> {
  if (!env.RECORDINGS) return;
  for (let round = 0; round < 20; round++) {
    const listed = await env.RECORDINGS.list({ prefix, limit: 500 });
    if (listed.objects.length > 0) await env.RECORDINGS.delete(listed.objects.map((object) => object.key));
    if (!listed.truncated) return;
  }
  // More than one run can clear: go on in another.
  await enqueue(env, [{ type: "purge", prefix }]);
}

export async function consume(batch: MessageBatch<Job>, env: Env): Promise<void> {
  for (const message of batch.messages) {
    try {
      await run(env, message.body);
      message.ack();
    } catch (error) {
      console.error("job failed", message.body.type, error instanceof Error ? error.message : error);
      message.retry({ delaySeconds: 30 });
    }
  }
}
