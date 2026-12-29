"""Execute shipping crew EO authority/session/device/geometry/launch bridge, with explicit boundaries.

Uses actual OpticalWeaponService, immutable context, control nonce, notification and crew packet.
Minecraft/Create/VS, seats/backends, optical observations and station runtime are fixture boundaries;
the production EO station itself is covered by test_eo_station.py. No game/render/flight claim.
"""
from pathlib import Path
import subprocess, tempfile, shutil
from test_eo_weapons import S as BASE, JAVA, P
from test_crew_fixed_native import method

S=dict(BASE)
def stub(name, body):
    package=name.rsplit('/',1)[0].replace('/','.')
    S[name+'.java']='package '+package+';\n'+body

S.pop(P+'crew/CrewOpticalStations.java'); S.pop(P+'crew/CrewOpticalDevice.java')
S.pop(P+'eo/OpticalFlightNotifications.java')
S.pop(P+'ai/tac/TacSense.java');S.pop(P+'ai/tac/HeliAgmAim.java')
stub(P+'eo/OpticalSeekerAdapter','public class OpticalSeekerAdapter {public static boolean guide(net.minecraft.world.entity.Entity e){return false;}}')
S['net/minecraft/core/BlockPos.java']=S['net/minecraft/core/BlockPos.java'].replace('public BlockPos immutable()', '''public static final BlockPos ZERO=new BlockPos(0,0,0);
 public static BlockPos containing(net.minecraft.world.phys.Vec3 v){return new BlockPos((int)Math.floor(v.x),(int)Math.floor(v.y),(int)Math.floor(v.z));}
 public BlockPos offset(BlockPos p){return new BlockPos(getX+p.getX,getY+p.getY,getZ+p.getZ);}
 public BlockPos immutable()''')
S['net/minecraft/nbt/CompoundTag.java']=S['net/minecraft/nbt/CompoundTag.java'].replace('public void remove', 'public boolean contains(String k,int type){return type==10?m.get(k) instanceof CompoundTag:m.containsKey(k);} public void remove')
stub('net/minecraft/core/Direction', '''public enum Direction {
 NORTH(0,0,-1),SOUTH(0,0,1),EAST(1,0,0),WEST(-1,0,0),UP(0,1,0),DOWN(0,-1,0);
 public enum Axis{X,Y,Z}final int x,y,z;Direction(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public int getStepX(){return x;}public int getStepY(){return y;}public int getStepZ(){return z;}
 public BlockPos getNormal(){return new BlockPos(x,y,z);}public Axis getAxis(){return y!=0?Axis.Y:x!=0?Axis.X:Axis.Z;}}''')
S['net/minecraft/world/phys/Vec3.java']=S['net/minecraft/world/phys/Vec3.java'].replace('public Vec3 add(Vec3', '''public static Vec3 atLowerCornerOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX(),p.getY(),p.getZ());}
 public Vec3 add(Vec3''')
stub('net/minecraft/world/level/block/Block', 'public class Block {public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(this);}}')
stub('net/minecraft/world/level/block/state/BlockState', '''public class BlockState {
 public net.minecraft.core.Direction face=net.minecraft.core.Direction.NORTH;public final net.minecraft.world.level.block.Block block;
 public BlockState(net.minecraft.world.level.block.Block b){block=b;}public boolean isAir(){return block==null;}public net.minecraft.world.level.block.Block getBlock(){return block;}}''')
S['net/minecraft/server/level/ServerLevel.java']=S['net/minecraft/server/level/ServerLevel.java'].replace('public Object getBlockState(BlockPos p){return null;}', '''public final Map<BlockPos,net.minecraft.world.level.block.state.BlockState> states=new HashMap<>();
 public final Map<UUID,ServerPlayer> players=new HashMap<>();public boolean live=true,loaded=true;public long ship=1;
 public ServerLevel getServer(){return this;}public ServerLevel getPlayerList(){return this;}public ServerPlayer getPlayer(UUID id){return players.get(id);}
 public net.minecraft.world.level.block.state.BlockState getBlockState(BlockPos p){return states.getOrDefault(p,new net.minecraft.world.level.block.state.BlockState(null));}''').replace('public boolean hasChunkAt(BlockPos p){return true;}', 'public boolean hasChunkAt(BlockPos p){return loaded;}')
