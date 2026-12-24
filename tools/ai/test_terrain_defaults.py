#!/usr/bin/env python3
"""Compile/run the real selection and snapshot classes; does not claim a Minecraft/Forge launch."""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
NAMES = [
    "worldgen/zone/TerrainPackPolicy.java",
    "worldgen/zone/TerrainWorldSnapshot.java",
    "worldgen/zone/TerrainWorldScope.java",
    "worldgen/zone/ZoneDistanceTable.java",
    "worldgen/zone/ZoneTerrain.java",
    "worldgen/continent/ContinentGuide.java",
    "worldgen/continent/ContinentTerrain.java",
]

def main():
    javac = shutil.which("javac")
    compiler = [javac] if javac else ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]
    with tempfile.TemporaryDirectory(prefix="terrain-defaults-") as directory:
        sources = [str(SRC / name) for name in NAMES]
        sources.append(str(ROOT / "tools/ai/terrain-defaults/TerrainDefaultsCheck.java"))
        # A runtime image with jdk.compiler may omit ct.sym; source/target still checks Java 17 syntax/bytecode.
        subprocess.run(compiler + ["-source", "17", "-target", "17", "-encoding", "UTF-8",
                                   "-sourcepath", str(SRC.parents[2]), "-d", directory] + sources, check=True)
        subprocess.run(["java", "-cp", directory,
                        "com.yourname.radaraddon.worldgen.continent.TerrainDefaultsCheck"], check=True)

if __name__ == "__main__":
    main()
