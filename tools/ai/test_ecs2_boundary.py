"""ECS-2 boundary compile: the game-side adapters (weapon adapters, armory, live world, air contacts,
antenna scan, channel + command packet, probes) compiled for REAL against stubs that copy the repository
signatures they call (checked by hand against the sources named in each stub). Then a smoke run drives the
live world once through a fake level. This is not a Minecraft compile: Gradle/reobf stays "编译待验".
"""
import sys
import ecs2_fixtures as fx

S = {}
def stub(name, body):
    S[name] = body

stub("net.minecraft.resources.ResourceLocation", "public class ResourceLocation {private final String s;public ResourceLocation(String a,String b){s=a+':'+b;}public ResourceLocation(String a){s=a;}public String getPath(){return s.substring(s.indexOf(':')+1);}public String toString(){return s;}}")
stub("net.minecraft.resources.ResourceKey", "public class ResourceKey {public net.minecraft.resources.ResourceLocation location(){return new net.minecraft.resources.ResourceLocation(\"minecraft\",\"overworld\");}}")
stub("net.minecraft.world.level.Level", "public class Level {public long time=100;public long getGameTime(){return time;}public net.minecraft.resources.ResourceKey dimension(){return new net.minecraft.resources.ResourceKey();}}")
stub("net.minecraft.server.level.ServerLevel", '''public class ServerLevel extends net.minecraft.world.level.Level {
 public final java.util.List<net.minecraft.server.level.ServerPlayer> players=new java.util.ArrayList<>();public java.util.List<net.minecraft.server.level.ServerPlayer> players(){return players;}
 public final java.util.Map<Integer,net.minecraft.world.entity.Entity> ents=new java.util.HashMap<>();public net.minecraft.world.entity.Entity getEntity(int id){return ents.get(id);}
 public final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> bes=new java.util.LinkedHashMap<>();
 public ServerLevel getChunkSource(){return this;}public boolean hasChunk(int x,int z){return true;}
 public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x,int z){var m=new java.util.LinkedHashMap<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity>();for(var e:bes.entrySet())if((e.getKey().getX()>>4)==x&&(e.getKey().getZ()>>4)==z)m.put(e.getKey(),e.getValue());return new net.minecraft.world.level.chunk.LevelChunk(m);} }''')
stub("net.minecraft.world.level.chunk.LevelChunk", "public class LevelChunk {private final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> m;public LevelChunk(java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> m){this.m=m;}public java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> getBlockEntities(){return m;}}")
stub("net.minecraft.world.inventory.AbstractContainerMenu", "public class AbstractContainerMenu {}")
stub("net.minecraft.server.level.ServerPlayer", "public class ServerPlayer {public net.minecraft.world.inventory.AbstractContainerMenu containerMenu;}")
stub("net.minecraft.world.entity.Entity", '''public class Entity {public int id=1;public boolean alive=true;public net.minecraft.world.phys.Vec3 pos=new net.minecraft.world.phys.Vec3(1,2,3),vel=new net.minecraft.world.phys.Vec3(1,0,0);
 public int getId(){return id;}public boolean isAlive(){return alive;}public boolean isRemoved(){return !alive;}public net.minecraft.world.phys.Vec3 position(){return pos;}public net.minecraft.world.phys.Vec3 getDeltaMovement(){return vel;}public Object getType(){return this;}}''')
stub("net.minecraft.world.level.block.entity.BlockEntity", '''public class BlockEntity {protected net.minecraft.core.BlockPos worldPosition;protected net.minecraft.world.level.Level level;
 public BlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.Level l){worldPosition=p;level=l;}public net.minecraft.core.BlockPos getBlockPos(){return worldPosition;}public boolean isRemoved(){return false;}public net.minecraft.world.level.Level getLevel(){return level;}}''')
