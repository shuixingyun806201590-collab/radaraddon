"""Shipping crew IR session/admission + native PendingPgBind and IR capture engine.

World heat scans, seats, source lookup, physics, entity admission and flight are explicit
boundaries. Actual IrRackSeeker/Judge/Logic decide capture. No Minecraft/VS run is claimed.
"""
from pathlib import Path
import subprocess, tempfile
from test_ir_seeker_r2 import STUBS, SRC
from test_crew_fixed_native import method

P='com/yourname/radaraddon/'
S=dict(STUBS)
def stub(name,body):
    S[name+'.java']='package '+name.rsplit('/',1)[0].replace('/','.')+';\n'+body

S['net/minecraft/world/phys/Vec3.java']=S['net/minecraft/world/phys/Vec3.java'].replace('public Vec3 add(Vec3', '''public Vec3 cross(Vec3 v){return new Vec3(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x);}
 public Vec3 add(Vec3''')
S['net/minecraft/nbt/CompoundTag.java']=S['net/minecraft/nbt/CompoundTag.java'].replace('public void putInt', '''public void putString(String k,String v){m.put(k,v);}public String getString(String k){return (String)m.getOrDefault(k,"");}public void remove(String k){m.remove(k);}public void putBoolean(String k,boolean v){m.put(k,v);}public boolean getBoolean(String k){return Boolean.TRUE.equals(m.get(k));}
 public void putInt''')
stub('net/minecraft/core/BlockPos','''public record BlockPos(int x,int y,int z){public static final BlockPos ZERO=new BlockPos(0,0,0);public long asLong(){return ((long)x<<32)^((long)y<<16)^z;}}''')
stub('net/minecraft/world/level/block/Block','public class Block {}')
stub('net/minecraft/world/level/block/state/BlockState','public record BlockState(net.minecraft.world.level.block.Block block){public net.minecraft.world.level.block.Block getBlock(){return block;}}')
stub('net/minecraft/world/entity/Entity','''public class Entity {
 public final net.minecraft.server.level.ServerLevel level;public boolean removed,optical;public int kind=1;
 public final java.util.UUID uuid=java.util.UUID.randomUUID();private final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();
 public Entity(net.minecraft.server.level.ServerLevel l){level=l;}public net.minecraft.server.level.ServerLevel level(){return level;}public boolean isRemoved(){return removed;}
 public java.util.UUID getUUID(){return uuid;}public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}}''')
stub('net/minecraft/world/entity/projectile/Projectile','''public class Projectile extends net.minecraft.world.entity.Entity {
 public net.minecraft.server.level.ServerPlayer owner;public Projectile(net.minecraft.server.level.ServerLevel l){super(l);}public void setOwner(net.minecraft.server.level.ServerPlayer p){owner=p;}}''')
stub('net/minecraft/server/level/ServerPlayer','''public class ServerPlayer {
 public ServerLevel level;public final java.util.UUID uuid=java.util.UUID.randomUUID();public Object seat;
 public ServerPlayer(ServerLevel l){level=l;l.players.put(uuid,this);}public ServerLevel serverLevel(){return level;}public java.util.UUID getUUID(){return uuid;}public Object getVehicle(){return seat;}}''')
stub('net/minecraft/server/level/ServerLevel','''public class ServerLevel {
 public long time=100,ship=1;public boolean live=true,budget=true,friend;
 public final java.util.Map<java.util.UUID,ServerPlayer> players=new java.util.HashMap<>();
 public boolean isClientSide(){return false;}public long getGameTime(){return time;}public ServerLevel getServer(){return this;}public ServerLevel getPlayerList(){return this;}public ServerPlayer getPlayer(java.util.UUID id){return players.get(id);}
 public java.util.Collection<ServerPlayer> players(){return players.values();}}''')
