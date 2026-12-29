#!/usr/bin/env python3
"""Execute actual wingman scan, external receiver, fire/salvo and navigation consumers.

WingmanSensorTick, RadarGuidanceLink and observation/track classes are whole production
sources. The actual external BE methods, WingmanOps native-launch callers, ISR/WEZ,
carrot and leader-navigation methods are copied verbatim into explicit API shells.
Native ContraptionRackAccess entity creation, Minecraft world and EO/power are boundary
fixtures; this is not a complete Forge build or a flight/weapon-envelope certification.
"""
from __future__ import annotations
import argparse
import shutil
import subprocess
import tempfile
from pathlib import Path
import guidance_probe as g

BASE=g.BASE
FIX=dict(g.FIXTURES)
FIX.pop(BASE+'wingman/WingmanSensorTick.java',None)
def put(path,body): FIX[path+'.java']=body
def mod(path,body):
    package=path.rsplit('/',1)[0] if '/' in path else ''
    put(BASE+path,'package com.yourname.radaraddon'+('.'+package.replace('/','.') if package else '')+';\n'+body)

put('net/minecraft/world/level/Level','''package net.minecraft.world.level;public class Level {
 public boolean isClientSide;public boolean isClientSide(){return isClientSide;}public long getGameTime(){return 0;}}
''')
FIX['net/minecraft/core/BlockPos.java']=FIX['net/minecraft/core/BlockPos.java'].replace(
 'public record BlockPos(int x,int y,int z) {','public record BlockPos(int x,int y,int z) { public static final BlockPos ZERO=new BlockPos(0,0,0);')
FIX['net/minecraft/world/phys/Vec3.java']=FIX['net/minecraft/world/phys/Vec3.java'].replace('public class Vec3 {','''public class Vec3 {
 public double horizontalDistanceSqr(){return x*x+z*z;}public double horizontalDistance(){return Math.sqrt(horizontalDistanceSqr());}
 public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.x()+.5,p.y()+.5,p.z()+.5);}''')
FIX['net/minecraft/world/entity/Entity.java']=FIX['net/minecraft/world/entity/Entity.java'].replace('public UUID getUUID()', '''public double getX(){return position.x;}public double getY(){return position.y;}public double getZ(){return position.z;}
 public double distanceToSqr(Entity e){return position.distanceToSqr(e.position());}public UUID getUUID()''')
FIX['net/minecraft/server/level/ServerLevel.java']=FIX['net/minecraft/server/level/ServerLevel.java'].replace('public long getGameTime()', 'public net.minecraft.world.entity.Entity getEntity(int id){return null;}public long getGameTime()')
put('net/minecraft/network/chat/Component','package net.minecraft.network.chat;public class Component {public static Component literal(String s){return new Component();}}')
put('net/minecraft/server/level/ServerPlayer','''package net.minecraft.server.level;public class ServerPlayer extends net.minecraft.world.entity.player.Player {
 public ServerPlayer(ServerLevel l){super(l);}public void displayClientMessage(net.minecraft.network.chat.Component c,boolean b){} }
''')
put('net/minecraft/util/Mth','''package net.minecraft.util;public class Mth {public static float sin(float v){return (float)Math.sin(v);}public static float cos(float v){return (float)Math.cos(v);}
 public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}}''')
mod('IffRegistry','''public class IffRegistry {public static final java.util.Map<Long,Integer> CODES=new java.util.HashMap<>();
 public static int get(net.minecraft.server.level.ServerLevel l,long id){return CODES.getOrDefault(id,0);}
 public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long own,long target){int a=get(l,own);return a!=0&&a==get(l,target);}}''')
mod('vs2/VS2ReflectionHelper','''public class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return l!=null&&l.live;}
 public static Object getShipManagingPos(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return 99L;}
 public static long getShipId(Object ship){return (Long)ship;}
 public static Object getShipById(net.minecraft.server.level.ServerLevel l,long id){return VsShipCache.get(l,id).orElse(null);}
 public static net.minecraft.world.phys.Vec3 getShipPos(Object ship){return ((VsShipCache.CachedShip)ship).pos();}
 public static net.minecraft.world.phys.Vec3 getShipVelocity(Object ship){return ((VsShipCache.CachedShip)ship).vel();}
 public static net.minecraft.world.phys.Vec3 getShipForward(Object ship){return new net.minecraft.world.phys.Vec3(0,0,1);}}
''')
mod('vs2/VsShipCache','''import java.util.*;import net.minecraft.world.phys.*;import net.minecraft.server.level.*;import net.minecraft.core.*;
public class VsShipCache {public static int truthReads;public static final Map<Long,CachedShip> FRIENDS=new HashMap<>();
 public record CachedShip(Vec3 pos,Vec3 vel){public Vec3 predictedPos(long t){return pos;}public double dx(){return 10;}public double dy(){return 4;}public double dz(){return 10;}}public static void update(ServerLevel l){}
 public static Optional<CachedShip> get(ServerLevel l,long id){truthReads++;if(!FRIENDS.containsKey(id))throw new AssertionError("hostile target truth read "+id);return Optional.of(FRIENDS.get(id));}
 public static Vec3 getBlockWorldPos(ServerLevel l,BlockPos p){return Vec3.atCenterOf(p);}public static Vec3 getRadarWorldPos(ServerLevel l,BlockPos p){return getBlockWorldPos(l,p);}}
''')
mod('carrier/CarrierSteer','''public class CarrierSteer {public static float yawFromDir(double x,double z){return (float)Math.toDegrees(Math.atan2(-x,z));}
 public static float shortestDeltaYaw(float a,float b){return (b-a+540)%360-180;}}''')