stub("net.minecraft.network.FriendlyByteBuf", '''public class FriendlyByteBuf {private final java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();private java.nio.ByteBuffer in;
 public FriendlyByteBuf(){}public FriendlyByteBuf(byte[] b){in=java.nio.ByteBuffer.wrap(b);}public byte[] bytes(){return out.toByteArray();}public void writeBytes(byte[] b){out.writeBytes(b);}public void readBytes(byte[] b){in.get(b);}
 private void put(byte[] b){out.writeBytes(b);}public void writeByte(int b){out.write(b);}public byte readByte(){return in.get();}public short readUnsignedByte(){return (short)(readByte()&255);}
 public void writeBoolean(boolean b){writeByte(b?1:0);}public boolean readBoolean(){return readByte()!=0;}
 public void writeInt(int n){put(java.nio.ByteBuffer.allocate(4).putInt(n).array());}public int readInt(){return in.getInt();}
 public void writeLong(long n){put(java.nio.ByteBuffer.allocate(8).putLong(n).array());}public long readLong(){return in.getLong();}
 public void writeFloat(float n){put(java.nio.ByteBuffer.allocate(4).putFloat(n).array());}public float readFloat(){return in.getFloat();}
 public void writeVarInt(int n){while((n&~127)!=0){writeByte((n&127)|128);n>>>=7;}writeByte(n);}public int readVarInt(){int n=0;for(int i=0;i<5;i++){int b=readUnsignedByte();n|=(b&127)<<(7*i);if((b&128)==0)return n;}throw new IllegalArgumentException();}
 public void writeUUID(java.util.UUID id){writeLong(id.getMostSignificantBits());writeLong(id.getLeastSignificantBits());}public java.util.UUID readUUID(){return new java.util.UUID(in.getLong(),in.getLong());}
 public void writeBlockPos(net.minecraft.core.BlockPos p){writeLong(p.asLong());}public net.minecraft.core.BlockPos readBlockPos(){return net.minecraft.core.BlockPos.of(in.getLong());}
 public void writeUtf(String s,int max){if(s.length()>max)throw new IllegalArgumentException();byte[] b=s.getBytes(java.nio.charset.StandardCharsets.UTF_8);writeVarInt(b.length);put(b);}
 public String readUtf(int max){int n=readVarInt();if(n<0||n>max*3)throw new IllegalArgumentException();byte[] b=new byte[n];in.get(b);return new String(b,java.nio.charset.StandardCharsets.UTF_8);} }''')
stub("net.minecraftforge.network.NetworkEvent", "public class NetworkEvent {public static class Context {public void enqueueWork(Runnable r){r.run();}public void setPacketHandled(boolean b){}public net.minecraft.server.level.ServerPlayer getSender(){return null;}}}")
stub("net.minecraftforge.network.NetworkDirection", "public enum NetworkDirection {PLAY_TO_SERVER,PLAY_TO_CLIENT}")
stub("net.minecraftforge.network.PacketDistributor", "public class PacketDistributor {public static final PacketDistributor PLAYER=new PacketDistributor();public Object with(java.util.function.Supplier<net.minecraft.server.level.ServerPlayer> s){return s;}}")
stub("net.minecraftforge.network.simple.SimpleChannel", '''public class SimpleChannel {public final java.util.List<Object> sent=new java.util.ArrayList<>();public int registered;
 public <T> void registerMessage(int i,Class<T> c,java.util.function.BiConsumer<T,net.minecraft.network.FriendlyByteBuf> e,java.util.function.Function<net.minecraft.network.FriendlyByteBuf,T> d,java.util.function.BiConsumer<T,java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context>> h,java.util.Optional<net.minecraftforge.network.NetworkDirection> dir){registered++;}
 public void send(Object target,Object msg){sent.add(msg);}public void sendToServer(Object msg){sent.add(msg);} }''')
