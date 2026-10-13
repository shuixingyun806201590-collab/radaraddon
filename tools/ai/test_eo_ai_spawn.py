"""Execute real AI fire/state methods with explicit world/registry/optical boundaries.

The optical capture implementation is covered by test_eo_weapons.py. This test
checks its callers: pending capture and failed insertion must not spend a round.
It is not a Minecraft flight or visibility test.
"""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'src/main/java/com/yourname/radaraddon'


def method(text, declaration):
    start = text.index(declaration)
    brace = text.index('{', start)
    depth = 1
    end = brace + 1
    while depth:
        if text[end] == '{':
            depth += 1
        elif text[end] == '}':
            depth -= 1
        end += 1
    return text[start:end]


BOUNDARIES = r'''
import java.util.*;
record BlockPos(int getX,int getY,int getZ) {}
record ResourceLocation(String value) {}
class Vec3 {
 final double x,y,z; static final Vec3 ZERO=new Vec3(0,0,0);
 Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 Vec3 add(Vec3 v){return new Vec3(x+v.x,y+v.y,z+v.z);} Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
 Vec3 subtract(Vec3 v){return new Vec3(x-v.x,y-v.y,z-v.z);} Vec3 scale(double n){return new Vec3(x*n,y*n,z*n);}
 double length(){return Math.sqrt(x*x+y*y+z*z);} Vec3 normalize(){return scale(1/length());}
}
class AABB {} class BlockState {}
class CompoundTag {
 final Map<String,Object> values=new HashMap<>();
 void putBoolean(String k,boolean v){values.put(k,v);} void putLong(String k,long v){values.put(k,v);}
 void putInt(String k,int v){values.put(k,v);} void putFloat(String k,float v){values.put(k,v);}
 void putDouble(String k,double v){values.put(k,v);} void putString(String k,String v){values.put(k,v);}
}
class Entity {
 final CompoundTag nbt=new CompoundTag(); final boolean agm; boolean bound; Vec3 pos,velocity;
 Entity(boolean agm){this.agm=agm;} void setPos(Vec3 p){pos=p;} void setDeltaMovement(Vec3 v){velocity=v;}
 CompoundTag getPersistentData(){return nbt;}
}
class Level {boolean isClientSide;}
class ServerLevel extends Level {
 boolean accepts=true; int attempts,born;
 boolean addFreshEntity(Entity e){if(e.agm&&!e.bound)throw new AssertionError("AGM exposed to Join before contract bind");attempts++;if(accepts)born++;return accepts;}
}
class EntityType<T> {
 final boolean agm; static int created; EntityType(boolean agm){this.agm=agm;}
 Entity create(ServerLevel l){created++;return new Entity(agm);}
}
class Registry {boolean missing;int calls;EntityType<?> getValue(ResourceLocation id){calls++;return missing?null:new EntityType<>(id.value().contains("agm"));}}
class ForgeRegistries {static final Registry ENTITY_TYPES=new Registry();}
class WeaponLaunchContext {}
class OpticalAiLaunches {
 static boolean ready;static int requests,consumed;static Vec3 axis;
 static WeaponLaunchContext request(ServerLevel l,BlockPos p,Vec3 origin,Vec3 direction,long target){requests++;axis=direction;return ready?new WeaponLaunchContext():null;}
 static void consumed(ServerLevel l,BlockPos p){consumed++;}
}
class OpticalWeaponService {
 static boolean valid=true; static int bindings;
 static boolean bindObservedAgm(Entity e,WeaponLaunchContext c){bindings++;if(!valid)return false;e.bound=true;return true;}
}
class VS2ReflectionHelper {
 static Vec3 nose=new Vec3(1,0,0);static Object getShipManagingPos(ServerLevel l,BlockPos p){return new Object();}
 static Vec3 getShipNose(Object s){return nose;}static Vec3 getShipForward(Object s){return nose;}
 static Object getShipById(ServerLevel l,long id){return new Object();}static AABB getShipAABB(Object s){return null;}
}
class VsShipCache {static Vec3 getRadarWorldPos(ServerLevel l,BlockPos p){return Vec3.ZERO;}}
class BvrShotWindow {
 static boolean noseOn(Vec3 own,Vec3 nose,Vec3 target){return true;}
 static Vec3 launchDir(Vec3 own,Vec3 target){return target.subtract(own).normalize();}
 static void lookAlong(Entity e,Vec3 direction){}
}
class AiMissilePath {static boolean clear(ServerLevel l,Vec3 a,Vec3 b){return true;}}
class DsFireGate {static boolean tryAirRack(ServerLevel l,BlockPos p,long target,boolean close){return false;}}
class BvrAirShot {
 static final ResourceLocation AGM=new ResourceLocation("agm_1tanshe"),FAR=new ResourceLocation("far");static boolean air;
 static boolean airTarget(double a,double b,AABB box){return air;}
 static ResourceLocation entityId(boolean isAir,double range){return isAir?FAR:AGM;}
 static String guidance(ResourceLocation id){return "legacy";}static AamKind seeker(ResourceLocation id){return new AamKind();}
 static float he(ResourceLocation id){return 20;}
}
class AamKind {boolean isAam(){return false;}void tag(Entity e){}}
enum AiMissileKind {
 AGM2,FAR2;int id(){return ordinal();}ResourceLocation entityId(){return this==AGM2?BvrAirShot.AGM:BvrAirShot.FAR;}
 String guidanceTag(){return "legacy";}void stampSeeker(Entity e){}
}
class TaovHeBlast {static final String NBT_AI_HE="he";}
record RackLaunchSpawn(Vec3 pos,Vec3 dir) {}
class RackVsLaunch {
 static void stampShipVelocityBeforeSpawn(Entity e,ServerLevel l,BlockPos p){}
 static RackLaunchSpawn resolveVls(ServerLevel l,double x,double y,double z){return new RackLaunchSpawn(Vec3.ZERO,new Vec3(0,1,0));}
 static Vec3 seekerBoresight(ServerLevel l,double x,double y,double z){return new Vec3(0,0,-1);}
}
class VlsFlight {static void leaveTube(Entity e,RackLaunchSpawn launch){}}
class RadarRegistry {static void unregisterTracking(ServerLevel l,BlockPos p){}}
class FighterAirPilot {static final double MISSILE_MIN=10,MISSILE_MAX=1000;}
enum BvrAirPhase {FIRE,WARM}
class BvrRadarShot {int coolTicks=40;}
'''

