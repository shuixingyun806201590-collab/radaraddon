#!/usr/bin/env python3
"""Compile the actual optional DH adapter and run bounded-worker/API contract checks.

Minecraft boundary classes and logging are small explicit fixtures; official DH jars
provide the real public API definitions. This is not a Forge boot or an in-game test.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile


STUBS = {
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
public class ServerLevel {
    public final String name;
    public ServerLevel(String name) { this.name = name; }
}
""",
    "net/minecraft/world/level/ChunkPos.java": """package net.minecraft.world.level;
public class ChunkPos {
    public final int x, z;
    public ChunkPos(int x, int z) { this.x = x; this.z = z; }
    public long toLong() { return ((long) z << 32) | (x & 0xffffffffL); }
}
""",
    "net/minecraft/world/level/chunk/LevelChunk.java": """package net.minecraft.world.level.chunk;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
public class LevelChunk {
    private final ServerLevel level;
    private final ChunkPos pos;
    public LevelChunk(ServerLevel level, int x, int z) { this.level=level; this.pos=new ChunkPos(x,z); }
    public ServerLevel getLevel() { return level; }
    public ChunkPos getPos() { return pos; }
}
""",
    "com/yourname/radaraddon/RadarAddonMod.java": """package com.yourname.radaraddon;
public final class RadarAddonMod {
    public static final TestLogger LOGGER = new TestLogger();
    public static final class TestLogger {
        public final java.util.concurrent.atomic.AtomicInteger warnings = new java.util.concurrent.atomic.AtomicInteger();
        public void warn(String text, Throwable failure) { warnings.incrementAndGet(); }
    }
}
""",
}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dh-jar", action="append", required=True, type=Path,
                        help="Official DH jar; repeat for multiple supported versions")
    parser.add_argument("--report", type=Path)
    parser.add_argument("--minecraft-classpath", required=True, type=Path,
                        help="Text file containing an actual MC 1.20.1 Mojmap server classpath")
    args = parser.parse_args()
    here = Path(__file__).resolve().parent
    repo = here.parents[3]
    java = shutil.which("java")
    if not java:
        candidate = Path(os.environ.get("JAVA_HOME", "/usr/lib/jvm/java-21-openjdk-amd64")) / "bin/java"
        if candidate.is_file():
            java = str(candidate)
    if not java:
        raise SystemExit("Java with the jdk.compiler module is required")
    jars = [jar.resolve(strict=True) for jar in args.dh_jar]
    production = repo / "src/main/java/com/yourname/radaraddon/dh"
    production_sources = [production / name for name in (
        "DhPoiDhAccess.java", "DhPoiDhBridge.java", "DhPoiPublishHandle.java", "DhPoiPublishState.java")]
    sources = list(production_sources)
    with tempfile.TemporaryDirectory(prefix="dh-native-poi-access-") as temp:
        root = Path(temp)
        for name, source in STUBS.items():
            target = root / "fixtures" / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(source, encoding="utf-8")
            sources.append(target)
        sources.append(here / "DhPoiDhAccessTest.java")
        classes = root / "classes"
        classes.mkdir()
        compile_result = subprocess.run(
            [java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-d", str(classes),
             *map(str, sources)], text=True, capture_output=True, timeout=60)
        if compile_result.returncode:
            raise SystemExit(compile_result.stdout + compile_result.stderr)
        minecraft_classpath = args.minecraft_classpath.read_text(encoding="utf-8").strip()
        result = subprocess.run(
            [java, "-ea", "-cp", str(classes) + os.pathsep + minecraft_classpath,
             "com.yourname.radaraddon.dh.DhPoiDhAccessTest", *map(str, jars)],
            text=True, capture_output=True, timeout=30)
        print(result.stdout, end="")
        if result.returncode:
            raise SystemExit(result.stderr or f"Java test exited {result.returncode}")
        real_compile = "NOT_RUN"
        if args.minecraft_classpath:
            real_classes = root / "real-mc-classes"
            real_classes.mkdir()
            real_result = subprocess.run(
                [java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                 "-cp", minecraft_classpath, "-d", str(real_classes),
                 *map(str, production_sources), str(root / "fixtures/com/yourname/radaraddon/RadarAddonMod.java")],
                text=True, capture_output=True, timeout=60)
            if real_result.returncode:
                raise SystemExit(real_result.stdout + real_result.stderr)
            real_compile = "PASS (actual Minecraft API; only project logging is a fixture)"
            print("PASS production adapter compilation against the actual Minecraft 1.20.1 Mojmap server API")
        report = {
            "production_classes_compiled_source_target": 17,
            "release_17_jdk_api_symbol_check": "NOT_RUN: host JDK does not contain Java 17 ct.sym",
            "behavioral_and_public_api_contract_checks": "PASS",
            "actual_minecraft_api_compilation": real_compile,
            "output": result.stdout.splitlines(),
            "official_jars": [{"name": jar.name, "sha1": hashlib.sha1(jar.read_bytes()).hexdigest()}
                              for jar in jars],
            "limits": ["Minecraft world classes and logging are boundary fixtures",
                       "DH interface implementations are controlled test proxies",
                       "Forge boot, DH storage/network/rendering, full mod compile and game visibility were not run"],
        }
        if args.report:
            args.report.parent.mkdir(parents=True, exist_ok=True)
            args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
