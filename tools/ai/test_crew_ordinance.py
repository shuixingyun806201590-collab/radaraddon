"""Shipping exact scan/build/mount/launch transaction, with explicit MC/Create/VS/spawn doubles.

This does not run Forge, native ballistics, renderer or network transport. Launch admission,
rail seating, effects and ship transforms are recorded boundary doubles. Kind's nonvisual
methods and Launch.tryFireExact are extracted verbatim; Scan/Layout/Build/Mount compile whole.
"""
from pathlib import Path
import re, subprocess, tempfile
from test_munition_terrain import java_tools
from test_crew_quad_mount import STUBS as COMMON

ROOT=Path(__file__).resolve().parents[2]/'src/main/java/com/yourname/radaraddon'
B='com.yourname.radaraddon.'
S={k:v for k,v in COMMON.items() if not k.startswith((B+'quad.',B+'ordnance.'))}
S.update({
'javax.annotation.Nullable':'public @interface Nullable {}',
'org.jetbrains.annotations.Nullable':'public @interface Nullable {}',
'net.minecraft.core.BlockPos':'''public record BlockPos(int x,int y,int z) {
 public static final BlockPos ZERO=new BlockPos(0,0,0);public BlockPos immutable(){return this;}
 public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}
 public long asLong(){return ((long)x<<40)^((long)y<<20)^z;}
 public BlockPos relative(Direction d){return relative(d,1);}public BlockPos relative(Direction d,int n){var a=d.getNormal();return new BlockPos(x+n*a.x,y+n*a.y,z+n*a.z);}
 public BlockPos offset(BlockPos p){return new BlockPos(x+p.x,y+p.y,z+p.z);} }''',
'net.minecraft.world.level.LevelAccessor':'public interface LevelAccessor {}',
'net.minecraft.world.level.Level':'''import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.entity.BlockEntity;import net.minecraft.world.level.block.state.BlockState;
 public class Level implements LevelAccessor {public boolean live=true;public final java.util.Map<BlockPos,BlockEntity> cells=new java.util.HashMap<>();
 public final java.util.Map<BlockPos,BlockState> states=new java.util.HashMap<>();public BlockPos unloaded;public int writes,unloadedReads;
 public boolean hasChunkAt(BlockPos p){return !p.equals(unloaded);}public BlockState getBlockState(BlockPos p){if(!hasChunkAt(p))unloadedReads++;return states.getOrDefault(p,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());}
 public void setBlock(BlockPos p,BlockState s,int flags){writes++;states.put(p,s);cells.remove(p);}
 public void sendBlockUpdated(BlockPos p,Object a,Object b,int flags){writes++;} }''',
'net.minecraft.server.level.ServerLevel':'''public class ServerLevel extends net.minecraft.world.level.Level {
 public boolean admit=true;public int admissions;public com.yourname.radaraddon.ordnance.OrdinanceMissileEntity spawned;
 public boolean addFreshEntity(com.yourname.radaraddon.ordnance.OrdinanceMissileEntity m){admissions++;if(admit)spawned=m;return admit;} }''',
'net.minecraft.server.level.ServerPlayer':'public class ServerPlayer {}',
'net.minecraft.world.level.block.Block':'''public class Block {public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(this);} }''',
'net.minecraft.world.level.block.Blocks':'public class Blocks {public static final Block AIR=new Block();}',
'net.minecraft.world.level.block.state.BlockState':'''public class BlockState {
 private final net.minecraft.world.level.block.Block block;public BlockState(net.minecraft.world.level.block.Block b){block=b;}
 public net.minecraft.world.level.block.Block getBlock(){return block;}public boolean hasProperty(Object k){return false;}
 public <T>T getValue(Key<T> k){return null;}public static class Key<T>{} }''',
'net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock':'public class FaceAttachedHorizontalDirectionalBlock {public static final Object FACE=new Object();}',
'net.minecraft.world.level.block.HorizontalDirectionalBlock':'public class HorizontalDirectionalBlock {public static final Object FACING=new Object();}',
'net.minecraft.util.Mth':'public class Mth {public static float clamp(float x,float a,float b){return Math.max(a,Math.min(b,x));}public static int clamp(int x,int a,int b){return Math.max(a,Math.min(b,x));}}',
B+'world.ExistingBlockEntities':'''public class ExistingBlockEntities {public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return l.hasChunkAt(p)?l.cells.get(p):null;}}''',
B+'vs2.VsPhysics':'''import net.minecraft.world.phys.Vec3;public class VsPhysics {
 public static boolean ship;public static Object shipAt(Object l,Object p){return ship?new Object():null;}
 public static boolean isLiveLevel(net.minecraft.world.level.Level l){return l!=null&&l.live;}
 public static Vec3 pointToWorld(Object s,Vec3 p,boolean r){return new Vec3(1000-p.y,2000+p.x,p.z+3000);} }''',
B+'cannon.CannonScopeAim':'''public class CannonScopeAim {public static boolean isMount(Object o){return false;}
 public static com.simibubi.create.content.contraptions.AbstractContraptionEntity contraptionOf(Object o){return null;} }''',
B+'bread.cannon.MountedOrdinanceContraption':'public class MountedOrdinanceContraption extends com.simibubi.create.content.contraptions.Contraption {}',
B+'ordnance.OrdinancePartBlock':'''public class OrdinancePartBlock extends net.minecraft.world.level.block.Block {
 final OrdinanceKind kind;public OrdinancePartBlock(OrdinanceKind k){kind=k;}public OrdinanceKind kind(){return kind;}
 public static net.minecraft.core.Direction launchAxis(Object s){return net.minecraft.core.Direction.NORTH;} }''',
B+'ordnance.OrdinanceCoreBlock':'public class OrdinanceCoreBlock extends OrdinancePartBlock {public OrdinanceCoreBlock(){super(OrdinanceKind.CORE);}}',
B+'ordnance.OrdinanceRailBlock':'public class OrdinanceRailBlock extends net.minecraft.world.level.block.Block {}',
B+'ordnance.OrdinanceBallisticPylonBlock':'public class OrdinanceBallisticPylonBlock extends net.minecraft.world.level.block.Block {}',
B+'ordnance.OrdinanceCoreBlockEntity':'''public class OrdinanceCoreBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public OrdinanceCoreBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){super(null,p,s);} }''',
B+'ordnance.OrdinanceTankBlockEntity':'''public class OrdinanceTankBlockEntity extends OrdinanceCoreBlockEntity {
 public static final int LEGACY_HE=5000;public int quota=10000,fuel=10000,he=10000;
 public OrdinanceTankBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){super(p,s);}
 public int dieselQuota(){return quota;}public int dieselFilled(){return fuel;}public int heQuota(){return he;} }''',
B+'ordnance.OrdinanceEngineBlockEntity':'''public class OrdinanceEngineBlockEntity extends OrdinanceCoreBlockEntity {
 public OrdinanceEngineBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){super(p,s);}
 public float midAccel(){return 2;}public float termAccel(){return 3;} }''',
B+'GuidanceMode':'public enum GuidanceMode {PROPORTIONAL,LEAD}',
B+'RadarAddonMod':'public class RadarAddonMod {public static final java.util.function.Supplier<Object> ORDINANCE_MISSILE=()->null;}',
'net.minecraft.world.entity.projectile.AbstractArrow':'public class AbstractArrow {public enum Pickup {DISALLOWED}}',
B+'ordnance.OrdinanceMissileEntity':'''public class OrdinanceMissileEntity {
 public Object owner;public byte[] kinds;public boolean lit;public int mask;public net.minecraft.world.phys.Vec3 spawn,axis;
 public net.minecraft.world.entity.projectile.AbstractArrow.Pickup pickup;private final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();
 public OrdinanceMissileEntity(Object t,Object l){}public void setOwner(Object o){owner=o;}public void setLayout(byte[] b){kinds=b;}
 public void setLegacyMask(int n){mask=n;}public void setSilent(boolean x){}public void setBaseDamage(int x){}public void setKnockback(int x){}public void setNoGravity(boolean x){}public void setCritArrow(boolean x){}
 public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}public void setEngineLit(boolean x){lit=x;} }''',
B+'munitions.TaovHeBlast':'public class TaovHeBlast {public static final float MAX_SHELL_POWER=100;public static final String NBT_AI_HE="hePower";}',
B+'BreadMissileVsSafety':'public class BreadMissileVsSafety {public static final String NBT_MUZZLE_DX="mx",NBT_MUZZLE_DY="my",NBT_MUZZLE_DZ="mz";}',
B+'ordnance.OrdinanceLook':'public class OrdinanceLook {public static int maskFromStates(java.util.function.Function<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState> at,java.util.List<net.minecraft.core.BlockPos> ps){return ps.size();}}',
B+'diag.RadarDiagGate':'public class RadarDiagGate {public static boolean on(){return false;}}',
B+'diag.RadarDiagWeapons':'public class RadarDiagWeapons {public static void launch(Object m){}}',
B+'bread.cannon.ContraptionRackAccess':'public class ContraptionRackAccess {public static void recordSpawnWorld(Object l,Object p,Object w){}}',
B+'ordnance.OrdinanceFlightAudio':'public class OrdinanceFlightAudio {public static void playLaunch(Object l,Object p){}}',
B+'ordnance.OrdinanceLaunchDust':'public class OrdinanceLaunchDust {public static void burst(Object l,Object p){}}',
})
S['net.minecraft.core.Direction']+= ''
S['net.minecraft.core.Direction']=S['net.minecraft.core.Direction'].replace('public enum Axis', '''public Direction getOpposite(){return switch(this){case UP->DOWN;case DOWN->UP;case NORTH->SOUTH;case SOUTH->NORTH;case EAST->WEST;default->EAST;};}
 public static Direction getNearest(int x,int y,int z){return x!=0?x>0?EAST:WEST:y!=0?y>0?UP:DOWN:z>0?SOUTH:NORTH;}
 public enum Axis''')
