"""Actual crew ARM receiver, immutable NBT handoff and native measured-point binding.

MC NBT/BlockPos/Vec3 are real. Loaded worlds, seats, emitter index, native add,
track registration and physics are explicit boundaries; no game flight is claimed.
"""
from pathlib import Path
import os, subprocess, tempfile
from test_crew_ir import S as BASE, SRC, P
from test_crew_fixed_native import method, CP_FILE

keep=['net/minecraft/server/level/ServerPlayer.java','net/minecraft/world/level/block/Block.java',
      'net/minecraft/world/level/block/state/BlockState.java','net/minecraftforge/event/TickEvent.java',
      'net/minecraftforge/event/level/LevelEvent.java','net/minecraftforge/event/server/ServerStoppedEvent.java',
      'net/minecraftforge/eventbus/api/SubscribeEvent.java','net/minecraftforge/fml/common/Mod.java',
      'net/minecraftforge/network/PacketDistributor.java',P+'vs2/VsPhysics.java',P+'crew/CrewSeatEntity.java',
      P+'crew/CrewSeatAssign.java',P+'crew/CrewNetwork.java']
S={k:v for k,v in BASE.items() if k in keep}
def stub(n,b):S[n+'.java']='package '+n.rsplit('/',1)[0].replace('/','.')+';\n'+b
# NbtUtils also verifies the stubbed BlockState hierarchy; isolate its UUID-only boundary here.
# The no-stub CrewArmDataTest separately exercises actual NbtUtils and CompoundTag serialization.
stub('net/minecraft/nbt/NbtUtils','''public class NbtUtils {
 public static IntArrayTag createUUID(java.util.UUID u){return new IntArrayTag(new int[]{(int)(u.getMostSignificantBits()>>32),(int)u.getMostSignificantBits(),(int)(u.getLeastSignificantBits()>>32),(int)u.getLeastSignificantBits()});}
 public static java.util.UUID loadUUID(Tag t){int[] a=((IntArrayTag)t).getAsIntArray();if(a.length!=4)throw new IllegalArgumentException();return new java.util.UUID(((long)a[0]<<32)|(a[1]&0xffffffffL),((long)a[2]<<32)|(a[3]&0xffffffffL));}}''')
stub('net/minecraft/server/level/ServerLevel','''public class ServerLevel {
 public long time=100,ship=1;public boolean live=true;public String dim="minecraft:overworld";
 public final java.util.Set<net.minecraft.core.BlockPos> unloaded=new java.util.HashSet<>();
 public boolean isLoaded(net.minecraft.core.BlockPos p){return !unloaded.contains(p);}
 public record Dim(String location){}public Dim dimension(){return new Dim(dim);}public java.util.Random getRandom(){return new java.util.Random(123);}
 public final java.util.Map<java.util.UUID,ServerPlayer> players=new java.util.HashMap<>();
 public long getGameTime(){return time;}public ServerLevel getServer(){return this;}public ServerLevel getPlayerList(){return this;}public ServerPlayer getPlayer(java.util.UUID id){return players.get(id);}
 public java.util.Collection<ServerPlayer> players(){return players.values();}}''')
stub('net/minecraft/world/entity/Entity','''public class Entity {
 public final net.minecraft.server.level.ServerLevel level;public boolean removed,optical,arm=true;public java.util.UUID uuid=java.util.UUID.randomUUID();
 public net.minecraft.world.phys.Vec3 pos=net.minecraft.world.phys.Vec3.ZERO;public long target;
 private final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();
 public Entity(net.minecraft.server.level.ServerLevel l){level=l;}public net.minecraft.server.level.ServerLevel level(){return level;}public boolean isRemoved(){return removed;}
 public void discard(){removed=true;}public net.minecraft.world.phys.Vec3 position(){return pos;}
 public java.util.UUID getUUID(){return uuid;}public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}}''')
