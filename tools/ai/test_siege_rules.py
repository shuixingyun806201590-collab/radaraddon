#!/usr/bin/env python3
"""PL-016 S0/S1 offline checks: compiles the pure city core (campaign/city, with campaign/rail), the siege rules (campaign/siege) and the offline city
scenes (tools/ai/city-tests) with the siege checks (tools/ai/siege-tests), then runs SiegeChecks: capture sectors tile every
offline town and the capital, capture/income rules, and the director over simulated sieges. Standard library only.
Usage: python tools/ai/test_siege_rules.py [--no-preview]"""
import pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/campaign"


def main() -> int:
    out = pathlib.Path(tempfile.mkdtemp(prefix="siege-"))
    try:
        # the city core uses the pure railway core (CITY-28 freight line, RAIL-2 lines); both standard Java only
        sources = sorted(str(p) for p in list((SRC / "city").glob("*.java")) + list((SRC / "rail").glob("*.java")) + list((SRC / "siege").glob("*.java"))
                         + list((ROOT / "tools/ai/city-tests").glob("*.java")) + list((ROOT / "tools/ai/siege-tests").glob("*.java")))
        javac = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), *sources], capture_output=True, text=True)
        if javac.returncode != 0:
            sys.stdout.write(javac.stdout + javac.stderr)
            return 1
        cp = str(out) + (";" if sys.platform == "win32" else ":") + str(ROOT / "src/main/resources")
        args = [] if "--no-preview" in sys.argv else [str(ROOT / "docs/ai/previews/pl016")]
        return subprocess.run(["java", "-Djava.awt.headless=true", "-cp", cp, "SiegeChecks", *args], cwd=str(ROOT)).returncode
    finally:
        shutil.rmtree(out, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
