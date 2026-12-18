import { Component, OnDestroy, OnInit, computed, signal } from '@angular/core';
import { CalculationMethod, Coordinates, PrayerTimes } from 'adhan';

import { isNativeApp } from '../core/native';
import { AZAN, azanOn, scheduleAzan } from './azan';
import { currentPosition, locationError } from './geo';

const PLACE = 'prayer.place';

interface Place { lat: number; lng: number; name: string }

export const PRAYERS = ['fajr', 'sunrise', 'dhuhr', 'asr', 'maghrib', 'isha'] as const;
type Prayer = (typeof PRAYERS)[number];
const NAMES: Record<Prayer, [string, string]> = {
  fajr: ['Fajr', 'الفجر'], sunrise: ['Sunrise', 'الشروق'], dhuhr: ['Dhuhr', 'الظهر'],
  asr: ['Asr', 'العصر'], maghrib: ['Maghrib', 'المغرب'], isha: ['Isha', 'العشاء'],
};

const HIJRI_MONTHS = ['Muharram', 'Safar', "Rabi' al-Awwal", "Rabi' al-Thani", 'Jumada al-Ula', 'Jumada al-Akhirah',
  'Rajab', "Sha'ban", 'Ramadan', 'Shawwal', "Dhu al-Qa'dah", 'Dhu al-Hijjah'];

/**
 * "9 Rajab 1448 AH". Only the numbers come from the Umm al-Qura calendar: Android's web view names the
 * months wrongly ("July 9, 1448 BC").
 */
export function hijriDate(day: Date): string {
  const parts = new Intl.DateTimeFormat('en-u-ca-islamic-umalqura', { day: 'numeric', month: 'numeric', year: 'numeric' }).formatToParts(day);
  const n = (type: string) => Number(parts.find((p) => p.type === type)?.value);
  return `${n('day')} ${HIJRI_MONTHS[n('month') - 1] ?? ''} ${n('year')} AH`;
}

/**
 * Today's prayer times by the Umm al-Qura method (Makkah's official calendar), worked out on the phone.
 * shortcut: in Ramadan Umm al-Qura sets Isha 120 min after Maghrib (90 here), add that if users ask.
 */
export function timesFor(lat: number, lng: number, day: Date): PrayerTimes {
  return new PrayerTimes(new Coordinates(lat, lng), day, CalculationMethod.UmmAlQura());
}

/** On app start: renew the week of azan alarms from the last known place. */
export function renewAzanFromSavedPlace(): void {
  try {
    const p = JSON.parse(localStorage.getItem(PLACE) ?? 'null') as Place | null;
    if (p) void scheduleAzan((day) => timesFor(p.lat, p.lng, day), p.name).catch(() => {});
  } catch { /* ignore */ }
}

@Component({
  selector: 'app-prayer-times',
  standalone: true,
  template: `
    <div class="px-4 pb-6 pt-4">
      <div class="app-hero rounded-3xl p-5 text-white">
        <p class="text-sm text-white/80">{{ hijri }} · {{ today.toLocaleDateString(undefined, { weekday: 'long', day: 'numeric', month: 'long' }) }}</p>
        @if (next(); as n) {
          <p class="mt-3 text-sm text-white/80">Next: <span class="font-semibold text-white">{{ n.name }}</span> at {{ time(n.at) }}</p>
          <p class="mt-1 text-4xl font-bold tabular-nums" aria-live="off">{{ countdown() }}</p>
        } @else if (state() === 'waiting') {
          <p class="mt-3 text-lg font-semibold">Finding your location…</p>
        }
        <p class="mt-3 flex items-center gap-1.5 text-sm text-primary-200">
          <svg class="h-4 w-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 21s7-6 7-12a7 7 0 0 0-14 0c0 6 7 12 7 12z"/><circle cx="12" cy="9" r="2.5"/></svg>
          {{ place()?.name || 'Your location' }}
        </p>
      </div>

      @if (error()) {
        <div class="mt-3 rounded-2xl border border-line bg-surface p-4 text-sm text-ink">
          {{ error() }}
          <button type="button" (click)="locate()" class="mt-3 block min-h-11 rounded-xl bg-primary-600 px-5 font-semibold text-white">Try again</button>
        </div>
      }

      @if (rows().length) {
        <ul class="mt-3 divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
          @for (r of rows(); track r.key) {
            <li class="flex items-center gap-3 px-4 py-3.5" [class.bg-primary-50]="r.key === next()?.key" [class.dark:bg-primary-900/30]="r.key === next()?.key">
              <span class="flex-1 text-[15px] font-semibold" [class.text-muted]="r.key === 'sunrise'" [class.text-ink]="r.key !== 'sunrise'">{{ r.name }}</span>
              <span class="font-ar text-lg text-muted" lang="ar">{{ r.ar }}</span>
              <span class="w-20 text-end text-[15px] font-semibold tabular-nums text-ink">{{ time(r.at) }}</span>
            </li>
          }
        </ul>
        @if (native) {
          <label class="mt-3 flex items-center gap-3 rounded-2xl border border-line bg-surface px-4 py-3.5 text-ink">
            <svg class="size-5 shrink-0 text-primary-600" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><path d="M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9M10.3 21a1.9 1.9 0 0 0 3.4 0"/></svg>
            <span class="flex-1"><span class="block text-[15px] font-semibold">Azan at prayer time</span>
              <span class="block text-xs text-muted">{{ azanNote() }}</span></span>
            <input type="checkbox" role="switch" class="size-6 accent-primary-600" [checked]="azan()" (change)="setAzan($any($event.target).checked)">
          </label>
        }
        <p class="mt-3 text-center text-xs text-muted">Umm al-Qura method, worked out from your location. Your local mosque's times may differ by a few minutes.
          <button type="button" (click)="locate()" class="font-semibold text-primary-700 dark:text-primary-300">Update location</button></p>
      }
    </div>
  `,
})
export class PrayerTimesPage implements OnInit, OnDestroy {
  readonly today = new Date();
  readonly hijri = hijriDate(this.today);
  readonly place = signal<Place | null>(null);
  readonly state = signal<'waiting' | 'ready'>('waiting');
  readonly error = signal('');
  readonly native = isNativeApp();
  readonly azan = signal(azanOn());
  readonly azanNote = signal('Plays the azan at each prayer, even when the app is closed.');
  readonly now = signal(Date.now());
  private clock?: ReturnType<typeof setInterval>;

