#!/usr/bin/env python3
"""Real Minecraft router/queued-worker checks; requires the mapped official 1.20.1 runtime prepared for TERR-2 review.

No Minecraft classes or generator math are stubbed. A boundary-only VS2 live-level predicate refuses every level: this
suite does not instantiate a live ServerLevel or claim to exercise Forge lifecycle/capture entry, but compiles the real
Ammo capture class and tests its actual router gate. ContinentBench supplies its existing real-registry pack binding.
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
SOURCES = [
    "worldgen/zone/TerrainWorldSnapshot.java", "worldgen/zone/TerrainWorldScope.java",
    "worldgen/zone/ZoneTerrain.java", "worldgen/zone/ZoneFieldFunction.java",
    "worldgen/continent/ContinentTerrain.java", "worldgen/continent/ContinentRouterReview.java",
    "worldgen/continent/ContinentField.java", "worldgen/continent/ContinentRegion.java",
    "worldgen/continent/ContinentRegionDensity.java", "worldgen/continent/ContinentTransitionSampler.java",
    "worldgen/continent/ContinentNativeColumns.java", "worldgen/continent/ContinentNoiseChunk.java", "worldgen/continent/ContinentNoStructures.java",
    "worldgen/continent/ContinentWorldOverlay.java",
    "munition/terrain/AmmoHeightColumn.java", "munition/terrain/AmmoHeightCapture.java",
    "munition/terrain/AmmoVanillaHeightCapture.java", "munition/terrain/AmmoDensityReview.java",
    "munition/terrain/AmmoVanillaHeightColumn.java", "munition/terrain/AmmoVanillaHeightSampler.java",
    "ai/ship/ShipDepthCapture.java", "ai/ship/ShipDepthWorker.java", "ai/ship/ShipDepthJob.java",
]

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("runtime", type=Path, help="Directory containing classpath.txt, classes/ContinentBench.class, out12345/guide.bin")
    args = parser.parse_args()
    runtime = args.runtime.resolve()
    cp = os.pathsep.join([str(runtime / "classes"), (runtime / "classpath.txt").read_text().strip()])
    javac = shutil.which("javac")
    compiler = [javac] if javac else ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]
    with tempfile.TemporaryDirectory(prefix="terrain-workers-") as directory:
        temp = Path(directory)
        boundary = temp / "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java"
        boundary.parent.mkdir(parents=True)
        boundary.write_text("package com.yourname.radaraddon.vs2; public final class VS2ReflectionHelper {"
                            " public static boolean isLiveMinecraftLevel(Object level) { return false; } }", encoding="utf-8")
        sources = [str(SRC / name) for name in SOURCES]
        sources += [str(boundary), str(ROOT / "tools/ai/terrain-defaults/TerrainWorkerCheck.java")]
        subprocess.run(compiler + ["-source", "17", "-target", "17", "-proc:none", "-cp", cp,
                                    "-d", str(temp / "classes")] + sources, check=True)
        subprocess.run(["java", "-Xmx2g", "-cp", os.pathsep.join([str(temp / "classes"), cp]),
                        "TerrainWorkerCheck", str(runtime / "out12345/guide.bin")], check=True)

if __name__ == "__main__":
    main()
