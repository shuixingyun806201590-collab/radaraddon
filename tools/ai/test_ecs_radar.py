"""Compile actual ECS memory/link/visibility/console/codec against explicit game boundary fixtures.
No VS runtime, renderer or Forge handshake is claimed by this test.
"""
from pathlib import Path
import shutil, subprocess, tempfile, sys
ROOT=Path(__file__).resolve().parents[2]
BASE='com/yourname/radaraddon/'
# Pure ECS-2 core compiled for real next to the console (planner, station, ledger, queue, frame/HUD codec).
ECS2_PURE=['Ecs2Station','EcsWorld','EcsPlanner','EcsPlan','EcsPlanItem','EcsGunPolicy','EcsBudget','EcsDoctrine','EcsResponse',
 'EcsPriority','EcsWeaponsStatus','EcsShooterKind','EcsShooterState','EcsTrackView','EcsShotLedger','EcsShot','EcsShotState',
 'EcsConfirmQueue','EcsPending','EcsEventLog','EcsLogEntry','EcsLogCode','EcsFlash','EcsRejectReason','EcsRejectTally',
 'EcsHitReceipt','EcsRcwsJob','EcsGeometry','EcsAntennaOption','EcsAntennaPick','EcsFrameTrack','EcsFrameCard',
 'EcsFrameInterceptor','EcsHullPlan','Ecs2Frame','Ecs2Hud','EcsHudThreat','Ecs2FramePacket','Ecs2HudPacket']

