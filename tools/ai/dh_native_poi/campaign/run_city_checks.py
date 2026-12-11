#!/usr/bin/env python3
"""Exercise production remote-city iteration against official Minecraft classes.

The level, ticket service, road classification and planner are explicit test boundaries.
This does not substitute net.minecraft classes or claim an actual Forge server run.
"""
import os
import argparse
import importlib.util
from pathlib import Path
import shutil
import subprocess
from city_entry_fixtures import expand

ROOT = Path(__file__).resolve().parents[4]
HERE = Path(__file__).resolve().parent
P = "com/yourname/radaraddon/"


def make_fixtures():
    spec = importlib.util.spec_from_file_location("pond_fixture", HERE / "city_pond_fixtures.py")
    old = importlib.util.module_from_spec(spec); spec.loader.exec_module(old)
    fixtures = dict(old.FIXTURES)
    del fixtures[P + "campaign/city/CityHeights.java"]
    boundary = fixtures[P + "campaign/BoundaryFixtures.java"]
    boundary = boundary.replace("class CampaignCityFarWork {}", "")
    boundary = boundary.replace("class CampaignRoadGround implements RoadGroundProbe { CampaignRoadGround(ServerLevel l){} public int classify(int x,int y,int z){return 0;} }",
        "class CampaignRoadGround implements RoadGroundProbe { final ServerLevel level; CampaignRoadGround(ServerLevel l){level=l;} public int floor(int x,int z){return CityFarChecks.floor(level,x,z);} public int classify(int x,int y,int z){return CityFarChecks.classify(level,x,y,z);} }")
    boundary = boundary.replace("class CampaignRoads { static boolean placedByRoads(ServerLevel l,BlockPos p,BlockState s){return false;} }",
        "class CampaignRoads { static boolean placedByRoads(ServerLevel l,BlockPos p,BlockState s){return CityFarChecks.roadOwned(l,p);} }")
    boundary = boundary.replace("static boolean curve(ServerLevel l,double[] c){return false;}", "static boolean curve(ServerLevel l,double[] c){return CityFarChecks.curve(l,c);}")
    boundary = boundary.replace("class CampaignCityFellLevel { CampaignCityFellLevel(ServerLevel l){} CampaignCityFellLevel(ServerLevel l,boolean remote){} }", "")
    fixtures[P + "campaign/BoundaryFixtures.java"] = boundary
    fixtures[P + "campaign/city/CityPlanner.java"] = "package com.yourname.radaraddon.campaign.city; public final class CityPlanner {public static final int ENTRY_SLACK=64;}"
    fixtures[P + "campaign/CampaignCityFellWorld.java"] = """package com.yourname.radaraddon.campaign;
import net.minecraft.world.level.block.state.BlockState;
interface CampaignCityFellWorld {boolean loaded(int x,int z); int top(int x,int z); BlockState get(int x,int y,int z); boolean natural(int x,int y,int z); void clear(int x,int y,int z);}
"""
    fixtures[P + "dhground/DhGroundObjectServer.java"] = """package com.yourname.radaraddon.dhground;
import java.util.UUID; import net.minecraft.server.level.ServerLevel; import com.yourname.radaraddon.campaign.CityFarChecks;
public final class DhGroundObjectServer {
public static boolean observes(ServerLevel l,double x,double z,double extent){return CityFarChecks.observes(l,x,z,extent);}
public static boolean prepareChunk(ServerLevel l,int x,int z,UUID o){return CityFarChecks.prepare(l,x,z,o);}
public static void releasePrepared(ServerLevel l,int x,int z,UUID o){CityFarChecks.release(l,x,z,o);}
public static void changed(ServerLevel l,int x,int z){CityFarChecks.changed(l,x,z);}}
"""
    fixtures[P + "dhground/DhGroundConfig.java"] = """package com.yourname.radaraddon.dhground;
public final class DhGroundConfig {public static boolean cities=true,generate=true;
public static boolean meshObjectsCities(){return cities;} public static boolean meshObjectsGenerate(){return generate;}
public static double meshObjectsGenerationMaxMspt(){return 35.0;}}
"""
    fixtures = expand(fixtures)
    fixtures[P + "dh/DhPoiServer.java"] = """package com.yourname.radaraddon.dh;
import java.util.UUID;import net.minecraft.server.level.ServerLevel;import com.yourname.radaraddon.campaign.CityFarChecks;
public final class DhPoiServer {
public static boolean enabled=false,observing=true,budget=true;public static int claims,releases;
public static boolean available(ServerLevel l){return enabled;}public static boolean observes(ServerLevel l,double x,double z,double extent){return enabled&&observing;}
public static boolean hasBudget(ServerLevel l){return budget;}public static boolean prepareChunk(ServerLevel l,int x,int z,UUID owner){claims++;return CityFarChecks.prepare(l,x,z,owner);}
public static void releasePrepared(ServerLevel l,int x,int z,UUID owner){releases++;CityFarChecks.release(l,x,z,owner);}public static void changed(ServerLevel l,int x,int z){if(enabled)CityFarChecks.changed(l,x,z);}}
"""
    # These tests exercise the legacy DH/FarMesh paths; the actual construction backend has its own asynchronous tests.
    fixtures[P + "campaign/CampaignConstruction.java"] = """package com.yourname.radaraddon.campaign;
import net.minecraft.server.level.ServerLevel;import java.util.UUID;
final class CampaignConstruction {static boolean active;static int claims,releases;static boolean enabled(ServerLevel l){return active;}static boolean hasBudget(ServerLevel l){return true;}static boolean work(ServerLevel l){return true;}static boolean turn(ServerLevel l,int lane){return true;}static void family(UUID a,UUID b){}static boolean prepare(ServerLevel l,UUID o,long c){claims++;return l.getChunkSource().getChunkNow((int)c,(int)(c>>32))!=null;}static void release(ServerLevel l,UUID o,long c){releases++;}}
"""
    return fixtures


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--reference", type=Path, help="Missing sparse files, copied unchanged from the pinned full repository")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    out = args.output.resolve()
    classes = out / "classes"
    if classes.exists(): shutil.rmtree(classes)
    classes.mkdir(parents=True)
    fixtures = make_fixtures()
    base = ROOT / "src/main/java" / P / "campaign"
    files = [*base.glob("city/CityPond*.java"), *base.glob("CampaignCityPond*.java"),
             *[base / (n + ".java") for n in ("CampaignCityBuild", "CampaignCityWork", "CampaignCityFarWork", "CityFarWindow", "CampaignCityFellLevel", "CampaignFarLease", "CampaignFarPreparation")],
             HERE / "CityFarChecks.java", HERE / "NearShapeCompletionChecks.java", HERE / "ShapeEditBetweenSlicesChecks.java", HERE / "NativeCityRoutingChecks.java"]
    for name in ("city/CityHeights.java", "city/CityTerrain.java"):
        file = base / name
        if not file.exists() and args.reference: file = args.reference / "campaign" / name
        if not file.is_file(): raise SystemExit("Missing actual project source: " + name)
        files.append(file)
    for name, content in fixtures.items():
        file = out / "compile-fixtures" / name
        file.parent.mkdir(parents=True, exist_ok=True); file.write_text(content, encoding="utf-8"); files.append(file)
    cp = (args.runtime / "classpath.txt").read_text().strip()
    jobs = [
        ("compile", ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options",
                     "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), *map(str, files)]),
        ("checks", ["java", "-ea", "-Xmx768m", "-XX:ActiveProcessorCount=4", "-cp", str(classes) + os.pathsep + cp,
                    "com.yourname.radaraddon.campaign.NativeCityRoutingChecks"]),
        ("near-shapes", ["java", "-ea", "-Xmx768m", "-XX:ActiveProcessorCount=4", "-cp", str(classes) + os.pathsep + cp,
                    "com.yourname.radaraddon.campaign.NearShapeCompletionChecks"]),
        ("shape-edits", ["java", "-ea", "-Xmx768m", "-XX:ActiveProcessorCount=4", "-cp", str(classes) + os.pathsep + cp,
                    "com.yourname.radaraddon.campaign.ShapeEditBetweenSlicesChecks"]),
    ]
    for name, command in jobs:
        result = subprocess.run(command, cwd=out, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=120)
        (out / (name + ".txt")).write_text(result.stdout); print(result.stdout, end="", flush=True)
        if result.returncode: raise SystemExit(result.returncode)


if __name__ == "__main__": main()
