import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';

import { AudioRecorder } from './audio-recorder';
import { ProtectedAudio } from './protected-audio';
import { QaidaViewer } from './qaida-viewer';
import {
  AssignmentStatus,
  Qaida,
  RATING_LABELS,
  STATUS_LABELS,
  TajweedPosition,
  TajweedSurah,
  TajweedTrack,
  TeacherAssignment,
  TeacherHomework,
  TeacherTajweedStudent,
  TeacherTajweedStudentDetail,
  homeworkRange,
} from './tajweed.models';
import { TajweedService, apiError } from './tajweed.service';

type Tab = 'students' | 'new' | 'review';

interface ReviewDraft {
  feedback: string;
  rating: number | null;
  moveOn: boolean;
  audio: Blob | null;
  busy: boolean;
  error: string | null;
}

@Component({
  selector: 'app-teacher-tajweed',
  standalone: true,
  imports: [DatePipe, FormsModule, AudioRecorder, ProtectedAudio, QaidaViewer],
  templateUrl: './teacher-tajweed.html',
})
export class TeacherTajweedPage {
  private readonly tajweed = inject(TajweedService);

  readonly Track = TajweedTrack;
  readonly Status = AssignmentStatus;
  readonly statusLabels = STATUS_LABELS;
  readonly ratingLabels = RATING_LABELS;
  readonly range = homeworkRange;

  readonly tab = signal<Tab>('students');
  readonly qaida = signal<Qaida>({ book: null, lessons: [] });
  readonly surahs = signal<TajweedSurah[]>([]);

  // ---- Students tab ------------------------------------------------------------------------
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  readonly students = signal<TeacherTajweedStudent[]>([]);
  readonly search = signal('');
  readonly page = signal(1);
  readonly totalPages = signal(1);
  readonly totalCount = signal(0);
  readonly detail = signal<TeacherTajweedStudentDetail | null>(null);
  readonly posDraft = signal<TajweedPosition | null>(null);
  readonly posMsg = signal<string | null>(null);

  // ---- New homework tab -----------------------------------------------------------------------
  readonly allStudents = signal<TeacherTajweedStudent[]>([]);
  readonly pickSearch = signal('');
  readonly picked = signal<Set<string>>(new Set());
  readonly form = {
    track: TajweedTrack.Qaida,
    title: '',
    instructions: '',
    lesson: 1,
    pageFrom: 1,
    pageTo: 1,
    surah: 1,
    ayahFrom: 1,
    ayahTo: 7,
    dueDate: today(),
  };
  readonly formVersion = signal(0); // bump to re-evaluate computed values that read the plain form object
  private audio: Blob | null = null;
  readonly hasAudio = signal(false);
  readonly saving = signal(false);
  readonly formError = signal<string | null>(null);
  readonly formDone = signal<string | null>(null);
  readonly recorderKey = signal(0);

  // ---- Review tab -----------------------------------------------------------------------------
  readonly needsReview = signal(true);
  readonly homework = signal<TeacherHomework[]>([]);
  readonly hwPage = signal(1);
  readonly hwTotalPages = signal(1);
  readonly drafts = signal<Record<number, ReviewDraft>>({});
  readonly hwError = signal<string | null>(null);

  readonly filteredPick = computed(() => {
    const q = this.pickSearch().trim().toLowerCase();
    return this.allStudents().filter((s) => !q || s.name.toLowerCase().includes(q) || s.email.toLowerCase().includes(q));
  });
  readonly lessonObj = computed(() => {
    this.formVersion();
    return this.qaida().lessons.find((l) => l.number === +this.form.lesson);
  });
  readonly surahObj = computed(() => {
    this.formVersion();
    return this.surahs().find((s) => s.number === +this.form.surah);
  });

  constructor() {
    forkJoin([this.tajweed.getQaida(), this.tajweed.getSurahs()]).subscribe({
      next: ([q, s]) => {
        this.qaida.set(q);
        this.surahs.set(s);
        if (q.lessons.length) this.setLesson(q.lessons[0].number);
        this.suggestTitle();
      },
    });
    this.fetchStudents();
  }

  // ---- Students --------------------------------------------------------------------------------

  fetchStudents(): void {
    this.loading.set(true);
    this.tajweed.getStudents(this.search().trim(), this.page(), 25).subscribe({
      next: (r) => {
        this.students.set(r.items);
        this.totalPages.set(Math.max(1, r.totalPages));
        this.totalCount.set(r.totalCount);
        this.loading.set(false);
      },
      error: (e) => {
        this.loading.set(false);
        this.error.set(apiError(e, 'Could not load your students.'));
      },
    });
  }

  runSearch(v: string): void {
    this.search.set(v);
    this.page.set(1);
    this.fetchStudents();
  }

