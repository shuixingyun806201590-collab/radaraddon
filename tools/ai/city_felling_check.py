#!/usr/bin/env python3
"""CITY-15: offline check of the town's tree felling (campaign/CampaignCityFelling, the game's code) on the real 1.20.1 blocks:
compiles it with tools/ai/city-tests/felling (the check and stand-ins for the builder's work and journal) against the server jar
remapped to Mojang names (made once by road_column_bench.mapped_jar; needs network the first time) and runs CityFellingCheck.
Usage: python tools/ai/city_felling_check.py [--cache DIR]"""
import pathlib, subprocess, sys, tempfile

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import road_column_bench  # noqa: E402

ROOT = pathlib.Path(__file__).resolve().parents[2]
GAME = ROOT / "src/main/java/com/yourname/radaraddon/campaign"
TESTS = ROOT / "tools/ai/city-tests/felling"


def main() -> int:
    args = sys.argv[1:]
    cache = pathlib.Path(args[args.index("--cache") + 1]) if "--cache" in args else pathlib.Path(tempfile.gettempdir()) / "radaraddon-mc-1.20.1"
    mapped, libs = road_column_bench.mapped_jar(cache)
    sep = ";" if sys.platform == "win32" else ":"
    cp = sep.join([str(mapped)] + [str(j) for j in libs.glob("*.jar")])
    out = pathlib.Path(tempfile.mkdtemp(prefix="city-felling-"))
    sources = [GAME / "CampaignCityFelling.java", GAME / "CampaignCityFellWorld.java", *TESTS.glob("*.java"), *(TESTS / "stubs").glob("*.java")]
    javac = subprocess.run(["javac", "-proc:none", "-nowarn", "-encoding", "UTF-8", "-cp", cp, "-d", str(out), *map(str, sources)], capture_output=True, text=True)
    if javac.returncode != 0:
        sys.stdout.write(javac.stdout + javac.stderr)
        return 1
    return subprocess.run(["java", "-cp", cp + sep + str(out), "com.yourname.radaraddon.campaign.CityFellingCheck"]).returncode


if __name__ == "__main__":
    sys.exit(main())
