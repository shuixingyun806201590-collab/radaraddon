"""Execute unchanged native request/advance/cancel methods with explicit MC/VS/spawn boundary fixtures.
This checks transactions and original delays, NOT real world geometry, seekers, graphics or Forge lifecycle.
"""
from pathlib import Path
import subprocess,tempfile
from test_fleet_flight import STUBS as FLIGHT

ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java/com/yourname/radaraddon'
P='com/yourname/radaraddon/'
source=(SRC/'fleet/FleetLauncherBlockEntity.java').read_text(encoding='utf-8')
def method(signature):
    start=source.index(signature);brace=source.index('{',start);depth=1;end=brace+1
    while depth:
        depth+=(source[end]=='{')-(source[end]=='}');end+=1
    return source[start:end]

S={k:v for k,v in FLIGHT.items() if any(n in k for n in ('Vec3.java','Kh38Mount.java','FleetCruisemissileEntity.java','S25RocketEntity.java','SpikeTvguidedEntity.java','Nullable.java','TaovHeBlast.java'))}
def stub(path,body):
    pkg,name=path.rsplit('/',1);S[path+'.java']='package '+pkg.replace('/','.')+'; '+body
S['net/minecraft/world/phys/Vec3.java']=S['net/minecraft/world/phys/Vec3.java'].replace(' public Vec3 add(double', ''' public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.x()+.5,p.y()+.5,p.z()+.5);} public static Vec3 atLowerCornerOf(net.minecraft.core.BlockPos p){return new Vec3(p.x(),p.y(),p.z());}public Vec3 subtract(double x,double y,double z){return add(-x,-y,-z);} public Vec3 add(double''')
stub('net/minecraft/core/BlockPos','public record BlockPos(int x,int y,int z){public static final BlockPos ZERO=new BlockPos(0,0,0);public BlockPos offset(BlockPos p){return new BlockPos(x+p.x,y+p.y,z+p.z);}}')
stub('net/minecraft/core/Direction','public enum Direction{NORTH,SOUTH,EAST,WEST;public BlockPos getNormal(){return new BlockPos(0,0,-1);}}')
stub('net/minecraft/nbt/CompoundTag','''public class CompoundTag {
 public java.util.Map<String,Object> values=new java.util.HashMap<>();public net.minecraft.world.entity.Entity entity;
 public CompoundTag getCompound(String k){return values.get(k) instanceof CompoundTag n?n:new CompoundTag();}
 public long getLong(String k){return values.get(k) instanceof Number n?n.longValue():0;}
 public double getDouble(String k){return values.get(k) instanceof Number n?n.doubleValue():0;}
 public boolean getBoolean(String k){return Boolean.TRUE.equals(values.get(k));}
 public boolean hasUUID(String k){return values.get(k) instanceof java.util.UUID;}
 public java.util.UUID getUUID(String k){return (java.util.UUID)values.get(k);}
 public void putLong(String k,long v){values.put(k,v);}public void putDouble(String k,double v){values.put(k,v);}
 public void putBoolean(String k,boolean v){values.put(k,v);}public void putFloat(String k,float v){values.put(k,v);}
}''')
stub('net/minecraft/world/entity/Entity','public class Entity{public net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}}')
stub('net/minecraft/world/entity/projectile/Projectile','''public class Projectile extends net.minecraft.world.entity.Entity {
 public net.minecraft.world.entity.Entity owner;public void setOwner(net.minecraft.world.entity.Entity e){owner=e;}
 public boolean save(net.minecraft.nbt.CompoundTag tag){tag.entity=this;tag.values.put("ForgeData",data);return true;}
}''')
stub('net/minecraft/world/entity/EntityType','public class EntityType{public static Entity loadEntityRecursive(net.minecraft.nbt.CompoundTag n,net.minecraft.server.level.ServerLevel l,java.util.function.Function<Entity,Entity> f){return l.load?n.entity:null;}}')
stub('net/minecraft/world/level/Level','''public class Level {public long tick=100;public long getGameTime(){return tick;}
 public boolean setBlock(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,int flags){return true;}}''')