  goTo(p: number): void {
    this.page.set(p);
    this.fetchStudents();
  }

  qaidaLabel(p: TajweedPosition): string {
    if (!p.updatedAt) return 'Not started';
    const l = this.qaida().lessons.find((x) => x.number === p.qaidaLessonNumber);
    return `Lesson ${p.qaidaLessonNumber}${l ? ' · ' + l.title : ''}, p. ${p.qaidaPage}`;
  }

  quranLabel(p: TajweedPosition): string {
    if (!p.updatedAt || p.track !== TajweedTrack.Quran) return '—';
    const s = this.surahs().find((x) => x.number === p.surahNumber);
    return `${s?.nameTransliterated ?? 'Surah ' + p.surahNumber} ${p.surahNumber}:${p.ayahNumber}`;
  }

  openStudent(s: TeacherTajweedStudent): void {
    this.posMsg.set(null);
    this.detail.set(null);
    this.tajweed.getStudent(s.studentId).subscribe({
      next: (d) => {
        this.detail.set(d);
        this.posDraft.set({ ...d.position });
      },
      error: (e) => this.error.set(apiError(e, 'Could not load this student.')),
    });
  }

  updateDraft(patch: Partial<TajweedPosition>): void {
    const d = this.posDraft();
    if (!d) return;
    const next = { ...d, ...patch };
    if (patch.qaidaLessonNumber != null) {
      const l = this.qaida().lessons.find((x) => x.number === +patch.qaidaLessonNumber!);
      if (l) next.qaidaPage = l.startPage;
    }
    this.posDraft.set(next);
  }

  savePosition(): void {
    const d = this.detail();
    const p = this.posDraft();
    if (!d || !p) return;
    this.tajweed
      .setStudentPosition(d.studentId, {
        track: +p.track,
        qaidaLessonNumber: +p.qaidaLessonNumber,
        qaidaPage: +p.qaidaPage,
        surahNumber: +p.surahNumber,
        ayahNumber: +p.ayahNumber,
      })
      .subscribe({
        next: (pos) => {
          this.detail.set({ ...d, position: pos });
          this.posMsg.set('Saved. The student will continue from here.');
          this.fetchStudents();
        },
        error: (e) => this.posMsg.set(apiError(e, 'Could not save.')),
      });
  }

  /** Start a homework for this one student, from where they are. */
  homeworkFor(d: TeacherTajweedStudentDetail): void {
    this.openNew();
    this.picked.set(new Set([d.studentId]));
    const p = d.position;
    if (p.track === TajweedTrack.Quran) {
      this.form.track = TajweedTrack.Quran;
      this.form.surah = p.surahNumber;
      this.form.ayahFrom = p.ayahNumber;
      this.form.ayahTo = Math.min(p.ayahNumber + 4, this.surahs().find((s) => s.number === p.surahNumber)?.verseCount ?? p.ayahNumber);
    } else {
      this.form.track = TajweedTrack.Qaida;
      this.setLesson(p.qaidaLessonNumber);
      this.form.pageFrom = this.form.pageTo = p.qaidaPage;
    }
    this.formVersion.update((v) => v + 1);
    this.suggestTitle();
  }

  // ---- New homework ----------------------------------------------------------------------------

  openNew(): void {
    this.tab.set('new');
    this.formDone.set(null);
    if (!this.allStudents().length) {
      this.tajweed.getStudents('', 1, 200).subscribe({ next: (r) => this.allStudents.set(r.items) });
    }
  }

  togglePick(id: string): void {
    const s = new Set(this.picked());
    s.has(id) ? s.delete(id) : s.add(id);
    this.picked.set(s);
  }

  pickAll(on: boolean): void {
    this.picked.set(on ? new Set([...this.picked(), ...this.filteredPick().map((s) => s.studentId)]) : new Set());
  }

  setTrack(t: TajweedTrack): void {
    this.form.track = t;
    this.formChanged();
  }

  setLesson(n: number): void {
    this.form.lesson = +n;
    const l = this.qaida().lessons.find((x) => x.number === +n);
    if (l) this.form.pageFrom = this.form.pageTo = l.startPage;
    this.formChanged();
  }

  setSurah(n: number): void {
    this.form.surah = +n;
    const s = this.surahs().find((x) => x.number === +n);
    this.form.ayahFrom = 1;
    this.form.ayahTo = Math.min(s?.verseCount ?? 1, 7);
    this.formChanged();
  }

  formChanged(): void {
    this.formVersion.update((v) => v + 1);
    this.suggestTitle();
  }

