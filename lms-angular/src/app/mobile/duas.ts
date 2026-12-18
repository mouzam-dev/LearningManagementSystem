import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs/operators';

import { nativePlugin } from '../core/native';
import { DUAS, DUA_CATEGORIES, Dua } from './duas-data';

const ARABIC: Record<string, string> = {
  'Morning & evening': 'الصباح والمساء', 'After salah': 'بعد الصلاة', Mosque: 'المسجد', Home: 'البيت', Food: 'الطعام',
  Travel: 'السفر', Sleep: 'النوم', Knowledge: 'العلم', "From the Qur'an": 'من القرآن',
};

@Component({
  selector: 'app-duas',
  standalone: true,
  imports: [RouterLink],
  template: `
    <div class="px-4 pb-6 pt-4">
      @if (!category()) {
        <!-- First: the topics, so a dua is two taps away. -->
        <div class="grid grid-cols-2 gap-3">
          @for (c of categories; track c) {
            <a routerLink="/duas" [queryParams]="{ c }"
               class="flex min-h-28 flex-col justify-between rounded-2xl border border-line bg-surface p-4 shadow-sm active:scale-[0.98]">
              <span class="font-ar text-right text-2xl leading-snug text-accent-700 dark:text-accent-300" dir="rtl" lang="ar">{{ arabic[c] }}</span>
              <span>
                <span class="block font-semibold text-ink">{{ c }}</span>
                <span class="text-xs text-muted">{{ count(c) }} {{ count(c) === 1 ? 'dua' : 'duas' }}</span>
              </span>
            </a>
          }
        </div>
      } @else {
        <div class="-mx-4 mb-3 flex gap-2 overflow-x-auto px-4 pb-1 [scrollbar-width:none]">
          @for (c of categories; track c) {
            <a routerLink="/duas" [queryParams]="{ c }" replaceUrl
               class="shrink-0 whitespace-nowrap rounded-full border px-3.5 py-2 text-sm"
               [class]="c === category() ? 'border-accent-600 bg-accent-600 text-white' : 'border-line bg-surface text-ink'">{{ c }}</a>
          }
        </div>
        @for (d of shown(); track d.title) {
          <article class="mb-3 overflow-hidden rounded-2xl border border-line bg-surface shadow-sm">
            <h3 class="px-4 pt-3.5 font-semibold text-ink">{{ d.title }}</h3>
            <p class="font-ar mx-3 mt-2 rounded-xl bg-accent-50 px-3 py-3 text-right text-[1.65rem] leading-[2] text-ink dark:bg-accent-900/30" dir="rtl" lang="ar">{{ d.arabic }}</p>
            <div class="px-4 py-3">
              <p class="text-sm italic text-muted">{{ d.translit }}</p>
              <p class="mt-1.5 text-[15px] leading-relaxed text-ink">{{ d.meaning }}</p>
            </div>
            <div class="flex items-center gap-1 border-t border-line px-2 py-1.5">
              <span class="flex-1 px-2 text-xs text-subtle">{{ d.source }}</span>
              @if (d.times) {
                <button type="button" (click)="tap(d)" [attr.aria-label]="'Count, ' + done(d) + ' of ' + times(d)"
                  class="min-h-10 rounded-full px-4 text-sm font-semibold tabular-nums"
                  [class]="done(d) >= times(d) ? 'bg-accent-600 text-white' : 'bg-primary-100 text-primary-700 dark:bg-primary-900/40 dark:text-primary-300'">
                  {{ done(d) >= times(d) ? '✓ Done' : done(d) + ' / ' + times(d) }}
                </button>
              }
              <button type="button" (click)="copy(d)" class="min-h-10 rounded-full px-3 text-sm font-semibold text-muted">{{ copied() === d.title ? 'Copied' : 'Copy' }}</button>
              <button type="button" (click)="share(d)" class="min-h-10 rounded-full px-3 text-sm font-semibold text-muted">Share</button>
            </div>
          </article>
        }
      }
    </div>
  `,
})
export class DuasPage {
  readonly categories = DUA_CATEGORIES;
  readonly arabic = ARABIC;
  readonly category = toSignal(inject(ActivatedRoute).queryParamMap.pipe(map((q) => q.get('c'))));
  readonly shown = computed(() => DUAS.filter((d) => d.category === this.category()));
  readonly counts = signal<Record<string, number>>({});
  readonly copied = signal('');

  count(c: string): number {
    return DUAS.filter((d) => d.category === c).length;
  }

  times(d: Dua): number {
    return parseInt(d.times ?? '1', 10) || 1;
  }

  done(d: Dua): number {
    return this.counts()[d.title] ?? 0;
  }

  /** The tasbih counter: tap after each time; a tap when done starts again. */
  tap(d: Dua): void {
    const next = this.done(d) >= this.times(d) ? 0 : this.done(d) + 1;
    this.counts.update((c) => ({ ...c, [d.title]: next }));
    navigator.vibrate?.(next >= this.times(d) ? [40, 60, 40] : 15);
  }

  async copy(d: Dua): Promise<void> {
    await navigator.clipboard?.writeText(text(d)).catch(() => {});
    this.copied.set(d.title);
    setTimeout(() => this.copied.set(''), 1500);
  }

  async share(d: Dua): Promise<void> {
    const native = nativePlugin('Share');
    try {
      if (native) await native.share({ title: d.title, text: text(d) });
      else if (navigator.share) await navigator.share({ title: d.title, text: text(d) });
      else await this.copy(d);
    } catch { /* closed the share sheet */ }
  }
}

function text(d: Dua): string {
  return `${d.title}\n\n${d.arabic}\n\n${d.translit}\n\n${d.meaning}\n(${d.source})`;
}
