import { DatePipe } from '@angular/common';
import { Component, OnDestroy, computed, inject, signal } from '@angular/core';
import { forkJoin } from 'rxjs';

import { AudioRecorder } from './audio-recorder';
import { ProtectedAudio } from './protected-audio';
import { QaidaViewer } from './qaida-viewer';
import { QuranPractice } from './quran-practice';
import {
  AssignmentStatus,
  Qaida,
  QaidaLesson,
  RATING_LABELS,
  STATUS_LABELS,
  StudentHomework,
  TajweedPosition,
  TajweedSurah,
  TajweedTrack,
  homeworkRange,
  positionLabel,
} from './tajweed.models';
import { TajweedService, apiError } from './tajweed.service';

type Tab = 'homework' | 'qaida' | 'quran';

@Component({
  selector: 'app-student-tajweed',
  standalone: true,
  imports: [DatePipe, AudioRecorder, ProtectedAudio, QaidaViewer, QuranPractice],
  templateUrl: './student-tajweed.html',
})
export class StudentTajweedPage implements OnDestroy {
  private readonly tajweed = inject(TajweedService);

  readonly Track = TajweedTrack;
  readonly Status = AssignmentStatus;
  readonly statusLabels = STATUS_LABELS;
  readonly ratingLabels = RATING_LABELS;
  readonly range = homeworkRange;

  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  readonly tab = signal<Tab>('homework');
  readonly qaida = signal<Qaida>({ book: null, lessons: [] });
  readonly surahs = signal<TajweedSurah[]>([]);
  readonly position = signal<TajweedPosition | null>(null);
  readonly pendingCount = signal(0);

  readonly homework = signal<StudentHomework[]>([]);
  readonly showAll = signal(false);
  readonly hwPage = signal(1);
  readonly hwTotalPages = signal(1);
  readonly openId = signal<number | null>(null);
  readonly busyId = signal<number | null>(null);
  readonly hwError = signal<{ id: number; message: string } | null>(null);
  readonly recordings = new Map<number, Blob>();
  readonly hasRecording = signal<Record<number, boolean>>({});

  // Reader state, starting from the saved position.
  readonly qaidaPage = signal(1);
  readonly surahNo = signal(1);
  readonly ayahNo = signal(1);

  readonly where = computed(() => {
    const p = this.position();
    return p ? positionLabel(p, this.qaida().lessons, this.surahs()) : '';
  });
  readonly currentLesson = computed<QaidaLesson | undefined>(() => {
    const p = this.qaidaPage();
    const ls = this.qaida().lessons;
    return ls.find((l) => p >= l.startPage && p <= l.endPage) ?? [...ls].reverse().find((l) => l.startPage <= p) ?? ls[0];
  });
  readonly currentSurah = computed(() => this.surahs().find((s) => s.number === this.surahNo()));

  private saveTimer?: ReturnType<typeof setTimeout>;

  constructor() {
    forkJoin([this.tajweed.getMyOverview(), this.tajweed.getQaida(), this.tajweed.getSurahs()]).subscribe({
      next: ([o, q, s]) => {
        this.qaida.set(q);
        this.surahs.set(s);
        this.applyPosition(o.position);
        this.pendingCount.set(o.pendingHomework);
        this.tab.set(o.pendingHomework > 0 ? 'homework' : o.position.track === TajweedTrack.Quran ? 'quran' : 'qaida');
        this.loading.set(false);
      },
      error: (e) => {
        this.loading.set(false);
        this.error.set(apiError(e, 'Could not load Quran with Tajweed.'));
      },
    });
    this.loadHomework();
  }

  ngOnDestroy(): void {
    clearTimeout(this.saveTimer);
  }

  // ---- Homework ----------------------------------------------------------------------------

  loadHomework(): void {
    this.tajweed.getMyHomework(!this.showAll(), this.hwPage(), 10).subscribe({
      next: (r) => {
        this.homework.set(r.items);
        this.hwTotalPages.set(Math.max(1, r.totalPages));
        if (this.openId() === null && r.items.length && !this.showAll()) this.openId.set(r.items[0].assignmentId);
      },
      error: (e) => this.error.set(apiError(e, 'Could not load your homework.')),
    });
  }

