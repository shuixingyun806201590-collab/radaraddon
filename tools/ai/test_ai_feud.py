"""User 10-25: /radar_ai feud makes chosen AI ships hostile for a while (AiFeud); with no feud every gate is unchanged.

Runs the production AiFeud + AiFeudPair against small world stubs (start / both orders / other dimension / expiry / ship gone /
hull reused by another blueprint / peer / clear / server stop), then checks where the gates consult it.
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


def javac():
    home = os.environ.get("JAVA_HOME")
    for cand in ([Path(home) / "bin"] if home else []) + [Path(p).parent for p in filter(None, [shutil.which("javac")])]:
        for exe in ("javac", "javac.exe"):
            if (cand / exe).exists():
                return cand / exe, cand / exe.replace("javac", "java")
    return None, shutil.which("java")


STUBS = {
    "net/minecraft/resources/ResourceLocation.java": "package net.minecraft.resources; public class ResourceLocation {final String s; public ResourceLocation(String s){this.s=s;} public String toString(){return s;}}",
    "net/minecraft/resources/ResourceKey.java": "package net.minecraft.resources; public class ResourceKey<T> {final ResourceLocation l; public ResourceKey(String s){l=new ResourceLocation(s);} public ResourceLocation location(){return l;}}",
    "net/minecraft/world/level/Level.java": "package net.minecraft.world.level; public class Level {}",
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {
 public long time; public final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim;
 public final java.util.Set<Long> loaded = new java.util.HashSet<>(); public final java.util.Map<Long,String> names = new java.util.HashMap<>();
 public ServerLevel(String d){dim=new net.minecraft.resources.ResourceKey<>(d);}
 public long getGameTime(){return time;} public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension(){return dim;}}""",
    "net/minecraft/server/MinecraftServer.java": """package net.minecraft.server;
public class MinecraftServer {public int tick; public final java.util.List<net.minecraft.server.level.ServerLevel> levels = new java.util.ArrayList<>();
 public int getTickCount(){return tick;}
 public net.minecraft.server.level.ServerLevel getLevel(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> k){for(var l:levels)if(l.dimension()==k)return l;return null;}}""",
    "net/minecraftforge/event/TickEvent.java": """package net.minecraftforge.event;
public class TickEvent {public enum Phase {START, END} public Phase phase = Phase.END;
 public static class ServerTickEvent extends TickEvent {final net.minecraft.server.MinecraftServer s; public ServerTickEvent(net.minecraft.server.MinecraftServer s){this.s=s;} public net.minecraft.server.MinecraftServer getServer(){return s;}}}""",
    "net/minecraftforge/event/server/ServerStoppedEvent.java": "package net.minecraftforge.event.server; public class ServerStoppedEvent {}",
    "net/minecraftforge/eventbus/api/SubscribeEvent.java": "package net.minecraftforge.eventbus.api; public @interface SubscribeEvent {}",
    "net/minecraftforge/fml/common/Mod.java": "package net.minecraftforge.fml.common; public @interface Mod { String value() default \"\"; @interface EventBusSubscriber { String modid() default \"\"; Bus bus() default Bus.FORGE; enum Bus {FORGE, MOD} } }",
    "com/yourname/radaraddon/RadarAddonMod.java": """package com.yourname.radaraddon; public class RadarAddonMod {public static final String MOD_ID="radaraddon";
 public static final Log LOGGER = new Log(); public static class Log {public final java.util.List<String> lines = new java.util.ArrayList<>();
 public void info(String f, Object... a){String s=f;for(Object o:a)s=s.replaceFirst("\\\\{\\\\}", java.util.regex.Matcher.quoteReplacement(String.valueOf(o)));lines.add(s);}}}""",
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys; public final class Vec3 {
 public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 lerp(Vec3 b,double t){return new Vec3(x+(b.x-x)*t,y+(b.y-y)*t,z+(b.z-z)*t);} }""",
    "com/yourname/radaraddon/vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.Vec3;
public class VsPhysics {
 public static java.util.Map<Long,Vec3> positions=new java.util.HashMap<>();
 public static Object loadedShipById(net.minecraft.server.level.ServerLevel level,long id){
     return level.loaded.contains(id) ? new long[]{id} : null; }
 public static Vec3 worldPos(Object ship){return positions.get(((long[])ship)[0]);} }""",
    "com/yourname/radaraddon/ai/distant/CombatRetention.java": """package com.yourname.radaraddon.ai.distant;
public class CombatRetention {public static boolean refresh(net.minecraft.server.level.ServerLevel level,long id){return false;} }""",
    "com/yourname/radaraddon/ai/AiInfoName.java": """package com.yourname.radaraddon.ai; public final class AiInfoName {public static net.minecraft.server.level.ServerLevel world;
 public static String of(Object ship){return world==null||!(ship instanceof long[] a)?"":world.names.getOrDefault(a[0],"");}}""",
}
HARNESS = r"""
import com.yourname.radaraddon.ai.*; import net.minecraft.server.level.ServerLevel; import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.TickEvent;
public class FeudHarness {
 static int n; static void check(boolean v,String m){n++;if(!v)throw new AssertionError(m);}
 static void tick(MinecraftServer s,int ticks,ServerLevel... ls){for(int i=0;i<ticks;i++){s.tick++;for(ServerLevel l:ls)l.time++;AiFeud.onServerTick(new TickEvent.ServerTickEvent(s));}}
 public static void main(String[] a){
  MinecraftServer srv=new MinecraftServer(); ServerLevel ow=new ServerLevel("minecraft:overworld"), nether=new ServerLevel("minecraft:the_nether");
  srv.levels.add(ow); srv.levels.add(nether); AiInfoName.world=ow;
  ow.loaded.add(80L); ow.loaded.add(2L); ow.loaded.add(3L); ow.names.put(80L,"FV-80"); ow.names.put(2L,"noxes2"); ow.names.put(3L,"noxes1");
  check(!AiFeud.active(ow,80,2)&&AiFeud.peer(ow,80)==0,"no feud: nobody is hostile");
  String[] why=new String[1];
  check(AiFeud.start(ow,80,80,60,why)==null,"a ship cannot feud with itself");
  check(AiFeud.start(ow,80,99,60,why)==null&&why[0].contains("99"),"an unloaded ship is refused, named in the reply");
  var positions=com.yourname.radaraddon.vs2.VsPhysics.positions;
  positions.put(80L,new net.minecraft.world.phys.Vec3(-1000,100,30));
  positions.put(2L,new net.minecraft.world.phys.Vec3(3000,900,-50));
  AiFeudPair f=AiFeud.start(ow,80,2,60,why);
  check(f!=null&&f.nameA.equals("FV-80")&&f.nameB.equals("noxes2"),"feud records both live blueprint names");
  check(f.center.x == 1000 && f.center.y == 500 && f.center.z == -10,"duel midpoint includes height and both hulls");
  positions.remove(2L);
  tick(srv,20,ow,nether);
  check(AiFeud.forShip(ow,80).center == f.center,"moving and missing later poses do not move the duel center");
  check(AiFeud.start(nether,80,2,60,why)==null,"another dimension's hull cannot supply a midpoint");
  check(AiFeud.active(ow,80,2)&&AiFeud.active(ow,2,80),"hostile in both orders");
  check(!AiFeud.active(ow,80,3)&&!AiFeud.active(ow,2,3),"bystanders stay friends");
  check(!AiFeud.active(nether,80,2),"only in its own dimension");
  check(AiFeud.peer(ow,80)==2&&AiFeud.peer(ow,2)==80&&AiFeud.peer(ow,3)==0,"peer names the other ship");
  tick(srv,58*20,ow,nether); check(AiFeud.active(ow,80,2),"still on before the time is up");
  tick(srv,21,ow,nether); check(!AiFeud.active(ow,80,2)&&AiFeud.describe(srv).isEmpty(),"expires and is removed");
  check(com.yourname.radaraddon.RadarAddonMod.LOGGER.lines.stream().anyMatch(s->s.contains("AI feud ended (expired)")),"expiry is logged");
  AiFeud.start(ow,80,2,60,why); ow.loaded.remove(2L); tick(srv,40,ow,nether);
  check(AiFeud.describe(srv).size()==1,"a short unload does not end it");
  tick(srv,20,ow,nether); check(AiFeud.describe(srv).isEmpty(),"a ship gone for three checks ends it");
  ow.loaded.add(2L); AiFeud.start(ow,80,2,60,why); ow.names.put(2L,"noxes-FOX2-1"); tick(srv,20,ow,nether);
  check(!AiFeud.active(ow,80,2),"TAOV putting another blueprint on a hull ends it");
  ow.names.put(2L,"noxes2"); AiFeud.start(ow,80,2,60,why); AiFeud.start(ow,80,3,60,why);
  check(AiFeud.peer(ow,80)==3&&AiFeud.describe(srv).size()==2,"newest feud wins the peer; both listed");
  check(AiFeud.forShip(ow,80).b==3 && AiFeud.forShip(ow,80).center==null,"newest duel and nullable-pose fallback");
  AiFeud.start(ow,2,80,30,why); check(AiFeud.describe(srv).size()==2,"restarting a pair replaces it");
  check(AiFeud.clear()==2&&!AiFeud.active(ow,80,3),"clear ends every feud");
  AiFeud.start(ow,80,2,60,why); AiFeud.onStopped(new net.minecraftforge.event.server.ServerStoppedEvent()); check(!AiFeud.active(ow,80,2),"server stop forgets feuds");
  System.out.println("PASS "+n+" feud assertions");}}
"""


