#!/usr/bin/env python3
"""Execute the real receiver -> query -> kernel calibration path.

Full production ScanContext (including all real constructors), RadarQueryWindow,
RadarAperture, RadarBand, SensorRf, profiles and pure kernel classes are compiled.
Only the selected production SensorScanOps methods are extracted verbatim into
an adapter shell. Explicit MC/VS/BE/cache boundary fixtures count loaded-table
reads and reject chunk-loading calls. This is not a full Forge ABI/game test.
"""
from __future__ import annotations

import argparse
import shutil
import subprocess
import tempfile
from pathlib import Path

from guidance_probe import BASE, FIXTURES as GUIDANCE_FIXTURES, method
from kernel_probe import SOURCES, SEAL_STUB

FIXTURES: dict[str, str] = {}
for name in ('org/jetbrains/annotations/Nullable', 'net/minecraft/world/level/Level',
             'net/minecraft/world/level/block/entity/BlockEntity', 'net/minecraft/resources/ResourceKey',
             'net/minecraft/core/BlockPos', 'net/minecraft/world/phys/Vec3'):
    FIXTURES[name+'.java'] = GUIDANCE_FIXTURES[name+'.java']
FIXTURES['net/minecraft/resources/ResourceLocation.java']='package net.minecraft.resources;public record ResourceLocation(String key){}'
FIXTURES['net/minecraft/resources/ResourceKey.java']='package net.minecraft.resources;public record ResourceKey<T>(String key){public ResourceLocation location(){return new ResourceLocation(key);}}'
FIXTURES['net/minecraft/core/BlockPos.java'] = FIXTURES['net/minecraft/core/BlockPos.java'].replace(
    'public record BlockPos(int x,int y,int z) {',
    'public record BlockPos(int x,int y,int z) { public static final BlockPos ZERO=new BlockPos(0,0,0);')
FIXTURES['net/minecraft/world/phys/Vec3.java'] = FIXTURES['net/minecraft/world/phys/Vec3.java'].replace(
    'public class Vec3 {', '''public class Vec3 {
 public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
 public double horizontalDistanceSqr(){return x*x+z*z;} public double horizontalDistance(){return Math.sqrt(horizontalDistanceSqr());}''')
FIXTURES['net/minecraft/util/Mth.java'] = '''package net.minecraft.util; public final class Mth {
 public static float sin(float v){return (float)Math.sin(v);}public static float cos(float v){return (float)Math.cos(v);}
 public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}
 public static float clamp(float v,float lo,float hi){return Math.max(lo,Math.min(hi,v));}
 public static int clamp(int v,int lo,int hi){return Math.max(lo,Math.min(hi,v));}}
'''
FIXTURES['net/minecraft/server/level/ServerLevel.java'] = '''package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {
 public long now=100; public String dimension="fixture"; public int chunkLoads;
 public long getGameTime(){return now;} public long getSeed(){return 123;}
 public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension(){return new net.minecraft.resources.ResourceKey<>(dimension);}
 public Object getChunk(int x,int z){chunkLoads++;throw new AssertionError("receiver forced chunk load");}
 public Object getBlockEntity(net.minecraft.core.BlockPos p){throw new AssertionError("unexpected world BE lookup");}
}
'''

def mod(path: str, body: str) -> None:
    package = path.rsplit('/',1)[0] if '/' in path else ''
    FIXTURES[BASE+path+'.java'] = 'package com.yourname.radaraddon'+('.'+package.replace('/','.') if package else '')+';\n'+body

mod('combat/CombatRangeConfig', 'public class CombatRangeConfig {public static final int SEARCH_MIN_EFFECTIVE=16,SEARCH_MAX=64000;}')
mod('RadarSeaMask', '''public class RadarSeaMask {public static final int MAX_DEPTH_BELOW_SEA=4;
 public static int seaLevel(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p){return 63;}
 public static boolean isSearchRadarFlooded(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p){return false;}}''')
