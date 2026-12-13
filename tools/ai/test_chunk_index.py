"""PERF-1 (user 10-27 "都修了 看能不能有什么技术突破的方法修复", spark w3zWH1LOrx): chunk-system costs fixed at the root.

1. ChunkHolderIndex: vanilla tickChunks (via c2me's includeAccessibleChunks) and VS 2.3 postTick walked every chunk holder each
   tick (7.7 % + 7.6 % of the server thread). getChunks now hands those two callers the indexed loaded / ticking holders.
   A world of moving tickets (players, a parked ship, a fast AI) runs vanilla's level rules (updateChunkScheduling, toDrop,
   pendingUnloads, updateFutures, promotion, unloads); every tick the holders each caller acts on equal the whole-map answer,
   LoadedChunkScan visits the same chunks, other callers keep vanilla's iterable. Mutant: a holder update the index misses is
   caught by the self-check and every caller falls back to vanilla, still exact.
2. ChunkDropFast + the real MixinChunkMapDistanceDrop (driven HEAD -> body -> RETURN as Mixin weaves it): isChunkToRemove equals
   toDrop.contains on every query of the same world; most answers skip the set. Mutant: a toDrop entry with a loaded-level holder
   (a c2me-style divergence) is caught by sampling and the set answers again.
3. CbcDamageUnloaded against CBC 5.8.2's tick (rebuilt from its bytecode): no synchronous chunk load; the damage maps end equal to
   CBC's own run (unloaded entries heal at its rate); loaded entries get the same packets; all-unloaded skips CBC and marks dirty;
   a throwing tick loses nothing; float values heal; an unknown layout leaves CBC alone.
4. AiWreckSite chunk bounds never exclude a chunk that holds a cell; source contracts for the mixins and call sites.
Needs a JDK and the fastutil + DataFixerUpper jars from the Gradle cache (or MC_LIBS=dir holding them); else the runtime part SKIPs.
Run: python tools/ai/test_chunk_index.py
"""
from pathlib import Path
import json
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def find_jar(pattern):
    roots = [Path(os.environ["MC_LIBS"])] if os.environ.get("MC_LIBS") else []
    roots.append(Path.home() / ".gradle/caches/modules-2/files-2.1")
    for r in roots:
        if r.is_dir():
            hits = sorted(r.rglob(pattern))
            if hits:
                return hits[-1]
    return None


