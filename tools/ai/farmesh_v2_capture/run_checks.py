#!/usr/bin/env python3
"""V2 material/light/column/cache behavior against official Minecraft primitives. No live Forge world is simulated."""
import argparse
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    classes = output / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir()
    boundary = output / "VS2ReflectionHelper.java"
    boundary.write_text('''package com.yourname.radaraddon.vs2;
import net.minecraft.world.level.Level;
public final class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(Level level) { throw new AssertionError("Live-world boundary not exercised"); }
 public static boolean isShipyardClaimChunk(Level level,int x,int z) { throw new AssertionError("Live VS boundary not exercised"); }
}''')
    names = ("Chunk", "Snapshot", "LightSnapshot", "ColumnData", "Material", "BiomeTint", "Capture", "Codec", "Disk", "DiskRead", "DiskLoad", "DiskFile")
    package = ROOT / "src/main/java/com/yourname/radaraddon/dhground"
    sources = [str(package / ("DhGroundObject" + name + ".java")) for name in names]
    sources += [str(boundary), str(HERE / "ObjectV2Checks.java"), str(HERE / "LightingCounterexample.java"), str(HERE / "LitTerrainChecks.java"),
                str(ROOT / "tools/ai/farmesh_objects_review/ObservedMaterialReview.java")]
    cp = (args.runtime.resolve() / "classpath.txt").read_text().strip()
    commands = [
        ("compile", ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), *sources]),
        ("checks", ["java", "-ea", "-Xmx768m", "-XX:ActiveProcessorCount=4", "-cp", str(classes) + ":" + cp, "com.yourname.radaraddon.dhground.ObjectV2Checks", str(output / "disk")]),
        ("lit-terrain", ["java", "-ea", "-Xmx768m", "-XX:ActiveProcessorCount=4", "-cp", str(classes) + ":" + cp, "com.yourname.radaraddon.dhground.LitTerrainChecks"]),
        ("material-regression", ["java", "-ea", "-cp", str(classes) + ":" + cp, "com.yourname.radaraddon.dhground.ObservedMaterialReview"]),
        ("lighting-counterexample-current", ["java", "-ea", "-cp", str(classes) + ":" + cp, "com.yourname.radaraddon.dhground.LightingCounterexample"]),
    ]
    for label, command in commands:
        result = subprocess.run(command, cwd=output, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (output / (label + ".txt")).write_text(result.stdout)
        print(result.stdout, end="", flush=True)
        if result.returncode:
            raise SystemExit(result.returncode)
    print("Scope: production common DTO/codec/capture/import/disk with official MC block states, palettes and DataLayers. No live server/light-engine, Forge seal/reobf, BSL or real-game visual assertion.")


if __name__ == "__main__":
    main()
