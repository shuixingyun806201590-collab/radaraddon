"""VSPEED-2, many fast players: a too-fast player is told to the distance manager every few chunks (world/FastPlayerPlace).

Runs the real FastPlayerPlace + FastPlayerPlaced against small stand-ins (no Minecraft). The stand-in distance manager
keeps who is in which chunk the way vanilla's does, calls FastPlayerPlace first the way the mixin does, counts what it is
really told, and throws when a player is taken out of a chunk it is not in (vanilla would, too). The stand-in "move" does
what ChunkMap.move does: bracket, set the player's last section, out of the old chunk, into the new.

Checked: in flight the manager is told a fraction of the chunk borders, its place for the player is never more than
REACH chunks off and is put REACH ahead the way the player goes; a player that slows down is put where it is, whether
it stays in its chunk (settle) or moves on; one that leaves, or turns spectator, is taken out of where it really was
put; a journey (teleport) is told as it is; with the switch off, and for a player that is not too fast, every call
goes through as vanilla made it. All of it three times: without this mod's older guard on the same call
(MixinDistanceManagerNullPlayerSet: a player taken out of a chunk that holds nobody is not taken out), with it asked
before FastPlayerPlace, and after. Then each rule is broken in a copy of the source (mutations) and the checks must notice.
Run: python tools/ai/test_vspeed2_place.py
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
    "net/minecraft/core/SectionPos.java": """package net.minecraft.core; public class SectionPos { final int x,y,z; SectionPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public static SectionPos of(int x,int y,int z){return new SectionPos(x,y,z);} public int x(){return x;} public int y(){return y;} public int z(){return z;} }""",
    "net/minecraft/server/level/ServerPlayer.java": """package net.minecraft.server.level; import net.minecraft.core.SectionPos;
public class ServerPlayer { public boolean spectator, fast; public SectionPos last=SectionPos.of(0,4,0); public boolean isSpectator(){return spectator;} public SectionPos getLastSectionPos(){return last;} }""",
    # who is in which chunk, as vanilla keeps it; FastPlayerPlace asked first, as the mixin does
    "net/minecraft/server/level/DistanceManager.java": """package net.minecraft.server.level; import java.util.*; import net.minecraft.core.SectionPos; import com.yourname.radaraddon.world.FastPlayerPlace;
public class DistanceManager { public final Map<Long,Set<ServerPlayer>> in=new HashMap<>(); public int told; public final List<String> calls=new ArrayList<>();
 /** The mod's older guard on the same call (a player taken out of a chunk that holds nobody: call it off), as MixinDistanceManagerNullPlayerSet has it; 0: not there, 1: asked before FastPlayerPlace, 2: after. */
 public static int guard; boolean guarded(SectionPos at, ServerPlayer p){ return in.get(key(at))==null && !FastPlayerPlace.placed(this,p); }
 static long key(SectionPos p){return (long)p.x()&0xFFFFFFFFL|((long)p.z()&0xFFFFFFFFL)<<32;}
 public void addPlayer(SectionPos at, ServerPlayer p){ if(FastPlayerPlace.add(this,at,p))return; told++; calls.add("+"+at.x()+","+at.z()); in.computeIfAbsent(key(at),k->new HashSet<>()).add(p); }
 public void removePlayer(SectionPos at, ServerPlayer p){ if(guard==1&&guarded(at,p))return; if(FastPlayerPlace.remove(this,at,p))return; if(guard==2&&guarded(at,p))return; told++; calls.add("-"+at.x()+","+at.z()); Set<ServerPlayer> s=in.get(key(at));
  if(s==null||!s.remove(p)) throw new IllegalStateException("not in "+at.x()+","+at.z()); if(s.isEmpty())in.remove(key(at)); }
 /** The chunk this player is in, by the manager; null: in none; throws: in more than one. */
 public int[] where(ServerPlayer p){ int[] at=null; for(Map.Entry<Long,Set<ServerPlayer>> e:in.entrySet()) if(e.getValue().contains(p)){ if(at!=null)throw new IllegalStateException("twice");
   at=new int[]{(int)(e.getKey()&0xFFFFFFFFL),(int)(e.getKey()>>>32&0xFFFFFFFFL)}; } return at; } }""",
    "net/minecraftforge/event/server/ServerStoppedEvent.java": "package net.minecraftforge.event.server; public class ServerStoppedEvent {}",
    "net/minecraftforge/eventbus/api/SubscribeEvent.java": "package net.minecraftforge.eventbus.api; public @interface SubscribeEvent {}",
    "net/minecraftforge/fml/common/Mod.java": """package net.minecraftforge.fml.common; public @interface Mod { String value() default "";
 @interface EventBusSubscriber { String modid() default ""; Bus bus() default Bus.FORGE; enum Bus { FORGE, MOD } } }""",
    "com/yourname/radaraddon/RadarAddonMod.java": """package com.yourname.radaraddon; public class RadarAddonMod { public static final String MOD_ID="radaraddon"; public static final Log LOGGER=new Log();
 public static class Log { public int warns, errors; public void warn(String s,Object... a){warns++;} public void error(String s,Object... a){errors++;} public void info(String s,Object... a){} } }""",
    "com/yourname/radaraddon/vs2/VsAheadConfig.java": "package com.yourname.radaraddon.vs2; public class VsAheadConfig { public static boolean on=true; public static boolean coarsePlace(){return on;} }",
    "com/yourname/radaraddon/world/RiderChunkGate.java": """package com.yourname.radaraddon.world;
