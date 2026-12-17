"""Turn recited audio into phonetic script and score it. Model: HisnLabs Tajweed v2 (see README)."""
import ctypes
import json
import os
import sys

# Before numpy loads: its own threads fight over a small server's one core (measured: 4 ms a step becomes 2 s).
os.environ.setdefault('OPENBLAS_NUM_THREADS', '1')
import numpy as np  # noqa: E402
import onnxruntime as ort  # noqa: E402

MODEL = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'model')
sys.path.insert(0, MODEL)
import imam  # noqa: E402

# imam._run reads past the end when the sound heard last is where a nasal is expected, usual in live audio.
_run = imam._run
imam._run = lambda heard, a, b, c: _run(heard, a, min(b, len(heard)), c)

RATE, LEAD = 16000, 6400

if sys.platform == 'win32':
    # Windows slows background programs after a few seconds (measured: 55 ms a step becomes 570 ms); ask it not to.
    ctypes.windll.kernel32.SetProcessInformation(
        ctypes.c_void_p(-1), 4, ctypes.byref((ctypes.c_ulong * 3)(1, 1, 0)), 12)  # this process, ProcessPowerThrottling

# How much better (log-likelihood) the audio must fit the mistake than the correct word.
# Measured on labelled learner recordings, see README.
LIKELY, MAYBE = 30, 12

with open(os.path.join(MODEL, 'config.json'), encoding='utf-8') as f:
    PHONEMES = json.load(f)['phonemes']
ID = {c: i + 1 for i, c in enumerate(PHONEMES)}  # 0 = CTC blank
ort.disable_telemetry_events()  # nothing about a recitation leaves this server
CORES = len(os.sched_getaffinity(0)) if hasattr(os, 'sched_getaffinity') else os.cpu_count()  # those we may use
OPTIONS = ort.SessionOptions()
if CORES < os.cpu_count() or CORES == 1:
    OPTIONS.intra_op_num_threads = CORES  # more threads than cores fight over them
SESSION = ort.InferenceSession(os.path.join(MODEL, 'onnx', 'model-fp32.onnx'), OPTIONS, providers=['CPUExecutionProvider'])


def mel_filters(bands=80, size=400):
    """Whisper's mel scale: even steps up to 1 kHz, logarithmic above it."""
    mels = np.linspace(0, 45.245640471924965, bands + 2)
    hz = np.where(mels < 15, mels * 200 / 3, 1000 * np.exp(np.log(6.4) / 27 * (mels - 15)))
    ramps = hz[:, None] - np.fft.rfftfreq(size, 1 / RATE)
    up, down = -ramps[:-2] / np.diff(hz)[:-1, None], ramps[2:] / np.diff(hz)[1:, None]
    return (np.maximum(0, np.minimum(up, down)) * (2 / (hz[2:] - hz[:-2]))[:, None]).astype(np.float32)


FILTERS = mel_filters()
HANN = np.hanning(401)[:-1].astype(np.float32)


def mel(audio):
    """The sound picture Whisper models take in: 80 bands, 100 frames a second."""
    frames = np.lib.stride_tricks.sliding_window_view(np.pad(audio, 200, mode='reflect'), 400)[::160][:-1]
    power = np.abs(np.fft.rfft(frames * HANN)).astype(np.float32) ** 2
    log = np.log10(np.maximum(FILTERS @ power.T, 1e-10))
    return (np.maximum(log, log.max() - 8) + 4) / 4


def hear(audio):
    """hear() from the model's inference.py, also returning the raw log-probabilities."""
    silence = np.zeros(LEAD, np.float32)
    audio = np.concatenate([silence, audio.astype(np.float32), silence])
    picture = mel(audio)
    picture = picture[:, :min(3000, picture.shape[1] // 2 * 2)]
    lp = SESSION.run(None, {'mel': picture[None].astype(np.float32), 'riwaya': np.zeros(1, np.int64)})[0][0]
    ids, step = lp.argmax(-1), len(audio) / RATE / lp.shape[0]
    out, probs, times, prev, end = [], [], [], 0, 0.0
    for t, i in enumerate(ids):
        if i:
            end = (t + 1) * step - LEAD / RATE
            if i != prev:
                out.append(PHONEMES[i - 1])
                probs.append(float(np.exp(lp[t, i])))
                times.append((t + 0.5) * step - LEAD / RATE)
        prev = i
    return ''.join(out), probs, times + [end], lp


def likelihood(lp, script):
    """CTC forward score: how well the audio fits this phonetic script."""
    labels = np.zeros(2 * len(script) + 1, int)
    labels[1::2] = [ID[c] for c in script]
    skip = np.zeros(len(labels), bool)  # a blank may be skipped between two different sounds
    skip[3::2] = labels[3::2] != labels[1:-2:2]
    a = np.full(len(labels), -np.inf)
    a[:2] = lp[0, labels[:2]]
    for frame in lp[1:]:
        b = a.copy()
        b[1:] = np.logaddexp(b[1:], a[:-1])
        b[2:] = np.where(skip[2:], np.logaddexp(b[2:], a[:-2]), b[2:])
        a = b + frame[labels]
    return float(np.logaddexp(a[-1], a[-2]))
