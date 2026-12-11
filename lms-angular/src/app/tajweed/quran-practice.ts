import { Component, OnDestroy, ViewEncapsulation, computed, effect, inject, input, output, signal } from '@angular/core';
import { forkJoin } from 'rxjs';

import { TajweedVerse } from './tajweed.models';
import { ReciterAudio, TajweedService } from './tajweed.service';

/** Quran.com Tajweed rule classes, their colours and names, for the legend. */
export const TAJWEED_RULES: { cls: string; name: string; color: string }[] = [
  { cls: 'ghunnah', name: 'Ghunnah', color: '#ff7e1e' },
  { cls: 'ikhafa', name: 'Ikhfa', color: '#9400a8' },
  { cls: 'ikhafa_shafawi', name: 'Ikhfa Shafawi', color: '#d500b7' },
  { cls: 'idgham_ghunnah', name: 'Idgham with ghunnah', color: '#169777' },
  { cls: 'idgham_wo_ghunnah', name: 'Idgham without ghunnah', color: '#169200' },
  { cls: 'idgham_shafawi', name: 'Idgham Shafawi', color: '#58b800' },
  { cls: 'iqlab', name: 'Iqlab', color: '#26bffd' },
  { cls: 'qalaqah', name: 'Qalqalah', color: '#dd0008' },
  { cls: 'madda_normal', name: 'Madd (2)', color: '#537fff' },
  { cls: 'madda_permissible', name: 'Madd (2, 4, 6)', color: '#4050ff' },
  { cls: 'madda_obligatory', name: 'Madd (4, 5)', color: '#2144c1' },
  { cls: 'madda_necessary', name: 'Madd (6)', color: '#000ebc' },
  { cls: 'ham_wasl', name: 'Silent (wasl, lam shamsiyyah)', color: '#aaaaaa' },
];