stub("net.minecraftforge.network.NetworkRegistry", "public class NetworkRegistry {public static net.minecraftforge.network.simple.SimpleChannel newSimpleChannel(net.minecraft.resources.ResourceLocation r,java.util.function.Supplier<String> v,java.util.function.Predicate<String> a,java.util.function.Predicate<String> b){return new net.minecraftforge.network.simple.SimpleChannel();}}")
stub("net.minecraftforge.registries.ForgeRegistries", "public class ForgeRegistries {public static final ForgeRegistries ENTITY_TYPES=new ForgeRegistries();public net.minecraft.resources.ResourceLocation getKey(Object o){return new net.minecraft.resources.ResourceLocation(\"radaraddon\",\"agm_1tanshe\");}}")
# radaraddon boundary, signatures copied from the named sources
stub("com.yourname.radaraddon.ActiveMissileIndex", "public class ActiveMissileIndex {public static net.minecraft.world.entity.Entity e=new net.minecraft.world.entity.Entity();public static net.minecraft.world.entity.Entity resolve(net.minecraft.server.level.ServerLevel l,java.util.UUID id){return e;}}")
stub("com.yourname.radaraddon.IffRegistry", "public class IffRegistry {public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return false;}public static int get(net.minecraft.server.level.ServerLevel l,long a){return 0;}}")
stub("com.yourname.radaraddon.combat.IncomingMunitionFilter", "public class IncomingMunitionFilter {public static int defenderCode(net.minecraft.server.level.ServerLevel l,long own,net.minecraft.world.phys.Vec3 p,int st){return 0;}}")
stub("com.yourname.radaraddon.compat.taov.TaovAllyIff", "public class TaovAllyIff {public static boolean isPlayerSideAi(net.minecraft.server.level.ServerLevel l,long s){return false;}public static boolean isSameTeamOrAlly(net.minecraft.server.level.ServerLevel l,long a,long b){return false;}public static boolean isAircraft(net.minecraft.server.level.ServerLevel l,long s){return true;}}")
stub("com.yourname.radaraddon.munitions.AiCombatMass", "public class AiCombatMass {public static boolean isTaovAi(long id){return id==42;}}")
stub("com.yourname.radaraddon.aps.ApsEngagementCoordinator", '''public class ApsEngagementCoordinator {public static int launches;public static boolean refuse;
 public static net.minecraft.world.entity.Entity launchVls(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,java.util.UUID id,java.util.Set<net.minecraft.core.BlockPos> x){if(refuse)return null;launches++;var e=new net.minecraft.world.entity.Entity();e.id=55;return e;}
 public static boolean interceptorFlying(net.minecraft.server.level.ServerLevel l,int id){return true;}
 public static boolean engagedElsewhere(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,java.util.UUID id){return false;}
 public static java.util.List<java.util.UUID> noted=new java.util.ArrayList<>();public static void noteLaunch(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,java.util.UUID id,net.minecraft.world.entity.Entity a){noted.add(id);} }''')
stub("com.yourname.radaraddon.aps.ApsFireControl", "public class ApsFireControl {public static java.util.List<ApsCellStatus> findReadyCells(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return java.util.List.of(new ApsCellStatus(new net.minecraft.core.BlockPos(1,64,1),4,0,true));}}")
stub("com.yourname.radaraddon.aps.CiwsGunControl", '''public class CiwsGunControl {public static String last="";
 public static void release(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){last="release";}public static void hold(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){last="hold";}
 public static java.util.List<com.yourname.radaraddon.block.entity.CiwsBlockEntity> guns(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return java.util.List.of(new com.yourname.radaraddon.block.entity.CiwsBlockEntity(new net.minecraft.core.BlockPos(2,64,2),l));}
 public static void dispatch(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,ApsMode m,Iterable<ApsThreatHint> h,boolean vs){last="dispatch";}
 public static void dispatch(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,ApsMode m,Iterable<ApsThreatHint> h,boolean vs,boolean unknown){last="dispatch";} }''')
stub("com.yourname.radaraddon.aps.ApsDiagLog", "public class ApsDiagLog {public static boolean isEnabled(){return false;}public static void event(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,String c,String m){}}")
stub("com.yourname.radaraddon.aps.ApsInterceptorGuidance", "public class ApsInterceptorGuidance {public static final double CRUISE_SPEED=3.15;public static boolean isInterceptor(net.minecraft.world.entity.Entity e){return false;}public static boolean isBallisticThreat(net.minecraft.world.entity.Entity e){return false;}public static boolean isValidThreat(net.minecraft.world.entity.Entity e){return true;}}")
stub("com.yourname.radaraddon.aps.EcsRadarVisibility", "public class EcsRadarVisibility {public static boolean detects(com.yourname.radaraddon.radar.ScanContext c,net.minecraft.world.phys.Vec3 p,long ship){return true;}}")
stub("com.yourname.radaraddon.firecontrol.FireControlShellTrace", "public class FireControlShellTrace {public static boolean isCiwsCannonShell(net.minecraft.world.entity.Entity e){return false;}}")
stub("com.yourname.radaraddon.block.entity.CiwsBlockEntity", '''public class CiwsBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public CiwsBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.Level l){super(p,l);}
 public int magazineRounds(){return 96;}public boolean powered(){return true;}public float yawDeg(){return 12f;}public boolean firing(){return false;}public java.util.UUID assignedThreat(){return null;}}''')
