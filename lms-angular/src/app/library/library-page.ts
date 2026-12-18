import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, Router } from '@angular/router';

import { environment } from '../../environments/environment';
import { AiResult, HadithHit, LibraryResults, LibraryScope, LibraryService, highlightRuns } from './library.service';

/**
 * Qur'an & hadith library (free, open to everyone): full-text search over
 * our own database of verses and hadith.
 */
@Component({
  selector: 'app-library-page',
  imports: [FormsModule],
  templateUrl: './library-page.html',
})
export class LibraryPage {
  private readonly library = inject(LibraryService);
  private readonly router = inject(Router);

  readonly amiri = "'Amiri', serif";
  readonly runs = highlightRuns;

  /** AI tab exists only in the local dev build (environment.libraryAi). */
  readonly aiEnabled = environment.libraryAi;
  readonly tab = signal<'search' | 'ask'>('search');
  readonly answer = signal<AiResult | null>(null);

  readonly text = signal('');
  readonly scope = signal<LibraryScope>('all');

  readonly loading = signal(false);
  readonly error = signal<string | null>(null);

  readonly results = signal<LibraryResults | null>(null);
  readonly page = signal(1);
  readonly moreLoading = signal(false);
  readonly open = signal<Set<number>>(new Set());

  readonly canLoadMore = computed(() => {
    const r = this.results();
    return !!r && (r.quran.length < r.quranTotal || r.hadith.length < r.hadithTotal);
  });

  readonly examples = ['patience', 'fasting in Ramadan', 'kindness to parents', 'الصبر'];
  readonly askExamples = ['How to perform salah?', 'What is the reward of fasting?', 'How should we treat neighbours?'];

  setTab(t: 'search' | 'ask'): void {
    this.tab.set(t);
    this.error.set(null);
  }


  constructor() {
    // /library?q=... (home page search box, shared links): run it straight away.
    const params = inject(ActivatedRoute).snapshot.queryParamMap;
    const q = params.get('q')?.trim();
    if (q) {
      this.text.set(q);
      this.run();
    }
  }

  useExample(q: string): void {
    this.text.set(q);
    this.run();
  }

  run(): void {
    const q = this.text().trim();
    if (q.length < 2) return;
    this.error.set(null);
    this.loading.set(true);
    if (this.tab() === 'ask') {
      this.answer.set(null);
      this.library.ask(q).subscribe({
        next: (a) => { this.answer.set(a); this.loading.set(false); },
        error: (e) => this.fail(e),
      });
      return;
    }
    void this.router.navigate([], { queryParams: { q }, replaceUrl: true });
    this.page.set(1);
    this.open.set(new Set());
    this.library.search(q, this.scope(), 1).subscribe({
      next: (r) => { this.results.set(r); this.loading.set(false); },
      error: (e) => this.fail(e),
    });
  }

  loadMore(): void {
    const r = this.results();
    if (!r || this.moreLoading()) return;
    const next = this.page() + 1;
    this.moreLoading.set(true);
    this.library.search(r.query, this.scope(), next).subscribe({
      next: (more) => {
        this.results.set({ ...r, quran: [...r.quran, ...more.quran], hadith: [...r.hadith, ...more.hadith] });
        this.page.set(next);
        this.moreLoading.set(false);
      },
      error: () => this.moreLoading.set(false),
    });
  }

  toggle(h: HadithHit): void {
    this.open.update((s) => {
      const n = new Set(s);
      if (n.has(h.id)) n.delete(h.id); else n.add(h.id);
      return n;
    });
  }

  private fail(e: unknown): void {
    this.loading.set(false);
    const err = e as HttpErrorResponse;
    if (err?.status === 429) { this.error.set('Too many searches in a minute. Please wait a moment and try again.'); return; }
    const msg = err?.error?.message ?? Object.values(err?.error?.errors ?? {}).flat()[0];
    this.error.set(typeof msg === 'string' ? msg : 'Something went wrong. Please try again.');
  }
}
