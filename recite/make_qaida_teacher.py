"""Makes qaida-teacher.json: the sounds of the teacher's reading of every mark in the Qaida, heard by the model.
Run once after the marks or the model change: python make_qaida_teacher.py (needs PyAV: pip install av).
Reads ../ios/QaidaAudio/*.m4a and ../ios/Daura/Resources/qaida-marks.json."""
import json
import os

import av
import numpy as np

from checker import RATE, hear
from follower import brief

HERE = os.path.dirname(os.path.abspath(__file__))
IOS = os.path.join(HERE, '..', 'ios')


def sound(path):
    """The whole recording as 16 kHz mono, -1..1."""
    with av.open(path) as file:
        resampler = av.AudioResampler(format='flt', layout='mono', rate=RATE)
        parts = [f.to_ndarray().reshape(-1) for frame in file.decode(audio=0) for f in resampler.resample(frame)]
        parts += [f.to_ndarray().reshape(-1) for f in resampler.resample(None)]
    return np.concatenate(parts).astype(np.float32)


def main():
    with open(os.path.join(IOS, 'Daura', 'Resources', 'qaida-marks.json'), encoding='utf-8') as f:
        marks = json.load(f)
    out, recordings = {}, {}
    for m in marks:
        lesson = int(m['video'].split('-')[1])
        if m['video'] not in recordings:
            recordings[m['video']] = sound(os.path.join(IOS, 'QaidaAudio', m['video'] + '.m4a'))
            print(m['video'], flush=True)
        audio = recordings[m['video']][int(m['start'] * RATE):int(m['end'] * RATE)]
        # Over 30 s is beyond the model, as on the iPhone: such a mark is not checked.
        heard = brief(hear(audio)[0]) if 0 < m['end'] - m['start'] < 30 and len(audio) else ''
        out.setdefault(lesson, []).append([m['start'], m['label'], m['page'], heard])
    with open(os.path.join(HERE, 'qaida-teacher.json'), 'w', encoding='utf-8') as f:
        json.dump(out, f, ensure_ascii=False, separators=(',', ':'))
    print(sum(map(len, out.values())), 'marks', flush=True)


if __name__ == '__main__':
    main()
