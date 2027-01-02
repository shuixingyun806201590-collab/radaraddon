"""Execute the actual IR entry and kind-3 command consumer with observed boundaries.

World scanning is tested separately. Here the service boundary records the
current target identity and can change eligibility between consecutive ticks.
The original seeker store, steering entry and command code are never rewritten.
"""
from pathlib import Path
import subprocess
import tempfile

from test_munition_runtime import STUBS as STORAGE
from fixtures.ai_ir_support import SOURCES as CM_BOUNDARIES

P = 'com/yourname/radaraddon/'
REAL = ['guidance/ir/IrSeekerFlight.java', 'guidance/ir/IrSeekerStore.java', 'guidance/ir/IrSeekerState.java',
        'guidance/ir/IrHeatSource.java', 'guidance/ir/IrSeekerStep.java', 'guidance/ir/IrSeekerSpec.java', 'guidance/ir/IrCue.java',
        'munition/runtime/CloseMissileCommand.java', 'flight/FlightGuidance.java', 'flight/FlightCommand.java',
        'flight/MunitionState.java', 'heliircm/HeliIrcmMath.java', 'guidance/ProportionalNav.java',
        'guidance/ProportionalNavCmd.java', 'guidance/SeekerGLimit.java']
REAL += ['flight/' + name + '.java' for name in ('MunitionProfile', 'ControlSurfaceProfile', 'FlightMassCenters', 'FlightAssemblyInput',
         'FlightAssemblyModule', 'FlightAssemblyEngine', 'EnvironmentSnapshot', 'FlightStepResult', 'FlightScratch',
         'FlightKernelWork', 'FlightKernel', 'FlightSeal', 'FlightSample', 'FlightWrite')]
REAL += ['guidance/ir/AiIrGuidance.java', 'guidance/ir/IrSignature.java', 'guidance/aam/DecoySim.java']

