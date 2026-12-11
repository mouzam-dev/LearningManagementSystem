import { Component, ElementRef, OnDestroy, effect, inject, input, model, signal, viewChild } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { TajweedService } from './tajweed.service';

type PdfDoc = import('pdfjs-dist').PDFDocumentProxy;

/** One PDF per file id per page load: pdf.js and the Qaida download are both fetched only when first needed. */
const docs = new Map<string, Promise<PdfDoc>>();

async function loadDoc(tajweed: TajweedService, fileId: string): Promise<PdfDoc> {
  let p = docs.get(fileId);
  if (!p) {
    p = (async () => {
      const pdfjs = await import('pdfjs-dist');
      pdfjs.GlobalWorkerOptions.workerSrc = '/pdfjs/pdf.worker.min.mjs';
      const data = await firstValueFrom(tajweed.fileBytes(fileId));
      return pdfjs.getDocument({ data: new Uint8Array(data) }).promise;
    })();
    p.catch(() => docs.delete(fileId));
    docs.set(fileId, p);
  }
  return p;
}

/** Shows one page of the uploaded Noorani Qaida PDF, sized to the width available, with previous / next. */
@Component({
  selector: 'app-qaida-viewer',
  standalone: true,
  template: `
    <div class="rounded-2xl border border-line bg-surface shadow-sm">
      <div class="flex items-center justify-between gap-2 border-b border-line px-3 py-2">
        <button type="button" (click)="go(page() - 1)" [disabled]="page() <= minPage()"
                class="rounded-lg border border-line px-3 py-1.5 text-sm font-semibold text-ink-soft disabled:opacity-40">
          ‹ Previous
        </button>
        <span class="text-sm font-semibold text-ink">Page {{ page() }} <span class="font-normal text-muted">of {{ maxPage() }}</span></span>
        <button type="button" (click)="go(page() + 1)" [disabled]="page() >= maxPage()"
                class="rounded-lg border border-line px-3 py-1.5 text-sm font-semibold text-ink-soft disabled:opacity-40">
          Next ›
        </button>
      </div>
      <div #box class="relative min-h-64 overflow-hidden bg-white p-2">
        @if (loading()) {
          <div class="absolute inset-0 flex items-center justify-center text-sm text-muted">Loading the Qaida…</div>
        }
        @if (error()) {
          <p class="p-6 text-center text-sm text-rose-600" role="alert">{{ error() }}</p>
        }
        <canvas #canvas class="mx-auto block max-w-full"></canvas>
      </div>
    </div>
  `,
})
export class QaidaViewer implements OnDestroy {
  private readonly tajweed = inject(TajweedService);
  readonly fileId = input.required<string>();
  readonly page = model(1);
  readonly minPage = input(1);
  readonly maxPage = input(1);

  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  private readonly canvas = viewChild.required<ElementRef<HTMLCanvasElement>>('canvas');
  private readonly box = viewChild.required<ElementRef<HTMLDivElement>>('box');
  private renderTask?: { cancel(): void; promise: Promise<void> };
  private readonly onResize = () => this.render();

  constructor() {
    effect(() => {
      this.fileId();
      this.page();
      this.render();
    });
    window.addEventListener('resize', this.onResize);
  }

  ngOnDestroy(): void {
    window.removeEventListener('resize', this.onResize);
    this.renderTask?.cancel();
  }

  go(p: number): void {
    this.page.set(Math.min(this.maxPage(), Math.max(this.minPage(), p)));
  }

  private async render(): Promise<void> {
    const id = this.fileId();
    const n = this.page();
    try {
      this.error.set(null);
      const doc = await loadDoc(this.tajweed, id);
      if (id !== this.fileId() || n !== this.page()) return;
      const pg = await doc.getPage(Math.min(Math.max(1, n), doc.numPages));
      const width = Math.max(240, this.box().nativeElement.clientWidth - 16);
      const base = pg.getViewport({ scale: 1 });
      const scale = Math.min(width / base.width, 2.5);
      const dpr = window.devicePixelRatio || 1;
      const vp = pg.getViewport({ scale: scale * dpr });
      const c = this.canvas().nativeElement;
      c.width = Math.floor(vp.width);
      c.height = Math.floor(vp.height);
      c.style.width = `${Math.floor(vp.width / dpr)}px`;
      this.renderTask?.cancel();
      this.renderTask = pg.render({ canvasContext: c.getContext('2d')!, viewport: vp });
      await this.renderTask.promise;
      this.loading.set(false);
    } catch (e: any) {
      if (e?.name === 'RenderingCancelledException') return;
      this.loading.set(false);
      this.error.set('Could not show this page of the Qaida.');
    }
  }
}
