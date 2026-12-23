"""Qaida: compare a student's try at one letter or line with the teacher's reading of it, as the iPhone app does
(ios/ReciteEngine/Likeness.swift). The teacher's readings are kept as sounds (qaida-teacher.json, made once by
make_qaida_teacher.py from the lesson recordings), so no recording is needed here."""
import json
import os

import numpy as np

from checker import hear, likelihood
from follower import brief

with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'qaida-teacher.json'), encoding='utf-8') as f:
    # lesson number -> [[start, label, page, sounds], ...] in reading order
    TEACHER = {int(k): v for k, v in json.load(f).items()}


def likeness(lp, heard, teacher, others):
    """same, close, different or nothing. lp: the try's log-probabilities; heard: its sounds, brief.

    The try has to fit the teacher, and clearly better than anything else on the page. Both limits grow with the
    number of sounds, so quiet before and after does not matter. Limits as measured for the iPhone app."""
    if not heard:
        return 'nothing'
    reading, frames, count = likelihood(lp, heard), lp.shape[0], len(teacher)

    def fit(sounds):
        return likelihood(lp, sounds) - reading if sounds and frames else -np.inf

    own = fit(teacher)
    lead = own - max((fit(o) for o in others), default=-np.inf)
    if own >= -5 * count - 2 and lead >= -3 - 0.5 * count:
        return 'same'
    if own >= min(-9 * count - 18, -0.6 * frames) and lead >= -12 - 0.8 * count:
        return 'close'
    return 'different'


def judge(lesson, start, audio):
    """How a try at the mark of `lesson` that starts at `start` seconds went; None for a mark that is not known."""
    marks = TEACHER.get(lesson, [])
    mark = next((m for m in marks if abs(m[0] - start) < 0.01), None)
    if not mark or not mark[3]:
        return None
    # The same letter can be on a page more than once; those are not other letters.
    others = [m[3] for m in marks if m[2] == mark[2] and m[1] != mark[1] and m[3]]
    heard, _, _, lp = hear(audio)
    return likeness(lp, brief(heard), mark[3], others)
