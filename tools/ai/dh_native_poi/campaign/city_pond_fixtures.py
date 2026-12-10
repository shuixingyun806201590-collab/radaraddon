#!/usr/bin/env python3
"""Run the actual pond component algorithm and compile its Minecraft adapter against official 1.20.1.
Only campaign services outside this change are fixtures; no net.minecraft class is substituted.
No live ServerLevel or Forge command dispatch claim.
"""
import argparse
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent

FIXTURES = {
 "com/yourname/radaraddon/dhground/DhGroundObjectServer.java": """package com.yourname.radaraddon.dhground;
import java.util.UUID; import net.minecraft.server.level.ServerLevel;
public final class DhGroundObjectServer {
 public static boolean prepareChunk(ServerLevel l,int x,int z,UUID owner){throw new AssertionError("no live source in pond component test");}
 public static void releasePrepared(ServerLevel l,int x,int z,UUID owner){throw new AssertionError("no live source in pond component test");}
 public static void changed(ServerLevel l,int x,int z){throw new AssertionError("no live source in pond component test");}
}""",
 "com/yourname/radaraddon/RadarAddonMod.java": """package com.yourname.radaraddon;
public final class RadarAddonMod { public static final org.slf4j.Logger LOGGER=org.slf4j.LoggerFactory.getLogger("pond-test"); }""",
 "com/yourname/radaraddon/campaign/city/CityFarms.java": """package com.yourname.radaraddon.campaign.city;
public final class CityFarms { public static final int OUT=24; }""",
 "com/yourname/radaraddon/campaign/city/CityPlan.java": """package com.yourname.radaraddon.campaign.city;
import java.util.*;
public class CityPlan {
 public int cx,cz,radius; public List<String> palette=new ArrayList<>(); public Set<Long> nature=new HashSet<>(),embankment=new HashSet<>();
 public List<double[]> railCurves=new ArrayList<>();
 public interface Each { void accept(int x,int y,int z,String state); }
 public void forEach(Each each){} public int size(){return 0;}
 public static long cell(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
 public static int cellX(long p){return (int)(p>>32);} public static int cellZ(long p){return (int)p;}
}""",
 "com/yourname/radaraddon/campaign/city/CityHeights.java": """package com.yourname.radaraddon.campaign.city;
public class CityHeights {
 public int x0,z0,size; public boolean wet(int x,int z){return false;} public int water(int x,int z){return 0;} public int ground(int x,int z){return 0;}
}""",
 "com/yourname/radaraddon/campaign/road/RoadGroundProbe.java": """package com.yourname.radaraddon.campaign.road;
public interface RoadGroundProbe { int KEEP=4; int classify(int x,int y,int z); }""",
 "com/yourname/radaraddon/campaign/BoundaryFixtures.java": """package com.yourname.radaraddon.campaign;
import net.minecraft.core.BlockPos; import net.minecraft.server.level.ServerLevel; import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState; import com.yourname.radaraddon.campaign.road.RoadGroundProbe;
import com.yourname.radaraddon.campaign.city.CityPlan;
class CampaignCityData {
 static final int SLOTS=24,BUILDING=2,BUILT=3;
 int[] state=new int[24],x=new int[24],z=new int[24],radius=new int[24],planner=new int[24]; long[] seed=new long[24];
 static CampaignCityData get(ServerLevel level){throw new UnsupportedOperationException("no live level test");}
}
class CampaignSavedData { boolean enabled=true,paused; CampaignConfig config=new CampaignConfig(); static final java.util.Map<ServerLevel,CampaignSavedData> WORLD=new java.util.IdentityHashMap<>(); static CampaignSavedData get(ServerLevel l){return WORLD.computeIfAbsent(l,k->new CampaignSavedData());} }
class CampaignConfig { double get(String key){return 128;} }
class CampaignCityBuild {
 static boolean undoing(int city){return false;}
 static CampaignRoadJournal journal(ServerLevel level,int city){throw new UnsupportedOperationException("no live command test");}
}
class CampaignCityFarWork {}
class CampaignRoadJournal {
 int zone=100;
 final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap prior=new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
 final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap placed=new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
 void note(BlockPos p,BlockState a,BlockState b){prior.putIfAbsent(p.asLong(),Block.getId(a));placed.put(p.asLong(),Block.getId(b));}
 void keep(BlockPos p){} void save(net.minecraft.server.MinecraftServer s){}
}
class CampaignRoadGround implements RoadGroundProbe { CampaignRoadGround(ServerLevel l){} public int classify(int x,int y,int z){return 0;} }
class CampaignProtection { static boolean locked(ServerLevel l,BlockPos p){return false;} }
class CampaignVillages { static boolean owns(ServerLevel l,BlockPos p){return false;} }
class CampaignRoads { static boolean placedByRoads(ServerLevel l,BlockPos p,BlockState s){return false;} }
class CampaignNatural { static boolean plant(BlockState s){return false;} static boolean ground(BlockState s){return false;} }
class CampaignRailBlocks {
 static boolean curve(ServerLevel l,double[] c){return false;} static void bind(ServerLevel l,BlockPos p,BlockState s,CityPlan plan){}
}
class CampaignCityFellLevel { CampaignCityFellLevel(ServerLevel l){} CampaignCityFellLevel(ServerLevel l,boolean remote){} }
class CampaignCityFelling {
 CampaignCityFelling(CampaignCityWork w,long c){} static boolean log(BlockState s){return false;} static boolean part(BlockState s){return false;}
 int step(CampaignCityFellLevel l,CampaignCityWork w,CampaignRoadJournal j,long c,int b,java.util.Set<Long> f){return 0;}
 boolean done(){return true;}
}
"""
}
