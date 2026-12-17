import { LESSON_AUDIO, MARKS, markAt } from './qaida-audio';

describe('Qaida audio', () => {
  for (const { video } of Object.values(LESSON_AUDIO)) {
    const ofLesson = MARKS.filter((m) => m.video === video);
    it(`${video}: boxes are on the page and never overlap in time`, () => {
      ofLesson.forEach((m, i) => {
        expect(m.boxes.length).withContext(m.label).toBeGreaterThan(0);
        for (const [l, t, r, b] of m.boxes) expect(l >= 0 && l < r && r <= 1200 && t >= 0 && t < b && b <= 1738).withContext(m.label).toBeTrue();
        const next = ofLesson[i + 1];
        // A passage that runs on to the next page has the same times on both.
        const sameRead = next?.page === m.page + 1 && next.start === m.start;
        expect(m.start < m.end && (sameRead || m.end <= (next?.start ?? Infinity))).withContext(m.label).toBeTrue();
      });
    });
  }

  it('every page after the cover can be played', () => {
    for (let page = 1; page <= 39; page++) expect(MARKS.some((m) => m.page === page)).withContext(`page ${page}`).toBeTrue();
  });

  it('finds the box being read, also in the gap after it', () => {
    const marks = MARKS.filter((m) => m.video === LESSON_AUDIO[1].video);
    expect(markAt(marks, 0).label).toBe(marks[0].label);
    expect(markAt(marks, 31.8).label).toBe('ب');
    expect(markAt(marks, marks[4].end + 0.01).label).toBe('ب');
  });
});
