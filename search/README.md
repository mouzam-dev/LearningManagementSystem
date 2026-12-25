# Ask AI: finding places in Daura

A small Cloudflare Worker behind the app's Ask AI tab. The app sends a question; Claude names the places in the app that it is about; the app opens them and shows its own text.

**The AI only finds.** It writes no answers. The service returns ids such as `quran:2:153`, `dua:riding-or-setting-off` or `salah:4:24-5`, and drops anything else: text, repeats, and ids the app does not have. The app checks each id again.

- `src/index.ts`: `POST /v1/ask` with `{ question, device }` returns `{ places, more, broad, count }`. `GET /health`.
  - `more`: there are more places. Ask again with `shown`, the ids already found, to get the next five; twenty in all.
  - `broad`: the question names no subject ("tell me about the Qur'an"). The app offers topics.
  - `count`: it asks for a number or a statistic, which the AI is not trusted with. The app says so.
  - `earlier`: the last two questions with their places, sent by the app so that a follow-up makes sense. The service remembers nothing.
  - `hadith: true`: the app has the six hadith books. The reply then also has `words`, to search them with. See below.
- `src/index.ts`: `POST /v1/hadith` with `{ question, device, found }` returns `{ places }`: up to five of the hadith in `found`, each sent as `{ id, text }`.
- `src/find.ts`: the instructions and the call to Claude (Haiku 5.5).
- `src/counter.ts`: counts questions a day. The limits are in `wrangler.jsonc`.
- `src/contents.json`: the duas, lessons and headings Claude can name. The Qur'an is not listed: Claude knows it by surah and ayah.

Questions are not logged or kept here. `device` is a random number made by the app, used only for the daily limit.

## Hadith

The books are on the phone, not here. Claude never names a hadith from memory:

1. `/v1/ask` returns `words`, in Arabic and English.
2. The app searches its own index with them and keeps the best 20 that are sahih or hasan.
3. `/v1/hadith` gets their ids with a piece of each text, and Claude chooses. Only ids that were sent come back.

The second step does not count as a question. It is counted apart, with the same daily limits. An app that does not send `hadith` gets the replies it always got.

## When the app's content changes

```bash
npm run contents
```

This writes `src/contents.json` again from the app's own files. `npm test` fails if it was forgotten.

## Tests

```bash
npm install
npm test            # a pretend Claude: no key and no cost
npm run accuracy    # the real Claude: asks for a key, hidden as you paste it; costs a few US cents
```

Run the accuracy test after changing the model, the instructions or the contents. Its questions and accepted places are in `accuracy/questions.json`, and those for follow-ups, Show More, broad questions and statistics in `accuracy/talks.json`.

## Deploying

The key for the Claude API is in the Cloudflare account's Secrets Store as `DAURA_SEARCH_ANTHROPIC_API_KEY`, with Workers as its permission scope. Use a key made for this service alone, with a monthly spend limit in the Claude Console. Never put it in a file here.

1. `npm run deploy`
2. `npm run live` asks the live service a dozen questions and shows what comes back.

`store_id` in `wrangler.jsonc` is the Secrets Store's address, not a secret. `npx wrangler secrets-store store list --remote` shows it.

To turn Ask AI off for everyone, set `ENABLED` to `"false"` and deploy. The app then searches by words, as it does when the service cannot be reached or a limit is met.

## Trying the app against a local service

Put `ANTHROPIC_API_KEY=...` in `.dev.vars` (ignored by git), take `secrets_store_secrets` out of `wrangler.jsonc` for the moment, run `npm run dev`, and build the app with `ASK_API_URL=http://localhost:8787`.
