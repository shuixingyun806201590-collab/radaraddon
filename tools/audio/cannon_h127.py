"""Reproduce the four 12.7 mm aircraft gun perspectives using only the supplied effects.

python -B tools/audio/cannon_h127.py PS.zip SQ.zip [--write]
The same archive hashes, Python/NumPy and FFmpeg setup as cannon_bursts.py apply.
"""
import argparse
import hashlib
from pathlib import Path
from zipfile import ZipFile

import numpy as np

from cannon20 import ARCHIVES, RATE, SQ, decode, samples
from cannon_bursts import (CASE, LINKS, OUT, VIEWS, add, band, cut, encode, excerpt,
                           fighter, master, rms, source_reader, taper, texture, unit)

ROOT = SQ + "Vehicles/Emplaced50cal/Sounds/Fire/"
EXT = ROOT + "3p/AUTO/Default/"
D = SQ + "Vehicles/Emplaced_Dshk/Sounds/Fire/"
# Independent close, cabin, intermediate and distant reports, variants and leading trims in ms.
SHOTS = ((ROOT + "1p/AUTO/Default/New/m2_fire_loop_initial_1p_new_", 19, 9),
         (EXT + "Initial/m2_fire_loop_initial_3p_default_", 19, 11),
         (EXT + "Mid/m2_fire_loop_mid_3p_default_", 17, 1),
         (EXT + "Far/m2_fire_loop_far_3p_default_", 14, 12))
FRAME = ROOT + "Vehicle/1p/m2_fire_loop_vehicle_1p_"
HISS = D + "3p/Default/Initial/dshk_fire_3p_initial_close_"
CLOSE = D + "3p/Default/Mech/dshk_fire_3p_mech_close_"
SPEED = 20
REPORTS = 56
SAMPLES = REPORTS * RATE // SPEED
LOW, HIGH = (118, 94, 90, 85), (10000, 16000, 8200, 4300)


