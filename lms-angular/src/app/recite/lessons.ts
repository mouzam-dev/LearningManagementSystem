import { Injectable, computed, effect, inject, signal, untracked } from '@angular/core';

import { AuthService } from '../auth/auth.service';

/**
 * Daily Qur'an lessons, as in the iPhone app: Nazra reads from the page from Al-Fatihah on; Hifz memorises from
 * An-Nas back to Al-Fatihah. A lesson is passed at 70% of its words recited right; Hifz then revises earlier lessons.
 * shortcut: kept in this browser only (like the iPhone app keeps them on the phone), move to the API to sync devices.
 */
export type Practice = 'nazra' | 'hifz';

export interface LessonAttempt {
  date: string;
  /** Words recited right, of all the words, 0..1. */
  score: number;
}

export interface QuranLesson {
  id: string;
  practice: Practice;
  surah: number;
  from: number;
  to: number;
  created: string;
  attempts: LessonAttempt[];
}

export interface Track {
  /** Where the next lesson starts. */
  surah: number;
  ayah: number;
  /** Words in a day's lesson. */
  words: number;
}

interface Saved {
  lessons: QuranLesson[];
  tracks: Partial<Record<Practice, Track>>;
}

export const PASS = 0.7;
/** About ten words to a line of the 15-line mushaf. */
export const WORDS_PER_LINE = 10;

export const passed = (l: QuranLesson) => l.attempts.some((a) => a.score >= PASS - 0.0001);
export const best = (l: QuranLesson) => Math.max(0, ...l.attempts.map((a) => a.score));
/** When it was first passed. */
const learnt = (l: QuranLesson) => l.attempts.find((a) => a.score >= PASS - 0.0001)?.date;
const day = (iso: string | Date) => new Date(iso).toDateString();

/** The surah that comes after this one in a practice; undefined at the end of the Qur'an. */
export function nextSurah(practice: Practice, surah: number): number | undefined {
  const next = practice === 'hifz' ? surah - 1 : surah + 1;
  return next >= 1 && next <= 114 ? next : undefined;
}

/** The first surah of a practice. */
export const firstSurah = (practice: Practice) => (practice === 'hifz' ? 114 : 1);

/**
 * The ayat of the next lesson in one surah, from `from`: about `budget` words, at least one ayah.
 * `words` holds the words of each ayah of the surah.
 */
export function lessonRange(words: number[], from: number, budget: number): { from: number; to: number } {
  let to = from, total = words[from - 1] ?? 0;
  while (to < words.length && total + words[to] <= budget) total += words[to++];
  return { from, to };
}

/**
 * Hifz revision, besides the new lesson: the last three lessons learnt before today (sabqi), and one older one
 * (manzil), another each day so that all come round.
 */
export function revision(lessons: QuranLesson[], now = new Date()): { recent: QuranLesson[]; older?: QuranLesson } {
  const known = lessons
    .filter((l) => l.practice === 'hifz' && learnt(l) && day(learnt(l)!) !== day(now))
    .sort((a, b) => learnt(a)!.localeCompare(learnt(b)!));
  const recent = known.slice(-3).reverse(), rest = known.slice(0, -3);
  const today = Math.floor(now.getTime() / 86_400_000);
  return { recent, older: rest.length ? rest[today % rest.length] : undefined };
}

/** Days in a row with practice, up to today, or up to yesterday while today has none yet. */
export function streak(lessons: QuranLesson[], now = new Date()): number {
  const days = new Set(lessons.flatMap((l) => l.attempts.map((a) => day(a.date))));
  const at = new Date(now);
  if (!days.has(day(at))) at.setDate(at.getDate() - 1);
  let count = 0;
  while (days.has(day(at))) {
    count++;
    at.setDate(at.getDate() - 1);
  }
  return count;
}

@Injectable({ providedIn: 'root' })
export class LessonStore {
  private readonly auth = inject(AuthService);
  private readonly saved = signal<Saved>(this.read());

  readonly lessons = computed(() => this.saved().lessons);

  constructor() {
    // Signing in as someone else on this browser shows their lessons.
    effect(() => {
      this.auth.user();
      untracked(() => this.saved.set(this.read()));
    });
  }

  /** Each person on a shared browser has their own lessons. */
  private get key(): string {
    return `quranLessons.${this.auth.user()?.id ?? 'guest'}`;
  }

  track(practice: Practice): Track | undefined {
    return this.saved().tracks[practice];
  }

  of(practice: Practice): QuranLesson[] {
    return this.lessons().filter((l) => l.practice === practice);
  }

  lesson(id: string): QuranLesson | undefined {
    return this.lessons().find((l) => l.id === id);
  }

  /** The lesson to do now: the first one not passed yet. */
  current(practice: Practice): QuranLesson | undefined {
    return this.of(practice).find((l) => !passed(l));
  }

  setTrack(practice: Practice, track: Track): void {
    this.write({ ...this.saved(), tracks: { ...this.saved().tracks, [practice]: track } });
  }

  /** Adds a lesson and moves the track on past it. */
  add(practice: Practice, surah: number, from: number, to: number, ayatInSurah: number): QuranLesson {
    const lesson: QuranLesson = { id: crypto.randomUUID(), practice, surah, from, to, created: new Date().toISOString(), attempts: [] };
    const track = this.track(practice)!;
    const after = nextSurah(practice, surah);
    // Past the last ayah of the last surah: the whole Qur'an is planned.
    const next = to < ayatInSurah ? { surah, ayah: to + 1 } : after ? { surah: after, ayah: 1 } : { surah, ayah: ayatInSurah + 1 };
    this.write({
      lessons: [...this.lessons(), lesson],
      tracks: { ...this.saved().tracks, [practice]: { ...track, ...next } },
    });
    return lesson;
  }

  record(id: string, score: number): void {
    const attempt = { date: new Date().toISOString(), score: Math.max(0, Math.min(1, score)) };
    this.write({ ...this.saved(), lessons: this.lessons().map((l) => (l.id === id ? { ...l, attempts: [...l.attempts, attempt] } : l)) });
  }

  remove(id: string): void {
    this.write({ ...this.saved(), lessons: this.lessons().filter((l) => l.id !== id) });
  }

  private read(): Saved {
    try {
      const saved = JSON.parse(localStorage.getItem(this.key) ?? 'null') as Saved | null;
      if (saved?.lessons && saved.tracks) return saved;
    } catch {
      // A damaged copy: start afresh rather than break the page.
    }
    return { lessons: [], tracks: {} };
  }

  private write(saved: Saved): void {
    this.saved.set(saved);
    try {
      localStorage.setItem(this.key, JSON.stringify(saved));
    } catch {
      // Storage full or blocked: kept for this visit.
    }
  }
}