  private lastSuggested = '';
  private suggestTitle(): void {
    if (this.form.title && this.form.title !== this.lastSuggested) return; // the teacher typed their own
    let t: string;
    if (+this.form.track === TajweedTrack.Qaida) {
      const l = this.qaida().lessons.find((x) => x.number === +this.form.lesson);
      t = `Qaida lesson ${this.form.lesson}${l ? ': ' + l.title : ''}`;
    } else {
      const s = this.surahs().find((x) => x.number === +this.form.surah);
      t = `${s?.nameTransliterated ?? 'Surah ' + this.form.surah} ${this.form.ayahFrom}–${this.form.ayahTo}`;
    }
    this.form.title = this.lastSuggested = t;
  }

  setAudio(b: Blob | null): void {
    this.audio = b;
    this.hasAudio.set(!!b);
  }

  submit(): void {
    this.formError.set(null);
    if (!this.picked().size) {
      this.formError.set('Choose at least one student.');
      return;
    }
    const qaida = +this.form.track === TajweedTrack.Qaida;
    this.saving.set(true);
    this.tajweed
      .createHomework({
        title: this.form.title.trim(),
        instructions: this.form.instructions.trim(),
        track: +this.form.track,
        qaidaLessonNumber: qaida ? +this.form.lesson : null,
        pageFrom: qaida ? +this.form.pageFrom : null,
        pageTo: qaida ? +this.form.pageTo : null,
        surahNumber: qaida ? null : +this.form.surah,
        ayahFrom: qaida ? null : +this.form.ayahFrom,
        ayahTo: qaida ? null : +this.form.ayahTo,
        dueDate: this.form.dueDate,
        studentIds: [...this.picked()],
        audio: this.audio,
      })
      .subscribe({
        next: (h) => {
          this.saving.set(false);
          this.formDone.set(`Homework sent to ${h.students.length} ${h.students.length === 1 ? 'student' : 'students'}.`);
          this.picked.set(new Set());
          this.form.instructions = '';
          this.form.title = '';
          this.suggestTitle();
          this.setAudio(null);
          this.recorderKey.update((k) => k + 1);
          this.fetchStudents();
        },
        error: (e) => {
          this.saving.set(false);
          this.formError.set(apiError(e, 'Could not save the homework.'));
        },
      });
  }

  // ---- Review ------------------------------------------------------------------------------------

  openReview(): void {
    this.tab.set('review');
    this.loadHomework();
  }

  loadHomework(): void {
    this.hwError.set(null);
    this.tajweed.getHomework(this.needsReview(), this.hwPage(), 10).subscribe({
      next: (r) => {
        this.homework.set(r.items);
        this.hwTotalPages.set(Math.max(1, r.totalPages));
      },
      error: (e) => this.hwError.set(apiError(e, 'Could not load homework.')),
    });
  }

  setNeedsReview(v: boolean): void {
    this.needsReview.set(v);
    this.hwPage.set(1);
    this.loadHomework();
  }

  hwGo(p: number): void {
    this.hwPage.set(p);
    this.loadHomework();
  }

  draft(a: TeacherAssignment): ReviewDraft {
    return (
      this.drafts()[a.assignmentId] ?? {
        feedback: a.feedback ?? '',
        rating: a.rating,
        moveOn: a.status !== AssignmentStatus.Reviewed,
        audio: null,
        busy: false,
        error: null,
      }
    );
  }

  patchDraft(a: TeacherAssignment, patch: Partial<ReviewDraft>): void {
    this.drafts.set({ ...this.drafts(), [a.assignmentId]: { ...this.draft(a), ...patch } });
  }

  sendReview(h: TeacherHomework, a: TeacherAssignment): void {
    const d = this.draft(a);
    this.patchDraft(a, { busy: true, error: null });
    this.tajweed.review(a.assignmentId, d.feedback.trim(), d.rating, d.moveOn, d.audio).subscribe({
      next: (u) => {
        const rest = { ...this.drafts() };
        delete rest[a.assignmentId];
        this.drafts.set(rest);
        this.homework.set(
          this.homework().map((x) =>
            x.id === h.id ? { ...x, students: x.students.map((s) => (s.assignmentId === u.assignmentId ? u : s)) } : x,
          ),
        );
        this.fetchStudents();
      },
      error: (e) => this.patchDraft(a, { busy: false, error: apiError(e, 'Could not save the review.') }),
    });
  }

  remove(h: TeacherHomework): void {
    if (!confirm(`Delete "${h.title}" for all ${h.students.length} students? Their recordings are deleted too.`)) return;
    this.tajweed.deleteHomework(h.id).subscribe({
      next: () => this.homework.set(this.homework().filter((x) => x.id !== h.id)),
      error: (e) => this.hwError.set(apiError(e, 'Could not delete.')),
    });
  }

  count(h: TeacherHomework, st: AssignmentStatus): number {
    return h.students.filter((s) => s.status === st).length;
  }
}

function today(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}
