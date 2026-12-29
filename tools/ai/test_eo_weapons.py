"""Compile real EO launch contracts/service/seeker against narrow world/physics boundaries.

This checks ownership, exact spawn binding, persistence and observation loss. It is
not a Minecraft flight/LOS performance test; physics and terrain are explicit doubles.
"""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'src/main/java'
P = 'com/yourname/radaraddon/'
S = {}
def stub(path, body):
    package, name = path.rsplit('/', 1)
    S[path + '.java'] = 'package ' + package.replace('/', '.') + ';\n' + body

stub('net/minecraft/resources/ResourceLocation', '''public record ResourceLocation(String value) { public String toString(){return value;} }''')
stub('net/minecraft/resources/ResourceKey', '''public record ResourceKey<T>(ResourceLocation location) {}''')
stub('net/minecraft/core/BlockPos', '''public record BlockPos(int getX,int getY,int getZ) {
 public BlockPos immutable(){return this;} public long asLong(){return ((long)getX<<40)|((long)getY<<20)|getZ;}
 public static BlockPos of(long n){return new BlockPos((int)(n>>40),(int)((n>>20)&1048575),(int)(n&1048575));}
}''')
stub('net/minecraft/nbt/CompoundTag', '''import java.util.*; public class CompoundTag {
 private final Map<String,Object> m=new HashMap<>(); public boolean contains(String k){return m.containsKey(k);}
 public void merge(CompoundTag other){m.putAll(other.m);}
 public void remove(String k){m.remove(k);} public void put(String k,CompoundTag v){m.put(k,v);}
 public CompoundTag getCompound(String k){return m.get(k) instanceof CompoundTag t?t:new CompoundTag();}
 public void putInt(String k,int v){m.put(k,v);} public int getInt(String k){return m.get(k) instanceof Number n?n.intValue():0;}
 public void putLong(String k,long v){m.put(k,v);} public long getLong(String k){return m.get(k) instanceof Number n?n.longValue():0;}
 public void putDouble(String k,double v){m.put(k,v);} public double getDouble(String k){return m.get(k) instanceof Number n?n.doubleValue():0;}
 public void putString(String k,String v){m.put(k,v);} public String getString(String k){return m.get(k) instanceof String s?s:"";}
 public void putBoolean(String k,boolean v){m.put(k,v);} public boolean getBoolean(String k){return Boolean.TRUE.equals(m.get(k));}
 public void putUUID(String k,UUID v){m.put(k,v);} public UUID getUUID(String k){return (UUID)m.get(k);} public boolean hasUUID(String k){return m.get(k) instanceof UUID;}
}''')
stub('net/minecraft/world/phys/Vec3', '''public class Vec3 {
 public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0); public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(double x,double y,double z){return add(new Vec3(x,y,z));} public Vec3 add(Vec3 p){return new Vec3(x+p.x,y+p.y,z+p.z);} public Vec3 subtract(Vec3 p){return new Vec3(x-p.x,y-p.y,z-p.z);}
 public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);} public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());}
 public Vec3 normalize(){return length()<1e-12?ZERO:scale(1/length());} public double dot(Vec3 p){return x*p.x+y*p.y+z*p.z;}
 public Vec3 cross(Vec3 p){return new Vec3(y*p.z-z*p.y,z*p.x-x*p.z,x*p.y-y*p.x);}
 public double distanceTo(Vec3 p){return subtract(p).length();} public double distanceToSqr(Vec3 p){return subtract(p).lengthSqr();}
 public boolean equals(Object o){return o instanceof Vec3 p&&x==p.x&&y==p.y&&z==p.z;} public int hashCode(){return java.util.Objects.hash(x,y,z);}
}''')
stub('net/minecraft/world/level/Level', '''public abstract class Level {public abstract long getGameTime();}''')
stub('net/minecraft/world/level/block/entity/BlockEntity', '''public class BlockEntity {
 public final net.minecraft.nbt.CompoundTag n=new net.minecraft.nbt.CompoundTag(); public net.minecraft.nbt.CompoundTag getPersistentData(){return n;} public void setChanged(){} public net.minecraft.world.level.Level getLevel(){return null;}
}''')
stub('net/minecraft/server/level/ServerLevel', '''import java.util.*; import net.minecraft.world.entity.Entity; import net.minecraft.core.BlockPos; import net.minecraft.world.level.block.entity.BlockEntity;
 public class ServerLevel extends net.minecraft.world.level.Level {public long time=100; public final Map<UUID,Entity> entities=new HashMap<>(); public final Map<BlockPos,BlockEntity> blocks=new HashMap<>();
 public Object getBlockState(BlockPos p){return null;} public long getGameTime(){return time;} public boolean isLoaded(BlockPos p){return true;} public boolean hasChunkAt(BlockPos p){return true;} public BlockEntity getExistingBlockEntity(BlockPos p){return blocks.get(p);}
 public Entity getEntity(UUID id){return entities.get(id);} public boolean addFreshEntity(Entity e){entities.put(e.getUUID(),e);return true;}
 public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension(){return new net.minecraft.resources.ResourceKey<>(new net.minecraft.resources.ResourceLocation("test:world"));}
}''')
stub('net/minecraft/world/entity/Entity', '''import java.util.UUID; import net.minecraft.world.phys.Vec3; public class Entity {
 public boolean noGravity=true; public void setNoGravity(boolean v){noGravity=v;}
 public boolean agm=true, managed; public int tickCount=20; public final UUID id=UUID.randomUUID(); public final net.minecraft.server.level.ServerLevel world;
 public Vec3 pos=Vec3.ZERO,vel=new Vec3(0,0,1); public final net.minecraft.nbt.CompoundTag n=new net.minecraft.nbt.CompoundTag();
 public Entity(net.minecraft.server.level.ServerLevel l){world=l;} public net.minecraft.world.level.Level level(){return world;}
 public UUID getUUID(){return id;} public net.minecraft.nbt.CompoundTag getPersistentData(){return n;} public Vec3 position(){return pos;}
 public Vec3 getDeltaMovement(){return vel;} public Vec3 getLookAngle(){return new Vec3(0,0,1);} public double getX(){return pos.x;} public double getY(){return pos.y;} public double getZ(){return pos.z;}
}''')
stub(P+'vs2/VS2ReflectionHelper', '''public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return l!=null;}}''')
stub(P+'vs2/VsPhysics', '''public class VsPhysics {public static long missingShip;public static Object shipAt(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return null;} public static long shipId(Object x){return 0;} public static Object shipById(net.minecraft.server.level.ServerLevel l,long id){return id>0&&id!=missingShip?id:null;} public static net.minecraft.world.phys.Vec3 worldPos(Object s){return s==null?null:new net.minecraft.world.phys.Vec3(0,0,100);} public static net.minecraft.world.phys.Vec3 pointToLocal(Object s,net.minecraft.world.phys.Vec3 p,boolean r){return p;}public static net.minecraft.world.phys.Vec3 directionToLocal(Object s,net.minecraft.world.phys.Vec3 p,boolean r){return p;}public static net.minecraft.world.phys.Vec3 pointToWorld(Object s,net.minecraft.world.phys.Vec3 p,boolean r){return p;}public static net.minecraft.world.phys.Vec3 directionToWorld(Object s,net.minecraft.world.phys.Vec3 p,boolean r){return p;}}''')
# Keep the world lookup as a fixture, but compile the actual mode capability gates.
scan_source = (JAVA / (P+'LaserPodRackScan.java')).read_text(encoding='utf-8')
def scan_method(name):
    start = scan_source.index('    public static boolean '+name+'(')
    return scan_source[start:scan_source.index('\n    }',start)+6]

stub(P+'fleet/FleetRackKinds', '''public class FleetRackKinds {public static byte base(byte kind){return kind;}}''')
stub(P+'LaserPodRackScan', '''public class LaserPodRackScan {
 public static final byte KIND_KH38MT=46,KIND_LMUR=85,KIND_LMUR_QUAD=86;
 public static byte kind=7;
 public record Slot(byte kind){}
 public static Slot classify(net.minecraft.server.level.ServerLevel l,Object state,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.entity.BlockEntity be){return new Slot(state instanceof Byte b?b:kind);}
 public static boolean isLaserSeekerKind(byte k){return k==1;}
 public static boolean isDualModeBombKind(byte k){return k==4;}
 public static boolean fire(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return false;}
 public static byte kindOf(Object state){return state instanceof Byte b?b:kind;}
'''+scan_method('isLmurKind')+scan_method('supportsOpticalMode')+scan_method('isOpticalMitlKind')+'}')
# Compile the real LMUR entity including its latched stall. Only motor and rendering boundaries are doubles.
stub('net/minecraft/world/entity/EntityType', '''public class EntityType<T> {}''')
stub('net/minecraft/world/item/ItemStack', '''public record ItemStack(Object item) {}''')
stub('net/minecraftforge/api/distmarker/Dist', '''public enum Dist { CLIENT }''')
stub('net/minecraftforge/api/distmarker/OnlyIn', '''public @interface OnlyIn {Dist value();}''')
stub(P+'bread/init/MianbaosModernwarfareModItems', '''public class MianbaosModernwarfareModItems {
 public static final java.util.function.Supplier<Object> LMUR_305=Object::new;
}''')
stub(P+'bread/entity/TvguidedtansheEntity', '''import net.minecraft.world.item.ItemStack;
 public abstract class TvguidedtansheEntity extends net.minecraft.world.entity.Entity {
 public TvguidedtansheEntity(net.minecraft.world.entity.EntityType<?> t,net.minecraft.world.level.Level l){super((net.minecraft.server.level.ServerLevel)l);}
 public abstract ItemStack getItem();
 protected abstract ItemStack getPickupItem();
}''')
stub(P+'munition/MissileBurnout', '''public class MissileBurnout {
 public static boolean engineOn(net.minecraft.world.entity.Entity e){return e.n.getBoolean("motor");}
}''')
stub(P+'bread/procedures/RackLaunchSpawn', '''public record RackLaunchSpawn(net.minecraft.world.phys.Vec3 pos){}''')
stub(P+'bread/cannon/ContraptionRackAccess', '''import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.entity.BlockEntity;
public class ContraptionRackAccess {
 public static BlockPos mounted;public static BlockEntity inventory;
 public static Object lmurState(ServerLevel l,BlockPos p){return p.equals(mounted)?(Object)(byte)86:null;}
 public static BlockEntity lmurEntity(ServerLevel l,BlockPos p){return p.equals(mounted)?inventory:null;}
 public static Vec3 lmurOptics(ServerLevel l,BlockPos p,boolean dir){return !p.equals(mounted)?null:dir?new Vec3(1,0,0):new Vec3(4,5,6);}
}''')
stub(P+'bread/procedures/RackVsLaunch', '''public class RackVsLaunch {public static net.minecraft.world.phys.Vec3 opticalOrigin(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return net.minecraft.world.phys.Vec3.ZERO;} public static RackLaunchSpawn resolve(net.minecraft.server.level.ServerLevel l,double x,double y,double z,double a,double b,double c){return new RackLaunchSpawn(net.minecraft.world.phys.Vec3.ZERO);} public static net.minecraft.world.phys.Vec3 seekerBoresight(net.minecraft.server.level.ServerLevel l,double x,double y,double z){return new net.minecraft.world.phys.Vec3(0,0,1);}}''')
stub(P+'guidance/AgmFamily', '''public class AgmFamily {public static final int NONE=0;public static int role(net.minecraft.world.entity.Entity e){return e.agm?1:0;}}''')
stub(P+'guidance/GuidanceContract', '''public class GuidanceContract {public static final String NBT_CONTRACT="contract",NBT_OWNS="owns";}''')
def laser_method(name):
    text=(JAVA/(P+'guidance/LaserSpotGuidance.java')).read_text(encoding='utf8')
    start=text.index('    public static '+name+'(')
    return text[start:text.index('\n    }',start)+6]
