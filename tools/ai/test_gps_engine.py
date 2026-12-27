"""Execute the production GPS engine/scheduler with loaded-world and disk boundaries replaced."""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile
from test_gps_storage import STUBS as GPU_STUBS

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java'
WM = SRC / 'com/yourname/radaraddon/client/worldmap'
GPS = SRC / 'com/yourname/radaraddon/gps'
STUBS = dict(GPU_STUBS)
STUBS.update({
'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt;
public class CompoundTag{public int getInt(String key){throw new AssertionError("unexpected survey");}public int[] getIntArray(String key){throw new AssertionError("unexpected survey");}}''',
'com/yourname/radaraddon/debug/AirCombatProbe.java': '''package com.yourname.radaraddon.debug;
public class AirCombatProbe{public static boolean enabled(){return false;}public static void mapBytes(long bytes){throw new AssertionError("probe disabled");}}''',
'com/yourname/radaraddon/debug/AllocationMeter.java': '''package com.yourname.radaraddon.debug;
public class AllocationMeter{public static long start(){throw new AssertionError("probe disabled");}public static long delta(long start){throw new AssertionError("probe disabled");}}''',
'com/yourname/radaraddon/dhground/DhGroundMemoryGuard.java': '''package com.yourname.radaraddon.dhground;
public class DhGroundMemoryGuard{public static boolean emergency(){return false;}}''',
'com/yourname/radaraddon/world/TerrainPacing.java': '''package com.yourname.radaraddon.world;
public class TerrainPacing{public static int recent(long now){return 0;}public static boolean streaming(long now){return false;}}''',
'com/yourname/radaraddon/client/worldmap/GpsClientWorldKey.java': '''package com.yourname.radaraddon.client.worldmap;
import net.minecraft.client.Minecraft;
class GpsClientWorldKey {static boolean pending;static String key="";static boolean waiting(Minecraft mc){return pending;}static String get(Minecraft mc){return key;}}''',
'net/minecraft/resources/ResourceLocation.java': '''package net.minecraft.resources;public record ResourceLocation(String namespace,String path){public String getNamespace(){return namespace;}public String toString(){return namespace+":"+path;}}''',
'net/minecraft/util/Mth.java': '''package net.minecraft.util;public class Mth{public static int floor(double n){return (int)Math.floor(n);}public static int clamp(int n,int a,int b){return Math.max(a,Math.min(b,n));}public static double clamp(double n,double a,double b){return Math.max(a,Math.min(b,n));}}''',
'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;public class Vec3{public final double x,y,z;public Vec3(double a,double b,double c){x=a;y=b;z=c;}}''',
'net/minecraft/world/level/ChunkPos.java': '''package net.minecraft.world.level;public class ChunkPos{public final int x,z;public ChunkPos(int x,int z){this.x=x;this.z=z;}}''',
'net/minecraft/world/level/storage/LevelResource.java': '''package net.minecraft.world.level.storage;public class LevelResource{public static final LevelResource ROOT=new LevelResource();}''',
'net/minecraft/world/level/chunk/LevelChunk.java': '''package net.minecraft.world.level.chunk;import net.minecraft.world.level.ChunkPos;public class LevelChunk{public final int x,z;public LevelChunk(int x,int z){this.x=x;this.z=z;}public boolean isEmpty(){return false;}public ChunkPos getPos(){return new ChunkPos(x,z);}}''',
'net/minecraft/client/multiplayer/ClientLevel.java': '''package net.minecraft.client.multiplayer;import java.util.*;import net.minecraft.resources.ResourceLocation;import net.minecraft.world.level.chunk.LevelChunk;public class ClientLevel{
public boolean live=true;private final String name;public final Chunks chunks=new Chunks();public ClientLevel(String name){this.name=name;}public Dimension dimension(){return new Dimension(new ResourceLocation("minecraft",name));}public Chunks getChunkSource(){return chunks;}public record Dimension(ResourceLocation location){}
public static class Chunks{public int reads;public final Map<Long,LevelChunk> loaded=new HashMap<>();public void add(int x,int z){loaded.put(((long)x<<32)^(z&0xffffffffL),new LevelChunk(x,z));}public LevelChunk getChunkNow(int x,int z){reads++;return loaded.get(((long)x<<32)^(z&0xffffffffL));}public LevelChunk getChunk(int x,int z){throw new AssertionError("forced chunk load");}}}''',
'net/minecraft/client/Minecraft.java': '''package net.minecraft.client;import net.minecraft.resources.ResourceLocation;import net.minecraft.client.renderer.texture.DynamicTexture;import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.world.level.ChunkPos;
public class Minecraft{private static final Minecraft INSTANCE=new Minecraft();public ClientLevel level;public Server localServer;public Player player=new Player();public final Options options=new Options();public final ServerData current=new ServerData();
public static Minecraft getInstance(){return INSTANCE;}public TextureManager getTextureManager(){return new TextureManager();}public Server getSingleplayerServer(){return localServer;}public ServerData getCurrentServer(){return current;}
public static class ServerData{public String ip="test-server";}public static class Server{public final java.nio.file.Path root;public final String name;public Server(java.nio.file.Path root,String name){this.root=root;this.name=name;}public Data getWorldData(){return new Data(name);}public java.nio.file.Path getWorldPath(net.minecraft.world.level.storage.LevelResource resource){return root;}}public record Data(String name){public String getLevelName(){return name;}}
public static class Player{public int x,z;public double getX(){return x*16.0+8;} public double getZ(){return z*16.0+8;}public ChunkPos chunkPosition(){return new ChunkPos(x,z);}}public static class Options{public Value renderDistance(){return new Value();}}public static class Value{public static int distance=2;public int get(){return distance;}}
public static class TextureManager{public void register(ResourceLocation id,DynamicTexture tex){}public void release(ResourceLocation id){}}}''',
'com/yourname/radaraddon/vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;import net.minecraft.client.multiplayer.ClientLevel;public class VsPhysics{public static boolean isLiveLevel(ClientLevel level){return level!=null&&level.live;}}''',
'com/yourname/radaraddon/client/worldmap/WorldMapDisk.java': '''package com.yourname.radaraddon.client.worldmap;import java.nio.file.*;import java.util.*;
class WorldMapDisk{static long epoch;static boolean acceptsLoads=true,acceptsSaves=true,autoMissing;static final Queue<WorldMapLoadResult> ready=new ArrayDeque<>();static final List<String> requested=new ArrayList<>(),saved=new ArrayList<>();
static Path dir(String world,String dim){return Path.of("fake-cache",safe(world),safe(dim)).toAbsolutePath().normalize();}static String safe(String s){return s.replace(':','_');}
static long beginSession(Path dir){return ++epoch;}static boolean requestLoad(Path d,int lod,int rx,int rz,long e){if(!acceptsLoads)return false;requested.add(lod+":"+rx+":"+rz);if(autoMissing)ready.add(new WorldMapLoadResult(d,e,lod,rx,rz,null,""));return true;}
static WorldMapLoadResult pollLoad(){return ready.poll();}static boolean trySave(Path d,WorldMapTile t){if(!acceptsSaves)return false;saved.add(d+"/"+t.lod+":"+t.rx+":"+t.rz);t.clearDiskDirty();return true;}
static String status(){return "stub IO";}static int pendingWrites(){return 0;}static int pendingReads(){return 0;}
static String failure(){return "";}
static boolean awaitWriteSlot(long millis){return acceptsSaves;}static boolean awaitWrites(long millis){return acceptsSaves;}
static void reset(){ready.clear();requested.clear();saved.clear();acceptsLoads=acceptsSaves=true;autoMissing=false;}}
''',
'com/yourname/radaraddon/client/worldmap/WorldMapDh.java': '''package com.yourname.radaraddon.client.worldmap;import java.util.*;import net.minecraft.client.multiplayer.ClientLevel;class WorldMapDh{static final Set<String> visited=new HashSet<>();static boolean enabled;static int[] column(ClientLevel level,int wx,int wz){visited.add(wx+":"+wz);return enabled?new int[]{0xff558877,91}:null;}static boolean budgetSkip(){return false;}static void onLogout(){}}''',
'com/yourname/radaraddon/client/worldmap/WorldMapPreview.java': '''package com.yourname.radaraddon.client.worldmap;import java.util.*;import net.minecraft.client.Minecraft;import net.minecraft.client.multiplayer.ClientLevel;import com.yourname.radaraddon.gps.GpsMapSample;
class WorldMapPreview{static final Map<String,Long> empty=new HashMap<>();static long emptySamples(int x,int z,int step){return empty.getOrDefault(x+":"+z+":"+step,0L);}static int requestCalls;static boolean enabled=true,emit;static final Queue<GpsMapSample> points=new ArrayDeque<>();static final Set<String> requests=new HashSet<>();static void tick(Minecraft mc,ClientLevel l){}static void onLogout(){points.clear();}static GpsMapSample poll(){return points.poll();}static boolean request(Minecraft mc,ClientLevel level,int x,int z,int step){requestCalls++;if(enabled){requests.add(x+":"+z+":"+step);if(emit)for(int i=0;i<64;i++)points.add(new GpsMapSample(x+(i%8)*step,z+(i/8)*step,step,0xff359063,112));}return enabled;}static boolean unavailable(){return !enabled;}static String status(){return "stub seed";}}''',
'com/yourname/radaraddon/client/worldmap/WorldMapSharedAtlas.java': '''package com.yourname.radaraddon.client.worldmap;import java.util.*;import net.minecraft.client.Minecraft;import net.minecraft.client.multiplayer.ClientLevel;
class WorldMapSharedAtlas{static int requestCalls;static boolean unavailable=true;static final Queue<GpsAtlasSample> points=new ArrayDeque<>();static final Set<String> requests=new HashSet<>();static void tick(Minecraft mc,ClientLevel level){}static void onLogout(){points.clear();}static GpsAtlasSample poll(){return points.poll();}static boolean request(Minecraft mc,ClientLevel level,int x,int z,int step){requestCalls++;requests.add(x+":"+z+":"+step);return true;}static boolean unavailable(){return unavailable;}static String status(){return "stub atlas";}}''',
'com/yourname/radaraddon/client/worldmap/WorldMapSampler.java': '''package com.yourname.radaraddon.client.worldmap;import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.world.level.chunk.LevelChunk;
class WorldMapSampler{static int sampled;static int sampleRange(ClientLevel level,LevelChunk chunk,WorldMapTile tile,int start,int budget,long until){int end=Math.min(256,start+budget);for(int n=start;n<end;n++){tile.setSample((Math.floorMod(chunk.z,16)*16+(n>>4))*256+Math.floorMod(chunk.x,16)*16+(n&15),0xff669944,77,4);sampled++;}return end;}}''',
})
PROBE = r'''
package com.yourname.radaraddon.client.worldmap;
import java.util.*;import java.lang.reflect.*;import java.nio.file.*;import com.yourname.radaraddon.gps.*;import net.minecraft.client.Minecraft;import net.minecraft.client.multiplayer.ClientLevel;
public class GpsEngineProbe{
 static int checks;static final Minecraft mc=Minecraft.getInstance();
 static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static Object field(Object object,String name)throws Exception{Field f=object.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(object);}
 static void field(Object object,String name,Object value)throws Exception{Field f=object.getClass().getDeclaredField(name);f.setAccessible(true);f.set(object,value);}
 static Object call(Object object,String name,Class<?>[] types,Object... args)throws Exception{Method m=object.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(object,args);}
 static WorldMapEngine engine()throws Exception{WorldMapDisk.reset();WorldMapPreview.points.clear();WorldMapPreview.empty.clear();WorldMapPreview.requests.clear();WorldMapPreview.requestCalls=0;WorldMapPreview.enabled=true;WorldMapSharedAtlas.points.clear();WorldMapSharedAtlas.requests.clear();WorldMapSharedAtlas.requestCalls=0;WorldMapSharedAtlas.unavailable=true;WorldMapDh.enabled=false;WorldMapDh.visited.clear();WorldMapSampler.sampled=0;Minecraft.Value.distance=2;Constructor<WorldMapEngine> c=WorldMapEngine.class.getDeclaredConstructor();c.setAccessible(true);var e=c.newInstance();mc.level=new ClientLevel("overworld");mc.localServer=null;mc.player=new Minecraft.Player();mc.current.ip="server-a";e.tick(mc);return e;}
 static GpsTileData data(int lod,int rx,int rz,int color,int height,int quality,boolean full){int[] co=new int[65536];Arrays.fill(co,GpsTileData.BLANK);short[] h=new short[65536];Arrays.fill(h,GpsTileData.UNKNOWN_HEIGHT);byte[] q=new byte[65536];for(int i=0;i<(full?65536:1);i++){co[i]=color;h[i]=(short)height;q[i]=(byte)quality;}return new GpsTileData(lod,rx,rz,co,h,q,new long[4]);}
 static Path dir(WorldMapEngine e)throws Exception{return (Path)field(e,"dir");}
 static long epoch(WorldMapEngine e)throws Exception{return (long)field(e,"epoch");}
 static WorldMapView view(double x,double z){WorldMapView v=new WorldMapView();v.camX=x;v.camZ=z;v.pxPerBlock=1;return v;}
 static void fold(WorldMapEngine e,int budget)throws Exception{call(e,"foldIncrementally",new Class[]{int.class,long.class},budget,Long.MAX_VALUE);}
 static int knownOverview(WorldMapEngine e,int startX,int startZ,int side) {
  int known=0;
  for(int z=startZ;z<startZ+side;z+=128)for(int x=startX;x<startX+side;x+=128){
   WorldMapTile tile=e.peekResident(7,WorldMapCoords.tile(x,7),WorldMapCoords.tile(z,7));
   if(tile!=null&&tile.qualityAt(WorldMapCoords.pixel(x,7),WorldMapCoords.pixel(z,7))>=2)known++;
  }
  return known;
 }
 static int known(WorldMapTile t){if(t==null)return 0;int n=0;for(byte q:t.quality)if(q>0)n++;return n;}
 static void checkpoint(WorldMapEngine e)throws Exception{
  call(e,"flushSome",new Class[]{int.class,boolean.class},2,true);
 }
 static void checkpointCoverage()throws Exception{
  var e=engine();
  var tile=e.getOrCreate(0,0,0);
  tile.setSample(0,0xff112233,70,4);
  checkpoint(e);
  ok(tile.isDiskDirty()&&WorldMapDisk.saved.isEmpty(),"defer initial dirty tile");
  checkpoint(e);
  ok(!tile.isDiskDirty()&&WorldMapDisk.saved.size()==1,"stable revision saves on second periodic pass");
  for(int i=1;i<=3;i++){
   tile.setSample(i,0xff112233,70,4);
   checkpoint(e);
   ok(tile.isDiskDirty()&&WorldMapDisk.saved.size()==1,"coalesce edit pass "+i);
  }
  tile.setSample(4,0xff112233,70,4);
  checkpoint(e);
  ok(!tile.isDiskDirty()&&WorldMapDisk.saved.size()==2,"continuously edited tile saves on fourth pass");
  tile.setSample(5,0xff112233,70,4);
  checkpoint(e);
  ok(tile.isDiskDirty()&&WorldMapDisk.saved.size()==2,"successful save resets checkpoint counter");
  WorldMapDisk.acceptsSaves=false;
  checkpoint(e);
  ok(tile.isDiskDirty()&&WorldMapDisk.saved.size()==2,"full disk queue retains dirty tile");
  WorldMapDisk.acceptsSaves=true;
  checkpoint(e);
  ok(!tile.isDiskDirty()&&WorldMapDisk.saved.size()==3,"retry ready tile when queue accepts again");
  tile.setSample(6,0xff112233,70,4);
  e.flush();
  ok(!tile.isDiskDirty()&&WorldMapDisk.saved.size()==4,"explicit flush never coalesces");
 }
 public static void main(String[] args)throws Exception{
  checkpointCoverage();
  WorldMapEngine e=engine();long oldEpoch=epoch(e);Path oldDir=dir(e);mc.level=new ClientLevel("the_nether");e.tick(mc);
  WorldMapDisk.ready.add(new WorldMapLoadResult(oldDir,oldEpoch,0,0,0,data(0,0,0,0xffaa0000,100,4,false),""));
  WorldMapDisk.ready.add(new WorldMapLoadResult(dir(e),epoch(e),0,0,0,data(0,0,0,0xff0000aa,70,4,false),""));e.tick(mc);
  ok(e.colorAt(0,0)==0xff0000aa&&e.heightAt(0,0)==70,"stale world/epoch result cannot contaminate new dimension");
  e=engine();WorldMapView left=view(0,0),right=view(10000,10000);e.noteView(left,32,32);e.noteView(right,32,32);
  for(int i=0;i<8;i++){e.noteView(left,32,32);e.noteView(right,32,32);e.tick(mc);}
  ok(((Map<?,?>)field(e,"views")).size()==2,"independent panel leases coexist");
  ok(WorldMapDisk.requested.stream().anyMatch(s->s.startsWith("0:39:"))&&WorldMapDisk.requested.stream().anyMatch(s->s.startsWith("0:-1:")),"both viewports request their own visible tiles");
  for(int i=0;i<16;i++)e.tick(mc);ok(((Map<?,?>)field(e,"views")).isEmpty(),"unrenewed views expire");
  for(int i=0;i<12;i++)e.noteView(view(i*5000,0),128,128);ok(((Map<?,?>)field(e,"views")).size()==8,"view leases bounded");
  e=engine();WorldMapDisk.acceptsSaves=false;
  for(int i=0;i<128;i++){WorldMapTile t=e.getOrCreate(0,i,0);ok(t!=null,"resident tile "+i);t.setSample(0,0xff669944,90,4);}
  ok(e.getOrCreate(0,129,0)==null&&e.residentTiles()==128,"full writer cannot force dirty tile eviction");
  Path retiredDir=dir(e);e.onLogout();ok(((Collection<?>)field(e,"retired")).size()==128,"logout retains unsaved snapshots");
  mc.level=null;WorldMapDisk.acceptsSaves=true;for(int i=0;i<80;i++)e.tick(mc);
  ok(((Collection<?>)field(e,"retired")).isEmpty()&&WorldMapDisk.saved.size()==128,"null-world ticks drain retired saves without blocking logout");
  ok(WorldMapDisk.saved.stream().allMatch(s->s.startsWith(retiredDir.toString())),"retired writes preserve original world directory");
  e=engine();WorldMapDisk.acceptsSaves=false;for(int i=0;i<3;i++)e.getOrCreate(0,i,0).setSample(0,0xff556677,100,4);e.onLogout();
  mc.level=new ClientLevel("the_nether");e.tick(mc);e.getOrCreate(0,8,0).setSample(0,0xff998877,110,4);
  ok(!e.finishSaving(0)&&((Collection<?>)field(e,"retired")).size()==3,"expired exit budget reports unsaved retired/live data without discarding");
  WorldMapDisk.acceptsSaves=true;ok(e.finishSaving(100)&&WorldMapDisk.saved.size()==4&&((Collection<?>)field(e,"retired")).isEmpty(),"application close enqueues both retired and current world snapshots");
  e=engine();WorldMapDisk.ready.add(new WorldMapLoadResult(dir(e),epoch(e),0,-1,-1,data(0,-1,-1,0xff4a8055,96,4,true),""));
  call(e,"drainLoads",new Class[]{int.class},1);
  ok(e.residentTiles()==1,"loading L0 does not recursively read/create all parents");
  fold(e,1);ok(known(e.peekResident(1,-1,-1))<=1,"tiny fold budget cannot process an entire row");
  int turns=0;while(!((Map<?,?>)field(e,"folds")).isEmpty()&&turns++<400)fold(e,256);
  ok(turns>1&&turns<400&&((Map<?,?>)field(e,"folds")).isEmpty(),"bounded folding progresses to completion across calls");
  WorldMapTile l1=e.peekResident(1,-1,-1);int quad=128*256+128;
  ok(l1!=null&&l1.quality[quad]==4&&l1.height[quad]==96&&l1.quality[0]==0,"negative child occupies correct parent quadrant with height");
  ok(e.heightAt(-1,-1)==96&&e.heightKnownAt(-1,-1),"negative coordinate height lookup");
  var observed=e.peekResident(0,-1,-1);observed.setSample(65535,0xffcc8800,-60,4);
  WorldMapPreview.points.add(new GpsMapSample(-1,-1,1,0xff112233,250));e.tick(mc);
  ok(e.colorAt(-1,-1)==0xffcc8800&&e.heightAt(-1,-1)==-60,"seed preview cannot replace observed terrain even below zero");
  var unknown=e.getOrCreate(0,10,10);unknown.setSample(0,0xff999999,Short.MIN_VALUE,1);
  ok(!e.heightKnownAt(2560,2560)&&e.heightAt(2560,2560)==64,"legacy unknown height preserves compatibility fallback and unknown flag");
  e.getOrCreate(1,5,5).setSample(0,0xff889977,130,2);
  ok(e.heightKnownAt(2560,2560)&&e.heightAt(2560,2560)==130&&e.qualityAt(2560,2560)==2,"coarse known height fallback exposes its quality");
  e=engine();WorldMapDisk.acceptsLoads=false;var partial=e.getOrCreate(0,4,4);partial.setSample(0,0xff778855,150,2);
  WorldMapDisk.acceptsLoads=true;WorldMapView busy=view(4*256+8,4*256+8);
  for(int i=0;i<20;i++){e.noteView(busy,32,32);e.tick(mc);}
  ok(WorldMapDisk.requested.contains("0:4:4"),"RAM seed written while IO busy must not suppress later cache read");
  e=engine();WorldMapPreview.enabled=false;WorldMapDh.enabled=true;var far=new WorldMapViewport();far.update(view(512,512),64,64,1);
  for(int i=0;i<64;i++)call(e,"sampleDistant",new Class[]{Minecraft.class,WorldMapViewport.class},mc,far);
  ok(WorldMapDh.visited.size()==64&&far.dhCursor==0&&far.farCursor==1,"DH fallback samples entire 8x8 patch before advancing");
  ok(e.heightAt(256,256)==91&&e.heightAt(480,480)==91&&e.qualityAt(480,480)==3,"DH patch contains both first and last columns at native LOD");
  e=engine();mc.level.chunks.add(-2,-2);
  for(int i=0;i<5;i++){int before=WorldMapSampler.sampled;call(e,"sampleLoaded",new Class[]{Minecraft.class,WorldMapViewport.class,long.class},mc,null,Long.MAX_VALUE);ok(WorldMapSampler.sampled-before<=64,"loaded chunk per-call column budget");}
  ok(WorldMapSampler.sampled==256&&e.sampledThisSession()==1&&e.heightAt(-32,-32)==77,"loaded chunk completes in bounded calls without forced loading");
  long steadyRevision=e.revision();((Map<?,?>)field(e,"sampledChunks")).clear();field(e,"scan",0);
  for(int i=0;i<4;i++)call(e,"sampleLoaded",new Class[]{Minecraft.class,WorldMapViewport.class,long.class},mc,null,Long.MAX_VALUE);
  ok(e.revision()==steadyRevision,"unchanged observed resampling does not invalidate every map canvas");
  var moving=view(0,0);var lease=new WorldMapViewport();lease.update(moving,64,64,0);lease.cursor=200;lease.farCursor=100;lease.seedPass=1;lease.finishedAt=1;
  for(int i=1;i<=80;i++){moving.camX=i;lease.update(moving,64,64,i);}
  ok(lease.cursor==0&&lease.farCursor==0&&lease.seedPass==0&&lease.finishedAt==0,"slow cumulative pan eventually restarts completed scans");
  e=engine();WorldMapDisk.acceptsSaves=false;
  for(int i=0;i<128;i++)e.getOrCreate(0,i,0).setSample(0,0xff669944,90,4);
  WorldMapPreview.points.add(new GpsMapSample(40000,0,1,0xff993355,210));
  call(e,"drainPreview",new Class[]{int.class},64);
  ok(field(e,"deferredPreview")!=null&&e.colorAt(40000,0)==0,"writer backpressure retains unapplied seed sample");
  for(int i=0;i<4;i++)call(e,"drainPreview",new Class[]{int.class},64);
  WorldMapDisk.acceptsSaves=true;call(e,"drainPreview",new Class[]{int.class},64);
  ok(field(e,"deferredPreview")==null&&e.heightAt(40000,0)==210,"retained seed applies after writer capacity recovers");
  e=engine();WorldMapDisk.acceptsSaves=false;for(int i=0;i<128;i++)e.getOrCreate(0,i,0).setSample(0,0xff669944,90,4);
  WorldMapSharedAtlas.points.add(new GpsAtlasSample(40000,0,1,0xffbbaa11,177,4));call(e,"drainShared",new Class[]{int.class},512);
  ok(field(e,"deferredShared")!=null&&e.colorAt(40000,0)==0,"shared observed sample retained under full writer backpressure");
  WorldMapDisk.acceptsSaves=true;call(e,"drainShared",new Class[]{int.class},512);WorldMapPreview.points.add(new GpsMapSample(40000,0,1,0xff223344,250));call(e,"drainPreview",new Class[]{int.class},64);
  ok(field(e,"deferredShared")==null&&e.heightAt(40000,0)==177&&e.qualityAt(40000,0)==4,"shared server observation survives subsequent seed prediction");
  field(e,"deferredShared",new GpsAtlasSample(50000,0,1,0xff0000ff,199,4));e.onLogout();ok(field(e,"deferredShared")==null&&WorldMapSharedAtlas.points.isEmpty(),"logout drops unapplied old-world shared sample");
  e=engine();WorldMapSharedAtlas.unavailable=false;var wide=new WorldMapViewport();wide.left=0;wide.top=0;wide.right=1280;wide.bottom=0;wide.lod=0;wide.sharedPass=1;
  for(int i=0;i<45;i++)call(e,"requestShared",new Class[]{Minecraft.class,WorldMapViewport.class},mc,wide);
  ok(WorldMapSharedAtlas.requests.size()==41&&WorldMapSharedAtlas.requests.contains("1280:0:1"),"wide shared view scans beyond 32 patches through final edge");
  e=engine();var wideSeed=new WorldMapViewport();wideSeed.left=0;wideSeed.top=0;wideSeed.right=9000;wideSeed.bottom=0;wideSeed.lod=0;
  WorldMapPreview.emit=true;
  for(int i=0;i<72;i++){call(e,"sampleDistant",new Class[]{Minecraft.class,WorldMapViewport.class},mc,wideSeed);call(e,"drainPreview",new Class[]{int.class},64);}
  WorldMapPreview.emit=false;
  ok(WorldMapPreview.requests.contains("8960:0:32"),"wide predicted view scans beyond 32 patches through final edge");
  e=engine();var strongParent=e.getOrCreate(1,0,0);strongParent.setSample(0,0xffaa6600,200,4);
  var weakChild=e.getOrCreate(0,0,0);weakChild.setSample(0,0xff114477,80,2);
  call(e,"dirty",new Class[]{WorldMapTile.class,int.class,int.class,int.class,int.class},weakChild,0,0,1,1);fold(e,256);
  ok(strongParent.quality[0]==4&&strongParent.height[0]==200,"partial seed child cannot downgrade observed parent while disk load is pending");
  for(int high=0;high<4;high++){
   int[] colors={0xff223344,0xff223344,0xff223344,0xff223344};short[] heights={20,20,20,20};byte[] qualities={2,2,2,2};
   colors[high]=0xffaa6600;heights[high]=200;qualities[high]=4;
   long mixed=GpsTerrainReducer.reduce(colors,heights,qualities,0,1,2,3);
   ok(GpsTerrainReducer.height(mixed)==200&&GpsTerrainReducer.quality(mixed)==4&&GpsTerrainReducer.color(mixed)==0xffaa6600,"highest-source reduction excludes predictions regardless of input order "+high);
  }
  long unknownTop=GpsTerrainReducer.reduce(new int[]{0xffaa6600,0xff223344,0xff223344,0xff223344},new short[]{Short.MIN_VALUE,20,20,20},new byte[]{4,2,2,2},0,1,2,3);
  ok(GpsTerrainReducer.height(unknownTop)==Short.MIN_VALUE&&GpsTerrainReducer.quality(unknownTop)==4,"lower-source known height cannot invent missing observed height");
  weakChild.setSample(0,0xffaa6600,200,4);for(int index:new int[]{1,256,257})weakChild.setSample(index,0xff223344,20,2);
  call(e,"dirty",new Class[]{WorldMapTile.class,int.class,int.class,int.class,int.class},weakChild,0,0,2,2);fold(e,256);
  ok(strongParent.height[0]==200&&strongParent.quality[0]==4&&strongParent.argb[0]==0xffaa6600,"mixed child predictions cannot contaminate already observed parent height or color");
  // Regression: with the shared channel present, a player who never opens a GPS panel
  // must still produce an on-disk replay map. Before this fix all four counters stay zero.
  e=engine();WorldMapSharedAtlas.unavailable=false;Minecraft.Value.distance=24;mc.level.chunks.add(0,0);
  for(int i=0;i<3;i++)e.tick(mc); // Initial engine tick was tick 1; tick 4 is first passive survey slot.
  ok(WorldMapSampler.sampled==64&&mc.level.chunks.reads<=2,"first passive tick samples the centre immediately even with radius 24");
  for(int i=0;i<12;i++)e.tick(mc);
  ok(WorldMapSampler.sampled==256&&e.heightKnownAt(0,0),"only loaded centre chunk completes instead of waiting behind 2400 outer slots");
  mc.player.x=100;mc.player.z=-100;mc.level.chunks.add(100,-100);int beforeMoved=WorldMapSampler.sampled;
  for(int i=0;i<4;i++)e.tick(mc);
  ok(WorldMapSampler.sampled==beforeMoved+64&&e.heightKnownAt(1600,-1600),"moving observer starts with the new centre instead of stale distant scan cursor");
  e=engine();WorldMapSharedAtlas.unavailable=false;mc.level.chunks.add(0,0);
  for(int i=0;i<160;i++)e.tick(mc);
  ok(((Map<?,?>)field(e,"views")).isEmpty(),"passive survey needs no GUI/view lease");
  ok(WorldMapSampler.sampled>=256&&e.heightKnownAt(0,0),"shared-enabled ordinary play still samples loaded terrain for replay");
  ok(!WorldMapSharedAtlas.requests.isEmpty(),"no-panel shared client actually requests the server atlas");
  ok(!WorldMapPreview.requests.isEmpty(),"no-panel seed preview fills base terrain without opening GPS");
  String passiveDirectory=dir(e).toString();
  ok(!WorldMapDisk.saved.isEmpty()&&WorldMapDisk.saved.stream().allMatch(s->s.startsWith(passiveDirectory)),"passive observed terrain is saved under its current replay map identity");
  ok(WorldMapSharedAtlas.requestCalls<=32&&WorldMapPreview.requestCalls<=32,"passive requests at most four per second per channel");
  WorldMapSharedAtlas.points.add(new GpsAtlasSample(100,100,1,0xffbb6600,120,4));
  WorldMapPreview.points.add(new GpsMapSample(600,600,8,0xff338877,90));
  for(int i=0;i<40;i++)e.tick(mc);
  ok(e.heightAt(100,100)==120&&e.qualityAt(100,100)==4,"background shared response is applied without a panel");
  ok(e.heightAt(600,600)==90&&e.qualityAt(600,600)==2,"background prediction is applied with prediction quality preserved");
  int passiveRequests=WorldMapSharedAtlas.requestCalls,passiveReads=mc.level.chunks.reads;mc.level.live=false;
  for(int i=0;i<10;i++)e.tick(mc);
  ok(passiveRequests==WorldMapSharedAtlas.requestCalls&&passiveReads==mc.level.chunks.reads,"passive survey never reads fake levels or requests their terrain");
  mc.level=null;for(int i=0;i<10;i++)e.tick(mc);
  ok(passiveRequests==WorldMapSharedAtlas.requestCalls,"offline replay/title ticks do not create survey requests");
  ok(!((WorldMapViewport)field(e,"survey")).initialized,"logout resets passive scan progress");
  e=engine();WorldMapSharedAtlas.unavailable=false;var foreground=view(10000,10000);
  for(int i=0;i<100;i++){e.noteView(foreground,256,256);e.tick(mc);}
  ok(!((WorldMapViewport)field(e,"survey")).initialized,"visible GPS panel retains request priority over background survey");
  ok(WorldMapSharedAtlas.requests.stream().allMatch(s->Integer.parseInt(s.split(":")[0])>8000),"foreground requests are not silently replaced by player-centred survey");
  ok(WorldMapPreview.requestCalls<=20&&WorldMapSharedAtlas.requestCalls<=20,"foreground network requests respect server refill instead of cycling BUSY");
  for(int i=0;i<20;i++)e.tick(mc);
  ok(((WorldMapViewport)field(e,"survey")).initialized,"background survey resumes after the final panel lease expires");
  mc.player.x=200;mc.player.z=-200;for(int i=0;i<5;i++)e.tick(mc);
  WorldMapViewport movedSurvey=(WorldMapViewport)field(e,"survey");
  ok(Math.abs((movedSurvey.left+movedSurvey.right)*.5-3208)<.01&&Math.abs((movedSurvey.top+movedSurvey.bottom)*.5+3192)<.01,"passive window follows player/observer relocation");
  e=engine();WorldMapSharedAtlas.unavailable=false;WorldMapView[] fivePanels=new WorldMapView[5];
  for(int i=0;i<5;i++)fivePanels[i]=view(10000+i*5000,10000);
  for(int i=0;i<50;i++){for(var panel:fivePanels)e.noteView(panel,64,64);e.tick(mc);}
  for(int i=0;i<5;i++){
   int center=10000+i*5000;
   ok(WorldMapSharedAtlas.requests.stream().anyMatch(s->Math.abs(Integer.parseInt(s.split(":")[0])-center)<512),"five-tick request pacing fairly serves panel "+i);
  }
  ok(WorldMapSharedAtlas.requestCalls<=10&&WorldMapPreview.requestCalls<=10,"multiple panels share the same bounded network budget");
  e=engine();WorldMapPreview.emit=true;WorldMapDisk.autoMissing=true;
  WorldMapSurveyFocus.set(List.of(new double[]{16000,16000},new double[]{32000,32000}));
  var panel=view(-10000,-10000);
  for(int i=0;i<401;i++){e.noteView(panel,256,256);e.tick(mc);}
  long footprints=WorldMapPreview.requests.stream().filter(s->s.endsWith(":128")).count();
  System.out.println("recording survey distinct 1km seed patches over 20s with an open panel: "+footprints);
  ok(footprints>=39&&footprints<=40,"one cold disk turn, then two distant aircraft retain independent seed cursors even with open panel");
  ok(e.qualityAt(16000,16000)==2&&e.heightAt(16000,16000)==112&&e.qualityAt(32000,32000)==2,"both recording positions reach GPS cache with predicted heights");
  ok(WorldMapPreview.requestCalls<=81&&WorldMapPreview.requests.stream().anyMatch(s->s.startsWith("-")),"existing four-per-second budget still serves foreground panel");
  WorldMapSurveyFocus.set(List.of());WorldMapPreview.emit=false;
  e=engine();WorldMapPreview.emit=true;WorldMapDisk.autoMissing=true;
  // Only a real recording/download sponsors a broad survey. Count native cells, not requests or interpolation.
  for(int i=0;i<100;i++)e.tick(mc);
  ok(((Map<?,?>)field(e,"overviews")).isEmpty(),"ordinary players do not start expensive battle overview jobs");
  WorldMapSurveyFocus.set(List.of(new double[]{8,8}));e.tick(mc);for(int i=0;i<20;i++)e.tick(mc);
  WorldMapSurveyFocus.set(List.of()); // the short clip ends; its one active sector must still finish.
  for(int i=0;i<2019;i++)e.tick(mc);
  int contiguous=knownOverview(e,-8192,-8192,20480);
  System.out.println("online short recording survey: "+contiguous+"/25600 native 128m cells in a contiguous 20480x20480 battlefield after 102s");
  ok(contiguous==25600,"entire 20.48km square is available, at least 8km from any point in the 4km sector");
  ok(WorldMapPreview.requestCalls<=429,"broad passive survey keeps its original four requests/s cap");
  ok(WorldMapSampler.sampled==0,"prediction of unexplored terrain never loads a world chunk");
  WorldMapPreview.emit=false;
  e=engine();WorldMapDisk.autoMissing=true;var waiting=new WorldMapViewport();waiting.update(view(-4000,8000),64,64,0);
  for(int i=0;i<12;i++){call(e,"sampleOverview",new Class[]{Minecraft.class,WorldMapViewport.class},mc,waiting);call(e,"drainLoads",new Class[]{int.class},8);}
  ok(WorldMapPreview.requests.size()==1&&knownOverview(e,-4096,7168,1024)==0,"accepted but missing replies cannot claim coverage or abandon the first negative-coordinate patch");
  WorldMapPreview.emit=true;
  for(int i=0;i<20;i++){call(e,"sampleOverview",new Class[]{Minecraft.class,WorldMapViewport.class},mc,waiting);call(e,"drainPreview",new Class[]{int.class},64);}
  ok(knownOverview(e,-4096,7168,1024)==64,"retry of the same BUSY/timed-out seed footprint paints all 64 actual samples");
  WorldMapPreview.emit=false;
  e=engine();var cold=new WorldMapViewport();cold.update(view(8,8),64,64,0);
  call(e,"sampleOverview",new Class[]{Minecraft.class,WorldMapViewport.class},mc,cold);
  ok(WorldMapDisk.requested.contains("7:0:0")&&WorldMapPreview.requests.isEmpty(),"cold replay cell waits for asynchronous native disk tile first");
  WorldMapDisk.ready.add(new WorldMapLoadResult(dir(e),epoch(e),7,0,0,data(7,0,0,0xff668844,72,2,true),""));
  call(e,"drainLoads",new Class[]{int.class},8);
  call(e,"sampleOverview",new Class[]{Minecraft.class,WorldMapViewport.class},mc,cold);
  ok(WorldMapPreview.requests.isEmpty()&&knownOverview(e,0,0,1024)==64,"cached battle terrain is read without sending a seed request");
  e=engine();WorldMapDisk.autoMissing=true;
  WorldMapPreview.empty.put("0:0:128",-1L);WorldMapPreview.empty.put("1024:1024:128",-1L);
  for(int i=0;i<8;i++){call(e,"sampleOverview",new Class[]{Minecraft.class,WorldMapViewport.class},mc,cold);call(e,"drainLoads",new Class[]{int.class},8);}
  ok(WorldMapPreview.requests.contains("2048:1024:128")&&!WorldMapPreview.requests.contains("1024:1024:128")&&knownOverview(e,1024,1024,1024)==0,
      "an accepted all-void patch stays transparent and the next ring cell gets requested");
  WorldMapPreview.empty.put("2048:1024:128",Long.MIN_VALUE);WorldMapTile mixed=e.getOrCreate(7,0,0);
  for(int i=0;i<62;i++)mixed.setSample((8+i/8)*256+16+i%8,0xff669944,90,2);
  ok(!(boolean)call(e,"patchKnown",new Class[]{int.class,int.class,int.class},7,2048,1024),"mixed empty reply waits for its final coloured sample to enter cache");
  mixed.setSample((8+62/8)*256+16+62%8,0xff669944,90,2);
  ok((boolean)call(e,"patchKnown",new Class[]{int.class,int.class,int.class},7,2048,1024)&&mixed.qualityAt(23,15)==0,"mixed empty reply can finish without inventing the missing terrain");
  e=engine();WorldMapDisk.autoMissing=true;GpsClientWorldKey.key="replayworld_test";e.tick(mc);long downloadArea=WorldMapSurveyFocus.area(24000,24000);
  e.surveyRecording(mc,"different","minecraft:overworld",List.of(downloadArea));
  e.surveyRecording(mc,WorldMapEngine.replayMapKey(mc),"minecraft:the_nether",List.of(downloadArea));
  ok(((List<?>)field(e,"downloadedRoute")).isEmpty(),"different world or dimension cannot enqueue download terrain work");
  e.surveyRecording(mc,WorldMapEngine.replayMapKey(mc),"minecraft:overworld",List.of(downloadArea));
  ok(e.surveyProgress().contains("0/400"),"playback reports confirmed samples and the exact in-range per-sector plan");
  for(int i=0;i<50;i++)e.tick(mc);
  ok(WorldMapPreview.requests.stream().anyMatch(s->s.startsWith("23552:23552:128")),"verified segment footprint reaches seed channel");
  WorldMapPreview.emit=true;
  for(int i=0;i<160;i++)e.tick(mc);
  ok(!e.surveyProgress().contains(" 0/400")&&e.surveyProgress().contains("/400"),"route coverage grows only after seed data landed");
  WorldMapPreview.emit=false;
  field(e,"routeExpires",0L);
  for(int i=0;i<15;i++)e.tick(mc);
  ok(((List<?>)field(e,"downloadedRoute")).isEmpty(),"expired route releases queued survey areas");
  e.surveyRecording(mc,WorldMapEngine.replayMapKey(mc),"minecraft:overworld",List.of(WorldMapSurveyFocus.area(180000,0)));
  ok(e.surveyProgress().contains("64km"),"outside range shown without requests to inaccessible terrain");
  e.surveyRecording(mc,WorldMapEngine.replayMapKey(mc),"minecraft:overworld",List.of(downloadArea));
  e.onLogout();GpsClientWorldKey.key="";ok(((List<?>)field(e,"downloadedRoute")).isEmpty()&&((Map<?,?>)field(e,"recordingWindows")).isEmpty(),"logout clears routes and scan progress");
  e=engine();mc.level.live=false;int reads=mc.level.chunks.reads;e.noteView(view(0,0),64,64);e.tick(mc);
  ok(mc.level.chunks.reads==reads,"fake level never sampled");
  // A different local save always creates a new ClientLevel, even in the same dimension.
  e=engine();Path saveRoot=Path.of(args[0]);mc.level=new ClientLevel("overworld");mc.localServer=new Minecraft.Server(saveRoot.resolve("save-a"),"Same World");e.tick(mc);String firstMap=WorldMapEngine.replayMapKey(mc);Path firstDirectory=dir(e);
  mc.level=new ClientLevel("overworld");mc.localServer=new Minecraft.Server(saveRoot.resolve("save-b"),"Same World");e.tick(mc);
  ok(!firstMap.equals(WorldMapEngine.replayMapKey(mc))&&!firstDirectory.equals(dir(e)),"same display name in distinct singleplayer save paths has distinct live and replay map keys");
  mc.localServer=new Minecraft.Server(saveRoot.resolve("placeholder/../save-a"),"Renamed World");
  ok(firstMap.equals(WorldMapEngine.replayMapKey(mc)),"normalized save identity survives display renaming and equivalent paths");
  mc.localServer=new Minecraft.Server(saveRoot.resolve("x".repeat(240)),"Long name");ok(WorldMapEngine.replayMapKey(mc).length()<256,"long save folder names stay within replay map-key limit");
  mc.level=new ClientLevel("overworld");mc.localServer=null;mc.current.ip="test.example:25565";e.tick(mc);
  ok(WorldMapEngine.replayMapKey(mc).isEmpty()&&dir(e).getParent().endsWith("test.example_25565"),"GPS without handshake retains its address cache but cannot identify a replay world");
  mc.current.ip="";ok(WorldMapEngine.replayMapKey(mc).isEmpty(),"missing host does not use a shared anonymous profile");
  mc.current.ip="测".repeat(90);ok(WorldMapEngine.replayMapKey(mc).isEmpty(),"unencodable host leaves recording usable without a map");
  mc.current.ip="same.example:25565";GpsClientWorldKey.pending=true;e.tick(mc);
  ok(WorldMapEngine.replayMapKey(mc).isEmpty()&&e.getOrCreate(0,0,0)==null,"pending server ID suspends sampling before writing an address bucket");
  GpsClientWorldKey.pending=false;GpsClientWorldKey.key="replayworld_00000000-0000-0000-0000-000000000001";e.tick(mc);
  ok(dir(e).getParent().endsWith(GpsClientWorldKey.key)&&WorldMapEngine.replayMapKey(mc).equals(GpsClientWorldKey.key),"remote replay and surveyed tiles share the save ID");
  Path verifiedDir=dir(e);mc.current.ip="another.alias:25565";e.tick(mc);
  ok(dir(e).equals(verifiedDir),"different address of same save retains the map");
  GpsClientWorldKey.key="replayworld_00000000-0000-0000-0000-000000000002";e.tick(mc);
  ok(!dir(e).equals(verifiedDir)&&dir(e).getParent().endsWith(GpsClientWorldKey.key),"same address with another save selects a different map");
  GpsClientWorldKey.key="";
  e=engine();WorldMapDisk.acceptsSaves=false;Path lastWorld=dir(e),priorWorld=lastWorld.resolveSibling("previous_world");
  e.getOrCreate(0,0,0).setSample(0,0xffbb5500,190,4);
  @SuppressWarnings("unchecked") ArrayDeque<WorldMapRetiredTile> backlog=(ArrayDeque<WorldMapRetiredTile>)field(e,"retired");
  for(int i=0;i<256;i++){var savedTile=new WorldMapTile(0,1000+i,0);savedTile.setSample(0,0xff228844,80,4);backlog.add(new WorldMapRetiredTile(priorWorld,savedTile));}
  mc.level=new ClientLevel("the_end");e.tick(mc);
  ok(e.colorAt(0,0)==0&&!e.heightKnownAt(0,0)&&e.qualityAt(0,0)==0&&e.peekResident(0,0,0)==null,"world switch under full retired queue cannot expose previous world terrain");
  ok(e.getOrCreate(0,1,1)==null&&backlog.size()==256,"suspended new world cannot mutate old world while preserving all pending maps");
  WorldMapDisk.acceptsSaves=true;for(int i=0;i<140;i++)e.tick(mc);
  ok(backlog.isEmpty()&&WorldMapDisk.saved.size()==257&&WorldMapDisk.saved.stream().filter(s->s.startsWith(priorWorld.toString())).count()==256&&WorldMapDisk.saved.contains(lastWorld+"/0:0:0"),"IO recovery persists retired maps and previous live map under original paths");
  var resumed=e.getOrCreate(0,0,0);ok(resumed!=null&&!resumed.hasContent()&&e.colorAt(0,0)==0,"new world resumes with its own empty terrain after backpressure recovery");
  resumed.setSample(0,0xff5566aa,75,4);ok(e.heightKnownAt(0,0)&&e.heightAt(0,0)==75,"new world accepts its own samples after recovery");
  System.out.println("PASS "+checks+" production GPS engine/leases/lifecycle/LOD checks; MC/IO/GPU boundaries; actual game NOT_RUN");
 }
}'''