mod('IffRegistry', 'public class IffRegistry {public static int get(net.minecraft.server.level.ServerLevel l,long id){return id==99?7:0;}}')
mod('ew/AiGroundEwIndex', '''public class AiGroundEwIndex {public static int calls; public static boolean active=true;
 public static boolean isJammed(net.minecraft.server.level.ServerLevel l,long own,net.minecraft.world.phys.Vec3 p){calls++;return active;}}''')
mod('radar/SensorPlatform', 'public class SensorPlatform {public static long dimKey(net.minecraft.server.level.ServerLevel l){return l.dimension.hashCode();}}')
mod('radar/RadarAltitude', 'public class RadarAltitude {public static double shipAltM(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos b,net.minecraft.world.phys.Vec3 p){return p.y-63;}}')
mod('radar/RadarTerrainLos', 'public class RadarTerrainLos {public static float clarity(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){throw new AssertionError("terrain fallback not part of receiver wiring");}}')
mod('radar/RadarFeedOps', 'public class RadarFeedOps {public static final float DEFAULT_GHZ=3,DEFAULT_HPBW=90;}')
mod('radar/RadarWaveQuality', 'public class RadarWaveQuality {public static float dwellHalf(float v){return v;}}')
mod('radar/RadarAntennaMotion', 'public class RadarAntennaMotion {public static double spinHeading(long tick){return 0;}}')
mod('radar/OwnAirframe', 'public class OwnAirframe {public static long[] members(net.minecraft.server.level.ServerLevel l,long id){return new long[]{id,100};}}')
mod('radar/RadarSetState', 'public class RadarSetState {public double searchRadius=8000,sectorCtr=0,sectorHalf=30;public boolean tws;}')
mod('radar/RadarSetHost', '''public interface RadarSetHost {RadarSetState radarSet();com.yourname.radaraddon.RadarBand getRadarBand();float peekLastScanHeading();}''')
mod('sensor/SensorCore', '''public class SensorCore {public static boolean iff=true; public static boolean enabled(){return true;}
 public static boolean iffInSnapshot(){return iff;} public static SensorSnapshot snapshot(long key){throw new AssertionError("receiver adapter must not fetch snapshots");}}''')
