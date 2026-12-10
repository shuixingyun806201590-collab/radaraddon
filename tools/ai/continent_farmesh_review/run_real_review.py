#!/usr/bin/env python3
"""Clean-compile production terrain/API/road/projectile modules against genuine mapped Minecraft 1.20.1.

The runtime directory must contain classpath.txt (the official mapped server jar and its original libraries),
sponge-mixin-0.12.5+mixin.0.8.5.jar, and optionally out12345/guide.bin. No game/noise implementation is stubbed.
The one compile-only VS2 guard throws if called; live-level capture, Forge boot and GPU rendering are not tested.
"""
import argparse
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent
PREFIX = Path("src/main/java/com/yourname/radaraddon")
GROUPS = {
    "worldgen/zone": ["ZoneDistanceTable", "ZoneTerrain", "ZoneFieldConstants", "ZoneFieldFunction",
                      "TerrainWorldSnapshot", "TerrainWorldScope", "TerrainPackPolicy", "TerrainPackSelection"],
    "worldgen/continent": ["ContinentGuide", "ContinentGuideBuilder", "ContinentTerrain", "ContinentShaping",
                           "ContinentField", "GuideMath", "GapFill", "ContinentSurface", "ContinentRouterReview",
                           "ContinentRegion", "ContinentRegionDensity", "ContinentTransitionSampler", "ContinentWorldOverlay", "ContinentNativeColumns", "ContinentNoiseChunk", "ContinentNoStructures"],
    "dhground": ["DhGroundContinent", "DhGroundTile", "DhGroundFine", "DhGroundSplit", "DhGroundMeshMath",
                 "DhGroundColours", "DhGroundWater", "DhGroundFineSurface"],
    "munition/terrain": ["AmmoHeightColumn", "AmmoHeightCapture", "AmmoVanillaHeightColumn", "AmmoVanillaHeightSampler",
                         "AmmoVanillaHeightCapture", "AmmoDensityReview"],
    "campaign": ["CampaignSingleZone", "CampaignRoadNoise"],
    "mixin": ["MixinMinecraftServerTerrainPacks", "MixinNoiseBasedChunkGeneratorTerrain"],
}


def run(command, log, cwd):
    result = subprocess.run(command, cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    log.write_text(result.stdout)
    print(result.stdout, end="", flush=True)
    if result.returncode:
        raise SystemExit(result.returncode)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--source-target", action="store_true",
                        help="Use source/target 17 when the host JDK lacks ct.sym; does not verify Java 17 platform APIs")
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    runtime = args.runtime.resolve()
    work = (args.output or runtime / "independent-review").resolve()
    work.mkdir(parents=True, exist_ok=True)
    classes = work / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir()
    cp = (runtime / "classpath.txt").read_text().strip() + ":" + str(runtime / "sponge-mixin-0.12.5+mixin.0.8.5.jar")
    sources = [str(ROOT / PREFIX / group / (name + ".java")) for group, names in GROUPS.items() for name in names]
    # A complete checkout already has these originals. The sparse review checkout can supply identical baseline sources.
    for name in ("RoadArea", "RoadTerrain"):
        source = ROOT / PREFIX / "campaign/road" / (name + ".java")
        if not source.is_file():
            source = runtime / "real-project-dependencies/com/yourname/radaraddon/campaign/road" / (name + ".java")
        if not source.is_file():
            raise SystemExit("Missing unchanged project dependency: " + str(source))
        sources.append(str(source))
    fixture = work / "compile-fixtures/VS2ReflectionHelper.java"
    fixture.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(HERE / "fixtures/VS2ReflectionHelper.java.txt", fixture)
    sources.append(str(fixture))
    sources += [str(ROOT / "tools/ai/terr2/ContinentBench.java")]
    sources += [str(HERE / (name + ".java")) for name in ("TerrainPackApiReview", "ContinentProductionReview", "ContinentSurfaceReview")]
    flags = ["-source", "17", "-target", "17", "-Xlint:-options"] if args.source_target else ["--release", "17"]
    run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", *flags, "-encoding", "UTF-8", "-proc:none",
         "-cp", cp, "-d", str(classes), *sources], work / "compile.log", ROOT)
    cp = str(classes) + ":" + cp
    (work / "classpath.txt").write_text(cp)
    command = ["java", "-ea", "-Xmx2g", "-XX:ActiveProcessorCount=8", "-cp", cp]
    guide = runtime / "out12345/guide.bin"
    if not guide.is_file():
        run(command + ["ContinentBench", "all", "12345", str(guide.parent), "40", "guideonly"],
            work / "guide.log", work)
    for name, rest in [("TerrainPackApiReview", []),
                       ("com.yourname.radaraddon.worldgen.continent.ContinentSurfaceReview", []),
                       ("ContinentProductionReview", [str(guide)])]:
        run(command + [name, *rest], work / (name.rsplit(".", 1)[-1] + ".log"), work)
    print("REAL_REVIEW_COMPLETE: clean production module compile; real Minecraft generation; no Forge/GPU/full-mod claim")


if __name__ == "__main__":
    main()
