import { HttpClient } from '@angular/common/http';
import { Component, OnDestroy, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { isNativeApp, nativePlugin } from '../core/native';
import { environment } from '../../environments/environment';

interface Lang { code: string; speech?: string; label: string; rtl?: boolean }

const FROM: Lang[] = [
  { code: 'ar', speech: 'ar-SA', label: 'Arabic' },
  { code: 'ur', speech: 'ur-PK', label: 'Urdu', rtl: true },
  { code: 'en', speech: 'en-US', label: 'English' },
];
const TO: Lang[] = [
  { code: 'en', label: 'English' },
  { code: 'ur', label: 'اردو', rtl: true },
  { code: 'hi', label: 'हिन्दी' },
  { code: 'bn', label: 'বাংলা' },
  { code: 'id', label: 'Bahasa' },
  { code: 'tr', label: 'Türkçe' },
  { code: 'fr', label: 'Français' },
  { code: 'ar', label: 'العربية', rtl: true },
];

interface Line { heard: string; text: string; ayah?: string }
interface AyahHit { surah: number; ayah: number; surahName: string; textEn: string; textUr: string }

/** Pieces shorter than this are joined to the next one, so a sentence cut at a pause is translated whole. */
const SHORT = 10;
const words = (s: string) => s.split(/\s+/).filter(Boolean).length;
const SALLA = /صل[ىي] الله عليه وسلم/;

/** The on-device translator's habits fixed for religious speech. */
export function fixTerms(text: string, heard: string, to: string): string {
  if (to === 'en') {
    text = text.replace(/\bAllaah\b/g, 'Allah').replace(/\bGod's\b/g, "Allah's").replace(/\bGod\b/g, 'Allah');
    if (SALLA.test(heard)) text = text.replace(/,?\s*\(?(may allah bless him and (grant|give) him peace|peace (and blessings )?(of allah )?be upon him|pbuh)\)?/gi, ' ﷺ');
  }
  if (to === 'ur') text = text.replace(/خدا/g, 'اللہ');
  return text;
}
interface Listener { remove(): Promise<void> }

/**
 * Live translate: the phone's own speech recogniser writes down what the microphone hears and
 * Google's on-device translator (ML Kit) translates each line. Free, and works offline once
 * the languages are downloaded. Android app only: a browser has no free on-device translator.
 */
@Component({
  selector: 'app-translate',
  standalone: true,
  template: `
    <div class="px-4 pt-4">
      <div class="flex items-center gap-2">
        <label class="flex-1 rounded-2xl border border-line bg-surface px-3 py-2">
          <span class="block text-[11px] text-muted">From</span>
          <select class="w-full bg-transparent font-semibold text-ink outline-none" [value]="from().code" (change)="setFrom($any($event.target).value)" [disabled]="on()">
            @for (l of fromLangs; track l.code) { <option [value]="l.code">{{ l.label }}</option> }
          </select>
        </label>
        <svg class="h-5 w-5 shrink-0 text-muted" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M7 7h13l-4-4M17 17H4l4 4"/></svg>
        <div class="flex-1 rounded-2xl border border-line bg-surface px-3 py-2">
          <span class="block text-[11px] text-muted">To</span>
          <b class="text-ink">{{ to().label }}</b>
        </div>
      </div>
      <div class="-mx-4 mt-3 flex gap-2 overflow-x-auto px-4 pb-1 [scrollbar-width:none]">
        @for (l of toLangs; track l.code) {
          <button type="button" (click)="setTo(l)" [disabled]="on()"
                  class="shrink-0 rounded-full border px-3.5 py-2 text-sm"
                  [class]="l.code === to().code ? 'border-accent-600 bg-accent-600 text-white' : 'border-line bg-surface text-ink'">{{ l.label }}</button>
        }
      </div>

      <div class="mt-3 min-h-[260px] rounded-2xl border border-line bg-surface p-4 shadow-sm">
        @if (!supported) {
          <p class="py-16 text-center text-muted">Live translate works in the Android app.
            <a href="/app/Daura-e-Ilmiyah.apk" class="mt-2 block font-semibold text-primary-700 dark:text-primary-300">Download the Android app</a></p>
        } @else if (lines().length === 0 && !live().heard) {
          <p class="py-16 text-center text-sm text-muted">{{ status() || 'Tap the microphone while a khutbah, lecture or talk is playing near the phone. The translation appears here as it is spoken.' }}</p>
        }
        @for (l of lines(); track $index) {
          <div class="border-b border-line py-3 last:border-0">
            @if (l.ayah) { <span class="mb-1 inline-block rounded-full bg-primary-50 px-2 py-0.5 text-xs font-semibold text-primary-700 dark:bg-primary-900/40 dark:text-primary-300">Qur'an {{ l.ayah }}</span> }
            <p class="text-sm text-muted" [attr.dir]="from().rtl || from().code === 'ar' ? 'rtl' : null" [class.font-ar]="from().code === 'ar'">{{ l.heard }}</p>
            <p class="mt-1 text-base leading-relaxed text-ink" [attr.dir]="to().rtl ? 'rtl' : null" [class.font-ar]="to().code === 'ar'">{{ l.text }}</p>
          </div>
        }
        @if (live().heard) {
          <div class="py-3 opacity-80">
            <p class="text-sm text-muted" [attr.dir]="from().rtl || from().code === 'ar' ? 'rtl' : null">{{ live().heard }}</p>
            <p class="mt-1 text-base text-ink" [attr.dir]="to().rtl ? 'rtl' : null">{{ live().text }}</p>
          </div>
        }
      </div>

      @if (supported) {
        <div class="mt-5 flex flex-col items-center gap-2">
          <button type="button" (click)="on() ? stop() : start()" [disabled]="busy()"
                  [attr.aria-label]="on() ? 'Stop translating' : 'Start translating'"
                  class="relative flex h-20 w-20 items-center justify-center rounded-full text-white shadow-lg transition disabled:opacity-60"
                  [class]="on() ? 'bg-accent-600 listening' : 'bg-primary-500'">
            <svg class="h-8 w-8" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5 11a7 7 0 0 0 14 0M12 18v3"/></svg>
          </button>
          <p class="text-sm text-muted">{{ on() ? 'Listening… tap to stop' : status() && lines().length ? status() : 'Tap to start' }}</p>
          @if (lines().length && !on()) { <button type="button" (click)="lines.set([])" class="text-sm font-semibold text-primary-700 dark:text-primary-300">Clear</button> }
        </div>
        <p class="mt-4 text-center text-xs text-subtle">Listens through the microphone. Ayat of the Qur'an are shown with their published translation (Urdu and English). Other speech is machine translated and can be wrong.</p>
      }
    </div>
  `,
  styles: `
    .listening::before, .listening::after { content: ''; position: absolute; inset: -8px; border-radius: 9999px;
      border: 2px solid var(--color-accent-500); animation: ring 1.6s infinite; }
    .listening::after { animation-delay: .8s; }
    @keyframes ring { from { transform: scale(.9); opacity: .6 } to { transform: scale(1.35); opacity: 0 } }
  `,
})
export class TranslatePage implements OnDestroy {
  readonly fromLangs = FROM;
  readonly toLangs = TO;
  readonly supported = isNativeApp() && !!nativePlugin('SpeechRecognition') && !!nativePlugin('Translation');
  readonly from = signal(FROM[0]);
  readonly to = signal(TO[0]);
  readonly on = signal(false);
  readonly busy = signal(false);
  readonly status = signal('');
  readonly lines = signal<Line[]>([]);
  readonly live = signal<Line>({ heard: '', text: '' });
  private listeners: Listener[] = [];
  private seq = 0;
  private watchdog: ReturnType<typeof setInterval> | undefined;
  private commitTimer: ReturnType<typeof setTimeout> | undefined;

  private readonly http = inject(HttpClient);
  private get speech() { return nativePlugin('SpeechRecognition'); }
  private get translator() { return nativePlugin('Translation'); }

  setFrom(code: string): void { this.from.set(FROM.find((l) => l.code === code) ?? FROM[0]); }
  setTo(l: Lang): void { this.to.set(l); }

  async start(): Promise<void> {
    this.busy.set(true);
    this.status.set('');
    try {
      const perm = await this.speech.requestPermissions();
      if (perm.speechRecognition !== 'granted') {
        this.status.set('Allow the microphone for this app in your phone settings, then try again.');
        return;
      }
      if (!(await this.speech.available()).available) {
        this.status.set('This phone has no speech recogniser. Install or update the Google app, then try again.');
        return;
      }
      await this.ensureModels();
      this.listeners = [
        await this.speech.addListener('partialResults', (d: { matches?: string[] }) => this.heard(d.matches?.[0] ?? '')),
        // The final words arrive just after 'stopped', so wait a moment before keeping the line.
        await this.speech.addListener('listeningState', (d: { status: string }) => {
          if (d.status === 'stopped') { clearTimeout(this.commitTimer); this.commitTimer = setTimeout(() => this.endOfSentence(), 700); }
        }),
      ];
      this.on.set(true);
      // Android also stops silently on a long pause or an error: notice that and listen again.
      this.watchdog = setInterval(async () => {
        if (this.on() && !this.commitTimer && !(await this.speech.isListening()).listening) this.endOfSentence();
      }, 1500);
      await this.listen();
    } catch {
      this.status.set('Live translate could not start. Check your internet for the first use, then try again.');
      await this.stop();
    } finally {
      this.busy.set(false);
    }
  }

  async stop(): Promise<void> {
    this.on.set(false);
    clearInterval(this.watchdog);
    clearTimeout(this.commitTimer);
    this.commitTimer = undefined;
    this.endOfSentence();
    for (const l of this.listeners) await l.remove();
    this.listeners = [];
    try { await this.speech?.stop(); } catch { /* already stopped */ }
  }

  ngOnDestroy(): void { void this.stop(); }

  /** Each language is a one-time download of about 30 MB (English is built in). */
  private async ensureModels(): Promise<void> {
    const have: string[] = (await this.translator.getDownloadedModels()).languages ?? [];
    for (const code of [this.from().code, this.to().code]) {
      if (code !== 'en' && !have.includes(code)) {
        this.status.set(`Downloading ${code === this.to().code ? this.to().label : this.from().label} for offline use (about 30 MB, once)…`);
        await this.translator.downloadModel({ language: code });
      }
    }
    this.status.set('');
  }

  private async listen(): Promise<void> {
    if (!this.on()) return;
    try {
      await this.speech.start({ language: this.from().speech, partialResults: true, popup: false, maxResults: 1 });
    } catch {
      // Already listening, or a passing error: the watchdog starts it again.
    }
  }

  private heard(text: string): void {
    if (!text) return;
    const n = ++this.seq;
    this.live.update((l) => ({ ...l, heard: text }));
    void this.translate(text).then((t) => { if (n === this.seq) this.live.set({ heard: text, text: t }); });
  }

  /** The recogniser stopped (end of a sentence): keep the line and listen again. */
  private endOfSentence(): void {
    this.commitTimer = undefined;
    const line = this.live();
    if (line.heard) {
      this.live.set({ heard: '', text: '' });
      const prev = this.lines().at(-1);
      if (prev && !prev.ayah && words(prev.heard) < SHORT) {
        // The last piece was cut short by a pause: this is the rest of its sentence.
        const merged = { heard: `${prev.heard} ${line.heard}`, text: `${prev.text} ${line.text}` };
        this.lines.update((l) => [...l.slice(0, -1), merged]);
        void this.finish(this.lines().length - 1, merged.heard);
      } else {
        this.lines.update((l) => [...l, line]);
        void this.finish(this.lines().length - 1, line.heard);
      }
    }
    if (this.on()) void this.listen();
  }

  /** Final translation of a kept line: the published translation if it is an ayah, else the machine one. */
  private async finish(i: number, heard: string): Promise<void> {
    const to = this.to().code;
    const hit = this.from().code === 'ar' && (to === 'ur' || to === 'en') ? await this.findAyah(heard) : null;
    const done: Line = hit
      ? { heard, text: to === 'ur' ? hit.textUr : hit.textEn, ayah: `${hit.surah}:${hit.ayah}` }
      : { heard, text: await this.translate(heard) };
    // A later piece may have been joined to this line meanwhile: that one's result wins.
    this.lines.update((l) => l.map((x, j) => (j === i && x.heard === heard ? done : x)));
  }

  private async findAyah(text: string): Promise<AyahHit | null> {
    try {
      return await firstValueFrom(this.http.get<AyahHit | null>(`${environment.apiUrl}/library/ayah`, { params: { text } }));
    } catch {
      return null; // offline or busy: the machine translation stands
    }
  }

  private async translate(text: string): Promise<string> {
    if (this.from().code === this.to().code) return text;
    const r = await this.translator.translate({ text, sourceLanguage: this.from().code, targetLanguage: this.to().code });
    return fixTerms(r.text as string, text, this.to().code);
  }
}
