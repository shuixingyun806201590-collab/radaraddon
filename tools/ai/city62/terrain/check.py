"""Offline Java 17 old/new differential. Run from any directory with python tools/ai/city62/terrain/check.py.

Extract the actual density and water methods from both revisions. Only the codec, MC input
provider, region lookup and block storage use test doubles. No Gradle, game, mods or saves.
"""
from pathlib import Path
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
GEN = ROOT / "src/main/java/com/yourname/radaraddon/worldgen"
BASE = "9346068c7c6b214128ac2cdcf60c40bebeead36a"


def source(name, old):
    path = GEN / "continent" / (name + ".java")
    if old:
        spec = f"{BASE}:{path.relative_to(ROOT).as_posix()}"
        return subprocess.check_output(["git", "show", spec], cwd=ROOT).decode("utf-8")
    return path.read_text(encoding="utf-8")


def pair(old):
    tag = "Before" if old else "After"
    field = source("ContinentField", old)
    field = field[field.index("private static final class Scratch"):field.index("public DensityFunction mapAll")]
    field = field[:field.rindex("@Override")]
    surface = source("ContinentGenerationSurface", old)
    start = surface.index("static boolean protectedColumn")
    end = surface.index("public static void afterCarvers")
    mask = surface[start:end].split("/** Called after each carving step")[0]
    water = surface[surface.index("public static boolean fillWater"):]
    return (
        f"class {tag}Field extends DensityFixture {{\n" + field + "}\n"
        f"class {tag}Surface extends SurfaceFixture {{\n"
        "private static volatile Field additionalMaskField;\n" + mask + water
    )


def main():
    files = [GEN / "zone" / (n + ".java") for n in (
        "ZoneDistanceTable", "ZoneTerrain", "ZoneFieldConstants", "TerrainWorldSnapshot", "TerrainWorldScope")]
    files += [GEN / "continent" / (n + ".java") for n in (
        "ContinentGuideBuilder", "ContinentHydrologyBuilder", "GuideMath", "ContinentLakePlan",
        "ContinentGuide", "ContinentLake", "ContinentLakeIndex", "ContinentRegion", "ContinentShaping",
        "ContinentTerrain", "WonderColumn", "WonderErosion", "WonderHaven", "WonderLayout", "WonderMassifs",
        "WonderSite", "WonderWilds")]
    files.append(GEN.parent / "campaign" / "CampaignSingleZone.java")
    with tempfile.TemporaryDirectory(prefix="terrain62-") as tmp:
        source_pair = Path(tmp) / "Pair.java"
        source_pair.write_text(
            "package com.yourname.radaraddon.worldgen.continent;\n"
            "import com.yourname.radaraddon.worldgen.zone.*;\n"
            "import java.lang.ref.WeakReference;\nimport java.lang.reflect.Field;\nimport java.util.EnumSet;\n"
            + pair(True) + pair(False), encoding="utf-8")
        subprocess.run(["javac", "-J-Xmx160m", "-J-XX:ActiveProcessorCount=2", "-proc:none", "-encoding", "UTF-8",
                        "--release", "17", "-d", tmp, *files, HERE / "TerrainCheck.java", source_pair], check=True)
        subprocess.run(["java", "-Xmx160m", "-XX:ActiveProcessorCount=2", "-cp", tmp,
                        "com.yourname.radaraddon.worldgen.continent.TerrainCheck"], check=True)


if __name__ == "__main__":
    main()
