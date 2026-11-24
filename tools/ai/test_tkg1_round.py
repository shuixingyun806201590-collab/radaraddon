#!/usr/bin/env python3
"""TKG-1 offline regression (card docs/ai/tasks/2026-11-24-tkg1-tank-gun-first-round.md section 4): the unitary round's
ballistics file must carry its own propellant, or the round never leaves the tank gun (CBC fireShot: speed =
powder + added_charge_power; <= 0 or < minimum_charge_power is a squib; no powder goes into a tank gun).
  - added_charge_power > 0, minimum_charge_power == 0, can_squib == false.
--mutate: each of the three fields deleted (and each set wrong) in a copy must make the check fail.

  python3 tools/ai/test_tkg1_round.py [--mutate]
Prints RESULT pass=N fail=M (and MUTATIONS killed=K/N).
"""
import copy
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
FILE = os.path.join(ROOT, "src/main/resources/data/radaraddon/munition_properties/projectiles/tank_apfsds_round.json")


def problems(d):
    """Empty when the round fires on its own; else what is wrong. Missing fields count as wrong (CBC defaults:
    added_charge_power 0, minimum_charge_power 1, can_squib true)."""
    out = []
    p = d.get("added_charge_power")
    if not isinstance(p, (int, float)) or p <= 0:
        out.append("added_charge_power %r: must be > 0 (the round's own propellant)" % (p,))
    m = d.get("minimum_charge_power")
    if not isinstance(m, (int, float)) or m != 0:
        out.append("minimum_charge_power %r: must be 0" % (m,))
    s = d.get("can_squib")
    if s is not False:
        out.append("can_squib %r: must be false" % (s,))
    return out


def main():
    with open(FILE, encoding="utf-8") as f:
        d = json.load(f)
    ok = fail = 0
    bad = problems(d)
    if bad:
        fail += 1
        print("FAIL tank_apfsds_round.json: " + "; ".join(bad))
    else:
        ok += 1
        print("PASS tank_apfsds_round.json: added_charge_power %s, minimum_charge_power %s, can_squib %s"
              % (d["added_charge_power"], d["minimum_charge_power"], d["can_squib"]))
    print("RESULT pass=%d fail=%d" % (ok, fail))
    if "--mutate" in sys.argv:
        muts = []
        for k in ("added_charge_power", "minimum_charge_power", "can_squib"):
            m = copy.deepcopy(d)
            del m[k]
            muts.append(("delete " + k, m))
        for k, v in (("added_charge_power", 0), ("minimum_charge_power", 1.0), ("can_squib", True)):
            m = copy.deepcopy(d)
            m[k] = v
            muts.append(("%s = %r" % (k, v), m))
        killed = 0
        for name, m in muts:
            k = bool(problems(m))
            killed += k
            print(("killed  " if k else "SURVIVED ") + name)
        print("MUTATIONS killed=%d/%d" % (killed, len(muts)))
        if killed != len(muts):
            fail += 1
    return 1 if fail else 0


if __name__ == "__main__":
    sys.exit(main())