stub("com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity", '''public class RadarAntennaBlockEntity {public enum Drive{SPIN,SECTOR,STARE,IDLE}
 public boolean hasFeed(){return true;}public boolean isExclusive(){return false;}public boolean isOwner(net.minecraft.core.BlockPos p){return false;}public Drive driveMode(){return Drive.SPIN;}public double detectRange(){return 1800;}public String effectiveCallsign(){return "SEA-1";}}''')
stub("com.yourname.radaraddon.block.entity.MissileWarningBlockEntity", "public class MissileWarningBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public MissileWarningBlockEntity(){super(null,null);}public void ecs2Command(net.minecraft.server.level.ServerPlayer p,com.yourname.radaraddon.ecs2.Ecs2CommandPacket c){}}")
stub("com.yourname.radaraddon.fleet.FleetRound", '''public enum FleetRound {HARPOON,ESSM,SM6,AIM54,PAC2,SEA_SPARROW;
 public boolean airDefense(){return this!=HARPOON&&this!=SEA_SPARROW;}public boolean antiMissile(){return this==SEA_SPARROW;}public boolean airToAir(){return this==AIM54;}public byte rackKind(){return (byte)(60+ordinal());}
 public static FleetRound of(net.minecraft.world.entity.Entity e){return null;}}''')
stub("com.yourname.radaraddon.fleet.FleetLauncherKind", "public enum FleetLauncherKind {SM6_TUBE(FleetRound.SM6,30);public final FleetRound round;public final int openTicks;FleetLauncherKind(FleetRound r,int o){round=r;openTicks=o;}}")
stub("com.yourname.radaraddon.fleet.FleetLauncherBlockEntity", '''public class FleetLauncherBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public boolean structured=true;public int requests;
 public FleetLauncherBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.Level l){super(p,l);}
 public FleetLauncherKind kind(){return FleetLauncherKind.SM6_TUBE;}public int ammo(){return 8;}public boolean busy(){return false;}public boolean intact(){return true;}
 public boolean request(Object ace,net.minecraft.core.BlockPos local,net.minecraft.core.BlockPos original){requests++;return com.yourname.radaraddon.airborne.PendingPgBind.active;} }''')
stub("com.yourname.radaraddon.fleet.FleetRackKinds", "public class FleetRackKinds {public static String tag(int k){return \"SM6\";}public static float maxRange(int k){return 9000f;}public static float minRange(int k){return 600f;}public static double speedBpt(int k){return 7.5;}}")
stub("com.yourname.radaraddon.airborne.PendingPgBind", "public class PendingPgBind {public static boolean active;public static long ship;public static void begin(net.minecraft.world.phys.Vec3 a,long s){active=true;ship=s;}public static void end(){active=false;}}")
stub("com.yourname.radaraddon.rcws.RcwsStationMenu", "public class RcwsStationMenu extends net.minecraft.world.inventory.AbstractContainerMenu {public net.minecraft.core.BlockPos pos(){return net.minecraft.core.BlockPos.ZERO;}}")
stub("com.yourname.radaraddon.crew.CrewGun", "public class CrewGun {public static boolean held;public static boolean crewOwnsMount(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return held;}}")
stub("com.yourname.radaraddon.rcws.RcwsAimSolver", "public class RcwsAimSolver {public static float[] yawPitch(RcwsBallistics.Vec3d d,float keep){return new float[]{(float)Math.toDegrees(Math.atan2(-d.x(),d.z())),0f};}}")
stub("com.yourname.radaraddon.rcws.RcwsStationBlockEntity", '''public class RcwsStationBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public int shots;public float yaw;
 public RcwsStationBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.Level l){super(p,l);}
 public net.minecraft.world.phys.Vec3 worldMuzzle(){return new net.minecraft.world.phys.Vec3(0,70,0);}public net.minecraft.world.phys.Vec3 worldLook(){double r=Math.toRadians(yaw);return new net.minecraft.world.phys.Vec3(-Math.sin(r),0,Math.cos(r));}
 public int gunAmmo(){return 100;}public boolean heavy(){return true;}public boolean pod(){return false;}public float yaw(){return yaw;}
 public void aimWorld(net.minecraft.server.level.ServerLevel l,float y,float p,boolean slewing){yaw=y;}public void fireGun(net.minecraft.server.level.ServerLevel l,net.minecraft.server.level.ServerPlayer o){shots++;} }''')
