"""Rebuild only the three multi-barrel profiles, directly from the supplied effect archives.

python -B tools/audio/cannon_bursts.py PS.zip SQ.zip [--write]
Requires Python 3.11+, NumPy and FFmpeg with libvorbis (PATH or imageio-ffmpeg).
Source names below are relative to the two archive roots defined in cannon20.py.
"""
import argparse
import hashlib
from functools import lru_cache
from pathlib import Path
from zipfile import ZipFile

import numpy as np

from cannon20 import ARCHIVES, ASSETS, AXIS, FIRE, PS, RATE, SQ, decode, ffmpeg, samples

OUT = ASSETS / "sounds/cannon_mix"
VIEWS = ("cab", "near", "mid", "far")
# Rate in shots/s, complete revolutions or pairs, relative barrel accents.
PROFILES = {"r20": (40, 20, (1, .91, 1.06, .93, .97, .85)),
            "r30": (60, 24, (1, .92, .89, 1.03, .86, .96, .94)),
            "t30": (40, 54, (1.12, .79))}
FIGHTERS = PS + "PostScriptum/Audio/Aircraft/Fighters/Cannons/"
TRAVERSE = PS + "PostScriptum/Vehicles/UK/Turrets_sound/Tank/EXT/Traverse/ALLIES_tank_turret_traverse_"
ELEVATE = AXIS + "Turrets_sound/Tank/EXT/Elevation/AXIS_turret_elevation_"
BTR = SQ + "Vehicles/BTR80/Sounds/"
DRIVE = BTR + "Turret/1p/Turret_82A_"
KP = BTR + "Fire/KPVT/Fire/"
AUTO = BTR + "Fire/2A72/Fire/"
CASE = BTR + "Fire/PKT/Fire/1p/Initial/PKT_veh_fire_int_tail_shells_"
LINKS = SQ + "Vehicles/Emplaced_Dshk/Sounds/Fire/1p/Default/Mech/dshk_fire_AUTO_1p_mech_"
MECH = FIRE + "Overheat/Mech/zu23_fire_mech_1p_"
# Each recorded pulse family has its own perspectives, counts and leading trims (ms).
LIGHT = ((KP + "1p/Initial/kpvt_fire_1p_initial_", 11, 7),
         (KP + "3p/Default/Initial_Close/kpvt_fire_3p_initial_close_", 20, 0),
         (KP + "3p/Default/Mid/kpvt_fire_3p_initial_mid_", 15, 6),
         (KP + "3p/Default/Far/kpvt_fire_3p_initial_far_", 20, 7))
HEAVY = ((AUTO + "1p/Initial/2A72_fire_1p_initial_", 11, 0),
         (AUTO + "3p/Initial/2A72_fire_3p_initial_", 11, 0),
         (AUTO + "3p/Mid/2A72_fire_3p_mid_", 12, 0),
         (AUTO + "3p/Far/2A72_fire_3p_far_", 8, 0))
FAST = ((FIRE + "1p/Initial/zu23_fire_initial_1p_", 17, 0),
        (FIRE + "1p/Initial/zu23_fire_initial_1p_", 17, 0),
        (FIRE + "3p/Mid/zu23_fire_initial_mid_", 19, 0),
        (FIRE + "3p/Far/zu23_fire_initial_far_", 18, 0))


def rms(x):
    return np.sqrt(np.mean(x*x))


def unit(x):
    return x / max(rms(x), 1e-8)


def band(x, lo, hi):
    # Circular for loops. All other sounds have tapered ends and a final fade.
    hz = np.fft.rfftfreq(len(x), 1.0 / RATE)
    gain = hz**4 / (hz**4 + lo**4) / (1 + (hz / hi)**4)
    return np.fft.irfft(np.fft.rfft(x) * gain, n=len(x))


def source_reader(ps, sq):
    @lru_cache(None)
    def read(name):
        archive = ps if name.startswith(PS) else sq
        return decode(archive.read(name + ".ogg"))
    return read


def fighter(read, view):
    distance = ("Close", "Close", "Mid", "Far")[view]
    return read(FIGHTERS + distance + "/Fighter_cannons_" + distance.lower() + "_01")


def excerpt(x, start, length, rate=1):
    idx = np.arange(length) * rate + samples(start)
    return np.interp(idx, np.arange(len(x)), x, right=0)


def taper(x, attack, release):
    a, b = samples(attack), samples(release)
    x[:a] *= np.linspace(0, 1, a)
    x[-b:] *= np.linspace(1, 0, b) ** 2
    return x