  readonly rows = computed(() => {
    const p = this.place();
    if (!p) return [];
    const t = timesFor(p.lat, p.lng, this.today);
    return PRAYERS.map((key) => ({ key, name: NAMES[key][0], ar: NAMES[key][1], at: t[key] }));
  });

  /** The next prayer (not sunrise); after Isha, tomorrow's Fajr. */
  readonly next = computed(() => {
    const p = this.place();
    if (!p) return null;
    const now = this.now();
    const hit = this.rows().find((r) => r.key !== 'sunrise' && r.at.getTime() > now);
    if (hit) return hit;
    const tomorrow = new Date(this.today.getTime() + 86_400_000);
    return { key: 'fajr' as Prayer, name: 'Fajr', ar: NAMES.fajr[1], at: timesFor(p.lat, p.lng, tomorrow).fajr };
  });

  readonly countdown = computed(() => {
    const n = this.next();
    if (!n) return '';
    const s = Math.max(0, Math.round((n.at.getTime() - this.now()) / 1000));
    return [Math.floor(s / 3600), Math.floor(s / 60) % 60, s % 60].map((v) => String(v).padStart(2, '0')).join(':');
  });

  ngOnInit(): void {
    // Last place first, so the times show at once; then refresh it.
    try {
      const saved = JSON.parse(localStorage.getItem(PLACE) ?? 'null') as Place | null;
      if (saved) { this.place.set(saved); this.state.set('ready'); }
    } catch { /* ignore */ }
    this.clock = setInterval(() => this.now.set(Date.now()), 1000);
    void this.locate();
  }

  ngOnDestroy(): void {
    clearInterval(this.clock);
  }

  time(d: Date): string {
    return d.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
  }

  setAzan(on: boolean): void {
    this.azan.set(on);
    localStorage.setItem(AZAN, on ? 'on' : 'off');
    void this.renewAzan();
  }

  private async renewAzan(): Promise<void> {
    const p = this.place();
    if (!p) return;
    const ok = await scheduleAzan((day) => timesFor(p.lat, p.lng, day), p.name).catch(() => false);
    if (this.azan() && !ok) this.azanNote.set('Allow notifications for this app in your phone settings to hear the azan.');
  }

  async locate(): Promise<void> {
    this.error.set('');
    try {
      const { coords } = await currentPosition();
      // ~1 km is plenty for prayer times, and is all that leaves the phone for the place name.
      const lat = Math.round(coords.latitude * 100) / 100;
      const lng = Math.round(coords.longitude * 100) / 100;
      const old = this.place();
      const place: Place = { lat, lng, name: old && distance(old, lat, lng) < 0.05 ? old.name : '' };
      this.place.set(place);
      this.state.set('ready');
      if (!place.name) place.name = await placeName(lat, lng);
      this.place.set({ ...place });
      localStorage.setItem(PLACE, JSON.stringify(place));
      void this.renewAzan();
    } catch (e) {
      if (!this.place()) this.error.set(locationError(e));
    }
  }
}

function distance(p: Place, lat: number, lng: number): number {
  return Math.abs(p.lat - lat) + Math.abs(p.lng - lng);
}

/** City name for the header (OpenStreetMap); blank when offline. */
async function placeName(lat: number, lng: number): Promise<string> {
  try {
    const res = await fetch(`https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=10&lat=${lat}&lon=${lng}`);
    const a = (await res.json()).address ?? {};
    return [a.city ?? a.town ?? a.village ?? a.county ?? a.state, a.country].filter(Boolean).join(', ');
  } catch {
    return '';
  }
}
