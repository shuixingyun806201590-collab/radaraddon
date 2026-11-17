#!/usr/bin/env python3
"""ROT-1 small rotary cannon firing sounds: the Forts minigun split (docs/ai/assets/forts_minigun_audio_20261117/split, made
by split_minigun.py there from Forts' FMOD subsound 85 `mini_gun_fire_01`) into the mod: mono (positional sounds must be
mono), 48 kHz, Vorbis, src/main/resources/assets/radaraddon/sounds/rotary_cannon/burst_{start,loop,stop}.ogg.
Length check uses the last Ogg granule position, which Minecraft 1.20.1's decoder (com.mojang.blaze3d.audio.OggAudioStream,
stb_vorbis) honours: checked 11-17 by decoding with that class, 40320 of 40320 samples. ffmpeg's decoder drops the last 128
samples of any Vorbis file it wrote, so do not judge the loop by an ffmpeg decode.

Not original audio: from the game Forts. The user decided on 11-17 to bundle it in the jar (recorded in the ROT-1 card and
sounds/ATTRIBUTION.txt). Checks: mono downmix loses < 3 dB against the stereo mix (no phase cancellation); the encoded loop
decodes to the same length and its seam step is an ordinary step. Needs numpy and ffmpeg (libvorbis).
Run: python3 -I tools/ai/rotary/install_forts_minigun_sounds.py
"""
import subprocess
import sys
import tempfile
import wave
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[3]
SRC = ROOT / 'docs/ai/assets/forts_minigun_audio_20261117/split'
OUT = ROOT / 'src/main/resources/assets/radaraddon/sounds/rotary_cannon'
PARTS = {'burst_start': 'minigun_start.wav', 'burst_loop': 'minigun_sustain_loop.wav', 'burst_stop': 'minigun_stop.wav'}


def read(path):
    with wave.open(str(path)) as w:
        ch, sr = w.getnchannels(), w.getframerate()
        a = np.frombuffer(w.readframes(w.getnframes()), '<i2').reshape(-1, ch).astype(float) / 32768
    return a, sr


def rms_db(x):
    return 20 * np.log10(np.sqrt((x ** 2).mean()) + 1e-12)


def granule_length(path):
    import struct
    b, i, last = path.read_bytes(), 0, None
    while (i := b.find(b'OggS', i)) >= 0:
        last = struct.unpack('<q', b[i + 6:i + 14])[0]
        i += 4
    return last


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for name, src in PARTS.items():
        a, sr = read(SRC / src)
        mono = a.mean(1)
        loss = rms_db(a) - rms_db(mono)
        assert loss < 3.0, (name, loss)
        with tempfile.TemporaryDirectory() as t:
            w = Path(t) / 'm.wav'
            with wave.open(str(w), 'wb') as f:
                f.setnchannels(1); f.setsampwidth(2); f.setframerate(sr)
                f.writeframes(np.rint(mono * 32767).clip(-32768, 32767).astype('<i2').tobytes())
            dst = OUT / f'{name}.ogg'
            subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', str(w), '-c:a', 'libvorbis', '-q:a', '5', str(dst)], check=True)
        g = granule_length(dst)
        line = f'{name}: {len(mono) / sr:.3f} s, mono loss {loss:.2f} dB, ogg length {g} / {len(mono)} samples'
        assert g == len(mono), 'length changed in encoding'
        if name == 'burst_loop':
            steps = np.abs(np.diff(mono))
            seam = abs(mono[0] - mono[-1])
            pct = (steps < seam).mean() * 100
            line += f', seam step {seam:.4f} (percentile {pct:.1f} of steps)'
            assert pct < 99.5, 'loop seam is a click'
        print(line)


if __name__ == '__main__':
    sys.exit(main())
