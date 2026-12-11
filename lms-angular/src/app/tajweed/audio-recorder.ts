import { Component, OnDestroy, input, output, signal } from '@angular/core';

/**
 * Records a recitation with the microphone (or takes an audio file) and hands back the Blob.
 * Uses MediaRecorder: Opus in WebM on Chrome/Android, AAC in MP4 on Safari/iOS.
 */
@Component({
  selector: 'app-audio-recorder',
  standalone: true,
  template: `
    <div class="rounded-2xl border border-line bg-surface-2 p-3">
      @switch (state()) {
        @case ('idle') {
          <div class="flex flex-wrap items-center gap-2">
            <button type="button" (click)="start()"
                    class="inline-flex items-center gap-2 rounded-xl bg-rose-600 px-4 py-2 text-sm font-semibold text-white hover:bg-rose-700">
              <span class="h-2.5 w-2.5 rounded-full bg-white"></span> {{ label() }}
            </button>
            @if (allowFile()) {
              <label class="cursor-pointer rounded-xl border border-line bg-surface px-3 py-2 text-sm font-semibold text-ink-soft hover:border-line-strong">
                Or choose an audio file
                <input type="file" accept="audio/*" class="hidden" (change)="pick($event)" />
              </label>
            }
          </div>
        }
        @case ('recording') {
          <div class="flex items-center gap-3">
            <span class="h-3 w-3 animate-pulse rounded-full bg-rose-600" aria-hidden="true"></span>
            <span class="font-mono text-sm text-ink">{{ clock() }}</span>
            <button type="button" (click)="stop()"
                    class="rounded-xl bg-ink px-4 py-2 text-sm font-semibold text-surface hover:opacity-90">Stop</button>
          </div>
        }
        @case ('recorded') {
          <div class="flex flex-wrap items-center gap-2">
            <audio [src]="previewUrl()" controls class="h-10 max-w-full flex-1"></audio>
            <button type="button" (click)="reset()"
                    class="rounded-xl border border-line bg-surface px-3 py-2 text-sm font-semibold text-ink-soft hover:border-line-strong">
              Record again
            </button>
          </div>
        }
      }
      @if (error()) {
        <p class="mt-2 text-xs text-rose-600" role="alert">{{ error() }}</p>
      }
    </div>
  `,
})
export class AudioRecorder implements OnDestroy {
  readonly label = input('Record');
  readonly allowFile = input(true);
  readonly recorded = output<Blob | null>();

  readonly state = signal<'idle' | 'recording' | 'recorded'>('idle');
  readonly previewUrl = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly clock = signal('0:00');

  private recorder?: MediaRecorder;
  private stream?: MediaStream;
  private chunks: Blob[] = [];
  private timer?: ReturnType<typeof setInterval>;
  private static readonly MaxSeconds = 15 * 60;
  private static readonly MaxBytes = 10 * 1024 * 1024;

  async start(): Promise<void> {
    this.error.set(null);
    if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
      this.error.set('This browser cannot record. Choose an audio file instead.');
      return;
    }
    try {
      this.stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true } });
    } catch {
      this.error.set('Microphone access was refused. Allow it in your browser or phone settings and try again.');
      return;
    }
    const type = ['audio/webm;codecs=opus', 'audio/mp4', 'audio/ogg;codecs=opus'].find((t) => MediaRecorder.isTypeSupported(t));
    this.recorder = new MediaRecorder(this.stream, { ...(type ? { mimeType: type } : {}), audioBitsPerSecond: 48000 });
    this.chunks = [];
    this.recorder.ondataavailable = (e) => e.data.size && this.chunks.push(e.data);
    this.recorder.onstop = () => this.finish();
    this.recorder.start(1000);
    const started = Date.now();
    this.state.set('recording');
    this.timer = setInterval(() => {
      const s = Math.floor((Date.now() - started) / 1000);
      this.clock.set(`${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`);
      if (s >= AudioRecorder.MaxSeconds) this.stop();
    }, 500);
  }

  stop(): void {
    clearInterval(this.timer);
    if (this.recorder?.state === 'recording') this.recorder.stop();
  }

  pick(e: Event): void {
    const file = (e.target as HTMLInputElement).files?.[0];
    if (!file) return;
    if (file.size > AudioRecorder.MaxBytes) {
      this.error.set('That file is larger than 10 MB.');
      return;
    }
    this.error.set(null);
    this.show(file);
  }

  reset(): void {
    this.revoke();
    this.state.set('idle');
    this.clock.set('0:00');
    this.recorded.emit(null);
  }

  ngOnDestroy(): void {
    clearInterval(this.timer);
    this.recorder?.state === 'recording' && this.recorder.stop();
    this.stream?.getTracks().forEach((t) => t.stop());
    this.revoke();
  }

  private finish(): void {
    this.stream?.getTracks().forEach((t) => t.stop());
    const blob = new Blob(this.chunks, { type: this.recorder?.mimeType || 'audio/webm' });
    if (blob.size > AudioRecorder.MaxBytes) {
      this.error.set('The recording is too long (over 10 MB). Please record a shorter part.');
      this.state.set('idle');
      return;
    }
    this.show(blob);
  }

  private show(blob: Blob): void {
    this.revoke();
    this.previewUrl.set(URL.createObjectURL(blob));
    this.state.set('recorded');
    this.recorded.emit(blob);
  }

  private revoke(): void {
    const u = this.previewUrl();
    if (u) URL.revokeObjectURL(u);
    this.previewUrl.set(null);
  }
}
