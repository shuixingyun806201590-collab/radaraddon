"""Production seams for B2: real gun bodies, missile contract, disk queue, action env, reset."""
import json
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
JAVA = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
sys.path.insert(0, str(ROOT / "tools/ai/learning"))

STUBS = {
"net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;
public class Vec3 { public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(double x,double y,double z){return new Vec3(this.x+x,this.y+y,this.z+z);}
 public Vec3 add(Vec3 v){return add(v.x,v.y,v.z);} public Vec3 subtract(Vec3 v){return add(-v.x,-v.y,-v.z);}
 public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);} public double lengthSqr(){return x*x+y*y+z*z;}
 public double length(){return Math.sqrt(lengthSqr());} public Vec3 normalize(){return scale(1/length());}
 public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;} public double distanceTo(Vec3 v){return subtract(v).length();}}
""",
"net/minecraft/world/phys/AABB.java": """package net.minecraft.world.phys; public class AABB {
 public double getXsize(){return 8;} public double getYsize(){return 8;} public double getZsize(){return 8;}
 public AABB inflate(double d){return this;} public boolean contains(Vec3 v){return false;} }""",
"net/minecraft/resources/ResourceLocation.java": "package net.minecraft.resources; public record ResourceLocation(String namespace,String path) {}",
"net/minecraft/sounds/SoundEvent.java": "package net.minecraft.sounds; public class SoundEvent {}",
"net/minecraft/sounds/SoundSource.java": "package net.minecraft.sounds; public enum SoundSource {BLOCKS}",
"net/minecraft/nbt/CompoundTag.java": """package net.minecraft.nbt; import java.util.HashMap;
public class CompoundTag { private final HashMap<String,Long> longs=new HashMap<>();
 public void putLong(String s,long v){longs.put(s,v);} public long getLong(String s){return longs.getOrDefault(s,0L);}
 public void putString(String s,String v){} public String getString(String s){return \"\";}
 public void putInt(String s,int v){} public int getInt(String s){return 0;}
 public void putDouble(String s,double v){} public double getDouble(String s){return 0;}
 public boolean contains(String s){return false;} }""",
"net/minecraft/world/level/Level.java": "package net.minecraft.world.level; public class Level {}",
"net/minecraft/world/entity/Entity.java": """package net.minecraft.world.entity; import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
public class Entity { private static final java.util.concurrent.atomic.AtomicLong SEQ=new java.util.concurrent.atomic.AtomicLong();
 public final java.util.UUID id=new java.util.UUID(1L, SEQ.incrementAndGet()); public Level world; public final CompoundTag data=new CompoundTag();
 public java.util.UUID getUUID(){return id;} public Level level(){return world;}
 public void setPos(double x,double y,double z){} public void setDeltaMovement(double x,double y,double z){}
 public CompoundTag getPersistentData(){return data;} }""",
"net/minecraft/world/entity/LivingEntity.java": "package net.minecraft.world.entity; public class LivingEntity extends Entity { public float getHealth(){return 0;} }",
"net/minecraft/world/entity/EntityType.java": """package net.minecraft.world.entity; import net.minecraft.server.level.ServerLevel;
public class EntityType<T> { public Entity create(ServerLevel l){return new Entity();} }""",
"net/minecraft/world/entity/projectile/Projectile.java": """package net.minecraft.world.entity.projectile;
public class Projectile extends net.minecraft.world.entity.Entity { public void shoot(double x,double y,double z,float speed,float spread){} }""",
"rbasamoyai/createbigcannons/munitions/autocannon/AbstractAutocannonProjectile.java": """package rbasamoyai.createbigcannons.munitions.autocannon;
public class AbstractAutocannonProjectile extends net.minecraft.world.entity.projectile.Projectile {public void setLifetime(int n){} public void setTracer(boolean b){} }""",
"net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level; import net.minecraft.world.entity.Entity; import net.minecraft.sounds.*;
public class ServerLevel extends net.minecraft.world.level.Level {public long tick; public boolean live=true; public int added,attempts,limit=999,sounds; public java.util.Random random=new java.util.Random(1);
 public long getGameTime(){return tick;} public boolean addFreshEntity(Entity e){attempts++; if(added>=limit)return false; added++;return true;}
 public void playSound(Object p,double x,double y,double z,SoundEvent e,SoundSource s,float a,float b){sounds++;} }""",
"net/minecraftforge/registries/TestRegistry.java": """package net.minecraftforge.registries; import net.minecraft.resources.ResourceLocation;
public class TestRegistry<T> { public T value; public T getValue(ResourceLocation id){return value;} }""",
"net/minecraftforge/registries/ForgeRegistries.java": """package net.minecraftforge.registries; import net.minecraft.world.entity.*; import net.minecraft.sounds.*;
public class ForgeRegistries {public static final TestRegistry<EntityType<?>> ENTITY_TYPES=new TestRegistry<>(); public static final TestRegistry<SoundEvent> SOUND_EVENTS=new TestRegistry<>();
static {ENTITY_TYPES.value=new EntityType<>(); SOUND_EVENTS.value=new SoundEvent();} }""",
"com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2; import net.minecraft.world.phys.*; import net.minecraft.server.level.ServerLevel;
public class VS2ReflectionHelper {public static Vec3 own=Vec3.ZERO,nose=new Vec3(1,0,0);
public static boolean isLiveMinecraftLevel(ServerLevel l){return l.live;} public static Vec3 getRawPositionInWorld(Object s){return own;}
public static Vec3 getShipPos(Object s){return own;} public static Vec3 getShipNose(Object s){return nose;}
public static Vec3 getShipForward(Object s){return nose;} public static AABB getShipAABB(Object s){return null;} }""",
"com/yourname/radaraddon/RadarAddonMod.java": "package com.yourname.radaraddon; public class RadarAddonMod { public static final String MOD_ID=\"radaraddon\"; }",
"com/yourname/radaraddon/IffRegistry.java": """package com.yourname.radaraddon; import net.minecraft.server.level.ServerLevel;
public class IffRegistry { public static boolean friend; public static boolean isFriend(ServerLevel l,long a,long b){return friend&&a>0&&b>0&&a!=b;} }""",
"net/minecraftforge/fml/common/Mod.java": """package net.minecraftforge.fml.common; public @interface Mod { String value() default \"\";
 @interface EventBusSubscriber { String modid(); Bus bus() default Bus.FORGE; enum Bus { FORGE, MOD } } }""",
"net/minecraftforge/eventbus/api/SubscribeEvent.java": "package net.minecraftforge.eventbus.api; public @interface SubscribeEvent {}",
"net/minecraft/world/damagesource/DamageSource.java": "package net.minecraft.world.damagesource; public class DamageSource { public net.minecraft.world.entity.Entity getDirectEntity(){return null;} }",
"net/minecraftforge/event/entity/living/LivingDamageEvent.java": """package net.minecraftforge.event.entity.living;
public class LivingDamageEvent { public net.minecraft.world.entity.LivingEntity getEntity(){return null;} public net.minecraft.world.damagesource.DamageSource getSource(){return null;} public float getAmount(){return 0;} }""",
"net/minecraftforge/event/entity/living/LivingDeathEvent.java": """package net.minecraftforge.event.entity.living;
public class LivingDeathEvent { public net.minecraft.world.entity.LivingEntity getEntity(){return null;} public net.minecraft.world.damagesource.DamageSource getSource(){return null;} }""",
}

STUBS.update({
    "com/yourname/radaraddon/compat/taov/TaovAllyIff.java": "package com.yourname.radaraddon.compat.taov;public class TaovAllyIff {public static boolean isSameTeamOrAlly(net.minecraft.server.level.ServerLevel l,long a,long b){return false;}}",
    "com/yourname/radaraddon/deadlystrike/DsNoxesSpar.java": "package com.yourname.radaraddon.deadlystrike;public class DsNoxesSpar {public static boolean rivals(net.minecraft.server.level.ServerLevel l,long a,long b){return false;}}",
    "com/yourname/radaraddon/vs2/VsShipCache.java": "package com.yourname.radaraddon.vs2;public class VsShipCache {public record CachedShip(long id,net.minecraft.world.phys.Vec3 pos){}public static java.util.List<CachedShip> all(net.minecraft.server.level.ServerLevel l){return java.util.List.of();}}",
})

STUBS["com/yourname/radaraddon/deadlystrike/DsMountedGuns.java"] = """package com.yourname.radaraddon.deadlystrike;
public class DsMountedGuns {
 public static int ammunition(net.minecraft.server.level.ServerLevel l,Object s){return 2;}
 public static int fire(net.minecraft.server.level.ServerLevel l,Object s,long host,net.minecraft.world.phys.Vec3 target){
  int count=0;for(int i=0;i<2;i++){var body=new net.minecraft.world.entity.Entity();body.world=l;
  if(l.addFreshEntity(body)){count++;com.yourname.radaraddon.deadlystrike.learn.DsLearnTrace.bind(body.getUUID(),"fixture-physical-gun","NONE");}}return count;
 }
}"""
STUBS["com/yourname/radaraddon/ai/AiGunStock.java"] = "package com.yourname.radaraddon.ai;public class AiGunStock {public static int rounds(net.minecraft.server.level.ServerLevel l,Object s){return com.yourname.radaraddon.deadlystrike.DsMountedGuns.ammunition(l,s);}}"
STUBS["net/minecraft/server/level/ServerPlayer.java"] = "package net.minecraft.server.level;public class ServerPlayer extends net.minecraft.world.entity.Entity {}"
STUBS["com/yourname/radaraddon/compat/taov/TaovAllyIff.java"] = STUBS["com/yourname/radaraddon/compat/taov/TaovAllyIff.java"].replace("public class TaovAllyIff {", "public class TaovAllyIff {public static boolean isFriendlyPlayer(net.minecraft.server.level.ServerLevel l,long h,net.minecraft.server.level.ServerPlayer p){return false;}")

HARNESS = r"""
import com.yourname.radaraddon.ai.AiNoseGun;
import com.yourname.radaraddon.deadlystrike.DsLearnHits;
import com.yourname.radaraddon.deadlystrike.learn.*;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.nio.file.*;
import java.util.*;
public class B2Link {
 static int n;
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);n++;}
 public static void main(String[] args) throws Exception {
  Path dir=Files.createTempDirectory("b2-link");
  try { run(dir); System.out.println("PASS "+n+" B2 production links"); }
  finally { try(var walk=Files.walk(dir)){walk.sorted(Comparator.reverseOrder()).forEach(p->{try{Files.deleteIfExists(p);}catch(Exception ex){}});}}
 }
 static void run(Path dir) throws Exception {
  DsLearnStore.bind(dir,false);
  ServerLevel level=new ServerLevel(); level.tick=1; DsLearnPilot.open(level);
  DsLearnLease lease=DsLearnPilot.attach(level,7,1);
  long shot=DsLearnGuide.reserve(lease,1,DsLearnGuide.IR,9,"fighter-aam",7,200);
  DsLearnContract contract=DsLearnTrace.contract(shot);
  check(contract!=null&&contract.generation>0,"missile reserve keeps shot target provider team and generation");
  check(!DsLearnGuide.support(shot,DsLearnGuide.ARH,9,7,contract.generation,1),"IR does not satisfy radar illumination");
  check(!DsLearnGuide.support(shot,DsLearnGuide.IR,9,8,contract.generation,1),"another team cannot consume the source");
  check(!DsLearnGuide.supported("SARH")&&!DsLearnGuide.supported("LASER"),"unselected seekers stay unsupported");
  check(DsLearnGuide.support(shot,DsLearnGuide.IR,9,7,contract.generation,1),"matching IR source is consumable while the shot is open");
  Entity missile=new Entity(); missile.world=level;
  check(DsLearnGuide.confirm(shot,missile.getUUID()),"admitted missile keeps the reserved id");
  UUID replaced=UUID.randomUUID();
  check(DsLearnGuide.transfer(shot,replaced,1)&&DsLearnTrace.shot(replaced)==shot,"entity replacement keeps the logical shot");
  long failed=DsLearnGuide.reserve(lease,1,DsLearnGuide.GPS,4,"fighter-aam",7,300);
  DsLearnGuide.abandon(failed);
  check(DsLearnTrace.outcome(failed)==DsLearnKind.REJECT&&!DsLearnGuide.support(failed,DsLearnGuide.GPS,4,7,contract.generation,1),
    "rejected admission is not a flying source");
  missile.getPersistentData().putLong(DsLearnGuide.SHOT,shot);
  missile.getPersistentData().putLong("radaraddon_host_ship",7);
  Entity victim=new Entity(); victim.getPersistentData().putLong("radaraddon_host_ship",8);
  DsLearnHits.blast(missile,victim,90,false);
  DsLearnHits.blast(missile,victim,90,true);
  DsLearnPilot.tick(level,1);
  check(DsLearnTrace.outcome(shot)==DsLearnKind.KILL&&DsLearnTrace.of(lease).kills==1,"same-tick damage and death become one kill");
  check(!DsLearnGuide.note(shot,"again",90,true,false,1),"a settled shot does not score again");
  level.tick=2;
  int spawned=new AiNoseGun().fireLearned(lease,level,new Object(),7,new Vec3(100,0,0),Vec3.ZERO,0.96);
  List<UUID> bodies=DsLearnTrace.bodies(level);
  List<Long> guns=new ArrayList<>();
  for(UUID id:bodies){long idShot=DsLearnTrace.shot(id); if(DsLearnGuide.NONE.equals(DsLearnTrace.source(idShot))) guns.add(idShot);}
  check(spawned==2&&guns.size()==2&&!guns.get(0).equals(guns.get(1)),"each admitted cannon round has its own shot");
  check(DsLearnGuide.note(guns.get(0),"bandit",4,false,false,2)&&!DsLearnGuide.note(guns.get(0),"bandit",4,false,false,2),"duplicate damage is not a second hit");
  DsLearnPilot.tick(level,2);
  check(DsLearnTrace.outcome(guns.get(0))==DsLearnKind.HIT&&DsLearnTrace.outcome(guns.get(1))==DsLearnKind.UNKNOWN,"one cannon hit does not claim its sibling");
  long friendly=DsLearnGuide.reserve(lease,2,DsLearnGuide.IR,9,"fighter-aam",7,180);
  Entity mateMissile=new Entity(); mateMissile.world=level;
  DsLearnGuide.confirm(friendly,mateMissile.getUUID());
  mateMissile.getPersistentData().putLong(DsLearnGuide.SHOT,friendly);
  mateMissile.getPersistentData().putLong("radaraddon_host_ship",7);
  Entity mate=new Entity(); mate.getPersistentData().putLong("radaraddon_host_ship",7);
  DsLearnHits.blast(mateMissile,mate,90,true);
  DsLearnPilot.tick(level,2);
  check(DsLearnTrace.outcome(friendly)==DsLearnKind.FRIENDLY&&DsLearnTrace.of(lease).kills==1,"friendly fire is not another kill");
  DsLearnTrace.rtb(lease);
  check(DsLearnTrace.outcome(guns.get(1))==DsLearnKind.UNKNOWN,"returning home does not invent a hit");
  DsLearnPilot.retire(lease,3);
  check(!DsLearnGuide.support(shot,DsLearnGuide.IR,9,7,contract.generation,44),"expired source is not consumed");
  check(DsLearnStore.queued()>=1,"sealing a sortie queues a snapshot without waiting for the disk");
  check(DsLearnStore.drain()==1,"background drain writes one episode file");
  Path saved=null; try(var list=Files.list(dir)){for(Path p:list.toList()) if(p.getFileName().toString().endsWith(".json")) saved=p;}
  String text=Files.readString(saved);
  check(!text.contains("NaN")&&text.contains("fighter-aam")&&text.contains("\"source\":\"IR\""),"disk record keeps the guidance contract");
  DsLearnEpisode loaded=DsLearnLog.load(saved);
  check(loaded.outcome(shot)==DsLearnKind.KILL&&loaded.contract(shot).source.equals("IR")&&loaded.contract(shot).target==9,
    "reload keeps the logical shot and its source");
  long used=Files.size(saved); DsLearnStore.limitForTest(used);
  check(DsLearnStore.offer(loaded)&&DsLearnStore.drain()==0&&DsLearnStore.drops()>0,"disk quota drops instead of growing without bound");
  DsLearnStore.limitForTest(DsLearnStore.MAX_DISK);
  DsLearnEpisode overflow=DsLearnLog.load(saved); boolean accepted=true; for(int i=0;i<33;i++) accepted=DsLearnStore.offer(overflow);
  check(!accepted&&overflow.truncated,"a full memory queue refuses another record");
  Path blocked=dir.resolve("blocked"); Files.writeString(blocked,"x");
  check(!DsLearnLog.writeRaw(blocked.resolve("child.json"),new byte[]{'{','}'}),"a disk failure does not replace a good file");
  Files.writeString(dir.resolve("half.json"),"{");
  check(DsLearnLog.load(dir.resolve("half.json")).truncated,"a partial file is not trainable");
  List<UUID> discarded=new ArrayList<>();
  int cleared=DsGameTrainAdapter.reset(level,discarded::add);
  check(cleared==discarded.size()&&cleared>0&&DsLearnTrace.outcome(guns.get(0))==null,"reset discards only tracked rounds and drops the old sortie");
  DsLearnLease fresh=DsLearnPilot.attach(level,7,5); level.tick=5;
  check(fresh!=null&&new AiNoseGun().fireLearned(fresh,level,new Object(),7,new Vec3(100,0,0),Vec3.ZERO,0.96)==2,"the next sortie can fire after reset");
  check(DsLearnTrace.outcome(shot)==null,"the new sortie does not inherit the previous kill");
  Object other=new Object(); DsLearnPilot.open(other); DsLearnTrace.adopt(other,loaded,shot,UUID.randomUUID(),loaded.sealTick);
  check(DsLearnTrace.contract(shot)!=null&&DsLearnTrace.contract(shot).provider.equals("fighter-aam"),"reloaded identity can be attributed again");
  DsLearnPilot.close(other); DsLearnPilot.close(level);
  DsLearnPilot.open(level); UUID reborn=UUID.randomUUID();
  check(DsLearnTrace.recall(level,shot,reborn,DsLearnGuide.IR,9,"fighter-aam",7,contract.generation,200,1)
    &&DsLearnTrace.shot(reborn)==shot,"a reloaded body keeps the same logical shot");
  DsLearnPilot.close(level);
  DsApproxEnv env=new DsApproxEnv(); env.reset(4);
  DsLearnTransition moved=env.act(DsRuleAction.BREAK_OFF,10);
  check(moved!=null&&!moved.executed&&moved.outcome==DsLearnKind.UNKNOWN&&moved.obs.range==400,"break off changes the next observation and invents no hit");
  DsLearnTransition fired=env.act(DsRuleAction.GUN,11);
  check(fired!=null&&fired.executed&&fired.outcome==DsLearnKind.UNKNOWN&&fired.spawned==0,"a legal approximate gun is not a real hit");
  env.reset(4);
  check(env.observation().range==300,"the next episode does not inherit the previous range");
  DsLearnObs picture=new DsLearnObs(false,false,true,true,true,100,0.5);
  check(!env.step(picture,12,1).executed,"the external observation fixture still does not launch");
  DsTrainBridge bridge=new DsTrainBridge();
  check(bridge.handle("reset 7 1").contains("approx=1"),"bridge reset");
  check(bridge.handle("act 1 10 GUN").contains("executed=true")&&bridge.handle("act 1 11 GUN").startsWith("err"),"action sequence is not consumed by a bad repeat");
  check(bridge.recover(System.nanoTime()+DsTrainBridge.TIMEOUT_NS+1).equals("err timeout"),"a stalled session times out");
  check(bridge.handle("act 2 12 HOLD_FIRE").equals("err no-session"),"timeout closes the session");
  check(bridge.handle("reset 7 1").startsWith("ok")&&bridge.handle("cancel").contains("cancel"),"reset after timeout starts a clean session");
  check(DsGameTrainAdapter.NOT_RUN.contains("not run"),"live combat training is still not run");
 }
}
"""


def source_has(path, needle):
    return needle in (SRC / path).read_text(encoding="utf-8")


def main():
    schema = json.loads((ROOT / "tools/ai/learning/schemas/observation.json").read_text(encoding="utf-8"))
    fields = ",".join(schema["fields"])
    java_fields = (SRC / "deadlystrike/learn/DsLearnSchema.java").read_text(encoding="utf-8")
    if schema["schema"] != 1 or f'"{fields}"' not in java_fields:
        raise SystemExit("observation schema drifted")
    checks = [
        ("ai/AiNoseGun.java", "DsMountedGuns.fire"),
        ("ai/FighterAirPilot.java", "DsFireGate.tryAirRackExact"),
        ("deadlystrike/DsFireGate.java", "DsLearnHits.stamp"),
        ("ai/AiMissileShip.java", "DsFireGate.trySurfaceMissile"),
        ("bread/procedures/CloseMissileexplodeProcedure.java", "DsHurtReceipts.hurtWithSource"),
        ("bread/procedures/FarMissileexplodeProcedure.java", "DsHurtReceipts.hurtWithSource"),
        ("bread/procedures/GroundMissileexplodeProcedure.java", "DsHurtReceipts.hurtWithSource"),
        ("deadlystrike/DsServerTick.java", "DsLearnTrace.recall"),
    ]
    for path, needle in checks:
        if not source_has(path, needle):
            raise SystemExit("missing production call " + path)
    with tempfile.TemporaryDirectory(prefix="ds-b2-link-") as directory:
        work = Path(directory)
        files = []
        for name, content in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
            files.append(path)
        harness = work / "B2Link.java"
        harness.write_text(HARNESS, encoding="utf-8")
        files.append(harness)
        files.append(SRC / "ai/AiNoseGun.java")
        files.append(SRC / "deadlystrike/DsLearnHits.java")
        files.extend(sorted((SRC / "deadlystrike/learn").glob("*.java")))
        subprocess.run([str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), *map(str, files)], check=True)
        subprocess.run([str(JAVA / "java.exe"), "-cp", str(work), "B2Link"], check=True)
        from env_bridge import LearnWorker
        worker = LearnWorker.start(JAVA / "java.exe", work)
        try:
            opened = worker.reset(3)
            acted = worker.act(10, "BREAK_OFF")
            closed = worker.close()
            if not (opened.startswith("ok") and "range=400" in acted and "outcome=UNKNOWN" in acted and closed.startswith("ok")):
                raise SystemExit(opened + " | " + acted + " | " + closed)
        finally:
            worker.stop()
    print("PASS schema and python worker")


if __name__ == "__main__":
    main()