BVR_FIXTURE = r'''
class BvrAirPilot {
 double tx=0,ty=0,tz=100;long targetShipId=8;int stableTicks,roundsLeft=4,shotCount,dryTicks,noseDownTicks,coolNeed,cools,warmLeft,tailLeft;
 boolean shiftOn,tailExtend,laneBlocked,jammed;BvrAirPhase phase=BvrAirPhase.FIRE;BvrRadarShot gate=new BvrRadarShot();
 Vec3 origin(ServerLevel l,BlockPos p){return Vec3.ZERO;}boolean lockStillGood(ServerLevel l,BlockPos p,long id){return true;}
 double horizToTarget(ServerLevel l,BlockPos p){return 100;}boolean noseOn(ServerLevel l,BlockPos p){return true;}
 void abort(ServerLevel l,BlockPos p,boolean flag){}void pulseLock(ServerLevel l,BlockPos p,long id,boolean flag){}
 void refreshChaff(ServerLevel l,BlockPos p){}void fireChaff(ServerLevel l){}void enterCool(ServerLevel l,BlockPos p,long id){cools++;}
 void step(ServerLevel l,BlockPos p){tickFire(l,p,1);}
 boolean fire(ServerLevel l,BlockPos p){return fireShot(l,p);}
 __METHODS__
}
'''

BLOCK_FIXTURE = r'''
class AIMissileBlockEntity {
 static final int SCAN_INTERVAL=20,SALVO_GAP=4;boolean powered=true,vls,seaSkimming;int tickCounter,state=3,fireIndex,salvoSize=2,salvoGap,lockTimer,cooldownLeft,cooldownTicks=1200;
 long targetShipId=8;float hePower=20;final BlockPos worldPosition=new BlockPos(1,2,3);AiMissileKind selected=AiMissileKind.AGM2;
 AiMissileKind kind(){return selected;}Vec3 targetWorldPos(ServerLevel l){return new Vec3(0,0,100);}
 void pulseLock(ServerLevel l,boolean active){}void markAndSync(ServerLevel l){}void setChanged(){}
 void beginLockIfFound(ServerLevel l){targetShipId=8;state=1;lockTimer=60;}boolean lockStillGood(ServerLevel l){return true;}
 boolean fire(ServerLevel l){return fireOne(l);}
 __METHODS__
}
'''

