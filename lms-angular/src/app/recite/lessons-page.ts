import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { Router } from '@angular/router';

import { saveFile } from '../core/native';
import { QuranChapter } from '../quran/quran.models';
import { QuranService } from '../quran/quran.service';
import {
  LessonStore,
  PASS,
  Practice,
  QuranLesson,
  Quiz,
  WORDS_PER_LINE,
  best,
  firstSurah,
  lessonRange,
  passed,
  quizQuestions,
  quizScore,
  revision,
  streak,
} from './lessons';

const WEEKDAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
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
  readonly lessons = computed(() => this.store.lessons().filter((l) => l.practice === this.practice() && !l.quiz));
  readonly weekdays = WEEKDAYS;
  readonly dayOff = computed(() => this.track()?.daysOff?.includes(new Date().getDay()) ?? false);
  readonly quizzes = computed(() => {
    this.store.lessons(); // results change with each try
    return this.store.quizzes(this.practice()).map((q) => {
      const questions = this.store.questionsOf(q);
      const done = questions.filter((l) => l.attempts.length).length;
      return { quiz: q, questions, done, score: quizScore(questions), finished: done === questions.length };
    }).reverse();
  });
  /** Whether enough is learnt for a quiz. */
  readonly canQuiz = computed(() => quizQuestions(this.lessons(), this.practice(), 1).length > 0);
  readonly current = computed(() => this.lessons().find((l) => !passed(l)));
  readonly doneToday = computed(() =>
    this.lessons().some((l) => l.attempts.some((a) => a.score >= PASS - 0.0001 && new Date(a.date).toDateString() === new Date().toDateString())),
  );
  readonly revise = computed(() => (this.practice() === 'hifz' ? revision(this.lessons()) : { recent: [] }));
  readonly history = computed(() => [...this.lessons()].reverse());
  readonly stats = computed(() => {
    const done = this.lessons().filter(passed);
    return { lessons: done.length, ayat: done.reduce((n, l) => n + l.to - l.from + 1, 0), streak: streak(this.store.lessons().filter((l) => l.practice === this.practice()), new Date(), this.track()?.daysOff) };
  });
  /** Where the next lesson starts, past the end once the whole Qur'an is planned. */
  readonly finished = signal(false);

  // The setup form.
  readonly formSurah = signal(114);
  readonly formAyah = signal(1);
  readonly formLines = signal(5);
  readonly formDaysOff = signal<number[]>([]);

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
    this.formDaysOff.set(t?.daysOff ?? []);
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
    this.store.setTrack(this.practice(), { surah: this.formSurah(), ayah: this.formAyah(), words: this.formLines() * WORDS_PER_LINE, daysOff: this.formDaysOff() });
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

  toggleDayOff(day: number): void {
    this.formDaysOff.update((d) => (d.includes(day) ? d.filter((x) => x !== day) : [...d, day].sort()));
  }

  /** A quiz of three places picked at random from what was learnt; opens its first question. */
  startQuiz(): void {
    const questions = quizQuestions(this.lessons(), this.practice());
    if (!questions.length) return;
    const quiz = this.store.makeQuiz(this.practice(), questions);
    this.open(this.store.lesson(quiz.questions[0])!);
  }

  /** Goes on with a quiz at its first question not tried yet. */
  continueQuiz(questions: QuranLesson[]): void {
    const next = questions.find((l) => !l.attempts.length) ?? questions[0];
    if (next) this.open(next);
  }

  removeQuiz(q: Quiz): void {
    if (confirm('Delete this quiz and its results?')) this.store.removeQuiz(q.id);
  }

  /** A picture of the progress and recent results, to save or send. */
  async report(): Promise<void> {
    const recent = this.history().slice(0, 12), quizzes = this.quizzes().slice(0, 5);
    const canvas = document.createElement('canvas');
    canvas.width = 1080;
    canvas.height = 420 + 56 * (recent.length + quizzes.length);
    const g = canvas.getContext('2d')!;
    g.fillStyle = '#ffffff';
    g.fillRect(0, 0, canvas.width, canvas.height);
    g.fillStyle = '#1c1917';
    g.font = 'bold 52px system-ui, sans-serif';
    g.fillText(`${this.practice() === 'hifz' ? 'Hifz' : 'Nazra'} report`, 60, 100);
    g.font = '30px system-ui, sans-serif';
    g.fillStyle = '#57534e';
    g.fillText(new Date().toDateString(), 60, 150);
    const s = this.stats();
    g.fillStyle = '#1c1917';
    g.font = 'bold 36px system-ui, sans-serif';
    g.fillText(`${s.lessons} lessons passed · ${s.ayat} ayat · ${s.streak} days in a row`, 60, 230);
    let y = 320;
    const row = (left: string, right: string, good: boolean) => {
      g.font = '32px system-ui, sans-serif';
      g.fillStyle = '#1c1917';
      g.fillText(left, 60, y);
      g.fillStyle = good ? '#15803d' : '#b45309';
      g.textAlign = 'right';
      g.fillText(right, 1020, y);
      g.textAlign = 'left';
      y += 56;
    };
    for (const l of recent) row(this.title(l), l.attempts.length ? `${passed(l) ? 'Passed' : 'Best'} ${this.percent(best(l))}` : 'To do', passed(l));
    if (quizzes.length) {
      y += 20;
      for (const q of quizzes) row(`Quiz · ${q.quiz.created.slice(0, 10)}`, q.finished ? this.percent(q.score) : 'Unfinished', q.score >= PASS);
    }
    const png = await new Promise<Blob | null>((done) => canvas.toBlob(done, 'image/png'));
    if (png) await saveFile(png, `${this.practice()}-report.png`);
  }

  remove(l: QuranLesson): void {
    if (confirm(`Delete the lesson ${this.title(l)} and its results?`)) this.store.remove(l.id);
  }

  percent(score: number): string {
    return `${Math.round(score * 100)}%`;
  }
}