stub('net/minecraft/server/level/ServerPlayer','public class ServerPlayer extends net.minecraft.world.entity.Entity{}')
stub('net/minecraft/server/level/ServerLevel','''public class ServerLevel extends net.minecraft.world.level.Level {
 public boolean live=true,admit=true,create=true,load=true,caps=true,campaign=false,authorized=true,ir=true,threat=true,point=true;
 public int spawned,attempts;public net.minecraft.world.entity.projectile.Projectile last;
 public ServerPlayer player=new ServerPlayer();public ServerPlayer getPlayerByUUID(java.util.UUID u){return player;}
}''')
stub('net/minecraft/world/level/block/state/BlockState','public class BlockState {public Object block=new com.yourname.radaraddon.fleet.FleetLauncherBlock();public Object getBlock(){return block;}public net.minecraft.core.Direction getValue(Object key){return net.minecraft.core.Direction.NORTH;}}')
stub('net/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate','public class StructureTemplate{public record StructureBlockInfo(net.minecraft.core.BlockPos pos,net.minecraft.world.level.block.state.BlockState state,net.minecraft.nbt.CompoundTag nbt){}}')
stub('com/simibubi/create/content/contraptions/AbstractContraptionEntity','''public class AbstractContraptionEntity {
 public net.minecraft.world.level.Level level;public AbstractContraptionEntity(net.minecraft.world.level.Level l){level=l;}
 public Contraption c;public boolean removed;public boolean isRemoved(){return removed;}
 public net.minecraft.world.phys.Vec3 toGlobalVector(net.minecraft.world.phys.Vec3 p,float t){return p.add(100,0,0);}
 public void setBlock(net.minecraft.core.BlockPos p,Object info){}public Contraption getContraption(){return c;}public net.minecraft.world.level.Level level(){return level;}
}''')
stub('com/simibubi/create/content/contraptions/Contraption','''public class Contraption {
 public AbstractContraptionEntity entity;public net.minecraft.core.BlockPos anchor=net.minecraft.core.BlockPos.ZERO;
 public java.util.Map<net.minecraft.core.BlockPos,Object> presentBlockEntities=new java.util.HashMap<>();
 public java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo> blocks=new java.util.HashMap<>();
 public java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo> getBlocks(){return blocks;}
}''')
stub('com/simibubi/create/content/contraptions/behaviour/MovementContext','''public class MovementContext {
 public com.simibubi.create.content.contraptions.Contraption contraption;public net.minecraft.core.BlockPos localPos=net.minecraft.core.BlockPos.ZERO;
 public net.minecraft.nbt.CompoundTag blockEntityData;
}''')
stub('com/simibubi/create/content/contraptions/behaviour/MovementBehaviour','''public interface MovementBehaviour {
 default boolean renderAsNormalBlockEntity(){return false;}default boolean mustTickWhileDisabled(){return false;}
 default void tick(MovementContext c){}default void writeExtraData(MovementContext c){}
}''')
stub(P+'crew/CrewGun','''public class CrewGun {
 public static boolean held=true;public static net.minecraft.server.level.ServerPlayer operator;
 public static boolean crewOwnsMount(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return held;}
 public static net.minecraft.server.level.ServerPlayer mountOperator(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return operator;}
}''')
stub(P+'vs2/VsPhysics','''public class VsPhysics {
 public static boolean isLiveLevel(Object l){return l instanceof net.minecraft.server.level.ServerLevel s&&s.live;}
 public static Object shipAt(Object l,Object p){return l;}
 public static net.minecraft.world.phys.Vec3 pointToWorld(Object s,net.minecraft.world.phys.Vec3 p,boolean b){return ((net.minecraft.server.level.ServerLevel)s).point?p.add(200,0,0):null;}
}''')
stub(P+'vs2/VS2ReflectionHelper','public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(Object l){return VsPhysics.isLiveLevel(l);}}')
stub(P+'cannon/CannonScopeAttachments','public class CannonScopeAttachments{public static net.minecraft.world.phys.Vec3 ensureWorldCoords(Object l,Object p,net.minecraft.world.phys.Vec3 v){return v;}}')
stub(P+'campaign/CampaignBases','''public class CampaignBases {
 public static Object at(net.minecraft.server.level.ServerLevel l,Object p){return l.campaign?l:null;}
 public static boolean authorized(net.minecraft.server.level.ServerLevel l,Object n){return l.authorized;}
}''')
stub(P+'eo/OpticalWeaponService','''public class OpticalWeaponService {
 public static void committedSpawn(Object l,Object p,Object e){}
 public static boolean canLaunchInfrared(net.minecraft.server.level.ServerLevel l,Object p){return l.ir;}
 public static boolean owns(Object e){return false;}public static void bindBeforeSpawn(Object e,Object p){}
}''')
stub(P+'airborne/PendingPgBind','public class PendingPgBind {public static long peekShipId(){return 0;}public static net.minecraft.world.phys.Vec3 peekAim(){return null;}}')
stub(P+'crew/CrewRadarLaunch','''public class CrewRadarLaunch {
 public static boolean cue=true,live=true;
 public static boolean stamp(Object l,Object a,Object op,Object pos,Object r){return op==null||cue;}
 public static boolean valid(Object l,Object n){return live;}
}''')
stub(P+'crew/CrewOpticalStations','''public class CrewOpticalStations {public static boolean launched(Object l,Object p,Object e){return false;}}''')
stub(P+'antimissile/AmLaunch','public class AmLaunch {public static net.minecraft.world.entity.Entity lockFor(net.minecraft.server.level.ServerLevel l,Object p,Object v,Object e){return l.threat?l.player:null;}}')
stub(P+'aps/ApsInterceptorGuidance','public class ApsInterceptorGuidance{public static void tagLock(Object a,Object b){}}')
stub(P+'fleet/FleetLauncherBlock','public class FleetLauncherBlock{public static final Object FACING=new Object();}')
stub(P+'crew/CrewArmLaunch','public class CrewArmLaunch {public static boolean allowed=true;public static boolean prepare(Object l,Object p,Object e){return allowed;}}')
stub(P+'fleet/FleetArmGuidance','public class FleetArmGuidance{public static void prepare(Object e){}}')
stub(P+'bread/cannon/CrewRackGps','public class CrewRackGps{public static boolean prepare(Object l,Object p,Object e){return true;}}')
stub(P+'fleet/SamRadarScope','public class SamRadarScope{public static void bind(Object e){}}')
stub(P+'fleet/SamRadarLink','public class SamRadarLink{public static void spawned(Object l,Object e,Object p){}}')
stub(P+'fleet/FleetFlight','public class FleetFlight{public static void course(Object a,Object d){}}')
stub(P+'fleet/FleetLaunchGeometry','''public class FleetLaunchGeometry {
 public static net.minecraft.world.phys.Vec3 offset(Object k,int cell){return net.minecraft.world.phys.Vec3.ZERO;}
 public static net.minecraft.world.phys.Vec3 rotate(net.minecraft.world.phys.Vec3 p,Object f){return p;}
}''')
stub(P+'fleet/SamCatalog','''public class SamCatalog {
 public static SamCatalog get(Object k){return new SamCatalog();}
 public net.minecraft.world.phys.Vec3 nozzle(int cell,int age){return net.minecraft.world.phys.Vec3.ZERO;}
 public net.minecraft.world.phys.Vec3 direction(int cell){return new net.minecraft.world.phys.Vec3(0,1,0);}
 public float speed(int cell){return 1;}
}''')
stub(P+'fleet/SamLaunchFx','public class SamLaunchFx{public static void tick(Object l,Object k,int a,Object v,Object d){}}')
stub(P+'fleet/FleetLaunch','''public class FleetLaunch {
 public static net.minecraft.world.entity.projectile.Projectile create(net.minecraft.server.level.ServerLevel l,FleetRound r){return l.create?new net.minecraft.world.entity.projectile.Projectile():null;}
 public static boolean spawn(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.projectile.Projectile e,Object rack,Object p,Object d){l.attempts++;if(!l.admit)return false;l.last=e;l.spawned++;return true;}
}''')
stub(P+'bread/cannon/MountableWeaponRack','public class MountableWeaponRack{public static net.minecraft.world.level.block.state.BlockState copyFacing(Object old,net.minecraft.world.level.block.state.BlockState s){return s;}}')
stub(P+'bread/init/MianbaosModernwarfareModBlocks','public class MianbaosModernwarfareModBlocks{public static final MianbaosModernwarfareModBlocks RACK=new MianbaosModernwarfareModBlocks();public MianbaosModernwarfareModBlocks get(){return this;}public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState();}}')
stub(P+'contraption/ContraptionBlockEntitySwap','public class ContraptionBlockEntitySwap{public static void sync(Object c,Object l,Object p,Object s,Object n){}}')