STUBS = {p: STORAGE[p] for p in ('net/minecraft/nbt/Tag.java', 'net/minecraft/nbt/CompoundTag.java', 'net/minecraft/nbt/ListTag.java')}
STUBS.update({
P+'guidance/ir/IrFlightDiagnostics.java': 'package com.yourname.radaraddon.guidance.ir;public class IrFlightDiagnostics {public static void sample(net.minecraft.world.entity.Entity e,IrSeekerState s,net.minecraft.world.phys.Vec3 v){}}',
'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 {public static final Vec3 ZERO=new Vec3(0,0,0);public final double x,y,z;public Vec3(double a,double b,double c){x=a;y=b;z=c;}
public Vec3 add(Vec3 v){return add(v.x,v.y,v.z);}public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
public Vec3 subtract(Vec3 v){return new Vec3(x-v.x,y-v.y,z-v.z);}public Vec3 scale(double f){return new Vec3(x*f,y*f,z*f);}
public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;}public Vec3 cross(Vec3 v){return new Vec3(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x);}
public double lengthSqr(){return dot(this);}public double length(){return Math.sqrt(lengthSqr());}public Vec3 normalize(){double n=length();return n<1e-12?ZERO:scale(1/n);}
public double distanceTo(Vec3 v){return subtract(v).length();}public double distanceToSqr(Vec3 v){return subtract(v).lengthSqr();}
public boolean equals(Object o){return o instanceof Vec3 v&&x==v.x&&y==v.y&&z==v.z;}public int hashCode(){return java.util.Objects.hash(x,y,z);}
public String toString(){return x+","+y+","+z;} }''',
'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys;
public class AABB {public final double minX,minY,minZ,maxX,maxY,maxZ;public AABB(double a,double b,double c,double x,double y,double z){minX=a;minY=b;minZ=c;maxX=x;maxY=y;maxZ=z;}
public static AABB ofSize(Vec3 v,double x,double y,double z){return new AABB(v.x-x/2,v.y-y/2,v.z-z/2,v.x+x/2,v.y+y/2,v.z+z/2);} }''',
'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;public class Level {public boolean client,live=true;public boolean isClientSide(){return client;}}''',
'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {public long time=100;public int clockReads;public String dimension="overworld";
public long getGameTime(){if(!live)throw new AssertionError("fake clock read");clockReads++;return time;}public net.minecraft.world.entity.Entity getEntity(java.util.UUID id){return null;} }''',
'net/minecraft/world/entity/Entity.java': '''package net.minecraft.world.entity;
import net.minecraft.world.phys.*;import net.minecraft.nbt.CompoundTag;
public class Entity {public int tickCount=20;public java.util.UUID id=new java.util.UUID(0,2);public net.minecraft.world.level.Level world;public boolean removed;
public Vec3 pos=new Vec3(0,-100,0),velocity=new Vec3(0,0,1),published;public int publications;private final CompoundTag data=new CompoundTag();
public Entity(net.minecraft.world.level.Level l){world=l;}public net.minecraft.world.level.Level level(){return world;}public CompoundTag getPersistentData(){return data;}
public java.util.UUID getUUID(){return id;}public Vec3 position(){return pos;}public Vec3 getDeltaMovement(){return velocity;}public boolean isAlive(){return !removed;}
public boolean isRemoved(){return removed;}public void discard(){removed=true;}public float getBbHeight(){return 1;}public AABB getBoundingBox(){return AABB.ofSize(pos,1,1,1);}
public void setPos(double x,double y,double z){pos=new Vec3(x,y,z);} }''',
P+'AamDropSafe.java': '''package com.yourname.radaraddon;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
public class AamDropSafe {public static boolean inFreefall(Entity e){return e!=null&&e.getPersistentData().getBoolean("freefall");}public static boolean isDud(Entity e){return e!=null&&e.getPersistentData().getBoolean("dud");}
public static boolean isDropTagged(Entity e){return e!=null&&e.getPersistentData().getBoolean("drop");}public static void becomeDud(Entity e){e.getPersistentData().putBoolean("dud",true);}public static Vec3 getLaunchDir(Entity e){return new Vec3(0,0,1);} }''',
P+'BreadMissileVsSafety.java': '''package com.yourname.radaraddon;public class BreadMissileVsSafety {public static long launchShipId(net.minecraft.world.entity.Entity e){return e.getPersistentData().getLong("launch");}public static void rememberLaunchContext(net.minecraft.world.entity.Entity e){}public static boolean fuzeTargetOk(net.minecraft.world.entity.Entity e,long id){return true;}}''',
P+'IffRegistry.java': '''package com.yourname.radaraddon;public class IffRegistry {public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return false;}}''',
P+'MissileFlightProfile.java': 'package com.yourname.radaraddon;public class MissileFlightProfile {}',
P+'MissileFlightProfiles.java': 'package com.yourname.radaraddon;public class MissileFlightProfiles {public static MissileFlightProfile forEntity(net.minecraft.world.entity.Entity e){return new MissileFlightProfile();}public static MissileFlightProfile ordinanceHigh(){return new MissileFlightProfile();}public static MissileFlightProfile ordinanceSam(){return new MissileFlightProfile();}}',
P+'MissileDynamics.java': 'package com.yourname.radaraddon;public class MissileDynamics {public static double availableG(net.minecraft.world.entity.Entity e,MissileFlightProfile p,double s,boolean t,boolean a){return 20;}}',
P+'MissileGuidanceSystem.java': '''package com.yourname.radaraddon;
import net.minecraft.world.phys.Vec3;import net.minecraft.world.entity.Entity;import net.minecraft.server.level.ServerLevel;
public class MissileGuidanceSystem {public static int observes,explosions;public static Vec3 lastAim;
public static Vec3 computeInterceptPoint(Vec3 p,double speed,Vec3 aim,Vec3 velocity){lastAim=aim;return aim;}
public static void explodeNow(Entity e,ServerLevel l){explosions++;e.discard();}
public static void refreshLogicalSeeker(ServerLevel l,Entity e){observes++;com.yourname.radaraddon.guidance.ir.IrSeekerFlight.tick(l,e);} }''',
P+'flight/MunitionKinematics.java': 'package com.yourname.radaraddon.flight;public class MunitionKinematics {public static net.minecraft.world.phys.Vec3 worldPos(net.minecraft.world.entity.Entity e){return e.position();}public static net.minecraft.world.phys.Vec3 worldDelta(net.minecraft.world.entity.Entity e){return e.getDeltaMovement();}}',
P+'flight/MissileTuning.java': 'package com.yourname.radaraddon.flight;public class MissileTuning {public static MissileTuning get(net.minecraft.world.entity.Entity e){return new MissileTuning();}public double speed(){return 1;}}',
P+'flight/FlightPublisher.java': '''package com.yourname.radaraddon.flight;
import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;import com.yourname.radaraddon.munition.runtime.*;
public class FlightPublisher {public static int advances;public static void applyPending(Entity e){advances++;}
public static boolean steer(Entity e,Vec3 desired,com.yourname.radaraddon.MissileFlightProfile f,boolean t,double d){e.published=desired;e.publications++;if(CloseMissileCommand.owns(e))CloseMissileCommand.offer(e,desired);return true;}
public static void hold(Entity e){e.published=null;if(CloseMissileCommand.owns(e))CloseMissileCommand.offer(e,null);} }''',
P+'guidance/MissileSeekerRuntime.java': 'package com.yourname.radaraddon.guidance;public class MissileSeekerRuntime {public static final double TERMINAL_RANGE=600;}',
P+'guidance/ProportionalNavCmd.java': 'package com.yourname.radaraddon.guidance;public record ProportionalNavCmd(net.minecraft.world.phys.Vec3 desiredDir) {}',
P+'guidance/ProportionalNav.java': '''package com.yourname.radaraddon.guidance;import net.minecraft.world.phys.Vec3;
public class ProportionalNav {public static int calls;public static Vec3 lastAim;public static ProportionalNavCmd compute(Vec3 p,Vec3 v,Vec3 a,Vec3 av,Vec3 previous,boolean grounded,Vec3 intercept){calls++;lastAim=a;return new ProportionalNavCmd(a.subtract(p).normalize());}}''',
P+'guidance/SeekerGLimit.java': '''package com.yourname.radaraddon.guidance;public class SeekerGLimit {public static int clamps;
public static boolean isAi(net.minecraft.world.entity.Entity e){return false;}public static boolean saturated(ProportionalNavCmd c,double g){return false;}
public static ProportionalNavCmd clamp(ProportionalNavCmd c,double s,double g){clamps++;return c;} }''',
P+'guidance/SeekerBrain.java': 'package com.yourname.radaraddon.guidance;public class SeekerBrain {public static void markG(net.minecraft.world.entity.Entity e,boolean s){}}',
P+'guidance/aam/AamKind.java': '''package com.yourname.radaraddon.guidance.aam;public enum AamKind {IR_FOX2,AA_IR_RADAR,NONE,VLS_SAM,SARH_FOX1,ARH_FOX3_MED,ARH_FOX3_FAR;
public static AamKind fromEntity(net.minecraft.world.entity.Entity e){return e.getPersistentData().getBoolean("not_ir")?NONE:e.getPersistentData().getBoolean("dual")?AA_IR_RADAR:IR_FOX2;} }''',
P+'guidance/aam/AamSeekerLogic.java': 'package com.yourname.radaraddon.guidance.aam;public class AamSeekerLogic {public static boolean isStillIlluminated(net.minecraft.server.level.ServerLevel l,long id){return true;}}',
P+'guidance/aam/IrShotTrace.java': 'package com.yourname.radaraddon.guidance.aam;public class IrShotTrace {public static void noteEntity(net.minecraft.world.entity.Entity e,String a,String b){}}',
P+'eo/OpticalWeaponService.java': 'package com.yourname.radaraddon.eo;public class OpticalWeaponService {public static boolean owns(net.minecraft.world.entity.Entity e){return e!=null&&e.getPersistentData().getBoolean("optical");}}',
P+'guidance/ir/IrScanBudget.java': 'package com.yourname.radaraddon.guidance.ir;public class IrScanBudget {public static boolean due(long n,java.util.UUID id,int period){return true;}public static boolean tryAcquire(net.minecraft.server.level.ServerLevel l){return true;}}',
P+'guidance/ir/IrSceneScan.java': '''package com.yourname.radaraddon.guidance.ir;
public class IrSceneScan {public static int scans;public static java.util.List<IrHeatSource> scan(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 p,net.minecraft.world.phys.Vec3 a,double h,IrSeekerSpec s){scans++;return java.util.List.of();}}''',
P+'guidance/ir/IrSeekerLogic.java': '''package com.yourname.radaraddon.guidance.ir;import net.minecraft.world.phys.Vec3;
public class IrSeekerLogic {public static IrSeekerStep next;public static void cue(IrSeekerState s,IrSeekerSpec spec,Vec3 p,Vec3 body,Vec3 cue){s.axis=body;}
public static void searchCue(IrSeekerState s,IrSeekerSpec spec,Vec3 p,Vec3 body,Vec3 point){cue(s,spec,p,body,point);s.locked=false;}
public static IrSeekerStep step(IrSeekerState s,IrSeekerSpec spec,Vec3 p,Vec3 b,java.util.List<IrHeatSource> h,int dt,Vec3 mid){
if(next!=null){s.locked=next.outcome==IrSeekerStep.TRACK||next.outcome==IrSeekerStep.MEMORY;if(next.primary!=null)s.key=next.primary.key;return next;}
return new IrSeekerStep(s.outcome,s.aimDir,s.aimRange,s.aimVel,null);}
public static Vec3 rotateToward(Vec3 a,Vec3 b,double d){return b;}public static double angleDeg(Vec3 a,Vec3 b){return 0;} }''',
P+'vs2/VS2ReflectionHelper.java': 'package com.yourname.radaraddon.vs2;public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(net.minecraft.world.level.Level l){return l!=null&&l.live;}}',
P+'vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;public class VsPhysics {public static boolean isLiveLevel(net.minecraft.server.level.ServerLevel l){return l!=null&&l.live;}public static Object shipById(net.minecraft.server.level.ServerLevel l,long id){return null;}public static net.minecraft.world.phys.Vec3 worldPos(Object s){return null;}public static net.minecraft.world.phys.AABB worldBounds(Object s){return null;}}''',
P+'vs2/VsShipCache.java': '''package com.yourname.radaraddon.vs2;import net.minecraft.world.phys.Vec3;
public class VsShipCache {public record Ship(Vec3 pos,Vec3 vel){}public static java.util.Optional<Ship> get(net.minecraft.server.level.ServerLevel l,long id){return java.util.Optional.of(new Ship(new Vec3(0,-100,100),Vec3.ZERO));}}''',
P+'vs2/ShipAimContact.java': '''package com.yourname.radaraddon.vs2;public class ShipAimContact {public static int checks;public static boolean contact;public static long lastShip;
public static boolean placeAtDirectContact(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,long ship){checks++;lastShip=ship;return contact;} }''',
P+'vs2/ShipHullRange.java': 'package com.yourname.radaraddon.vs2;public class ShipHullRange {public static double toHull(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3 p,double r){return 10000;}}',
P+'campaign/PlayerAirFuze.java': 'package com.yourname.radaraddon.campaign;public class PlayerAirFuze {public static void discountFlares(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,java.util.List<com.yourname.radaraddon.guidance.ir.IrHeatSource> h){}}',
P+'campaign/CampaignRuntime.java': '''package com.yourname.radaraddon.campaign;public class CampaignRuntime {public static class Unit {public long contact;public net.minecraft.world.phys.Vec3 pos;public Kind kind;public boolean alive(){return true;}public boolean live(){return false;}}public static class Kind {public double dx,dy,dz;}
public static Unit unit(net.minecraft.server.level.ServerLevel l,long id){return null;}}''',
P+'campaign/CampaignCollision.java': '''package com.yourname.radaraddon.campaign;public class CampaignCollision {public record Hit(CampaignRuntime.Unit unit){}public static Hit trace(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p,net.minecraft.world.phys.Vec3 q){return null;}public static void commit(net.minecraft.server.level.ServerLevel l,java.util.UUID id,CampaignRuntime.Unit u,double d,Object owner){throw new AssertionError("unexpected campaign hit");}}''',
P+'campaign/CampaignCombat.java': 'package com.yourname.radaraddon.campaign;public class CampaignCombat {public static Object owner(net.minecraft.world.entity.Entity e){return null;}}',
P+'heliircm/HeliIrcmService.java': '''package com.yourname.radaraddon.heliircm;import net.minecraft.world.phys.Vec3;
public class HeliIrcmService {public static boolean enabled=true;public static long protectedShip=7,lastShip;public static int calls;public static Vec3 lastAim,lastVelocity;public static java.util.UUID lastId;
public static Vec3 offsetAim(net.minecraft.server.level.ServerLevel l,long ship,java.util.UUID id,Vec3 position,Vec3 aim,Vec3 velocity){calls++;lastVelocity=velocity;lastId=id;lastShip=ship;lastAim=aim;return enabled&&ship==protectedShip?HeliIrcmMath.offsetAim(id,position,aim):aim;} }''',
P+'munition/runtime/MunitionRecord.java': '''package com.yourname.radaraddon.munition.runtime;import com.yourname.radaraddon.flight.*;import net.minecraft.world.phys.Vec3;
public class MunitionRecord {public int kind=3;public java.util.UUID id;public net.minecraft.world.entity.Entity representation;public boolean virtual,terminated,pendingImpact,waitingTerrain;
public final FlightGuidance seekerObservation=new FlightGuidance();public final FlightCommand command=new FlightCommand();public final MunitionState state=new MunitionState();public long seekerTick=Long.MIN_VALUE;
public Object impact,impactEntity,contact;public Vec3 position(){return new Vec3(state.positionX,state.positionY,state.positionZ);}public Vec3 velocity(){return new Vec3(state.velocityX,state.velocityY,state.velocityZ);} }''',
P+'munition/runtime/MunitionRuntime.java': '''package com.yourname.radaraddon.munition.runtime;public class MunitionRuntime {
public static final java.util.Map<net.minecraft.world.entity.Entity,MunitionRecord> records=new java.util.IdentityHashMap<>();public static MunitionRecord live(net.minecraft.world.entity.Entity e){return records.get(e);}public static boolean managed(net.minecraft.world.entity.Entity e){return live(e)!=null;} }''',
})
for name in ('guidance/ProportionalNav.java', 'guidance/ProportionalNavCmd.java', 'guidance/SeekerGLimit.java'):
    STUBS.pop(P + name)
