import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';

import { QaidaViewer } from './qaida-viewer';
import { Qaida, QaidaLesson } from './tajweed.models';
import { TajweedService, apiError } from './tajweed.service';

/**
 * SuperAdmin: upload the Noorani Qaida edition (a PDF) and map its lessons to page ranges.
 * Nothing about the Qaida is hard-coded; students and teachers see exactly what is uploaded here.
 */
@Component({
  selector: 'app-admin-qaida',
  standalone: true,
  imports: [FormsModule, QaidaViewer],
  template: `
    <section class="mx-auto w-full max-w-6xl px-4 py-8 sm:px-6 lg:px-8">
      <header class="mb-6">
        <p class="text-xs font-semibold uppercase tracking-wider text-primary-600">Admin · Quran with Tajweed</p>
        <h1 class="mt-1 text-3xl font-bold tracking-tight text-ink">Noorani Qaida</h1>
        <p class="mt-2 max-w-2xl text-sm text-muted">
          Upload the Qaida edition your teachers use, as a PDF, then list its lessons with their page numbers.
          Only upload an edition you are allowed to share with your students.
        </p>
      </header>

      <div class="grid gap-6 lg:grid-cols-[1fr_420px]">
        <div class="space-y-6">
          <form class="space-y-3 rounded-2xl border border-line bg-surface p-4 shadow-sm" (submit)="$event.preventDefault(); upload()">
            <h2 class="font-semibold text-ink">1. The book</h2>
            @if (qaida().book; as b) {
              <p class="rounded-xl bg-accent-50 p-3 text-sm text-accent-700">
                Current: <b>{{ b.title }}</b>, {{ b.pageCount }} pages. {{ b.sourceNote }}
              </p>
            }
            <label class="block">
              <span class="mb-1 block text-xs font-semibold text-muted">Title</span>
              <input [(ngModel)]="title" name="title" required maxlength="200" placeholder="Noorani Qaida (Indian edition)"
                     class="w-full rounded-xl border border-line bg-surface px-3 py-2 text-sm" />
            </label>
            <label class="block">
              <span class="mb-1 block text-xs font-semibold text-muted">Source and permission</span>
              <textarea [(ngModel)]="sourceNote" name="sourceNote" required maxlength="1000" rows="2"
                        placeholder="Publisher or website, and that you may share it with students"
                        class="w-full rounded-xl border border-line bg-surface px-3 py-2 text-sm"></textarea>
            </label>
            <input type="file" accept="application/pdf" (change)="pick($event)" class="block text-sm" />
            @if (pageCount()) { <p class="text-xs text-muted">{{ pageCount() }} pages found.</p> }
            @if (bookMsg()) { <p class="text-sm" [class.text-rose-600]="bookErr()" [class.text-accent-700]="!bookErr()">{{ bookMsg() }}</p> }
            <button type="submit" [disabled]="!file || !pageCount() || busy()"
                    class="rounded-xl bg-primary-600 px-4 py-2 text-sm font-semibold text-white disabled:opacity-50">
              {{ busy() ? 'Uploading…' : 'Upload PDF' }}
            </button>
          </form>

          <div class="space-y-3 rounded-2xl border border-line bg-surface p-4 shadow-sm">
            <h2 class="font-semibold text-ink">2. Lessons</h2>
            <p class="text-xs text-muted">Page numbers are PDF pages (as shown in the preview), not the numbers printed on the page.</p>
            <div class="overflow-x-auto">
              <table class="w-full min-w-[560px] text-sm">
                <thead class="text-left text-[11px] uppercase tracking-wide text-muted">
                  <tr><th class="w-14 py-1">No.</th><th>Title</th><th>Urdu title</th><th class="w-20">From</th><th class="w-20">To</th><th class="w-8"></th></tr>
                </thead>
                <tbody>
                  @for (l of lessons(); track $index; let i = $index) {
                    <tr>
                      <td class="py-1 pr-1"><input type="number" min="1" [(ngModel)]="l.number" [name]="'n' + i" class="w-full rounded-lg border border-line bg-surface px-2 py-1" /></td>
                      <td class="pr-1"><input [(ngModel)]="l.title" [name]="'t' + i" maxlength="200" class="w-full rounded-lg border border-line bg-surface px-2 py-1" /></td>
                      <td class="pr-1"><input [(ngModel)]="l.titleUr" [name]="'u' + i" dir="rtl" maxlength="200" class="w-full rounded-lg border border-line bg-surface px-2 py-1" /></td>
                      <td class="pr-1"><input type="number" min="1" [(ngModel)]="l.startPage" [name]="'s' + i" (focus)="preview.set(l.startPage)" class="w-full rounded-lg border border-line bg-surface px-2 py-1" /></td>
                      <td class="pr-1"><input type="number" min="1" [(ngModel)]="l.endPage" [name]="'e' + i" (focus)="preview.set(l.endPage)" class="w-full rounded-lg border border-line bg-surface px-2 py-1" /></td>
                      <td><button type="button" (click)="removeRow(i)" aria-label="Remove lesson" class="text-rose-600">✕</button></td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
            <div class="flex flex-wrap gap-2">
              <button type="button" (click)="addRow()" class="rounded-xl border border-line px-3 py-2 text-sm font-semibold text-ink-soft">+ Add lesson</button>
              <button type="button" (click)="saveLessons()" [disabled]="busy()" class="rounded-xl bg-primary-600 px-4 py-2 text-sm font-semibold text-white disabled:opacity-50">Save lessons</button>
            </div>
            @if (lessonMsg()) { <p class="text-sm" [class.text-rose-600]="lessonErr()" [class.text-accent-700]="!lessonErr()">{{ lessonMsg() }}</p> }
          </div>
        </div>

        <div>
          @if (qaida().book?.fileId; as fid) {
            <app-qaida-viewer [fileId]="fid" [(page)]="preview" [minPage]="1" [maxPage]="qaida().book!.pageCount" />
          } @else {
            <div class="rounded-2xl border-2 border-dashed border-line p-10 text-center text-sm text-muted">The preview appears after the PDF is uploaded.</div>
          }
        </div>
      </div>
    </section>
  `,
})
export class AdminQaidaPage {
  private readonly tajweed = inject(TajweedService);

