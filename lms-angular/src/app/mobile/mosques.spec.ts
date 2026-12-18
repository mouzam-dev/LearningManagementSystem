import { MOSQUE_NAME, toMosques } from './mosques';

describe('toMosques', () => {
  it('names, places and sorts mosques nearest first', () => {
    const list = toMosques([
      { type: 'way', id: 2, center: { lat: 21.5, lon: 39.2 }, tags: { name: 'مسجد النور', 'name:en': 'Al-Noor Mosque', 'name:ar': 'مسجد النور' } },
      { type: 'node', id: 1, lat: 21.401, lon: 39.201, tags: { 'addr:street': 'King Road' } },
      { type: 'node', id: 3 },
    ], 21.4, 39.2);
    expect(list.map((m) => m.id)).toEqual(['node/1', 'way/2']);
    expect(list[0].name).toBe('Mosque');
    expect(list[0].address).toBe('King Road');
    expect(list[1].name).toBe('Al-Noor Mosque');
    expect(list[1].arabic).toBe('مسجد النور');
    expect(list[0].km).toBeLessThan(0.2);
  });

  it('tells mosque names from other places of worship', () => {
    for (const n of ['East London Mosque', 'Masjid Al-Noor', 'جامع الهنتاتي', 'مسجد النور', 'Süleymaniye Camii', 'Islamic Centre'])
      expect(MOSQUE_NAME.test(n)).withContext(n).toBeTrue();
    for (const n of ["St. George's German Lutheran Church", 'The Good Shepherd Mission', "St Botolph's Aldgate"])
      expect(MOSQUE_NAME.test(n)).withContext(n).toBeFalse();
  });
});
