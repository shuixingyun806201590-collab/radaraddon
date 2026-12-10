#!/usr/bin/env python3
"""Real Minecraft / official DH API compilation plus deterministic production source lifecycle checks.
Forge transport, mod configuration and VS integration are explicit compile fixtures; no fake Minecraft classes.
"""
import argparse
import importlib.util
from pathlib import Path
import subprocess
import shutil

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent
P = "com/yourname/radaraddon/"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--dh", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    output = args.output.resolve()
    classes = output / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir(parents=True)
    spec = importlib.util.spec_from_file_location("old_server", ROOT / "tools/ai/farmesh_objects_server/run_server_checks.py")
    old = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(old)
    fixtures = dict(old.FIXTURES)
    fixtures[P + "dhground/DhGroundConfig.java"] = """package com.yourname.radaraddon.dhground;
public final class DhGroundConfig {
public static boolean server(){return true;} public static boolean meshObjects(){return true;}
public static int meshObjectsRadius(){return 2048;} public static boolean meshObjectsGenerate(){return true;}
public static int meshObjectsGenerationConcurrency(){return 2;} public static double meshObjectsGenerationMaxMspt(){return 35;}
public static boolean meshObjectsDhImport(){return true;}}
"""
    cp = (args.runtime / "classpath.txt").read_text().strip() + ":" + str(args.dh.resolve())
    sources = list((ROOT / "src/main/java" / P / "dhground").glob("DhGroundObject*.java"))
    sources += [ROOT / "src/main/java" / P / "dhground" / (n + ".java") for n in ("DhGroundNetwork", "DhGroundChannelVersion")]
    sources += list(HERE.glob("*.java"))
    for name, contents in fixtures.items():
        path = output / "compile-fixtures" / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(contents)
        sources.append(path)
    commands = [
        ("compile", ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-proc:none",
            "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), *map(str, sources)]),
        ("checks", ["java", "-ea", "-Xmx768m", "-XX:ActiveProcessorCount=4", "-cp", str(classes) + ":" + cp,
            "com.yourname.radaraddon.dhground.ObjectSourcesChecks"]),
    ]
    for name, command in commands:
        result = subprocess.run(command, cwd=output, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (output / (name + ".log")).write_text(result.stdout)
        print(result.stdout, end="", flush=True)
        if result.returncode:
            raise SystemExit(result.returncode)
    print("Real MC and official DH classes used; external service fixtures are not a live Forge/worldgen acceptance.")

if __name__ == "__main__":
    main()
