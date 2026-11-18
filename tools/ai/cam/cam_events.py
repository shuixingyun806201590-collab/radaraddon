#!/usr/bin/env python3
"""CAM-1b review 8.4: stall / dead-stop numbers from the container probe (cam-jitter.csv, -Dcam.test=events).

  python tools/ai/cam/cam_events.py <cam-jitter.csv> [--accept]

J10 (phase 20): every render-frame gap > 0.2 s is a stall; reports the largest horizontal |pivot - hull centre| in the 2 s after
it (high: a stall threw the pivot ahead); the injected ones are 0.3 / 0.5 s plus a frame, others are the game's own. J11 (phase 21): a dead stop = the hull's speed (over 0.1 s) falling from > 3 m/s to
< 0.5 m/s; reports the largest overshoot past the hull along the motion before the stop, and the largest swing back behind it, in
the 2 s after it (medium); the speed given is the largest in the second before. Baseline: the same deviation in J10 away from stalls.
--accept: exit 1 unless every stall <= 0.3 m and every overshoot <= 0.3 m (review 8.4).
"""
import csv
import math
import sys

# the pivot is held within MAX_LEAD 0.3 of the eased hull centre at ComputeCameraAngles; the probe measures the raw centre at
# AFTER_SKY: the same at a steady hull, a millimetre apart at most
TOL = 0.002


def rows(path):
    with open(path, newline="") as f:
        for r in csv.DictReader(f):
            try:
                yield {"ph": int(r["phase"]), "t": int(r["nanos"]) / 1e9, "px": float(r["pivx"]), "pz": float(r["pivz"]),
                       "hx": float(r["hullx"]), "hz": float(r["hullz"])}
            except (KeyError, ValueError):
                continue


def main():
    path = sys.argv[1]
    data = [r for r in rows(path) if not any(math.isnan(r[k]) for k in ("px", "pz", "hx", "hz"))]
    j10 = [r for r in data if r["ph"] == 20]
    j11 = [r for r in data if r["ph"] == 21]
    ok = True
    out = []
    if j10:
        t0 = j10[0]["t"]
        stalls = [i for i in range(1, len(j10)) if j10[i]["t"] - j10[i - 1]["t"] > 0.2]
        first = j10[stalls[0]]["t"] if stalls else j10[-1]["t"]
        # baseline: from 1 s into the phase, away from any stall (2 s after each)
        quiet = [r for r in j10 if r["t"] >= t0 + 1 and not any(0 <= r["t"] - j10[i]["t"] <= 2 for i in stalls)]
        base = max((math.hypot(r["px"] - r["hx"], r["pz"] - r["hz"]) for r in quiet), default=float("nan"))
        out.append("J10 baseline (10 m/s, away from stalls): largest |pivot - hull| %.3f m" % base)
        for i in stalls:
            gap = j10[i]["t"] - j10[i - 1]["t"]
            win = [r for r in j10[i:] if r["t"] <= j10[i]["t"] + 2]
            dev = max(math.hypot(r["px"] - r["hx"], r["pz"] - r["hz"]) for r in win)
            out.append("J10 stall %.2f s: largest |pivot - hull| in the 2 s after %.4f m" % (gap, dev))
            ok &= dev <= 0.3 + TOL
        if not stalls:
            out.append("J10: no stall found (frame gap > 0.2 s)")
            ok = False
    if j11:
        def speed(i):
            k = i
            while k > 0 and j11[i]["t"] - j11[k]["t"] < 0.1:
                k -= 1
            dt = j11[i]["t"] - j11[k]["t"]
            return (0, 0, 0) if dt <= 0 else (math.hypot(j11[i]["hx"] - j11[k]["hx"], j11[i]["hz"] - j11[k]["hz"]) / dt,
                                              (j11[i]["hx"] - j11[k]["hx"]) / dt, (j11[i]["hz"] - j11[k]["hz"]) / dt)
        sp = [speed(i) for i in range(len(j11))]
        stops, moving, dirn = [], None, None
        for i, (v, vx, vz) in enumerate(sp):
            if v > 3:
                moving, dirn = i, (vx / v, vz / v)
            elif v < 0.5 and moving is not None:
                peak = max(sp[k][0] for k in range(len(sp)) if j11[i]["t"] - 1 <= j11[k]["t"] <= j11[i]["t"])
                stops.append((i, dirn, peak))
                moving = None
        for i, (ux, uz), v0 in stops:
            win = [r for r in j11[i:] if r["t"] <= j11[i]["t"] + 2]
            along = [(r["px"] - r["hx"]) * ux + (r["pz"] - r["hz"]) * uz for r in win]
            over, back = max(max(along), 0), max(-min(along), 0)
            out.append("J11 dead stop from %.1f m/s (drawn): overshoot past the hull %.4f m, swing back %.3f m (2 s after)" % (v0, over, back))
            ok &= over <= 0.3 + TOL
        if not stops:
            out.append("J11: no dead stop found")
            ok = False
    print("\n".join(out))
    if "--accept" in sys.argv:
        print("ACCEPT review 8.4 (stall <= 0.3 m, overshoot <= 0.3 m):", "PASS" if ok else "FAIL")
        sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
