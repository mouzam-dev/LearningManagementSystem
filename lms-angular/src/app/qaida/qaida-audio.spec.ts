import { LESSON_AUDIO, markAt } from './qaida-audio';

describe('Qaida audio', () => {
  for (const [lesson, { marks }] of Object.entries(LESSON_AUDIO)) {
    it(`lesson ${lesson}: boxes are on the page and never overlap in time`, () => {
      marks.forEach((m, i) => {
        const [l, t, r, b] = m.box;
        expect(l >= 0 && l < r && r <= 1200 && t >= 0 && t < b && b <= 1738).withContext(m.label).toBeTrue();
        expect(m.start < m.end && m.end <= (marks[i + 1]?.start ?? Infinity)).withContext(m.label).toBeTrue();
      });
    });
  }

  it('finds the box being read, also in the gap after it', () => {
    const marks = LESSON_AUDIO[1].marks;
    expect(markAt(marks, 0).label).toBe(marks[0].label);
    expect(markAt(marks, 31.8).label).toBe('ب');
    expect(markAt(marks, marks[4].end + 0.01).label).toBe('ب');
  });
});