S['net.minecraft.world.phys.Vec3']=S['net.minecraft.world.phys.Vec3'].replace('public double dot', 'public double distanceToSqr(Vec3 p){return subtract(p).lengthSqr();}public double dot')
S['net.minecraft.nbt.CompoundTag']=S['net.minecraft.nbt.CompoundTag'].replace('public void putDouble','''public boolean contains(String s){return containsKey(s);}
 public void putLong(String s,long v){put(s,v);}public long getLong(String s){return ((Number)getOrDefault(s,0L)).longValue();}
 public void putString(String s,String v){put(s,v);}public String getString(String s){return (String)getOrDefault(s,"");}
 public void putFloat(String s,float v){put(s,v);}public float getFloat(String s){return ((Number)getOrDefault(s,0f)).floatValue();}
 public void putByte(String s,byte v){put(s,v);}public byte getByte(String s){return ((Number)getOrDefault(s,(byte)0)).byteValue();}
 public void putDouble''')
S['net.minecraft.world.level.block.entity.BlockEntity']=S['net.minecraft.world.level.block.entity.BlockEntity'].replace('protected BlockPos worldPosition;', 'private final CompoundTag data=new CompoundTag();public CompoundTag getPersistentData(){return data;}protected BlockPos worldPosition;').replace('return saveWithoutMetadata();','var n=saveWithoutMetadata();n.put("ForgeData",data.copy());return n;')
S['com.simibubi.create.content.contraptions.Contraption']=S['com.simibubi.create.content.contraptions.Contraption'].replace('public Actor getActorAt','public java.util.Collection<Actor> getActors(){return actors.values();}public Actor getActorAt').replace('public void setLeft','public StructureBlockInfo getLeft(){return info;}public void setLeft')
keys=set(re.findall(r'OrdinanceBallisticFlight\.(NBT_\w+)',(ROOT/'ordnance/OrdinanceBuild.java').read_text(encoding='utf-8')+(ROOT/'ordnance/OrdinanceMount.java').read_text(encoding='utf-8')))|{'NBT_LX','NBT_LY','NBT_LZ','NBT_PF','NBT_ENG'}
S[B+'ordnance.OrdinanceBallisticFlight']='public class OrdinanceBallisticFlight {public static final double RANGE_M=24000;'+''.join(f'public static final String {k}="{k}";' for k in sorted(keys))+'}'

