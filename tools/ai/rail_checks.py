#!/usr/bin/env python3
"""RAIL-1 railway checks: compiles the pure city and rail cores (campaign/city, campaign/rail; no Minecraft on the classpath) with the
town scenes (tools/ai/city-tests) and the rail checks (tools/ai/rail-tests), then runs RailChecks: each town's station and the line
out of it beside the road. Standard library only.
Usage: python tools/ai/rail_checks.py [--blocks <dir>] [--mutation N]   (RAIL_ONLY=plain,hill to run some scenes)"""
import pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/campaign"


def main() -> int:
    out = pathlib.Path(tempfile.mkdtemp(prefix="rail1-"))
    try:
        sources = [str(p) for d in (SRC / "city", SRC / "rail", ROOT / "tools/ai/city-tests", ROOT / "tools/ai/rail-tests") for p in sorted(d.glob("*.java"))]
        javac = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), *sources], capture_output=True, text=True)
        if javac.returncode != 0:
            sys.stdout.write(javac.stdout + javac.stderr)
            return 1
        cp = str(out) + (";" if sys.platform == "win32" else ":") + str(ROOT / "src/main/resources")
        return subprocess.run(["java", "-Djava.awt.headless=true", "-cp", cp, "RailChecks", *sys.argv[1:]], cwd=str(ROOT)).returncode
    finally:
        shutil.rmtree(out, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
