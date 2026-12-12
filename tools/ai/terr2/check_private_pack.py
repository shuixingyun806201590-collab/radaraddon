#!/usr/bin/env python3
"""Regenerate the private TERR-2 resources, then decode/compare them on real Minecraft 1.20.1.

Requires the mapped official server runtime prepared by the continent review, its original libraries, and the saved
seed-12345 guide. Compiles actual production terrain code; no Minecraft/noise substitutes. This does not boot Forge.
"""
import argparse
import json
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
GROUPS = {
    "worldgen/zone": ["ZoneDistanceTable", "ZoneFieldConstants", "ZoneTerrain", "TerrainWorldSnapshot", "TerrainWorldScope"],
    "worldgen/continent": ["ContinentGuide", "ContinentGuideBuilder", "ContinentField", "ContinentTerrain",
                           "ContinentShaping", "GuideMath", "GapFill", "ContinentRegion", "ContinentLake",
                           "ContinentLakeIndex", "ContinentLakePlan", "ContinentHydrologyBuilder"],
    "campaign": ["CampaignSingleZone"],
}


def resources(directory):
    return {p.relative_to(directory).as_posix(): json.loads(p.read_text(encoding="utf-8"))
            for p in directory.rglob("*") if p.is_file()}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--guide", type=Path)
    args = parser.parse_args()
    runtime = args.runtime.resolve()
    guide = (args.guide or runtime / "out12345/guide.bin").resolve()
    cp = (runtime / "classpath.txt").read_text().strip()
    pack = ROOT / "src/main/resources/radaraddon_packs/continent_terrain"
    with tempfile.TemporaryDirectory(prefix="private-continent-") as directory:
        work = Path(directory)
        classes = work / "classes"
        sources = [str(SRC / group / (name + ".java")) for group, names in GROUPS.items() for name in names]
        sources += [str(HERE / (name + ".java")) for name in ("ContinentPackGen", "ContinentBench", "ContinentPrivatePackCheck")]
        subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                        "-proc:none", "-cp", cp, "-d", str(classes), *sources], check=True)
        command = ["java", "-Xmx2g", "-cp", str(classes) + ":" + cp]
        generated = work / "pack"
        result = subprocess.run(command + ["ContinentPackGen", str(generated)], capture_output=True, text=True)
        if result.returncode:
            print(result.stdout, result.stderr)
            raise SystemExit(result.returncode)
        expected, checked = resources(generated), resources(pack)
        if expected != checked:
            differences = [p for p in sorted(expected.keys() | checked.keys()) if expected.get(p) != checked.get(p)]
            raise SystemExit("Generated/private resource mismatch: " + ", ".join(differences))
        print("PRIVATE_RESOURCES reproducible=" + str(len(checked)) + " global_minecraft_files="
              + str(sum(p.startswith("data/minecraft/") for p in checked)), flush=True)
        subprocess.run(command + ["ContinentPrivatePackCheck", str(pack), str(guide)], check=True)


if __name__ == "__main__":
    main()