def method(source,signature):
    start=source.index(signature);i=source.index('{',start);depth=1;j=i+1
    while depth:
        depth+=(source[j]=='{')-(source[j]=='}');j+=1
    return source[start:j]

SHIM='''package com.yourname.radaraddon.ordnance;
import javax.annotation.Nullable;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.CompoundTag;import net.minecraft.world.entity.projectile.AbstractArrow;import com.yourname.radaraddon.*;
import com.yourname.radaraddon.munitions.TaovHeBlast;import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
public class OrdinanceLaunch {
 public static final float HE_BASE=14,HE_PER_CHARGE=8,HE_PER_FILLER=6;
 %POWER%
 public static float hePowerFromYield(int h){return hePowerFromYield(h,0);}
 static boolean busy;static boolean beginFire(Object l){if(busy)return false;busy=true;return true;}static void endFire(Object l){busy=false;}
 static Vec3 samPitchOver(Object l,Vec3 c,Vec3 a,Object p){return a;}static Vec3 pinSpawnOnRail(Object l,Vec3 c){return c;}
 static void seatOnRail(OrdinanceMissileEntity m,Object l,Object h,Vec3 p,Vec3 a){m.spawn=p;m.axis=a;}static Vec3 padOf(Object m,Vec3 p,Vec3 a){return p;}
 static void copyGps(CompoundTag src,CompoundTag dst,Object level){dst.putAll(src);}
 static void stampPlan(OrdinanceMissileEntity m,Vec3 p,OrdinanceFirePlan plan){m.getPersistentData().putByte(OrdinanceBallisticFlight.NBT_PF,plan==null?0:plan.profile);}
 static void writeAim(CompoundTag n,Vec3 p){n.putDouble("target_x",p.x);n.putDouble("target_y",p.y);n.putDouble("target_z",p.z);}
 static void stampIff(Object l,Object m){}static void pinYardAfterBreak(Object l,Object p){}static void reassertWorldSpawn(Object l,Object m,Object p){}
 %METHOD%
}'''
SHIM=SHIM.replace('%POWER%',method((ROOT/'ordnance/OrdinanceLaunch.java').read_text(encoding='utf-8'),'public static float hePowerFromYield(int heUnits, int fillers)')).replace('import javax.annotation.Nullable;','import javax.annotation.Nullable;import net.minecraft.util.Mth;')

