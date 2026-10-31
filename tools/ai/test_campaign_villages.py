#!/usr/bin/env python3
"""Compile the real village tick/planner/journal against a tiny loaded-world boundary. Not a Forge runtime test."""
from pathlib import Path
import os, subprocess, tempfile, json, re
ROOT=Path(__file__).resolve().parents[2]
from campaign_village_test_support import java_environment
JDK,CP=java_environment([('com.google.code.gson','gson'),('com.mojang','brigadier')])
STUB={
'net.minecraft.core.BlockPos':'''public record BlockPos(int x,int y,int z){public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}public static BlockPos containing(net.minecraft.world.phys.Vec3 v){return new BlockPos((int)Math.floor(v.x),(int)Math.floor(v.y),(int)Math.floor(v.z));}public long asLong(){return ((long)(x&0x3ffffff)<<38)|((long)(z&0x3ffffff)<<12)|(y&4095);}public static BlockPos of(long p){return new BlockPos((int)(p>>38),(int)(p<<52>>52),(int)(p<<26>>38));}}''',
'net.minecraft.world.phys.Vec3':'''public class Vec3{public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}''',
'net.minecraft.resources.ResourceLocation':'''public record ResourceLocation(String namespace,String path){}''',
'net.minecraft.tags.BlockTags':'''public class BlockTags{public static final String DIRT="dirt",SAND="sand",LEAVES="leaves";}''',
'net.minecraft.core.Direction':'''public enum Direction{NORTH,EAST,SOUTH,WEST;public static Direction getNearest(int x,int y,int z){return Math.abs(x)>Math.abs(z)?x>0?EAST:WEST:z>0?SOUTH:NORTH;}}''',
'net.minecraft.core.registries.Registries':'''public class Registries{public static final Object BLOCK=new Object();}''',
'net.minecraft.world.level.Level':'''public class Level{public static final Object OVERWORLD=new Object();}''',
'net.minecraft.world.level.levelgen.Heightmap':'''public class Heightmap{public enum Types{MOTION_BLOCKING_NO_LEAVES}}''',
'net.minecraft.world.level.block.Rotation':'''public enum Rotation{NONE,CLOCKWISE_90,CLOCKWISE_180,COUNTERCLOCKWISE_90}''',
'net.minecraft.world.level.block.StairBlock':'''public class StairBlock{public static final Object FACING=new Object();}''',
'net.minecraft.world.level.block.Block':'''public record Block(String id){public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(id);}}''',
'net.minecraft.world.level.block.Blocks':'''public class Blocks{public static final Block AIR=new Block("minecraft:air"),DIRT=new Block("minecraft:dirt"),STONE=new Block("minecraft:stone"),GRAVEL=new Block("minecraft:gravel"),CLAY=new Block("minecraft:clay"),SNOW_BLOCK=new Block("minecraft:snow_block"),TERRACOTTA=new Block("minecraft:terracotta"),DEEPSLATE=new Block("minecraft:deepslate"),COBBLESTONE=new Block("minecraft:cobblestone"),COBBLESTONE_STAIRS=new Block("minecraft:cobblestone_stairs");}''',
'net.minecraft.world.level.block.state.TestFluid':'''public record TestFluid(boolean empty){public boolean isEmpty(){return empty;}}''',
'net.minecraft.world.level.block.state.BlockState':'''import net.minecraft.world.level.block.*;public record BlockState(String id){public boolean is(Block b){return id.equals(b.id());}public boolean is(String t){return id.contains(t);}public boolean isAir(){return id.equals("minecraft:air");}public boolean canBeReplaced(){return isAir()||id.contains("grass");}public TestFluid getFluidState(){return new TestFluid(!id.contains("water"));}public boolean hasBlockEntity(){return id.contains("chest");}public BlockState rotate(Rotation r){return this;}public BlockState setValue(Object k,Object v){return this;}}''',
'net.minecraft.commands.arguments.blocks.BlockStateParser':'''public class BlockStateParser{public record Result(net.minecraft.world.level.block.state.BlockState blockState){}public static Result parseForBlock(Object h,com.mojang.brigadier.StringReader r,boolean b){return new Result(new net.minecraft.world.level.block.state.BlockState(r.getRemaining()));}}''',
'net.minecraft.world.level.chunk.LevelChunk':'''import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.state.BlockState;public class LevelChunk{final ServerLevel l;final int cx,cz;public LevelChunk(ServerLevel l,int x,int z){this.l=l;cx=x;cz=z;}public BlockState getBlockState(BlockPos p){return l.state(p);}public Object getBlockEntity(BlockPos p){return l.state(p).hasBlockEntity()?this:null;}public int getHeight(Object t,int x,int z){return l.height((cx<<4)+x,(cz<<4)+z);}}''',
'net.minecraft.server.level.TestSource':'''public record TestSource(ServerLevel l){public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x,int z){return l.unloaded.contains(x+":"+z)?null:new net.minecraft.world.level.chunk.LevelChunk(l,x,z);}}''',
'net.minecraft.server.level.TestResources':'''public class TestResources{public java.io.Reader openAsReader(net.minecraft.resources.ResourceLocation p)throws java.io.IOException{return java.nio.file.Files.newBufferedReader(java.nio.file.Path.of(System.getProperty("root"),"src/main/resources/data",p.namespace(),p.path()));}}''',
'net.minecraft.server.level.TestServer':'''public class TestServer{public TestResources getResourceManager(){return new TestResources();}}''',
'net.minecraft.server.level.TestStorage':'''public class TestStorage{public Object value;@SuppressWarnings("unchecked")public <T>T computeIfAbsent(java.util.function.Function<net.minecraft.nbt.CompoundTag,T> a,java.util.function.Supplier<T>b,String name){if(value==null)value=b.get();return (T)value;}}''',
'net.minecraft.server.level.ServerLevel':'''import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;public class ServerLevel extends net.minecraft.world.level.Level{public final Map<BlockPos,BlockState> world=new HashMap<>();public final Set<String> unloaded=new HashSet<>();public final TestStorage storage=new TestStorage();public boolean live=true,water=false,protect=false;public long seed=12;public int slope=0,writes,roadY=65;public Object dimension(){return OVERWORLD;}public long getSeed(){return seed;}public TestStorage getDataStorage(){return storage;}public TestSource getChunkSource(){return new TestSource(this);}public TestServer getServer(){return new TestServer();}public Object holderLookup(Object o){return o;}public int getMaxBuildHeight(){return 512;}public BlockState state(BlockPos p){if(unloaded.contains((p.x()>>4)+":"+(p.z()>>4)))throw new AssertionError("unloaded read");return world.getOrDefault(p,p.y()<=ground(p.x(),p.z())?(water?new BlockState("minecraft:water"):Blocks.DIRT.defaultBlockState()):Blocks.AIR.defaultBlockState());}public int ground(int x,int z){return 64+(slope==0?0:Math.floorDiv(x,slope));}public int height(int x,int z){int y=ground(x,z);for(var e:world.entrySet())if(e.getKey().x()==x&&e.getKey().z()==z&&!e.getValue().isAir())y=Math.max(y,e.getKey().y());return y;}public boolean setBlock(BlockPos p,BlockState s,int flags){world.put(p,s);writes++;return true;}}''',
'net.minecraft.nbt.Tag':'''public class Tag{public static final int TAG_COMPOUND=10;}''',
'net.minecraft.nbt.ListTag':'''public class ListTag extends Tag implements Iterable<Tag>{private final java.util.List<Tag> a=new java.util.ArrayList<>();public void add(Tag t){a.add(t);}public java.util.Iterator<Tag>iterator(){return a.iterator();}}''',
'net.minecraft.nbt.CompoundTag':'''public class CompoundTag extends Tag{private final java.util.Map<String,Object> m=new java.util.HashMap<>();public void putLongArray(String k,long[]v){m.put(k,v);}public long[]getLongArray(String k){return (long[])m.getOrDefault(k,new long[0]);}public void putInt(String k,int v){m.put(k,v);}public int getInt(String k){return ((Number)m.getOrDefault(k,0)).intValue();}public void putLong(String k,long v){m.put(k,v);}public long getLong(String k){return ((Number)m.getOrDefault(k,0)).longValue();}public void putString(String k,String v){m.put(k,v);}public String getString(String k){return (String)m.getOrDefault(k,"");}public void putBoolean(String k,boolean v){m.put(k,v);}public boolean getBoolean(String k){return Boolean.TRUE.equals(m.get(k));}public void put(String k,Tag t){m.put(k,t);}public CompoundTag getCompound(String k){return (CompoundTag)m.getOrDefault(k,new CompoundTag());}public ListTag getList(String k,int t){return (ListTag)m.getOrDefault(k,new ListTag());}}''',
'net.minecraft.nbt.NbtUtils':'''public class NbtUtils{public static CompoundTag writeBlockState(net.minecraft.world.level.block.state.BlockState s){CompoundTag t=new CompoundTag();t.putString("id",s.id());return t;}public static net.minecraft.world.level.block.state.BlockState readBlockState(Object h,CompoundTag t){return new net.minecraft.world.level.block.state.BlockState(t.getString("id"));}}''',
'net.minecraft.world.level.saveddata.SavedData':'''public abstract class SavedData{public void setDirty(){}public abstract net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag t);}''',
'com.yourname.radaraddon.RadarAddonMod':'''public class RadarAddonMod{public static final TestLog LOGGER=new TestLog();}''',
'com.yourname.radaraddon.TestLog':'''public class TestLog{public void error(String s,Object a,Object b,Exception e){throw new AssertionError(s,e);}}''',
'com.yourname.radaraddon.vs2.VS2ReflectionHelper':'''public class VS2ReflectionHelper{public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return l.live;}public static boolean isShipyardClaimChunk(net.minecraft.server.level.ServerLevel l,int x,int z){return false;}}''',
'com.yourname.radaraddon.campaign.CampaignNode':'''public class CampaignNode{public int id,zone;public String type="DEPOT";public boolean placed=true,placing,disabled;public net.minecraft.world.phys.Vec3 pos=new net.minecraft.world.phys.Vec3(0,65,0);}''',
'com.yourname.radaraddon.campaign.CampaignKind':'''public class CampaignKind{public boolean mobile(){return false;}}''',
'com.yourname.radaraddon.campaign.CampaignUnit':'''public class CampaignUnit{public boolean retired;public CampaignKind kind=new CampaignKind();public net.minecraft.world.phys.Vec3 pos=new net.minecraft.world.phys.Vec3(0,65,0);public boolean alive(){return true;}}''',
'com.yourname.radaraddon.campaign.CampaignSavedData':'''public class CampaignSavedData{public long clock;public boolean enabled=true,paused=false;public final java.util.Map<Integer,CampaignNode> nodes=new java.util.LinkedHashMap<>();public final java.util.Map<Integer,CampaignUnit>units=new java.util.HashMap<>();public final TestConfig config=new TestConfig();}''',
'com.yourname.radaraddon.campaign.TestConfig':'''public class TestConfig{public double roads=1;public double get(String k){return roads;}}''',
'com.yourname.radaraddon.campaign.CampaignBases':'''public class CampaignBases{public static double nearFlat(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 v){return 0;}public static int extent(CampaignKind k){return 7;}}''',
'com.yourname.radaraddon.campaign.CampaignBudget':'''public class CampaignBudget{public static boolean take(){return true;}}''',
'com.yourname.radaraddon.campaign.CampaignVehicles':'''public class CampaignVehicles{public static boolean vehicle(CampaignKind k){return false;}}''',
'com.yourname.radaraddon.campaign.CampaignProtection':'''public class CampaignProtection{public static boolean locked(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.protect;}}''',
'com.yourname.radaraddon.campaign.CampaignTerrain':'''public class CampaignTerrain{public static boolean protectedArea(net.minecraft.server.level.ServerLevel l,int x,int z){return l.protect;}}''',
'com.yourname.radaraddon.campaign.CampaignRoadQuery':'''import com.yourname.radaraddon.campaign.road.*;import net.minecraft.server.level.ServerLevel;public class CampaignRoadQuery{public static final int ROAD=1;public static boolean built=true,half=false,blockedWest=false,eastOnly=false,absent=false;public static RoadGraph graph(ServerLevel l,int zone){return absent?null:CampaignRoads.graph;}public static RoadParams params(){return new RoadParams();}public static boolean isPlanned(ServerLevel l,int x,int z){double r=Math.hypot(x,z);return (!half||z<=0)&&r>=30&&r<=34;}public static boolean isRoad(ServerLevel l,int x,int z){return built&&(!blockedWest||x>=-24)&&(!eastOnly||x>=20)&&isPlanned(l,x,z);}public static int builtClass(ServerLevel l,int x,int z){return isRoad(l,x,z)?ROAD:0;}}''',
'com.yourname.radaraddon.campaign.CampaignRoads':'''import com.yourname.radaraddon.campaign.road.*;public class CampaignRoads{public static final RoadGraph graph=new RoadGraph();public static CampaignRoads builder(int z){return new CampaignRoads();}public RoadLine line(RoadEdge e){return e.line;}}''',
'com.yourname.radaraddon.campaign.road.RoadParams':'''public class RoadParams{public int verge=1,cutWiden=2,batter=4,treeReach=3;}''',
'com.yourname.radaraddon.campaign.road.RoadGraph':'''public class RoadGraph{public java.util.List<RoadEdge>edges=new java.util.ArrayList<>();public RoadGraph(){edges.add(new RoadEdge());}}''',
'com.yourname.radaraddon.campaign.road.RoadEdge':'''public class RoadEdge{public final RoadLine line=new RoadLine();public boolean usable(){return true;}}''',
'com.yourname.radaraddon.campaign.road.RoadLine':'''public class RoadLine{public int n=360;public int[]x=new int[n],y=new int[n],z=new int[n];public byte[]kind=new byte[n];public RoadLine(){for(int i=0;i<n;i++){double a=i*Math.PI/180;x[i]=(int)Math.round(Math.cos(a)*32);z[i]=(int)Math.round(Math.sin(a)*32);y[i]=65;}}}''',
'com.yourname.radaraddon.campaign.road.RoadKind':'''public class RoadKind{public static boolean built(byte k){return k!=6;}public static boolean elevated(byte k){return k==4;}}'''
}
HARNESS=r'''package com.yourname.radaraddon.campaign;
import java.util.*;import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.phys.*;import net.minecraft.nbt.*;
public class VillageHarness{
 static int checks;static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 static CampaignSavedData data(String type){CampaignSavedData d=new CampaignSavedData();CampaignNode n=new CampaignNode();n.type=type;d.nodes.put(0,n);return d;}
 static void ticks(ServerLevel l,CampaignSavedData d,int count){for(int i=0;i<count;i++){d.clock++;int before=l.writes;CampaignVillages.tick(l,d);check(l.writes-before<=64,"per tick budget");}}
 static boolean connected(ServerLevel l,CampaignVillageLink link){Set<BlockPos> seen=new HashSet<>();ArrayDeque<BlockPos> todo=new ArrayDeque<>();todo.add(link.door());while(!todo.isEmpty()&&seen.size()<2000){BlockPos p=todo.remove();if(!seen.add(p))continue;for(int[] v:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){BlockPos q=new BlockPos(p.x()+v[0],64,p.z()+v[1]);if(CampaignRoadQuery.isRoad(l,q.x(),q.z()))return true;BlockState saved=CampaignVillageData.get(l).paths.get(q.asLong());if(saved!=null&&saved.equals(l.state(q)))todo.add(q);}}return false;}
 static int structures(ServerLevel l){return (int)l.world.values().stream().filter(s->s.id().contains("planks")).count();}
 public static void main(String[]args){
  for(int v=0;v<3;v++)for(int slot=0;slot<5;slot++){int[] p=CampaignVillageLayout.offset(slot,v,0);check(Math.hypot(p[0],p[1])>55,"village outside full ring clearance");}
  check(CampaignVillageLayout.weaponPad(64,66,65),"small pad slope allowed");check(!CampaignVillageLayout.weaponPad(64,70,65),"no hillside excavation");check(!CampaignVillageLayout.weaponPad(57,65,65),"no deep foundation");
  for(int variant=0;variant<3;variant++)for(String type:new String[]{"PAC","RADAR","COASTAL","DEPOT","STRIKE"}){
   ServerLevel l=new ServerLevel();while(CampaignVillageLayout.variant(CampaignVillageLayout.seed(l.seed,0,0,0))!=variant)l.seed++;CampaignSavedData d=data(type);ticks(l,d,4500);CampaignVillageSite site=CampaignVillageData.get(l).sites.values().iterator().next();int expected=0;try{for(String id:CampaignVillageLayout.buildings(type,site.variant)){CampaignVillageTemplate t=new CampaignVillageTemplate(l,id);for(int[] b:t.blocks)if(t.palette.get(b[3]).id().contains("planks"))expected++;}}catch(Exception e){throw new AssertionError(e);}check(structures(l)==expected,"all real structures on full ring "+type+" expected="+expected+" actual="+structures(l));check(site.slot==CampaignVillageLayout.buildings(type,site.variant).length,"all slots resolved "+type);check(site.compacted,"completed journal compacted");
   int count=l.writes;CompoundTag saved=CampaignVillageData.get(l).save(new CompoundTag());l.storage.value=CampaignVillageData.load(l,saved);ticks(l,d,100);check(l.writes==count,"save load no rebuild "+type);
   BlockPos demolished=l.world.keySet().iterator().next();l.world.put(demolished,Blocks.AIR.defaultBlockState());ticks(l,d,100);check(l.state(demolished).isAir(),"player demolition retained");
   for(BlockPos p:l.world.keySet())check(!CampaignRoadQuery.isPlanned(l,p.x(),p.z()),"no road overwrite");
   System.out.println(type+" blocks="+l.world.size()+" slots="+site.slot+" variant="+site.variant);
  }
  ServerLevel paused=new ServerLevel();CampaignSavedData pd=data("DEPOT");pd.paused=true;ticks(paused,pd,50);check(paused.writes==0,"paused no generation");pd.paused=false;paused.live=false;ticks(paused,pd,50);check(paused.writes==0,"fake level no generation");
  ServerLevel wet=new ServerLevel();wet.water=true;CampaignSavedData wd=data("DEPOT");ticks(wet,wd,1500);check(wet.writes==0,"water rejected");
  ServerLevel protectedWorld=new ServerLevel();protectedWorld.protect=true;ticks(protectedWorld,data("STRIKE"),1500);check(protectedWorld.writes==0,"protected player site unchanged");
  ServerLevel cliff=new ServerLevel();cliff.slope=1;ticks(cliff,data("RADAR"),1500);check(cliff.writes==0,"cliff unchanged");
  ServerLevel unloaded=new ServerLevel();CampaignSavedData ud=data("DEPOT");for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++)unloaded.unloaded.add(x+":"+z);ticks(unloaded,ud,1000);CampaignVillageSite us=CampaignVillageData.get(unloaded).sites.values().iterator().next();check(us.attempt==0&&us.slot==0&&unloaded.writes==0,"unloaded plots wait not reject");unloaded.unloaded.clear();ticks(unloaded,ud,4500);check(structures(unloaded)>150,"resume after chunks load");
  ServerLevel raised=new ServerLevel();for(var e:CampaignRoads.graph.edges)Arrays.fill(e.line.y,110);ticks(raised,data("DEPOT"),2000);check(raised.writes==0,"no footpath into shadow of high road");for(var e:CampaignRoads.graph.edges)Arrays.fill(e.line.y,65);
  ServerLevel pending=new ServerLevel();CampaignRoadQuery.built=false;CampaignSavedData nd=data("DEPOT");ticks(pending,nd,1000);check(pending.writes==0,"wait for road builder");CampaignVillageSite ns=CampaignVillageData.get(pending).sites.values().iterator().next();check(ns.slot==0&&ns.attempt==0,"unbuilt road never exhausts plots");CampaignRoadQuery.built=true;ticks(pending,nd,4500);check(structures(pending)>150,"road build unlocks construction");
  ServerLevel pathOnly=new ServerLevel();CampaignSavedData pod=data("DEPOT");pathOnly.unloaded.add("-2:-2");ticks(pathOnly,pod,1000);CampaignVillageSite pos=CampaignVillageData.get(pathOnly).sites.values().iterator().next();check(pos.slot==0&&pos.attempt==0&&pathOnly.writes==0,"path-only unloaded waits without attempts");pathOnly.unloaded.clear();ticks(pathOnly,pod,4500);check(structures(pathOnly)>150,"path resumes when loaded");
  CampaignRoadQuery.blockedWest=true;ServerLevel alternate=new ServerLevel();ticks(alternate,data("DEPOT"),4500);check(structures(alternate)>150,"blocked closest road chooses alternative built road");CampaignRoadQuery.blockedWest=false;
  CampaignRoadQuery.eastOnly=true;ServerLevel crossUnbuilt=new ServerLevel();ticks(crossUnbuilt,data("DEPOT"),4500);check(structures(crossUnbuilt)>150,"blocked section across route eventually uses safe local path");CampaignRoadQuery.eastOnly=false;
  CampaignRoadQuery.half=true;ServerLevel half=new ServerLevel();ticks(half,data("DEPOT"),4500);check(structures(half)>150,"half ring supports real houses");System.out.println("half ring blocks="+half.world.size());CampaignRoadQuery.half=false;
  CampaignRoadQuery.built=false;ServerLevel blocked=new ServerLevel();ticks(blocked,data("DEPOT"),4500);check(structures(blocked)>150,"permanently blocked road falls back to local village paths");CampaignVillageSite delayed=CampaignVillageData.get(blocked).sites.values().iterator().next();check(delayed.links.size()==5,"fallback saves all deferred entrances");List<CampaignVillageLink> delayedEntrances=new ArrayList<>(delayed.links);int houseCount=structures(blocked),beforeLink=blocked.writes;blocked.storage.value=CampaignVillageData.load(blocked,CampaignVillageData.get(blocked).save(new CompoundTag()));CampaignRoadQuery.built=true;CampaignSavedData bcd=data("DEPOT");bcd.clock=4500;ticks(blocked,bcd,1500);delayed=CampaignVillageData.get(blocked).sites.values().iterator().next();check(delayed.links.isEmpty()&&blocked.writes>beforeLink,"late roads connect persisted entrances after timeout");check(structures(blocked)==houseCount,"late connection never respawns house blocks");for(CampaignVillageLink link:delayedEntrances)check(connected(blocked,link),"every deferred entrance physically reaches built road");
  CampaignRoadQuery.built=false;ServerLevel brokenSpur=new ServerLevel();CampaignSavedData bsd=data("DEPOT");ticks(brokenSpur,bsd,4500);CampaignVillageSite bs=CampaignVillageData.get(brokenSpur).sites.values().iterator().next();CampaignVillageLink bl=bs.links.get(0);int[] f=CampaignVillageLayout.rotate(0,-1,bl.facing());BlockPos broken=new BlockPos(bl.door().x()+f[0],64,bl.door().z()+f[1]);brokenSpur.world.put(broken,Blocks.DIRT.defaultBlockState());CampaignRoadQuery.built=true;ticks(brokenSpur,bsd,2000);check(brokenSpur.state(broken).is(Blocks.DIRT),"late connection retains changed owned spur");
  CampaignRoadQuery.absent=true;ServerLevel noGraph=new ServerLevel();ticks(noGraph,data("STRIKE"),4500);check(structures(noGraph)>150,"missing road graph has bounded fallback");CampaignRoadQuery.absent=false;
  ServerLevel noRoad=new ServerLevel();CampaignSavedData nrd=data("DEPOT");nrd.config.roads=0;CampaignRoadQuery.absent=true;ticks(noRoad,nrd,4500);CampaignRoadQuery.absent=false;check(structures(noRoad)>150,"road-disabled mode still builds");
  ServerLevel weapons=new ServerLevel();CampaignSavedData wpd=data("PAC");CampaignUnit weapon=new CampaignUnit();weapon.pos=new Vec3(-48,65,-31);wpd.units.put(1,weapon);ticks(weapons,wpd,4500);for(BlockPos p:weapons.world.keySet())check(Math.abs(p.x()+48)>10||Math.abs(p.z()+31)>10,"actual displaced weapon clearance");check(structures(weapons)>50,"remaining safe weapon site plots built");
  ServerLevel player=new ServerLevel();BlockPos chest=new BlockPos(-52,65,-31);player.world.put(chest,new BlockState("minecraft:chest"));ticks(player,data("DEPOT"),4500);check(player.state(chest).id().contains("chest"),"player block entity retained");
  ServerLevel history=new ServerLevel();CampaignVillageData hd=CampaignVillageData.get(history);for(int i=0;i<128;i++){CampaignVillageSite old=new CampaignVillageSite();old.node=1000+i;old.compacted=true;old.slot=99;hd.sites.put("old"+i,old);}CampaignSavedData hcd=data("DEPOT");ticks(history,hcd,4500);check(structures(history)>150,"128 completed sites never block new village");check(hd.sites.size()==129,"history retained as tombstones");
  ServerLevel activeHistory=new ServerLevel();CampaignVillageData ah=CampaignVillageData.get(activeHistory);for(int i=0;i<128;i++){CampaignVillageSite old=new CampaignVillageSite();old.node=i;ah.sites.put("active"+i,old);}CampaignSavedData acd=data("DEPOT");ticks(activeHistory,acd,1);check(ah.sites.size()==129&&ah.sites.get("active0").compacted,"relocation retires old activity before active cap check");
  ServerLevel moved=new ServerLevel();CampaignSavedData md=data("DEPOT");ticks(moved,md,4500);int prior=moved.writes;md.nodes.get(0).pos=new Vec3(180,65,180);ticks(moved,md,4500);check(moved.writes>prior&&CampaignVillageData.get(moved).sites.size()==2,"same id relocation creates a new generation");int after=moved.writes;md.nodes.get(0).pos=new Vec3(0,65,0);ticks(moved,md,200);check(moved.writes==after,"returning to old site never rebuilds resources");
  // Persist halfway through a structure: all already processed writes are immutable, even when removed by a player.
  ServerLevel partial=new ServerLevel();CampaignSavedData part=data("DEPOT");ticks(partial,part,21);CampaignVillageSite ps=CampaignVillageData.get(partial).sites.values().iterator().next();check(ps.cursor>0&&ps.cursor<ps.writes.size(),"partial construction exists");BlockPos gone=ps.writes.get(0).pos();partial.world.put(gone,Blocks.AIR.defaultBlockState());partial.storage.value=CampaignVillageData.load(partial,CampaignVillageData.get(partial).save(new CompoundTag()));ticks(partial,part,4500);check(partial.state(gone).isAir(),"restart cannot respawn processed block");
  System.out.println("PASS "+checks+" village runtime gates; real production planner/tick/journal, world boundary stand-ins");
 }
}'''

