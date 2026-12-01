"""Shipping rack adapter/scope/snapshot restoration and unchanged native GPS handoff methods.

Real Minecraft NBT/coordinates and production config are used. Loaded worlds, registries,
seat authority, Create containers and optical ownership are explicit boundary doubles.
This is not a Minecraft flight, animation or lifecycle test.
"""
from pathlib import Path
import os, subprocess, tempfile
from test_crew_fixed_native import S as BASE, ROOT, B, CP_FILE, method

S=dict(BASE)
for name in [B+'bread.cannon.CrewRackGps',B+'crew.backend.CrewRackTarget','net.minecraft.resources.ResourceLocation']:
    S.pop(name,None)
S['net.minecraft.network.chat.Component']='''public interface Component {
 static MutableComponent literal(String s){return new MutableComponent();}
 static MutableComponent translatable(String s){return new MutableComponent();}
 static MutableComponent translatable(String s,Object...args){return new MutableComponent();}}'''
S['net.minecraft.server.level.ServerLevel']=S['net.minecraft.server.level.ServerLevel'].replace('public int updates;', '''public int updates;
 public String dimension="minecraft:overworld";public record Dimension(String location){}public Dimension dimension(){return new Dimension(dimension);}''')
S['net.minecraft.world.level.block.state.BlockState']=S['net.minecraft.world.level.block.state.BlockState'].replace('public int ammo;', 'public int ammo;public byte kind=5;')
S['net.minecraft.world.entity.Entity']=S['net.minecraft.world.entity.Entity'].replace('public final net.minecraft.server.level.ServerLevel l;', '''public final net.minecraft.server.level.ServerLevel l;
 public final java.util.UUID uuid=java.util.UUID.randomUUID();public java.util.UUID getUUID(){return uuid;}
 private final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();
 public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}''')
# Projectiles use the same entity NBT, including its serialized deep copy.
S['net.minecraft.world.entity.projectile.Projectile']='''public class Projectile extends net.minecraft.world.entity.Entity {
 public net.minecraft.server.level.ServerPlayer owner;public Projectile(net.minecraft.server.level.ServerLevel l){super(l);}
 public void setOwner(net.minecraft.server.level.ServerPlayer p){owner=p;}
 public boolean save(net.minecraft.nbt.CompoundTag tag){tag.put("ForgeData",getPersistentData().copy());return true;}}'''
S['net.minecraft.world.level.block.entity.BlockEntity']=S['net.minecraft.world.level.block.entity.BlockEntity'].replace('public boolean isRemoved()', '''public net.minecraft.world.level.Level level;
 public void setLevel(net.minecraft.world.level.Level l){level=l;}
 public net.minecraft.nbt.CompoundTag saveWithFullMetadata(){var n=new net.minecraft.nbt.CompoundTag();n.put("ForgeData",data.copy());return n;}
 public static BlockEntity loadStatic(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,net.minecraft.nbt.CompoundTag n){
  var be=new BlockEntity(p,s);be.data.merge(n.getCompound("ForgeData").copy());return be;}
 public boolean isRemoved()''')
S[B+'crew.CrewGun']=S[B+'crew.CrewGun'].replace('public static void register', '''public static final java.util.Map<net.minecraft.core.BlockPos,com.yourname.radaraddon.crew.CrewRackCoordinate> programs=new java.util.HashMap<>();
 public static CrewRackCoordinate rackCoordinate(net.minecraft.server.level.ServerLevel l,Object s,net.minecraft.core.BlockPos p){return programs.get(p);}
 public static void rackCoordinate(net.minecraft.server.level.ServerLevel l,Object s,net.minecraft.core.BlockPos p,net.minecraft.world.phys.Vec3 v){if(v==null)programs.remove(p);else programs.put(p,new CrewRackCoordinate(l.dimension().location(),v));}
 public static void register''')
S[B+'LaserPodRackScan']=S[B+'LaserPodRackScan'].replace('public record Slot(int count){}','''public record Slot(int count,byte kind){public boolean loaded(){return count>0;}public Slot(int n){this(n,(byte)5);}}
 public static boolean isOpticalSeekerKind(byte k){return false;}public static boolean isLaserSeekerKind(byte k){return false;}public static boolean isDualModeBombKind(byte k){return false;}
 public static Slot classify(BlockState s,BlockPos p,net.minecraft.world.level.block.entity.BlockEntity be){return s!=null&&!s.isAir()&&s.getBlock().supported?new Slot(s.ammo,s.kind):null;}''')
