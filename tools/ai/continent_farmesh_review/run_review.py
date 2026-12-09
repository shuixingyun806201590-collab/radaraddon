#!/usr/bin/env python3
"""Compile real, dependency-free production classes and run independent behavior tests.

Optional --against-ref extracts production classes from that local git revision; the
same assertions are retained, so the baseline is expected to expose the regressions.
No Minecraft/Forge stubs are supplied, and this is not an in-game acceptance test.
"""
import argparse
from pathlib import Path
import shutil
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[3]
PREFIX = Path("src/main/java/com/yourname/radaraddon/dhground")
CLASSES = [
    "DhGroundTile", "DhGroundFine", "DhGroundSplit", "DhGroundMeshMath",
    "DhGroundColours", "DhGroundDiskCache", "DhGroundTruthApply", "DhGroundSurfaceRule",
]
NEW_HELPERS = ["DhGroundWater", "DhGroundFineSurface"]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--against-ref")
    parser.add_argument("--source-target", action="store_true",
                        help="Use source/target 17 on a JDK with no ct.sym; this does not verify the Java 17 platform API")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="continent-farmesh-review-compile-") as tmp:
        work = Path(tmp)
        sources = []
        for name in CLASSES:
            path = PREFIX / (name + ".java")
            dest = work / (name + ".java")
            if args.against_ref:
                content = subprocess.check_output(["git", "show", f"{args.against_ref}:{path}"], cwd=ROOT)
                dest.write_bytes(content)
            else:
                shutil.copyfile(ROOT / path, dest)
            sources.append(str(dest))
        for name in NEW_HELPERS:
            path = PREFIX / (name + ".java")
            dest = work / (name + ".java")
            if args.against_ref:
                found = subprocess.run(["git", "show", f"{args.against_ref}:{path}"], cwd=ROOT,
                                       stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
                if found.returncode:
                    continue
                dest.write_bytes(found.stdout)
            elif (ROOT / path).is_file():
                shutil.copyfile(ROOT / path, dest)
            else:
                continue
            sources.append(str(dest))
        review = Path(__file__).with_name("TerrainFarMeshReview.java")
        reviews = [str(review)]
        if not args.against_ref:
            reviews.append(str(Path(__file__).with_name("TerrainWaterGeometryReview.java")))
            reviews.append(str(Path(__file__).with_name("TerrainRetentionEpochReview.java")))
            reviews.append(str(Path(__file__).with_name("TerrainClientTruthReview.java")))
            reviews.append(str(Path(__file__).with_name("TerrainNarrowRiverReview.java")))
            for name in ("DhGroundMeshTruthLay", "DhGroundMeshLaid", "DhGroundMeshWait"):
                sources.append(str(ROOT / PREFIX / "client" / (name + ".java")))
        classes = work / "classes"
        classes.mkdir()
        language = ["-source", "17", "-target", "17", "-Xlint:-options"] if args.source_target else ["--release", "17"]
        subprocess.run(["javac", *language, "-encoding", "UTF-8", "-d", str(classes), *sources, *reviews], check=True)
        result = subprocess.run(["java", "-ea", "-cp", str(classes),
                                 "com.yourname.radaraddon.dhground.TerrainFarMeshReview"])
        if result.returncode or args.against_ref:
            return result.returncode
        for review_class in ("TerrainWaterGeometryReview", "TerrainRetentionEpochReview", "TerrainNarrowRiverReview"):
            result = subprocess.run(["java", "-ea", "-cp", str(classes),
                                     "com.yourname.radaraddon.dhground." + review_class])
            if result.returncode:
                return result.returncode
        return subprocess.run(["java", "-ea", "-cp", str(classes),
                               "com.yourname.radaraddon.dhground.client.TerrainClientTruthReview"]).returncode


if __name__ == "__main__":
    raise SystemExit(main())
