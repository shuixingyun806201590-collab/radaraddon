#!/usr/bin/env python3
"""Compile the actual regional density/sampler and verify native endpoints and interpolation gating."""
import argparse
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
SOURCE = ROOT / "src/main/java/com/yourname/radaraddon"
GROUPS = {
    "worldgen/zone": ["ZoneDistanceTable", "ZoneTerrain", "ZoneFieldConstants", "TerrainWorldSnapshot", "TerrainWorldScope"],
    "worldgen/continent": ["ContinentGuide", "ContinentGuideBuilder", "ContinentTerrain", "ContinentShaping", "ContinentField",
                          "GuideMath", "GapFill", "ContinentRegion", "ContinentRegionDensity", "ContinentTransitionSampler", "ContinentWorldOverlay", "ContinentNativeColumns", "ContinentNoiseChunk", "ContinentNoStructures"],
    "campaign": ["CampaignSingleZone"],
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--guide", type=Path)
    args = parser.parse_args()
    cp = (args.runtime / "classpath.txt").read_text().strip()
    guide = args.guide or args.runtime / "out12345/guide.bin"
    files = [SOURCE / group / (name + ".java") for group, names in GROUPS.items() for name in names]
    files += [ROOT / "tools/ai/terr2/ContinentBench.java", ROOT / "tools/ai/terr2/ContinentRegionReview.java"]
    with tempfile.TemporaryDirectory(prefix="radaraddon-region-") as folder:
        subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                        "-Xlint:-options", "-encoding", "UTF-8", "-proc:none", "-cp", cp, "-d", folder,
                        *map(str, files)], cwd=ROOT, check=True)
        subprocess.run(["java", "-ea", "-Xmx2g", "-XX:ActiveProcessorCount=8", "-cp", folder + ":" + cp,
                        "ContinentRegionReview", str(guide)], cwd=ROOT, check=True)


if __name__ == "__main__":
    main()
