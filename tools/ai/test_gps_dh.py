"""Real DH reflection bridge: exact dimensions and world-scoped asynchronous cache.

Minecraft and DH wrappers are fixtures; this is not a live DH/VS game test.
"""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
BASE = "com/yourname/radaraddon/client/worldmap/"


def tree():
    files = {}
    for path in (ROOT / "src/main/java" / BASE).glob("WorldMapDh*.java"):
        files[BASE + path.name] = path.read_text(encoding="utf-8-sig")

    def add(name, body):
        package, _, _ = name.rpartition(".")
        files[name.replace(".", "/") + ".java"] = "package " + package + ";\n" + body

    add("org.jetbrains.annotations.Nullable", "public @interface Nullable {}")
    add("org.slf4j.Logger", "public class Logger {public int warnings;public void warn(String format,Object reason){warnings++;}}")
    add("org.slf4j.LoggerFactory", "public class LoggerFactory {public static final Logger LOGGER=new Logger();public static Logger getLogger(String name){return LOGGER;}}")
    add("net.minecraftforge.fml.ModList", "public class ModList {public static ModList get(){return new ModList();} public boolean isLoaded(String id){return true;}}")
    add("net.minecraft.resources.ResourceLocation", "public record ResourceLocation(String name) {public static ResourceLocation tryParse(String id){return new ResourceLocation(id);} public String getPath(){return name.substring(name.indexOf(':')+1);} public String toString(){return name;}}")
    add("net.minecraft.core.Holder", "public record Holder<T>(T value) {}")
    add("net.minecraft.core.registries.Registries", "public class Registries {public static final Object BIOME=new Object();}")
    add("net.minecraft.tags.FluidTags", "public class FluidTags {public static final Object LAVA=new Object(),WATER=new Object();}")
    add("net.minecraft.world.level.biome.Biome", "public class Biome {public int getWaterColor(){return 0x3377AA;} public int getGrassColor(double x,double z){return 0x338855;}}")
    add("net.minecraft.world.level.block.state.BlockState", "public class BlockState {public Fluid getFluidState(){return new Fluid();} public static class Fluid {public boolean isEmpty(){return true;} public boolean is(Object tag){return false;}}}")
    add("net.minecraft.client.multiplayer.ClientLevel", """public class ClientLevel {
 private final String name;public ClientLevel(String n){name=n;}public long getGameTime(){return tick++;}private long tick;
 public Key dimension(){return new Key(new net.minecraft.resources.ResourceLocation(name));}
 public record Key(net.minecraft.resources.ResourceLocation location){}
 public Access registryAccess(){return new Access();}public static class Access {public Registry registryOrThrow(Object key){return new Registry();}}
 public static class Registry {public net.minecraft.world.level.biome.Biome get(net.minecraft.resources.ResourceLocation id){return null;}}
} """)
    add("com.yourname.radaraddon.client.worldmap.WorldMapAppearance", "public class WorldMapAppearance {public static int colorDetached(net.minecraft.world.level.block.state.BlockState state,net.minecraft.world.level.biome.Biome biome,int x,int z){return 0x557799;}public static boolean skippable(net.minecraft.world.level.block.state.BlockState state){return false;}}")
    add("com.yourname.radaraddon.client.worldmap.WorldMapSampler", "public class WorldMapSampler {public static int mixRgb(int a,int b,float fraction){return a;}}")
    files[BASE + "DhBridgeProbe.java"] = HARNESS
    return files


