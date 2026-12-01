"""Shipping native platform servo bridge with ICannonAccess/Create/VS boundary doubles; no game runtime claim."""
import os,subprocess,tempfile
from pathlib import Path
from test_crew_ordinance import S,ROOT,B

STUBS=dict(S)
# This bench tests the platform only; no model, native projectile or inventory classes are loaded.
STUBS={k:v for k,v in STUBS.items() if not k.startswith((B+'ordnance.',B+'diag.',B+'bread.'))}
STUBS[B+'vs2.VsPhysics']=STUBS[B+'vs2.VsPhysics'].replace('public static boolean ship;','''public static boolean ship;public static net.minecraft.world.phys.Vec3 omega=net.minecraft.world.phys.Vec3.ZERO;
 public static Vec3 directionToLocal(Object s,Vec3 p,boolean r){return ship?new Vec3(p.z,p.y,-p.x):p;}
 public static Vec3 angularVelocity(Object s){return omega;}''')
STUBS['net.minecraft.world.level.block.entity.BlockEntity']=STUBS['net.minecraft.world.level.block.entity.BlockEntity'].replace('public boolean isRemoved()', 'public net.minecraft.world.level.Level getLevel(){return level;}public boolean isRemoved()')
STUBS['net.minecraft.core.Direction']=STUBS['net.minecraft.core.Direction'].replace('public enum Axis','public int getStepX(){return getNormal().x();}public int getStepY(){return getNormal().y();}public int getStepZ(){return getNormal().z();}public enum Axis')
STUBS['net.minecraft.util.Mth']=STUBS['net.minecraft.util.Mth'].replace('public static int clamp','public static float wrapDegrees(float f){f%=360;if(f>=180)f-=360;if(f< -180)f+=360;return f;}public static int clamp')
STUBS['com.simibubi.create.content.contraptions.AbstractContraptionEntity']=STUBS['com.simibubi.create.content.contraptions.AbstractContraptionEntity'].replace('public ServerLevel level()','public net.minecraft.world.level.Level level()')
STUBS.update({
'com.verr1.taov.mixinduck.ICannonAccess':'''public interface ICannonAccess {
 boolean taov$isAssembled();float taov$getYaw();float taov$getPitch();net.minecraft.core.Direction taov$getInitialDirection();
 rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity taov$getYawInterface();
 rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity taov$getPitchInterface(); }''',
'rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity':'public class CannonMountInterfaceBlockEntity {public float speed;public void setSpeed(float f){speed=f;}}',
'rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption':'public class MountedBigCannonContraption extends com.simibubi.create.content.contraptions.Contraption {}',
'rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption':'public class MountedAutocannonContraption extends com.simibubi.create.content.contraptions.Contraption {}',
B+'ordnance.OrdinanceKind':'''public enum OrdinanceKind {MOTOR;public static OrdinanceKind of(net.minecraft.world.level.block.state.BlockState s){return s.getBlock() instanceof Engine?MOTOR:null;}public static class Engine extends net.minecraft.world.level.block.Block{}}''',
B+'ordnance.OrdinanceTelNestOps':'''public class OrdinanceTelNestOps {
 public static OrdinanceTelBlockEntity primary;public static com.simibubi.create.content.contraptions.AbstractContraptionEntity rootOf(com.simibubi.create.content.contraptions.AbstractContraptionEntity e){return e;}
 public static OrdinanceTelBlockEntity primaryOf(Object e){return primary;}
 public static java.util.List<com.simibubi.create.content.contraptions.AbstractContraptionEntity> children=java.util.List.of();public static java.util.List<com.simibubi.create.content.contraptions.AbstractContraptionEntity> tree(Object r){return children;}}''',
B+'crew.CrewGun':'public class CrewGun {public static net.minecraft.core.BlockPos held;public static boolean crewOwnsMount(Object l,net.minecraft.core.BlockPos pos){return held!=null&&held.equals(pos);}}',
B+'cannon.CannonScopeInteract':'public class CannonScopeInteract {public static net.minecraft.core.BlockPos mount;public static net.minecraft.core.BlockPos mountFromPoce(Object p){return mount;}}',
'rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity':'public class PitchOrientedContraptionEntity extends com.simibubi.create.content.contraptions.AbstractContraptionEntity {public PitchOrientedContraptionEntity(net.minecraft.server.level.ServerLevel l){super(l);}}',
B+'ordnance.OrdinanceTelGunner':'public class OrdinanceTelGunner {public static boolean hand;public static boolean hasGunner(Object p){return hand;}}',
B+'cannon.CannonScopeAim':'''public class CannonScopeAim {public static com.simibubi.create.content.contraptions.AbstractContraptionEntity source;public static com.simibubi.create.content.contraptions.AbstractContraptionEntity contraptionOf(Object o){return source;}}''',
B+'ordnance.OrdinanceTelBlockEntity':'''public class OrdinanceTelBlockEntity extends PlatformMount {
 public com.simibubi.create.content.contraptions.AbstractContraptionEntity source;public float cmdYaw,cmdPitch;
 public com.simibubi.create.content.contraptions.AbstractContraptionEntity moved(){return source;}
 public void taov$setYaw(float n){cmdYaw=n;}public void taov$setPitch(float n){cmdPitch=n;} }''',
B+'ordnance.PlatformMount':'''public class PlatformMount extends net.minecraft.world.level.block.entity.BlockEntity implements com.verr1.taov.mixinduck.ICannonAccess {
 public boolean assembled=true;public float yaw=100,pitch=20;public net.minecraft.core.Direction face=net.minecraft.core.Direction.NORTH;
 public final rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity yi=new rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity(),pi=new rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity();
 public PlatformMount(){super(null,net.minecraft.core.BlockPos.ZERO,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());}
 public boolean taov$isAssembled(){return assembled;}public float taov$getYaw(){return yaw;}public float taov$getPitch(){return pitch;}public net.minecraft.core.Direction taov$getInitialDirection(){return face;}
 public rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity taov$getYawInterface(){return yi;}
 public rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity taov$getPitchInterface(){return pi;} }''',
})
TEST='''package com.yourname.radaraddon.ordnance;
import net.minecraft.core.*;import net.minecraft.world.phys.Vec3;import net.minecraft.server.level.ServerLevel;
import com.yourname.radaraddon.vs2.VsPhysics;import com.yourname.radaraddon.cannon.CannonScopeAim;import com.simibubi.create.content.contraptions.*;
public class PlatformTest {
 static int n;static void ok(boolean b,String m){n++;if(!b)throw new AssertionError(m);}static boolean near(double a,double b){return Math.abs(a-b)<.0001;}
 public static void main(String[] args){
 for(Direction d:Direction.values())for(boolean ship:new boolean[]{false,true}){
  VsPhysics.ship=ship;var m=new PlatformMount();m.face=d;var axis=new Vec3(0,0,1);
  VsPhysics.omega=new Vec3(0,.1,0);ok(OrdinancePlatform.aim(m,1,axis,axis),"native CBC controller accepted");
  ok(near(m.yi.speed,-Math.toDegrees(.1))&&near(m.pi.speed,0),"aligned gun keeps original yaw-rate compensation");
  VsPhysics.omega=Vec3.ZERO;OrdinancePlatform.aim(m,1,new Vec3(0,1,1),axis);
  boolean flip=(d.getStepX()+d.getStepY()+d.getStepZ()>0)==(d.getStepX()!=0);
  ok(near(m.pi.speed,flip?100:-100),"original pitch polarity and rate cap for all six mount faces");
  OrdinancePlatform.stop(m);ok(m.yi.speed==0&&m.pi.speed==0,"release stops both CBC interfaces");
  m.assembled=false;ok(!OrdinancePlatform.aim(m,1,axis,axis),"unassembled controller rejected");
 }
 VsPhysics.ship=false;var tel=new OrdinanceTelBlockEntity();
 OrdinancePlatform.aim(tel,1,new Vec3(0,0,1),new Vec3(1,0,0));
 ok(near(tel.cmdYaw,190)&&near(tel.cmdPitch,20),"selected tube offset corrected relative to TEL baked rest pose");
 OrdinancePlatform.stop(tel);ok(tel.cmdYaw==tel.yaw&&tel.cmdPitch==tel.pitch,"TEL stop holds actual angles");
 var l=new ServerLevel();tel.level=l;tel.source=new AbstractContraptionEntity(l);var child=new AbstractContraptionEntity(l);OrdinanceTelNestOps.children=java.util.List.of(child,tel.source);
 ok(OrdinancePlatform.sources(tel).size()==2,"native source tree de-duplicated");
 child.removed=true;ok(OrdinancePlatform.sources(tel).size()==1,"removed child rejected");child.removed=false;
 var foreign=new AbstractContraptionEntity(new ServerLevel());OrdinanceTelNestOps.children=java.util.List.of(foreign);ok(OrdinancePlatform.sources(tel).size()==1,"foreign level rejected");
 l.live=false;ok(OrdinancePlatform.sources(tel).isEmpty(),"FakeLevel never scanned");
 l.live=true;var p=new rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity(l);
 ok(!OrdinancePlatform.crewOwned(p),"unheld native launcher stays usable");
 com.yourname.radaraddon.cannon.CannonScopeInteract.mount=new BlockPos(10,10,10);com.yourname.radaraddon.crew.CrewGun.held=new BlockPos(10,10,10);
 ok(OrdinancePlatform.crewOwned(p),"native CBC redstone yields to actual selected controller");
 com.yourname.radaraddon.cannon.CannonScopeInteract.mount=null;OrdinanceTelNestOps.primary=tel;com.yourname.radaraddon.crew.CrewGun.held=tel.getBlockPos();
 ok(OrdinancePlatform.crewOwned(p),"nested native launcher yields to parent TEL hold");
 System.out.println("PASS "+n+" production CBC/TEL source and native servo checks (explicit dependency doubles)");
 }
}'''

def main():
    cp=Path('C:/Users/3k9s/.codex/build-cache/radar-import-1201/racks-classpath.txt').read_text(encoding='utf-8').strip()
    with tempfile.TemporaryDirectory(prefix='crew-ordinance-platform-') as tmp:
        sources=[]
        for name,body in STUBS.items():
            package,simple=name.rsplit('.',1);p=Path(tmp)/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True);p.write_text(f'package {package};\n{body}',encoding='utf-8');sources.append(str(p))
        p=Path(tmp)/'PlatformTest.java';p.write_text(TEST,encoding='utf-8');sources.append(str(p))
        sources += [str(ROOT/n) for n in ['ordnance/OrdinancePlatform.java','ai/ground/gun/GroundMountServo.java','ai/ground/gun/GroundGunFrame.java']]
        r=subprocess.run(['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,*sources],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        r=subprocess.run(['java','-cp',tmp+os.pathsep+cp,B+'ordnance.PlatformTest'],capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr

if __name__=='__main__':main()
