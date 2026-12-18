import { Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { deenBase } from './app-chrome';
import { FeatureIcon } from './feature-icon';
import { renewAzanFromSavedPlace } from './prayer-times';

/** Short, well-known ayat; one a day. */
const VERSES: [string, string, string][] = [
  ['فَٱذْكُرُونِىٓ أَذْكُرْكُمْ', 'So remember Me; I will remember you.', 'Al-Baqarah 2:152'],
  ['إِنَّ مَعَ ٱلْعُسْرِ يُسْرًا', 'Indeed, with hardship comes ease.', 'Ash-Sharh 94:6'],
  ['أَلَا بِذِكْرِ ٱللَّهِ تَطْمَئِنُّ ٱلْقُلُوبُ', 'Truly, in the remembrance of Allah hearts find rest.', "Ar-Ra'd 13:28"],
  ['رَّبِّ زِدْنِى عِلْمًا', 'My Lord, increase me in knowledge.', 'Ta-Ha 20:114'],
  ['وَمَن يَتَوَكَّلْ عَلَى ٱللَّهِ فَهُوَ حَسْبُهُۥٓ', 'Whoever puts their trust in Allah, He is enough for them.', 'At-Talaq 65:3'],
  ['لَا يُكَلِّفُ ٱللَّهُ نَفْسًا إِلَّا وُسْعَهَا', 'Allah does not burden a soul beyond what it can bear.', 'Al-Baqarah 2:286'],
  ['لَا تَقْنَطُوا۟ مِن رَّحْمَةِ ٱللَّهِ', 'Do not despair of the mercy of Allah.', 'Az-Zumar 39:53'],
];

export interface Feature { id: string; label: string; link: string; tone: 'gold' | 'green' }

@Component({
  selector: 'app-mobile-home',
  standalone: true,
  imports: [RouterLink, FeatureIcon],
  template: `
    <div class="px-4 pt-4">
      <div class="app-hero rounded-3xl p-5 text-white">
        <div class="text-xs text-white/80">Verse of the day · {{ verse[2] }}</div>
        <div class="font-ar mt-2 text-right text-[27px] leading-[1.8]" dir="rtl" lang="ar">{{ verse[0] }}</div>
        <div class="mt-1 text-sm text-primary-200">“{{ verse[1] }}”</div>
      </div>

      @if (qaidaPage() > 0) {
        <h2 class="mb-2 mt-5 px-1 text-[15px] font-semibold text-ink">Continue</h2>
        <a routerLink="/qaida" class="flex items-center gap-3 rounded-2xl border border-line bg-surface p-4 shadow-sm">
          <span class="font-ar flex h-11 w-11 items-center justify-center rounded-xl bg-primary-100 text-2xl text-primary-700 dark:bg-primary-900/40 dark:text-primary-300">ب</span>
          <span class="min-w-0 flex-1">
            <span class="block font-semibold text-ink">Noorani Qaida</span>
            <span class="block text-sm text-muted">Page {{ qaidaPage() }} of 39</span>
            <span class="mt-2 block h-1.5 overflow-hidden rounded-full bg-primary-100 dark:bg-primary-900/40">
              <span class="block h-full rounded-full bg-primary-500" [style.width.%]="qaidaPage() / 39 * 100"></span>
            </span>
          </span>
        </a>
      }

      @if (dashboard()) {
        <a [routerLink]="dashboard()" class="mt-3 flex items-center gap-3 rounded-2xl border border-line bg-surface p-4 shadow-sm">
          <span class="flex h-11 w-11 items-center justify-center rounded-xl bg-accent-50 text-accent-700 dark:bg-accent-900/40 dark:text-accent-300">
            <svg class="h-6 w-6" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M2 9l10-5 10 5-10 5zM6 11v5c3 2 9 2 12 0v-5"/></svg>
          </span>
          <span class="flex-1"><span class="block font-semibold text-ink">My courses</span><span class="block text-sm text-muted">Lessons, classes and certificates</span></span>
          <svg class="h-5 w-5 text-subtle" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M9 18l6-6-6-6"/></svg>
        </a>
      }

      <h2 class="mb-2 mt-5 px-1 text-[15px] font-semibold text-ink">Everything</h2>
      <div class="grid grid-cols-3 gap-2.5">
        @for (f of features(); track f.id) {
          <a [routerLink]="f.link" class="flex flex-col items-center gap-2 rounded-2xl border border-line bg-surface px-2 pb-3 pt-3.5 text-center text-[12.5px] font-semibold text-ink shadow-sm active:scale-[.97]">
            <app-feature-icon [id]="f.id" [tone]="f.tone" />
            {{ f.label }}
          </a>
        }
      </div>
    </div>
  `,
})
export class MobileHome {
  constructor() {
    renewAzanFromSavedPlace();
  }

  private readonly auth = inject(AuthService);
  readonly verse = VERSES[Math.floor(Date.now() / 86_400_000) % VERSES.length];
  readonly qaidaPage = () => Number(localStorage.getItem('qaida-page')) || 0;

  readonly dashboard = computed(() => {
    const role = this.auth.user()?.role;
    return role === 'Student' ? '/student/dashboard' : role === 'Teacher' ? '/teacher/dashboard' : null;
  });

  readonly features = computed<Feature[]>(() => {
    const base = deenBase(this.auth.user()?.role);
    return [
      { id: 'qaida', label: 'Noorani Qaida', link: '/qaida', tone: 'gold' },
      { id: 'recite', label: 'Recite & check', link: '/recite', tone: 'green' },
      { id: 'memorize', label: 'Memorize', link: '/memorize', tone: 'gold' },
      { id: 'quran', label: "Qur'an", link: `${base}/quran`, tone: 'green' },
      { id: 'hadith', label: 'Hadith', link: `${base}/hadith`, tone: 'gold' },
      { id: 'arabic', label: 'Learn Arabic', link: '/arabic', tone: 'green' },
      { id: 'salah', label: 'Salah', link: '/salah', tone: 'gold' },
      { id: 'times', label: 'Prayer times', link: '/prayer-times', tone: 'green' },
      { id: 'duas', label: 'Duas', link: '/duas', tone: 'gold' },
      { id: 'qibla', label: 'Qibla', link: '/qibla', tone: 'green' },
      { id: 'mosques', label: 'Mosques & Dawa', link: '/mosques', tone: 'gold' },
      { id: 'translate', label: 'Translate', link: '/translate', tone: 'green' },
    ];
  });
}
