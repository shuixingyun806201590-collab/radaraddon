"""External world, pod/runtime, release and transport recording boundaries.

The test runner compiles production EoFlightLaserLink, EoRackDevice, EoRackStations
and EoStations. This file deliberately supplies no implementation of those classes.
The actual EoStationRuntime is exercised separately by the server harness.
"""
P='com/yourname/radaraddon/'
S={}


def stub(path,body):
    package,name=path.rsplit('/',1)
    S[path+'.java']='package '+package.replace('/','.')+';\n'+body


stub('net/minecraft/world/level/Level', 'public class Level {public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){return new net.minecraft.world.level.block.state.BlockState();}}')
stub('net/minecraft/server/level/ServerLevel', '''import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.state.BlockState;
public class ServerLevel extends net.minecraft.world.level.Level {
 public final Map<BlockPos,Object> entities=new HashMap<>();public final Map<BlockPos,BlockState> states=new HashMap<>();
 public final Map<BlockPos,Long> ships=new HashMap<>();public final Set<BlockPos> unloaded=new HashSet<>();
 public final Map<UUID,ServerPlayer> players=new HashMap<>();public long time;public int chunkLoads;
 public boolean hasChunkAt(BlockPos p){return !unloaded.contains(p);}public Object getExistingBlockEntity(BlockPos p){return entities.get(p);}
 public Object getBlockEntity(BlockPos p){return entities.get(p);}public BlockState getBlockState(BlockPos p){return states.computeIfAbsent(p,k->new BlockState());}
 public long getGameTime(){return time;}public ServerLevel getServer(){return this;}public ServerLevel getPlayerList(){return this;}
 public ServerPlayer getPlayer(UUID id){return players.get(id);}public Object getChunk(int x,int z){chunkLoads++;throw new AssertionError("chunk-loading API used");}
}''')
stub('net/minecraft/world/entity/Entity', '''public class Entity {
 public net.minecraft.world.phys.Vec3 at=net.minecraft.world.phys.Vec3.ZERO;public net.minecraft.world.phys.Vec3 position(){return at;}
 public int getId(){return 4;}public java.util.UUID getUUID(){return new java.util.UUID(0,4);}
}''')
stub('net/minecraft/server/level/ServerPlayer', '''public class ServerPlayer extends net.minecraft.world.entity.Entity {
 public final java.util.UUID id=java.util.UUID.randomUUID();public ServerLevel world;public net.minecraft.world.entity.Entity vehicle;public Long seatedShip;
 public String lastMessage;public ServerPlayer(ServerLevel l){world=l;l.players.put(id,this);}public java.util.UUID getUUID(){return id;}
 public ServerLevel level(){return world;}public ServerLevel serverLevel(){return world;}public net.minecraft.world.entity.Entity getVehicle(){return vehicle;}
 public void displayClientMessage(net.minecraft.network.chat.Component c,boolean overlay){lastMessage=c.getString();}
}''')
stub('net/minecraft/world/level/block/state/BlockState', '''public class BlockState {
 public Object block=new Object();public net.minecraft.core.Direction facing=net.minecraft.core.Direction.NORTH;
 public Object getBlock(){return block;}public net.minecraft.core.Direction getValue(Object property){return facing;}
 public BlockState setValue(Object property,net.minecraft.core.Direction value){facing=value;return this;}
}''')
stub('net/minecraftforge/eventbus/api/SubscribeEvent','public @interface SubscribeEvent {}')
stub('net/minecraftforge/fml/common/Mod','public @interface Mod {public @interface EventBusSubscriber {String modid();}}')
stub('net/minecraftforge/event/TickEvent','''public class TickEvent {
 public enum Phase {START,END}public static class LevelTickEvent {public Phase phase;public Object level;
 public LevelTickEvent(Object level){this.level=level;phase=Phase.END;}}
}''')
stub('net/minecraftforge/event/entity/player/PlayerEvent','''public class PlayerEvent {public static class PlayerLoggedOutEvent {
 private final net.minecraft.server.level.ServerPlayer player;public PlayerLoggedOutEvent(net.minecraft.server.level.ServerPlayer p){player=p;}
 public net.minecraft.server.level.ServerPlayer getEntity(){return player;}}}''')
stub('net/minecraftforge/event/level/LevelEvent','public class LevelEvent {public static class Unload {private Object level;public Unload(Object l){level=l;}public Object getLevel(){return level;}}}')
stub('net/minecraftforge/event/server/ServerStoppedEvent','public class ServerStoppedEvent {}')
stub(P+'block/LaserTargetingPodBlock','''public class LaserTargetingPodBlock {
 public static final Object FACING=new Object();public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState();}
}''')
stub(P+'RadarAddonMod','''public class RadarAddonMod {public static final Holder LASER_TARGETING_POD_BLOCK=new Holder();
 public static class Holder {public com.yourname.radaraddon.block.LaserTargetingPodBlock get(){return new com.yourname.radaraddon.block.LaserTargetingPodBlock();}}}''')
