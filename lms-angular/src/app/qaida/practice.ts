import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, ElementRef, NgZone, computed, inject, input, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';

import { Microphone } from '../recite/microphone';
import { LESSONS } from './qaida';
import { Mark } from './qaida-audio';
import { MarkResult, Practice, QaidaPracticeStore, TRIES, Verdict, practiceMarks, score, stars } from './practice-store';
import { YtPlayer, createPlayer } from './youtube';

type Step = 'teacher' | 'ready' | 'recording' | 'checking' | 'result' | 'done';

const LABELS: Record<Verdict, string> = { same: 'Correct', close: 'Nearly', different: 'Listen again', nothing: 'Nothing heard' };

/**
 * Qaida practice, as on the iPhone: for each letter of a lesson the teacher reads it, the student reads it after
 * them, and the checker on the server says how it went. Three tries a letter; scores, stars and history are kept.
 */
@Component({
  selector: 'app-qaida-practice',
  standalone: true,
  imports: [RouterLink],
  templateUrl: './practice.html',
})
export class QaidaPracticePage {
  private readonly store = inject(QaidaPracticeStore);
  private readonly zone = inject(NgZone);

  /** ?lesson=3 starts that lesson at once. */
  readonly lessonParam = input<string>(undefined, { alias: 'lesson' });
  readonly lessons = LESSONS;
  readonly labels = LABELS;
  readonly stars = stars;
  readonly score = score;

  readonly practice = signal<Practice | undefined>(undefined);
  readonly step = signal<Step>('ready');
  readonly verdict = signal<Verdict | undefined>(undefined);
  readonly tries = signal(0);
  readonly level = signal(0);
  readonly error = signal('');

  readonly marks = computed(() => (this.practice() ? practiceMarks(this.practice()!.lesson, this.practice()!.only) : []));
  /** Results as kept: re-read from the store so they follow each try. */
  readonly results = computed(() => (this.practice() ? (this.store.get(this.practice()!.id)?.results ?? []) : []));
  readonly mark = computed<Mark | undefined>(() => this.marks()[this.results().length]);
  readonly history = computed(() => [...this.store.practices()].reverse());
  readonly unfinished = computed(() => this.history().filter((p) => !p.finished && p.results.length));
  readonly missed = computed(() => this.results().filter((r) => r.verdict !== 'same').map((r) => r.start));

