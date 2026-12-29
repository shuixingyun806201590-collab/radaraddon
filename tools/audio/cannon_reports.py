"""Single-barrel report layers, rendered entirely from supplied effects.

python -B tools/audio/cannon_reports.py PS.zip SQ.zip --write
Python 3.11+, NumPy, FFmpeg with libvorbis (PATH or imageio-ffmpeg).
Without --write, compare the installed files to a reproducible rebuild.
"""
import argparse
from concurrent.futures import ThreadPoolExecutor
from functools import lru_cache
import hashlib
from pathlib import Path
from zipfile import ZipFile

import numpy as np

from cannon20 import ARCHIVES, ASSETS, AXIS, FIRE, RATE, SQ, decode, ffmpeg, samples
from cannon30 import ATTACK, CANNON, CLOSURE
from cannon40 import CASE, UK
from cannon5775 import FEED, LOAD

OUT = ASSETS / "sounds/cannon_mix"
LAYERS = ("cab", "near", "mid", "far")
# Natural tails, in seconds. Silence at the end of a take is discarded.
LIMITS = {20: (1.12, 1.90, 2.16, 2.55), 30: (1.48, 2.65, 2.94, 3.13),
          40: (1.89, 3.02, 3.26, 3.56), 57: (2.05, 3.42, 3.58, 3.85),
          75: (2.52, 3.86, 4.25, 5.15)}

# All names below are original paths relative to the two effects archives.
LIGHT = AXIS + "Cannons_sound/KwK30/"
MEDIUM = SQ + "Vehicles/BTR80/Sounds/Fire/2A72/Fire/"
SMALL = SQ + "Vehicles/BTR80/Sounds/Fire/KPVT/Fire/"
FORE = SQ + "Vehicles/BFV/Sounds/Weapons/Cannon/"
FORTY = UK + "QF_2pounder/"
LARGE = UK + "6_pounder/Fire/"
HEAVY = AXIS + "Cannons_sound/75mm_cannon/Fire/"
DEEP = AXIS + "Cannons_sound/88mm_cannon/Fire/"
PUNCH = AXIS + "Panzer_IV_G/Sound/Fire/Cannon/INT/Punch/Panzer_IV_cannon_punch_01"
SPACE = FORTY + "EXT/Echo/QF_2pounder_EXT_close_echo_"
EXTERIOR = AXIS + "Cannons_sound/50mm_cannon/Fire/EXT/att/Far/50mm_cannon_far-att_"


def rms(x):
    return float(np.sqrt(np.mean(x*x)))


def peak(x):
    return float(np.max(np.abs(x)))


def power_reference(x):
    # Normalise layers on their strongest short passage, not one anomalous sample.
    width = min(samples(55), len(x))
    cumulative = np.cumsum(np.r_[0., x*x])
    return float(np.sqrt(np.max(cumulative[width:] - cumulative[:-width]) / width))


def sources(ps, sq):
    @lru_cache(maxsize=112)
    def take(name, lo, hi):
        archive = sq if name.startswith(SQ) else ps
        filters = f"highpass=f={lo}:p=2"
        if hi:
            filters += f",lowpass=f={hi}:p=2"
        return decode(archive.read(name + ".ogg"), filters)
    return take