S['net/minecraft/world/entity/Entity.java']=S['net/minecraft/world/entity/Entity.java'].replace('final UUID id','UUID id').replace('public UUID getUUID()', 'public int getId(){return id.hashCode();} public UUID getUUID()')
stub('net/minecraft/server/level/ServerPlayer', '''public class ServerPlayer {
 public final java.util.UUID uuid=java.util.UUID.randomUUID();public final ServerLevel level;public boolean alive=true,spectator;public Object seat;
 public ServerPlayer(ServerLevel l){level=l;l.players.put(uuid,this);}public java.util.UUID getUUID(){return uuid;}public ServerLevel serverLevel(){return level;}
 public boolean isAlive(){return alive;}public boolean isSpectator(){return spectator;}public Object getVehicle(){return seat;}
}''')
stub('net/minecraft/util/Mth', '''public class Mth {
 public static float clamp(float n,float a,float b){return Math.max(a,Math.min(b,n));}public static double clamp(double n,double a,double b){return Math.max(a,Math.min(b,n));}}''')
stub(P+'vs2/VsPhysics', '''public class VsPhysics {
 public static int transforms;public static boolean rendered;
 public static boolean isLiveLevel(net.minecraft.server.level.ServerLevel l){return l!=null&&l.live;}
 public static Object shipAt(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return ((net.minecraft.server.level.ServerLevel)l).ship==0?null:((net.minecraft.server.level.ServerLevel)l).ship;}
 public static long shipId(Object s){return s==null?0:(Long)s;}
 public static boolean isShipyardBlock(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return p.getX()>=1000000;}
 public static net.minecraft.world.phys.Vec3 pointToWorld(Object s,net.minecraft.world.phys.Vec3 p,boolean r){transforms++;rendered=r;return new net.minecraft.world.phys.Vec3(p.x-1000000,-p.z,p.y);}
}''')
stub('com/simibubi/create/content/contraptions/AbstractContraptionEntity', '''public class AbstractContraptionEntity {
 public final net.minecraft.world.level.Level level;public boolean removed,missing;public net.minecraft.world.phys.Vec3 translation=new net.minecraft.world.phys.Vec3(1000000,0,0);
 public AbstractContraptionEntity(net.minecraft.world.level.Level l){level=l;}public net.minecraft.world.level.Level level(){return level;}
 public boolean isRemoved(){return removed;}public Object getContraption(){return missing?null:this;}public int getId(){return 7;}
 public net.minecraft.world.phys.Vec3 toGlobalVector(net.minecraft.world.phys.Vec3 p,float partial){return new net.minecraft.world.phys.Vec3(-p.z,p.y,p.x).add(translation);}
}''')
stub(P+'fleet/FleetLauncherKind','public enum FleetLauncherKind{KH38MT_RACK,OTHER}')
stub(P+'fleet/FleetLauncherBlock','public class FleetLauncherBlock extends net.minecraft.world.level.block.Block {public FleetLauncherKind kind=FleetLauncherKind.KH38MT_RACK;}')
stub(P+'fleet/Kh38Mount', '''public class Kh38Mount {public static net.minecraft.world.phys.Vec3 seekerOrigin(net.minecraft.core.BlockPos p,net.minecraft.core.Direction d){return new net.minecraft.world.phys.Vec3(p.getX(),p.getY()+3,p.getZ());}}''')
S[P+'bread/procedures/RackVsLaunch.java']=S[P+'bread/procedures/RackVsLaunch.java'].replace('public class RackVsLaunch {','public class RackVsLaunch {public static net.minecraft.core.Direction facing(net.minecraft.world.level.block.state.BlockState s){return s.face;}')
stub(P+'RadarAddonMod', '''public class RadarAddonMod {public static final java.util.function.Supplier<net.minecraft.world.level.block.Block> LASER_TARGETING_POD_BLOCK=net.minecraft.world.level.block.Block::new;}''')
stub(P+'crew/backend/CrewRackTarget', '''public class CrewRackTarget {
 public final net.minecraft.server.level.ServerLevel level;public final net.minecraft.core.BlockPos pos;public net.minecraft.world.level.block.state.BlockState state;
 public net.minecraft.world.level.block.entity.BlockEntity be=new net.minecraft.world.level.block.entity.BlockEntity();public boolean optical=true,loaded=true,live=true;public int flushes;
 public com.simibubi.create.content.contraptions.AbstractContraptionEntity ace;public net.minecraft.core.BlockPos local=net.minecraft.core.BlockPos.ZERO;
 public CrewRackTarget(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){level=l;pos=p;state=new net.minecraft.world.level.block.state.BlockState(new net.minecraft.world.level.block.Block());}
 public net.minecraft.core.BlockPos position(){return pos;}public net.minecraft.core.BlockPos local(){return local;}public com.simibubi.create.content.contraptions.AbstractContraptionEntity entity(){return ace;}
 public net.minecraft.world.level.block.state.BlockState state(){return live?state:null;}public boolean optical(){return optical;}
 public net.minecraft.world.level.block.entity.BlockEntity block(){return be;}public void changed(){flushes++;}
 public record Target(net.minecraft.world.phys.Vec3 point){}public Target target(){return new Target(new net.minecraft.world.phys.Vec3(10,20,30));}
 public com.yourname.radaraddon.LaserPodRackScan.Slot opticalSlot(){return new com.yourname.radaraddon.LaserPodRackScan.Slot((byte)7,loaded);}
 public com.yourname.radaraddon.crew.CrewOpticalFrame opticalFrame(){return com.yourname.radaraddon.crew.CrewOpticalGeometry.frame(level,pos,ace,local,state(),1,false);}
}''')
S[P+'LaserPodRackScan.java']=S[P+'LaserPodRackScan.java'].replace('public record Slot(byte kind){}', 'public record Slot(byte kind,boolean loaded){public Slot(byte kind){this(kind,true);}}')
stub(P+'eo/EoRackDevice', '''public class EoRackDevice {
 protected final net.minecraft.core.BlockPos worldPosition;private final EoStationRuntime runtime=new EoStationRuntime();private java.util.UUID user;private float yaw,pitch;
 protected EoRackDevice(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){worldPosition=p;}
 public net.minecraft.core.BlockPos getBlockPos(){return worldPosition;}public EoStationRuntime eo(){return runtime;}public java.util.UUID getUser(){return user;}
 public boolean setUser(java.util.UUID u){user=u;if(u==null)runtime.session().close();return true;}
 public com.yourname.radaraddon.LaserPodRackScan.Slot slot(){return null;}public boolean eoCanUse(net.minecraft.server.level.ServerPlayer p){return false;}
 public long eoOwnShipId(){return 0;}public net.minecraft.world.phys.Vec3 eoOrigin(){return null;}public net.minecraft.world.phys.Vec3 eoDirection(float a,float b){return null;}
 public float getYawOffset(){return yaw;}public float getPitchOffset(){return pitch;}public void setLook(float a,float b){yaw=a;pitch=b;}
 public void eoSlewToward(net.minecraft.world.phys.Vec3 w,float d){}public net.minecraft.world.phys.Vec3 eoRackOrigin(net.minecraft.core.BlockPos p){return null;}public net.minecraft.world.phys.Vec3 eoRackDirection(net.minecraft.core.BlockPos p){return null;}
 public boolean eoFireReady(net.minecraft.server.level.ServerLevel l){return false;}public String tryFireSelectedRack(net.minecraft.server.level.ServerPlayer p){return "";}
}''')
stub(P+'eo/EoStationRuntime', '''public class EoStationRuntime {
 private final EoControlSession session=new EoControlSession();public WeaponLaunchContext launch;public int ticks,intents,removed;
 public EoControlSession session(){return session;}public void begin(net.minecraft.server.level.ServerPlayer p,java.util.UUID nonce){session.open(p.getUUID(),nonce);}
 public void intent(net.minecraft.server.level.ServerPlayer p,com.yourname.radaraddon.eo.net.EoIntentPacket i){if(session.accept(p.getUUID(),i.session(),i.sequence()))intents++;}
 public void tick(net.minecraft.server.level.ServerLevel l){ticks++;}public void remove(net.minecraft.server.level.ServerLevel l){removed++;session.close();}
 public int laserGroup(){return 0;}
 public WeaponLaunchContext launchContext(long now){return launch;}public String weaponState(){return "fixture";}
}''')
stub(P+'eo/EoRackStations', '''public class EoRackStations {public static EoRackDevice occupied;public static EoRackDevice get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return occupied;}}''')
stub(P+'crew/CrewGunBackend', '''public class CrewGunBackend {
 public net.minecraft.core.BlockPos pos;public boolean present=true,pending,ready=true;public int owner,calls;public java.util.function.BooleanSupplier fire=()->false;
 public CrewGunBackend primaryWeapon(){return this;}public net.minecraft.core.BlockPos heldMount(Object l,Object s){return pos;}
 public boolean present(Object l,Object s){return present;}public int owner(Object l,Object s){return owner;}
 public boolean firePending(Object l,Object s){return pending;}public CrewGunReadout readout(Object l,Object s){return new CrewGunReadout(ready);}
 public boolean fire(Object l,Object s,long tick){calls++;return fire.getAsBoolean();}
}''')
stub(P+'crew/CrewGunReadout','public record CrewGunReadout(boolean ready){}')
stub(P+'crew/CrewSeatEntity','public record CrewSeatEntity(net.minecraft.core.BlockPos seatPos,int seatRole){}')
stub(P+'crew/CrewSeatBlock','public class CrewSeatBlock extends net.minecraft.world.level.block.Block {public int role=1;public int role(){return role;}}')
stub(P+'crew/CrewSeatAssign','public class CrewSeatAssign {public static final int ROLE_GUNNER=1,ROLE_COMMANDER=2;}')
stub(P+'crew/CrewCampaignUnits','public class CrewCampaignUnits {public static boolean campaign;public static boolean campaignUnit(Object l,long id){return campaign;}}')
stub(P+'crew/CrewGunRules','public class CrewGunRules {public static final int OWNER_AI=1;}')
stub(P+'crew/CrewDesignateRules','public class CrewDesignateRules {public static boolean holds(int s){return s==1;}}')
stub(P+'crew/CrewGunSession','''public class CrewGunSession {public net.minecraft.server.level.ServerLevel level;public Object ship=1L;public long weaponEpoch=8;public boolean taking=true,active;public int lastState=1;public java.util.UUID controller;public CrewGunBackend backend;}''')
authority='\n'.join(method((JAVA/(P+'crew/CrewGun.java')).read_text(encoding='utf-8'),key) for key in ['private static CrewGunSession weaponSession(','public static boolean opticalAccess('])
stub(P+'crew/CrewGun', '''import net.minecraft.core.BlockPos;import net.minecraft.server.level.*;import com.yourname.radaraddon.vs2.VsPhysics;
 public class CrewGun {public static final java.util.Map<Long,CrewGunSession> SESSIONS=new java.util.HashMap<>();public static ServerPlayer operator;
 public static ServerPlayer mountOperator(ServerLevel l,BlockPos p){return operator;}
 public static boolean crewOwnsMount(ServerLevel l,BlockPos p){var s=SESSIONS.get(l.ship);return s!=null&&s.taking&&p.equals(s.backend.pos);}
 '''+authority+'}')