STUBS.update({
 'org/jetbrains/annotations/Nullable.java': 'package org.jetbrains.annotations;public @interface Nullable {}',
 P+'guidance/GuidanceContract.java': 'package com.yourname.radaraddon.guidance;public class GuidanceContract {public static final String NBT_OWNS="owns",NBT_CONTRACT="contract";}',
 P+'ordnance/OrdinanceBallisticFlight.java': 'package com.yourname.radaraddon.ordnance;public class OrdinanceBallisticFlight {public static final double HIGH_MAX=30;}',
 P+'seal/SealLoad.java': '''package com.yourname.radaraddon.seal;public class SealLoad {public static RuntimeException raise(Throwable t){return t instanceof RuntimeException r?r:new RuntimeException(t);}public static byte[] open(String path){throw new AssertionError("development kernel must be loaded directly");}public static String fingerprint(){return "test";}}''',
 P+'deadlystrike/FoxGuideLog.java': 'package com.yourname.radaraddon.deadlystrike;public class FoxGuideLog {public static void emit(String a,String b,String c,String d){}}',
})


STUBS.update(CM_BOUNDARIES)

HARNESS = r'''import net.minecraft.world.phys.*;import net.minecraft.world.entity.*;import net.minecraft.server.level.*;import net.minecraft.nbt.*;
import com.yourname.radaraddon.guidance.ir.*;import com.yourname.radaraddon.heliircm.*;import com.yourname.radaraddon.munition.runtime.*;
import com.yourname.radaraddon.flight.*;import com.yourname.radaraddon.guidance.*;import com.yourname.radaraddon.*;import com.yourname.radaraddon.vs2.*;
public class IrcmGuidanceChecks {
 static int checks;static void ok(boolean p,String m){checks++;if(!p)throw new AssertionError(m);}static void near(Vec3 a,Vec3 b,String m){ok(a!=null&&a.distanceTo(b)<1e-8,m+" "+a+" != "+b);}
 static IrSeekerState state(ServerLevel l,String key,int outcome){IrSeekerState s=new IrSeekerState();s.axis=new Vec3(0,0,1);s.locked=true;s.key=key;s.outcome=outcome;s.lastStep=l.time;s.aimDir=new Vec3(0,0,1);s.aimRange=100;s.aimVel=Vec3.ZERO;s.trackPoint=new Vec3(0,-100,100);s.trackAt=l.time;s.fuzeShip=7;s.fuzeKey="ship:7";s.minDist=123;s.minAt=new Vec3(9,8,7);return s;}
 static Entity entity(ServerLevel l,IrSeekerState s){Entity e=new Entity(l);e.getPersistentData().putBoolean(IrSeekerFlight.NBT_OWNED,true);IrSeekerStore.save(e.getPersistentData(),s);return e;}
 static void reset(){HeliIrcmService.calls=0;HeliIrcmService.enabled=true;HeliIrcmService.protectedShip=7;IrSeekerLogic.next=null;IrSceneScan.scans=0;MunitionRuntime.records.clear();MissileGuidanceSystem.observes=0;MissileGuidanceSystem.explosions=0;ShipAimContact.checks=0;ShipAimContact.contact=false;FlightPublisher.advances=0;}
 static void identity(){ServerLevel l=new ServerLevel();IrSeekerState s=state(l,"ship:7",IrSeekerStep.TRACK);ok(IrSeekerFlight.ircmTargetShip(s)==7,"current TRACK identity");
 for(int outcome:new int[]{IrSeekerStep.SEARCH,IrSeekerStep.MEMORY,IrSeekerStep.LOST}){s.outcome=outcome;ok(IrSeekerFlight.ircmTargetShip(s)==0,"non TRACK excluded");}s.outcome=IrSeekerStep.TRACK;
 s.locked=false;ok(IrSeekerFlight.ircmTargetShip(s)==0,"unlocked excluded");s.locked=true;s.lastStep=Long.MIN_VALUE;ok(IrSeekerFlight.ircmTargetShip(s)==0,"unsampled excluded");s.lastStep=l.time;
 for(String key:new String[]{"",null,"ent:7","cmp:7","flare:7","sun","ship:0","ship:-7","ship:07","ship:+7","ship:7x","ship:9223372036854775808"}){s.key=key;ok(IrSeekerFlight.ircmTargetShip(s)==0,"noncanonical identity "+key);}ok(IrSeekerFlight.ircmTargetShip(null)==0,"null identity");}
 static void ordinary(){reset();ServerLevel l=new ServerLevel();IrSeekerState s=state(l,"ship:7",IrSeekerStep.TRACK);Entity e=entity(l,s);CompoundTag before=e.getPersistentData().copy();
 IrSeekerFlight.tick(l,e);near(MissileGuidanceSystem.lastAim,new Vec3(48,-100,100),"ordinary temporary aim");ok(HeliIrcmService.lastShip==7,"service sees current target");
 near(HeliIrcmService.lastVelocity,e.velocity,"ordinary velocity in blocks/tick");ok(e.id.equals(HeliIrcmService.lastId),"ordinary missile UUID");
 IrSeekerState after=IrSeekerStore.load(e.getPersistentData());near(after.aimDir,s.aimDir,"aimDir unchanged");near(after.axis,s.axis,"axis unchanged");near(after.trackPoint,s.trackPoint,"trackPoint unchanged");ok(after.key.equals(s.key)&&after.fuzeShip==s.fuzeShip&&after.fuzeKey.equals(s.fuzeKey)&&after.minDist==s.minDist,"identity/fuze unchanged");
 HeliIrcmService.enabled=false;IrSeekerFlight.tick(l,e);near(MissileGuidanceSystem.lastAim,new Vec3(0,-100,100),"ordinary removal immediate");
 HeliIrcmService.enabled=true;s.key="ship:9";IrSeekerStore.save(e.getPersistentData(),s);e.getPersistentData().putLong(IrSeekerFlight.NBT_CUE_SHIP,7);IrSeekerFlight.tick(l,e);near(MissileGuidanceSystem.lastAim,new Vec3(0,-100,100),"old cue cannot select protected ship");ok(HeliIrcmService.lastShip==9,"current other ship passed");
 for(String key:new String[]{"ent:7","cmp:7","flare:7","sun"}){s.key=key;IrSeekerStore.save(e.getPersistentData(),s);int calls=HeliIrcmService.calls;IrSeekerFlight.tick(l,e);ok(HeliIrcmService.calls==calls,"non SHIP does not query service");}
 s=state(l,"ship:7",IrSeekerStep.MEMORY);IrSeekerStore.save(e.getPersistentData(),s);int calls=HeliIrcmService.calls;IrSeekerFlight.tick(l,e);ok(HeliIrcmService.calls==calls,"MEMORY fuzeShip is not a live lock");near(MissileGuidanceSystem.lastAim,s.trackPoint,"MEMORY original aim");
 s=state(l,"ship:7",IrSeekerStep.SEARCH);s.locked=false;IrSeekerStore.save(e.getPersistentData(),s);e.getPersistentData().putBoolean("dual",true);IrSeekerFlight.tick(l,e);ok(HeliIrcmService.calls==calls,"dual radar midcourse no effect");near(MissileGuidanceSystem.lastAim,new Vec3(0,-100,100),"radar cue unchanged");
 s=state(l,"ship:7",IrSeekerStep.TRACK);IrSeekerStore.save(e.getPersistentData(),s);IrSeekerFlight.tick(l,e);near(MissileGuidanceSystem.lastAim,new Vec3(48,-100,100),"dual IR TRACK effect");
 l.live=false;int reads=l.clockReads;ok(!IrSeekerFlight.tick(l,e)&&l.clockReads==reads,"ordinary fake level before clock");}
 static MunitionRecord record(ServerLevel l,boolean virtual){Entity e=entity(l,state(l,"ship:7",IrSeekerStep.TRACK));MunitionRecord r=new MunitionRecord();r.id=e.id;r.representation=e;r.virtual=virtual;r.state.positionY=-100;r.state.velocityZ=20;r.state.elapsedSeconds=10;r.seekerObservation.set(0,0,1,true,Math.PI,0);r.seekerTick=l.time;MunitionRuntime.records.put(e,r);return r;}
 static void managed(boolean virtual){reset();ServerLevel l=new ServerLevel();MunitionRecord r=record(l,virtual);Entity e=r.representation;CloseMissileCommand.observe(l,e,r.state,r.command);
 near(new Vec3(r.seekerObservation.x,r.seekerObservation.y,r.seekerObservation.z),new Vec3(0,0,1),"managed observation unbiased");ok(HeliIrcmService.calls==0,"managed observe not biased twice");
 CompoundTag saved=e.getPersistentData().copy();int observations=MissileGuidanceSystem.observes,scans=IrSceneScan.scans,fuzes=ShipAimContact.checks,advances=FlightPublisher.advances;long sampled=r.seekerTick;double expiry=r.command.guidance.expiresAtSeconds;
 CloseMissileCommand.consumeIrcm(l,r);ok(r.command.guidance.x>0,"managed temporary command enters");
 near(HeliIrcmService.lastVelocity,new Vec3(0,0,1),"logical velocity in blocks/tick");ok(r.id.equals(HeliIrcmService.lastId),"logical missile UUID");ok(e.getPersistentData().equals(saved),"consumer leaves all NBT unchanged");
 near(new Vec3(r.seekerObservation.x,r.seekerObservation.y,r.seekerObservation.z),new Vec3(0,0,1),"raw observation still unbiased");double x=r.command.guidance.x;CloseMissileCommand.consumeIrcm(l,r);ok(r.command.guidance.x==x,"repeat consumer never stacks");
 l.time++;r.state.elapsedSeconds+=.05;HeliIrcmService.enabled=false;CloseMissileCommand.consumeIrcm(l,r);near(new Vec3(r.command.guidance.x,r.command.guidance.y,r.command.guidance.z),new Vec3(0,0,1),"managed removal next physical tick");
 ok(Math.abs(r.command.guidance.expiresAtSeconds-expiry)<1e-9&&r.seekerTick==sampled,"consumer does not renew command lifetime");
 HeliIrcmService.enabled=true;CloseMissileCommand.consumeIrcm(l,r);ok(r.command.guidance.x>0,"managed reentry without observing");
 IrSeekerState s=IrSeekerStore.load(e.getPersistentData());s.outcome=IrSeekerStep.MEMORY;IrSeekerStore.save(e.getPersistentData(),s);CloseMissileCommand.consumeIrcm(l,r);ok(r.command.guidance.x==0,"current MEMORY revokes cached bias");
 s.outcome=IrSeekerStep.TRACK;s.key="ship:9";IrSeekerStore.save(e.getPersistentData(),s);CloseMissileCommand.consumeIrcm(l,r);ok(r.command.guidance.x==0,"target switch revokes cached bias");
 s.key="ship:7";IrSeekerStore.save(e.getPersistentData(),s);CloseMissileCommand.consumeIrcm(l,r);ok(r.command.guidance.x>0,"same target enters again");
 ok(MissileGuidanceSystem.observes==observations&&IrSceneScan.scans==scans&&ShipAimContact.checks==fuzes&&FlightPublisher.advances==advances,"consumer neither observes nor fuzes nor advances flight");
 l.time=sampled+5;r.state.elapsedSeconds=10.25;CloseMissileCommand.consumeIrcm(l,r);ok(!r.command.guidance.active,"age5 observation expires");
 l.time=sampled-1;CloseMissileCommand.consumeIrcm(l,r);ok(!r.command.guidance.active,"future observation rejected");
 l.time=sampled;r.seekerTick=sampled;r.representation.getPersistentData().putBoolean("freefall",true);CloseMissileCommand.consumeIrcm(l,r);ok(!r.command.guidance.active,"freefall no command");r.representation.getPersistentData().remove("freefall");
 r.representation.getPersistentData().putBoolean("dud",true);CloseMissileCommand.consumeIrcm(l,r);ok(!r.command.guidance.active,"dud no command");r.representation.getPersistentData().remove("dud");
 r.command.guidance.set(.2,.3,.4,true,1,99);r.representation.getPersistentData().putBoolean("optical",true);CloseMissileCommand.consumeIrcm(l,r);ok(r.command.guidance.x==.2&&r.command.guidance.expiresAtSeconds==99,"optical command remains owned");
 l.live=false;int reads=l.clockReads;CloseMissileCommand.consumeIrcm(l,r);ok(l.clockReads==reads,"managed fake level before clock");}
 static void freshTrackAndFuze(){reset();ServerLevel l=new ServerLevel();IrSeekerState s=state(l,"ship:9",IrSeekerStep.TRACK);s.lastStep=l.time-2;Entity e=entity(l,s);e.getPersistentData().putLong(IrSeekerFlight.NBT_CUE_SHIP,9);
 IrHeatSource source=new IrHeatSource(IrHeatSource.SHIP,"ship:7",new Vec3(0,-100,100),Vec3.ZERO,1);source.shipId=7;IrSeekerLogic.next=new IrSeekerStep(IrSeekerStep.TRACK,new Vec3(0,0,1),100,Vec3.ZERO,source);
 IrSeekerFlight.tick(l,e);ok(HeliIrcmService.lastShip==7&&ShipAimContact.lastShip==7,"new primary drives effect and real fuze");near(source.pos,new Vec3(0,-100,100),"source position not displaced");
 s=state(l,"ship:7",IrSeekerStep.TRACK);s.lastStep=l.time-2;e=entity(l,s);ShipAimContact.contact=true;int calls=HeliIrcmService.calls;IrSeekerFlight.tick(l,e);ok(!e.isAlive()&&MissileGuidanceSystem.explosions==1,"real direct contact still wins");ok(HeliIrcmService.calls==calls,"no effect after fuze terminal");}
 static Vec3 trajectory(boolean enabled){
 ServerLevel l=new ServerLevel();Entity e=new Entity(l);MunitionProfile profile=MunitionProfile.prototypeCloseMissile();MunitionState s=profile.initialState();s.positionY=100;s.velocityZ=100;
 FlightCommand command=new FlightCommand();FlightStepResult result=new FlightStepResult();FlightScratch scratch=new FlightScratch();EnvironmentSnapshot environment=new EnvironmentSnapshot();Vec3 target=new Vec3(0,100,200);
 for(int tick=0;tick<20;tick++){Vec3 p=new Vec3(s.positionX,s.positionY,s.positionZ),v=new Vec3(s.velocityX,s.velocityY,s.velocityZ);Vec3 aim=enabled?HeliIrcmMath.offsetAim(e.id,p,target):target;
 Vec3 direction=IrSeekerFlight.ircmDirection(e,p,v.scale(.05),aim,Vec3.ZERO);ok(direction!=null&&Double.isFinite(direction.lengthSqr()),"real PN/G command finite");
 command.guidance.set(direction.x,direction.y,direction.z,true,Math.PI,s.elapsedSeconds+.1);FlightKernel.sampleEnvironment(123,tick,s.positionY,environment);double before=s.elapsedSeconds;
 FlightKernel.step(profile,s,command,environment,result,scratch);ok(result.valid,"real kernel accepts command");s.copyFrom(result.nextState);ok(Math.abs(s.elapsedSeconds-before-.05)<1e-9,"one physical advance per command");}
 return new Vec3(s.positionX,s.positionY,s.positionZ);}
 static void realPhysics(){Vec3 baseline=trajectory(false),biased=trajectory(true);ok(biased.x>baseline.x+.01,"real PN/G/kernel creates lateral displacement");ok(Math.abs(baseline.x)<1e-9,"baseline no artificial lateral motion");System.out.println("REAL_PHYSICS baseline="+baseline+" biased="+biased);}
 static void simpleAi(){reset();ServerLevel l=new ServerLevel();Entity e=entity(l,new IrSeekerState());e.getPersistentData().putBoolean("ai_controlled",true);e.getPersistentData().putLong("launch",8);AiIrGuidance.arm(e,7);
 IrSeekerFlight.tick(l,e);IrSeekerState s=IrSeekerStore.load(e.getPersistentData());
 ok(IrSceneScan.scans==0&&s.outcome==IrSeekerStep.TRACK&&s.key.equals("ship:7"),"actual AI flight entry bypasses full thermal scene");
 near(MissileGuidanceSystem.lastAim,new Vec3(48,-100,100),"simplified AI still receives IRCM aim offset");
 HeliIrcmService.enabled=false;l.time+=2;IrSeekerFlight.tick(l,e);near(MissileGuidanceSystem.lastAim,new Vec3(0,-100,100),"simplified AI removal restores true target aim");
 Entity player=entity(l,new IrSeekerState());IrSeekerFlight.tick(l,player);ok(IrSceneScan.scans==1,"unstamped player still enters thermal scene");}
 public static void main(String[] args){identity();ordinary();managed(false);managed(true);freshTrackAndFuze();realPhysics();simpleAi();System.out.println("PASS "+checks+" actual IR/command/PN/G/kernel assertions");}
}'''


