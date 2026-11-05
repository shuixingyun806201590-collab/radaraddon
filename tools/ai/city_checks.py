#!/usr/bin/env python3
"""CITY-1 city planner checks: compiles the pure city core (campaign/city, no Minecraft on the classpath) plus the offline scenes
and runs CityChecks. Standard library only. Usage: python tools/ai/city_checks.py [--no-preview] [--mutation N]"""
import os, pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
CORE = ROOT / "src/main/java/com/yourname/radaraddon/campaign/city"
TESTS = ROOT / "tools/ai/city-tests"


def main() -> int:
    # CITY-6: the committed templates are exactly what the prototype exports now
    exp = subprocess.run([sys.executable, str(ROOT / "tools/ai/city_kit.py"), "--check"], capture_output=True, text=True)
    sys.stdout.write(exp.stdout.splitlines()[0] + "\n" + exp.stdout.splitlines()[-1] + "\n" if exp.stdout else exp.stderr)
    if exp.returncode != 0:
        sys.stdout.write(exp.stdout + exp.stderr)
        return 1
    out = pathlib.Path(tempfile.mkdtemp(prefix="city1-"))
    try:
        sources = sorted(str(p) for p in list(CORE.glob("*.java")) + list((CORE.parent / "rail").glob("*.java")) + list(TESTS.glob("*.java")))
        javac = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), *sources], capture_output=True, text=True)
        if javac.returncode != 0:
            sys.stdout.write(javac.stdout + javac.stderr)
            return 1
        cp = str(out) + (";" if sys.platform == "win32" else ":") + str(ROOT / "src/main/resources")   # CITY-6 templates
        run = subprocess.run(["java", "-Djava.awt.headless=true", *(["-Dcity.blocks=" + os.environ["CITY_BLOCKS"]] if os.environ.get("CITY_BLOCKS") else []), "-cp", cp, "CityChecks", str(ROOT / "docs/ai/previews/city1"), *sys.argv[1:]], cwd=str(ROOT))
        return run.returncode
    finally:
        shutil.rmtree(out, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
