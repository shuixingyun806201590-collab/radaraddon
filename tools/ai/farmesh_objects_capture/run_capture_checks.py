#!/usr/bin/env python3
"""Compile new observed server code against official MC 1.20.1, then run bounded data/copy/IO checks.

Forge Context, SafeClientDispatch and VS guard are explicit compile boundaries. No Minecraft
BlockState, palette, codec buffer, color or biome behavior is stubbed. Does not boot Forge/server.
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
    fixture = output / "compile-boundaries"
    fixture.mkdir(exist_ok=True)
    sources = []
    fixtures = {
        "VS2ReflectionHelper": """package com.yourname.radaraddon.vs2;
import net.minecraft.world.level.Level;
public final class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(Level level) { throw new AssertionError("No live ServerLevel in primitive check"); }
 public static boolean isShipyardClaimChunk(Level level,int x,int z) { throw new AssertionError("No live VS world in primitive check"); }
}""",
        "SafeClientDispatch": """package com.yourname.radaraddon.network;
public final class SafeClientDispatch { public static void run(String c,String m,Class<?> p,Object a) { throw new AssertionError("No client launch in compile boundary"); } }""",
        "DhGroundNetwork": """package com.yourname.radaraddon.dhground;
public final class DhGroundNetwork { public static final int FORMAT=13; public static final String CLIENT_HOOKS="fixture";
 public static boolean sameFormat(int version,String what) { return version==FORMAT; } }""",
        "NetworkEvent": """package net.minecraftforge.network;
public final class NetworkEvent { public static class Context {
 public net.minecraft.network.Connection getNetworkManager() { throw new AssertionError("Forge context compile boundary"); }
 public void enqueueWork(Runnable work) { throw new AssertionError("Forge context compile boundary"); }
 public void setPacketHandled(boolean handled) { throw new AssertionError("Forge context compile boundary"); }
} }""",
    }
    for name, content in fixtures.items():
        path = fixture / (name + ".java")
        path.write_text(content)
        sources.append(str(path))
    package = ROOT / "src/main/java/com/yourname/radaraddon/dhground"
    names = ("Chunk", "Snapshot", "LightSnapshot", "ColumnData", "Material", "BiomeTint", "Capture", "Codec", "Packet", "Delivery", "Disk", "DiskRead", "DiskLoad", "DiskFile", "Entry", "Job", "Edit", "Store")
    sources += [str(package / ("DhGroundObject" + name + ".java")) for name in names]
    sources += [str(HERE / "ObservedCaptureChecks.java")]
    cp = (runtime / "classpath.txt").read_text().strip()
    commands = [
        ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), *sources],
        ["java", "-ea", "-Xmx768m", "-XX:ActiveProcessorCount=4", "-cp", str(classes) + ":" + cp, "com.yourname.radaraddon.dhground.ObservedCaptureChecks", str(output / "disk")],
    ]
    for label, command in zip(("compile", "checks"), commands):
        result = subprocess.run(command, cwd=output, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (output / (label + ".log")).write_text(result.stdout)
        print(result.stdout, end="", flush=True)
        if result.returncode:
            raise SystemExit(result.returncode)
    print("Scope: official MC primitives + production observed common code; source/target17 on host JDK. No live world, Forge seal/reobf, or game rendering assertion.")


if __name__ == "__main__":
    main()