native='''package com.yourname.radaraddon.fleet;
import net.minecraft.core.*;import net.minecraft.nbt.CompoundTag;import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.Projectile;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.airborne.PendingPgBind;import com.yourname.radaraddon.eo.OpticalWeaponService;
import com.yourname.radaraddon.bread.cannon.MountableWeaponRack;
public class FleetLauncherBlockEntity {
 public net.minecraft.world.level.Level level;public BlockPos worldPosition=BlockPos.ZERO;
 public int mask,selected,pendingCell=-1,remaining,capGone;private CompoundTag pending=new CompoundTag();
 private FleetLaunchTicket crewReceipt;private long[] launched=new long[16];public boolean removed;
 private CompoundTag advancedSequence;private long advancedAt=Long.MIN_VALUE;
 private FleetLauncherKind kind;private CompoundTag data=new CompoundTag();
 public FleetLauncherBlockEntity(ServerLevel l,FleetLauncherKind k){level=l;kind=k;mask=(1<<k.cells)-1;java.util.Arrays.fill(launched,Long.MIN_VALUE);}
 public boolean intact(){return !removed;}public boolean isRemoved(){return removed;}
 public void setLevel(net.minecraft.world.level.Level l){level=l;}public void setBlockState(BlockState s){}
 public CompoundTag saveWithFullMetadata(){var n=new CompoundTag();n.putLong("Mask",mask);n.putLong("Remaining",remaining);return n;}
 public FleetLauncherKind kind(){return kind;}public boolean busy(){return pendingCell>=0;}public int ammo(){return Integer.bitCount(mask);}
 private void reconcile(){}public BlockState getBlockState(){return new BlockState();}
 public CompoundTag getPersistentData(){return data;}private void changed(Object a,Object p){}private void setCount(Object a,Object p){}
 private boolean ejectCap(int cell,Object a,Object local,Object original){return ((ServerLevel)level).caps;}
 private Vec3 worldPoint(Vec3 v,Object a,Object p){return ((ServerLevel)level).point?v:null;}
 public void invalidateReceipt(){finishCrew(false);}
'''
for sig in ['private void finishCrew(', 'public boolean launchReady(', 'public boolean request(', 'public FleetLaunchTicket requestCrew(', 'private boolean requestNative(', 'public boolean requestCampaign(', 'public void advance(', 'private void cancel(']:
    native+=method(sig)+'\n'
