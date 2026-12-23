import { MarkResult, practiceMarks, score, stars } from './practice-store';

const result = (verdict: MarkResult['verdict']): MarkResult => ({ start: 0, label: 'ب', verdict, tries: 1 });

describe('Qaida practice', () => {
  it('goes through the letters of a lesson, not its heading or the long dua', () => {
    const marks = practiceMarks(1);
    expect(marks[0].label).toBe('Bismillah');
    expect(marks.some((m) => /^lesson /i.test(m.label) || m.label === 'Opening dua')).toBeFalse();
    expect(marks.map((m) => m.label)).toContain('ب');
    expect(marks.every((m) => m.lesson === 1 && m.end - m.start <= 10)).toBeTrue();
  });

  it('practises only the missed ones when asked', () => {
    const [, second, third] = practiceMarks(1);
    expect(practiceMarks(1, [third.start, second.start])).toEqual([second, third]);
  });

  it('reads a passage that runs on to the next page once', () => {
    for (let lesson = 1; lesson <= 27; lesson++) {
      const starts = practiceMarks(lesson).map((m) => m.start);
      expect(new Set(starts).size).withContext(`lesson ${lesson}`).toBe(starts.length);
    }
  });

  it('counts correct whole and nearly half, with stars', () => {
    expect(score([result('same'), result('close'), result('different'), result('nothing')])).toBe(0.375);
    expect(score([])).toBe(0);
    expect([stars(0.95), stars(0.8), stars(0.6), stars(0.3)]).toEqual([3, 2, 1, 0]);
  });
});