def arrange(take, caliber, perspective, i):
    # Gains are relative short-term RMS. Delays and trims are in milliseconds.
    n = i+1
    alt = (3, 1, 2)[i]
    other = (2, 3, 1)[i]
    layers = []

    def add(prefix, index, weight, delay=0, *, start=0, duration=None, hp=32, lp=0, ramp=.35):
        clip = take(prefix if index is None else prefix + f"{index:02}", hp, lp)
        end = samples(start+duration) if duration is not None else None
        x = clip[samples(start):end].copy()
        assert len(x) > samples(12) and peak(x) > 1e-5
        rise = min(samples(ramp), len(x)//3)
        release = min(samples(45), len(x)//6)
        x[:rise] *= np.linspace(0., 1., rise)
        x[-release:] *= np.linspace(1., 0., release)**2
        layers.append((samples(delay), x * (weight/power_reference(x))))

    def case(ms, weight):
        add(CASE, n+{20: 0, 30: 3, 40: 7, 57: 11, 75: 15}[caliber],
            weight, ms + (0, 14, 8)[i], hp=365, lp=9600)

    def lock(ms, weight):
        add(CLOSURE, None, weight, ms, start=(647, 2360, 2396)[i],
            duration=(444, 522, 436)[i], hp=115, lp=8000, ramp=4)

    if caliber == 20:
        if perspective == "cab":
            add(ATTACK, (2, 5, 9)[i], .74, hp=64)
            add(LIGHT+"INT/KwK30_body_INT_single_", 1, .37, (3, 7, 5)[i], hp=60, lp=4800)
            add(FIRE+"1p/Initial/zu23_fire_initial_1p_", (4, 9, 14)[i], .51, hp=215)
            add(FIRE+"Overheat/Mech/zu23_fire_mech_1p_", (3, 6, 8)[i], .22, 32, hp=380)
            add(SMALL+"1p/Initial/kpvt_fire_1p_initial_tail_", 1, .11, 72, hp=114, ramp=13)
            case(77, .071)
        elif perspective == "near":
            add(LIGHT+"EXT/Body/KwK30_body_EXT_single_", n, 1., hp=47)
            add(SMALL+"3p/Default/Initial_Close/kpvt_fire_3p_initial_close_", (2, 7, 11)[i], .46, 1, hp=70)
            add(SMALL+"3p/Default/Initial_Close/kpvt_fire_3p_initial_close_tail_", alt, .15, 58, hp=63, ramp=14)
            add(FIRE+"Echo/Close/zu23_fire_echo_close_", n, .066, 20, hp=75, ramp=23)
        elif perspective == "mid":
            add(LIGHT+"EXT/att/Mid/KwK30_mid-att_single_", n, 1., hp=46)
            add(FIRE+"3p/Mid/zu23_fire_initial_mid_", (1, 7, 14)[i], .53, 2, hp=85)
            add(LIGHT+"EXT/att/Mid/KwK30_single_mid-att_", alt, .33, 8, start=21, hp=61)
            add(FIRE+"Echo/Mid/zu23_fire_echo_mid_", (1, 4, 6)[i], .072, 12, hp=60, ramp=27)
        else:
            add(LIGHT+"EXT/att/Far/KwK30_far-att-single_", n, 1., hp=36)
            add(LIGHT+"EXT/att/Far/KwK30_single_far-att_", other, .51, (8, 6, 14)[i], hp=35)
            add(FORE+"3p/Far/bradley_25mm_far_", n+3, .39, 4, hp=46)
            add(FIRE+"3p/Far/zu23_fire_initial_far_tail_", 1, .067, 53, hp=60, ramp=36)
    elif caliber == 30:
        if perspective == "cab":
            add(MEDIUM+"1p/Initial/2A72_fire_1p_initial_", (1, 5, 8)[i], 1., hp=44)
            add(CANNON+"1p/Initial/warrior_30mm_initial_1p_", (2, 5, 9)[i], .44,
                1, start=11, hp=85, lp=6400)
            add(MEDIUM+"Single/1p/Initial/2A72_fire_1p_semi_initial_", 1, .45,
                (4, 8, 6)[i], lp=3950)
            add(FEED, None, .135, 88, start=(335, 737, 946)[i], duration=265, hp=220, ramp=3)
            case(126, .100)
        elif perspective == "near":
            add(MEDIUM+"Single/3p/Initial/2A72_fire_3p_semi_initial_", (1, 4, 7)[i], .98, hp=41)
            add(CANNON+"InitialClose/warrior_30mm_initial_close_", alt, .51, start=15, hp=78)
            add(MEDIUM+"3p/Initial/2A72_fire_3p_initial_", n+4, .29, 1, hp=272)
            add(MEDIUM+"3p/Echo/Close/2A72_fire_3p_echo_close_", n, .046, 6, hp=58)
        elif perspective == "mid":
            add(MEDIUM+"Single/3p/Mid/2A72_fire_3p_semi_mid_", (2, 5, 8)[i], 1., hp=35)
            add(CANNON+"Mid/warrior_30mm_initial_mid_", n, .47, 3, start=7)
            add(MEDIUM+"3p/Mid/2A72_fire_3p_mid_", n+3, .33, 2, hp=104)
            add(MEDIUM+"3p/Echo/Mid/2A72_fire_3p_echo_mid_", n, .046, 4, hp=50)
        else:
            add(MEDIUM+"Single/3p/Far/2A72_fire_3p_semi_far_", (1, 4, 7)[i], .94)
            add(CANNON+"Far/warrior_30mm_initial_far_", (3, 5, 8)[i], .61, 6, start=6)
            add(MEDIUM+"3p/Far/2A72_fire_3p_far_", alt, .35, hp=93)
            add(MEDIUM+"3p/Far/2A72_fire_3p_far_tail_", 1, .084, 42, hp=49, ramp=36)
    elif caliber == 40:
        if perspective == "cab":
            add(FORTY+"INT/Body/QF_2pounder_body_", n, 1., hp=39, lp=7800)
            add(PUNCH, None, .56, (1, 5, 4)[i], hp=36)
            add(ATTACK, n+4, .41, hp=255)
            lock(118, .16)
            case(249, .104)
        elif perspective == "near":
            add(FORTY+"EXT/Close/QF_2pounder_EXT_close_", n, 1., start=10, hp=34)
            add(CANNON+"InitialClose/warrior_30mm_initial_close_", n+1, .57, start=18, hp=188)
            add(SPACE, alt, .14, 21, hp=68, ramp=26)
        elif perspective == "mid":
            add(FORTY+"EXT/Mid/QF_2pounder_EXT_mid_", n, 1., hp=30)
            add(CANNON+"Mid/warrior_30mm_initial_mid_", n+1, .49, 2, start=7, hp=105)
            add(SPACE, n, .157, 32, hp=48, ramp=32)
        else:
            # The archive contains a single distant take for this size.
            # Build independent fronts with separate neighbouring distant takes.
            add(EXTERIOR, n, .91, hp=29)
            add(FORTY+"EXT/Far/QF_2pounder_EXT_far_", 1, .51, (6, 17, 11)[i], hp=27)
            add(FORTY+"EXT/Mid/QF_2pounder_EXT_mid_", alt, .23, 17, hp=32, lp=815)
            add(SPACE, other, .113, 37, hp=47, ramp=33)
    elif caliber == 57:
        if perspective == "cab":
            add(LARGE+"INT/Body/6_pounder_cannon_body_INT_", n, .59, start=157, hp=64, lp=7500)
            add(LARGE+"EXT/Body/6_pounder_cannon_body_EXT_", alt, .85, hp=30, lp=2800)
            add(PUNCH, None, .39, 2)
            lock(154, .174)
            case(315, .102)
        elif perspective == "near":
            add(LARGE+"EXT/Body/6_pounder_cannon_body_EXT_", n, 1., hp=29)
            add(HEAVY+"1p/Body/75mm_cannon_body_1p_", other, .43, 2, hp=194)
            add(SPACE, other, .162, 34, hp=45, ramp=37)
        elif perspective == "mid":
            add(LARGE+"EXT/att/Mid/6_pounder_cannon_mid-att_", n, 1., hp=29)
            add(EXTERIOR, alt, .42, 2, hp=93)
            add(FORTY+"EXT/Mid/QF_2pounder_EXT_mid_", other, .26, 9, hp=50)
            add(SPACE, n, .146, 48, hp=37, ramp=54)
        else:
            add(LARGE+"EXT/att/Far/6_pounder_cannon_far-att_", n, 1., hp=26)
            add(EXTERIOR, other, .52, 5, hp=62)
            add(HEAVY+"EXT/att/Far/75mm_cannon_far-att_", alt, .22, 23, hp=31, lp=937)
            add(SPACE, alt, .091, 49, hp=42, ramp=48)
    else:
        if perspective == "cab":
            add(HEAVY+"INT/Body/75mm_cannon_body_INT_", n, .61, hp=46, lp=6200)
            add(HEAVY+"1p/Body/75mm_cannon_body_1p_", alt, 1., hp=27, lp=7950)
            add(DEEP+"1p/Body/88mm_cannon_body_1p_", n, .36, 9, start=44, hp=24, lp=840)
            add(LOAD, None, .16, 245, start=(4258, 4731, 4150)[i], duration=458, hp=131, ramp=5)
            lock(421, .133)
            case(545, .098)
        elif perspective == "near":
            add(HEAVY+"EXT/Body/75mm_cannon_body_EXT_", n, 1., hp=25)
            add(DEEP+"EXT/Body/88mm_cannon_body_EXT_", other, .55, 13, start=44, hp=26, lp=650)
            add(SPACE, n, .188, 43, hp=34, ramp=43)
        elif perspective == "mid":
            add(HEAVY+"EXT/att/Mid/75mm_cannon_mid-att_", n, 1., hp=25)
            add(DEEP+"EXT/att/Mid/88mm_cannon_mid-att_", other, .52, 14, hp=22, lp=1150)
            add(SPACE, other, .138, 64, hp=37, ramp=49)
        else:
            add(HEAVY+"EXT/att/Far/75mm_cannon_far-att_", n, 1., hp=22)
            add(DEEP+"EXT/att/Far/88mm_cannon_far-att_", other, .48, 23, hp=22, lp=1070)
            add(SPACE, alt, .112, 64, hp=35, ramp=48)

    length = min(max(t+len(x) for t,x in layers), int(RATE*LIMITS[caliber][LAYERS.index(perspective)]))
    combined = np.zeros(length)
    for delay,x in layers:
        size = min(len(x), length-delay)
        combined[delay:delay+size] += x[:size]
    return combined


def balance(x, caliber, perspective):
    index = LAYERS.index(perspective)
    # Gently shape recorded pressure and air loss. At high cyclic rates the early
    # reflections retire sooner to leave room for the following report.
    turnover = {20: 150, 30: 132, 40: 116, 57: 97, 75: 83}[caliber]
    lift = {20:.75, 30:1.15, 40:1.25, 57:1.85, 75:2.65}[caliber]
    cutoff = (10700,14900,6820,3540)[index]
    filters = f"bass=g={lift}:f={turnover}:w=0.75,lowpass=f={cutoff}:p=2"
    raw = ffmpeg(x.astype("<f4").tobytes(), "-f","f32le","-ar",str(RATE),"-ac","1",
                 "-i","pipe:0","-af",filters,"-f","f32le")
    x = np.frombuffer(raw, dtype="<f4").astype(float)
    t = np.arange(len(x))/RATE
    if caliber <= 30:
        hold = .084 if caliber==20 else .132
        db = (6, 5, 4, 3)[index] * (1 if caliber==20 else .77)
        x *= 10**(-db/20 * (1-np.exp(-np.maximum(t-hold,0)/.13)))
    # Tail fades begin well past the direct impact.
    seconds = len(x)/RATE
    x *= np.cos(np.clip((t/seconds-.71)/.29, 0, 1)*np.pi/2)**2
    x[:samples(.48)] *= np.linspace(0,1,samples(.48))
    target = {20:.151, 30:.158, 40:.173, 57:.182, 75:.188}[caliber]
    x *= target/rms(x[:samples(100)])

    # Local gain rides on the actual transient. No clipping, saturation or
    # generated sound. The slow release retains detail in the recording.
    early = int(np.argmax(abs(x[:samples(86)])))
    if abs(x[early]) < .69:
        x *= 1+(.715/abs(x[early])-1)*np.exp(-.5*((t-t[early])/.0038)**2)
    block = samples(1)
    peaks = np.max(abs(np.pad(x,(0,-len(x)%block)).reshape(-1,block)),axis=1)
    gain = np.minimum(1.,.733/np.maximum(peaks,1e-12))
    for j in range(len(gain)-2,-1,-1):
        gain[j] = min(gain[j], gain[j+1]*1.10)
    for j in range(1,len(gain)):
        gain[j] = min(gain[j], gain[j-1]*1.017)
    x *= np.interp(np.arange(len(x)), block*(np.arange(len(gain))+.5), gain)
    x *= np.clip(target/rms(x[:samples(100)]), .705/peak(x), .772/peak(x))
    return x


def encode(x):
    return ffmpeg(x.astype("<f4").tobytes(), "-f","f32le","-ar",str(RATE),"-ac","1",
                  "-i","pipe:0","-map_metadata","-1","-c:a","libvorbis","-q:a","6",
                  "-fflags","+bitexact","-flags:a","+bitexact","-f","ogg")


def render(take, key):
    caliber, perspective, i = key
    x = balance(arrange(take, *key), caliber, perspective)
    for _ in range(3):
        data = encode(x)
        decoded = decode(data)
        level, power = peak(decoded), rms(decoded[:samples(100)])
        if .626 <= level <= .847 and .134 <= power <= .205:
            break
        x *= np.clip(.17/power, .65/level,.819/level)
    return data, decoded


def name(key):
    caliber, perspective, i = key
    return f"s{caliber}/{perspective}_{i+1}.ogg"


def check(key, data, x):
    pos = data.index(b"\x01vorbis")+11
    assert data[pos] == 1 and int.from_bytes(data[pos+1:pos+5], "little") == RATE
    assert np.all(np.isfinite(x))
    top = peak(x)
    first = rms(x[:samples(100)])
    onset = np.argmax(abs(x)>.035)*1000/RATE
    end = peak(x[-samples(5):])
    assert .60 <= top <= .87 and .13 <= first <= .21, (name(key), top, first)
    assert onset < 26 and end < .004, (name(key),onset,end)
    return (len(x)/RATE,top,first,onset,end)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archives", nargs=2, type=Path)
    parser.add_argument("--write", action="store_true")
    args = parser.parse_args()
    for i,(path,expected) in enumerate(zip(args.archives, ARCHIVES)):
        with path.open("rb") as f:
            if hashlib.file_digest(f, "sha256").hexdigest() != expected:
                raise ValueError(f"Source archive {i+1} differs from the supplied archive")
    keys = [(k,p,i) for k in LIMITS for p in LAYERS for i in range(3)]
    with ZipFile(args.archives[0]) as ps, ZipFile(args.archives[1]) as sq:
        take = sources(ps,sq)
        with ThreadPoolExecutor(max_workers=4) as pool:
            results = list(pool.map(lambda key:render(take,key), keys))
    assert len({hashlib.sha256(data).digest() for data,x in results}) == len(keys)
    for key, (data,x) in zip(keys, results):
        stats = check(key, data, x)
        print(f"{name(key):19s} {stats[0]:.2f}s pk={stats[1]:.3f} rms100={stats[2]:.3f} onset={stats[3]:.1f}ms")
    for key, (data,x) in zip(keys,results):
        dest = OUT/name(key)
        if args.write:
            dest.parent.mkdir(parents=True,exist_ok=True)
            dest.write_bytes(data)
        assert dest.read_bytes() == data, f"Mismatch in {name(key)}"


if __name__ == "__main__":
    main()
