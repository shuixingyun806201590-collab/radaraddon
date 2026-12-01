"""Production full-size vehicle backend with shipping exact transaction and explicit platform/ownership/radar boundary doubles."""
from pathlib import Path
import os,subprocess,tempfile
from test_crew_ordinance import S,ROOT,B,method,SHIM,HARNESS
from test_crew_quad_backend import STUBS as CREW

STUBS=dict(S)
STUBS.update({k:v for k,v in CREW.items() if k.startswith((B+'crew.',B+'turret.','net.minecraft.network.chat.'))})
STUBS['net.minecraft.core.BlockPos']=STUBS['net.minecraft.core.BlockPos'].replace('record BlockPos(int x,int y,int z) {','''record BlockPos(int x,int y,int z) implements Comparable<BlockPos> {
 public int compareTo(BlockPos p){int n=Integer.compare(y,p.y);if(n==0)n=Integer.compare(z,p.z);return n==0?Integer.compare(x,p.x):n;}
 public BlockPos subtract(BlockPos p){return new BlockPos(x-p.x,y-p.y,z-p.z);}''')
STUBS['net.minecraft.world.phys.Vec3']=STUBS['net.minecraft.world.phys.Vec3'].replace('public Vec3 add(Vec3 p)','public Vec3 add(double x,double y,double z){return add(new Vec3(x,y,z));}public Vec3 add(Vec3 p)')
STUBS['net.minecraft.server.level.ServerLevel']=STUBS['net.minecraft.server.level.ServerLevel'].replace('public boolean admit=true;','public boolean campaign;public long now=100;public long getGameTime(){return now;}public boolean admit=true;')
STUBS[B+'vs2.VsPhysics']=STUBS[B+'vs2.VsPhysics'].replace('public static boolean ship;','public static long shipId(Object s){return 1;}public static boolean ship;')
STUBS[B+'crew.backend.CrewWeaponMounts']=STUBS[B+'crew.backend.CrewWeaponMounts'].replace('public static Object block','public static net.minecraft.world.level.block.entity.BlockEntity block')
STUBS.update({
B+'crew.CrewGun':'''public class CrewGun {public static boolean holds=true;public static void register(CrewGunBackend b,int p){}
 public static boolean crewHolds(Object l,Object p){return holds;}public static net.minecraft.server.level.ServerPlayer mountOperator(Object l,Object p){return new net.minecraft.server.level.ServerPlayer();}}''',
B+'crew.CrewRadar':'''public class CrewRadar {public static boolean installed;public static CrewRadarSession lock;public static boolean equipped(Object l,Object s){return installed;}public static CrewRadarSession locked(Object l,long s){return lock;}}''',
B+'crew.CrewRadarSession':'''public class CrewRadarSession {public final CrewRadarMemory memory=new CrewRadarMemory();}''',
B+'crew.CrewRadarMemory':'''public class CrewRadarMemory {public CrewRadarContact contact;public CrewRadarContact fireContact(long now){return contact!=null&&contact.fresh(now,4)?contact:null;}}''',
B+'crew.backend.CrewScopeRead':'''public class CrewScopeRead {public static boolean hand;public static boolean handHeld(Object l,Object s,Object p){return hand;}}''',
B+'cannon.ScopeTaovBridge':'''public class ScopeTaovBridge {public static final int TAOV_FREE=0,TAOV_AI=1,TAOV_HELD=2;public static int owner;public static int taovHold(Object l,Object p){return owner;}}''',
B+'turret.TurretFrames':'public class TurretFrames {public static Object ringAt(Object l,Object p){return null;}}',
B+'ordnance.OrdinancePlatform':'''import net.minecraft.world.level.block.entity.BlockEntity;import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
 public class OrdinancePlatform {public static boolean hand;public static int aims,stops;public static final java.util.Map<BlockEntity,java.util.List<AbstractContraptionEntity>> roots=new java.util.HashMap<>();
 public static java.util.List<AbstractContraptionEntity> sources(BlockEntity be){return roots.getOrDefault(be,java.util.List.of());}
 public static boolean handHeld(BlockEntity b){return hand;}
 public static boolean aim(Object b,Object s,Object p,Object a){aims++;return true;}public static void stop(Object b){stops++;} }''',
})