mod('wingman/WingmanPower','public class WingmanPower {public static boolean canFly(LoyalWingmanEntity w){return w!=null&&w.power;}}')
mod('wingman/WingmanMode','public enum WingmanMode {FOLLOW,GPS,ORBIT,RTB,HOLD}')
mod('wingman/WingmanPodProfile','public enum WingmanPodProfile {CRUISE,STRIKE,LOYAL}')
mod('wingman/WingmanBehaviorKind','public enum WingmanBehaviorKind {ESCORT,ISR,SHOOTER}')
mod('wingman/WingmanOrbit','''import net.minecraft.world.phys.Vec3;public class WingmanOrbit {public static final double ISR_HEIGHT=20,ISR_RADIUS=56;
 public static void invalidate(LoyalWingmanEntity w){}public static Vec3 aim(LoyalWingmanEntity e,Vec3 c,double a,double b){return c;}}''')
mod('observer/ReplayCombatHooks','public class ReplayCombatHooks {public static void wingman(Object... args){}}')
mod('radar/OwnAirframe','public class OwnAirframe {public static boolean isOwn(Object level,long own,long target){return own==target;}}')
mod('radar/ScanContext','''import net.minecraft.world.phys.Vec3;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import com.yourname.radaraddon.wingman.*;
public class ScanContext {public Vec3 origin;public long ownShipId,measurementKey;public boolean dishBound=true,feedOk=true;public AirborneRadarProfile profile;
 public static AirborneRadarProfile lastProfile;public static ScanContext forWingman(ServerLevel l,LoyalWingmanEntity w,long own,Vec3 p,AirborneRadarProfile fit,BlockPos ant,long key){
  var c=new ScanContext();c.origin=p;c.ownShipId=own;c.profile=fit;lastProfile=fit;c.measurementKey=key^w.getUUID().getLeastSignificantBits()^((long)fit.id<<40);return c;}}
''')
mod('sensor/SensorCore','public class SensorCore {public static SensorSnapshot snapshot=new SensorSnapshot(100);public static boolean enabled=true;public static boolean enabled(){return enabled;}}')
mod('sensor/RadarJamRules','public class RadarJamRules {public static boolean suppressed(RadarJamVerdict j){return j!=null&&!j.qualityBased&&(j.forcedBlind||(j.inBeam?!j.hdn:j.dome));}}')
mod('block/entity/AesaArrayBlockEntity','''public class AesaArrayBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public com.yourname.radaraddon.radar.AirborneRadarProfile fit=com.yourname.radaraddon.radar.AirborneRadarProfile.AESA;
 public com.yourname.radaraddon.radar.AirborneRadarProfile radarProfile(){return fit;}}
''')
mod('LaserPodRackScan','''import net.minecraft.core.BlockPos;public class LaserPodRackScan {
 public record Slot(BlockPos pos,byte kind,boolean loaded,int count){public Slot selectedRail(int r,byte expected){return r==1&&(expected==0||expected==kind)?this:null;}}
 public static boolean isRadarSeekerKind(byte k){return k==12||k==13||k==15||k==16||k==88||k==9;}
 public static boolean isLaserSeekerKind(byte k){return k==1;}public static boolean isDualModeBombKind(byte k){return false;}
 public static boolean isAtgmDualKind(byte k){return false;}public static void invalidateCacheNear(BlockPos p){} }
''')

mod('network/NetworkGuards','public class NetworkGuards {public static final int DEFAULT_BLOCK_RANGE=64;public static boolean near=true;public static boolean requireNearBlock(Object... a){return near;}}')
mod('eo/EoWingmanStations','''public class EoWingmanStations {public static Device resolve(Object... a){return null;}public static class Device {
 public net.minecraft.core.BlockPos eoSelectedRack(){return null;}public String tryFireSelectedRack(Object p){return "";}}}''')
mod('block/entity/LaserTargetingPodBlockEntity','''public class LaserTargetingPodBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public Device eo(){return new Device();}public static class Device {public boolean laserLive(Object l,long t){return false;}public long sourceId(){return 1;}public int laserCode(){return 1;}public int laserGroup(){return 1;}}
 public void setLockedShipId(long id){}public boolean isLasing(){return false;}public long getLockedShipId(){return 0;}}''')
