#!/usr/bin/env python3
"""Compile/run the actual adaptive fine codec; no game or network fixtures."""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/dhground"
NAMES = ["DhGroundTile", "DhGroundFine", "DhGroundSplit", "DhGroundColours", "DhGroundMeshMath", "DhGroundWater", "DhGroundFineSurface"]


def main():
    javac = shutil.which("javac")
    compiler = [javac] if javac else ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]
    with tempfile.TemporaryDirectory(prefix="fine-water-codec-") as directory:
        sources = [str(SRC / (name + ".java")) for name in NAMES]
        sources.append(str(ROOT / "tools/ai/terrain-defaults/DhGroundFineCodecCheck.java"))
        subprocess.run(compiler + ["-source", "17", "-target", "17", "-d", directory] + sources, check=True)
        subprocess.run(["java", "-cp", directory, "com.yourname.radaraddon.dhground.DhGroundFineCodecCheck"], check=True)


if __name__ == "__main__":
    main()
