import { PagedResult } from '../student/models/course.models';

/** Matches LMS.Domain.Enums.TajweedTrack (sent as numbers). */
export enum TajweedTrack {
  Qaida = 0,
  Quran = 1,
}

/** Matches LMS.Domain.Enums.TajweedAssignmentStatus. */
export enum AssignmentStatus {
  Assigned = 0,
  Practised = 1,
  Submitted = 2,
  Reviewed = 3,
}

export interface TajweedPosition {
  track: TajweedTrack;
  qaidaLessonNumber: number;
  qaidaPage: number;
  surahNumber: number;
  ayahNumber: number;
  updatedAt: string | null;
}

export interface QaidaLesson {
  number: number;
  title: string;
  titleUr: string | null;
  startPage: number;
  endPage: number;
}

export interface QaidaBook {
  title: string;
  sourceNote: string;
  fileId: string | null;
  pageCount: number;
  updatedAt: string;
}

export interface Qaida {
  book: QaidaBook | null;
  lessons: QaidaLesson[];
}

export interface TajweedSurah {
  number: number;
  nameAr: string;
  nameEn: string;
  nameTransliterated: string;
  verseCount: number;
}

export interface TajweedVerse {
  verseNumber: number;
  textAr: string;
  textEn: string;
  textUr: string;
}

export interface StudentTajweedOverview {
  position: TajweedPosition;
  pendingHomework: number;
  reviewedUnseen: number;
}

interface HomeworkRange {
  title: string;
  instructions: string | null;
  track: TajweedTrack;
  qaidaLessonNumber: number | null;
  pageFrom: number | null;
  pageTo: number | null;
  surahNumber: number | null;
  surahName: string | null;
  ayahFrom: number | null;
  ayahTo: number | null;
  dueDate: string;
  createdAt: string;
}

export interface StudentHomework extends HomeworkRange {
  assignmentId: number;
  homeworkId: number;
  teacherName: string;
  teacherAudioFileId: string | null;
  status: AssignmentStatus;
  practiceCount: number;
  practisedAt: string | null;
  studentAudioFileId: string | null;
  submittedAt: string | null;
  feedback: string | null;
  rating: number | null;
  feedbackAudioFileId: string | null;
  reviewedAt: string | null;
}

export interface TeacherAssignment {
  assignmentId: number;
  studentId: string;
  studentName: string;
  status: AssignmentStatus;
  practiceCount: number;
  practisedAt: string | null;
  studentAudioFileId: string | null;
  submittedAt: string | null;
  feedback: string | null;
  rating: number | null;
  feedbackAudioFileId: string | null;
  reviewedAt: string | null;
}

export interface TeacherHomework extends HomeworkRange {
  id: number;
  audioFileId: string | null;
  students: TeacherAssignment[];
}

export interface TeacherTajweedStudent {
  studentId: string;
  name: string;
  email: string;
  position: TajweedPosition;
  pending: number;
  awaitingReview: number;
  reviewed: number;
  lastActivity: string | null;
}

export interface TeacherTajweedStudentDetail {
  studentId: string;
  name: string;
  email: string;
  position: TajweedPosition;
  homework: StudentHomework[];
}

export interface NewHomework {
  title: string;
  instructions: string;
  track: TajweedTrack;
  qaidaLessonNumber: number | null;
  pageFrom: number | null;
  pageTo: number | null;
  surahNumber: number | null;
  ayahFrom: number | null;
  ayahTo: number | null;
  dueDate: string; // yyyy-MM-dd
  studentIds: string[];
  audio: Blob | null;
}

export type { PagedResult };

export const RATING_LABELS: Record<number, string> = {
  1: 'Needs more practice',
  2: 'Good',
  3: 'Excellent',
};

export const STATUS_LABELS: Record<AssignmentStatus, string> = {
  [AssignmentStatus.Assigned]: 'Not started',
  [AssignmentStatus.Practised]: 'Practised',
  [AssignmentStatus.Submitted]: 'Recording sent',
  [AssignmentStatus.Reviewed]: 'Reviewed',
};

/** "Qaida lesson 3 · page 7" or "Al-Baqarah 1:5" style label for a position. */
export function positionLabel(p: TajweedPosition, lessons: QaidaLesson[] = [], surahs: TajweedSurah[] = []): string {
  if (!p.updatedAt) return 'Not started';
  if (p.track === TajweedTrack.Qaida) {
    const l = lessons.find((x) => x.number === p.qaidaLessonNumber);
    return `Qaida lesson ${p.qaidaLessonNumber}${l ? ` (${l.title})` : ''} · page ${p.qaidaPage}`;
  }
  const s = surahs.find((x) => x.number === p.surahNumber);
  return `${s ? s.nameTransliterated : 'Surah ' + p.surahNumber} · ayah ${p.ayahNumber}`;
}

/** "Lesson 2, pages 5–6" or "Al-Fatihah 1–7". */
export function homeworkRange(h: HomeworkRange): string {
  if (h.track === TajweedTrack.Qaida) {
    const pages = h.pageFrom === h.pageTo ? `page ${h.pageFrom}` : `pages ${h.pageFrom}–${h.pageTo}`;
    return `Qaida lesson ${h.qaidaLessonNumber}, ${pages}`;
  }
  return `${h.surahName ?? 'Surah ' + h.surahNumber} ${h.ayahFrom}–${h.ayahTo}`;
}
