#!/usr/bin/env python3
"""Combine already clean-compiled capture and client fixtures for one real group-size risk check."""
import argparse
from pathlib import Path
import subprocess


HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent.parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", required=True, type=Path)
    parser.add_argument("--capture-classes", required=True, type=Path)
    parser.add_argument("--client-classes", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    classes = args.output / "classes"
    classes.mkdir(exist_ok=True)
    # The official MC libraries precede client boundary fixtures, so capture never sees a fake MC Vec3/block implementation.
    cp = ":".join(((args.runtime / "classpath.txt").read_text().strip(), str(args.capture_classes), str(args.client_classes)))
    package = ROOT / "src/main/java/com/yourname/radaraddon/dhground"
    # Recompile the exercised production functions; the other check outputs supply only fixtures/boundary APIs.
    sources = [str(package / (name + ".java")) for name in (
        "DhGroundObjectChunk", "DhGroundObjectSnapshot", "DhGroundObjectMaterial", "DhGroundObjectCapture")]
    sources += [str(package / "client" / (name + ".java")) for name in (
        "DhGroundObjectGeometry", "DhGroundObjectFaceKey", "DhGroundObjectFaceSink", "DhGroundObjectMeshBuild",
        "DhGroundObjectBufferPart", "DhGroundObjectBuilt", "DhGroundPartBounds")]
    sources.append(str(HERE / "ObjectTerrainBudgetReview.java"))
    commands = [
        ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options",
         "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), *sources],
        ["java", "-ea", "-Xmx768m", "-XX:ActiveProcessorCount=4", "-cp", str(classes) + ":" + cp,
         "com.yourname.radaraddon.dhground.client.ObjectTerrainBudgetReview"],
    ]
    for label, command in zip(("compile", "review"), commands):
        result = subprocess.run(command, cwd=args.output, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (args.output / (label + ".log")).write_text(result.stdout)
        print(result.stdout, end="", flush=True)
        if result.returncode:
            raise SystemExit(result.returncode)


if __name__ == "__main__":
    main()