stub(P+'LaserPodRackScan','''import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;
public class LaserPodRackScan {
 public static final byte KIND_VIKHR=47;
 public record Slot(byte kind,boolean loaded){}public static final java.util.Map<BlockPos,Slot> SLOTS=new java.util.HashMap<>();
 public static Slot classify(ServerLevel l,Object state,BlockPos pos,Object be){return SLOTS.get(pos);}
 public static boolean isOpticalSeekerKind(byte kind){return kind==1||kind==KIND_VIKHR;}
 public static boolean isLaserSeekerKind(byte kind){return kind==2||kind==KIND_VIKHR;}
 public static boolean isDualModeBombKind(byte kind){return kind==3;}
 public static boolean supportsOpticalMode(byte kind,com.yourname.radaraddon.eo.WeaponSeekerMode mode){return kind>0;}
}''')
stub(P+'bread/procedures/RackVsLaunch','''public class RackVsLaunch {
 public static net.minecraft.core.Direction facing(net.minecraft.world.level.block.state.BlockState state){return state.facing;}
 public static net.minecraft.world.phys.Vec3 opticalOrigin(Object level,net.minecraft.core.BlockPos p){return net.minecraft.world.phys.Vec3.atCenterOf(p);}
}''')
stub(P+'fleet/FleetLauncherKind','public enum FleetLauncherKind {KH38MT_RACK,OTHER}')
stub(P+'fleet/FleetLauncherBlock','public class FleetLauncherBlock {public FleetLauncherKind kind=FleetLauncherKind.OTHER;}')
stub(P+'vs2/VS2ReflectionHelper','public class VS2ReflectionHelper {public static boolean live=true;public static boolean isLiveMinecraftLevel(Object level){return live;}}')
stub(P+'vs2/VsPhysics','''import net.minecraft.core.BlockPos;import net.minecraft.world.phys.Vec3;import net.minecraft.server.level.ServerLevel;
public class VsPhysics {public static Object shipAt(Object l,BlockPos p){return l instanceof ServerLevel s?s.ships.get(p):null;}
 public static Object seatedShip(net.minecraft.world.entity.Entity entity){return entity instanceof net.minecraft.server.level.ServerPlayer p?p.seatedShip:null;}
 public static long shipId(Object ship){return ship instanceof Long n?n:0;}public static Vec3 pointToWorld(Object ship,Vec3 p,boolean smooth){return p;}
 public static Vec3 directionToWorld(Object ship,Vec3 p,boolean smooth){return p;}
}''')
stub(P+'crew/CrewGun','public class CrewGun {public static boolean owned;public static boolean crewOwnsMount(Object level,Object pos){return owned;}}')
stub(P+'crew/CrewOpticalStations','public class CrewOpticalStations {public static boolean handle(Object player,Object packet){return false;}}')
stub(P+'eo/EoWingmanStations','public class EoWingmanStations {public static boolean handle(Object player,Object packet){return false;}}')
stub(P+'eo/EoWingmanDevice','''public class EoWingmanDevice extends com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity {
 public EoWingmanDevice(net.minecraft.core.BlockPos p){super(p,new net.minecraft.world.level.block.state.BlockState());}
}''')
stub(P+'munition/MunitionLoad','public class MunitionLoad {public static String denied;public static String denyReason(Object level,Object pos,Object slot){return denied;}}')
stub(P+'network/RadarAddonNetwork','''public class RadarAddonNetwork {public static final java.util.List<Object> sent=new java.util.ArrayList<>();
 public static void sendToClient(Object player,Object packet){sent.add(packet);}}''')
