#!/usr/bin/env python3
"""Run production RF guidance/AI consumers with explicit Minecraft/Forge API fixtures.

Full production classes: RadarGuidanceLink, WeaponAssignment, AamSeekerLogic,
MissileSeekerRuntime, the shared observation/track model, AcmRadar/Picture and
AcmObservation/Track/Perception. Unchanged contract codecs are also compiled.
Actual production methods from MGS, ServerEvents, the two launch packets and
SensorScanOps are copied verbatim into small adapter shells and executed; this
is method-level verification, NOT a whole MGS/Forge build or in-game trial.
World/entity/decoy/IO fixtures deliberately expose no target-truth fallback.
"""
from __future__ import annotations
import argparse
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

BASE = 'com/yourname/radaraddon/'
PRODUCTION = (
 'radar/AirborneCaptureState.java','radar/AirborneTrackQuality.java','radar/AirborneTrackSlot.java',
 'radar/AirborneTrackFile.java','radar/RadarObservation.java','radar/AirborneRadarProfile.java',
 'sensor/RadarSpan.java','sensor/RadarFrame.java','sensor/SensorQuality.java','sensor/RadarJamVerdict.java',
 'sensor/RadarQuery.java','sensor/RadarQueryMode.java','sensor/AirframeGraph.java','sensor/RadarDetectionTrace.java',
 'sensor/RadarSignalModel.java','sensor/IlluminateKind.java','sensor/IlluminatePulse.java',
 'guidance/RadarGuidanceLink.java','guidance/WeaponAssignment.java','guidance/WeaponLockHit.java',
 'guidance/TrackFileSource.java','guidance/TrackFile.java','guidance/TrackFileSnap.java',
 'guidance/SharedTargetPredict.java','guidance/SharedTargetPredictSnap.java',
 'guidance/GuidanceContract.java','guidance/GuidanceContractSpec.java','guidance/GuidanceMidcourse.java',
 'guidance/GuidanceTerminal.java','guidance/GuidanceLostPolicy.java',
 'guidance/MissileSeekerRuntime.java','guidance/SeekerPhase.java',
 'guidance/ir/IrSeekerSpec.java','guidance/aam/AamSeekerLogic.java','guidance/aam/AamProfile.java','guidance/aam/AamSeekerResult.java',
 'guidance/aam/AamSeekerOutcome.java','guidance/aam/AamSeekerPhaseContext.java','guidance/aam/SeekerTrackError.java',
 'ai/acm/AcmRadar.java','ai/acm/AcmRadarPicture.java','ai/acm/AcmRadarModel.java',
 'ai/acm/AcmObservation.java','ai/acm/AcmContact.java','ai/acm/AcmTrack.java','ai/acm/AcmPerception.java',
 'block/entity/AirborneRadarTarget.java',
)
FIXTURES: dict[str,str] = {}
def fixture(path: str, source: str) -> None:
    FIXTURES[path+'.java'] = source

def mod(path: str, body: str) -> None:
    package, name = path.rsplit('/',1) if '/' in path else ('',path)
    fixture(BASE+path,'package com.yourname.radaraddon'+('.'+package.replace('/','.') if package else '')+';\n'+body)

fixture('org/jetbrains/annotations/Nullable','package org.jetbrains.annotations; public @interface Nullable {}')
fixture('net/minecraft/world/phys/Vec3',r'''package net.minecraft.world.phys;
public class Vec3 {
 public static final Vec3 ZERO=new Vec3(0,0,0); public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);} public Vec3 add(Vec3 v){return add(v.x,v.y,v.z);}
 public Vec3 subtract(Vec3 v){return add(-v.x,-v.y,-v.z);} public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
 public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());}
 public Vec3 normalize(){double n=length();return n<1e-12?ZERO:scale(1/n);} public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;}
 public Vec3 cross(Vec3 v){return new Vec3(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x);}
 public double distanceToSqr(Vec3 v){return subtract(v).lengthSqr();} public double distanceTo(Vec3 v){return Math.sqrt(distanceToSqr(v));}
 public Vec3 lerp(Vec3 v,double t){return add(v.subtract(this).scale(t));}
}''')
fixture('net/minecraft/world/phys/AABB','package net.minecraft.world.phys; public class AABB { public AABB(Vec3 a,Vec3 b){} public AABB inflate(double d){return this;} }')
fixture('net/minecraft/core/BlockPos',r'''package net.minecraft.core;
public record BlockPos(int x,int y,int z) {
 public long asLong(){return (((long)x&0x3ffffffL)<<38)|(((long)z&0x3ffffffL)<<12)|((long)y&0xfffL);}
 public static BlockPos of(long p){return new BlockPos((int)(p>>38),(int)(p<<52>>52),(int)(p<<26>>38));}
 public BlockPos immutable(){return this;} public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
 public static BlockPos containing(net.minecraft.world.phys.Vec3 p){return new BlockPos((int)p.x,(int)p.y,(int)p.z);}
}''')
fixture('net/minecraft/nbt/CompoundTag',r'''package net.minecraft.nbt;
import java.util.*;
public class CompoundTag {
 private final Map<String,Object> v=new HashMap<>(); public boolean contains(String k){return v.containsKey(k);} public void remove(String k){v.remove(k);}
 public void putLong(String k,long x){v.put(k,x);} public long getLong(String k){return v.get(k) instanceof Number n?n.longValue():0;}
 public void putInt(String k,int x){v.put(k,x);} public int getInt(String k){return (int)getLong(k);}
 public void putShort(String k,short x){v.put(k,x);} public short getShort(String k){return (short)getLong(k);}
 public void putDouble(String k,double x){v.put(k,x);} public double getDouble(String k){return v.get(k) instanceof Number n?n.doubleValue():0;}
 public void putBoolean(String k,boolean x){v.put(k,x);} public boolean getBoolean(String k){return Boolean.TRUE.equals(v.get(k));}
 public void putString(String k,String x){v.put(k,x);} public String getString(String k){return v.get(k) instanceof String s?s:"";}
}''')
fixture('net/minecraft/resources/ResourceKey','package net.minecraft.resources; public record ResourceKey<T>(String key){ public String location(){return key;} }')
fixture('net/minecraft/world/level/Level','package net.minecraft.world.level; public class Level {}')
fixture('net/minecraft/world/level/block/entity/BlockEntity',r'''package net.minecraft.world.level.block.entity;
public class BlockEntity {public net.minecraft.core.BlockPos pos=new net.minecraft.core.BlockPos(0,0,0); public boolean removed;
 public net.minecraft.core.BlockPos getBlockPos(){return pos;} public boolean isRemoved(){return removed;} }''')
