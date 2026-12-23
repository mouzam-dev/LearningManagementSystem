import { Component, DestroyRef, ElementRef, NgZone, computed, inject, signal, viewChild } from '@angular/core';

import { RouterLink } from '@angular/router';

import { saveFile } from '../core/native';
import { MARKS, Mark, markAt } from './qaida-audio';
import { YtPlayer, createPlayer } from './youtube';

const LAST_PAGE = 39;
const PAGE_KEY = 'qaida-page';

/** Lesson (takhti) number, name and the page it starts on. Page 0 is the cover. */
export const LESSONS: readonly [number, string, number][] = [
  [1, 'Single letters', 1], [2, 'Joined letters', 3], [3, 'Harakat (zabar, zer, pesh)', 7], [4, 'Letters of madd', 10],
  [5, 'Letters of leen', 16], [6, 'Practice: harakat, madd and leen', 18], [7, 'Tanween', 19], [8, 'Tanween and noon sakin', 20],
  [9, 'Izhar', 21], [10, 'Ikhfa', 22], [11, 'Jazm (sukoon)', 23], [12, 'Practice: sukoon', 24], [13, 'Tashdeed', 25],
  [14, 'Rules of raa', 26], [15, 'Qamari and shamsi letters', 27], [16, 'Rule of the name of Allah', 27], [17, 'Rules of waqf', 28],
  [18, 'Tashdeed after tashdeed', 29], [19, 'Madd', 29], [20, 'Tashdeed after madd letters', 30], [21, 'Huroof muqattaat', 30],
  [22, 'Rules of meem sakin', 31], [23, 'Iqlab', 32], [24, 'Idgham (yarmaloon)', 33], [25, 'Rasm ul khatt', 35],
  [26, 'Signs of waqf', 37], [27, 'Applying all the rules', 38],
];

const clampPage = (n: number) => (Number.isInteger(n) ? Math.min(LAST_PAGE, Math.max(0, n)) : 0);

/** Noorani Qaida page reader. Open to everyone; the last page read stays in the browser. */
@Component({
  selector: 'app-qaida',
  standalone: true,
  imports: [RouterLink],
  templateUrl: './qaida.html',
  host: { '(document:keydown)': 'onKey($event)' },
})
export class QaidaPage {
  readonly lessons = LESSONS;
  readonly lastPage = LAST_PAGE;
  readonly page = signal(clampPage(Number(localStorage.getItem(PAGE_KEY))));
  readonly src = computed(() => this.srcOf(this.page()));
  /** Index of the lesson this page belongs to; -1 on the cover. */
  readonly lessonIndex = computed(() => LESSONS.filter((l) => l[2] <= this.page()).length - 1);
  readonly downloading = signal(false);
  readonly error = signal<string | null>(null);

  /** The tappable boxes on this page, in reading order. A page shared by two lessons has marks from two videos. */
  readonly marks = computed(() => MARKS.filter((m) => m.page === this.page()));
  readonly speeds = [1, 0.75, 0.5];
  readonly speed = signal(1);
  readonly repeat = signal(false);
  readonly playerOpen = signal(false);
  readonly playing = signal(false);
  /** Asked to play, but the video has not started yet (loading, or the phone wants a tap on the video). */
  readonly waiting = signal(false);
  /** The site header is one or two rows high, so the sticky video is placed under its real height. */
  readonly headerHeight = signal(0);
  /** The box being read. */
  readonly active = signal<Mark | null>(null);
  private readonly videoBox = viewChild.required<ElementRef<HTMLElement>>('videoBox');
  private readonly zone = inject(NgZone);
  private player: Promise<YtPlayer> | null = null;
  /** The video the player holds. */
  private video = '';
  /** What is being read: one box, or (`wholePage`) everything this video reads on the page. */
  private range: { from: Mark; to: Mark; wholePage: boolean } | null = null;
  private seeking = false;
  private timer = 0;

  private touch: { x: number; y: number } | null = null;

  constructor() {
    this.preloadNext();
    inject(DestroyRef).onDestroy(() => this.closePlayer());
  }

  go(page: number): void {
    if (clampPage(page) === this.page()) return;
    this.page.set(clampPage(page));
    if (this.marks().some((m) => m.video === this.video)) void this.stop();
    else this.closePlayer();
    localStorage.setItem(PAGE_KEY, String(this.page()));
    this.preloadNext();
  }

  goToLesson(index: string): void {
    this.go(LESSONS[Number(index)]?.[2] ?? 0);
  }

  /** The book opens from the right, so the left arrow and a swipe to the right turn to the next page. */
  onKey(e: KeyboardEvent): void {
    if (e.ctrlKey || e.metaKey || e.altKey || /^(SELECT|INPUT|TEXTAREA)$/.test((e.target as HTMLElement).tagName)) return;
    if (e.key === 'ArrowLeft') this.go(this.page() + 1);
    else if (e.key === 'ArrowRight') this.go(this.page() - 1);
  }

  touchStart(e: TouchEvent): void {
    // Two fingers, or a zoomed-in page, means the reader is zooming or panning.
    const zoomed = (window.visualViewport?.scale ?? 1) > 1.05;
    this.touch = e.touches.length === 1 && !zoomed ? { x: e.touches[0].clientX, y: e.touches[0].clientY } : null;
  }

