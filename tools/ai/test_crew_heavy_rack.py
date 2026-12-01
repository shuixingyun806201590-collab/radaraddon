"""Execute shipping heavy-bomb factory, carried dispatch branch and spawnOf geometry.
Registry/entity/world/transform boundaries are doubles. This does not simulate flight.
"""
from pathlib import Path
import os,subprocess,tempfile
from test_crew_rack_gps import S as BASE,ROOT,B,CP_FILE,method

S=dict(BASE)
S['net.minecraft.world.level.block.state.BlockState']=S['net.minecraft.world.level.block.state.BlockState'].replace('public byte kind=5;', 'public byte kind=5;public net.minecraft.core.Direction facing=net.minecraft.core.Direction.NORTH;')
S[B+'LaserPodRackScan']=S[B+'LaserPodRackScan'].replace('public Slot(int n){this(n,(byte)5);}', 'public Slot(int n){this(n,(byte)5);}public boolean loaded(){return count>0;}').replace('new Slot(s.ammo):null','new Slot(s.ammo,s.kind):null').replace('public static int mode,','public static boolean isBombKind(byte k){return k==3||k==6||k==23;}public static int mode,')
S[B+'eo.OpticalWeaponService']=S[B+'eo.OpticalWeaponService'].replace('public static final String NBT_PRESET=', 'public static final String NBT_CONTEXT="radaraddon_eo_context_v1";public static final String NBT_PRESET=')
S[B+'munitions.heavy.HeavyBombEntity']='''public class HeavyBombEntity extends net.minecraft.world.entity.projectile.AbstractArrow {
 public HeavyBombType type;public double x,y,z;public HeavyBombEntity(Object t,net.minecraft.server.level.ServerLevel l){super(l);}
 public void setKind(HeavyBombType t){type=t;}public HeavyBombType kind(){return type;}
 public void setPos(double a,double b,double c){x=a;y=b;z=c;}}'''
S[B+'munitions.heavy.HeavyBombRegistry']='''public class HeavyBombRegistry {public static final HeavyBombRegistry BOMB=new HeavyBombRegistry();public Object get(){return this;}}'''
S[B+'bread.procedures.RackVsLaunch']=S[B+'bread.procedures.RackVsLaunch'].replace('public class RackVsLaunch {','''public class RackVsLaunch {
 public static final double BOMB_ALONG=.15,BOMB_DROP_Y=-.55;
 public static void tagBombDrop(net.minecraft.world.entity.Entity e,net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,RackLaunchSpawn launch){e.getPersistentData().putBoolean("testDropPrepared",true);}''')
S['com.simibubi.create.content.contraptions.AbstractContraptionEntity']=S['com.simibubi.create.content.contraptions.AbstractContraptionEntity'].replace('public boolean isRemoved()', '''public net.minecraft.world.phys.Vec3 toGlobalVector(net.minecraft.world.phys.Vec3 p,float t){return p.add(100,20,300);}public boolean isRemoved()''')
S[B+'cannon.CannonScopeAttachments']='''public class CannonScopeAttachments {public static net.minecraft.world.phys.Vec3 ensureWorldCoords(Object l,Object p,net.minecraft.world.phys.Vec3 v){return v.add(1000,0,0);}}'''
S[B+'bread.cannon.MountableWeaponRack']='''public class MountableWeaponRack {public static net.minecraft.core.Direction facing(net.minecraft.world.level.block.state.BlockState s){return s.facing;}}'''
heavy=(ROOT/'munitions/heavy/HeavyBombDrop.java').read_text(encoding='utf-8')
umpk=(ROOT/'munitions/heavy/UmpkFlight.java').read_text(encoding='utf-8')
S[B+'munitions.heavy.HeavyBombDrop']='''import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;
 import net.minecraft.nbt.CompoundTag;import com.yourname.radaraddon.bread.procedures.*;
 public class HeavyBombDrop {%CREATE%}'''.replace('%CREATE%',method(heavy,'public static HeavyBombEntity create('))
S[B+'munitions.heavy.UmpkFlight']='''import net.minecraft.nbt.CompoundTag;import net.minecraft.world.phys.Vec3;
 import com.yourname.radaraddon.airborne.AirbornePgBoard;import com.yourname.radaraddon.eo.OpticalWeaponService;import com.yourname.radaraddon.MissileGuidanceSystem;
 public class UmpkFlight {private static void rememberHeading(HeavyBombEntity e){}%METHODS%}'''.replace('%METHODS%',method(umpk,'public static void prepare(')+method(umpk,'public static boolean hasGps('))
access=(ROOT/'bread/cannon/ContraptionRackAccess.java').read_text(encoding='utf-8')
S[B+'bread.cannon.ContraptionRackAccess']='''import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.Vec3;
 import com.yourname.radaraddon.LaserPodRackScan;import com.yourname.radaraddon.bread.procedures.*;import com.yourname.radaraddon.cannon.CannonScopeAttachments;
 public class ContraptionRackAccess {
 public static net.minecraft.world.level.block.entity.BlockEntity blockEntityAt(ServerLevel l,BlockPos p){return l.cells.get(p);}
 %METHOD%}'''.replace('%METHOD%',method(access,'private static RackLaunchSpawn spawnOf(').replace('private static','public static',1))
