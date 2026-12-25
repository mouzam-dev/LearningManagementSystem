# Reading and listening to the Qur'an

How the iPhone app does it today, and how to build the same on Android. Read [the Android plan](../../PLAN.md) first.

- **iOS facts** come from the code and the bundled files. Lines marked **Android (suggestion)** are advice, not iOS behaviour.
- **Checked live** means the server was called on 22 December 2026 while this was written.
- iPad-only layouts (two-page mushaf, grids) are left out: the first Android release is phones only.
- Not covered here: Nazra and Hifz practice, Noorani Qaida, family and profiles, Today and widgets. Only the links to them are listed.

> **Android differs in places.** The [agreed Android rules](README.md#7-agreed-android-rules) win over the iOS behaviour described here: A1 (bookmarks and reading place per person), A3 (fonts), A5 (no reciting along).

| # | Feature |
|---|---|
| [1](#1-shared-data-words-ayat-and-pages) | Shared data: words, ayat and pages |
| [2](#2-quran-tab-and-surah-list) | Qur'an tab and surah list |
| [3](#3-flowing-reader) | Flowing reader |
| [4](#4-mushaf-reader) | Mushaf reader: 15-line, 16-line, Madinah |
| [5](#5-arabic-fonts) | Arabic fonts |
| [6](#6-index-bookmarks-and-resume) | Index, bookmarks and resume |
| [7](#7-search) | Search: in the reader, and by meaning |
| [8](#8-reciters) | Reciters |
| [9](#9-playback-and-word-highlighting) | Playback and word highlighting |
| [10](#10-written-translations) | Written translations |
| [11](#11-spoken-translations) | Spoken translations |
| [12](#12-offline-recitations) | Offline recitations |
| [13](#13-reciting-along-on-the-mushaf) | Reciting along on the mushaf (built, but not reachable) |
| [14](#14-storage-and-network-reference) | Storage and network reference |
| [15](#open-points) | Open points |

---

## 1. Shared data: words, ayat and pages

Everything else depends on this numbering. Build it first and test it.

### Numbering

| Name | Counts from | Range | Meaning |
|---|---|---|---|
| **Word id** | 1 | 1 to 83,668 | Every word of the Qur'an in order. **The sign that ends each ayah is also a word**, always the ayah's last |
| **Verse index** | 0 | 0 to 6,235 | Every ayah in order. Bookmarks store this number, not `2:255` |
| **Position** | 1 | 1 to the ayah's length | A word's place in its ayah, as used in the reciters' timings |
| **Page** | 1 | 1 to 610, 548 or 604 | Differs by mushaf |

- Word id = `verseFirst[verseIndex] + position - 1`
- Verse index = first ayah of the surah + ayah - 1
- Verse index from a word id: binary search for the last `verseFirst` that is not greater than the word id
- The words of an ayah run from `verseFirst[v]` to `verseFirst[v + 1] - 1` (the last ayah ends at 83,668)
- The Basmala is words 1 to 5 in Al-Fatihah only, where it is ayah 1. Before other surahs it is decoration and has no word ids

### Bundled files (in `ios/Daura/Resources`)

**`mushaf-text.json`** (1.7 MB): Indo-Pak text

| Key | Items | Each item |
|---|---|---|
| `words` | 83,668 | String. The end sign is U+06DF plus marks and one private character (U+E000 to U+F8FF) that only the Indo-Pak font can draw. A few ordinary words also carry private marks |
| `verses` | 6,236 | `[surah, ayah, firstWordId]` |
| `chapters` | 114 | `[id, name, arabicName, ayahCount, meaning]`, such as `[1, "Al-Fatihah", "الفاتحة", 7, "The Opener"]` |
| `juz` | 30 | `[juz, surah, ayah]` where it starts |

**`mushaf-15.json`, `mushaf-16.json`, `mushaf-madinah.json`** (about 230 KB each): page layouts. Keys: `name`, `pages`, `lines` (per page) and `rows`. Each row has 7 numbers:

`[page, line, kind, centered, firstWord, lastWord, surah]`

| Field | Values |
|---|---|
| `page`, `line` | From 1. iOS ignores `line` and trusts the row order, which is correct in all three files |
| `kind` | 0 = ayah text, 1 = surah title, 2 = Basmala |
| `centered` | 1 = centre the line, 0 = stretch it to the full width |
| `firstWord`, `lastWord` | Word ids, both included. 0 for kinds 1 and 2 |
| `surah` | Set for kind 1. For kind 2 it is 0 in the Indo-Pak files, so do not rely on it. 0 for kind 0 |

| | 15-line | 16-line | Madinah |
|---|---|---|---|
| Pages | 610 | 548 | 604 |
| Rows | 9,131 | 8,742 | 9,046 |
| Basmala rows | 112 | **30** (see open point 8) | 112 |
| Pages with fewer lines | 1, 2 (8 lines), 610 (10) | 1, 2 (7), 529, 530 (15), 548 (10) | 1, 2 (8) |

**`mushaf-madinah-words.json`** (2 MB): `hafs` and `glyphs`, each with 83,668 strings under the same word ids.

- `hafs`: the word in ordinary Unicode for the bundled Madinah font. The end sign is the ayah number in Arabic digits
- `glyphs`: the word as code points in its page's own font (QPC V2). 4,517 words have more than one code point
- Words **3487, 23788 and 34313** are empty in both lists. In 2:181, 8:6 and 13:37 the Indo-Pak text writes `بَعْدَ مَا` as two words and the Madinah text as one, so an empty string fills the gap before the end sign. Draw nothing for them

### Finding a page

- **Page of a word:** binary search for the last page whose first word is not greater than the word id. A page's first word is the `firstWord` of its first ayah row
- **Page of a surah:** the page holding its title row. In the Madinah mushaf 18 surahs have their title at the foot of one page and their first ayah on the next (such as An-Nisa, 76 and 77). Opening the surah goes to the title page

### Loading

All of this is parsed off the main thread, once, and kept in memory. Text loads before the layout, so a page can draw as soon as its layout exists.

**Android (suggestion).** Convert the JSON at build time to compact binary files (an `IntArray` for layouts, one UTF-8 block with offsets for words) and map them from `assets`. That is the easiest way to meet the 100 ms page target. Keep the word ids exactly as they are: bookmarks, timings, search and practice share them.

### Acceptance checks

- 114 surahs, 6,236 ayat, 83,668 words; ayah rows cover every word once, in order, in all three layouts.
- Word 1 is 1:1, word 37 is 2:1, word 83,665 is 114:6.
- Al-Kahf opens on page 293 (15-line), 264 (16-line), 293 (Madinah).

**Source:** [MushafViews.swift](../../../ios/Daura/MushafViews.swift): `MushafText`, `MushafLayout`, `MadinahWords`, `MushafModel`

---

## 2. Qur'an tab and surah list

**What and who.** The second tab, "Qur'an", for everyone, including a child's profile.

### On screen

Title "Qur'an" and a search field: "Surah name or number".

**Section "Read"**, hidden while the search field has text:

| Title | Subtitle, first time |
|---|---|
| 15-Line Mushaf | Indo-Pak · Qudratullah · 610 pages |
| 16-Line Mushaf | Indo-Pak · Taj Company · 548 pages |
| Madinah Mushaf | Uthmani · King Fahd Complex · 604 pages |

After page 1 the subtitle becomes "Continue from page 57".

**Section "Surahs"** (called "Results" while searching). Each row: number in a geometric star, English name, "Makkah · 7 ayat" (place with a capital first letter), Arabic name, and the English meaning.

### Workflow

1. On first display the list is fetched from Quran.com and kept only while the screen lives. Pull down to refresh.
2. Tapping a mushaf opens it at its last page. Tapping a surah opens the [flowing reader](#3-flowing-reader) at its start.
3. Search filters as you type: English name or meaning (any case), Arabic name (exact characters), or the exact number.

| State | Shown |
|---|---|
| Loading | A spinner in the Surahs section |
| Failed or offline | "The surahs could not be loaded", the system error text, "Try Again". The mushafs above still work |
| No match | The system's standard "No Results" view |

### Data

`GET https://api.quran.com/api/v4/chapters?language=en`. Used: `id`, `name_simple`, `name_arabic`, `verses_count`, `revelation_place`, `translated_name.name`.

### Android (suggestion)

- `LazyColumn` with Material 3 list items and a `SearchBar`.
- **Do not copy the online surah list.** `mushaf-text.json` already has the name, Arabic, count and meaning. Only the place (Makkah or Madinah) is missing: add it to the bundled file once. The list is then instant and works in airplane mode, which phase 2 requires.
- Use the same Arabic folding as [reader search](#7-search), so "الفاتحه" also matches.

### Acceptance checks

- In airplane mode on a fresh install the 114 surahs are listed, and all three mushafs open.
- "cow", "baqarah" and "2" each find Al-Baqarah.

**Source:** [QuranViews.swift](../../../ios/Daura/QuranViews.swift): `QuranListView`, `SurahRow` · [API.swift](../../../ios/Daura/API.swift): `QuranAPI.chapters`

---

## 3. Flowing reader

**What and who.** One surah, ayah by ayah, in the chosen Arabic font and size, with an optional translation. For everyone.

**Entry points:** a surah in the list (opens at its start); the Qur'an card on Today when this was the last reader (opens where reading stopped). While open, the bottom tabs are hidden.

### On screen

1. **Top bar:** the surah's Arabic name in the chosen Arabic font, and under it its name in the supporting language with the ayah at the top: "Al-Baqarah · Ayah 12", or in Nastaliq "سورۃ البقرہ · آیت 12". At the start only the name. One button:
   - **More (⋯):** "View Options"; "Tajweed Colours" (the same switch as in Settings; greyed out with "Not in this Arabic font" where the font cannot show them); section "Practice": "Nazra Quran", "Practice Hifz". In a child's profile or on a child's device, only the places a parent chose for that child show, and the section goes if neither is chosen; everyone else sees both (`ChildStore.places`)
2. **Header card** (green): meaning, "Surah 2 · 286 ayat", Arabic name, and the Basmala, **except for surahs 1 and 9**
3. **Ayat:** each on a new line: the Arabic, a gold bookmark if marked, and when switched on its number in the left corner and the translation below. Or all running on, one after another (see View Options). Every even ayah has a faint stripe across the full width
4. **Foot:** buttons to the previous and next surah, by name (none before 1 or after 114)
5. **Player bar:** see [Playback](#9-playback-and-word-highlighting)

**View Options** leaves the ayat in view while it changes them:

- **Continuous / New Line** (`flowing.continuous`, default New Line). Continuous sets the ayat as running text, each line filled to both edges.
- **Font size:** a slider, 20 to 52 in steps of 1, default 28.
- **Line height** (`flowing.lineHeight`): 1 to 5.
- **Only with New Line:** the ayah number (`flowing.ayahNumbers`) and the translation (`quran.showTranslation`), both off until switched on. Continuous never shows a translation.

 The translation is chosen from the player bar; the index and search are in the mushaf reader.

### Reading Mode

For both readers: the ayat, and the pages of every mushaf. Opened with the round button (moving text): on a phone right above the play button, on a tablet to the right of the player bar. The recitation pauses.

- **Full screen**, without the system's bars. The ayat or pages move up by themselves, one after another, into the next surah or page, and stop at the end of the Qur'an. Mushaf pages lie under one another.
- **Speed:** "−", the speed and "+" at the foot, 1 to 10, kept in `quran.readingSpeed` (default 3). The steps are 4, 6, 8, 11, 14, 18, 23, 29, 36 and 45 lines a minute, whatever the size of the text.
- **Highlight with mic** (`quran.readingMic`, default off): a microphone button at the foot, brown while it is on. The user reads aloud, the word they are at gets a box of clear glass with a bright rim (`ReadGloss.kt`) that glides whole from word to word and fades to a new line, and the page follows, so there is no speed to set. Nothing is judged, coloured or kept: skipped words and mistakes only move the place. Once a couple of words are read, repeating words or the ayah before leaves the box where it is (`ReadingHold.kt`); it goes back only when the user reads about ten words on from more than one ayah back.
  - It uses the recitation checker (`RecitationChecker` with `keepGoing`), so the first time it offers the 41 MB download. Without microphone access it leads to the phone's settings. Both cards have "Turn Off".
  - The word is kept just above the middle of the screen (40% from the top). The next surah starts by itself, 2.5 seconds after the last word at the latest. It stops after An-Nas.
  - A finger goes first. If the word is off the screen afterwards, it listens from the ayah at the top.
  - A tap, a phone call or leaving the app closes the microphone; the word stays marked.
- **A tap** stops it, and shows a close button beside those at the foot, and "Tap the page to go on"; another tap goes on. A finger can move the page at any time, and it goes on from there.
- The screen stays on while it moves. With a screen reader it does not start by itself.
- Closing leaves the page where it was: the same line of the ayat, or the mushaf page in the middle of the screen. With the microphone, the page of the word being read.

### Two places

Reading and listening each remember their own place, for each person.

- **Reading** (`quran.lastPlace`, the page of each mushaf): saved while the user reads. A page that the reciter brings along is not saved; once a finger moves it, or another surah is opened, it is.
- **Listening** (`listen.place`, "surah:ayah"): each ayah the reciter reaches, except in a lesson or a part played in practice. Before anything was played, listening starts at the reading place.
- "Continue Reading" opens Reading Mode at once, over the last reader, and pauses what plays. It begins at the ayah reached last, with that ayah's first word marked: the ayah the microphone heard last (`quran.heardPlace`) while it is still on that page, or else the one at the top of the page, in a mushaf the first that begins on it (`ReadingPlaces.start`). Closing it shows the reader there.
- **Long press in Reading Mode, with the microphone off**: marks the word under the finger and the next one in its line (or the one before it) with the clear gloss, and the page stops (`quran.readingMark`). A large green ring with a tick draws itself in the middle of the screen and fades after 1.7 seconds. A long press on the same words again takes the mark away; one elsewhere moves it. The words stay marked until Reading Mode closes or the microphone goes on. "Continue Reading" begins there while the ayah is still on the page.
- **The app closed in Reading Mode** (`quran.readingOpen`) opens in it again, over Today: at the marked words with the microphone off, and at the ayah heard last with it on, which then listens again by itself. The speed stays. Not after a link or in a child's profile, nor when Reading Mode was closed first. The microphone also goes on when the app comes back from the background.
- Reading Mode that begins at an ayah marks its first three words (fewer in a shorter ayah), or the marked words, and the mark blinks twice. With the microphone off it then goes away; the place is still kept. They stand just above the middle of the screen (40% from the top), but the first ayah of a surah at the top.
- A reader opened from "Continue Listening" is at the recitation's ayah and follows it.

### Tajweed colours

Off until turned on in Settings → Qur'an → "Tajweed Colours" (`quran.tajweed`). The letters where a rule applies are then coloured in this reader, in the Indo-Pak and Madinah fonts. With another font the ayat stay plain, and the settings screen offers Indo-Pak.

- **Colour Profile** (`quran.tajweed.profile`): Tarteel (default), Mushaf or Qamar. All show the same 12 items in the same order, each with its Arabic title, an explanation and a word. There is one switch for all; while it is off the rest of the screen is dimmed.
- **"Tajweed in This Ayah"**, in an ayah's menu while colours are on: its rules with their words and a tip.
- Explanations are in Urdu when the supporting language is Urdu.
- **Data:** `tajweed.json` in `ios/Daura/Resources` has the rules of every word in both spellings. They take each ayah as read in one breath.
- **iOS** colours the text itself. The Indo-Pak font joins pairs such as فی into one shape, which takes one colour, so coloured words are set without them (`liga` off), except لا.
- **Android** shapes the pieces of a word separately when their colours differ, which moves marks off their letters. So `InkText` draws a coloured word from its outlines, and `tajweed-shapes.json` says which outlines a rule falls on. `tools/tajweed_shapes.py` makes that file from the words, rules and fonts; a test fails when it is out of date. A word that a phone shapes otherwise stays plain.
- **Pause marks on Android:** `QuranText.word` has a no-break space before a pause mark, and the mushaf draws words with `fromTheRight`. Otherwise the mark lands on the next word.

### Gestures

| Gesture | Nothing playing | Playing or paused |
|---|---|---|
| Tap an ayah | Highlights it (tap again to clear). Play then starts from it | Plays from that ayah |
| Touch and hold | Menu | Menu |

Menu: "Bookmark Ayah 2:255" or "Remove Ayah Bookmark" · "Play from This Ayah" · "Tajweed in This Ayah" (while coloured) · "Copy Ayah" · "Share".

Copied and shared text:

```
<Arabic>

<translation>
— Al-Baqarah 2:255
```

The translation is included even when it is hidden.

### Loading a surah

1. Look in memory, then on disk, for `<surah>-<translationId>`. If found, show it. Done.
2. Otherwise show the Arabic bundled with the app at once (`recite-sounds/recite-NNN.json`, key `ayat`: a list of words per ayah), with grey placeholder lines where translations will go (the word "translation" repeated once per Arabic word, at least twice).
3. Fetch the surah with its words and translation, save it to disk for good, and replace the content.

| State | Shown |
|---|---|
| Text files still opening | "Opening the Qur'an…" |
| Offline, surah not saved, translation on | The Arabic, with "The translation needs internet the first time." and "Try Again" |
| No Arabic at all | "Could not load this surah", the error, "Try Again" |

Changing surah or translation cancels the earlier load.

### Rules

- The place is saved (`flowing.surah`, `flowing.ayah`) when an ayah reaches the top, not when the header does. See open point 4.
- **While reciting:** the ayah gets a gold tint (10%), a tapped one 14%, and the current word turns green. The list scrolls to an ayah when its **first word** starts, and turns to the next surah with the reciter. Word highlighting is a **text colour, never a background**: shading behind joined Arabic letters breaks into stripes.
- **Play starts from** the highlighted ayah, otherwise the one at the top.
- **Which words are drawn** depends on the font:

| Font | Words | Line spacing (× size) |
|---|---|---|
| Indo-Pak | The mushaf's own words from `mushaf-text.json`, end sign included | 0.25 |
| Madinah Mushaf | Page-font glyphs, when every page font needed is loaded; until then `hafs` words in the bundled font | 0.4 |
| Mishafi | Quran.com `text_uthmani` | 0.55 |
| Others | Quran.com `text_uthmani` | 0.35 |

- Madinah page glyphs are drawn at 1.1 × the chosen size with a small space (0.3 × size) between words.
- The bundled Arabic is changed for the Madinah font: U+0652 becomes U+06E1, then U+06DF becomes U+0652, and the ayah number is added in Arabic digits.

### Data

`GET https://api.quran.com/api/v4/verses/by_chapter/{surah}` with `language=en`, `words=true`, `word_fields=text_uthmani,text_qpc_hafs,code_v2,v2_page`, `fields=text_uthmani`, `translations={id}`, `per_page=300`.

- Used from each verse: `verse_number`, `text_uthmani`, `translations[0].text`, and `words[]`: `position`, `char_type_name`, `text_uthmani`, `text_qpc_hafs`, `code_v2`, `v2_page`.
- Sort words by `position`. Plain words are those with `char_type_name == "word"`; glyphs and `hafs` keep the end sign as well.
- **Checked live:** all 286 ayat of Al-Baqarah come in one page.
- Remove `<sup …>…</sup>` with its content (footnote numbers), then all other tags.

Saved as `Application Support/FlowingText-1/<surah>-<translationId>.json`: a list of `{ayah, words, glyphs: [{code, page}], hafs, translation}`. Left out of backups. There is no limit and no button to clear it.

### Android (suggestion)

- `LazyColumn` with one item per ayah, `rememberLazyListState`, and `animateScrollToItem` to follow the reciter. Pause following while the reader is dragging.
- Build one `AnnotatedString` per ayah; change only the colour span of the current word, so the text is not measured again for each word.
- Long press: a Material bottom sheet or `DropdownMenu`. Share with the Android Sharesheet.
- Storage: Room, or files with the same content.

### Acceptance checks

- A surah never opened before shows its Arabic in airplane mode; one read before shows its translation too.
- Surahs 1 and 9 show no Basmala in the header card.
- Leaving at 18:60 and reopening from Today returns to 18:60.
- During recitation the list does not jump when only the word changes.

**Source:** [FlowingViews.swift](../../../ios/Daura/FlowingViews.swift): `FlowingReaderView`, `FlowingStore`, `QuranAPI.flowingVerses` · [QuranViews.swift](../../../ios/Daura/QuranViews.swift): `ArabicSizeSlider`, `QuranMoreMenu` · [MadinahFont.swift](../../../ios/Daura/MadinahFont.swift): `MadinahVerseText`

---

## 4. Mushaf reader

**What and who.** Pages set line for line like the printed book, in three mushafs. For everyone.

**Entry points:** the "Read" section of the Qur'an tab, "Open in Mushaf" in the flowing reader, the Qur'an card on Today.

### On screen

1. **Top bar:** the surah of the page's first ayah line, and "Page 293 of 610". Buttons: More (⋯, with "Search the Mushaf" and Practice, as in the flowing reader), list (index), and a bookmark for this page.
2. **The page:** "Juz 15" at the left and the surah's Arabic name at the right; a double gold frame with the lines; the page number below.
3. **Bottom:** the ayah bar when an ayah is highlighted and nothing plays (reference, copy, close); the [translation card](#10-written-translations) while listening; the player bar.

States: "Opening the mushaf…" while loading; "Mushaf unavailable" with "The mushaf files are missing from this build." on failure.

### Gestures

| Gesture | Nothing playing | Playing or paused | Reciting along |
|---|---|---|---|
| Swipe | Turns one page. Right to left order: page 1 is at the right, the next page comes from the left | Same | Same |
| Tap a word | Highlights its **whole ayah** (tap again to clear) | Plays from the start of that ayah | Follows from the start of that ayah |
| Touch and hold a word | Menu, with a preview of the ayah | Same | Same |

Menu: "Bookmark Ayah 2:255" / "Remove Ayah Bookmark" · "Bookmark Page 42" / "Remove Page Bookmark" · "Play from This Ayah" · "Copy Ayah".

Copied text is the ayah without private characters, then the reference: `… (Al-Baqarah 2:255)`.

### Drawing a page: exact numbers

Points on iOS; use dp.

| Item | Value |
|---|---|
| Frame's inner box | width − 44, height − 76 |
| Text width `W` | inner width − 16 |
| Header, footer height | 30, 34 |
| Outer frame | 1.5 thick, gold, radius 6 |
| Inner frame | 1 thick, gold at 55%, radius 4, 3 inside the outer |
| Line height `H` | inner height ÷ lines per page (15 or 16) |

**Short pages** are those with fewer lines than lines per page − 3: pages 1, 2 and the last page of the Indo-Pak mushafs; pages 1 and 2 of Madinah. For them `H` = the smaller of `inner height ÷ (lines + 2)` and `inner height ÷ lines per page × 1.45`, and the lines are centred vertically.

**Font size: one per page.**

1. At size 20, add up the widths of each ayah line's words, plus `(words − 1) × 20 × 0.18`.
2. Take the widest line.
3. `size = min(20 × W × 0.93 ÷ widest, H × 0.62)`
4. For Madinah page glyphs, multiply word widths by 1.08 when measuring, and draw at `size × 1.08`.
5. Keep the result for this mushaf, page, width, line height, and whether the page font was loaded.

**An ayah line.** Words are placed one by one, right to left, each never wrapped.

- Not centred: the free space is shared equally between the words, at least 0.1 × size each. The first and last words touch the edges.
- Centred: fixed gaps of 0.28 × size.

**Marks.**

| Mark | Look |
|---|---|
| Highlighted ayah, nothing playing | One continuous band, gaps included, 0.84 × `H` tall, gold at 28% |
| Ayah being recited | The same band, gold at 20% |
| Word being recited | Rounded box (radius 6), green at 32%, slightly taller than the band |
| Bookmarked ayah | Its end sign in deep gold and bold |

**Surah title line.** A box 0.78 × `H` tall, gold at 13%, with two gold borders. Centre: `سُوْرَةُ` and the name, at the smaller of 0.9 × size and 0.48 × box height, shrinking to 60% if needed. Right: the ayah count under `آیات`. Left: the surah number under `سورۃ`. The numbers are written with 0 to 9.

**Basmala line.** Centred. Indo-Pak: `بِسْمِ اللّٰهِ الرَّحْمٰنِ الرَّحِیْمِ`. Madinah: `بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ`.

**Juz in the header:** the last juz that starts at or before the ayah of the page's first word.

### Madinah page fonts

- 604 fonts, one per page: `https://quran.com/fonts/quran/hafs/v2/woff2/p{page}.woff2`. Fetched when the page is first drawn, then kept in `Application Support/MadinahFont/v2-{page}.woff2`, outside backups.
- Until the font is there, or offline, the page uses the bundled `UthmanicHafs.ttf` with the `hafs` words. When the font arrives the page is measured and drawn again.
- A failed download is silent and is tried again the next time the page is shown.
- A download is not cancelled when the page is swiped away.

### Page and recitation

- The page number is saved on every change, per mushaf.
- When the current word is on another page, the reader turns to it. This also means a reader who swipes away during recitation is pulled back at the next word.
- Recitation continues after leaving the reader. Reciting along stops.
- **Play starts from** the highlighted ayah. Otherwise from the first ayah that **begins** on this page: if the page opens in the middle of an ayah, the next one.

### Android (suggestion)

- `HorizontalPager` with `reverseLayout = true` in a left-to-right container, or a right-to-left layout direction; use one, not both. Keep one page loaded on each side.
- Draw each page on one `Canvas` rather than one composable per word. Keep the word rectangles for taps, and expose one TalkBack node per ayah with custom actions for the menu.
- Shape words with the page's `Typeface` and `Paint.measureText`/`drawTextRun` (right to left), or `TextMeasurer`. Cache measured pages. Draw marks in a separate layer, so a new word does not redraw the text.
- **Page fonts: use TTF**, `https://quran.com/fonts/quran/hafs/v2/ttf/p{page}.ttf`, with `Typeface.Builder(file)`. **Checked live:**

| Page | WOFF2 | TTF |
|---|---|---|
| 1 | 41 KB | 619 KB |
| 50 | 122 KB | 323 KB |
| 604 | not checked | 163 KB |

  Download the next and previous pages early, write to a temporary file and rename, and limit how many typefaces stay in memory. Offer "Download all page fonts" if offline reading of the Madinah mushaf matters: iOS has no such button.
- The glyph codes are in the Arabic Presentation Forms block. Make sure no fallback font draws them: a wrong font shows real but **wrong** ligatures, not empty boxes.
- **Do not copy** the iOS paging workarounds (`settle`, the 0.6 s wait, accepting only one-page moves). They exist for a SwiftUI fault.
- Tablet on its side: two pages, like the open book, with the odd one on the right. The surahs are cards in a grid.
- Landscape: the plan asks for larger lines. iPhone has no special landscape layout, so this is new: fit the width and scroll the page vertically.

### Acceptance checks

- Every line of a sample of pages (1, 2, 3, 50, 293, 529, 604, 610) starts and ends with the same words as on iOS, in each mushaf.
- No word is cut off at the narrowest and widest target phone, at any system font size (page text does not follow the system size).
- A Madinah page opened offline for the first time is readable, and changes to its own lettering once online.
- The highlighted band has no gaps between words.
- Page turns stay at 120 Hz while a recitation plays.

**Source:** [MushafViews.swift](../../../ios/Daura/MushafViews.swift): `MushafKind`, `MushafReaderView`, `MushafPageView`, `MushafModel.fontSize` · [MadinahFont.swift](../../../ios/Daura/MadinahFont.swift): `MadinahFont`

---

## 5. Arabic fonts

**What and who.** One choice for all Arabic in the app. Settings → Qur'an → "Arabic Font".

The settings screen lists each font with its name, a short line and the Basmala at size 28. Footer: "Used for all Arabic text in the app. The 15- and 16-line mushafs always use Indo-Pak, as in print." (The Madinah mushaf always uses its own as well.)

| Stored value | Title | Line under it | On Android |
|---|---|---|---|
| `indopak` (default) | Indo-Pak | As in mushafs from Pakistan and India | Bundled `IndoPakNastaleeq.ttf` |
| `madinah` | Madinah Mushaf | As in the Madinah Mushaf and Quran.com | Bundled `UthmanicHafs.ttf`, plus page fonts |
| `mishafi` | Mishafi | Calligraphic, like a printed mushaf | Apple font: not available |
| `geeza` | Geeza Pro | Clear and traditional | Apple font: not available |
| `nile` | Al Nile | Rounded and open | Apple font: not available |
| `damascus` | Damascus | Modern and light | Apple font: not available |
| `system` | System | iPhone's own Arabic font | The system font |

Key: `arabic.font`. Only fonts that load are offered. A stored font that cannot load becomes Geeza Pro.

### Rule: letters the Qur'an fonts lack

For Arabic that is not Qur'an text (names, sentences, digits), the two Qur'an fonts show **blank glyphs (Indo-Pak) or black dots (Madinah)** instead of falling back. iOS therefore splits the text (`ArabicFont.styled`):

1. Digits and punctuation go in a plain Arabic font at 0.8 × size.
2. A whole word containing any letter the font lacks goes in the plain font at 0.9 × size. The two lists of letters are `blankInIndoPak` and `dotInMadinah`.
3. For the Madinah font, U+0652 becomes U+06E1, and U+06DF becomes U+0652.

The Basmala has two spellings: one for Indo-Pak, one for every other font.

### Android (suggestion)

- Offer Indo-Pak, Madinah Mushaf, and one or two openly licensed fonts such as Noto Naskh Arabic (also the plain font for the rule above). Bundle them; do not rely on the system's Arabic font, which differs between makers.
- Port the splitting rule with its letter lists. Android has the same problem, because the fonts claim to contain these characters.
- The Madinah font's licence forbids selling or **modifying** it: do not subset or convert `UthmanicHafs.ttf`, and show its licence text in the app as iOS does at the end of the Terms of Service.

### Acceptance checks

- "سورة 12: چاند" shows no blanks or dots in either Qur'an font.
- Changing the font updates the flowing reader and surah list at once, and never changes the 15- and 16-line pages.

**Source:** [Theme.swift](../../../ios/Daura/Theme.swift): `ArabicFont` · [SettingsViews.swift](../../../ios/Daura/SettingsViews.swift): `ArabicFontPicker`, `Credits`

---

## 6. Index, bookmarks and resume

### Index

Opened with the list button in either reader. A sheet with three tabs:

| Tab | Rows | Goes to |
|---|---|---|
| Surahs | "2. Al-Baqarah", "The Cow · 286 ayat", Arabic name, page | The surah's title page, or its first ayah in the flowing reader |
| Juz | "Juz 3", its first ayah, page | The page, not highlighted |
| Bookmarks | "Ayat", then "Pages" | An ayah bookmark also highlights the ayah |

- The current page's number is green.
- The flowing reader has no pages: page numbers and page bookmarks are hidden.
- Empty: "No bookmarks", "Touch and hold any word to bookmark its ayah or page, or tap the bookmark button."
- Footer, Indo-Pak: "Page layouts and Indo-Pak text from the Quranic Universal Library (qul.tarteel.ai)." Madinah: "The King Fahd Complex's Madinah Mushaf, with its page layout and lettering from Quran.com."

### Bookmarks

| Kind | Shared? | Key | Stored as |
|---|---|---|---|
| Ayah | By all three mushafs and the flowing reader | `mushaf.ayahBookmarks` | Verse indexes from 0, sorted, joined by commas: `"261,1500"` |
| Page | No, each mushaf has its own | `mushaf.15.bookmarks`, `mushaf.16.bookmarks`, `mushaf.madinah.bookmarks` | Page numbers, the same way |

No limit, names, folders, dates or sync. They are removed from the same button or menu; the list has no swipe to delete.

### Resume

| Key | Holds |
|---|---|
| `quran.lastReader` | `15`, `16`, `madinah` or `flowing`: the reader opened last |
| `mushaf.<kind>.page` | Last page, default 1 |
| `flowing.surah`, `flowing.ayah` | Last place in the flowing reader, default 1 and 1 |

Used by the Today card and the Qur'an widget (documented with Today): they open that reader at that place, and "Listen from here" starts the reciter there, with the same "first ayah that begins on this page" rule. With no reader used yet, the 15-line text is loaded and playback starts at 1:1.

**These settings belong to the device, not to a profile.** Bookmarks, place, reciter, translation and font are the same for a parent and every child sharing the phone.

### Android (suggestion)

- Material 3 `ModalBottomSheet` with `PrimaryTabRow`.
- Store bookmarks in Room with surah, ayah and a date. That survives a change of numbering and allows sync later. Add swipe to delete with undo.
- Resume values in DataStore, saved when the page settles, not on every scroll frame.

### Acceptance checks

- An ayah bookmarked in the 16-line mushaf shows in the other two and in the flowing reader. A page bookmark does not.
- Killing the app on page 300 and reopening returns to page 300 of the same mushaf.

**Source:** [MushafViews.swift](../../../ios/Daura/MushafViews.swift): `MushafIndexSheet`, `MushafReaderView` · [HomeView.swift](../../../ios/Daura/HomeView.swift): `QuranResume`

---

## 7. Search

Two separate searches.

### A. In the reader (offline)

"Search the Mushaf" or "Search the Qur'an" in the ⋯ menu. Placeholder: "Arabic words, surah, 2:255, page" (without "page" in the flowing reader).

**Jumps**, shown first:

| You type | You get |
|---|---|
| `2:255` | "Al-Baqarah 2:255", "Go to ayah". The ayah is highlighted |
| `18` | "Page 18", "Go to page" (mushafs only, if it exists), and "18. Al-Kahf", "Surah" |
| Part of a surah's name, meaning or Arabic name | "Surah · The Cow". The list stops at 7 jumps |

**Ayat**, below: heading "12 ayat", or "100+ ayat" at the limit of 100. In Qur'an order; each shows the reference, page and up to 3 lines of Arabic. Tapping goes there and highlights the ayah.

- Needs at least 2 characters after folding, with at least one Arabic letter. Waits 200 ms after typing.
- Plain "contains" match against the **Indo-Pak** text, whichever mushaf is open. English words do not search ayat here.
- The folded index of all ayat is built once, in the background, at the first search.

**Folding** (`MushafText.normalize`), applied to both sides:

| Do | Characters |
|---|---|
| Remove | U+064B–065F, U+0670, U+06D6–06ED, U+08D3–08FF, U+0640, U+E000–F8FF, U+200C, U+200D, U+200F |
| To ا | U+0622, 0623, 0625, 0671, 0672, 0673 |
| To ي | U+06CC, 0649, 06D2, 0626, 06D0 |
| To ك | U+06A9 |
| To ه | U+06C1, 06BE, 0629, 06C3, 06D5 |
| To و | U+0624 |
| Spaces | Many become one; trim the ends |

Because the small alef (U+0670) is removed, modern spelling can miss: "الرحمن" is found, but "العالمين" does not match `الْعٰلَمِیْنَ`.

States: before typing, "Type Arabic words, a surah name, 2:255 or a page number." (flowing: "… a surah name or 2:255."); a spinner while searching; the system's "No Results" view.

### B. By meaning (online)

The "Search" shortcut on Today. Placeholder "Words from the Qur'an". Runs when Search is pressed on the keyboard, with at least 2 characters.

- `GET https://duare-shariye.fly.dev/api/library/search?q=…&scope=quran`. This is the project's own server.
- Used: `quranTotal`, and `quran[]`: `surah`, `ayah`, `surahName`, `textAr`, `textEn`. `textUr` and `snippet` come back but are not shown.
- Section title "Qur'an · 304" (the total, which can be more than the rows shown). Rows are read-only: selectable text, and **no link to the ayah**.
- The server can be slow to wake, so a failed request is tried once more. Then: "Search could not be reached. Check your connection and try again."
- Empty start: "Search the Qur'an", "Find an ayah by its words, in English or Arabic."

### Android (suggestion)

- Reader search: build the folded index at compile time. A plain scan of 6,236 strings is fast enough off the main thread. Also try matches with ا ignored, to fix the "العالمين" case.
- Meaning search: let a result open the ayah in the flowing reader.

### Acceptance checks

- "الرحمن" finds 1:1 in the reader search, offline.
- `2:300` gives no ayah jump, because Al-Baqarah has 286 ayat.
- `700` offers no page.

**Source:** [MushafViews.swift](../../../ios/Daura/MushafViews.swift): `MushafSearchSheet`, `MushafText.normalize`, `MushafModel.verseSearchIndex` · [QuranViews.swift](../../../ios/Daura/QuranViews.swift): `LibrarySearchView`

---

## 8. Reciters

**What and who.** Tapping the name in the player bar opens "Reciter". Choosing one closes the sheet. Footer: "Recitations, timings and photos from Quran.com. Muhammad Ayyub and Ali Al-Hudhaify from MP3Quran.net."

In this order:

| Id | Name | Arabic | Style | Photo |
|---|---|---|---|---|
| **7** (default) | Mishary Rashid Alafasy | مشاري راشد العفاسي | Murattal | `6/mishary-rashid-alafasy-profile.jpeg` |
| 2 | AbdulBaset AbdulSamad | عبد الباسط عبد الصمد | Murattal | `1/abdelbasset-profile.jpeg` |
| 1 | AbdulBaset AbdulSamad | عبد الباسط عبد الصمد | Mujawwad | `1/abdelbasset-profile.jpeg` |
| 3 | Abdur-Rahman as-Sudais | عبد الرحمن السديس | Murattal | `2/abdul-rahman-al-sudais-profile.jpeg` |
| 10 | Sa'ud ash-Shuraim | سعود الشريم | Murattal | `8/saoud-shuraim-profile.jpeg` |
| 6 | Mahmoud Khalil Al-Husary | محمود خليل الحصري | Murattal | `5/mahmoud-khalil-al-hussary-profile.png` |
| 12 | Mahmoud Khalil Al-Husary | محمود خليل الحصري | Muallim | `5/mahmoud-khalil-al-hussary-profile.png` |
| 9 | Mohamed Siddiq al-Minshawi | محمد صديق المنشاوي | Murattal | `7/mohamed-siddiq-el-minshawi-profile.jpeg` |
| 4 | Abu Bakr al-Shatri | أبو بكر الشاطري | Murattal | `3/abu-bakr-al-shatri-pofile.jpeg` (spelled so) |
| 5 | Hani ar-Rifai | هاني الرفاعي | Murattal | `4/hani-ar-rifai-profile.jpeg` |
| 97 | Yasser Ad-Dussary | ياسر الدوسري | Murattal | `20/yasser-profile.png` |
| 161 | Khalifah Al-Tunaiji | خليفة الطنيجي | Murattal | `11/khalifa-al-tunaiji-profile.jpeg` |
| 901 | Muhammad Ayyub | محمد أيوب | Murattal | `reciter-times/901/photo.png`, with the app: his name, as no photo we may use was found |
| 902 | Ali Al-Hudhaify | علي الحذيفي | Murattal | `reciter-times/902/photo.jpg`, with the app (CC BY 3.0, see the credits) |

- **901 and 902** are from MP3Quran.net (reads 109 and 74, both Hafs), as Quran.com has no word times for them. Their times come with the app in `Resources/reciter-times/<id>/<surah>.json`, in the form of Quran.com's answer, with `sizes.json` for the downloads. `ios/tools/reciter_times.py` makes them with the app's own recitation model.

- Photos: `https://static.qurancdn.com/images/reciters/` + the path. While loading or offline: initials of the first two words.
- Styles other than Murattal have a stronger gold label.
- Key `mushaf.reciter`. An unknown id becomes 7.
- **Changing while playing or loading** goes on with the new reciter from the start of the current ayah. **Changing while paused** stops playback.

**Android (suggestion).** `ModalBottomSheet` with a list; load photos with Coil and a disk cache, so they also work offline. When changed while paused, keeping the place would be kinder than stopping.

**Acceptance check:** changing reciter in the middle of 2:255 restarts 2:255 with the new voice, and the choice survives a restart.

**Source:** [MushafAudio.swift](../../../ios/Daura/MushafAudio.swift): `MushafReciter`, `ReciterPickerSheet`, `ReciterAvatar` · [MushafViews.swift](../../../ios/Daura/MushafViews.swift): `MushafControls.choose`

---

## 9. Playback and word highlighting

**What and who.** Plays a reciter from any ayah and on through the following surahs, with the current word marked. One player for the whole app: both readers, Today, the widget, and Nazra and Hifz practice share it.

### Player bar

| Part | Shows |
|---|---|
| Round button | Play, pause, or a spinner while loading |
| Reciter (opens the picker) | Photo and name. Below: "From Al-Baqarah 2:255" when idle; otherwise the Arabic name, with a phone icon for a saved surah or a Wi-Fi icon for streaming |
| Speech bubble | Opens the translation picker. Filled and green when a translation is chosen |

There is **no** stop button, seek bar, speed, repeat, range or sleep timer in the readers. (Speed exists only in lessons.)

### States

`idle → loading → playing ⇄ paused → idle`

### Workflow

1. Play is tapped. State `loading`; any earlier request is now out of date and its answer is ignored.
2. Get the surah's timings, from memory, from the saved file, or from the network.
3. Start the audio: the saved file if there is one, otherwise the stream. **The whole surah is one MP3.**
4. **Starting at ayah 1 begins at 0 ms**, so an opening Basmala is heard. Any other ayah begins at its `timestamp_from`.
5. At the end of the surah, continue with ayah 1 of the next. After 114, stop.
6. Leaving the screen, locking the phone or using another app does not stop it.

### Timings

`GET https://api.qurancdn.com/api/qdc/audio/reciters/{id}/audio_files?chapter={surah}&segments=true`

```json
{"audio_files": [{"audio_url": "https://….mp3", "verse_timings": [
  {"verse_key": "1:2", "timestamp_from": 6090, "timestamp_to": 11680,
   "segments": [[1, 6025, 7025], [2, 7025, 7885]]}]}]}
```

- Times are milliseconds from the start of the surah's file. A segment is `[position, from, to]`.
- Word id = first word of the ayah + position − 1. The end sign has no segment.

**The real data is untidy (checked live).** The reader must accept:

| Found | Handling |
|---|---|
| Segments with 1 or 2 numbers, such as `[1]` | Skip any with fewer than 3 numbers or a position below 1 |
| Positions that repeat or go back (the reciter repeats a phrase) | Keep the order given; the highlight goes back too |
| Whole numbers or decimals | Read as decimals |
| A segment starting about 65 ms before its ayah | Allowed by the 50 ms rule below |
| First ayah not at 0 (reciter 97, surah 2: 3,080 ms) | Nothing is highlighted before it |
| Wrong `duration` values, even negative | Not used |
| `segments` missing | Play without word marks |

### Highlight rule

Every 50 ms (20 times a second), with the player at `ms`:

1. Current ayah = the last one whose `from ≤ ms`. (With a spoken translation it is fixed until the translation ends.)
2. If `ms < ayah.from − 50`, change nothing.
3. Current word = the last segment, in list order, whose `from ≤ ms`. If none has started, the first segment's word.
4. The word stays marked until the next begins; there is no gap.
5. When the ayah changes, update the lock screen and the widget.

### Lock screen and buttons

| Item | Value |
|---|---|
| Title | "Al-Baqarah · Ayah 255" |
| Artist | Reciter's name |
| Album | "Surah 2 · The Cow" |
| Picture | Reciter's photo |
| Progress | Position in the whole surah file; seeking allowed |
| Next | Next ayah. After the last, the next surah |
| Previous | Back to the start of this ayah if more than 2 seconds in (or while its translation is read); otherwise the previous ayah |

### Interruptions

| Event | What happens |
|---|---|
| Phone call or another app takes the sound | Pause. Resume afterwards only if it was playing and the system says to |
| Headphones unplugged, Bluetooth or car disconnected | Pause. Never resume by itself |
| Microphone starts for reciting along | Stop |
| Salah guide speaks | Pause |
| Timings fail | "The recitation could not load. Check your connection." Back to idle |
| Audio fails at any time | "The recitation could not play. Check your connection." Back to idle |

Both messages appear in an alert titled "Recitation".

### Used by practice

`play` takes more options for Nazra and Hifz: stop after an ayah (`through`), without translation (`translated: false`), another reciter, and **lesson** mode: one ayah only, with adjustable speed at the same pitch, and a callback when it has been heard (not when stopped). In lesson mode, skip and seek do nothing.

**Muallim rule** (reciter 12, lesson mode only): he leaves silence for the student. If the ayah's end is more than 1,500 ms after its last word's end, and that last timed word is the ayah's last word, stop 900 ms after the word instead.

### Android (suggestion)

- **Media3:** `ExoPlayer` in a `MediaSessionService`, with screens connected by `MediaController`. Declare `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, and the service type `mediaPlayback`. This gives the notification, lock screen, headset and Bluetooth buttons.
- **Focus and headphones:** `setAudioAttributes(USAGE_MEDIA, AUDIO_CONTENT_TYPE_SPEECH, handleAudioFocus = true)` and `setHandleAudioBecomingNoisy(true)`. These cover calls and unplugging; do not write them by hand.
- **Next and previous mean ayah, not track.** Wrap the player in a `ForwardingPlayer`, or use custom session commands, with the 2-second rule.
- **Highlight:** poll `currentPosition` from a coroutine tied to frames, and only while a reader is visible. The service itself only needs ayah changes, for the title.
- **Accurate seeking is the main risk.** Timings are useless if an MP3 seek lands elsewhere. Test the start of late ayat (2:286) with every reciter. Variable-rate files may need `Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING`, which reads up to the seek point: fine for saved files, slow for streams.
- Cache streams with `CacheDataSource`; surah files are large (Al-Baqarah by reciter 7 is 121 MB).
- iOS keeps timings only in memory. Saving them to disk makes the second play start faster.
- Offer a stop action, and let the notification be dismissed when paused.

### Acceptance checks

- With each of the 14 reciters, playing 1:1, 2:255 and 114:1 starts at the right ayah and marks the right words.
- Playing 1:7 goes on to 2:1 without a tap, and both readers follow.
- With the screen locked for 10 minutes the recitation continues, and the title follows the ayah.
- A call pauses and then resumes; unplugging pauses and stays paused.
- Airplane mode with nothing saved shows the message, not silent "playing".

**Source:** [MushafAudio.swift](../../../ios/Daura/MushafAudio.swift): `MushafAudio` (`play`, `tick`, `skipAyah`, `end(of:)`, `hookSystem`, `updateNowPlaying`, `chapter`) · [MushafViews.swift](../../../ios/Daura/MushafViews.swift): `MushafControls`

---

## 10. Written translations

**What and who.** Shown under each ayah in the flowing reader, and in a card over the mushaf **while listening**.

### Offered translations

Only these six can be chosen:

| Id | Translator | Language | Read aloud |
|---|---|---|---|
| **20** (default in the flowing reader) | Saheeh International | English | Yes, Ibrahim Walk |
| 203 | Al-Hilali & Khan | English | No |
| 234 | Fateh Muhammad Jalandhari (فتح محمد جالندھری) | Urdu | Yes, Shamshad Ali Khan |
| 54 | Muhammad Junagarhi (محمد جوناگڑھی) | Urdu | No |
| 9001 | Omar Sharif, abridged (உமர் ஷரீப், சுருக்கம்), from QuranEnc | Tamil | Yes, the reader is not named |
| 133 | Abdul Hameed Baqavi (அப்துல் ஹமீத் பாகவி) | Tamil | No: no recording of it was found, and the other Tamil one has different words |

The code still knows many more ([full list](#every-translation-the-code-knows)), so that surahs downloaded with them keep working. At launch, a stored translation that is no longer offered becomes 234 if it was Urdu, otherwise 20; a stored voice changes the same way.

### Picker

Sheet titled "Translation", opened from the speech bubble or the reading options.

1. "Arabic Only", "No translation"
2. The current translation, and if it has a recording, the switch **"Read Aloud After Each Ayah"**
3. Sections "English", "Urdu · اردو" and "Tamil · தமிழ்". Rows with a recording have an "Audio" label and "Read aloud by Ibrahim Walk", or "Recording from QuranEnc.com" where the reader is not named
4. Footer: "Translations from Quran.com and QuranEnc.com. Recordings from EveryAyah.com and QuranEnc.com."

Choosing closes the sheet. A round picture shows the translator's bundled photo or initials. None of those offered has a photo in `Resources/translators`, so all show initials.

### Card over the mushaf

- Shown only when a translation is chosen **and** a word is being recited. Header: "Urdu · Al-Baqarah 2:255", with a speaker icon that moves while the translation is read aloud.
- The text area is always 76 points high and scrolls, so the page never changes size between ayat.
- Text comes from, in order: the downloaded voice's file, the flowing reader's saved surah, the network. If all fail, no card is shown and no error.

### Rules

- Two separate settings: `quran.translation` with `quran.showTranslation` (flowing reader; defaults 20 and off), and `mushaf.translation` (listening; default 0, none).
- Choosing in the picker sets both, and sets the voice if reading aloud is on. "Arabic Only" sets `mushaf.translation` to 0 and `quran.showTranslation` to off, and keeps `quran.translation`.
- So on a fresh install no translation is shown or read aloud until it is switched on in View Options, which shows Saheeh International, or chosen in the picker.
- Right to left for language codes `ur`, `fa`, `ps`, `sd`, `ckb`, `ug`, `dv`, `he`, in a larger text style. Urdu is set in Nastaliq by marking its language.
- While a translation is being read aloud, its text turns green in the flowing reader.

### Data

- Quran.com: `GET https://api.quran.com/api/v4/quran/translations/{id}?chapter_number={surah}`. Used: `translations[].text`, in ayah order. Remove `<sup>` with its content and other tags.
- QuranEnc (ids 9001 to 9011, of which 9001 is offered): `GET https://quranenc.com/api/v1/translation/sura/{key}/{surah}`. Used: `result[].translation`. Remove footnote numbers like `[1]` and the space around the text. Its terms: do not change the text, name QuranEnc.com and the version, and keep to the latest one.

### Android (suggestion)

- One setting for "which translation" and one for "read aloud", used by both readers. The two iOS settings can disagree (open point 5).
- Bundle a Nastaliq font for Urdu, such as Noto Nastaliq Urdu. Android does not switch to Nastaliq because text is marked as Urdu. Leave generous line height.
- Consider bundling the four translations if their licences allow, so all reading works offline.

### Acceptance checks

- No footnote numbers or tags appear in any of the four translations.
- Urdu reads right to left in Nastaliq, with no clipped letters.
- The mushaf page does not move as the card's text changes.

**Source:** [TranslationPicker.swift](../../../ios/Daura/TranslationPicker.swift): `QuranTranslation`, `TranslationPickerSheet`, `keepToOffered` · [QuranTranslation.swift](../../../ios/Daura/QuranTranslation.swift): `TranslationCard`, `TranslationButton` · [FlowingViews.swift](../../../ios/Daura/FlowingViews.swift): `QuranAPI.translation`

---

## 11. Spoken translations

**What and who.** After each ayah the translation is read aloud, then the next ayah plays. Works in both readers and in the background.

**On when** a translation with a recording is chosen and "Read Aloud After Each Ayah" is on (default on). Turning it off keeps the written translation.

### Workflow

1. The Arabic plays from the ayah's `from` and stops exactly at its `to`. The clip for the ayah is loaded meanwhile.
2. The clip plays. The ayah's last word stays marked and the state stays "playing".
3. The next ayah starts from its own `from`. This repeats to the end of the surah, and then the next surah.

| Event | Result |
|---|---|
| A clip cannot load (offline) | Skipped without a message; the Arabic goes on |
| Pause during a clip | Play resumes the clip |
| Next during a clip | The next ayah's Arabic |
| Previous during a clip | The same ayah's Arabic again |
| Voice changed while playing | Restarts the current ayah with the new voice |
| Voice changed while paused | Playback stops |
| Practice (Nazra, Hifz) | Never reads translations |

### Voices

One MP3 per ayah: `{folder}/{SSS}{AAA}.mp3`, such as `002255.mp3`. `path` values without `https` follow `https://everyayah.com/data/`.

| Voice id | Language | Reader | Text id | Path | All 114 |
|---|---|---|---|---|---|
| **1001** offered | English | Ibrahim Walk | 20 | `English/Sahih_Intnl_Ibrahim_Walk_192kbps` | 1,554 MB |
| **1002** offered | Urdu | Shamshad Ali Khan | 234 | `translations/urdu_shamshad_ali_khan_46kbps` | 508 MB |
| **1003** offered | Tamil | not named | 9001 | `https://d.quranenc.com/data/audio/tamil_omar_brief` | 1,862 MB |
| 1004 | English | not named | 9002 | `…/english_rwwad` | 1,052 MB |
| 1005 | French | not named | 9003 | `…/french_rashid` | 839 MB |
| 1006 | Portuguese | not named | 9004 | `…/portuguese_nasr` | 437 MB |
| 1007 | Persian | not named | 9005 | `…/persian_ih` | 1,826 MB |
| 1008 | Dutch | not named | 9006 | `…/dutch_center` | 554 MB |
| 1009 | Sinhala | not named | 9007 | `…/sinhalese_mahir` | 1,650 MB |
| 1010 | Vietnamese | not named | 9008 | `…/vietnamese_rwwad` | 1,147 MB |
| 1011 | Somali | not named | 9009 | `…/somali_yacob` | 1,205 MB |
| 1012 | Filipino | not named | 9010 | `…/tagalog_rwwad` | 1,416 MB |
| 1013 | Azerbaijani | not named | 9011 | `…/azeri_musayev` | 1,288 MB |
| 1014 | Bosnian | not named | 126 | `translations/besim_korkut_ajet_po_ajet` | 1,316 MB |

`…` is `https://d.quranenc.com/data/audio`. Only 1001 and 1002 can be chosen now; the others appear only in Offline Recitations, if already downloaded. Voice ids start at 1001 so they never clash with reciter ids: downloads use one list for both. Copy the per-surah sizes (kilobytes, 114 numbers each) from `TranslationVoice.all`.

Keys: `mushaf.translationVoice` (0 = none), `mushaf.readTranslation` (default on).

### Android (suggestion)

- One player with a playlist per surah: Arabic pieces cut with `MediaItem.ClippingConfiguration`, alternating with clips. Build it a few ayat ahead. This keeps one media session, no gaps, and correct buttons. Clipping needs the accurate seeking described in section 9.
- Convert between playlist position and surah time in one place, because the highlight rule uses surah time.
- On a clip error, skip to the next item instead of stopping.

### Acceptance checks

- Al-Ikhlas with Urdu plays ayah, translation, ayah, translation, then goes on to Al-Falaq.
- No part of the next ayah is heard before the translation.
- With the Arabic saved and the clips not, airplane mode plays the Arabic without stopping.

**Source:** [QuranTranslation.swift](../../../ios/Daura/QuranTranslation.swift): `TranslationVoice` · [MushafAudio.swift](../../../ios/Daura/MushafAudio.swift): `setTranslation`, `readAloud`, `limit(to:)`, `clipEnded`

---

## 12. Offline recitations

**What and who.** Settings → Qur'an → "Offline Recitations". Saves surahs per reciter or voice. For everyone. The reader has no download button.

### Screens

**List.** Sections "Reciters" (all 12) and "Translations" (offered voices, plus any with saved surahs). Each row: "Murattal · Not downloaded", "Murattal · 12 surahs · 340 MB", or "Murattal · All surahs · 1.7 GB"; a spinner while busy, a tick when all 114 are saved. Footer: "Downloaded surahs play without a connection; everything else streams. Turn a translation on with the speech bubble beside the reciter. Using 340 MB on this iPhone."

**One reciter.**

| Item | Detail |
|---|---|
| Header | Photo, names, "12 of 114 surahs · 340 MB" |
| "Download All Surahs" or "Download the Rest" | With the reciter's **total** size, when known |
| "Stop Downloading" | Replaces it while busy |
| "Remove All Downloads" | Asks "Remove all of {name}'s downloads?", "They will stream again when you play them." |
| Footer | "Keep the app open while downloading. Downloads stop if the app is closed; tap Download again to continue where they left off." |
| Surah rows | Number, name, size, Arabic, and a button: download, waiting (tap to cancel), progress ring (tap to stop), or saved. Swipe to "Remove" |

### Rules

- One surah at a time per reciter, in the order asked. Different reciters download side by side.
- A translation surah: fetch its text first, then 6 clips at a time into a temporary folder, then move the folder. Progress = clips done ÷ ayat.
- A reciter's surah: fetch the timings, then the MP3 to a temporary file, then move it, then write the timings.
- **Saved means complete:** a surah counts only if both the audio and the `.json` exist. The folder is scanned at launch; there is no database.
- Any failure other than cancelling clears that reciter's queue: "Download failed", "A surah could not download. Check your connection and try again." Surahs already saved stay.
- A stopped surah starts again from zero; there is no resume inside a file.
- The screen is kept awake while anything downloads.
- No check of free space, Wi-Fi or checksums.
- Playback uses a saved surah by itself, with its saved timings.

### Files

```
Application Support/Recitations/           (not backed up)
├── 7/                                     reciter
│   ├── 2.mp3
│   └── 2.json                             the timings response, unchanged
└── 1002/                                  translation voice
    ├── 2/002001.mp3 … 002286.mp3
    └── 2.json                             ["text of ayah 1", …]
```

Sizes for reciters: `GET https://api.qurancdn.com/api/qdc/audio/reciters/{id}/audio_files`, fields `chapter_id` and `file_size`. **Checked live:**

- Totals run from about 0.7 GB (161) to 3.5 GB (1, Mujawwad).
- Reciter 12 has no sizes, so none are shown.
- Reciter 6 has wrong sizes for two surahs: Al-Baqarah says 2 KB but is 96 MB.
- Lists for 3 and 5 have an extra entry without a surah: skip it.

### Android (suggestion)

- **Do not copy "keep the app open".** Use WorkManager with a `dataSync` foreground service, or a user-initiated data transfer job, with a progress notification and a stop action. Keep the queue in Room so it survives a restart, and resume with HTTP `Range` (the server accepts it).
- For `POST_NOTIFICATIONS`, ask at the first download, not at launch. Downloads must work if refused.
- Add what iOS lacks: a "Wi-Fi only" option, on by default for "all surahs"; a free-space check; the size **still to download**; retries before giving up.
- Correct reciter 6 and 12 sizes with a `HEAD` request.
- Keep files in `noBackupFilesDir`. Do not use Media3's own download cache if files should stay plain and easy to delete.

### Acceptance checks

- A saved surah plays with word marks in airplane mode.
- Killing the app during a download leaves no half-saved surah marked as saved.
- "Download All" continues with the screen off (Android only), and stopping leaves finished surahs in place.
- Removing a surah frees its space, and it streams again.

**Source:** [OfflineRecitations.swift](../../../ios/Daura/OfflineRecitations.swift): `RecitationStore`, `OfflineRecitationsView`, `ReciterDownloadsView` · [Download.swift](../../../ios/Daura/Download.swift)

---

## 13. Reciting along on the mushaf

> **Not reachable on iOS.** The code is complete, but nothing starts it: the only call to `follower.start` runs when it is already active. No commit in the history of `MushafViews.swift` ever added a start button. Decide before building it (open point 1). It is separate from the recitation checking in Nazra and Hifz, which uses the app's own model.

**What it would do.** The person recites, and the mark moves to each word they have said. It follows; it does not judge.

### On screen

The player bar becomes: a red waveform, "Listening to you", "Next: Al-Baqarah 2:255", and a red "Stop". A small vibration at each word. The page turns by itself.

### Workflow

1. Ask for speech recognition, then the microphone. If either is refused: "Allow the microphone and speech recognition for Daura in Settings to recite along.", with "Open Settings".
2. Stop the reciter. Keep the screen awake.
3. Listen in `ar-SA`, on the device when supported, otherwise through Apple's servers.
4. Tap any word to go on from the start of its ayah. Leaving the reader stops it.

### Matching

1. Fold what was heard with the [search folding](#7-search), and split it into words. Ignore the **last word of a partial result**, because it can still change.
2. Compare each new word with the next expected words, skipping end signs. Look **6** words ahead, or **14** after 3 misses in a row.
3. On a match, that word is marked and the next expected word is the one after. Otherwise count a miss.

**Two words match** if they are equal, or if their skeletons are close. Skeleton: remove a leading `ال`, then every ا و ي ى (if nothing is left, use the whole word). Levenshtein distance ÷ the longer length must be at most 0.34 (longer skeleton of up to 3 letters) or 0.4.

The recogniser is given the next 40 folded words as hints, and a new request begins after each final result. After an error it restarts; more than 4 errors in 10 seconds stops it: "Listening stopped. Tap start to try again."

Calls and unplugged headphones are not handled here, unlike in practice.

### Android (suggestion)

- If wanted, build it on `recite-engine` and the ONNX model planned for Nazra and Hifz, not on `SpeechRecognizer`. That one varies by phone, may send the voice to a server, plays sounds, and is not made for long listening. It would also break the promise that recitation stays on the phone.
- Needs only `RECORD_AUDIO`.

### Acceptance checks (if built)

- Reciting Al-Fatihah at a normal pace marks every word in order; skipping one word does not stop it.
- An incoming call stops listening and says so.

**Source:** [MushafAudio.swift](../../../ios/Daura/MushafAudio.swift): `MushafReciteFollower` · [SpeechListener.swift](../../../ios/Daura/SpeechListener.swift) · [Microphone.swift](../../../ios/Daura/Microphone.swift)

---

## 14. Storage and network reference

### Settings

All in the app's standard `UserDefaults`; shared by all profiles on the phone.

| Key | Type | Default | Meaning |
|---|---|---|---|
| `quran.lastReader` | text | none | `15`, `16`, `madinah`, `flowing` |
| `mushaf.<kind>.page` | number | 1 | Last page |
| `mushaf.<kind>.bookmarks` | text | empty | Page bookmarks |
| `mushaf.ayahBookmarks` | text | empty | Ayah bookmarks (verse indexes) |
| `flowing.surah`, `flowing.ayah` | number | 1 | Last place |
| `quran.arabicSize` | number | 28 | 20 to 52 |
| `quran.showTranslation` | yes/no | no | Flowing reader, New Line only |
| `flowing.continuous` | yes/no | no | Flowing reader: ayat run on |
| `flowing.lineHeight` | number | 3 | Flowing reader, 1 to 5 |
| `flowing.ayahNumbers` | yes/no | no | Flowing reader, New Line only |
| `quran.translation` | number | 20 | Flowing reader |
| `mushaf.translation` | number | the voice's text id, else 0 | While listening |
| `mushaf.translationVoice` | number | 0 | Voice id |
| `mushaf.readTranslation` | yes/no | yes | Read aloud |
| `mushaf.reciter` | number | 7 | Reciter id |
| `arabic.font` | text | `indopak` | Arabic font |
| `quran.heardPlace` | text | none | The ayah heard last in Reading Mode, for each person; emptied when the page is moved in another way |
| `quran.readingMark` | text | none | The words marked with a long press in Reading Mode, for each person: `surah:ayah:word:words` |
| `quran.readingOpen` | on/off | off | Reading Mode is open, or was when the app was closed, for each person |
| `listen.place` | text | none | The ayah the recitation was last at, for each person |
| `quran.readingSpeed` | number | 3 | Reading Mode, 1 to 10 |
| `quran.readingMic` | yes/no | no | Reading Mode: Highlight with mic |
| `quran.tajweed` | yes/no | no | Tajweed colours in the flowing reader |
| `quran.tajweed.profile` | text | `tarteel` | `tarteel`, `mushaf`, `qamar` |
| `recite.lastSurah` | number | none | Written when practice is opened from a reader's ⋯ menu, so Nazra or Hifz opens at this surah |

### Files (Application Support, not backed up)

| Folder | Content |
|---|---|
| `FlowingText-1/` | `<surah>-<translation>.json` |
| `MadinahFont/` | `v2-<page>.woff2` |
| `Recitations/` | See section 12 |

### Servers

| Host | For | Account or key |
|---|---|---|
| `api.quran.com` | Surah list, text, translations | None |
| `api.qurancdn.com` | Timings, sizes | None |
| `download.quranicaudio.com` | Recitations (address comes from the timings) | None |
| `static.qurancdn.com` | Reciter photos | None |
| `quran.com` | Madinah page fonts | None |
| `everyayah.com` | Spoken translations | None |
| `quranenc.com`, `d.quranenc.com` | Translations and recordings no longer offered | None |
| `duare-shariye.fly.dev` | Search by meaning | None |

No request carries anything about the person except the search words. For the surah list, surah text and search, any status outside 200 to 299 is an error. Timings and translations are not checked for status: a bad answer fails when it is read. No timeout is set, so iOS uses its default.

### Credits to show

iOS lists sources at the end of the Terms of Service: Quranic Universal Library, King Fahd Glorious Quran Printing Complex, Quran.com, EveryAyah.com and QuranEnc.com, with the Madinah font's licence text (`uthmanic-hafs-license.txt`). Android needs the same.

### Every translation the code knows

Only 20, 203, 234, 54, 9001 and 133 are offered. Ids from 9001 are the app's own numbers for QuranEnc texts, with the key after the name.

| Language | Code | Translations (id, translator) |
|---|---|---|
| English | `en` | **20** Saheeh International · 9002 Rowwad Translation Center (`english_rwwad`) · **203** Al-Hilali & Khan · 84 Mufti Taqi Usmani · 85 M. A. S. Abdel Haleem · 22 Abdullah Yusuf Ali · 19 Marmaduke Pickthall · 95 Abul Ala Maududi |
| Urdu (اردو) | `ur` | **234** Fateh Muhammad Jalandhari · **54** Muhammad Junagarhi · 97 Abul Ala Maududi · 158 Dr. Israr Ahmad · 151 Mahmud al-Hasan · 819 Wahiduddin Khan |
| Hindi (हिन्दी) | `hi` | 122 Azizul Haque al-Umari |
| Tamil (தமிழ்) | `ta` | **9001** Omar Sharif, abridged (`tamil_omar_brief`) · 229 Omar Sharif · **133** Abdul Hameed Baqavi · 50 Jan Trust Foundation |
| Bengali (বাংলা) | `bn` | 161 Taisirul Quran · 163 Mujibur Rahman · 213 Abu Bakr Zakaria |
| Malayalam (മലയാളം) | `ml` | 37 Abdul Hameed & Kunhi Mohammed · 80 Karakunnu & Elayavoor · 224 Abdul-Hamid Haidar & Kunhi Mohammed |
| Telugu (తెలుగు) | `te` | 227 Abder-Rahim ibn Muhammad |
| Gujarati (ગુજરાતી) | `gu` | 225 Rabila Al-Umry |
| Marathi (मराठी) | `mr` | 226 Muhammad Shafi'i Ansari |
| Kannada (ಕನ್ನಡ) | `kn` | 771 Kannada Translation |
| Assamese (অসমীয়া) | `as` | 120 Rafeequl Islam Habibur-Rahman |
| Nepali (नेपाली) | `ne` | 108 Ahl al-Hadith Society of Nepal |
| Sinhala (සිංහල) | `si` | 9007 Rowwad Translation Center (`sinhalese_mahir`) · 228 Ruwwad Center |
| Sindhi (سنڌي) | `sd` | 238 Taj Mehmood Amroti |
| Pashto (پښتو) | `ps` | 118 Zakaria Abulsalam |
| Persian (فارسی) | `fa` | 9005 Rowwad Translation Center (`persian_ih`) · 135 IslamHouse · 29 Hussein Taji Kal Dari |
| Albanian (Shqip) | `sq` | 89 Sherif Ahmeti · 88 Hasan Efendi Nahi |
| Amharic (አማርኛ) | `am` | 87 Sadiq and Sani |
| Azerbaijani (Azərbaycanca) | `az` | 9011 Alikhan Musayev, revised (`azeri_musayev`) · 75 Alikhan Musayev |
| Bosnian (Bosanski) | `bs` | 126 Besim Korkut |
| Bulgarian (Български) | `bg` | 237 Tzvetan Theophanov |
| Chinese (中文) | `zh-Hans` | 56 Ma Jian |
| Czech (Čeština) | `cs` | 26 Czech Translation |
| Dhivehi (ދިވެހި) | `dv` | 86 Office of the President, Maldives |
| Dutch (Nederlands) | `nl` | 9006 Dutch Islamic Center (`dutch_center`) · 235 Malak Faris Abdalsalaam · 144 Sofian S. Siregar |
| Filipino | `fil` | 9010 Rowwad Translation Center (`tagalog_rwwad`) · 211 Dar Al-Salam Center |
| Finnish (Suomi) | `fi` | 30 Finnish Translation |
| French (Français) | `fr` | 9003 Rashid Maash (`french_rashid`) · 31 Muhammad Hamidullah · 136 Montada Islamic Foundation |
| German (Deutsch) | `de` | 27 Bubenheim & Nadeem · 208 Abu Reda Muhammad ibn Ahmad |
| Hausa | `ha` | 32 Abubakar Gumi |
| Hebrew (עברית) | `he` | 233 Dar Al-Salam Center |
| Indonesian (Bahasa Indonesia) | `id` | 33 Ministry of Islamic Affairs · 134 King Fahad Quran Complex |
| Italian (Italiano) | `it` | 153 Hamza Roberto Piccardo |
| Japanese (日本語) | `ja` | 35 Ryoichi Mita · 218 Saeed Sato |
| Kazakh (Қазақша) | `kk` | 222 Khalifa Altay |
| Korean (한국어) | `ko` | 219 Hamed Choi |
| Kurdish (کوردی) | `ckb` | 81 Burhan Muhammad-Amin · 143 Muhammad Saleh Bamoki |
| Malay (Bahasa Melayu) | `ms` | 39 Abdullah Muhammad Basmeih |
| Norwegian (Norsk) | `no` | 41 Norwegian Translation |
| Oromo (Afaan Oromoo) | `om` | 111 Ghali Apapur Apaghuna |
| Polish (Polski) | `pl` | 42 Józef Bielawski |
| Portuguese (Português) | `pt` | 9004 Helmi Nasr, revised (`portuguese_nasr`) · 103 Helmi Nasr · 43 Samir El-Hayek |
| Romanian (Română) | `ro` | 44 George Grigore · 782 Islamic and Cultural League |
| Russian (Русский) | `ru` | 45 Elmir Kuliev |
| Somali (Soomaali) | `so` | 9009 Abdullah Hasan Yaqoub (`somali_yacob`) · 46 Mahmud Muhammad Abduh |
| Spanish (Español) | `es` | 83 Isa Garcia · 140 Montada Islamic Foundation |
| Swahili (Kiswahili) | `sw` | 49 Ali Muhsin Al-Barwani |
| Swedish (Svenska) | `sv` | 48 Knut Bernström |
| Tajik (Тоҷикӣ) | `tg` | 74 Abdolmohammad Ayati · 139 Khawaja Mirof & Khawaja Mir |
| Thai (ไทย) | `th` | 51 King Fahad Quran Complex |
| Turkish (Türkçe) | `tr` | 77 Diyanet · 112 Shaban Britch · 52 Elmalılı Hamdi Yazır |
| Ukrainian (Українська) | `uk` | 217 Mikhailo Yaqubovic |
| Uyghur (ئۇيغۇرچە) | `ug` | 76 Muhammad Saleh |
| Uzbek (Oʻzbekcha) | `uz` | 127 Muhammad Sodik Muhammad Yusuf · 55 Muhammad Sodik Muhammad Yusuf (Latin) |
| Vietnamese (Tiếng Việt) | `vi` | 9008 Rowwad Translation Center (`vietnamese_rwwad`) · 220 Ruwwad Center |
| Yoruba (Yorùbá) | `yo` | 125 Abu Rahimah Mikael Aykyuni |

---

## Open points

**To decide**

1. **Decided: [A5](README.md#7-agreed-android-rules).** **Reciting along has no way to start** (section 13). Leave it out, or build it on the recitation model?
2. **Decided: [A3](README.md#7-agreed-android-rules).** **Which extra fonts** replace Apple's four on Android (section 5)?
3. **Decided: [A1](README.md#7-agreed-android-rules).** **Profiles share everything here.** Bookmarks, place, reciter and font are the same for a parent and each child. Keep, or separate on Android?

**Looks like a fault on iOS: do not copy**

4. **Place not saved at the top of a surah.** The flowing reader saves only once an ayah passes the header. Open Al-Mulk, read without scrolling, leave: Today still shows the previous surah.
5. **"Show Translation" and the voice can disagree.** The switch in View Options changes only `quran.showTranslation`, so a translation can still be read aloud after its text is hidden.
6. **The mushaf band can stay behind.** Tap an ayah and press Play in the bar: the highlight is not cleared and wins over the recited ayah, so the band stays while the word mark moves on. "Play from This Ayah" does clear it.
7. **One word late in three ayat.** In 2:181, 8:6 and 13:37 the Indo-Pak text has one word more than the reciters' timings (section 1). From `مَا` on, the mark is one word behind in the Indo-Pak text. In the Madinah text it is right. On Android, map positions after the split by one.
8. **Missing Basmalas in the 16-line mushaf.** The layout has a Basmala row for only 30 surahs, and iOS draws only those. In 82 surahs none is shown (such as Al Imran). Possibly the printed Taj page puts it inside the title line. Check against a printed copy, and show it in the title box if so.
9. **A stop can be missed.** Stopping a reciter's surah while its timings are still loading does not cancel it, because the audio download does not exist yet.
10. **Endless spinner in reader search.** If typing changes from Arabic to other letters within the 200 ms wait, the "searching" state is not cleared, so a spinner can stay instead of "No Results".
11. **Resume pulls back.** Swiping to another page during recitation is undone at the next word (section 4). Perhaps intended; a "Return to recitation" button would be kinder.

**To check**

12. **Page font licence.** The bundled Madinah font's licence is known; that of the 604 page fonts, and hosting copies of them, is not stated in the project.
13. **Recitation and translation rights** for storing and offering downloads on Android (EveryAyah, Quran.com).
14. **Search server.** `duare-shariye.fly.dev` belongs to the older LMS project. Confirm that it stays available for this app.
15. **Unused code:** `QuranAPI.verses` and `QuranAPI.chapterAudio` in `API.swift` are not called. Skip them.