def tree():
 f={}
 def add(name,body):
  pkg,_,cls=name.rpartition('.')
  f[name.replace('.','/')+'.java']='package '+pkg+';\n'+body
 add('net.minecraft.world.phys.Vec3', '''public record Vec3(double x,double y,double z) {
 public static final Vec3 ZERO=new Vec3(0,0,0); public Vec3 add(Vec3 b){return new Vec3(x+b.x,y+b.y,z+b.z);}
 public Vec3 subtract(Vec3 b){return new Vec3(x-b.x,y-b.y,z-b.z);} public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
 public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());}
 public Vec3 normalize(){return scale(1/length());} public double dot(Vec3 b){return x*b.x+y*b.y+z*b.z;}
 public double distanceToSqr(Vec3 b){return subtract(b).lengthSqr();} public double distanceTo(Vec3 b){return Math.sqrt(distanceToSqr(b));}
 public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
 }'''.replace('public record Vec3(double x,double y,double z) {','public class Vec3 { public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}'))
 add('net.minecraft.core.BlockPos', '''public record BlockPos(int getX,int getY,int getZ) {
 public static final BlockPos ZERO=new BlockPos(0,0,0); public BlockPos immutable(){return this;}
 public long asLong(){return ((long)getX<<32)^((long)getZ<<16)^getY;} public static BlockPos of(long v){return new BlockPos((int)(v>>32),(int)(v&65535),(int)((v>>16)&65535));}
 }''')
 add('net.minecraft.util.Mth','public class Mth {public static int floor(double v){return (int)Math.floor(v);}}')
 add('net.minecraft.world.phys.AABB','public class AABB {public double getXsize(){return 10;}public double getZsize(){return 10;}public AABB inflate(double d){return this;}public boolean contains(net.minecraft.world.phys.Vec3 p){return true;}}')
 add('net.minecraft.world.level.Level','public class Level { public boolean isClientSide; public long time;public long getGameTime(){return time;} }')
 add('net.minecraft.server.level.ServerLevel','''public class ServerLevel extends net.minecraft.world.level.Level {
 public final java.util.Map<String,Boolean> missing=new java.util.HashMap<>(); public ServerLevel getChunkSource(){return this;}
 public Object getChunkNow(int x,int z){return missing.containsKey(x+","+z)?null:this;}
 public final java.util.List<ServerPlayer> players=new java.util.ArrayList<>();public java.util.List<ServerPlayer> players(){return players;}
 public final net.minecraft.server.MinecraftServer server=new net.minecraft.server.MinecraftServer();public net.minecraft.server.MinecraftServer getServer(){return server;}
 }''')
 add('net.minecraft.server.MinecraftServer','public class MinecraftServer {public int ticks=1000;public int getTickCount(){return ticks;}}')
 add('net.minecraft.server.level.ServerPlayer','public class ServerPlayer extends net.minecraft.world.entity.player.Player {public net.minecraft.world.inventory.AbstractContainerMenu containerMenu;}')
 add('net.minecraft.world.level.block.state.BlockState','public class BlockState {}')
 add('net.minecraft.world.level.block.entity.BlockEntity','''public class BlockEntity {
 protected net.minecraft.world.level.Level level; protected net.minecraft.core.BlockPos worldPosition;
 public BlockEntity(Object t,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){worldPosition=p;}
 public void setLevel(net.minecraft.world.level.Level l){level=l;}public void setChanged(){}public void setRemoved(){}
 protected void saveAdditional(net.minecraft.nbt.CompoundTag t){}public void load(net.minecraft.nbt.CompoundTag t){}
 }''')
 add('net.minecraft.nbt.CompoundTag','''public class CompoundTag {
 private final java.util.Map<String,Object> m=new java.util.HashMap<>(); public boolean contains(String k){return m.containsKey(k);}
 public void putBoolean(String k,boolean v){m.put(k,v);} public boolean getBoolean(String k){return Boolean.TRUE.equals(m.get(k));}
 public void putInt(String k,int v){m.put(k,v);}public int getInt(String k){return ((Number)m.getOrDefault(k,0)).intValue();}
 public void putLong(String k,long v){m.put(k,v);}public long getLong(String k){return ((Number)m.getOrDefault(k,0L)).longValue();}
 public void putIntArray(String k,int[] v){m.put(k,v.clone());}public int[] getIntArray(String k){Object o=m.get(k);return o instanceof int[] a?a.clone():new int[0];}
 public void putLongArray(String k,long[] v){m.put(k,v.clone());}public long[] getLongArray(String k){Object o=m.get(k);return o instanceof long[] a?a.clone():new long[0];}
 }''')
 add('net.minecraft.network.chat.Component','public record Component(String value){public static Component translatable(String s){return new Component(s.contains("portableantimissile")?"反导导弹":s);}public static Component literal(String s){return new Component(s);} public String getString(){return value;}}')
 for name in ['net.minecraft.world.entity.player.Inventory','net.minecraft.world.entity.player.Player','net.minecraft.world.inventory.AbstractContainerMenu']:
  add(name,'public class '+name.rsplit('.',1)[1]+(' {public net.minecraft.world.phys.Vec3 position(){return net.minecraft.world.phys.Vec3.ZERO;}public void displayClientMessage(net.minecraft.network.chat.Component c,boolean b){}}' if name.endswith('.Player') else ' {}'))
 add('net.minecraft.world.MenuProvider','''public interface MenuProvider {net.minecraft.network.chat.Component getDisplayName(); net.minecraft.world.inventory.AbstractContainerMenu createMenu(int i,net.minecraft.world.entity.player.Inventory v,net.minecraft.world.entity.player.Player p);}''')
 add('net.minecraft.world.entity.Entity','''public class Entity {public java.util.UUID id=java.util.UUID.randomUUID();public net.minecraft.world.phys.Vec3 pos=new net.minecraft.world.phys.Vec3(100,70,0),vel=new net.minecraft.world.phys.Vec3(-1,0,0);public boolean alive=true;
 public boolean isAlive(){return alive;}public java.util.UUID getUUID(){return id;}public net.minecraft.world.phys.Vec3 position(){return pos;}public net.minecraft.world.phys.Vec3 getDeltaMovement(){return vel;}public Object getType(){return this;}}''')
 add('net.minecraftforge.registries.ForgeRegistries','public class ForgeRegistries {public static final ForgeRegistries ENTITY_TYPES=new ForgeRegistries();public String getKey(Object o){return "test:agm";}}')
 add('net.minecraftforge.network.NetworkEvent','public class NetworkEvent {public static class Context {public void enqueueWork(Runnable r){r.run();}public void setPacketHandled(boolean b){}}}')
 add('com.yourname.radaraddon.RadarAddonMod','public class RadarAddonMod {public static final java.util.function.Supplier<Object> MISSILE_WARNING_ENTITY=()->null;}')
 add('com.yourname.radaraddon.guidance.RadiatingEmitterKind','public enum RadiatingEmitterKind { SEARCH }')
 add('com.yourname.radaraddon.guidance.RadiatingEmitterIndex','''public class RadiatingEmitterIndex {
 public static boolean emitting; public static net.minecraft.core.BlockPos rf;
 public static void remove(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){emitting=false;}
 public static void upsert(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,long sid,RadiatingEmitterKind k,boolean on,net.minecraft.core.BlockPos antenna){emitting=on;rf=antenna;}
 }''')
 add('com.yourname.radaraddon.menu.MissileWarningMenu','public class MissileWarningMenu extends net.minecraft.world.inventory.AbstractContainerMenu {private final net.minecraft.core.BlockPos pos;public MissileWarningMenu(int id,net.minecraft.core.BlockPos pos){this.pos=pos;}public net.minecraft.core.BlockPos getBlockPos(){return pos;}}')
 add('com.yourname.radaraddon.network.SafeClientDispatch','public class SafeClientDispatch {public static void run(String s,Class<?> c,Object o){}public static void run(String h,String s,Class<?> c,Object o){}}')
 add('com.yourname.radaraddon.network.RadarAddonNetwork','''public class RadarAddonNetwork {public static MissileWarningDataPacket last;
 public static void sendToNearbyPlayers(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,Object o){if(o instanceof MissileWarningDataPacket m)last=m;}
 public static void sendToClient(net.minecraft.server.level.ServerPlayer sp,Object o){if(o instanceof MissileWarningDataPacket m)last=m;}}''')
 add('com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity','''public class RadarAntennaBlockEntity {
 public boolean feed=true,exclusive=false,owner=false,share=true;public int spins;
 public boolean hasFeed(){return feed;}public boolean isExclusive(){return exclusive;}public boolean isOwner(net.minecraft.core.BlockPos p){return owner;}
 public boolean isShareUser(net.minecraft.core.BlockPos p){return share;}public String effectiveCallsign(){return "TEST";}public void commandSpin(int p,net.minecraft.core.BlockPos b){spins++;}}''')
 add('com.yourname.radaraddon.radar.AntennaIndex','''public class AntennaIndex {public static com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity ant;public static boolean range=true;
 public static com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity getIfPresent(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return ant;}
 public static boolean inBindRange(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos a,net.minecraft.core.BlockPos b){return range;}}''')
 add('com.yourname.radaraddon.radar.AntennaBindOps','''public class AntennaBindOps {public enum Kind{ECS}public static boolean iff=true;
 public static boolean iffAllows(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos a,net.minecraft.core.BlockPos b,Object p){return iff;}
 public static void syncDirectory(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,Kind k){} }''')
 add('com.yourname.radaraddon.radar.ScanContext','''public class ScanContext {
 public static boolean flooded=false,sector=true;public net.minecraft.server.level.ServerLevel level;public net.minecraft.world.phys.Vec3 origin=new net.minecraft.world.phys.Vec3(0,70,0),beamDir=new net.minecraft.world.phys.Vec3(1,0,0);public double maxRange=1000,headingDeg;public float freqGhz=10;
 public static ScanContext forEcs(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity a,int r,float h){ScanContext c=new ScanContext();c.level=l;c.maxRange=r;return c;}
 public boolean searchFlooded(){return flooded;}public boolean inSector(net.minecraft.world.phys.Vec3 p){return sector;}public boolean inRange(net.minecraft.world.phys.Vec3 p){return origin.distanceTo(p)<=maxRange;}public boolean targetVisible(net.minecraft.world.phys.Vec3 p){return p.y>=0;}}
 ''')
 add('com.yourname.radaraddon.radar.SensorScanOps','''public class SensorScanOps {public static boolean jam;public static Object queryFrom(ScanContext c,net.minecraft.server.level.ServerLevel l,com.yourname.radaraddon.sensor.RadarQueryMode m){return c;}public static Boolean jamVerdict(net.minecraft.server.level.ServerLevel l,Object q){return jam;}}''')
 add('com.yourname.radaraddon.sensor.RadarQueryMode','public enum RadarQueryMode {RWS}')
 add('com.yourname.radaraddon.sensor.RadarJamRules','public class RadarJamRules {public static boolean suppressed(Boolean b){return b;}}')
 add('com.yourname.radaraddon.radar.SensorRf','''public class SensorRf {public static boolean visible=true;public static double lambdaGhz(float f){return .03;}public static boolean detect(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b,double wave){return visible;}}''')
 add('com.yourname.radaraddon.radar.SensorTickGate','public class SensorTickGate {public static boolean run=true;public static boolean shouldRun(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return run;}}')
 add('com.yourname.radaraddon.radar.SensorIdlePower','''public class SensorIdlePower {public static int calls;public static boolean tickIdle(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,Object b,boolean use){calls++;return false;}public static boolean isGuiOrWatch(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return true;}}''')
 add('com.yourname.radaraddon.vs2.VsPhysics','''public class VsPhysics {public static boolean isLiveLevel(net.minecraft.world.level.Level l){return true;}public static Object shipAt(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return null;}public static long shipId(Object s){return 0;}public static net.minecraft.world.phys.AABB worldBounds(Object s){return null;}
 public static net.minecraft.world.phys.Vec3 pointVelocity(Object s,net.minecraft.world.phys.Vec3 p){return net.minecraft.world.phys.Vec3.ZERO;}public static java.util.List<Object> rayShips(net.minecraft.world.level.Level l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){return java.util.List.of();}}''')
 add('com.yourname.radaraddon.vs2.VsShipCache','public class VsShipCache {public static net.minecraft.world.phys.Vec3 getRadarWorldPos(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return new net.minecraft.world.phys.Vec3(0,70,0);}}')
 add('com.yourname.radaraddon.vs2.WorldShipRayHit','public record WorldShipRayHit(boolean miss){}')
 add('com.yourname.radaraddon.vs2.WorldShipRayClip','''public class WorldShipRayClip {public static boolean complete=true,clear=true;public static int calls;
 public static WorldShipRayCheck clipMunition(net.minecraft.world.level.Level l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b,long skip,java.util.List<WorldShipRayTarget> ships){calls++;return new WorldShipRayCheck(new WorldShipRayHit(clear),complete,b);}}''')
 add('com.yourname.radaraddon.ActiveMissileIndex','''public class ActiveMissileIndex {public static final java.util.List<net.minecraft.world.entity.Entity> entities=new java.util.ArrayList<>();public static int queries;
 public record Snap(java.util.UUID id,net.minecraft.world.phys.Vec3 pos){}
 public static boolean any;public static boolean anyWithin(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p,double r){return any;}
 public static java.util.List<Snap> query(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p,double r){queries++;return entities.stream().map(e->new Snap(e.id,e.pos)).toList();}
 public static net.minecraft.world.entity.Entity resolve(net.minecraft.server.level.ServerLevel l,java.util.UUID id){return entities.stream().filter(e->e.id.equals(id)).findFirst().orElse(null);}}''')
 add('com.yourname.radaraddon.combat.IncomingMunitionFilter','public class IncomingMunitionFilter {public static boolean ignoreForWarnAndAps(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3 p,net.minecraft.world.entity.Entity e){return false;}}')
 add('com.yourname.radaraddon.firecontrol.FireControlShellTrace','public class FireControlShellTrace {public static boolean isCiwsCannonShell(net.minecraft.world.entity.Entity e){return false;}}')
 add('com.yourname.radaraddon.aps.ApsInterceptorGuidance','public class ApsInterceptorGuidance {public static boolean isInterceptor(net.minecraft.world.entity.Entity e){return false;}public static boolean isValidThreat(net.minecraft.world.entity.Entity e){return true;}}')
 add('com.yourname.radaraddon.aps.ApsFireControl','public class ApsFireControl {public static java.util.List<Object> findReadyCells(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return java.util.List.of();}public static int countReadyRounds(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return 8;}public static int countCells(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return 2;}}')
 add('com.yourname.radaraddon.aps.EcsWeaponInventory','public class EcsWeaponInventory {public static java.util.List<EcsWeaponStock> read(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,java.util.List<?> cells){return java.util.List.of(new EcsWeaponStock("radaraddon:portableantimissilemissile","item.radaraddon.portableantimissilemissile",8,8));}}')
 add('com.yourname.radaraddon.aps.ApsEngagementCoordinator','''public class ApsEngagementCoordinator {public static int launches,autoHints,clears,ages;public static void age(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){ages++;}public static ApsEngStatus statusOf(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,java.util.UUID id){return ApsEngStatus.TRACK;}
 public static boolean tryEngage(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,java.util.UUID id,boolean force){launches++;return true;}
 public static void tickAuto(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,ApsMode m,Iterable<ApsThreatHint> h){autoHints=0;for(var x:h)autoHints++;}
 public static void clear(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){clears++;}}''')
 add('com.yourname.radaraddon.ecs2.EcsLiveWorld','''public class EcsLiveWorld implements EcsWorld {
 public static int fired,releases,dispatched,lastTargets;public static java.util.List<EcsTrackView> seen=new java.util.ArrayList<>();
 private final net.minecraft.server.level.ServerLevel l;private final net.minecraft.core.BlockPos p;
 public EcsLiveWorld(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,boolean vs){this.l=l;this.p=p;}
 public net.minecraft.server.level.ServerLevel level(){return l;}public void engageHostileVs(boolean b){}public void engageUnknownVs(boolean b){}
 public long now(){return l.getGameTime();}
 public java.util.List<EcsShooterState> shooters(java.util.Set<Long> d){return java.util.List.of(new EcsShooterState(0,EcsShooterKind.VLS,1L,"VLS",0,70,0,8,8,0,0,100,true,0f,false,30,400,null));}
 public boolean threatAlive(java.util.UUID id,long s){return true;}public boolean interceptorFlying(int id){return true;}
 public EcsHitReceipt receipt(java.util.UUID id){return null;}public boolean engagedElsewhere(java.util.UUID id){return false;}
 public int fire(EcsPlanItem i,EcsTrackView t,EcsShooterState s){fired++;com.yourname.radaraddon.aps.ApsEngagementCoordinator.launches++;return 7;}
 public long expectedFlightTicks(EcsShooterState s,EcsTrackView t){return 100;}
 public void guns(EcsGunPolicy pol,java.util.List<EcsTrackView> t){if(pol==EcsGunPolicy.RELEASE)com.yourname.radaraddon.aps.CiwsGunControl.release(l,p);else com.yourname.radaraddon.aps.CiwsGunControl.dispatch(l,p,com.yourname.radaraddon.aps.ApsMode.AUTO,t.stream().map(v->new com.yourname.radaraddon.aps.ApsThreatHint(v.id(),v.distance(),v.ttiSec(),v.closing(),new net.minecraft.world.phys.Vec3(v.x(),v.y(),v.z()))).toList(),false);}
 public void rcws(EcsShooterState s,EcsTrackView t,int a){}public double vlsSpeedBpt(){return 7.9;}public double samSpeedBpt(){return 16;}
 public double[] interceptorState(int id){return null;}public void diag(String c,String m){}}''')
 add('com.yourname.radaraddon.ecs2.EcsAirContacts','public class EcsAirContacts {public static int observe(net.minecraft.server.level.ServerLevel l,com.yourname.radaraddon.radar.ScanContext c,long own,com.yourname.radaraddon.aps.EcsRadarMemory m,long now,int budget){return 0;}}')
 add('com.yourname.radaraddon.ecs2.EcsAntennaScan','public class EcsAntennaScan {public static java.util.List<EcsAntennaOption> options(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos c,net.minecraft.core.BlockPos b){return java.util.List.of();}public static boolean bindRecommended(net.minecraft.server.level.ServerPlayer p,net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos c,net.minecraft.core.BlockPos b){return false;}}')
 add('com.yourname.radaraddon.ecs2.EcsHullScan','public class EcsHullScan {public static EcsHullPlan plan(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos c,net.minecraft.world.phys.Vec3 o){return EcsHullPlan.NONE;}}')
 add('com.yourname.radaraddon.ecs2.EcsArmory','public class EcsArmory {public static void invalidate(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){}}')
 add('com.yourname.radaraddon.ecs2.Ecs2Network','public class Ecs2Network {public static final String CLIENT_HOOKS="x";public static final java.util.List<Object> sent=new java.util.ArrayList<>(),toServer=new java.util.ArrayList<>();public static void sendToClient(net.minecraft.server.level.ServerPlayer p,Object o){sent.add(o);}public static void sendToServer(Object o){toServer.add(o);}}')
 add('com.yourname.radaraddon.ecs2.Ecs2CommandPacket','''public class Ecs2CommandPacket {public static final int SET_MODE=0,SET_DOCTRINE=1,PRESET=2,SAVE_CUSTOM=3,CONFIRM=4,VETO=5,REASSIGN=6,CONFIRM_ALL=7,ENGAGE=8,TOGGLE_SHOOTER=9,BIND_RECOMMENDED=10,RESET_STATS=11,SET_UNKNOWN_VS=12;
 public int op,arg;public java.util.UUID target;public long key;public int[] array=new int[0];public net.minecraft.core.BlockPos console;
 public Ecs2CommandPacket(){}
 public Ecs2CommandPacket(net.minecraft.core.BlockPos c,int op,java.util.UUID t,int arg,long key,int[] a){console=c;this.op=op;target=t;this.arg=arg;this.key=key;array=a==null?new int[0]:a.clone();}
 public static Ecs2CommandPacket simple(net.minecraft.core.BlockPos c,int op){return new Ecs2CommandPacket(c,op,null,0,0L,null);}
 public static Ecs2CommandPacket target(net.minecraft.core.BlockPos c,int op,java.util.UUID id,int arg){return new Ecs2CommandPacket(c,op,id,arg,0L,null);}}''')
 add('com.yourname.radaraddon.ecs2.EcsThreatProbes','''public class EcsThreatProbes {public static EcsThreatVerdict classify(net.minecraft.world.entity.Entity e,boolean f){return EcsThreatClassifier.classify(EcsThreatProbe.entity("agm_1tanshe","entity",null,false,f,false,false));}}''')
 add('com.yourname.radaraddon.aps.CiwsGunControl','''public class CiwsGunControl {public static ApsMode last;public static int hints,releases;
 public static void release(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){releases++;last=null;hints=0;}
 public static void dispatch(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,ApsMode mode,Iterable<ApsThreatHint> h,boolean vs){last=mode;hints=0;for(var x:h)hints++;}}''')
 add('net.minecraft.network.FriendlyByteBuf',r'''public class FriendlyByteBuf {
 private final java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();private java.nio.ByteBuffer in;
 public FriendlyByteBuf(){}public FriendlyByteBuf(byte[] b){in=java.nio.ByteBuffer.wrap(b);}public byte[] bytes(){return out.toByteArray();}
 private void put(byte[] b){out.writeBytes(b);}public void writeBytes(byte[] b){put(b);}public void readBytes(byte[] b){in.get(b);}public void writeByte(int b){out.write(b);}public byte readByte(){return in.get();}public int readUnsignedByte(){return readByte()&255;}
 public void writeBoolean(boolean b){writeByte(b?1:0);}public boolean readBoolean(){return readByte()!=0;}
 public void writeInt(int n){put(java.nio.ByteBuffer.allocate(4).putInt(n).array());}public int readInt(){return in.getInt();}
 public void writeLong(long n){put(java.nio.ByteBuffer.allocate(8).putLong(n).array());}public long readLong(){return in.getLong();}
 public void writeDouble(double n){put(java.nio.ByteBuffer.allocate(8).putDouble(n).array());}public double readDouble(){return in.getDouble();}
 public void writeFloat(float n){put(java.nio.ByteBuffer.allocate(4).putFloat(n).array());}public float readFloat(){return in.getFloat();}
 public void writeVarInt(int n){while((n&~127)!=0){writeByte((n&127)|128);n>>>=7;}writeByte(n);}public int readVarInt(){int n=0;for(int i=0;i<5;i++){int b=readUnsignedByte();n|=(b&127)<<(7*i);if((b&128)==0)return n;}throw new IllegalArgumentException();}
 public void writeUUID(java.util.UUID id){put(java.nio.ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array());}public java.util.UUID readUUID(){return new java.util.UUID(in.getLong(),in.getLong());}
 public void writeBlockPos(net.minecraft.core.BlockPos p){put(java.nio.ByteBuffer.allocate(8).putLong(p.asLong()).array());}public net.minecraft.core.BlockPos readBlockPos(){return net.minecraft.core.BlockPos.of(in.getLong());}
 public void writeUtf(String s,int max){if(s.length()>max)throw new IllegalArgumentException();byte[] b=s.getBytes(java.nio.charset.StandardCharsets.UTF_8);writeVarInt(b.length);put(b);}
 public String readUtf(int max){int n=readVarInt();if(n<0||n>max*3)throw new IllegalArgumentException();byte[] b=new byte[n];in.get(b);String s=new String(b,java.nio.charset.StandardCharsets.UTF_8);if(s.length()>max)throw new IllegalArgumentException();return s;}
 }''')
 for rel in ['aps/EcsWeaponStock.java','aps/EcsSensorState.java','aps/EcsRadarContact.java','aps/EcsRadarMemory.java','aps/EcsRadarLink.java','aps/EcsRadarVisibility.java','aps/ApsMode.java','aps/ApsEngStatus.java','aps/ApsThreatHint.java','block/entity/MissileWarningBlockEntity.java','block/entity/MissileWarningTrack.java','network/MissileWarningDataPacket.java','guidance/aam/MissDistance.java','vs2/WorldShipRayTarget.java','vs2/WorldShipRayCheck.java','client/screen/EcsLayout.java','ecs2/EcsThreatClass.java','ecs2/EcsThreatVerdict.java','ecs2/EcsThreatProbe.java','ecs2/EcsThreatClassifier.java']+['ecs2/'+n+'.java' for n in ECS2_PURE]:
  f[BASE+rel]=(ROOT/'src/main/java'/BASE/rel).read_text(encoding='utf-8-sig')
 return f

