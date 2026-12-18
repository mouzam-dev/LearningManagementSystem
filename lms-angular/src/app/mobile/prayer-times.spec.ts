import { hijriDate, timesFor } from './prayer-times';

describe('timesFor (Umm al-Qura)', () => {
  it('gives Makkah times in the right order with Isha 90 minutes after Maghrib', () => {
    const t = timesFor(21.4225, 39.8262, new Date(2026, 0, 15));
    const order = [t.fajr, t.sunrise, t.dhuhr, t.asr, t.maghrib, t.isha].map((d) => d.getTime());
    expect([...order].sort((a, b) => a - b)).toEqual(order);
    expect((t.isha.getTime() - t.maghrib.getTime()) / 60000).toBe(90);
    // Makkah, mid-January: Dhuhr about 12:30 local (UTC+3), i.e. about 09:30 UTC.
    expect(Math.abs(t.dhuhr.getUTCHours() * 60 + t.dhuhr.getUTCMinutes() - (9 * 60 + 30))).toBeLessThan(15);
  });

  it('puts Hanafi Asr later than the standard Asr', () => {
    const day = new Date(2026, 5, 1);
    expect(timesFor(24.71, 46.68, day, true).asr.getTime()).toBeGreaterThan(timesFor(24.71, 46.68, day).asr.getTime());
  });
});

describe('hijriDate', () => {
  it('names the Umm al-Qura month itself', () => {
    expect(hijriDate(new Date(2026, 11, 18, 12))).toBe('9 Rajab 1448 AH');
  });
});