stub(P+'crew/CrewGun','''public class CrewGun {
 public static net.minecraft.server.level.ServerPlayer operator;public static boolean allowed=true,held=true;public static long epoch=8;public static net.minecraft.core.BlockPos selected;
 public static boolean opticalAccess(net.minecraft.server.level.ServerPlayer p,long v,long e,net.minecraft.core.BlockPos source){return p!=null&&allowed&&e==epoch&&source.equals(selected)&&p.serverLevel().ship==v;}
 public static boolean seekerAccess(net.minecraft.server.level.ServerPlayer p,long v,long e,net.minecraft.core.BlockPos source){return opticalAccess(p,v,e,source);}
 public static boolean primarySensor(net.minecraft.server.level.ServerLevel l,long v,long e,net.minecraft.core.BlockPos source){return true;}
 public static net.minecraft.server.level.ServerPlayer mountOperator(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return held?operator:null;}
 public static boolean crewHolds(Object l,Object p){return held;}public static void weaponToolsChanged(long s){}
 public static void armAction(net.minecraft.server.level.ServerPlayer p,CrewArmActionPacket r){}
}''')
stub(P+'crew/backend/CrewRackTarget','''public class CrewRackTarget {
 public final net.minecraft.core.BlockPos pos;public boolean loaded=true,geometry=true;public byte kind=15;
 public net.minecraft.world.level.block.Block block=new net.minecraft.world.level.block.Block();
 public CrewRackTarget(net.minecraft.core.BlockPos p){pos=p;}public net.minecraft.core.BlockPos position(){return pos;}
 public net.minecraft.world.level.block.state.BlockState state(){return loaded?new net.minecraft.world.level.block.state.BlockState(block):null;}
 public record Slot(byte kind,boolean loaded,int count){}public Slot opticalSlot(){return new Slot(kind,loaded,loaded?1:0);}
 public boolean arm(){return loaded&&com.yourname.radaraddon.crew.CrewArmService.supports(kind);}
 public com.yourname.radaraddon.crew.CrewOpticalFrame seekerFrame(){return geometry?new com.yourname.radaraddon.crew.CrewOpticalFrame(net.minecraft.world.phys.Vec3.ZERO,new net.minecraft.world.phys.Vec3(0,0,1),new net.minecraft.world.phys.Vec3(0,1,0)):null;}}''')
stub(P+'guidance/RadiatingEmitterIndex','''public class RadiatingEmitterIndex {
 public static final java.util.Map<net.minecraft.server.level.ServerLevel,java.util.Map<net.minecraft.core.BlockPos,RadiatingEmitterEntry>> index=new java.util.IdentityHashMap<>();
 public static final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.phys.Vec3> positions=new java.util.HashMap<>();public static int reads;
 public static java.util.Map<net.minecraft.core.BlockPos,RadiatingEmitterEntry> all(net.minecraft.server.level.ServerLevel l){return index.computeIfAbsent(l,k->new java.util.HashMap<>());}
 public static net.minecraft.world.phys.Vec3 worldPos(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){reads++;return positions.get(p);}}''')
stub(P+'guidance/EmitterWatch','''public class EmitterWatch {public static final int MEMORY_TICKS=100;
 public static final java.util.Set<net.minecraft.core.BlockPos> silent=new java.util.HashSet<>();public static boolean isRadiating(Object l,net.minecraft.core.BlockPos p){return !silent.contains(p);}}''')
stub(P+'guidance/ArmPilotLock','public class ArmPilotLock {public static final double FOV_DEG=30,RANGE=3000,GIMBAL_DEG=45;public static final int NONE=0,LOCKED=1,MEMORY=2;}')
stub(P+'AntiRadiationHelper','''public class AntiRadiationHelper {
 public static boolean isArmCapable(net.minecraft.world.entity.Entity e){return e.arm;}
 public static void tagMissile(net.minecraft.world.entity.Entity e,net.minecraft.core.BlockPos p){e.getPersistentData().putLong("Emitter",p.asLong());}}''')
stub(P+'BreadMissileVsSafety','''public class BreadMissileVsSafety {public static void rememberLaunchContext(Object e){}
 public static boolean isSameAsLaunchShip(net.minecraft.world.entity.Entity e,long ship){return ship==e.level().ship;}}''')
stub(P+'MissileGuidanceSystem','''public class MissileGuidanceSystem {
 public static void releaseToBreadGps(net.minecraft.world.entity.Entity e){e.target=0;e.getPersistentData().remove("target_ship");}
 public static void register(net.minecraft.world.entity.Entity e,long ship){e.target=ship;}}''')
stub(P+'ActiveMissileIndex','public class ActiveMissileIndex {public static int removals;public static void remove(Object l,Object id){removals++;}}')
stub(P+'VirtualTargetRegistry','''public class VirtualTargetRegistry {public static net.minecraft.world.phys.Vec3 point;public static int creates;
 public static long createVirtualTarget(Object l,Object p,net.minecraft.world.phys.Vec3 v){point=v;creates++;return 10000+creates;}}''')
