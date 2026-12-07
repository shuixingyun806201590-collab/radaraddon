"""AI-T1: AI aircraft slowed or stopped at the edge of loaded chunks (10-25; any type, only that aircraft, world running normally).

VS 2.3 MixinServerLevel.postTick loads physics terrain only for chunks that are a key of the DistanceManager ticket map; a region
ticket keys only its centre chunk. AiFarKeep's follow / lead tickets (radius 3) therefore gave the hull one terrain chunk each, and
out of the players' view everything round it was missing in physics.

1. Runs the real AiFarKeep + AiTerrainChunks against small stubs (ServerLevel / ServerChunkCache record tickets): a 200 m/s fighter
   keys every chunk of its 3x3 and of the corridor 2 s (at most 256 m, the lead ticket's reach) ahead with its own radius-1 terrain
   ticket; a parked hull keys its 3x3; at most 96 per hull; new tickets stay within 256 per tick and near chunks win; the shipyard guard holds; release drops them. With --old the pre-fix AiFarKeep from git
   runs and the chunk 150 m ahead is not keyed.
2. Source contracts: the terrain ticket type expires, the new pilots touch every 5 ticks, the campaign pulses every 5 ticks,
   TacSense.ground never waits for a chunk (spark 10-25: GaPilot -> own -> ground parked the server thread, 8% of the tick).
3. PERF-1 (10-27): the follow / lead tickets stay put while their point is within one chunk (each move re-levels ~400 holders).
   A 100 m/s fighter is compared with the pre-PERF-1 AiFarKeep (d80e5dcd): at most 60 % of its ticket moves, every pulse still
   within one chunk of the hull / lead point.
Run: python tools/ai/test_ai_terrain_tickets.py [--old]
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


STUBS = {
    "net/minecraft/util/Mth.java": "package net.minecraft.util; public final class Mth { public static int floor(double d){return (int)Math.floor(d);} }",
    "net/minecraft/world/phys/Vec3.java": "package net.minecraft.world.phys; public class Vec3 { public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;} }",
    "net/minecraft/core/BlockPos.java": "package net.minecraft.core; public class BlockPos { public int getX(){return 0;} public int getY(){return 0;} public int getZ(){return 0;} }",
    "net/minecraft/world/level/ChunkPos.java": """package net.minecraft.world.level; public class ChunkPos { public final int x,z;
 public ChunkPos(int x,int z){this.x=x;this.z=z;} public ChunkPos(long p){this((int)p,(int)(p>>>32));}
 public long toLong(){return (long)x&0xFFFFFFFFL|((long)z&0xFFFFFFFFL)<<32;} public static long asLong(int x,int z){return new ChunkPos(x,z).toLong();}
 public boolean equals(Object o){return o instanceof ChunkPos c&&c.x==x&&c.z==z;} public int hashCode(){return x*31+z;} public String toString(){return "["+x+", "+z+"]";} }""",
    "net/minecraft/world/level/Level.java": "package net.minecraft.world.level; public class Level { public static final Object OVERWORLD=new Object(); }",
    "net/minecraft/server/level/TicketType.java": """package net.minecraft.server.level; import java.util.Comparator;
public class TicketType<T> { public final String name; public final long timeout; TicketType(String n,long t){name=n;timeout=t;}
 public static <T> TicketType<T> create(String n,Comparator<T> c,int t){return new TicketType<>(n,t);} }""",
    "net/minecraft/server/level/ServerChunkCache.java": """package net.minecraft.server.level; import java.util.*; import net.minecraft.world.level.ChunkPos;
