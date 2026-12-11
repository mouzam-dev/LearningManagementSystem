import { HttpBackend, HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of, shareReplay } from 'rxjs';

import { environment } from '../../environments/environment';
import {
  NewHomework,
  PagedResult,
  Qaida,
  QaidaBook,
  QaidaLesson,
  StudentHomework,
  StudentTajweedOverview,
  TajweedPosition,
  TajweedSurah,
  TajweedTrack,
  TajweedVerse,
  TeacherAssignment,
  TeacherHomework,
  TeacherTajweedStudent,
  TeacherTajweedStudentDetail,
} from './tajweed.models';

export interface PositionBody {
  track: TajweedTrack;
  qaidaLessonNumber: number;
  qaidaPage: number;
  surahNumber: number;
  ayahNumber: number;
}

export interface ReciterAudio {
  verseNumber: number;
  url: string;
}

@Injectable({ providedIn: 'root' })
export class TajweedService {
  private readonly http = inject(HttpClient);
  /** For Quran.com calls: skips our interceptor so the user's sign-in token never leaves our API. */
  private readonly external = new HttpClient(inject(HttpBackend));
  private readonly api = environment.apiUrl;
  private readonly quranCom = 'https://api.quran.com/api/v4';
  private surahs$?: Observable<TajweedSurah[]>;
  private readonly blobUrls = new Map<string, Promise<string>>();

  // ---- Shared ----------------------------------------------------------------------------

  getQaida(): Observable<Qaida> {
    return this.http.get<Qaida>(`${this.api}/tajweed/qaida`);
  }

  getSurahs(): Observable<TajweedSurah[]> {
    this.surahs$ ??= this.http.get<TajweedSurah[]>(`${this.api}/tajweed/surahs`).pipe(shareReplay(1));
    return this.surahs$;
  }

  getVerses(surah: number, from?: number, to?: number): Observable<TajweedVerse[]> {
    let params = new HttpParams();
    if (from) params = params.set('from', from);
    if (to) params = params.set('to', to);
    return this.http.get<TajweedVerse[]>(`${this.api}/tajweed/surahs/${surah}/verses`, { params });
  }

  /**
   * A stored recording or the Qaida PDF as an object URL. They need the sign-in token, so they can't
   * be a plain <audio src>; each file is fetched once per page load (files never change).
   */
  fileUrl(fileId: string): Promise<string> {
    let p = this.blobUrls.get(fileId);
    if (!p) {
      p = new Promise<string>((resolve, reject) =>
        this.http.get(`${this.api}/tajweed/files/${fileId}`, { responseType: 'blob' }).subscribe({
          next: (b) => resolve(URL.createObjectURL(b)),
          error: (e) => {
            this.blobUrls.delete(fileId);
            reject(e);
          },
        }),
      );
      this.blobUrls.set(fileId, p);
    }
    return p;
  }

  fileBytes(fileId: string): Observable<ArrayBuffer> {
    return this.http.get(`${this.api}/tajweed/files/${fileId}`, { responseType: 'arraybuffer' });
  }

  // ---- Quran.com: Tajweed colours and reciter audio (best effort; the text itself is ours) ---

  /** Verse number -> Uthmani text with Quran.com's <tajweed class=...> rule markup. Empty map on failure. */
  getTajweedMarkup(surah: number): Observable<Map<number, string>> {
    return this.external
      .get<{ verses: { verse_key: string; text_uthmani_tajweed: string }[] }>(
        `${this.quranCom}/quran/verses/uthmani_tajweed?chapter_number=${surah}`,
      )
      .pipe(
        map((r) => new Map(r.verses.map((v) => [Number(v.verse_key.split(':')[1]), v.text_uthmani_tajweed]))),
        catchError(() => of(new Map<number, string>())),
      );
  }

  getReciters(): Observable<{ id: number; label: string }[]> {
    return this.external.get<{ recitations: any[] }>(`${this.quranCom}/resources/recitations?language=en`).pipe(
      map((r) =>
        r.recitations.map((x) => ({ id: x.id, label: x.style ? `${x.reciter_name} (${x.style})` : x.reciter_name })),
      ),
      catchError(() => of([])),
    );
  }

  /** Per-ayah audio for one surah from a Quran.com reciter. */
  getAyahAudio(reciterId: number, surah: number): Observable<ReciterAudio[]> {
    return this.external
      .get<{ audio_files: { verse_key: string; url: string }[] }>(
        `${this.quranCom}/recitations/${reciterId}/by_chapter/${surah}?per_page=300`,
      )
      .pipe(
        map((r) =>
          r.audio_files.map((a) => ({
            verseNumber: Number(a.verse_key.split(':')[1]),
            url: /^https?:|^\/\//.test(a.url) ? a.url : `https://verses.quran.com/${a.url}`,
          })),
        ),
        catchError(() => of([])),
      );
  }

  // ---- Student ---------------------------------------------------------------------------

  getMyOverview(): Observable<StudentTajweedOverview> {
    return this.http.get<StudentTajweedOverview>(`${this.api}/student/tajweed`);
  }

  saveMyPosition(body: PositionBody): Observable<TajweedPosition> {
    return this.http.put<TajweedPosition>(`${this.api}/student/tajweed/position`, body);
  }