S[B+'fleet.FleetLauncherBlock']='''public class FleetLauncherBlock extends net.minecraft.world.level.block.Block {
 public final FleetLauncherKind kind;public FleetLauncherBlock(FleetLauncherKind k){super(true,true);kind=k;}}'''
S[B+'crew.CrewOpticalGeometry']='''public class CrewOpticalGeometry {
 public static CrewOpticalFrame frame(Object l,Object p,Object e,Object local,Object state,float partial,boolean render){return null;}}'''
S[B+'fleet.FleetLauncherBlockEntity']='''public class FleetLauncherBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public boolean pending;public FleetLauncherBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){super(p,s);}
 public boolean busy(){return pending;}}'''
S[B+'munitions.heavy.HeavyBombRackBlock']='''public class HeavyBombRackBlock extends net.minecraft.world.level.block.Block {
 public final HeavyBombType type;public HeavyBombRackBlock(HeavyBombType t){super(true,false);type=t;}}'''
S[B+'airborne.PendingPgBind']='''public class PendingPgBind {public static boolean active;public static boolean active(){return active;}}'''
S[B+'eo.OpticalWeaponService']='''public class OpticalWeaponService {
 public static boolean launching(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return false;}
 public static final String NBT_PRESET="radaraddon_eo_preset";
 public record Context(WeaponSeekerMode mode,net.minecraft.world.phys.Vec3 aim){}
 public static final java.util.Map<net.minecraft.world.entity.Entity,Context> contexts=new java.util.HashMap<>();
 public static boolean owns(net.minecraft.world.entity.Entity e){return contexts.containsKey(e);}
 public static Context flightContext(net.minecraft.world.entity.Entity e){return contexts.get(e);}}'''
S[B+'pbk.PbkBombEntity']='''public class PbkBombEntity extends net.minecraft.world.entity.projectile.Projectile {
 public net.minecraft.world.phys.Vec3 cached;public PbkBombEntity(net.minecraft.server.level.ServerLevel l){super(l);}
 public void setTarget(double x,double y,double z){cached=new net.minecraft.world.phys.Vec3(x,y,z);}}'''
S[B+'combat.MunitionFlightBudget']='public class MunitionFlightBudget {public static void rememberLaunch(Object e){}}'
S[B+'guidance.MissileSeekerRuntime']='''public class MissileSeekerRuntime {public static final java.util.Set<java.util.UUID> ids=new java.util.HashSet<>();public static void remove(java.util.UUID id){ids.remove(id);}}'''
S[B+'MissileGuidanceSystem']='''import net.minecraft.world.entity.Entity;import com.yourname.radaraddon.guidance.*;
 public class MissileGuidanceSystem {
 public static final java.util.Map<java.util.UUID,Object> TRACKED_MISSILES=new java.util.HashMap<>(),TRACK_DATA=new java.util.HashMap<>(),SMOOTH_TARGET_VEL=new java.util.HashMap<>(),PREV_TARGET_VEL_MPS=new java.util.HashMap<>();
 %METHOD%}'''.replace('%METHOD%',method((ROOT/'MissileGuidanceSystem.java').read_text(encoding='utf-8'),'public static void releaseToBreadGps('))
S[B+'airborne.AirbornePgBoard']='''import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;import javax.annotation.Nullable;
 public class AirbornePgBoard {%METHOD%}'''.replace('%METHOD%',method((ROOT/'airborne/AirbornePgBoard.java').read_text(encoding='utf-8'),'public static void applyGps('))
S['net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate']='''public class StructureTemplate {
 public record StructureBlockInfo(net.minecraft.core.BlockPos pos,net.minecraft.world.level.block.state.BlockState state,net.minecraft.nbt.CompoundTag nbt){}}'''
S['com.simibubi.create.content.contraptions.behaviour.MovementContext']='public class MovementContext {public net.minecraft.nbt.CompoundTag blockEntityData;}'
S['com.simibubi.create.content.contraptions.Contraption']='''import net.minecraft.core.BlockPos;import java.util.*;
 import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
 import net.minecraft.world.level.block.entity.BlockEntity;import org.apache.commons.lang3.tuple.MutablePair;
 import com.simibubi.create.content.contraptions.behaviour.MovementContext;
 public class Contraption {
 public BlockPos anchor;public final Map<BlockPos,StructureBlockInfo> blocks=new HashMap<>();public final Map<BlockPos,BlockEntity> presentBlockEntities=new HashMap<>();
 public final Map<BlockPos,MutablePair<StructureBlockInfo,MovementContext>> actors=new HashMap<>();
 public Map<BlockPos,StructureBlockInfo> getBlocks(){return blocks;}public MutablePair<StructureBlockInfo,MovementContext> getActorAt(BlockPos p){return actors.get(p);}}'''
