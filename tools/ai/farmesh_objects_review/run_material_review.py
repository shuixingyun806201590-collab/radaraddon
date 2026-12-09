#!/usr/bin/env python3
"""Clean-compile real observation material/build against the official mapped MC runtime.

Only VS live-level/shipyard guards are compile boundaries and throw if called.
No Minecraft block, palette, map color or terrain behavior is stubbed.
"""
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
    runtime, output = args.runtime.resolve(), args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    classes = output / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir()
    fixture = output / "compile-fixtures/VS2ReflectionHelper.java"
    fixture.parent.mkdir(parents=True, exist_ok=True)
    fixture.write_text("""package com.yourname.radaraddon.vs2;
import net.minecraft.world.level.Level;
public final class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(Level level) { throw new AssertionError("Live capture outside primitive review"); }
 public static boolean isShipyardClaimChunk(Level level, int x, int z) { throw new AssertionError("VS lookup outside primitive review"); }
}
""")
    cp = (runtime / "classpath.txt").read_text().strip()
    package = ROOT / "src/main/java/com/yourname/radaraddon/dhground"
    sources = [str(package / (name + ".java")) for name in (
        "DhGroundObjectChunk", "DhGroundObjectSnapshot", "DhGroundObjectMaterial", "DhGroundObjectCapture")]
    sources += [str(fixture), str(HERE / "ObservedMaterialReview.java")]
    commands = [
        ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
         "-Xlint:-options", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), *sources],
        ["java", "-ea", "-Xmx512m", "-XX:ActiveProcessorCount=4", "-cp", str(classes) + ":" + cp,
         "com.yourname.radaraddon.dhground.ObservedMaterialReview"],
    ]
    for label, command in zip(("compile", "review"), commands):
        result = subprocess.run(command, cwd=output, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (output / (label + ".log")).write_text(result.stdout)
        print(result.stdout, end="", flush=True)
        if result.returncode:
            raise SystemExit(result.returncode)
    print("Scope: source/target 17 production compile on host JDK; official MC primitives. No --release17, Forge boot or live render claim.")


if __name__ == "__main__":
    main()