  readonly qaida = signal<Qaida>({ book: null, lessons: [] });
  readonly lessons = signal<QaidaLesson[]>([]);
  readonly preview = signal(1);
  readonly pageCount = signal(0);
  readonly busy = signal(false);
  readonly bookMsg = signal<string | null>(null);
  readonly bookErr = signal(false);
  readonly lessonMsg = signal<string | null>(null);
  readonly lessonErr = signal(false);
  title = '';
  sourceNote = '';
  file: File | null = null;

  constructor() {
    this.load();
  }

  private load(): void {
    this.tajweed.getQaida().subscribe((q) => {
      this.qaida.set(q);
      this.lessons.set(q.lessons.map((l) => ({ ...l })));
      if (q.book) {
        this.title ||= q.book.title;
        this.sourceNote ||= q.book.sourceNote;
      }
    });
  }

  async pick(e: Event): Promise<void> {
    this.file = (e.target as HTMLInputElement).files?.[0] ?? null;
    this.pageCount.set(0);
    this.bookMsg.set(null);
    if (!this.file) return;
    if (this.file.size > 40 * 1024 * 1024) {
      this.fail('book', 'The PDF is larger than 40 MB.');
      this.file = null;
      return;
    }
    try {
      const pdfjs = await import('pdfjs-dist');
      pdfjs.GlobalWorkerOptions.workerSrc = '/pdfjs/pdf.worker.min.mjs';
      const doc = await pdfjs.getDocument({ data: new Uint8Array(await this.file.arrayBuffer()) }).promise;
      this.pageCount.set(doc.numPages);
      await doc.destroy();
    } catch {
      this.fail('book', 'That file could not be read as a PDF.');
      this.file = null;
    }
  }

  upload(): void {
    if (!this.file) return;
    this.busy.set(true);
    this.tajweed.uploadQaidaBook(this.title.trim(), this.sourceNote.trim(), this.pageCount(), this.file).subscribe({
      next: () => {
        this.busy.set(false);
        this.bookErr.set(false);
        this.bookMsg.set('Uploaded.');
        this.load();
      },
      error: (e) => {
        this.busy.set(false);
        this.fail('book', apiError(e, 'Upload failed.'));
      },
    });
  }

  addRow(): void {
    const ls = this.lessons();
    const last = ls[ls.length - 1];
    const start = last ? last.endPage + 1 : 1;
    this.lessons.set([...ls, { number: (last?.number ?? 0) + 1, title: '', titleUr: '', startPage: start, endPage: start }]);
  }

  removeRow(i: number): void {
    this.lessons.set(this.lessons().filter((_, j) => j !== i));
  }

  saveLessons(): void {
    this.busy.set(true);
    const body = this.lessons().map((l) => ({ ...l, number: +l.number, startPage: +l.startPage, endPage: +l.endPage, titleUr: l.titleUr || null }));
    this.tajweed.saveQaidaLessons(body).subscribe({
      next: () => {
        this.busy.set(false);
        this.lessonErr.set(false);
        this.lessonMsg.set('Lessons saved.');
        this.load();
      },
      error: (e) => {
        this.busy.set(false);
        this.fail('lesson', apiError(e, 'Could not save the lessons.'));
      },
    });
  }

  private fail(which: 'book' | 'lesson', msg: string): void {
    if (which === 'book') {
      this.bookErr.set(true);
      this.bookMsg.set(msg);
    } else {
      this.lessonErr.set(true);
      this.lessonMsg.set(msg);
    }
  }
}