def texture(x, start, n, rate=1):
    # Fold the extra live recording into the lap with an equal-power crossfade.
    overlap = samples(118)
    assert samples(start) + (n + overlap) * rate < len(x)
    y = excerpt(x, start, n + overlap, rate)
    w = np.linspace(0, np.pi/2, overlap)
    y[:overlap] = y[:overlap]*np.sin(w) + y[n:]*np.cos(w)
    return y[:n]


def burst(read, gun, view, rng):
    rate, revolutions, accents = PROFILES[gun]
    count = revolutions * len(accents)
    n = round(RATE * count / rate)
    light, twin = gun == "r20", gun == "t30"
    mechanical = view < 2
    core = LIGHT if light else HEAVY
    edge = FAST if not twin else LIGHT
    spec = (core[view], edge[view], (MECH, 9, 1) if light else (LINKS, 15, 0))
    lengths = (34, 18, 26) if light else ((36, 25, 28) if twin else (62, 26, 36))
    voices = [np.zeros(n) for _ in spec]
    # Keep an exact whole number of reports, but avoid rigidly retriggering one waveform.
    # Paired guns use different recordings for the two barrels and unequal inter-shot gaps.
    for j in range(count):
        t = j * RATE / rate + rng.uniform(-.0009, .0009)*RATE
        if twin and j % 2:
            t -= samples(3.8)
        weight = accents[j % len(accents)] * rng.uniform(.84, 1.13)
        for k, (name, size, trim) in enumerate(spec):
            if k == 2 and not mechanical:
                continue
            if twin and j % 2:
                if k == 0:
                    name, size, trim = FAST[view]
                if k == 1:
                    name, size, trim = HEAVY[view]
            source = read(name + f"{rng.integers(1, size + 1):02}")
            speed = rng.uniform(.94, 1.055) * (1.04 if light else .97 if twin else .90)
            num = samples(lengths[k])
            clip = taper(excerpt(source, trim, num, speed), .24, lengths[k]*.65)
            ind = (np.arange(num) + round(t) + samples((0, 1.1, 8)[k]) + rng.integers(-14, 15)) % n
            voices[k][ind] += weight * unit(clip)
    # Full-length aircraft burst recordings preserve the irregular pressure and reflections.
    field = texture(fighter(read, view), 108, n, 1 if light else 1.07 if twin else .94)
    body = unit(band(voices[0], 87 if light else 40, 1020 if light else 560))
    crack = unit(band(voices[1], 590 if light else 280, 12300))
    action = unit(band(voices[2], 410, 10900))
    ambience = unit(band(field, 58, 14500))
    if twin:
        # Preserve an audible rest after each pair, keeping the reflected bed continuous.
        beat = (np.arange(n) * rate / (2*RATE)) % 1
        env = np.interp(beat, (0, .08, .28, .42, .50, .71, .94, 1), (.75, 1, .75, .63, .93, .57, .18, .75))
        body *= env
        crack *= env
        action *= env
    impact = .63 if light else .91 if twin else 1.07
    snap = .89 if light else .81 if twin else .52
    track = (impact*body + snap*crack + (.86 if view == 0 else .25)*action
             + (.16, .36, .58, .72)[view]*ambience)
    if not twin:
        # The hotter six-barrel attack leaves more space between beats than the heavier seven.
        phase = (np.arange(n)*rate/RATE) % 1
        gate = np.interp(phase, (0, .13, .46, .80, 1), (.90, 1.12, 1, .69, .90))
        track *= gate
    if view == 0:
        # A light mechanical texture below the feed and brass, no motor on the paired gun.
        if not twin:
            drive = read(ELEVATE + "loop_EXT_01" if light else TRAVERSE + "loop_EXT_01")
            track += .23 * unit(band(texture(drive, 1050, n), 130, 3400))
    return band(track, (66, 43, 51, 62)[view], (6500, 15200, 7300, 3880)[view])


def cut(x, start, ms, speed=1, attack=.45, decay=.36):
    y = taper(excerpt(x, start, samples(ms), speed), attack, ms*decay)
    return y / np.max(abs(y))


def add(ms, *clips):
    y = np.zeros(samples(ms))
    for offset, gain, clip in clips:
        i = samples(offset)
        dest = y[i:i+len(clip)]
        dest += gain * clip[:len(dest)]
    return y