def main():
    home = Path(os.environ.get('JAVA_HOME', 'C:/Program Files/BellSoft/LibericaJDK-17'))
    javac, java = home / 'bin/javac.exe', home / 'bin/java.exe'
    if not javac.exists():
        javac, java = shutil.which('javac'), shutil.which('java')
    with tempfile.TemporaryDirectory(prefix='gps-engine-') as temp:
        work = Path(temp)
        files = []
        for name, source in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source, encoding='utf8')
            files.append(path)
        probe = work / 'GpsEngineProbe.java'
        probe.write_text(PROBE, encoding='utf8')
        files.append(probe)
        files += [WM / (name+'.java') for name in ['WorldMapEngine', 'WorldMapViewport', 'WorldMapOverview', 'WorldMapFoldJob', 'WorldMapRetiredTile', 'WorldMapCoords', 'WorldMapView', 'WorldMapTile', 'WorldMapLoadResult', 'GpsAtlasSample', 'WorldMapSurveyFocus']]
        files += [GPS / (name+'.java') for name in ['GpsTileData', 'GpsTerrainReducer', 'GpsMapSample', 'GpsWorldProfile','GpsMapRules']]
        classes = work / 'classes'
        classes.mkdir()
        subprocess.run([str(javac), '-encoding', 'UTF-8', '-d', str(classes), *map(str, files)], check=True)
        subprocess.run([str(java), '-Xmx256m', '-cp', str(classes), 'com.yourname.radaraddon.client.worldmap.GpsEngineProbe', str(work)], check=True)


if __name__ == '__main__':
    main()
