#!/usr/bin/env python3
"""ROT-2b giant rotary cannon sounds, synthesised here (original, CC0; nothing sampled).

  spin  2.0 s seamless loop: low machine hum, gear whine, 8 bolt clacks per loop (= 4/s at 30 rpm, pitch 1.0; the
        game plays it at pitch 0.5 + 0.5 * rpm / 30 and volume rpm / 30, so spin-up / run-down follow the rotor)
  feed  0.35 s: a shell dropping into the column (thud + short metal ring + the tray latch)
  dry   0.20 s: the firing pin falling on an empty column (only once the magazine is empty)
The firing report itself stays CBC's big-cannon sound. Mono (positional). Needs numpy and ffmpeg with libvorbis.
Run: python3 -I tools/ai/rotary/gen_giant_sounds.py  -> src/main/resources/assets/radaraddon/sounds/rotary_giant/*.ogg
"""
import shutil
import subprocess
import sys
import tempfile
import wave
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[3]
OUT = ROOT / 'src/main/resources/assets/radaraddon/sounds/rotary_giant'
SR = 44100


def ring(n, freqs, decays, amps, t0=0.0):
    t = np.arange(n) / SR - t0
    s = np.zeros(n)
    on = t >= 0
    for f, d, a in zip(freqs, decays, amps):
        s[on] += a * np.sin(2 * np.pi * f * t[on]) * np.exp(-t[on] / d)
    return s


def burst(n, rng, length, t0=0.0, hp=True):
    s = np.zeros(n)
    i0, k = int(t0 * SR), int(length * SR)
    nb = rng.standard_normal(k) * np.exp(-np.arange(k) / (k / 4))
    if hp:
        nb = np.diff(np.concatenate([[0], nb]))           # crude high-pass: a click, not a hiss
    s[i0:i0 + k] += nb[:max(0, min(k, n - i0))]
    return s


def periodic_noise(n, lo, hi, rng, tilt=1.0):
    """Band-limited noise built in the FFT on whole bins, so it loops without a seam."""
    spec = np.zeros(n // 2 + 1, complex)
    f = np.fft.rfftfreq(n, 1 / SR)
    band = (f >= lo) & (f <= hi)
    spec[band] = (f[band] / lo) ** (-tilt / 2) * np.exp(2j * np.pi * rng.random(band.sum()))
    s = np.fft.irfft(spec, n)
    return s / np.abs(s).max()


def spin():
    n = int(2.0 * SR)                                       # every component repeats within 2.0 s
    t = np.arange(n) / SR
    rng = np.random.default_rng(1117)
    hum = (0.55 * np.sin(2 * np.pi * 55 * t) + 0.3 * np.sin(2 * np.pi * 110 * t) + 0.12 * np.sin(2 * np.pi * 165 * t))
    hum *= 0.8 + 0.2 * np.sin(2 * np.pi * 4 * t) ** 2         # throbs with the bolts
    whine = (0.16 * np.sin(2 * np.pi * 384 * t) + 0.06 * np.sin(2 * np.pi * 768 * t)) * (0.6 + 0.4 * np.sin(2 * np.pi * 16 * t) ** 2)
    rumble = 0.22 * periodic_noise(n, 40, 600, rng, 1.5)
    clacks = np.zeros(n)
    for i in range(8):                                      # 8 bolts per turn, 4 per second at the 30 rpm reference
        c0 = i / 4.0 + rng.uniform(-.004, .004)
        k = np.arange(int(.08 * SR))
        hit = (0.5 * np.sin(2 * np.pi * 1350 * k / SR) + 0.3 * np.sin(2 * np.pi * 2210 * k / SR)) * np.exp(-k / (0.012 * SR))
        hit += 0.25 * rng.standard_normal(len(k)) * np.exp(-k / (0.003 * SR))
        idx = (int(c0 * SR) + k) % n                        # wraps round the loop: no seam
        clacks[idx] += hit * rng.uniform(.75, 1.0)
    s = hum + whine + rumble + 0.45 * clacks
    return 0.7 * s / np.abs(s).max()


def feed():
    n = int(0.35 * SR)
    t = np.arange(n) / SR
    rng = np.random.default_rng(7)
    f = 70 + 80 * np.exp(-t / 0.02)                          # heavy shell landing in the tray
    thud = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / 0.06)
    metal = ring(n, [740, 1180, 1930, 2610], [.09, .07, .05, .035], [.25, .2, .12, .08])
    latch = ring(n, [2400, 3600], [.015, .01], [.35, .2], t0=.085) + 0.3 * burst(n, rng, .004, .085)
    s = thud + metal + latch + 0.5 * burst(n, rng, .006, 0.0, hp=False) * 0.4
    s *= np.clip(t / .001, 0, 1)
    return 0.85 * s / np.abs(s).max()


def dry():
    n = int(0.2 * SR)
    t = np.arange(n) / SR
    rng = np.random.default_rng(13)
    s = 0.9 * burst(n, rng, .003) + ring(n, [2900, 4400, 6100], [.03, .02, .012], [.4, .25, .12])
    s += 0.35 * np.sin(2 * np.pi * 210 * t) * np.exp(-t / .02)
    return 0.8 * s / np.abs(s).max()


SOUNDS = {'spin': spin, 'feed': feed, 'dry': dry}


def write_ogg(samples, path):
    with tempfile.TemporaryDirectory() as tmp:
        w = Path(tmp) / 'x.wav'
        pcm = (np.clip(samples, -1, 1) * 32000).astype('<i2')
        with wave.open(str(w), 'wb') as f:
            f.setnchannels(1)
            f.setsampwidth(2)
            f.setframerate(SR)
            f.writeframes(pcm.tobytes())
        subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', str(w), '-c:a', 'libvorbis', '-q:a', '4', '-ac', '1',
                        str(path)], check=True)


def main():
    if not shutil.which('ffmpeg'):
        raise SystemExit('ffmpeg required')
    OUT.mkdir(parents=True, exist_ok=True)
    for name, fn in SOUNDS.items():
        s = fn()
        write_ogg(s, OUT / f'{name}.ogg')
        print(f'{name}: {len(s) / SR:.2f} s, peak {np.abs(s).max():.2f}, rms {np.sqrt((s ** 2).mean()):.3f}')
    a = spin()                                              # loop seam check: end -> start jump vs. typical step
    print('spin seam jump %.4f, median step %.4f' % (abs(a[0] - a[-1]), np.median(np.abs(np.diff(a)))))


if __name__ == '__main__':
    sys.exit(main())
