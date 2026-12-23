import { QuranLesson, lessonRange, nextSurah, quizQuestions, quizScore, revision, streak } from './lessons';

const lesson = (id: string, learntOn?: string): QuranLesson => ({
  id, practice: 'hifz', surah: 100, from: 1, to: 3, created: '2026-01-01T00:00:00Z',
  attempts: learntOn ? [{ date: learntOn, score: 0.9 }] : [{ date: '2026-01-01T09:00:00Z', score: 0.5 }],
});

describe('Qur\'an lessons', () => {
  it('fills a lesson up to the word budget, at least one ayah, inside the surah', () => {
    expect(lessonRange([4, 5, 6, 7], 1, 10)).toEqual({ from: 1, to: 2 });
    expect(lessonRange([40, 5], 1, 10)).toEqual({ from: 1, to: 1 });
    expect(lessonRange([4, 5, 6], 2, 100)).toEqual({ from: 2, to: 3 });
  });

  it('goes back through the surahs in Hifz and on in Nazra', () => {
    expect(nextSurah('hifz', 114)).toBe(113);
    expect(nextSurah('hifz', 1)).toBeUndefined();
    expect(nextSurah('nazra', 1)).toBe(2);
    expect(nextSurah('nazra', 114)).toBeUndefined();
  });

  it('revises the last three lessons learnt and one older, not today\'s or unpassed ones', () => {
    const now = new Date('2026-01-10T12:00:00');
    const days = ['01', '02', '03', '04', '05'].map((d) => lesson(d, `2026-01-${d}T12:00:00`));
    const r = revision([...days, lesson('today', now.toISOString()), lesson('open')], now);
    expect(r.recent.map((l) => l.id)).toEqual(['05', '04', '03']);
    expect(['01', '02']).toContain(r.older!.id);
  });

  it('counts the days in a row with practice', () => {
    const now = new Date('2026-01-10T20:00:00');
    expect(streak([lesson('a', '2026-01-08T10:00:00'), lesson('b', '2026-01-09T10:00:00')], now)).toBe(2);
    expect(streak([lesson('a', '2026-01-07T10:00:00')], now)).toBe(0);
  });

  it('does not break the streak on days off', () => {
    const now = new Date('2026-01-10T20:00:00'); // a Saturday
    const friday = new Date('2026-01-09T10:00:00').getDay();
    const lessons = [lesson('a', '2026-01-08T10:00:00'), lesson('b', '2026-01-10T10:00:00')];
    expect(streak(lessons, now)).toBe(1);
    expect(streak(lessons, now, [friday])).toBe(2);
  });

  it('asks quiz questions only from learnt ayat, in Hifz after an ayah recited to the student', () => {
    const learnt = { ...lesson('a', '2026-01-08T10:00:00'), surah: 112, from: 1, to: 4 };
    const open = { ...lesson('b'), surah: 111, from: 1, to: 5 };
    const hifz = quizQuestions([learnt, open], 'hifz', 3, 2, () => 0.3);
    expect(hifz.length).toBe(1); // 4 ayat hold one lead and two ayat, not two of them
    expect(hifz[0].surah).toBe(112);
    expect(hifz[0].from).toBe(hifz[0].lead! + 1);
    expect(hifz[0].to).toBe(hifz[0].lead! + 2);
    expect(hifz[0].to).toBeLessThanOrEqual(4);
    const nazra = quizQuestions([{ ...learnt, practice: 'nazra' }], 'nazra', 3, 2);
    expect(nazra.length).toBe(2);
    expect(quizQuestions([open], 'hifz')).toEqual([]);
  });

  it('scores a quiz by its ayat, an unanswered question as nothing', () => {
    const q = (from: number, to: number, score?: number): QuranLesson =>
      ({ ...lesson('q'), from, to, attempts: score === undefined ? [] : [{ date: '2026-01-01T00:00:00Z', score }] });
    expect(quizScore([q(1, 2, 1), q(5, 6, 0.5)])).toBe(0.75);
    expect(quizScore([q(1, 3, 1), q(5, 5)])).toBe(0.75);
  });
});
