import { Component, effect, inject, input, signal } from '@angular/core';

import { TajweedService } from './tajweed.service';

/**
 * Plays a stored recitation (teacher's homework, student's recording, spoken feedback). The file needs
 * the sign-in token, so it is fetched first. Repeat and a slower speed help with listening and repeating.
 */
@Component({
  selector: 'app-protected-audio',
  standalone: true,
  template: `
    @if (url(); as u) {
      <div class="flex flex-wrap items-center gap-2">
        <audio #player [src]="u" controls [loop]="loop()" class="h-10 min-w-0 max-w-full flex-1"
               (loadedmetadata)="player.playbackRate = rate()"></audio>
        @if (practice()) {
          <button type="button" (click)="loop.set(!loop())" [attr.aria-pressed]="loop()"
                  class="rounded-lg border px-2.5 py-1.5 text-xs font-semibold"
                  [class.border-primary-400]="loop()" [class.bg-primary-50]="loop()" [class.text-primary-700]="loop()"
                  [class.border-line]="!loop()" [class.text-ink-soft]="!loop()">
            Repeat
          </button>
          <button type="button" (click)="toggleRate(player)"
                  class="rounded-lg border border-line px-2.5 py-1.5 text-xs font-semibold text-ink-soft">
            {{ rate() === 1 ? 'Normal speed' : 'Slower' }}
          </button>
        }
      </div>
    } @else if (failed()) {
      <p class="text-xs text-rose-600">Could not load the recording.</p>
    } @else {
      <div class="h-10 animate-pulse rounded-xl bg-surface-3"></div>
    }
  `,
})
export class ProtectedAudio {
  private readonly tajweed = inject(TajweedService);
  readonly fileId = input.required<string>();
  /** Show the Repeat and speed buttons. */
  readonly practice = input(false);

  readonly url = signal<string | null>(null);
  readonly failed = signal(false);
  readonly loop = signal(false);
  readonly rate = signal(1);

  constructor() {
    effect(() => {
      const id = this.fileId();
      this.url.set(null);
      this.failed.set(false);
      this.tajweed.fileUrl(id).then(
        (u) => this.fileId() === id && this.url.set(u),
        () => this.failed.set(true),
      );
    });
  }

  toggleRate(player: HTMLAudioElement): void {
    this.rate.set(this.rate() === 1 ? 0.75 : 1);
    player.playbackRate = this.rate();
  }
}