mod('vs2/VsShipCache', r'''import java.util.*; import net.minecraft.server.level.ServerLevel; import net.minecraft.world.phys.Vec3;
public class VsShipCache {
 public static int allCalls,ownReads;public static final Map<ServerLevel,List<CachedShip>> LOADED=new HashMap<>();
 public static final Map<ServerLevel,CachedShip> OWN=new HashMap<>();
 public record CachedShip(long id,Vec3 pos,Vec3 vel,double dx,double dy,double dz){}
 public static List<CachedShip> all(ServerLevel l){allCalls++;return LOADED.getOrDefault(l,List.of());}
 public static Optional<CachedShip> get(ServerLevel l,long id){ownReads++;var s=OWN.get(l);if(s!=null&&s.id()==id)return Optional.of(s);throw new AssertionError("receiver read target truth "+id);}
 public static Vec3 getBlockWorldPos(ServerLevel l,net.minecraft.core.BlockPos p){return Vec3.atCenterOf(p);}
}
''')
mod('vs2/VS2ReflectionHelper', '''public class VS2ReflectionHelper {
 public static boolean isVS2Present(){return true;} public static boolean isLiveMinecraftLevel(Object l){return l instanceof net.minecraft.server.level.ServerLevel;}
 public static Object getShipManagingPos(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return VsShipCache.OWN.get(l);}
 public static long getShipId(Object o){return ((VsShipCache.CachedShip)o).id();}
 public static net.minecraft.world.phys.Vec3 getShipPos(Object o){return ((VsShipCache.CachedShip)o).pos();}
}''')
mod('carrier/GhostAircraftRegistry', '''import java.util.*; import net.minecraft.world.phys.Vec3;
public class GhostAircraftRegistry {public static int allCalls;public static final List<Ghost> LOADED=new ArrayList<>();
 public record Ghost(net.minecraft.resources.ResourceLocation dim,Vec3 pos){public Ghost(String dim,Vec3 pos){this(new net.minecraft.resources.ResourceLocation(dim),pos);}} public static List<Ghost> all(){allCalls++;return LOADED;}}
''')
mod('block/entity/AirborneRadarBlockEntity', '''import net.minecraft.world.phys.Vec3;
public class AirborneRadarBlockEntity {
 public enum AirborneMode {RWS,TWS,STT,SCR,HMS}
 public AirborneMode mode=AirborneMode.TWS;public long receiverKey=111,locked;public Vec3 observed;
 public float scrAz,scrEl; public AirborneMode getMode(){return mode;}public long getRadarReceiverKey(){return receiverKey;}
 public long getPrimaryRadarLockId(){return locked;} public Vec3 getObservedTargetPosition(long id){return observed;}
 public float getScrScanAngle(){return scrAz;} public float getScrScanEl(){return scrEl;} public float peekLastScanHeading(){return Float.NaN;}
}''')
mod('block/entity/AesaArrayBlockEntity', '''import net.minecraft.core.BlockPos; import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
public class AesaArrayBlockEntity {
 public static final float STT_HALF=8,SCR_HALF=25,GIMBAL_MAX=25;
 public AirborneRadarProfile profile=AirborneRadarProfile.AESA;public BlockPos pos=new BlockPos(1,63,0);
 public Vec3 center=new Vec3(0,63,0),bore=new Vec3(1,0,0); public AirborneRadarProfile radarProfile(){return profile;}
 public Vec3 worldCenter(){return center;}public Vec3 boresightWorld(){return bore;}public double headingDeg(){return Math.toDegrees(Math.atan2(bore.z,bore.x));}
 public BlockPos getBlockPos(){return pos;}
}''')
mod('block/entity/RadarAntennaBlockEntity', '''import net.minecraft.core.BlockPos;import net.minecraft.world.phys.Vec3;import com.yourname.radaraddon.RadarBand;
public class RadarAntennaBlockEntity {
 public boolean feed=true,operational=true;public int area=9;public float ghz=9.5f;
 public BlockPos pos=new BlockPos(2,63,0);public Vec3 origin=new Vec3(0,63,0),beam=new Vec3(1,0,0);
 public Vec3 feedWorldPos(){return origin;}public Vec3 viewVectorWorld(){return beam;}public float feedGhz(){return ghz;}
 public float searchHalfDeg(RadarBand b){return 12;}public double detectRange(){return 12000;}public BlockPos getBlockPos(){return pos;}
 public int apertureBlocks(){return area;}public double effectiveArea(){return area;}public boolean crewOperational(){return operational;}
 public boolean hasFeed(){return feed;}public double headingDegWorld(){return 0;}public float feedHpbw(){return 90;}
 public int apertureW(){return 3;}public int apertureH(){return 3;}
}''')
mod('block/entity/TrackingRadarBlockEntity', '''import com.yourname.radaraddon.RadarBand;
public class TrackingRadarBlockEntity {public RadarBand getRadarBand(){return RadarBand.X;}public float getAntennaAngle(){return 0;}
 public boolean isLocked(){return false;}public long getLockedShipId(){return 0;}public boolean hasDegradedCue(){return false;}public double getLockRange(){return 8000;}}
''')
mod('radar/AntennaIndex', '''import com.yourname.radaraddon.block.entity.*;
public class AntennaIndex {public static AesaArrayBlockEntity aesa;public static RadarAntennaBlockEntity mechanical;
 public static AesaArrayBlockEntity findAesaForConsole(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return aesa;}
 public static RadarAntennaBlockEntity findForConsole(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return mechanical;}}
''')
mod('wingman/LoyalWingmanEntity', '''public class LoyalWingmanEntity {
 public java.util.UUID id=java.util.UUID.randomUUID();public float yaw,pitch;
 public net.minecraft.world.phys.Vec3 position=net.minecraft.world.phys.Vec3.ZERO,velocity=new net.minecraft.world.phys.Vec3(1,2,3);
 public net.minecraft.world.phys.Vec3 position(){return position;}public net.minecraft.world.phys.Vec3 getDeltaMovement(){return velocity;}
 public java.util.UUID getUUID(){return id;}public net.minecraft.core.BlockPos blockPosition(){return net.minecraft.core.BlockPos.ZERO;}}
''')
WINGMAN_REGISTRY='''package com.yourname.radaraddon.wingman;
import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.resources.ResourceLocation;import net.minecraft.world.phys.Vec3;
public class WingmanContactRegistry {public static final long ID_PREFIX=0x574D000000000000L;public static int allCalls;
 public static final Map<Long,WingmanContact> BY_ID=new LinkedHashMap<>(){public Collection<WingmanContact> values(){allCalls++;return super.values();}};
 public static class WingmanContact {public ResourceLocation dim;public Vec3 pos;public WingmanContact(String dim,Vec3 p){this.dim=new ResourceLocation(dim);this.pos=p;}}
'''