native+='}'
S[P+'fleet/FleetLauncherBlockEntity.java']=native
HARNESS='''package com.yourname.radaraddon.fleet;
import com.yourname.radaraddon.crew.CrewGun;import com.yourname.radaraddon.crew.backend.CrewFleetShot;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.*;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
public class NativeLaunchProbe {
 static int checks;static final BlockPos P=BlockPos.ZERO;
 static void ok(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
 static ServerLevel world(){var l=new ServerLevel();CrewGun.held=true;CrewGun.operator=l.player;return l;}
 static void run(FleetLauncherBlockEntity be,AbstractContraptionEntity ace){for(int i=0;i<=be.kind().openTicks;i++){be.level.tick++;be.advance(ace,P,P);}}
 public static void main(String[] args){
  for(var kind:FleetLauncherKind.values())for(boolean mounted:new boolean[]{false,true})for(boolean admit:new boolean[]{false,true}){
   var l=world();l.admit=admit;var be=new FleetLauncherBlockEntity(l,kind);int original=be.mask;
   var ace=mounted?new AbstractContraptionEntity(l):null;
   ok(!be.request(ace,P,P)&&l.attempts==0,"redstone/ECS/pod native requests yield to crew");
   var receipt=be.requestCrew(ace,P,P,l.player);
   if(kind.openTicks>0){
    ok(receipt.state()==FleetLaunchTicket.PENDING&&be.mask==original,"accepted lid preserves ammo");
    for(int tick=0;tick<kind.openTicks;tick++){l.tick++;be.advance(ace,P,P);int remaining=be.remaining;be.advance(ace,P,P);ok(be.remaining==remaining,"CBC plus actor does not double-tick a lid");ok(l.attempts==0&&be.mask==original&&receipt.state()==0,"no spawn through closed lid");}
    l.tick++;be.advance(ace,P,P);
   }
   ok(receipt.state()==(admit?1:2)&&!be.busy(),"actual spawn result terminates receipt");
   ok(Integer.bitCount(be.mask)==kind.cells-(admit?1:0),"only accepted entity consumes physical cell");
   ok(l.attempts==1&&l.spawned==(admit?1:0),"exactly one native spawn attempt");
   if(admit)ok(l.last.owner==l.player,"native projectile attributed to actual seated controller");
   run(be,ace);ok(l.attempts==1,"subsequent ticks cannot duplicate launch");
  }
  var l=world();var be=new FleetLauncherBlockEntity(l,FleetLauncherKind.SPIKE_TWIN);
  ok(be.requestCrew(null,P,P,null).state()==2&&!be.busy(),"no null operator");
  ok(be.requestCrew(null,P,P,new ServerPlayer()).state()==2&&!be.busy(),"no foreign operator");
  CrewGun.held=false;ok(be.requestCrew(null,P,P,l.player).state()==2,"must hold exact mount");CrewGun.held=true;
  l.live=false;ok(be.requestCrew(null,P,P,l.player).state()==2,"fake level refused");l.live=true;
  l.campaign=true;ok(be.requestCrew(null,P,P,l.player).state()==2,"campaign launcher not stolen");l.campaign=false;
  l.create=false;ok(be.requestCrew(null,P,P,l.player).state()==2,"null projectile refuses receipt");l.create=true;
  com.yourname.radaraddon.crew.CrewArmLaunch.allowed=false;
  ok(be.requestCrew(null,P,P,l.player).state()==2&&!be.busy()&&be.ammo()==2&&l.attempts==0,"ARM preparation refusal occurs before lid and inventory transaction");
  com.yourname.radaraddon.crew.CrewArmLaunch.allowed=true;
  com.yourname.radaraddon.crew.CrewRadarLaunch.cue=false;
  ok(be.requestCrew(null,P,P,l.player).state()==2&&!be.busy()&&be.ammo()==2,"radar cue rejection keeps ammunition and idle lid");
  com.yourname.radaraddon.crew.CrewRadarLaunch.cue=true;
  var active=be.requestCrew(null,P,P,l.player);ok(be.requestCrew(null,P,P,l.player).state()==2&&active.state()==0,"second trigger cannot replace first receipt");
  l.load=false;run(be,null);ok(active.state()==2&&be.ammo()==2,"deserialize failure returns no shot and spends no ammo");
  for(var kind:FleetLauncherKind.values()) if(kind.round.airDefense()&&kind.openTicks>0) for(boolean mounted:new boolean[]{false,true}) {
   var radarWorld=world();var radarBe=new FleetLauncherBlockEntity(radarWorld,kind);var ace=mounted?new AbstractContraptionEntity(radarWorld):null;
   var ticket=radarBe.requestCrew(ace,P,P,radarWorld.player);ok(ticket.state()==0,"radar cue starts real delayed sequence");
   radarWorld.tick++;radarBe.advance(ace,P,P);
   com.yourname.radaraddon.crew.CrewRadarLaunch.live=false;run(radarBe,ace);
   ok(ticket.state()==2&&!radarBe.busy()&&radarBe.ammo()==kind.cells&&radarWorld.attempts==0,"lost cue cancels lid without spawning or spending a cell");
   com.yourname.radaraddon.crew.CrewRadarLaunch.live=true;
  }
  l=world();be=new FleetLauncherBlockEntity(l,FleetLauncherKind.KH38MT_RACK);l.ir=false;
  ok(be.requestCrew(null,P,P,l.player).state()==2&&l.spawned==0,"original IR lock gate preserved");
  l=world();be=new FleetLauncherBlockEntity(l,FleetLauncherKind.SEA_SPARROW_QUAD);l.threat=false;
  ok(be.requestCrew(null,P,P,l.player).state()==2,"original interceptor threat gate preserved");
  l=world();be=new FleetLauncherBlockEntity(l,FleetLauncherKind.SPIKE_TWIN);active=be.requestCrew(null,P,P,l.player);
  l.point=false;run(be,null);ok(active.state()==2&&be.ammo()==2,"invalid world launch point cancels without ammo loss");
  l=world();be=new FleetLauncherBlockEntity(l,FleetLauncherKind.ONIKS_TUBE);l.caps=false;active=be.requestCrew(null,P,P,l.player);
  run(be,null);ok(active.state()==0&&l.attempts==0,"failed cap ejection remains pending");l.caps=true;run(be,null);ok(active.state()==1,"cap success resumes original sequence");
  l=world();be=new FleetLauncherBlockEntity(l,FleetLauncherKind.SPIKE_TWIN);active=be.requestCrew(null,P,P,l.player);
  be.invalidateReceipt();run(be,null);ok(active.state()==2,"unload invalidates old receipt even if original saved sequence later completes");
  l=world();be=new FleetLauncherBlockEntity(l,FleetLauncherKind.HARPOON_RACK);var shot=new CrewFleetShot();
  ok(shot.start(l,be,null,P,P)&&!shot.pending(),"immediate adapter returns real success");
  l=world();be=new FleetLauncherBlockEntity(l,FleetLauncherKind.SPIKE_TWIN);shot=new CrewFleetShot();
  ok(!shot.start(l,be,null,P,P)&&shot.pending(),"delayed adapter consumes request as pending");
  run(be,null);ok(shot.poll(be)&&!shot.poll(be),"adapter consumes terminal native receipt once");
  l=world();be=new FleetLauncherBlockEntity(l,FleetLauncherKind.SPIKE_TWIN);shot=new CrewFleetShot();shot.start(l,be,null,P,P);
  ok(!shot.poll(new FleetLauncherBlockEntity(l,FleetLauncherKind.SPIKE_TWIN))&&!shot.pending(),"same-position replacement not mistaken for old source");
  l=world();be=new FleetLauncherBlockEntity(l,FleetLauncherKind.SPIKE_TWIN);active=be.requestCrew(null,P,P,l.player);
  var actor=new FleetMovingTick();var context=new com.simibubi.create.content.contraptions.behaviour.MovementContext();
  var c=new com.simibubi.create.content.contraptions.Contraption();context.contraption=c;c.entity=new AbstractContraptionEntity(l);c.entity.c=c;
  c.presentBlockEntities.put(P,be);c.blocks.put(P,new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo(P,be.getBlockState(),null));
  ok(actor.renderAsNormalBlockEntity()&&actor.mustTickWhileDisabled(),"existing BER remains visible and committed lid ticks when controls disabled");
  for(int i=0;i<be.kind().openTicks;i++){l.tick++;actor.tick(context);int remaining=be.remaining;be.advance(c.entity,P,P);ok(be.remaining==remaining&&l.attempts==0,"actual moving actor advances one lid step, CBC duplicate ignored");}
  l.tick++;actor.tick(context);ok(active.state()==1&&l.spawned==1,"generic Create movement path reaches native launch");
  ok(context.blockEntityData.getLong("Mask")==be.mask,"actor snapshot uses current native ammo and sequence");
  System.out.println("PASS "+checks+" unchanged native launch method checks (simulated MC/VS/spawn boundaries)");
 }
}'''