fixture('net/minecraft/server/level/ServerLevel',r'''package net.minecraft.server.level;
import java.util.*; import net.minecraft.core.*; import net.minecraft.world.entity.*; import net.minecraft.world.entity.player.*; import net.minecraft.world.level.block.entity.*;
public class ServerLevel extends net.minecraft.world.level.Level {
 public long now=100; public boolean live=true; public final Random random=new Random(0); public final Map<BlockPos,BlockEntity> blocks=new HashMap<>();
 public final List<Entity> entities=new ArrayList<>(); public final List<Player> people=new ArrayList<>(); public int entityQueries;
 public long getGameTime(){return now;} public long getSeed(){return 42;} public float getTimeOfDay(float f){return 0.25f;}
 public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension(){return new net.minecraft.resources.ResourceKey<>("fixture");}
 public BlockEntity getBlockEntity(BlockPos p){return blocks.get(p);} public List<Player> players(){return people;}
 public List<Entity> getEntities(Entity e,net.minecraft.world.phys.AABB b,java.util.function.Predicate<Entity> f){entityQueries++;return entities.stream().filter(f).toList();}
 public Iterable<Entity> getAllEntities(){entityQueries++;return entities;}
}''')
fixture('net/minecraft/world/entity/EntityType','package net.minecraft.world.entity; public class EntityType {public String toShortString(){return "fixture_missile";} }')
fixture('net/minecraft/world/entity/Entity',r'''package net.minecraft.world.entity;
import java.util.*; import net.minecraft.nbt.*; import net.minecraft.world.phys.*; import net.minecraft.core.*;
public class Entity {
 public final UUID id=UUID.randomUUID(); public final CompoundTag nbt=new CompoundTag(); public Vec3 position=new Vec3(0,100,0),velocity=new Vec3(5,0,0);
 public net.minecraft.server.level.ServerLevel world; public int tickCount=100; public boolean alive=true; public long launchOwner;
 public com.yourname.radaraddon.guidance.aam.AamKind aam=com.yourname.radaraddon.guidance.aam.AamKind.ARH_FOX3_MED;
 public Entity(net.minecraft.server.level.ServerLevel world){this.world=world;}
 public UUID getUUID(){return id;} public CompoundTag getPersistentData(){return nbt;} public Vec3 position(){return position;}
 public Vec3 getDeltaMovement(){return velocity;} public BlockPos blockPosition(){return BlockPos.containing(position);}
 public net.minecraft.world.level.Level level(){return world;} public boolean isAlive(){return alive;} public boolean isRemoved(){return !alive;}
 public double distanceToSqr(Vec3 v){return position.distanceToSqr(v);} public EntityType getType(){return new EntityType();}
}''')
fixture('net/minecraft/world/entity/player/Player',r'''package net.minecraft.world.entity.player;
public class Player extends net.minecraft.world.entity.Entity {public Player(net.minecraft.server.level.ServerLevel s){super(s);}}''')
fixture('net/minecraft/util/Mth','package net.minecraft.util; public class Mth { public static double clamp(double x,double a,double b){return Math.max(a,Math.min(b,x));} }')
mod('GuidanceMode','public enum GuidanceMode { PROPORTIONAL,APN,PURSUIT; public static GuidanceMode fromString(String s){try{return valueOf(s);}catch(Exception e){return PROPORTIONAL;}} }')
mod('AntiRadiationHelper',r'''public class AntiRadiationHelper {
 public static final String NBT_ARM_X="ax",NBT_ARM_Y="ay",NBT_ARM_Z="az";
 public static boolean isArm(net.minecraft.world.entity.Entity e){return false;} public static boolean isArmCapable(net.minecraft.world.entity.Entity e){return false;}
 public static net.minecraft.core.BlockPos resolveEmitterPos(net.minecraft.server.level.ServerLevel l,long s,net.minecraft.core.BlockPos p){return null;}
 public static void tagMissile(net.minecraft.world.entity.Entity e,net.minecraft.core.BlockPos p){}
}''')
mod('BreadMissileVsSafety',r'''public class BreadMissileVsSafety {
 public static long launchShipId(net.minecraft.world.entity.Entity e){return e==null?0:e.launchOwner;}
 public static boolean isSameAsLaunchShip(net.minecraft.world.entity.Entity e,long id){return id!=0&&launchShipId(e)==id;}
}''')
mod('guidance/SeekerGLimit',r'''public class SeekerGLimit {
 public static boolean overshot(net.minecraft.world.entity.Entity e){return e!=null&&e.getPersistentData().getBoolean("radaraddon_overshoot");}
}''')
mod('AamDropSafe',r'''public class AamDropSafe {
 public static boolean isDud(net.minecraft.world.entity.Entity e){return e!=null&&e.getPersistentData().getBoolean("radaraddon_aam_dud");}
 public static boolean inFreefall(net.minecraft.world.entity.Entity e){return false;} public static boolean suppressProximity(net.minecraft.world.entity.Entity e){return false;}
 public static int freefallTicks(net.minecraft.world.entity.Entity e){return 0;} public static net.minecraft.world.phys.Vec3 getLaunchDir(net.minecraft.world.entity.Entity e){return null;}
}''')
mod('RadarRegistry',r'''public class RadarRegistry {
 public static final java.util.Map<net.minecraft.core.BlockPos,Long> locks=new java.util.LinkedHashMap<>(); public static boolean legacyIllumination;
 public static java.util.Map<net.minecraft.core.BlockPos,Long> getTrackingRadars(net.minecraft.server.level.ServerLevel l){return locks;}
 public static java.util.List<net.minecraft.core.BlockPos> getIlluminators(net.minecraft.server.level.ServerLevel l,long id){return legacyIllumination?java.util.List.of(new net.minecraft.core.BlockPos(0,0,0)):java.util.List.of();}
}''')
mod('VirtualTargetRegistry','public class VirtualTargetRegistry { public static java.util.Optional<net.minecraft.world.phys.Vec3> getPos(net.minecraft.server.level.ServerLevel l,long id){return java.util.Optional.empty();} }')
mod('JammingRegistry','public class JammingRegistry { public static boolean isJamming(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3 p,double r){throw new AssertionError("duplicate legacy jammer penalty");} }')
mod('IffRegistry','public class IffRegistry { public static int get(net.minecraft.server.level.ServerLevel l,long id){return 0;} public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return a==b;} }')
mod('RadarSeaMask','public class RadarSeaMask { public static int seaLevel(net.minecraft.world.level.Level l,net.minecraft.world.phys.Vec3 p){return 63;} }')
mod('vs2/VS2ReflectionHelper','public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return l!=null&&l.live;} }')
mod('vs2/VsShipCache',r'''import java.util.*; import net.minecraft.world.phys.*; import net.minecraft.server.level.*; import net.minecraft.core.*;
public class VsShipCache {
 public static boolean forbidTruth=true; public static int truthReads;
 public static Optional<CachedShip> get(ServerLevel l,long id){truthReads++;if(forbidTruth)throw new AssertionError("target truth read "+id);return Optional.of(new CachedShip());}
 public static Vec3 getBlockWorldPos(ServerLevel l,BlockPos p){return new Vec3(p.x(),p.y(),p.z());}
 public static Vec3 getRadarWorldPos(ServerLevel l,BlockPos p){return getBlockWorldPos(l,p);}
 public static class CachedShip {public Vec3 predictedPos(long t){return new Vec3(99999,99999,99999);} public Vec3 vel(){return new Vec3(999,999,999);} public double dx(){return 10;} public double dy(){return 4;} public double dz(){return 10;} }
}''')
mod('world/ExistingBlockEntities','public class ExistingBlockEntities { public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.getBlockEntity(p);} }')
mod('airborne/AirborneCrewBus','public class AirborneCrewBus { public static final java.util.Map<Long,net.minecraft.core.BlockPos> radar=new java.util.HashMap<>(); public static net.minecraft.core.BlockPos radarOf(long id){return radar.get(id);} }')
mod('block/entity/AirborneRadarBlockEntity',r'''import java.util.*; import net.minecraft.server.level.*; import net.minecraft.world.phys.*; import com.yourname.radaraddon.radar.*;
public class AirborneRadarBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public final AirborneTrackFile tracks=new AirborneTrackFile(); public final List<Long> locks=new ArrayList<>(); public ServerLevel level; public boolean powered=true,ready=true;
 public AirborneRadarBlockEntity(ServerLevel level){this.level=level;}
 public boolean isPowered(){return powered;} public boolean isRfReady(){return powered&&ready;}
 public List<Long> getLockedShipIds(){return new ArrayList<>(locks);} public List<Long> getRadarLockedShipIds(){return getLockedShipIds();}
 public com.yourname.radaraddon.GuidanceMode getGuidanceMode(){return com.yourname.radaraddon.GuidanceMode.PROPORTIONAL;}
 public net.minecraft.core.BlockPos getRadarSourceEmitter(long id){return null;}
 public RadarObservation getRadarObservation(long id){return tracks.observation(id,level.now);}
 public void lock(long id,ServerLevel l){if(tracks.requestCapture(id,l.now)&&!locks.contains(id))locks.add(id);} public void unlock(long id,ServerLevel l){locks.remove(id);tracks.releaseCapture(id);}
 public List<AirborneRadarTarget> getSearchResults(){List<AirborneRadarTarget> list=new ArrayList<>();for(var s:tracks.slots()){var o=tracks.observation(s.id,level.now);list.add(new AirborneRadarTarget(s.id,new Vec3(o.x,o.y,o.z),new Vec3(o.vx,o.vy,o.vz),100,false,false));}return list;}
}''')
mod('block/entity/TrackingRadarBlockEntity',r'''public class TrackingRadarBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public static net.minecraft.world.level.block.entity.BlockEntity of(net.minecraft.world.level.block.entity.BlockEntity b){return b instanceof TrackingRadarBlockEntity t?t:null;}
 public boolean isPowered(){return false;} public boolean isLocked(){return false;} public long getLockedShipId(){return 0;} public java.util.Set<Long> getRadarSourceIds(){return java.util.Set.of();}
 public net.minecraft.core.BlockPos getRadarSourceEmitter(long id){return null;} public com.yourname.radaraddon.GuidanceMode getGuidanceMode(){return com.yourname.radaraddon.GuidanceMode.PROPORTIONAL;}
}''')
for name, methods in {
 'SonarBlockEntity':'public boolean isPowered(){return false;} public boolean isLocked(){return false;} public long getLockedShipId(){return 0;}',
 'AIMissileBlockEntity':'public boolean locksShip(long id){return false;}',
 'LaserTargetingPodBlockEntity':'public boolean isLasing(){return false;} public long getLockedShipId(){return 0;}'
}.items(): mod('block/entity/'+name,'public class '+name+' extends net.minecraft.world.level.block.entity.BlockEntity {'+methods+'}')
mod('eo/OpticalWeaponService','public class OpticalWeaponService {public static boolean owns(net.minecraft.world.entity.Entity e){return false;} }')
mod('guidance/EmitterWatch','public class EmitterWatch {public static boolean isRadiating(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return false;} }')
mod('guidance/EoGuidanceSupport','public class EoGuidanceSupport {public static boolean supports(String d,long t,long o,long n){return false;} }')
mod('guidance/aam/MediumAamSource','public interface MediumAamSource {AamKind mediumKind();}')
mod('guidance/ir/IrSeekerSpec','public class IrSeekerSpec { public double searchHalfDeg,range,gimbalDeg,trackRateDegPerTick; public int memoryTicks; public static IrSeekerSpec forRack(int k){return new IrSeekerSpec();} public boolean isAircraftRack(){return false;} }')
mod('guidance/aam/AamKind',r'''public enum AamKind {NONE,IR_FOX2,AA_IR_RADAR,VLS_SAM,SARH_FOX1,ARH_FOX3_MED,ARH_FOX3_FAR,ARH_FOX3_MED_2;
 public boolean isArh(){return this==ARH_FOX3_MED||this==ARH_FOX3_MED_2||this==ARH_FOX3_FAR;}
 public static boolean isVlsMunitionName(String c){return false;} public static boolean isFarAamName(String c){return false;}
 public static AamKind fromEntity(net.minecraft.world.entity.Entity e){return e==null?NONE:e.aam;} public boolean isAam(){return this!=NONE;}
 public boolean isIr(){return this==IR_FOX2||this==AA_IR_RADAR;} public boolean isIrOnly(){return isIr();} public boolean isRadar(){return this!=NONE&&!isIr();}
 public void tag(net.minecraft.world.entity.Entity e){} public static boolean isVlsClusterName(String c){return false;}
 public static boolean isVlsMunitionName(String c){
  String n=c==null?"":c.toLowerCase(java.util.Locale.ROOT);
  return n.contains("groundmissile")||n.contains("groundnuclear")||n.contains("ground_nuclear");
 }
}''')
mod('guidance/aam/AamSalvoCoordinator','public class AamSalvoCoordinator {public static void assign(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,long id){} public static boolean staggerReady(net.minecraft.world.entity.Entity e,int age){return true;} }')
mod('combat/CombatRangeConfig','public class CombatRangeConfig {public static final double CLOSE_AAM_LOCK=500,AA_DUAL_LOCK=800,VLS_SAM_LOCK=1500,MEDIUM_AAM_LOCK=2700,MEDIUM_RADAR_D_LOCK=7000,MEDIUM_RADAR_A_PITBULL=2600,MEDIUM_RADAR_D_PITBULL=3600,FAR_AAM_FLY=12000,FAR_AAM_ACTIVE_AFTER=1200;}')
mod('flight/MunitionKinematics','public class MunitionKinematics {public static net.minecraft.world.phys.Vec3 worldPos(net.minecraft.world.entity.Entity e){return e.position();} public static net.minecraft.world.phys.Vec3 worldDelta(net.minecraft.world.entity.Entity e){return e.getDeltaMovement();} }')
mod('ew/EwPodIndex','public class EwPodIndex {public static net.minecraft.world.phys.Vec3 decoyAim(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3 p,net.minecraft.world.phys.Vec3 t,net.minecraft.world.phys.Vec3 v){return null;} public static float spoofMissileChance(net.minecraft.server.level.ServerLevel l,long id,double c,double d){return 0;} }')
mod('ew/EwBurnThrough','public class EwBurnThrough {public static double closing(net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b,net.minecraft.world.phys.Vec3 c,net.minecraft.world.phys.Vec3 d){return 0;} }')
mod('ew/AiGroundEwIndex',r'''public class AiGroundEwIndex {
 public static int activations;public static long victim,target;
 public static boolean isJammed(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3 p){return false;}
 public static void activateNoiseForLock(net.minecraft.server.level.ServerLevel l,long own,long selected){activations++;victim=own;target=selected;}
}''')
mod('guidance/aam/DecoySim','public class DecoySim {public boolean alive(){return false;} public net.minecraft.world.phys.Vec3 pos(){return null;} }')
mod('guidance/aam/CountermeasureDecoy','public record CountermeasureDecoy(long id,net.minecraft.world.phys.Vec3 pos) {}')
mod('guidance/aam/CountermeasureCloud',r'''public class CountermeasureCloud {
 public static final int TYPE_CHAFF=1; public static DecoySim committedSim(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e){return null;}
 public static boolean isCommitted(net.minecraft.world.entity.Entity e){return false;} public static void clearCommit(net.minecraft.world.entity.Entity e){} public static void commit(net.minecraft.world.entity.Entity e,long id){}
 public static java.util.List<CountermeasureDecoy> inSeeker(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b,net.minecraft.world.phys.Vec3 c,double cone,double r,int kind){return java.util.List.of();}
}''')
mod('guidance/aam/IrUncage','public class IrUncage {public static double liveHalfCone(net.minecraft.world.entity.Entity e,AamProfile p){return p.seekerHalfConeDeg();} }')
mod('guidance/aam/ChaffDipole','public class ChaffDipole {public static double seekerGhz(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,AamKind k,long id){return 10;} public static double response(double g){return 0;} public static boolean worthRolling(double d){return false;} public static float echoSigma(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3 p,double g){return 1;} public static double contest(double d,float s){return 0;} }')
mod('guidance/aam/StackedSeduceChance','public class StackedSeduceChance {public static double stacked(double p,int n){return 0;} }')
mod('campaign/PlayerAirFuze','public class PlayerAirFuze {public static boolean chaffSeduces(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,long id,long d,double p){return false;} }')
mod('campaign/CampaignRuntime',r'''public class CampaignRuntime {public static Unit unit(net.minecraft.server.level.ServerLevel l,long id){return null;} public static class Unit {public Kind kind=new Kind();public boolean alive(){return false;}} public static class Kind {public double dx=10,dy=4,dz=10;}}''')
mod('campaign/CampaignIntel',r'''public class CampaignIntel {
 public static net.minecraft.world.phys.Vec3 sharedPos(net.minecraft.server.level.ServerLevel l,CampaignRuntime.Unit u){return null;}
 public static net.minecraft.world.phys.Vec3 sharedVel(net.minecraft.server.level.ServerLevel l,CampaignRuntime.Unit u){return net.minecraft.world.phys.Vec3.ZERO;}
 public static java.util.List<com.yourname.radaraddon.sensor.SensorBody> bodies(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p,double r){return java.util.List.of();}
}''')
mod('radar/RadarWaveQuality','public class RadarWaveQuality {public static double midcourseBlocks(net.minecraft.server.level.ServerLevel l,long id,double r){throw new AssertionError("second waveform error");} }')
mod('sensor/ClutterSample','public class ClutterSample {}')
mod('sensor/SensorBody','public class SensorBody {}')
mod('sensor/SensorSnapshot','public class SensorSnapshot {public long gameTime;public SensorSnapshot(long t){gameTime=t;} }')
mod('sensor/SensorCore',r'''public class SensorCore {
 public static RadarFrame next=RadarFrame.empty(); public static RadarQuery last; public static int queries; public static SensorSnapshot snapshot=new SensorSnapshot(100);
 public static boolean enabled(){return true;} public static SensorSnapshot snapshot(long d){return snapshot;}
 public static RadarFrame query(RadarQuery q){queries++;last=q;return next;}
}''')
mod('radar/SensorPlatform',r'''public class SensorPlatform {
 public static int ingests;public static long dimKey(net.minecraft.server.level.ServerLevel l){return 1;}
 public static void ingest(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p,double r){ingests++;com.yourname.radaraddon.sensor.SensorCore.snapshot=new com.yourname.radaraddon.sensor.SensorSnapshot(l.now);}
 public static com.yourname.radaraddon.sensor.SensorBody ghost(long id,net.minecraft.world.phys.Vec3 p,net.minecraft.world.phys.Vec3 v,double x,double y,double z,long t,boolean f){return new com.yourname.radaraddon.sensor.SensorBody();}
}''')
mod('radar/RadarQueryWindow','public class RadarQueryWindow {public static int calls;public static double forReceiver(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p,double r){calls++;return 100000;} }')
mod('radar/ScanContext','public class ScanContext {public static double pitchOf(net.minecraft.world.phys.Vec3 v){return Math.toDegrees(Math.atan2(v.y,Math.hypot(v.x,v.z)));} }')
mod('radar/RadarAltitude','public class RadarAltitude {public static double shipAltM(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,net.minecraft.world.phys.Vec3 v){return v.y-63;} }')
mod('radar/OwnAirframe','public class OwnAirframe {public static long[] members(net.minecraft.server.level.ServerLevel l,long id){return new long[]{id};} }')
mod('radar/AirTargetCheck',r'''public class AirTargetCheck {
 public static boolean airOnly(net.minecraft.world.entity.Entity e){return e!=null&&e.aam.isAam()&&e.aam!=com.yourname.radaraddon.guidance.aam.AamKind.VLS_SAM;}
 public static com.yourname.radaraddon.sensor.RadarFrame airOnly(net.minecraft.server.level.ServerLevel l,com.yourname.radaraddon.sensor.RadarFrame f){return f;}
}''')
mod('radar/SensorIlluminateIndex',r'''public class SensorIlluminateIndex {
 public static com.yourname.radaraddon.sensor.IlluminatePulse highest(net.minecraft.server.level.ServerLevel l,long id){return null;}
 public static void publish(net.minecraft.server.level.ServerLevel l,com.yourname.radaraddon.sensor.IlluminatePulse p){}
}''')
mod('carrier/GhostAircraftRegistry',r'''public class GhostAircraftRegistry {
 public static java.util.List<Ghost> inRange(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p,double r){return java.util.List.of();}
 public record Ghost(long id,long hostShipId,net.minecraft.world.phys.Vec3 pos,net.minecraft.world.phys.Vec3 vel,double dx,double dy,double dz){}
}''')
mod('wingman/LoyalWingmanEntity',r'''public class LoyalWingmanEntity extends net.minecraft.world.entity.Entity {
 public com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity radar;
 public LoyalWingmanEntity(net.minecraft.server.level.ServerLevel l){super(l);}
}''')
mod('wingman/WingmanSensorTick',r'''public class WingmanSensorTick {
 public static com.yourname.radaraddon.radar.RadarObservation observation(LoyalWingmanEntity w,long target){
  if(w==null||w.radar==null)return null;var o=w.radar.getRadarObservation(target);
  if(o!=null&&!w.radar.isRfReady())o=o.memoryAt(((net.minecraft.server.level.ServerLevel)w.level()).now);
  return o!=null&&o.usable()?o:null;}
}''')
mod('wingman/WingmanContactRegistry',r'''public class WingmanContactRegistry {
 public static final java.util.Map<Long,LoyalWingmanEntity> LOADED=new java.util.HashMap<>();
 public static long idOf(java.util.UUID id){return 0x574D000000000000L|((id.getMostSignificantBits()^id.getLeastSignificantBits())&0x0000FFFFFFFFFFFFL);}
 public static boolean isWingmanId(long id){return (id&0xFFFF000000000000L)==0x574D000000000000L;}
 public static LoyalWingmanEntity resolveLaunch(net.minecraft.server.level.ServerLevel l,long id){var w=LOADED.get(id);return w!=null&&w.level()==l&&w.isAlive()?w:null;}
 public static java.util.List<Contact> inRange(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p,double r){return java.util.List.of();}
 public static class Contact {public long id,hostShipId;public net.minecraft.world.phys.Vec3 pos,vel;public double dx,dy,dz;}
}''')
mod('ai/acm/AcmSense','public class AcmSense {public static boolean hostile(net.minecraft.server.level.ServerLevel l,long own,long target){return own!=target;} }')
mod('ai/AiLockWarnServer','public class AiLockWarnServer {public static int on;public static void pulse(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,long own,long t,Object unused,int a,int b,boolean active){if(active)on++;} }')
mod('observer/ReplayCombatEvents','public class ReplayCombatEvents {public static void unlock(net.minecraft.server.level.ServerLevel l,String id){} }')
mod('ai/acm/AcmRwr',r'''public class AcmRwr {public static final int KIND_NONE=0;public static final AcmRwr NONE=new AcmRwr();public boolean localized;public long emitterShipId,tick;public int kind,band;public double bearing(){return 0;}public static double bandRange(int b){return 0;}public static double bandSigma(int b){return 0;} }''')
mod('bread/procedures/RackVsLaunch','public class RackVsLaunch {public static net.minecraft.world.phys.Vec3 rackWorldCenter(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return new net.minecraft.world.phys.Vec3(p.x(),p.y(),p.z());} }')

