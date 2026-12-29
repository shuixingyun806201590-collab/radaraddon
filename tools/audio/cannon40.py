"""User-provided ZIPs only. Rebuild the 40 mm and six-barrel 20 mm effects.

python -B tools/audio/cannon40.py POST_SCRIPTUM.zip SQUAD.zip [--write]
Requires Python 3.11+, NumPy and FFmpeg with libvorbis (PATH or imageio-ffmpeg).
Archive hashes and common processing are shared with cannon20.py and cannon30.py.
"""
import argparse
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile

import numpy as np

from cannon20 import (ARCHIVES, ASSETS, AXIS, FIRE, PS, RATE, SQ, decode, ffmpeg, layer, mix, samples)
from cannon30 import CLOSURE, periodic_band

UK = PS + "PostScriptum/Vehicles/UK/Cannons_sound/"
BODY = UK + "QF_2pounder/EXT/Close/QF_2pounder_EXT_close_"
CRACK = UK + "6_pounder/Fire/EXT/Body/6_pounder_cannon_body_EXT_"
CASE = SQ + "Audio/Impacts/EmptyShells/30mm/Vehicle/shell_30mm_vehicle_"
LATCH = SQ + "Vehicles/Emplaced50cal/Sounds/Reload/Split/Cocking/m2_reload_cocking_"
SMALL = AXIS + "Cannons_sound/KwK30/EXT/Body/KwK30_body_EXT_single_"
SOUNDS = ASSETS / "sounds"
SINGLE = "aircraft_cannon_40mm"
ROTARY = "aircraft_cannon_rotary_20mm"
LOOP = ROTARY + "/fire_loop"
LENGTH = samples(3000)  # 120 reports, exactly 20 six-barrel revolutions.


def rotary(ps, sq):
    """40 Hz circular overlap-add. Retain barrel accents and metallic return between shots."""
    rng = np.random.default_rng(2040)
    bodies = [layer(ps, SMALL + f"{i:02}", 0, 85, 0, 76, 80, 1) for i in range(1, 4)]
    sparks = [layer(sq, FIRE + f"1p/Initial/zu23_fire_initial_1p_{i:02}", 0, 23, 0, 22, 440, 1)
              for i in range(1, 15)]
    actions = [layer(sq, FIRE + f"Overheat/Mech/zu23_fire_mech_1p_{i:02}", 1, 25, 0, 21, 480, 1)
               for i in range(1, 7)]
    body, crack, action = np.zeros((3, LENGTH))
    for i in range(120):
        barrel = i % 6
        gain = (1, .91, .95, .98, .97, .94)[barrel] * rng.uniform(.94, 1.06)
        t = round(i * RATE / 40)
        for track, clip, delay in ((body, bodies[barrel % 3], 0), (crack, rng.choice(sparks), 0),
                                   (action, actions[barrel], samples(5))):
            idx = (np.arange(len(clip)) + t + delay + rng.integers(-10, 11)) % LENGTH
            track[idx] += gain * clip
    raw = (.082 * periodic_band(body, 90, 1450) + .12 * periodic_band(crack, 390, 14800)
           + .042 * periodic_band(action, 520, 9300))
    pcm = .54 * np.tanh(raw / .57)
    # Move the seam to a quiet crossing without changing the loop length.
    energy = np.convolve(pcm ** 2, np.ones(32), mode="same") + 30 * pcm ** 2
    cut = np.argmin(energy[-samples(6):]) - samples(6)
    pcm = np.roll(pcm, -cut)
    pcm[:12] *= np.linspace(0, 1, 12)
    pcm[-12:] *= np.linspace(1, 0, 12)
    return ffmpeg(pcm.astype("<f4").tobytes(), "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "pipe:0",
                  "-map_metadata", "-1", "-c:a", "libvorbis", "-q:a", "6",
                  "-fflags", "+bitexact", "-flags:a", "+bitexact", "-f", "ogg")