def onset(read, gun, view):
    # Crack and actual firing mechanisms, over the first 2-3 game ticks of loop fade-in.
    light, twin = gun == "r20", gun == "t30"
    size = 126 if light else 155 if twin else 165
    family = LIGHT if light else HEAVY
    name, _, trim = family[view]
    hold = 92 if light else 139
    speed = 1.04 if light else 1 if twin else .93
    attack = cut(read(name + ("06" if twin else "03")), trim, hold, speed)
    take = cut(fighter(read, view), 0, size, speed)
    snap = cut(read(FAST[view][0] + ("04" if twin else "07")), 0, 60, .95)
    clips = [(0, 1, attack), (1, .23 if view == 0 else .74, take), (2, .66, snap)]
    if view <= 1:
        latch = cut(read((FAST if twin else family)[0][0] + "start_01"), 0, size)
        clips.append((0, .83 if view == 0 else .29, latch))
    if twin:
        clips.append((21, .73, cut(read(FAST[view][0] + "09"), 0, 65, .91)))
    else:
        clips.append((18 if not light else 25, .55, cut(read(name + "08"), trim, hold, 1.04)))
    return taper(band(add(size, *clips), 54 if light else 36, (8100, 15800, 7500, 3970)[view]), .28, 27)


def release(read, gun, view):
    # Drop the firing transient from the recorded tails so releasing never implies another shot.
    light, twin = gun == "r20", gun == "t30"
    family = LIGHT if light else FAST if twin else HEAVY
    name = family[view][0] + "tail_01"
    skip = ((54, 96, 74, 130) if light else (67, 68, 61, 188) if twin else (46, 115, 98, 123))[view]
    size = (670, 1030, 1210, 1550)[view] + (0 if light else 165 if twin else 260)
    pace = 1.04 if light else 1 if twin else .94
    reflections = cut(read(name), skip, size, pace, 3.5, .46)
    distant = cut(fighter(read, view), (3498, 3478, 3486, 3440)[view], size, pace, 7, .38)
    clips = [(0, .51 if view == 0 else 1, reflections), (0, .17 if view == 0 else .54, distant)]
    if view <= 1:
        # Physical feed latch, with separate casing decay inside the aircraft.
        lock = read(MECH + "tail_01" if light else LINKS + "tail")
        clips.append((21 if twin else 6, .85 if view == 0 else .26, cut(lock, 0, 507, pace)))
        if view == 0:
            shells = cut(read(CASE + ("03" if twin else "02" if light else "05")), 96, size-93, pace)
            clips.append((82, .38, shells))
            if twin:
                clips.append((69, .58, cut(read(MECH + "tail_01"), 0, 485)))
    return taper(band(add(size, *clips), 48, (8500, 13100, 6500, 3700)[view]), 2, 88)


def motor(read, light, start):
    # All three layers are actuator / turret recordings. No firearm recordings on either path.
    if start:
        size = 250 if light else 300
        drive = cut(read(TRAVERSE + "start_EXT_01"), 57, size, 1.77 if light else 1.21, decay=.145)
        gears = cut(read(ELEVATE + "start_EXT_01"), 181, size, 1.36 if light else .95)
        relay = cut(read(DRIVE + "Start_01"), 0, 129)
        x = add(size, (0, 1.1, drive), (0, .33 if light else .20, gears), (0, .37, relay))
    else:
        size = 400 if light else 1000
        # Ease the actual drive loop down in pitch, crossfading into its recorded run-down.
        drive = read(TRAVERSE + "loop_EXT_01")
        t = np.arange(samples(size))
        idx = samples(2050) + (1.6 if light else 1.13) * t * (1 - .39 * t/len(t))
        run = taper(np.interp(idx, np.arange(len(drive)), drive), 1, .95*size)
        run /= np.max(abs(run))
        brake = cut(read(TRAVERSE + "stop_EXT_01"), 128, size, 1.83 if light else 1.20)
        gears = cut(read(ELEVATE + "stop_EXT_01"), 0, 297, 1.45 if light else .95)
        relay = cut(read(DRIVE + "Stop_01"), 0, 209)
        x = add(size, (0, .84, run), (0, .69, brake), (.30*size, .34, gears), (.63*size, .47, relay))
    return taper(band(x, 82, 6700), 1, 15 if start else .18*size)


def master(x, event):
    if event == "loop":
        # Shift by a few milliseconds to a low-energy zero crossing. Preserve the full period.
        win = samples(8)
        score = np.convolve(x*x, np.ones(24), "same") + 25*x*x
        pos = len(x) - win + np.argmin(score[-win:-20])
        x = taper(np.roll(x, -pos), .38, .38)
    # Keep a crest on short, dense transients without bringing up the full tail.
    limit = .75
    head = x[:samples(100)] if event != "loop" else x
    ratio = np.max(abs(x)) / rms(head)
    target_ratio = 4.85 if event == "loop" else 4.6 if event == "start" else 5
    if ratio < target_ratio:
        x = x * (1 + (target_ratio / ratio - 1) * (x/np.max(abs(x)))**4)
    if event in ("start", "loop"):
        ref = x if event == "loop" else x[:samples(100)]
        target = .151 if event == "loop" else .162
        gain = target / rms(ref)
        for _ in range(3):
            test = gain*ref
            gain *= target / rms(test / (1 + (test/limit)**6)**(1/6))
    else:
        gain = .72 / np.max(abs(x))
    y = x*gain
    return y / (1 + (y/limit)**6)**(1/6)


