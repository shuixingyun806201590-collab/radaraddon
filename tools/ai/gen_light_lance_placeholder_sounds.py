#!/usr/bin/env python3
"""LANCE-1 synthesised sounds. Now only the overload beep is used (see SOUNDS); the other generators are kept for reference.

The art branch's laser_*.wav come from the game Forts; redistribution is NOT confirmed, so they never go into
the jar. These placeholders only keep the event timing of the art hand-off (sound_events.json):
  charge 3.5 s | fire_start ~0.6 s (once) | fire_loop 3.573 s seamless loop | stop ~1.6 s | impact 1.0 s loop | overload 0.5 s beep.
Replacing them with the real sources needs the user's confirmation of the licence.

Needs numpy and ffmpeg (libvorbis). Run: python tools/ai/gen_light_lance_placeholder_sounds.py
"""
import shutil
import subprocess
import sys
import tempfile
import wave
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/radaraddon/sounds/light_lance"
SR = 44100
LOOP_SECONDS = 3.573


def env(n, attack, release):
    e = np.ones(n)
    a, r = int(attack * SR), int(release * SR)
    if a: e[:a] = np.linspace(0, 1, a)
    if r: e[-r:] *= np.linspace(1, 0, r)
    return e


def charge():
    t = np.arange(int(3.5 * SR)) / SR
    f = 90 + 900 * (t / 3.5) ** 1.6                       # rising whine
    ph = 2 * np.pi * np.cumsum(f) / SR
    s = 0.45 * np.sin(ph) + 0.2 * np.sin(2.01 * ph) + 0.08 * np.sign(np.sin(0.5 * ph))
    s *= (0.2 + 0.8 * t / 3.5) * env(len(t), 0.05, 0.02)
    return s


def hum(n, seed):
    rng = np.random.default_rng(seed)
    t = np.arange(n) / SR
    # loop-periodic partials: whole cycles over LOOP_SECONDS, so the file loops without a click
    base = [round(f * LOOP_SECONDS) / LOOP_SECONDS for f in (55, 110, 165, 330, 661)]
    s = sum(a * np.sin(2 * np.pi * f * t) for a, f in zip((0.35, 0.25, 0.12, 0.08, 0.05), base))
    noise = rng.standard_normal(n)
    spec = np.fft.rfft(noise)
    freqs = np.fft.rfftfreq(n, 1 / SR)
    spec *= np.exp(-((freqs - 1800) / 1400) ** 2)          # band-limited hiss, circular so it also loops
    s += 0.25 * np.fft.irfft(spec, n) / np.std(np.fft.irfft(spec, n))
    wob = round(3.0 * LOOP_SECONDS) / LOOP_SECONDS
    return s * (0.85 + 0.15 * np.sin(2 * np.pi * wob * t))


def fire_loop():
    return hum(int(round(LOOP_SECONDS * SR)), 7)


def fire_start():
    n = int(0.6 * SR)
    t = np.arange(n) / SR
    crack = np.random.default_rng(3).standard_normal(n) * np.exp(-t * 18)
    body = hum(int(round(LOOP_SECONDS * SR)), 7)[:n]
    return (0.8 * crack + body * np.clip(t / 0.25, 0, 1)) * env(n, 0.002, 0.08)


def stop():
    n = int(1.6 * SR)
    t = np.arange(n) / SR
    f = 600 * np.exp(-t * 2.2) + 50
    ph = 2 * np.pi * np.cumsum(f) / SR
    s = 0.5 * np.sin(ph) + 0.15 * np.random.default_rng(5).standard_normal(n) * np.exp(-t * 3)
    return s * np.exp(-t * 1.6) * env(n, 0.01, 0.1)


def impact():
    n = SR                                                  # 1.0 s loop: crackle + sizzle
    rng = np.random.default_rng(11)
    s = 0.25 * rng.standard_normal(n)
    pops = np.zeros(n)
    for i in rng.integers(0, n - 2000, 40):
        k = np.arange(2000)
        pops[i:i + 2000] += rng.uniform(0.3, 0.9) * np.exp(-k / 180) * np.sin(2 * np.pi * rng.uniform(800, 2500) * k / SR)
    return s + pops


def overload():
    n = int(0.5 * SR)
    t = np.arange(n) / SR
    s = 0.5 * np.sign(np.sin(2 * np.pi * 880 * t)) * (np.sin(2 * np.pi * 8 * t) > 0)
    return s * env(n, 0.005, 0.05)


# LANCE-2: every lance sound now comes from the art hand-off (install_light_lance_sounds.py, overload included).
# This generator is kept only as a fallback; it writes nothing unless names are passed on the command line.
SOUNDS = {"charge": charge, "fire_start": fire_start, "fire_loop": fire_loop, "stop": stop, "impact": impact,
          "overload": overload}


def write_ogg(samples, path):
    s = samples / max(1e-9, np.max(np.abs(samples))) * 0.85
    pcm = (s * 32767).astype("<i2")
    with tempfile.TemporaryDirectory() as d:
        w = Path(d) / "a.wav"
        with wave.open(str(w), "wb") as f:
            f.setnchannels(1)
            f.setsampwidth(2)
            f.setframerate(SR)
            f.writeframes(pcm.tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(w), "-c:a", "libvorbis", "-q:a", "3",
                        "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact", str(path)], check=True)


def main():
    if not shutil.which("ffmpeg"):
        raise SystemExit("ffmpeg required")
    names = sys.argv[1:]
    if not names:
        print("fallback only: pass event names (e.g. overload) to overwrite them with synthesised placeholders")
        return 0
    OUT.mkdir(parents=True, exist_ok=True)
    for name in names:
        fn = SOUNDS[name]
        write_ogg(fn(), OUT / f"{name}.ogg")
        print("wrote", (OUT / f"{name}.ogg").relative_to(ROOT))
    return 0


if __name__ == "__main__":
    sys.exit(main())
