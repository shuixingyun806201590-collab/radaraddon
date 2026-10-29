"""FF-1 (user 10-28): AI fighters of one TAOV team must never pick, gun or launch at each other.

Screenshot: "诺克斯FOX-2战斗机 / 海盗" shot "诺克斯FOX-3战斗机 / 海盗". Root cause: DsNoxesSpar.rivals called any two noxes
variants rivals by blueprint name (FOX2 vs non-FOX2, BVR vs non-BVR, noxes vs noxes2, "-2" pairs), and every pilot gate
reads `rivals || !(IFF friend || same team)`, so the name rule beat the same-team IFF. FighterAirPilot.pickNearestGun even
ranks a rival above every other contact, and the graph path then guns it and fires virtual missiles without re-checking BVR
legality. Second path: DsGunWindow.sharedEnemy adopted a wingman's target without asking whether it is our own friend.

Runs the production DsNoxesSpar + DsGunWindow + AiFeud + AiFeudPair on small world stubs (teams, labels, feuds), then checks
the gates in source. `--base <git rev>` runs the same checks on that revision's DsNoxesSpar / DsGunWindow (expected to FAIL on
the code before FF-1, e.g. 45268d2a).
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
BASE = sys.argv[sys.argv.index("--base") + 1] if "--base" in sys.argv else None


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


def source(rel):
    """Production text of src/main/java/com/yourname/radaraddon/<rel> (from --base rev when given)."""
    if BASE is None:
        return (SRC / rel).read_text(encoding="utf-8")
    path = "src/main/java/com/yourname/radaraddon/" + rel
    return subprocess.run(["git", "-C", str(ROOT), "show", f"{BASE}:{path}"], capture_output=True, text=True,
                          encoding="utf-8", check=True).stdout


def javac():
    home = os.environ.get("JAVA_HOME")
    for cand in ([Path(home) / "bin"] if home else []) + [Path(p).parent for p in filter(None, [shutil.which("javac")])]:
        for exe in ("javac", "javac.exe"):
            if (cand / exe).exists():
                return cand / exe, cand / exe.replace("javac", "java")
    return None, None


STUBS = {
    "javax/annotation/Nullable.java": "package javax.annotation; public @interface Nullable {}",
    "net/minecraft/resources/ResourceLocation.java": "package net.minecraft.resources; public class ResourceLocation {final String s; public ResourceLocation(String s){this.s=s;} public String getPath(){return s;} public String toString(){return s;}}",
    "net/minecraft/resources/ResourceKey.java": "package net.minecraft.resources; public class ResourceKey<T> {final ResourceLocation l; public ResourceKey(String s){l=new ResourceLocation(s);} public ResourceLocation location(){return l;}}",
    "net/minecraft/world/level/Level.java": "package net.minecraft.world.level; public class Level {}",
    "net/minecraft/core/BlockPos.java": "package net.minecraft.core; public class BlockPos {}",
    "net/minecraft/world/phys/AABB.java": "package net.minecraft.world.phys; public class AABB {public double minX,minY,minZ,maxX,maxY,maxZ;}",
    "net/minecraft/world/phys/Vec3.java": "package net.minecraft.world.phys; public class Vec3 {public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}",
    "net/minecraft/nbt/Tag.java": "package net.minecraft.nbt; public interface Tag {byte TAG_STRING=8, TAG_LIST=9, TAG_COMPOUND=10; byte getId(); String getAsString();}",
    "net/minecraft/nbt/CompoundTag.java": "package net.minecraft.nbt; public class CompoundTag implements Tag {public byte getId(){return TAG_COMPOUND;} public String getAsString(){return \"\";} public java.util.Set<String> getAllKeys(){return java.util.Set.of();} public Tag get(String k){return null;}}",
    "net/minecraft/nbt/ListTag.java": "package net.minecraft.nbt; public class ListTag implements Tag {public byte getId(){return TAG_LIST;} public String getAsString(){return \"\";} public int size(){return 0;} public Tag get(int i){return null;}}",
    "net/minecraft/world/level/block/Block.java": "package net.minecraft.world.level.block; public class Block {}",
    "net/minecraft/world/level/block/state/BlockState.java": "package net.minecraft.world.level.block.state; public class BlockState {public net.minecraft.world.level.block.Block getBlock(){return new net.minecraft.world.level.block.Block();}}",
    "net/minecraft/world/level/block/entity/BlockEntity.java": "package net.minecraft.world.level.block.entity; public class BlockEntity {public net.minecraft.world.level.block.state.BlockState getBlockState(){return new net.minecraft.world.level.block.state.BlockState();} public net.minecraft.nbt.CompoundTag saveWithoutMetadata(){return new net.minecraft.nbt.CompoundTag();}}",
    "net/minecraftforge/registries/ForgeRegistries.java": """package net.minecraftforge.registries; public class ForgeRegistries {
 public static final Reg BLOCKS = new Reg(); public static class Reg {public net.minecraft.resources.ResourceLocation getKey(Object o){return null;}}}""",
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {
 public long time; public final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim;
 public final java.util.Set<Long> loaded = new java.util.HashSet<>(); public final java.util.Map<Long,String> names = new java.util.HashMap<>();
 public final java.util.Map<Long,String> team = new java.util.HashMap<>();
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
 public static final Log LOGGER = new Log(); public static class Log {public void info(String f, Object... a){}}}""",
    "com/yourname/radaraddon/debug/DebugProbe.java": "package com.yourname.radaraddon.debug; public final class DebugProbe {public static final boolean ON = false;}",
    # The world: blueprint label per ship id (what DsPolicyStore remembers for /cai-spawned noxes) and its TAOV team.
    "com/yourname/radaraddon/deadlystrike/DsPolicyStore.java": """package com.yourname.radaraddon.deadlystrike; public final class DsPolicyStore {
 public static net.minecraft.server.level.ServerLevel world;
 public static String hostName(long id){return world==null?"":world.names.getOrDefault(id,"");}
 public static String hostSlug(long id){return "";} public static void rememberSchematic(long id,String ns,String n){}}""",
    "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2; public class VS2ReflectionHelper {
 public static Object getLoadedShipById(net.minecraft.world.level.Level l, long id){var s=(net.minecraft.server.level.ServerLevel)l;return s.loaded.contains(id)?new long[]{id}:null;}
 public static Object getShipById(net.minecraft.world.level.Level l, long id){return getLoadedShipById(l,id);}
 public static Object getShipManagingPos(net.minecraft.world.level.Level l, net.minecraft.core.BlockPos p){return null;}
 public static long getShipId(Object s){return s instanceof long[] a?a[0]:0L;}
 public static String getShipSlug(Object s){return "";}
 public static net.minecraft.world.phys.AABB getShipyardAABB(Object s){return null;}
 public static net.minecraft.server.level.ServerLevel resolveShipyardLevel(Object s, net.minecraft.server.level.ServerLevel f){return f;}}""",
    "com/yourname/radaraddon/world/ExistingBlockEntities.java": """package com.yourname.radaraddon.world; public final class ExistingBlockEntities {
 public static void forEachBox(net.minecraft.world.level.Level l,int a,int b,int c,int d,int e,int f,java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> k){}}""",
    "com/yourname/radaraddon/ai/AiInfoName.java": """package com.yourname.radaraddon.ai; public final class AiInfoName {
 public static String of(Object ship){return "";}}""",
    "com/yourname/radaraddon/IffRegistry.java": """package com.yourname.radaraddon; public final class IffRegistry {
 public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return false;}}""",
    # Same shape as the real TaovAllyIff.isSameTeamOrAlly (test_ai_feud checks the order there): self is a friend, a feud pair is not.
    "com/yourname/radaraddon/compat/taov/TaovAllyIff.java": """package com.yourname.radaraddon.compat.taov; public final class TaovAllyIff {
 public static boolean isSameTeamOrAlly(net.minecraft.server.level.ServerLevel l,long a,long b){
  if(a==0L||b==0L)return false; if(a==b)return true; if(com.yourname.radaraddon.ai.AiFeud.active(l,a,b))return false;
  String ta=l.team.getOrDefault(a,""), tb=l.team.getOrDefault(b,""); return !ta.isEmpty()&&ta.equals(tb);}}""",
}

HARNESS = r"""
import com.yourname.radaraddon.ai.*; import com.yourname.radaraddon.deadlystrike.*; import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.compat.taov.TaovAllyIff; import net.minecraft.server.level.ServerLevel; import net.minecraft.world.phys.Vec3;
public class FfHarness {
 static int n, bad; static void check(boolean v,String m){n++;if(!v){bad++;System.out.println("FAIL "+m);}}
 // The gate every pilot path reads (FighterAirPilot pickNearestGun / composedHostile / surfaceLegal, AcmSense.hostile, AiNoseGun, DsGunWindow.ally).
 static boolean hostile(ServerLevel l,long me,long id){return DsNoxesSpar.rivals(l,me,id)||!(IffRegistry.isFriend(l,me,id)||TaovAllyIff.isSameTeamOrAlly(l,me,id));}
 public static void main(String[] a){
  ServerLevel ow=new ServerLevel("minecraft:overworld"); DsPolicyStore.world=ow;
  String[] bp={"noxes","noxes2","noxes-FOX2","noxes-FOX2-2","noxes-FOX3","noxes-FOX3-2"};
  for(int i=0;i<bp.length;i++){long id=i+1; ow.loaded.add(id); ow.names.put(id,bp[i]); ow.team.put(id,"pirate");}
  long fox2=3, fox3=5;
  check(!DsNoxesSpar.rivals(ow,fox2,fox3)&&!DsNoxesSpar.rivals(ow,fox3,fox2),"screenshot: pirate noxes-FOX2 and pirate noxes-FOX3 are not rivals");
  check(!hostile(ow,fox2,fox3)&&!hostile(ow,fox3,fox2),"screenshot: the same-team FOX-2 / FOX-3 pair is not hostile either way (no pick, no gun, no launch)");
  for(int i=1;i<=bp.length;i++)for(int j=1;j<=bp.length;j++)if(i!=j)
   check(!DsNoxesSpar.rivals(ow,i,j)&&!hostile(ow,i,j),"same team "+bp[i-1]+" vs "+bp[j-1]+": not hostile");
  // Real enemies stay enemies.
  for(int i=0;i<bp.length;i++){long id=11+i; ow.loaded.add(id); ow.names.put(id,bp[i]); ow.team.put(id,"navy");}
  for(int i=1;i<=bp.length;i++)for(int j=11;j<11+bp.length;j++)
   check(hostile(ow,i,j)&&hostile(ow,j,i),"other team "+bp[i-1]+" vs navy "+ow.names.get((long)j)+": still hostile");
  ow.loaded.add(40L); check(hostile(ow,fox2,40L),"a teamless hull (player vehicle) is still hostile to a pirate");
  // /radar_ai feud keeps working: only the named pair, both ways, and it ends.
  String[] why=new String[1];
  check(AiFeud.start(ow,fox2,fox3,60,why)!=null,"feud FOX-2 <-> FOX-3 starts");
  check(DsNoxesSpar.rivals(ow,fox2,fox3)&&hostile(ow,fox2,fox3)&&hostile(ow,fox3,fox2),"feud pair is hostile both ways");
  check(!hostile(ow,1,fox3)&&!hostile(ow,fox3,1)&&!hostile(ow,4,fox2),"bystander pirates stay friends with both feud ships");
  // Wingman sharing (DsGunWindow): a pirate near the feud does not take the feud peer as its own enemy.
  long now=ow.getGameTime(); Vec3 me=new Vec3(0,0,0);
  DsGunWindow.publish(fox2,fox3,10,10,100,50,50,now);
  check(DsGunWindow.sharedEnemy(ow,1,me,now)!=fox3,"a wingman's feud target (same team) is not shared to bystander pirate noxes");
  check(DsGunWindow.sharedEnemy(ow,6,me,now)!=fox3,"... nor to bystander pirate noxes-FOX3-2");
  DsGunWindow.publish(fox2,11,10,10,100,50,50,now);
  check(DsGunWindow.sharedEnemy(ow,1,me,now)==11,"a wingman's real enemy (navy) is still shared");
  DsGunWindow.publish(fox2,1,10,10,100,50,50,now);
  check(DsGunWindow.sharedEnemy(ow,1,me,now)!=1,"a wingman's target that is me is never shared back to me");
  AiFeud.clear();
  check(!DsNoxesSpar.rivals(ow,fox2,fox3)&&!hostile(ow,fox2,fox3),"after the feud ends the pair is friends again");
  System.out.println((bad==0?"PASS ":"FAIL ")+(n-bad)+"/"+n+" friendly-fire assertions");
  System.exit(bad==0?0:1);}}
