#!/usr/bin/env python3
"""Differentially execute original and refactored production mesh geometry, without a copied reference algorithm."""
import argparse
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent
PREFIX = Path("src/main/java/com/yourname/radaraddon/dhground")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-ref", default="f2c5e683aeba49a0005c8bf4c8e6d51cd4535ea8")
    parser.add_argument("--source-target", action="store_true")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="terrain-fine-refactor-") as folder:
        work = Path(folder)
        core, old, new = (work / s for s in ("core", "old", "new"))
        for d in (core, old, new): d.mkdir()
        fixture = work / "DhGroundConfig.java"
        fixture.write_text("package com.yourname.radaraddon.dhground; public final class DhGroundConfig { public static boolean meshAdaptive() { return true; } }\n")
        names = ["DhGroundTile", "DhGroundFine", "DhGroundSplit", "DhGroundMeshMath", "DhGroundColours", "DhGroundWater", "DhGroundFineSurface"]
        flags = ["-source", "17", "-target", "17", "-Xlint:-options"] if args.source_target else ["--release", "17"]
        compiler = ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", *flags, "-encoding", "UTF-8", "-proc:none"]
        subprocess.run(compiler + ["-d", str(core), *[str(ROOT / PREFIX / (n + ".java")) for n in names],
                                   str(fixture), str(HERE / "FineSurfaceRefactorReview.java")], check=True)
        for destination, baseline in ((old, True), (new, False)):
            files = []
            for name in ("DhGroundMeshTemplates", "DhGroundMeshSplit"):
                path = PREFIX / "client" / (name + ".java")
                if baseline:
                    source = work / (name + ".java")
                    source.write_bytes(subprocess.check_output(["git", "show", args.base_ref + ":" + str(path)], cwd=ROOT))
                else:
                    source = ROOT / path
                files.append(str(source))
            subprocess.run(compiler + ["-cp", str(core), "-d", str(destination), *files], check=True)
        return subprocess.run(["java", "-ea", "-cp", str(core), "FineSurfaceRefactorReview", str(old), str(new)]).returncode


if __name__ == "__main__":
    raise SystemExit(main())
