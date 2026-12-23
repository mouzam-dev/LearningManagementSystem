"""Self-check: python test_qaida.py (needs PyAV and ../ios/QaidaAudio). The teacher's own reading of a letter must be
taken as that letter, and never as another letter on the same page."""
import json
import os
from collections import Counter

from checker import RATE
from make_qaida_teacher import IOS, sound
from qaida import judge

with open(os.path.join(IOS, 'Daura', 'Resources', 'qaida-marks.json'), encoding='utf-8') as f:
    MARKS = json.load(f)

own, other = Counter(), Counter()
for name in ['lesson-01-single-letters', 'lesson-03-harakat', 'lesson-13-tashdeed']:
    lesson, recording = int(name.split('-')[1]), sound(os.path.join(IOS, 'QaidaAudio', name + '.m4a'))
    marks = [m for m in MARKS if m['video'] == name][3:23]  # the letters after the heading, bismillah and dua
    for i, m in enumerate(marks):
        clip = recording[int(m['start'] * RATE):int(m['end'] * RATE)]
        own[judge(lesson, m['start'], clip)] += 1
        o = marks[(i + 5) % len(marks)]
        if o['label'] != m['label'] and o['page'] == m['page']:
            other[judge(lesson, o['start'], clip)] += 1
print('own letter:', dict(own), ' another letter:', dict(other))
assert own['same'] >= 0.9 * sum(own.values()), own
assert other['same'] == 0, other
print('ok')