def method(text: str, signature: str) -> str:
    start=text.index(signature)
    opening=text.index('{',start)
    depth=1; i=opening+1; state='code'
    while i<len(text):
        c=text[i]; n=text[i+1:i+2]
        if state=='line':
            if c=='\n': state='code'
        elif state=='block':
            if c=='*' and n=='/': state='code'; i+=1
        elif state in ('string','char'):
            if c=='\\': i+=1
            elif c==('"' if state=='string' else "'"): state='code'
        else:
            if c=='/' and n=='/': state='line'; i+=1
            elif c=='/' and n=='*': state='block'; i+=1
            elif c=='"': state='string'
            elif c=="'": state='char'
            elif c=='{': depth+=1
            elif c=='}':
                depth-=1
                if depth==0: return text[start:i+1]
        i+=1
    raise AssertionError('unclosed production method: '+signature)


def adapters(root: Path) -> dict[str,str]:
    src=root/'src/main/java'/BASE
    def read(p: str) -> str: return (src/p).read_text(encoding='utf-8')
    out={}
    mgs=method(read('MissileGuidanceSystem.java'),'static SharedTargetPredictSnap resolveTargetPrediction(')
    out[BASE+'MissileGuidanceSystem.java']='''package com.yourname.radaraddon;
import java.util.*; import net.minecraft.server.level.*; import net.minecraft.world.entity.*; import net.minecraft.world.phys.*;
import com.yourname.radaraddon.guidance.*; import com.yourname.radaraddon.vs2.*;
public class MissileGuidanceSystem {
 public static int registers; public static boolean requireBound;
 public static void register(Entity e,long target){if(requireBound&&!RadarGuidanceLink.bound(e))throw new AssertionError("source must bind before native register");registers++;e.getPersistentData().putLong("target_ship",target);}
 public static void releaseToBreadGps(Entity e){}
 private static Vec3 smoothTargetVel(UUID id,Vec3 v){return v;}
'''+mgs+'\n}'
    guard=method(read('ServerEvents.java'),'private static boolean updateObservedRadarAim(')
    out[BASE+'ServerEvents.java']='''package com.yourname.radaraddon;
import net.minecraft.server.level.*; import net.minecraft.world.entity.*;
public class ServerEvents {
 public static boolean refresh(ServerLevel l,Entity e,long id){return updateObservedRadarAim(l,e,id);}
'''+guard+'\n}'
    gate=method(read('network/AirborneRackFirePacket.java'),'static boolean stableRadarShot(')
    out[BASE+'network/AirborneRackFirePacket.java']='''package com.yourname.radaraddon.network;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
public class AirborneRackFirePacket {
 public static boolean gate(AirborneRadarBlockEntity r,long id){return stableRadarShot(r,id);}
'''+gate+'\n}'
    fcr=read('network/FcrWeaponActionPacket.java')
    parts=[method(fcr,x) for x in ('public static Entity tagNearby(ServerLevel sl, BlockPos rackPos, long targetShipId) {',
      'public static Entity tagNearby(ServerLevel sl, BlockPos rackPos, long targetShipId, BlockPos airborneRadarPos)',
      'public static Entity bindAirborneEntity(')]
    out[BASE+'network/FcrWeaponActionPacket.java']='''package com.yourname.radaraddon.network;
import net.minecraft.server.level.*; import net.minecraft.core.*; import net.minecraft.world.entity.*; import net.minecraft.world.phys.*;
import com.yourname.radaraddon.MissileGuidanceSystem;
public class FcrWeaponActionPacket {
 private static void stampClusterGps(ServerLevel l,Entity e,long id){}
'''+ '\n'.join(parts)+'\n}'
    seek=method(read('guidance/SeekerBrain.java'),'private static void pushTrack(')
    out[BASE+'guidance/SeekerBrain.java']='''package com.yourname.radaraddon.guidance;
import net.minecraft.server.level.*; import net.minecraft.world.entity.*; import net.minecraft.world.phys.*; import net.minecraft.nbt.*;
import com.yourname.radaraddon.guidance.aam.*;
public class SeekerBrain {
 public static boolean enabled(){return true;} public static int snapStaleTicks(){return 10;}
 public static Vec3 gimbalWorldDir(Entity e,Vec3 v){return v;} public static void noteRf(Entity e,boolean seen){var r=MissileSeekerRuntime.get(e.getUUID());r.lastRfSeen=seen;}
 public static void push(ServerLevel l,Entity e,GuidanceContractSpec c,AamSeekerResult r){pushTrack(l,e,c,r);}
'''+seek+'\n}'
    scan=read('radar/SensorScanOps.java')
    signatures=('public static RadarFrame seekerFrame(', 'public static RadarFrame virtualAirborneFrame(',
                'private static RadarQuery mobileQuery(', 'private static SensorBody[] mobileOverlays(',
                'public static void fillJamFields(')
    out[BASE+'radar/SensorScanOps.java']='''package com.yourname.radaraddon.radar;
import java.util.*; import net.minecraft.server.level.*; import net.minecraft.world.phys.*;
import com.yourname.radaraddon.sensor.*; import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.*; import com.yourname.radaraddon.ew.AiGroundEwIndex;
public class SensorScanOps {
'''+ '\n'.join(method(scan,s) for s in signatures)+'\n}'
    return out

