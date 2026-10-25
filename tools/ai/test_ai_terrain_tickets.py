"""AI-T1: AI aircraft slowed or stopped at the edge of loaded chunks (10-25; any type, only that aircraft, world running normally).

VS 2.3 MixinServerLevel.postTick loads physics terrain only for chunks that are a key of the DistanceManager ticket map; a region
ticket keys only its centre chunk. AiFarKeep's follow / lead tickets (radius 3) therefore gave the hull one terrain chunk each, and
out of the players' view everything round it was missing in physics.

1. Runs the real AiFarKeep + AiTerrainChunks against small stubs (ServerLevel / ServerChunkCache record tickets): a 200 m/s fighter
   keys every chunk of its 3x3 and of the corridor 2 s (at most 256 m, the lead ticket's reach) ahead with its own radius-1 terrain
   ticket; a parked hull keys its 3x3; at most 96 per hull; new tickets stay within 256 per tick and near chunks win; the shipyard guard holds; release drops them; the
   [AiTerrain] slow line comes once when the speed halves with a non-ticking chunk ahead. With --old the pre-fix AiFarKeep from git
   runs and the chunk 150 m ahead is not keyed.
2. Source contracts: the terrain ticket type expires, the new pilots touch every 5 ticks, the campaign pulses every 5 ticks,
   TacSense.ground never waits for a chunk (spark 10-25: GaPilot -> own -> ground parked the server thread, 8% of the tick).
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
    "net/minecraft/world/level/Level.java": "package net.minecraft.world.level; public class Level {}",
    "net/minecraft/server/level/TicketType.java": """package net.minecraft.server.level; import java.util.Comparator;
public class TicketType<T> { public final String name; public final long timeout; TicketType(String n,long t){name=n;timeout=t;}
 public static <T> TicketType<T> create(String n,Comparator<T> c,int t){return new TicketType<>(n,t);} }""",
    "net/minecraft/server/level/ServerChunkCache.java": """package net.minecraft.server.level; import java.util.*; import net.minecraft.world.level.ChunkPos;
public class ServerChunkCache { public final Map<String,Long> held=new HashMap<>(); final Map<String,Long> timeout=new HashMap<>(); public long now;
 /** vanilla: re-adding the same ticket refreshes it; a ticket older than its type's timeout is purged */
 public void purge(){held.entrySet().removeIf(e->timeout.get(e.getKey())>0&&now-e.getValue()>timeout.get(e.getKey()));}
 public <T> void addRegionTicket(TicketType<T> t,ChunkPos p,int r,T v,boolean f){purge();String k=t.name+" "+p.x+" "+p.z+" "+r;held.put(k,now);timeout.put(k,t.timeout);}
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
 public static final Log LOGGER=new Log(); public static class Log { public final java.util.List<String> lines=new java.util.ArrayList<>(); public void info(String s){lines.add(s);System.out.println("LOG "+s);} } }""",
    "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2; import net.minecraft.world.level.Level; import net.minecraft.server.level.ServerLevel; import net.minecraft.world.phys.Vec3;
public class VS2ReflectionHelper { public static int yardX=Integer.MAX_VALUE;
 public static boolean isLiveMinecraftLevel(Level l){return true;} public static Vec3 worldPosForFlightTicket(ServerLevel l,double x,double y,double z){return new Vec3(x,y,z);}
 public static boolean chunkRegionTouchesShipyard(Level l,int cx,int cz,int r){return cx+r>=yardX;} public static boolean isShipyardClaimChunk(Level l,int cx,int cz){return cx>=yardX;}
 public static Vec3 getShipPos(Object s){return null;} public static Vec3 shipyardPosToWorld(Object s,double x,double y,double z){return null;} public static Object getShipById(ServerLevel l,long id){return null;} }""",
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
  // 6. slow line: 300 m/s then 60 m/s with the chunks ahead not ticking, twice
  ServerLevel w=new ServerLevel(); x=0;
  for(int t=0;t<=40;t+=5){w.time=t;x+=t==0?0:75;AiFarKeep.pulse(w,5L,x,100,0);}
  w.tickingBelowX=((int)Math.floor(x)>>4)+2;
  for(int t=45;t<=120;t+=5){w.time=t;x+=15;AiFarKeep.pulse(w,5L,x,100,0);}
  int one=com.yourname.radaraddon.RadarAddonMod.LOGGER.lines.size();
  for(int t=125;t<=160;t+=5){w.time=t;x+=75;AiFarKeep.pulse(w,5L,x,100,0);} for(int t=165;t<=200;t+=5){w.time=t;x+=15;AiFarKeep.pulse(w,5L,x,100,0);}
  System.out.println("SLOW lines="+one+" again="+com.yourname.radaraddon.RadarAddonMod.LOGGER.lines.size());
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
                           capture_output=True, text=True)
        if r.returncode:
            return "COMPILE " + r.stderr[-1500:]
        r = subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.ai.TerrainProbe"], capture_output=True, text=True)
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
                         capture_output=True, text=True).stdout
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
        check(field(out, "SLOW", "lines") == "1" and field(out, "SLOW", "again") == "1", "[AiTerrain] slow: one line when the speed halves before non-ticking chunks, none again within 10 s")
        check(field(out, "RELEASE", "now") == "0" and field(out, "RELEASE", "later") == "0", "release drops the follow, lead and terrain tickets; the rest expire")

    fk = (SRC / "ai/AiFarKeep.java").read_text(encoding="utf-8")
    check('"radaraddon_ai_air_terrain"' in fk and "\t\t\t60\n" in fk, "terrain ticket type has a 60-tick lifespan (expires on its own)")
    check("addRegionTicket(TERRAIN_TICKET, c, TERRAIN_R, c, true)" in fk and "TERRAIN_R = 1" in fk, "terrain ticket: radius 1 per chunk")
    check("[AiTerrain] slow" in fk, "diagnostic line kept")
    for f in ("ai/tac/TacPilot.java", "ai/tac/GaPilot.java", "ai/tac/HeliPilot.java"):
        s = (SRC / f).read_text(encoding="utf-8")
        check("if (ticks % 5 == 1) AiFarKeep.touch(" in s, f"{f}: touch every 5 ticks")
    cb = (SRC / "campaign/CampaignBodies.java").read_text(encoding="utf-8")
    check("if(d.clock%5==0)com.yourname.radaraddon.ai.AiFarKeep.pulse(" in cb, "campaign pulse every 5 ticks")
    ts = (SRC / "ai/tac/TacSense.java").read_text(encoding="utf-8")
    g = ts.split("static double ground(", 1)[1].split("\n\t}", 1)[0]
    check("CampaignChunks.loaded(l, col)" in g and "hasChunkAt" not in g.replace("// Spark 10-25: hasChunkAt", ""),
          "TacSense.ground reads only chunks already loaded (spark 10-25: hasChunkAt let getHeight wait for a generating chunk)")
    tc = (SRC / "ai/AiTerrainChunks.java").read_text(encoding="utf-8")
    check("public final class AiTerrainChunks" in tc and "class " not in tc.split("public final class AiTerrainChunks", 1)[1], "AiTerrainChunks: top-level, no nested types")

print(("PASS" if FAIL == 0 else "FAIL") + f" ai_terrain_tickets {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
