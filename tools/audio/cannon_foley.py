"""Rebuild magazine handling and impact reports, then verify the complete mix bank.

python -B tools/audio/cannon_foley.py PS.zip SQ.zip [--write]
Requires Python 3.11+, NumPy and FFmpeg with libvorbis (PATH or imageio-ffmpeg).
All inputs are game effects from the two original archives identified in cannon20.py.
"""
import argparse
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile

import numpy as np

from cannon20 import ARCHIVES, ASSETS, FIRE, PS, RATE, SQ, decode, samples
from cannon_bursts import OUT, VIEWS, add, band, cut, encode, rms, source_reader, taper

from cannon5775 import CLOSURE, FEED, LOAD

CARRIER = FIRE.removesuffix("Fire/") + "Foley/Reload/Mech/zu23_reload_insert_box_01"
MOUNT = SQ + "Vehicles/Emplaced50cal/Sounds/Reload/Split/Reload_Nondry/"
ROOF = MOUNT + "Roof_belt_down/m2_reload_nondry_roofbeltdown_"
BELT = MOUNT + "Belt_shake/m2_reload_nondry_beltshake_"
CATCH = SQ + "Vehicles/Emplaced_Dshk/Sounds/Foley/ReloadNondry/"
REPORT = PS + "PostScriptum/Audio/Explosion/Shell_explosions/"
CALIBERS = (20, 30, 40, 57, 75)
BLASTS = ("light", "medium", "heavy")


def mix_events():
    """The 93 event keys, subtitle keys, ranges and paths used by the client."""
    loops = {"h127": "aircraft_hmg_127_fire_loop",
             "r20": "aircraft_cannon_rotary_20mm_fire_loop",
             "r30": "heavy_rotary_cannon_30mm_fire_loop",
             "t30": "twin_autocannon_30mm_fire_loop"}
    for mm in CALIBERS:
        for view in VIEWS:
            key = f"s{mm}.{view}"
            yield key, f"aircraft_cannon_{mm}mm_fire", 640 if mm >= 57 else 400, [
                f"s{mm}/{view}_{i}" for i in (1, 2, 3)]
    for gun, subtitle in loops.items():
        for view in VIEWS:
            for part in ("start", "loop", "end"):
                yield f"{gun}.{view}_{part}", subtitle, 400, [f"{gun}/{view}_{part}"]
        if gun.startswith("r"):
            for part in ("spin", "coast"):
                yield f"{gun}.{part}", f"aircraft_cannon_{gun[1:]}mm_bolt", 40, [f"{gun}/{part}"]
    for mm in CALIBERS:
        yield f"load.{mm}", f"aircraft_cannon_{mm}mm_bolt", 40, [f"load/{mm}_{i}" for i in (1, 2)]
    for size in BLASTS:
        for view in VIEWS[1:]:
            yield f"blast.{size}.{view}", "hit_surface", 640, [f"blast/{size}_{view}_{i}" for i in (1, 2, 3)]
    yield "ignite", "cannon_ignite", 40, [f"payload/ignite_{i}" for i in (1, 2, 3)]
    for kind in ("internal", "airburst"):
        for view in VIEWS[1:]:
            yield f"{kind}.{view}", "cannon_"+kind, 640, [f"payload/{kind}_{view}_{i}" for i in (1, 2, 3)]


def loading(read, step, alternate):
    # Cabinet impact, sliding links, closing feed cover, then the return of the breech.
    # All time offsets in ms. Heavier mechanisms move farther and lock more slowly.
    span = (653, 744, 862, 966, 1145)[step] + alternate * 23
    rate = (1.13, 1.055, .986, .921, .834)[step] * (1.029 if alternate else 1)
    latch = (368, 412, 488, 551, 642)[step] + alternate * 15
    first = ((0, 894), (894, 1352), (0, 1352), (1352, 894), (894, 0))[step][alternate]
    box = cut(read(CARRIER), first, latch * .66, rate)
    slam = cut(read(CATCH + "BoxIn/dshk_reload_BoxIn_01"), 122 if alternate else 151, 222, rate)
    links = cut(read(BELT + f"{(step*2+alternate)%6+1:02}"), 6, .68*latch, rate)
    feeding = cut(read(FEED), (304, 749)[alternate], .76*latch, rate)
    lid = cut(read(ROOF + f"{(step+alternate)%4+1:02}"), 0, 320, rate)
    parts = [(0, .78, box), (3, .53, slam), (.38*latch, .68, links),
             (.40*latch, .36 if step < 2 else .53, feeding), (.71*latch, .55, lid)]
    if step == 2:
        close = cut(read(CARRIER), (1361, 906)[alternate], span-latch, .934*rate)
        parts.append((latch, .85, close))
    elif step < 2:
        close = cut(read(CATCH + "CoverDown/dshk_reload_CoverDown_01"), 53, span-latch, rate)
        parts.append((latch, .83, close))
    else:
        slide = cut(read(LOAD), (4258, 4724)[alternate], span-latch, rate)
        parts.append((latch, .78, slide))
    lock = cut(read(CLOSURE), (661, 2391, 4711)[(step+alternate)%3], span-latch-57, rate)
    parts.append((latch+54, .33 + step*.11, lock))
    x = taper(band(add(span, *parts), 103-step*13, 14300-step*790), .36, 101)
    drive = x * (.105 / rms(x))
    return .745 * np.tanh(drive / .745)