HARNESS = r'''
public class EoAiSpawnChecks {
 static int count;static final BlockPos POS=new BlockPos(1,2,3);
 static void check(boolean result,String message){if(!result)throw new AssertionError(message);count++;}
 static void reset(){OpticalAiLaunches.ready=false;OpticalAiLaunches.requests=0;OpticalAiLaunches.consumed=0;OpticalWeaponService.valid=true;OpticalWeaponService.bindings=0;EntityType.created=0;BvrAirShot.air=false;ForgeRegistries.ENTITY_TYPES.missing=false;ForgeRegistries.ENTITY_TYPES.calls=0;}
 public static void main(String[] args){
  reset();ServerLevel l=new ServerLevel();BvrAirPilot bvr=new BvrAirPilot();
  bvr.step(l,POS);check(EntityType.created==0&&l.attempts==0,"BVR pending acquisition does not create missile");
  check(bvr.roundsLeft==4&&bvr.shotCount==0&&bvr.cools==0,"BVR pending acquisition preserves magazine and cooldown");
  check(OpticalAiLaunches.axis==VS2ReflectionHelper.nose,"BVR capture uses physical nose, not target vector");
  OpticalAiLaunches.ready=true;OpticalWeaponService.valid=false;bvr.step(l,POS);
  check(l.attempts==0&&bvr.roundsLeft==4,"BVR failed final LOS validation never inserts or spends");
  OpticalWeaponService.valid=true;l.accepts=false;bvr.step(l,POS);
  check(l.attempts==1&&l.born==0&&bvr.roundsLeft==4&&bvr.cools==0&&OpticalAiLaunches.consumed==0,"BVR failed insertion preserves pending permit and magazine");
  l.accepts=true;bvr.step(l,POS);check(l.born==1&&bvr.roundsLeft==3&&bvr.shotCount==1&&bvr.cools==1&&OpticalAiLaunches.consumed==1,"BVR successful birth counts exactly once");
  reset();BvrAirShot.air=true;l=new ServerLevel();check(new BvrAirPilot().fire(l,POS)&&OpticalAiLaunches.requests==0,"existing air-to-air launch does not require imaging");
  reset();l=new ServerLevel();AIMissileBlockEntity be=new AIMissileBlockEntity();
  AIMissileBlockEntity.tick(l,POS,new BlockState(),be);check(EntityType.created==0&&l.attempts==0&&be.fireIndex==0&&be.state==3&&be.cooldownLeft==0,"block pending acquisition preserves salvo and cooldown");
  check(OpticalAiLaunches.axis==VS2ReflectionHelper.nose,"block capture uses ship nose, not target vector");
  OpticalAiLaunches.ready=true;OpticalWeaponService.valid=false;AIMissileBlockEntity.tick(l,POS,new BlockState(),be);
  check(l.attempts==0&&be.fireIndex==0,"block final optical validation can reject without consumption");
  OpticalWeaponService.valid=true;l.accepts=false;AIMissileBlockEntity.tick(l,POS,new BlockState(),be);
  check(l.born==0&&be.fireIndex==0&&be.state==3&&be.cooldownLeft==0,"block failed insertion does not advance salvo or cooldown");
  l.accepts=true;AIMissileBlockEntity.tick(l,POS,new BlockState(),be);
  check(l.born==1&&be.fireIndex==1&&be.state==3&&be.salvoGap==4,"block actual birth consumes one salvo slot");
  be.salvoGap=0;AIMissileBlockEntity.tick(l,POS,new BlockState(),be);
  check(l.born==2&&be.state==4&&be.cooldownLeft==1200,"block completes cooldown only after actual full salvo");
  reset();l=new ServerLevel();be=new AIMissileBlockEntity();be.forceTestFire(l);
  check(l.born==0&&be.state==1&&be.cooldownLeft==0,"test-fire button cannot bypass imaging or consume cooldown");
  be.vls=true;check(!be.fire(l)&&OpticalAiLaunches.axis.y==1,"vertical AGM capture uses physical tube axis");
  reset();ForgeRegistries.ENTITY_TYPES.missing=true;be=new AIMissileBlockEntity();be.selected=AiMissileKind.FAR2;
  check(!be.fire(new ServerLevel())&&ForgeRegistries.ENTITY_TYPES.calls==1,"missing other type cannot silently spawn an AGM");
  reset();be=new AIMissileBlockEntity();be.selected=AiMissileKind.FAR2;
  check(be.fire(new ServerLevel())&&OpticalAiLaunches.requests==0,"other block missile kind keeps existing guidance");
  System.out.println("EO AI spawn/state methods: "+count+" checks passed");
 }
}
'''


def main():
    bvr = (SOURCE / 'ai/BvrAirPilot.java').read_text(encoding='utf-8')
    block = (SOURCE / 'block/entity/AIMissileBlockEntity.java').read_text(encoding='utf-8')
    bvr_methods = '\n'.join(method(bvr, decl) for decl in ('private boolean fireShot(', 'private void tickFire('))
    block_methods = '\n'.join(method(block, decl) for decl in (
        'private boolean fireOne(', 'private Vec3 opticalAxis(', 'private void finishSalvo(',
        'private void abortLock(', 'public void forceTestFire(', 'public static void tick('))
    text = BOUNDARIES + BVR_FIXTURE.replace('__METHODS__', bvr_methods) + BLOCK_FIXTURE.replace('__METHODS__', block_methods) + HARNESS
    javac = shutil.which('javac') or r'C:\Program Files\BellSoft\LibericaJDK-17\bin\javac.exe'
    java = str(Path(javac).with_name('java.exe' if javac.endswith('.exe') else 'java'))
    with tempfile.TemporaryDirectory(prefix='eo-ai-spawn-') as directory:
        out = Path(directory)
        source = out / 'EoAiSpawnChecks.java'
        source.write_text(text, encoding='utf-8')
        skim = out / 'com/yourname/radaraddon/guidance/AgmSeaSkim.java'
        skim.parent.mkdir(parents=True)
        skim.write_text('package com.yourname.radaraddon.guidance; public class AgmSeaSkim { public static void stamp(Object missile,Object level){} }',encoding='utf-8')
        subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(out/'classes'), str(source),str(skim)], check=True)
        subprocess.run([java, '-cp', str(out/'classes'), 'EoAiSpawnChecks'], check=True)


if __name__ == '__main__':
    main()
