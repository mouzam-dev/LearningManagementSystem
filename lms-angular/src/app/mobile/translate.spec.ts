import { fixTerms } from './translate';

describe('fixTerms', () => {
  const salla = 'قال رسول الله صلى الله عليه وسلم';

  it('writes Allah and ﷺ in English as the on-device translator words them', () => {
    expect(fixTerms('The Messenger of Allaah (peace and blessings of Allaah be upon him) said:', salla, 'en'))
      .toBe('The Messenger of Allah ﷺ said:');
    expect(fixTerms('fear God in Ramadan', 'اتقوا الله', 'en')).toBe('fear Allah in Ramadan');
  });

  it('leaves ﷺ wording alone when the speaker did not say it', () => {
    expect(fixTerms('peace be upon him', 'السلام عليكم', 'en')).toBe('peace be upon him');
  });

  it('writes اللہ for خدا in Urdu', () => {
    expect(fixTerms('خدا کی بات', 'كتاب الله', 'ur')).toBe('اللہ کی بات');
  });
});