stub("com.yourname.radaraddon.vs2.VsShipCache", '''public class VsShipCache {public record CachedShip(long id,net.minecraft.world.phys.Vec3 pos,net.minecraft.world.phys.Vec3 vel,double dx,double dy,double dz,long updateTick){}
 public static java.util.Optional<CachedShip> get(net.minecraft.server.level.ServerLevel l,long id){return id==42?java.util.Optional.of(ship()):java.util.Optional.empty();}
 static CachedShip ship(){return new CachedShip(42,new net.minecraft.world.phys.Vec3(0,120,600),new net.minecraft.world.phys.Vec3(0,0,-60),4,2,4,1);}
 public static java.util.List<CachedShip> queryAround(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 o,double r,double minY){return java.util.List.of(ship(),new CachedShip(7,new net.minecraft.world.phys.Vec3(0,64,100),net.minecraft.world.phys.Vec3.ZERO,20,10,30,1));}
 public static net.minecraft.world.phys.Vec3 getBlockWorldPos(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return net.minecraft.world.phys.Vec3.atCenterOf(p);} }''')
stub("com.yourname.radaraddon.vs2.VS2ReflectionHelper", "public class VS2ReflectionHelper {public static Object getShipManagingPos(Object l,net.minecraft.core.BlockPos p){return null;}public static long getShipId(Object s){return 0;}"
     "public static <T extends net.minecraft.world.entity.Entity> java.util.List<T> getEntitiesOfClassSafe(net.minecraft.world.level.Level l,Class<T> c,net.minecraft.world.phys.AABB b,java.util.function.Predicate<? super T> p){return new java.util.ArrayList<>();}}")
# ART-INT-1 anti-missile adapters (EcsAmFleetShooter / EcsSeaRamShooter / EcsAmMounts): signatures from antimissile/*, Create, bread/cannon.
stub("net.minecraft.world.phys.AABB", "public class AABB {public AABB(net.minecraft.core.BlockPos p){}public AABB(net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){}public AABB inflate(double d){return this;}}")
stub("com.simibubi.create.content.contraptions.Contraption", "public class Contraption {public net.minecraft.core.BlockPos anchor;public final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> presentBlockEntities=new java.util.HashMap<>();}")
stub("com.simibubi.create.content.contraptions.AbstractContraptionEntity", "public class AbstractContraptionEntity extends net.minecraft.world.entity.Entity {public com.simibubi.create.content.contraptions.Contraption getContraption(){return null;}}")
stub("com.yourname.radaraddon.bread.cannon.MountedRackContraption", "public class MountedRackContraption extends com.simibubi.create.content.contraptions.Contraption {}")
stub("com.yourname.radaraddon.antimissile.AmPendingThreat", "public final class AmPendingThreat {public static net.minecraft.world.entity.Entity t;public static void begin(net.minecraft.world.entity.Entity e){t=e;}public static void end(){t=null;}}")
stub("com.yourname.radaraddon.antimissile.SeaSparrowPortableantimissileEntity", "public class SeaSparrowPortableantimissileEntity {public static final double RANGE_SCALE=2.0;}")
# RAM-1: mode / lease API as in antimissile/SeaRamBlockEntity.java (SeaRamControl / SeaRamMode compiled for real).
stub("com.yourname.radaraddon.antimissile.SeaRamBlockEntity", '''public class SeaRamBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public int shots,lastSource=-1;public SeaRamMode mode=SeaRamMode.AUTO;public net.minecraft.core.BlockPos lease;
 public SeaRamBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.Level l){super(p,l);}public int ammo(){return 11;}public int cooldown(){return 0;}public float yaw(){return 180f;}
 public SeaRamMode mode(){return mode;}public boolean ecsAccepts(){return SeaRamControl.ecsAccepts(mode);}public void notifyEcs(net.minecraft.core.BlockPos c){if(ecsAccepts()&&c!=null)lease=c;}
 public void releaseEcs(net.minecraft.core.BlockPos c){if(lease==null||c==null||lease.equals(c))lease=null;}
 public net.minecraft.world.entity.Entity fireAt(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity t,int src){shots++;lastSource=src;var e=new net.minecraft.world.entity.Entity();e.id=77;return e;} }''')