  private readonly videoBox = viewChild<ElementRef<HTMLElement>>('videoBox');
  private player?: Promise<YtPlayer>;
  private video = '';
  private mic?: Microphone;
  private cancelled = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => this.leave());
  }

  ngOnInit(): void {
    const lesson = Number(this.lessonParam());
    if (lesson >= 1 && lesson <= 27) this.start(lesson);
  }

  lessonName(n: number): string {
    return LESSONS.find((l) => l[0] === n)?.[1] ?? `Lesson ${n}`;
  }

  count(p: Practice): number {
    return practiceMarks(p.lesson, p.only).length;
  }

  start(lesson: number, only?: number[]): void {
    this.open(this.store.begin(lesson, only));
  }

  open(p: Practice): void {
    this.practice.set(p);
    this.tries.set(0);
    this.verdict.set(undefined);
    this.step.set(p.finished ? 'done' : 'ready');
    if (!p.finished) setTimeout(() => void this.listen(), 0); // after the video box is on the page
  }

  /** Back to the list; an unfinished practice can be continued. */
  leave(): void {
    this.cancelled = true;
    this.mic?.close();
    this.mic = undefined;
    void this.player?.then((p) => p.destroy()).catch(() => {});
    this.player = undefined;
    this.video = '';
    this.practice.set(undefined);
  }

  remove(p: Practice): void {
    if (confirm(`Delete this practice of lesson ${p.lesson}?`)) this.store.remove(p.id);
  }

  /** The teacher reads the letter, then the student's turn starts by itself. */
  async listen(): Promise<void> {
    const mark = this.mark();
    if (!mark) return;
    this.cancelled = false;
    this.error.set('');
    this.step.set('teacher');
    try {
      await this.playTeacher(mark);
    } catch {
      this.error.set('Could not play the teacher. Check your connection; you can still read it yourself.');
    }
    if (!this.cancelled && this.mark() === mark) await this.read();
  }

  /** Records one try and has it checked. */
  async read(): Promise<void> {
    const mark = this.mark();
    if (!mark || this.step() === 'recording' || this.step() === 'checking') return;
    this.cancelled = false;
    this.error.set('');
    this.step.set('recording');
    let sound: Blob | null;
    try {
      sound = await this.record();
    } catch {
      this.step.set('ready');
      this.error.set('Please allow the microphone for this site, then try again.');
      return;
    }
    if (this.cancelled || this.mark() !== mark) return;
    this.tries.update((t) => t + 1);
    let verdict: Verdict = 'nothing';
    if (sound) {
      this.step.set('checking');
      try {
        verdict = await this.store.check(mark, sound);
      } catch (e) {
        this.step.set('ready');
        this.tries.update((t) => t - 1);
        const said = e instanceof HttpErrorResponse ? e.error?.message : undefined;
        this.error.set(said ?? 'No connection to the checker. Check your internet and try again.');
        return;
      }
    }
    if (this.cancelled || this.mark() !== mark) return;
    this.verdict.set(verdict);
    this.step.set('result');
    // Right, or out of tries: kept, and on to the next letter.
    if (verdict === 'same' || verdict === 'close' || this.tries() >= TRIES) {
      setTimeout(() => this.keep(mark, verdict), verdict === 'same' ? 900 : 1600);
    }
  }

  /** Gives up on this letter: kept as it went. */
  skip(): void {
    const mark = this.mark();
    if (mark) this.keep(mark, this.verdict() ?? 'nothing');
  }

  private keep(mark: Mark, verdict: Verdict): void {
    const p = this.practice();
    if (!p || this.cancelled || this.mark() !== mark) return;
    const result: MarkResult = { start: mark.start, label: mark.label, verdict, tries: Math.max(1, this.tries()) };
    const last = this.results().length + 1 >= this.marks().length;
    this.store.add(p.id, result, last);
    this.tries.set(0);
    this.verdict.set(undefined);
    if (last) this.step.set('done');
    else void this.listen();
  }

  /** Plays the teacher's reading of one mark and resolves when it has ended. */
  private async playTeacher(mark: Mark): Promise<void> {
    const box = this.videoBox()?.nativeElement;
    if (!box) return;
    this.player ??= this.zone.runOutsideAngular(() => createPlayer(box, mark.video, () => {}, () => {}));
    const player = await this.player;
    if (this.video !== mark.video) {
      this.video = mark.video;
      player.loadVideoById(mark.video, mark.start);
    } else {
      player.seekTo(mark.start, true);
      player.playVideo();
    }
    const began = Date.now();
    await new Promise<void>((done) => {
      const timer = setInterval(() => {
        const t = player.getCurrentTime();
        // The longest reading is 10 s; past 20 s the video is stuck, so go on anyway.
        if (this.cancelled || (t >= mark.end && t < mark.end + 5) || Date.now() - began > 20_000) {
          clearInterval(timer);
          player.pauseVideo();
          done();
        }
      }, 50);
    });
  }

  /** The student's try: from the microphone until a pause after they have spoken; null when nothing was said. */
  private async record(): Promise<Blob | null> {
    const mic = (this.mic = new Microphone());
    await mic.open();
    const parts: Blob[] = [];
    let spoke = false, quiet = 0;
    const began = Date.now();
    await new Promise<void>((done) => {
      const timer = setInterval(() => {
        const piece = mic.take();
        if (piece) {
          parts.push(piece.sound);
          this.level.set(Math.min(1, piece.level * 2));
          if (piece.level > 0.08) (spoke = true), (quiet = 0);
          else if (spoke) quiet += 100;
        }
        const waited = Date.now() - began;
        if (this.cancelled || (spoke && quiet >= 900) || waited > 10_000 || (!spoke && waited > 6_000)) {
          clearInterval(timer);
          done();
        }
      }, 100);
    });
    mic.close();
    if (this.mic === mic) this.mic = undefined;
    this.level.set(0);
    return spoke ? new Blob(parts) : null;
  }

  isGood(v: Verdict): boolean {
    return v === 'same' || v === 'close';
  }

  percent(n: number): string {
    return `${Math.round(n * 100)}%`;
  }
}
