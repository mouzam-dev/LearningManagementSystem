import { HttpClient } from '@angular/common/http';
import { Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { AuthService } from '../auth/auth.service';
import { environment } from '../../environments/environment';
import { MARKS, Mark } from './qaida-audio';

/** How a try went, by the checker on the server (recite/qaida.py), as the iPhone app judges it. */
export type Verdict = 'same' | 'close' | 'different' | 'nothing';

export interface MarkResult {
  start: number;
  label: string;
  verdict: Verdict;
  tries: number;
}

export interface Practice {
  id: string;
  lesson: number;
  date: string;
  /** Only the missed ones of an earlier practice, by their start. */
  only?: number[];
  results: MarkResult[];
  finished: boolean;
}

export const TRIES = 3;

/** The letters and words a practice goes through: not headings, nor the long duas the model cannot take. */
export function practiceMarks(lesson: number, only?: number[]): Mark[] {
  const seen = new Set<number>();
  return MARKS.filter((m) => {
    // A passage that runs on to the next page is one mark read once.
    if (m.lesson !== lesson || seen.has(m.start) || m.end - m.start > 10 || /^lesson /i.test(m.label)) return false;
    seen.add(m.start);
    return !only || only.includes(m.start);
  });
}

/** Correct counts whole, nearly half. */
export function score(results: MarkResult[]): number {
  return results.length ? results.reduce((s, r) => s + (r.verdict === 'same' ? 1 : r.verdict === 'close' ? 0.5 : 0), 0) / results.length : 0;
}

export const stars = (s: number) => (s >= 0.9 ? 3 : s >= 0.75 ? 2 : s >= 0.5 ? 1 : 0);

/**
 * Qaida practices and their results.
 * shortcut: kept in this browser only (like the iPhone app keeps them on the phone), move to the API to sync devices.
 */
@Injectable({ providedIn: 'root' })
export class QaidaPracticeStore {
  private readonly auth = inject(AuthService);
  private readonly http = inject(HttpClient);
  private readonly saved = signal<Practice[]>([]);
  readonly practices = computed(() => this.saved());

  constructor() {
    // Signing in as someone else on this browser shows their practices.
    effect(() => {
      this.auth.user();
      untracked(() => this.saved.set(this.read()));
    });
  }

  private get key(): string {
    return `qaidaPractice.${this.auth.user()?.id ?? 'guest'}`;
  }

  /** One try (16 kHz, 16-bit, mono) at a mark. */
  async check(mark: Mark, sound: Blob): Promise<Verdict> {
    const answer = await firstValueFrom(
      this.http.post<{ likeness: Verdict }>(`${environment.apiUrl}/recite/qaida`, sound, { params: { lesson: mark.lesson, start: mark.start } }),
    );
    return answer.likeness;
  }

  get(id: string): Practice | undefined {
    return this.saved().find((p) => p.id === id);
  }

  begin(lesson: number, only?: number[]): Practice {
    const practice: Practice = { id: crypto.randomUUID(), lesson, date: new Date().toISOString(), only, results: [], finished: false };
    this.write([...this.saved(), practice]);
    return practice;
  }

  add(id: string, result: MarkResult, finished: boolean): void {
    this.write(this.saved().map((p) => (p.id === id ? { ...p, results: [...p.results, result], finished } : p)));
  }

  remove(id: string): void {
    this.write(this.saved().filter((p) => p.id !== id));
  }

  private read(): Practice[] {
    try {
      const saved = JSON.parse(localStorage.getItem(this.key) ?? '[]');
      return Array.isArray(saved) ? saved : [];
    } catch {
      return []; // a damaged copy: start afresh rather than break the page
    }
  }

  private write(practices: Practice[]): void {
    this.saved.set(practices);
    try {
      localStorage.setItem(this.key, JSON.stringify(practices));
    } catch {
      // Storage full or blocked: kept for this visit.
    }
  }
}