public class RiderChunkGate { public static boolean onServerThread(){return true;} public static boolean tooFast(net.minecraft.server.level.ServerPlayer p){return p.fast;} }""",
    "com/yourname/radaraddon/world/PlaceProbe.java": """package com.yourname.radaraddon.world; import java.util.*; import net.minecraft.core.SectionPos; import net.minecraft.server.level.*; import com.yourname.radaraddon.vs2.VsAheadConfig;
public class PlaceProbe {
 static DistanceManager m; static int worst; static boolean threw;
 static ServerPlayer join(int x,int z){ ServerPlayer p=new ServerPlayer(); p.last=SectionPos.of(x,4,z); m.addPlayer(p.last,p); return p; }
 /** What ChunkMap.move does. `stays`: the "into the new chunk" half is not made (a player that vanilla leaves out from now on). */
 static void move(ServerPlayer p,int x,int y,int z,boolean stays){ FastPlayerPlace.moveBegin(p); try { SectionPos old=p.last, now=SectionPos.of(x,y,z);
   if(old.x()!=x||old.y()!=y||old.z()!=z||stays){ p.last=now; m.removePlayer(old,p); if(!stays)m.addPlayer(now,p); } }
  catch(IllegalStateException e){ threw=true; } finally { FastPlayerPlace.moveEnd(); }
  off(p); }
 static void off(ServerPlayer p){ try { int[] at=m.where(p); if(at==null){worst=Math.max(worst,999);return;} worst=Math.max(worst,Math.max(Math.abs(at[0]-p.last.x()),Math.abs(at[1]-p.last.z()))); } catch(IllegalStateException e){ threw=true; } }
 static void fresh(){ FastPlayerPlace.onServerStopped(null); m=new DistanceManager(); worst=0; threw=false; VsAheadConfig.on=true; com.yourname.radaraddon.RadarAddonMod.LOGGER.errors=0; }
 static String at(ServerPlayer p){ try { int[] a=m.where(p); return a==null?"none":a[0]+","+a[1]; } catch(IllegalStateException e){ return "twice"; } }
 public static void main(String[] a){ for(int g=0;g<3;g++){ DistanceManager.guard=g; String G=g==0?"":g==1?"1":"2";
  // FLIGHT: 200 chunks one way, a chunk a move
  fresh(); ServerPlayer p=join(0,0); p.fast=true; int t0=m.told; int ahead=-99;
  for(int i=1;i<=200;i++){ int before=m.told; move(p,i,4,0,false); if(m.told!=before){ int[] w=m.where(p); ahead=w[0]-i; } }
  System.out.println("FLIGHT"+G+" told="+(m.told-t0)+" worst="+worst+" threw="+threw+" ahead="+ahead+" errors="+com.yourname.radaraddon.RadarAddonMod.LOGGER.errors);
  // TURNS: steps of 1 to 3 chunks, the way changing all the time
  fresh(); p=join(0,0); p.fast=true; Random r=new Random(7); int x=0,z=0; t0=m.told;
  for(int i=0;i<3000;i++){ x+=r.nextInt(7)-3; z+=r.nextInt(7)-3; move(p,x,4+(i&3),z,false); }
  System.out.println("TURNS"+G+" told="+(m.told-t0)+" worst="+worst+" threw="+threw);
  // SLOW: slows down and stays in its chunk; the tick's settle puts it where it is
  fresh(); p=join(0,0); p.fast=true; for(int i=1;i<=7;i++)move(p,i,4,0,false); String placed=at(p); p.fast=false; FastPlayerPlace.settle(m); String after=at(p);
  ServerPlayer q=join(50,50); q.fast=true; for(int i=1;i<=7;i++)move(q,50+i,4,50,false); FastPlayerPlace.settle(m);
  System.out.println("SLOW"+G+" placed="+placed+" after="+after+" stillFast="+at(q)+" threw="+threw);
  // SLOWMOVE: slows down and moves on before any settle
  fresh(); p=join(0,0); p.fast=true; for(int i=1;i<=7;i++)move(p,i,4,0,false); p.fast=false; move(p,8,4,0,false);
  System.out.println("SLOWMOVE"+G+" at="+at(p)+" threw="+threw);
  // LEAVE: logs out while placed off its own chunk (vanilla takes it out of its last section, outside any move)
  fresh(); p=join(0,0); p.fast=true; for(int i=1;i<=7;i++)move(p,i,4,0,false); String was=at(p); boolean ok=true; try { m.removePlayer(p.last,p); } catch(IllegalStateException e){ ok=false; }
  System.out.println("LEAVE"+G+" was="+was+" at="+at(p)+" ok="+ok+" left="+m.in.size());
  // SPECTATOR: turns spectator in flight, near where the manager has it: vanilla takes it out and does not put it in again
  fresh(); p=join(0,0); p.fast=true; for(int i=1;i<=7;i++)move(p,i,4,0,false); p.spectator=true; move(p,7,5,0,true);
  System.out.println("SPECTATOR"+G+" at="+at(p)+" threw="+threw+" left="+m.in.size());
  // JUMP: a journey of 100 chunks while fast is told as it is
  fresh(); p=join(0,0); p.fast=true; for(int i=1;i<=7;i++)move(p,i,4,0,false); move(p,107,4,3,false);
  System.out.println("JUMP"+G+" at="+at(p)+" threw="+threw);
  // OFF: the switch off: every move told; what was placed is put back by settle
  fresh(); p=join(0,0); p.fast=true; for(int i=1;i<=7;i++)move(p,i,4,0,false); VsAheadConfig.on=false; FastPlayerPlace.settle(m); String back=at(p); t0=m.told; for(int i=8;i<=27;i++)move(p,i,4,0,false);
  System.out.println("OFF"+G+" back="+back+" told="+(m.told-t0)+" worst="+worst+" threw="+threw);
  // WALK: a player that is not too fast: every call as vanilla made it
  fresh(); p=join(0,0); m.calls.clear(); for(int i=1;i<=5;i++)move(p,i,4,0,false);
  System.out.println("WALK"+G+" calls="+String.join("", m.calls)+" worst="+worst);
  // TWO: a fast and a slow player from the same chunk
  fresh(); p=join(0,0); q=join(0,0); p.fast=true; for(int i=1;i<=30;i++){ move(p,i,4,0,false); move(q,0,4,i,false); }
  System.out.println("TWO"+G+" fast="+at(p)+" slow="+at(q)+" worst="+worst+" threw="+threw);
 } } }""",
}

MUTATIONS = [
    ("vanilla's 'out' is not turned to where the player was put", "\t\tcall(manager, has.section, player, false);\n\t\treturn true;\n\t}\n\n\t/** The manager is asked to put", "\t\treturn false;\n\t}\n\n\t/** The manager is asked to put", "SLOWMOVE"),
    ("the manager's place may be any distance off", "if (far <= REACH) {", "if (far <= 1000) {", "FLIGHT"),
    ("nobody is put back where it is", "\t\tif (back == null) return;\n", "\t\tif (back != null || back == null) return;\n", "SLOW"),
    ("a spectator is placed like anybody", "if (moving == player && !broken && !player.isSpectator() && VsAheadConfig.coarsePlace()", "if (moving == player && !broken && VsAheadConfig.coarsePlace()", "SPECTATOR"),
    ("the switch is not looked at", "!player.isSpectator() && VsAheadConfig.coarsePlace() && RiderChunkGate.tooFast(player)) {", "!player.isSpectator() && RiderChunkGate.tooFast(player)) {", "OFF"),
    ("a player that is not too fast is placed like one that is", "VsAheadConfig.coarsePlace() && RiderChunkGate.tooFast(player)) {", "VsAheadConfig.coarsePlace()) {", "WALK"),
    ("the player is put behind where it goes", "SectionPos.of(at.x() + lx, at.y(), at.z() + lz)", "SectionPos.of(at.x() - lx, at.y(), at.z() - lz)", "FLIGHT"),
    ("a journey is taken for flight", "if (far <= JUMP) {", "if (far <= 100000) {", "JUMP"),
    ("the older guard is not told who is placed elsewhere", "\t\treturn has != null && has.manager == manager;\n\t}\n\n\t/** The manager is asked to take", "\t\treturn false;\n\t}\n\n\t/** The manager is asked to take", "FLIGHT"),
]


def run(place_src):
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
        (t / "src/com/yourname/radaraddon/world/FastPlayerPlace.java").write_text(place_src, encoding="utf-8")
        (t / "src/com/yourname/radaraddon/world/FastPlayerPlaced.java").write_text((SRC / "world/FastPlayerPlaced.java").read_text(encoding="utf-8"), encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-proc:none", "-nowarn", "-d", str(t / "out")] + [str(x) for x in (t / "src").rglob("*.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return "COMPILE " + r.stderr[-3000:]
        r = subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.world.PlaceProbe"], capture_output=True, text=True)
        return r.stdout + ("\nRUN " + r.stderr[-2000:] if r.returncode != 0 else "")


def field(out, line, key):
    for row in out.splitlines():
        if row.startswith(line + " "):
            for part in row.split()[1:]:
                k, _, v = part.partition("=")
                if k == key:
                    return v
    return None


def num(out, line, key, default=10 ** 9):
    v = field(out, line, key)
    try:
        return int(v)
    except (TypeError, ValueError):
        return default


def verdicts(out):
    one = lambda g: verdicts_of(out, g)
    all3 = [one(""), one("1"), one("2")]
    return {k: all(v[k] for v in all3) for k in all3[0]}


def verdicts_of(out, g):
    """With the mod's older guard not there (""), asked before FastPlayerPlace ("1"), asked after ("2")."""
    f = lambda line, key: field(out, line + g, key)
    n = lambda line, key: num(out, line + g, key)
    return {
        # 200 borders: told at most every fifth (out and in: two calls each time), never more than 2 chunks off, 2 ahead when told
        "FLIGHT": 0 < n("FLIGHT", "told") <= 2 * (200 // 5 + 2) and n("FLIGHT", "worst") <= 2 and f("FLIGHT", "threw") == "false" and f("FLIGHT", "ahead") == "2" and f("FLIGHT", "errors") == "0",
        "TURNS": n("TURNS", "worst") <= 2 and f("TURNS", "threw") == "false" and n("TURNS", "told") < 2 * 3000,
        "SLOW": f("SLOW", "placed") == "5,0" and f("SLOW", "after") == "7,0" and f("SLOW", "stillFast") == "55,50" and f("SLOW", "threw") == "false",
        "SLOWMOVE": f("SLOWMOVE", "at") == "8,0" and f("SLOWMOVE", "threw") == "false",
        "LEAVE": f("LEAVE", "was") == "5,0" and f("LEAVE", "at") == "none" and f("LEAVE", "ok") == "true" and f("LEAVE", "left") == "0",
        "SPECTATOR": f("SPECTATOR", "at") == "none" and f("SPECTATOR", "threw") == "false" and f("SPECTATOR", "left") == "0",
        "JUMP": f("JUMP", "at") == "107,3" and f("JUMP", "threw") == "false",
        "OFF": f("OFF", "back") == "7,0" and n("OFF", "told") == 40 and f("OFF", "threw") == "false",
        "WALK": f("WALK", "calls") == "-0,0+1,0-1,0+2,0-2,0+3,0-3,0+4,0-4,0+5,0" and n("WALK", "worst") == 0,
        "TWO": f("TWO", "slow") == "0,30" and n("TWO", "worst") <= 2 and f("TWO", "threw") == "false",
    }


src = (SRC / "world/FastPlayerPlace.java").read_text(encoding="utf-8")
out = run(src)
if out is not None:
    print(out)
    check(not out.startswith("COMPILE") and "\nRUN " not in out, "FastPlayerPlace compiles and runs against the stand-ins")
    v = verdicts(out)
    names = {
        "FLIGHT": "200 chunk borders in flight: the manager is told at most every fifth, is never more than 2 chunks off, and has the player 2 ahead when told",
        "TURNS": "3000 moves of up to 3 chunks any way, the height changing: never more than 2 chunks off, in one chunk only, no call the manager cannot follow",
        "SLOW": "slows down and stays in its chunk: put where it is by the tick's settle; one still fast is left alone",
        "SLOWMOVE": "slows down and moves on: taken out of where it was put, put where it is",
        "LEAVE": "leaves while placed off its own chunk: taken out of where it was put, nothing left behind",
        "SPECTATOR": "turns spectator in flight: taken out, not left in the chunk it was put in",
        "JUMP": "a journey while fast is told as it is (no lead)",
        "OFF": "the switch off: what was placed is put back, and every move is told from then on",
        "WALK": "a player that is not too fast: every call exactly as vanilla made it",
        "TWO": "a fast and a slow player side by side: each in its own right",
    }
    for k, text in names.items():
        check(v.get(k), text)
    if all(v.values()):
        for what, old, new, line in MUTATIONS:
            if src.count(old) != 1:
                check(False, f"mutation '{what}': its place in the source was not found exactly once")
                continue
            mo = run(src.replace(old, new))
            bad = mo is None or mo.startswith("COMPILE") or "\nRUN " in mo or not verdicts(mo).get(line)
            check(bad, f"mutation '{what}' goes unnoticed by {line}")

print(("PASS" if FAIL == 0 else "FAIL"), "vspeed2_place", PASS, "passed,", FAIL, "failed")
sys.exit(1 if FAIL else 0)
