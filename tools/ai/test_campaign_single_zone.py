#!/usr/bin/env python3
"""ZONE-1 offline checks: compiles the pure CampaignSingleZone with tools/ai/single-zone-tests and runs SingleZoneChecks (triangle geometry
in all four quadrants, quadrant pick from .mca counts, the 10-node mix). --mutants also runs each mutant from the card and expects it caught.
Standard library only. Usage: python tools/ai/test_campaign_single_zone.py [--mutants]"""
import pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/campaign/CampaignSingleZone.java"
TESTS = ROOT / "tools/ai/single-zone-tests"
MUTANTS = [
    ("quadrant direction reversed", "double vx = sx + reach() * qx(q), vz = sz + reach() * qz(q);", "double vx = sx - reach() * qx(q), vz = sz - reach() * qz(q);"),
    ("7121 used as the hypotenuse distance", "return NEAR / Math.sqrt(2) + LEG / 2.0;", "return 7121 / Math.sqrt(2) + LEG / 2.0;"),
    ("mix ignores the no-coast fallback", "if (pac < WANT_PAC + (noCoast ? WANT_COASTAL : 0)) return \"PAC\";", "if (pac < WANT_PAC) return \"PAC\";"),
    ("mix asks coastal on an inland zone", "if (!noCoast && coastal < WANT_COASTAL) return \"COASTAL\";", "if (coastal < WANT_COASTAL) return \"COASTAL\";"),
]


def run(source: str) -> int:
    out = pathlib.Path(tempfile.mkdtemp(prefix="zone1-"))
    try:
        src = out / "src" / "CampaignSingleZone.java"
        src.parent.mkdir()
        src.write_text(source, encoding="utf-8")
        javac = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out / "cls"), str(src), *map(str, TESTS.glob("*.java"))], capture_output=True, text=True)
        if javac.returncode != 0:
            sys.stdout.write(javac.stdout + javac.stderr)
            return 2
        return subprocess.run(["java", "-cp", str(out / "cls"), "SingleZoneChecks"], capture_output=True, text=True).returncode
    finally:
        shutil.rmtree(out, ignore_errors=True)


def main() -> int:
    base = SRC.read_text(encoding="utf-8")
    out = pathlib.Path(tempfile.mkdtemp(prefix="zone1-"))
    try:
        javac = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), str(SRC), *map(str, TESTS.glob("*.java"))], capture_output=True, text=True)
        if javac.returncode != 0:
            sys.stdout.write(javac.stdout + javac.stderr)
            return 1
        rc = subprocess.run(["java", "-cp", str(out), "SingleZoneChecks"]).returncode
    finally:
        shutil.rmtree(out, ignore_errors=True)
    if rc != 0 or "--mutants" not in sys.argv:
        return rc
    bad = 0
    for name, old, new in MUTANTS:
        if base.count(old) != 1:
            print(f"MUTANT SETUP FAIL {name}: anchor not found once"); bad += 1; continue
        code = run(base.replace(old, new))
        caught = code == 1
        print(f"mutant {'caught' if caught else 'SURVIVED'}: {name}")
        bad += 0 if caught else 1
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