S['com.simibubi.create.content.contraptions.AbstractContraptionEntity']='''public class AbstractContraptionEntity {
 public final net.minecraft.server.level.ServerLevel l;public final Contraption c=new Contraption();public boolean removed;
 public AbstractContraptionEntity(net.minecraft.server.level.ServerLevel l){this.l=l;}public net.minecraft.world.level.Level level(){return l;}
 public boolean isRemoved(){return removed;}public Contraption getContraption(){return c;}
 public void setBlock(net.minecraft.core.BlockPos p,net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo i){c.blocks.put(p,i);}}'''

# IR is a separate sensor boundary here; the production IR engine/authority is tested in test_crew_ir.py.
S[B+'crew.CrewOpticalGeometry']=S[B+'crew.CrewOpticalGeometry'].replace('public static CrewOpticalFrame frame(', 'public static net.minecraft.world.phys.Vec3 aperture;public static CrewOpticalFrame frameAt(Object l,Object p,Object e,Object local,Object state,Object point,float partial,boolean render){aperture=(net.minecraft.world.phys.Vec3)point;return null;}public static CrewOpticalFrame frame(')
S[B+'bread.block.CombinedRackBlock']=S[B+'bread.block.CombinedRackBlock'].replace('public int capacity()', 'public net.minecraft.world.phys.Vec3 railCenter(Object state,net.minecraft.core.BlockPos p,int rail,int shift){return new net.minecraft.world.phys.Vec3(p.getX()+rail,p.getY(),p.getZ());}public int capacity()')
S[B+'bread.procedures.RackVsLaunch']=S[B+'bread.procedures.RackVsLaunch'].replace('public class RackVsLaunch {','public class RackVsLaunch {public static net.minecraft.core.Direction facing(Object s){return net.minecraft.core.Direction.NORTH;}')
S[B+'aam.RackVisualShift']='public class RackVisualShift {public static int readForge(Object be){return 0;}}'