stub('net/minecraftforge/network/PacketDistributor','''public class PacketDistributor {public static final PacketDistributor PLAYER=new PacketDistributor();public Object with(java.util.function.Supplier<?> p){return p.get();}}''')
stub('net/minecraftforge/network/NetworkEvent','public class NetworkEvent {public static class Context {public void enqueueWork(Runnable r){r.run();}public void setPacketHandled(boolean v){}}}')
stub('net/minecraft/network/FriendlyByteBuf','''public class FriendlyByteBuf {private final java.util.ArrayDeque<Object> values=new java.util.ArrayDeque<>();
 public void writeLong(long v){values.add(v);}public long readLong(){return (long)values.remove();}public void writeVarInt(int v){values.add(v);}public int readVarInt(){return (int)values.remove();}
 public void writeBlockPos(net.minecraft.core.BlockPos v){values.add(v);}public net.minecraft.core.BlockPos readBlockPos(){return (net.minecraft.core.BlockPos)values.remove();}}''')
stub(P+'network/SafeClientDispatch','public class SafeClientDispatch {public static void run(String a,String b,Class<?> c,Object d){}}')
stub(P+'crew/CrewNetwork','public class CrewNetwork {public static final CrewNetwork CHANNEL=new CrewNetwork();public static Object last;public void send(Object target,Object p){last=p;}}')
stub(P+'network/RadarAddonNetwork','public class RadarAddonNetwork {public static int spawns,exits;public static void sendToClient(Object p,Object n){if(n instanceof LaserPodMunitionSpawnPacket)spawns++;else exits++;}}')
stub(P+'network/LaserPodMunitionSpawnPacket','public record LaserPodMunitionSpawnPacket(int entityId,java.util.UUID entityUuid){}')
stub(P+'network/ExitLaserPodPacket','public record ExitLaserPodPacket(net.minecraft.core.BlockPos pos){}')
stub(P+'eo/net/EoFlightPacket','public record EoFlightPacket(java.util.UUID id,int mode){}')
stub(P+'eo/net/EoNetwork','public class EoNetwork {public static int flights;public static void send(Object p,Object n){flights++;}}')
stub(P+'eo/net/EoIntentPacket','''public record EoIntentPacket(net.minecraft.core.BlockPos pos,java.util.UUID session,long sequence,EoAction action,float yaw,float pitch,float zoom){}''')

