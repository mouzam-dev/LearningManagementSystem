import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { Router } from '@angular/router';

import { QuranChapter } from '../quran/quran.models';
import { QuranService } from '../quran/quran.service';
import {
  LessonStore,
  PASS,
  Practice,
  QuranLesson,
  WORDS_PER_LINE,
  best,
  firstSurah,
  lessonRange,
  passed,
  revision,
  streak,
} from './lessons';
import { ReciteService } from './recite.service';

/** Daily Nazra and Hifz lessons: set where you are and how much a day, then recite each day's lesson. */
@Component({
  selector: 'app-lessons',
  standalone: true,
  templateUrl: './lessons-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LessonsPage implements OnInit {
  private readonly store = inject(LessonStore);
  private readonly api = inject(ReciteService);
  private readonly quran = inject(QuranService);
  private readonly router = inject(Router);

  /** ?practice=nazra; Hifz unless said. */
  readonly practiceParam = input<string>(undefined, { alias: 'practice' });
  readonly practice = signal<Practice>('hifz');
  readonly chapters = signal<QuranChapter[]>([]);
  readonly editing = signal(false);
  readonly busy = signal(false);
  readonly message = signal('');

  readonly amounts = [2, 5, 10, 15];
  readonly pass = PASS;
  readonly best = best;
  readonly passed = passed;

  readonly track = computed(() => this.store.track(this.practice()));
  readonly lessons = computed(() => this.store.lessons().filter((l) => l.practice === this.practice()));
  readonly current = computed(() => this.lessons().find((l) => !passed(l)));
  readonly doneToday = computed(() =>
    this.lessons().some((l) => l.attempts.some((a) => a.score >= PASS - 0.0001 && new Date(a.date).toDateString() === new Date().toDateString())),
  );
  readonly revise = computed(() => (this.practice() === 'hifz' ? revision(this.lessons()) : { recent: [] }));
  readonly history = computed(() => [...this.lessons()].reverse());
  readonly stats = computed(() => {
    const done = this.lessons().filter(passed);
    return { lessons: done.length, ayat: done.reduce((n, l) => n + l.to - l.from + 1, 0), streak: streak(this.lessons()) };
  });
  /** Where the next lesson starts, past the end once the whole Qur'an is planned. */
  readonly finished = signal(false);

  // The setup form.
  readonly formSurah = signal(114);
  readonly formAyah = signal(1);
  readonly formLines = signal(5);

  ngOnInit(): void {
    this.choose(this.practiceParam() === 'nazra' ? 'nazra' : 'hifz');
    this.quran.getChapters().subscribe({ next: (c) => this.chapters.set(c), error: () => {} });
  }

  choose(practice: Practice): void {
    this.practice.set(practice);
    this.finished.set(false);
    this.message.set('');
    const t = this.track();
    this.formSurah.set(t?.surah ?? firstSurah(practice));
    this.formAyah.set(t?.ayah ?? 1);
    this.formLines.set(t ? Math.round(t.words / WORDS_PER_LINE) : 5);
    this.editing.set(!t);
  }

  name(surah: number): string {
    return this.chapters().find((c) => c.id === surah)?.nameSimple ?? `Surah ${surah}`;
  }

  title(l: QuranLesson): string {
    return `${this.name(l.surah)} · ${l.from === l.to ? `Ayah ${l.from}` : `Ayat ${l.from}–${l.to}`}`;
  }

  ayatOf(surah: number): number[] {
    const count = this.chapters().find((c) => c.id === surah)?.versesCount ?? 1;
    return Array.from({ length: count }, (_, i) => i + 1);
  }

  save(): void {
    this.store.setTrack(this.practice(), { surah: this.formSurah(), ayah: this.formAyah(), words: this.formLines() * WORDS_PER_LINE });
    this.finished.set(false);
    this.editing.set(false);
  }

  /** Recite a lesson: Hifz from memory, Nazra from the page. */
  open(l: QuranLesson): void {
    void this.router.navigate([l.practice === 'hifz' ? '/memorize' : '/recite'], { queryParams: { lesson: l.id } });
  }

  /** Plans the next lesson from where the track is, and opens it. */
  async next(): Promise<void> {
    const t = this.track();
    if (!t || this.busy()) return;
    this.busy.set(true);
    this.message.set('');
    try {
      const words = (await this.api.ayat(t.surah)).map((a) => a.length);
      if (t.ayah > words.length) {
        this.finished.set(true);
        return;
      }
      const { from, to } = lessonRange(words, t.ayah, t.words);
      this.open(this.store.add(this.practice(), t.surah, from, to, words.length));
    } catch {
      this.message.set('Could not load the surah. Check your internet and try again.');
    } finally {
      this.busy.set(false);
    }
  }

  remove(l: QuranLesson): void {
    if (confirm(`Delete the lesson ${this.title(l)} and its results?`)) this.store.remove(l.id);
  }

  percent(score: number): string {
    return `${Math.round(score * 100)}%`;
  }
}