HARNESS=r'''
package com.yourname.radaraddon;
import java.util.*;
import net.minecraft.core.*; import net.minecraft.server.level.*; import net.minecraft.world.entity.*; import net.minecraft.world.phys.*;
import com.yourname.radaraddon.radar.*; import com.yourname.radaraddon.sensor.*;
import com.yourname.radaraddon.guidance.*; import com.yourname.radaraddon.guidance.aam.*;
import com.yourname.radaraddon.ai.acm.*; import com.yourname.radaraddon.block.entity.*;
import com.yourname.radaraddon.network.*; import com.yourname.radaraddon.vs2.*;
public final class GuidanceProbe {
 static int checks;
 static void require(boolean condition,String name){checks++;if(!condition)throw new AssertionError(name);}
 static void near(double a,double b,String name){require(Math.abs(a-b)<1e-6,name+" "+a+" != "+b);}
 static void sample(AirborneTrackFile f,long id,double x,long tick){f.observe(id,x,100,0,20,0,0,tick,false,false,.95f,4.0,4f,1f);}
 static AirborneTrackFile stable(long key,long id,double x,long tick){
  AirborneTrackFile f=new AirborneTrackFile();f.setSourceKey(key);f.setRevisitTicks(3);f.setCapturePolicy(2,3);
  sample(f,id,x,tick);f.requestCapture(id,tick);sample(f,id,x+3,tick+3);return f;
 }
 static RadarSpan span(long id,double x,long tick){return new RadarSpan(id,0f,1f,100f,101f,1f,1f,x,100,0,
  20,0,0,10,4,10,400,"air",false,true,false,.95f,48,4,0,false,4,1,tick);}
 static RadarFrame frame(long id,double x,long tick){return new RadarFrame(List.of(span(id,x,tick)),List.of(),SensorQuality.empty(),List.of());}
 static AirborneRadarBlockEntity receiver(ServerLevel l,BlockPos p,long key,long id,double x,long start){
  AirborneRadarBlockEntity r=new AirborneRadarBlockEntity(l);r.pos=p;l.blocks.put(p,r);r.tracks.setSourceKey(key);
  r.tracks.setRevisitTicks(3);r.tracks.setCapturePolicy(2,3);sample(r.tracks,id,x,start);r.tracks.requestCapture(id,start);sample(r.tracks,id,x+3,start+3);r.locks.add(id);return r;
 }
 static void sensorAt(ServerLevel l){SensorCore.snapshot=new SensorSnapshot(l.now);}
 public static void main(String[] args){
  ServerLevel l=new ServerLevel();l.now=103;
  BlockPos source=new BlockPos(1,100,0);AirborneRadarBlockEntity r=receiver(l,source,11,7,1000,100);
  RadarObservation observation=r.getRadarObservation(7);require(observation.stable(),"real track fixture reached stable from two actual samples");
  require(AirborneRackFirePacket.gate(r,7),"actual packet gate accepts stable exact receiver");
  require(!AirborneRackFirePacket.gate(r,99),"packet target substitution denied");
  r.ready=false;require(!AirborneRackFirePacket.gate(r,7),"packet RF readiness required");r.ready=true;
  AirborneRadarBlockEntity candidate=new AirborneRadarBlockEntity(l);sample(candidate.tracks,7,1000,103);candidate.locks.add(7L);
  require(!AirborneRackFirePacket.gate(candidate,7),"selection without capture cannot fire");
  r.tracks.releaseCapture(7);require(!AirborneRackFirePacket.gate(r,7),"released capture cannot fire");
  r.tracks.requestCapture(7,103);sample(r.tracks,7,1006,106);l.now=106;require(AirborneRackFirePacket.gate(r,7),"reacquisition requires a new confirming sample");

  Entity missile=new Entity(l);missile.launchOwner=71;RadarRegistry.locks.put(source,7L);
  require(WeaponAssignment.findNearestLock(l,new Vec3(1,100,0)).shipId()==7,"real assignment lookup uses stable receiver");
  WeaponLockHit hit=new WeaponLockHit(7,GuidanceMode.PROPORTIONAL,null,false,TrackFileSource.AIRBORNE_RADAR,source);
  require(WeaponAssignment.assign(l,missile,hit)==7,"actual assignment succeeds with measured track");
  near(missile.nbt.getDouble("target_x"),1006,"launch initial coordinate is measured");
  require(VsShipCache.truthReads==0,"launch never reads target truth");
  long trackId=missile.nbt.getLong(TrackFile.NBT_TRACK_ID);
  TrackFile.touchKinematics(l,trackId,new Vec3(88888,88888,88888),new Vec3(888,888,888),10,4,10);
  var predicted=MissileGuidanceSystem.resolveTargetPrediction(l,missile,trackId,7);
  near(predicted.center().x,1006,"actual MGS prediction method ignores global overwritten target truth");
  require(VsShipCache.truthReads==0,"MGS observation path never invokes truth supplier");
  missile.nbt.putDouble("target_x",-1);require(ServerEvents.refresh(l,missile,7),"actual native-refresh guard owns RF");
  near(missile.nbt.getDouble("target_x"),1006,"native event writes observed coordinate");
  SeekerBrain.push(l,missile,GuidanceContract.fromEntity(missile),AamSeekerResult.ok());
  near(missile.nbt.getDouble("x_target"),1006,"actual seeker push does not read global byShip truth");

  Entity pending=new Entity(l);pending.launchOwner=0;
  RadarGuidanceLink.beginAirborneLaunch(source,7);
  try {require(RadarGuidanceLink.ensureBound(l,pending,7)!=null,"native Join binds explicit pending source even with no launchShip");}
  finally {RadarGuidanceLink.endAirborneLaunch();}
  Entity exact=new Entity(l);MissileGuidanceSystem.requireBound=true;
  require(FcrWeaponActionPacket.bindAirborneEntity(l,exact,7,source)==exact,"actual spawn handoff retains same entity");
  near(exact.nbt.getDouble("target_x"),1006,"exact spawn handoff writes measured aim");
  require(MissileGuidanceSystem.registers==1,"source bound before native register");
  Entity foreign=new Entity(l);l.entities.add(foreign);
  require(FcrWeaponActionPacket.tagNearby(l,source,7,source)==null,"missing exact RF spawn cannot hijack nearby missile");
  require(l.entityQueries==0,"RF fallback does not enumerate unrelated projectiles");
  require(!RadarGuidanceLink.bound(foreign),"unrelated entity remains untouched");
  Entity afterScope=new Entity(l);require(RadarGuidanceLink.ensureBound(l,afterScope,7)==null,"launch scope cleared after finally");

  r.tracks.setSourceKey(22);sample(r.tracks,7,5000,107);r.tracks.requestCapture(7,107);sample(r.tracks,7,5003,110);l.now=110;
  RadarObservation remembered=RadarGuidanceLink.platform(l,missile,7);
  require(remembered!=null&&!remembered.stable()&&!remembered.fresh(),"antenna replacement retains only bounded memory");
  require(remembered.x<2000,"replacement receiver cannot teleport old missile's estimate");
  RadarGuidanceLink.bindAirborneLaunch(l,missile,source,7);
  require(RadarGuidanceLink.platform(l,missile,7).sourceKey==11,"late handoff cannot replace original source identity");
  l.now=300;require(RadarGuidanceLink.platform(l,missile,7)==null,"source memory expires from true measurement time");

  // AI consumes the same evaluated point/time/error, not a second extrapolation or new random noise.
  AirborneTrackFile f=stable(31,31,2000,400);RadarObservation base=f.observation(31,403);
  AcmTrack track=new AcmTrack(31);track.update(AcmObservation.radar(base.at(420)));
  for(long now:new long[]{420,421,430,450,462,500,560}){
   AcmContact contact=track.contact(now);RadarObservation expected=base.at(now);
   require(contact!=null,"AI track survives common memory "+now);near(contact.x,expected.x,"AI uses one shared extrapolation "+now);
   near(contact.vx,expected.vx/20,"AI velocity units "+now);near(contact.uncertainty,expected.positionErrorMeters,"AI uncertainty "+now);
   require(contact.lastSeenTick==403,"AI getter cannot refresh measurement age "+now);
   track.update(AcmObservation.radar(base.at(now)));require(track.lastSeen()==403,"repeated memory report keeps original timestamp "+now);
  }
  require(track.contact(563)==null,"AI RF memory drops at shared 160 tick TTL");
  AcmTrack visual=new AcmTrack(88);visual.update(new AcmObservation(88,1,2,3,1,0,0,1,0,0,2,AcmObservation.VISUAL,400));
  near(visual.contact(405).x,6,"visual source retains legacy independent behavior");

  l.now=603;AirborneRadarBlockEntity physical=receiver(l,source,44,9,3000,600);
  com.yourname.radaraddon.airborne.AirborneCrewBus.radar.put(91L,source);
  AcmRadar ai=new AcmRadar(91);AcmPerception perception=new AcmPerception();
  require(ai.tick(l,source,91,new Vec3(0,100,0),new Vec3(1,0,0),new Vec3(50,0,0),50,perception,l.now,20,9)==9,"real AI reports stable own radar lock");
  near(perception.contacts(l.now).get(0).x,3003,"real AI reports measured position without second noise");
  require(VsShipCache.truthReads==0,"real AI lock update never uses target cache");
  physical.ready=false;require(!ai.canFire(l,9),"queued launch rechecks current RF loss");
  int oldQueries=SensorCore.queries;ai.tick(l,source,91,new Vec3(0,100,0),new Vec3(1,0,0),new Vec3(50,0,0),50,perception,l.now,40,9);
  require(SensorCore.queries==oldQueries,"disabled fitted receiver never gets virtual backup");
  l.blocks.remove(source);ai.tick(l,source,91,new Vec3(0,100,0),new Vec3(1,0,0),50,perception,l.now,60,9);
  require(SensorCore.queries==oldQueries,"unloaded fitted receiver never gets virtual backup");
  ai.release(l,source,91);com.yourname.radaraddon.airborne.AirborneCrewBus.radar.clear();

  AcmRadar virtual=new AcmRadar(92);AcmPerception virtualPerception=new AcmPerception();long held=0;
  l.now=697;virtual.tick(l,source,92,new Vec3(0,100,0),new Vec3(1,0,0),new Vec3(70,2,-3),70,virtualPerception,l.now,1,9);
  require(com.yourname.radaraddon.ew.AiGroundEwIndex.activations==0,"missing virtual measurement does not trigger EW source");
  for(int step=0;step<=8;step++){
   l.now=700+step*5;sensorAt(l);SensorCore.next=frame(9,3000+step*5,l.now);
   held=virtual.tick(l,source,92,new Vec3(0,100,0),new Vec3(1,0,0),new Vec3(70,2,-3),70,virtualPerception,l.now,step*5,9);
  }
  require(held==9&&virtual.canFire(l,9),"virtual AI requires actual samples and capture interval");
  require(com.yourname.radaraddon.ew.AiGroundEwIndex.activations==1,"first measured virtual capture triggers EW once, not every tick");
  require(com.yourname.radaraddon.ew.AiGroundEwIndex.victim==92&&com.yourname.radaraddon.ew.AiGroundEwIndex.target==9,"virtual EW trigger passes actual receiver and captured target");
  near(SensorCore.last.referenceRangeM,10000,"AI uses shared airborne reference");
  near(SensorCore.last.observerVx,70,"AI Doppler uses real velocity");near(SensorCore.last.observerVy,2,"AI vertical velocity retained");
  require(SensorCore.last.maxRange>10000,"query envelope is not a reference-distance hard cap");
  require(SensorCore.last.targetBudget==256,"AI work is budget bounded");
  Entity aiMissile=new Entity(l);aiMissile.launchOwner=92;
  require(RadarGuidanceLink.ensureBound(l,aiMissile,9)!=null,"native AI launch resolves only its own receiver picture");
  near(RadarGuidanceLink.effective(l,aiMissile,9).x,3040,"AI missile gets AI's measured position");
  l.now=741;virtual.tick(l,source,92,new Vec3(0,100,0),new Vec3(1,0,0),new Vec3(70,2,-3),70,virtualPerception,l.now,41,0);
  require(com.yourname.radaraddon.ew.AiGroundEwIndex.activations==1,"release does not retrigger EW");
  l.now=742;virtual.tick(l,source,92,new Vec3(0,100,0),new Vec3(1,0,0),new Vec3(70,2,-3),70,virtualPerception,l.now,42,9);
  require(com.yourname.radaraddon.ew.AiGroundEwIndex.activations==2,"capture of an existing measured contact triggers first request branch once");
  virtual.release(l,source,92);require(!AcmRadarPicture.hasReceiver(l,92),"AI release cleans receiver registry");

  // Two active seekers observe independently; source failure does not disable a stable autonomous seeker.
  l.now=803;AirborneRadarBlockEntity carrier=receiver(l,source,55,17,1000,800);
  Entity active=new Entity(l);active.position=new Vec3(80,100,0);active.velocity=new Vec3(5,0,0);
  RadarGuidanceLink.bindAirborneLaunch(l,active,source,17);carrier.ready=false;
  AamProfile profile=AamProfile.of(AamKind.ARH_FOX3_MED);
  int priorIngest=SensorPlatform.ingests;
  sensorAt(l);SensorCore.next=frame(17,200,803);
  var result=AamSeekerLogic.evaluate(l,active,new Vec3(1000,100,0),new Vec3(20,0,0),profile,
    GuidanceContract.fromGuidanceMode(0,17,GuidanceMode.PROPORTIONAL,false,null,false),AamSeekerPhaseContext.of(true));
  require(!result.datalinkFresh(),"first active return is capture, not instant stable");
  l.now=806;sensorAt(l);SensorCore.next=frame(17,203,806);
  result=AamSeekerLogic.evaluate(l,active,new Vec3(1000,100,0),new Vec3(20,0,0),profile,
    GuidanceContract.fromGuidanceMode(0,17,GuidanceMode.PROPORTIONAL,false,null,false),AamSeekerPhaseContext.of(true));
  require(result.datalinkFresh(),"stable active seeker guides without platform illumination");
  near(SensorCore.last.referenceRangeM,profile.seekerRange(),"active reference belongs to missile");
  near(SensorCore.last.referenceProcGain,1,"active calibration does not inherit aircraft processing");
  require(Double.isNaN(SensorCore.last.altObsM),"active receiver does not inherit carrier altitude gain");
  near(SensorCore.last.ox,80,"active query origin is missile");near(SensorCore.last.observerVx,100,"missile blocks per tick converted to m/s");
  require(SensorPlatform.ingests==priorIngest,"active seeker does not ingest terrain per missile");
  near(RadarGuidanceLink.effective(l,active,17).x,203,"active estimate replaces carrier memory");
  Entity other=new Entity(l);RadarGuidanceLink.observeSeeker(l,other,17,frame(17,600,806));
  near(RadarGuidanceLink.effective(l,other,17).x,600,"other missile has independent receiver estimate");
  near(RadarGuidanceLink.effective(l,active,17).x,203,"other missile cannot refresh first seeker");
  Vec3 measured=RadarGuidanceLink.position(RadarGuidanceLink.effective(l,active,17));
  require(SeekerTrackError.apply(l,active,measured,profile,result)==measured,"no second jammer/waveform noise on measured aim");
  int queries=SensorCore.queries;AamSeekerLogic.evaluate(l,active,measured,new Vec3(20,0,0),profile,
    GuidanceContract.fromGuidanceMode(0,17,GuidanceMode.PROPORTIONAL,false,null,false),AamSeekerPhaseContext.of(true));
  require(SensorCore.queries==queries,"same tick seeker query is not repeated");
  l.now=820;SensorCore.snapshot=new SensorSnapshot(800);
  require(SensorScanOps.seekerFrame(l,active,active.position,active.velocity.scale(20),new Vec3(1,0,0),18,2700,17).spans.isEmpty(),"stale snapshot cannot fall back to true cone visibility");
  require(VsShipCache.truthReads==0,"all managed guidance/AI paths stayed off target truth");
  // Assembly launch identity is exact and stays independent of another wingman and nearby radar.
  l.now=903;
  var wing=new com.yourname.radaraddon.wingman.LoyalWingmanEntity(l);
  wing.radar=receiver(l,new BlockPos(80,100,0),700,27,4000,900);
  long wingId=com.yourname.radaraddon.wingman.WingmanContactRegistry.idOf(wing.getUUID());
  com.yourname.radaraddon.wingman.WingmanContactRegistry.LOADED.put(wingId,wing);
  Entity round=new Entity(l);round.launchOwner=wingId;
  RadarGuidanceLink.beginWingmanLaunch(wing,27);
  try {
   require(WeaponAssignment.assignFromRadarNear(l,round)==27,"pending wingman target precedes unrelated nearest radar");
   near(round.nbt.getDouble("target_x"),4003,"wingman native join receives measured initial aim");
   require(round.launchOwner==wingId,"RF source does not rewrite native wingman owner");
  } finally {RadarGuidanceLink.endWingmanLaunch();}
  require(RadarGuidanceLink.bound(round),"wingman exact source attached during native Join");
  near(RadarGuidanceLink.platform(l,round,27).x,4003,"wingman own receiver selected");
  Entity automatic=new Entity(l);automatic.launchOwner=wingId;
  require(RadarGuidanceLink.ensureBound(l,automatic,27,true).sourceKey==700,"native launch contact id resolves exact wingman");
  wing.radar.ready=false;
  require(!RadarGuidanceLink.platform(l,round,27).stable(),"wingman power loss produces memory");
  wing.radar=receiver(l,new BlockPos(80,100,0),701,27,9000,900);
  require(!RadarGuidanceLink.platform(l,round,27).stable(),"replacement carried receiver cannot refresh old missile source");
  near(RadarGuidanceLink.platform(l,round,27).x,4003,"replacement observation cannot overwrite old measured memory");
  com.yourname.radaraddon.wingman.WingmanContactRegistry.LOADED.remove(wingId);l.now=1100;
  require(RadarGuidanceLink.platform(l,round,27)==null,"missing wingman source memory expires");
  require(VsShipCache.truthReads==0,"wingman source never queries target truth");
  l.live=false;require(WeaponAssignment.findNearestLock(l,Vec3.ZERO)==null,"fake level rejected before receiver enumeration");
  System.out.println("PASS "+checks+" production guidance/AI observation assertions; full classes + explicit real-method adapters");
 }
}
'''