stub('org/jetbrains/annotations/Nullable','public @interface Nullable {}')
stub('net/minecraftforge/event/TickEvent','''public class TickEvent {public enum Phase{START,END}public record LevelTickEvent(Phase unused,Object unusedLevel){public static Phase phase=Phase.END;public static Object level;public LevelTickEvent {phase=unused;level=unusedLevel;}}}''')
stub('net/minecraftforge/event/level/LevelEvent','public class LevelEvent {public record Unload(Object level){public Object getLevel(){return level;}}}')
stub('net/minecraftforge/event/server/ServerStoppedEvent','public class ServerStoppedEvent {}')
stub('net/minecraftforge/eventbus/api/SubscribeEvent','public @interface SubscribeEvent {}')
stub('net/minecraftforge/fml/common/Mod','public @interface Mod {public @interface EventBusSubscriber {String modid();}}')
stub('net/minecraftforge/network/PacketDistributor','public class PacketDistributor {public static final PacketDistributor PLAYER=new PacketDistributor();public Object with(java.util.function.Supplier<?> p){return p.get();}}')
stub('net/minecraftforge/network/NetworkEvent','public class NetworkEvent {public static class Context {public void enqueueWork(Runnable r){r.run();}public void setPacketHandled(boolean b){}}}')
stub('net/minecraft/network/FriendlyByteBuf','''public class FriendlyByteBuf {private final java.util.ArrayDeque<Object> q=new java.util.ArrayDeque<>();
 public void writeLong(long v){q.add(v);}public long readLong(){return (long)q.remove();}public void writeVarInt(int v){q.add(v);}public int readVarInt(){return (int)q.remove();}
 public void writeBoolean(boolean v){q.add(v);}public boolean readBoolean(){return (boolean)q.remove();}public void writeDouble(double v){q.add(v);}public double readDouble(){return (double)q.remove();}
 public void writeFloat(float v){q.add(v);}public float readFloat(){return (float)q.remove();}}''')
stub(P+'network/SafeClientDispatch','public class SafeClientDispatch {public static void run(Object...args){}}')
stub(P+'vs2/VsPhysics','''public class VsPhysics {public static boolean isLiveLevel(net.minecraft.server.level.ServerLevel l){return l!=null&&l.live;}
 public static Object shipAt(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.ship;}public static long shipId(Object s){return (Long)s;}}''')
stub(P+'crew/CrewSeatEntity','public record CrewSeatEntity(net.minecraft.core.BlockPos seatPos,int seatRole){}')
stub(P+'crew/CrewSeatAssign','public class CrewSeatAssign {public static final int ROLE_GUNNER=1,ROLE_COMMANDER=2;}')
stub(P+'crew/CrewNetwork','''public class CrewNetwork {public static final CrewNetwork CHANNEL=new CrewNetwork();public static Object last;public static final java.util.List<Object> recipients=new java.util.ArrayList<>(),packets=new java.util.ArrayList<>();public void send(Object p,Object packet){last=packet;recipients.add(p);packets.add(packet);}}''')
stub(P+'crew/CrewGunRules','''public class CrewGunRules {public static final int INTENT_FRESH=20;
 public static double[] dir(double yaw,double pitch){return new double[]{-Math.sin(Math.toRadians(yaw))*Math.cos(Math.toRadians(pitch)),-Math.sin(Math.toRadians(pitch)),Math.cos(Math.toRadians(yaw))*Math.cos(Math.toRadians(pitch))};}}''')
sensor=method((SRC/'crew/CrewGun.java').read_text(encoding='utf-8'),'static Vec3 sensorDirection(')
stub(P+'crew/CrewGun','''import net.minecraft.core.BlockPos;import net.minecraft.server.level.*;import net.minecraft.world.phys.Vec3;
 public class CrewGun {public static ServerPlayer operator;public static boolean allowed=true,held=true;public static long epoch=8;public static BlockPos selected;
 public static final java.util.Map<java.util.UUID,CrewGunLast> INTENTS=new java.util.HashMap<>();
 public static boolean opticalAccess(ServerPlayer p,long vehicle,long e,BlockPos source){return p!=null&&allowed&&e==epoch&&source.equals(selected)&&p.serverLevel().ship==vehicle;}
 public static boolean seekerAccess(ServerPlayer p,long v,long e,BlockPos source){return opticalAccess(p,v,e,source);}
 public static boolean primarySensor(ServerLevel l,long v,long e,BlockPos source){return true;}
 public static ServerPlayer mountOperator(ServerLevel l,BlockPos p){return held?operator:null;}public static boolean crewHolds(ServerLevel l,BlockPos p){return held;}
 public static void weaponToolsChanged(long s){}
 '''+sensor+'}')