def loop(read, i):
    # One discrete impulse each 50 ms. No motor, no paired cadence, no repeated single waveform.
    name, n, trim = SHOTS[i]
    rng = np.random.default_rng(12720+i)
    body, edge, links = (np.zeros(SAMPLES) for _ in range(3))
    takes = np.concatenate([rng.permutation(n)+1 for _ in range(REPORTS//n+1)])
    for j in range(REPORTS):
        pos = j*RATE//SPEED + rng.integers(-30, 31)
        weight = rng.uniform(.88, 1.10)
        velocity = rng.uniform(1.03, 1.11)
        def overlay(target, source, delay, offset, length, tail):
            k = samples(length)
            piece = taper(excerpt(source, offset, k, velocity), .35, tail)
            idx = (np.arange(k) + pos + samples(delay)) % SAMPLES
            target[idx] += weight*unit(piece)
        source = read(name + f"{takes[j]:02}")
        overlay(body, source, 0, trim, (57, 52, 63, 71)[i], (32,28,32,38)[i])
        if i < 2:
            snap = read((FRAME if i == 0 else HISS) + f"{rng.integers(1, 17):02}")
            link = read((LINKS if i == 0 else CLOSE) + f"{rng.integers(1, 16):02}")
            overlay(edge, snap, 1.4, 11 if i == 0 else 0, 37, 19)
            overlay(links, link, rng.uniform(13,17), 1, 34, 17)
        else:
            overlay(edge, source, 1.1, trim, 31, 18)

    # Keep the sharp muzzle crack separated from bolt return. The continuous reflection track
    # comes from the aircraft recording for this listener distance, folded across the lap.
    report = .65*unit(band(body, LOW[i], 1320)) + .89*unit(band(body, 910, HIGH[i]))
    report += (.50, .59, .39, .28)[i]*unit(band(edge, 1750, HIGH[i]))
    report += (.90, .28, 0, 0)[i]*unit(band(links, 800, HIGH[i]))
    f = np.arange(SAMPLES)*SPEED/RATE % 1
    report *= np.interp(f, (0,.16,.32,.68,.9,1), (1,1.10,.95,.71,.40,1))
    air = texture(fighter(read,i), 160, SAMPLES, 1.04)
    report += (.12,.22,.39,.56)[i]*unit(band(air, 146, HIGH[i]))
    return band(report, LOW[i], HIGH[i])


def start(read, i):
    name, _, trim = SHOTS[i]
    span = 115
    clips = [(0,1,cut(read(name+"02"),trim,83,1.08)),
             (50,.47,cut(read(name+"10"),trim,63,1.04)),
             (1,.23,cut(fighter(read,i),0,span,1.06))]
    if i < 2:
        clips.append((1,.58,cut(read((FRAME if i==0 else HISS)+"13"),11 if i==0 else 0,43,1.07)))
        clips.append((14,.74 if i==0 else .26,cut(read((LINKS if i==0 else CLOSE)+"11"),1,43)))
    return taper(band(add(span,*clips),LOW[i],HIGH[i]),.22,28)


def end(read, i):
    name = SHOTS[i][0]
    span = (546,882,1065,1460)[i]
    tail = cut(read(name+"tail_01"),(39,63,42,32)[i],span,1.061,3,.40)
    air = cut(fighter(read,i),3525,span,1.06,5,.35)
    clips = [(0,.81,tail),(0,.18 if i==0 else .37,air)]
    if i < 2:
        latch = read(LINKS+"tail" if i==0 else CLOSE+"tail_01")
        clips.append((6,.84 if i==0 else .34,cut(latch,2,482,1.11)))
        if i==0:
            clips.append((64,.33,cut(read(CASE+"03"),15,span-64,1.04)))
    return taper(band(add(span,*clips),LOW[i],HIGH[i]),1.7,74)


def recipes(ps,sq):
    read=source_reader(ps,sq)
    for i, view in enumerate(VIEWS):
        for event, recipe in (("start",start),("loop",loop),("end",end)):
            yield f"h127/{view}_{event}",encode(master(recipe(read,i),event),event=="loop")


def verify(name, data):
    fmt = data.index(b"\x01vorbis")+11
    assert data[fmt] == 1 and int.from_bytes(data[fmt+1:fmt+5],"little")==RATE
    x = decode(data)
    peak = np.max(abs(x))
    assert .60 < peak < .87 and np.all(np.isfinite(x))
    extra = ""
    if name.endswith("_loop"):
        jump=abs(x[-1]-x[0])
        energy=abs(np.fft.rfft(x*x))
        assert len(x)==SAMPLES and jump<.012 and .13<rms(x)<.17
        assert energy[REPORTS] > energy[0]*.15
        extra=f" {REPORTS} rounds at 1200 RPM, boundary={jump:.5f}"
    elif name.endswith("_start"):
        assert .14<rms(x[:samples(100)])<.185
    else:
        assert max(abs(x[-58:])) < .005
    print(f"{name:18} {len(x)/RATE:.3f}s peak={peak:.3f} rms={rms(x):.3f}{extra}")


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("zips",nargs=2,type=Path)
    parser.add_argument("--write",action="store_true")
    args=parser.parse_args()
    for path, digest in zip(args.zips,ARCHIVES):
        with path.open("rb") as f:
            if hashlib.file_digest(f,"sha256").hexdigest()!=digest:
                raise ValueError("Wrong source archive or order")
    if args.write:
        with ZipFile(args.zips[0]) as ps, ZipFile(args.zips[1]) as sq:
            bank=dict(recipes(ps,sq))
        assert len(bank)==12
        for name,data in bank.items():
            verify(name,data)
        (OUT/"h127").mkdir(exist_ok=True,parents=True)
        for name,data in bank.items():
            (OUT/(name+".ogg")).write_bytes(data)
    else:
        for view in VIEWS:
            for event in ("start","loop","end"):
                name=f"h127/{view}_{event}"
                verify(name,(OUT/(name+".ogg")).read_bytes())


if __name__=="__main__":
    main()