def impact_name(weight, view, number):
    folder = ("20mm_HE", "Small", "Large")[weight]
    prefix = ("20mm_HE_explosion", "Shell_explosion_small", "Shell_explosion_large")[weight]
    region = ("Close", "Mid", "Far")[view]
    return REPORT + f"{folder}/{region}/{prefix}_{region.lower()}_{number:02}"


def impact(read, weight, view, number):
    # Each zone uses its own original recording and decay, not a filtered copy of close.
    name = impact_name(weight, view, number)
    offset = ((26, 0, 0), (0, 0, 0), (11, 0, 0))[weight][view]
    span = ((655, 820, 1010), (836, 1040, 1390), (1210, 1550, 1900))[weight][view]
    clip = cut(read(name), offset, span, 1, .23, .51)
    x = taper(band(clip, (61, 42, 32)[weight], (15000, 8700, 4900)[view]), .31, 75)
    # Retain some of the source dynamics, matching the front of each group.
    level = rms(x[:samples(200)])
    x *= (.155 + .015*weight) / level
    ratio = .68 / np.max(abs(x))
    if ratio > 1:
        x *= 1 + (ratio - 1) * (x/np.max(abs(x)))**4
    return x / (1 + (x/.756)**6)**(1/6)


def recipes(ps, sq):
    read = source_reader(ps, sq)
    for step, mm in enumerate(CALIBERS):
        for i in (1, 2):
            yield f"load/{mm}_{i}", encode(loading(read, step, i - 1))
    for weight, size in enumerate(BLASTS):
        for view, zone in enumerate(VIEWS[1:]):
            for i in (1, 2, 3):
                yield f"blast/{size}_{zone}_{i}", encode(impact(read, weight, view, i))


def validate():
    events = json.loads((ASSETS / "sounds.json").read_text(encoding="utf-8"))
    expected = set()
    files = set()
    for name, subtitle, distance, paths in mix_events():
        key = "cannon_mix." + name
        expected.add(key)
        entry = events[key]
        assert entry["subtitle"] == "subtitles.radaraddon." + subtitle
        assert [s["name"] for s in entry["sounds"]] == ["radaraddon:cannon_mix/" + p for p in paths]
        for sound, path in zip(entry["sounds"], paths):
            assert not sound["stream"] and sound["volume"] == sound["pitch"] == 1
            assert sound["attenuation_distance"] == distance
            data = (OUT / (path + ".ogg")).read_bytes()
            fmt = data.index(b"\x01vorbis") + 11
            assert data[fmt] == 1 and int.from_bytes(data[fmt+1:fmt+5], "little") == RATE
            pcm = decode(data)
            peak = np.max(abs(pcm))
            floor = .015 if path.startswith("payload/ignite") else .1
            assert floor < peak < 1 and np.all(np.isfinite(pcm)), path
            files.add(path)
            if path.startswith(("load/", "blast/")):
                assert .6 <= peak <= .87 and np.max(abs(pcm[-60:])) < .01
                print(f"{path:24s} {len(pcm)/RATE:.3f}s peak={peak:.3f} rms={rms(pcm):.3f}")
    assert {n for n in events if n.startswith("cannon_mix.")} == expected
    assert len(files) == 170 and len(expected) == 93
    print(f"Verified {len(expected)} events and {len(files)} decoded mono effects.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("zips", nargs=2, type=Path)
    parser.add_argument("--write", action="store_true")
    args = parser.parse_args()
    for path, expected in zip(args.zips, ARCHIVES):
        with path.open("rb") as f:
            if hashlib.file_digest(f, "sha256").hexdigest() != expected:
                raise ValueError(f"Unexpected archive or wrong argument order: {path}")
    if args.write:
        with ZipFile(args.zips[0]) as ps, ZipFile(args.zips[1]) as sq:
            for name, data in recipes(ps, sq):
                path = OUT / (name + ".ogg")
                path.parent.mkdir(exist_ok=True, parents=True)
                path.write_bytes(data)
    validate()


if __name__ == "__main__":
    main()
