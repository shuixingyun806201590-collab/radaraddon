#!/usr/bin/env python3
"""Compile changed lifecycle/features/getter Mixin against real Minecraft 1.20.1 and real Sponge Mixin.

Only Forge event annotations/wrappers, unchanged setup constants, and project config are fixtures. They do not emulate
Minecraft, launch Forge, run features in a real level, or prove Mixin weaving. Runtime overlay behavior has its own suite.
"""
import argparse
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[3]
PREFIX = "com/yourname/radaraddon/"
GROUPS = {
    "worldgen/zone": ["ZoneDistanceTable", "ZoneTerrain", "ZoneFieldConstants", "TerrainWorldSnapshot", "TerrainWorldScope",
                      "TerrainPackPolicy", "ZoneTerrainEvents"],
    "worldgen/continent": ["ContinentGuide", "ContinentGuideBuilder", "ContinentTerrain", "ContinentField", "ContinentShaping",
                           "GuideMath", "GapFill", "ContinentRegion", "ContinentRegionDensity", "ContinentTransitionSampler",
                           "ContinentNativeColumns", "ContinentNoiseChunk", "ContinentNoStructures",
                           "ContinentWorldOverlay", "TerrainBaseFingerprint", "ContinentRouterReview", "ContinentTerrainEvents",
                           "ContinentRiverWaterFeature", "ContinentFillGapsFeature"],
    "campaign": ["CampaignZoneSpec", "CampaignSingleZone"],
    "mixin": ["MixinNoiseBasedChunkGeneratorTerrain"],
}
FIXTURES = {
    PREFIX + "RadarAddonMod.java": """package com.yourname.radaraddon;
public final class RadarAddonMod { public static final String MOD_ID="radaraddon";
 public static final org.slf4j.Logger LOGGER=com.mojang.logging.LogUtils.getLogger(); }
""",
    PREFIX + "campaign/CampaignZoneConfig.java": """package com.yourname.radaraddon.campaign;
public final class CampaignZoneConfig { public static CampaignSingleZone.Params params(){return CampaignSingleZone.Params.DEFAULT;} }
""",
    PREFIX + "worldgen/zone/ZoneTerrainSetup.java": """package com.yourname.radaraddon.worldgen.zone;
public final class ZoneTerrainSetup { public static final String PACK_ID=TerrainPackPolicy.LEGACY; }
""",
    PREFIX + "worldgen/continent/ContinentTerrainSetup.java": """package com.yourname.radaraddon.worldgen.continent;
public final class ContinentTerrainSetup { public static final String PACK_ID=com.yourname.radaraddon.worldgen.zone.TerrainPackPolicy.CONTINENT; }
""",
    "net/minecraftforge/eventbus/api/EventPriority.java": """package net.minecraftforge.eventbus.api;
public enum EventPriority { HIGHEST,HIGH,NORMAL,LOW,LOWEST,MONITOR }
""",
    "net/minecraftforge/eventbus/api/SubscribeEvent.java": """package net.minecraftforge.eventbus.api;
import java.lang.annotation.*; @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD)
public @interface SubscribeEvent { EventPriority priority() default EventPriority.NORMAL; }
""",
    "net/minecraftforge/fml/common/Mod.java": """package net.minecraftforge.fml.common;
import java.lang.annotation.*; public @interface Mod {
 @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.TYPE) public @interface EventBusSubscriber { String modid(); }
}
""",
}
for event in ("ServerAboutToStartEvent", "ServerStoppedEvent"):
    FIXTURES["net/minecraftforge/event/server/" + event + ".java"] = (
        "package net.minecraftforge.event.server; public final class " + event + " {"
        " private final net.minecraft.server.MinecraftServer server; public " + event
        + "(net.minecraft.server.MinecraftServer server){this.server=server;}"
        " public net.minecraft.server.MinecraftServer getServer(){return server;} }")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    output = args.output.resolve()
    classes = output / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir(parents=True)
    files = [str(ROOT / "src/main/java" / PREFIX / group / (name + ".java"))
             for group, names in GROUPS.items() for name in names]
    for name, content in FIXTURES.items():
        fixture = output / "fixtures" / name
        fixture.parent.mkdir(parents=True, exist_ok=True)
        fixture.write_text(content)
        files.append(str(fixture))
    cp = (args.runtime / "classpath.txt").read_text().strip() + ":" + str(args.runtime / "sponge-mixin-0.12.5+mixin.0.8.5.jar")
    result = subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                             "-Xlint:-options", "-proc:none", "-encoding", "UTF-8", "-cp", cp,
                             "-d", str(classes), *files], text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (output / "compile.log").write_text(result.stdout)
    print(result.stdout, end="")
    if result.returncode:
        raise SystemExit(result.returncode)
    (output / "classpath.txt").write_text(str(classes) + ":" + cp)
    print("LIFECYCLE_API_COMPILE PASS: real Minecraft feature/lifecycle APIs and real Mixin annotations; Forge boundary fixtures only")


if __name__ == "__main__":
    main()
