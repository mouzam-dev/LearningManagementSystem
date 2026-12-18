import { Component, input } from '@angular/core';

/** The rounded icon used for each feature on the app home and the hubs. */
@Component({
  selector: 'app-feature-icon',
  standalone: true,
  host: { class: 'contents' },
  template: `
    <span class="flex shrink-0 items-center justify-center rounded-2xl"
          [class]="(tone() === 'gold'
            ? 'bg-primary-100 text-primary-700 dark:bg-primary-900/40 dark:text-primary-300'
            : 'bg-accent-50 text-accent-700 dark:bg-accent-900/40 dark:text-accent-300') + (big() ? ' h-13 w-13' : ' h-12 w-12')">
      @switch (id()) {
        @case ('qaida') { <span class="font-ar text-[22px] leading-none" lang="ar">ا ب</span> }
        @case ('arabic') { <span class="font-ar text-[26px] leading-none" lang="ar">ع</span> }
        @default {
          <svg class="h-6 w-6" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            @switch (id()) {
              @case ('recite') { <rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5 11a7 7 0 0 0 14 0M12 18v3"/> }
              @case ('quran') { <path d="M12 6c-2-1.5-5-2-8-2v14c3 0 6 .5 8 2 2-1.5 5-2 8-2V4c-3 0-6 .5-8 2zM12 6v14"/> }
              @case ('hadith') { <path d="M6 3h12v18H6zM9 8h6M9 12h6M9 16h4"/> }
              @case ('duas') { <path d="M20 14A8 8 0 1 1 10 4a6 6 0 0 0 10 10z"/> }
              @case ('qibla') { <circle cx="12" cy="12" r="9"/><polygon points="15 9 13 13 9 15 11 11"/> }
              @case ('mosques') { <path d="M12 21s7-6 7-12a7 7 0 0 0-14 0c0 6 7 12 7 12z"/><circle cx="12" cy="9" r="2.5"/> }
              @case ('salah') { <path d="M5 21v-8a7 7 0 0 1 14 0v8zM12 6V3M10 21v-3a2 2 0 0 1 4 0v3M2 21h20"/> }
              @case ('times') { <circle cx="12" cy="13" r="8"/><path d="M12 9v4l2.5 2.5M9 2h6"/> }
              @case ('memorize') { <path d="M12 6c-2-1.5-5-2-8-2v14c3 0 6 .5 8 2 2-1.5 5-2 8-2V4c-3 0-6 .5-8 2z"/><path d="M15 9l1.5 1.5L19 8"/> }
              @case ('translate') { <path d="M4 5h9M8.5 3v2M6 9c1.5 3 4 5 6 6M11 5c-1 4.5-3.5 8-7 10M13 21l4-9 4 9M14.5 18h5"/> }
            }
          </svg>
        }
      }
    </span>
  `,
})
export class FeatureIcon {
  readonly id = input.required<string>();
  readonly tone = input<'gold' | 'green'>('gold');
  readonly big = input(false);
}