stub(P+'guidance/LaserSpotGuidance', '''import net.minecraft.nbt.CompoundTag;import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;import com.yourname.radaraddon.fleet.FleetRound;
public class LaserSpotGuidance {public static final String NBT_FROM_POD="fromPod",NBT_SPOT="spot",NBT_LASER_CODE="code",NBT_LASER_GROUP="group";public static boolean isFarLaserRocket(Entity e){return e.n.getBoolean("far");}
'''+laser_method('void clearGps')+laser_method('boolean isBomb')+laser_method('Vec3 laserCommand')+'}')
stub(P+'munition/runtime/MunitionRuntime', '''public class MunitionRuntime {public static Object live(net.minecraft.world.entity.Entity e){return e.managed?e:null;}}''')
stub(P+'ActiveMissileIndex', '''public class ActiveMissileIndex {public static net.minecraft.world.entity.Entity resolve(net.minecraft.server.level.ServerLevel l,java.util.UUID id){return l.getEntity(id);}}''')
stub(P+'BreadMissileVsSafety', '''public class BreadMissileVsSafety {public static final String NBT_LAUNCH_SHIP="launchShip";}''')
stub(P+'MissileFlightProfile', '''public record MissileFlightProfile(boolean topAttack){public double minControlSpeed(){return .45;}public boolean useGravity(){return false;}}''')
stub(P+'MissileFlightProfiles', '''public class MissileFlightProfiles {public static final MissileFlightProfile LMUR_305=new MissileFlightProfile(false);public static MissileFlightProfile bomb(boolean laser){return new MissileFlightProfile(false);} public static MissileFlightProfile forEntity(net.minecraft.world.entity.Entity e){return new MissileFlightProfile(e.n.getBoolean("top"));}}''')
stub(P+'flight/FlightPublisher', '''public class FlightPublisher {public static int steers,holds;public static net.minecraft.world.phys.Vec3 last; public static void hold(net.minecraft.world.entity.Entity e){holds++;} public static boolean steer(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 dir,com.yourname.radaraddon.MissileFlightProfile p,boolean t,double d,double c){steers++;last=dir;return true;}}''')
stub(P+'flight/MunitionState', '''public class MunitionState {public double elapsedSeconds;}''')
stub(P+'flight/FlightCommand', '''public class FlightCommand {public final FlightGuidance guidance=new FlightGuidance();}''')
stub(P+'guidance/AgmSeaSkim', '''public class AgmSeaSkim {public static boolean cruise(net.minecraft.world.entity.Entity e,double h){return false;} public static net.minecraft.world.phys.Vec3 cruiseAim(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 p,net.minecraft.world.phys.Vec3 t){return t;}}''')
stub(P+'guidance/ProportionalNavCmd', '''public record ProportionalNavCmd(net.minecraft.world.phys.Vec3 desiredDir){}''')
stub(P+'guidance/ProportionalNav', '''public class ProportionalNav {public static ProportionalNavCmd compute(net.minecraft.world.phys.Vec3 p,net.minecraft.world.phys.Vec3 v,net.minecraft.world.phys.Vec3 t,net.minecraft.world.phys.Vec3 tv,Object prev,boolean apn,Object hint){return new ProportionalNavCmd(t.subtract(p).normalize());}}''')
stub(P+'guidance/SurfacePassGate', '''public class SurfacePassGate {public static boolean suppress(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 t,net.minecraft.world.phys.Vec3 v,boolean shape,long id){return e.n.getBoolean("missed");}}''')
stub('net/minecraftforge/event/TickEvent', '''public class TickEvent {public enum Phase{START,END}public static class LevelTickEvent {public final Phase phase;public final net.minecraft.world.level.Level level;public LevelTickEvent(Phase p,net.minecraft.world.level.Level l){phase=p;level=l;}}}''')
stub('net/minecraftforge/event/level/LevelEvent', '''public class LevelEvent {public static class Unload{public net.minecraft.world.level.Level getLevel(){return null;}}}''')
stub('net/minecraftforge/event/server/ServerStoppedEvent', '''public class ServerStoppedEvent {}''')
stub('net/minecraftforge/eventbus/api/SubscribeEvent', '''public @interface SubscribeEvent {}''')
stub('net/minecraftforge/fml/common/Mod', '''public class Mod {public @interface EventBusSubscriber {String modid();}}''')
stub(P+'eo/EoWingmanStations', '''public class EoWingmanStations {public static net.minecraft.nbt.CompoundTag rackData(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return null;} public static Object rackState(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return null;}public static net.minecraft.world.level.block.entity.BlockEntity rackEntity(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return null;}public static net.minecraft.world.phys.Vec3 rackOrigin(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return null;}public static net.minecraft.world.phys.Vec3 rackDirection(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return null;}}''')
stub(P+'fleet/SpikeTvguidedEntity', '''public class SpikeTvguidedEntity extends net.minecraft.world.entity.Entity { public SpikeTvguidedEntity(net.minecraft.server.level.ServerLevel l){super(l);} }''')
stub(P+'fleet/FleetRadarGuidance', '''import net.minecraft.world.entity.Entity; import net.minecraft.world.phys.Vec3; public class FleetRadarGuidance { public static Vec3 direction(Entity e,Vec3 target,Vec3 targetVelocity){return target.subtract(e.position());} }''')
stub(P+'eo/EoDiagnostics', '''public class EoDiagnostics {public static int samples;public static void addSeeker(net.minecraft.server.level.ServerLevel l,long nanos){if(nanos<0)throw new AssertionError();samples++;}}''')
stub(P+'eo/OpticalFlightNotifications', '''public class OpticalFlightNotifications {public static int sent;public static void launched(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,WeaponLaunchContext c){sent++;}}''')
stub(P+'eo/EoStations', """public class EoStations {
 static WeaponLaunchContext verified;
 static boolean confirmedRail(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos rack,WeaponLaunchContext c){return c==verified;}
}""")
stub(P+'eo/OpticalVisibilityService', '''import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3; public class OpticalVisibilityService {
 public static String reason="fixture"; public static OpticalChannel lastBand;public static OpticalTargetRef acquired;public static boolean clear=true; public static int calls;public static Vec3 measured=new Vec3(0,0,100),velocity=new Vec3(2,0,0);
 public static OpticalObservation acquire(ServerLevel l,Vec3 o,Vec3 d,double range,OpticalChannel c,long skip){return observe(l,o,acquired,c,skip);}
 public static final double MAX_RANGE=5000;
 public static OpticalObservation acquire(ServerLevel l,Vec3 o,Vec3 d,double range,OpticalChannel c,long skip,OpticalSensorSpec spec){return observe(l,o,acquired,c,skip);}
 public static OpticalObservation observe(ServerLevel l,Vec3 o,OpticalTargetRef r,OpticalChannel c,long skip,OpticalSensorSpec spec){return observe(l,o,r,c,skip);}
 public static OpticalObservation observe(ServerLevel l,Vec3 o,OpticalTargetRef r,OpticalChannel c,long skip){lastBand=c;calls++;return new OpticalObservation(r,measured,velocity,l.getGameTime(),c,clear?1:0,new OpticalVisibilityResult(clear?OpticalVisibility.CLEAR:OpticalVisibility.BLOCKED,measured,clear?1:0,reason));}
}''')

stub(P+'eo/OpticalTargets', '''public class OpticalTargets {public static net.minecraft.world.phys.Vec3 center;public static net.minecraft.world.phys.Vec3 bodyCenter(net.minecraft.server.level.ServerLevel l,OpticalTargetRef r){return center;}}''')
stub(P+'IffRegistry', '''public class IffRegistry {public static java.util.Map<Long,Integer> codes=new java.util.HashMap<>();public static int get(net.minecraft.server.level.ServerLevel l,long ship){return codes.getOrDefault(ship,0);}}''')