TEST='''package com.yourname.radaraddon.ordnance;
import com.yourname.radaraddon.crew.*;import com.yourname.radaraddon.crew.backend.*;import com.yourname.radaraddon.turret.*;
import com.yourname.radaraddon.cannon.ScopeTaovBridge;import com.yourname.radaraddon.ai.ground.gun.GroundGunHold;
import com.simibubi.create.content.contraptions.*;import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.entity.BlockEntity;import net.minecraft.world.level.block.Blocks;import java.util.*;
public class OrdinanceBackendTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static CrewGunBackend find(List<CrewWeaponMount> weapons,BlockPos at){return weapons.stream().filter(w->w.position().equals(at)).findFirst().orElseThrow().backend();}
 public static void main(String[] args){
 var l=new ServerLevel();var fixed=OrdinanceTest.add(l,null,new BlockPos(90,80,100),Direction.SOUTH,OrdinanceKind.NOSE_CLUSTER);
 var ringSource=new AbstractContraptionEntity(l);var rotating=OrdinanceTest.add(l,ringSource,BlockPos.ZERO,Direction.SOUTH,OrdinanceKind.NOSE);
 TurretGunPort.ring=new TurretRingBlockEntity();CrewRackTurretBackend.nodes=List.of(ringSource);
 var telPos=new BlockPos(700,50,700);var tel=new BlockEntity(null,telPos,Blocks.AIR.defaultBlockState());l.cells.put(telPos,tel);
 var telSource=new AbstractContraptionEntity(l);telSource.c.anchor=telPos;
 var first=OrdinanceTest.add(l,telSource,new BlockPos(0,2,0),Direction.SOUTH,OrdinanceKind.NOSE);
 var second=OrdinanceTest.add(l,telSource,new BlockPos(6,0,0),Direction.SOUTH,OrdinanceKind.NOSE_AP);
 OrdinancePlatform.roots.put(tel,List.of(telSource));
 var provider=new CrewOrdinanceBackend();var weapons=provider.weapons(l,1);ok(weapons.size()==4,"fixed, ring and two independent TEL missiles discovered");
 ok(weapons.stream().map(CrewWeaponMount::id).distinct().count()==4,"unique stable engine addresses");
 var f=find(weapons,fixed.original());var r=find(weapons,rotating.original());var t=find(weapons,second.original());
 ok(f.readout(l,1).ready()&&f.rounds(l,1,100)[0]==1&&f.maxRange(l,1)==12000,"fixed native readiness and actual fuel-derived range");
 var tank=(OrdinanceTankBlockEntity)fixed.block(fixed.engine().relative(Direction.SOUTH));tank.fuel=1;
 ok(f.readout(l,1).reason()==CrewGunRules.R_FUEL&&!f.fire(l,1,100),"fuel reason and no-shot agree");tank.fuel=10000;
 CrewRadar.installed=true;ok(f.readout(l,1).reason()==CrewGunRules.R_NO_LOCK&&!f.fire(l,1,100),"equipped radar requires fresh lock unless GPS programmed");
 f.target(l,1,Vec3.ZERO);ok(f.tools(l,1).supports(CrewWeaponTools.GPS)&&f.readout(l,1).ready(),"explicit GPS allows native coordinate shot without radar");
 CrewGun.holds=false;ok(!f.fire(l,1,100),"no actual crew hold cannot fire");CrewGun.holds=true;
 l.campaign=true;ok(!f.fire(l,1,100),"campaign wins");l.campaign=false;
 l.admit=false;ok(!f.fire(l,1,100)&&fixed.present(),"native spawn reject preserves missile");l.admit=true;
 ok(f.fire(l,1,100)&&!fixed.present()&&rotating.present(),"selected fixed missile emitted, others remain");
 r.target(l,1,new Vec3(10,80,200));ok(!r.fire(l,1,100),"ring lease required");r.take(l,1,100);
 CrewRackTurretBackend.error=10;ok(!r.fire(l,1,100),"native ring alignment required");CrewRackTurretBackend.error=0;
 CrewRackTurretBackend.owner=CrewGunRules.OWNER_HAND;ok(!r.fire(l,1,100),"manual ring owner wins");CrewRackTurretBackend.owner=0;
 ok(r.fire(l,1,100)&&!rotating.present(),"ring exact shot");
 CrewRadar.installed=false;ok(t.ownsMount(l,1,telPos)&&t.ownsMount(l,1,second.original())&&!t.ownsMount(l,1,first.original()),"own controller and selected body only");
 OrdinancePlatform.hand=true;ok(t.owner(l,1)==CrewGunRules.OWNER_HAND&&!t.fire(l,1,100),"native TEL gunner wins");OrdinancePlatform.hand=false;
 ScopeTaovBridge.owner=ScopeTaovBridge.TAOV_AI;ok(t.owner(l,1)==CrewGunRules.OWNER_TAOV,"TAOV controller not stolen");ScopeTaovBridge.owner=0;
 t.take(l,1,100);ok(GroundGunHold.held(1,100)&&OrdinancePlatform.stops==1,"take quiets AI and stops previous native command");
 var layout=second.layout();var point=second.worldPoint(layout.yardCenter).add(second.axis(layout).scale(1000));t.aim(l,1,point,100);
 ok(OrdinancePlatform.aims==1&&t.aimErrorDeg(l,1)<.001,"selected actual axis used for TEL aiming gate");
 ok(t.fire(l,1,100)&&!second.present()&&first.present()&&l.spawned.kinds[4]==(byte)OrdinanceKind.NOSE_AP.ordinal(),"second TEL missile fired rather than firstOrdinance");
 ok(!t.fire(l,1,100),"spent selected source cannot retarget first");
 t.release(l,1,100,false);ok(OrdinancePlatform.stops==1,"handover doesn't stop new writer");t.letGo(l,1,100);ok(!GroundGunHold.held(1,100),"release gives AI back");
 var tf=find(provider.weapons(l,1),first.original());CrewRadar.installed=true;CrewRadar.lock=new CrewRadarSession();CrewRadar.lock.memory.contact=new CrewRadarContact(17,new Vec3(500,400,700),Vec3.ZERO,false,100);
 tf.take(l,1,100);tf.aim(l,1,first.worldPoint(first.layout().yardCenter).add(first.axis(first.layout()).scale(1000)),100);
 ok(tf.fire(l,1,100)&&l.spawned.getPersistentData().getByte(OrdinanceBallisticFlight.NBT_PF)==OrdinanceFirePlan.PROF_SAM,"fresh radar cue selects original SAM profile");
 System.out.println("PASS "+checks+" production full-size vehicle discovery/authority/readiness/exact dispatch checks (explicit boundary doubles)");
 }
}'''