def run(root, java, javac, source_overrides=None, harness=HARNESS):
    root = Path(root)
    overrides = source_overrides or {}
    with tempfile.TemporaryDirectory(prefix='heli-ircm-guidance-') as folder:
        tmp = Path(folder)
        for name, source in STUBS.items():
            path = tmp / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source, encoding='utf-8')
        for name in REAL:
            path = tmp / P / name
            path.parent.mkdir(parents=True, exist_ok=True)
            source_path = 'src/main/java/' + P + name
            path.write_text(overrides.get(source_path, (root / source_path).read_text(encoding='utf-8')), encoding='utf-8')
        (tmp / 'IrcmGuidanceChecks.java').write_text(harness, encoding='utf-8')
        compiled = subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(tmp / 'out'), *map(str, tmp.rglob('*.java'))], capture_output=True, text=True)
        if compiled.returncode:
            raise RuntimeError('GUIDANCE_COMPILE\n' + compiled.stdout + compiled.stderr)
        result = subprocess.run([java, '-cp', str(tmp / 'out'), 'IrcmGuidanceChecks'], capture_output=True, text=True)
        if result.returncode:
            raise AssertionError('GUIDANCE_BEHAVIOR\n' + result.stdout + result.stderr)
        return {'output': result.stdout.strip()}