# LZ-1: beam point-defence turret API as in beampd/BeamPdBlockEntity.java (BeamPdTuning compiled for real).
stub("com.yourname.radaraddon.beampd.BeamPdBlockEntity", '''public class BeamPdBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public int orders,fe=120000;public com.yourname.radaraddon.antimissile.SeaRamMode mode=com.yourname.radaraddon.antimissile.SeaRamMode.AUTO;
 public net.minecraft.core.BlockPos lease;public java.util.UUID target;public boolean refuse;
 public BeamPdBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.Level l){super(p,l);}
 public int energy(){return fe;}public float yaw(){return 0f;}public int phase(){return target!=null?3:0;}public double weather(){return 1.0;}public java.util.UUID target(){return target;}
 public com.yourname.radaraddon.antimissile.SeaRamMode mode(){return mode;}public boolean ecsAccepts(){return com.yourname.radaraddon.antimissile.SeaRamControl.ecsAccepts(mode);}
 public void notifyEcs(net.minecraft.core.BlockPos c){if(ecsAccepts()&&c!=null)lease=c;}public void releaseEcs(net.minecraft.core.BlockPos c){if(lease==null||c==null||lease.equals(c)){lease=null;target=null;}}
 public boolean ecsBusy(){return target!=null;}
 public boolean ecsEngage(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity t){if(refuse||!ecsAccepts())return false;orders++;target=java.util.UUID.randomUUID();return true;} }''')
stub("com.yourname.radaraddon.world.ExistingBlockEntities", "public class ExistingBlockEntities {public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.bes.get(p);}public static net.minecraft.world.level.block.entity.BlockEntity sensorFor(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos b){return null;}}")
stub("com.yourname.radaraddon.radar.ScanContext", '''public class ScanContext {public net.minecraft.world.phys.Vec3 origin=new net.minecraft.world.phys.Vec3(0,70,0);public double maxRange=2000;
 public boolean inSector(net.minecraft.world.phys.Vec3 p){return true;}public static long ownShipId(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return 0;}}''')
stub("com.yourname.radaraddon.radar.AntennaIndex", '''public class AntennaIndex {public record Nearby(net.minecraft.core.BlockPos pos,long shipId,double distM,com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity ant){}
 public static java.util.List<Nearby> listNearbyWorld(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos from){return java.util.List.of(new Nearby(new net.minecraft.core.BlockPos(3,70,3),0,5,new com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity()));}
 public static boolean inBindRange(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos a,net.minecraft.core.BlockPos b){return true;}}''')
stub("com.yourname.radaraddon.radar.AntennaBindOps", '''public class AntennaBindOps {public enum Mode{UNBIND,SHARE,EXCL}public enum Result{NONE,OK,BUSY}public static Mode last;
 public static boolean iffAllows(net.minecraft.server.level.ServerLevel s,net.minecraft.core.BlockPos c,net.minecraft.core.BlockPos d,net.minecraft.server.level.ServerPlayer p){return true;}
 public static Result apply(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos c,net.minecraft.core.BlockPos d,Mode m){last=m;return Result.OK;}}''')
stub("com.yourname.radaraddon.flight.MissileFlightScale", "public record MissileFlightScale(double speed,double acceleration){}")
stub("com.yourname.radaraddon.flight.MissileTuning", "public class MissileTuning {public static MissileFlightScale get(net.minecraft.server.level.ServerLevel l){return new MissileFlightScale(2.5,2);}}")
stub("com.yourname.radaraddon.network.NetworkGuards", "public class NetworkGuards {public static boolean allowSensorC2S(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos b){return true;}}")
stub("com.yourname.radaraddon.network.SafeClientDispatch", "public class SafeClientDispatch {public static void run(String h,String m,Class<?> c,Object o){}}")

REAL_ECS2 = ["EcsThreatProbes", "EcsShooter", "EcsVlsShooter", "EcsFleetShooter", "EcsCiwsShooter", "EcsRcwsShooter",
             "EcsAmFleetShooter", "EcsSeaRamShooter", "EcsBeamPdShooter", "EcsAmMounts",
             "EcsArmory", "EcsArmoryCache", "EcsLiveWorld", "EcsAirContacts", "EcsAntennaScan", "Ecs2Network",
             "Ecs2CommandPacket", "Ecs2FramePacket", "Ecs2HudPacket"]

