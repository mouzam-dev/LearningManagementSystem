import { QuranLesson, lessonRange, nextSurah, revision, streak } from './lessons';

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
});
