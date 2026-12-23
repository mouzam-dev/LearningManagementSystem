// Measures how well Claude names the right place in Daura for a question, with the same instructions as the service.
//
//   node accuracy/run.mjs --check                      checks the questions and ids; no key, nothing is sent
//   node accuracy/run.mjs                              asks for the key (hidden), then runs every question
//   node accuracy/run.mjs --model claude-sonnet-5-6    the same with another model
//   node accuracy/run.mjs --limit 8                    only the first 8 questions
//
// The key is used for this run only and is not saved. Results go to results-<model>.json, which git ignores.
import { readFileSync, writeFileSync } from "node:fs";
import { createInterface } from "node:readline";
import { Writable } from "node:stream";
import Anthropic from "@anthropic-ai/sdk";
import contents from "../src/contents.json" with { type: "json" };
import { exists, find, instructions } from "../src/find.ts";

const here = new URL("./", import.meta.url);
const option = (name) => { const i = process.argv.indexOf(name); return i < 0 ? undefined : process.argv[i + 1]; };

const LANGUAGES = { en: "English", ur: "Urdu", ro: "Roman Urdu", ar: "Arabic" };
// Dollars per million tokens: input, output, cache read, cache write (5 minutes).
const PRICES = {
  "claude-haiku-5-5": [0.1, 0.5, 0.01, 0.125],
  "claude-sonnet-5-6": [2, 10, 0.1, 2.5],
  "claude-opus-5-6": [4, 20, 0.2, 5],
};

/** `rule` is an id, a range of ayat (quran:2:183-185), or a start of an id (arabic:b1u05*). */
const matches = (id, rule) => {
  if (rule.endsWith("*")) return id === rule.slice(0, -1) || id.startsWith(`${rule.slice(0, -1)}:`);
  const range = /^(quran:\d+:)(\d+)-(\d+)$/.exec(rule);
  if (!range) return id === rule;
  const ayah = id.startsWith(range[1]) ? +id.slice(range[1].length) : 0;
  return ayah >= +range[2] && ayah <= +range[3];
};

// ---- The questions ----
// talks.json has broad questions, statistics, follow-ups (with `earlier`) and Show More (with `shown`).
const topics = ["questions.json", "talks.json"].flatMap((name) => JSON.parse(readFileSync(new URL(name, here), "utf8")));
for (const t of topics) {
  for (const l of Object.keys(LANGUAGES)) if (!t[l]) throw new Error(`${t.about}: no ${LANGUAGES[l]} question`);
  if ((!t.kind || t.kind === "follow") && !t.accept?.length) throw new Error(`${t.about}: no accepted place`);
  for (const id of [...(t.shown ?? []), ...(t.earlier ?? []).flatMap((turn) => turn.places)]) if (!exists(id)) throw new Error(`${t.about}: ${id} is not in the app`);
  for (const rule of t.accept ?? []) {
    const range = /^(quran:\d+:)(\d+)-(\d+)$/.exec(rule);
    const ids = range ? [range[1] + range[2], range[1] + range[3]] : [rule.replace("*", "")];
    for (const id of ids) if (!exists(id)) throw new Error(`${t.about}: ${id} is not in the app`);
  }
}
const cases = topics.flatMap((t) => Object.keys(LANGUAGES).map((l) => ({ about: t.about, kind: t.kind ?? "find", language: l, question: t[l], accept: t.accept ?? [], earlier: t.earlier, shownBefore: t.shown })));
const chosen = cases.slice(0, Number(option("--limit") ?? cases.length));

console.log(`${topics.length} topics, ${cases.length} questions, ${contents.places.length} places besides the Qur'an. Instructions: ${instructions.length} characters.`);
if (process.argv.includes("--check")) { console.log("Every accepted place exists in the app. Nothing was sent."); process.exit(0); }

// ---- The run ----
const model = option("--model") ?? "claude-haiku-5-5";
if (!PRICES[model]) { console.error(`Choose one of: ${Object.keys(PRICES).join(", ")}`); process.exit(1); }

async function hiddenKey() {
  if (!process.stdin.isTTY) { console.error("Run this in a terminal, so the key can be typed in."); process.exit(1); }
  process.stdout.write("Paste the API key and press Return (it stays hidden): ");
  const rl = createInterface({ input: process.stdin, output: new Writable({ write: (_c, _e, done) => done() }), terminal: true });
  const key = await new Promise((resolve) => { rl.question("", resolve); rl.on("SIGINT", () => process.exit(130)); });
  rl.close();
  console.log();
  return key.trim();
}
const client = new Anthropic({ apiKey: process.env.ANTHROPIC_API_KEY || (await hiddenKey()), timeout: 60_000 });

let spent = 0;
async function ask(c) {
  const started = Date.now();
  const { places, more, broad, count, dropped, usage: u } = await find(client, model, c.question, { earlier: c.earlier, shown: c.shownBefore });
  const [input, output, read, write] = PRICES[model];
  spent += (u.input_tokens * input + u.output_tokens * output + (u.cache_read_input_tokens ?? 0) * read + (u.cache_creation_input_tokens ?? 0) * write) / 1e6;
  const seconds = (Date.now() - started) / 1000;
  return { ...c, seconds, shown: places, more, broad, count, dropped };
}