def recipes(ps, sq):
    # Trim start, source length, delay and fade in ms, highpass in Hz, linear gain.
    for i in range(1, 4):
        yield f"{SINGLE}/fire_{i}", mix(
            layer(ps, BODY + f"{i:02}", (16, 13, 6)[i - 1], 450, 1, 323, 31, (1.14, 1.03, .91)[i - 1]),
            layer(ps, CRACK + f"{i:02}", 0, 240, 0, 161, 35, (.58, .52, .49)[i - 1]),
            layer(sq, CASE + f"{i:02}", 0, 350, 122, 182, 240, .21),
            layer(ps, CLOSURE, (661, 2391, 4711)[i - 1], 250, 185, 190, 118, .32))
    for i, return_start in enumerate((2391, 4711), 1):
        yield f"{SINGLE}/bolt_{i}", mix(
            layer(sq, LATCH + "back_01", 51, 215, 0, 123, 195, .47),
            layer(sq, CASE + f"0{i}", 0, 380, 52, 177, 200, .40),
            layer(sq, LATCH + "forward_01", 70, 305, 111, 180, 78, .48),
            layer(ps, CLOSURE, return_start, 390, 189, 196, 57, .83))
    yield LOOP, rotary(ps, sq)


def bass_power(x):
    """Mean 40–125 Hz power during the opening 200 ms, before game playback pitch."""
    front = x[:samples(200)]
    freq = np.fft.rfftfreq(len(front), 1 / RATE)
    bins = np.fft.rfft(front) / len(front)
    return 2 * np.sum(np.abs(bins[(freq >= 40) & (freq < 125)]) ** 2)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("zips", nargs=2, type=Path)
    parser.add_argument("--write", action="store_true", help="regenerate six effects")
    args = parser.parse_args()
    for path, expected in zip(args.zips, ARCHIVES):
        with path.open("rb") as f:
            if hashlib.file_digest(f, "sha256").hexdigest() != expected:
                raise ValueError(f"Unexpected archive or wrong argument order: {path}")
    events = json.loads((ASSETS / "sounds.json").read_text(encoding="utf-8"))
    if args.write:
        with ZipFile(args.zips[0]) as ps, ZipFile(args.zips[1]) as sq:
            for name, data in recipes(ps, sq):
                path = SOUNDS / (name + ".ogg")
                path.parent.mkdir(exist_ok=True)
                path.write_bytes(data)
    shots = []
    expected = {SINGLE + "_fire": [f"{SINGLE}/fire_{n}" for n in range(1, 4)],
                SINGLE + "_bolt": [f"{SINGLE}/bolt_{n}" for n in range(1, 3)],
                ROTARY + "_fire_loop": [LOOP]}
    for event, names in expected.items():
        entry = events[event]
        assert entry["subtitle"] == "subtitles.radaraddon." + event
        assert [s["name"] for s in entry["sounds"]] == ["radaraddon:" + n for n in names]
        distance = 20 if event.endswith("_bolt") else 128
        assert all(not s.get("stream", False) and s["attenuation_distance"] == distance for s in entry["sounds"])
        for name in names:
            data = (SOUNDS / (name + ".ogg")).read_bytes()
            fmt = data.index(b"\x01vorbis") + 11
            assert data[fmt] == 1 and int.from_bytes(data[fmt + 1:fmt + 5], "little") == RATE
            x = decode(data)
            peak = np.max(abs(x))
            assert peak < .74 and np.max(abs(x[:samples(20)])) > .02
            print(f"{name} {len(x)/RATE:.3f}s peak {20*np.log10(peak):.2f} dBFS")
            if name == LOOP:
                envelope = abs(np.fft.rfft(x*x))
                assert len(x) == LENGTH and np.argmax(envelope[1:]) + 1 == 120
                jump = abs(x[0]-x[-1])
                assert jump < .01 and np.min(np.mean(x.reshape(-1, samples(100)) ** 2, axis=1)) > .005
                print(f"2400 RPM, boundary jump {jump:.5f}")
            else:
                assert np.max(abs(x[-140:])) < .005
                if event == SINGLE + "_fire":
                    shots.append(x)
    comparison = [decode((SOUNDS / f"aircraft_cannon_30mm/fire_{i}.ogg").read_bytes()) for i in range(1, 4)]
    gain = 10*np.log10(sum(map(bass_power, shots)) / sum(map(bass_power, comparison)))
    assert gain > 3
    print(f"40–125 Hz mean power relative to 30 mm: {gain:+.2f} dB")
    # Six-tick minimum interval at the slowest game pitch, accounting for overlapping tails.
    step = samples(300 * .88)
    env = np.max(np.abs(shots), axis=0)
    bound = sum(max(env[i:]) for i in range(0, len(env), step))
    assert bound < 1
    print(f"180 RPM envelope upper bound {20*np.log10(bound):.2f} dBFS")


if __name__ == "__main__":
    main()