stub(P+'guidance/WeaponAssignment','''public class WeaponAssignment {public static boolean refuse;public static long assign(Object l,Object e,WeaponLockHit hit){return refuse?0:hit.shipId();}}''')
stub(P+'guidance/GuidanceContract','''public class GuidanceContract {
 public static GuidanceContractSpec fromGuidanceMode(long t,long s,Object m,boolean arm,Object e,boolean laser){return null;}
 public static void applyToEntity(Object e,Object s){}}''')
stub(P+'airborne/PendingPgBind','public class PendingPgBind {public static boolean active;public static boolean active(){return active;}}')
stub(P+'eo/OpticalWeaponService','public class OpticalWeaponService {public static boolean owns(net.minecraft.world.entity.Entity e){return e.optical;}}')

# Actual methods from ArmSeeker; unrelated legacy target search is outside this bridge test.
native=(SRC/'guidance/ArmSeeker.java').read_text(encoding='utf-8')
constants=native[native.index('    public static final double CUED_RANGE'):native.index('    private ArmSeeker()')]
keys=['public static void storeSeekDir(Entity missile, Vec3', 'public static boolean lockMeasured(', 'private static boolean bindEmitter(',
      'public static Vec3 perceivedAim(', 'private static Vec3 measuredAim(', 'public static Vec3 lastFix(', 'private static Vec3 lastFix(',
      'private static void stepError(', 'static double errDeg(', 'private static double clampErr(']
# Signature is checked, not copied into a fake implementation.
methods='\n'.join(method(native,k) for k in keys)
stub(P+'guidance/ArmSeeker','''import com.yourname.radaraddon.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;
 import net.minecraft.core.BlockPos;import net.minecraft.nbt.CompoundTag;import net.minecraft.world.phys.Vec3;
 public class ArmSeeker {'''+constants+methods+'}')