TEST=r'''package com.yourname.radaraddon.crew;
import com.yourname.radaraddon.crew.backend.*;import com.yourname.radaraddon.eo.*;import com.yourname.radaraddon.eo.net.*;import com.yourname.radaraddon.network.*;
import net.minecraft.core.*;import net.minecraft.world.phys.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;
import com.yourname.radaraddon.vs2.VsPhysics;import com.simibubi.create.content.contraptions.AbstractContraptionEntity;import java.util.*;
public class CrewOpticalTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}static void near(Vec3 a,Vec3 b,String why){ok(a.distanceToSqr(b)<1e-12,why+" "+a.x+","+a.y+","+a.z);}
 static ServerLevel l=new ServerLevel();static BlockPos p=new BlockPos(1000000,4,8),seat=new BlockPos(1000001,4,8);static ServerPlayer op=new ServerPlayer(l);
 static CrewGunBackend backend=new CrewGunBackend();static CrewGunSession session=new CrewGunSession();static CrewRackTarget mount=new CrewRackTarget(l,p);
 static WeaponLaunchContext context(UUID player,BlockPos source){return new WeaponLaunchContext(player,source,WeaponSeekerMode.TV,null,null,Vec3.ZERO,l.time,null,1688,1);}
 static CrewOpticalDevice open(){CrewOpticalStations.open(op,1,8,backend,mount);return CrewOpticalStations.get(l,p);}
 static void tick(){CrewOpticalStations.tick(new net.minecraftforge.event.TickEvent.LevelTickEvent(net.minecraftforge.event.TickEvent.Phase.END,l));}
 static EoIntentPacket intent(UUID id,long seq,EoAction action){return new EoIntentPacket(p,id,seq,action,0,0,.3f);}
 public static void main(String[] args){
  backend.pos=p;session.level=l;session.backend=backend;CrewGun.SESSIONS.put(1L,session);CrewGun.operator=op;op.seat=new CrewSeatEntity(seat,1);var seatBlock=new CrewSeatBlock();l.states.put(seat,new BlockState(seatBlock));
  ok(CrewGun.opticalAccess(op,1,8,p),"real gunner mount authority");op.seat=new CrewSeatEntity(seat,2);seatBlock.role=2;ok(CrewGun.opticalAccess(op,1,8,p),"commander mount authority");
  op.seat=new CrewSeatEntity(seat,0);ok(!CrewGun.opticalAccess(op,1,8,p),"driver denied");op.seat=new CrewSeatEntity(seat,1);seatBlock.role=1;
  for(int i=0;i<10;i++){boolean result;
   switch(i){case 0->op.alive=false;case 1->op.spectator=true;case 2->l.live=false;case 3->l.loaded=false;case 4->l.ship=2;case 5->session.taking=false;case 6->session.weaponEpoch++;case 7->backend.owner=2;case 8->backend.present=false;case 9->CrewCampaignUnits.campaign=true;}
   result=CrewGun.opticalAccess(op,1,8,p);ok(!result,"authority boundary "+i);
   op.alive=true;op.spectator=false;l.live=true;l.loaded=true;l.ship=1;session.taking=true;session.weaponEpoch=8;backend.owner=0;backend.present=true;CrewCampaignUnits.campaign=false;
  }
  ok(!CrewGun.opticalAccess(op,1,8,seat),"other source denied");session.active=true;session.controller=UUID.randomUUID();ok(!CrewGun.opticalAccess(op,1,8,p),"other controller denied");session.active=false;
  var d=open();ok(d!=null,"selected device opened");var entry=(CrewOpticalEnterPacket)CrewNetwork.last;ok(entry.position().equals(p)&&entry.epoch()==8&&entry.entity()==0,"server selects entry address");
  var buf=new net.minecraft.network.FriendlyByteBuf();CrewOpticalEnterPacket.encode(new CrewOpticalEnterPacket(1,8,p,7,BlockPos.ZERO),buf);var decoded=CrewOpticalEnterPacket.decode(buf);ok(decoded.entity()==7&&decoded.local().equals(BlockPos.ZERO),"carried cell zero is valid in codec");
  UUID nonce=UUID.randomUUID();ok(!CrewOpticalStations.handle(op,intent(nonce,0,EoAction.ENTER)),"generic ENTER not captured");CrewOpticalStations.handle(op,intent(nonce,0,EoAction.BEGIN));
  l.time++;CrewOpticalStations.handle(op,intent(nonce,1,EoAction.AIM));long alive=d.lastIntent;ok(alive==l.time,"accepted intent renews");
  l.time++;CrewOpticalStations.handle(op,intent(nonce,1,EoAction.AIM));ok(d.lastIntent==alive,"replay does not renew");
  CrewOpticalStations.handle(op,intent(UUID.randomUUID(),2,EoAction.AIM));ok(d.lastIntent==alive,"wrong nonce does not renew");
  var intruder=new ServerPlayer(l);intruder.seat=new CrewSeatEntity(seat,2);ok(!d.eoCanUse(intruder),"device belongs to exact operator");int intents=d.eo().intents;CrewOpticalStations.handle(intruder,intent(nonce,2,EoAction.AIM));ok(d.eo().intents==intents,"other player cannot drive device");
  backend.pending=true;CrewOpticalStations.handle(op,intent(nonce,3,EoAction.CONFIG));ok(d.eo().intents==intents,"pending shot freezes preset");backend.pending=false;
  ok(CrewOpticalStations.controls(op,1,8),"normal crew trigger yields");ok(!CrewOpticalStations.controls(op,1,9),"epoch-scoped input ownership");
  ok(CrewOpticalStations.configurationAllowed(l,p,d,op),"crew seeker may configure selected source");ok(!CrewOpticalStations.configurationAllowed(l,p,new Object(),op),"another pod cannot configure held rack");
  backend.pending=true;ok(!CrewOpticalStations.configurationAllowed(l,p,d,op),"pending contract freezes source settings");backend.pending=false;
  ok(CrewOpticalStations.configurationAllowed(l,seat,new Object(),op),"unheld native pod behavior preserved");
  OpticalWeaponService.configure(l,p,WeaponSeekerMode.TV);ok(mount.flushes==1,"actual rack preset flushed");
  mount.be=null;OpticalWeaponService.configure(l,p,WeaponSeekerMode.GPS);near(OpticalWeaponService.savedGpsAim(l,p),new Vec3(10,20,30),"palette-only rack uses existing crew coordinate");mount.be=new net.minecraft.world.level.block.entity.BlockEntity();
  d.eo().launch=context(op.getUUID(),p);backend.ready=false;d.tryFireSelectedRack(op);ok(backend.calls==0,"native readiness retained");backend.ready=true;
  Entity arrow=new Entity(l);backend.fire=()->{ok(OpticalWeaponService.launching(l,p)&&!OpticalWeaponService.launching(l,seat),"exact optical scope precedence");OpticalWeaponService.bindBeforeSpawn(arrow,p);return l.addFreshEntity(arrow);};
  d.tryFireSelectedRack(op);ok(backend.calls==1&&OpticalWeaponService.flightContext(arrow).operator().equals(op.getUUID()),"exact native spawned object contract");
  ok(EoNetwork.flights==1&&RadarAddonNetwork.spawns==1,"one committed notification pair");CrewOpticalStations.launched(l,p,arrow);ok(EoNetwork.flights==1&&RadarAddonNetwork.spawns==1,"idempotent sync Fleet callback");
  ok(!OpticalWeaponService.launching(l,p),"scope removed after success");
  Entity delayed=new Entity(l);l.time+=9;d.eo().launch=context(op.getUUID(),p);backend.fire=()->{OpticalWeaponService.bindBeforeSpawn(delayed,p);backend.pending=true;return false;};
  String waiting=d.tryFireSelectedRack(op);ok(waiting.contains("等待弹盖")&&backend.pending,"accepted pending is not fired");ok(EoNetwork.flights==1,"no notification before native receipt");
  ok(!CrewOpticalStations.launched(l,p,delayed),"unspawned pending cannot announce");l.addFreshEntity(delayed);ok(!CrewOpticalStations.launched(l,seat,delayed),"foreign receipt source denied");
  ok(CrewOpticalStations.launched(l,p,delayed)&&EoNetwork.flights==2&&RadarAddonNetwork.spawns==2,"actual delayed entity notifies");backend.pending=false;
  Entity wrong=new Entity(l);OpticalWeaponService.fireUsing(l,p,context(intruder.getUUID(),p),()->{OpticalWeaponService.bindBeforeSpawn(wrong,p);return false;});l.addFreshEntity(wrong);ok(!CrewOpticalStations.launched(l,p,wrong),"other operator contract not marked crew");
  Entity refused=new Entity(l);OpticalWeaponService.fireUsing(l,p,context(op.getUUID(),p),()->{OpticalWeaponService.bindBeforeSpawn(refused,p);return false;});ok(!CrewOpticalStations.launched(l,p,refused),"rejected spawn no notification");
  try{OpticalWeaponService.fireUsing(l,p,context(op.getUUID(),p),()->{throw new IllegalStateException("fixture");});throw new AssertionError("swallowed");}catch(IllegalStateException expected){}
  ok(!OpticalWeaponService.launching(l,p),"scope cleared after exception");
  Entity prepared=new Entity(l),restored=new Entity(l);restored.id=prepared.id;
  var restoredResult=OpticalWeaponService.fireUsing(l,p,context(op.getUUID(),p),()->{
   OpticalWeaponService.bindBeforeSpawn(prepared,p);restored.n.put(OpticalWeaponService.NBT_CONTEXT,prepared.n.getCompound(OpticalWeaponService.NBT_CONTEXT));
   OpticalWeaponService.committedSpawn(l,p,restored);ok(l.getEntity(restored.id)==null,"restore alone is not a receipt");
   l.addFreshEntity(restored);OpticalWeaponService.committedSpawn(l,seat,restored);OpticalWeaponService.committedSpawn(l,p,restored);return true;
  });ok(restoredResult==restored,"instant native serialization returns actual accepted entity");
  var foreignResult=OpticalWeaponService.fireUsing(l,p,context(op.getUUID(),p),()->{
   var a=new Entity(l);OpticalWeaponService.bindBeforeSpawn(a,p);var b=new Entity(l);b.n.put(OpticalWeaponService.NBT_CONTEXT,a.n.getCompound(OpticalWeaponService.NBT_CONTEXT));l.addFreshEntity(b);OpticalWeaponService.committedSpawn(l,p,b);return true;
  });ok(foreignResult==null,"same contract cannot substitute another UUID");
  session.weaponEpoch++;ok(CrewOpticalStations.get(l,p)==null,"stale epoch unavailable immediately");tick();ok(d.eo().removed==1,"stale epoch session removed");session.weaponEpoch=8;
  d=open();op.seat=null;tick();ok(d.eo().removed==1,"leave seat closes session");op.seat=new CrewSeatEntity(seat,1);
  d=open();mount.live=false;tick();ok(d.eo().removed==1,"removed physical source closes");mount.live=true;
  d=open();l.time+=41;ok(CrewOpticalStations.get(l,p)==null,"heartbeat timeout rejects before tick");tick();ok(d.eo().removed==1,"timeout cleanup");
  var state=new BlockState(new Block());var local=BlockPos.ZERO;var ace=new AbstractContraptionEntity(l);
  for(Direction face:Direction.values()){
   state.face=face;var f=CrewOpticalGeometry.frame(l,p,ace,local,state,.5f,true);ok(f!=null,"geometry "+face);
   Vec3 axis=Vec3.atLowerCornerOf(face.getNormal());near(f.forward(),new Vec3(-axis.z,-axis.x,axis.y),"Create then VS direction "+face);
   ok(Math.abs(f.forward().dot(f.up()))<1e-10,"orthogonal rolled up "+face);near(f.direction(0,0),f.forward(),"boresight "+face);
   ok(f.direction(0,30).dot(f.up())<0,"positive pitch down "+face);
  }
  ok(VsPhysics.rendered,"client interpolation selects render transform");
  var rail=CrewOpticalGeometry.frameAt(l,p,ace,local,state,new Vec3(.25,-.25,.5),1,false);
  near(rail.origin(),new Vec3(-.5,-.25,-.25),"exact local rail aperture uses Create then VS once");
  ace.translation=new Vec3(20000,0,0);int transforms=VsPhysics.transforms;var world=CrewOpticalGeometry.frame(l,p,ace,local,state,1,false);ok(world!=null&&VsPhysics.transforms==transforms,"far world point is not transformed twice");
  ace.removed=true;ok(CrewOpticalGeometry.frame(l,p,ace,local,state,1,false)==null,"removed Create entity denied");ace.removed=false;ace.missing=true;ok(CrewOpticalGeometry.frame(l,p,ace,local,state,1,false)==null,"missing contraption denied");ace.missing=false;
  ok(CrewOpticalGeometry.frame(new ServerLevel(),p,ace,local,state,1,false)==null,"cross-level Create source denied");
  ace.translation=new Vec3(Double.NaN,0,0);ok(CrewOpticalGeometry.frame(l,p,ace,local,state,1,false)==null,"nonfinite transform denied");
  var kh=new BlockState(new com.yourname.radaraddon.fleet.FleetLauncherBlock());var special=CrewOpticalGeometry.frame(l,p,null,p,kh,1,false);near(special.origin(),new Vec3(0,-8,7),"KH38 real seeker tip");
  System.out.println("PASS "+checks+" production crew optical authority/session/native-contract/receipt/geometry/codec checks (explicit boundaries)");
 }
}'''

