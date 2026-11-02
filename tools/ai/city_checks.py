#!/usr/bin/env python3
"""CITY-1 city planner checks: compiles the pure city core (campaign/city, no Minecraft on the classpath) plus the offline scenes
and runs CityChecks. Standard library only. Usage: python tools/ai/city_checks.py [--no-preview] [--mutation N]"""
import pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
CORE = ROOT / "src/main/java/com/yourname/radaraddon/campaign/city"
TESTS = ROOT / "tools/ai/city-tests"


def main() -> int:
    out = pathlib.Path(tempfile.mkdtemp(prefix="city1-"))
    try:
        sources = sorted(str(p) for p in list(CORE.glob("*.java")) + list(TESTS.glob("*.java")))
        javac = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), *sources], capture_output=True, text=True)
        if javac.returncode != 0:
            sys.stdout.write(javac.stdout + javac.stderr)
            return 1
        run = subprocess.run(["java", "-Djava.awt.headless=true", "-cp", str(out), "CityChecks", str(ROOT / "docs/ai/previews/city1"), *sys.argv[1:]], cwd=str(ROOT))
        return run.returncode
    finally:
        shutil.rmtree(out, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
