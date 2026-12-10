#!/usr/bin/env python3
"""Run complete production DhGroundMaker.make and packet codec on official mapped Minecraft 1.20.1.

The caller supplies the already downloaded runtime/classpath.txt and a matching guide.bin.
Minecraft density functions, biome source, generator, registries, FriendlyByteBuf and Netty are real.
Only Forge/config/server-budget/client-dispatch boundaries are fixtures; no sampling algorithm is copied.
This is not a Forge build, actual pack-loading test, GPU/game screenshot, or FPS benchmark.
"""
import argparse
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[3]
P = "com/yourname/radaraddon/"
SOURCES = [P + "dhground/" + name + ".java" for name in (
    "DhGroundMaker", "DhGroundColumnCache", "DhGroundContinent", "DhGroundWater", "DhGroundTile",
    "DhGroundColours", "DhGroundMeshMath", "DhGroundFine", "DhGroundFineSurface", "DhGroundSplit", "DhGroundTilesPacket",
    "DhGroundTruthApply", "DhGroundSurfaceRule", "DhGroundDiskCache",
)] + [P + "worldgen/continent/" + name + ".java" for name in (
    "ContinentField", "ContinentGuide", "ContinentGuideBuilder", "ContinentShaping", "ContinentTerrain",
    "ContinentSurface", "ContinentRegion", "ContinentRegionDensity", "ContinentWorldOverlay", "ContinentTransitionSampler",
    "ContinentNativeColumns", "ContinentNoiseChunk", "ContinentNoStructures", "GuideMath", "GapFill",
)] + [P + "worldgen/zone/" + name + ".java" for name in (
    "ZoneDistanceTable", "ZoneFieldConstants", "ZoneTerrain", "TerrainWorldSnapshot", "TerrainWorldScope",
)] + [P + "campaign/CampaignSingleZone.java"]

STUBS = {
    P + "RadarAddonMod.java": """package com.yourname.radaraddon;
public final class RadarAddonMod { public static final org.slf4j.Logger LOGGER=com.mojang.logging.LogUtils.getLogger(); }
""",
    P + "dhground/DhGroundConfig.java": """package com.yourname.radaraddon.dhground;
public final class DhGroundConfig {
 public static boolean VERIFY=true;
 public static boolean meshFinalDensity(){return true;}
 public static boolean meshFinalDensityCoast(){return true;}
 public static boolean meshAdaptive(){return true;}
 public static boolean verifyColumnCache(){return VERIFY;}
 public static boolean meshSharedClimate(){return false;}
 public static boolean meshBiomeLattice4(){return false;}
 public static boolean meshClimateLerp(){return false;}
 public static boolean meshClimateCheck(){return false;}
}
""",
    P + "dhground/DhGroundServer.java": """package com.yourname.radaraddon.dhground;
public final class DhGroundServer { static int adaptiveLevel(){return 2;} }
""",
    "net/minecraftforge/common/Tags.java": """package net.minecraftforge.common;
public final class Tags { public static final class Biomes {
 public static final net.minecraft.tags.TagKey<net.minecraft.world.level.biome.Biome> IS_SLOPE=tag("is_slope"), IS_PEAK=tag("is_peak");
 private static net.minecraft.tags.TagKey<net.minecraft.world.level.biome.Biome> tag(String s){return net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BIOME,new net.minecraft.resources.ResourceLocation("forge",s));}
} }
""",
    P + "dhground/DhGroundNetwork.java": """package com.yourname.radaraddon.dhground;
public final class DhGroundNetwork {
 public static final int FORMAT=11; public static final String CLIENT_HOOKS="unused-in-codec-test";
 static boolean sameFormat(int f,String what){return f==FORMAT;}
}
""",
    "net/minecraftforge/network/NetworkEvent.java": """package net.minecraftforge.network;
public final class NetworkEvent { public static final class Context {
 public void enqueueWork(Runnable r){throw new AssertionError("No game dispatch in codec test");}
 public void setPacketHandled(boolean handled){throw new AssertionError("No game dispatch in codec test");}
} }
""",
    P + "network/SafeClientDispatch.java": """package com.yourname.radaraddon.network;
public final class SafeClientDispatch { public static void run(String a,String b,Class<?> c,Object d){throw new AssertionError("No client in codec test");} }
""",
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--guide", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--source-target", action="store_true")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--timing", action="store_true", help="Only time cold transition/outside tiles with verification disabled; not the full regression suite")
    parser.add_argument("--cache-keys", action="store_true", help="With --timing, only make the transition tile and report its cached-column phases")
    parser.add_argument("--point", action="store_true", help="Only diagnose the fixed transition column's density/native blocks")
    parser.add_argument("--transition-table", action="store_true", help="Only print all 81 transition-column errors and sea classifications")
    parser.add_argument("--native-columns", action="store_true", help="Only compare the exact native buffer against fresh vanilla getBaseHeight calls")
    args = parser.parse_args()
    if args.cache_keys and not args.timing:
        parser.error("--cache-keys requires --timing")
    if sum((args.point, args.timing, args.transition_table, args.native_columns)) > 1:
        parser.error("Diagnostic modes are mutually exclusive")
    args.output.mkdir(parents=True, exist_ok=True)
    classes = args.output / "classes"
    classes.mkdir(exist_ok=True)
    fixture = args.output / "fixtures"
    files = [str(ROOT / "src/main/java" / name) for name in SOURCES]
    for name, body in STUBS.items():
        path = fixture / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body)
        files.append(str(path))
    files += [str(ROOT / "tools/ai/terr2/ContinentBench.java"), str(Path(__file__).with_name("FarMeshMakerReview.java"))]
    cp = (args.runtime / "classpath.txt").read_text().strip()
    flags = ["-source", "17", "-target", "17", "-Xlint:-options"] if args.source_target else ["--release", "17"]
    command = ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", *flags, "-encoding", "UTF-8", "-proc:none", "-cp", cp, "-d", str(classes), *files]
    compile = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (args.output / "compile.log").write_text(compile.stdout)
    print(compile.stdout, end="", flush=True)
    if compile.returncode:
        return compile.returncode
    (args.output / "classpath.txt").write_text(str(classes) + ":" + cp)
    if args.compile_only:
        return 0
    command = ["java", "-ea", "-Xms256m", "-Xmx1536m", "-cp", str(classes) + ":" + cp, "FarMeshMakerReview", str(args.guide)]
    if args.timing:
        command.append("timing-keys" if args.cache_keys else "timing")
    elif args.point:
        command.append("point")
    elif args.transition_table:
        command.append("transition-table")
    elif args.native_columns:
        command.append("native-columns")
    result = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, cwd=args.output)
    (args.output / "review.log").write_text(result.stdout)
    print(result.stdout, end="", flush=True)
    return result.returncode


if __name__ == "__main__":
    raise SystemExit(main())