"""


def run_java():
    jc, jv = javac()
    if jc is None:
        check(False, "javac not found (set JAVA_HOME)")
        return
    with tempfile.TemporaryDirectory(prefix="ai-ff-") as t:
        work = Path(t)
        files = []
        for name, body in STUBS.items():
            p = work / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding="utf-8")
            files.append(p)
        for rel in ("deadlystrike/DsNoxesSpar.java", "deadlystrike/DsGunWindow.java"):
            p = work / "com/yourname/radaraddon" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(source(rel), encoding="utf-8")
            files.append(p)
        h = work / "FfHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files += [h, SRC / "ai/AiFeud.java", SRC / "ai/AiFeudPair.java"]
        c = subprocess.run([str(jc), "-encoding", "UTF-8", "-proc:none", "-d", str(work / "out"), *map(str, files)],
                           capture_output=True, text=True)
        if c.returncode != 0:
            check(False, "compile production DsNoxesSpar/DsGunWindow/AiFeud on stubs: " + (c.stderr or c.stdout)[-1200:])
            return
        r = subprocess.run([str(jv), "-cp", str(work / "out"), "FfHarness"], capture_output=True, text=True)
        out = [l for l in (r.stdout + r.stderr).strip().splitlines() if "JAVA_TOOL_OPTIONS" not in l]
        for l in out:
            if l.startswith("FAIL "):
                print("  " + l)
        check(r.returncode == 0, "runtime: " + (out[-1] if out else "no output"))


run_java()

spar = source("deadlystrike/DsNoxesSpar.java")
body = spar[spar.index("public static boolean rivals(ServerLevel sl, long a, long b) {"):]
body = body[:body.index("\n\t}\n")]
check(not re.search(r"\b(label|fox2|bvr|one|two|fox2Two|bvrTwo|named)\(", body) and "AiFeud.active(sl, a, b)" in body,
      "DsNoxesSpar.rivals: hostility only from /radar_ai feud, never from blueprint names")
check("public static boolean rivals(String" not in spar, "no name-pair rival rule left to call")
check("ExistingBlockEntities" in spar and "isLiveMinecraftLevel" not in body,
      "label scan still reads only existing block entities (no chunk loads added)")

gw = source("deadlystrike/DsGunWindow.java")
shared = gw[gw.index("public static long sharedEnemy("):]
shared = shared[:shared.index("\n\t}\n")]
check("ally(sl, me, tgt)" in shared and "tgt == me" in shared,
      "DsGunWindow.sharedEnemy: a wingman's target that is our friend (or us) is not adopted")

fap = (SRC / "ai/FighterAirPilot.java").read_text(encoding="utf-8")
gun = fap[fap.index("private long pickNearestGun("):]
gun = gun[:gun.index("\n\t}\n")]
check("boolean rival = DsNoxesSpar.rivals(sl, myId, id);" in gun
      and "if (!rival && (IffRegistry.isFriend(sl, myId, id)\n\t\t\t\t\t|| TaovAllyIff.isSameTeamOrAlly(sl, myId, id))) {" in gun,
      "pickNearestGun: same team / IFF friends are skipped unless a feud pair (rival)")
mt = (SRC / "ai/AiMissileTargeting.java").read_text(encoding="utf-8")
legal = mt[mt.index("private static boolean isLegalBvr("):]
legal = legal[:legal.index("\n\t}\n")]
check("if (TaovAllyIff.isSameTeamOrAlly(level, myShipId, otherId)) return false;" in legal
      and "self.faction == other.faction" in legal, "BVR legality: same team and same TAOV faction still refused (unchanged)")
acm = (SRC / "ai/acm/AcmSense.java").read_text(encoding="utf-8")
check("return DsNoxesSpar.rivals(sl, myId, id)\n\t\t\t\t|| !(IffRegistry.isFriend(sl, myId, id) || TaovAllyIff.isSameTeamOrAlly(sl, myId, id));" in acm,
      "ACM sense: hostile = feud || not (IFF friend or same team)")

callers = []
for p in SRC.rglob("*.java"):
    t = p.read_text(encoding="utf-8")
    if "DsNoxesSpar.rivals(" in t:
        callers.append(p.relative_to(SRC).as_posix())
check(sorted(callers) == sorted(["ai/FighterAirPilot.java", "ai/AiNoseGun.java", "ai/acm/AcmSense.java",
                                  "deadlystrike/DsContactKind.java", "deadlystrike/DsGunWindow.java", "bench/BenchRunner.java"]),
      "rivals callers are the known pilot gates (a new caller needs review): " + ", ".join(sorted(callers)))
check(not re.search(r"\n\s+(?:static\s+)?(?:final\s+)?(?:class|record|enum|interface)\s", spar + gw),
      "DsNoxesSpar / DsGunWindow keep top-level types only")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} ai_friendly_fire {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
