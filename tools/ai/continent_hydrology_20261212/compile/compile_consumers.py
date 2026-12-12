#!/usr/bin/env python3
"""Joint Java 17 compilation of continent generation, Forge event glue, Mixins and DH consumption.

This is deliberately a scoped compile, not a full mod build, Forge boot, Mixin transform or behavior test.
All Minecraft, Forge and Mixin types come from real jars. Only three unrelated global registration
entry points are explicit API facades; no world-generation, persistence or chunk logic is substituted.
"""
from pathlib import Path
import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
REL = Path("src/main/java/com/yourname/radaraddon")
GROUPS = {
    "worldgen/zone": ["ZoneTerrain", "ZoneDistanceTable", "ZoneFieldConstants", "TerrainWorldSnapshot",
                      "TerrainWorldScope", "TerrainPackPolicy"],
    "campaign": ["CampaignSingleZone", "CampaignZoneSpec", "CampaignZoneConfig"],
    "dhground": ["DhGroundContinent", "DhGroundTile", "DhGroundFine", "DhGroundWater", "DhGroundColours",
                 "DhGroundMeshMath", "DhGroundFineSurface", "DhGroundSplit"],
    "mixin": ["MixinNoiseBasedChunkGeneratorTerrain", "MixinContinentSurfaceFeatures",
              "MixinContinentStructurePlacement", "MixinNoiseChunkWrapped"],
}
FACADE_REASONS = {
    "com/yourname/radaraddon/RadarAddonMod.java": "MOD_ID and actual SLF4J logger only; excludes unrelated mod registration",
    "com/yourname/radaraddon/worldgen/continent/ContinentTerrainSetup.java":
        "PACK_ID only, delegated to the real TerrainPackPolicy; excludes unmodified Forge pack registration",
    "com/yourname/radaraddon/worldgen/zone/ZoneTerrainSetup.java":
        "PACK_ID only, delegated to the real TerrainPackPolicy; excludes unmodified Forge pack registration",
}
FORGE_JARS = ("eventbus.jar", "fmlcore.jar", "fmlloader.jar", "forge-universal.jar", "javafmllanguage.jar", "mixin.jar")


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path,
                        default=Path("/workspace/scratch/6437c2debb1a/weather-vis3-runtime"))
    parser.add_argument("--forge-runtime", type=Path,
                        default=Path("/workspace/scratch/20230d39fc63/validation-runtime"))
    parser.add_argument("--jdk", type=Path)
    parser.add_argument("--extra-classpath", action="append", default=[],
                        help="Additional real dependency jar(s); repeatable, os.pathsep separated")
    args = parser.parse_args()
    runtime = args.runtime.resolve()
    jdk = args.jdk or Path((runtime / "jdk-home.txt").read_text().strip())
    cp_paths = [Path(s) for s in (runtime / "classpath.txt").read_text().strip().split(os.pathsep)]
    cp_paths += [args.forge_runtime / name for name in FORGE_JARS]
    for extra in args.extra_classpath:
        cp_paths += [Path(s) for s in extra.split(os.pathsep)]
    # Optional real transitive dependencies downloaded with this task's reproducible setup.
    cp_paths += sorted((args.forge_runtime / "dependencies").glob("*.jar"))
    missing = [str(p) for p in cp_paths if not p.is_file()]
    if missing:
        raise SystemExit("Missing real runtime jars: " + ", ".join(missing))
    production = sorted(p for p in (ROOT / REL / "worldgen/continent").glob("*.java")
                        if p.name != "ContinentTerrainSetup.java")
    production += [ROOT / REL / group / (name + ".java") for group, names in GROUPS.items() for name in names]
    facades = [HERE / "facades" / p for p in FACADE_REASONS]
    missing = [str(p) for p in production + facades if not p.is_file()]
    if missing:
        raise SystemExit("Missing source files: " + ", ".join(missing))
    source_manifest = {str(p.relative_to(ROOT)): sha(p) for p in production}
    build = HERE / "build"
    classes = build / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir(parents=True)
    empty_sourcepath = build / "empty-sourcepath"
    empty_sourcepath.mkdir(exist_ok=True)
    command = [str(jdk / "bin/javac"), "-proc:none", "-implicit:none", "-encoding", "UTF-8", "--release", "17",
               "-sourcepath", str(empty_sourcepath), "-cp", os.pathsep.join(map(str, cp_paths)), "-d", str(classes),
               *map(str, production), *map(str, facades)]
    (build / "command.json").write_text(json.dumps(command, indent=2) + "\n")
    result = subprocess.run(command, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    (build / "javac.log").write_text(result.stdout)
    (HERE / "javac.log").write_text(result.stdout)
    print(result.stdout, end="")
    after = {str(p.relative_to(ROOT)): sha(p) for p in production}
    unchanged = source_manifest == after
    report = {
        "scope": "Joint continent, Forge event glue, Mixins and DH consumer compilation",
        "javaRelease": 17,
        "wholeModCompile": False,
        "forgeStartup": False,
        "mixinTransformation": False,
        "behaviorTests": False,
        "productionSourceCount": len(production),
        "productionSourcesUnchangedDuringCompile": unchanged,
        "productionSources": source_manifest,
        "facades": {name: {"reason": reason, "sha256": sha(HERE / "facades" / name)}
                    for name, reason in FACADE_REASONS.items()},
        "classpath": [{"path": str(p.resolve()), "sha256": sha(p)} for p in cp_paths],
        "javacExitCode": result.returncode,
        "generatedClassCount": len(list(classes.rglob("*.class"))),
    }
    (build / "manifest.json").write_text(json.dumps(report, indent=2) + "\n")
    summary = {key: report[key] for key in ("scope", "javaRelease", "wholeModCompile", "forgeStartup",
        "mixinTransformation", "behaviorTests", "productionSourceCount", "productionSourcesUnchangedDuringCompile",
        "facades", "javacExitCode", "generatedClassCount")}
    summary["status"] = "PASS" if unchanged and result.returncode == 0 else "FAIL"
    summary["productionSourceSetSha256"] = hashlib.sha256(json.dumps(source_manifest, sort_keys=True).encode()).hexdigest()
    summary["classpathSetSha256"] = hashlib.sha256(json.dumps(report["classpath"], sort_keys=True).encode()).hexdigest()
    summary["javacLogSha256"] = sha(HERE / "javac.log")
    summary["keyRealConsumers"] = ["ContinentTerrainEvents", "ContinentWorldOverlay", "ContinentField",
        "ContinentSurface", "ContinentGenerationSurface", "ContinentPlacementGuards", "DhGroundContinent"]
    (HERE / "result.json").write_text(json.dumps(summary, indent=2) + "\n")
    if not unchanged:
        raise SystemExit("Production source changed while compiling; rerun against stable sources")
    if result.returncode:
        raise SystemExit(result.returncode)
    print(f"JOINT_COMPILE_PASS: {len(production)} real production sources + {len(facades)} explicit registration facades; "
          f"{report['generatedClassCount']} class files; not a full mod build")


if __name__ == "__main__":
    main()