const results = [];
async function run(c) {
  try { results.push(await ask(c)); }
  catch (e) {
    if (e instanceof Anthropic.AuthenticationError) { console.error("\nThe key was not accepted. Check that it was copied whole."); process.exit(1); }
    if (e instanceof Anthropic.PermissionDeniedError || (e instanceof Anthropic.BadRequestError && /credit|limit/i.test(e.message))) {
      console.error(`\nStopped: ${e.message}`); process.exit(1);
    }
    results.push({ ...c, error: e.message, shown: [], dropped: [] });
  }
  process.stdout.write(`\r${results.length} of ${chosen.length}`);
}
console.log(`Asking ${model}…`);
const queue = [...chosen];
if (queue.length) await run(queue.shift()); // the first one fills the cache for the others
await Promise.all(Array.from({ length: 4 }, async () => { while (queue.length) await run(queue.shift()); }));
console.log("\n");

// ---- The report ----
const right = (r, id) => r.accept.some((rule) => matches(id, rule));
const percent = (list, test) => (list.length ? `${Math.round((100 * list.filter(test).length) / list.length)}%` : "-");
const table = {};
for (const [l, name] of [...Object.entries(LANGUAGES), [null, "All"]]) {
  const mine = results.filter((r) => !l || r.language === l);
  const find = mine.filter((r) => r.kind === "find");
  const quran = find.filter((r) => r.accept[0].startsWith("quran:"));
  const own = find.filter((r) => !r.accept[0].startsWith("quran:"));
  table[name] = {
    "Qur'an: first result right": percent(quran, (r) => r.shown[0] && right(r, r.shown[0])),
    "Qur'an: in the five": percent(quran, (r) => r.shown.some((id) => right(r, id))),
    "App: first result right": percent(own, (r) => r.shown[0] && right(r, r.shown[0])),
    "App: in the five": percent(own, (r) => r.shown.some((id) => right(r, id))),
    "Not in the app: says so": percent(mine.filter((r) => r.kind === "none"), (r) => !r.error && !r.shown.length && !r.broad && !r.count),
    "Follow-up: in the five": percent(mine.filter((r) => r.kind === "follow"), (r) => r.shown.some((id) => right(r, id))),
    "Too broad: says so": percent(mine.filter((r) => r.kind === "broad"), (r) => r.broad),
    "Statistic: says so": percent(mine.filter((r) => r.kind === "count"), (r) => r.count),
    "Large subject: places, and more": percent(mine.filter((r) => r.kind === "large"), (r) => r.shown.length >= 3 && r.more),
    "Show More: three new or more": percent(mine.filter((r) => r.kind === "more"), (r) => r.shown.length >= 3),
  };
}
console.table(table);

const list = (title, rows, line) => { if (rows.length) console.log(`\n${title}\n${rows.map((r) => `  ${line(r)}`).join("\n")}`); };
list("First result not on the accepted list (a teacher should look at these):",
  results.filter((r) => r.kind === "find" && !r.error && !(r.shown[0] && right(r, r.shown[0]))), (r) => `[${r.language}] ${r.about}: ${r.shown.join(", ") || "nothing"}`);
list("Showed something for a question the app does not cover:",
  results.filter((r) => r.kind === "none" && r.shown.length), (r) => `[${r.language}] ${r.about}: ${r.shown.join(", ")}`);
list("Follow-ups without an accepted place:", results.filter((r) => r.kind === "follow" && !r.error && !r.shown.some((id) => right(r, id))), (r) => `[${r.language}] ${r.about}: ${r.shown.join(", ") || "nothing"}`);
list("Called too broad by mistake:", results.filter((r) => r.kind !== "broad" && r.broad), (r) => `[${r.language}] ${r.about}`);
list("Called a statistic by mistake:", results.filter((r) => r.kind !== "count" && r.count), (r) => `[${r.language}] ${r.about}`);
list("Broad, large and Show More, to read by eye:", results.filter((r) => ["broad", "large", "more"].includes(r.kind)), (r) => `[${r.language}] ${r.about}: ${r.shown.join(", ") || "nothing"}${r.more ? " + more" : ""}${r.broad ? " (too broad)" : ""}`);
list("Rulings, to read by eye:", results.filter((r) => r.kind === "review"), (r) => `[${r.language}] ${r.about}: ${r.shown.join(", ") || "nothing"}`);
list("Ids that do not exist, dropped before anything is shown:", results.filter((r) => r.dropped.length), (r) => `[${r.language}] ${r.about}: ${r.dropped.join(", ")}`);
list("Failed:", results.filter((r) => r.error), (r) => `[${r.language}] ${r.about}: ${r.error}`);

const times = results.filter((r) => r.seconds).map((r) => r.seconds).sort((a, b) => a - b);
console.log(`\nCost: $${spent.toFixed(4)} for ${results.length} questions, about $${((1000 * spent) / results.length).toFixed(2)} for 1,000.`);
if (times.length) console.log(`Time for a reply: ${times[Math.floor(times.length / 2)].toFixed(1)} s in the middle, ${times.at(-1).toFixed(1)} s at most.`);
const file = `results-${model}.json`;
writeFileSync(new URL(file, here), JSON.stringify(results, null, 1));
console.log(`Every reply is in search/accuracy/${file}`);