mod('wingman/WingmanSensorTick', 'public class WingmanSensorTick {public static final float AZ_HALF=55,EL_HALF=18,RANGE=4000;}')

PRODUCTION = ('radar/ScanContext.java','radar/RadarQueryWindow.java','radar/RadarAperture.java',
              'radar/SensorRf.java','radar/AirborneRadarProfile.java','RadarBand.java')
METHODS = ('public static RadarQuery queryFrom(', 'public static void fillJamFields(',
           'private static void applyObservationModel(', 'private static void applyRf(',
           'private static double lambdaFor(', 'private static double prfFor(')

HARNESS = r'''
import java.util.*; import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.radar.*;import com.yourname.radaraddon.sensor.*;import com.yourname.radaraddon.block.entity.*;
import com.yourname.radaraddon.vs2.VsShipCache;import com.yourname.radaraddon.carrier.GhostAircraftRegistry;
public final class ReceiverAdapterProbe {
 static int checks;static void ok(boolean v,String name){checks++;if(!v)throw new AssertionError(name);}
 static void near(double v,double want,double e,String name){ok(Double.isFinite(v)&&Math.abs(v-want)<=e,name+" actual="+v+" expected="+want);}
 static ServerLevel level(){var l=new ServerLevel();var own=new VsShipCache.CachedShip(99,new Vec3(0,63,0),new Vec3(31,2,-4),12,4,12);
  VsShipCache.OWN.put(l,own);VsShipCache.LOADED.put(l,List.of(own));return l;}
 static RadarFrame echo(RadarQuery q,double range,double sigma){
  q.trace=new RadarDetectionTrace(42);
  var b=new SensorBody(42,q.ox+range,q.oy,q.oz,80,0,0,12,4,12,q.worldTick,
   new SensorFace[]{new SensorFace(0,0,0,-1,0,0,sigma)},false,false,false,"standard",0,0,0,0,1,0);
  var s=new SensorSnapshot(1,1,1,q.dimKey,q.worldTick,q.worldSeed,63,new SensorBody[]{b},SensorHeightGrid.empty(63),new SensorJamSource[0],SeenTerrainSlice.EMPTY,EmClimateSlice.EMPTY);
  return RadarKernel.query(s,q);
 }
 static void wiring(){
  ServerLevel l=level();BlockPos pos=new BlockPos(0,63,0);var be=new AirborneRadarBlockEntity();
  AntennaIndex.aesa=new AesaArrayBlockEntity();AntennaIndex.mechanical=null;
  ScanContext c=ScanContext.forAirborne(be,l,pos);RadarQuery q=SensorScanOps.queryFrom(c,l,RadarQueryMode.RWS);
  near(c.apertureEff,9,0,"real context default effective area");near(q.peakPower,.35,0,"real area maps to reference power");
  near(q.gain,18,0,"real area maps to reference gain");near(q.lambda,.03,0,"real X band wavelength");
  near(q.referenceRangeM,10000,0,"forAirborne -> observation reference");near(q.referenceSigmaM2,48,0,"standard sigma wired");
  near(q.procGain,900,0,"actual AESA processing");near(q.referenceProcGain,900,0,"reference processing");
  near(q.measurementPrecision,AirborneRadarProfile.AESA.precision,0,"actual profile precision");
  near(q.observerVx,31,0,"actual own velocity x");near(q.observerVy,2,0,"actual own velocity y");near(q.observerVz,-4,0,"actual own velocity z");
  ok(q.targetBudget==256&&q.ownId==99&&q.ownIff==7,"budget and own identity flow");
  ok(q.ownIds.length==2&&q.ownIds[1]==100,"attached airframe identity retained");
  ok(q.measurementKey==c.measurementKey&&q.measurementKey!=0,"receiver key flows to query");
  SensorScanOps.fillJamFields(q,l,99,c.origin,true,true);
  ok(!q.jamForcedBlind&&q.jamAirPlatform&&q.jamOwnIff==7,"unified RF keeps air jam identity without old forced blind");
  ok(com.yourname.radaraddon.ew.AiGroundEwIndex.calls==0,"unified RF does not call old blind oracle");
  RadarFrame frame=echo(q,10000,48);
  near(q.trace.sigma,48,1e-10,"actual production sigma");near(q.trace.margin,1,1e-10,"real receiver chain standard 10km margin one");
  near(q.trace.pd,1-Math.exp(-1),1e-10,"real chain continuous detect probability");
  ok(frame.spanOf(42)!=null&&frame.spanOf(42).measurementTick==l.now,"actual kernel produces dated measured span");
  near(q.trace.preEnvironmentSnr,.85,1e-10,"actual calibration S before environment");
  ScanContext beam=c.withBeam(new Vec3(1,.1,.1),3,4);RadarQuery bq=SensorScanOps.queryFrom(beam,l,RadarQueryMode.STT);
  near(bq.referenceRangeM,q.referenceRangeM,0,"withBeam retains reference");near(bq.peakPower,q.peakPower,0,"withBeam retains RF");
  near(bq.measurementPrecision,q.measurementPrecision,0,"withBeam retains precision");ok(bq.measurementKey==q.measurementKey,"withBeam retains receiver identity");
  near(bq.observerVx,31,0,"withBeam retains observer velocity");near(bq.halfAzDeg,3,0,"withBeam actual geometry az");near(bq.halfElDeg,4,0,"withBeam actual geometry el");
  ok(!bq.dwellPaint&&Double.isNaN(bq.prevHeadingDeg),"withBeam is a cell rather than swept arc");
  long base=c.measurementKey;be.receiverKey++;ok(ScanContext.forAirborne(be,l,pos).measurementKey!=base,"new receiver instance breaks old source key");be.receiverKey--;
  AntennaIndex.aesa.pos=new BlockPos(3,63,0);ok(ScanContext.forAirborne(be,l,pos).measurementKey!=base,"different antenna binding changes source key");
  AntennaIndex.aesa.pos=new BlockPos(1,63,0);l.dimension="second";ok(ScanContext.forAirborne(be,l,pos).measurementKey!=base,"dimension participates in receiver key");l.dimension="fixture";
  Set<Long> keys=new HashSet<>();
  for(int id=2;id<=8;id++){
   var fit=AirborneRadarProfile.fromId(id);AntennaIndex.aesa.profile=fit;
   for(var mode:new AirborneRadarBlockEntity.AirborneMode[]{AirborneRadarBlockEntity.AirborneMode.TWS,AirborneRadarBlockEntity.AirborneMode.STT,AirborneRadarBlockEntity.AirborneMode.SCR}){
    be.mode=mode;be.locked=42;be.observed=new Vec3(10000,63,0);be.scrAz=0;be.scrEl=0;
    var fitContext=ScanContext.forAirborne(be,l,pos);var fq=SensorScanOps.queryFrom(fitContext,l,mode==AirborneRadarBlockEntity.AirborneMode.STT?RadarQueryMode.STT:RadarQueryMode.RWS);
    near(fq.procGain,fit.procGain,0,"profile gain routed "+id+" "+mode);near(fq.measurementPrecision,fit.precision,0,"profile precision routed "+id+" "+mode);
    ok(fq.multiPrf==fit.multiPrf&&fq.targetBudget==256,"profile PRF/budget routed "+id+" "+mode);
    ok(fq.referenceRangeM==10000&&fq.maxRange>=40000,"no profile display hard cap "+id+" "+mode);
    if(mode==AirborneRadarBlockEntity.AirborneMode.TWS)keys.add(fq.measurementKey);
   }
  }
  ok(keys.size()==7,"profile change yields different source keys");
  AntennaIndex.aesa=null;AntennaIndex.mechanical=new RadarAntennaBlockEntity();be.mode=AirborneRadarBlockEntity.AirborneMode.TWS;
  for(var mode:new AirborneRadarBlockEntity.AirborneMode[]{AirborneRadarBlockEntity.AirborneMode.TWS,AirborneRadarBlockEntity.AirborneMode.STT,AirborneRadarBlockEntity.AirborneMode.SCR}){
   be.mode=mode;var mc=ScanContext.forAirborne(be,l,pos);var mq=SensorScanOps.queryFrom(mc,l,RadarQueryMode.RWS);
   near(mq.procGain,AirborneRadarProfile.MECHANICAL_PD.procGain,0,"real mechanical processing "+mode);
   near(mq.measurementPrecision,AirborneRadarProfile.MECHANICAL_PD.precision,0,"real mechanical precision "+mode);
   near(mq.lambda,SensorRf.lambdaGhz(9.5f),0,"mechanical uses actual feed frequency "+mode);
   ok(!mq.multiPrf&&mq.targetBudget==256&&mq.referenceRangeM==10000&&mq.maxRange>=40000,"mechanical observation model "+mode);
  }
  var legacy=ScanContext.forEcs(l,pos,AntennaIndex.mechanical,8000,0);var old=SensorScanOps.queryFrom(legacy,l,RadarQueryMode.RWS);
  ok(old.referenceRangeM==0&&old.targetBudget==0,"actual non-airborne context stays on legacy model");
  SensorScanOps.fillJamFields(old,l,99,legacy.origin,false,true);
  ok(old.jamForcedBlind&&com.yourname.radaraddon.ew.AiGroundEwIndex.calls==1,"legacy blind gate retained separately");
  ok(l.chunkLoads==0,"receiver construction never loads a chunk");
 }
 static void wingmen(){
  ServerLevel l=level();var wing=new com.yourname.radaraddon.wingman.LoyalWingmanEntity();
  wing.position=new Vec3(700,63,800);wing.yaw=0;wing.pitch=0;
  var fit=AirborneRadarProfile.SAPFIR_23;var antenna=new BlockPos(2,0,3);
  var c=ScanContext.forWingman(l,wing,99,wing.position,fit,antenna,1001);
  var q=SensorScanOps.queryFrom(c,l,RadarQueryMode.TWS);
  near(q.referenceRangeM,4000,0,"wingman 4km is its reference");ok(q.maxRange>4000,"wingman search window has no 4km hard cut");
  near(q.procGain,fit.procGain,0,"actual carried Sapfir processing");near(q.measurementPrecision,fit.precision,0,"actual carried Sapfir precision");
  near(q.headingDeg,90,1e-6,"Minecraft yaw 0 maps to +Z/+90 radar bearing");
  near(q.observerVx,20,0,"wingman delta x converted to m/s");near(q.observerVy,40,0,"wingman delta y converted to m/s");near(q.observerVz,60,0,"wingman delta z converted to m/s");
  long self=com.yourname.radaraddon.wingman.WingmanContactRegistry.idOf(wing.getUUID());
  ok(com.yourname.radaraddon.sensor.AirframeGraph.contains(q.ownIds,self),"wingman self contact excluded with host and subframes");
  ok(q.targetBudget==256&&q.measurementKey==c.measurementKey,"wingman bounded target budget and source wired");
  var other=new com.yourname.radaraddon.wingman.LoyalWingmanEntity();
  ok(ScanContext.forWingman(l,other,99,wing.position,fit,antenna,1001).measurementKey!=c.measurementKey,"same station sibling source isolated");
  ok(ScanContext.forWingman(l,wing,99,wing.position,fit,antenna,1002).measurementKey!=c.measurementKey,"carried receiver replacement isolated");
  ok(ScanContext.forWingman(l,wing,99,wing.position,AirborneRadarProfile.N001,antenna,1001).measurementKey!=c.measurementKey,"carried profile replacement isolated");
  wing.yaw=90;var rotated=ScanContext.forWingman(l,wing,99,wing.position,fit,antenna,1001);
  near(Math.abs(rotated.headingDeg),180,1e-4,"Minecraft yaw +90 points -X, not radar +Z");
  ok(l.chunkLoads==0,"wingman context never forces chunks");
 }
 static void windows(){
  for(int receivers:new int[]{2,4,8}){
   ServerLevel l=level();VsShipCache.allCalls=0;GhostAircraftRegistry.allCalls=0;GhostAircraftRegistry.LOADED.clear();
   var far=new VsShipCache.CachedShip(42,new Vec3(125000,2063,-3000),Vec3.ZERO,12,4,12);
   VsShipCache.LOADED.put(l,List.of(VsShipCache.OWN.get(l),far));
   for(int i=0;i<receivers;i++){
    Vec3 origin=new Vec3(i*100,63,0);double r=RadarQueryWindow.forReceiver(l,origin,10000);
    ok(r>40000&&r>origin.distanceTo(far.pos()),"far loaded target inside window "+receivers+"/"+i);
   }
   ok(VsShipCache.allCalls==1&&GhostAircraftRegistry.allCalls==1,"one full-index read per tick for "+receivers+" receivers");
   l.now++;RadarQueryWindow.forReceiver(l,Vec3.ZERO,10000);
   ok(VsShipCache.allCalls==2&&GhostAircraftRegistry.allCalls==2,"next tick refreshes bounds once "+receivers);
   ok(l.chunkLoads==0,"window never force loads for "+receivers+" receivers");
  }
  ServerLevel ghost=level();GhostAircraftRegistry.LOADED.clear();
  GhostAircraftRegistry.LOADED.add(new GhostAircraftRegistry.Ghost("fixture",new Vec3(90000,63,0)));
  GhostAircraftRegistry.LOADED.add(new GhostAircraftRegistry.Ghost("different",new Vec3(100000000,63,0)));
  double r=RadarQueryWindow.forReceiver(ghost,new Vec3(0,63,0),10000);
  ok(r>90000&&r<100000,"loaded ghost expands only its own dimension");
  int reads=VsShipCache.allCalls;near(RadarQueryWindow.forReceiver(ghost,new Vec3(Double.NaN,0,0),10000),40000,0,"invalid origin bounded fallback");
  ok(VsShipCache.allCalls==reads,"invalid origin does not enumerate loaded world");
  near(RadarQueryWindow.forReceiver(null,Vec3.ZERO,20000),80000,0,"reference is budget floor not physical cap");
  var contacts=com.yourname.radaraddon.wingman.WingmanContactRegistry.BY_ID;GhostAircraftRegistry.LOADED.clear();
  contacts.put(1L,new com.yourname.radaraddon.wingman.WingmanContactRegistry.WingmanContact("fixture",new Vec3(125000,63,0)));
  contacts.put(2L,new com.yourname.radaraddon.wingman.WingmanContactRegistry.WingmanContact("different",new Vec3(100000000,63,0)));
  for(int receivers:new int[]{2,4,8}){
   var l=level();com.yourname.radaraddon.wingman.WingmanContactRegistry.allCalls=0;VsShipCache.allCalls=0;GhostAircraftRegistry.allCalls=0;
   for(int i=0;i<receivers;i++){
    double reach=RadarQueryWindow.forReceiver(l,new Vec3(i*100,63,0),4000);
    ok(reach>125000-i*100&&reach<140000,"independent far wingman expands same-dimension budget "+receivers+"/"+i);
   }
   ok(com.yourname.radaraddon.wingman.WingmanContactRegistry.allCalls==1,"actual registry all method reads registered contacts once for "+receivers+" receivers");
   ok(VsShipCache.allCalls==1&&GhostAircraftRegistry.allCalls==1&&l.chunkLoads==0,"wingman envelope shares loaded tables without chunk load "+receivers);
  }
  contacts.clear();
 }
 public static void main(String[] args){wiring();wingmen();windows();System.out.println("PASS "+checks+" real receiver/query/kernel/window assertions; complete ScanContext and explicit MC/VS boundary fixtures");}
}
'''