HARNESS='''package com.yourname.radaraddon.ordnance;
import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.entity.BlockEntity;import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import com.simibubi.create.content.contraptions.*;import com.yourname.radaraddon.vs2.VsPhysics;import com.yourname.radaraddon.cannon.CannonScopeAttachments;
public class OrdinanceTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}static void same(Vec3 a,Vec3 b,String why){ok(a!=null&&b!=null&&a.subtract(b).lengthSqr()<1e-9,why);}
 static OrdinanceMount add(ServerLevel l,AbstractContraptionEntity e,BlockPos start,Direction d,OrdinanceKind nose){
 var kinds=new OrdinanceKind[]{OrdinanceKind.MOTOR,OrdinanceKind.CHARGE,OrdinanceKind.FILLER,OrdinanceKind.GUIDE_ARH,nose};
 for(int i=0;i<kinds.length;i++){var p=start.relative(d,i);var state=new OrdinancePartBlock(kinds[i]).defaultBlockState();
 BlockEntity be=i==0?new OrdinanceEngineBlockEntity(p,state):i==1?new OrdinanceTankBlockEntity(p,state):new OrdinanceCoreBlockEntity(p,state);
 if(e==null){l.states.put(p,state);l.cells.put(p,be);}else{var info=new StructureBlockInfo(p,state,be.saveWithFullMetadata());e.c.blocks.put(p,info);e.c.presentBlockEntities.put(p,be);var actor=new Contraption.Actor();actor.setLeft(info);e.c.actors.put(p,actor);}
 }return new OrdinanceMount(l,e,start);}
 public static void main(String[] args){
 for(boolean moving:new boolean[]{false,true})for(boolean ship:new boolean[]{false,true})for(Direction dir:Direction.values())for(var nose:new OrdinanceKind[]{OrdinanceKind.NOSE,OrdinanceKind.NOSE_AP,OrdinanceKind.NOSE_CLUSTER}){
  var l=new ServerLevel();var e=moving?new AbstractContraptionEntity(l):null;VsPhysics.ship=ship;CannonScopeAttachments.ship=ship;
  var m=add(l,e,BlockPos.ZERO,dir,nose);var other=add(l,e,new BlockPos(30,30,30),dir,OrdinanceKind.NOSE);
  var expected=new Vec3(1,2,3);if(moving)expected=new Vec3(17,32,41);if(ship)expected=new Vec3(1000-expected.y,2000+expected.x,expected.z+3000);
  same(m.worldPoint(new Vec3(1,2,3)),expected,"independently calculated moving/ship pose");
  var layout=m.layout();ok(layout!=null&&layout.fromTail.size()==5,"six directions classify exact stack");ok(layout.noseKind()==nose,"actual warhead preserved");
  var b=m.build(layout);ok(b.fuelReady&&b.dieselFilled==10000&&b.rangeM==12000&&b.hePower()==36&&b.midAccel==2&&b.termAccel==3,"native fuel/payload/engine snapshot");
  var tank=(OrdinanceTankBlockEntity)m.block(BlockPos.ZERO.relative(dir));tank.fuel=9999;
  ok(!OrdinanceLaunch.tryFireExact(m,null,null)&&l.admissions==0&&m.present(),"fuel incomplete cannot spawn or consume");tank.fuel=10000;
  m.target(Vec3.ZERO);same(m.target(),Vec3.ZERO,"program real origin");ok(m.programmable(),"core offers GPS");
  if(moving){ok(l.writes==0,"moving programming never writes world at local coordinates");var core=layout.corePos();ok(e.c.blocks.get(core).nbt().getCompound("ForgeData").getBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT),"structure save snapshot contains programming");ok(e.c.getActorAt(core).context.blockEntityData.getCompound("ForgeData").getBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT),"actor snapshot follows programming");}
  m.target(new Vec3(Double.NaN,2,3));same(m.target(),Vec3.ZERO,"invalid programming ignored");m.target(null);ok(m.target()==null,"clear removes GPS");
  var p=new OrdinanceFirePlan();p.gps=Vec3.ZERO;var owner=new ServerPlayer();var center=m.worldPoint(layout.yardCenter);var axis=m.axis(layout);
  l.admit=false;ok(!OrdinanceLaunch.tryFireExact(m,p,owner)&&m.present()&&other.present(),"rejected native spawn preserves both missiles");
  l.admit=true;ok(OrdinanceLaunch.tryFireExact(m,p,owner),"actual native admission commits");
  ok(!m.present()&&m.layout()==null&&other.present()&&other.layout()!=null,"only selected engine/body consumed including local ZERO");
  ok(l.spawned.owner==owner&&l.spawned.kinds[4]==(byte)nose.ordinal()&&l.spawned.mask==5,"operator and original model/warhead selected");
  same(l.spawned.spawn,center,"spawn uses moving and ship transforms");same(l.spawned.axis,axis,"launch uses actual stacked axis");
  var data=l.spawned.getPersistentData();ok(data.getInt(OrdinanceBallisticFlight.NBT_FUEL)==10000&&data.getFloat(OrdinanceBallisticFlight.NBT_MID)==2,"real fuel/engine stamped");
  ok(data.contains("target_x")&&data.getDouble("target_x")==0&&data.getBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT),"world origin stamped explicitly");
  ok(!OrdinanceLaunch.tryFireExact(m,p,owner),"spent selection never falls back to other missile");
  if(moving){ok(OrdinanceScan.scanContraptionExact(e.c,BlockPos.ZERO)==null,"missing selected seed never first fallback");ok(e.c.getActors().size()==5&&e.c.presentBlockEntities.size()==5,"consumed moving actors and BE inventory cleared only on selected missile");e.removed=true;ok(!other.present(),"removed source invalidates weapon");e.removed=false;var foreign=new OrdinanceMount(new ServerLevel(),e,other.engine());ok(!foreign.present(),"cross-level source rejected");}
 }
 VsPhysics.ship=false;CannonScopeAttachments.ship=false;
 var l=new ServerLevel();var m=add(l,null,BlockPos.ZERO,Direction.EAST,OrdinanceKind.NOSE);l.unloaded=new BlockPos(4,0,0);
 ok(m.layout()==null&&l.unloadedReads==0,"loaded-only scan cannot acquire neighbour chunks");l.unloaded=null;l.live=false;ok(m.layout()==null,"FakeLevel rejected");
 var reload=new ServerLevel();var source=new AbstractContraptionEntity(reload);var saved=add(reload,source,BlockPos.ZERO,Direction.SOUTH,OrdinanceKind.NOSE);
 source.c.presentBlockEntities.clear();BlockEntity.loader=(p,s,n)->{
   BlockEntity be=s.getBlock() instanceof OrdinancePartBlock part&&part.kind()==OrdinanceKind.MOTOR?new OrdinanceEngineBlockEntity(p,s):s.getBlock() instanceof OrdinancePartBlock part&&part.kind()==OrdinanceKind.CHARGE?new OrdinanceTankBlockEntity(p,s):new OrdinanceCoreBlockEntity(p,s);
   if(be instanceof OrdinanceTankBlockEntity tank)tank.fuel=1234;
   be.getPersistentData().putAll(n.getCompound("ForgeData"));return be;};
 ok(saved.completeData(saved.layout()),"server NBT-only structure restores actual required BEs");
 ok(saved.build(saved.layout()).dieselFilled==1234&&!OrdinanceLaunch.tryFireExact(saved,null,null),"snapshot fuel cannot become legacy quota-free fallback");
 source.c.presentBlockEntities.clear();var core=saved.layout().corePos();var info=source.c.blocks.get(core);source.c.blocks.put(core,new StructureBlockInfo(core,info.state(),null));
 BlockEntity.loader=null;
 ok(!saved.completeData(saved.layout())&&!OrdinanceLaunch.tryFireExact(saved,null,null),"missing saved required BE rejects shot instead of inventing defaults");
 System.out.println("PASS "+checks+" production exact scan/build/mount/launch checks (explicit platform/spawn doubles)");
 }
}'''