def main():
    cp=Path('C:/Users/3k9s/.codex/build-cache/radar-import-1201/racks-classpath.txt').read_text(encoding='utf-8').strip()
    with tempfile.TemporaryDirectory(prefix='crew-ordinance-backend-') as tmp:
        work=Path(tmp);sources=[]
        for name,body in STUBS.items():
            package,simple=name.rsplit('.',1);p=work/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True);p.write_text(f'package {package};\n{body}',encoding='utf-8');sources.append(str(p))
        files={'OrdinanceKind':(ROOT/'ordnance/OrdinanceKind.java').read_text(encoding='utf-8').split('\tpublic BlockState visualState()')[0]+'}',
               'OrdinanceLaunch':SHIM.replace('%METHOD%',method((ROOT/'ordnance/OrdinanceLaunch.java').read_text(encoding='utf-8'),'public static boolean tryFireExact(')),
               'OrdinanceTest':HARNESS,'OrdinanceBackendTest':TEST}
        for name,body in files.items():
            p=work/(name+'.java');p.write_text(body,encoding='utf-8');sources.append(str(p))
        sources += [str(ROOT/f'ordnance/{n}.java') for n in ['OrdinanceScan','OrdinanceLayout','OrdinanceBuild','OrdinanceMount','OrdinanceFirePlan']]
        sources += [str(ROOT/n) for n in ['crew/backend/CrewOrdinanceBackend.java','turret/TurretLease.java','ai/ground/gun/GroundGunHold.java','contraption/ContraptionSnapshots.java']]
        r=subprocess.run(['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,*sources],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        r=subprocess.run(['java','-cp',tmp+os.pathsep+cp,B+'ordnance.OrdinanceBackendTest'],capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr

if __name__=='__main__':main()