TEST='''package com.yourname.radaraddon.bread.cannon;
import com.yourname.radaraddon.*;import com.yourname.radaraddon.crew.*;import com.yourname.radaraddon.crew.backend.*;
import com.yourname.radaraddon.fleet.*;import com.yourname.radaraddon.munitions.heavy.*;import com.yourname.radaraddon.eo.*;
import com.simibubi.create.content.contraptions.*;import net.minecraft.core.*;import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.entity.projectile.Projectile;import net.minecraft.world.phys.Vec3;import net.minecraft.nbt.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
public class RackGpsTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static final Vec3 A=new Vec3(17,64,-130),B=new Vec3(-900,70,123);
 static CrewRackTarget put(ServerLevel l,BlockPos p,Block block){var s=new BlockState(block,3);l.states.put(p,s);l.ships.put(p,1L);if(block.entity)l.cells.put(p,new BlockEntity(p,s));return new CrewRackTarget(l,1L,null,p);}
 static void has(Projectile e,Vec3 point,String why){var n=e.getPersistentData();ok(n.getBoolean("radaraddon_gps_only")&&n.getBoolean("坐标模式")&&!n.getBoolean("锁定模式")&&point.equals(CrewRackTarget.read(n,"minecraft:overworld"))&&n.getDouble("x_target")==point.x,why);}
 public static void main(String[] args){
  var l=new ServerLevel();var p=new BlockPos(300,20,400);var q=p.east();var op=new ServerPlayer(l);CrewGun.operator=op;
  var rack=put(l,p,new Block(true,true));var other=put(l,q,new Block(true,false));
  ok(rack.target().supported()&&rack.target().point()==null,"native rack exposes blank program");
  rack.target(A);other.target(B);ok(rack.target().point().equals(A)&&other.target().point().equals(B),"BE and palette source independent");
  ok(l.cells.get(p).changed==1&&l.updates==1&&!CrewGun.programs.containsKey(p),"BE owns program and marks world save/update");
  var saved=l.cells.get(p).saveWithFullMetadata();l.cells.put(p,BlockEntity.loadStatic(p,l.states.get(p),saved));ok(rack.target().point().equals(A),"BE NBT restoration retains coordinate");
  rack.target(Vec3.ZERO);ok(rack.target().point().equals(Vec3.ZERO),"explicit origin retained");
  var data=l.cells.get(p).getPersistentData();data.putLong("target_ship",991);data.putLong("ai_target_ship",992);data.putString(OpticalWeaponService.NBT_PRESET,"laser");
  rack.target(A);ok(!data.contains("target_ship")&&!data.contains("ai_target_ship")&&!data.contains(OpticalWeaponService.NBT_PRESET),"explicit GPS clears old lock/preset");
  data.remove("target_x");data.remove("target_y");data.remove("target_z");ok(rack.target().point().equals(A),"legacy coordinate aliases load");
  data.putDouble("z_target",Double.NaN);ok(!rack.validProgram()&&rack.target().point()==null&&!rack.fire(op,()->{throw new AssertionError("corrupt fired");}),"corrupt explicit GPS cannot fall back");
  rack.target(A);l.dimension="minecraft:the_nether";ok(!rack.validProgram()&&!other.validProgram()&&rack.target().point()==null&&other.target().point()==null,"cross dimension programs rejected");
  l.dimension="minecraft:overworld";rack.target(null);other.target(null);ok(rack.target().point()==null&&other.target().point()==null&&data.isEmpty(),"clear removes both aliases and ownership keys");
  l.cells.remove(p);ok(!rack.target().supported()&&!rack.validProgram(),"no default inventory or target for missing BE");l.cells.put(p,BlockEntity.loadStatic(p,l.states.get(p),saved));
  l.ships.put(p,2L);ok(!rack.target().supported()&&!rack.validProgram(),"wrong ship rejected");l.ships.put(p,1L);
  l.live=false;ok(!rack.target().supported()&&!CrewRackGps.fire(l,p,op,null,()->{throw new AssertionError("FakeLevel native dispatch");}),"FakeLevel including blank program gated");l.live=true;
  for(int kind:new int[]{4,5,6,10,11,28,30,84}){l.states.get(q).kind=(byte)kind;ok(other.target().supported(),"GPS physical kind "+kind);}
  for(int kind:new int[]{0,1,3,12,13,14,15,16,17,20,22,23,47,80,81,82,83}){l.states.get(q).kind=(byte)kind;other.target(A);ok(!other.target().supported()&&!CrewGun.programs.containsKey(q),"no invented GPS seeker "+kind);}l.states.get(q).kind=5;
  for(var kind:FleetLauncherKind.values()){var state=new BlockState(new FleetLauncherBlock(kind),1);boolean expected=switch(kind.round){case HARPOON,ONIKS,TERMIT,KH35U,KH32,AIR_MEDIUM_ANTISHIP->true;default->false;};ok(CrewRackTarget.gps(state,null)==expected,"Fleet physical round "+kind);}
  for(var type:HeavyBombType.values())ok(CrewRackTarget.gps(new BlockState(new HeavyBombRackBlock(type),1),null)==(type.guided||type.glide()),"wing-kit and dual-mode heavy bomb "+type);
  var fleet=new FleetLauncherBlockEntity(p,l.states.get(p));l.cells.put(p,fleet);rack.target(A);fleet.pending=true;rack.target(B);ok(rack.target().locked()&&rack.target().point().equals(A),"native pending launcher locks setter");fleet.pending=false;rack.target(B);ok(rack.target().point().equals(B),"finished launcher can reprogram");
  var ace=new AbstractContraptionEntity(l);ace.c.anchor=p;var nbt=new CompoundTag();nbt.put("ForgeData",new CompoundTag());
  var info=new StructureBlockInfo(BlockPos.ZERO,l.states.get(p),nbt);ace.c.blocks.put(BlockPos.ZERO,info);
  var actor=new com.simibubi.create.content.contraptions.behaviour.MovementContext();ace.c.actors.put(BlockPos.ZERO,org.apache.commons.lang3.tuple.MutablePair.of(info,actor));
  var carried=new CrewRackTarget(l,1L,ace,p);int updates=l.updates;carried.target(A);
  ok(carried.target().point().equals(A)&&l.updates==updates&&rack.target().point().equals(B),"carried local zero writes only exact contraption source");
  ok(actor.blockEntityData.equals(ace.c.blocks.get(BlockPos.ZERO).nbt()),"actor and block snapshot synchronized");
  ace.c.presentBlockEntities.clear();ok(carried.target().point().equals(A),"server snapshot restores without present BE");
  actor.blockEntityData.getCompound("ForgeData").putDouble("target_x",-999);ok(carried.target().point().equals(A),"actor snapshot is deep copy");
  ace.c.blocks.put(BlockPos.ZERO,new StructureBlockInfo(BlockPos.ZERO,l.states.get(p),null));ace.c.presentBlockEntities.clear();ok(!carried.target().supported(),"missing carried NBT never invents a BE");
  rack.target(A);var e=new Projectile(l);e.getPersistentData().putLong("target_ship",42);e.getPersistentData().putBoolean("radaraddon_owns_steering",true);
  MissileGuidanceSystem.TRACKED_MISSILES.put(e.uuid,e);MissileGuidanceSystem.TRACK_DATA.put(e.uuid,e);MissileGuidanceSystem.SMOOTH_TARGET_VEL.put(e.uuid,e);MissileGuidanceSystem.PREV_TARGET_VEL_MPS.put(e.uuid,e);com.yourname.radaraddon.guidance.MissileSeekerRuntime.ids.add(e.uuid);
  ok(rack.fire(op,()->CrewRackGps.admit(l,p,e,()->{has(e,A,"GPS visible before Join callback");return true;})),"native acceptance preserved");
  ok(e.owner==op&&!e.getPersistentData().contains("target_ship")&&!e.getPersistentData().getBoolean("radaraddon_owns_steering")&&MissileGuidanceSystem.TRACKED_MISSILES.isEmpty()&&MissileGuidanceSystem.TRACK_DATA.isEmpty()&&MissileGuidanceSystem.SMOOTH_TARGET_VEL.isEmpty()&&MissileGuidanceSystem.PREV_TARGET_VEL_MPS.isEmpty()&&com.yourname.radaraddon.guidance.MissileSeekerRuntime.ids.isEmpty(),"native radar ownership released before fixed GPS");
  var rejected=new Projectile(l);ok(!rack.fire(op,()->CrewRackGps.admit(l,p,rejected,()->false)),"native spawn refusal not reported fired");
  var wrong=new Projectile(l);rack.fire(op,()->CrewRackGps.admit(l,q,wrong,()->true));ok(wrong.getPersistentData().isEmpty()&&wrong.owner==null,"unrelated source not stamped");
  var foreign=new Projectile(new ServerLevel());ok(!rack.fire(op,()->CrewRackGps.admit(l,p,foreign,()->true)),"foreign dimension entity refused");
  rack.fire(op,()->CrewRackGps.admit(l,p,new Projectile(l),()->{ok(!CrewRackGps.fire(l,p,op,A,()->true)&&!CrewRackGps.admit(l,p,new Projectile(l),()->true),"Join reentrancy refused");return true;}));
  try{rack.fire(op,()->{throw new IllegalStateException("native fault");});throw new AssertionError("fault swallowed");}catch(IllegalStateException expected){}
  ok(rack.fire(op,()->true),"scope cleared after exception");
  var pbk=new com.yourname.radaraddon.pbk.PbkBombEntity(l);pbk.cached=B;rack.fire(op,()->CrewRackGps.admit(l,p,pbk,()->true));ok(pbk.cached.equals(A),"PBK cached target replaced before spawn");
  var optical=new Projectile(l);OpticalWeaponService.contexts.put(optical,new OpticalWeaponService.Context(WeaponSeekerMode.LASER,A));ok(!rack.fire(op,()->CrewRackGps.admit(l,p,optical,()->true))&&optical.getPersistentData().isEmpty(),"GPS never steals laser contract");
  OpticalWeaponService.contexts.put(optical,new OpticalWeaponService.Context(WeaponSeekerMode.GPS,B));ok(!rack.fire(op,()->CrewRackGps.admit(l,p,optical,()->true)),"GPS cannot retarget existing different optical contract");
  OpticalWeaponService.contexts.put(optical,new OpticalWeaponService.Context(WeaponSeekerMode.GPS,A));ok(rack.fire(op,()->CrewRackGps.admit(l,p,optical,()->true)),"identical native optical GPS preserved");
  var pending=new CompoundTag();var arrow=new Projectile(l);rack.fire(op,()->{ok(CrewRackGps.prepare(l,p,arrow),"delayed preparation");return arrow.save(pending);});rack.target(B);
  ok(CrewRackTarget.read(pending.getCompound("ForgeData"),l.dimension).equals(A),"serialized launch freezes old coordinate after rack edit");
  arrow.getPersistentData().putDouble("target_x",999);ok(CrewRackTarget.read(pending.getCompound("ForgeData"),l.dimension).equals(A),"real NBT serialized snapshot is independent");
  var outside=new Projectile(l);ok(CrewRackGps.admit(l,p,outside,()->true)&&outside.getPersistentData().isEmpty(),"no residual scope outside authorized launch");
  op.alive=false;ok(!rack.fire(op,()->true),"dead operator");op.alive=true;op.spectator=true;ok(!rack.fire(op,()->true),"spectator");op.spectator=false;
  CrewGun.holds=false;ok(!rack.fire(op,()->true),"lost crew hold");CrewGun.holds=true;
  com.yourname.radaraddon.airborne.PendingPgBind.active=true;ok(!rack.fire(op,()->true),"another native PG mission owns scope");com.yourname.radaraddon.airborne.PendingPgBind.active=false;
  var composite=new BlockState(new com.yourname.radaraddon.bread.block.CombinedRackBlock(),2);composite.rails=new byte[]{2,13,13,2};composite.kind=13;l.states.put(p,composite);rack=new CrewRackTarget(l,1L,null,p);
  rack.irFrame();ok(CrewOpticalGeometry.aperture.equals(new Vec3(p.getX()+2,p.getY(),p.getZ()-2.6)),"IR aperture follows first loaded rail, not empty rail one");
  composite.rails[1]=2;rack.irFrame();ok(CrewOpticalGeometry.aperture.equals(new Vec3(p.getX()+3,p.getY(),p.getZ()-2.6)),"next rail has its own aperture");
  composite.kind=75;composite.rails[2]=75;ok(rack.arm()&&!rack.ir()&&rack.tools().supports(CrewWeaponTools.ARM),"physical ARM family advertises only its actual passive head");
  rack.seekerFrame();ok(CrewOpticalGeometry.aperture.equals(new Vec3(p.getX()+3,p.getY(),p.getZ()-2.6)),"ARM uses exact current composite rail aperture");
  System.out.println("PASS "+checks+" production rack GPS adapter/scope/native handoff/NBT snapshot checks (explicit world/seat/registry boundaries)");
 }
}'''