spawn=method((ROOT/'bread/cannon/RackMunitionLaunch.java').read_text(encoding='utf-8'),'public static boolean spawn(')
# Compile the unchanged dispatch prefix; reaching the legacy common-class factory is an observable failure.
prefix=spawn[:spawn.index('\t\tAbstractArrow arrow =')]
S[B+'bread.cannon.RackMunitionLaunch']='''import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;
 import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.level.block.entity.BlockEntity;
 import com.yourname.radaraddon.LaserPodRackScan;import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
 public class RackMunitionLaunch {static void play(Object l,Object b,byte k){}%PREFIX%throw new AssertionError("heavy fell through to common projectile");}}'''.replace('%PREFIX%',prefix)
TEST='''package com.yourname.radaraddon.bread.cannon;
import com.yourname.radaraddon.munitions.heavy.*;import net.minecraft.core.*;import net.minecraft.server.level.*;
import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.block.entity.*;import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
public class HeavyRackTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 public static void main(String[] args){
  for(var type:HeavyBombType.values())for(var facing:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST})for(boolean accepted:new boolean[]{false,true}){
   var l=new ServerLevel();l.admit=accepted;var original=new BlockPos(200,64,300);var local=new BlockPos(2,3,4);
   var state=new BlockState(new HeavyBombRackBlock(type),1);state.facing=facing;state.kind=(byte)(type.glide()?3:type.guided?6:23);
   var be=new BlockEntity(local,state);be.getPersistentData().putBoolean("坐标模式",true);be.getPersistentData().putDouble("target_x",17);be.getPersistentData().putDouble("target_y",64);be.getPersistentData().putDouble("target_z",-31);l.cells.put(original,be);
   var ace=new AbstractContraptionEntity(l);var info=new StructureBlockInfo(local,state,be.saveWithFullMetadata());var hit=new ContraptionRackHit(ace,ace.c,local,info,original);
   var launch=ContraptionRackAccess.spawnOf(l,hit,state.kind);
   var expected=new Vec3(local.getX()+.5+facing.getStepX()*type.rackMid+1100,local.getY()+9.0/16.0-type.rackHeight+20,local.getZ()+.5+facing.getStepZ()*type.rackMid+300);
   ok(launch.pos().distanceTo(expected)<1e-10,"native heavy model center transformed from carried local origin "+type+facing);
   ok(RackMunitionLaunch.spawn(l,state,launch,original)==accepted&&l.adds==1,"native admission preserved "+type);
   ok(l.last instanceof HeavyBombEntity&&((HeavyBombEntity)l.last).kind()==type,"exact type; no earth-penetrator/laser/freefall alias "+type);
   var bomb=(HeavyBombEntity)l.last;var n=bomb.getPersistentData();ok(bomb.x==launch.x()&&bomb.y==launch.y()&&bomb.z==launch.z()&&n.getFloat("radaraddon_ep_budget")==type.ironLayers&&n.getBoolean("testDropPrepared"),"original drop/budget initialized "+type);
   ok(n.getBoolean("坐标模式")== (type.guided||type.glide())&&(!n.getBoolean("坐标模式")||n.getDouble("target_x")==17)&&n.getBoolean("radaraddon_gps_only")==type.glide(),"original physical guidance preserved "+type);
   ok(state.ammo==1&&be.getPersistentData().getDouble("target_x")==17,"factory/admission do not consume or edit source; caller commits only success");
   l.cells.remove(original);ok(!RackMunitionLaunch.spawn(l,state,launch,original)&&l.adds==1,"missing source never default-creates a loaded heavy bomb");
  }
  System.out.println("PASS "+checks+" native heavy factory/carried dispatch/spawn geometry checks (explicit registry/entity/transform boundaries)");
 }
}'''

def main():
    cp=CP_FILE.read_text(encoding='utf-8').strip()
    with tempfile.TemporaryDirectory(prefix='crew-heavy-rack-') as tmp:
        sources=[str(ROOT/('bread/cannon/'+name+'.java')) for name in ['ContraptionRackHit','RackNativeFire','RackNativeShot','CrewRackGps','CrewRackGpsScope']]
        for name,body in {**S,B+'bread.cannon.HeavyRackTest':TEST.split('\n',1)[1]}.items():
            package,simple=name.rsplit('.',1);p=Path(tmp)/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
            p.write_text('package '+package+';\n'+body,encoding='utf-8');sources.append(str(p))
        r=subprocess.run(['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,*sources],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        r=subprocess.run(['java','-cp',tmp+os.pathsep+cp,B+'bread.cannon.HeavyRackTest'],capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
        original=S[B+'bread.cannon.ContraptionRackAccess'];old='along = heavy.type.rackMid;';assert old in original
        p=Path(tmp)/(B.replace('.','/')+'bread/cannon/ContraptionRackAccess.java');p.write_text('package '+B+'bread.cannon;\n'+original.replace(old,'along = .15;'),encoding='utf-8')
        r=subprocess.run(['javac','-encoding','UTF-8','-cp',tmp+os.pathsep+cp,'-d',tmp,str(p)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        r=subprocess.run(['java','-cp',tmp+os.pathsep+cp,B+'bread.cannon.HeavyRackTest'],capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(r.stdout,r.stderr)
        print('KILLED generic heavy carried mount center')

if __name__=='__main__':main()
