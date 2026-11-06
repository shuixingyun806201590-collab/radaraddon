#!/usr/bin/env python3
"""CITY-4 A-tier economy review: how many Create / CBC blocks a planned city puts in the world (per scene, a coast seed sweep, the
CITY-3 snapshot path). Compiles the pure city core plus the offline scenes (as city_checks.py) and runs CityModBlocks. Read-only.
Usage: python tools/ai/city_mod_blocks.py [seeds]"""
import pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
CORE = ROOT / "src/main/java/com/yourname/radaraddon/campaign/city"
TESTS = ROOT / "tools/ai/city-tests"


def main() -> int:
    out = pathlib.Path(tempfile.mkdtemp(prefix="city-mod-"))
    try:
        sources = sorted(str(p) for p in list(CORE.glob("*.java")) + list((CORE.parent / "rail").glob("*.java")) + list(TESTS.glob("*.java")))
        javac = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), *sources], capture_output=True, text=True)
        if javac.returncode != 0:
            sys.stdout.write(javac.stdout + javac.stderr)
            return 1
        cp = str(out) + (";" if sys.platform == "win32" else ":") + str(ROOT / "src/main/resources")   # CITY-6 templates
        return subprocess.run(["java", "-cp", cp, "CityModBlocks", *sys.argv[1:]], cwd=str(ROOT)).returncode
    finally:
        shutil.rmtree(out, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
