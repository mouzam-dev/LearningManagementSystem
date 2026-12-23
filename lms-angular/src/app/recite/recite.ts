import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  OnDestroy,
  OnInit,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';

import { RouterLink } from '@angular/router';

import { QuranChapter } from '../quran/quran.models';
import { QuranService } from '../quran/quran.service';
import { Microphone } from './microphone';
import { LessonStore } from './lessons';
import { Heard, HeardWord, ReciteService, WordLevel } from './recite.service';
import { TajweedPart, tajweedWords } from './tajweed';

const LAST_SURAH = 'recite.lastSurah';
const STRICT = 'recite.strict';
const REPEAT = 'recite.repeat';

/** The microphone's 16 kHz, 16-bit sound as a WAV file, to play back. */
function wav(parts: Blob[]): Blob {
  const size = parts.reduce((n, p) => n + p.size, 0);
  const head = new DataView(new ArrayBuffer(44));
  const text = (at: number, s: string) => [...s].forEach((c, i) => head.setUint8(at + i, c.charCodeAt(0)));
  text(0, 'RIFF'); head.setUint32(4, 36 + size, true); text(8, 'WAVEfmt ');
  head.setUint32(16, 16, true); head.setUint16(20, 1, true); head.setUint16(22, 1, true);
  head.setUint32(24, 16000, true); head.setUint32(28, 32000, true); head.setUint16(32, 2, true); head.setUint16(34, 16, true);
  text(36, 'data'); head.setUint32(40, size, true);
  return new Blob([head, ...parts], { type: 'audio/wav' });
}
const EVERY = 300; // ms between pieces of sound

type State = 'ready' | 'starting' | 'listening' | 'stopped' | 'mistake' | 'lost' | 'finished' | 'failed';

interface Ayah {
  number: number;
  /** parts: the word with tajweed colours, when quran.com's text lines up with the checker's. */
  words: { index: number; text: string; parts?: TajweedPart[] }[];
}

/**
 * Recite from the screen: each word is followed live and reciting stops, with a buzzer, at the first mistake.
 * Memorize mode (/memorize) hides the text: words appear, with tajweed colours, as they are recited.
 */
