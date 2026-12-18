import { Component, OnDestroy, OnInit, computed, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';

import { currentPosition, distanceKm, KAABA, locationError, qiblaBearing, turnTo } from './geo';

type OrientationEventIOS = DeviceOrientationEvent & { webkitCompassHeading?: number };
const TICKS = Array.from({ length: 72 }, (_, i) => i * 5);
const LETTERS: [string, number][] = [['N', 0], ['E', 90], ['S', 180], ['W', 270]];

@Component({
  selector: 'app-qibla',
  standalone: true,
  imports: [DecimalPipe],
  template: `
    <div class="px-4 pt-4 text-center">
      @if (error()) {
        <div class="rounded-2xl border border-line bg-surface p-5 text-ink">
          <p>{{ error() }}</p>
          <button type="button" (click)="locate()" class="mt-4 rounded-xl bg-primary-600 px-5 py-3 font-semibold text-white">Try again</button>
        </div>
      } @else if (bearing() === null) {
        <p class="py-24 text-muted">Finding your location…</p>
      } @else {
        <div class="relative mx-auto mt-2 aspect-square w-full max-w-[300px]">
          <div class="absolute left-1/2 top-[-4px] z-10 h-0 w-0 -translate-x-1/2 border-x-[9px] border-t-[14px] border-x-transparent border-t-ink"></div>
          <svg viewBox="0 0 280 280" class="h-full w-full" [style.transform]="'rotate(' + -shownHeading() + 'deg)'" style="transition: transform .15s linear">
            <circle cx="140" cy="140" r="134" class="fill-surface stroke-line" stroke-width="2"/>
            <circle cx="140" cy="140" r="104" class="fill-primary-50 stroke-primary-100 dark:fill-primary-900/20 dark:stroke-primary-900/40"/>
            @for (d of ticks; track d) {
              <line [attr.x1]="140 + 128 * sin(d)" [attr.y1]="140 - 128 * cos(d)"
                    [attr.x2]="140 + (d % 90 ? (d % 10 ? 123 : 119) : 112) * sin(d)" [attr.y2]="140 - (d % 90 ? (d % 10 ? 123 : 119) : 112) * cos(d)"
                    class="stroke-muted" [attr.stroke-width]="d % 90 ? 1 : 2"/>
            }
            @for (l of letters; track l[0]) {
              <text [attr.x]="140 + 92 * sin(l[1])" [attr.y]="146 - 92 * cos(l[1])" text-anchor="middle" font-size="16" font-weight="700"
                    [attr.transform]="'rotate(' + shownHeading() + ' ' + (140 + 92 * sin(l[1])) + ' ' + (140 - 92 * cos(l[1])) + ')'"
                    [class]="l[0] === 'N' ? 'fill-rose-600' : 'fill-ink'">{{ l[0] }}</text>
            }
            <g [attr.transform]="'rotate(' + bearing() + ' 140 140)'">
              <path d="M140 38 L153 140 L140 127 L127 140z" [class]="aligned() ? 'fill-accent-500' : 'fill-accent-700'"/>
              <path d="M140 242 L150 140 L130 140z" class="fill-line"/>
              <g [attr.transform]="'rotate(' + (shownHeading() - (bearing() ?? 0)) + ' 140 26)'">
                <rect x="127" y="13" width="26" height="26" rx="4" fill="#1b1b1b"/>
                <rect x="127" y="20" width="26" height="3" fill="#bd8e26"/>
              </g>
            </g>
            <circle cx="140" cy="140" r="9" class="fill-primary-500" stroke="#fff" stroke-width="3"/>
          </svg>
        </div>

        @if (compass() === 'needs-tap') {
          <button type="button" (click)="startCompass()" class="mt-4 rounded-xl bg-primary-600 px-5 py-3 font-semibold text-white">Start compass</button>
        } @else if (compass() === 'none') {
          <p class="mt-4 font-semibold text-ink">No compass on this device</p>
          <p class="mt-1 text-sm text-muted">Face {{ bearing() | number: '1.0-0' }}° from north (north is at the top).</p>
        } @else {
          <p class="mt-4 text-lg font-bold" [class]="aligned() ? 'text-accent-600 dark:text-accent-300' : 'text-ink'">
            {{ aligned() ? '✓ You are facing the Qibla' : turn() > 0 ? 'Turn slowly to the right' : 'Turn slowly to the left' }}
          </p>
          <p class="mt-1 text-sm text-muted">Hold the phone flat, away from metal and magnets.</p>
        }

        <div class="mt-5 grid grid-cols-3 gap-2">
          <div class="rounded-2xl border border-line bg-surface p-3"><b class="block text-lg text-ink">{{ bearing() | number: '1.0-0' }}°</b><span class="text-xs text-muted">Qibla</span></div>
          <div class="rounded-2xl border border-line bg-surface p-3"><b class="block text-lg text-ink">{{ heading() === null ? '–' : (heading()! | number: '1.0-0') + '°' }}</b><span class="text-xs text-muted">You face</span></div>
          <div class="rounded-2xl border border-line bg-surface p-3"><b class="block text-lg text-ink">{{ distance() | number: '1.0-0' }} km</b><span class="text-xs text-muted">To Makkah</span></div>
        </div>
        <p class="mt-4 text-xs text-subtle">The compass can be a few degrees off. Calibrate it by moving the phone in a figure 8.</p>
      }
    </div>
  `,
})
export class QiblaPage implements OnInit, OnDestroy {
  readonly ticks = TICKS;
  readonly letters = LETTERS;
  readonly bearing = signal<number | null>(null);
  readonly distance = signal(0);
  readonly heading = signal<number | null>(null);
  readonly error = signal('');
  readonly compass = signal<'waiting' | 'on' | 'needs-tap' | 'none'>('waiting');
  readonly shownHeading = computed(() => this.heading() ?? 0);
  readonly turn = computed(() => turnTo(this.heading() ?? 0, this.bearing() ?? 0));
  readonly aligned = computed(() => this.heading() !== null && Math.abs(this.turn()) <= 5);
  private noCompassTimer: ReturnType<typeof setTimeout> | undefined;
  private buzzed = false;

  sin = (d: number) => Math.sin((d * Math.PI) / 180);
  cos = (d: number) => Math.cos((d * Math.PI) / 180);

  ngOnInit(): void {
    void this.locate();
    // Only iPhones make the page ask (after a tap) before it may read the compass.
    const ask = (globalThis.DeviceOrientationEvent as unknown as { requestPermission?: unknown })?.requestPermission;
    if (ask && /iPhone|iPad|iPod/.test(navigator.userAgent)) this.compass.set('needs-tap');
    else this.listen();
  }

  ngOnDestroy(): void {
    clearTimeout(this.noCompassTimer);
    window.removeEventListener('deviceorientationabsolute', this.onOrientation as EventListener);
    window.removeEventListener('deviceorientation', this.onOrientation as EventListener);
  }

  async locate(): Promise<void> {
    this.error.set('');
    try {
      const { coords } = await currentPosition();
      this.bearing.set(qiblaBearing(coords.latitude, coords.longitude));
      this.distance.set(distanceKm(coords.latitude, coords.longitude, KAABA.lat, KAABA.lng));
    } catch (e) {
      this.error.set(locationError(e));
    }
  }

  /** iPhone: the compass may only start after a tap. */
  async startCompass(): Promise<void> {
    const req = (DeviceOrientationEvent as unknown as { requestPermission: () => Promise<string> }).requestPermission;
    if ((await req()) === 'granted') this.listen();
    else this.compass.set('none');
  }

  private listen(): void {
    this.compass.set('waiting');
    // Android gives a north-based reading on 'deviceorientationabsolute'; iPhone on 'deviceorientation'.
    window.addEventListener('deviceorientationabsolute', this.onOrientation as EventListener);
    window.addEventListener('deviceorientation', this.onOrientation as EventListener);
    this.noCompassTimer = setTimeout(() => { if (this.heading() === null) this.compass.set('none'); }, 2500);
  }

  private readonly onOrientation = (e: OrientationEventIOS): void => {
    let h: number | null = null;
    if (typeof e.webkitCompassHeading === 'number') h = e.webkitCompassHeading;
    else if (e.absolute && e.alpha !== null) h = 360 - e.alpha;
    if (h === null) return;
    h = (h + (screen.orientation?.angle ?? 0) + 360) % 360;
    const prev = this.heading();
    // Smooth the jitter, going the short way round.
    this.heading.set(prev === null ? h : (prev + turnTo(prev, h) * 0.25 + 360) % 360);
    this.compass.set('on');
    if (this.aligned() && !this.buzzed) { this.buzzed = true; navigator.vibrate?.(60); }
    if (!this.aligned()) this.buzzed = false;
  };
}