mod('guidance/LaserSpotGuidance','''public class LaserSpotGuidance {public static void beginBind(Object... a){}public static net.minecraft.world.entity.Entity lastBound(){return null;}public static void endBind(){}}''')
mod('wingman/DroneStationIndex','''public class DroneStationIndex {public static final java.util.List<LoyalWingmanEntity> live=new java.util.ArrayList<>();public static java.util.List<LoyalWingmanEntity> findAll(Object... args){return live;}}''')
mod('wingman/DroneStationBlockEntity','''public class DroneStationBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public long lock;public net.minecraft.world.phys.Vec3 gps;
 public void setFireAsk(boolean b){}public void setLockShipId(long t){lock=t;}public void setGps(net.minecraft.world.phys.Vec3 p,long id){gps=p;}public void setMode(WingmanMode m){} }
''')
mod('airborne/PendingPgBind','''public class PendingPgBind {public static net.minecraft.world.phys.Vec3 aim;public static long target;public static net.minecraft.world.entity.Entity entity;
 public static void begin(net.minecraft.world.phys.Vec3 p,long id){aim=p;target=id;entity=null;}public static net.minecraft.world.entity.Entity spawned(){return entity;}public static void end(){aim=null;target=0;}}
''')
mod('BreadMissileVsSafety','''public class BreadMissileVsSafety {public static final String NBT_LAUNCH_SHIP="launch_ship";
 public static boolean isSameAsLaunchShip(net.minecraft.world.entity.Entity e,long id){return id!=0&&launchShipId(e)==id;}
 public static long launchShipId(net.minecraft.world.entity.Entity e){return e==null?0:e.getPersistentData().getLong(NBT_LAUNCH_SHIP);}}
''')
mod('guidance/SeekerBrain','''import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
public class SeekerBrain {
 public static boolean enabled(){return true;} public static Vec3 gimbalWorldDir(Entity e,Vec3 v){return v;}
 public static void noteRf(Entity e,boolean seen){MissileSeekerRuntime.get(e.getUUID()).lastRfSeen=seen;}
}''')
mod('item/LaserPointerOps','public class LaserPointerOps {public static final String NBT_LAUNCH_IFF="launch_iff";}')
mod('bread/cannon/ContraptionRackAccess','''import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.*;import com.yourname.radaraddon.wingman.*;import com.yourname.radaraddon.guidance.*;
public class ContraptionRackAccess {public static int fires;public static boolean fail,throwOnFire;public static Entity last;
 public static void collectOn(LoyalWingmanEntity w,List<LaserPodRackScan.Slot> out){out.addAll(w.racks);}
 public static boolean tryFireOn(ServerLevel l,LoyalWingmanEntity w,BlockPos p){return tryFireOn(l,w,p,0,(byte)0);}
 public static boolean tryFireOn(ServerLevel l,LoyalWingmanEntity w,BlockPos p,int rail,byte expected){
  fires++;if(throwOnFire)throw new IllegalStateException("native fixture failure");if(fail)return false;
  WingmanContactRegistry.beginLaunch(w);try{Entity e=new Entity(l);e.position=w.position();WingmanContactRegistry.stampActiveLaunch(e);
   com.yourname.radaraddon.airborne.PendingPgBind.entity=e;
   if(WingmanOps.radarSeekerKind(w.racks.get(0).kind()))WeaponAssignment.assignFromRadarNear(l,e);
   last=e;return true;
  }finally{WingmanContactRegistry.endLaunch();}}
}
''')

BE_HEADER='''package com.yourname.radaraddon.block.entity;
import java.util.*;import net.minecraft.world.level.Level;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.radar.*;import com.yourname.radaraddon.sensor.*;
public class AirborneRadarBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public enum AirborneMode {TWS,STT,HMS}public AirborneMode mode=AirborneMode.TWS;public Level level;
 public final AirborneTrackFile tracks=new AirborneTrackFile();private final AirborneTrackFile trackFile=tracks;
 public final List<Long> locks=new ArrayList<>();private final List<Long> lockedShipIds=locks;
 private final List<Long> candidateShipIds=new ArrayList<>();private final List<AirborneRadarTarget> searchResults=new ArrayList<>();
 private final Map<Long,Long> decoyHoldUntil=new HashMap<>();private final Map<Long,Boolean> burnByTarget=new HashMap<>();private final Map<Long,Integer> missCounts=new HashMap<>();
 private boolean powered=true,rfReady,externalReceiver,profileKnown,scanVolumeConfigured,lockPainted;private int paintSerial;
 private long externalReceiverTick=Long.MIN_VALUE,externalOwnShipId;private int externalRevisitTicks=20;private Vec3 externalRadarOrigin;
 private float scanAzHalf=60,scanElHalf=20;private AirborneRadarProfile radarProfile=AirborneRadarProfile.MECHANICAL_PD;
 private RadarFrame lastSensorFrame;private RadarJamVerdict lastJam=RadarJamVerdict.NONE;public long receiverKey=11;
 public AirborneRadarBlockEntity(Level l){level=l;}public Level getLevel(){return level;}public void setLevel(Level l){level=l;}
 public long getRadarReceiverKey(){return receiverKey;}public boolean isPowered(){return powered;}
 public long getPrimaryRadarLockId(){return locks.isEmpty()?0:locks.get(0);}public List<Long> getRadarLockedShipIds(){return new ArrayList<>(locks);}
 public List<AirborneRadarTarget> getSearchResults(){return new ArrayList<>(searchResults);}public List<Long> getCandidates(){return new ArrayList<>(candidateShipIds);}
 public com.yourname.radaraddon.GuidanceMode getGuidanceMode(){return com.yourname.radaraddon.GuidanceMode.PROPORTIONAL;}
 public net.minecraft.core.BlockPos getRadarSourceEmitter(long id){return null;}private void setChanged(){}
 private boolean isIffFriend(ServerLevel l,long own,long id){return com.yourname.radaraddon.IffRegistry.isFriend(l,own,id);}
 public void lock(long id,ServerLevel l){throw new AssertionError("external receiver routed physical lock");}private void unlockAll(ServerLevel l){throw new AssertionError("external receiver routed physical unlock");}
'''

