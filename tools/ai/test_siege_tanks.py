#!/usr/bin/env python3
"""PL-016 S5 offline checks: compiles the pure city core (campaign/city), the siege rules (campaign/siege) and the offline city
scenes (tools/ai/city-tests) with the siege checks (tools/ai/siege-tests), then runs SiegeTankChecks: the S3 <-> S5 board (queue,
30 s drop, stale towns), the cap of 5 defending tanks over every town, the sectors they hold and where they come in on every
offline town, and how a defender is told from a node tank. Standard library only.
Usage: python tools/ai/test_siege_tanks.py"""
import pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/campaign"


PLAN = SRC / "siege/SiegeTankPlan.java"
SPOT = SRC / "siege/SiegeSpotCheck.java"
# each must break the checks (the anchor appears exactly once in SiegeTankPlan)
MUTANTS = [
    ("no cap (every order filled in full)", "return Math.max(0, Math.min(requested, cap - Math.max(0, live)));", "return Math.max(0, requested);"),
    ("defenders grouped by their owner node (the node rule would send them to the node)", "if (!siegeGroup(group)) return node;", "if (true) return node;"),
    ("ways in ignore the players", "if (holder[i] != SiegeCapture.FOE || nearest(sx[i], sz[i], px, pz, np) < gap) continue;",
     "if (holder[i] != SiegeCapture.FOE) continue;"),
    ("roofs pass as ground (user 11-06: hulls on roofs and in houses)", "if (!solidBelow[i]) return ROOF;", "", None),
    ("cells outside the town pass (user 11-06: hulls on the beach by the spawn)", "if (sector < 0) return OUTSIDE;", "", None),
    ("a defender anywhere counts as in town (no re-anchor after a reload)", "return sector >= 0 || fromCentre <= radius + (real ? REAL_SLACK : VIRTUAL_SLACK);", "return true;", None),
    ("the garrison piles into one sector", "if (best < 0 || better(i, best, have, kinds, reach)) best = i;", "if (best < 0) best = i;"),
]


def run(override=None, quiet=False, target=None):
    out = pathlib.Path(tempfile.mkdtemp(prefix="siege-tanks-"))
    try:
        files = list((SRC / "city").glob("*.java")) + list((SRC / "rail").glob("*.java")) + list((SRC / "siege").glob("*.java")) \
            + list((ROOT / "tools/ai/city-tests").glob("*.java")) + list((ROOT / "tools/ai/siege-tests").glob("*.java"))
        if override:
            files = [override if f.resolve() == (target or PLAN).resolve() else f for f in files]
        sources = sorted(str(p) for p in files)
        javac = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), *sources], capture_output=True, text=True)
        if javac.returncode != 0:
            sys.stdout.write(javac.stdout + javac.stderr)
            return 1
        cp = str(out) + (";" if sys.platform == "win32" else ":") + str(ROOT / "src/main/resources")
        r = subprocess.run(["java", "-Djava.awt.headless=true", "-cp", cp, "SiegeTankChecks"], cwd=str(ROOT), capture_output=quiet, text=True)
        return r.returncode
    finally:
        shutil.rmtree(out, ignore_errors=True)


def main() -> int:
    rc = run()
    if rc != 0 or "--no-mutants" in sys.argv:
        return rc
    caught = 0
    for mut in MUTANTS:
        name, old, new = mut[:3]
        target = SPOT if len(mut) > 3 else PLAN
        text = target.read_text(encoding="utf-8")
        if text.count(old) != 1:
            print(f"MUTANT {name}: anchor found {text.count(old)} times")
            continue
        with tempfile.TemporaryDirectory(prefix="siege-tanks-mut-") as d:
            f = pathlib.Path(d) / target.name
            f.write_text(text.replace(old, new), encoding="utf-8")
            bad = run(f, quiet=True, target=target) != 0
        caught += bad
        print(f"MUTANT {name}: {'caught' if bad else 'NOT CAUGHT'}")
    print(f"mutants caught {caught}/{len(MUTANTS)}")
    return 0 if caught == len(MUTANTS) else 1


if __name__ == "__main__":
    sys.exit(main())