/** Quran.com markup -> safe spans: only <tajweed class=x> and <span class=end> survive. */
function tajweedHtml(markup: string): string {
  return markup
    .replace(/<tajweed class=["']?([a-z_]+)["']?>/g, '<span class="tj-$1">')
    .replace(/<\/tajweed>/g, '</span>')
    .replace(/<span class=["']?end["']?>/g, '<span class="tj-end">')
    .replace(/<(?!\/?span\b)[^>]*>/g, '');
}

/**
 * A range of ayat to read and repeat: our own Uthmani text, coloured by Tajweed rule when Quran.com is
 * reachable, with a reciter's audio per ayah played a chosen number of times.
 */
@Component({
  selector: 'app-quran-practice',
  standalone: true,
  encapsulation: ViewEncapsulation.None,
  styles: `
    .tj-text { font-family: 'Amiri Quran', 'KFGQPC Uthmanic Script HAFS', 'Scheherazade New', 'Noto Naskh Arabic', serif; }
    .tj-end { font-size: 0.8em; color: var(--color-muted, #6b7280); padding: 0 0.2em; }
    .tj-ham_wasl, .tj-laam_shamsiyah, .tj-slnt { color: #aaaaaa; }
    .tj-madda_normal { color: #537fff; } .tj-madda_permissible { color: #4050ff; }
    .tj-madda_necessary { color: #000ebc; } .tj-madda_obligatory { color: #2144c1; }
    .tj-qalaqah { color: #dd0008; } .tj-ikhafa_shafawi { color: #d500b7; } .tj-ikhafa { color: #9400a8; }
    .tj-idgham_shafawi { color: #58b800; } .tj-iqlab { color: #26bffd; } .tj-idgham_ghunnah { color: #169777; }
    .tj-idgham_wo_ghunnah { color: #169200; } .tj-idgham_mutajanisayn, .tj-idgham_mutaqaribayn { color: #a1a1a1; }
    .tj-ghunnah { color: #ff7e1e; }
    .dark .tj-madda_necessary, .dark .tj-madda_obligatory { color: #7d8bff; }
  `,
  template: `
    <div class="space-y-3">
      <div class="flex flex-wrap items-end gap-2">
        @if (reciters().length) {
          <label class="min-w-0 flex-1">
            <span class="mb-1 block text-[11px] font-semibold uppercase tracking-wide text-muted">Reciter</span>
            <select [value]="reciterId()" (change)="setReciter($any($event.target).value)"
                    class="w-full rounded-xl border border-line bg-surface px-3 py-2 text-sm text-ink">
              @for (r of reciters(); track r.id) { <option [value]="r.id" [selected]="r.id === reciterId()">{{ r.label }}</option> }
            </select>
          </label>
        }
        <label>
          <span class="mb-1 block text-[11px] font-semibold uppercase tracking-wide text-muted">Repeat each ayah</span>
          <select [value]="repeat()" (change)="repeat.set(+$any($event.target).value)"
                  class="rounded-xl border border-line bg-surface px-3 py-2 text-sm text-ink">
            @for (n of [1, 3, 5, 10]; track n) { <option [value]="n" [selected]="n === repeat()">{{ n }} {{ n === 1 ? 'time' : 'times' }}</option> }
          </select>
        </label>
        @if (audio().length) {
          @if (playing() === null) {
            <button type="button" (click)="playFrom(verses()[0]?.verseNumber ?? 1, true)"
                    class="rounded-xl bg-primary-600 px-4 py-2 text-sm font-semibold text-white hover:bg-primary-700">▶ Play all</button>
          } @else {
            <button type="button" (click)="stop()"
                    class="rounded-xl bg-ink px-4 py-2 text-sm font-semibold text-surface">■ Stop</button>
          }
        }
        <button type="button" (click)="showTranslation.set(!showTranslation())"
                class="rounded-xl border border-line px-3 py-2 text-sm font-semibold text-ink-soft">
          {{ showTranslation() ? 'Hide' : 'Show' }} translation
        </button>
      </div>

      @if (loading()) {
        <div class="space-y-2">@for (i of [0, 1, 2]; track i) { <div class="h-16 animate-pulse rounded-xl bg-surface-3"></div> }</div>
      } @else {
        @if (!coloured()) {
          <p class="text-xs text-muted">Tajweed colours and reciter audio come from Quran.com and could not be loaded just now; the text below is still complete.</p>
        }
        <ol class="space-y-2">
          @for (v of verses(); track v.verseNumber) {
            <li class="rounded-2xl border p-3 transition"
                [class.border-primary-400]="playing() === v.verseNumber || (playing() === null && current() === v.verseNumber)"
                [class.bg-primary-50]="playing() === v.verseNumber"
                [class.border-line]="playing() !== v.verseNumber && !(playing() === null && current() === v.verseNumber)">
              <div class="flex items-start gap-3">
                <button type="button" (click)="playFrom(v.verseNumber, false)" [disabled]="!audio().length"
                        [attr.aria-label]="'Play ayah ' + v.verseNumber"
                        class="mt-1 flex h-9 w-9 shrink-0 items-center justify-center rounded-full border border-line text-sm font-bold text-primary-700 disabled:opacity-40">
                  {{ v.verseNumber }}
                </button>
                <div class="min-w-0 flex-1">
                  <p dir="rtl" lang="ar" class="tj-text text-right text-3xl leading-[2.4] text-ink"
                     [innerHTML]="html(v)"></p>
                  @if (showTranslation()) {
                    <p class="mt-1 text-sm text-ink-soft">{{ v.textEn }}</p>
                    @if (v.textUr) { <p dir="rtl" lang="ur" class="mt-1 text-right text-sm text-ink-soft">{{ v.textUr }}</p> }
                  }
                </div>
              </div>
            </li>
          }
        </ol>
        @if (coloured()) {
          <details class="rounded-2xl border border-line bg-surface p-3 text-xs">
            <summary class="cursor-pointer font-semibold text-ink-soft">Tajweed colour guide</summary>
            <ul class="mt-2 grid grid-cols-1 gap-1 sm:grid-cols-2">
              @for (r of rules; track r.cls) {
                <li class="flex items-center gap-2"><span class="h-3 w-3 rounded-full" [style.background]="r.color"></span>{{ r.name }}</li>
              }
            </ul>
          </details>
        }
        <p class="text-[11px] text-subtle">Arabic text: Uthmani script (Quran.com). Tajweed colours and recitation audio: Quran.com.</p>
      }
    </div>
  `,
})
export class QuranPractice implements OnDestroy {
  private readonly tajweed = inject(TajweedService);
  readonly surah = input.required<number>();
  readonly from = input<number | null>(null);
  readonly to = input<number | null>(null);
  /** Ayah to highlight (the student's saved position). */
  readonly current = input<number | null>(null);
  readonly ayahChange = output<number>();

  readonly rules = TAJWEED_RULES;
  readonly loading = signal(true);
  readonly verses = signal<TajweedVerse[]>([]);
  readonly markup = signal(new Map<number, string>());
  readonly coloured = computed(() => this.markup().size > 0);
  readonly reciters = signal<{ id: number; label: string }[]>([]);
  readonly reciterId = signal<number>(Number(localStorage.getItem('tajweed.reciter')) || 0);
  readonly audio = signal<ReciterAudio[]>([]);
  readonly repeat = signal(3);
  readonly playing = signal<number | null>(null);
  readonly showTranslation = signal(false);

  private player = new Audio();
  private queue: number[] = [];
  private left = 0;

  constructor() {
    this.tajweed.getReciters().subscribe((r) => {
      this.reciters.set(r);
      if (!r.some((x) => x.id === this.reciterId()) && r.length) {
        // Prefer a teaching (Muallim) recitation; it is slow and clear for repeating.
        this.reciterId.set((r.find((x) => /muallim/i.test(x.label)) ?? r[0]).id);
      }
    });

    effect(() => {
      const s = this.surah();
      const f = this.from() ?? undefined;
      const t = this.to() ?? undefined;
      this.stop();
      this.loading.set(true);
      forkJoin([this.tajweed.getVerses(s, f, t), this.tajweed.getTajweedMarkup(s)]).subscribe({
        next: ([v, m]) => {
          this.verses.set(v);
          this.markup.set(m);
          this.loading.set(false);
        },
        error: () => this.loading.set(false),
      });
    });

    effect(() => {
      const id = this.reciterId();
      const s = this.surah();
      this.audio.set([]);
      if (id) this.tajweed.getAyahAudio(id, s).subscribe((a) => this.surah() === s && this.audio.set(a));
    });

    this.player.addEventListener('ended', () => this.next());
    this.player.addEventListener('error', () => this.stop());
  }

  ngOnDestroy(): void {
    this.stop();
  }

  html(v: TajweedVerse): string {
    const m = this.markup().get(v.verseNumber);
    return m ? tajweedHtml(m) : v.textAr;
  }

  setReciter(id: string): void {
    this.reciterId.set(Number(id));
    localStorage.setItem('tajweed.reciter', id);
  }

  /** Plays one ayah `repeat` times, or (all = true) every ayah from here to the end of the range. */
  playFrom(ayah: number, all: boolean): void {
    this.queue = all ? this.verses().filter((v) => v.verseNumber >= ayah).map((v) => v.verseNumber) : [ayah];
    this.left = 0;
    this.next();
  }

  stop(): void {
    this.player.pause();
    this.queue = [];
    this.playing.set(null);
  }

  private next(): void {
    if (this.left > 0 && this.playing() !== null) {
      this.left--;
      this.player.currentTime = 0;
      void this.player.play();
      return;
    }
    const ayah = this.queue.shift();
    const src = ayah != null ? this.audio().find((a) => a.verseNumber === ayah)?.url : undefined;
    if (ayah == null || !src) {
      this.stop();
      return;
    }
    this.playing.set(ayah);
    this.ayahChange.emit(ayah);
    this.left = this.repeat() - 1;
    this.player.src = src;
    void this.player.play();
  }
}