ENTITY_HEADER='''package com.yourname.radaraddon.wingman;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.Level;import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.vs2.*;import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
public class LoyalWingmanEntity extends net.minecraft.world.entity.Entity {
 public static class Assembly {public final Map<BlockPos,net.minecraft.world.level.block.entity.BlockEntity> presentBlockEntities=new LinkedHashMap<>();}
 public Assembly assembly=new Assembly();public final List<com.yourname.radaraddon.LaserPodRackScan.Slot> racks=new ArrayList<>();
 public List<AirborneRadarTarget> lastSearch=List.of();public long lastRadarScanGameTime=Long.MIN_VALUE;public Level lastRadarScanLevel;public com.yourname.radaraddon.block.entity.AesaArrayBlockEntity lastRadarAntenna;public long radarAntennaBindingKey;
 public boolean power=true,crashing,fireAsk;public int stationIff=7,lockEntityId,slotIndex,reacqTicks;public long lockShipId,orbitLockId,lastStickGameTime=-1000;
 public float yaw,pitch;public Vec3 lastLeadWorld=Vec3.ZERO,gps=Vec3.ZERO;public BlockPos stationPos=new BlockPos(1,2,3);
 public WingmanPodProfile podProfile=WingmanPodProfile.CRUISE;public WingmanMode mode=WingmanMode.GPS;public WingmanBehaviorKind behavior=WingmanBehaviorKind.ISR;
 public LoyalWingmanEntity(ServerLevel l){super(l);}public Assembly getContraption(){return assembly;}public BlockPos stationBlock(){return stationPos;}
 public boolean isCrashing(){return crashing;}public WingmanPodProfile podProfile(){return podProfile;}public void setPodProfile(WingmanPodProfile p){podProfile=p;}
 public WingmanMode getMode(){return mode;}public void setMode(WingmanMode m){mode=m;}public void setBehavior(WingmanBehaviorKind b){behavior=b;}
 public void setGps(Vec3 p){gps=p;}public double cruiseAltOr(double h){return h;}public Vec3 homeWorld(){return new Vec3(3,100,3);}public Vec3 stationForward(){return new Vec3(1,0,0);}
'''

