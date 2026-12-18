import { Component, computed, inject, input } from '@angular/core';
import { Location } from '@angular/common';
import { Router, RouterLink } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { nativePlugin } from '../core/native';
import { ThemeService } from '../core/services/theme.service';

/** Qur'an and Hadith: students and teachers have their own copies of the readers. */
export function deenBase(role: string | undefined): string {
  return role === 'Student' ? '/student' : role === 'Teacher' ? '/teacher' : '';
}

/** Which bottom tab a URL belongs to, and the header title for it. */
const PAGES: [RegExp, string, string][] = [
  [/^\/app(\?|$)/, 'home', 'As-salamu alaykum'],
  [/quran/, 'quran', "Qur'an"],
  [/^\/recite/, 'quran', 'Recite & check'],
  [/^\/memorize/, 'quran', 'Memorize'],
  [/^\/learn/, 'learn', 'Learn'],
  [/^\/qaida/, 'learn', 'Noorani Qaida'],
  [/^\/arabic/, 'learn', 'Learn Arabic'],
  [/hadith/, 'learn', 'Hadith'],
  [/^\/prayer-times/, 'prayer', 'Prayer times'],
  [/^\/prayer/, 'prayer', 'Prayer'],
  [/^\/qibla/, 'prayer', 'Qibla'],
  [/^\/mosques/, 'prayer', 'Mosques & Dawa'],
  [/^\/duas/, 'prayer', 'Duas'],
  [/^\/salah/, 'prayer', 'Salah'],
  [/^\/translate/, 'translate', 'Live translate'],
  [/^\/profile/, '', 'Profile'],
  [/^\/notifications/, '', 'Notifications'],
  [/^\/(student|teacher)\/dashboard/, 'home', 'My learning'],
  [/^\/login/, '', 'Sign in'],
  [/^\/register/, '', 'Register'],
];
const ROOTS = ['/app', '/learn', '/prayer', '/translate'];

export function pageFor(url: string): { tab: string; title: string; root: boolean } {
  const path = url.split('#')[0];
  const hit = PAGES.find(([re]) => re.test(path));
  const bare = path.split('?')[0];
  return {
    tab: hit?.[1] ?? '',
    title: hit?.[2] ?? 'Daura-e-Ilmiyah',
    root: ROOTS.includes(bare) || /^\/((student|teacher)\/)?quran$/.test(bare),
  };
}

/** App header: logo and greeting on the tab pages, a back arrow everywhere else. */
@Component({
  selector: 'app-mobile-header',
  standalone: true,
  imports: [RouterLink],
  template: `
    <header class="sticky top-0 z-30 border-b border-line bg-surface/95 pt-[var(--safe-top)] backdrop-blur">
      <div class="flex h-14 items-center gap-3 px-4">
        @if (page().root) {
          <a routerLink="/app" class="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-white shadow-sm ring-1 ring-line">
            <img src="/icons/icon-192.png" alt="" class="h-7 w-7" />
          </a>
        } @else {
          <button type="button" (click)="back()" aria-label="Back"
                  class="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-line bg-surface text-ink">
            <svg class="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M15 18l-6-6 6-6"/></svg>
          </button>
        }
        <div class="min-w-0 flex-1">
          <div class="truncate text-[17px] font-bold text-ink">{{ page().title }}</div>
          @if (page().tab === 'home' && page().root) {
            <div class="truncate text-xs text-muted">Daura-e-Ilmiyah Shariyah</div>
          }
        </div>
        <button type="button" (click)="theme.toggle()" [attr.aria-label]="theme.isDark() ? 'Light mode' : 'Dark mode'"
                class="flex h-9 w-9 items-center justify-center rounded-xl border border-line bg-surface text-ink">
          @if (theme.isDark()) {
            <svg class="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></svg>
          } @else {
            <svg class="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 14A8 8 0 1 1 10 4a6 6 0 0 0 10 10z"/></svg>
          }
        </button>
        <a [routerLink]="isAuthed() ? '/profile' : '/login'" [attr.aria-label]="isAuthed() ? 'Profile' : 'Sign in'"
           class="flex h-9 w-9 items-center justify-center overflow-hidden rounded-xl border border-line bg-surface text-ink">
          @if (user()?.profilePictureUrl) {
            <img [src]="user()?.profilePictureUrl" alt="" class="h-full w-full object-cover" />
          } @else if (isAuthed()) {
            <span class="text-sm font-bold text-primary-700">{{ user()?.firstName?.charAt(0) }}</span>
          } @else {
            <svg class="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/></svg>
          }
        </a>
      </div>
    </header>
  `,
})
export class MobileHeader {
  private readonly auth = inject(AuthService);
  private readonly location = inject(Location);
  private readonly router = inject(Router);
  readonly theme = inject(ThemeService);
  readonly url = input.required<string>();
  readonly page = computed(() => pageFor(this.url()));
  readonly isAuthed = this.auth.isAuthenticated;
  readonly user = this.auth.user;