def main() -> None:
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root',type=Path,default=Path(__file__).resolve().parents[3])
    root=parser.parse_args().root.resolve(); source=root/'src/main/java'/BASE
    java=shutil.which('java')
    if java is None: raise SystemExit('BLOCKED: Java compiler runtime unavailable')
    scan=(source/'radar/SensorScanOps.java').read_text(encoding='utf-8')
    adapter='''package com.yourname.radaraddon.radar;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.sensor.*;import com.yourname.radaraddon.RadarBand;import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.combat.CombatRangeConfig;import com.yourname.radaraddon.ew.AiGroundEwIndex;
public final class SensorScanOps {\n'''+ '\n'.join(method(scan,s) for s in METHODS)+'\n}'
    with tempfile.TemporaryDirectory(prefix='radar-receiver-adapter-') as temp:
        tmp=Path(temp); src=tmp/'src'; classes=tmp/'classes'; classes.mkdir()
        paths=list(PRODUCTION)+['sensor/'+s+'.java' for s in SOURCES]
        for p in paths:
            original=source/p
            if not original.is_file(): raise SystemExit('BLOCKED: missing real production source '+str(original))
            target=src/BASE/p;target.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(original,target)
        flight='package com.yourname.radaraddon.wingman;import net.minecraft.world.phys.Vec3;import net.minecraft.util.Mth;public class WingmanFlight {\n'+method((source/'wingman/WingmanFlight.java').read_text(),'public static Vec3 fromYawPitch(')+'\n}'
        registry=(source/'wingman/WingmanContactRegistry.java').read_text()
        wingman_registry=WINGMAN_REGISTRY+method(registry,'public static List<WingmanContact> all(')+'\n'+method(registry,'public static long idOf(')+'\n}'
        bodies=FIXTURES|{BASE+'radar/SensorScanOps.java':adapter,BASE+'wingman/WingmanContactRegistry.java':wingman_registry,BASE+'wingman/WingmanFlight.java':flight,BASE+'seal/SealLoad.java':SEAL_STUB,'ReceiverAdapterProbe.java':HARNESS}
        for p,body in bodies.items():
            target=src/p;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(body,encoding='utf-8')
        subprocess.run([java,'-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-d',str(classes),*[str(p) for p in src.rglob('*.java')]],check=True)
        subprocess.run([java,'-cp',str(classes),'ReceiverAdapterProbe'],check=True)
    print('PASS full production receiver constructors/routing, 6 actual query methods, live kernel calibration; LIMIT: explicit MC/VS/BE fixtures, not Forge/game ABI')

if __name__=='__main__': main()