TEST='''package com.yourname.radaraddon.crew;
import com.yourname.radaraddon.*;import com.yourname.radaraddon.guidance.*;import com.yourname.radaraddon.crew.backend.*;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.*;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;import java.util.*;
public class CrewArmTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static ServerLevel l;static ServerPlayer op;static CrewRackTarget rack;static BlockPos source=new BlockPos(2,3,4),emitter=new BlockPos(5,6,7),other=new BlockPos(8,9,10);
 static void reset(){CrewArmService.stop(null);l=new ServerLevel();op=new ServerPlayer(l);op.seat=new CrewSeatEntity(source,1);rack=new CrewRackTarget(source);
  CrewGun.operator=op;CrewGun.allowed=true;CrewGun.held=true;CrewGun.epoch=8;CrewGun.selected=source;RadiatingEmitterIndex.index.clear();RadiatingEmitterIndex.positions.clear();EmitterWatch.silent.clear();
  put(emitter,2,new Vec3(0,0,100));CrewArmService.action(op,1,8,rack,CrewArmActionPacket.CYCLE,false);}
 static void put(BlockPos p,long ship,Vec3 v){RadiatingEmitterIndex.all(l).put(p,new RadiatingEmitterEntry(p,ship,RadiatingEmitterKind.SEARCH,p));RadiatingEmitterIndex.positions.put(p,v);}
 static void observe(){CrewArmService.observe(CrewArmService.get(l,source));}
 static Entity body(){return new Entity(l);}static boolean fire(Entity e,boolean accept){return CrewArmLaunch.fire(l,source,op,()->CrewArmLaunch.admit(l,source,e,()->{
  ok(CrewArmLaunch.admitting(e)&&!CrewArmLaunch.admitting(body()),"Join suppression is exact object");return accept;}));}
 public static void main(String[]args){
  for(int k:new int[]{15,75,76,77})ok(CrewArmService.supports(k),"actual ARM rack family "+k);
  for(int k:new int[]{13,16,12,14,5,9,80,81,82})ok(!CrewArmService.supports(k),"other family cannot borrow ARM "+k);
  reset();ok(CrewArmService.ready(l,source),"real observed emitter selectable");var s=CrewArmService.get(l,source);ok(s.head.state(l.time)==1,"radiating lock");
  var e=body();e.getPersistentData().putLong("target_ship",99);e.getPersistentData().putBoolean("坐标模式",true);ok(fire(e,true)&&e.target==2,"exact factory body receives selected target");
  ok(!e.getPersistentData().getBoolean("坐标模式")&&!e.getPersistentData().contains(CrewArmCue.KEY)&&ArmSeeker.lastFix(e)!=null,"native measured fix and consumed intent, no old GPS");
  ok(!CrewArmLaunch.admitting(e),"Join suppression released");
  reset();var head=CrewArmService.get(l,source).head;put(other,3,new Vec3(10,0,100));observe();head.cycle();ok(head.selected().emitter().equals(other),"next emitter selection");
  head.cycle();ok(head.selected().emitter().equals(emitter),"cycle wraps");
  int reads=RadiatingEmitterIndex.reads;EmitterWatch.silent.add(emitter);RadiatingEmitterIndex.positions.put(emitter,new Vec3(500,0,100));l.time+=10;observe();
  ok(head.state(l.time)==2&&head.selected().point().x==0,"silent moving emitter keeps last point");ok(RadiatingEmitterIndex.reads==reads+1,"only other active source queried");
  var memory=body();ok(fire(memory,true)&&memory.getPersistentData().getInt("radaraddon_arm_memory")==10,"native memory starts with elapsed silence");
  ok(memory.getPersistentData().getBoolean(ArmSeeker.NBT_FROZEN)&&ArmSeeker.lastFix(memory).distanceTo(new Vec3(0,0,100))<10,"native angular error applied to old point");
  reads=RadiatingEmitterIndex.reads;Vec3 fix=ArmSeeker.lastFix(memory);ok(ArmSeeker.perceivedAim(l,memory,emitter).equals(fix)&&RadiatingEmitterIndex.reads==reads,"native silent perceived aim never rereads moved position");
  l.time+=91;observe();ok(head.selected()==null&&!head.ready(l.time)&&!fire(body(),true),"memory expires without renewing at launch");
  reset();s=CrewArmService.get(l,source);l.unloaded.add(emitter);reads=RadiatingEmitterIndex.reads;l.time++;observe();ok(s.head.state(l.time)==2&&reads==RadiatingEmitterIndex.reads,"unloaded emitter is not a fresh observation");
  reset();var rf=new BlockPos(77,0,0);RadiatingEmitterIndex.all(l).put(emitter,new RadiatingEmitterEntry(emitter,2,RadiatingEmitterKind.SEARCH,rf));l.unloaded.add(rf);reads=RadiatingEmitterIndex.reads;
  CrewArmService.action(op,1,8,rack,CrewArmActionPacket.CLEAR,false);CrewArmService.action(op,1,8,rack,CrewArmActionPacket.CYCLE,false);ok(!CrewArmService.ready(l,source)&&reads==RadiatingEmitterIndex.reads,"unloaded RF aperture not measured despite loaded console");
  reset();put(emitter,1,new Vec3(0,0,100));CrewArmService.action(op,1,8,rack,CrewArmActionPacket.CLEAR,false);CrewArmService.action(op,1,8,rack,CrewArmActionPacket.CYCLE,false);ok(!CrewArmService.ready(l,source),"own platform excluded");
  reset();put(emitter,2,new Vec3(150,0,100));observe();ok(!CrewArmService.ready(l,source),"selected source outside 45 degree gimbal loses lock");
  reset();CrewArmService.action(op,1,8,rack,CrewArmActionPacket.CLEAR,false);put(emitter,2,new Vec3(70,0,100));CrewArmService.action(op,1,8,rack,CrewArmActionPacket.CYCLE,false);ok(!CrewArmService.ready(l,source),"30 degree search does not acquire gimbal-only source");
  reset();put(emitter,3,new Vec3(0,0,100));observe();ok(!CrewArmService.ready(l,source),"replacement emitter identity cannot inherit lock");
  reset();for(int i=0;i<24;i++)put(new BlockPos(40+i,0,0),10+i,new Vec3(i,0,200));observe();ok(CrewArmService.get(l,source).head.visible().size()==25,"display limit does not cap selectable sources");
  CrewArmService.action(op,1,8,rack,CrewArmActionPacket.QUERY,true);ok(((CrewArmStatePacket)CrewNetwork.last).contacts().size()==8,"wire picture bounded to eight bearings");
  reset();var queued=body();ok(CrewArmLaunch.fire(l,source,op,()->CrewArmLaunch.prepare(l,source,queued)),"native delayed request accepts frozen intent");
  var saved=queued.getPersistentData().copy();var restored=body();restored.uuid=queued.uuid;restored.getPersistentData().merge(saved);
  put(other,3,new Vec3(10,0,100));CrewArmService.action(op,1,8,rack,CrewArmActionPacket.CYCLE,false);l.time+=20;
  ok(CrewArmLaunch.admit(l,source,restored,()->true)&&restored.target==2,"actual restored pending UUID keeps original target after selection changes");
  for(int b=0;b<6;b++){reset();var pending=body();CrewArmLaunch.fire(l,source,op,()->CrewArmLaunch.prepare(l,source,pending));
   switch(b){case 0->pending.uuid=UUID.randomUUID();case 1->l.dim="minecraft:the_nether";case 2->l.time+=101;case 3->l.time--;case 4->pending.arm=false;case 5->pending.optical=true;}
   ok(!CrewArmLaunch.admit(l,source,pending,()->{throw new AssertionError("invalid admitted");}),"pending UUID/dimension/age/type/ownership gate "+b);}
  reset();var replaced=body();CrewArmLaunch.fire(l,source,op,()->CrewArmLaunch.prepare(l,source,replaced));put(emitter,9,new Vec3(0,0,100));ok(!CrewArmLaunch.admit(l,source,replaced,()->true),"pending target replacement cannot inherit original identity");
  reset();var wrong=body();ok(!CrewArmLaunch.fire(l,source,op,()->CrewArmLaunch.admit(l,other,wrong,()->true)),"wrong physical source cannot borrow intent");
  reset();var first=body();ok(CrewArmLaunch.fire(l,source,op,()->{ok(CrewArmLaunch.prepare(l,source,first),"first factory capture");ok(!CrewArmLaunch.prepare(l,source,body()),"second nearby factory cannot borrow capture");return CrewArmLaunch.admit(l,source,first,()->true);}),"single exact factory accepted");
  reset();var rejected=body();int removals=ActiveMissileIndex.removals;ok(!fire(rejected,false)&&rejected.removed&&rejected.target==0&&ActiveMissileIndex.removals==removals+1,"native add reject leaves no live missile/tracker");
  reset();var ex=body();try{CrewArmLaunch.fire(l,source,op,()->CrewArmLaunch.admit(l,source,ex,()->{throw new IllegalStateException();}));throw new AssertionError("swallowed");}catch(IllegalStateException expected){}
  ok(!CrewArmLaunch.admitting(ex)&&ex.removed&&fire(body(),true),"exception releases both scopes");
  reset();e=body();ok(CrewArmLaunch.admit(l,source,e,()->true)&&e.target==0,"noncrew native launch unchanged");
  reset();put(emitter,0,new Vec3(0,0,100));CrewArmService.action(op,1,8,rack,CrewArmActionPacket.CYCLE,false);e=body();ok(fire(e,true)&&e.target>=10000&&VirtualTargetRegistry.point.z==100,"ground emitter uses original virtual target path");
  reset();s=CrewArmService.get(l,source);l.time--;ok(!CrewArmService.ready(l,source),"backwards clock invalidates session");
  for(int b=0;b<7;b++){reset();switch(b){case 0->CrewGun.epoch++;case 1->CrewGun.allowed=false;case 2->CrewGun.selected=other;case 3->rack.kind=75;case 4->rack.loaded=false;case 5->rack.block=new net.minecraft.world.level.block.Block();case 6->l.live=false;}
   ok(!CrewArmService.ready(l,source)&&!fire(body(),true),"source/authority lifecycle "+b);}
  reset();rack.geometry=false;observe();ok(!CrewArmService.ready(l,source),"missing transform cannot preserve lock");
  reset();CrewArmService.unload(new net.minecraftforge.event.level.LevelEvent.Unload(l));ok(!CrewArmService.ready(l,source),"world unload removes session");
  reset();var l2=new ServerLevel();ok(!CrewArmService.ready(l2,source),"same address in another world has no lock");
  reset();CrewGun.held=false;ok(!fire(body(),true),"operator must hold physical source");CrewGun.held=true;com.yourname.radaraddon.airborne.PendingPgBind.active=true;ok(!fire(body(),true),"cannot nest another launch mission");com.yourname.radaraddon.airborne.PendingPgBind.active=false;
  ok(!CrewArmLaunch.inEnvelope(Vec3.ZERO,new Vec3(0,0,1),new Vec3(0,0,3001)),"native launch range enforced");
  var cue=new CrewArmCue("a",source,1,UUID.randomUUID(),new CrewArmContact(emitter,emitter,2,0,new Vec3(0,0,100)),100,new Vec3(0,0,1));var n=cue.save();ok(CrewArmCue.read(n).equals(cue),"actual NBT cue roundtrip");n.remove("Rf");ok(CrewArmCue.read(n)==null,"missing origin identity rejects corrupt request");n=cue.save();n.putDouble("X",Double.NaN);ok(CrewArmCue.read(n)==null,"nonfinite point rejected");
  System.out.println("PASS "+checks+" crew ARM receiver/native measured handoff checks; world, seats, add and flight are explicit boundaries");
 }
}'''

