"""VSPEED-2 part 3: nothing new is generated for a view that will be gone before it is made (world/ChunkDemand).

Runs the real ChunkDemand + ChunkDemandWorld against small stand-ins (no Minecraft, no fastutil: the few types used are
written out below, backed by java.util). The stand-in RiderChunkGate says who has a chunk in view; the stand-in storage
says which chunks are saved whole; a stand-in tracker and distance manager record what is handed back to vanilla.

Checked: a view chunk's ticket is held back only when a too-fast player has it and no slow one does and the chunk with
its neighbourhood is not saved whole; what is held is handed back the vanilla way once the player is slow, a slow
player looks, or the look-ups come back "saved"; a ticket never given is not taken back; over land never saved nothing
is asked of the storage (no region file); the priority handed to vanilla's throttle is one of its levels; another
mod's view tickets (a type named like C2ME's) follow the same rule, vanilla's player ticket and any other type do not
go that way; with the switch off nothing is held. Then each rule is broken in a copy of the source (mutations) and the
checks must notice.
Run: python tools/ai/test_vspeed2_demand.py
"""
from pathlib import Path
import shutil
import subprocess
import sys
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


FU = "it/unimi/dsi/fastutil/"
STUBS = {
    FU + "longs/LongIterator.java": "package it.unimi.dsi.fastutil.longs; public interface LongIterator { boolean hasNext(); long nextLong(); void remove(); }",
    FU + "longs/LongOpenHashSet.java": """package it.unimi.dsi.fastutil.longs; import java.util.*;
public class LongOpenHashSet { final LinkedHashSet<Long> s=new LinkedHashSet<>(); public boolean add(long k){return s.add(k);} public boolean remove(long k){return s.remove(k);}
 public boolean contains(long k){return s.contains(k);} public boolean isEmpty(){return s.isEmpty();} public int size(){return s.size();} public void clear(){s.clear();}
 public LongIterator iterator(){Iterator<Long> i=s.iterator();return new LongIterator(){public boolean hasNext(){return i.hasNext();} public long nextLong(){return i.next();} public void remove(){i.remove();}};} }""",
    FU + "longs/Long2LongOpenHashMap.java": """package it.unimi.dsi.fastutil.longs; import java.util.*;
public class Long2LongOpenHashMap { final HashMap<Long,Long> m=new HashMap<>(); public long get(long k){Long v=m.get(k);return v==null?0L:v;} public long put(long k,long v){Long o=m.put(k,v);return o==null?0L:o;}
 public long remove(long k){Long o=m.remove(k);return o==null?0L:o;} public int size(){return m.size();} public void clear(){m.clear();} public Collection<Long> values(){return m.values();}
 public boolean isEmpty(){return m.isEmpty();}
 public class Keys { public LongIterator iterator(){Iterator<Long> i=m.keySet().iterator();return new LongIterator(){public boolean hasNext(){return i.hasNext();} public long nextLong(){return i.next();} public void remove(){i.remove();}};} }
 public Keys keySet(){return new Keys();} }""",
    FU + "longs/Long2ObjectMap.java": "package it.unimi.dsi.fastutil.longs; public interface Long2ObjectMap<V> { interface Entry<V> { long getLongKey(); V getValue(); } }",
    FU + "objects/ObjectIterator.java": "package it.unimi.dsi.fastutil.objects; public interface ObjectIterator<T> extends java.util.Iterator<T> {}",
    FU + "longs/Long2ObjectOpenHashMap.java": """package it.unimi.dsi.fastutil.longs; import java.util.*; import it.unimi.dsi.fastutil.objects.ObjectIterator;
public class Long2ObjectOpenHashMap<V> implements Long2ObjectMap<V> { final LinkedHashMap<Long,V> m=new LinkedHashMap<>(); public V get(long k){return m.get(k);} public V put(long k,V v){return m.put(k,v);} public V remove(long k){return m.remove(k);}
 public boolean isEmpty(){return m.isEmpty();} public int size(){return m.size();}
 public class Set { public ObjectIterator<Long2ObjectMap.Entry<V>> fastIterator(){Iterator<Map.Entry<Long,V>> i=m.entrySet().iterator();
  return new ObjectIterator<Long2ObjectMap.Entry<V>>(){public boolean hasNext(){return i.hasNext();} public void remove(){i.remove();}
   public Long2ObjectMap.Entry<V> next(){Map.Entry<Long,V> e=i.next();return new Long2ObjectMap.Entry<V>(){public long getLongKey(){return e.getKey();} public V getValue(){return e.getValue();}};}};} }
 public Set long2ObjectEntrySet(){return new Set();} }""",
    "net/minecraft/world/level/ChunkPos.java": """package net.minecraft.world.level; public class ChunkPos { public final int x,z; public ChunkPos(int x,int z){this.x=x;this.z=z;}
 public long toLong(){return asLong(x,z);} public static long asLong(int x,int z){return (long)x&0xFFFFFFFFL|((long)z&0xFFFFFFFFL)<<32;} public static int getX(long p){return (int)(p&0xFFFFFFFFL);} public static int getZ(long p){return (int)(p>>>32&0xFFFFFFFFL);} }""",
    "net/minecraft/nbt/Tag.java": "package net.minecraft.nbt; public interface Tag {}",
    "net/minecraft/nbt/TagType.java": "package net.minecraft.nbt; public class TagType<T> {}",
    "net/minecraft/nbt/StreamTagVisitor.java": "package net.minecraft.nbt; public interface StreamTagVisitor {}",
    "net/minecraft/nbt/StringTag.java": "package net.minecraft.nbt; public class StringTag implements Tag { public static final TagType<StringTag> TYPE=new TagType<>(); }",
    "net/minecraft/nbt/CompoundTag.java": "package net.minecraft.nbt; public class CompoundTag implements Tag { public String status=\"\"; public String getString(String k){return k.equals(\"Status\")?status:\"\";} }",
    "net/minecraft/nbt/visitors/FieldSelector.java": "package net.minecraft.nbt.visitors; public class FieldSelector { public final String name; public FieldSelector(net.minecraft.nbt.TagType<?> t,String n){name=n;} }",
    "net/minecraft/nbt/visitors/CollectFields.java": """package net.minecraft.nbt.visitors; public class CollectFields implements net.minecraft.nbt.StreamTagVisitor { public net.minecraft.nbt.Tag result; public final FieldSelector[] fields;
 public CollectFields(FieldSelector... f){fields=f;} public net.minecraft.nbt.Tag getResult(){return result;} }""",
    "net/minecraft/world/level/chunk/storage/ChunkScanAccess.java": """package net.minecraft.world.level.chunk.storage; import java.util.concurrent.CompletableFuture;
public interface ChunkScanAccess { CompletableFuture<Void> scanChunk(net.minecraft.world.level.ChunkPos p, net.minecraft.nbt.StreamTagVisitor v); }""",
    "net/minecraft/resources/ResourceKey.java": "package net.minecraft.resources; public class ResourceKey<T> {}",
    "net/minecraft/world/level/storage/LevelResource.java": "package net.minecraft.world.level.storage; public class LevelResource { public static final LevelResource ROOT=new LevelResource(); }",
    "net/minecraft/world/level/dimension/DimensionType.java": """package net.minecraft.world.level.dimension; public class DimensionType {
 public static java.nio.file.Path getStorageFolder(net.minecraft.resources.ResourceKey<?> k, java.nio.file.Path root){return root;} }""",
    "net/minecraft/server/players/PlayerList.java": "package net.minecraft.server.players; public class PlayerList { public int view=6; public int getViewDistance(){return view;} }",
    "net/minecraft/server/MinecraftServer.java": """package net.minecraft.server; import java.util.*; import net.minecraft.server.level.ServerLevel;
public class MinecraftServer { public final List<ServerLevel> levels=new ArrayList<>(); public final net.minecraft.server.players.PlayerList list=new net.minecraft.server.players.PlayerList(); public java.nio.file.Path root;
 public Iterable<ServerLevel> getAllLevels(){return levels;} public net.minecraft.server.players.PlayerList getPlayerList(){return list;} public java.nio.file.Path getWorldPath(net.minecraft.world.level.storage.LevelResource r){return root;} }""",
    "net/minecraft/server/level/TicketType.java": """package net.minecraft.server.level; public class TicketType<T> { public static final TicketType<Object> PLAYER=new TicketType<>("player"); final String name;
 public TicketType(String n){name=n;} public static <T> TicketType<T> create(String name,java.util.Comparator<T> order,int ttl){if(ttl<=0)throw new AssertionError("unbounded"); return new TicketType<>(name);}
 public String toString(){return name;} }""",
    "net/minecraft/server/level/Ticket.java": "package net.minecraft.server.level; public class Ticket<T> { final TicketType<T> type; public Ticket(TicketType<T> t){type=t;} public TicketType<T> getType(){return type;} }",
    "net/minecraft/server/level/DistanceManager.java": """package net.minecraft.server.level; import java.util.*;
public class DistanceManager { public final List<Long> put=new ArrayList<>(); void addTicket(long pos, Ticket<?> t){put.add(pos);}
 public final Set<Long> partial=new HashSet<>(),full=new HashSet<>(); public int starts,ends,fullStarts,fullEnds;
 public <T> void addTicket(TicketType<T> type,net.minecraft.world.level.ChunkPos p,int level,T id){
  if(level==33 && partial.contains(p.toLong()) && full.add(p.toLong())){fullStarts++;return;}
  Set<Long> active = new HashSet<>(partial);active.addAll(full);
  if(level!=34 || active.size()>=4 || active.contains(p.toLong())) throw new AssertionError("unexpected ticket");
  for(long k:active)if(Math.abs(p.x-net.minecraft.world.level.ChunkPos.getX(k))>1 || Math.abs(p.z-net.minecraft.world.level.ChunkPos.getZ(k))>1)throw new AssertionError("unbounded footprint");
  partial.add(p.toLong());starts++;}
 public <T> void removeTicket(TicketType<T> type,net.minecraft.world.level.ChunkPos p,int level,T id){
  if(level==33 && full.remove(p.toLong())){fullEnds++;return;}
  if(level!=34 || !partial.remove(p.toLong())) throw new AssertionError("unbalanced removal");ends++;} }""",
    "net/minecraft/world/level/chunk/ChunkStatus.java": "package net.minecraft.world.level.chunk; public enum ChunkStatus { BIOMES, INITIALIZE_LIGHT, FULL }",
    "net/minecraft/world/level/chunk/ChunkAccess.java": "package net.minecraft.world.level.chunk; public class ChunkAccess {}",
    "net/minecraft/server/level/ChunkLevel.java": "package net.minecraft.server.level; import net.minecraft.world.level.chunk.ChunkStatus; public class ChunkLevel { public static int byStatus(ChunkStatus s){return s==ChunkStatus.FULL?33:34;} }",
    "com/mojang/datafixers/util/Either.java": """package com.mojang.datafixers.util; public class Either<L,R>{
 private final L value; public Either(L value){this.value=value;} public java.util.Optional<L> left(){return java.util.Optional.ofNullable(value);} }""",
    "net/minecraft/server/level/ChunkHolder.java": """package net.minecraft.server.level;
import java.util.concurrent.*; import com.mojang.datafixers.util.Either; import net.minecraft.world.level.chunk.*;
public class ChunkHolder { public static class ChunkLoadingFailure {} public int scheduled, level=34; public boolean ticking;
 public Object getTickingChunk(){return ticking ? this : null;}
 public CompletableFuture<Either<ChunkAccess,ChunkLoadingFailure>> stage = new CompletableFuture<>();
 public int getTicketLevel(){return level;}
 public CompletableFuture<Either<ChunkAccess,ChunkLoadingFailure>> getOrScheduleFuture(ChunkStatus s,ChunkMap m){
  if(s!=ChunkStatus.INITIALIZE_LIGHT) throw new AssertionError("exposes FULL"); scheduled++; return stage;} }""",
    "com/yourname/radaraddon/world/ChunkSendSpread.java": """package com.yourname.radaraddon.world; import net.minecraft.server.level.*;
public class ChunkSendSpread {public static ChunkHolder visibleHolder(ChunkMap map,long key) throws ReflectiveOperationException{return map.holder;} }""",
    "net/minecraft/server/level/ChunkMap.java": """package net.minecraft.server.level; import java.util.*; import java.util.concurrent.CompletableFuture; import net.minecraft.world.level.ChunkPos;
public class ChunkMap { public final DistanceManager manager=new DistanceManager(); public final Set<Long> savedWhole=new HashSet<>(); public int scans; public boolean failScans;
 public ChunkHolder holder; public DistanceManager getDistanceManager(){return manager;}
 public net.minecraft.world.level.chunk.storage.ChunkScanAccess chunkScanner(){return (p,v)->{scans++;
  if(failScans){CompletableFuture<Void> f=new CompletableFuture<>();f.completeExceptionally(new RuntimeException("io"));return f;}
  if(savedWhole.contains(ChunkPos.asLong(p.x,p.z))){net.minecraft.nbt.CompoundTag c=new net.minecraft.nbt.CompoundTag();c.status="minecraft:full";((net.minecraft.nbt.visitors.CollectFields)v).result=c;}
  return CompletableFuture.completedFuture(null);};} }""",
    "net/minecraft/server/level/ServerChunkCache.java": """package net.minecraft.server.level; import java.util.*;
public class ServerChunkCache { public final ChunkMap chunkMap=new ChunkMap(); public final Set<Long> loaded=new HashSet<>();
 public boolean hasChunk(int x,int z){long p=net.minecraft.world.level.ChunkPos.asLong(x,z);return loaded.contains(p)||chunkMap.manager.full.contains(p);}
 public Object getChunkNow(int x,int z){return loaded.contains(net.minecraft.world.level.ChunkPos.asLong(x,z))?this:null;} }""",
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
public class ServerLevel { public final ServerChunkCache cache=new ServerChunkCache(); public net.minecraft.server.MinecraftServer server; final net.minecraft.resources.ResourceKey<Object> key=new net.minecraft.resources.ResourceKey<>();
 public ServerChunkCache getChunkSource(){return cache;} public net.minecraft.server.MinecraftServer getServer(){return server;} public net.minecraft.resources.ResourceKey<Object> dimension(){return key;} }""",
    "net/minecraftforge/event/level/LevelEvent.java": "package net.minecraftforge.event.level; public class LevelEvent { public static class Unload extends LevelEvent { public Object getLevel(){return null;} } }",
    "net/minecraftforge/event/server/ServerStoppedEvent.java": "package net.minecraftforge.event.server; public class ServerStoppedEvent {}",
    "net/minecraftforge/event/server/ServerStoppingEvent.java": "package net.minecraftforge.event.server; public class ServerStoppingEvent {}",
    "net/minecraftforge/eventbus/api/SubscribeEvent.java": "package net.minecraftforge.eventbus.api; public @interface SubscribeEvent {}",
    "net/minecraftforge/fml/common/Mod.java": """package net.minecraftforge.fml.common; public @interface Mod { String value() default "";
 @interface EventBusSubscriber { String modid() default ""; Bus bus() default Bus.FORGE; enum Bus { FORGE, MOD } } }""",
    "net/minecraftforge/server/ServerLifecycleHooks.java": "package net.minecraftforge.server; public class ServerLifecycleHooks { public static net.minecraft.server.MinecraftServer server; public static net.minecraft.server.MinecraftServer getCurrentServer(){return server;} }",
    "com/yourname/radaraddon/RadarAddonMod.java": """package com.yourname.radaraddon; public class RadarAddonMod { public static final String MOD_ID="radaraddon"; public static final Log LOGGER=new Log();
 public static class Log { public int warns, errors; public void warn(String s,Object... a){warns++;} public void error(String s,Object... a){errors++;} public void info(String s,Object... a){} public void debug(String s,Object... a){} } }""",
    "com/yourname/radaraddon/vs2/VsAheadConfig.java": "package com.yourname.radaraddon.vs2; public class VsAheadConfig { public static boolean on=true; public static boolean noNewChunks(){return on;} }",
    # (its own test: tools/ai/test_vspeed2_place.py)
    "com/yourname/radaraddon/world/FastPlayerPlace.java": "package com.yourname.radaraddon.world; public class FastPlayerPlace { public static int settles; public static void settle(Object manager){settles++;} }",
    # who has a chunk in view: a too-fast player anywhere in the world (bit 1), slow players' view centres (bit 2 within range)
    "com/yourname/radaraddon/world/RiderChunkGate.java": """package com.yourname.radaraddon.world; import java.util.*;
public class RiderChunkGate { public static long tick; public static boolean tooFast; public static int fastX, fastZ; public static final List<int[]> slow=new ArrayList<>(); public static int lastRange,viewerCalls;
 public static boolean onServerThread(){return true;} public static long ticks(){return tick;}
 public static boolean shared;
 public static boolean stillTooFast(RiderTrack r){return tooFast;}
 public static boolean sharesRecoveryView(net.minecraft.server.level.ServerLevel l,RiderTrack r,int radius){return shared;}
 public static int viewers(int dim,int cx,int cz,int range){viewerCalls++;int bits=0,least=255; if(range<64)lastRange=range;
  if(tooFast){bits|=1;least=Math.max(Math.abs(cx-fastX),Math.abs(cz-fastZ));}
  for(int[] p:slow){int d=Math.max(Math.abs(cx-p[0]),Math.abs(cz-p[1]));if(d<least)least=d;if(d<=range)bits|=2;}
  return bits|least<<2;} }""",
    "com/yourname/radaraddon/world/DemandProbe.java": """package com.yourname.radaraddon.world;
import java.util.*; import net.minecraft.server.level.*; import net.minecraft.world.level.ChunkPos;
public class DemandProbe {
 static RiderTrack pilot=new RiderTrack();
 static void brake(int cx){ChunkDemand.braking(level,pilot,cx,0,2000,0);}
 public static class Tracker { public int viewDistance=12; public final List<long[]> given=new ArrayList<>();
  private void onLevelChange(long pos,int level,boolean had,boolean has){given.add(new long[]{pos,level,had?1:0,has?1:0});} }
 static ServerLevel level; static Tracker tracker;
 static void turn(int n){for(int i=0;i<n;i++){RiderChunkGate.tick++;pilot.brakeSampleTick=RiderChunkGate.tick;ChunkDemand.begin(level.getChunkSource().chunkMap.getDistanceManager());ChunkDemand.end();}}
 static boolean give(int x,int z){ChunkDemand.begin(level.getChunkSource().chunkMap.getDistanceManager());boolean r=ChunkDemand.intercept(tracker,ChunkPos.asLong(x,z),true);ChunkDemand.end();return r;}
 static boolean take(int x,int z){return ChunkDemand.intercept(tracker,ChunkPos.asLong(x,z),false);}
 static boolean back(int x,int z){for(long[] g:tracker.given)if(g[0]==ChunkPos.asLong(x,z)&&g[2]==0&&g[3]==1)return true;return false;}
 public static void main(String[] a) throws Exception {
  java.nio.file.Path root=java.nio.file.Paths.get(a[0]); java.nio.file.Files.createDirectories(root.resolve("region"));
  net.minecraft.server.MinecraftServer s=new net.minecraft.server.MinecraftServer(); s.root=root; level=new ServerLevel(); level.server=s; s.levels.add(level);
  net.minecraftforge.server.ServerLifecycleHooks.server=s; tracker=new Tracker(); ChunkMap map=level.getChunkSource().chunkMap;
  // saved whole: every chunk with |x|, |z| <= 10 (region 0,0 and its three neighbours have files; the land out east has none)
  for(String r:new String[]{"r.0.0.mca","r.-1.0.mca","r.0.-1.mca","r.-1.-1.mca"})java.nio.file.Files.createFile(root.resolve("region").resolve(r));
  for(int x=-10;x<=10;x++)for(int z=-10;z<=10;z++)map.savedWhole.add(ChunkPos.asLong(x,z));
  turn(1);
  if(!ChunkDemand.ungeneratedForFlight(level,400,0))throw new AssertionError("new region must allow flight without waiting");
  ChunkDemand.noteFlightChunkUnload(level,ChunkPos.asLong(400,0));
  if(ChunkDemand.ungeneratedForFlight(level,400,0))throw new AssertionError("unloaded before save must still wait");
  if(ChunkDemand.ungeneratedForFlight(level,0,0))throw new AssertionError("saved region must wait for scan");
  // 1. nobody is too fast
  System.out.println("NOBODY held="+give(200,0));
  // 2. too fast, over land never saved: held; taken back before it was ever given: nothing to take; the storage is not asked
  RiderChunkGate.tooFast=true; RiderChunkGate.fastX=200; RiderChunkGate.fastZ=0; int scans=map.scans;
  boolean h=give(200,0), t=take(200,0), t2=take(200,0);
  System.out.println("NEVER held="+h+" taken="+t+" takenAgain="+t2+" scans="+(map.scans-scans)+" range="+RiderChunkGate.lastRange);
  // 3. a slow player has the chunk in view too
  RiderChunkGate.slow.add(new int[]{205,0}); System.out.println("SLOWTOO held="+give(200,0)); RiderChunkGate.slow.clear();
  // 4. too fast over saved land: held until the look-ups are back, then handed to vanilla
  RiderChunkGate.fastX=0; boolean first=give(0,0); turn(8);
  long[] g=tracker.given.isEmpty()?new long[4]:tracker.given.get(0);
  System.out.println("SAVED first="+first+" back="+back(0,0)+" level="+g[1]+" again="+give(0,0)+" scans="+map.scans);
  // 5. the edge of saved land: (8,0) has (12,0) within 4, which is not saved
  boolean e=give(8,0); turn(8); System.out.println("EDGE held="+e+" back="+back(8,0)+" inside="+give(6,0));
  // 6. loaded whole counts as saved
  for(int x=36;x<=44;x++)for(int z=-4;z<=4;z++)level.getChunkSource().loaded.add(ChunkPos.asLong(x,z));
  RiderChunkGate.fastX=40; System.out.println("LOADED held="+give(40,0));
  // 7. held, then the player slows down: handed back, with a priority vanilla's throttle has a list for
  RiderChunkGate.fastX=300; boolean far=give(300,0), far2=give(340,0); int before=tracker.given.size(); turn(4); int still=tracker.given.size()-before;
  RiderChunkGate.tooFast=false; RiderChunkGate.slow.add(new int[]{300,0}); turn(2);
  long top=0; for(long[] q:tracker.given)top=Math.max(top,q[1]);
  System.out.println("SLOWS held="+far+" whileFast="+still+" back="+back(300,0)+" backFar="+back(340,0)+" topLevel="+top);
  RiderChunkGate.slow.clear();
  // 8. another mod's view tickets
  TicketType<Object> c2me=new TicketType<>("c2me_no_tick_vd"), other=new TicketType<>("radaraddon_ai_air");
  DistanceManager dm=map.getDistanceManager(); RiderChunkGate.tooFast=true; RiderChunkGate.fastX=500;
  boolean v=ChunkDemand.interceptView(dm,ChunkPos.asLong(500,0),new Ticket<>(c2me),true), vp=ChunkDemand.interceptView(dm,ChunkPos.asLong(500,1),new Ticket<>(TicketType.PLAYER),true),
   vo=ChunkDemand.interceptView(dm,ChunkPos.asLong(500,2),new Ticket<>(other),true), vt=ChunkDemand.interceptView(dm,ChunkPos.asLong(500,0),new Ticket<>(c2me),false),
   vt2=ChunkDemand.interceptView(dm,ChunkPos.asLong(500,0),new Ticket<>(c2me),false);
  for(int x=480;x<=520;x++)for(int z=-20;z<=20;z++)ChunkDemand.interceptView(dm,ChunkPos.asLong(x,z),new Ticket<>(c2me),true);
  turn(4); int putFast=dm.put.size(); RiderChunkGate.tooFast=false; RiderChunkGate.slow.add(new int[]{500,0}); turn(2); int firstTurn=dm.put.size();
  boolean nearFirst=true; for(long p:dm.put)nearFirst&=Math.max(Math.abs(ChunkPos.getX(p)-500),Math.abs(ChunkPos.getZ(p)))<=1;
  // none of them loads: no more than a few are out; then each loads the turn after it was put on: all go back in the end
  turn(60); int out=dm.put.size();
  for(int i=0;i<400;i++){for(long p:dm.put)level.getChunkSource().loaded.add(p);turn(1);}
  System.out.println("VIEW held="+v+" player="+vp+" other="+vo+" taken="+vt+" takenAgain="+vt2+" putWhileFast="+putFast+" firstTurn="+firstTurn+" nearFirst="+nearFirst+" out="+out+" all="+dm.put.size());
  RiderChunkGate.slow.clear();
  // 9. the switch off: nothing held, what was held goes back
  RiderChunkGate.tooFast=true; RiderChunkGate.fastX=700; boolean on=give(700,0); com.yourname.radaraddon.vs2.VsAheadConfig.on=false;
  int calls=RiderChunkGate.viewerCalls;boolean off=give(701,0);int offQueries=RiderChunkGate.viewerCalls-calls;turn(2);
  System.out.println("SWITCH on="+on+" off="+off+" offQueries="+offQueries+" back="+back(700,0)); com.yourname.radaraddon.vs2.VsAheadConfig.on=true;
  // 10. the question others ask (AI aircraft): saved within a radius
  turn(1); boolean q1=false,q2=false; for(int i=0;i<12;i++){q1=ChunkDemand.saved(level,0,0,5);q2=ChunkDemand.saved(level,7,0,5);turn(1);}
  System.out.println("ASK inside="+q1+" edge="+q2+" never="+ChunkDemand.saved(level,900,0,3));
  // 11. a look-up that fails counts as not saved, and is said once
  map.failScans=true; RiderChunkGate.fastX=-9; int w0=com.yourname.radaraddon.RadarAddonMod.LOGGER.warns; boolean f1=give(-9,-9); turn(6);
  System.out.println("FAILS held="+f1+" back="+back(-9,-9)+" warned="+(com.yourname.radaraddon.RadarAddonMod.LOGGER.warns-w0));
  // A 13-chunk view brakes, accelerates again, leaves one held chunk, then stops. Replay actual tracker callbacks.
  RiderChunkGate.tooFast=false;turn(10);tracker.given.clear();
  RiderChunkGate.tooFast=true;RiderChunkGate.fastX=1500;
  int offered=0;for(int x=1487;x<=1513;x++)for(int z=-13;z<=13;z++)if(give(x,z))offered++;
  RiderChunkGate.tooFast=false;RiderChunkGate.slow.add(new int[]{1500,0});turn(2);
  int firstBatch=tracker.given.size(),maxBatch=firstBatch;boolean near=true;
  for(long[] q:tracker.given)near&=q[1]<=2;
  RiderChunkGate.slow.clear();RiderChunkGate.tooFast=true;
  boolean cancelled=take(1513,13);turn(8);boolean stopped=tracker.given.size()==firstBatch;
  RiderChunkGate.tooFast=false;RiderChunkGate.slow.add(new int[]{1500,0});
  for(int n=0;n<96;n++){int oldCount=tracker.given.size();turn(1);maxBatch=Math.max(maxBatch,tracker.given.size()-oldCount);}
  Set<Long> returned=new HashSet<>();for(long[] q:tracker.given)returned.add(q[0]);
  System.out.println("BRAKE held="+offered+" first="+firstBatch+" peak="+maxBatch+" near="+near+" parked="+stopped+
    " cancelled="+cancelled+" stale="+back(1513,13)+" total="+tracker.given.size()+" unique="+returned.size());
  RiderChunkGate.slow.clear();RiderChunkGate.tooFast=true;RiderChunkGate.fastX=2000;tracker.given.clear();
  for (int n=0;n<8;n++) give(2000+n,0);
  for(int i=0;i<45;i++)pilot.braking(7,100,0,80,true);
  for(int i=0;i<3;i++)pilot.braking(7,40,0,80,true);
  pilot.viewX=pilot.brakeViewX=2000;pilot.brakeWorldX=2000*16+8;pilot.brakeWorldZ=8;
  var worlds=ChunkDemand.class.getDeclaredField("BY_MANAGER");worlds.setAccessible(true);
  ChunkDemandWorld live=(ChunkDemandWorld)((Map<?,?>)worlds.get(null)).get(dm);
  pilot.dimension=live.dimension;
  take(2001,0);
  if(ChunkDemand.preparable(live,2001,0,2000,0)||ChunkDemand.preparable(live,1999,0,2000,0)||ChunkDemand.preparable(live,2006,0,2000,0))throw new AssertionError("invalid forecast");
  tracker.viewDistance=1;turn(1);if(ChunkDemand.preparable(live,2002,0,2000,0))throw new AssertionError("outside view");tracker.viewDistance=12;turn(1);
  RiderChunkGate.slow.add(new int[]{2000,0});if(ChunkDemand.preparable(live,2002,0,2000,0))throw new AssertionError("slow view");RiderChunkGate.slow.clear();
  level.cache.loaded.add(ChunkPos.asLong(2002,0));if(ChunkDemand.preparable(live,2002,0,2000,0))throw new AssertionError("resident");
  level.cache.loaded.clear(); boolean skipped=dm.starts==0;
  brake(2002);brake(2003);turn(3);map.holder=new ChunkHolder();turn(3);
  boolean pending=dm.starts==1 && dm.partial.size()==1 && map.holder.scheduled==1 && tracker.given.isEmpty();
  map.holder.stage.complete(new com.mojang.datafixers.util.Either<>(new net.minecraft.world.level.chunk.ChunkAccess()));turn(2);
  boolean noEarlyFull=tracker.given.isEmpty() && map.holder.scheduled==1 && dm.partial.isEmpty() && dm.full.size()==1 &&
    level.cache.getChunkNow(2002,0)==null && dm.full.contains(ChunkPos.asLong(2002,0));
  boolean canceled=take(2002,0) && dm.ends==1 && dm.fullEnds==1;
  brake(2003);boolean cooldown=dm.starts==1;turn(40);map.holder=new ChunkHolder();brake(2003);turn(1);
  RiderChunkGate.tooFast=false;turn(2);
  boolean natural=back(2003,0) && !map.holder.stage.isDone();
  level.cache.loaded.add(ChunkPos.asLong(2003,0));turn(1);boolean handed=dm.ends==2;
  RiderChunkGate.tooFast=true;give(2004,0);turn(40);brake(2004);turn(61);boolean expired=dm.ends==3;
  give(2001,0);brake(2001);turn(1);pilot.braking(7,90,0,80,true);turn(1);
  boolean renewed=dm.ends==4 && dm.partial.isEmpty() && dm.full.isEmpty();
  for(int i=0;i<45;i++)pilot.braking(7,100,0,80,true);
  for(int i=0;i<3;i++)pilot.braking(7,40,0,80,true);
  turn(40);give(1999,0);map.holder=new ChunkHolder();brake(1999);turn(1);
  map.holder.stage.complete(new com.mojang.datafixers.util.Either<>(new net.minecraft.world.level.chunk.ChunkAccess()));turn(1);
  boolean behind=dm.fullStarts==1 && take(1999,0);turn(40);
  give(2002,0);map.holder=new ChunkHolder();brake(2002);turn(1);
  map.holder.stage.complete(new com.mojang.datafixers.util.Either<>(new net.minecraft.world.level.chunk.ChunkAccess()));turn(1);
  level.cache.loaded.add(ChunkPos.asLong(2002,0));map.holder.level=33;turn(2);
  boolean retainUntilHandoff=dm.full.size()==1;
  RiderChunkGate.tooFast=false;map.holder.level=31;turn(2);
  boolean promoted=dm.fullStarts==2 && dm.fullEnds==2 && dm.full.isEmpty() && back(2002,0);
  long[] footprint=new long[4];
  int lateral=BrakeFootprint.select(footprint,-.006,-3541,-.006,-3542.36,-.3,.3,-.3,.3);
  boolean lateralSeam=lateral==2&&footprint[0]==ChunkPos.asLong(-1,-222)&&footprint[1]==ChunkPos.asLong(0,-222);
  int corner=BrakeFootprint.select(footprint,-.006,-6143.1,-.006,-6144.50,-.3,.3,-.3,.3);
  Set<Long> actual=new HashSet<>();for(int i=0;i<corner;i++)actual.add(footprint[i]);
  boolean timeSeam=corner==4 && actual.contains(ChunkPos.asLong(-1,-384)) && actual.contains(ChunkPos.asLong(0,-385));
  boolean diagonal=BrakeFootprint.select(footprint,15,15.4,17,16.1,0,0,0,0)==3;
  boolean oversized=BrakeFootprint.select(footprint,-16,-16,40,40,-20,20,-20,20)==1;
  RiderChunkGate.tooFast=true;turn(40);
  pilot.brakeWorldX=1999*16;pilot.brakeWorldZ=8;
  pilot.brakeColumns=new long[]{ChunkPos.asLong(2000,0),ChunkPos.asLong(2001,0),ChunkPos.asLong(2000,1),ChunkPos.asLong(2001,1)};
  pilot.brakeColumnCount=4;
  for(long k:pilot.brakeColumns)give(ChunkPos.getX(k),ChunkPos.getZ(k));
  level.cache.loaded.clear();map.holder=new ChunkHolder();brake(2000);turn(1);
  boolean fourPending=dm.partial.size()==4;
  map.holder.stage.complete(new com.mojang.datafixers.util.Either<>(new net.minecraft.world.level.chunk.ChunkAccess()));turn(1);
  boolean paced=dm.full.size()==2;turn(1);
  boolean fourReady=true;
  for(long k:pilot.brakeColumns)fourReady &= dm.full.contains(k)||back(ChunkPos.getX(k),ChunkPos.getZ(k));
  for(long k:pilot.brakeColumns)take(ChunkPos.getX(k),ChunkPos.getZ(k));
  boolean allRemoved=dm.full.isEmpty() && dm.partial.isEmpty();
  System.out.println("FOOTPRINT checked="+(lateralSeam&&timeSeam&&diagonal&&oversized&&fourPending&&paced&&fourReady&&allRemoved));
  RiderTrack testPilot=new RiderTrack();testPilot.dimension=live.dimension;
  for(int i=0;i<45;i++)testPilot.braking(7,100,0,80,true);
  for(int i=0;i<3;i++)testPilot.braking(7,20,0,80,true);
  testPilot.brakeWorldX=2000*16+4;testPilot.brakeWorldZ=8;testPilot.brakeViewX=2000;
  long now=RiderChunkGate.tick;testPilot.brakeSampleTick=now;
  ChunkDemandWorld recoveryWorld=new ChunkDemandWorld(level);recoveryWorld.tracker=tracker;
  for(int x=1994;x<=2006;x++)recoveryWorld.held.add(ChunkPos.asLong(x,0));
  map.holder=new ChunkHolder();tracker.given.clear();RiderChunkGate.tooFast=false;
  RiderRecovery rec=recoveryWorld.recovery=new RiderRecovery(testPilot,now);rec.turn(recoveryWorld,now,7);
  boolean localOnly=rec.local(2001,0)&&!rec.local(2015,0)&&!rec.canReturnView(2001,0);
  for(int x=1994;x<=2006;x++)rec.offer(ChunkPos.asLong(x,0),x,0,Math.abs(x-2000),2);
  boolean front=rec.returnPlayer(recoveryWorld)==1&&tracker.given.get(0)[0]==ChunkPos.asLong(2001,0);
  testPilot.brakeSampleTick=++now;rec.turn(recoveryWorld,now,7);rec.offer(ChunkPos.asLong(2000,0),2000,0,0,2);
  boolean waiting=rec.returnPlayer(recoveryWorld)==0;
  map.holder.ticking=true;testPilot.brakeSampleTick=++now;rec.turn(recoveryWorld,now,7);
  rec.offer(ChunkPos.asLong(2000,0),2000,0,0,2);boolean feedback=rec.returnPlayer(recoveryWorld)==1 && rec.canReturnView(2001,0);
  RiderChunkGate.shared=true;rec.turn(recoveryWorld,now,7);boolean shared=recoveryWorld.recovery==null; RiderChunkGate.shared=false;
  rec=recoveryWorld.recovery=new RiderRecovery(testPilot,now);rec.turn(recoveryWorld,now,7);now+=60;testPilot.brakeSampleTick=now;
  rec.turn(recoveryWorld,now,7);boolean expiry=recoveryWorld.recovery==null && !testPilot.needsRecoveryPosition;
  System.out.println("RECOVERY checked="+(localOnly&&front&&waiting&&feedback&&shared&&expiry&&recoveryWorld.held.size()==11));
  System.out.println("PREP skipped="+skipped+" pending="+pending+" noEarlyFull="+noEarlyFull+" canceled="+canceled+" cooldown="+cooldown+
    " natural="+natural+" handed="+handed+" expired="+expired+" starts="+dm.starts+" ends="+dm.ends);
  System.out.println("EARLY checked="+(skipped && pending && noEarlyFull && canceled && cooldown && natural && handed && expired && renewed && behind && retainUntilHandoff && promoted));
  RiderChunkGate.tooFast=true;RiderChunkGate.fastX=7000;
  pilot.brakeWorldX=7000*16+8;pilot.viewX=pilot.brakeViewX=7000;pilot.brakeViewZ=0;
  for(int i=0;i<45;i++)pilot.braking(7,100,0,80,true);
  for(int i=0;i<3;i++)pilot.braking(7,35,0,80,true);
  long target=ChunkPos.asLong(7005,0);
  pilot.brakeColumns=new long[]{target};pilot.brakeColumnCount=1;
  turn(65);give(7000,0);give(7005,0);
  int startsBefore=dm.starts;
  RiderChunkGate.shared=true;ChunkDemand.braking(level,pilot,7005,0,7000,0);RiderChunkGate.shared=false;
  boolean overlapSkipped=live.brake==null && live.recovery==null;
  ChunkDemand.braking(level,pilot,7005,0,7000,0);
  boolean noInvented=live.brake!=null && live.recovery!=null && dm.starts==startsBefore;
  live.brake.traceRead(7005,0,net.minecraft.world.level.chunk.ChunkStatus.FULL,true,true);
  pilot.brakeViewX=7001;turn(2);
  boolean retried=dm.starts==startsBefore+1 && dm.partial.contains(target);
  take(7005,0);turn(65);
  // An existing request removed before it becomes eligible can never be submitted by a retry.
  pilot.brakeViewX=7000;give(7005,0);ChunkDemand.braking(level,pilot,7005,0,7000,0);
  boolean independent=live.brake!=null && live.recovery!=null;
  take(7005,0);pilot.brakeViewX=7001;turn(2);
  // A new prediction outside the original footprint cannot take the place of a missing ticket.
  pilot.brakeColumns[0]=ChunkPos.asLong(7001,0);give(7001,0);turn(6);
  boolean bounded=dm.starts==startsBefore+1;
  turn(16);boolean deadline=live.brake==null && live.recovery!=null;
  RiderChunkGate.tooFast=false;turn(2);
  boolean pacedWithoutPreparation=live.recovery!=null && live.recovery.running();
  pilot.dimension++;turn(1);boolean dimensionExit=live.recovery==null;pilot.dimension=live.dimension;
  ChunkDemandWorld local=new ChunkDemandWorld(level);local.vanillaRadius=7;
  long only=ChunkPos.asLong(7030,0);local.held.add(only);
  boolean foreign=ChunkDemand.heldRiderDemand(local,7000,0)==ChunkDemand.HeldRiderDemand.NONE;
  local.held.clear();local.held.add(target);
  boolean unknown=ChunkDemand.heldRiderDemand(local,7000,0)==ChunkDemand.HeldRiderDemand.UNRESOLVED;
  local.whole.add(target);boolean disk=ChunkDemand.heldRiderDemand(local,7000,0)==ChunkDemand.HeldRiderDemand.NONE;
  local.whole.remove(target);local.absent.put(target,RiderChunkGate.tick+20);
  level.cache.loaded.add(target);boolean full=ChunkDemand.heldRiderDemand(local,7000,0)==ChunkDemand.HeldRiderDemand.NONE;
  level.cache.loaded.remove(target);boolean actualCold=ChunkDemand.heldRiderDemand(local,7000,0)==ChunkDemand.HeldRiderDemand.COLD;
  RiderChunkGate.tooFast=true;turn(65);pilot.brakeViewX=7000;give(7005,0);give(7006,0);pilot.brakeColumns[0]=target;
  ChunkDemand.braking(level,pilot,7005,0,7000,0);pilot.brakeViewX=7001;turn(2);
  boolean stoppingLive=dm.partial.contains(target);
  ChunkDemand.onServerStopping(new net.minecraftforge.event.server.ServerStoppingEvent());
  boolean stoppingClean=live.brake==null && live.recovery==null && dm.partial.isEmpty() && dm.full.isEmpty();
  // The visible strip must be ready to submit even with no ticking credit and with all 24 ordinary view slots busy.
  turn(65);RiderChunkGate.fastX=8000;pilot.brakeViewX=pilot.viewX=8000;pilot.brakeWorldX=7999*16+8;
  long seed=ChunkPos.asLong(8002,0),forward=ChunkPos.asLong(8003,0);
  pilot.brakeColumns[0]=seed;give(8002,0);give(8003,0);
  dm.put.clear();
  for(int x=8001;x<=8004;x++)for(int z=-1;z<=1;z++)ChunkDemand.interceptView(dm,ChunkPos.asLong(x,z),new Ticket<>(c2me),true);
  long neighbour=ChunkPos.asLong(8004,-2);ChunkDemand.interceptView(dm,neighbour,new Ticket<>(c2me),true);
  ChunkDemand.interceptView(dm,ChunkPos.asLong(7996,4),new Ticket<>(c2me),true);
  for(int i=0;i<24;i++)live.handedAt.put(ChunkPos.asLong(8100+i,0),RiderChunkGate.tick);
  int sentBefore=tracker.given.size();
  ChunkDemand.braking(level,pilot,8002,0,8000,0);turn(10);
  boolean earlyPlayer=back(8003,0)&&tracker.given.size()==sentBefore+1;
  boolean strip=dm.put.size()==12 && new HashSet<>(dm.put).size()==12 && dm.put.get(0)==seed
        && !dm.put.contains(ChunkPos.asLong(7996,4)) && live.handedAt.size()==36;
  // Let the centre move beyond the first 5x5 while that natural centre is still not ticking.
  level.cache.loaded.addAll(dm.put);
  map.holder=new ChunkHolder();pilot.brakeWorldX=8005*16+8;pilot.brakeViewX=8005;give(8006,0);
  RiderChunkGate.tooFast=false;turn(3);boolean secondForward=back(8006,0);
  boolean neighbourFirst=dm.put.contains(neighbour) && !dm.put.contains(ChunkPos.asLong(7996,4)) && live.handedAt.size()<=36;
  ChunkDemand.onServerStopping(new net.minecraftforge.event.server.ServerStoppingEvent());
  System.out.println("STRIP checked="+(earlyPlayer&&strip&&secondForward&&neighbourFirst));
  turn(65);RiderChunkGate.tooFast=true;RiderChunkGate.fastX=9000;pilot.brakeViewX=9000;pilot.brakeWorldX=9000*16+8;
  long prime=ChunkPos.asLong(9006,0);give(9006,0);give(9002,0);
  boolean tooLate=!ChunkDemand.primeForward(level,pilot,9002,0), notHeld=!ChunkDemand.primeForward(level,pilot,9005,0);
  level.cache.loaded.add(prime);boolean resident=!ChunkDemand.primeForward(level,pilot,9006,0);level.cache.loaded.remove(prime);
  RiderChunkGate.shared=true;boolean sharedPrime=!ChunkDemand.primeForward(level,pilot,9006,0);RiderChunkGate.shared=false;
  boolean primed=ChunkDemand.primeForward(level,pilot,9006,0) && live.primeKey==prime && back(9006,0) && !ChunkDemand.primeForward(level,pilot,9006,0);
  pilot.lead=new BrakeLead();pilot.lead.distance(7,35,0,100,100);pilot.lead.used(35,0);
  take(9002,0); // The early centre may be the only real withheld request left in this rider's view.
  pilot.brakeColumns[0]=ChunkPos.asLong(9002,0);ChunkDemand.braking(level,pilot,9002,0,9000,0);
  boolean inherited=live.primeOwner==null && live.recovery!=null;
  int givenAt=tracker.given.size();turn(2);boolean once=tracker.given.size()==givenAt;
  ChunkDemand.onServerStopping(new net.minecraftforge.event.server.ServerStoppingEvent());
  System.out.println("PRIME checked="+(tooLate&&notHeld&&resident&&sharedPrime&&primed&&inherited&&once));
  System.out.println("RETRY checked="+(overlapSkipped&&noInvented&&retried&&independent&&bounded&&deadline&&pacedWithoutPreparation
      &&dimensionExit&&foreign&&unknown&&disk&&full&&actualCold&&stoppingLive&&stoppingClean));
 } }""",
}

MUTATIONS = [
    ("a slow player's view is ignored", "if ((v & 2) != 0) return 3;", "", "SLOWTOO"),
    ("held although nobody is too fast", "if ((v & 1) == 0) return 2;", "", "NOBODY"),
    ("saved land is held back all the same", "return saved(w, cx, cz, AREA) ? 4 : 0;", "return 0;", "SAVED"),
    ("the neighbourhood is not looked at", "if (own > 0) {\n\t\t\taround:", "if (own > 0 && radius < 0) {\n\t\t\taround:", "EDGE"),
    ("a ticket never given is taken back by vanilla", "if (!give) return w.held.remove(pos);", "if (!give) { w.held.remove(pos); return false; }", "NEVER"),
    ("the priority is not kept to vanilla's levels", "Math.max(0, Math.min(near, 32))", "near", "SLOWS"),
    ("every ticket type is taken for a view ticket", 'VIEW_TYPES.put(type, view = name.contains("no_tick") || name.contains("notick"));', "VIEW_TYPES.put(type, view = true);", "VIEW"),
    ("held view tickets all go back in one turn", "if (done >= room || (RiderChunkGate.viewers(w.dimension, cx, cz, 64) >> 2) > w.ring) {", "if (false) {", "VIEW"),
    ("there is no limit to how many are out", "if (room <= 0) return;", "room = 1000;", "VIEW"),
    ("land without a region file is asked of the storage", "if (!region(w, cx >> 5, cz >> 5, tick)) {", "if (false) {", "NEVER"),
    ("the switch is not looked at", "if (!VsAheadConfig.noNewChunks()) return 1;", "", "SWITCH"),
]


def run(demand_src):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        print("SKIP probe: no JDK")
        return None
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        for rel, text in STUBS.items():
            p = t / "src" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
        (t / "src/com/yourname/radaraddon/world/ChunkDemand.java").write_text(demand_src, encoding="utf-8")
        for name in ("ChunkDemandWorld.java", "BrakeTerrain.java", "BrakeFootprint.java", "BrakePreparation.java", "RiderRecovery.java", "RiderTrack.java", "BrakeLead.java"):
            (t / "src/com/yourname/radaraddon/world" / name).write_text((SRC / "world" / name).read_text(encoding="utf-8"), encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-proc:none", "-nowarn", "-d", str(t / "out")] + [str(x) for x in (t / "src").rglob("*.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return "COMPILE " + r.stderr[-3000:]
        r = subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.world.DemandProbe", str(t / "world")], capture_output=True, text=True)
        return r.stdout + ("\nRUN " + r.stderr[-2000:] if r.returncode != 0 else "")


def field(out, line, key):
    for row in out.splitlines():
        if row.startswith(line + " "):
            for part in row.split()[1:]:
                k, _, v = part.partition("=")
                if k == key:
                    return v
    return None


def verdicts(out):
    """One true / false per line of the probe: is everything that line is to show as it should be?"""
    f = lambda line, key: field(out, line, key)
    return {
        "FOOTPRINT": f("FOOTPRINT","checked")=="true",
        "RECOVERY": f("RECOVERY","checked")=="true",
        "RETRY": f("RETRY","checked")=="true",
        "STRIP": f("STRIP","checked")=="true",
        "PRIME": f("PRIME","checked")=="true",
        "EARLY": f("EARLY","checked")=="true",
        "NOBODY": f("NOBODY", "held") == "false",
        "NEVER": f("NEVER", "held") == "true" and f("NEVER", "taken") == "true" and f("NEVER", "takenAgain") == "false" and f("NEVER", "scans") == "0" and f("NEVER", "range") == "11",
        "SLOWTOO": f("SLOWTOO", "held") == "false",
        "SAVED": f("SAVED", "first") == "true" and f("SAVED", "back") == "true" and f("SAVED", "again") == "false" and f("SAVED", "level") == "0",
        "EDGE": f("EDGE", "held") == "true" and f("EDGE", "back") == "false" and f("EDGE", "inside") == "false",
        "LOADED": f("LOADED", "held") == "false",
        "SLOWS": f("SLOWS", "held") == "true" and f("SLOWS", "whileFast") == "0" and f("SLOWS", "back") == "true" and f("SLOWS", "backFar") == "true"
                 and (f("SLOWS", "topLevel") or "99").isdigit() and int(f("SLOWS", "topLevel") or 99) <= 32,
        "VIEW": f("VIEW", "held") == "true" and f("VIEW", "player") == "false" and f("VIEW", "other") == "false" and f("VIEW", "taken") == "true"
                and f("VIEW", "takenAgain") == "false" and f("VIEW", "putWhileFast") == "0" and 0 < int(f("VIEW", "firstTurn") or 0) <= 24
                and f("VIEW", "nearFirst") == "true" and 0 < int(f("VIEW", "out") or 99) <= 24 and f("VIEW", "all") == str(41 * 41),
        "SWITCH": f("SWITCH", "on") == "true" and f("SWITCH", "off") == "false" and f("SWITCH","offQueries")=="0" and f("SWITCH", "back") == "true",
        "ASK": f("ASK", "inside") == "true" and f("ASK", "edge") == "false" and f("ASK", "never") == "false",
        "FAILS": f("FAILS", "held") == "true" and f("FAILS", "back") == "false" and f("FAILS", "warned") == "1",
        "BRAKE": f("BRAKE","held")=="729" and 0<int(f("BRAKE","first") or 0)<=24 and int(f("BRAKE","peak") or 999)<=24
                 and all(f("BRAKE",k)=="true" for k in ("near","parked","cancelled")) and f("BRAKE","stale")=="false"
                 and f("BRAKE","total")==f("BRAKE","unique")=="728",
    }


src = (SRC / "world/ChunkDemand.java").read_text(encoding="utf-8")
out = run(src)
if out is not None:
    print(out)
    check(not out.startswith("COMPILE") and "\nRUN " not in out, "ChunkDemand compiles and runs against the stand-ins")
    v = verdicts(out)
    names = {
        "FOOTPRINT": "real lateral and timing seams, diagonal exclusion, oversized fall-back, bounded and paced FULL preparations",
        "RECOVERY": "forward existing player request, ticking feedback, separate shared view, short nonblocking recovery and backlog preservation",
        "RETRY": "recheck initially ineligible natural keys, pace genuine owner demand, respect expiry, overlap, disk and resident controls, and release on dimension change or stop",
        "STRIP": "real forward PLAYER, actual 3x3 and next view strip precede old outer requests without waiting on the first ticking future",
        "PRIME": "early clear travel, genuine held key, resident and shared exclusions, natural handoff retained without a second early centre",
        "EARLY": "only a real held near-view vanilla demand can start early, at most one outstanding per world with cooldown and vanilla removal/load semantics",
        "NOBODY": "nobody too fast: the ticket is given as vanilla has it",
        "NEVER": "too fast over land never saved: held; never given, so not taken back; no look-up without a region file; view range from the tracker (12 - 1)",
        "SLOWTOO": "a slow player has the chunk in view too: given",
        "SAVED": "too fast over saved land: held until the look-ups are back, then handed to vanilla (nearest: level 0), given at once the next time",
        "EDGE": "the edge of saved land (something within 4 not saved): held, not handed back; one chunk further in: given",
        "LOADED": "loaded whole counts as saved",
        "SLOWS": "held chunks are handed back when the player slows, not before, with a priority of at most 32",
        "VIEW": "another mod's view tickets (c2me_no_tick_vd): held and handed back by the same rule, nearest first, at most 24 out at a time, all in the end; player and other types untouched",
        "SWITCH": "the switch off: nothing held, what was held goes back",
        "ASK": "saved(level, x, z, radius): yes inside saved land, no at its edge, no over land never saved",
        "FAILS": "a look-up that fails counts as not saved and is said once",
        "BRAKE": "a stopped rider's vanilla requests return in bounded nearby batches; a new acceleration suspends replay and a departed chunk is never replayed",
    }
    for k, text in names.items():
        check(v.get(k), text)
    if all(v.values()):
        for what, old, new, line in MUTATIONS:
            if src.count(old) != 1:
                check(False, f"mutation '{what}': its place in the source was not found exactly once")
                continue
            m = run(src.replace(old, new))
            bad = m is None or m.startswith("COMPILE") or "\nRUN " in m or not verdicts(m).get(line)
            check(bad, f"mutation '{what}' goes unnoticed by {line}")

print(("PASS" if FAIL == 0 else "FAIL"), "vspeed2_demand", PASS, "passed,", FAIL, "failed")
sys.exit(1 if FAIL else 0)