public class ServerChunkCache { public final Map<String,Long> held=new HashMap<>(); final Map<String,Long> timeout=new HashMap<>(); public long now;
 /** new ticket keys per type name (a ticket moved or first placed) */ public final Map<String,Integer> fresh=new HashMap<>();
 /** vanilla: re-adding the same ticket refreshes it; a ticket older than its type's timeout is purged */
 public void purge(){held.entrySet().removeIf(e->timeout.get(e.getKey())>0&&now-e.getValue()>timeout.get(e.getKey()));}
 public <T> void addRegionTicket(TicketType<T> t,ChunkPos p,int r,T v,boolean f){purge();String k=t.name+" "+p.x+" "+p.z+" "+r;if(!held.containsKey(k))fresh.merge(t.name,1,Integer::sum);held.put(k,now);timeout.put(k,t.timeout);}
 public <T> void removeRegionTicket(TicketType<T> t,ChunkPos p,int r,T v,boolean f){held.remove(t.name+" "+p.x+" "+p.z+" "+r);} }""",
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level; import java.util.*; import net.minecraft.world.level.Level;
public class ServerLevel extends Level { public long time; public final ServerChunkCache cache=new ServerChunkCache(); public int tickingBelowX=Integer.MAX_VALUE; final Object dim=new Object();
 public ServerChunkCache getChunkSource(){cache.now=time;return cache;} public long getGameTime(){return time;} public Object dimension(){return dim;}
 public boolean shouldTickBlocksAt(long p){return (int)p<tickingBelowX;} }""",
    "net/minecraftforge/event/level/LevelEvent.java": """package net.minecraftforge.event.level; public class LevelEvent { public static class Unload extends LevelEvent { public Object getLevel(){return null;} } }""",
    "net/minecraftforge/eventbus/api/SubscribeEvent.java": "package net.minecraftforge.eventbus.api; public @interface SubscribeEvent {}",
    "net/minecraftforge/fml/common/Mod.java": """package net.minecraftforge.fml.common; public @interface Mod { String value() default "";
 @interface EventBusSubscriber { String modid() default ""; Bus bus() default Bus.FORGE; enum Bus { FORGE, MOD } } }""",
    "com/yourname/radaraddon/RadarAddonMod.java": """package com.yourname.radaraddon; public class RadarAddonMod { public static final String MOD_ID="radaraddon";
 public static final Log LOGGER=new Log(); public static class Log { public final java.util.List<String> lines=new java.util.ArrayList<>(); public void info(String s){lines.add(s);System.out.println("LOG "+s);} public void warn(String s,Object... a){lines.add(s);System.out.println("WARN "+s);} } }""",
    "net/minecraft/world/level/block/entity/BlockEntity.java": "package net.minecraft.world.level.block.entity; public class BlockEntity { public net.minecraft.world.level.Level getLevel(){return null;} }",
    "com/yourname/radaraddon/ai/SrgInvoke.java": (SRC / "ai/SrgInvoke.java").read_text(encoding="utf-8"),
    "com/yourname/radaraddon/strike/BomberRaidOps.java": "package com.yourname.radaraddon.strike; public class BomberRaidOps { public static final String TEAM=\"radaraddon_raid\"; }",
    "com/yourname/radaraddon/strike/StrikeInterceptOps.java": "package com.yourname.radaraddon.strike; public class StrikeInterceptOps { public static final String TEAM=\"radaraddon_strike\"; }",
    "com/yourname/radaraddon/arena/ArenaSide.java": "package com.yourname.radaraddon.arena; public enum ArenaSide { NONE, BLUE, RED }",
    "com/yourname/radaraddon/arena/ArenaTeamRegistry.java": "package com.yourname.radaraddon.arena; public class ArenaTeamRegistry { public static ArenaSide sideOfShipRaw(long id){return ArenaSide.NONE;} }",
    "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2; import net.minecraft.world.level.Level; import net.minecraft.server.level.ServerLevel; import net.minecraft.world.phys.Vec3;
