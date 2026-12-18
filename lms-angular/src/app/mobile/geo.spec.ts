import { distanceKm, KAABA, qiblaBearing, turnTo } from './geo';

describe('Qibla maths', () => {
  it('gives the published Qibla directions', () => {
    expect(qiblaBearing(51.5074, -0.1278)).toBeCloseTo(118.99, 1); // London
    expect(qiblaBearing(40.7128, -74.006)).toBeCloseTo(58.48, 1); // New York
    expect(qiblaBearing(-6.2088, 106.8456)).toBeCloseTo(295.15, 1); // Jakarta
    expect(qiblaBearing(24.8607, 67.0011)).toBeCloseTo(267.74, 1); // Karachi
  });

  it('measures distance to Makkah', () => {
    expect(distanceKm(51.5074, -0.1278, KAABA.lat, KAABA.lng)).toBeCloseTo(4794, -1);
    expect(distanceKm(KAABA.lat, KAABA.lng, KAABA.lat, KAABA.lng)).toBe(0);
  });

  it('turns the short way round', () => {
    expect(turnTo(350, 10)).toBe(20);
    expect(turnTo(10, 350)).toBe(-20);
    expect(turnTo(90, 90)).toBe(0);
  });
});