stub(P+'fleet/FleetRound', '''public enum FleetRound {KH38MT,VIKHR;public static FleetRound of(net.minecraft.world.entity.Entity e){return e.n.getBoolean("kh38")?KH38MT:e.n.getBoolean("vikhr")?VIKHR:null;}}''')
stub(P+'AamDropSafe', '''public class AamDropSafe {public static net.minecraft.world.phys.Vec3 getLaunchDir(net.minecraft.world.entity.Entity e){return e.n.getBoolean("reverseRail")?e.vel.scale(-1):e.vel;}}''')

stub(P+'fleet/SpikeTvguidedEntity', '''public class SpikeTvguidedEntity extends net.minecraft.world.entity.Entity {public SpikeTvguidedEntity(net.minecraft.server.level.ServerLevel l){super(l);}}''')
stub(P+'fleet/FleetRadarGuidance', '''public class FleetRadarGuidance {public static net.minecraft.world.phys.Vec3 direction(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 p,net.minecraft.world.phys.Vec3 v){return p.subtract(e.position()).normalize();}}''')


# HA-2 uses the real ownership/observation adapter. Its numerical controller has a separate production-kernel test.
stub(P+'bread/entity/MissiletansheEntity', '''public class MissiletansheEntity extends net.minecraft.world.entity.Entity {public MissiletansheEntity(net.minecraft.server.level.ServerLevel l){super(l);}}''')
stub(P+'MissileDynamics', '''public class MissileDynamics {public static double availableG(net.minecraft.world.entity.Entity e,MissileFlightProfile p,double speed,boolean terminal,boolean ai){return 120;}}''')
stub(P+'flight/MunitionKinematics', '''public class MunitionKinematics {public static net.minecraft.world.phys.Vec3 worldPos(net.minecraft.world.entity.Entity e){return e.position();}public static net.minecraft.world.phys.Vec3 worldDelta(net.minecraft.world.entity.Entity e){return e.getDeltaMovement();}}''')
stub(P+'ai/tac/TacSense', '''public class TacSense {public static TacV v(net.minecraft.world.phys.Vec3 v){return new TacV(v.x,v.y,v.z);}}''')
stub(P+'ai/tac/HeliAgmAim', '''public class HeliAgmAim {public static TacV direction(TacV p,TacV v,TacV target,TacV tv,double g){return target.sub(p).unit();}}''')
# Crew selection is absent in the standalone EO regression. The bridge is executed by test_crew_optical.py.
stub(P+'crew/CrewOpticalStations', '''public class CrewOpticalStations {
 public static CrewOpticalDevice get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return null;}
 public static void mark(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.entity.Entity e){}
}''')
stub(P+'crew/CrewOpticalDevice', '''public class CrewOpticalDevice {
 public CrewOpticalDevice mount(){return this;} public net.minecraft.world.level.block.entity.BlockEntity block(){return null;}
 public net.minecraft.nbt.CompoundTag rackData(){return null;}public net.minecraft.world.phys.Vec3 eoOrigin(){return null;}
 public CrewOpticalDevice opticalFrame(){return this;}public net.minecraft.world.phys.Vec3 forward(){return null;}
 public Object state(){return null;}public void changed(){}public net.minecraft.world.phys.Vec3 savedGpsAim(){return null;}
}''')
HARNESS = r'''package com.yourname.radaraddon.eo;
import java.util.*;import net.minecraft.nbt.*;import net.minecraft.core.*;import net.minecraft.world.phys.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import net.minecraft.world.level.block.entity.*;import com.yourname.radaraddon.flight.*;
import com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
public class EoWeaponChecks {
 static int count;static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);count++;}
 static WeaponLaunchContext context(ServerLevel l,WeaponSeekerMode mode,UUID op,UUID source){return new WeaponLaunchContext(op,new BlockPos(1,2,3),mode,OpticalTargetRef.world(l.dimension().location(),new Vec3(0,0,100)),new Vec3(0,0,100),Vec3.ZERO,l.time,source,1688,1);}
 static Entity launch(ServerLevel l,BlockPos rack,WeaponLaunchContext c){Entity e=new Entity(l);return OpticalWeaponService.fireUsing(l,rack,c,()->{OpticalWeaponService.bindBeforeSpawn(e,rack);check(OpticalWeaponService.owns(e),"contract exists before Join");return l.addFreshEntity(e);});}
 public static void main(String[] args){
  var hl=new ServerLevel();
  var he=new com.yourname.radaraddon.bread.entity.MissiletansheEntity(hl);
  if(com.yourname.radaraddon.ai.tac.HeliAgmGuidance.owns(he))throw new AssertionError("player missile hijacked");
  he.n.putBoolean("ai_controlled",true);he.n.putLong("radaraddon_host_ship",1);
  if(com.yourname.radaraddon.ai.tac.HeliAgmGuidance.owns(he))throw new AssertionError("legacy GA missile hijacked");
  var hn=new net.minecraft.nbt.CompoundTag();hn.putString("mode","VISIBLE");he.n.put(OpticalWeaponService.NBT_CONTEXT,hn);
  if(!com.yourname.radaraddon.ai.tac.HeliAgmGuidance.owns(he))throw new AssertionError("heli optical owner missed");
  hn.putString("mode","TV");
  if(com.yourname.radaraddon.ai.tac.HeliAgmGuidance.owns(he))throw new AssertionError("TV missile hijacked");
  System.out.println("PASS HA-2 ownership 4 checks");

  ServerLevel l=new ServerLevel();BlockPos rack=new BlockPos(1,2,3),other=new BlockPos(2,3,4);UUID op=UUID.randomUUID(),source=UUID.randomUUID();
  l.blocks.put(rack,new BlockEntity());l.blocks.put(other,new BlockEntity());
  for(WeaponSeekerMode mode:WeaponSeekerMode.values()){
   WeaponLaunchContext c=context(l,mode,op,source);var decoded=WeaponLaunchContext.load(c.save());
   check(decoded!=null&&decoded.mode()==mode&&decoded.target().equals(c.target())&&decoded.operator().equals(op)&&decoded.laserCode()==1688,"mode and target roundtrip "+mode);
  }
  check(WeaponLaunchContext.load(new CompoundTag())==null,"unknown contract does not become default target");
  boolean rejected=false;try{new WeaponLaunchContext(op,rack,WeaponSeekerMode.VISIBLE,null,new Vec3(Double.NaN,0,0),null,0,null,1688,1);}catch(IllegalArgumentException expected){rejected=true;}check(rejected,"invalid launch coordinates rejected");
  OpticalWeaponService.prepare(l,rack,context(l,WeaponSeekerMode.INFRARED,op,source));
  var preset=l.blocks.get(rack).n.getCompound(OpticalWeaponService.NBT_PRESET);
  check(!preset.contains("target")&&!preset.contains("x")&&!preset.contains("operator"),"rack preset never persists a valid lock");
  check(OpticalWeaponService.mode(l,rack)==WeaponSeekerMode.INFRARED&&OpticalWeaponService.mode(l,other)==WeaponSeekerMode.VISIBLE,"rack presets isolated");
  OpticalWeaponService.configure(l,rack,WeaponSeekerMode.TV);check(OpticalWeaponService.mode(l,rack)==WeaponSeekerMode.TV,"configure changes selected rack");
  Entity neighbor=new Entity(l);l.addFreshEntity(neighbor);
  var visible=context(l,WeaponSeekerMode.VISIBLE,op,null); Entity exact=launch(l,rack,visible);
  check(exact!=null&&exact!=neighbor&&!OpticalWeaponService.owns(neighbor),"exact newly spawned entity only");
  check(OpticalFlightNotifications.sent==1,"flight mode notification follows actual birth only");
  Entity wrong=new Entity(l);Entity none=OpticalWeaponService.fireUsing(l,rack,visible,()->{OpticalWeaponService.bindBeforeSpawn(wrong,other);l.addFreshEntity(wrong);return true;});
  check(none==null&&!OpticalWeaponService.owns(wrong),"wrong rack never consumes launch context");
  Entity missing=new Entity(l);none=OpticalWeaponService.fireUsing(l,rack,visible,()->{OpticalWeaponService.bindBeforeSpawn(missing,rack);return true;});
  check(none==null,"reported launch without actual entity is failure");
  try{OpticalWeaponService.fireUsing(l,rack,visible,()->{throw new IllegalStateException("fixture");});}catch(IllegalStateException expected){}
  check(launch(l,rack,visible)!=null,"failed callback always closes launch scope");
  Entity untracked=new Entity(l);untracked.n.putInt(OpticalWeaponService.NBT_CONTEXT,99);check(OpticalWeaponService.owns(untracked)&&OpticalWeaponService.flightContext(untracked)==null,"corrupt contract remains EO-owned, no radar fallback");
  Entity fresh=new Entity(l);check(!OpticalWeaponService.defaultAgmBeforeSpawn(fresh,null)&&!OpticalWeaponService.owns(fresh),"new AGM cannot spawn without imaging prelock");
  Entity gps=new Entity(l);gps.n.putBoolean("坐标模式",true);gps.n.putDouble("target_x",25);gps.n.putDouble("target_y",12);gps.n.putDouble("target_z",80);
  check(OpticalWeaponService.defaultAgmBeforeSpawn(gps,null)&&OpticalWeaponService.flightContext(gps).mode()==WeaponSeekerMode.GPS&&OpticalWeaponService.flightContext(gps).aim().equals(new Vec3(25,12,80)),"explicit GPS launch becomes immutable mission");
  check(!OpticalWeaponService.canLaunchAgm(l,other),"unlocked redstone rack cannot consume AGM");
  OpticalWeaponService.configure(l,other,WeaponSeekerMode.GPS);check(OpticalWeaponService.savedGpsAim(l,other)==null,"GPS mode without coordinates is not a mission");
  var gpsData=l.blocks.get(other).n;gpsData.putDouble("target_x",0);gpsData.putDouble("target_y",0);gpsData.putDouble("target_z",0);
  check(OpticalWeaponService.savedGpsAim(l,other).equals(Vec3.ZERO)&&OpticalWeaponService.canLaunchAgm(l,other),"explicit zero-coordinate mission is valid without optical lock");
  gpsData.putDouble("target_z",Double.NaN);check(!OpticalWeaponService.canLaunchAgm(l,other),"nonfinite saved GPS fails without consuming rack");
  var tvBlank=new WeaponLaunchContext(op,rack,WeaponSeekerMode.TV,null,null,Vec3.ZERO,l.time,null,1688,1);
  Entity tv=launch(l,rack,tvBlank);check(tv!=null,"TV can fire before target acquisition");
  // EO-R1: the in-flight retarget API had no production caller and was deleted; TV rounds are flown via EoTvSessions only.
  OpticalLaserSources.publish(l,new OpticalLaserSpot(source,1688,0,Vec3.ZERO,new Vec3(0,0,100),visible.target(),l.time,op));
  Entity laser=launch(l,rack,context(l,WeaponSeekerMode.LASER,op,source));check(laser!=null,"explicit fresh laser source accepted");
  check(OpticalLaserSources.get(l,source,1111)==null,"laser code enforced");
  OpticalSeekerAdapter.observedAim(laser);l.time+=22;OpticalLaserSources.remove(l,source);
  UUID unrelated=UUID.randomUUID();OpticalLaserSources.publish(l,new OpticalLaserSpot(unrelated,1688,0,Vec3.ZERO,new Vec3(50,0,100),visible.target(),l.time,op));
  check(OpticalSeekerAdapter.observedAim(laser)==null,"lost selected source never switches to same-code neighbor");
  OpticalVisibilityService.clear=true;Entity seeker=launch(l,rack,context(l,WeaponSeekerMode.VISIBLE,op,null));
  Vec3 observed=OpticalSeekerAdapter.observedAim(seeker);check(observed.equals(new Vec3(0,0,100)),"seeker uses successful observation");
  int queries=OpticalVisibilityService.calls, samples=EoDiagnostics.samples;OpticalSeekerAdapter.observedAim(seeker);check(OpticalVisibilityService.calls==queries,"same tick reuses observation");
  check(EoDiagnostics.samples==samples+1,"cached observation records elapsed time exactly once");
  OpticalVisibilityService.clear=false;OpticalVisibilityService.measured=new Vec3(900,0,0);l.time+=4;
  Vec3 memory=OpticalSeekerAdapter.observedAim(seeker);check(memory!=null&&memory.x<1&&memory.z==100,"occlusion only extrapolates last measured velocity");
  l.time+=21;check(OpticalSeekerAdapter.observedAim(seeker)==null,"memory expires without hidden target chase");
  int before=FlightPublisher.steers;samples=EoDiagnostics.samples;OpticalWeaponService.guide(seeker);OpticalWeaponService.guide(seeker);check(FlightPublisher.steers==before&&FlightPublisher.holds==1,"lost entity holds once without sensor fallback");
  check(EoDiagnostics.samples==samples+2,"lost and duplicate-tick early returns each report one elapsed sample");
  OpticalVisibilityService.clear=true;OpticalVisibilityService.measured=new Vec3(0,0,100);l.time+=2;
  Entity runtime=launch(l,rack,context(l,WeaponSeekerMode.VISIBLE,op,null));runtime.managed=true;
  FlightCommand command=new FlightCommand();MunitionState state=new MunitionState();state.elapsedSeconds=12;
  check(OpticalSeekerAdapter.runtimePeriod(runtime)==2,"visible runtime retains staggered scans");
  before=FlightPublisher.steers;OpticalSeekerAdapter.observe(l,runtime,state,command);
  check(command.guidance.active&&command.guidance.expiresAtSeconds>12,"runtime receives fresh guidance request");
  check(FlightPublisher.steers==before,"runtime observer never advances entity physics");
  OpticalWeaponService.guide(runtime);check(FlightPublisher.steers==before,"entity path cannot double advance runtime");
  OpticalVisibilityService.clear=false;int n=l.entities.size();check(launchRejected(l,rack,context(l,WeaponSeekerMode.VISIBLE,op,null))&&l.entities.size()==n,"blocked weapon acquisition does not spawn or consume");
  Entity tvManual=launch(l,rack,tvBlank);l.time+=1;
  check(OpticalWeaponService.steerTelevision(tvManual,op,new Vec3(1,0,1)),"TV accepts finite authorized direction without a surface");
  check(!OpticalWeaponService.steerTelevision(tvManual,UUID.randomUUID(),new Vec3(1,0,1)),"TV direction cannot be hijacked");
  int prevQueries=OpticalVisibilityService.calls;before=FlightPublisher.steers;OpticalWeaponService.guide(tvManual);OpticalWeaponService.guide(tvManual);
  check(FlightPublisher.steers==before+1&&OpticalVisibilityService.calls==prevQueries,"TV manual has one flight step and no fabricated target ray");
  l.time+=6;before=FlightPublisher.steers;OpticalWeaponService.guide(tvManual);check(FlightPublisher.steers==before,"TV manual input expires after five ticks");
  Entity restored=new Entity(l);restored.n.put(OpticalWeaponService.NBT_CONTEXT,visible.save());
  OpticalVisibilityService.clear=false;check(OpticalSeekerAdapter.observedAim(restored)==null,"restart cannot revive a saved observation through terrain");
  ServerLevel ai=new ServerLevel();ai.time=0;BlockPos aiRack=new BlockPos(0,0,2);Vec3 axis=new Vec3(0,0,1);
  OpticalVisibilityService.clear=true;OpticalVisibilityService.measured=new Vec3(0,0,100);OpticalVisibilityService.acquired=OpticalTargetRef.ship(ai.dimension().location(),8,new Vec3(0,0,100));
  check(OpticalAiLaunches.request(ai,aiRack,Vec3.ZERO,axis,8)==null,"AI cue alone cannot authorize a launch");
  for(int t=0;t<=4;t+=2){ai.time=t;OpticalAiLaunches.tick(new net.minecraftforge.event.TickEvent.LevelTickEvent(net.minecraftforge.event.TickEvent.Phase.END,ai));}
  check(OpticalAiLaunches.request(ai,aiRack,Vec3.ZERO,axis,8)==null,"AI capture cannot finish before six ticks");
  ai.time=6;OpticalAiLaunches.tick(new net.minecraftforge.event.TickEvent.LevelTickEvent(net.minecraftforge.event.TickEvent.Phase.END,ai));
  check(OpticalAiLaunches.request(ai,aiRack,Vec3.ZERO,axis,8)!=null,"AI actual surface capture completes at six ticks");
  OpticalVisibilityService.clear=false;ai.time=8;OpticalAiLaunches.tick(new net.minecraftforge.event.TickEvent.LevelTickEvent(net.minecraftforge.event.TickEvent.Phase.END,ai));
  check(OpticalAiLaunches.request(ai,aiRack,Vec3.ZERO,axis,8)==null,"AI obstruction cannot use remembered cue for launch");
  OpticalVisibilityService.clear=true;OpticalVisibilityService.acquired=OpticalTargetRef.ship(ai.dimension().location(),9,new Vec3(0,0,100));
  for(int t=10;t<=18;t+=2){ai.time=t;OpticalAiLaunches.tick(new net.minecraftforge.event.TickEvent.LevelTickEvent(net.minecraftforge.event.TickEvent.Phase.END,ai));}
  check(OpticalAiLaunches.request(ai,aiRack,Vec3.ZERO,axis,8)==null,"first visible intervening ship cannot satisfy requested target");
  for(int i=0;i<80;i++)OpticalAiLaunches.request(ai,new BlockPos(i,0,4),Vec3.ZERO,axis,8);
  check(OpticalAiLaunches.pendingCount(ai)==64,"AI prelaunch queue is bounded");
  ai.time+=61;OpticalAiLaunches.tick(new net.minecraftforge.event.TickEvent.LevelTickEvent(net.minecraftforge.event.TickEvent.Phase.END,ai));
  check(OpticalAiLaunches.pendingCount(ai)==0,"expired AI requests release the queue");
  // Field regressions: palette-only mixed laser rack and explicit off-axis launch cue.
  com.yourname.radaraddon.LaserPodRackScan.kind=1;
  l.blocks.remove(rack);
  check(OpticalWeaponService.mode(l,rack)==WeaponSeekerMode.LASER,"mixed laser rack without BE retains physical seeker");
  l.blocks.put(rack,new BlockEntity());OpticalWeaponService.configure(l,rack,WeaponSeekerMode.VISIBLE);
  check(OpticalWeaponService.mode(l,rack)==WeaponSeekerMode.LASER,"unsupported preset cannot override fixed laser capability");
  com.yourname.radaraddon.LaserPodRackScan.kind=7;
  var cue=context(l,WeaponSeekerMode.VISIBLE,op,null).withPodCue();
  check(WeaponLaunchContext.load(cue.save()).podCue(),"cue saved with immutable launch contract");
  var oldTag=cue.save();oldTag.putInt("version",1);oldTag.remove("podCue");
  check(!WeaponLaunchContext.load(oldTag).podCue(),"old airborne save never gains new launch-cue authority");
  OpticalVisibilityService.clear=false;OpticalVisibilityService.measured=new Vec3(900,0,0);
  Entity offAxis=launch(l,rack,cue);check(offAxis!=null,"pod-authorized off-axis spawn binds exact entity");
  l.time+=30;Vec3 cueAim=OpticalSeekerAdapter.observedAim(offAxis);
  check(cueAim!=null&&cueAim.equals(cue.aim()),"launch turn uses frozen cue, never hidden target truth");
  l.time+=91;check(OpticalSeekerAdapter.observedAim(offAxis)==null,"unacquired cue expires after six seconds");
  check(launchRejected(l,rack,cue),"stale pod cue cannot authorize another launch");
  Entity cueRestore=new Entity(l);cueRestore.n.put(OpticalWeaponService.NBT_CONTEXT,cue.save());
  check(OpticalSeekerAdapter.observedAim(cueRestore)==null,"reload cannot revive launch cue as an observation");
  var next=context(l,WeaponSeekerMode.VISIBLE,op,null).withPodCue();Entity acquireAfterLaunch=launch(l,rack,next);
  OpticalVisibilityService.clear=true;OpticalVisibilityService.measured=new Vec3(0,0,100);l.time+=2;
  check(OpticalSeekerAdapter.observedAim(acquireAfterLaunch)!=null,"cue missile can capture with its own seeker");
  OpticalVisibilityService.clear=false;l.time+=22;
  check(OpticalSeekerAdapter.observedAim(acquireAfterLaunch)==null,"after capture loss uses normal one-second memory, not launch cue");
  // Fixed IR rack defaults independently of stale incompatible presets/GPS data.
  OpticalVisibilityService.clear=true;com.yourname.radaraddon.LaserPodRackScan.kind=46;
  OpticalWeaponService.configure(l,rack,WeaponSeekerMode.TV);
  check(OpticalWeaponService.mode(l,rack)==WeaponSeekerMode.INFRARED,"KH38 fixed IR ignores TV preset");
  OpticalWeaponService.configure(l,rack,WeaponSeekerMode.GPS);
  check(OpticalWeaponService.mode(l,rack)==WeaponSeekerMode.INFRARED,"KH38 fixed IR ignores GPS preset");
  check(!OpticalWeaponService.canLaunchInfrared(l,rack),"KH38 redstone alone denied");
  for(var mode:new WeaponSeekerMode[]{WeaponSeekerMode.VISIBLE,WeaponSeekerMode.GPS,WeaponSeekerMode.TV}){
   var refused=OpticalWeaponService.fireUsing(l,rack,context(l,mode,op,null),()->{
    check(!OpticalWeaponService.canLaunchInfrared(l,rack),"KH38 rejects wrong seeker mode "+mode);return false;
   });check(refused==null,"wrong mode consumes no projectile");
  }
  Entity actual=new Entity(l);actual.n.putBoolean("kh38",true);
  Entity released=OpticalWeaponService.fireUsing(l,rack,context(l,WeaponSeekerMode.INFRARED,op,null),()->{
   check(OpticalWeaponService.canLaunchInfrared(l,rack),"IR scope authorizes selected rack");
   check(!OpticalWeaponService.canLaunchInfrared(l,other),"IR scope cannot authorize neighbor");
   check(!OpticalWeaponService.canLaunchInfrared(new ServerLevel(),rack),"IR scope cannot cross level");
   OpticalWeaponService.bindBeforeSpawn(actual,rack);return l.addFreshEntity(actual);
  });
  check(released==actual,"exact spawned IR object returned");
  check(OpticalWeaponService.flightContext(actual).mode()==WeaponSeekerMode.INFRARED,"frozen IR flight mode");
  check(!OpticalWeaponService.canLaunchInfrared(l,rack),"scope revoked after release");
  long saved=l.time;var stale=context(l,WeaponSeekerMode.INFRARED,op,null);l.time+=6;
  check(launchRejected(l,rack,stale),"stale IR observation cannot release");l.time=saved;
  OpticalVisibilityService.clear=false;
  check(launchRejected(l,rack,context(l,WeaponSeekerMode.INFRARED,op,null)),"blocked IR nose observation denied");
  checkVikhr(rack,op);checkBombPickup(rack,op);checkLaserReceipts(rack,op);checkHeliLaser();checkStationRevocation(rack,op);
  checkLmur(rack,other,op);
  System.out.println("EO weapons: "+count+" checks passed");
 }
 static Lmur305TvguidedtansheEntity lmur(ServerLevel l,BlockPos rack,WeaponLaunchContext c){
  var shot=new Lmur305TvguidedtansheEntity(null,l);
  shot.vel=new Vec3(0,0,2);
  shot.n.putLong("target_ship",77);
  shot.n.putBoolean("radaraddon_guided",true);
  Entity admitted=OpticalWeaponService.fireUsing(l,rack,c,()->{
   if(!OpticalWeaponService.canLaunchLmur(l,rack))return false;
   OpticalWeaponService.bindBeforeSpawn(shot,rack);
   check(!OpticalWeaponService.canLaunchLmur(l,rack),"LMUR transaction admits only one projectile");
   return l.addFreshEntity(shot);
  });
  return admitted==shot?shot:null;
 }
 static Lmur305TvguidedtansheEntity reloadLmur(ServerLevel l,Lmur305TvguidedtansheEntity original){
  var restored=new Lmur305TvguidedtansheEntity(null,l);
  restored.n.merge(original.n);
  restored.vel=original.vel;
  return restored;
 }
 static void checkLmur(BlockPos rack,BlockPos other,UUID op){
  int start=count;
  ServerLevel l=new ServerLevel();
  var point=new Vec3(0,0,100);
  OpticalVisibilityService.measured=point;OpticalVisibilityService.clear=true;
  LaserPodRackScan.kind=7;
  ContraptionRackAccess.mounted=rack;ContraptionRackAccess.inventory=new BlockEntity();
  check(OpticalWeaponService.lmurRack(l,rack)&&!OpticalWeaponService.lmurRack(l,other),"CBC resolves exact LMUR mount instead of original air");
  check(OpticalWeaponService.mode(l,rack)==WeaponSeekerMode.INFRARED,"CBC defaults to IR");
  OpticalWeaponService.configure(l,rack,WeaponSeekerMode.TV);
  check(OpticalWeaponService.mode(l,rack)==WeaponSeekerMode.TV,"CBC reads TV preset from mounted BE");
  check(OpticalWeaponService.rackOrigin(l,rack).equals(new Vec3(4,5,6)),"CBC uses transformed optical origin");
  check(OpticalWeaponService.rackDirection(l,rack).equals(new Vec3(1,0,0)),"CBC uses transformed boresight");
  ContraptionRackAccess.mounted=null;ContraptionRackAccess.inventory=null;
  for(byte kind:new byte[]{LaserPodRackScan.KIND_LMUR,LaserPodRackScan.KIND_LMUR_QUAD}){
   LaserPodRackScan.kind=kind;
   l.blocks.put(rack,new BlockEntity());
   check(OpticalWeaponService.mode(l,rack)==WeaponSeekerMode.INFRARED,"LMUR defaults to IR");
   OpticalWeaponService.configure(l,rack,WeaponSeekerMode.TV);
   check(OpticalWeaponService.mode(l,rack)==WeaponSeekerMode.TV,"LMUR accepts TV preset");
   OpticalWeaponService.configure(l,rack,WeaponSeekerMode.GPS);
   check(OpticalWeaponService.mode(l,rack)==WeaponSeekerMode.INFRARED,"LMUR ignores GPS preset");
  }
  var ir=context(l,WeaponSeekerMode.INFRARED,op,null);
  check(!OpticalWeaponService.canLaunchLmur(l,rack),"LMUR requires a live launch scope");
  OpticalWeaponService.fireUsing(l,rack,ir,()->{
   check(!OpticalWeaponService.canLaunchLmur(l,other),"LMUR scope cannot cross racks");
   check(!OpticalWeaponService.canLaunchLmur(new ServerLevel(),rack),"LMUR scope cannot cross worlds");
   return false;
  });
  check(lmur(l,rack,context(l,WeaponSeekerMode.INFRARED,null,null))==null,"IR without owner refused");
  check(lmur(l,rack,new WeaponLaunchContext(op,rack,WeaponSeekerMode.INFRARED,null,point,Vec3.ZERO,l.time,null,1688,1))==null,
        "IR without target refused");
  check(lmur(l,rack,new WeaponLaunchContext(null,rack,WeaponSeekerMode.TV,null,null,Vec3.ZERO,l.time,null,1688,1))==null,
        "TV without owner refused");
  for(var wrong:new WeaponSeekerMode[]{WeaponSeekerMode.GPS,WeaponSeekerMode.VISIBLE,WeaponSeekerMode.TV})
   check(lmur(l,rack,context(l,wrong,op,null))==null,"LMUR rejects "+wrong+" carrying a tracked target");
  OpticalVisibilityService.clear=false;
  check(lmur(l,rack,ir)==null,"blocked IR prelock refused");
  check(lmur(l,rack,ir.withPodCue())==null,"IR launch cue cannot bypass prelock");
  EoStations.verified=ir;
  check(OpticalWeaponService.canAcquire(l,rack,ir),"server-confirmed T observation survives blocked rail");
  EoStations.verified=null;
  OpticalVisibilityService.clear=true;
  l.time+=6;
  check(lmur(l,rack,ir)==null&&l.entities.isEmpty(),"no projectile from stale or invalid contexts");

  var shot=lmur(l,rack,context(l,WeaponSeekerMode.INFRARED,op,null));
  check(shot!=null&&!shot.n.contains("target_ship")&&!shot.n.contains("radaraddon_guided"),"IR owns flight without radar flags");
  check(!OpticalWeaponService.steerTelevision(shot,op,new Vec3(1,0,1)),"IR refuses TV steering");
  // Align to the UUID stagger, so both scan and skip ticks are deterministic.
  l.time+=Math.floorMod(shot.getUUID().hashCode()-l.time,2);
  int queries=OpticalVisibilityService.calls;
  check(point.equals(OpticalSeekerAdapter.observedAim(shot))&&OpticalWeaponService.state(shot).captured
        &&OpticalVisibilityService.lastBand==OpticalChannel.THERMAL,"LMUR captures the thermal observation");
  l.time++;
  OpticalSeekerAdapter.observedAim(shot);
  check(OpticalVisibilityService.calls==queries+1&&OpticalSeekerAdapter.runtimePeriod(shot)==2,"LMUR skips the intervening tick");
  l.time++;
  OpticalSeekerAdapter.observedAim(shot);
  check(OpticalVisibilityService.calls==queries+2,"LMUR rechecks every two ticks");
  OpticalVisibilityService.clear=false;
  l.time+=20;
  check(OpticalSeekerAdapter.observedAim(shot)!=null,"IR memory includes tick 20");
  check(OpticalSeekerAdapter.observedAim(reloadLmur(l,shot))!=null,"IR reload retains tick 20 since last observation");
  l.time++;
  check(OpticalSeekerAdapter.observedAim(shot)!=null&&!shot.n.getBoolean("lmur_lock_released"),"IR tolerates tick 21");
  l.time+=39;
  check(OpticalSeekerAdapter.observedAim(reloadLmur(l,shot))!=null,"IR reload keeps 60 ticks of memory");
  l.time++;
  check(OpticalSeekerAdapter.observedAim(shot)==null&&!OpticalWeaponService.hasLmurAim(shot)
        &&!OpticalWeaponService.state(shot).captured,"expired IR coasts with no aim");
  check(OpticalSeekerAdapter.observedAim(reloadLmur(l,shot))==null,"still blocked after reload");
  OpticalVisibilityService.clear=true;
  l.time++;
  shot.vel=new Vec3(0,0,-2);
  check(OpticalSeekerAdapter.observedAim(shot)==null,"cannot reacquire outside cone");
  l.time+=2;
  shot.vel=new Vec3(0,0,2);
  check(point.equals(OpticalSeekerAdapter.observedAim(shot))&&OpticalWeaponService.hasLmurAim(shot),"clear ray reacquires");
  check(point.equals(OpticalSeekerAdapter.observedAim(reloadLmur(l,shot))),"reload accepts renewed IR");
  OpticalVisibilityService.clear=false;
  l.time+=120;
  check(OpticalSeekerAdapter.observedAim(shot)==null&&!shot.n.getBoolean("lmur_lock_released"),"IR retry window");
  l.time++;
  check(OpticalSeekerAdapter.observedAim(shot)==null&&!shot.n.getBoolean("lmur_lock_released"),"obstruction past tick 120 only coasts");
  OpticalVisibilityService.clear=true;
  l.time++;
  check(point.equals(OpticalSeekerAdapter.observedAim(shot))&&!shot.n.getBoolean("lmur_lock_released"),"late clear ray reacquires");
  OpticalVisibilityService.clear=false;
  OpticalVisibilityService.reason="anchor_destroyed";
  l.time+=2;
  check(OpticalSeekerAdapter.observedAim(shot)==null&&shot.n.getBoolean("lmur_lock_released"),"destroyed anchor releases");
  OpticalVisibilityService.clear=true;
  OpticalVisibilityService.reason="fixture";
  check(OpticalSeekerAdapter.observedAim(reloadLmur(l,shot))==null,"destroyed anchor stays released");

  var spike=new com.yourname.radaraddon.fleet.SpikeTvguidedEntity(l);
  spike.n.putBoolean("reverseRail",true);
  spike.tickCount=11;
  check(!OpticalSeekerAdapter.withinCone(spike,point,WeaponSeekerMode.TV),"tick 11 uses stamped rail");
  spike.tickCount=12;
  check(OpticalSeekerAdapter.withinCone(spike,point,WeaponSeekerMode.TV),"tick 12 follows velocity");
  int steers=FlightPublisher.steers,holds=FlightPublisher.holds;
  var tracked=lmur(l,rack,context(l,WeaponSeekerMode.TV,op,null).withPodCue());
  check(tracked!=null&&point.equals(OpticalSeekerAdapter.observedAim(tracked)),"T view TV anchor");
  check(OpticalWeaponService.steerTelevision(tracked,op,new Vec3(1,0,1)),"manual takeover");
  l.time+=6;
  check(OpticalSeekerAdapter.observedAim(reloadLmur(l,tracked))==null,"manual takeover survives reload");

  var cue=new WeaponLaunchContext(op,rack,WeaponSeekerMode.TV,null,point,Vec3.ZERO,l.time,null,1688,1).withPodCue();
  var tv=lmur(l,rack,cue);
  check(tv!=null&&OpticalWeaponService.flightContext(tv).target()==null,"TV carries only a frozen point");
  tv.n.putBoolean("motor",true);
  queries=OpticalVisibilityService.calls;
  l.time+=100;
  tv.tickCount=100;
  tv.vel=new Vec3(0,0,1);
  for(var mode:new WeaponSeekerMode[]{WeaponSeekerMode.TV,WeaponSeekerMode.LASER,WeaponSeekerMode.INFRARED}) {
   int limit=mode==WeaponSeekerMode.INFRARED?60:135;
   for(int degrees:new int[]{50,59,60,61,70,120,134,135,136,150}) {
    double rad=Math.toRadians(degrees);
    var target=tv.position().add(new Vec3(Math.sin(rad),0,Math.cos(rad)));
    check(OpticalSeekerAdapter.withinCone(tv,target,mode)==(degrees<=limit),mode+" cone "+degrees);
   }
  }
  var frozen=OpticalWeaponService.state(tv);
  check(point.equals(OpticalSeekerAdapter.aim(l,tv,frozen))&&!tv.n.getBoolean("lmur_lock_released")
        &&!frozen.captured&&frozen.observedTick==l.time-100,"TV snapshot survives 100 ticks without an observation");
  check(point.equals(OpticalSeekerAdapter.observedAim(reloadLmur(l,tv)))&&OpticalVisibilityService.calls==queries,
        "TV reload retains the same frozen coordinate without sensor queries");
  var spent=reloadLmur(l,tv);
  spent.n.putBoolean("motor",false);
  check(OpticalSeekerAdapter.observedAim(spent)==null&&!OpticalWeaponService.hasLmurAim(spent),"burnout ends frozen cue");
  var input=new Vec3(1,0,1);
  check(OpticalWeaponService.steerTelevision(tv,op,input)&&tv.n.getBoolean("lmur_lock_released")&&frozen.point==null,
        "accepted manual control releases the frozen coordinate");
  steers=FlightPublisher.steers;
  OpticalWeaponService.guide(tv);
  check(FlightPublisher.steers==steers+1&&FlightPublisher.last.equals(input.normalize()),"manual direction wins at 100");
  l.time+=6;
  check(OpticalSeekerAdapter.observedAim(tv)==null&&OpticalSeekerAdapter.observedAim(reloadLmur(l,tv))==null,
        "silence and reload cannot restore a manually released coordinate");

  var blind=lmur(l,rack,new WeaponLaunchContext(op,rack,WeaponSeekerMode.TV,null,null,Vec3.ZERO,l.time,null,1688,1));
  check(blind!=null&&!OpticalWeaponService.hasLmurAim(blind),"TV can launch without a target");
  var dir=new Vec3(1,0,1);
  check(!OpticalWeaponService.steerTelevision(blind,UUID.randomUUID(),dir)
        &&!OpticalWeaponService.steerTelevision(blind,op,Vec3.ZERO),"TV refuses foreign or empty intent");
  check(OpticalWeaponService.steerTelevision(blind,op,dir)&&OpticalWeaponService.hasLmurAim(blind),
        "TV operator takes over blind shot");
  steers=FlightPublisher.steers;
  OpticalWeaponService.guide(blind);OpticalWeaponService.guide(blind);
  check(FlightPublisher.steers==steers+1&&FlightPublisher.last.equals(dir.normalize()),"one normalized TV command per tick");

  var manual=lmur(l,rack,new WeaponLaunchContext(op,rack,WeaponSeekerMode.TV,null,point,Vec3.ZERO,l.time,null,1688,1).withPodCue());
  check(OpticalWeaponService.steerTelevision(manual,op,dir),"manual TV overrides an existing cue");
  l.time+=6;
  holds=FlightPublisher.holds;
  OpticalWeaponService.guide(manual);
  check(FlightPublisher.holds==holds+1&&!OpticalWeaponService.hasLmurAim(manual)&&OpticalSeekerAdapter.observedAim(manual)==null,
        "TV silence does not restore the old cue");
  check(OpticalWeaponService.steerTelevision(manual,op,dir),"operator may resume explicit TV control");
  manual.vel=new Vec3(0,0,.1);
  manual.n.putBoolean("motor",true);
  check(!manual.stalled(),"powered low-speed release is not stalled");
  manual.n.putBoolean("motor",false);
  manual.vel=new Vec3(4,-5,0);
  check(!manual.stalled(),"high-speed unpowered dive remains controlled");
  manual.vel=new Vec3(0,0,.45);
  check(!manual.stalled(),"control threshold is inclusive");
  manual.vel=new Vec3(0,0,.44);
  l.time++;
  steers=FlightPublisher.steers;holds=FlightPublisher.holds;
  OpticalWeaponService.guide(manual);
  check(!manual.noGravity&&FlightPublisher.holds==holds+1&&FlightPublisher.steers==steers,
        "stall suppresses active TV and re-enables gravity");
  manual.vel=new Vec3(0,-2,0);
  check(manual.stalled()&&!OpticalWeaponService.steerTelevision(manual,op,dir)
        &&reloadLmur(l,manual).stalled(),"falling or reloading cannot clear the stall latch");
  var command=new FlightCommand();
  command.guidance.set(0,0,1,true,Math.PI,10);
  OpticalSeekerAdapter.observe(l,manual,new MunitionState(),command);
  check(!command.guidance.active,"stalled runtime discards stale steering");
  System.out.println("LMUR EO: "+(count-start)+" checks passed");
 }
 static void checkHeliLaser(){
  ServerLevel l=new ServerLevel();UUID id=UUID.randomUUID();
  Vec3 point=new Vec3(0,0,100);int code=OpticalTuning.DEFAULT_LASER_CODE;
  var ref=OpticalTargetRef.ship(l.dimension().location(),51,point);
  var ctx=new WeaponLaunchContext(null,null,WeaponSeekerMode.LASER,ref,point,Vec3.ZERO,l.time,id,code,1);
  Runnable publish=()->OpticalLaserSources.publish(l,new OpticalLaserSpot(id,code,1,Vec3.ZERO,point,ref,l.time,null,13,true));
  OpticalVisibilityService.clear=true;OpticalVisibilityService.measured=point;publish.run();
  var shot=new com.yourname.radaraddon.bread.entity.MissiletansheEntity(l);
  shot.n.putBoolean("ai_controlled",true);shot.n.putLong("radaraddon_host_ship",13);shot.n.putLong("launchShip",13);
  check(!OpticalWeaponService.bindObservedAgm(shot,ctx),"unmarked AI launcher cannot take helicopter laser contract");
  shot.n.putBoolean("heli_laser",true);
  check(OpticalWeaponService.bindObservedAgm(shot,ctx)&&OpticalVisibilityService.lastBand==OpticalChannel.LASER,
      "helicopter nose fire uses live laser rather than a TV observation");
  for(int i=0;i<4;i++){
   l.time++;publish.run();OpticalVisibilityService.measured=new Vec3(i,0,100);
   check(OpticalVisibilityService.measured.equals(OpticalSeekerAdapter.observedAim(shot))
       &&shot.n.getLong("heli_lit")==l.time,"each helicopter tick requires a new measurement");
  }
  int steers=FlightPublisher.steers,holds=FlightPublisher.holds;
  check(OpticalWeaponService.guide(shot)&&FlightPublisher.steers==steers+1,"helicopter entity submits a command only while lit");
  l.time++;OpticalVisibilityService.clear=false;publish.run();
  check(OpticalSeekerAdapter.observedAim(shot)==null&&shot.n.getLong("heli_lit")==l.time-1,"obstructed seeker cannot reuse a lit cue");
  check(OpticalWeaponService.guide(shot)&&FlightPublisher.steers==steers+1&&FlightPublisher.holds==holds+1,
      "obstruction holds current flight instead of a second steering owner");
  OpticalVisibilityService.clear=true;l.time++;
  check(OpticalSeekerAdapter.observedAim(shot)!=null,"one-tick emitter order tolerance");
  long last=shot.n.getLong("heli_lit");l.time++;
  check(OpticalSeekerAdapter.observedAim(shot)==null&&shot.n.getLong("heli_lit")==last,
      "a two-tick helicopter spot is stale inside the normal station TTL");
  l.time++;publish.run();OpticalRayBudget.of(l).charge(OpticalRayBudget.RAYS_PER_TICK);
  check(OpticalSeekerAdapter.observedAim(shot)==null&&shot.n.getLong("heli_lit")==last,"missing budget cannot extend laser lifetime");
  l.time++;OpticalLaserSources.remove(l,id);
  check(OpticalSeekerAdapter.observedAim(shot)==null&&!shot.n.getBoolean("heli_coast"),"lost spot immediately withholds steering");
  l.time=last+50;publish.run();
  check(OpticalSeekerAdapter.observedAim(shot)!=null&&shot.n.getLong("heli_lit")==l.time,"50 tick reacquisition boundary");
  l.time+=51;publish.run();
  check(OpticalSeekerAdapter.observedAim(shot)==null&&shot.n.getBoolean("heli_coast"),"51 ticks forces permanent coast");
  l.time++;publish.run();
  check(OpticalSeekerAdapter.observedAim(shot)==null,"a fresh spot cannot revive a coasting helicopter round");
  check(OpticalWeaponService.guide(shot)&&FlightPublisher.steers==steers+1&&FlightPublisher.holds==holds+2,
      "permanent coast retains optical authority and never steers");
 }
 static void checkStationRevocation(BlockPos rack,UUID op){
  var point=new Vec3(0,0,100);
  OpticalVisibilityService.clear=true;OpticalVisibilityService.measured=point;
  for(int cause=0;cause<4;cause++){
   var l=new ServerLevel();UUID id=UUID.randomUUID();
   var ref=OpticalTargetRef.world(l.dimension().location(),point);
   OpticalLaserSources.publish(l,new OpticalLaserSpot(id,1688,7,Vec3.ZERO,point,ref,l.time,op,13,true));
   var shot=new Entity(l);shot.n.putLong("launchShip",13);shot.n.putBoolean("vikhr",true);
   check(OpticalWeaponService.bindVikhr(l,rack,shot)&&point.equals(OpticalSeekerAdapter.observedAim(shot)),"station capture before revocation");
   var command=new FlightCommand();var state=new MunitionState();
   OpticalSeekerAdapter.observe(l,shot,state,command);
   check(command.guidance.active && OpticalSeekerAdapter.runtimePeriod(shot)==1,"runtime laser checks source on intervening ticks");
   l.time++;
   if(cause==0)OpticalLaserSources.remove(l,id);
   if(cause==1||cause==2)OpticalLaserSources.publish(l,new OpticalLaserSpot(id,cause==1?1777:1688,cause==2?8:7,Vec3.ZERO,point,ref,l.time,op,13,true));
   if(cause==3)com.yourname.radaraddon.vs2.VsPhysics.missingShip=13;
   try{
    OpticalSeekerAdapter.observe(l,shot,state,command);
    check(!command.guidance.active,"clear previously cached runtime request");
    check(OpticalSeekerAdapter.observedAim(shot)==null,"no stale command after "+List.of("off","code","group","carrier loss").get(cause));
   }finally{com.yourname.radaraddon.vs2.VsPhysics.missingShip=0;}
  }
 }
 static void checkLaserReceipts(BlockPos rack,UUID op){
  ServerLevel l=new ServerLevel(); UUID source=UUID.randomUUID(),other=UUID.randomUUID();
  Vec3 point=new Vec3(0,0,100);
  var ref=OpticalTargetRef.world(l.dimension().location(),point);
  var c=new WeaponLaunchContext(op,rack,WeaponSeekerMode.LASER,ref,point,Vec3.ZERO,l.time,source,1688,1);
  var spot=new OpticalLaserSpot(source,1688,7,Vec3.ZERO,point,ref,l.time,op,13,true);
  OpticalLaserSources.publish(l,spot);
  Entity a=launch(l,rack,c), b=launch(l,rack,c);
  OpticalWeaponService.rememberBombLaser(a,(byte)3,c,7);
  OpticalWeaponService.rememberBombLaser(b,(byte)4,c,7);
  var ledger=LaserLockLedger.find(l,op);
  check(ledger!=null&&ledger.locks()==0&&ledger.active(),"no receipts for launch alone");
  OpticalVisibilityService.clear=true;OpticalVisibilityService.measured=point;OpticalVisibilityService.velocity=Vec3.ZERO;
  check(point.equals(OpticalSeekerAdapter.observedAim(a))&&point.equals(OpticalSeekerAdapter.observedAim(b)),"actual observations");
  OpticalSeekerAdapter.observedAim(a);
  check(ledger.due(l.time)&&ledger.locks()==2&&!ledger.due(l.time),"two unique in-flight receipts");
  check(LaserLockLedger.find(l,other)==null&&LaserLockLedger.find(new ServerLevel(),op)==null,"operator and level isolate HUD");
  OpticalLaserSources.suspend(l,source);
  l.time+=11;
  check(OpticalLaserSources.get(l,source,1688)==null&&OpticalLaserSources.liveStations(l).isEmpty(),"occlusion cannot enable another launch");
  check(point.equals(OpticalSeekerAdapter.observedAim(a)),"brief loss coasts on last observation");
  check(ledger.due(l.time)&&ledger.locks()==0,"a vanished receiver ages out");
  l.time=spot.tick()+18;
  check(OpticalLaserSources.memory(l,source)!=null,"18-tick boundary");
  l.time++;
  check(OpticalLaserSources.memory(l,source)==null&&OpticalSeekerAdapter.observedAim(a)==null,"unobserved spot expires at 19");
  OpticalLaserSources.publish(l,new OpticalLaserSpot(source,1688,7,Vec3.ZERO,point,ref,l.time,other,13,true));
  check(OpticalSeekerAdapter.observedAim(a)==null,"same source cannot be taken over by another player");
  OpticalLaserSources.publish(l,new OpticalLaserSpot(source,1688,7,Vec3.ZERO,point,ref,l.time,op,13,true));
  for(int i=0;i<2;i++){l.time++;OpticalSeekerAdapter.observedAim(a);}
  check(ledger.locks()==1,"reacquire after visibility returns");
  OpticalLaserSources.suspend(l,source);
  UUID alt=UUID.randomUUID();
  OpticalLaserSources.publish(l,new OpticalLaserSpot(alt,1688,7,Vec3.ZERO,point,ref,l.time,op,14,true));
  check(OpticalLaserSources.replacement(l,OpticalLaserSources.memory(l,source))==null,"reject other carrier");
  OpticalLaserSources.publish(l,new OpticalLaserSpot(alt,1688,7,Vec3.ZERO,point,ref,l.time,op,13,true));
  for(int i=0;i<2;i++){l.time++;OpticalSeekerAdapter.observedAim(a);}
  check(a.n.getUUID("spot").equals(alt)&&ledger.locks()==1,"handoff only after the new return was measured");
  OpticalLaserSources.remove(l,alt);LaserLockLedger.status(l,op,alt,1688,7,false,null,"");
  check(!ledger.active()&&ledger.locks()==0&&OpticalSeekerAdapter.observedAim(a)==null,"off cancels old cue in same tick");
  OpticalLaserSources.publish(l,new OpticalLaserSpot(alt,1688,7,Vec3.ZERO,point,ref,l.time,op,13,true));
  a.vel=new Vec3(0,0,-1);
  for(int i=0;i<5;i++){l.time++;OpticalSeekerAdapter.observedAim(a);}
  check(ledger.due(l.time)&&ledger.locks()==0&&"OUT FOV".equals(ledger.reason()),"wrong cone never reports lock");
  OpticalLaserSources.publish(l,new OpticalLaserSpot(alt,1234,7,Vec3.ZERO,point,ref,l.time,op,13,true));
  check(OpticalSeekerAdapter.observedAim(a)==null&&ledger.due(l.time)&&"CODE ERR".equals(ledger.reason()),"changed code immediately rejects");
  OpticalLaserSources.clear(l);check(LaserLockLedger.find(l,op)==null,"unload releases HUD and receiver history");
 }
 static void checkBombPickup(BlockPos rack,UUID op){
  ServerLevel l=new ServerLevel();l.blocks.put(rack,new BlockEntity());
  UUID source=UUID.randomUUID();Vec3 gps=new Vec3(0,0,150),point=new Vec3(5,0,100);
  var ref=OpticalTargetRef.world(l.dimension().location(),point);
  var c=new WeaponLaunchContext(op,rack,WeaponSeekerMode.GPS,null,gps,Vec3.ZERO,l.time,source,2345,1);
  Entity bomb=launch(l,rack,c);OpticalWeaponService.rememberBombLaser(bomb,(byte)4,c,7);
  bomb.n.putBoolean("坐标模式",true);bomb.n.putBoolean("radaraddon_gps_only",true);
  check(OpticalSeekerAdapter.observedAim(bomb).equals(gps),"GPS before pod acquisition");
  OpticalVisibilityService.measured=point;
  for(int i=0;i<4;i++){
   l.time+=10;OpticalVisibilityService.clear=i!=2;
   OpticalLaserSources.publish(l,new OpticalLaserSpot(source,i==0?2222:2345,i==1?8:7,Vec3.ZERO,point,ref,l.time,op,3,true));
   var aim=OpticalSeekerAdapter.aim(l,bomb,new OpticalFlightState(c));
   if(i<3)check(gps.equals(aim)&&bomb.n.getBoolean("radaraddon_gps_only"),"no takeover on wrong code, group or occlusion");
   else check(point.equals(aim)&&!bomb.n.getBoolean("坐标模式")&&!bomb.n.contains("radaraddon_gps_only"),"valid source clears old GPS tags");
  }
  check(bomb.n.getBoolean("fromPod")&&source.equals(bomb.n.getUUID("spot")),"remember selected emitter after takeover");
  l.time+=100;check(OpticalSeekerAdapter.aim(l,bomb,new OpticalFlightState(c))==null,"no ghost return to old GPS after laser loss");
  Entity fixed=launch(l,rack,c);OpticalWeaponService.rememberBombLaser(fixed,(byte)7,c,7);
  check(!fixed.n.contains("group")&&gps.equals(OpticalSeekerAdapter.observedAim(fixed)),"other GPS missions remain fixed");
 }
 static void checkVikhr(BlockPos rack,UUID op){
  ServerLevel l=new ServerLevel();
  UUID id=UUID.randomUUID(),foreign=UUID.randomUUID();
  l.blocks.put(rack,new BlockEntity());
  OpticalVisibilityService.clear=true;
  for(Vec3 dir:new Vec3[]{new Vec3(0,0,1),new Vec3(1,0,0),new Vec3(0,0,-1),new Vec3(-1,0,0)}){
   l.time+=10;
   Vec3 point=dir.scale(100); OpticalVisibilityService.measured=point;
   var ref=OpticalTargetRef.world(l.dimension().location(),point);
   var c=new WeaponLaunchContext(op,rack,WeaponSeekerMode.LASER,ref,point,Vec3.ZERO,l.time,id,2345,1).withPodCue();
   OpticalLaserSources.publish(l,new OpticalLaserSpot(id,2345,7,Vec3.ZERO,point,ref,l.time,op,3,true));
   Entity shot=new Entity(l); shot.tickCount=1;shot.vel=dir;shot.n.putBoolean("vikhr",true);
   Entity released=OpticalWeaponService.fireUsing(l,rack,c,()->{
    OpticalWeaponService.bindBeforeSpawn(shot,rack);
    check(OpticalWeaponService.bindVikhr(l,rack,shot),"exact Vikhr station");
    if(!l.addFreshEntity(shot))return false;
    OpticalWeaponService.committedSpawn(l,rack,shot);return true;
   });
   check(released==shot&&shot.n.getBoolean("fromPod")&&shot.n.getUUID("spot").equals(id)
       &&shot.n.getInt("code")==2345&&shot.n.getInt("group")==7,"fresh optical contract and laser tags on admitted round");
   check(OpticalSeekerAdapter.observedAim(shot).equals(point)&&OpticalWeaponService.state(shot).captured,"first observation on launch axis");
   int before=FlightPublisher.steers;
   OpticalWeaponService.guide(shot);OpticalWeaponService.guide(shot);
   check(FlightPublisher.steers==before+1,"one EO command per tick");
   l.time+=100;
   OpticalLaserSources.publish(l,new OpticalLaserSpot(id,2345,8,Vec3.ZERO,point,ref,l.time,op,3,true));
   OpticalLaserSources.publish(l,new OpticalLaserSpot(foreign,2345,7,Vec3.ZERO,point,ref,l.time,op,9,true));
   check(OpticalSeekerAdapter.observedAim(shot)==null,"changed group and other ship blocked");
   Entity direct=new Entity(l);direct.n.putLong("launchShip",3);direct.n.putLong("target_ship",15);
   check(OpticalWeaponService.bindVikhr(l,rack,direct)&&id.equals(direct.n.getUUID("spot"))&&!direct.n.contains("target_ship"),"same carrier source overrides stale radar");
   Entity spare=new Entity(l);spare.n.putLong("launchShip",11);
   check(OpticalWeaponService.bindVikhr(l,rack,spare)&&!OpticalWeaponService.owns(spare),"other carriers never implicitly bound");
   OpticalLaserSources.publish(l,new OpticalLaserSpot(foreign,2345,7,Vec3.ZERO,point,ref,l.time,op,3,true));
   spare.n.putLong("launchShip",3);
   check(!OpticalWeaponService.bindVikhr(l,rack,spare)&&!OpticalWeaponService.owns(spare),"ambiguous direct release has no admission");
  }
 }
 static boolean launchRejected(ServerLevel l,BlockPos p,WeaponLaunchContext c){return OpticalWeaponService.fireUsing(l,p,c,()->{throw new AssertionError("must not launch");})==null;}
}'''