public class VS2ReflectionHelper { public static int yardX=Integer.MAX_VALUE;
 public static boolean isLiveMinecraftLevel(Level l){return true;} public static Vec3 worldPosForFlightTicket(ServerLevel l,double x,double y,double z){return new Vec3(x,y,z);}
 public static boolean chunkRegionTouchesShipyard(Level l,int cx,int cz,int r){return cx+r>=yardX;} public static boolean isShipyardClaimChunk(Level l,int cx,int cz){return cx>=yardX;}
 public static Vec3 getShipPos(Object s){return null;} public static Vec3 shipyardPosToWorld(Object s,double x,double y,double z){return null;} public static Object getShipById(ServerLevel l,long id){return null;} }""",
    # VSPEED-2: which hulls are too fast for chunks to be made about them, and which chunks are saved (x below a line)
    "com/yourname/radaraddon/vs2/AiBodyResidency.java": "package com.yourname.radaraddon.vs2;public class AiBodyResidency {public static void touch(net.minecraft.server.level.ServerLevel l,long id){} public static void release(net.minecraft.server.level.ServerLevel l,long id){}}",
    "com/yourname/radaraddon/vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2; import java.util.*;
public class VsPhysics { public static final Set<Long> tooFast=new HashSet<>(); public static boolean tooFastForChunks(net.minecraft.server.level.ServerLevel l,long id){return tooFast.contains(id);} }""",
    "com/yourname/radaraddon/world/ChunkDemand.java": """package com.yourname.radaraddon.world;
public class ChunkDemand { public static int savedBelowX=Integer.MIN_VALUE; public static boolean saved(net.minecraft.server.level.ServerLevel l,int cx,int cz,int r){return cx+r<savedBelowX;} }""",
    "com/yourname/radaraddon/campaign/AcePilot.java": "package com.yourname.radaraddon.campaign; public class AcePilot { public static void note(Object l,long id,String n){} }",
    "com/yourname/radaraddon/campaign/CampaignBodies.java": "package com.yourname.radaraddon.campaign; public class CampaignBodies { public static boolean member(net.minecraft.server.level.ServerLevel l,long id){return false;} }",
    "com/yourname/radaraddon/campaign/CampaignShell.java": "package com.yourname.radaraddon.campaign; public class CampaignShell { public static boolean isShell(net.minecraft.server.level.ServerLevel l,long id){return false;} }",
    "com/yourname/radaraddon/ai/AiContraptions.java": "package com.yourname.radaraddon.ai; public class AiContraptions { public static void ensure(Object l,long id,String n){} }",
    "com/yourname/radaraddon/deadlystrike/DsMissileShipAirframe.java": "package com.yourname.radaraddon.deadlystrike; public class DsMissileShipAirframe { public static boolean named(String n){return false;} }",
    "com/yourname/radaraddon/ai/TerrainProbe.java": """package com.yourname.radaraddon.ai;
import java.util.*; import net.minecraft.server.level.ServerLevel; import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
public class TerrainProbe {
 static Set<String> keyed(ServerLevel l){Set<String> s=new HashSet<>();for(String k:l.cache.held.keySet()){String[] a=k.split(" ");s.add(a[1]+","+a[2]);}return s;}
 static long terrain(ServerLevel l){return l.cache.held.keySet().stream().filter(k->k.startsWith("radaraddon_ai_air_terrain ")).count();}
 static boolean allR1(ServerLevel l){return l.cache.held.keySet().stream().filter(k->k.startsWith("radaraddon_ai_air_terrain ")).allMatch(k->k.endsWith(" 1"));}
 public static void main(String[] a){
  // 1. fighter, 200 m/s (10 blocks/tick) east from x=0, pulsed every 5 ticks
  ServerLevel l=new ServerLevel(); double x=0;
  for(int t=0;t<=40;t+=5){l.time=t;x=t*10.0;AiFarKeep.pulse(l,1L,x,120,8);}
  int cx=(int)Math.floor(x)>>4; Set<String> k=keyed(l);
  boolean ahead=true;for(int d=0;d<=240;d+=16){int c=(int)Math.floor(x+d)>>4;for(int z=-1;z<=1;z++)ahead&=k.contains(c+","+z);}
  boolean round=true;for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)round&=k.contains((cx+dx)+","+dz);
  System.out.println("FIGHTER round="+round+" ahead256="+ahead+" ahead150="+k.contains(((int)Math.floor(x+150)>>4)+",0")+" terrain="+terrain(l)+" r1="+allR1(l));
  // 2. parked hull: its 3x3 only
  ServerLevel p=new ServerLevel(); for(int t=0;t<=20;t+=5){p.time=t;AiFarKeep.pulse(p,2L,1000,70,1000);}
  System.out.println("PARKED terrain="+terrain(p));
  // 3. per-hull cap: one pulse of a 600 m/s hull diagonal (most chunks per metre), counted at the last pulse only
  ServerLevel f=new ServerLevel(); for(int t=0;t<=10;t+=5){f.time=t;AiFarKeep.pulse(f,3L,t*21.2,200,t*21.2);}
  long fresh=f.cache.held.entrySet().stream().filter(e->e.getKey().startsWith("radaraddon_ai_air_terrain ")&&e.getValue()==10L).count();
  System.out.println("CAP terrain="+fresh);
  // 4. budget: eight fast hulls first seen in the same tick; near chunks first
  ServerLevel b=new ServerLevel(); for(int s=0;s<8;s++){b.time=0;AiFarKeep.pulse(b,10L+s,0,100,s*4000.0);}
  for(int s=0;s<8;s++){b.time=5;AiFarKeep.pulse(b,10L+s,50,100,s*4000.0);}
  int before=b.cache.held.size(); long t5=terrain(b); b.time=10;
  boolean nearFirst=true;for(int s=0;s<8;s++){int cz=(int)Math.floor(s*4000.0)>>4;nearFirst&=keyed(b).contains("3,"+cz);}
  System.out.println("BUDGET terrain="+t5+" nearFirst="+nearFirst);
  // 5. shipyard guard: no terrain ticket at or past the yard
  ServerLevel y=new ServerLevel(); VS2ReflectionHelper.yardX=20;
  for(int t=0;t<=20;t+=5){y.time=t;AiFarKeep.pulse(y,4L,t*10.0,100,0);}
  boolean clear=keyed(y).stream().allMatch(s->Integer.parseInt(s.split(",")[0])<20); VS2ReflectionHelper.yardX=Integer.MAX_VALUE;
  System.out.println("YARD clear="+clear+" terrain="+terrain(y));
  // 8. PERF-1: ticket moves of a 100 m/s fighter flying east-north-east for 400 ticks, pulsed every 5 ticks
  ServerLevel m=new ServerLevel(); boolean followNear=true, leadNear=true; int leads=0;
  for(int t=0;t<=400;t+=5){m.time=t;double mx=t*5.0,mz=t*1.5;AiFarKeep.pulse(m,7L,mx,150,mz);
   int hx=(int)Math.floor(mx)>>4,hz=(int)Math.floor(mz)>>4,lx=(int)Math.floor(mx+5.0*40)>>4,lz=(int)Math.floor(mz+1.5*40)>>4;
   for(String key:m.cache.held.keySet()){String[] w=key.split(" ");int kx=Integer.parseInt(w[1]),kz=Integer.parseInt(w[2]);
    if(w[0].equals("radaraddon_ai_air"))followNear&=Math.abs(kx-hx)<=1&&Math.abs(kz-hz)<=1;
    if(w[0].equals("radaraddon_ai_air_lead")){leads++;leadNear&=t<10||(Math.abs(kx-lx)<=1&&Math.abs(kz-lz)<=1);}}}
  System.out.println("MOVES follow="+m.cache.fresh.getOrDefault("radaraddon_ai_air",0)+" lead="+m.cache.fresh.getOrDefault("radaraddon_ai_air_lead",0)
   +" followNear="+followNear+" leadNear="+leadNear+" leadSeen="+(leads>0));
  // 9. VSPEED-2: a hull too fast for chunks to be made about it asks only for saved chunks
  ServerLevel n=new ServerLevel(); com.yourname.radaraddon.vs2.VsPhysics.tooFast.add(30L);
  for(int t=0;t<=40;t+=5){n.time=t;AiFarKeep.pulse(n,30L,t*10.0,120,8);}
  int never=n.cache.held.size();
  ServerLevel sv=new ServerLevel(); com.yourname.radaraddon.vs2.VsPhysics.tooFast.add(31L); com.yourname.radaraddon.world.ChunkDemand.savedBelowX=Integer.MAX_VALUE;
  double sx=0; for(int t=0;t<=40;t+=5){sv.time=t;sx=t*10.0;AiFarKeep.pulse(sv,31L,sx,120,8);}
  Set<String> sk=keyed(sv); boolean sAhead=true;for(int d=0;d<=240;d+=16){int c=(int)Math.floor(sx+d)>>4;for(int z=-1;z<=1;z++)sAhead&=sk.contains(c+","+z);}
  boolean sFollow=sv.cache.held.keySet().stream().anyMatch(q->q.startsWith("radaraddon_ai_air ")), sLead=sv.cache.held.keySet().stream().anyMatch(q->q.startsWith("radaraddon_ai_air_lead "));
  // (saved up to chunk x 20: a follow or lead ticket, radius 3, wants x+5 below the line; a terrain ticket, radius 1, x+3)
  ServerLevel e=new ServerLevel(); com.yourname.radaraddon.vs2.VsPhysics.tooFast.add(32L); com.yourname.radaraddon.world.ChunkDemand.savedBelowX=20;
  boolean edge=true; int edgeSeen=0;
  for(int t=0;t<=60;t+=5){e.time=t;AiFarKeep.pulse(e,32L,t*10.0,120,8);
   for(String q:e.cache.held.keySet()){if(e.cache.held.get(q)!=(long)t)continue;String[] w=q.split(" ");int kx=Integer.parseInt(w[1]);edgeSeen++;
    edge&=w[0].equals("radaraddon_ai_air_terrain")?kx+3<20:kx+5<20;}}
  // (no longer too fast: at the next pulse it is kept as any other hull)
  com.yourname.radaraddon.vs2.VsPhysics.tooFast.remove(30L); n.time=45; AiFarKeep.pulse(n,30L,450.0,120,8);
  boolean back=n.cache.held.keySet().stream().anyMatch(q->q.startsWith("radaraddon_ai_air "))&&terrain(n)>=9;
  com.yourname.radaraddon.world.ChunkDemand.savedBelowX=Integer.MIN_VALUE; com.yourname.radaraddon.vs2.VsPhysics.tooFast.clear();
  System.out.println("TOOFAST never="+never+" savedAhead="+sAhead+" savedFollow="+sFollow+" savedLead="+sLead+" edge="+edge+" edgeSeen="+(edgeSeen>0)+" back="+back);
  // Fast transition must neither renew old tickets nor remove a ticket shared by a slow hull.
  ServerLevel tr=new ServerLevel();AiFarKeep.pulse(tr,50L,8,120,8);AiFarKeep.pulse(tr,51L,8,120,8);
  var snapshot=new java.util.HashMap<>(tr.cache.held);tr.time=40;
  com.yourname.radaraddon.vs2.VsPhysics.tooFast.add(50L);AiFarKeep.pulse(tr,50L,8,120,8);
  boolean unchanged=snapshot.equals(tr.cache.held),custody=false;
  try {var custodyField=AiFarKeep.class.getDeclaredField("OURS");custodyField.setAccessible(true);((java.util.Map<Long,Long>)custodyField.get(null)).put(50L,tr.time);
    custody=(Boolean)AiFarKeep.class.getMethod("holdsChunksFor",ServerLevel.class,long.class).invoke(null,tr,50L);
  }catch(ReflectiveOperationException ignored){} // old PERF-1 baseline predates the custody API

  tr.time=101;AiFarKeep.pulse(tr,50L,1000,120,8);tr.getChunkSource().purge();boolean expired=tr.cache.held.isEmpty();
  com.yourname.radaraddon.vs2.VsPhysics.tooFast.remove(50L);tr.time=105;AiFarKeep.pulse(tr,50L,1000,120,8);
  boolean fallback=!tr.cache.held.isEmpty();
  System.out.println("FASTTRANS custody="+custody+" unchanged="+unchanged+" expired="+expired+" fallback="+fallback);
  // 7. release drops the hull's current tickets at once; chunks it passed expire on their own (60 ticks)
  AiFarKeep.release(l,1L); long now=l.cache.held.values().stream().filter(v->v==40L).count();
  l.time=101;l.getChunkSource().purge(); System.out.println("RELEASE now="+now+" later="+l.cache.held.size());
 } }""",
}