HARNESS = r'''package com.yourname.radaraddon.client.worldmap;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.multiplayer.ClientLevel;
public class DhBridgeProbe {
 static int checks;
 static void check(boolean condition,String reason){if(!condition)throw new AssertionError(reason);checks++;}
 static Object get(String name)throws Exception{Field f=WorldMapDh.class.getDeclaredField(name);f.setAccessible(true);return f.get(null);}
 static void set(String name,Object value)throws Exception{Field f=WorldMapDh.class.getDeclaredField(name);f.setAccessible(true);f.set(null,value);}
 public static class Wrapper {final String name;Wrapper(String n){name=n;}public String getDimensionName(){return name;}}
 public static class Proxy {
  List<Wrapper> levels=List.of();Wrapper single;
  public Iterable<Wrapper> getAllLoadedLevelWrappers(){return levels;}
  public Wrapper getSinglePlayerLevel(){return single;}
  public boolean worldLoaded(){return true;}
 }
 public static class Cache {
  volatile boolean fail,cleared;volatile Thread clearThread;
  public void clear(){clearThread=Thread.currentThread();cleared=true;if(fail)throw new IllegalStateException("fixture clear failure");}
 }
 public static class Block {
  static volatile Thread colorThread;
  public boolean isAir(){return false;}public boolean isLiquid(){return false;}
  public Object getWrappedMcObject(){colorThread=Thread.currentThread();return new net.minecraft.world.level.block.state.BlockState();}
 }
 public static class Point {
  public int topYBlockPos;public Object blockStateWrapper=new Block();public Object biomeWrapper;
  Point(int top){topYBlockPos=top;}
 }
 public static class Result {public boolean success=true;public Object payload;Result(Object[] p){payload=p;}}
 public static class Repo {
  volatile CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
  volatile int generation;
  volatile boolean failQuery;
  final List<Cache> caches=new CopyOnWriteArrayList<>();volatile Cache used;volatile Thread queryThread,createThread;
  public Object createSoftCache(){createThread=Thread.currentThread();var c=new Cache();caches.add(c);return c;}
  public Result getColumnDataAtBlockPos(Object wrapper,int x,int z,Object cache)throws Exception {
   if(failQuery)throw new IllegalStateException("temporary DH read failure");
   queryThread=Thread.currentThread();used=(Cache)cache;int top=100+x+generation;entered.countDown();release.await();return new Result(x==999?new Object[0]:new Object[]{new Point(top)});
  }
 }
 static int[] untilSample(ClientLevel level,int x,int z)throws Exception {
  long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);int[] sample;
  do {sample=WorldMapDh.column(level,x,z);if(sample!=null)return sample;Thread.sleep(2);}while(System.nanoTime()<end);
  throw new AssertionError("timed out waiting for column "+x);
 }
 static Object wrapper(String id)throws Exception {Method m=WorldMapDh.class.getDeclaredMethod("levelWrapper",ClientLevel.class);m.setAccessible(true);return m.invoke(null,new ClientLevel(id));}
 public static void main(String[] args)throws Exception {
  var proxy=new Proxy();var overworld=new Wrapper("minecraft:overworld");var nether=new Wrapper("minecraft:the_nether");
  set("worldProxy",proxy);set("mAllLevels",Proxy.class.getMethod("getAllLoadedLevelWrappers"));set("mSingleLevel",Proxy.class.getMethod("getSinglePlayerLevel"));set("mDimName",Wrapper.class.getMethod("getDimensionName"));
  proxy.levels=List.of(overworld);proxy.single=overworld;
  check(wrapper("minecraft:the_nether")==null,"unavailable nether cannot borrow overworld");
  proxy.levels=List.of(overworld,nether);
  check(wrapper("minecraft:the_nether")==nether,"select exact nether among two levels");
  check(wrapper("minecraft:overworld")==overworld,"select exact overworld among two levels");
  var custom=new Wrapper("example:overworld");proxy.levels=List.of(custom,overworld);
  check(wrapper("example:overworld")==custom,"namespace belongs to dimension identity");
  check(wrapper("minecraft:overworld")==overworld,"custom same-path does not shadow vanilla");
  proxy.levels=List.of(new Wrapper("overworld"),new Wrapper("prefix minecraft:overworld suffix"),custom);proxy.single=null;
  check(wrapper("minecraft:overworld")==null,"bare path and substring names are not aliases");
  set("mAllLevels",null);proxy.single=overworld;
  check(wrapper("minecraft:the_nether")==null,"single-level fallback must also match dimension");
  check(wrapper("minecraft:overworld")==overworld,"verified single-level fallback remains compatible");
  set("mDimName",null);check(wrapper("minecraft:overworld")==null,"unverifiable wrapper remains unknown");
  set("mDimName",Wrapper.class.getMethod("getDimensionName"));set("mAllLevels",Proxy.class.getMethod("getAllLoadedLevelWrappers"));proxy.levels=List.of(overworld);proxy.single=overworld;
  var repo=new Repo();Method column=Repo.class.getMethod("getColumnDataAtBlockPos",Object.class,int.class,int.class,Object.class);
  set("repo",repo);set("mColumn",column);set("bound",true);set("disabled",false);set("mWorldLoaded",Proxy.class.getMethod("worldLoaded"));
  set("source",new WorldMapDhReflectionSource(repo,column,Repo.class.getMethod("createSoftCache"),Cache.class.getMethod("clear"),Result.class.getField("success"),Result.class.getField("payload")));
  set("mIsAir",Block.class.getMethod("isAir"));set("mIsLiquid",Block.class.getMethod("isLiquid"));set("mWrapped",Block.class.getMethod("getWrappedMcObject"));
  set("fTopY",Point.class.getField("topYBlockPos"));set("fBlock",Point.class.getField("blockStateWrapper"));set("fBiome",Point.class.getField("biomeWrapper"));
  var level=new ClientLevel("minecraft:overworld");long started=System.nanoTime();
  check(WorldMapDh.column(level,1,2)==null&&WorldMapDh.budgetSkip(),"pending DH column retains pixel cursor");
  check(System.nanoTime()-started<TimeUnit.MILLISECONDS.toNanos(500),"client does not wait for blocked DH future");
  check(repo.entered.await(2,TimeUnit.SECONDS),"worker starts actual reflective repo query");
  check(repo.createThread!=Thread.currentThread()&&repo.queryThread!=Thread.currentThread(),"cache creation and raw column read stay off client");
  repo.release.countDown();int[] sample=untilSample(level,1,2);
  check(sample[0]==0xff557799&&sample[1]==100&&!WorldMapDh.budgetSkip(),"complete raw result is painted on consumer");
  check(Block.colorThread==Thread.currentThread(),"Minecraft color conversion remains on client");
  Cache old=repo.used;old.fail=true;WorldMapDh.onLogout();
  check((long)get("lookupTick")==Long.MIN_VALUE&&(int)get("tickLookups")==0&&!WorldMapDh.budgetSkip(),"logout resets per-world lookup budget");
  var next=new ClientLevel("minecraft:overworld");sample=untilSample(next,3,4);
  check(old.cleared&&old.clearThread!=Thread.currentThread(),"cache cleanup runs only on worker");
  check(repo.used!=old&&sample[1]==102,"failed old cache clear cannot contaminate next world");
  repo.entered=new CountDownLatch(1);repo.release=new CountDownLatch(1);
  check(WorldMapDh.column(next,11,0)==null&&WorldMapDh.budgetSkip(),"old world has an outstanding column");
  check(repo.entered.await(2,TimeUnit.SECONDS),"old column entered query");
  started=System.nanoTime();WorldMapDh.onLogout();
  check(System.nanoTime()-started<TimeUnit.MILLISECONDS.toNanos(500),"logout never waits for blocked query or cleanup");
  repo.generation=1000;repo.release.countDown();var third=new ClientLevel("minecraft:overworld");sample=untilSample(third,11,0);
  check(sample[1]==1110,"same coordinates in new world cannot consume old world column");
  long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);boolean complete=false;
  do {if(WorldMapDh.column(third,999,0)!=null)throw new AssertionError("empty column has no fabricated terrain");if(!WorldMapDh.budgetSkip()){complete=true;break;}Thread.sleep(2);}while(System.nanoTime()<end);
  check(complete,"explicit empty DH result advances map cursor");
  repo.failQuery=true;
  for(int i=0;i<13;i++){
   end=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);complete=false;
   do {WorldMapDh.column(third,1500+i,0);if(!WorldMapDh.budgetSkip()){complete=true;break;}Thread.sleep(2);}while(System.nanoTime()<end);
   if(!complete)throw new AssertionError("missing failed-query completion "+i);
  }
  check(!(boolean)get("disabled")&&!WorldMapDh.available(),"thirteen temporary failures cause backoff, not permanent disable");
  check((long)get("runtimeRetryAt")-System.nanoTime()>TimeUnit.SECONDS.toNanos(20),"runtime retry delay is finite thirty seconds");
  check(org.slf4j.LoggerFactory.LOGGER.warnings==1,"runtime failure logging is rate limited");
  set("runtimeRetryAt",System.nanoTime()-1);check(WorldMapDh.available(),"runtime backoff expires without rebinding DH");
  set("runtimeRetryAt",System.nanoTime()+TimeUnit.SECONDS.toNanos(30));
  WorldMapDh.onLogout();
  check(WorldMapDh.available()&&(long)get("runtimeRetryAt")==0,"logout clears runtime backoff");
  repo.failQuery=false;sample=untilSample(new ClientLevel("minecraft:overworld"),7,0);
  check(sample[1]==1106,"new world recovers from earlier transient DH errors");WorldMapDh.onLogout();
  System.out.println("PASS DH bridge "+checks+" checks (production reflection; Minecraft/DH fixtures)");
 }
}'''


def run(files):
    with tempfile.TemporaryDirectory(prefix="gps-dh-") as directory:
        root = Path(directory)
        for name, body in files.items():
            path = root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding="utf-8")
        sources = [str(path) for path in root.rglob("*.java")]
        build = subprocess.run([shutil.which("javac"), "-encoding", "UTF-8", "-d", str(root / "classes"), *sources], capture_output=True, text=True, encoding="utf-8", errors="replace")
        if build.returncode:
            raise AssertionError(build.stderr)
        return subprocess.run([shutil.which("java"), "-Xmx256m", "-cp", str(root / "classes"), "com.yourname.radaraddon.client.worldmap.DhBridgeProbe"], capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=30)


if __name__ == "__main__":
    result = run(tree())
    print(result.stdout, result.stderr)
    assert result.returncode == 0
    files = tree()
    key = BASE + "WorldMapDh.java"
    files[key] = files[key].replace("if (want.equals(n)) return w;", "if (n != null) return w;")
    result = run(files)
    assert result.returncode != 0, "fallback to the first DH dimension must fail the bridge probe"
    print("PASS rejected wrong-dimension fallback: " + result.stderr.splitlines()[0])