MUTATION_HARNESS=r'''package com.yourname.radaraddon.campaign;
import net.minecraft.server.level.*;import net.minecraft.core.*;import net.minecraft.world.level.block.*;
public class VillageMutations{
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 static CampaignSavedData data(){CampaignSavedData d=new CampaignSavedData();d.nodes.put(0,new CampaignNode());return d;}
 static void ticks(ServerLevel l,CampaignSavedData d,int count){for(int i=0;i<count;i++){d.clock++;int before=l.writes;CampaignVillages.tick(l,d);check(l.writes-before<=64,"per tick budget");}}
 public static void main(String[]args){ServerLevel l=new ServerLevel();CampaignSavedData d=data();switch(args[0]){
 case "budget" -> ticks(l,d,21);
 case "player" -> {ticks(l,d,20);CampaignVillageSite site=CampaignVillageData.get(l).sites.values().iterator().next();BlockPos p=site.writes.get(site.cursor).pos();l.world.put(p,Blocks.STONE.defaultBlockState());ticks(l,d,1);check(l.state(p).is(Blocks.STONE),"queued natural-looking player edit retained");}
 case "path_wait" -> {l.unloaded.add("-2:-2");ticks(l,d,400);CampaignVillageSite site=CampaignVillageData.get(l).sites.values().iterator().next();check(site.slot==0&&site.attempt==0,"unloaded spur waits without consuming plots");}
 case "road_height" -> {for(var e:CampaignRoads.graph.edges)java.util.Arrays.fill(e.line.y,110);ticks(l,d,2000);check(l.writes==0,"road Y must connect to path Y");}
 case "history" -> {CampaignVillageData vd=CampaignVillageData.get(l);for(int i=0;i<128;i++){CampaignVillageSite old=new CampaignVillageSite();old.node=1000+i;old.compacted=true;vd.sites.put("old"+i,old);}ticks(l,d,100);check(l.writes>0,"completed history must not block a village");}
 case "late_link" -> {CampaignRoadQuery.built=false;ticks(l,d,4500);CampaignVillageSite site=CampaignVillageData.get(l).sites.values().iterator().next();check(site.links.size()==5,"late road entrances persisted");int before=l.writes;CampaignRoadQuery.built=true;ticks(l,d,1500);check(site.links.isEmpty()&&l.writes>before,"late road actually connects");}
 case "late_spur" -> {CampaignRoadQuery.built=false;ticks(l,d,4500);CampaignVillageSite site=CampaignVillageData.get(l).sites.values().iterator().next();CampaignVillageLink link=site.links.get(0);int[] f=CampaignVillageLayout.rotate(0,-1,link.facing());BlockPos p=new BlockPos(link.door().x()+f[0],64,link.door().z()+f[1]);l.world.put(p,Blocks.DIRT.defaultBlockState());CampaignRoadQuery.built=true;ticks(l,d,2000);check(l.state(p).is(Blocks.DIRT),"late connection cannot repair a player-edited path");}
 case "terrain" -> check(!CampaignVillageLayout.weaponPad(64,70,65),"weapon pad cannot excavate hillside");
 default -> throw new AssertionError(args[0]);}
 }
}'''
MUTATIONS={
 'budget':('CampaignVillages','BLOCKS_PER_TICK=64','BLOCKS_PER_TICK=256'),
 'player':('CampaignVillages','!current.equals(w.expected())||',''),
 'path_wait':('CampaignVillages','if(chunk(l,x,z)==null)return -1;','if(chunk(l,x,z)==null)return 0;'),
 'road_height':('CampaignVillages','Math.abs((roadY-1)-y)<=1','true'),
 'history':('CampaignVillages','data.sites.values().stream().filter(old->!old.compacted).count()','data.sites.size()'),
 'late_link':('CampaignVillages','if(pendingLink)site.links.add(new CampaignVillageLink(door,q));',''),
 'late_spur':('CampaignVillages','if(prior!=null&&!prior.equals(state(l,p)))return 0;',''),
 'terrain':('CampaignVillageLayout','max-min<=3&&max-base<=1&&base-min<=3','true'),
}