def run(farkeep_src, chunks_src):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        print("SKIP probe: no JDK")
        return None
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        for rel, text in STUBS.items():
            f = t / "src" / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
        (t / "src/com/yourname/radaraddon/ai/AiFarKeep.java").write_text(farkeep_src, encoding="utf-8")
        if chunks_src:
            (t / "src/com/yourname/radaraddon/ai/AiTerrainChunks.java").write_text(chunks_src, encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-proc:none", "-d", str(t / "out")] + [str(x) for x in (t / "src").rglob("*.java")],
                           capture_output=True, text=True, encoding="utf-8", errors="replace")
        if r.returncode:
            return "COMPILE " + r.stderr[-1500:]
        r = subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.ai.TerrainProbe"], capture_output=True, text=True, encoding="utf-8", errors="replace")
        return (r.stdout + r.stderr).strip()


def field(out, line, key):
    for ln in out.splitlines():
        if ln.startswith(line + " "):
            for part in ln.split()[1:]:
                if part.startswith(key + "="):
                    return part[len(key) + 1:]
    return None


if "--old" in sys.argv:
    old = subprocess.run(["git", "show", "32c03186:src/main/java/com/yourname/radaraddon/ai/AiFarKeep.java"], cwd=ROOT,
                         capture_output=True, text=True, encoding="utf-8", errors="replace").stdout
    out = run(old, None)
    print(out)
    check(out is not None and field(out, "FIGHTER", "ahead150") == "true", "old code: the chunk 150 m ahead of a 200 m/s fighter is a ticket key")
