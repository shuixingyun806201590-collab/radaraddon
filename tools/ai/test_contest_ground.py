#!/usr/bin/env python3
"""CZ-G offline checks (docs/ai/tasks/2026-11-15-czg-contest-ground.md): compiles the stronghold ground counterattack rules
(campaign/contest: ContestGroundPlan, ContestGroundState - pure Java) with tools/ai/contest-tests, runs ContestGroundChecks, then
re-runs it against mutants (each must fail). Standard library only.
Usage: python tools/ai/test_contest_ground.py [--no-mutants]"""
import pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
PKG = ROOT / "src/main/java/com/yourname/radaraddon/campaign/contest"
FILES = ["ContestGroundPlan.java", "ContestGroundState.java"]
CHECKS = ROOT / "tools/ai/contest-tests/ContestGroundChecks.java"

# (file, old text, new text, a check that must fail)
MUTANTS = [
    ("ContestGroundPlan.java", "TANKS = {1, 2, 2, 3, 3}", "TANKS = {1, 1, 1, 1, 1}", "caps_tanks"),
    ("ContestGroundPlan.java", "SQUADS = {1, 1, 2, 2, 3}", "SQUADS = {1, 1, 1, 1, 1}", "caps_squads"),
    ("ContestGroundPlan.java", "(failures > 0 ? 1 : 0)", "0", "caps_failed_side"),
    ("ContestGroundPlan.java", "TANK_CD - (long) CD_STEP * (wave(wave) - 1)", "TANK_CD", "cooldown_tank_steps"),
    ("ContestGroundPlan.java", "(fast ? Math.max(FAST_MIN, sec / FAST_DIV) : sec)", "sec", "cooldown_fast"),
    ("ContestGroundPlan.java", "GROUP_BASE = 3000", "GROUP_BASE = 2000", "keys_groups"),
    ("ContestGroundPlan.java", "KEY_BASE = 20000", "KEY_BASE = 100", "keys_platoons"),
    ("ContestGroundPlan.java", "SOLDIER_BASE = 1000", "SOLDIER_BASE = 10", "keys_soldiers"),
    ("ContestGroundPlan.java", "return Math.hypot(x[0] - nodeX, z[0] - nodeZ) <= Math.hypot(x[n - 1] - nodeX, z[n - 1] - nodeZ);",
     "return true;", "road_orientation"),
    ("ContestGroundPlan.java", "TANK_PLAYER_GAP = 250", "TANK_PLAYER_GAP = 0", "tank_spot_player_gap"),
    ("ContestGroundPlan.java", "if (len < TANK_ROAD_MIN) return -1;", "", "tank_spot_too_short"),
    ("ContestGroundPlan.java", "int i = at(s, start - c * SQUAD_STEP);", "int i = at(s, SQUAD_ROAD_MIN + c * SQUAD_STEP);", "squad_spots_far_to_near"),
    ("ContestGroundPlan.java", "Math.hypot(px[best] - oldX, pz[best] - oldZ) <= RETARGET", "true", "goal_retargets"),
    ("ContestGroundPlan.java", "Math.floorMod(wave * 7 + sent, roads)", "0", "pick_road"),
    ("ContestGroundState.java", "        squads.clear();\n", "", "state_new_wave"),
    ("ContestGroundState.java", "        lastTanks = -1;\n", "", "state_new_wave"),
]


def run(src_dir: pathlib.Path, quiet: bool):
    out = pathlib.Path(tempfile.mkdtemp(prefix="contest-"))
    try:
        sources = [str(src_dir / f) for f in FILES] + [str(CHECKS)]
        j = subprocess.run(["javac", "-encoding", "UTF-8", "-nowarn", "-d", str(out), *sources], capture_output=True, text=True)
        if j.returncode != 0:
            return 2, j.stdout + j.stderr
        r = subprocess.run(["java", "-cp", str(out), "ContestGroundChecks"], capture_output=True, text=True)
        if not quiet:
            sys.stdout.write(r.stdout)
        return r.returncode, r.stdout
    finally:
        shutil.rmtree(out, ignore_errors=True)


def main() -> int:
    rc, out = run(PKG, quiet=False)
    if rc != 0:
        print(out if rc == 2 else "")
        print("FAILED: ContestGroundChecks on the working tree")
        return 1
    if "--no-mutants" in sys.argv:
        print("ALL PASSED (mutants skipped)")
        return 0
    bad = 0
    for rel, old, new, must in MUTANTS:
        tmp = pathlib.Path(tempfile.mkdtemp(prefix="contest-mut-"))
        try:
            for f in FILES:
                shutil.copy2(PKG / f, tmp / f)
            text = (tmp / rel).read_text(encoding="utf-8")
            if text.count(old) != 1:
                print(f"MUTANT anchor not found once ({text.count(old)}): {rel}: {old!r}")
                bad += 1
                continue
            (tmp / rel).write_text(text.replace(old, new), encoding="utf-8")
            rc, out = run(tmp, quiet=True)
            caught = rc != 0 and (f"FAIL {must}" in out or rc == 2)
            print(("MUTANT caught    " if caught else "MUTANT NOT CAUGHT ") + f"{rel}: {old[:60]!r} -> {new[:40]!r} (expects {must})")
            if not caught:
                bad += 1
        finally:
            shutil.rmtree(tmp, ignore_errors=True)
    if bad:
        print(f"FAILED: {bad} mutant(s) not caught")
        return 1
    print(f"ALL PASSED ({len(MUTANTS)} mutants caught)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