def main():
 with tempfile.TemporaryDirectory() as tmp:
  tmp=Path(tmp);src=tmp/'src';out=tmp/'out'
  for name,body in STUB.items():
   p=src/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True);p.write_text('package '+name.rsplit('.',1)[0]+';\n'+body)
  pkg=Path('com/yourname/radaraddon/campaign')
  production=['CampaignVillageLayout','CampaignVillageLink','CampaignVillageSite','CampaignVillageWrite','CampaignVillageData','CampaignVillageTemplate','CampaignVillages']
  for n in production:
   p=src/pkg/(n+'.java');text=(ROOT/'src/main/java'/pkg/(n+'.java')).read_text()
   if os.environ.get('VILLAGE_DEBUG') and n=='CampaignVillages':text=text.replace('if(++s.attempt>=9)', 'System.err.println("REJECT slot="+s.slot+" attempt="+s.attempt+" at "+Thread.currentThread().getStackTrace()[2]);if(++s.attempt>=9)')
   p.write_text(text)
  (src/pkg/'VillageHarness.java').write_text(HARNESS)
  (src/pkg/'VillageMutations.java').write_text(MUTATION_HARNESS)
  subprocess.run([str(JDK/'bin/javac'),'-proc:none','-encoding','UTF-8','-cp',CP,'-d',str(out),*map(str,src.rglob('*.java'))],check=True)
  r=subprocess.run([str(JDK/'bin/java'),'-Droot='+str(ROOT),'-cp',str(out)+os.pathsep+CP,'com.yourname.radaraddon.campaign.VillageHarness'],capture_output=True,text=True);print(r.stdout);print(r.stderr);assert r.returncode==0,'runtime tests failed'
  # Compile each mutation into isolated output; runtime failures (not javac failures) must kill it.
  for case,(name,before,after) in MUTATIONS.items():
   baseline=subprocess.run([str(JDK/'bin/java'),'-Droot='+str(ROOT),'-cp',str(out)+os.pathsep+CP,'com.yourname.radaraddon.campaign.VillageMutations',case],capture_output=True,text=True)
   assert baseline.returncode==0,baseline.stderr
   source=(ROOT/'src/main/java'/pkg/(name+'.java')).read_text();assert before in source,case
   mutated=source.replace(before,after)
   if case=='road_height':mutated=mutated.replace('Math.abs(surface(l,x,z)-roadY)<=1','true')
   p=src/pkg/(name+'.java');p.write_text(mutated);mout=tmp/('mutation-'+case)
   r=subprocess.run([str(JDK/'bin/javac'),'-proc:none','-encoding','UTF-8','-cp',str(out)+os.pathsep+CP,'-d',str(mout),str(p)],capture_output=True,text=True);assert r.returncode==0,r.stderr
   r=subprocess.run([str(JDK/'bin/java'),'-Droot='+str(ROOT),'-cp',str(mout)+os.pathsep+str(out)+os.pathsep+CP,'com.yourname.radaraddon.campaign.VillageMutations',case],capture_output=True,text=True)
   assert r.returncode!=0 and 'AssertionError' in r.stderr,'mutation survived '+case
   print('PASS mutation killed:',case)
   p.write_text(source)
if __name__=='__main__':main()