stub(P+'network/EnterLaserPodPacket','public record EnterLaserPodPacket(Object pos,int x,int z,float zoom,float yaw,float pitch,long ship,boolean laser) {}')
stub(P+'network/ExitLaserPodPacket','public record ExitLaserPodPacket(Object pos) {}')
stub(P+'network/LaserPodMunitionSpawnPacket','public record LaserPodMunitionSpawnPacket(int id,java.util.UUID uuid) {}')
stub(P+'eo/WeaponSeekerMode','public enum WeaponSeekerMode {VISIBLE,LASER,TV,IR,GPS}')
stub(P+'eo/WeaponLaunchContext','''public record WeaponLaunchContext(WeaponSeekerMode mode,java.util.UUID source,int code,int group,java.util.UUID operator) {
 public java.util.UUID laserSource(){return source;}public int laserCode(){return code;}public int laserGroup(){return group;}
 public java.util.UUID laserSourceId(){return source;}
}''')
stub(P+'eo/OpticalWeaponService','''public class OpticalWeaponService {
 public static void rememberBombLaser(net.minecraft.world.entity.Entity fired,byte kind,WeaponLaunchContext context,int group){}
 public static int fires;public static WeaponLaunchContext firedContext;public static boolean failFire,lastTube;
 public static net.minecraft.world.entity.Entity fire(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos rack,WeaponLaunchContext context){
  fires++;firedContext=context;if(failFire)return null;
  if(lastTube)com.yourname.radaraddon.LaserPodRackScan.SLOTS.put(rack,new com.yourname.radaraddon.LaserPodRackScan.Slot((byte)47,false));
  return new net.minecraft.world.entity.Entity();
 }
}''')
stub(P+'eo/LaserLockLedger','public class LaserLockLedger {public static void status(Object... args){}}')
stub(P+'eo/OpticalLaserSources','''public class OpticalLaserSources {
 public static final java.util.Map<java.util.UUID,OpticalLaserSpot> spots=new java.util.HashMap<>();public static java.util.UUID requestedSource;public static int requestedCode;
 public static void clear(Object level){spots.clear();}
 public static OpticalLaserSpot memory(Object level,java.util.UUID id){return null;}
 public static OpticalLaserSpot get(Object level,java.util.UUID source,int code){requestedSource=source;requestedCode=code;OpticalLaserSpot found=spots.get(source);return found!=null&&found.code()==code?found:null;}
}''')
stub(P+'eo/OpticalLaserSpot','''public record OpticalLaserSpot(java.util.UUID operator,boolean station,long ownerShip,int group,net.minecraft.world.phys.Vec3 point,int code) {}''')
stub(P+'eo/OpticalRayBudget','''public class OpticalRayBudget {public long totalRays,deferred,reused;
 public static OpticalRayBudget of(Object level){return new OpticalRayBudget();}public static void clear(Object level){}public static void clearAll(){}}''')