  getMyHomework(pendingOnly: boolean, page = 1, pageSize = 20): Observable<PagedResult<StudentHomework>> {
    const params = new HttpParams().set('pendingOnly', pendingOnly).set('page', page).set('pageSize', pageSize);
    return this.http.get<PagedResult<StudentHomework>>(`${this.api}/student/tajweed/homework`, { params });
  }

  markPractised(assignmentId: number): Observable<StudentHomework> {
    return this.http.post<StudentHomework>(`${this.api}/student/tajweed/homework/${assignmentId}/practised`, {});
  }

  submitRecording(assignmentId: number, audio: Blob): Observable<StudentHomework> {
    const fd = new FormData();
    fd.append('audio', audio, fileName(audio));
    return this.http.post<StudentHomework>(`${this.api}/student/tajweed/homework/${assignmentId}/recording`, fd);
  }

  // ---- Teacher ---------------------------------------------------------------------------

  getStudents(search: string, page: number, pageSize: number): Observable<PagedResult<TeacherTajweedStudent>> {
    let params = new HttpParams().set('page', page).set('pageSize', pageSize);
    if (search) params = params.set('search', search);
    return this.http.get<PagedResult<TeacherTajweedStudent>>(`${this.api}/teacher/tajweed/students`, { params });
  }

  getStudent(studentId: string): Observable<TeacherTajweedStudentDetail> {
    return this.http.get<TeacherTajweedStudentDetail>(`${this.api}/teacher/tajweed/students/${studentId}`);
  }

  setStudentPosition(studentId: string, body: PositionBody): Observable<TajweedPosition> {
    return this.http.put<TajweedPosition>(`${this.api}/teacher/tajweed/students/${studentId}/position`, body);
  }

  getHomework(needsReview: boolean, page: number, pageSize = 10): Observable<PagedResult<TeacherHomework>> {
    const params = new HttpParams().set('needsReview', needsReview).set('page', page).set('pageSize', pageSize);
    return this.http.get<PagedResult<TeacherHomework>>(`${this.api}/teacher/tajweed/homework`, { params });
  }

  createHomework(h: NewHomework): Observable<TeacherHomework> {
    const fd = new FormData();
    fd.append('title', h.title);
    if (h.instructions) fd.append('instructions', h.instructions);
    fd.append('track', String(h.track));
    const opt = (k: string, v: number | null) => v != null && fd.append(k, String(v));
    opt('qaidaLessonNumber', h.qaidaLessonNumber);
    opt('pageFrom', h.pageFrom);
    opt('pageTo', h.pageTo);
    opt('surahNumber', h.surahNumber);
    opt('ayahFrom', h.ayahFrom);
    opt('ayahTo', h.ayahTo);
    fd.append('dueDate', h.dueDate);
    h.studentIds.forEach((id) => fd.append('studentIds', id));
    if (h.audio) fd.append('audio', h.audio, fileName(h.audio));
    return this.http.post<TeacherHomework>(`${this.api}/teacher/tajweed/homework`, fd);
  }

  deleteHomework(id: number): Observable<void> {
    return this.http.delete<void>(`${this.api}/teacher/tajweed/homework/${id}`);
  }

  review(assignmentId: number, feedback: string, rating: number | null, moveOn: boolean, audio: Blob | null): Observable<TeacherAssignment> {
    const fd = new FormData();
    if (feedback) fd.append('feedback', feedback);
    if (rating) fd.append('rating', String(rating));
    fd.append('moveOn', String(moveOn));
    if (audio) fd.append('audio', audio, fileName(audio));
    return this.http.post<TeacherAssignment>(`${this.api}/teacher/tajweed/assignments/${assignmentId}/review`, fd);
  }

  // ---- Admin -----------------------------------------------------------------------------

  uploadQaidaBook(title: string, sourceNote: string, pageCount: number, file: File): Observable<QaidaBook> {
    const fd = new FormData();
    fd.append('title', title);
    fd.append('sourceNote', sourceNote);
    fd.append('pageCount', String(pageCount));
    fd.append('file', file, file.name);
    return this.http.put<QaidaBook>(`${this.api}/tajweed/qaida/book`, fd);
  }

  saveQaidaLessons(lessons: QaidaLesson[]): Observable<QaidaLesson[]> {
    return this.http.put<QaidaLesson[]>(`${this.api}/tajweed/qaida/lessons`, lessons);
  }
}

function fileName(b: Blob): string {
  const t = b.type.split(';')[0];
  const ext = t.includes('webm') ? 'webm' : t.includes('ogg') ? 'ogg' : t.includes('mp4') || t.includes('m4a') ? 'm4a'
    : t.includes('mpeg') || t.includes('mp3') ? 'mp3' : t.includes('wav') ? 'wav' : 'audio';
  return `recitation.${ext}`;
}

/** The first message from an API error, for showing to the user. */
export function apiError(err: any, fallback: string): string {
  if (err?.status === 0) return 'Cannot reach the server. Check your connection.';
  const errors = err?.error?.errors;
  if (errors) {
    const first = Object.values(errors).flat()[0];
    if (first) return String(first);
  }
  return err?.error?.message ?? err?.error?.title ?? fallback;
}
