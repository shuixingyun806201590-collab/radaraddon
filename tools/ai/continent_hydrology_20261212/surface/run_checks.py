#!/usr/bin/env python3
"""Compile and run the narrowly scoped regressions against real MC 1.20.1 + Forge/Mixin dependency jars.

Required inputs are a Java 17 home, a text file containing the Mojmap Minecraft runtime classpath,
the directory with Forge/Mixin jars, and ASM 9 + launchwrapper jars for the transformer check.
No generated class, patched Minecraft jar, world, or game deployment is kept in the repository.
"""
import argparse
import json
import os
from pathlib import Path
import subprocess
import tempfile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java-home", required=True, type=Path)
    parser.add_argument("--classpath", required=True, type=Path)
    parser.add_argument("--forge-jars", required=True, type=Path)
    parser.add_argument("--mixin-deps", required=True, type=Path)
    args = parser.parse_args()
    evidence = Path(__file__).resolve().parent
    repo = evidence.parents[3]
    source = repo / "src/main/java/com/yourname/radaraddon"
    extras = sorted(args.forge_jars.resolve().glob("*.jar")) + sorted(args.mixin_deps.resolve().glob("*.jar"))
    cp = os.pathsep.join([args.classpath.read_text().strip(), *(str(p) for p in extras)])
    sources = [source / "worldgen/continent" / (name + ".java") for name in (
        "ContinentNaturalSurface", "ContinentGenerationSurface", "ContinentPlacementGuards", "ContinentFillGapsFeature",
        "ContinentRiverWaterFeature", "GapFill")]
    sources += [source / "mixin" / (name + ".java") for name in (
        "MixinNoiseBasedChunkGeneratorTerrain", "MixinContinentSurfaceFeatures", "MixinContinentStructurePlacement")]
    sources += [evidence / "ContinentSurfaceChecks.java", evidence / "ContinentMixinChecks.java"]
    java = args.java_home.resolve() / "bin/java"
    javac = args.java_home.resolve() / "bin/javac"

    def run(command, cwd, log):
        result = subprocess.run(command, cwd=cwd, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (evidence / log).write_text(result.stdout, encoding="utf-8")
        print(result.stdout, end="")
        if result.returncode:
            raise SystemExit(f"FAIL {log} exit={result.returncode}")

    with tempfile.TemporaryDirectory(prefix="continent-surface-") as temp:
        output = Path(temp)
        classes = output / "classes"
        classes.mkdir()
        run([str(javac), "-proc:none", "--release", "17", "-encoding", "UTF-8", "-cp", cp,
             "-sourcepath", str(repo / "src/main/java"), "-d", str(classes), *(str(p) for p in sources)], output, "compile.log")
        runtime = os.pathsep.join([str(classes), str(repo / "src/main/resources"), cp])
        run([str(java), "-Xmx2g", "-cp", runtime, "com.yourname.radaraddon.worldgen.continent.ContinentSurfaceChecks"], output, "run.log")
        config = {"required": True, "minVersion": "0.8", "package": "com.yourname.radaraddon.mixin",
                  "compatibilityLevel": "JAVA_17", "mixins": ["MixinNoiseBasedChunkGeneratorTerrain",
                  "MixinContinentSurfaceFeatures", "MixinContinentStructurePlacement"], "injectors": {"defaultRequire": 1}}
        (classes / "surface-mixins.json").write_text(json.dumps(config), encoding="utf-8")
        for mode in ("named", "srg"):
            run([str(java), "-Xmx1g", "-cp", runtime, "surfacecheck.ContinentMixinChecks", mode], output, f"mixin-{mode}.log")


if __name__ == "__main__":
    main()
