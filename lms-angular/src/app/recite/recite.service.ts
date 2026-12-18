import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { environment } from '../../environments/environment';

/** ok: heard correctly. tip: a tajweed detail. maybe: check with a teacher. likely: a mistake, reciting stops. */
export type WordLevel = 'ok' | 'tip' | 'maybe' | 'likely';

export interface HeardWord {
  index: number;
  word: string;
  level: WordLevel;
  notes: string[];
}

export interface Heard {
  state: 'listening' | 'mistake' | 'lost' | 'finished';
  /** Words judged so far; after a mistake or when lost, the word to go on from. */
  done: number;
  /** The word being recited now, a little ahead of `done`. */
  at: number;
  words: HeardWord[];
}

@Injectable({ providedIn: 'root' })
export class ReciteService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/recite`;

  /** The words of a surah, one list per ayah. */
  ayat(surah: number): Promise<string[][]> {
    return firstValueFrom(this.http.get<string[][]>(`${this.base}/ayat`, { params: { surah } }));
  }

  start(surah: number, word: number, strict: boolean): Promise<{ id: number }> {
    return firstValueFrom(this.http.post<{ id: number }>(`${this.base}/start`, null, { params: { surah, word, strict } }));
  }

  /** Quran.com's tajweed-coloured text of a surah, one string per ayah. */
  tajweed(surah: number): Promise<string[]> {
    return firstValueFrom(
      this.http.get<{ verses: { text_uthmani_tajweed: string }[] }>(
        `https://api.quran.com/api/v4/quran/verses/uthmani_tajweed?chapter_number=${surah}`,
      ),
    ).then((r) => r.verses.map((v) => v.text_uthmani_tajweed));
  }

  feed(id: number, sound: Blob): Promise<Heard> {
    return firstValueFrom(this.http.post<Heard>(`${this.base}/feed`, sound, { params: { id } }));
  }
}