PARSER=r'''
import java.util.*; import javax.tools.*; import com.sun.source.util.JavacTask;
public class GuidanceSyntaxProbe {public static void main(String[] paths)throws Exception{
 JavaCompiler c=ToolProvider.getSystemJavaCompiler();DiagnosticCollector<JavaFileObject>d=new DiagnosticCollector<>();
 try(var fm=c.getStandardFileManager(d,null,null)){
  var t=(JavacTask)c.getTask(null,fm,d,List.of("-proc:none"),null,fm.getJavaFileObjectsFromStrings(Arrays.asList(paths)));
  for(var unused:t.parse()){}
  if(d.getDiagnostics().stream().anyMatch(x->x.getKind()==Diagnostic.Kind.ERROR)){for(var x:d.getDiagnostics())System.err.println(x);throw new AssertionError("syntax");}
  System.out.println("PASS Java syntax: "+paths.length+" production files (not Forge ABI)");
 }
}}
'''

def main() -> None:
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root',type=Path,default=Path(__file__).resolve().parents[3]);args=parser.parse_args()
    root=args.root.resolve(); source=root/'src/main/java'/BASE
    java=shutil.which('java')
    if java is None: raise SystemExit('BLOCKED: Java compiler runtime unavailable')
    adapter=adapters(root)
    mgs=(source/'MissileGuidanceSystem.java').read_text();srv=(source/'ServerEvents.java').read_text()
    launch=(source/'network/AirborneRackFirePacket.java').read_text();pilot=(source/'ai/acm/AcmPilot.java').read_text()
    assert 'SharedTargetPredictSnap snap = resolveTargetPrediction(level, missile, trackIdFinal, shipIdFinal)' in mgs
    assert 'if (updateObservedRadarAim(level, missile, shipId)) return;' in srv
    assert launch.index('!stableRadarShot(launchRadar, targetId)') < launch.index('RackMunitionLaunch.fireCombined')
    assert 'bindAirborneEntity(sl, spawned, pendingShip, rfRadarPos)' in launch
    assert 'RadarGuidanceLink.beginAirborneLaunch(rfRadarPos, targetId)' in launch
    assert 'if (rfRadarPos != null) com.yourname.radaraddon.guidance.RadarGuidanceLink.endAirborneLaunch()' in launch
    assert '(!AcmKinds.radar(kind) || radar.canFire(sl, target))' in pilot
    assert 'SearchEchoQuality.ofAir' not in (source/'guidance/aam/AamSeekerLogic.java').read_text()
    assert 'VsShipCache' not in (source/'ai/acm/AcmRadar.java').read_text()
    with tempfile.TemporaryDirectory(prefix='radar-guidance-probe-') as temp:
        tmp=Path(temp);src=tmp/'src';classes=tmp/'classes';classes.mkdir()
        for p in PRODUCTION:
            origin=source/p
            if not origin.is_file(): raise SystemExit('BLOCKED: missing production source '+str(origin))
            target=src/BASE/p;target.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(origin,target)
        for p,body in (FIXTURES|adapter|{BASE+'GuidanceProbe.java':HARNESS,'GuidanceSyntaxProbe.java':PARSER}).items():
            target=src/p;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(body,encoding='utf-8')
        files=[str(p) for p in src.rglob('*.java')]
        subprocess.run([java,'-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-d',str(classes),*files],check=True)
        subprocess.run([java,'-cp',str(classes),'com.yourname.radaraddon.GuidanceProbe'],check=True)
        syntax=list(PRODUCTION)+['MissileGuidanceSystem.java','ServerEvents.java','guidance/SeekerBrain.java',
            'network/AirborneRackFirePacket.java','network/FcrWeaponActionPacket.java','radar/SensorScanOps.java',
            'ai/acm/AcmPilot.java','ai/acm/AcmBrain.java']
        subprocess.run([java,'-cp',str(classes),'GuidanceSyntaxProbe',*[str(source/p) for p in syntax]],check=True)
    print('PASS production call-site guards; LIMIT: fixture/method-adapter boundary, no full Forge build/game flight')
if __name__=='__main__': main()