stub(P+'crew/backend/CrewRackTarget','''public class CrewRackTarget {
 public final net.minecraft.core.BlockPos pos;public boolean loaded=true,geometry=true;public byte kind=13;
 public net.minecraft.world.level.block.Block block=new net.minecraft.world.level.block.Block();
 public CrewRackTarget(net.minecraft.core.BlockPos p){pos=p;}public net.minecraft.core.BlockPos position(){return pos;}
 public net.minecraft.world.level.block.state.BlockState state(){return loaded?new net.minecraft.world.level.block.state.BlockState(block):null;}
 public record Slot(boolean loaded,int count,byte kind){}public Slot opticalSlot(){return new Slot(loaded,loaded?1:0,kind);}
 public boolean ir(){return loaded&&com.yourname.radaraddon.crew.CrewIrService.supports(kind);}
 public com.yourname.radaraddon.crew.CrewOpticalFrame irFrame(){return geometry?new com.yourname.radaraddon.crew.CrewOpticalFrame(net.minecraft.world.phys.Vec3.ZERO,new net.minecraft.world.phys.Vec3(0,0,1),new net.minecraft.world.phys.Vec3(0,1,0)):null;}}''')
stub(P+'guidance/aam/AamKind','''public enum AamKind {NONE,IR_FOX2,AA_IR_RADAR;public static AamKind fromEntity(net.minecraft.world.entity.Entity e){return values()[e.kind];}}''')
stub(P+'guidance/aam/IrLaunchCueService','public class IrLaunchCueService {public static final String NBT_SHOT="shot";private static long next;public static long nextShot(){return ++next;}}')
stub(P+'guidance/aam/IrShotTrace','public class IrShotTrace {public static void note(long shot,String stage,String text){}}')
flight=(SRC/'guidance/ir/IrSeekerFlight.java').read_text(encoding='utf-8')
flight_methods='\n'.join(method(flight,key) for key in ['public static boolean owns(', 'public static void cue(Entity e,long shipId)', 'public static void cue(Entity e,IrCue c)', 'public static boolean hasCue('])
constants=flight[flight.index('    public static final String NBT_OWNED'):flight.index('    /** 锁丢后')]
stub(P+'guidance/ir/IrSeekerFlight','import net.minecraft.world.entity.Entity;import net.minecraft.nbt.CompoundTag;import com.yourname.radaraddon.guidance.aam.AamKind;public class IrSeekerFlight {'+constants+flight_methods+'}')
stub(P+'guidance/ir/IrSceneScan','''public class IrSceneScan {
 public static java.util.List<IrHeatSource> heat=java.util.List.of();public static int scans;public static long own;public static java.util.UUID entity;public static boolean air;
 public static java.util.List<IrHeatSource> scan(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 origin,net.minecraft.world.phys.Vec3 axis,double half,IrSeekerSpec spec,long ownShip,java.util.UUID ownEntity,boolean airOnly){scans++;own=ownShip;entity=ownEntity;air=airOnly;return heat;}}''')
stub(P+'guidance/ir/IrScanBudget','public class IrScanBudget {public static boolean tryAcquire(net.minecraft.server.level.ServerLevel l){return l.budget;}}')
stub(P+'IffRegistry','public class IffRegistry {public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return l.friend;}}')
stub(P+'RadarAddonMod','public class RadarAddonMod {public static final RadarAddonMod LOGGER=new RadarAddonMod();public void debug(String s,Object...args){}}')
stub(P+'eo/OpticalWeaponService','public class OpticalWeaponService {public static boolean owns(net.minecraft.world.entity.Entity e){return e.optical;}}')
stub(P+'BreadMissileVsSafety','public class BreadMissileVsSafety {public static void rememberLaunchContext(net.minecraft.world.entity.Entity e){}}')
stub(P+'MissileGuidanceSystem','''public class MissileGuidanceSystem {
 public static int releases;public static void queueLaunchInertia(net.minecraft.world.entity.Entity e){}public static void register(net.minecraft.world.entity.Entity e,long ship){e.getPersistentData().putLong("target_ship",ship);}
 public static void releaseToBreadGps(net.minecraft.world.entity.Entity e){releases++;e.getPersistentData().remove("target_ship");}}''')