SMOKE = r'''
import com.yourname.radaraddon.ecs2.*;import com.yourname.radaraddon.aps.*;import net.minecraft.core.*;import net.minecraft.server.level.*;import java.util.*;
public class BoundarySmoke {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 public static void main(String[] a){
  ServerLevel l=new ServerLevel();BlockPos console=new BlockPos(0,64,0);
  var fleet=new com.yourname.radaraddon.fleet.FleetLauncherBlockEntity(new BlockPos(4,64,4),l);l.bes.put(fleet.getBlockPos(),fleet);
  var station=new com.yourname.radaraddon.rcws.RcwsStationBlockEntity(new BlockPos(5,64,5),l);l.bes.put(station.getBlockPos(),station);
  EcsLiveWorld w=new EcsLiveWorld(l,console,false);
  var shooters=w.shooters(Set.of());
  req(shooters.size()==4,"VLS cell + fleet SAM + CIWS + RCWS found ("+shooters.size()+")");
  req(shooters.get(0).kind()==EcsShooterKind.VLS&&shooters.get(1).kind()==EcsShooterKind.FLEET_SAM&&shooters.get(2).kind()==EcsShooterKind.CIWS&&shooters.get(3).kind()==EcsShooterKind.RCWS,"stable order");
  req(shooters.get(1).maxRange()==9000&&shooters.get(1).minRange()==600,"fleet envelope from the rack-kind table");
  var air=new EcsTrackView(Ecs2Station.airId(42),EcsThreatClass.AIRCRAFT,60,2000,30,true,true,10,3,3,0,true,false,false,42,0,120,600,0,0,-3);
  req(w.fire(new EcsPlanItem(air.id(),EcsShooterKind.FLEET_SAM,1,1,air.cls(),EcsLogCode.AUTO_FIRE),air,shooters.get(1))==0&&fleet.requests==1,"fleet launch inside a PendingPgBind scope");
  req(!com.yourname.radaraddon.airborne.PendingPgBind.active&&com.yourname.radaraddon.airborne.PendingPgBind.ship==42,"scope bound the measured platform and closed");
  var msl=new EcsTrackView(new UUID(1,1),EcsThreatClass.ANTI_SHIP,90,300,4,true,true,5,8,8,0,true,true,true,0,300,70,0,-8,0,0);
  req(w.fire(new EcsPlanItem(msl.id(),EcsShooterKind.VLS,-1,1,msl.cls(),EcsLogCode.AUTO_FIRE),msl,null)==55,"VLS pool fires through the coordinator");
  w.guns(EcsGunPolicy.RELEASE,List.of());req(CiwsGunControl.last.equals("release"),"release");
  w.guns(EcsGunPolicy.DISPATCH,List.of(msl));req(CiwsGunControl.last.equals("dispatch"),"dispatch");
  var drone=new EcsTrackView(Ecs2Station.airId(42),EcsThreatClass.DRONE,40,150,10,true,true,10,1,1,0,true,false,false,42,0,70,150,0,0,0);
  com.yourname.radaraddon.crew.CrewGun.held=true;
  w.rcws(shooters.get(3),drone,0);req(station.shots==0,"crew-held RCWS is unavailable to ECS auto fire");
  com.yourname.radaraddon.crew.CrewGun.held=false;
  w.rcws(shooters.get(3),drone,0);w.rcws(shooters.get(3),drone,1);req(station.shots>=1,"RCWS aims at the lead point then fires");
  var mem=new EcsRadarMemory();var ctx=new com.yourname.radaraddon.radar.ScanContext();
  req(EcsAirContacts.observe(l,ctx,0,mem,100,8)==1&&mem.snapshot(100).size()==1&&mem.snapshot(100).get(0).id().equals(Ecs2Station.airId(42)),"only the hostile AI aircraft becomes a measured air track");
  var opts=EcsAntennaScan.options(l,console,null);req(opts.size()==1&&EcsAntennaPick.best(opts)==0,"antenna option recommended");
  req(EcsAntennaScan.bindRecommended(null,l,console,null)&&com.yourname.radaraddon.radar.AntennaBindOps.last==com.yourname.radaraddon.radar.AntennaBindOps.Mode.SHARE,"spinning dish is shared, not taken");
  Ecs2Network.register();
  var frame=new Ecs2Station().frame(w,ApsMode.AUTO,opts);
  var out=new net.minecraft.network.FriendlyByteBuf();Ecs2FramePacket.encode(new Ecs2FramePacket(console,frame),out);
  var back=Ecs2FramePacket.decode(new net.minecraft.network.FriendlyByteBuf(out.bytes()));req(back.frame.antennas().size()==1,"frame codec with the real channel types");
  var cmd=new net.minecraft.network.FriendlyByteBuf();Ecs2CommandPacket.encode(Ecs2CommandPacket.target(console,Ecs2CommandPacket.CONFIRM,new UUID(3,4),0),cmd);
  var c2=Ecs2CommandPacket.decode(new net.minecraft.network.FriendlyByteBuf(cmd.bytes()));req(c2.op==Ecs2CommandPacket.CONFIRM&&c2.target.equals(new UUID(3,4)),"command codec");
  req(EcsThreatProbes.classify(new net.minecraft.world.entity.Entity(),false).cls()==EcsThreatClass.AIR_TO_GROUND,"probe reads the registry path");
  // ART-INT-1: a SeaRAM turret joins the armory as an anti-missile (VLS-kind) shooter after the fleet SAM, before the CIWS.
  var ram=new com.yourname.radaraddon.antimissile.SeaRamBlockEntity(new BlockPos(6,64,6),l);l.bes.put(ram.getBlockPos(),ram);
  EcsArmory.clearAll();var w2=new EcsLiveWorld(l,console,false);var s2=w2.shooters(Set.of());
  req(s2.size()==5&&s2.get(2).kind()==EcsShooterKind.VLS&&"RAM".equals(s2.get(2).label())&&s2.get(3).kind()==EcsShooterKind.CIWS,"SeaRAM listed as anti-missile ("+s2.size()+")");
  req(w2.fire(new EcsPlanItem(msl.id(),EcsShooterKind.VLS,-1,1,msl.cls(),EcsLogCode.AUTO_FIRE),msl,null)==55&&ram.shots==0,"the bread VLS still answers first");
  // RAM-1: the scan that lists the turret takes its lease; the ECS order reaches fireAt as an ECS shot and enters the book.
  req(console.equals(ram.lease),"listing the turret renews its ECS lease");
  req(ram.shots==0&&s2.get(2).health()==100,"ECS-capable mode is plannable");
  ApsEngagementCoordinator.refuse=true;
  req(w2.fire(new EcsPlanItem(msl.id(),EcsShooterKind.VLS,-1,1,msl.cls(),EcsLogCode.AUTO_FIRE),msl,null)==77&&ram.shots==1,"bread VLS empty: the SeaRAM answers the ECS order");
  req(ram.lastSource==com.yourname.radaraddon.antimissile.SeaRamControl.S_ECS&&ApsEngagementCoordinator.noted.contains(msl.id()),"ECS shot entered in the engagement book");
  ApsEngagementCoordinator.refuse=false;
  w2.guns(EcsGunPolicy.RELEASE,List.of());req(ram.lease==null,"ECS release hands the turret back");
  ram.mode=com.yourname.radaraddon.antimissile.SeaRamMode.REDSTONE;var s3=w2.shooters(Set.of());
  req(s3.get(2).health()==0&&ram.lease==null&&s3.get(2).label().startsWith("RAM "),"redstone-mode turret listed, never planned, no lease");
  ram.mode=com.yourname.radaraddon.antimissile.SeaRamMode.AUTO;w2.shooters(Set.of(ram.getBlockPos().asLong()));req(ram.lease==null,"operator-disabled turret takes no lease");
  System.out.println("PASS ECS-2 boundary "+n+" (adapters compiled against signature stubs; not a Minecraft compile)");
 }
}
'''


def tree():
    t = fx.base_tree()
    for k, v in S.items():
        t.add(k, v)
    for rel in ["aps/ApsMode.java", "aps/ApsThreatHint.java", "aps/ApsCellStatus.java", "aps/EcsRadarMemory.java",
                "aps/EcsRadarContact.java", "rcws/RcwsBallistics.java", "rcws/GunPodBallistics.java",
                "antimissile/SeaRamControl.java", "antimissile/SeaRamMode.java", "antimissile/SeaRamGeometry.java",
                "beampd/BeamPdTuning.java"]:
        t.real(rel)
    import test_ecs2_core as core
    for name in core.PURE + ["EcsHitReceipts"]:
        t.real("ecs2/" + name + ".java")
    for name in REAL_ECS2:
        t.real("ecs2/" + name + ".java")
    t.raw("BoundarySmoke.java", SMOKE)
    return t


if __name__ == "__main__":
    ok, out = fx.compile_run(tree(), "BoundarySmoke")
    print("\n".join(x for x in out.strip().splitlines() if "Picked up" not in x)[-4000:])
    sys.exit(0 if ok else 1)