HARNESS=r'''
import com.yourname.radaraddon.aps.*;import com.yourname.radaraddon.block.entity.*;import com.yourname.radaraddon.radar.*;import com.yourname.radaraddon.network.*;import com.yourname.radaraddon.vs2.*;import com.yourname.radaraddon.ActiveMissileIndex;import com.yourname.radaraddon.client.screen.EcsLayout;
import net.minecraft.world.phys.*;import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import net.minecraft.network.*;import java.util.*;
public class EcsHarness {
 static int checks;static void check(boolean b,String m){if(!b)throw new AssertionError(m);checks++;}
 static void rejected(byte[] b,String m){try{MissileWarningDataPacket.decode(new FriendlyByteBuf(b));}catch(RuntimeException e){checks++;return;}throw new AssertionError(m);}
 static void scan(ServerLevel l,MissileWarningBlockEntity b,long t){l.time=t;MissileWarningBlockEntity.tick(l,BlockPos.ZERO,null,b);}
 public static void main(String[] args)throws Exception{
  Vec3 p=new Vec3(100,70,0),v=new Vec3(-1,0,0);UUID id=UUID.randomUUID();EcsRadarMemory mem=new EcsRadarMemory();
  mem.observe(id,p,v,"MSL",100);check(mem.authorizes(id,120),"fresh boundary");check(!mem.authorizes(id,121),"expired fire");check(!mem.authorizes(id,99),"clock rollback");
  check(mem.snapshot(150).get(0).pos()==p,"coast keeps measured position");check(mem.snapshot(201).isEmpty(),"display expires");
  mem.observe(id,new Vec3(Double.NaN,0,0),v,"MSL",0);check(mem.snapshot(0).isEmpty(),"nonfinite ignored");
  for(int i=0;i<100;i++)mem.observe(new UUID(0,i),p,v,"MSL",i);check(mem.snapshot(99).size()==64,"bounded memory");mem.clear();check(!mem.authorizes(id,99),"clear revokes");
  ServerLevel l=new ServerLevel();BlockPos dish=new BlockPos(4,70,4);
  ServerPlayer operator=new ServerPlayer();operator.containerMenu=new com.yourname.radaraddon.menu.MissileWarningMenu(1,BlockPos.ZERO);l.players.add(operator);RadarAntennaBlockEntity ant=new RadarAntennaBlockEntity();AntennaIndex.ant=ant;
  check(EcsRadarLink.resolve(l,BlockPos.ZERO,null,true,1000,Float.NaN).state()==EcsSensorState.UNBOUND,"no automatic antenna fallback");
  check(EcsRadarLink.resolve(l,BlockPos.ZERO,dish,false,1000,0).state()==EcsSensorState.OFF,"off");
  AntennaIndex.ant=null;check(EcsRadarLink.resolve(l,BlockPos.ZERO,dish,true,1000,0).state()==EcsSensorState.UNAVAILABLE,"unloaded");AntennaIndex.ant=ant;
  AntennaIndex.range=false;check(!EcsRadarLink.resolve(l,BlockPos.ZERO,dish,true,1000,0).active(),"out of range");AntennaIndex.range=true;
  AntennaBindOps.iff=false;check(!EcsRadarLink.resolve(l,BlockPos.ZERO,dish,true,1000,0).active(),"IFF denial");AntennaBindOps.iff=true;
  ant.exclusive=true;check(EcsRadarLink.resolve(l,BlockPos.ZERO,dish,true,1000,0).state()==EcsSensorState.BUSY,"exclusive other owner");ant.exclusive=false;
  ant.share=false;check(!EcsRadarLink.resolve(l,BlockPos.ZERO,dish,true,1000,0).active(),"lease missing");ant.share=true;
  ant.feed=false;check(EcsRadarLink.resolve(l,BlockPos.ZERO,dish,true,1000,0).state()==EcsSensorState.NO_FEED,"feed missing");ant.feed=true;
  ScanContext.flooded=true;check(!EcsRadarLink.resolve(l,BlockPos.ZERO,dish,true,1000,0).active(),"flooded");ScanContext.flooded=false;
  SensorScanOps.jam=true;check(!EcsRadarLink.resolve(l,BlockPos.ZERO,dish,true,1000,0).active(),"jammed");SensorScanOps.jam=false;
  var ctx=EcsRadarLink.resolve(l,BlockPos.ZERO,dish,true,1000,0).context();check(EcsRadarVisibility.detects(ctx,p),"clear path");
  ScanContext.sector=false;check(!EcsRadarVisibility.detects(ctx,p),"outside beam");ScanContext.sector=true;
  l.missing.put("2,0",true);int rays=WorldShipRayClip.calls;check(!EcsRadarVisibility.detects(ctx,p)&&rays==WorldShipRayClip.calls,"unknown path rejected before ray");l.missing.clear();
  l.missing.put("1,0",true);check(!EcsRadarVisibility.detects(ctx,new Vec3(32,70,32)),"corner side column unknown");l.missing.clear();
  WorldShipRayClip.complete=false;check(!EcsRadarVisibility.detects(ctx,p),"unknown ship geometry");WorldShipRayClip.complete=true;
  WorldShipRayClip.clear=false;check(!EcsRadarVisibility.detects(ctx,p),"occluded");WorldShipRayClip.clear=true;
  SensorRf.visible=false;check(!EcsRadarVisibility.detects(ctx,p),"RF gate");SensorRf.visible=true;
  MissileWarningBlockEntity ecs=new MissileWarningBlockEntity(BlockPos.ZERO,null);ecs.setLevel(l);Entity e=new Entity();e.id=id;ActiveMissileIndex.entities.add(e);
  scan(l,ecs,0);check(ActiveMissileIndex.queries==0&&ecs.getMissileTracks().isEmpty(),"unbound console never searches");check(!ecs.engageThreat(id),"forged UUID without radar refused");
  ecs.setApsMode(ApsMode.MANUAL);ecs.setAntennaBind(dish,false);scan(l,ecs,5);
  check(ecs.getMissileTracks().size()==1&&ecs.ecs2().lastPlan()!=null&&ecs.ecs2().lastPlan().reasons().get(id)==com.yourname.radaraddon.ecs2.EcsRejectReason.MANUAL&&com.yourname.radaraddon.ecs2.EcsLiveWorld.fired==0,"actual console measured observation reaches the ECS-2 planner; manual mode holds it");
  check(com.yourname.radaraddon.guidance.RadiatingEmitterIndex.emitting&&dish.equals(com.yourname.radaraddon.guidance.RadiatingEmitterIndex.rf),"emission uses antenna block");
  check(ecs.engageThreat(id)&&com.yourname.radaraddon.ecs2.EcsLiveWorld.fired==1,"manual known fresh target admitted (one round)");check(!ecs.engageThreat(UUID.randomUUID()),"unknown UUID refused with healthy radar");
  Vec3 measured=ecs.getMissileTracks().get(0).pos();e.pos=new Vec3(200,80,0);ScanContext.sector=false;scan(l,ecs,30);
  check(ecs.getMissileTracks().get(0).pos()==measured&&ecs.getMissileTracks().get(0).ageTicks()==25,"actual console coasts without entity truth refresh");
  check(ecs.ecs2().lastPlan().reasons().get(id)==com.yourname.radaraddon.ecs2.EcsRejectReason.STALE&&CiwsGunControl.hints==0&&!ecs.engageThreat(id),"stale contact grants neither automatic nor manual fire nor a gun target");
  ScanContext.sector=true;scan(l,ecs,35);ant.feed=false;check(!ecs.engageThreat(id),"feed removed between scans blocks immediate manual launch");scan(l,ecs,40);
  check(ecs.getMissileTracks().isEmpty()&&CiwsGunControl.last==null&&CiwsGunControl.releases>0,"invalid radar clears tracks and releases the CIWS to local autonomy (ECS-2 E0: never dispatch OFF)");ant.feed=true;
  scan(l,ecs,45);ecs.setPowered(false);check(!ecs.engageThreat(id)&&ecs.getMissileTracks().isEmpty(),"power off revokes authority");ecs.setPowered(true);scan(l,ecs,50);
  ecs.setApsMode(ApsMode.OFF);check(!ecs.engageThreat(id),"observe-only refuses manual fire");ecs.setApsMode(ApsMode.AUTO);
  ecs.setAntennaBind(null,false);check(!ecs.engageThreat(id)&&ecs.getMissileTracks().isEmpty(),"unbind immediate");
  check(!com.yourname.radaraddon.guidance.RadiatingEmitterIndex.emitting,"unbind clears emission");
  ecs.setAntennaBind(dish,false);scan(l,ecs,55);ecs.setRemoved();check(!com.yourname.radaraddon.guidance.RadiatingEmitterIndex.emitting&&ecs.getMissileTracks().isEmpty(),"unload clears emission and observations");
  ecs.setAntennaBind(dish,false);scan(l,ecs,55);ecs.load(new net.minecraft.nbt.CompoundTag());check(!ecs.engageThreat(id),"load never restores target authority");
  ecs.setAntennaBind(dish,false);SensorScanOps.jam=true;scan(l,ecs,60);check(ecs.getMissileTracks().isEmpty()&&com.yourname.radaraddon.guidance.RadiatingEmitterIndex.emitting,"jammed radar still emits but grants no observation");SensorScanOps.jam=false;
  int idle=SensorIdlePower.calls;var phased=new MissileWarningBlockEntity(new BlockPos(0,1,0),null);phased.setLevel(l);l.time=60;MissileWarningBlockEntity.tick(l,new BlockPos(0,1,0),null,phased);check(SensorIdlePower.calls==idle+1,"phased scan does not starve idle clock");
  // Cadence and frame audience: no operator means 40-tick idle / 10-tick active scans and no full frame.
  ServerLevel q=new ServerLevel();var lone=new MissileWarningBlockEntity(BlockPos.ZERO,null);lone.setLevel(q);ActiveMissileIndex.entities.clear();
  int ag=ApsEngagementCoordinator.ages;scan(q,lone,5);check(ApsEngagementCoordinator.ages==ag,"no operator: no 5-tick scan");
  scan(q,lone,10);check(ApsEngagementCoordinator.ages==ag,"idle: no 10-tick scan");scan(q,lone,40);check(ApsEngagementCoordinator.ages==ag+1,"idle: 40-tick scan ages the book");
  lone.setAntennaBind(dish,false);ActiveMissileIndex.any=true;scan(q,lone,45);check(ApsEngagementCoordinator.ages==ag+2,"threat nearby: 5-tick scan (ECS-2 E0)");ActiveMissileIndex.any=false;
  RadarAddonNetwork.last=null;lone.forceSync();check(RadarAddonNetwork.last==null,"no menu viewer: full frame not sent");
  q.players.add(operator);lone.forceSync();check(RadarAddonNetwork.last!=null,"menu viewer receives the frame");q.players.clear();
  lone.setPowered(false);scan(q,lone,80);check(ApsEngagementCoordinator.ages==ag+3,"powered-off console still ages the book");lone.setPowered(true);
  q.server.ticks=50;scan(q,lone,120);check(ApsEngagementCoordinator.ages==ag+3,"startup guard skips the first 100 server ticks");
  var tr=new MissileWarningTrack(id,p,v,100,"MSL",5,true,4,(byte)0,7);
  var packet=new MissileWarningDataPacket(BlockPos.ZERO,p,List.of(tr),1000,2,8,2,true,EcsSensorState.ACTIVE,dish,"TEST",p,900,36);
  FriendlyByteBuf out=new FriendlyByteBuf();MissileWarningDataPacket.encode(packet,out);byte[] bytes=out.bytes();var back=MissileWarningDataPacket.decode(new FriendlyByteBuf(bytes));
  check(back.sensorState==EcsSensorState.ACTIVE&&back.tracks.get(0).ageTicks()==7&&back.callsign.equals("TEST"),"packet round trip");
  for(int i=0;i<bytes.length;i++)rejected(Arrays.copyOf(bytes,i),"truncated packet accepted");
  byte[] invalid=bytes.clone();java.nio.ByteBuffer.wrap(invalid,8,8).putDouble(Double.NaN);rejected(invalid,"NaN origin");
  invalid=bytes.clone();invalid[40]=(byte)255;rejected(invalid,"invalid state");
  // Header fields have fixed lengths except the four-byte callsign and single-byte counts.
  int countOffset=40+1+1+8+1+4+24+8;invalid=bytes.clone();invalid[countOffset]=65;rejected(invalid,"oversized list");
  // 11-04 disconnect "Invalid ECS frame": the 手动 key sends ApsMode.MANUAL (3) and an L-band antenna reaches 5500
  for(ApsMode m:ApsMode.values()){FriendlyByteBuf o2=new FriendlyByteBuf();MissileWarningDataPacket.encode(new MissileWarningDataPacket(BlockPos.ZERO,p,List.of(tr),1000,m.ordinal()|0x40,8,2,true,EcsSensorState.ACTIVE,dish,"TEST",p,900,36),o2);
   check((MissileWarningDataPacket.decode(new FriendlyByteBuf(o2.bytes())).apsMode&7)==m.ordinal(),"every ApsMode decodes ("+m+")");}
  {FriendlyByteBuf o3=new FriendlyByteBuf();MissileWarningDataPacket.encode(new MissileWarningDataPacket(BlockPos.ZERO,p,List.of(tr),1000,2,8,2,true,EcsSensorState.ACTIVE,dish,"TEST",p,5500,36),o3);
   check(MissileWarningDataPacket.decode(new FriendlyByteBuf(o3.bytes())).effectiveRange==MissileWarningDataPacket.MAX_RANGE,"5500-block antenna clamped on encode, not a disconnect");}
  {FriendlyByteBuf o4=new FriendlyByteBuf();MissileWarningDataPacket.encode(new MissileWarningDataPacket(BlockPos.ZERO,p,List.of(tr),1000,ApsMode.values().length,8,2,true,EcsSensorState.ACTIVE,dish,"TEST",p,900,36),o4);
   rejected(o4.bytes(),"unknown mode still rejected");}
  for(int[] wh:new int[][]{{320,240},{460,320},{640,360},{854,480},{1229,771},{1920,1080}}){var a=EcsLayout.fit(wh[0],wh[1]);check(a.x()>=0&&a.y()>=0&&a.x()+a.w()<=wh[0]&&a.y()+a.h()<=wh[1],"layout contained");check(a.bodyY()+a.bodyH()<=a.row1()&&a.row2()+EcsLayout.KEY_H<=a.y()+a.h(),"body never overlaps controls (ECS-2 14 px soft keys)");}
  System.out.println("PASS ECS "+checks+" assertions (actual console, memory, link, visibility, codec, layout; game boundaries are fixtures)");
 }
}
'''

