#!/usr/bin/env python3
"""ZONE-1 offline checks: compiles the pure CampaignSingleZone with tools/ai/single-zone-tests and runs SingleZoneChecks (card v2: the seed-only zone
shape over 1000 seeds, the source imports nothing from Minecraft, the 10-node mix). --mutants also runs each mutant from the card and expects it caught.
Standard library only. Usage: python tools/ai/test_campaign_single_zone.py [--mutants]"""
import pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/campaign/CampaignSingleZone.java"
TESTS = ROOT / "tools/ai/single-zone-tests"
MUTANTS = [
    ("no scaling to the area", "double s = Math.sqrt(areaM2 / unit);", "double s = 7000;"),
    ("nearest distance measured to the centre", "if (distance(ox, oz, -d * ux, -d * uz) < nearM) lo = d; else hi = d;", "if (d < nearM) lo = d; else hi = d;"),
    ("quadrant does not follow the seed", "int q = r.nextInt(4);", "int q = 0; r.nextInt(4);"),
    ("angle jitter widened to 20 degrees", "ANGLE_JITTER = Math.toRadians(8)", "ANGLE_JITTER = Math.toRadians(20)"),
    ("siting ignores the 384 inset", "if (signedDistance(xs, zs, x, z) <= -NODE_INSET) return new double[]{x, z};", "if (signedDistance(xs, zs, x, z) < 0) return new double[]{x, z};"),
    ("border distance measured to vertices only", "double t = l2 <= 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / l2));", "double t = l2 <= 0 ? 0 : Math.round(Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / l2)));"),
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
        return subprocess.run(["java", "-Dzone1.src=" + str(src), "-cp", str(out / "cls"), "SingleZoneChecks"], capture_output=True, text=True).returncode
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
        rc = subprocess.run(["java", "-Dzone1.src=" + str(SRC), "-cp", str(out), "SingleZoneChecks"]).returncode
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
