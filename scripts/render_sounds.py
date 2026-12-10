"""Renders the eight alarm sounds to loopable 16-bit mono WAV files (res/raw/snd_<id>.wav),
mirroring the patterns that the web version synthesizes with WebAudio."""
import numpy as np, wave, os, sys
SR = 22050
OUT = sys.argv[1]

def osc(kind, f, n, to=None):
    t = np.arange(n) / SR
    if to:  # exponential glide
        fr = f * (to / f) ** (t / (n / SR))
        ph = 2 * np.pi * np.cumsum(fr) / SR
    else:
        ph = 2 * np.pi * f * t
    if kind == 'square': return np.sign(np.sin(ph))
    if kind == 'sawtooth': return 2 * ((ph / (2 * np.pi)) % 1) - 1
    if kind == 'triangle': return 2 * np.abs(2 * ((ph / (2 * np.pi)) % 1) - 1) - 1
    return np.sin(ph)

def lowpass(x, fc):
    a = np.exp(-2 * np.pi * fc / SR); y = np.zeros_like(x); s = 0.0
    for i, v in enumerate(x):
        s = (1 - a) * v + a * s; y[i] = s
    return y

def tone(buf, f, t0, d, kind='sine', v=.3, a=.01, decay=False, to=None, lp=None):
    n = int(d * SR); i0 = int(t0 * SR)
    x = osc(kind, f, n, to)
    if lp: x = lowpass(x, lp)
    t = np.arange(n) / SR
    env = np.minimum(1, t / max(a, 1e-3))
    env = env * (np.exp(-6.0 * t / d) if decay else np.minimum(1, (d - t) / .05))
    x = x * env * v
    for k in range(n):  # wrap the tail so the loop is seamless
        buf[(i0 + k) % len(buf)] += x[k]

def bell(buf, f, t0, d, v):
    tone(buf, f, t0, d, v=v, decay=True, a=.005)
    tone(buf, f * 2.76, t0, d * .6, v=v * .35, decay=True, a=.005)
    tone(buf, f * 5.4, t0, d * .3, v=v * .15, decay=True, a=.005)

def make(length, fn):
    buf = np.zeros(int(length * SR)); fn(buf); 
    peak = np.max(np.abs(buf)) or 1
    return buf / peak * .92

def classic(b):
    for i in range(4): tone(b, 1000, i * .22, .11, 'square', .3)
    for i in range(4): tone(b, 1000, .9 + i * .22, .11, 'square', .3)
def digital(b):
    for i in range(8): tone(b, 1175 if i % 2 else 1568, i * .11, .09, 'square', .26, lp=5000)
def chimes(b):
    for i, f in enumerate([1046, 1318, 1568, 2093, 1568, 1318]): bell(b, f, i * .34, 1.6, .32)
def sonar(b):
    for i, d in enumerate([0, .4, .8]): tone(b, 1400, d, 1.1, v=.42 / (i + 1), decay=True, a=.004)
    tone(b, 700, 1.4, .8, v=.2, decay=True)
def siren(b):
    for i in range(2):
        tone(b, 600, i * 1.8, .9, 'sawtooth', .26, to=1300, lp=2600, a=.05)
        tone(b, 1300, i * 1.8 + .9, .9, 'sawtooth', .26, to=600, lp=2600, a=.02)
def melody(b):
    for i, f in enumerate([523, 659, 784, 1046, 784, 659, 784, 1046]): tone(b, f, i * .28, .5, 'triangle', .34, decay=True)
def horn(b):
    for d in (0, 1.5):
        for f in (233, 294, 349): tone(b, f, d, 1.15, 'sawtooth', .2, lp=900, a=.06)
def gentle(b):
    for i, f in enumerate([262, 330, 392, 523]): tone(b, f, i * .25, 3.4, 'sine', .2, a=.9, decay=True)

SOUNDS = {'classic': (1.6, classic), 'digital': (1.4, digital), 'chimes': (3, chimes), 'sonar': (2.2, sonar),
          'siren': (3.6, siren), 'melody': (3.2, melody), 'horn': (3.2, horn), 'gentle': (4.2, gentle)}
os.makedirs(OUT, exist_ok=True)
for name, (ln, fn) in SOUNDS.items():
    pcm = (make(ln, fn) * 32767).astype('<i2')
    with wave.open(os.path.join(OUT, f'snd_{name}.wav'), 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(pcm.tobytes())
    print(name, len(pcm) / SR, 's')
