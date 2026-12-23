// Lists the places in the app that Ask AI can open, from the app's own files, into src/contents.json.
//
//   node contents.mjs            writes the list
//   node contents.mjs --check    says whether the list is up to date
//
// Run it when lessons, duas or the salah book change, then deploy. The ids are read by the app in AskPlaces.swift.
import { readFileSync, writeFileSync } from "node:fs";

const app = new URL("../ios/Daura/", import.meta.url);
const json = (path) => JSON.parse(readFileSync(new URL(path, app), "utf8"));
const places = new Map();
const add = (id, title) => { if (places.has(id)) throw new Error(`Two places share ${id}`); places.set(id, title.trim()); };

for (const d of json("Resources/duas.json"))
  add(`dua:${d.title.toLowerCase().replace(/[^a-z0-9]+/g, "-")}`, `${d.category}: ${d.title}`);

// The salah book: its chapters, and each heading by its page and place on the page. Two chapters can share a page.
const book = json("Resources/salah.json");
for (const c of book.chapters) add(`salah:${c.id}`, c.roman);
for (const [page, { roman }] of Object.entries(book.pages).sort((a, b) => a[0] - b[0])) {
  const chapter = book.chapters.findLast((c) => c.pages[0] <= page && page <= c.pages[1]);
  if (chapter) roman.forEach((b, n) => { if (b.t === "heading") add(`salah:${chapter.id}:${page}-${n}`, b.ur.replace(/:$/, "")); });
}

for (const u of json("Resources/arabic/index.json").filter((u) => u.lessons)) {
  add(`arabic:${u.id}`, u.title.en);
  for (const l of u.lessons) add(`arabic:${u.id}:${l.n}`, l.title.en);
}

const qaida = [...readFileSync(new URL("QaidaLessons.swift", app), "utf8").matchAll(/QaidaLesson\(number: (\d+), english: "([^"]+)", arabic: "([^"]+)"/g)];
if (qaida.length !== 27) throw new Error(`Found ${qaida.length} Qaida lessons, not 27`);
for (const [, number, english, arabic] of qaida) add(`qaida:${number}`, `${english} / ${arabic}`);

const list = {
  ayat: json("Resources/mushaf-text.json").chapters.map((c) => c[3]),
  places: [...places],
};
if (list.ayat.length !== 114) throw new Error("The Qur'an has 114 surahs");
const text = `{\n"ayat": ${JSON.stringify(list.ayat)},\n"places": [\n${list.places.map((p) => JSON.stringify(p)).join(",\n")}\n]\n}\n`;
const file = new URL("src/contents.json", import.meta.url);
if (process.argv.includes("--check")) {
  if (readFileSync(file, "utf8") !== text) { console.error("src/contents.json is out of date: run `npm run contents`."); process.exit(1); }
  console.log(`src/contents.json is up to date: ${places.size} places.`);
} else {
  writeFileSync(file, text);
  console.log(`${places.size} places written.`);
}