@Component({
  selector: 'app-recite',
  standalone: true,
  imports: [RouterLink],
  templateUrl: './recite.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RecitePage implements OnInit, OnDestroy {
  private readonly api = inject(ReciteService);
  private readonly quran = inject(QuranService);
  private readonly lessons = inject(LessonStore);

  /** ?surah=112 opens that surah. */
  readonly surahParam = input<string>(undefined, { alias: 'surah' });
  /** ?lesson=…: a Qur'an lesson, its ayat only; its score is kept when it is finished. */
  readonly lessonParam = input<string>(undefined, { alias: 'lesson' });
  readonly lesson = computed(() => (this.lessonParam() ? this.lessons.lesson(this.lessonParam()!) : undefined));
  /** From the route's data: recite from memory. */
  readonly memorize = input(false);

  readonly chapters = signal<QuranChapter[]>([]);
  readonly surah = signal(1);
  readonly fromAyah = signal(1);
  readonly ayat = signal<Ayah[]>([]);
  readonly loading = signal(false);

  readonly state = signal<State>('ready');
  readonly message = signal('');
  /** What was heard at each word, by its place in the surah. */
  readonly heard = signal<Record<number, HeardWord>>({});
  /** The word being recited, or the one that stopped the recitation. */
  readonly current = signal(0);
  readonly level = signal(0);
  readonly playing = signal(false);
  /** Stop at doubtful words too, not only clear mistakes. On unless turned off, as before. */
  readonly strict = signal(localStorage.getItem(STRICT) !== '0');
  /** Words that stopped the recitation, kept after trying again so the mistakes stay marked. */
  readonly missed = signal<Readonly<Record<number, HeardWord>>>({});
  /** Memorize: words shown by a hint or a mistake. */
  readonly hints = signal<ReadonlySet<number>>(new Set());

  /** Nazra lessons: the reciter reads each ayah and the student repeats it. */
  readonly repeat = signal(localStorage.getItem(REPEAT) === '1');
  /** Repeating: the ayah being repeated now; 0 otherwise. */
  readonly turn = signal(0);
  /** The student's own voice, this go, to hear back. Kept on this page only. */
  readonly recorded = signal<Blob[]>([]);
  readonly quiz = computed(() => (this.lesson()?.quiz ? this.lessons.quiz(this.lesson()!.quiz!) : undefined));
  /** In a quiz: this question's place, and the question after it. */
  readonly question = computed(() => {
    const q = this.quiz(), l = this.lesson();
    if (!q || !l) return undefined;
    const at = q.questions.indexOf(l.id);
    return { number: at + 1, of: q.questions.length, next: q.questions[at + 1] };
  });

  /** The ayat on screen: a lesson's only. */
  readonly shownAyat = computed(() => {
    const l = this.lesson();
    return l ? this.ayat().filter((a) => a.number >= l.from && a.number <= l.to) : this.ayat();
  });
  /** The place of the word after the last one of the lesson (or surah). */
  readonly lessonEnd = computed(() => {
    const last = this.shownAyat().at(-1);
    return last ? last.words[last.words.length - 1].index + 1 : this.words().length;
  });
  /** The place of the word after the last one to recite now: when repeating, the end of this ayah. */
  readonly end = computed(() => {
    const ayah = this.turn() ? this.ayat().find((a) => a.number === this.turn()) : undefined;
    return ayah ? ayah.words[ayah.words.length - 1].index + 1 : this.lessonEnd();
  });
  /** A finished lesson's score: words recited right, of all its words. */
  readonly score = signal<number | undefined>(undefined);
  readonly words = computed(() => this.ayat().flatMap((a) => a.words.map((w) => ({ ...w, ayah: a.number }))));
  readonly currentAyah = computed(() => this.words()[this.current()]?.ayah ?? 1);
  readonly running = computed(() => this.state() === 'starting' || this.state() === 'listening');
  readonly progress = computed(() => {
    const start = this.shownAyat()[0]?.words[0].index ?? 0;
    return (100 * (this.current() - start)) / Math.max(1, this.end() - start);
  });
  readonly mistake = computed(() => (this.state() === 'mistake' ? this.heard()[this.current()] : undefined));
  /** Every mistake of this go, in reading order: the ones that stopped you, then the doubtful ones. */
  readonly mistakes = computed(() => {
    const all = { ...this.missed() };
    for (const w of Object.values(this.heard())) if (w.level !== 'ok' && !(w.index in all)) all[w.index] = w;
    return Object.values(all).sort((a, b) => a.index - b.index);
  });

  private readonly text = viewChild<ElementRef<HTMLElement>>('text');
  private readonly player = new Audio();
  private mic?: Microphone;
  private timer?: ReturnType<typeof setInterval>;
  private awake?: WakeLockSentinel;
  private loads = 0;

  constructor() {
    // The next quiz question is this same page with another ?lesson: open it afresh.
    let shown: string | undefined;
    effect(() => {
      const id = this.lessonParam();
      untracked(() => {
        if (shown !== undefined && id && id !== shown) {
          this.stop();
          void this.open(this.lesson()?.surah ?? this.surah());
        }
        shown = id ?? '';
      });
    });
  }

  ngOnInit(): void {
    this.player.onended = this.player.onpause = () => this.playing.set(false);
    this.quran.getChapters().subscribe({ next: (c) => this.chapters.set(c), error: () => {} });
    const wanted = Number(this.lesson()?.surah ?? this.surahParam() ?? localStorage.getItem(LAST_SURAH));
    void this.open(Number.isInteger(wanted) && wanted >= 1 && wanted <= 114 ? wanted : 1);
  }

  ngOnDestroy(): void {
    this.silence();
    this.mic?.close();
    this.mic = undefined;
  }

  async open(surah: number): Promise<void> {
    const load = ++this.loads;
    this.player.pause();
    this.surah.set(surah);
    localStorage.setItem(LAST_SURAH, String(surah));
    this.ayat.set([]);
    this.loading.set(true);
    this.reset(this.lesson()?.from ?? 1);
    try {
      // The colours are a nicety: without them (offline quran.com) the plain text still works.
      const [ayat, tajweed] = await Promise.all([this.api.ayat(surah), this.api.tajweed(surah).catch(() => [] as string[])]);
      if (load !== this.loads) return; // another surah was chosen meanwhile
      let index = 0;
      this.ayat.set(ayat.map((words, i) => {
        const coloured = tajweed[i] ? tajweedWords(tajweed[i]) : [];
        const fits = coloured.length === words.length; // 2 ayat of 6,236 are split differently: plain there
        return { number: i + 1, words: words.map((text, w) => ({ index: index++, text, parts: fits ? coloured[w] : undefined })) };
      }));
      if (this.lesson()) this.reset(this.lesson()!.from);
    } catch (e) {
      if (load === this.loads) this.fail(e);
    } finally {
      if (load === this.loads) this.loading.set(false);
    }
  }

  /** Starts over from this ayah on the next Recite. */
  reset(ayah: number): void {
    this.fromAyah.set(ayah);
    this.heard.set({});
    this.missed.set({});
    this.hints.set(new Set());
    this.score.set(undefined);
    this.turn.set(0);
    this.recorded.set([]);
    this.state.set('ready');
    this.goTo(this.firstWord(ayah));
  }

  recite(): void {
    if (!this.ayat().length) {
      void this.open(this.surah());
      return;
    }
    // A lesson starts over afresh, so an earlier go's mistakes do not count again.
    if (this.lesson() && this.state() !== 'ready') this.reset(this.lesson()!.from);
    if (this.lesson() && this.repeat() && !this.memorize()) {
      void this.repeatAyah(this.lesson()!.from);
      return;
    }
    void this.start(this.firstWord(this.fromAyah()));
  }

  setRepeat(on: boolean): void {
    this.repeat.set(on);
    localStorage.setItem(REPEAT, on ? '1' : '0');
  }

  /** Repeating: the reciter reads the ayah, then the student's turn. */
  private async repeatAyah(ayah: number): Promise<void> {
    this.turn.set(ayah);
    this.goTo(this.firstWord(ayah));
    this.state.set('starting');
    await this.playAyah(ayah);
    if (this.turn() === ayah && this.state() === 'starting') {
      this.state.set('ready');
      void this.start(this.firstWord(ayah));
    }
  }

  /** Plays one ayah by the reciter; resolves when it ends, or fails. */
  private playAyah(ayah: number): Promise<void> {
    this.player.src = `https://everyayah.com/data/Husary_64kbps/${[this.surah(), ayah].map((n) => String(n).padStart(3, '0')).join('')}.mp3`;
    this.playing.set(true);
    return new Promise<void>((done) => {
      this.player.addEventListener('ended', () => done(), { once: true });
      this.player.addEventListener('error', () => done(), { once: true });
      this.player.addEventListener('pause', () => done(), { once: true }); // stopped meanwhile
      this.player.play().catch(() => done());
    }).then(() => this.playing.set(false));
  }

  /** The student's own recitation of this go. */
  hearYourself(): void {
    if (this.playing()) {
      this.player.pause();
      return;
    }
    URL.revokeObjectURL(this.player.src);
    this.player.src = URL.createObjectURL(wav(this.recorded()));
    this.playing.set(true);
    this.player.play().catch(() => this.playing.set(false));
  }

  /** After a mistake: go on from that word. */
  goOn(): void {
    void this.start(this.current());
  }

  /** The checker was wrong: accept the word and go on after it. */
  acceptWord(): void {
    const at = this.current();
    this.heard.update((h) => ({ ...h, [at]: { ...h[at], level: 'ok', notes: [] } }));
    this.missed.update(({ [at]: _, ...rest }) => rest);
    if (at + 1 < this.end()) void this.start(at + 1);
    else this.finish();
  }

  stop(): void {
    this.silence();
    this.mic?.close();
    this.mic = undefined;
    this.state.set('stopped');
  }

  listen(ayah = this.currentAyah()): void {
    if (this.playing()) {
      this.player.pause();
      return;
    }
    const file = [this.surah(), ayah].map((n) => String(n).padStart(3, '0')).join('');
    this.player.src = `https://everyayah.com/data/Husary_64kbps/${file}.mp3`;
    this.playing.set(true);
    this.player.play().catch(() => this.playing.set(false));
  }

  setStrict(on: boolean): void {
    this.strict.set(on);
    localStorage.setItem(STRICT, on ? '1' : '0');
  }

  /** The reciter's reading of one word, to hear how it should sound. */
  hearWord(index: number): void {
    const word = this.words()[index];
    const ayah = this.ayat().find((a) => a.number === word?.ayah);
    if (!word || !ayah) return;
    const place = ayah.words.findIndex((w) => w.index === index) + 1;
    const file = [this.surah(), ayah.number, place].map((n) => String(n).padStart(3, '0')).join('_');
    this.player.src = `https://audio.qurancdn.com/wbw/${file}.mp3`;
    this.playing.set(true);
    this.player.play().catch(() => this.playing.set(false));
  }

  levelOf(index: number): WordLevel | undefined {
    return this.heard()[index]?.level;
  }

  /** Red: stopped the recitation, now or earlier in this go. */
  isMistake(index: number): boolean {
    return this.levelOf(index) === 'likely' || index in this.missed();
  }

  /** What went wrong, in plain words. */
  reason(w: HeardWord): string {
    const notes = w.notes ?? [];
    if (notes[0]?.startsWith('skipped')) return 'You skipped this.';
    if (!notes.length) return w.level === 'likely' ? 'This did not sound right.' : 'Not sure about this word.';
    return notes.length > 2 ? 'I heard something else here.' : notes.join('; ');
  }

  /** Tap a word in the list: scroll the text to it. */
  showWord(index: number): void {
    this.text()?.nativeElement.querySelector(`[data-word="${index}"]`)?.scrollIntoView({ block: 'center', behavior: 'smooth' });
  }

  chapterName(surah: number): string {
    return this.chapters().find((c) => c.id === surah)?.nameSimple ?? `Surah ${surah}`;
  }

  /** Memorize: is this word on screen yet? */
  shown(index: number): boolean {
    return !this.memorize() || this.state() === 'finished' || index < this.current() || index in this.heard() || this.hints().has(index);
  }

  /** Memorize: show an ayah's number once its last word is on screen. */
  ayahShown(a: Ayah): boolean {
    return this.shown(a.words[a.words.length - 1].index);
  }

  /** Memorize, when stuck: the next few hidden words. */
  hint(count = 3): void {
    const next = this.words().filter((w) => !this.shown(w.index)).slice(0, count);
    this.hints.update((h) => new Set([...h, ...next.map((w) => w.index)]));
  }

  /** Memorize: the rest of the ayah being recited. */
  showAyah(): void {
    const ayah = this.ayat().find((a) => a.number === this.currentAyah());
    if (ayah) this.hints.update((h) => new Set([...h, ...ayah.words.map((w) => w.index)]));
  }

  private firstWord(ayah: number): number {
    return this.ayat().find((a) => a.number === ayah)?.words[0].index ?? 0;
  }

  private goTo(index: number): void {
    if (this.current() === index && this.state() === 'listening') return;
    this.current.set(index);
    const word = this.text()?.nativeElement.querySelector(`[data-word="${index}"]`);
    if (!word) return;
    // The upper third: clear of the result panel. A long way off, jump: a slow glide would miss the word.
    const way = word.getBoundingClientRect().top - window.innerHeight / 3;
    if (Math.abs(way) > 8) window.scrollBy({ top: way, behavior: Math.abs(way) > window.innerHeight / 2 ? 'instant' : 'smooth' });
  }

  private async start(word: number): Promise<void> {
    if (this.running()) return;
    this.player.pause();
    this.heard.update((h) => Object.fromEntries(Object.entries(h).filter(([i]) => Number(i) < word)));
    this.state.set('starting');
    this.goTo(word);
    const mic = (this.mic = new Microphone());
    // Both at once: the checker may still be waking up while the person answers the microphone question.
    const [opened, started] = await Promise.allSettled([mic.open(), this.api.start(this.surah(), word, this.strict())]);
    if (this.mic !== mic) {
      mic.close(); // stopped, or left the page, meanwhile
      return;
    }
    if (opened.status === 'rejected' || started.status === 'rejected') {
      mic.close();
      this.mic = undefined;
      if (opened.status === 'rejected') this.fail('Please allow the microphone for this site, then try again.');
      else this.fail((started as PromiseRejectedResult).reason);
      return;
    }
    this.state.set('listening');
    navigator.wakeLock?.request('screen').then((lock) => {
      if (this.mic === mic) this.awake = lock;
      else void lock.release();
    }, () => {});
    let busy = false;
    this.timer = setInterval(async () => {
      if (busy) return; // a slow answer: the next piece is simply longer
      const piece = mic.take();
      if (!piece) return;
      this.level.set(Math.min(1, piece.level * 2));
      this.recorded.update((r) => [...r, piece.sound]);
      busy = true;
      try {
        const answer = await this.api.feed(started.value.id, piece.sound);
        if (this.mic === mic) this.take(answer);
      } catch (e) {
        if (this.mic !== mic) return;
        mic.buzzAndClose();
        this.silence();
        this.mic = undefined;
        this.fail(e);
      }
      busy = false;
    }, EVERY);
  }

  private take(answer: Heard): void {
    if (answer.words.length) {
      this.heard.update((h) => ({ ...h, ...Object.fromEntries(answer.words.map((w) => [w.index, w])) }));
    }
    // A lesson ends at its last ayah, before the surah does.
    if (answer.state === 'listening' && answer.done >= this.end()) answer = { ...answer, state: 'finished', done: this.end() - 1 };
    if (answer.state === 'listening') {
      this.goTo(Math.min(answer.at, this.words().length - 1));
      return;
    }
    if (answer.state === 'finished') this.mic?.close();
    else this.mic?.buzzAndClose();
    this.silence();
    this.mic = undefined;
    if (answer.state === 'finished') this.finish();
    else this.state.set(answer.state);
    this.goTo(answer.done);
    // Memorize: keep the word they missed on screen, so they see what it should have been.
    if (answer.state !== 'finished') this.hints.update((h) => new Set([...h, answer.done]));
    const stopped = this.heard()[answer.done];
    if (answer.state === 'mistake' && stopped) this.missed.update((m) => ({ ...m, [answer.done]: stopped }));
  }

  /** Done: a lesson keeps its score, the words that stopped the recitation counting as wrong. */
  private finish(): void {
    const l = this.lesson();
    // Repeating: on to the next ayah, read first by the reciter.
    if (l && this.turn() && this.turn() < l.to) {
      void this.repeatAyah(this.turn() + 1);
      return;
    }
    this.turn.set(0);
    this.state.set('finished');
    if (!l) return;
    const start = this.firstWord(l.from), all = this.lessonEnd() - start;
    const wrong = Object.keys(this.missed()).filter((i) => +i >= start && +i < this.lessonEnd()).length;
    this.score.set(1 - wrong / Math.max(1, all));
    this.lessons.record(l.id, this.score()!);
  }

  /** Stops sending; the microphone itself is closed by the caller. */
  private silence(): void {
    clearInterval(this.timer);
    this.level.set(0);
    this.player.pause();
    void this.awake?.release();
    this.awake = undefined;
  }

  private fail(reason: unknown): void {
    const said = reason instanceof HttpErrorResponse ? reason.error?.message : undefined;
    this.message.set(
      typeof reason === 'string' ? reason : (said ?? 'No connection to the checker. Check your internet and try again.'),
    );
    this.state.set('failed');
  }
}