def run_java():
    jc, jv = javac()
    if jv is None:
        check(False, "javac not found (set JAVA_HOME)")
        return
    with tempfile.TemporaryDirectory(prefix="ai-feud-") as t:
        work = Path(t)
        files = []
        for name, body in STUBS.items():
            p = work / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding="utf-8")
            files.append(p)
        h = work / "FeudHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files += [h, SRC / "ai/AiFeud.java", SRC / "ai/AiFeudPair.java"]
        compiler = [str(jc)] if jc else [str(jv), "-m", "jdk.compiler/com.sun.tools.javac.Main"]
        c = subprocess.run([*compiler, "-encoding", "UTF-8", "-d", str(work / "out"), *map(str, files)], capture_output=True, text=True)
        if c.returncode != 0:
            check(False, "compile AiFeud: " + (c.stderr or c.stdout)[-800:])
            return
        r = subprocess.run([str(jv), "-cp", str(work / "out"), "FeudHarness"], capture_output=True, text=True)
        out = [l for l in (r.stdout + r.stderr).strip().splitlines() if "JAVA_TOOL_OPTIONS" not in l]
        check(r.returncode == 0, "AiFeud runtime: " + (" | ".join(out[-3:]) if out else "no output"))


run_java()

ally = (SRC / "compat/taov/TaovAllyIff.java").read_text(encoding="utf-8")
body = ally[ally.index("public static boolean isSameTeamOrAlly("):]
body = body[:body.index("\n    }\n")]
check(body.index("if (ownShipId == otherShipId) return true;") < body.index("if (com.yourname.radaraddon.ai.AiFeud.active(level, ownShipId, otherShipId)) return false;")
      < body.index("if (isAlly(level, ownShipId, otherShipId)) return true;"),
      "TaovAllyIff: a feud pair is not 'same team or ally' (every team gate: pick, guns, tail gun, inbound, APS); a ship is still its own friend")