def run(mutation=None):
    javac,java=java_tools()
    with tempfile.TemporaryDirectory(prefix='crew-ordinance-') as tmp:
        work=Path(tmp);sources=[]
        for name,body in S.items():
            package,simple=name.rsplit('.',1);p=work/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True);p.write_text(f'package {package};\n{body}',encoding='utf-8');sources.append(str(p))
        kinds=(ROOT/'ordnance/OrdinanceKind.java').read_text(encoding='utf-8').split('\tpublic BlockState visualState()')[0]+'}\n'
        launch=method((ROOT/'ordnance/OrdinanceLaunch.java').read_text(encoding='utf-8'),'public static boolean tryFireExact(')
        files={n:(ROOT/f'ordnance/{n}.java').read_text(encoding='utf-8') for n in ['OrdinanceScan','OrdinanceLayout','OrdinanceBuild','OrdinanceMount','OrdinanceFirePlan']}
        files.update(OrdinanceKind=kinds,OrdinanceLaunch=SHIM.replace('%METHOD%',launch),OrdinanceTest=HARNESS)
        if mutation:
            name,old,new=mutation;assert old in files[name],old;files[name]=files[name].replace(old,new,1)
        for name,body in files.items():
            p=work/(name+'.java');p.write_text(body,encoding='utf-8');sources.append(str(p))
        sources.append(str(ROOT/'contraption/ContraptionSnapshots.java'))
        build=subprocess.run([javac,'-encoding','UTF-8','-d',str(work),*sources],capture_output=True,text=True,encoding='utf-8')
        if build.returncode:raise RuntimeError(build.stderr)
        return subprocess.run([java,'-cp',str(work),B+'ordnance.OrdinanceTest'],capture_output=True,text=True,encoding='utf-8')