HARNESS=r'''
package com.yourname.radaraddon;
import java.util.*;import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import net.minecraft.world.phys.*;
import com.yourname.radaraddon.wingman.*;import com.yourname.radaraddon.block.entity.*;import com.yourname.radaraddon.radar.*;import com.yourname.radaraddon.sensor.*;
import com.yourname.radaraddon.guidance.*;import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;import com.yourname.radaraddon.vs2.*;
public class WingmanProbe {
 static int n;static void ok(boolean v,String t){n++;if(!v)throw new AssertionError(t);}static void near(double a,double b,String t){ok(Math.abs(a-b)<1e-6,t+" "+a+" != "+b);}
 static RadarFrame frame(long id,double z,long tick){return new RadarFrame(List.of(new RadarSpan(id,0,1,1,2,1,1,0,100,z,0,0,20,10,4,10,400,"air",false,true,false,.95f,48,4,0,false,4,1,tick)),List.of(),SensorQuality.empty(),List.of());}
 static LoyalWingmanEntity wing(ServerLevel l,long key,AirborneRadarProfile fit){var w=new LoyalWingmanEntity(l);w.position=new Vec3(0,100,0);
  var b=new AirborneRadarBlockEntity(l);b.receiverKey=key;w.assembly.presentBlockEntities.put(new BlockPos(1,0,0),b);
  var a=new AesaArrayBlockEntity();a.fit=fit;a.pos=new BlockPos(2,0,0);w.assembly.presentBlockEntities.put(a.pos,a);
  w.racks.add(new LaserPodRackScan.Slot(new BlockPos(3,0,0),(byte)12,true,1));w.lockShipId=42;
  WingmanContactRegistry.LOADED.put(WingmanContactRegistry.idOf(w.getUUID()),w);return w;}
 static void scan(ServerLevel l,LoyalWingmanEntity w,double z,long tick){l.now=tick;SensorScanOps.raw=frame(42,z,tick);SensorScanOps.shown=frame(999,99999,tick);WingmanSensorTick.scan(l,w);}
 public static void main(String[] args){
  ServerLevel l=new ServerLevel();IffRegistry.CODES.put(99L,7);var w=wing(l,100,AirborneRadarProfile.AESA);DroneStationIndex.live.add(w);WingmanOps.selected=w;
  scan(l,w,9000,100);var b=WingmanSensorTick.radarOn(w);
  ok(b.getRadarObservation(42)!=null,"real scan raw measurement enters external BE");ok(b.getRadarObservation(999)==null,"held shown frame cannot create samples");
  near(b.getRadarObservation(42).z,9000,"measurement beyond former 4km retained");ok(!b.isPrimaryLockStable(),"first wingman return only acquires");
  int queries=SensorScanOps.calls;WingmanSensorTick.scan(l,w);ok(SensorScanOps.calls==queries,"station and controller same tick do not query twice");
  var player=new ServerPlayer(l);var station=w.stationBlock();l.blocks.put(station,new DroneStationBlockEntity());
  ok(!WingmanOps.tryFireFromStation(l,player,station,w.racks.get(0).pos(),0,(byte)0),"actual native launch caller rejects acquisition");ok(ContraptionRackAccess.fires==0,"unstable gate is before native creation");
  scan(l,w,9020,120);ok(WingmanSensorTick.stableObservation(w,42)!=null,"second measured sample completes actual AESA capture policy");
  ok(WingmanOps.tryFireFromStation(l,player,station,w.racks.get(0).pos(),0,(byte)0),"actual caller permits stable shot");
  Entity shot=ContraptionRackAccess.last;near(shot.getPersistentData().getDouble("target_z"),9020,"native synchronous launch gets measured aim");
  ok(BreadMissileVsSafety.launchShipId(shot)==WingmanContactRegistry.idOf(w.getUUID()),"native launch owner stays exact wingman contact");
  near(RadarGuidanceLink.platform(l,shot,42).z,9020,"missile reads exact carried receiver");
  w.power=false;queries=SensorScanOps.calls;WingmanSensorTick.scan(l,w);
  ok(SensorScanOps.calls==queries,"same-tick loss edge does not create another RF query");
  ok(!WingmanSensorTick.observation(w,42).fresh(),"instant battery loss becomes memory before next scan");
  ok(WingmanSensorTick.stableObservation(w,42)==null,"battery loss immediately revokes fire solution");ok(!RadarGuidanceLink.platform(l,shot,42).stable(),"battery loss immediately revokes datalink freshness");
  ok(!WingmanOps.tryFireFromStation(l,player,station,w.racks.get(0).pos(),0,(byte)0),"actual fire rejects powered-off receiver");
  w.power=true;ok(WingmanSensorTick.stableObservation(w,42)==null,"same-tick power restoration cannot resurrect confirmed capture");w.crashing=true;ok(WingmanSensorTick.stableObservation(w,42)==null,"crash early-return cannot retain stable fire");w.crashing=false;
  l.now=121;SensorScanOps.fail=true;WingmanSensorTick.scan(l,w);SensorScanOps.fail=false;
  ok(!b.isRfReady()&&!b.getRadarObservation(42).fresh(),"query exception degrades receiver immediately without truth fallback");
  scan(l,w,9040,140);scan(l,w,9060,160);ok(WingmanSensorTick.stableObservation(w,42)!=null,"fresh samples reacquire after query loss");
  l.now=170;var aged=WingmanSensorTick.picture(w);ok(aged.get(0).memoryAge()==10,"station picture ages between scan ticks");near(aged.get(0).pos().z,9070,"picture uses single bounded extrapolation");
  l.now=191;ok(WingmanSensorTick.picture(w).get(0).captureState()==AirborneCaptureState.MEMORY,"missed heartbeat shows memory even if BE was not ticked");
  l.now=321;ok(WingmanSensorTick.picture(w).isEmpty(),"old lastSearch is not transmitted past observation TTL");
  var second=wing(l,200,AirborneRadarProfile.AESA);scan(l,second,300,400);scan(l,second,320,420);
  ok(WingmanSensorTick.stableObservation(w,42)==null,"sibling scan cannot refresh first wingman's track");
  long key=WingmanSensorTick.observation(second,42).sourceKey;var ant=(AesaArrayBlockEntity)second.assembly.presentBlockEntities.get(new BlockPos(2,0,0));ant.fit=AirborneRadarProfile.SAPFIR_23;
  ok(WingmanSensorTick.stableObservation(second,42)==null,"hardware profile change immediately invalidates old capture");scan(l,second,340,440);
  ok(ScanContext.lastProfile==AirborneRadarProfile.SAPFIR_23,"scanner passes actual carried model");ok(WingmanSensorTick.observation(second,42).sourceKey!=key,"profile swap creates separate receiver track file");
  ok(WingmanSensorTick.stableObservation(second,42)==null,"Sapfir first measurement not granted AESA capture");
  scan(l,second,360,460);scan(l,second,380,480);scan(l,second,400,500);ok(WingmanSensorTick.stableObservation(second,42)!=null,"Sapfir requires four samples and sixty ticks");
  ok(WingmanBehaviors.wez(second,l),"actual shooter WEZ consumes measured stable point");
  second.power=false;ok(!WingmanBehaviors.wez(second,l),"RF shooter refuses memory despite in-range estimate");second.power=true;ok(WingmanSensorTick.stableObservation(second,42)==null,"power restoration waits for new reliable samples");
  scan(l,second,420,520);scan(l,second,440,540);scan(l,second,460,560);scan(l,second,480,580);
  ok(WingmanSensorTick.stableObservation(second,42)!=null,"Sapfir reacquires through four new observations after loss");
  Vec3 isr=WingmanBehaviors.isrPoint(second,l);near(isr.z,480,"actual ISR follows measured target");
  WingmanAirController.carrot(second);near(second.gps.z,480,"actual GPS carrot follows measured target");
  IffRegistry.CODES.put(55L,7);VsShipCache.FRIENDS.put(55L,new VsShipCache.CachedShip(new Vec3(12,100,34),new Vec3(3,0,4)));
  second.podProfile=WingmanPodProfile.LOYAL;second.lockShipId=55;near(second.followAnchor().z,34,"friendly lead keeps cooperative navigation");near(second.loyalLeadVel().x,3,"friendly lead keeps cooperative velocity");
  second.lockShipId=42;near(second.followAnchor().z,480,"hostile LOYAL designation uses own measurement");near(second.loyalLeadVel().z,20,"hostile lead velocity is measured");
  var third=wing(l,300,AirborneRadarProfile.AESA);third.lockShipId=42;DroneStationIndex.live.clear();DroneStationIndex.live.add(third);DroneStationIndex.live.add(second);
  int before=ContraptionRackAccess.fires;ok(WingmanOps.salvo(l,player,station),"actual salvo can fire one stable receiver");ok(ContraptionRackAccess.fires==before+1,"salvo skips unmeasured sibling");
  WingmanOps.selected=second;ContraptionRackAccess.throwOnFire=true;
  try {WingmanOps.tryFireFromStation(l,player,station,second.racks.get(0).pos(),0,(byte)0);throw new AssertionError("expected native fixture failure");}
  catch(IllegalStateException expected){}finally{ContraptionRackAccess.throwOnFire=false;}
  ok(com.yourname.radaraddon.airborne.PendingPgBind.target==0,"native failure clears pending target scope");
  ok(RadarGuidanceLink.ensureBound(l,new Entity(l),42,false)==null,"native failure clears exact RF receiver scope");
  com.yourname.radaraddon.network.NetworkGuards.near=false;
  ok(!WingmanOps.tryFireFromStation(l,player,station,second.racks.get(0).pos(),0,(byte)0),"native fire keeps station proximity guard");com.yourname.radaraddon.network.NetworkGuards.near=true;
  ok(!WingmanOps.tryFireFromStation(l,player,station,new BlockPos(99,0,0),0,(byte)0),"rack outside own assembly rejected before launch");
  ok(!WingmanOps.radarSeekerKind((byte)88)&&!WingmanOps.radarSeekerKind((byte)13)&&!WingmanOps.radarSeekerKind((byte)16)&&!WingmanOps.radarSeekerKind((byte)15)&&!WingmanOps.radarSeekerKind((byte)1),"IR/ARM/laser keep independent launch contracts");
  second.racks.set(0,new LaserPodRackScan.Slot(new BlockPos(3,0,0),(byte)13,true,1));second.power=false;
  ok(WingmanOps.tryFireFromStation(l,player,station,second.racks.get(0).pos(),0,(byte)0),"IR native route not blocked by RF capture gate");
  ok(!RadarGuidanceLink.bound(ContraptionRackAccess.last),"IR route not stamped as RF source");
  var core=wing(l,400,AirborneRadarProfile.AESA);scan(l,core,800,700);scan(l,core,820,720);
  ok(WingmanSensorTick.stableObservation(core,42)!=null,"control receiver stable before disabling core");
  SensorCore.enabled=false;WingmanSensorTick.scan(l,core);
  ok(WingmanSensorTick.picture(core).get(0).captureState()==AirborneCaptureState.MEMORY,"FCR picture instantly shows core-disabled memory");
  SensorCore.enabled=true;ok(WingmanSensorTick.stableObservation(core,42)==null,"core re-enable cannot revive old capture");
  scan(l,core,840,740);scan(l,core,860,760);long oldSource=WingmanSensorTick.observation(core,42).sourceKey;
  var replacement=new AesaArrayBlockEntity();replacement.fit=AirborneRadarProfile.AESA;replacement.pos=new BlockPos(4,0,0);
  core.assembly.presentBlockEntities.remove(new BlockPos(2,0,0));core.assembly.presentBlockEntities.put(replacement.pos,replacement);
  ok(WingmanSensorTick.stableObservation(core,42)==null,"same-profile antenna replacement immediately loses capture");
  scan(l,core,880,780);ok(WingmanSensorTick.observation(core,42).sourceKey!=oldSource,"antenna binding nonce separates replacement source");
  ok(WingmanSensorTick.stableObservation(core,42)==null,"replacement requires its own confirmation samples");
  System.out.println("PASS "+n+" actual wingman scan/external-BE/launch/navigation assertions; native creation/MC boundary fixtures");
 }
}
'''