  constructor() {
    // The phone's Back button: one screen back, and on the app home it closes the app.
    const app = nativePlugin('App');
    app?.addListener('backButton', () => (this.url().split('?')[0] === '/app' ? app.exitApp() : this.back()));
  }

  back(): void {
    // Opened straight from a link (no history in the app): go to the app home instead of leaving.
    if (history.length > 1) this.location.back();
    else void this.router.navigateByUrl('/app');
  }
}

/** The five bottom tabs of the app. */
@Component({
  selector: 'app-mobile-tabs',
  standalone: true,
  imports: [RouterLink],
  template: `
    <nav class="fixed inset-x-0 bottom-0 z-30 border-t border-line bg-surface/95 pb-[var(--safe-bottom)] backdrop-blur" aria-label="App">
      <div class="mx-auto grid max-w-lg grid-cols-5">
        @for (t of tabs(); track t.id) {
          <a [routerLink]="t.link" [attr.aria-current]="active() === t.id ? 'page' : null"
             class="flex min-h-[60px] flex-col items-center justify-center gap-0.5 text-[11px] font-semibold"
             [class]="active() === t.id ? 'text-primary-700 dark:text-primary-300' : 'text-muted'">
            <span class="flex h-7 w-14 items-center justify-center rounded-full transition"
                  [class]="active() === t.id ? 'bg-primary-100 dark:bg-primary-900/40' : ''">
              <svg class="h-[22px] w-[22px]" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                @switch (t.id) {
                  @case ('home') { <path d="M3 11l9-8 9 8v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"/> }
                  @case ('quran') { <path d="M12 6c-2-1.5-5-2-8-2v14c3 0 6 .5 8 2 2-1.5 5-2 8-2V4c-3 0-6 .5-8 2zM12 6v14"/> }
                  @case ('learn') { <path d="M2 9l10-5 10 5-10 5zM6 11v5c3 2 9 2 12 0v-5"/> }
                  @case ('prayer') { <path d="M5 21v-8a7 7 0 0 1 14 0v8zM12 6V3M10 21v-3a2 2 0 0 1 4 0v3M2 21h20"/> }
                  @case ('translate') { <path d="M4 5h9M8.5 3v2M6 9c1.5 3 4 5 6 6M11 5c-1 4.5-3.5 8-7 10M13 21l4-9 4 9M14.5 18h5"/> }
                }
              </svg>
            </span>
            {{ t.label }}
          </a>
        }
      </div>
    </nav>
  `,
})
export class MobileTabs {
  private readonly auth = inject(AuthService);
  readonly url = input.required<string>();
  readonly active = computed(() => pageFor(this.url()).tab);
  readonly tabs = computed(() => [
    { id: 'home', label: 'Home', link: '/app' },
    { id: 'quran', label: "Qur'an", link: `${deenBase(this.auth.user()?.role)}/quran` },
    { id: 'learn', label: 'Learn', link: '/learn' },
    { id: 'prayer', label: 'Prayer', link: '/prayer' },
    { id: 'translate', label: 'Translate', link: '/translate' },
  ]);
}
