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
'net.minecraft.server.level.ServerLevel':'''import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;public class ServerLevel extends net.minecraft.world.level.Level{public final Map<BlockPos,BlockState> world=new HashMap<>();public final Set<String> unloaded=new HashSet<>();public final TestStorage storage=new TestStorage();public boolean live=true,water=false,protect=false;public long seed=12;public int slope=0,writes,reads,roadY=65;public Object dimension(){return OVERWORLD;}public long getSeed(){return seed;}public TestStorage getDataStorage(){return storage;}public TestSource getChunkSource(){return new TestSource(this);}public TestServer getServer(){return new TestServer();}public Object holderLookup(Object o){return o;}public int getMaxBuildHeight(){return 512;}public BlockState state(BlockPos p){reads++;if(unloaded.contains((p.x()>>4)+":"+(p.z()>>4)))throw new AssertionError("unloaded read");return world.getOrDefault(p,p.y()<=ground(p.x(),p.z())?(water?new BlockState("minecraft:water"):Blocks.DIRT.defaultBlockState()):Blocks.AIR.defaultBlockState());}public int ground(int x,int z){return 64+(slope==0?0:Math.floorDiv(x,slope));}public int height(int x,int z){int y=ground(x,z);for(var e:world.entrySet())if(e.getKey().x()==x&&e.getKey().z()==z&&!e.getValue().isAir())y=Math.max(y,e.getKey().y());return y;}public boolean setBlock(BlockPos p,BlockState s,int flags){world.put(p,s);writes++;return true;}}''',
'net.minecraft.nbt.Tag':'''public class Tag{public static final int TAG_COMPOUND=10;}''',
'net.minecraft.nbt.ListTag':'''public class ListTag extends Tag implements Iterable<Tag>{private final java.util.List<Tag> a=new java.util.ArrayList<>();public void add(Tag t){a.add(t);}public java.util.Iterator<Tag>iterator(){return a.iterator();}}''',
'net.minecraft.nbt.CompoundTag':'''public class CompoundTag extends Tag{private final java.util.Map<String,Object> m=new java.util.HashMap<>();public void remove(String k){m.remove(k);}public void putLongArray(String k,long[]v){m.put(k,v);}public long[]getLongArray(String k){return (long[])m.getOrDefault(k,new long[0]);}public void putInt(String k,int v){m.put(k,v);}public int getInt(String k){return ((Number)m.getOrDefault(k,0)).intValue();}public void putLong(String k,long v){m.put(k,v);}public long getLong(String k){return ((Number)m.getOrDefault(k,0)).longValue();}public void putString(String k,String v){m.put(k,v);}public String getString(String k){return (String)m.getOrDefault(k,"");}public void putBoolean(String k,boolean v){m.put(k,v);}public boolean getBoolean(String k){return Boolean.TRUE.equals(m.get(k));}public void put(String k,Tag t){m.put(k,t);}public CompoundTag getCompound(String k){return (CompoundTag)m.getOrDefault(k,new CompoundTag());}public ListTag getList(String k,int t){return (ListTag)m.getOrDefault(k,new ListTag());}}''',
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
'com.yourname.radaraddon.campaign.CampaignFortifications':'''public class CampaignFortifications{public static boolean tick(net.minecraft.server.level.ServerLevel l,CampaignSavedData d,CampaignVillageData v){return false;}}''',
'com.yourname.radaraddon.campaign.CampaignBases':'''public class CampaignBases{public static double nearFlat(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 v){return 0;}public static int extent(CampaignKind k){return 7;}}''',
'com.yourname.radaraddon.campaign.CampaignBudget':'''public class CampaignBudget{public static boolean take(){return true;}}''',
'com.yourname.radaraddon.campaign.CampaignVehicles':'''public class CampaignVehicles{public static boolean vehicle(CampaignKind k){return false;}}''',
'com.yourname.radaraddon.campaign.CampaignProtection':'''public class CampaignProtection{public static boolean locked(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.protect;}}''',
'com.yourname.radaraddon.campaign.CampaignTerrain':'''public class CampaignTerrain{public static boolean protectedArea(net.minecraft.server.level.ServerLevel l,int x,int z){return l.protect;}}''',
'com.yourname.radaraddon.campaign.CampaignRoadQuery':'''import com.yourname.radaraddon.campaign.road.*;import net.minecraft.server.level.ServerLevel;public class CampaignRoadQuery{public static final int ROAD=1;public static boolean built=true,half=false,blockedWest=false,eastOnly=false,absent=false,radial=false;public static RoadGraph graph(ServerLevel l,int zone){return absent?null:CampaignRoads.graph;}public static RoadParams params(){return new RoadParams();}public static boolean isPlanned(ServerLevel l,int x,int z){double r=Math.hypot(x,z);return (!half||z<=0)&&r>=30&&r<=34||radial&&x>=30&&x<=120&&Math.abs(z)<=3;}public static boolean isRoad(ServerLevel l,int x,int z){return built&&(!blockedWest||x>=-24)&&(!eastOnly||x>=20)&&isPlanned(l,x,z);}public static int builtClass(ServerLevel l,int x,int z){return isRoad(l,x,z)?ROAD:0;}}''',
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
 static int checks,maxPlanReads;static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 static CampaignSavedData data(String type){CampaignSavedData d=new CampaignSavedData();CampaignNode n=new CampaignNode();n.type=type;d.nodes.put(0,n);return d;}
 static void ticks(ServerLevel l,CampaignSavedData d,int count){for(int i=0;i<count;i++){d.clock++;int before=l.writes,reads=l.reads;CampaignVillages.tick(l,d);maxPlanReads=Math.max(maxPlanReads,l.reads-reads);check(l.writes-before<=64,"per tick budget");check(l.reads-reads<35000,"column-based preflight avoids full empty volume scan: "+(l.reads-reads));}}
 static CampaignVillageSite site(ServerLevel l){return CampaignVillageData.get(l).sites.values().iterator().next();}
 static int structures(ServerLevel l){return (int)l.world.values().stream().filter(s->s.id().contains("concrete")||s.id().contains("andesite")).count();}
 static void seed(ServerLevel l,int v){while(CampaignVillageLayout.variant(CampaignVillageLayout.seed(l.seed,0,0,0))!=v)l.seed++;}
 static boolean connected(ServerLevel l,CampaignVillageLink link){Set<BlockPos> seen=new HashSet<>();ArrayDeque<BlockPos> todo=new ArrayDeque<>();todo.add(link.door());while(!todo.isEmpty()&&seen.size()<3000){BlockPos p=todo.remove();if(!seen.add(p))continue;for(int[] v:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){BlockPos q=new BlockPos(p.x()+v[0],64,p.z()+v[1]);if(CampaignRoadQuery.isRoad(l,q.x(),q.z()))return true;BlockState saved=CampaignVillageData.get(l).paths.get(q.asLong());if(saved!=null&&saved.equals(l.state(q)))todo.add(q);}}return false;}
 static int verifyCompound(ServerLevel l,String type,int v)throws Exception{
  String[] ids=CampaignVillageLayout.buildings(type,v);check(ids.length==1,"one compact compound per node");CampaignVillageTemplate t=new CampaignVillageTemplate(l,ids[0]);check(t.width<=45&&t.depth<=45,"compact footprint");int[] off=CampaignVillageLayout.offset(0,v,0);int q=CampaignVillageLayout.facing(-off[0],-off[1]);
  for(int[] b:t.blocks){int[] p=CampaignVillageLayout.rotate(b[0]-t.width/2,b[2]-t.depth/2,q);check(l.state(new BlockPos(off[0]+p[0],64+b[1],off[1]+p[1])).equals(t.palette.get(b[3])),"every actual compound cell placed "+ids[0]+Arrays.toString(b));}
  int[] gate=CampaignVillageLayout.rotate(t.entrance[0]-t.width/2,t.entrance[2]-t.depth/2,q),f=CampaignVillageLayout.rotate(0,-1,q),side=CampaignVillageLayout.rotate(1,0,q);
  for(int w=-2;w<=2;w++)check(l.state(new BlockPos(off[0]+gate[0]+f[0]+w*side[0],64,off[1]+gate[1]+f[1]+w*side[1])).is(Blocks.COBBLESTONE),"five-wide compound entrance drive");
  return t.blocks.size();
 }
 static void legacy(ServerLevel l,CampaignSavedData d){CampaignVillageSite s=new CampaignVillageSite();CampaignNode n=d.nodes.get(0);s.layoutRevision=1;s.type=n.type;s.node=0;s.anchor=BlockPos.containing(n.pos).asLong();s.variant=1;CampaignVillageData.get(l).sites.put("0:"+s.anchor+":"+n.type,s);}
 static CompoundTag oldSave(ServerLevel l){CompoundTag tag=CampaignVillageData.get(l).save(new CompoundTag());for(Tag r:tag.getList("sites",Tag.TAG_COMPOUND))((CompoundTag)r).remove("layoutRevision");return tag;}
 public static void main(String[]args)throws Exception{
  for(int v=0;v<3;v++){int[] p=CampaignVillageLayout.offset(0,v,0);check(Math.hypot(p[0],p[1])==78,"compound moved together to one side");check(CampaignVillageLayout.buildings("DEPOT",v).length==1,"single compound slot");}
  check(CampaignVillageLayout.weaponPad(64,66,65),"small pad slope allowed");check(!CampaignVillageLayout.weaponPad(64,70,65),"no hillside excavation");check(!CampaignVillageLayout.weaponPad(57,65,65),"no deep foundation");
  for(int v=0;v<3;v++)for(String type:new String[]{"PAC","RADAR","COASTAL","DEPOT","STRIKE"}){
   ServerLevel l=new ServerLevel();seed(l,v);CampaignSavedData d=data(type);ticks(l,d,2500);check(site(l).layoutRevision==2&&site(l).slot==1&&site(l).compacted,"new compact layout completed "+type);int cells=verifyCompound(l,type,v);
   int count=l.writes;l.storage.value=CampaignVillageData.load(l,CampaignVillageData.get(l).save(new CompoundTag()));ticks(l,d,100);check(l.writes==count,"compound save/load never rebuilds");BlockPos demolished=l.world.keySet().iterator().next();l.world.put(demolished,Blocks.AIR.defaultBlockState());ticks(l,d,100);check(l.state(demolished).isAir(),"demolition retained");for(BlockPos p:l.world.keySet())check(!CampaignRoadQuery.isPlanned(l,p.x(),p.z()),"road pavement untouched");System.out.println(type+" variant="+v+" compoundCells="+cells+" written="+count);
  }
  ServerLevel old=new ServerLevel();CampaignSavedData od=data("DEPOT");legacy(old,od);ticks(old,od,4500);int oldCount=old.writes;for(int w=-1;w<=1;w++)check(CampaignVillageData.get(old).paths.containsKey(new BlockPos(-47,64,-31+w).asLong()),"legacy entrance keeps its three-wide path");check(!CampaignVillageData.get(old).paths.containsKey(new BlockPos(-47,64,-33).asLong()),"legacy path never widened to compound drive");old.storage.value=CampaignVillageData.load(old,oldSave(old));check(site(old).layoutRevision==1,"missing revision means legacy");ticks(old,od,300);check(old.writes==oldCount&&site(old).slot==5,"completed old village not converted or duplicated");
  od.nodes.get(0).type="PAC";ticks(old,od,300);check(old.writes==oldCount&&CampaignVillageData.get(old).sites.size()==1&&site(old).type.equals("DEPOT"),"role change at legacy anchor cannot mint a new compound");
  ServerLevel partial=new ServerLevel();CampaignSavedData pd=data("DEPOT");legacy(partial,pd);ticks(partial,pd,21);CampaignVillageSite ps=site(partial);check(ps.cursor>0&&ps.cursor<ps.writes.size(),"legacy partial journal exists");BlockPos gone=ps.writes.get(0).pos();partial.world.put(gone,Blocks.AIR.defaultBlockState());pd.nodes.get(0).type="PAC";partial.storage.value=CampaignVillageData.load(partial,oldSave(partial));ticks(partial,pd,4500);check(site(partial).layoutRevision==1&&site(partial).slot==5,"legacy unfinished slots use frozen legacy resources");check(partial.state(gone).isAir(),"legacy processed block never respawns");check(partial.world.values().stream().noneMatch(s->s.id().contains("concrete")),"legacy village never mixes with concrete compound");
  ServerLevel paused=new ServerLevel();CampaignSavedData pausedData=data("DEPOT");pausedData.paused=true;ticks(paused,pausedData,50);check(paused.writes==0,"paused no generation");pausedData.paused=false;paused.live=false;ticks(paused,pausedData,50);check(paused.writes==0,"fake level no generation");
  ServerLevel wet=new ServerLevel();wet.water=true;ticks(wet,data("DEPOT"),1500);check(wet.writes==0,"water rejected");ServerLevel protect=new ServerLevel();protect.protect=true;ticks(protect,data("STRIKE"),1500);check(protect.writes==0,"protected player area unchanged");ServerLevel cliff=new ServerLevel();cliff.slope=1;ticks(cliff,data("RADAR"),1500);check(cliff.writes==0,"steep compound cannot flatten hillside");
  ServerLevel chunks=new ServerLevel();CampaignSavedData cd=data("DEPOT");for(int x=-9;x<=9;x++)for(int z=-9;z<=9;z++)chunks.unloaded.add(x+":"+z);ticks(chunks,cd,1000);check(site(chunks).slot==0&&site(chunks).attempt==0,"unloaded compound defers whole site");chunks.unloaded.clear();ticks(chunks,cd,2500);check(structures(chunks)>150,"compound resumes after chunk load");
  ServerLevel spur=new ServerLevel();CampaignSavedData sd=data("DEPOT");spur.unloaded.add("2:0");ticks(spur,sd,1000);check(site(spur).slot==0&&site(spur).attempt==0&&spur.writes==0,"path-only missing chunk waits");spur.unloaded.clear();ticks(spur,sd,2500);check(structures(spur)>150,"spur resumes without split compound");
  ServerLevel raised=new ServerLevel();for(var e:CampaignRoads.graph.edges)Arrays.fill(e.line.y,110);ticks(raised,data("DEPOT"),1500);check(raised.writes==0,"no drive into shadow of high road");for(var e:CampaignRoads.graph.edges)Arrays.fill(e.line.y,65);
  CampaignRoadQuery.built=false;ServerLevel pending=new ServerLevel();CampaignSavedData nd=data("DEPOT");ticks(pending,nd,1000);check(site(pending).slot==0&&site(pending).attempt==0,"unfinished road never exhausts compound attempts");ticks(pending,nd,2500);CampaignVillageSite delayed=site(pending);check(delayed.links.size()==1,"one deferred compound gate");List<CampaignVillageLink> entrances=new ArrayList<>(delayed.links);int buildings=structures(pending),beforeLink=pending.writes;pending.storage.value=CampaignVillageData.load(pending,CampaignVillageData.get(pending).save(new CompoundTag()));CampaignRoadQuery.built=true;ticks(pending,nd,1000);check(site(pending).links.isEmpty()&&pending.writes>beforeLink,"persisted gate links when road arrives late");check(structures(pending)==buildings,"late drive never rebuilds compound");for(CampaignVillageLink link:entrances)check(connected(pending,link),"late drive physically reaches road");
  CampaignRoadQuery.built=false;ServerLevel broken=new ServerLevel();CampaignSavedData bd=data("DEPOT");ticks(broken,bd,3500);CampaignVillageLink bl=site(broken).links.get(0);int[] f=CampaignVillageLayout.rotate(0,-1,bl.facing());BlockPos bp=new BlockPos(bl.door().x()+f[0],64,bl.door().z()+f[1]);broken.world.put(bp,Blocks.DIRT.defaultBlockState());CampaignRoadQuery.built=true;ticks(broken,bd,1000);check(broken.state(bp).is(Blocks.DIRT),"late road preserves player-edited original drive");
  CampaignRoadQuery.half=true;ServerLevel half=new ServerLevel();ticks(half,data("DEPOT"),2500);check(structures(half)>150,"half ring reaches a complete compound");CampaignRoadQuery.half=false;
  CampaignRoadQuery.blockedWest=true;ServerLevel alternate=new ServerLevel();seed(alternate,2);ticks(alternate,data("DEPOT"),2500);check(structures(alternate)>150,"closest blocked road uses available built part");CampaignRoadQuery.blockedWest=false;
  CampaignRoadQuery.absent=true;ServerLevel noRoad=new ServerLevel();CampaignSavedData nrd=data("DEPOT");nrd.config.roads=0;ticks(noRoad,nrd,2500);check(structures(noRoad)>150,"roads disabled still creates entire compound");CampaignRoadQuery.absent=false;
  CampaignRoadQuery.radial=true;ServerLevel approach=new ServerLevel();ticks(approach,data("DEPOT"),2500);check(structures(approach)>150,"radial approach through preferred compound moves entire site to another side");for(BlockPos p:approach.world.keySet())check(!CampaignRoadQuery.isPlanned(approach,p.x(),p.z()),"radial approach not overwritten");CampaignRoadQuery.radial=false;
  ServerLevel weapons=new ServerLevel();CampaignSavedData wpd=data("PAC");CampaignUnit weapon=new CampaignUnit();weapon.pos=new Vec3(106,65,0);wpd.units.put(1,weapon);ticks(weapons,wpd,2500);check(structures(weapons)>150,"whole compound finds alternative position");for(BlockPos p:weapons.world.keySet())check(Math.abs(p.x()-106)>10||Math.abs(p.z())>10,"actual weapon reservation clear");
  ServerLevel player=new ServerLevel();BlockPos chest=new BlockPos(78,65,0);player.world.put(chest,new BlockState("minecraft:chest"));ticks(player,data("DEPOT"),2500);check(player.state(chest).id().contains("chest"),"player block entity preserved");
  ServerLevel history=new ServerLevel();CampaignVillageData hd=CampaignVillageData.get(history);for(int i=0;i<128;i++){CampaignVillageSite h=new CampaignVillageSite();h.node=1000+i;h.compacted=true;h.slot=99;hd.sites.put("old"+i,h);}ticks(history,data("DEPOT"),2500);check(structures(history)>150&&hd.sites.size()==129,"completed history cannot block new compound");
  ServerLevel active=new ServerLevel();CampaignVillageData ad=CampaignVillageData.get(active);for(int i=0;i<128;i++){CampaignVillageSite h=new CampaignVillageSite();h.node=i;ad.sites.put("active"+i,h);}ticks(active,data("DEPOT"),1);check(ad.sites.size()==129&&ad.sites.get("active0").compacted,"retire old activity before active cap check");
  od.nodes.get(0).pos=new Vec3(180,65,180);ticks(old,od,3500);check(CampaignVillageData.get(old).sites.values().stream().anyMatch(s->s.layoutRevision==2),"legacy node relocation selects new revision");int relocated=old.writes;od.nodes.get(0).pos=new Vec3(0,65,0);ticks(old,od,300);check(old.writes==relocated,"return to legacy site never respawns resources");
  System.out.println("PASS "+checks+" compound runtime gates; max preflight state reads="+maxPlanReads+"; real production classes with world boundary stand-ins");
 }
}
'''

MUTATION_HARNESS=r'''package com.yourname.radaraddon.campaign;
import net.minecraft.server.level.*;import net.minecraft.core.*;import net.minecraft.world.level.block.*;
public class VillageMutations{
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 static CampaignSavedData data(){CampaignSavedData d=new CampaignSavedData();d.nodes.put(0,new CampaignNode());return d;}
 static void ticks(ServerLevel l,CampaignSavedData d,int count){for(int i=0;i<count;i++){d.clock++;int before=l.writes;CampaignVillages.tick(l,d);check(l.writes-before<=64,"per tick budget");}}
 public static void main(String[]args){ServerLevel l=new ServerLevel();CampaignSavedData d=data();switch(args[0]){
 case "budget" -> ticks(l,d,21);
 case "player" -> {ticks(l,d,20);CampaignVillageSite site=CampaignVillageData.get(l).sites.values().iterator().next();BlockPos p=site.writes.get(site.cursor).pos();l.world.put(p,Blocks.STONE.defaultBlockState());ticks(l,d,1);check(l.state(p).is(Blocks.STONE),"queued natural-looking player edit retained");}
 case "path_wait" -> {l.unloaded.add("2:0");ticks(l,d,400);CampaignVillageSite site=CampaignVillageData.get(l).sites.values().iterator().next();check(site.slot==0&&site.attempt==0,"unloaded spur waits without consuming plots");}
 case "road_height" -> {for(var e:CampaignRoads.graph.edges)java.util.Arrays.fill(e.line.y,110);ticks(l,d,2000);check(l.writes==0,"road Y must connect to path Y");}
 case "history" -> {CampaignVillageData vd=CampaignVillageData.get(l);for(int i=0;i<128;i++){CampaignVillageSite old=new CampaignVillageSite();old.node=1000+i;old.compacted=true;vd.sites.put("old"+i,old);}ticks(l,d,100);check(l.writes>0,"completed history must not block a village");}
 case "late_link" -> {CampaignRoadQuery.built=false;ticks(l,d,4500);CampaignVillageSite site=CampaignVillageData.get(l).sites.values().iterator().next();check(site.links.size()==1,"late road entrances persisted");int before=l.writes;CampaignRoadQuery.built=true;ticks(l,d,1500);check(site.links.isEmpty()&&l.writes>before,"late road actually connects");}
 case "late_spur" -> {CampaignRoadQuery.built=false;ticks(l,d,4500);CampaignVillageSite site=CampaignVillageData.get(l).sites.values().iterator().next();CampaignVillageLink link=site.links.get(0);int[] f=CampaignVillageLayout.rotate(0,-1,link.facing());BlockPos p=new BlockPos(link.door().x()+f[0],64,link.door().z()+f[1]);l.world.put(p,Blocks.DIRT.defaultBlockState());CampaignRoadQuery.built=true;ticks(l,d,2000);check(l.state(p).is(Blocks.DIRT),"late connection cannot repair a player-edited path");}
 case "alternate_site" -> {CampaignRoadQuery.radial=true;ticks(l,d,2500);check(l.writes>0,"radial access road must move entire compound to another side");}
 case "role_change" -> {CampaignVillageSite old=new CampaignVillageSite();old.node=0;old.anchor=65;old.type="DEPOT";old.layoutRevision=1;old.slot=5;old.compacted=true;CampaignVillageData.get(l).sites.put("0:65:DEPOT",old);d.nodes.get(0).type="PAC";ticks(l,d,20);check(CampaignVillageData.get(l).sites.size()==1&&old.slot==5,"same-anchor role change must reuse legacy site");}
 case "revision" -> {net.minecraft.nbt.CompoundTag t=new net.minecraft.nbt.CompoundTag(),entry=new net.minecraft.nbt.CompoundTag();net.minecraft.nbt.ListTag list=new net.minecraft.nbt.ListTag();entry.putString("key","old");entry.putString("type","DEPOT");entry.putInt("slot",5);list.add(entry);t.put("sites",list);check(CampaignVillageData.load(l,t).sites.get("old").layoutRevision==1,"missing layout revision must load original village");}
 case "preflight" -> {ticks(l,d,20);check(l.reads<35000,"preflight must not scan the whole empty tower-height bounding volume");}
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
 'alternate_site':('CampaignVillageLayout','if(attempt<4){int[] side=sides[(v+attempt)&3];return new int[]{side[0]*78,side[1]*78};}','if(attempt<9){int[] side=sides[v];return new int[]{side[0]*78,side[1]*78};}'),
 'role_change':('CampaignVillages','if(site==null)for(CampaignVillageSite prior:data.sites.values())if(prior.node==n.id&&prior.anchor==BlockPos.containing(n.pos).asLong()){site=prior;break;}',''),
 'revision':('CampaignVillageData','Math.max(1,s.getInt("layoutRevision"))','Math.max(2,s.getInt("layoutRevision"))'),
 'preflight':('CampaignVillageTemplate','Math.max(3,columnTop[x][z]+1)','height+1'),
 'terrain':('CampaignVillageLayout','max-min<=3&&max-base<=1&&base-min<=3','true'),
}

def main():
 with tempfile.TemporaryDirectory() as tmp:
  tmp=Path(tmp);src=tmp/'src';out=tmp/'out'
  for name,body in STUB.items():
   p=src/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True);p.write_text('package '+name.rsplit('.',1)[0]+';\n'+body)
  pkg=Path('com/yourname/radaraddon/campaign')
  production=['CampaignBatterySite','CampaignVillageLayout','CampaignVillageLink','CampaignVillageSite','CampaignVillageWrite','CampaignVillageData','CampaignVillageTemplate','CampaignVillages']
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
   # R3 adds a second global ownership guard. Break both layers to exercise the original late-spur no-repair invariant.
   if case=='late_spur':mutated=mutated.replace('!CampaignVillageData.get(l).owned.contains(p.asLong())&&','')
   if case=='road_height':mutated=mutated.replace('Math.abs(surface(l,x,z)-roadY)<=1','true')
   p=src/pkg/(name+'.java');p.write_text(mutated);mout=tmp/('mutation-'+case)
   r=subprocess.run([str(JDK/'bin/javac'),'-proc:none','-encoding','UTF-8','-cp',str(out)+os.pathsep+CP,'-d',str(mout),str(p)],capture_output=True,text=True);assert r.returncode==0,r.stderr
   r=subprocess.run([str(JDK/'bin/java'),'-Droot='+str(ROOT),'-cp',str(mout)+os.pathsep+str(out)+os.pathsep+CP,'com.yourname.radaraddon.campaign.VillageMutations',case],capture_output=True,text=True)
   assert r.returncode!=0 and 'AssertionError' in r.stderr,'mutation survived '+case
   print('PASS mutation killed:',case)
   p.write_text(source)
if __name__=='__main__':main()
