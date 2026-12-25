"""Finds when a reciter says each word, for reciters that Quran.com has no word times for (Resources/reciter-times).

  python3 ios/tools/reciter_times.py WORK [SURAH...]     on a Mac with Xcode, ffmpeg and curl; about 2.3 GB is downloaded

The recordings and the time of every ayah come from MP3Quran.net. The app's own recitation model says how much each 20 ms
sounds like each sound; reciter-times/main.swift then fits the ayah's known sounds to that, and lets the reciter go back to
say a phrase again. Against the quran-align data (Alafasy, Husary, Minshawi, Rifai) half the words are within 80 ms; almost
all that differ by over 300 ms are sounds that belong to two words. What is made has the form of Quran.com's answer.
"""
import glob, json, os, subprocess, sys
from concurrent.futures import ThreadPoolExecutor

RECITERS = {901: (109, 'muhammad-ayyub/r1'), 902: (74, 'ali-hudhaifi/r1')}  # our number: MP3Quran.net's number and folder
MODEL = 'https://audio.mujassir.com/speech-models/recite/model-v1.bin'
IOS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RESOURCES = f'{IOS}/Daura/Resources'
# Words that Quran.com counts as one with the next; both apps expect that (QuranText.kt, wordAt).
JOINED = {(2, 181): 3, (8, 6): 4, (13, 37): 8}
# MP3Quran.net's ayah times are wrong here (and it leaves out 9:129): they are found from the words instead.
WRONG = {(74, 9)}
EARLY = 60  # ms: the model names a sound a little after it begins


def prepare(work):
    for name in ('in', 'out', 'pcm'): os.makedirs(f'{work}/{name}', exist_ok=True)
    engine = [f'{IOS}/ReciteEngine/{name}.swift' for name in ('Ear', 'SurahSounds', 'Sounds')]
    subprocess.run(['swiftc', '-O', '-o', f'{work}/align', f'{IOS}/tools/reciter-times/main.swift', *engine], check=True)
    if not os.path.exists(f'{work}/recite.mlmodelc/weights/weight.bin'):
        subprocess.run(['cp', '-R', f'{RESOURCES}/recite-model', f'{work}/recite.mlmodelc'], check=True)
        os.makedirs(f'{work}/recite.mlmodelc/weights', exist_ok=True)
        subprocess.run(['curl', '-sfL', MODEL, '-o', f'{work}/recite.mlmodelc/weights/weight.bin'], check=True)


def listen(work, read, folder, surah):
    """MP3Quran.net's time of each ayah, and when its words are said."""
    name = f'{read}-{surah}'
    if os.path.exists(f'{work}/out/{name}.json') and os.path.exists(f'{work}/in/{name}.len'): return
    mp3, pcm = f'{work}/in/{name}.mp3', f'{work}/pcm/{name}.pcm'
    subprocess.run(['curl', '-sfL', '--retry', '3', f'https://cdn.mp3quran.net/audio/{folder}/{surah:03d}.mp3', '-o', mp3], check=True)
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', mp3, '-ac', '1', '-ar', '16000', '-f', 's16le', pcm], check=True, stdin=subprocess.DEVNULL)
    answer = subprocess.run(['curl', '-sfL', f'https://www.mp3quran.net/api/v3/ayat_timing?surah={surah}&read={read}'], check=True, capture_output=True).stdout
    ayat = [[x['ayah'], x['start_time'], x['end_time']] for x in json.loads(answer) if x['ayah'] > 0]
    end = os.path.getsize(pcm) / 32
    follow = ['follow'] if (read, surah) in WRONG else []
    json.dump(ayat, open(f'{work}/in/{name}.t', 'w'))
    json.dump({'end': end, 'bytes': os.path.getsize(mp3)}, open(f'{work}/in/{name}.len', 'w'))
    subprocess.run([f'{work}/align', f'{work}/recite.mlmodelc', f'{RESOURCES}/recite-sounds', pcm, f'{work}/in/{name}.t', str(surah), f'{work}/out/{name}.json', *follow], check=True)
    os.remove(pcm); os.remove(mp3)


def words(surah, ayah, said, end):
    """[word, from, to] as Quran.com has them: each word lasts until the next, or a little over its last sound."""
    split = JOINED.get((surah, ayah))
    rows = []
    for word, start, stop in said:
        word = int(word)
        if split and word > split: word -= 1
        start = max(0, round(start) - EARLY)
        if rows and split == word and rows[-1][0] == word: rows[-1][2] = round(stop); continue
        rows.append([word, start, round(stop)])
    for row, after in zip(rows, rows[1:] + [None]):
        row[2] = min(row[2] + 700, after[1] if after else max(round(end), row[2]))
    return rows


def write(work, id, read, folder):
    target = f'{RESOURCES}/reciter-times/{id}'
    os.makedirs(target, exist_ok=True)
    sizes = []
    for surah in range(1, 115):
        times, heard = json.load(open(f'{work}/in/{read}-{surah}.t')), json.load(open(f'{work}/out/{read}-{surah}.json'))
        length = json.load(open(f'{work}/in/{read}-{surah}.len')); sizes.append(length['bytes'])
        if (read, surah) in WRONG:
            begins = [found['said'][0][1] - EARLY for found in heard]
            times = [[found['ayah'], begin, after] for found, begin, after in zip(heard, begins, begins[1:] + [length['end']])]
        verses = []
        for (ayah, start, end), found in zip(times, heard):
            end = min(end, length['end'])
            if (surah, ayah) == (1, 1): start = found['said'][0][1] - EARLY  # after the isti'adha
            segments = words(surah, ayah, found['said'], end)
            verses.append({'verse_key': f'{surah}:{ayah}', 'timestamp_from': round(start), 'timestamp_to': round(end), 'segments': segments})
        file = {'audio_url': f'https://cdn.mp3quran.net/audio/{folder}/{surah:03d}.mp3', 'verse_timings': verses}
        with open(f'{target}/{surah}.json', 'w') as out: json.dump({'audio_files': [file]}, out, separators=(',', ':'))
    with open(f'{target}/sizes.json', 'w') as out: json.dump(sizes, out, separators=(',', ':'))


if __name__ == '__main__':
    work, only = os.path.abspath(sys.argv[1]), [int(x) for x in sys.argv[2:]] or range(114, 0, -1)
    prepare(work)
    with ThreadPoolExecutor(4) as pool:
        for job in [pool.submit(listen, work, read, folder, surah) for surah in only for read, folder in RECITERS.values()]: job.result()
    for id, (read, folder) in RECITERS.items(): write(work, id, read, folder)
