"""The recitation checker behind the site: LMS.WebAPI (ReciteController) signs people in and passes their sound on."""
import itertools
import json
import os
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from types import SimpleNamespace
from urllib.parse import parse_qsl, urlparse

import numpy as np

from checker import CORES
from follower import Follower, surah
import qaida

SURAHS = {str(n): surah(n) for n in range(1, 115)}
MAX_BYTES = 16000 * 2 * 30  # 30 s of 16 kHz, 16-bit sound in one request
# shortcut: reciters live in this process and one core keeps up with about this many; for more, add cores or
# machines (a second machine needs each reciter kept on the one they started on).
AT_ONCE = 3 * CORES

lock = threading.Lock()
reciters = {}  # user -> their recitation in progress
ids = itertools.count(1)
checking = threading.BoundedSemaphore(CORES)  # Qaida tries, each heard at once: no more at a time than cores


class Handler(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'  # keeps the connection open between the three requests a second

    def reply(self, status, body):
        data = json.dumps(body, ensure_ascii=False).encode()
        self.send_response(status)
        self.send_header('Content-Type', 'application/json; charset=utf-8')
        self.send_header('Content-Length', str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        pass  # three requests a second would bury real errors

    def do_GET(self):
        url = urlparse(self.path)
        number = dict(parse_qsl(url.query)).get('surah')
        if url.path == '/health':
            self.reply(200, {'status': 'ok'})
        elif url.path == '/ayat' and number in SURAHS:
            self.reply(200, SURAHS[number])
        else:
            self.reply(404, {'message': 'Not found'})

    def do_POST(self):
        url = urlparse(self.path)
        asked = dict(parse_qsl(url.query))
        size = self.headers.get('Content-Length', '')
        if not size.isdigit() or int(size) > MAX_BYTES:
            self.close_connection = True  # the sound was not read
            return self.reply(413, {'message': 'Too much sound at once.'})
        body = self.rfile.read(int(size))  # kept in memory only, never saved
        user = asked.get('user')
        if user and url.path == '/start' and asked.get('surah') in SURAHS:
            ayat = SURAHS[asked['surah']]
            if asked.get('word') in map(str, range(sum(map(len, ayat)))):
                return self.reply(*start(user, ayat, int(asked['word']), asked.get('strict') == '1'))
        if user and url.path == '/qaida' and len(body) % 2 == 0 and asked.get('lesson', '').isdigit():
            return self.reply(*check_qaida(int(asked['lesson']), asked.get('start', ''), body))
        if user and url.path == '/feed' and len(body) % 2 == 0:
            return self.reply(*feed(user, asked.get('id'), np.frombuffer(body, '<i2').astype(np.float32) / 32768))
        self.reply(404, {'message': 'Not found'})


def start(user, ayat, word, strict=False):
    now = time.monotonic()
    with lock:
        for other in [u for u, r in reciters.items() if now - r.heard > 15]:
            del reciters[other]
        if user not in reciters and len(reciters) >= AT_ONCE:
            return 503, {'message': 'Many people are reciting right now. Please try again in a minute.'}
        r = reciters[user] = SimpleNamespace(id=next(ids), follower=Follower(ayat, word, strict), heard=now, lock=threading.Lock())
    return 200, {'id': r.id}


def check_qaida(lesson, start, body):
    try:
        start = float(start)
    except ValueError:
        return 404, {'message': 'Not found'}
    if not checking.acquire(timeout=10):
        return 503, {'message': 'Many people are reciting right now. Please try again in a minute.'}
    try:
        likeness = qaida.judge(lesson, start, np.frombuffer(body, '<i2').astype(np.float32) / 32768)
    finally:
        checking.release()
    return (200, {'likeness': likeness}) if likeness else (404, {'message': 'This part of the Qaida is not checked.'})


def feed(user, number, sound):
    with lock:
        r = reciters.get(user)
    if not r or str(r.id) != number:
        return 409, {'message': 'The recitation was interrupted. Please start again.'}
    with r.lock:
        r.heard = time.monotonic()
        answer = r.follower.feed(sound)
    if answer['state'] != 'listening':
        with lock:
            if reciters.get(user) is r:
                del reciters[user]
    return 200, answer


if __name__ == '__main__':
    host, port = os.environ.get('HOST', '127.0.0.1'), int(os.environ.get('PORT', 8095))
    print(f'Recitation checker on {host}:{port}', flush=True)
    ThreadingHTTPServer((host, port), Handler).serve_forever()