def assemble(root: Path):
    source=root/'src/main/java'/BASE
    be=(source/'block/entity/AirborneRadarBlockEntity.java').read_text()
    markers=('public AirborneRadarProfile getRadarProfile(', 'public boolean isRfReady(', 'public RadarObservation getRadarObservation(',
     'public RadarObservation getPrimaryRadarObservation(', 'public boolean isPrimaryLockStable(', 'private void applyRadarProfile(',
     'private void acceptMeasuredFrame(', 'public void ingestExternalRadarFrame(', 'private void rebuildSearchResults(',
     'public void forceLockId(', 'private void removeLockInternal(', 'public int getMaxCandidates(')
    mod('block/entity/AirborneRadarBlockEntity','')
    FIX[BASE+'block/entity/AirborneRadarBlockEntity.java']=BE_HEADER+'\n'.join(g.method(be,m) for m in markers)+'\n}'
    entity=(source/'wingman/LoyalWingmanEntity.java').read_text()
    FIX[BASE+'wingman/LoyalWingmanEntity.java']=ENTITY_HEADER+'\n'.join(g.method(entity,m) for m in (
     'public Vec3 followAnchor(', 'public Vec3 loyalLeadForward(', 'public Vec3 loyalLeadVel()'))+'\n}'
    ops=(source/'wingman/WingmanOps.java').read_text()
    mod('wingman/WingmanOps','''import java.util.*;import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;import com.yourname.radaraddon.*;import com.yourname.radaraddon.block.entity.*;import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.network.NetworkGuards;import com.yourname.radaraddon.guidance.RadarGuidanceLink;import com.yourname.radaraddon.radar.RadarObservation;import com.yourname.radaraddon.vs2.*;
public class WingmanOps {public static LoyalWingmanEntity selected;
 public static boolean isStationBlock(Object... x){return true;}public static LoyalWingmanEntity resolveWingman(Object... x){return selected;}
 private static boolean inEo(Object x){return false;}public static long lockOf(Object... x){return 42;}
 private static List<LoyalWingmanEntity> commandTargets(Object... x){return DroneStationIndex.live;}
'''+ '\n'.join(g.method(ops,m) for m in ('public static boolean tryFireFromStation(ServerLevel sl, ServerPlayer player, BlockPos stationPos, BlockPos rackPos, int rail, byte expected)',
     'public static boolean salvo(', 'public static boolean radarSeekerKind(', 'public static Vec3 shipWorld(', 'public static boolean chaseLockedShip('))+'\n}')
    behaviors=(source/'wingman/WingmanBehaviors.java').read_text()
    mod('wingman/WingmanBehaviors','''import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.LaserPodRackScan;import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
public class WingmanBehaviors {public static final double ISR_STANDOFF=56,WEZ_MIN=18,WEZ_MAX=560;public static final float WEZ_CONE=55;
 public static boolean wez(LoyalWingmanEntity e,ServerLevel l){return inWez(e,l);}
'''+ '\n'.join(g.method(behaviors,m) for m in ('public static Vec3 isrPoint(', 'private static boolean inWez(', 'public static LaserPodRackScan.Slot firstReady('))+'\n}')
    controller=(source/'wingman/WingmanAirController.java').read_text()
    mod('wingman/WingmanAirController','''import net.minecraft.world.phys.Vec3;public class WingmanAirController {
 public static Vec3 holdRacetrack(LoyalWingmanEntity e){return new Vec3(-1,100,-1);}public static void carrot(LoyalWingmanEntity e){refreshLockCarrot(e);}
'''+g.method(controller,'private static void refreshLockCarrot(')+'\n}')
    flight=(source/'wingman/WingmanFlight.java').read_text()
    mod('wingman/WingmanFlight','import net.minecraft.world.phys.Vec3;import net.minecraft.util.Mth;public class WingmanFlight {\n'+g.method(flight,'public static Vec3 fromYawPitch(')+'\n}')
    scan=(source/'radar/SensorScanOps.java').read_text()
    mod('radar/SensorScanOps','''import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.sensor.*;import com.yourname.radaraddon.block.entity.*;
public class SensorScanOps {public static RadarFrame raw=RadarFrame.empty(),shown=RadarFrame.empty();public static int calls;public static boolean fail;
 public static RadarFrame seekerFrame(ServerLevel l,net.minecraft.world.entity.Entity e,Vec3 p,Vec3 v,Vec3 d,double cone,double range,long id){return RadarFrame.empty();}
 public static RadarFrame[] fillAirborneDwell(AirborneRadarBlockEntity b,ServerLevel l,ScanContext c,boolean air){calls++;if(fail)throw new IllegalStateException("query boundary failure");return new RadarFrame[]{raw,shown};}
'''+g.method(scan,'public static List<AirborneRadarTarget> toAirborne(RadarFrame frame, Vec3 origin, RadarJamVerdict jam)')+'\n'+g.method(scan,'private static int observationState(')+'\n}')
    contact=(source/'wingman/WingmanContactRegistry.java').read_text()
    mod('wingman/WingmanContactRegistry','''import java.util.*;import net.minecraft.world.entity.Entity;import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.BreadMissileVsSafety;import com.yourname.radaraddon.IffRegistry;import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
public class WingmanContactRegistry {public static final long ID_PREFIX=0x574D000000000000L;public static final String NBT_HOST_SHIP="host_ship";
 private static final ThreadLocal<LoyalWingmanEntity> ACTIVE_LAUNCH=new ThreadLocal<>();private static final double ACTIVE_LAUNCH_MAX_RANGE_SQR=1024;
 public static final Map<Long,LoyalWingmanEntity> LOADED=new HashMap<>();
 public static LoyalWingmanEntity resolveLaunch(ServerLevel l,long id){var w=ACTIVE_LAUNCH.get();if(w!=null&&idOf(w.getUUID())==id&&w.level()==l&&w.isAlive())return w;
 w=LOADED.get(id);return w!=null&&w.level()==l&&w.isAlive()?w:null;}
'''+ '\n'.join(g.method(contact,m) for m in ('public static boolean isWingmanId(', 'public static long idOf(', 'public static long hostShipOf(',
     'public static void stampLaunch(', 'public static void beginLaunch(', 'public static void endLaunch(', 'public static boolean stampActiveLaunch('))+'\n}')
    return source

