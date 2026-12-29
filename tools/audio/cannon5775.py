"""Rebuild the 57 and 75 mm one-shots from the two supplied sound effects archives.

python -B tools/audio/cannon5775.py POST_SCRIPTUM.zip SQUAD.zip [--write]
Requires Python 3.11+, NumPy and FFmpeg with libvorbis (PATH or imageio-ffmpeg).
Source paths and edit timings are listed below. Archive hashes are shared with cannon20.py.
"""
import argparse
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile

import numpy as np

from cannon20 import ARCHIVES, ASSETS, AXIS, PS, RATE, decode, layer, mix, samples
from cannon30 import ATTACK, CANNON, CLOSE, CLOSURE
from cannon40 import CASE, CRACK, SOUNDS, bass_power

BODY = AXIS + "Cannons_sound/75mm_cannon/Fire/1p/Body/75mm_cannon_body_1p_"
BLAST = AXIS + "Cannons_sound/88mm_cannon/Fire/EXT/Body/88mm_cannon_body_EXT_"
LOAD = PS + "PostScriptum/Vehicles/Misc_audio/Cannon_shells/Reload/Fast/Tank_cannon_reload_fast_5s_01"
FEED = CANNON + "Reload/warrior_30mm_reload_01"


def reinforce(body, amount):
    """Bring up the existing low end, leaving the initial crack and fade intact."""
    # Smooth low pass at 135 Hz, zero-padded to avoid wrapping the attack into the tail.
    pad = samples(40)
    x = np.pad(body, pad)
    hz = np.fft.rfftfreq(len(x), 1 / RATE)
    wave = np.fft.irfft(np.fft.rfft(x) / (1 + (hz / 135)**4), n=len(x))[pad:-pad]
    wave[:samples(8)] *= np.linspace(0, 1, samples(8))
    wave[-samples(20):] *= np.linspace(1, 0, samples(20))
    return body + amount * wave


def index_chamber(clip):
    """Slow the breech to 78% speed for a heavier rotating lock."""
    return np.interp(np.arange(0, len(clip) - 1, .78), np.arange(len(clip)), clip)


def recipes(ps, sq):
    # Source offset, length, delay and fade in ms, highpass in Hz, linear peak gain.
    for i in range(1, 4):
        # Short, dry crack layered over the six-pounder's low recoil.
        yield f"aircraft_cannon_57mm/fire_{i}", mix(
            reinforce(layer(ps, CRACK + f"{i:02}", 0, 494, 0, 316, 32, (1, 1.12, 1.21)[i - 1]), .46),
            layer(sq, ATTACK + f"{i:02}", 9, 87, 0, 51, 410, (.50, .82, .92)[i - 1]),
            layer(sq, CLOSE + f"{i:02}", 19, 145, 8, 106, 165, .38))
    for i, start in enumerate((364, 789), 1):
        yield f"aircraft_cannon_57mm/bolt_{i}", mix(
            layer(sq, FEED, start, 252, 0, 84, 136, (.62, .95)[i - 1]),
            layer(sq, CASE + f"{i+4:02}", 0, 327, 68, 149, 330, .36),
            layer(ps, LOAD, (4258, 4731)[i - 1], 312, 176, 184, 83, (.88, 1.00)[i - 1]))

    for i in range(1, 4):
        # Sharp first-person blast, then a delayed, heavier exterior pressure wave.
        yield f"aircraft_cannon_75mm/fire_{i}", mix(
            layer(ps, BODY + f"{i:02}", 0, 715, 0, 462, 30, 1.10),
            reinforce(layer(ps, BLAST + f"{i:02}", (85, 97, 84)[i - 1], 802, 17, 550, 26, .88), .78),
            layer(sq, ATTACK + f"{i+4:02}", 9, 77, 0, 49, 980, .55))
    for i, start in enumerate((661, 2391), 1):
        yield f"aircraft_cannon_75mm/bolt_{i}", mix(
            index_chamber(layer(ps, LOAD, (4258, 4731)[i - 1], 341, 0, 182, 60, .71)),
            layer(sq, FEED, (307, 732)[i - 1], 292, 193, 98, 145, .49),
            layer(ps, CLOSURE, start, 462, 394, 239, 56, 1.01),
            layer(sq, FEED, (975, 959)[i - 1], 181, 511, 113, 223, .25))


def check(events, caliber, interval_ms):
    prefix = f"aircraft_cannon_{caliber}mm"
    shots = []
    for event, count, distance in (("fire", 3, 128), ("bolt", 2, 20)):
        key = prefix + "_" + event
        entry = events[key]
        assert entry["subtitle"] == "subtitles.radaraddon." + key
        names = [f"{prefix}/{event}_{i}" for i in range(1, count + 1)]
        assert [s["name"] for s in entry["sounds"]] == ["radaraddon:" + n for n in names]
        assert all(not s.get("stream") and s["attenuation_distance"] == distance for s in entry["sounds"])
        for name in names:
            data = (SOUNDS / (name + ".ogg")).read_bytes()
            fmt = data.index(b"\x01vorbis") + 11
            assert data[fmt] == 1 and int.from_bytes(data[fmt + 1:fmt + 5], "little") == RATE
            x = decode(data)
            peak = np.max(abs(x))
            assert .1 < peak < .74 and np.max(abs(x[:samples(20)])) > .02
            assert np.max(abs(x[-140:])) < .005
            print(f"{name} {len(x)/RATE:.3f}s peak {20*np.log10(peak):.2f} dBFS")
            if event == "fire":
                shots.append(x)

    # Fastest tick interval and lowest game pitch, allowing arbitrary variant order.
    step = samples(interval_ms * .88)
    bound = sum(max(np.max(abs(x[t:]), initial=0) for x in shots)
                for t in range(0, max(map(len, shots)), step))
    assert bound < 1
    power = np.mean([bass_power(x) for x in shots])
    print(f"{caliber} mm envelope bound {20*np.log10(bound):.2f} dBFS, 40-125 Hz {10*np.log10(power):.2f} dB")
    return power


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("zips", nargs=2, type=Path)
    parser.add_argument("--write", action="store_true", help="regenerate ten effects")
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

    # 57 mm at 120 RPM, 75 mm at 45 RPM (26/27 ticks).
    power57 = check(events, 57, 500)
    power75 = check(events, 75, 1300)
    assert power75 > power57


if __name__ == "__main__":
    main()