STUBS = {
    "org/spongepowered/asm/mixin/Mixin.java": """package org.spongepowered.asm.mixin;
public @interface Mixin { Class<?>[] value() default {}; String[] targets() default {}; int priority() default 1000; boolean remap() default true; }""",
    "org/spongepowered/asm/mixin/Unique.java": "package org.spongepowered.asm.mixin; public @interface Unique {}",
    "org/spongepowered/asm/mixin/injection/At.java": "package org.spongepowered.asm.mixin.injection; public @interface At { String value(); String target() default \"\"; Shift shift() default Shift.NONE; enum Shift { NONE, BEFORE, AFTER, BY } }",
    "org/spongepowered/asm/mixin/injection/Inject.java": """package org.spongepowered.asm.mixin.injection;
public @interface Inject { String[] method(); At[] at(); boolean cancellable() default false; boolean remap() default true; int require() default -1; }""",
    "org/spongepowered/asm/mixin/injection/callback/CallbackInfo.java": """package org.spongepowered.asm.mixin.injection.callback;
public class CallbackInfo { private boolean cancelled; final boolean cancellable; public CallbackInfo(String n,boolean c){cancellable=c;}
 public void cancel(){if(!cancellable)throw new IllegalStateException("not cancellable");cancelled=true;} public boolean isCancelled(){return cancelled;} }""",
    "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable.java": """package org.spongepowered.asm.mixin.injection.callback;
public class CallbackInfoReturnable<R> extends CallbackInfo { R value; public CallbackInfoReturnable(String n,boolean c){super(n,c);}
 public CallbackInfoReturnable(String n,boolean c,R v){super(n,c);value=v;} public void setReturnValue(R v){cancel();value=v;}
 public R getReturnValue(){return value;} public boolean getReturnValueZ(){return (Boolean)value;} }""",
    "rbasamoyai/createbigcannons/base/PartialBlockDamageManager.java": "package rbasamoyai.createbigcannons.base; public class PartialBlockDamageManager {}",
    "net/minecraftforge/fml/util/ObfuscationReflectionHelper.java": """package net.minecraftforge.fml.util; import java.lang.reflect.Field;
public class ObfuscationReflectionHelper { public static Field findField(Class<?> c,String n){try{Field f=c.getDeclaredField(n);f.setAccessible(true);return f;}catch(NoSuchFieldException e){throw new RuntimeException(e);}} }""",
    "com/yourname/radaraddon/RadarAddonMod.java": """package com.yourname.radaraddon; import java.util.*;
public class RadarAddonMod { public static final Log LOGGER=new Log();
 public static class Log { public final List<String> lines=new ArrayList<>(); public void warn(String f,Object... a){lines.add("WARN "+f);} public void info(String f,Object... a){lines.add("INFO "+f);} } }""",
    "net/minecraft/world/level/ChunkPos.java": """package net.minecraft.world.level;
public class ChunkPos { public final int x,z; public ChunkPos(int x,int z){this.x=x;this.z=z;} public ChunkPos(long p){this(getX(p),getZ(p));}
 public long toLong(){return asLong(x,z);} public static long asLong(int x,int z){return (long)x&0xFFFFFFFFL|((long)z&0xFFFFFFFFL)<<32;}
 public static int getX(long p){return (int)(p&0xFFFFFFFFL);} public static int getZ(long p){return (int)(p>>>32&0xFFFFFFFFL);}
 public boolean equals(Object o){return o instanceof ChunkPos c&&c.x==x&&c.z==z;} public int hashCode(){return 31*x+z;} public String toString(){return "["+x+", "+z+"]";} }""",
    "net/minecraft/core/BlockPos.java": """package net.minecraft.core;
public class BlockPos { final int x,y,z; public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
 public static long asLong(int x,int y,int z){return ((long)x&0x3FFFFFFL)<<38|((long)y&0xFFFL)|((long)z&0x3FFFFFFL)<<12;}
 public static int getX(long p){return (int)(p>>38);} public static int getY(long p){return (int)(p<<52>>52);} public static int getZ(long p){return (int)(p<<26>>38);}
 public boolean equals(Object o){return o instanceof BlockPos b&&b.x==x&&b.y==y&&b.z==z;} public int hashCode(){return (x*31+y)*31+z;} public String toString(){return x+","+y+","+z;} }""",
    "net/minecraft/world/level/Level.java": "package net.minecraft.world.level; public class Level {}",
    "net/minecraft/world/level/chunk/ChunkAccess.java": """package net.minecraft.world.level.chunk; import net.minecraft.world.level.ChunkPos;
public class ChunkAccess { final ChunkPos pos; public ChunkAccess(ChunkPos p){pos=p;} public ChunkPos getPos(){return pos;} }""",
    "net/minecraft/world/level/chunk/LevelChunk.java": """package net.minecraft.world.level.chunk; import net.minecraft.world.level.ChunkPos;
public class LevelChunk extends ChunkAccess { public LevelChunk(ChunkPos p){super(p);} }""",
    "net/minecraft/server/level/FullChunkStatus.java": """package net.minecraft.server.level;
public enum FullChunkStatus { INACCESSIBLE, FULL, BLOCK_TICKING, ENTITY_TICKING; public boolean isOrAfter(FullChunkStatus o){return ordinal()>=o.ordinal();} }""",
    "net/minecraft/server/level/ChunkLevel.java": """package net.minecraft.server.level;
public class ChunkLevel { public static final int MAX_LEVEL=44; public static boolean isLoaded(int l){return l<=MAX_LEVEL;}
 public static FullChunkStatus fullStatus(int l){return l<=31?FullChunkStatus.ENTITY_TICKING:l<=32?FullChunkStatus.BLOCK_TICKING:l<=33?FullChunkStatus.FULL:FullChunkStatus.INACCESSIBLE;} }""",
    # vanilla 1.20.1 ChunkHolder.updateFutures, futures part (bytecode-checked: assigned only here and in the constructor), then the mixin's RETURN hook
    "net/minecraft/server/level/ChunkHolder.java": """package net.minecraft.server.level;
import com.mojang.datafixers.util.Either; import java.util.concurrent.*; import net.minecraft.world.level.ChunkPos; import net.minecraft.world.level.chunk.LevelChunk;
public class ChunkHolder { public interface ChunkLoadingFailure {} static final ChunkLoadingFailure FAIL=new ChunkLoadingFailure(){};
 static final Either<LevelChunk,ChunkLoadingFailure> UNLOADED=Either.right(FAIL); static final CompletableFuture<Either<LevelChunk,ChunkLoadingFailure>> SENTINEL=CompletableFuture.completedFuture(UNLOADED);
 public static boolean hook=true; public static double missRate=0; public static java.util.Random rnd=new java.util.Random(1);
 final ChunkPos pos; int ticketLevel, oldTicketLevel=ChunkLevel.MAX_LEVEL+1; final LevelChunk chunk;
 volatile CompletableFuture<Either<LevelChunk,ChunkLoadingFailure>> full=SENTINEL, ticking=SENTINEL, entity=SENTINEL;
 public ChunkHolder(ChunkPos p,int level){pos=p;ticketLevel=level;chunk=new LevelChunk(p);}
 public ChunkPos getPos(){return pos;} public int getTicketLevel(){return ticketLevel;} void setTicketLevel(int l){ticketLevel=l;}
 public CompletableFuture<Either<LevelChunk,ChunkLoadingFailure>> getFullChunkFuture(){return full;}
 public CompletableFuture<Either<LevelChunk,ChunkLoadingFailure>> getTickingChunkFuture(){return ticking;}
 public CompletableFuture<Either<LevelChunk,ChunkLoadingFailure>> getEntityTickingChunkFuture(){return entity;}
 static boolean live(CompletableFuture<Either<LevelChunk,ChunkLoadingFailure>> f){Either<LevelChunk,ChunkLoadingFailure> e=f.getNow(null);return e!=null&&e.left().isPresent();}
 public boolean liveFull(){return live(full);} public boolean liveTicking(){return live(ticking);}
 /** test only: another holder object for the same chunk, same level and futures (a replacement nobody noted) */
 public ChunkHolder twin(){ChunkHolder h=new ChunkHolder(pos,ticketLevel);h.oldTicketLevel=oldTicketLevel;h.full=full;h.ticking=ticking;h.entity=entity;return h;}
 protected void updateFutures(ChunkMap map,Executor ex){
  FullChunkStatus o=ChunkLevel.fullStatus(oldTicketLevel), n=ChunkLevel.fullStatus(ticketLevel);
  if(!o.isOrAfter(FullChunkStatus.FULL)&&n.isOrAfter(FullChunkStatus.FULL))full=new CompletableFuture<>();
  if(o.isOrAfter(FullChunkStatus.FULL)&&!n.isOrAfter(FullChunkStatus.FULL)){full.complete(UNLOADED);full=SENTINEL;}
  if(!o.isOrAfter(FullChunkStatus.BLOCK_TICKING)&&n.isOrAfter(FullChunkStatus.BLOCK_TICKING))ticking=new CompletableFuture<>();
  if(o.isOrAfter(FullChunkStatus.BLOCK_TICKING)&&!n.isOrAfter(FullChunkStatus.BLOCK_TICKING)){ticking.complete(UNLOADED);ticking=SENTINEL;}
  if(!o.isOrAfter(FullChunkStatus.ENTITY_TICKING)&&n.isOrAfter(FullChunkStatus.ENTITY_TICKING))entity=new CompletableFuture<>();
  if(o.isOrAfter(FullChunkStatus.ENTITY_TICKING)&&!n.isOrAfter(FullChunkStatus.ENTITY_TICKING)){entity.complete(UNLOADED);entity=SENTINEL;}
  oldTicketLevel=ticketLevel;
  if(hook&&!(missRate>0&&rnd.nextDouble()<missRate))com.yourname.radaraddon.world.ChunkHolderIndex.noteFutures(this,map); }
 /** the chunk finished loading: pending futures complete in order full -> ticking -> entity ticking */
 void progress(java.util.Random r){Either<LevelChunk,ChunkLoadingFailure> ok=Either.left(chunk);
  if(full!=SENTINEL&&!full.isDone()&&r.nextInt(3)>0)full.complete(ok);
  if(full.isDone()&&ticking!=SENTINEL&&!ticking.isDone()&&r.nextInt(3)>0)ticking.complete(ok);
  if(ticking.isDone()&&entity!=SENTINEL&&!entity.isDone()&&r.nextInt(3)>0)entity.complete(ok);} }""",
    "net/minecraft/server/level/DistanceManager.java": """package net.minecraft.server.level; import java.util.concurrent.Executor;
public abstract class DistanceManager { protected DistanceManager(Executor a,Executor b){}
 protected abstract boolean isChunkToRemove(long pos); protected abstract ChunkHolder getChunk(long pos);
 protected abstract ChunkHolder updateChunkScheduling(long pos,int level,ChunkHolder holder,int old); }""",
    # vanilla 1.20.1 ChunkMap: updateChunkScheduling (bytecode-checked), processUnloads, promoteChunkMap; getChunks with the mixin's HEAD hook
    "net/minecraft/server/level/ChunkMap.java": """package net.minecraft.server.level;
import it.unimi.dsi.fastutil.longs.*; import java.util.*; import net.minecraft.world.level.ChunkPos;
import com.yourname.radaraddon.world.ChunkHolderIndex; import com.yourname.radaraddon.world.ChunkIndexHost;
public class ChunkMap {
 // Only the runtime subclass has the injected interface. Java 17 rejects a redundant instanceof pattern.
 public static final class WovenMap extends ChunkMap implements ChunkIndexHost {}
 private final Long2ObjectLinkedOpenHashMap<ChunkHolder> updatingChunkMap=new Long2ObjectLinkedOpenHashMap<>();
 private volatile Long2ObjectLinkedOpenHashMap<ChunkHolder> visibleChunkMap=new Long2ObjectLinkedOpenHashMap<>();
 final Long2ObjectLinkedOpenHashMap<ChunkHolder> pendingUnloads=new Long2ObjectLinkedOpenHashMap<>();
 public final LongSet toDrop=new LongOpenHashSet(); final List<ChunkHolder> changed=new ArrayList<>(); boolean modified; public static boolean inPlace, skipHookOnce;
 private final ChunkHolderIndex radaraddon$index=new ChunkHolderIndex(); public static boolean hook=true;
 public ChunkHolderIndex radaraddon$holderIndex(){return radaraddon$index;}
 public Iterable<ChunkHolder> getChunks(){if(skipHookOnce)skipHookOnce=false;else if(hook){Iterable<ChunkHolder> r=ChunkHolderIndex.chunksFor(this);if(r!=null)return r;}return Collections.unmodifiableCollection(visibleChunkMap.values());}
 public Iterable<ChunkHolder> callGetChunks(){return getChunks();}
 public Collection<ChunkHolder> wholeMap(){return visibleChunkMap.values();} public ChunkHolder visible(long p){return visibleChunkMap.get(p);}
 public ChunkHolder updating(long p){return updatingChunkMap.get(p);} public int holders(){return visibleChunkMap.size();}
 public int levelOf(long p){ChunkHolder h=updatingChunkMap.get(p);return h==null?ChunkLevel.MAX_LEVEL+1:h.getTicketLevel();}
 public void setLevel(long p,int level){ChunkHolder h=updatingChunkMap.get(p);int old=h==null?ChunkLevel.MAX_LEVEL+1:h.getTicketLevel();if(old==level)return;
  h=updateChunkScheduling(p,level,h,old);if(h!=null)changed.add(h);}
 ChunkHolder updateChunkScheduling(long p,int level,ChunkHolder h,int old){
  if(!ChunkLevel.isLoaded(old)&&!ChunkLevel.isLoaded(level))return h;
  if(h!=null)h.setTicketLevel(level);
  if(h!=null){if(!ChunkLevel.isLoaded(level))toDrop.add(p);else toDrop.remove(p);}
  if(ChunkLevel.isLoaded(level)&&h==null){h=pendingUnloads.remove(p);if(h!=null)h.setTicketLevel(level);else h=new ChunkHolder(new ChunkPos(p),level);updatingChunkMap.put(p,h);modified=true;}
  return h;}
 public void runUpdates(){for(ChunkHolder h:changed)h.updateFutures(this,null);changed.clear();}
 /** vanilla promoteChunkMap: a new map only when holders were added or removed (inPlace: a hypothetical in-place edit) */
 public void promote(){if(!modified)return;modified=false;if(inPlace){visibleChunkMap.clear();visibleChunkMap.putAll(updatingChunkMap);}else visibleChunkMap=updatingChunkMap.clone();}
 public void progress(Random r){for(ChunkHolder h:updatingChunkMap.values())h.progress(r);}
 public boolean swap(long p){ChunkHolder h=updatingChunkMap.get(p);if(h==null||!h.liveFull())return false;updatingChunkMap.put(p,h.twin());modified=true;return true;}
 public void processUnloads(Random r){LongIterator it=toDrop.iterator();while(it.hasNext()){long p=it.nextLong();it.remove();ChunkHolder h=updatingChunkMap.remove(p);if(h!=null){pendingUnloads.put(p,h);modified=true;}}
  pendingUnloads.values().removeIf(h->r.nextInt(4)==0);} }""",
    "net/minecraft/server/level/ServerChunkCache.java": """package net.minecraft.server.level;
import java.util.*; import net.minecraft.world.level.ChunkPos; import net.minecraft.world.level.chunk.LevelChunk;
public class ServerChunkCache { public final ChunkMap chunkMap=new ChunkMap.WovenMap(); public final Set<Long> extraLoaded=new HashSet<>(); public int iterated;
 /** vanilla: a LevelChunk only for a holder at a loaded (FULL) level whose chunk is in */
 public LevelChunk getChunkNow(int x,int z){long p=ChunkPos.asLong(x,z);ChunkHolder h=chunkMap.visible(p);
  if(h!=null&&ChunkLevel.fullStatus(h.getTicketLevel()).isOrAfter(FullChunkStatus.FULL)&&h.liveFull())return h.chunk;
  return extraLoaded.contains(p)?new LevelChunk(new ChunkPos(p)):null;}
 /** vanilla tickChunks loop with c2me's includeAccessibleChunks (the full-chunk future); woven: MixinServerChunkCacheScanMark's two hooks around the invoke */
 public static boolean markWoven=true;
 public Set<ChunkHolder> tickChunks(){Set<ChunkHolder> s=new HashSet<>();if(markWoven)com.yourname.radaraddon.world.ChunkHolderIndex.markTickChunks(chunkMap);
  Iterable<ChunkHolder> all=chunkMap.getChunks();if(markWoven)com.yourname.radaraddon.world.ChunkHolderIndex.unmarkTickChunks();
  for(ChunkHolder h:all){iterated++;if(h.liveFull())s.add(h);}return s;} }""",
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
import java.util.*; import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level;
public class ServerLevel extends Level { public final ServerChunkCache cache=new ServerChunkCache(); public long time; public Object dim="minecraft:overworld";
 public final Map<BlockPos,String> blocks=new HashMap<>(); public int syncLoads, vsIterated;
 public ServerChunkCache getChunkSource(){return cache;} public long getGameTime(){return time;} public Object dimension(){return dim;}
 /** Level.getChunkAt(pos).getBlockState(pos): an unloaded chunk is loaded on the spot (counted) */
 public String stateAt(BlockPos p){if(cache.getChunkNow(p.getX()>>4,p.getZ()>>4)==null)syncLoads++;return blocks.getOrDefault(p,"stone");}
 /** VS 2.3 MixinServerLevel.postTick: holders through its ChunkMapAccessor invoker, the ticking future */
 public Set<ChunkHolder> handler$bgj000$postTick(){Set<ChunkHolder> s=new HashSet<>();for(ChunkHolder h:cache.chunkMap.callGetChunks()){vsIterated++;if(h.liveTicking())s.add(h);}return s;}
 /** any other caller (e.g. a save or debug dump) */
 public int otherCaller(){int n=0;for(ChunkHolder h:cache.chunkMap.getChunks())n++;return n;} }""",
}

PROBE = r"""package probe;
import java.util.*; import java.lang.reflect.*; import java.util.function.Consumer;
import net.minecraft.core.BlockPos; import net.minecraft.server.level.*; import net.minecraft.world.level.ChunkPos; import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk; import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.yourname.radaraddon.RadarAddonMod; import com.yourname.radaraddon.world.*; import com.yourname.radaraddon.vs2.LoadedChunkScan;
import com.yourname.radaraddon.destruction.CbcDamageUnloaded; import com.yourname.radaraddon.wreck.AiWreckSite;
import com.yourname.radaraddon.mixin.perf.MixinChunkMapDistanceDrop;

public class Probe {
 /** the real mixin class, woven the way Mixin does it: HEAD handler, the vanilla body (toDrop.contains), RETURN handler */
 static final class Woven extends MixinChunkMapDistanceDrop { final ChunkMap map; long fast, asked;
  Woven(ChunkMap m){super(null,null);map=m;}
  static final Method HEAD, RET; static { try { HEAD=MixinChunkMapDistanceDrop.class.getDeclaredMethod("radaraddon$notQueued",long.class,CallbackInfoReturnable.class);
   RET=MixinChunkMapDistanceDrop.class.getDeclaredMethod("radaraddon$compareQueued",long.class,CallbackInfoReturnable.class); HEAD.setAccessible(true); RET.setAccessible(true);} catch(Exception e){throw new RuntimeException(e);} }
  protected ChunkHolder getChunk(long p){return map.updating(p);}
  protected ChunkHolder updateChunkScheduling(long p,int l,ChunkHolder h,int o){return h;}
  protected boolean isChunkToRemove(long p){ asked++; try{ CallbackInfoReturnable<Boolean> c=new CallbackInfoReturnable<>("isChunkToRemove",true); HEAD.invoke(this,p,c);
   if(c.isCancelled()){fast++;return c.getReturnValueZ();}
   boolean r=map.toDrop.contains(p); RET.invoke(this,p,new CallbackInfoReturnable<>("isChunkToRemove",false,r)); return r;}catch(Exception e){throw new RuntimeException(e);} }
  boolean ask(long p){return isChunkToRemove(p);} }

 // tickets: {x, z, level}; players / a ship / an AI, region-ticket rule level(p) = min(ticket + chebyshev distance), capped at MAX+1
 static int R=48, WARM=20; static final List<int[]> TICKETS=new ArrayList<>();
 static int want(int x,int z){int best=ChunkLevel.MAX_LEVEL+1;for(int[] t:TICKETS)best=Math.min(best,t[2]+Math.max(Math.abs(x-t[0]),Math.abs(z-t[1])));return Math.min(best,ChunkLevel.MAX_LEVEL+1);}

 static String world(String mode){
  Random r=new Random(7); ServerLevel level=new ServerLevel(); ChunkMap map=level.getChunkSource().chunkMap; Woven dm=new Woven(map);
  if(mode.equals("missed")) ChunkHolder.missRate=0.002;
  if(mode.equals("unwoven")) ServerChunkCache.markWoven=false;
  if(mode.equals("inplace")) ChunkMap.inPlace=true;
  long staleDiff=0, staleTried=0, walks0=0;
  TICKETS.clear(); TICKETS.add(new int[]{0,0,31}); TICKETS.add(new int[]{20,-10,31}); TICKETS.add(new int[]{-30,25,31}); TICKETS.add(new int[]{12,30,30});
  // quiet: a stationary world; a loader inside the big ticket's halo toggles its level, so chunks change FULL status with no holder added or removed
  boolean quiet=mode.equals("quiet")||mode.equals("halo"); if(quiet){TICKETS.clear();TICKETS.add(new int[]{0,0,31});TICKETS.add(new int[]{3,3,34});}
  int swaps=0;
  int ticks=160; long diffTick=0, diffVs=0, diffScan=0, wholeTick=0, wholeVs=0, other=0, otherWhole=0, dropDiff=0, dropAsked=0;
  boolean diverged=false; long afterDiverge=0, wrongAfter=0, diffOff=0;
  for(int t=0;t<ticks;t++){ level.time=t;
   // players walk / fly, the AI dashes, the ship stays
   // (tickets move on one tick in four, like walking across chunk borders; futures keep completing every tick)
   if(mode.equals("halo"))map.setLevel(ChunkPos.asLong(6,6),36+(t%2));
   else if(quiet){if(t%6==0)TICKETS.get(1)[2]=TICKETS.get(1)[2]==22?34:22;}
   else if(t%4==0){TICKETS.get(0)[0]+=r.nextInt(3)-1; TICKETS.get(0)[1]+=r.nextInt(3)-1; TICKETS.get(1)[0]+=r.nextInt(5)-2;
   TICKETS.get(3)[0]+=(t/20)%2==0?2:-2;} if(!quiet&&t%37==0) TICKETS.get(2)[2]=TICKETS.get(2)[2]==31?33:31;
   for(int x=-R;x<=R;x++)for(int z=-R;z<=R;z++)map.setLevel(ChunkPos.asLong(x,z),want(x,z));
   // ticket propagation reads every neighbour's level: getLevel asks isChunkToRemove first (vanilla ChunkTicketTracker.getLevel)
   for(int i=0;i<4000;i++){long p=ChunkPos.asLong(r.nextInt(2*R+1)-R,r.nextInt(2*R+1)-R);boolean v=map.toDrop.contains(p);dropAsked++;if(dm.ask(p)!=v){dropDiff++;if(diverged)wrongAfter++;}if(diverged)afterDiverge++;}
   map.runUpdates();
   // a holder object replaced without a futures update (only the visibleChunkMap instance shows it); not with an in-place map
   if(!ChunkMap.inPlace&&t>WARM&&t%23==0){for(ChunkHolder h:map.wholeMap())if(map.swap(h.getPos().toLong())){swaps++;break;}}
   map.promote(); map.progress(r);
   if(mode.equals("diverge")&&t==40){for(ChunkHolder h:map.wholeMap())if(h.getTicketLevel()<=33){map.toDrop.add(h.getPos().toLong());diverged=true;
     for(int i=0;i<3000;i++){afterDiverge++;if(dm.ask(h.getPos().toLong())!=map.toDrop.contains(h.getPos().toLong()))wrongAfter++;}map.toDrop.remove(h.getPos().toLong());break;}}
   boolean offBefore=!ChunkHolderIndex.enabled(); Set<ChunkHolder> wantTick=new HashSet<>(),wantVs=new HashSet<>();
   for(ChunkHolder h:map.wholeMap()){if(h.liveFull())wantTick.add(h);if(h.liveTicking())wantVs.add(h);}
   int before=level.getChunkSource().iterated; Set<ChunkHolder> gotTick=level.getChunkSource().tickChunks(); int it1=level.getChunkSource().iterated-before;
   before=level.vsIterated; Set<ChunkHolder> gotVs=level.handler$bgj000$postTick(); int it2=level.vsIterated-before;
   if(!gotTick.equals(wantTick))diffTick++; if(!gotVs.equals(wantVs))diffVs++;
   wholeTick+=map.holders(); wholeVs+=map.holders(); other+=level.otherCaller(); otherWhole+=map.holders();
   // a mark whose getChunks never reached our hook (another HEAD hook returned first): cleared after the invoke, so the next caller gets vanilla
   if(t%9==4){ChunkMap.skipHookOnce=true;level.getChunkSource().tickChunks();staleTried++;if(level.otherCaller()!=map.holders())staleDiff++;}
   if(t==WARM)walks0=ChunkHolderIndex.reuseStats(map)[2];
   // LoadedChunkScan: index positions vs the whole map's keys, same getChunkNow
   Set<Long> scan=new HashSet<>(); LoadedChunkScan.forEachLoadedChunk(level,new Collect(scan));
   Set<Long> all=new HashSet<>(); for(ChunkHolder h:map.wholeMap()){LevelChunk c=level.getChunkSource().getChunkNow(h.getPos().x,h.getPos().z);if(c!=null)all.add(c.getPos().toLong());}
   if(!scan.equals(all))diffScan++;
   if(offBefore&&(!gotTick.equals(wantTick)||!gotVs.equals(wantVs)||!scan.equals(all)))diffOff++;
   map.processUnloads(r);
   if(t==ticks-1)System.out.println("SIZE holders="+map.holders()+" loaded="+wantTick.size()+" ticking="+wantVs.size()+" tickIter="+it1+" vsIter="+it2);
  }
  long[] rs=ChunkHolderIndex.reuseStats(map);
  return mode+" swaps="+swaps+" built="+rs[0]+" reused="+rs[1]+" walksAfterWarm="+(rs[2]-walks0)+" ticksAfterWarm="+(ticks-WARM)+" staleDiff="+staleDiff+" staleTried="+staleTried+" diffTick="+diffTick+" diffVs="+diffVs+" diffScan="+diffScan+" iterTick="+level.getChunkSource().iterated+" wholeTick="+wholeTick
   +" iterVs="+level.vsIterated+" wholeVs="+wholeVs+" other="+other+" otherWhole="+otherWhole+" indexOn="+ChunkHolderIndex.enabled()+" diffOff="+diffOff
   +" dropDiff="+dropDiff+" dropAsked="+dropAsked+" dropFast="+dm.fast+" dropOn="+ChunkDropFast.enabled()+" afterDiverge="+afterDiverge+" wrongAfter="+wrongAfter
   +" warn="+RadarAddonMod.LOGGER.lines.stream().filter(s->s.startsWith("WARN")).count();
 }
 static final class Collect implements Consumer<LevelChunk> { final Set<Long> out; Collect(Set<Long> o){out=o;} public void accept(LevelChunk c){out.add(c.getPos().toLong());} }

 // ---- CBC 5.8.2 PartialBlockDamageManager.tick, rebuilt from its bytecode (getChunkAt(pos).getBlockState(pos) per entry every 20 ticks)
 public static final class FakeCbc { private Map<Object,Map<BlockPos,Object>> blockDamage=new HashMap<>(); Map<Object,Map<BlockPos,String>> blockStates=new HashMap<>();
  public final List<String> packets=new ArrayList<>(); public int dirty, bodies; public boolean throwOnce;
  public void markDirty(){dirty++;}
  @SuppressWarnings("unchecked") public void tick(Level lv){ ServerLevel level=(ServerLevel)lv; Object dim=level.dimension();
   if(!blockDamage.containsKey(dim))return; Map<BlockPos,Object> damage=blockDamage.get(dim); Map<BlockPos,String> states=blockStates.get(dim);
   if(damage.isEmpty()){blockDamage.remove(dim);blockStates.remove(dim);return;}
   if(level.getGameTime()%20!=0)return; bodies++;
   if(throwOnce){throwOnce=false;throw new IllegalStateException("cbc tick");}
   Map<BlockPos,Object> updates=new LinkedHashMap<>(); Iterator<Map.Entry<BlockPos,Object>> it=damage.entrySet().iterator();
   while(it.hasNext()){Map.Entry<BlockPos,Object> e=it.next(); BlockPos pos=e.getKey(); String state=level.stateAt(pos); int v=((Number)e.getValue()).intValue();
    boolean changed=states!=null&&states.containsKey(pos)&&!states.get(pos).equals(state);
    if(state.equals("air")||changed){if(v>0)packets.add(pos+" gone");it.remove();continue;}
    if(states==null){states=new LinkedHashMap<>();blockStates.put(dim,states);} states.put(pos,state);
    int nv=v-3; if(nv<=0){packets.add(pos+" -1");it.remove();} else updates.put(pos,nv);
    int oldStage=v/19,newStage=nv/19; if(oldStage-newStage>0)packets.add(pos+" "+newStage);}
   damage.putAll(updates); if(states!=null&&states.isEmpty())blockStates.remove(dim); markDirty(); } }

 static void hooked(FakeCbc cbc,ServerLevel level){ if(CbcDamageUnloaded.before(cbc,level))return; try{cbc.tick(level);}catch(IllegalStateException e){return;} CbcDamageUnloaded.after(); }
 static FakeCbc scene(ServerLevel level,boolean floats){ FakeCbc c=new FakeCbc(); Map<BlockPos,Object> m=new LinkedHashMap<>(); Random r=new Random(3);
  for(int i=0;i<40;i++){int cx=i<20?0:100+i;BlockPos p=new BlockPos(cx*16+r.nextInt(16),60,r.nextInt(16));int v=40+r.nextInt(150);m.put(p,floats?(Object)(float)v:(Object)v);}
  c.blockDamage.put(level.dim,m); level.getChunkSource().extraLoaded.add(ChunkPos.asLong(0,0)); return c; }
 static Map<String,String> snap(FakeCbc c,Object dim){Map<String,String> s=new TreeMap<>();Map<BlockPos,Object> m=c.blockDamage.get(dim);if(m!=null)for(Map.Entry<BlockPos,Object> e:m.entrySet())s.put(e.getKey().toString(),String.valueOf(((Number)e.getValue()).intValue()));return s;}

 static String cbc(){
  StringBuilder out=new StringBuilder();
  ServerLevel a=new ServerLevel(), b=new ServerLevel(); FakeCbc plain=scene(a,false), fixed=scene(b,false);
  for(int t=0;t<=400;t++){a.time=t;b.time=t;plain.tick(a);hooked(fixed,b);}
  List<String> loadedPlain=new ArrayList<>(),loadedFixed=new ArrayList<>(); for(String s:plain.packets)if(Integer.parseInt(s.split(",")[0])<16)loadedPlain.add(s); for(String s:fixed.packets)if(Integer.parseInt(s.split(",")[0])<16)loadedFixed.add(s);
  boolean unloadedQuiet=fixed.packets.stream().allMatch(s->Integer.parseInt(s.split(",")[0])<16);
  out.append("CBC plainLoads="+a.syncLoads+" fixedLoads="+b.syncLoads+" sameMaps="+snap(plain,a.dim).equals(snap(fixed,b.dim))+" left="+snap(fixed,b.dim).size()
   +" sameLoadedPackets="+loadedPlain.equals(loadedFixed)+" unloadedQuiet="+unloadedQuiet+"\n");
  // all unloaded: CBC's tick body skipped, healing marks dirty, healed-out maps emptied, CBC's own tick then drops the dimension
  ServerLevel c=new ServerLevel(); FakeCbc only=scene(c,false); only.blockDamage.get(c.dim).keySet().removeIf(p->p.getX()<16); int n0=only.blockDamage.get(c.dim).size();
  int dirtyAt20=-1; for(int t=0;t<=1400;t++){c.time=t;hooked(only,c);if(t==20)dirtyAt20=only.dirty;}
  out.append("ALLOUT n="+n0+" bodies="+only.bodies+" loads="+c.syncLoads+" dirtyAt20="+dirtyAt20+" dimGone="+!only.blockDamage.containsKey(c.dim)+"\n");
  // a throwing CBC tick: the lifted entries come back at the next call
  ServerLevel d=new ServerLevel(); FakeCbc thrower=scene(d,false); int all=thrower.blockDamage.get(d.dim).size(); thrower.throwOnce=true;
  d.time=20; hooked(thrower,d); int during=thrower.blockDamage.get(d.dim).size(); d.time=21; hooked(thrower,d);
  out.append("THROW all="+all+" during="+during+" after="+thrower.blockDamage.get(d.dim).size()+" loads="+d.syncLoads+"\n");
  // floats (CBC 5.11 layout) heal too
  ServerLevel f=new ServerLevel(); FakeCbc fl=scene(f,true);
  f.time=20; hooked(fl,f); BlockPos far=fl.blockDamage.get(f.dim).keySet().stream().filter(p->p.getX()>=16).findFirst().get();
  out.append("FLOAT loads="+f.syncLoads+" type="+fl.blockDamage.get(f.dim).get(far).getClass().getSimpleName()+"\n");
  // unknown layout: CBC alone (and off for the session, so this one runs last)
  ServerLevel g=new ServerLevel(); FakeCbc odd=new FakeCbc(); Map<BlockPos,Object> m=new LinkedHashMap<>(); m.put(new BlockPos(5000,60,5000),50);
  Map raw=odd.blockDamage; Map<Object,Object> weird=new HashMap<>(); weird.put("not a pos",50); weird.put(new BlockPos(5000,60,5000),50); raw.put(g.dim,weird);
  g.time=20; boolean skipped=CbcDamageUnloaded.before(odd,g); CbcDamageUnloaded.after();
  out.append("ODD skipped="+skipped+" size="+weird.size()+" warn="+RadarAddonMod.LOGGER.lines.stream().anyMatch(s->s.contains("CbcDamageUnloaded"))+"\n");
  return out.toString().trim();
 }

 static String wreck(){
  Random r=new Random(5); int bad=0, outside=0, checked=0;
  for(int s=0;s<200;s++){AiWreckSite site=new AiWreckSite(); int ox=r.nextInt(20000)-10000, oz=r.nextInt(20000)-10000; Set<Long> chunks=new HashSet<>();
   for(int i=0;i<300;i++){int x=ox+r.nextInt(60),y=r.nextInt(80)-40,z=oz+r.nextInt(60);site.add(BlockPos.asLong(x,y,z),1,false,false);chunks.add(ChunkPos.asLong(x>>4,z>>4));}
   for(long c:chunks){checked++;if(!site.mayTouchChunk(ChunkPos.getX(c),ChunkPos.getZ(c)))bad++;}
   for(int k=0;k<50;k++){int cx=r.nextInt(4000)-2000,cz=r.nextInt(4000)-2000;if(!chunks.contains(ChunkPos.asLong(cx,cz))&&site.mayTouchChunk(cx,cz))outside++;}
   for(int i=site.pos.size()-1;i>=0;i--)site.removeAt(i); }
  AiWreckSite empty=new AiWreckSite();
  return "WRECK checked="+checked+" missed="+bad+" farHits="+outside+" emptyTouches="+empty.mayTouchChunk(0,0);
 }

 public static void main(String[] a){
  if(a[0].equals("world")||a[0].equals("missed")||a[0].equals("diverge")||a[0].equals("unwoven")||a[0].equals("inplace")||a[0].equals("quiet")||a[0].equals("halo"))System.out.println("WORLD "+world(a[0]));
  if(a[0].equals("cbc"))System.out.println(cbc());
  if(a[0].equals("wreck"))System.out.println(wreck());
 } }
"""

PROD = ["world/ChunkIndexHost.java", "world/ChunkHolderIndex.java", "world/ChunkHolderList.java", "mixin/perf/MixinServerChunkCacheScanMark.java", "world/DenseLongSet.java", "world/ChunkScanCaller.java", "world/ChunkDropFast.java",
        "vs2/LoadedChunkScan.java", "destruction/CbcDamageUnloaded.java", "wreck/AiWreckSite.java",
        "mixin/perf/MixinChunkMapDistanceDrop.java", "mixin/perf/MixinChunkMapHolderIndex.java", "mixin/perf/MixinChunkHolderIndex.java",
        "mixin/cbc/MixinPartialBlockDamageUnloaded.java"]


def kv(line):
    out = {}
    for part in line.split()[1:]:
        if "=" in part:
            k, v = part.split("=", 1)
            out[k] = v
    return out


MODES = ("world", "missed", "diverge", "unwoven", "inplace", "quiet", "halo", "cbc", "wreck")


def runtime(edits=None, modes=MODES):
    javac, java = shutil.which("javac"), shutil.which("java")
    fu, dfu = find_jar("fastutil-8*.jar"), find_jar("datafixerupper-*.jar")
    jsr = find_jar("jsr305-*.jar")
    if not javac or not java or not fu or not dfu:
        print(f"SKIP runtime: javac={bool(javac)} fastutil={fu} dfu={dfu}")
        return None
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        for rel, text in STUBS.items():
            f = t / "src" / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
        for rel in PROD:
            f = t / "src/com/yourname/radaraddon" / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            text = (SRC / rel).read_text(encoding="utf-8")
            for erel, old, new in (edits or ()):
                if erel == rel:
                    if old not in text:
                        return {"COMPILE": f"mutation anchor missing in {rel}: {old}"}
                    text = text.replace(old, new, 1)
            f.write_text(text, encoding="utf-8")
        (t / "src/probe").mkdir(parents=True, exist_ok=True)
        (t / "src/probe/Probe.java").write_text(PROBE, encoding="utf-8")
        cp = os.pathsep.join(str(x) for x in (fu, dfu, jsr) if x)
        env = dict(os.environ, LC_ALL="C.UTF-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-proc:none", "-nowarn", "-cp", cp, "-d", str(t / "out")]
                           + [str(x) for x in (t / "src").rglob("*.java")], capture_output=True, text=True, env=env)
        if r.returncode:
            return {"COMPILE": r.stdout[-2500:] + r.stderr[-2500:]}
        res = {}
        for mode in modes:
            p = subprocess.run([java, "-cp", os.pathsep.join([str(t / "out"), cp]), "probe.Probe", mode], capture_output=True, text=True, env=env)
            res[mode] = "\n".join(ln for ln in (p.stdout + p.stderr).splitlines() if not ln.startswith("Picked up"))
        return res


res = runtime()
if res is not None:
    check("COMPILE" not in res, "production classes (index, caller probe, drop fast path, LoadedChunkScan, CBC helper, wreck site, 4 mixins) compile against the stubs")
    if "COMPILE" in res:
        print(res["COMPILE"])
    else:
        for mode in MODES:
            print(res[mode])
        w = next((kv(ln) for ln in res["world"].splitlines() if ln.startswith("WORLD")), {})
        size = next((kv(ln) for ln in res["world"].splitlines() if ln.startswith("SIZE")), {})
        check(w.get("diffTick") == "0", "tickChunks acts on exactly the whole-map loaded holders every tick (index path)")
        check(w.get("diffVs") == "0", "VS postTick acts on exactly the whole-map ticking holders every tick (index path)")
        check(w.get("diffScan") == "0", "LoadedChunkScan visits exactly the chunks the whole-map scan finds")
        check(w.get("indexOn") == "true" and w.get("warn") == "0", "self-check never trips on vanilla behaviour")
        it_t, whole_t = int(w.get("iterTick", 0)), int(w.get("wholeTick", 1))
        it_v, whole_v = int(w.get("iterVs", 0)), int(w.get("wholeVs", 1))
        print(f"ITER tickChunks {it_t}/{whole_t} ({100 * it_t / whole_t:.0f} %), VS {it_v}/{whole_v} ({100 * it_v / whole_v:.0f} %)")
        check(it_t < 0.75 * whole_t and it_v < it_t, "both loops walk only part of the map (VS: the ticking part)")
        check(w.get("other") == w.get("otherWhole"), "any other getChunks caller still gets every holder")
        # PERF-2b: marked tickChunks call, holder list reuse
        ticks_after = int(w.get("ticksAfterWarm", 1))
        check(int(w.get("walksAfterWarm", 99999)) <= 2 * ticks_after + int(w.get("staleTried", 0)),
              "PERF-2b: tickChunks' marked call is not stack-walked (only VS and other callers are)")
        print(f"REUSE built {w.get('built')} reused {w.get('reused')}")
        halo = next((kv(ln) for ln in res["halo"].splitlines() if ln.startswith("WORLD")), {})
        check(halo.get("diffTick") == "0" and halo.get("diffVs") == "0" and halo.get("warn") == "0"
              and int(halo.get("reused", 0)) > 3 * int(halo.get("built", 0)), "halo churn preserves live holder lists")
        qt = next((kv(ln) for ln in res["quiet"].splitlines() if ln.startswith("WORLD")), {})
        check(int(w.get("reused", 0)) >= 0.4 * (int(w.get("reused", 0)) + int(w.get("built", 0))) and int(w.get("swaps", 0)) > 0,
              "PERF-2b: answers between ticket moves hand the holder list out again (world with holder swaps)")
        check(qt.get("diffTick") == "0" and qt.get("diffVs") == "0" and qt.get("warn") == "0" and int(qt.get("reused", 0)) > int(qt.get("built", 0)),
              f"PERF-2b: quiet world (FULL status changes, no holder churn): exact, mostly reused ({qt.get('built')} built / {qt.get('reused')} reused)")
        check(w.get("staleDiff") == "0" and int(w.get("staleTried", 0)) > 0, "PERF-2b: a mark whose call skipped our hook is gone before the next caller")
        uw = next((kv(ln) for ln in res["unwoven"].splitlines() if ln.startswith("WORLD")), {})
        check(uw.get("diffTick") == "0" and uw.get("diffVs") == "0" and uw.get("indexOn") == "true" and uw.get("warn") == "0"
              and int(uw.get("walksAfterWarm", 0)) > int(w.get("walksAfterWarm", 0)), "PERF-2b: mark not woven: tickChunks is walked again, still exact")
        ip = next((kv(ln) for ln in res["inplace"].splitlines() if ln.startswith("WORLD")), {})
        check(ip.get("diffTick") == "0" and ip.get("diffVs") == "0" and ip.get("diffScan") == "0" and ip.get("warn") == "0",
              "PERF-2b: a visibleChunkMap edited in place (same instance) still gets exact answers (size + version keys)")
        check(w.get("dropDiff") == "0", "isChunkToRemove (mixin) equals toDrop.contains on every query")
        fast, asked = int(w.get("dropFast", 0)), int(w.get("dropAsked", 1))
        print(f"DROP fast {fast}/{asked}")
        check(fast > 0.5 * asked and w.get("dropOn") == "true", "after the warm-up most answers skip the set; the sampled checks never trip")
        m = next((kv(ln) for ln in res["missed"].splitlines() if ln.startswith("WORLD")), {})
        check(m.get("indexOn") == "false" and int(m.get("warn", 0)) >= 1, "mutant (missed holder updates): self-check turns the index off and logs")
        check(m.get("diffOff") == "0", "mutant: once tripped, every caller gets the exact (vanilla) answer")
        dv = next((kv(ln) for ln in res["diverge"].splitlines() if ln.startswith("WORLD")), {})
        check(dv.get("dropOn") == "false" and int(dv.get("afterDiverge", 0)) > 0, "mutant (toDrop entry at a loaded level): sampling catches it, the set answers again")
        check(int(dv.get("wrongAfter", 99999)) <= 1024, "mutant: at most one sample period of wrong answers before the trip")
        c = {}
        for ln in res["cbc"].splitlines():
            c[ln.split()[0]] = kv(ln)
        cb = c.get("CBC", {})
        check(int(cb.get("plainLoads", 0)) > 0 and cb.get("fixedLoads") == "0", "CBC damage tick: synchronous chunk loads before, none after")
        check(cb.get("sameMaps") == "true", "damage maps end equal to CBC's own run (unloaded entries heal at CBC's rate)")
        check(cb.get("sameLoadedPackets") == "true" and cb.get("unloadedQuiet") == "true", "loaded entries: same crack packets; unloaded: none")
        al = c.get("ALLOUT", {})
        check(al.get("bodies") == "0" and al.get("loads") == "0", "all damage unloaded: CBC's tick body skipped, no load")
        check(int(al.get("dirtyAt20", 0)) >= 1 and al.get("dimGone") == "true", "healing marks dirty; healed out, CBC drops the dimension itself")
        th = c.get("THROW", {})
        check(th.get("after") == th.get("all") and th.get("loads") == "0" and th.get("during") != th.get("all"),
              "a throwing CBC tick loses no lifted entry (back at the next call)")
        check(c.get("FLOAT", {}).get("type") == "Float" and c.get("FLOAT", {}).get("loads") == "0", "float damage (CBC 5.11 layout) keeps its type and heals")
        od = c.get("ODD", {})
        check(od.get("skipped") == "false" and od.get("size") == "2" and od.get("warn") == "true", "unknown layout: CBC left alone, logged once")
        wr = next((kv(ln) for ln in res["wreck"].splitlines() if ln.startswith("WRECK")), {})
        check(wr.get("missed") == "0" and int(wr.get("checked", 0)) > 0, "wreck bounds never exclude a chunk holding a cell")
        check(int(wr.get("farHits", 1)) == 0 and wr.get("emptyTouches") == "false", "chunks far from a site (and an empty site) are skipped")

# PERF-2b mutants: each removed gate must show up as a wrong answer or a self-check trip
MUTANTS = [
    ("no version bump on note", [("world/ChunkHolderIndex.java", "        seen = true;\n        version++;", "        seen = true;")]),
    ("cache ignores the visible map", [("world/ChunkHolderList.java", "this.visible == visible && this.size == size", "true")]),
    ("mark leaks past its call", [("world/ChunkScanCaller.java", "        if (MARK.get() != null) MARK.remove();", ""),
                                  ("world/ChunkScanCaller.java", "        MARK.remove();\n        return marked == map;", "        return marked == map;")]),
]
if res is not None and "COMPILE" not in res and "--no-mutations" not in __import__("sys").argv:
    for name, edits in MUTANTS:
        mr = runtime(edits, ("world", "quiet"))
        if "COMPILE" in mr:
            check(False, f"mutant '{name}' builds: {mr['COMPILE'][:300]}")
            continue
        caught = False
        for md in ("world", "quiet"):
            mw = next((kv(ln) for ln in mr[md].splitlines() if ln.startswith("WORLD")), {})
            caught = caught or (mw.get("diffTick") != "0" or mw.get("diffVs") != "0" or mw.get("staleDiff") != "0"
                                or mw.get("other") != mw.get("otherWhole") or int(mw.get("warn", 0)) > 0)
        print("MUTANT", name, "caught" if caught else "NOT caught")
        check(caught, f"PERF-2b mutant caught: {name} ({' '.join(f'{k}={mw.get(k)}' for k in ('diffTick', 'diffVs', 'staleDiff', 'warn'))})")

# source contracts
cfg = json.loads((ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8"))
for name in ("perf.MixinChunkMapHolderIndex", "perf.MixinServerChunkCacheScanMark", "perf.MixinChunkHolderIndex", "perf.MixinChunkMapDistanceDrop", "cbc.MixinPartialBlockDamageUnloaded"):
    check(name in cfg["mixins"], f"{name} registered (common side)")
hm = (SRC / "mixin/perf/MixinChunkMapHolderIndex.java").read_text(encoding="utf-8")
check('"getChunks()Ljava/lang/Iterable;", "m_140416_()Ljava/lang/Iterable;"' in hm and '@At("HEAD")' in hm and "cancellable = true" in hm
      and "remap = false" in hm and "require = 0" in hm and "ChunkHolderIndex.chunksFor(" in hm, "getChunks HEAD hook: dev + SRG names, optional")
ch = (SRC / "mixin/perf/MixinChunkHolderIndex.java").read_text(encoding="utf-8")
check("m_143003_(Lnet/minecraft/server/level/ChunkMap;Ljava/util/concurrent/Executor;)V" in ch and '@At("RETURN")' in ch
      and "ChunkHolderIndex.noteFutures(" in ch, "updateFutures RETURN hook keeps the index")
dd = (SRC / "mixin/perf/MixinChunkMapDistanceDrop.java").read_text(encoding="utf-8")
check('targets = "net.minecraft.server.level.ChunkMap$DistanceManager"' in dd and '"isChunkToRemove(J)Z", "m_7009_(J)Z"' in dd
      and dd.count("require = 0") == 2, "isChunkToRemove HEAD + RETURN on ChunkMap.DistanceManager, optional")
pb = (SRC / "mixin/cbc/MixinPartialBlockDamageUnloaded.java").read_text(encoding="utf-8")
check('"tick(Lnet/minecraft/world/level/Level;)V"' in pb and "ci.cancel()" in pb and "CbcDamageUnloaded.after()" in pb, "CBC tick HEAD (may skip) + RETURN (put back)")
sm = (SRC / "mixin/perf/MixinServerChunkCacheScanMark.java").read_text(encoding="utf-8")
check(sm.count('"tickChunks()V", "m_8490_()V"') == 2 and sm.count("ChunkMap;getChunks()Ljava/lang/Iterable;") == 2
      and sm.count("ChunkMap;m_140416_()Ljava/lang/Iterable;") == 2 and sm.count("shift = At.Shift.AFTER") == 2
      and "ChunkHolderIndex.markTickChunks(" in sm and "ChunkHolderIndex.unmarkTickChunks()" in sm and sm.count("require = 0") == 2,
      "PERF-2b: tickChunks getChunks INVOKE marked before / cleared after (dev + SRG), optional")
ci = (SRC / "world/ChunkHolderIndex.java").read_text(encoding="utf-8")
check(ci.split("chunksFor(ChunkMap map) {", 1)[1].lstrip().startswith("boolean marked = ChunkScanCaller.take(map);"),
      "PERF-2b: the mark is taken before any early return")
check("radaraddon.chunkIndexReuse" in ci and "radaraddon.chunkIndex\"" in ci, "PERF-2b: reuse switch beside the PERF-1 index switch")
for rel in ("world/ChunkHolderIndex.java", "world/ChunkScanCaller.java", "world/ChunkHolderList.java", "world/ChunkDropFast.java", "destruction/CbcDamageUnloaded.java"):
    s = (SRC / rel).read_text(encoding="utf-8")
    check("->" not in s and "::" not in s, f"{rel}: no lambdas (tick path)")
for prop in ("radaraddon.chunkIndex", "radaraddon.dropFast", "radaraddon.cbcDamagePause"):
    check(any(prop in (SRC / rel).read_text(encoding="utf-8") for rel in ("world/ChunkHolderIndex.java", "world/ChunkDropFast.java",
                                                                          "destruction/CbcDamageUnloaded.java")), f"off switch -D{prop}=false")
ops = (SRC / "wreck/AiWreckOps.java").read_text(encoding="utf-8")
load = ops.split("public static void onChunkLoad(", 1)[1].split("\n\t}\n", 1)[0]
check("site.mayTouchChunk(cx, cz) && clearChunk(" in load, "onChunkLoad skips sites whose chunk bounds miss the loaded chunk")
clear = ops.split("private static boolean clearChunk(", 1)[1].split("\n\t}\n", 1)[0]
check("LongOpenHashSet cols = null;" in clear and "if (cols == null) cols = new LongOpenHashSet();" in clear, "clearChunk allocates only when it erases")
lcs = (SRC / "vs2/LoadedChunkScan.java").read_text(encoding="utf-8")
check("ChunkHolderIndex.loadedPositions(chunkMap)" in lcs, "LoadedChunkScan uses the index (helm rescan, EMP, IFF, governor)")

print(("PASS" if FAIL == 0 else "FAIL") + f" chunk_index {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