def recipes(ps, sq):
    read = source_reader(ps, sq)
    for g, gun in enumerate(PROFILES):
        for i, view in enumerate(VIEWS):
            rng = np.random.default_rng(205730 + g*10 + i)
            for event, clip in (("start", onset(read, gun, i)), ("loop", burst(read, gun, i, rng)),
                                ("end", release(read, gun, i))):
                yield f"{gun}/{view}_{event}", master(clip, event)
        if gun != "t30":
            for event in ("spin", "coast"):
                yield f"{gun}/{event}", master(motor(read, gun == "r20", event == "spin"), event)


def encode(pcm, loop=False):
    # Check the lossy reconstruction, including short near-field transients.
    scale = 1.
    for width in (.8, 1.5, 2.0, 2.4):
        data = ffmpeg((pcm*scale).astype("<f4").tobytes(), "-f", "f32le", "-ar", str(RATE),
                      "-ac", "1", "-i", "pipe:0", "-map_metadata", "-1", "-c:a", "libvorbis",
                      "-q:a", "7", "-fflags", "+bitexact", "-flags:a", "+bitexact", "-f", "ogg")
        decoded = decode(data)
        # Vorbis can add a short pre-echo at either boundary. Re-taper if it creates a step.
        if loop and abs(decoded[-1] - decoded[0]) > .006:
            pcm = taper(pcm.copy(), width, width)
            continue
        peak = np.max(abs(decoded))
        if .618 <= peak <= .827:
            return data
        scale *= (.644 if peak < .618 else .796) / peak
    raise ValueError("Unable to master effect")


def validate(name):
    gun, kind = name.split("/")
    event = kind.split("_")[-1]
    data = (OUT / (name + ".ogg")).read_bytes()
    fmt = data.index(b"\x01vorbis") + 11
    assert data[fmt] == 1 and int.from_bytes(data[fmt+1:fmt+5], "little") == RATE
    last = data.rindex(b"OggS") + 6
    frames = int.from_bytes(data[last:last+8], "little")
    x = decode(data)
    peak = np.max(abs(x))
    head = rms(x[:samples(100)])
    assert .60 <= peak <= .87, (name, peak)
    stats = ""
    if event == "loop":
        hz, turns, accents = PROFILES[gun]
        beats = turns * len(accents)
        assert frames == round(beats * RATE / hz) and len(x) == frames
        assert .13 <= rms(x) <= .17, (name, rms(x))
        # The two-barrel cycle may also have a pronounced 20 Hz alternating accent.
        spectrum = abs(np.fft.rfft(x*x))
        assert spectrum[beats] > spectrum[0]*.12
        jump = abs(x[-1] - x[0])
        assert jump < .012, (name, jump)
        stats = f" {beats} reports, {hz*60} RPM, boundary {jump:.5f}"
    elif event == "start":
        assert .14 < head < .185, (name, head)
        assert samples(100) <= frames <= samples(170)
    else:
        assert np.max(abs(x[-52:])) < .005
    print(f"{name:17s} {frames/RATE:.3f}s peak={peak:.3f} rms={rms(x):.3f} first100ms={head:.3f}{stats}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("zips", nargs=2, type=Path)
    parser.add_argument("--write", action="store_true")
    args = parser.parse_args()
    for path, expected in zip(args.zips, ARCHIVES):
        with path.open("rb") as f:
            if hashlib.file_digest(f, "sha256").hexdigest() != expected:
                raise ValueError(f"Unexpected archive or wrong argument order: {path}")

    expected = {f"{gun}/{view}_{event}" for gun in PROFILES for view in VIEWS
                for event in ("start", "loop", "end")}
    expected.update(f"{gun}/{event}" for gun in ("r20", "r30") for event in ("spin", "coast"))
    if args.write:
        with ZipFile(args.zips[0]) as ps, ZipFile(args.zips[1]) as sq:
            produced = {name: encode(pcm, name.endswith("_loop")) for name, pcm in recipes(ps, sq)}
        assert produced.keys() == expected
        for name, data in produced.items():
            path = OUT / (name + ".ogg")
            path.parent.mkdir(exist_ok=True, parents=True)
            path.write_bytes(data)
    for name in sorted(expected):
        validate(name)


if __name__ == "__main__":
    main()