stub(P+'eo/EoTvSessions','public class EoTvSessions {public static void logout(java.util.UUID id){}public static void clear(Object level){}}')
stub(P+'eo/net/EoIntentPacket','''public record EoIntentPacket(net.minecraft.core.BlockPos pos,java.util.UUID session,long sequence,EoAction action,
 float yaw,float pitch,float zoom,int mode,int code,int group,java.util.UUID source,net.minecraft.world.phys.Vec3 point){
 public static final int BEGIN_SUBVIEW=1,BEGIN_FLIGHT_SUBVIEW=2,AIM_SLEWING=1;
 public EoIntentPacket(net.minecraft.core.BlockPos pos,java.util.UUID session,long sequence,EoAction action,float yaw,float pitch,float zoom,int mode,int code,int group,java.util.UUID source){this(pos,session,sequence,action,yaw,pitch,zoom,mode,code,group,source,null);}
}''')
stub(P+'eo/EoStationRuntime','''import java.util.*;import net.minecraft.world.phys.Vec3;import net.minecraft.server.level.*;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;import com.yourname.radaraddon.eo.net.*;
public class EoStationRuntime {
 public final LaserTargetingPodBlockEntity pod;public boolean enabled,allowEnable=true,allowHold=true,live;public Vec3 held,capture,direction;
 public UUID owner,selectedSource;public final UUID source=UUID.randomUUID();public int code=1688,group,enableCalls,holdCalls,clearCalls,followCalls,captureCalls,removes,tickCalls;public Runnable onTick;
 public final EoControlSession control=new EoControlSession();public WeaponLaunchContext launch;
 public EoStationRuntime(LaserTargetingPodBlockEntity p){pod=p;}public EoControlSession session(){return control;}
 public static class Metrics {public long measurements,unknown,packets;}public final Metrics metrics=new Metrics();
 public static class Track {public Object target(){return null;}}public Track track(){return new Track();}
 public boolean hasSession(){return control.operator()!=null;}public boolean laserEnabled(){return enabled;}public Vec3 laserHoldPoint(){return held;}
 public UUID sourceId(){return source;}public UUID taskOwner(){return owner;}public int laserCode(){return code;}public int laserGroup(){return group;}
 public boolean laserLive(ServerLevel level,long now){return live;}
 public boolean setLaserEnabled(ServerPlayer player,boolean value){enableCalls++;if(!allowEnable)return false;enabled=value;owner=player.getUUID();if(!value){held=null;live=false;if(!hasSession()&&owner.equals(pod.getUser()))pod.setUser(null);}return true;}
 public boolean holdLaserPoint(ServerPlayer player,Vec3 point){holdCalls++;if(!allowHold||!enabled)return false;held=point;owner=player.getUUID();return true;}
 public boolean clearLaserPoint(ServerPlayer player){clearCalls++;held=null;live=false;return true;}
 public boolean followLaserDirection(ServerPlayer player,Vec3 value){followCalls++;direction=value;return true;}
 public Vec3 captureLaserPoint(ServerLevel level){captureCalls++;return capture;}
 public void setSelectedLaserSource(UUID source,int code,int group){selectedSource=source;this.code=code;this.group=group;}
 public void begin(ServerPlayer player,UUID nonce){control.open(player.getUUID(),nonce);owner=player.getUUID();}
 public void send(ServerPlayer player){}public String reason(){return "fixture reason";}
 public void close(){control.close();launch=null;}public void remove(ServerLevel level){removes++;enabled=false;held=null;close();}
 public void tick(ServerLevel level){tickCalls++;if(onTick!=null)onTick.run();}public WeaponLaunchContext launchContext(long now){return launch;}public String weaponState(){return "fixture";}
 public void intent(ServerPlayer player,EoIntentPacket packet){
  if(!control.accept(player.getUUID(),packet.session(),packet.sequence()))return;
  if(pod.eoHandleLaserLink(player,packet))return;
  if(packet.action()==EoAction.EXIT)pod.setUser(null);
 }
}''')
stub(P+'block/entity/LaserTargetingPodBlockEntity','''import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.state.BlockState;import net.minecraft.server.level.*;import com.yourname.radaraddon.eo.*;import com.yourname.radaraddon.eo.net.*;
public class LaserTargetingPodBlockEntity {
 public static final double MAX_USE_DIST=64,MAX_USE_DIST_SAME_SHIP=320,MAX_LASE_RANGE=5000;
 protected net.minecraft.world.level.Level level;protected BlockPos worldPosition;private BlockState state;private UUID user;public boolean removed,canUse=true,illuminator=true,lasing,canAim=true;
 public float yaw,pitch;public Vec3 look=new Vec3(0,0,-1),origin;public EoStationRuntime runtime;public int publications;
 public LaserTargetingPodBlockEntity(BlockPos p,BlockState state){worldPosition=p;this.state=state;runtime=new EoStationRuntime(this);}
 public void setLevel(ServerLevel l){level=l;}public net.minecraft.world.level.Level getLevel(){return level;}public BlockPos getBlockPos(){return worldPosition;}
 public BlockState getBlockState(){return state;}public boolean isRemoved(){return removed;}public EoStationRuntime eo(){return runtime;}
 public UUID getUser(){return user;}public boolean setUser(UUID value){if(value!=null&&user!=null&&!value.equals(user))return false;user=value;if(value==null)runtime.close();return true;}
 public int refreshes,syncs,syncedRevision;public UUID syncedTo;
 public void setChanged(){}public void onLoad(){}public void refreshRackCache(){refreshes++;}public BlockPos eoSelectedRack(){return worldPosition;}
 public void syncRacksToUser(){syncs++;syncedRevision=refreshes;syncedTo=user;}
 public void syncRacksToUserKeyed(BlockPos pos){}public void eoPublishObservation(){publications++;}
 public boolean eoCanIlluminate(){return illuminator;}public boolean eoCanUse(ServerPlayer player){return canUse&&player!=null&&player.level()==level;}
 public Vec3 eoOrigin(){return origin==null?Vec3.atCenterOf(worldPosition):origin;}public float getYawOffset(){return yaw;}public float getPitchOffset(){return pitch;}
 public void setLook(float y,float p){yaw=y;pitch=p;}public Vec3 computeLookDir(BlockState state){return look;}public Vec3 eoDirection(float y,float p){return look;}
 public void eoSlewToward(Vec3 direction,float rate){look=direction;}public boolean eoFireReady(ServerLevel server){return false;}
 public String tryFireSelectedRack(ServerPlayer player){return "";}public float getZoom(){return 1;}public long getLockedShipId(){return 0;}
 public boolean isLasing(){return lasing;}public long eoOwnShipId(){return com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,worldPosition));}
 public boolean eoCanAimAt(Vec3 point){return canAim;}
 public boolean eoHandleLaserLink(ServerPlayer player,EoIntentPacket packet){return false;}public EoStationRuntime eoLaserDelegate(){return null;}
}''')
