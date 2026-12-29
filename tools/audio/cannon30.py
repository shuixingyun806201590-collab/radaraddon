"""Rebuild 30 mm cannon effects directly from the user-provided effect archives.

python -B tools/audio/cannon30.py POST_SCRIPTUM.zip SQUAD.zip [--write]
Python 3.11+, NumPy, FFmpeg with libvorbis (PATH or imageio-ffmpeg).
Paths, timings and archive hashes in this script and cannon20.py identify each layer.
"""
import argparse
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile

import numpy as np

from cannon20 import (ARCHIVES, ASSETS, AXIS, RATE, SQ, decode, ffmpeg, layer, mix, samples)

OUT = ASSETS / "sounds/aircraft_cannon_30mm"
EXTERIOR = AXIS + "Cannons_sound/50mm_cannon/Fire/EXT/Body/50mm_cannon_body_EXT_"
CLOSURE = AXIS + "Panzer_IV_G/Sound/Fire/Cannon/INT/Mech/Panzer_IV_cannon_mech_01"
CANNON = SQ + "Vehicles/FV510/Sounds/Weapons/Cannon/"
CLOSE = CANNON + "InitialClose/warrior_30mm_initial_close_"
ATTACK = SQ + "Vehicles/BFV/Sounds/Weapons/Cannon/1p/Initial/bradley_25mm_initial_1p_"
PREFIX = "aircraft_cannon_30mm_"
LOOPS = {"heavy_rotary_cannon_30mm_fire_loop": ("heavy_rotary_loop", 60),
         "twin_autocannon_30mm_fire_loop": ("twin_loop", 40)}
LENGTH = samples(4200)  # 36 seven-barrel revolutions or 84 two-barrel cycles


def rms(x):
    return np.sqrt(np.mean(x ** 2))


def periodic_band(x, lo, hi):
    # Zero-phase filtering over the entire circular track (no filter reset at the seam).
    freq = np.fft.rfftfreq(len(x), 1 / RATE)
    gain = (freq ** 4 / (freq ** 4 + lo ** 4)) / (1 + (freq / hi) ** 4)
    y = np.fft.irfft(np.fft.rfft(x) * gain, n=len(x))
    return y / rms(y)


def repeat(ps, sq, hz):
    rotary = hz == 60
    rng = np.random.default_rng(30 + hz)
    bodies = [layer(ps, EXTERIOR + f"{n:02}", 0, 114, 0, 87, 36, 1) for n in range(1, 4)]
    fronts = [layer(sq, ATTACK + f"{n:02}", 9, 33, 0, 32, 190, 1) for n in range(1, 12)]
    blast = [layer(sq, CLOSE + f"{n:02}", 19, 78, 0, 71, 95, 1) for n in range(1, 6)]
    # A short sharp crack over a longer report. Fold all overshooting tails onto frame 0.
    bass, mid, crack = np.zeros((3, LENGTH))
    cycle = (1, .96, .95, 1.02, .95, .97, 1.02) if rotary else (1, .81)
    for i in range(round(LENGTH * hz / RATE)):
        t = round(i * RATE / hz)
        gain = cycle[i % len(cycle)] * rng.uniform(.93, 1.07)
        for track, clip in ((bass, bodies[0 if rotary else i % 2]),
                            (mid, rng.choice(blast)), (crack, rng.choice(fronts))):
            idx = (np.arange(len(clip)) + t + rng.integers(-12, 13)) % LENGTH
            track[idx] += gain * clip
    low = periodic_band(bass, 39, 285)
    report = periodic_band(mid, 170, 2450)
    edge = periodic_band(crack, 650, 11800)
    if not rotary:
        # Alternating ejections. Keep the onset short and leave room between reports.
        phase = (np.arange(LENGTH) * hz / RATE) % 1
        gate = np.interp(phase, (0, .09, .24, .46, .82, 1), (.68, 1, 1, .50, .24, .68))
        report *= gate
        edge *= gate
    raw = (.136 * low + .085 * report + .065 * edge if rotary
           else .082 * low + .12 * report + .14 * edge)
    pcm = .54 * np.tanh(raw / .58)
    # Choose a quiet zero crossing just before a fresh pulse.
    energy = np.convolve(pcm ** 2, np.ones(32), mode="same")
    cost = energy + 30 * pcm ** 2
    cut = np.argmin(cost[-samples(6):]) - samples(6)
    pcm = np.roll(pcm, -cut)
    pcm[:10] *= np.linspace(0, 1, 10)
    pcm[-10:] *= np.linspace(1, 0, 10)
    return ffmpeg(pcm.astype("<f4").tobytes(), "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "pipe:0",
                  "-map_metadata", "-1", "-c:a", "libvorbis", "-q:a", "6",
                  "-fflags", "+bitexact", "-flags:a", "+bitexact", "-f", "ogg")


