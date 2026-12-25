// Asks the live service a dozen questions, as the app does, and shows what comes back. Costs less than a US cent.
//   npm run live                     the service at daura-search.mujassir.com
//   npm run live -- http://localhost:8787
import { randomUUID } from "node:crypto";

const base = process.argv[2] ?? "https://daura-search.mujassir.com";
const device = randomUUID();
const patience = ["quran:2:153", "quran:2:249", "quran:8:46"];
// What is asked, and what a good reply has.
const prompts = [
  [{ question: "Ayatul Kursi" }, "2:255", (r) => r.places[0] === "quran:2:255"],
  [{ question: "Where does the Qur'an speak about patience?" }, "ayat, and more", (r) => r.places.length >= 3 && r.more],
  [{ question: "Where does the Qur'an speak about patience?", shown: patience }, "other ayat", (r) => r.places.length > 0 && !r.places.some((id) => patience.includes(id))],
  [{ question: "safar ki dua" }, "the travel dua", (r) => r.places.includes("dua:riding-or-setting-off")],
  [{ question: "نماز میں ہاتھ کہاں رکھیں" }, "Learn Salah, chapter 4", (r) => r.places.some((id) => id.startsWith("salah:4"))],
  [{ question: "أين ذكر صيام رمضان في القرآن؟" }, "2:183 to 2:187", (r) => r.places.some((id) => /^quran:2:18[3-7]$/.test(id))],
  [{ question: "the next ayah", earlier: [{ question: "Ayatul Kursi", places: ["quran:2:255"] }] }, "2:256", (r) => r.places[0] === "quran:2:256"],
  [{ question: "tell me about the Qur'an" }, "too broad", (r) => r.broad],
  [{ question: "How many times is patience mentioned in the Qur'an?" }, "a statistic", (r) => r.count],
  [{ question: "hadith about intentions", hadith: true }, "words to search hadith with", (r) => r.words?.length >= 3 && !r.places.some((id) => id.startsWith("hadith:"))],
  [{ question: "ghussa karne ke bare mein hadees", found: [
    { id: "hadith:bukhari:6116", text: "A man said to the Prophet, \"Advise me!\" The Prophet said, \"Do not become angry and furious.\"" },
    { id: "hadith:bukhari:1", text: "The reward of deeds depends upon the intentions" }] }, "hadith:bukhari:6116 alone", (r) => r.places.join() === "hadith:bukhari:6116"],
  [{ question: "how to cook biryani" }, "nothing", (r) => !r.places.length && !r.broad && !r.count],
];

let good = 0;
for (const [body, wanted, test] of prompts) {
  const started = Date.now();
  let status = 0, reply = {};
  try {
    const response = await fetch(`${base}/v1/${body.found ? "hadith" : "ask"}`, { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ ...body, device }), signal: AbortSignal.timeout(20_000) });
    status = response.status;
    reply = await response.json();
  } catch (error) { reply = { error: error.cause?.code ?? error.name }; }
  const ok = status === 200 && test(reply);
  if (ok) good += 1;
  const said = reply.error ?? ([...(reply.places ?? []), ...(reply.words ?? []), reply.more && "+ more", reply.broad && "too broad", reply.count && "a statistic"].filter(Boolean).join(", ") || "nothing");
  console.log(`${ok ? "✔" : "✖"} ${body.question}\n    wanted ${wanted}; got ${said} (${status}, ${((Date.now() - started) / 1000).toFixed(1)} s)`);
}
console.log(`\n${good} of ${prompts.length} as wanted.`);
process.exitCode = good === prompts.length ? 0 : 1;
