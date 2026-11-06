#!/usr/bin/env python3
"""CITY-21 §11 terraform bench: compiles the pure city core (campaign/city, no Minecraft on the classpath) plus the offline scenes
and runs CityTerraformBench - the test capital command simulated on extreme ground (peaks, mesas, a swamp, islands, highland
lakes, a cliff coast, a canyon, the open sea, rough ground everywhere): search, snapshot, plan, retries; the airport's gates and
its banks (walkable, no water let in, kept). Standard library only.
Usage: python tools/ai/city_terraform_checks.py [scene,...]   (CITY_BLOCKS=dir writes each airport for tools/ai/mc-render)"""
import os, pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
CORE = ROOT / "src/main/java/com/yourname/radaraddon/campaign/city"
TESTS = ROOT / "tools/ai/city-tests"


def main() -> int:
    out = pathlib.Path(tempfile.mkdtemp(prefix="terraform-"))
    try:
        sources = sorted(str(p) for p in list(CORE.glob("*.java")) + list((CORE.parent / "rail").glob("*.java")) + list(TESTS.glob("*.java")))
        javac = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), *sources], capture_output=True, text=True)
        if javac.returncode != 0:
            sys.stdout.write(javac.stdout + javac.stderr)
            return 1
        cp = str(out) + (";" if sys.platform == "win32" else ":") + str(ROOT / "src/main/resources")
        blocks = ["-Dcity.blocks=" + os.environ["CITY_BLOCKS"]] if os.environ.get("CITY_BLOCKS") else []
        run = subprocess.run(["java", "-Xmx6g", "-Djava.awt.headless=true", *blocks, "-cp", cp, "CityTerraformBench", *sys.argv[1:]], cwd=str(ROOT))
        return run.returncode
    finally:
        shutil.rmtree(out, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