  touchEnd(e: TouchEvent): void {
    if (!this.touch) return;
    const dx = e.changedTouches[0].clientX - this.touch.x;
    const dy = e.changedTouches[0].clientY - this.touch.y;
    this.touch = null;
    if (Math.abs(dx) > 50 && Math.abs(dx) > 2 * Math.abs(dy)) this.go(this.page() + (dx > 0 ? 1 : -1));
  }

  /** Reads one box, or the whole page when called without one. */
  async play(mark?: Mark): Promise<void> {
    if (mark) await this.start(mark, mark, false);
    else if (this.marks().length) await this.startPage(this.marks()[0]);
  }

  /** Reads the page from `from` to the last box of the same video. */
  private startPage(from: Mark): Promise<void> {
    return this.start(from, this.marks().filter((m) => m.video === from.video).at(-1)!, true);
  }

  private async start(from: Mark, to: Mark, wholePage: boolean): Promise<void> {
    this.error.set(null);
    this.range = { from, to, wholePage };
    this.active.set(from);
    this.headerHeight.set(document.querySelector('header')?.offsetHeight ?? 0);
    this.playerOpen.set(true);
    this.waiting.set(!this.playing());
    this.reveal(from);
    if (!this.player) this.video = from.video;
    const mine = (this.player ??= this.zone.runOutsideAngular(() =>
      createPlayer(this.videoBox().nativeElement, from.video, (playing) => this.onPlaying(playing), () => this.fail()),
    ));
    try {
      const player = await mine;
      // Closed, or something else asked for, while the player was loading.
      if (this.player !== mine || this.range?.from !== from) return;
      if (this.video === from.video) {
        this.seek(player);
        player.playVideo();
      } else {
        this.video = from.video;
        this.seeking = true;
        player.loadVideoById(from.video, from.start);
      }
      player.setPlaybackRate(this.speed());
    } catch {
      if (this.player === mine) this.fail();
    }
  }

  async stop(): Promise<void> {
    this.range = null;
    this.active.set(null);
    this.waiting.set(false);
    (await this.player?.catch(() => null))?.pauseVideo();
  }

  closePlayer(): void {
    const player = this.player;
    this.player = this.range = null;
    this.video = '';
    this.onPlaying(false);
    this.waiting.set(false);
    this.active.set(null);
    this.playerOpen.set(false);
    void player?.then((p) => p.destroy()).catch(() => {});
  }

  async setSpeed(speed: number): Promise<void> {
    this.speed.set(speed);
    (await this.player?.catch(() => null))?.setPlaybackRate(speed);
  }

  private fail(): void {
    this.closePlayer();
    this.error.set('Could not play the audio. Check your connection and try again.');
  }

  private seek(player: YtPlayer): void {
    this.seeking = true;
    player.seekTo(this.range!.from.start, true);
  }

  /** Follows the player itself, so pausing on the video works too. */
  private onPlaying(playing: boolean): void {
    this.playing.set(playing);
    if (playing) {
      this.waiting.set(false);
      // A newly loaded video can start at normal speed.
      void this.player?.then((p) => p.setPlaybackRate(this.speed())).catch(() => {});
    }
    clearInterval(this.timer);
    if (playing) this.zone.runOutsideAngular(() => (this.timer = window.setInterval(() => void this.tick(), 50)));
  }

  private async tick(): Promise<void> {
    const player = await this.player;
    const range = this.range;
    if (!player || !range) return;
    const t = player.getCurrentTime();
    // Right after a seek the player still reports the old position.
    if (this.seeking && (t < range.from.start - 0.3 || t >= range.to.end)) return;
    this.seeking = false;
    if (t >= range.to.end) {
      const marks = this.marks();
      const next = range.wholePage ? (marks[marks.indexOf(range.to) + 1] ?? (this.repeat() ? marks[0] : null)) : null;
      if (next) await this.startPage(next);
      else if (this.repeat()) this.seek(player);
      else await this.stop();
      return;
    }
    const mark = range.wholePage ? markAt(this.marks().filter((m) => m.video === range.from.video), t) : range.from;
    if (mark === this.active()) return;
    this.active.set(mark);
    this.reveal(mark);
  }

  /** Keeps the box clear of the video and the bottom bar; waits a moment because opening the video moves the page. */
  private reveal(mark: Mark): void {
    const id = 'mark-' + this.marks().indexOf(mark);
    setTimeout(() => document.getElementById(id)?.scrollIntoView({ block: 'nearest' }), 50);
  }

  async download(): Promise<void> {
    this.downloading.set(true);
    this.error.set(null);
    try {
      const res = await fetch('/noorani-qaida/Noorani-Qaida-Indian.pdf');
      if (!res.ok) throw new Error(String(res.status));
      await saveFile(await res.blob(), 'Noorani-Qaida.pdf');
    } catch {
      this.error.set('Could not download the PDF. Check your connection and try again.');
    } finally {
      this.downloading.set(false);
    }
  }

  private srcOf(page: number): string {
    return `/noorani-qaida/${String(page).padStart(2, '0')}.webp`;
  }

  private preloadNext(): void {
    if (this.page() < LAST_PAGE) new Image().src = this.srcOf(this.page() + 1);
  }
}