def main():
    cp=CP_FILE.read_text(encoding='utf-8').strip()
    files={name:(ROOT/path).read_text(encoding='utf-8') for name,path in {
        'CrewRackTarget':'crew/backend/CrewRackTarget.java','CrewRackGps':'bread/cannon/CrewRackGps.java',
        'CrewRackGpsScope':'bread/cannon/CrewRackGpsScope.java','ContraptionSnapshots':'contraption/ContraptionSnapshots.java'}.items()}
    files['RackGpsTest']=TEST
    with tempfile.TemporaryDirectory(prefix='crew-rack-gps-') as tmp:
        sources=[]
        for name,body in S.items():
            package,simple=name.rsplit('.',1);p=Path(tmp)/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
            p.write_text('package '+package+';\n'+body,encoding='utf-8');sources.append(str(p))
        for name,body in files.items():
            p=Path(tmp)/(name+'.java');p.write_text(body,encoding='utf-8');sources.append(str(p))
        compile_cmd=['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,*sources]
        r=subprocess.run(compile_cmd,capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        cmd=['java','-cp',tmp+os.pathsep+cp,B+'bread.cannon.RackGpsTest']
        r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
        for name,old,new in [
            ('CrewRackGps','MissileGuidanceSystem.releaseToBreadGps(projectile);',''),
            ('CrewRackGps','if(!prepare(level,source,projectile)) return false;',''),
            ('CrewRackTarget','if(data.contains(DIMENSION) && !data.getString(DIMENSION).equals(dimension)) return null;',''),
            ('CrewRackTarget','entity.setBlock(local,info);',''),
            ('CrewRackTarget','heavy.type.guided || heavy.type.glide()','heavy.type.guided'),
        ]:
            assert old in files[name];p=Path(tmp)/(name+'.java');p.write_text(files[name].replace(old,new,1),encoding='utf-8')
            r=subprocess.run(['javac','-encoding','UTF-8','-cp',tmp+os.pathsep+cp,'-d',tmp,str(p)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
            r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(name,old,r.stdout,r.stderr)
            print('KILLED',name,old[:80]);p.write_text(files[name],encoding='utf-8')
            r=subprocess.run(['javac','-encoding','UTF-8','-cp',tmp+os.pathsep+cp,'-d',tmp,str(p)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr

if __name__=='__main__':main()
