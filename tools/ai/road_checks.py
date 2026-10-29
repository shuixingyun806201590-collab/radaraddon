#!/usr/bin/env python3
"""RD-1 road network checks: compiles the pure planner core (campaign/road, no Minecraft on the classpath) plus the
offline scenes and runs RoadChecks. Standard library only. Usage: python tools/ai/road_checks.py [--no-preview] [--mutation N]"""
import pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
CORE = ROOT / "src/main/java/com/yourname/radaraddon/campaign/road"
TESTS = ROOT / "tools/ai/road-tests"


def main() -> int:
    args = sys.argv[1:]
    out = pathlib.Path(tempfile.mkdtemp(prefix="rd1-"))
    try:
        sources = sorted(str(p) for p in list(CORE.glob("*.java")) + list(TESTS.glob("*.java")))
        javac = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), *sources], capture_output=True, text=True)
        if javac.returncode != 0:
            sys.stdout.write(javac.stdout + javac.stderr)
            return 1
        run = subprocess.run(["java", "-Xss8m", "-cp", str(out), "RoadChecks", str(ROOT / "docs/ai/previews/rd1-roads"), *args], cwd=str(ROOT))
        return run.returncode
    finally:
        shutil.rmtree(out, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
