import { Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { deenBase } from './app-chrome';
import { FeatureIcon } from './feature-icon';
import { DUA_CATEGORIES } from './duas-data';

interface HubItem { id: string; title: string; text: string; link: string; tone: 'gold' | 'green' }

@Component({
  selector: 'app-hub-list',
  standalone: true,
  imports: [RouterLink, FeatureIcon],
  template: `
    @for (i of items(); track i.link) {
      <a [routerLink]="i.link" class="mb-2.5 flex items-center gap-3.5 rounded-2xl border border-line bg-surface p-4 shadow-sm">
        <app-feature-icon [id]="i.id" [tone]="i.tone" />
        <span class="min-w-0 flex-1">
          <span class="block text-base font-semibold text-ink">{{ i.title }}</span>
          <span class="block text-sm text-muted">{{ i.text }}</span>
        </span>
        <svg class="h-5 w-5 text-subtle" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M9 18l6-6-6-6"/></svg>
      </a>
    }
  `,
})
export class HubList {
  readonly items = input<HubItem[]>([]);
}

/** Learn tab: Qaida, Memorize, Arabic and Hadith. */
@Component({
  selector: 'app-learn-hub',
  standalone: true,
  imports: [HubList],
  template: `<div class="px-4 pt-4"><app-hub-list [items]="items()" /></div>`,
})
export class LearnHub {
  private readonly auth = inject(AuthService);
  readonly items = computed<HubItem[]>(() => [
    { id: 'qaida', title: 'Noorani Qaida', text: '27 lessons · tap any letter to hear it', link: '/qaida', tone: 'gold' },
    { id: 'qaida', title: 'Qaida practice', text: 'Read after the teacher, each letter is checked', link: '/qaida/practice', tone: 'gold' },
    { id: 'memorize', title: 'Memorize the Qur\'an', text: 'Recite from memory, the words appear as you go', link: '/memorize', tone: 'green' },
    { id: 'memorize', title: 'Qur\'an lessons', text: 'A Hifz or Nazra lesson each day, with revision', link: '/memorize/lessons', tone: 'green' },
    { id: 'arabic', title: 'Learn Arabic', text: 'Units with dialogues and audio', link: '/arabic', tone: 'gold' },
    { id: 'hadith', title: 'Hadith', text: 'Bukhari, Muslim and more', link: `${deenBase(this.auth.user()?.role)}/hadith`, tone: 'gold' },
  ]);
}

/** Prayer tab: Qibla, prayer times, mosques and duas. */
@Component({
  selector: 'app-prayer-hub',
  standalone: true,
  imports: [RouterLink, HubList],
  template: `
    <div class="px-4 pt-4">
      <a routerLink="/qibla" class="app-hero mb-3 flex items-center gap-4 rounded-3xl p-5 text-white">
        <svg class="h-12 w-12 text-primary-200" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><circle cx="12" cy="12" r="9"/><polygon points="15 9 13 13 9 15 11 11" fill="currentColor"/></svg>
        <span><span class="block text-lg font-bold">Qibla direction</span><span class="block text-sm text-white/80">Point your phone to face the Kaaba</span></span>
      </a>
      <app-hub-list [items]="items" />
      <h2 class="mb-2 mt-4 px-1 text-[15px] font-semibold text-ink">Duas</h2>
      <div class="flex flex-wrap gap-2">
        @for (c of categories; track c) {
          <a routerLink="/duas" [queryParams]="{ c }" class="rounded-full border border-line bg-surface px-3.5 py-2 text-sm text-ink">{{ c }}</a>
        }
      </div>
    </div>
  `,
})
export class PrayerHub {
  readonly categories = DUA_CATEGORIES;
  readonly items: HubItem[] = [
    { id: 'times', title: 'Prayer times', text: 'Today\'s times where you are (Umm al-Qura)', link: '/prayer-times', tone: 'gold' },
    { id: 'mosques', title: 'Mosques & Dawa centres', text: 'Nearby, with directions', link: '/mosques', tone: 'green' },
    { id: 'duas', title: 'Duas', text: 'Daily supplications with meaning', link: '/duas', tone: 'gold' },
    { id: 'salah', title: 'Salah (Namaz)', text: 'Learn the prayer step by step', link: '/salah', tone: 'green' },
  ];
}