def main():
    ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('--root',type=Path,default=Path(__file__).resolve().parents[3]);root=ap.parse_args().root.resolve()
    source=assemble(root);java=shutil.which('java')
    fcr=g.method((source/'wingman/WingmanOps.java').read_text(),'public static AirborneFcrDataPacket buildFcrPacket(')
    assert 'targets = WingmanSensorTick.picture(wm)' in fcr and 'targets = wm.lastSearch' not in fcr
    if not java:raise SystemExit('BLOCKED: no Java compiler runtime')
    production=[p for p in g.PRODUCTION if not p.startswith(('ai/','guidance/aam/'))]
    # Keep the real link/assignment contracts and shared observation implementation; no unrelated seeker loop.
    production=[p for p in production if p not in ('guidance/SharedTargetPredict.java',)]
    production+=['wingman/WingmanSensorTick.java','guidance/aam/AamProfile.java','fleet/FleetRackKinds.java']
    production+=['sensor/RadarTargetClass.java','sensor/RadarAltitudeGain.java']
    # Dependencies of complete RGL/WeaponAssignment are explicit API fixtures already supplied by guidance_probe.
    for p in ('guidance/SharedTargetPredict.java',):production.append(p)
    with tempfile.TemporaryDirectory(prefix='radar-wingman-probe-') as tmp:
        out=Path(tmp);src=out/'src';classes=out/'classes';classes.mkdir()
        for p in production:
            dest=src/BASE/p;dest.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(source/p,dest)
        # The sensor-loop fixture in the base probe requires no compilation here. Supply only its API boundary.
        mod('ai/acm/AcmRadarPicture','public class AcmRadarPicture {public static boolean hasReceiver(Object... a){return false;}public static com.yourname.radaraddon.radar.RadarObservation observation(Object... a){return null;}}')
        for p,body in (FIX|{BASE+'WingmanProbe.java':HARNESS,'GuidanceSyntaxProbe.java':g.PARSER}).items():
            dest=src/p;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(body)
        subprocess.run([java,'-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-d',str(classes),*[str(p) for p in src.rglob('*.java')]],check=True)
        subprocess.run([java,'-cp',str(classes),'com.yourname.radaraddon.WingmanProbe'],check=True)
        syntax=['wingman/'+s+'.java' for s in ('WingmanSensorTick','WingmanOps','WingmanBehaviors','WingmanAirController','LoyalWingmanEntity','DroneStationBlockEntity')]
        subprocess.run([java,'-cp',str(classes),'GuidanceSyntaxProbe',*[str(source/p) for p in syntax]],check=True)
    print('PASS actual wingman consumer methods; LIMIT: explicit world/native creation fixtures, no Forge/in-game trial')
if __name__=='__main__':main()
