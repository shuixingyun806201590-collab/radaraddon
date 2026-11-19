#!/usr/bin/env python3
"""ROT-2b giant rotary cannon: the War Thunder GAU-8 samples (docs/ai/assets/warthunder_gau8_audio_20261117, extracted by GPT
from the game's sound/aircraft_guns.assets.bank, names gau8a_*) into the mod as mono Vorbis at their own sample rate:
sounds/rotary_giant/spin (rotor loop), spin_start_N, spin_stop_N, fire_start_N, fire_loop, fire_end_N.
The game adds CBC's big-cannon report on every actual round (4 a second at most): the GAU-8 loop alone is far faster.

Not original and not openly licensed: bundled on the pack owner's decision (11-17, as for the Forts minigun of ROT-1),
recorded in sounds/ATTRIBUTION.txt. Checks: mono downmix loses < 3 dB; Ogg length (last granule, which Minecraft's
OggAudioStream honours) equals the input; both loops' seams are ordinary steps. Needs numpy, ffmpeg (libvorbis).
Run: python3 -I tools/ai/rotary/install_gau8_sounds.py
"""
import struct
import subprocess
import sys
import tempfile
import wave
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[3]
SRC = ROOT / 'docs/ai/assets/warthunder_gau8_audio_20261117'
OUT = ROOT / 'src/main/resources/assets/radaraddon/sounds/rotary_giant'
PARTS = {'spin': 'gau8a_rotor_loop', 'spin_start_1': 'gau8a_rotor_start-001', 'spin_start_2': 'gau8a_rotor_start-002',
         'spin_stop_1': 'gau8a_rotor_stop-001', 'spin_stop_2': 'gau8a_rotor_stop-002',
         'fire_start_1': 'gau8a_start_shot-001', 'fire_start_2': 'gau8a_start_shot-002', 'fire_start_3': 'gau8a_start_shot-003',
         'fire_loop': 'gau8a_loop_shot',
         'fire_end_1': 'gau8a_end_shot-001', 'fire_end_2': 'gau8a_end_shot-002', 'fire_end_3': 'gau8a_end_shot-003'}
LOOPS = {'spin', 'fire_loop'}


def read(path):
    with wave.open(str(path)) as w:
        ch, sr = w.getnchannels(), w.getframerate()
        a = np.frombuffer(w.readframes(w.getnframes()), '<i2').reshape(-1, ch).astype(float) / 32768
    return a, sr


def db(x):
    return 20 * np.log10(np.sqrt((x ** 2).mean()) + 1e-12)


def granule_length(path):
    b, i, last = path.read_bytes(), 0, None
    while (i := b.find(b'OggS', i)) >= 0:
        last = struct.unpack('<q', b[i + 6:i + 14])[0]
        i += 4
    return last


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for name, src in PARTS.items():
        a, sr = read(SRC / f'{src}.wav')
        mono = a.mean(1)
        loss = db(a) - db(mono)
        assert loss < 3.0, (name, loss)
        with tempfile.TemporaryDirectory() as t:
            w = Path(t) / 'm.wav'
            with wave.open(str(w), 'wb') as f:
                f.setnchannels(1); f.setsampwidth(2); f.setframerate(sr)
                f.writeframes(np.rint(mono * 32767).clip(-32768, 32767).astype('<i2').tobytes())
            dst = OUT / f'{name}.ogg'
            subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', str(w), '-c:a', 'libvorbis', '-q:a', '5', str(dst)], check=True)
        g = granule_length(dst)
        assert g == len(mono), (name, g, len(mono))
        line = f'{name:13s} <- {src:24s} {len(mono) / sr:5.3f} s {sr} Hz, mono loss {loss:.1f} dB, ogg length ok'
        if name in LOOPS:
            pct = (np.abs(np.diff(mono)) < abs(mono[0] - mono[-1])).mean() * 100
            assert pct < 99.5, (name, pct)
            line += f', seam step percentile {pct:.1f}'
        print(line)


if __name__ == '__main__':
    sys.exit(main())