  toggleAll(all: boolean): void {
    this.showAll.set(all);
    this.hwPage.set(1);
    this.loadHomework();
  }

  hwGo(page: number): void {
    this.hwPage.set(page);
    this.loadHomework();
  }

  toggleOpen(h: StudentHomework): void {
    this.openId.set(this.openId() === h.assignmentId ? null : h.assignmentId);
  }

  practised(h: StudentHomework): void {
    this.busyId.set(h.assignmentId);
    this.tajweed.markPractised(h.assignmentId).subscribe({
      next: (u) => this.replace(u),
      error: (e) => this.fail(h, apiError(e, 'Could not save.')),
    });
  }

  setRecording(h: StudentHomework, blob: Blob | null): void {
    if (blob) this.recordings.set(h.assignmentId, blob);
    else this.recordings.delete(h.assignmentId);
    this.hasRecording.set({ ...this.hasRecording(), [h.assignmentId]: !!blob });
  }

  send(h: StudentHomework): void {
    const blob = this.recordings.get(h.assignmentId);
    if (!blob) return;
    this.busyId.set(h.assignmentId);
    this.tajweed.submitRecording(h.assignmentId, blob).subscribe({
      next: (u) => {
        this.setRecording(h, null);
        this.replace(u);
      },
      error: (e) => this.fail(h, apiError(e, 'Could not send your recording.')),
    });
  }

  private replace(u: StudentHomework): void {
    this.busyId.set(null);
    this.hwError.set(null);
    this.homework.set(this.homework().map((x) => (x.assignmentId === u.assignmentId ? u : x)));
  }

  private fail(h: StudentHomework, message: string): void {
    this.busyId.set(null);
    this.hwError.set({ id: h.assignmentId, message });
  }

  overdue(h: StudentHomework): boolean {
    return h.status < AssignmentStatus.Submitted && h.dueDate < new Date().toISOString().slice(0, 10);
  }

  // ---- Readers -------------------------------------------------------------------------------

  onQaidaPage(page: number): void {
    this.qaidaPage.set(page);
    const lesson = this.currentLesson();
    if (lesson) this.savePosition(TajweedTrack.Qaida, lesson.number, page, this.surahNo(), this.ayahNo());
  }

  openLesson(number: number): void {
    const l = this.qaida().lessons.find((x) => x.number === number);
    if (l) this.onQaidaPage(l.startPage);
  }

  openSurah(n: number): void {
    this.surahNo.set(n);
    this.ayahNo.set(1);
    this.savePosition(TajweedTrack.Quran, this.currentLesson()?.number ?? 1, this.qaidaPage(), n, 1);
  }

  onAyah(a: number): void {
    this.ayahNo.set(a);
    this.savePosition(TajweedTrack.Quran, this.currentLesson()?.number ?? 1, this.qaidaPage(), this.surahNo(), a);
  }

  /** Saves where the student is, a moment after they stop moving (page flips come quickly). */
  private savePosition(track: TajweedTrack, lesson: number, page: number, surah: number, ayah: number): void {
    clearTimeout(this.saveTimer);
    this.saveTimer = setTimeout(() => {
      this.tajweed
        .saveMyPosition({ track, qaidaLessonNumber: lesson, qaidaPage: page, surahNumber: surah, ayahNumber: ayah })
        .subscribe({ next: (p) => this.position.set(p), error: () => {} });
    }, 800);
  }

  private applyPosition(p: TajweedPosition): void {
    this.position.set(p);
    const lessons = this.qaida().lessons;
    const firstPage = lessons[0]?.startPage ?? 1;
    this.qaidaPage.set(p.updatedAt ? p.qaidaPage : firstPage);
    this.surahNo.set(p.surahNumber);
    this.ayahNo.set(p.ayahNumber);
  }
}