def main():
    # Guard lifecycle hooks and integration paths not represented by the method fixture.
    for signature in ['public void setRemoved(', 'public void onChunkUnloaded(']:
        assert 'finishCrew(false)' in method(signature)
    advance=method('public void advance(')
    assert advance.index('FleetLaunch.spawn(')<advance.index('FleetMagazine.commit(')<advance.index('finishCrew(true)')
    crew=(SRC/'crew/CrewGun.java').read_text(encoding='utf-8')
    assert 'b.firePending(level,ship)?Long.MIN_VALUE:now' in crew and 'fired || b.firePending(level,ship)' in crew
    assert 'b.pollFire(any.level(),any.ship(),now)' in crew and 's.level==level' in crew
    fixed=(SRC/'crew/backend/CrewFleetBackend.java').read_text(encoding='utf-8')
    mounted=(SRC/'crew/backend/CrewRackTurretBackend.java').read_text(encoding='utf-8')
    assert 'CrewShipScan.forEach' in fixed and 'instanceof FleetLauncherBlockEntity' in fixed and 'shot.start(' in fixed
    assert 'fleetShot.start(' in mounted and 'fleetShot.poll(' in mounted
    registry=(SRC/'fleet/FleetRegistry.java').read_text(encoding='utf-8')
    movement=(SRC/'fleet/FleetMovingTick.java').read_text(encoding='utf-8')
    assert 'AllMovementBehaviours.registerBehaviour(b.get(),movement)' in registry
    assert 'fleet.advance(c.entity,local,c.anchor.offset(local))' in movement
    assert 'renderAsNormalBlockEntity() { return true; }' in movement
    assert 'MianbaosModernwarfareModBlocks.RACK.get(),movement' in registry
    files=['fleet/FleetLaunchTicket','fleet/FleetLauncherKind','fleet/FleetRound','fleet/FleetMagazine','fleet/FleetRackKinds','fleet/S25OPhysics','fleet/FleetMovingTick','MissileFlightProfile','flight/FlightAeroCoeff','crew/backend/CrewFleetShot']
    with tempfile.TemporaryDirectory(prefix='crew-native-launch-') as tmp:
        paths=[SRC/(name+'.java') for name in files]
        for name,text in {**S,P+'fleet/NativeLaunchProbe.java':HARNESS}.items():
            p=Path(tmp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8');paths.append(p)
        subprocess.run(['javac','-encoding','UTF-8','-d',tmp,*map(str,paths)],check=True)
        subprocess.run(['java','-cp',tmp,'com.yourname.radaraddon.fleet.NativeLaunchProbe'],check=True)
        mutants={
            'accepted_lid_mistaken_for_shot':native.replace('launched[cell]=level.getGameTime();changed(ace,local);','launched[cell]=level.getGameTime();changed(ace,local);finishCrew(true);'),
            'double_tick_lid':native.replace('if(advancedSequence==pending&&advancedAt==level.getGameTime())return;',''),
            'parallel_automatic_request':native.replace('if(level instanceof ServerLevel sl&&com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(sl,original))return false;',''),
        }
        for name,mutated in mutants.items():
            assert mutated!=native,name
            (Path(tmp)/(P+'fleet/FleetLauncherBlockEntity.java')).write_text(mutated,encoding='utf-8')
            subprocess.run(['javac','-encoding','UTF-8','-d',tmp,*map(str,paths)],check=True,capture_output=True)
            result=subprocess.run(['java','-cp',tmp,'com.yourname.radaraddon.fleet.NativeLaunchProbe'],capture_output=True,text=True)
            assert result.returncode!=0 and 'AssertionError' in result.stderr,name
            print('REJECTED mutant',name)
    print('PASS native receipt lifecycle, trigger, fixed/mounted integration source guards')
if __name__=='__main__':main()