stub(P+'ActiveMissileIndex','public class ActiveMissileIndex {public static int removals;public static void remove(Object level,java.util.UUID id){removals++;}}')
stub(P+'airborne/AirbornePgBoard','public class AirbornePgBoard {public static void applyGps(Object...args){}}')
stub(P+'guidance/LaserSpotGuidance','public class LaserSpotGuidance {public static final String NBT_FROM_POD="laser";}')

TEST=r'''package com.yourname.radaraddon.crew;
import com.yourname.radaraddon.*;import com.yourname.radaraddon.crew.backend.*;import com.yourname.radaraddon.guidance.aam.*;import com.yourname.radaraddon.guidance.ir.*;import com.yourname.radaraddon.airborne.*;
import net.minecraft.server.level.*;import net.minecraft.core.*;import net.minecraft.world.phys.*;import net.minecraft.world.entity.projectile.*;import java.util.*;
public class CrewIrTest {
 static int checks;static void ok(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
 static ServerLevel l=new ServerLevel();static ServerPlayer op=new ServerPlayer(l);static BlockPos p=new BlockPos(5,2,3),q=new BlockPos(7,2,3);static CrewRackTarget rack=new CrewRackTarget(p);
 static void tick(int dt){for(int i=0;i<dt;i++){l.time++;CrewIrService.tick(new net.minecraftforge.event.TickEvent.LevelTickEvent(net.minecraftforge.event.TickEvent.Phase.END,l));}}
 static CrewIrStatePacket state(){return (CrewIrStatePacket)CrewNetwork.last;}
 static void reset(){CrewIrService.stop(new net.minecraftforge.event.server.ServerStoppedEvent());IrRackSeeker.clear();l.time=(l.time+10)&~1L;l.budget=true;l.friend=false;l.live=true;CrewGun.allowed=true;CrewGun.held=true;CrewGun.epoch=8;CrewGun.selected=p;CrewGun.operator=op;rack.kind=13;rack.loaded=true;rack.geometry=true;op.level=l;CrewGun.INTENTS.clear();}
 static void warm(){CrewIrService.toggle(op,1,8,rack);tick(2);ok(CrewIrService.ready(l,p),"two native observations capture");}
 static boolean fire(Projectile e,boolean accept){return CrewIrService.fire(l,p,op,()->CrewIrService.admit(l,p,e,()->accept));}
 public static void main(String[] args){
  op.seat=new CrewSeatEntity(p,1);var other=new ServerPlayer(l);other.seat=new CrewSeatEntity(q,2);var driver=new ServerPlayer(l);driver.seat=new CrewSeatEntity(q,0);
  reset();var heat=new IrHeatSource(IrHeatSource.SHIP,"ship:20",new Vec3(0,0,100),Vec3.ZERO,3);heat.shipId=20;IrSceneScan.heat=List.of(heat);
  for(int kind:new int[]{13,16,80,81,82})ok(CrewIrService.supports(kind),"IR physical family "+kind);
  for(int kind:new int[]{0,12,14,17,20,21,22,60,83,84})ok(!CrewIrService.supports(kind),"other seeker excluded "+kind);
  ok(!CrewIrService.ready(l,p)&&!fire(new Projectile(l),true),"search off rejects crew launch");
  CrewIrService.toggle(op,1,8,rack);ok(CrewIrService.enabled(l,p)&&!CrewIrService.ready(l,p)&&state().code()==IrCaptureRules.WARMUP,"first actual observation warms, never radar lock");
  ok(CrewNetwork.recipients.contains(op)&&CrewNetwork.recipients.contains(other)&&!CrewNetwork.recipients.contains(driver),"only gunner and commander see IR picture");
  CrewIrService.toggle(other,1,8,rack);ok(CrewIrService.enabled(l,p),"another idle operator cannot toggle owned head");
  tick(2);ok(CrewIrService.ready(l,p),"actual capture after second observation");ok(IrSceneScan.own==1&&IrSceneScan.entity.equals(op.getUUID())&&IrSceneScan.air,"own platform and air-only passed to native scan");
  var body=new Projectile(l);body.getPersistentData().putLong("target_ship",999);body.getPersistentData().putBoolean("radaraddon_gps_only",true);
  ok(CrewIrService.fire(l,p,op,()->CrewIrService.admit(l,p,body,()->{
   ok(IrSeekerFlight.hasCue(body,IrCue.ship(20,heat.pos))&&body.getPersistentData().getLong(IrSeekerFlight.NBT_CUE_SHIP)==20&&!body.getPersistentData().contains("target_ship")&&!body.getPersistentData().getBoolean("radaraddon_gps_only"),"hotspot exists before Join, old radar/GPS cleared");
   ok(body.owner==op&&body.getPersistentData().getLong(IrLaunchCueService.NBT_SHOT)>0,"real operator and logical shot before Join");
   var unrelated=new Projectile(l);PendingPgBind.onSpawned(unrelated);PendingPgBind.acceptAdded(unrelated);
   ok(!IrSeekerFlight.hasCue(unrelated,IrCue.ship(20,heat.pos))&&!unrelated.getPersistentData().contains(IrLaunchCueService.NBT_SHOT)&&PendingPgBind.spawned()==body,"another Join cannot borrow cue or replace exact receipt");
   ok(!CrewIrService.admit(l,p,new Projectile(l),()->true),"nested admission refused");return true;})),"native accepted exact object commits");
  ok(!PendingPgBind.active()&&!CrewIrService.ready(l,p)&&CrewIrService.enabled(l,p),"next identical rail starts fresh head, no inherited capture");
  ok(!fire(new Projectile(l),true),"next rail requires warmup");tick(2);ok(CrewIrService.ready(l,p),"next rail can reacquire");
  var foreign=new Projectile(new ServerLevel());ok(!fire(foreign,true),"cross-world body rejected");
  var wrong=new Projectile(l);wrong.kind=2;ok(!fire(wrong,true),"dual IR remains with native owner");wrong.kind=0;ok(!fire(wrong,true),"non-IR projectile cannot borrow cue");
  var optical=new Projectile(l);optical.optical=true;ok(!fire(optical,true),"optical contract preserved");
  ok(!CrewIrService.fire(l,p,op,()->CrewIrService.admit(l,q,new Projectile(l),()->true)),"wrong physical source refused");
  int removals=ActiveMissileIndex.removals;var rejected=new Projectile(l);ok(!fire(rejected,false)&&ActiveMissileIndex.removals==removals+1&&!PendingPgBind.active(),"Join rejection cleans enrollment and transaction");
  ok(!CrewIrService.fire(l,p,op,()->true),"accepting a request is not a real native shot");
  var rolledBack=new Projectile(l);ok(!CrewIrService.fire(l,p,op,()->{CrewIrService.admit(l,p,rolledBack,()->true);rolledBack.removed=true;return true;}),"removed body cannot commit");
  try{CrewIrService.fire(l,p,op,()->{throw new IllegalStateException("native fault");});throw new AssertionError("fault swallowed");}catch(IllegalStateException expected){}
  ok(!PendingPgBind.active()&&fire(new Projectile(l),true),"exception releases native scope");tick(2);
  CrewGun.held=false;ok(!fire(new Projectile(l),true),"no held operator no launch");CrewGun.held=true;
  PendingPgBind.begin(null,99);ok(!fire(new Projectile(l),true)&&PendingPgBind.active(),"other mission keeps transaction");PendingPgBind.end();
  l.budget=false;tick(6);ok(!CrewIrService.ready(l,p)&&!fire(new Projectile(l),true),"budget-starved stale capture never fires");
  tick(2);ok(state().code()==IrCaptureRules.STALE&&state().axis()==null&&state().signal()==0,"stale capture never remains green in HUD");
  reset();warm();l.time-=1;ok(!CrewIrService.ready(l,p)&&!fire(new Projectile(l),true),"backwards world time invalidates session");
  for(int boundary=0;boundary<6;boundary++){reset();warm();switch(boundary){case 0->CrewGun.epoch++;case 1->CrewGun.allowed=false;case 2->CrewGun.selected=q;case 3->rack.kind=16;case 4->rack.loaded=false;case 5->rack.block=new net.minecraft.world.level.block.Block();}
   ok(!CrewIrService.enabled(l,p)&&!fire(new Projectile(l),true),"changed authority/source "+boundary);tick(2);ok(!state().enabled(),"closed state published "+boundary);}
  reset();l.friend=true;CrewNetwork.packets.clear();CrewIrService.toggle(op,1,8,rack);tick(4);ok(!CrewIrService.ready(l,p)&&CrewNetwork.packets.stream().anyMatch(v->((CrewIrStatePacket)v).code()==IrCaptureRules.FRIEND),"native IFF preserves no-fire and publishes rejection");
  reset();IrSceneScan.heat=List.of();CrewGun.INTENTS.put(op.getUUID(),new CrewGunLast(new CrewGunIntent(true,-30,0,0,0,1),l.time,1));CrewIrService.toggle(op,1,8,rack);tick(4);
  ok(!CrewIrService.ready(l,p)&&state().code()==IrCaptureRules.NONE&&state().axis().x>0,"legal sight direction steers search but cannot manufacture heat");
  var direction=CrewGun.sensorDirection(op,1,8,p);ok(direction!=null&&Math.abs(direction.x-.5)<1e-9,"actual crew world sight direction");l.time+=21;ok(CrewGun.sensorDirection(op,1,8,p)==null,"stale intent cannot steer head");
  CrewGun.INTENTS.put(op.getUUID(),new CrewGunLast(new CrewGunIntent(true,Double.NaN,0,0,0,1),l.time,1));ok(CrewGun.sensorDirection(op,1,8,p)==null,"invalid angle rejected");
  reset();IrSceneScan.heat=List.of(heat);warm();CrewIrService.unload(new net.minecraftforge.event.level.LevelEvent.Unload(l));ok(!CrewIrService.enabled(l,p),"world unload drops crew head");
  CrewIrService.toggle(op,1,8,rack);ok(!CrewIrService.ready(l,p),"same world reload cannot revive old native key");
  var l2=new ServerLevel();l2.time=l.time;var op2=new ServerPlayer(l2);CrewIrService.toggle(op2,1,8,rack);ok(!CrewIrService.ready(l2,p),"same coordinate/vehicle in another dimension starts cold");
  reset();rack.geometry=false;CrewIrService.toggle(op,1,8,rack);ok(!CrewIrService.enabled(l,p),"missing transform cannot open IR head");
  reset();warm();rack.geometry=false;tick(2);ok(!CrewIrService.ready(l,p),"missing transform cannot keep capture");
  reset();warm();CrewIrService.toggle(op,1,8,rack);ok(!CrewIrService.enabled(l,p)&&!state().enabled(),"search switch closes head");
  for(int kind:new int[]{IrHeatSource.LIVING,IrHeatSource.FLARE}){
   reset();var thermal=new IrHeatSource(kind,"hot:"+kind,new Vec3(0,0,100),Vec3.ZERO,3);thermal.entity=UUID.randomUUID();IrSceneScan.heat=List.of(thermal);warm();var e=new Projectile(l);
   ok(fire(e,true)&&IrSeekerFlight.hasCue(e,IrCue.of(thermal))&&e.getPersistentData().getLong("target_ship")==0,"native non-ship hotspot handoff "+kind);
  }
  reset();var legacy=new Projectile(l);PendingPgBind.begin(null,20,991,IrCue.ship(20,heat.pos));PendingPgBind.onSpawned(legacy);PendingPgBind.acceptAdded(legacy);
  ok(PendingPgBind.committed()&&PendingPgBind.spawned()==legacy&&IrSeekerFlight.hasCue(legacy,IrCue.ship(20,heat.pos)),"original non-crew handoff remains available outside crew transaction");PendingPgBind.end();
  var packet=new CrewIrStatePacket(9,77,true,IrCaptureRules.CAPTURED,.75f,Vec3.ZERO,new Vec3(1,0,0));var buf=new net.minecraft.network.FriendlyByteBuf();CrewIrStatePacket.encode(packet,buf);var decoded=CrewIrStatePacket.decode(buf);
  ok(decoded.ship()==9&&decoded.epoch()==77&&decoded.signal()==.75f&&decoded.axis().x==1&&decoded.origin().lengthSqr()==0,"status codec preserves world origin");
  System.out.println("PASS "+checks+" crew IR session/native capture/admission checks; explicit scan, world, seat and flight boundaries");
 }
}'''