def main():
 names=['crew/'+n for n in ['CrewWeaponSensorState','CrewArmService','CrewArmHead','CrewArmContact','CrewArmSession','CrewArmCue','CrewArmLaunch','CrewArmLaunchScope','CrewArmBearing','CrewArmStatePacket','CrewArmActionPacket','CrewOpticalFrame']]
 names+=['fleet/FleetRackKinds','guidance/RadiatingEmitterEntry','guidance/RadiatingEmitterKind']
 files={P+n+'.java':(SRC/(n+'.java')).read_text(encoding='utf-8') for n in names};files[P+'crew/CrewArmTest.java']=TEST
 cp=CP_FILE.read_text(encoding='utf-8').strip()
 with tempfile.TemporaryDirectory(prefix='crew-arm-') as tmp:
  work=Path(tmp);paths=[]
  for name,body in {**S,**files}.items():
   p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');paths.append(str(p))
  def compile(paths):
   r=subprocess.run(['javac','-encoding','UTF-8','-cp',str(work/'classes')+os.pathsep+cp,'-d',str(work/'classes'),*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
  compile(paths);cmd=['java','-cp',str(work/'classes')+os.pathsep+cp,'com.yourname.radaraddon.crew.CrewArmTest']
  r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
  for name,old,new in [
   ('crew/CrewArmService','||!level.isLoaded(e.rf())',''),
   ('crew/CrewArmHead','now-seenAt>EmitterWatch.MEMORY_TICKS','false'),
   ('crew/CrewArmHead','!selected.same(current)||',''),
   ('crew/CrewArmCue','&&this.body.equals(body)',''),
   ('crew/CrewArmLaunch','||!scope.source.equals(source)',''),
   ('crew/CrewArmLaunch','if(!measured.same(identity))return false;',''),
  ]:
   key=P+name+'.java';original=files[key];assert old in original;p=work/key;p.write_text(original.replace(old,new,1),encoding='utf-8');compile([str(p)])
   r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(name,old,r.stdout,r.stderr)
   print('KILLED',name,old);p.write_text(original,encoding='utf-8');compile([str(p)])
 for path in ['MissileGuidanceSystem.java','ServerEvents.java']:
  join=method((SRC/path).read_text(encoding='utf-8'),'public static void onEntityJoin(')
  assert 'CrewArmLaunch.admitting(entity)) return;' in join
  gate=join.index('CrewArmLaunch.admitting(entity)) return;')
  if path=='ServerEvents.java':assert join.index('ActiveMissileIndex.put(')<gate<join.index('WeaponAssignment.assignFromRadarNear(')
  else:assert join.index('queueLaunchInertia(')<gate<join.index('PendingPgBind.onSpawned(')
 fleet=(SRC/'fleet/FleetLauncherBlockEntity.java').read_text(encoding='utf-8')
 request=method(fleet,'private boolean requestNative(')
 assert request.index('CrewArmLaunch.prepare(')<request.index('arrow.save(pending)')
 spawn=method((SRC/'fleet/FleetLaunch.java').read_text(encoding='utf-8'),'public static boolean spawn(')
 # There are earlier mine/rocket add branches; the ARM branch must prepare before snapshotting its old ship.
 assert spawn.index('CrewArmLaunch.prepare(')<spawn.index('long ship=')
 print('PASS native measured-point methods and both Join/source/serialization integration guards; no runtime flight claimed')

if __name__=='__main__':main()