else:
    out = run((SRC / "ai/AiFarKeep.java").read_text(encoding="utf-8"), (SRC / "ai/AiTerrainChunks.java").read_text(encoding="utf-8"))
    print(out)
    if out is not None:
        check(not out.startswith("COMPILE"), "AiFarKeep + AiTerrainChunks compile against the stubs")
        check(field(out, "FIGHTER", "round") == "true", "fighter: its 3x3 are ticket keys")
        check(field(out, "FIGHTER", "ahead256") == "true", "fighter at 200 m/s: every chunk of the 3-wide corridor 256 m ahead is a ticket key")
        check(field(out, "FIGHTER", "r1") == "true", "terrain tickets are radius 1 (each chunk its own key)")
        check(field(out, "PARKED", "terrain") == "9", "parked hull: 9 terrain tickets (3x3)")
        check(0 < int(field(out, "CAP", "terrain") or 999) <= 96, "at most 96 terrain tickets per hull")
        check(int(field(out, "BUDGET", "terrain") or 999) <= 256 + 8 * 9, "new terrain tickets stay within 256 per tick (plus the first tick)")
        check(field(out, "BUDGET", "nearFirst") == "true", "under the budget every hull keeps its near chunks")
        check(field(out, "YARD", "clear") == "true" and field(out, "YARD", "terrain") != "0", "no terrain ticket on shipyard chunks, the rest kept")
        check(field(out, "RELEASE", "now") == "0" and field(out, "RELEASE", "later") == "0", "release drops the follow, lead and terrain tickets; the rest expire")
        check(field(out, "MOVES", "followNear") == "true", "PERF-1: the follow ticket stays within one chunk of the hull at every pulse")
        check(field(out, "MOVES", "leadNear") == "true" and field(out, "MOVES", "leadSeen") == "true",
              "PERF-1: the lead ticket stays within one chunk of the lead point at every pulse")
        check(field(out, "TOOFAST", "never") == "0", "VSPEED-2: too fast over land never saved: no ticket of any kind")
        check(field(out, "TOOFAST", "savedAhead") == "false" and field(out, "TOOFAST", "savedFollow") == "false" and field(out, "TOOFAST", "savedLead") == "false",
              "AI-PERF: fast over saved land requests no follow, lead or corridor tickets")
        check(field(out, "TOOFAST", "edge") == "true" and field(out, "TOOFAST", "edgeSeen") == "false",
              "AI-PERF: fast at saved-land edge still requests no tickets")
        check(field(out, "TOOFAST", "back") == "true", "VSPEED-2: no longer too fast: tickets again at the next pulse")
        base = subprocess.run(["git", "show", "d80e5dcd:src/main/java/com/yourname/radaraddon/ai/AiFarKeep.java"], cwd=ROOT,
                              capture_output=True, text=True, encoding="utf-8", errors="replace").stdout
        before = run(base, (SRC / "ai/AiTerrainChunks.java").read_text(encoding="utf-8")) if base else None
        if before is not None and not before.startswith("COMPILE"):
            f0, l0 = int(field(before, "MOVES", "follow") or 0), int(field(before, "MOVES", "lead") or 0)
            f1, l1 = int(field(out, "MOVES", "follow") or 0), int(field(out, "MOVES", "lead") or 0)
            print(f"MOVES before follow={f0} lead={l0} -> after follow={f1} lead={l1}")
            check(f0 > 0 and l0 > 0 and f1 <= 0.6 * f0 and l1 <= 0.6 * l0,
                  "PERF-1: follow and lead tickets move at most 60 % as often as before (d80e5dcd)")
        else:
            check(False, "pre-PERF-1 AiFarKeep (d80e5dcd) runs for the move comparison")

    fk = (SRC / "ai/AiFarKeep.java").read_text(encoding="utf-8")
    check(field(out, "FASTTRANS", "custody") == "true" and field(out, "FASTTRANS", "unchanged") == "true"
          and field(out, "FASTTRANS", "expired") == "true" and field(out, "FASTTRANS", "fallback") == "true",
          "fast transition: logical custody, no shared ticket removal/refresh, TTL drain, slow fallback")
    check('"radaraddon_ai_air_terrain"' in fk and "\t\t\t60\n" in fk, "terrain ticket type has a 60-tick lifespan (expires on its own)")
    check("addRegionTicket(TERRAIN_TICKET, c, TERRAIN_R, c, true)" in fk and "TERRAIN_R = 1" in fk, "terrain ticket: radius 1 per chunk")
    check("[AiTerrain]" not in fk and "SLOW_LOG" not in fk, "the [AiTerrain] slow probe is gone (10-25 cleanup: its lines showed turns, not missing terrain)")
    for f in ("ai/tac/TacPilot.java", "ai/tac/GaPilot.java", "ai/tac/HeliPilot.java"):
        s = (SRC / f).read_text(encoding="utf-8")
        check("if (ticks % 5 == 1) AiFarKeep.touch(" in s, f"{f}: touch every 5 ticks")
    cb = (SRC / "campaign/CampaignBodies.java").read_text(encoding="utf-8")
    check("if(d.clock%5==0)com.yourname.radaraddon.ai.AiFarKeep.pulse(" in cb, "campaign pulse every 5 ticks")
    ts = (SRC / "ai/tac/TacSense.java").read_text(encoding="utf-8")
    g = ts.split("static double ground(", 1)[1].split("\n\t}", 1)[0]
    check("CampaignChunks.loaded(l, col)" in g and "hasChunkAt" not in g.replace("// Spark 10-25: hasChunkAt", ""),
          "TacSense.ground reads only chunks already loaded (spark 10-25: hasChunkAt let getHeight wait for a generating chunk)")
    check("VsPhysics.groundAhead(l, x, z)" in g and "known > l.getSeaLevel() ? known : l.getSeaLevel()" in g,
          "VSPEED-2: TacSense.ground, with no chunk loaded, reads the ground a fast hull's physics was given (never below sea level, NaN falls to sea level)")
    fp = (SRC / "ai/FighterAirPilot.java").read_text(encoding="utf-8")
    ct = fp.split("private static double columnTop(", 1)[1].split("\n\t}", 1)[0]
    check("VsPhysics.groundAhead(sl, x, z)" in ct and "known > BvrAirSteer.SEA ? known : BvrAirSteer.SEA" in ct and "getChunkNow" in ct,
          "VSPEED-2: FighterAirPilot.columnTop, with no chunk loaded, reads the same ground (and still never asks for a chunk)")
    tc = (SRC / "ai/AiTerrainChunks.java").read_text(encoding="utf-8")
    check("public final class AiTerrainChunks" in tc and "class " not in tc.split("public final class AiTerrainChunks", 1)[1], "AiTerrainChunks: top-level, no nested types")

print(("PASS" if FAIL == 0 else "FAIL") + f" ai_terrain_tickets {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
