/** A piece of a word and its tajweed rule (quran.com's class name, e.g. "ghunnah"), or '' for plain text. */
export interface TajweedPart { text: string; rule: string }

const LETTER = /[ء-يٱ]/;

/**
 * Splits one ayah of quran.com's tajweed text ("ذ<tajweed class=madda_normal>َٲ</tajweed>لِكَ ...") into words,
 * each a list of coloured parts. A rule can run across a space (idgham joins two words), so the text is
 * walked letter by letter. The ayah number and standalone marks like ۞ are dropped.
 */
export function tajweedWords(html: string): TajweedPart[][] {
  const text = html.replace(/<span class=end>.*?<\/span>/g, '');
  const words: TajweedPart[][] = [];
  let word: TajweedPart[] = [];
  let rule = '';
  const add = (ch: string) => {
    const last = word[word.length - 1];
    if (last && last.rule === rule) last.text += ch;
    else word.push({ text: ch, rule });
  };
  const end = () => {
    if (word.some((p) => LETTER.test(p.text))) words.push(word);
    word = [];
  };
  for (const piece of text.split(/(<[^>]+>)/)) {
    if (piece.startsWith('<')) {
      rule = piece.startsWith('</') ? '' : (/class=["']?([\w-]+)/.exec(piece)?.[1] ?? '');
      continue;
    }
    for (const ch of piece) {
      if (ch === ' ') end();
      else add(ch);
    }
  }
  end();
  return words;
}