def main():
    names=['crew/CrewIrService','crew/CrewIrSession','crew/CrewWeaponSensorState','crew/CrewIrLaunchScope','crew/CrewIrStatePacket','crew/CrewOpticalFrame','crew/CrewGunIntent','crew/CrewGunLast',
           'fleet/FleetRackKinds','airborne/PendingPgBind','guidance/aam/IrCaptureKey','guidance/aam/IrCaptureRules','guidance/aam/IrCaptureDetail','guidance/aam/IrLaunchReceipt']
    names+=['guidance/ir/'+n for n in ['IrRackSeeker','IrRackJudge','IrRackView','IrRackSeekerState','IrSeekerState','IrSeekerStep','IrSeekerLogic','IrSeekerSpec','IrCue','IrHeatSource']]
    files={n:(SRC/(n+'.java')).read_text(encoding='utf-8') for n in names};files['crew/CrewIrTest']=TEST
    with tempfile.TemporaryDirectory(prefix='crew-ir-') as tmp:
        out=Path(tmp);paths=[]
        for path,body in {**S,**{P+n+'.java':v for n,v in files.items()}}.items():
            p=out/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');paths.append(str(p))
        r=subprocess.run(['javac','-encoding','UTF-8','-d',str(out/'classes'),*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        cmd=['java','-cp',str(out/'classes'),'com.yourname.radaraddon.crew.CrewIrTest']
        r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
        for old,new in [
            ('now>=v.tick&&now-v.tick<=IrRackSeeker.FRESH_TICKS','true'),
            ('||!s.mount.position().equals(source)',''),
            ('&&slot.kind()==s.kind',''),
            ('PendingPgBind.onSpawned(entity);',''),
            ('if(fired)spent(s,operator);',''),
            ('return scope==null||entity!=null&&entity==scope.prepared&&entity.level()==scope.session.level;','return true;'),
        ]:
            name='crew/CrewIrService';assert old in files[name];p=out/(P+name+'.java');p.write_text(files[name].replace(old,new,1),encoding='utf-8')
            r=subprocess.run(['javac','-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),str(p)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
            r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(old,r.stdout,r.stderr)
            print('KILLED',old);p.write_text(files[name],encoding='utf-8')
            r=subprocess.run(['javac','-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),str(p)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
    native=(SRC/'bread/cannon/RackNativeFire.java').read_text(encoding='utf-8');target=(SRC/'crew/backend/CrewRackTarget.java').read_text(encoding='utf-8')
    assert 'CrewIrService.admit(level,pos,entity,' in native and 'CrewArmLaunch.admit(level,pos,entity,()->level.addFreshEntity(entity))' in native
    assert 'if(ir())return CrewIrService.fire(level,original,operator,nativeFire);' in target
    for backend in ['CrewFixedRackBackend','CrewRackTurretBackend']:
        assert '.irReady()' in (SRC/('crew/backend/'+backend+'.java')).read_text(encoding='utf-8')
    print('PASS native admission and fixed/mounted source routing guards')

if __name__=='__main__':main()
