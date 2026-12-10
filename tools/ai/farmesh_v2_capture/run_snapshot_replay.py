#!/usr/bin/env python3
"""Replay actual official-server detached state/light data; compare only the old 4096 and new bounded span capacity."""
import argparse
import base64
import hashlib
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--snapshot", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    output = args.output.resolve(); output.mkdir(parents=True, exist_ok=True)
    snapshot = args.snapshot.resolve()
    if snapshot.suffix == ".b64":
        decoded = base64.b64decode(snapshot.read_bytes(), validate=False)
        snapshot = output / "detached-snapshot.fsn.gz"; snapshot.write_bytes(decoded)
    cp = (args.runtime.resolve() / "classpath.txt").read_text().strip()
    boundary = output / "VS2ReflectionHelper.java"
    boundary.write_text('''package com.yourname.radaraddon.vs2;
import net.minecraft.world.level.Level;
public final class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(Level l){throw new AssertionError("Replay uses detached data, no live world");}
 public static boolean isShipyardClaimChunk(Level l,int x,int z){throw new AssertionError("Replay does not simulate VS");}
}''')
    package = ROOT / "src/main/java/com/yourname/radaraddon/dhground"
    sources = [package / ("DhGroundObject" + n + ".java") for n in ("Chunk", "Snapshot", "LightSnapshot", "ColumnData", "Material", "BiomeTint", "Capture", "Codec")]
    manifest = [hashlib.sha256(p.read_bytes()).hexdigest() + "  " + str(p.relative_to(ROOT)) for p in sources]
    manifest.append(hashlib.sha256(snapshot.read_bytes()).hexdigest() + "  detached-snapshot.fsn.gz")
    (output / "source-sha256.txt").write_text("\n".join(manifest) + "\n")
    for profile in ("previous-cap-4096", "current-cap-8192"):
        base = output / profile; classes = base / "classes"; classes.mkdir(parents=True, exist_ok=True)
        selected = list(sources)
        if profile.startswith("previous"):
            text = sources[0].read_text(); old = "MAX_SPANS = 8192"
            if text.count(old) != 1: raise SystemExit("Cannot identify exact single capacity change")
            variant = base / "DhGroundObjectChunk.java"; variant.write_text(text.replace(old, "MAX_SPANS = 4096")); selected[0] = variant
        compiled = subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options", "-proc:none", "-cp", cp, "-d", str(classes), *map(str, selected), str(boundary), str(HERE / "ObjectSnapshotReplay.java")], text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (base / "compile.txt").write_text(compiled.stdout)
        if compiled.returncode: print(compiled.stdout); raise SystemExit(compiled.returncode)
        result = subprocess.run(["java", "-ea", "-Xmx768m", "-XX:ActiveProcessorCount=4", "-cp", str(classes) + ":" + cp, "com.yourname.radaraddon.dhground.ObjectSnapshotReplay", str(snapshot)], cwd=output, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (base / "checks.txt").write_text(result.stdout)
        print(profile + ": " + "\n".join(line for line in result.stdout.splitlines() if "REAL_SNAPSHOT" in line or "required=" in line))
        if profile.startswith("previous"):
            if result.returncode == 0 or "Observed object spans exceed bounded snapshot" not in result.stdout: raise SystemExit("Previous-cap runtime counterexample did not fail as expected")
        elif result.returncode or "REAL_SNAPSHOT_REPLAY_PASS" not in result.stdout: raise SystemExit(result.returncode or 1)
    print("REAL_CAPACITY_COUNTEREXAMPLE_CONFIRMED: only MAX_SPANS changes; exact original detached state/light volume retained")


if __name__ == "__main__":
    main()