def main():
    javac = shutil.which('javac') or r'C:\Program Files\BellSoft\LibericaJDK-17\bin\javac.exe'
    java = str(Path(javac).with_name('java.exe' if javac.endswith('.exe') else 'java'))
    production = ['WeaponSeekerMode','WeaponLaunchContext','OpticalLaunchScope','OpticalFlightState','OpticalWeaponService','OpticalSeekerAdapter',
                  'OpticalTargetRef','OpticalTargetKind','OpticalChannel','OpticalObservation','OpticalVisibility','OpticalVisibilityResult','OpticalLaserSpot','OpticalLaserSources','LaserLockLedger','OpticalTrack','OpticalTrackState','OpticalAiPending','OpticalAiLaunches',
                  'OpticalTuning','OpticalRayBudget','OpticalSensorSpec','OpticalEnvironment']
    with tempfile.TemporaryDirectory(prefix='eo-weapons-') as directory:
        out = Path(directory)
        for name, text in S.items():
            path=out/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text,encoding='utf-8')
        harness=out/(P+'eo/EoWeaponChecks.java');harness.write_text(HARNESS,encoding='utf-8')
        files=[JAVA/(P+'eo/'+n+'.java') for n in production]+[JAVA/(P+'fleet/SpikeAttackPath.java'),JAVA/(P+'guidance/optical/SeekerOpticalProfile.java'),JAVA/(P+'bread/entity/Lmur305TvguidedtansheEntity.java'),JAVA/(P+'flight/FlightGuidance.java'),JAVA/(P+'ai/tac/HeliAgmGuidance.java'),JAVA/(P+'ai/tac/HeliRules.java'),JAVA/(P+'ai/tac/TacV.java')]
        subprocess.run([javac,'-encoding','UTF-8','-d',str(out/'classes'),*map(str,files),*map(str,out.rglob('*.java'))],check=True)
        subprocess.run([java,'-cp',str(out/'classes'),'com.yourname.radaraddon.eo.EoWeaponChecks'],check=True)
    # Wiring assertions supplement, and do not replace, executable behavior above.
    agm=(JAVA/(P+'bread/procedures/AgmMissilerackgoProcedure.java')).read_text(encoding='utf-8')
    assert 'getEntitiesOfClass' not in agm and agm.count('defaultAgmBeforeSpawn')==4
    for name in ('Agm1trailProcedure','Agm2trailProcedure'):
        assert 'OpticalWeaponService.guide' in (JAVA/(P+'bread/procedures/'+name+'.java')).read_text(encoding='utf-8')
    runtime=(JAVA/(P+'munition/runtime/MunitionRuntime.java')).read_text(encoding='utf-8')
    assert 'OpticalSeekerAdapter.observe' in runtime and 'OpticalSeekerAdapter.runtimePeriod(r.representation):4' in runtime
    laser=(JAVA/(P+'guidance/LaserSpotGuidance.java')).read_text(encoding='utf-8')
    capable=laser[laser.index('public static boolean isLaserCapable('):]
    assert capable.index('f.round() == FleetRound.VIKHR) return true;') < capable.index('n.contains("cruise")')
    launch=(JAVA/(P+'fleet/FleetLaunch.java')).read_text(encoding='utf-8')
    vikhr=launch.index('OpticalWeaponService.bindVikhr(')
    assert launch.index('RackVsLaunch.stampShipVelocityBeforeSpawn(')<vikhr<launch.index('RackNativeFire.add(',vikhr)
    entity=(JAVA/(P+'fleet/FleetCruisemissileEntity.java')).read_text(encoding='utf-8')
    assert entity.index('super.tick()')<entity.index('OpticalWeaponService.owns(this)')<entity.index('FleetFlight.hold(this)')
    print('EO actual launch/runtime wiring: 7 checks passed')

if __name__ == '__main__':
    main()
