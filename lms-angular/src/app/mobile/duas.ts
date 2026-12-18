import { Component, computed, effect, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs/operators';

import { DUAS, DUA_CATEGORIES } from './duas-data';

@Component({
  selector: 'app-duas',
  standalone: true,
  imports: [RouterLink],
  template: `
    <div class="px-4 pt-4">
      <div class="-mx-4 mb-3 flex gap-2 overflow-x-auto px-4 pb-1 [scrollbar-width:none]">
        @for (c of categories; track c) {
          <a routerLink="/duas" [queryParams]="{ c }" replaceUrl [attr.data-on]="c === category() ? '' : null"
             class="shrink-0 whitespace-nowrap rounded-full border px-3.5 py-2 text-sm"
             [class]="c === category() ? 'border-accent-600 bg-accent-600 text-white' : 'border-line bg-surface text-ink'">{{ c }}</a>
        }
      </div>
      @for (d of shown(); track d.title) {
        <article class="mb-3 rounded-2xl border border-line bg-surface p-4 shadow-sm">
          <div class="flex items-baseline justify-between gap-2">
            <h3 class="font-semibold text-ink">{{ d.title }}</h3>
            @if (d.times) { <span class="shrink-0 rounded-full bg-primary-100 px-2 py-0.5 text-xs font-semibold text-primary-700 dark:bg-primary-900/40 dark:text-primary-300">{{ d.times }}</span> }
          </div>
          <p class="font-ar mt-2 text-right text-2xl leading-[1.9] text-accent-700 dark:text-accent-300" dir="rtl" lang="ar">{{ d.arabic }}</p>
          <p class="mt-2 text-sm italic text-muted">{{ d.translit }}</p>
          <p class="mt-1.5 text-[15px] leading-relaxed text-ink">{{ d.meaning }}</p>
          <p class="mt-2 text-xs text-subtle">{{ d.source }}</p>
        </article>
      }
    </div>
  `,
})
export class DuasPage {
  readonly categories = DUA_CATEGORIES;
  private readonly param = toSignal(inject(ActivatedRoute).queryParamMap.pipe(map((q) => q.get('c'))));
  readonly category = computed(() => this.param() ?? DUA_CATEGORIES[0]);
  readonly shown = computed(() => DUAS.filter((d) => d.category === this.category()));

  constructor() {
    // Keep the chosen category's chip in view.
    effect(() => {
      this.category();
      setTimeout(() => document.querySelector('app-duas [data-on]')?.scrollIntoView({ inline: 'center', block: 'nearest' }));
    });
  }
}