def main():
    names=['crew/CrewOpticalStations','crew/CrewOpticalDevice','crew/CrewOpticalFrame','crew/CrewOpticalGeometry','crew/CrewOpticalEnterPacket',
           'eo/EoControlSession','eo/OpticalWeaponService','eo/OpticalFlightNotifications','eo/OpticalLaunchScope','eo/OpticalFlightState',
           'eo/WeaponLaunchContext','eo/WeaponSeekerMode','eo/OpticalTargetRef','eo/OpticalTargetKind','eo/OpticalChannel','eo/OpticalObservation',
           'eo/OpticalVisibility','eo/OpticalVisibilityResult','eo/OpticalLaserSpot','eo/OpticalLaserSources','eo/LaserLockLedger','eo/OpticalTuning','eo/OpticalSensorSpec','eo/net/EoAction',
           'flight/FlightGuidance','eo/OpticalEnvironment','bread/entity/Lmur305TvguidedtansheEntity']
    files={name:(JAVA/(P+name+'.java')).read_text(encoding='utf-8') for name in names}
    files['crew/CrewOpticalTest']=TEST
    javac=shutil.which('javac');java=str(Path(javac).with_name('java.exe'))
    with tempfile.TemporaryDirectory(prefix='crew-optical-') as tmp:
        out=Path(tmp);paths=[]
        for path,body in {**S,**{P+k+'.java':v for k,v in files.items()}}.items():
            f=out/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');paths.append(str(f))
        compile=[javac,'-encoding','UTF-8','-d',str(out/'classes'),*paths]
        r=subprocess.run(compile,capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        run=[java,'-cp',str(out/'classes'),'com.yourname.radaraddon.crew.CrewOpticalTest']
        r=subprocess.run(run,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
        for name,old,new in [
            ('crew/CrewOpticalStations','if(n.getBoolean(ANNOUNCED))return true;',''),
            ('crew/CrewOpticalStations','if(packet.action()==EoAction.ENTER)return false;',''),
            ('crew/CrewOpticalDevice','player.serverLevel()==server && operator.equals(player.getUUID())','player.serverLevel()==server'),
            ('crew/CrewOpticalGeometry','if(!VsPhysics.isShipyardBlock(level,BlockPos.containing(anchor)))return moved;',''),
            ('eo/OpticalWeaponService','!scope.spawned.getUUID().equals(entity.getUUID()) || ','')
        ]:
            f=out/(P+name+'.java');assert old in files[name];f.write_text(files[name].replace(old,new,1),encoding='utf-8')
            r=subprocess.run([javac,'-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),str(f)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
            r=subprocess.run(run,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(name,r.stdout,r.stderr)
            print('KILLED',name,old);f.write_text(files[name],encoding='utf-8')
            r=subprocess.run([javac,'-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),str(f)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
    fleet=(JAVA/(P+'fleet/FleetLauncherBlockEntity.java')).read_text(encoding='utf-8')
    advance=method(fleet,'public void advance(')
    assert advance.index('FleetLaunch.spawn(')<advance.index('FleetMagazine.commit(')<advance.index('OpticalWeaponService.committedSpawn(')<advance.index('CrewOpticalStations.launched(')
    assert advance.index('setCount(ace,local);')<advance.index('CrewOpticalStations.launched(')
    base=(JAVA/(P+'eo/EoRackDevice.java')).read_text(encoding='utf-8')
    assert 'boolean eoCanIlluminate() { return false; }' in base
    assert 'CrewGun.crewOwnsMount(server,worldPosition)' in base
    gun=(JAVA/(P+'crew/CrewGun.java')).read_text(encoding='utf-8')
    assert 'if(CrewOpticalStations.controls(' in gun and 's.fireSeen=in.fireSeq();s.ammoSeen=in.ammoSeq();' in gun
    print('PASS original Fleet commit ordering, physical no-emitter and single trigger source guards')

if __name__=='__main__':main()