def recipes(ps, sq):
    # Layer controls: trim start, length, delay, fade-out (ms), highpass (Hz), relative gain.
    for i in range(1, 4):
        yield f"fire_{i}", mix(
            layer(ps, EXTERIOR + f"{i:02}", 0, 175, 0, 140, 32, .86),
            layer(sq, CLOSE + f"{i:02}", 18, 385, 0, 266, 57, .70),
            layer(sq, ATTACK + f"{i:02}", 9, 72, 0, 53, 310, .47),
            layer(ps, CLOSURE, 661, 100, 81, 68, 430, .18))
    for i, start in enumerate((2390, 663), 1):
        yield f"bolt_{i}", mix(
            layer(sq, CANNON + "Reload/warrior_30mm_reload_01", 269 if i == 1 else 552, 285, 0, 154, 180, .68),
            layer(ps, CLOSURE, start, 340, 106, 182, 52, .88))
    for name, hz in LOOPS.values():
        yield name, repeat(ps, sq, hz)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("zips", nargs=2, type=Path)
    parser.add_argument("--write", action="store_true", help="regenerate all seven Ogg files")
    args = parser.parse_args()
    for path, expected in zip(args.zips, ARCHIVES):
        with path.open("rb") as f:
            if hashlib.file_digest(f, "sha256").hexdigest() != expected:
                raise ValueError(f"Unexpected archive or wrong argument order: {path}")
    events = json.loads((ASSETS / "sounds.json").read_text(encoding="utf-8"))
    if args.write:
        OUT.mkdir(exist_ok=True)
        with ZipFile(args.zips[0]) as ps, ZipFile(args.zips[1]) as sq:
            for name, data in recipes(ps, sq):
                (OUT / f"{name}.ogg").write_bytes(data)
    shots = []
    expected = {PREFIX + "fire": ["fire_1", "fire_2", "fire_3"], PREFIX + "bolt": ["bolt_1", "bolt_2"]}
    expected.update({event: [clip] for event, (clip, _) in LOOPS.items()})
    for event, names in expected.items():
        entry = events[event]
        assert entry["subtitle"] == "subtitles.radaraddon." + event
        assert [s["name"] for s in entry["sounds"]] == ["radaraddon:aircraft_cannon_30mm/" + n for n in names]
        assert not any(s.get("stream", False) for s in entry["sounds"])
        for name in names:
            data = (OUT / f"{name}.ogg").read_bytes()
            fmt = data.index(b"\x01vorbis") + 11
            assert data[fmt] == 1 and int.from_bytes(data[fmt + 1:fmt + 5], "little") == RATE
            x = decode(data)
            peak = np.max(abs(x))
            assert peak < .74 and np.max(abs(x[:samples(20)])) > .02
            print(f"{name} {len(x)/RATE:.3f}s peak {20*np.log10(peak):.2f} dBFS")
            if event in LOOPS:
                hz = LOOPS[event][1]
                envelope = abs(np.fft.rfft(x*x))
                assert len(x) == LENGTH and np.argmax(envelope[1:]) + 1 == round(hz * LENGTH / RATE)
                jump = abs(x[0]-x[-1])
                assert jump < .01 and np.min(np.mean(x.reshape(-1, samples(100)) ** 2, axis=1)) > .005
                print(f"{hz*60} RPM, boundary jump {jump:.5f}")
            else:
                assert np.max(abs(x[-140:])) < .005
                if event == PREFIX + "fire":
                    shots.append(x)
    # Headroom for independently varied pitches at 400 RPM, minimum step 150 ms * .88.
    step = samples(132)
    envelope = np.max(np.abs(shots), axis=0)
    bound = sum(max(envelope[i:]) for i in range(0, len(envelope), step))
    print(f"400 RPM envelope upper bound {20*np.log10(bound):.2f} dBFS")
    assert bound < 1


if __name__ == "__main__":
    main()
