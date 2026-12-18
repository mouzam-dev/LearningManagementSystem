import { tajweedWords } from './tajweed';

describe('tajweedWords', () => {
  it('splits an ayah into coloured words, keeping a rule that runs across a space', () => {
    const words = tajweedWords(
      'هُ<tajweed class=idgham_wo_ghunnah>دًى ل</tajweed>ِّلْمُتَّق<tajweed class=madda_permissible>ِي</tajweed>نَ <span class=end>٢</span>',
    );
    expect(words.length).toBe(2);
    expect(words[0]).toEqual([{ text: 'هُ', rule: '' }, { text: 'دًى', rule: 'idgham_wo_ghunnah' }]);
    expect(words[1][0]).toEqual({ text: 'ل', rule: 'idgham_wo_ghunnah' });
    expect(words[1].map((p) => p.text).join('')).toBe('لِّلْمُتَّقِينَ');
  });

  it('drops standalone marks such as the hizb sign', () => {
    expect(tajweedWords('۞ إِنَّ ٱللَّهَ').length).toBe(2);
  });
});