def run(files,main='EcsHarness'):
 with tempfile.TemporaryDirectory(prefix='ecs-tests-') as d:
  p=Path(d)
  for k,v in files.items():
   dest=p/k;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(v,encoding='utf-8')
  sources=[str(x) for x in p.rglob('*.java')]
  c=subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',str(p/'classes'),*sources],capture_output=True,text=True,encoding='utf-8',errors='replace')
  if c.returncode:print(c.stderr);raise AssertionError('compile fixture')
  return subprocess.run([shutil.which('java'),'-cp',str(p/'classes'),main],capture_output=True,text=True,encoding='utf-8',errors='replace',timeout=40)

if __name__=='__main__':
 files=tree();files['EcsHarness.java']=HARNESS
 result=run(files);print(result.stdout,result.stderr);assert result.returncode==0
 # ECS-2: an unknown UUID has no track, so the planner cannot fire at it even without the console's own gate;
 # the remaining fault injection removes the planner's freshness gate instead.
 mutants=[('aps/EcsRadarMemory.java','age(c, now) <= FIRE_AGE','true','stale'),('ecs2/EcsPlanner.java','if (!t.authorized()) return EcsRejectReason.STALE;','','stale-plan'),('aps/EcsRadarVisibility.java','if (!loadedPath(ctx.level, start, target)) return false;','','unknown')]
 for rel,old,new,label in mutants:
  f=dict(files);assert old in f[BASE+rel];f[BASE+rel]=f[BASE+rel].replace(old,new);r=run(f)
  assert r.returncode!=0,(label,r.stdout)
  print('PASS counterexample fails with '+label+' protection removed: '+r.stderr.splitlines()[0])