spar = (SRC / "deadlystrike/DsNoxesSpar.java").read_text(encoding="utf-8")
check("if (com.yourname.radaraddon.ai.AiFeud.active(sl, a, b)) return true; // /radar_ai feud" in spar,
      "DsNoxesSpar.rivals: a feud pair counts as rivals (target preference, ACM sense, gun window)")
mt = (SRC / "ai/AiMissileTargeting.java").read_text(encoding="utf-8")
legal = mt[mt.index("private static boolean isLegalBvr("):]
check(legal.index("if (isInPool(otherId)) return false;") < legal.index("if (AiFeud.active(level, myShipId, otherId)) return true;")
      < legal.index("if (self.hasBoard) {"), "BVR legality: a feud enemy passes the IFF / team / TAOV faction checks, never range, jamming or pool")
ace = (SRC / "campaign/AcePilot.java").read_text(encoding="utf-8")
check("long peer = com.yourname.radaraddon.ai.AiFeud.peer(l, sid);" in ace and "DsNoxesSpar.rivals" not in ace
      and "Object rival = rival(l, sid, now);" in ace and "if (fig == null && rival != null) dogfight(l, sid, ship, rival);" in ace,
      "the ace hunts its feud peer (no hard-coded '-2' search); without a feud the nearest player as before")
cmd = (SRC / "ai/AiFeudCommands.java").read_text(encoding="utf-8")
check('Commands.literal("radar_ai")' in cmd and ".requires(s -> s.hasPermission(2))" in cmd and '"near"' in cmd and '"list"' in cmd
      and '"clear"' in cmd and "AiInfoName.of(ship)" in cmd and "isShipInDimension(ship, level)" in cmd,
      "/radar_ai feud <A> <B> [s] | near <bpA> <bpB> [r] [s] | list | clear, OP only, live blueprint names, own dimension")
feud = (SRC / "ai/AiFeud.java").read_text(encoding="utf-8")
tick = feud[feud.index("public static void onServerTick("):]
check("->" not in tick and "::" not in tick and not re.search(r"\n\s+(?:static\s+)?(?:final\s+)?class\s", feud),
      "tick path without lambdas; top-level classes only")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} ai_feud {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