def run_baseline(root, java, javac):
    """Compile the actual pre-effect entry/consumer; fail on the new aim contract."""
    root = Path(root)
    base = '5a19ba0a321871efb75c12c57575d111c611a63f'
    overrides = {}
    for relative in ('guidance/ir/IrSeekerFlight.java', 'munition/runtime/CloseMissileCommand.java'):
        path = 'src/main/java/' + P + relative
        overrides[path] = subprocess.check_output(['git', 'show', base + ':' + path], cwd=root, text=True)
    # This old entry predates the AI-only type and never calls it. Do not compile today's helper
    # against an old entry's missing constants; the actual old flight/command behavior stays intact.
    overrides['src/main/java/'+P+'guidance/ir/AiIrGuidance.java'] = 'package com.yourname.radaraddon.guidance.ir;public final class AiIrGuidance {}'
    harness = r'''import com.yourname.radaraddon.guidance.ir.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
public class IrcmGuidanceChecks {public static void main(String[] args){ServerLevel level=new ServerLevel();Entity e=new Entity(level);IrSeekerState s=new IrSeekerState();s.locked=true;s.axis=new Vec3(0,0,1);s.outcome=IrSeekerStep.TRACK;s.key="ship:7";s.lastStep=level.time;s.aimDir=new Vec3(0,0,1);s.aimRange=100;
e.getPersistentData().putBoolean(IrSeekerFlight.NBT_OWNED,true);IrSeekerStore.save(e.getPersistentData(),s);IrSeekerFlight.tick(level,e);Vec3 actual=com.yourname.radaraddon.MissileGuidanceSystem.lastAim;
if(actual==null||actual.distanceTo(new Vec3(48,-100,100))>1e-8)throw new AssertionError("pre-effect TRACK retains original aim instead of temporary 48-block game offset: "+actual);}}'''
    return run(root, java, javac, overrides, harness)