def main():
    result=run();print(result.stdout,end='')
    if result.returncode:raise RuntimeError(result.stderr)
    mutations=[
        ('OrdinanceLaunch','if (!level.addFreshEntity(missile)) return false;','level.addFreshEntity(missile);'),
        ('OrdinanceLaunch','if (!build.fuelReady) return false;',''),
        ('OrdinanceMount','void consume(OrdinanceLayout layout) {\n        for(var pos:layout.fromTail) {','void consume(OrdinanceLayout layout) {\n        for(var pos:layout.fromTail) { if(pos.equals(BlockPos.ZERO)) continue;'),
        ('OrdinanceMount','entity.toGlobalVector(pos,1)','pos'),
        ('OrdinanceScan','level.hasChunkAt(p)\n\t\t\t\t?','true\n\t\t\t\t?'),
        ('OrdinanceScan','if (info == null || info.state() == null || OrdinanceKind.of(info.state()) == null) return null;',
         'if (info == null || info.state() == null || OrdinanceKind.of(info.state()) == null) return scanContraption(contraption,null);'),
        ('OrdinanceLaunch',' || !mount.completeData(layout)',''),
    ]
    for mutation in mutations:
        r=run(mutation);assert r.returncode!=0,mutation
    print(f'PASS {len(mutations)} regression mutants rejected')

if __name__=='__main__':main()
