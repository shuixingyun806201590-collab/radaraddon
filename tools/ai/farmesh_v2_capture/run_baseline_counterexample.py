#!/usr/bin/env python3
"""Run the unchanged light-content assertion against the previous production capture implementation."""
import argparse
import hashlib
from pathlib import Path
import shutil
import subprocess

HERE = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", type=Path, required=True)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    out = args.output.resolve()
    out.mkdir(parents=True, exist_ok=True)
    classes = out / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir()
    boundary = out / "VS2ReflectionHelper.java"
    boundary.write_text('''package com.yourname.radaraddon.vs2;
import net.minecraft.world.level.Level;
public final class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(Level level) { throw new AssertionError("No live-world fake"); }
 public static boolean isShipyardClaimChunk(Level level,int x,int z) { throw new AssertionError("No live VS fake"); }
}''')
    package = args.baseline.resolve() / "src/main/java/com/yourname/radaraddon/dhground"
    files = [package / ("DhGroundObject" + name + ".java") for name in ("Chunk", "Snapshot", "Material", "Capture")]
    manifest = "\n".join(hashlib.sha256(path.read_bytes()).hexdigest() + "  " + path.name for path in files) + "\n"
    (out / "baseline-source-manifest.txt").write_text(manifest)
    cp = (args.runtime.resolve() / "classpath.txt").read_text().strip()
    compile = ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options", "-proc:none",
               "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), *map(str, files), str(boundary), str(HERE / "LightingCounterexample.java")]
    result = subprocess.run(compile, cwd=out, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (out / "compile.txt").write_text(result.stdout)
    print(result.stdout, end="")
    if result.returncode:
        raise SystemExit("Invalid counterexample: baseline did not compile")
    result = subprocess.run(["java", "-ea", "-cp", str(classes) + ":" + cp,
                             "com.yourname.radaraddon.dhground.LightingCounterexample"],
                            cwd=out, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (out / "counterexample.txt").write_text(result.stdout)
    print(result.stdout, end="")
    if result.returncode == 0 or "REGRESSION: lit and sheltered geometry lose their lighting distinction" not in result.stdout:
        raise SystemExit("Baseline did not fail the requested lighting behavior assertion")
    print("BASELINE_COUNTEREXAMPLE_CONFIRMED: previous production capture compiles, then fails the same light-content assertion passed by V2")


if __name__ == "__main__":
    main()
