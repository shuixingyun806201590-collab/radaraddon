"""Shipping per-lane vehicle backend + quad transaction; explicit world/ship/steering/native-spawn doubles."""
from pathlib import Path
import os,subprocess,tempfile
from test_crew_quad_mount import STUBS as MOUNT_STUBS,PRODUCTION,ROOT,BASE

STUBS=dict(MOUNT_STUBS)
STUBS['net.minecraft.core.BlockPos']=STUBS['net.minecraft.core.BlockPos'].replace('record BlockPos(int x,int y,int z) {','record BlockPos(int x,int y,int z) implements Comparable<BlockPos> {\npublic int compareTo(BlockPos p){int n=Integer.compare(y,p.y);if(n==0)n=Integer.compare(z,p.z);return n==0?Integer.compare(x,p.x):n;}public long asLong(){return ((long)x<<38)^((long)z<<12)^y;}public BlockPos subtract(BlockPos p){return new BlockPos(x-p.x,y-p.y,z-p.z);}')
STUBS['net.minecraft.world.phys.Vec3']=STUBS['net.minecraft.world.phys.Vec3'].replace('public Vec3 add(Vec3 p)','public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}public Vec3 add(Vec3 p)')
STUBS['net.minecraft.server.level.ServerLevel']=STUBS['net.minecraft.server.level.ServerLevel'].replace('public boolean live=true;','public long getGameTime(){return 100;}public boolean live=true,campaign;')
STUBS[BASE+'vs2.VsPhysics']=STUBS[BASE+'vs2.VsPhysics'].replace('public static Object shipAt','public static long shipId(Object s){return 1;}public static Object shipAt')
STUBS.update({
 'net.minecraft.network.chat.Component':'''public interface Component {static MutableComponent translatable(String key,Object... args){return new MutableComponent();}}''',
 'net.minecraft.network.chat.MutableComponent':'''public class MutableComponent implements Component {}''',
 BASE+'crew/CrewShipScan'.replace('/','.'):'''public class CrewShipScan {public static void forEach(net.minecraft.server.level.ServerLevel l,Object ship,java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> visit){l.cells.values().forEach(visit);}}''',
 BASE+'crew.CrewGun':'''public class CrewGun {public static void register(CrewGunBackend b,int p){}public static net.minecraft.server.level.ServerPlayer mountOperator(Object l,Object p){return null;}}''',
 BASE+'crew.backend.CrewCampaignUnits':'''public class CrewCampaignUnits {public static boolean campaignUnit(net.minecraft.server.level.ServerLevel l,long ship){return l.campaign;}}''',
 BASE+'turret.TurretRingBlockEntity':'''public class TurretRingBlockEntity {public boolean active=true,stowing;public final TurretLease lease=new TurretLease();public net.minecraft.core.BlockPos pos=new net.minecraft.core.BlockPos(500,50,400);public net.minecraft.core.BlockPos getBlockPos(){return pos;}public boolean stowing(){return stowing;}public TurretLease lease(){return lease;}}''',
 BASE+'turret.TurretGunPort':'''public class TurretGunPort {public static TurretRingBlockEntity ring;public static java.util.List<TurretRingBlockEntity> all(Object l,Object s){return ring==null?java.util.List.of():java.util.List.of(ring);}}''',
 BASE+'crew.backend.CrewWeaponMounts':'''public class CrewWeaponMounts {
 public static Object block(net.minecraft.server.level.ServerLevel l,Object s,net.minecraft.core.BlockPos p){return l.cells.get(p);}
 public static com.yourname.radaraddon.turret.TurretRingBlockEntity ring(Object l,Object s,net.minecraft.core.BlockPos p){var r=com.yourname.radaraddon.turret.TurretGunPort.ring;return r!=null&&r.active&&!r.stowing&&r.pos.equals(p)?r:null;}}''',
 BASE+'crew.backend.CrewRackTurretBackend':'''import com.yourname.radaraddon.turret.*;import net.minecraft.world.phys.Vec3;
 public class CrewRackTurretBackend {public static java.util.List<com.simibubi.create.content.contraptions.AbstractContraptionEntity> nodes=java.util.List.of();public static double error;public static int owner,aims;
 public CrewRackTurretBackend(Object r,Object e){}static java.util.List<com.simibubi.create.content.contraptions.AbstractContraptionEntity> sources(TurretRingBlockEntity r){return nodes;}
 public TurretRingBlockEntity pick(Object l,Object s){return TurretGunPort.ring;}public int owner(Object l,Object s){return owner;}
 public Vec3 sightLocal(Object l,Object s){return Vec3.ZERO;}public void aim(Object l,Object s,Vec3 p,long t){aims++;}
 public double aimErrorDeg(Object l,Object s){return error;}public void take(Object l,Object s,long t){TurretGunPort.ring.lease.claim(TurretLease.CREW,t);}
 public void release(Object l,Object s,long t,boolean stop){TurretGunPort.ring.lease.release(TurretLease.CREW);}public void letGo(Object l,Object s,long t){}public void forget(long id){}public void clear(){} }''',
})

HARNESS='''package com.yourname.radaraddon.crew.backend;
import com.yourname.radaraddon.crew.*;import com.yourname.radaraddon.quad.*;import com.yourname.radaraddon.turret.*;
import com.yourname.radaraddon.ordnance.*;import com.simibubi.create.content.contraptions.*;
import net.minecraft.server.level.ServerLevel;import net.minecraft.core.*;import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import java.util.*;
public class QuadBackendTest {
 static int checks;static void ok(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
  var level=new ServerLevel();var moving=new AbstractContraptionEntity(level);var base=new BlockPos(1,2,3);var fixed=new BlockPos(100,80,50);
  var parts=new QuadPart[]{QuadPart.ENGINE,QuadPart.FUEL,QuadPart.CHARGE,QuadPart.CHARGE,QuadPart.GPS,QuadPart.HE};
  for(int i=0;i<6;i++)for(boolean rotate:new boolean[]{false,true}){
   var pos=(rotate?base:fixed).relative(Direction.SOUTH,i);var state=new BlockState().setValue(QuadFrameBlock.FACING,Direction.SOUTH).setValue(QuadFrameBlock.TIP,false);
   var f=new QuadFrameEntity(pos,state);f.level=level;
   if(rotate){moving.c.presentBlockEntities.put(pos,f);moving.c.blocks.put(pos,new StructureBlockInfo(pos,state,f.getUpdateTag()));}else level.cells.put(pos,f);
   var m=new QuadMount(level,rotate?moving:null,pos);for(int slot=0;slot<4;slot++)m.part(slot,parts[i]);
  }
  var provider=new CrewQuadBackend();TurretGunPort.ring=new TurretRingBlockEntity();CrewRackTurretBackend.nodes=List.of(moving);
  net.minecraft.world.level.block.entity.BlockEntity.loader=(p,s,n)->{var f=new QuadFrameEntity(p,s);f.load(n);return f;};
  moving.c.presentBlockEntities.clear();
  var mounts=provider.weapons(level,1);ok(mounts.size()==8,"four fixed + four moving physical lanes");
  var distinct=new HashSet<String>();for(var m:mounts)ok(distinct.add(m.id()),"independent lane address");
  var fixed0=mounts.stream().filter(m->m.position().equals(fixed)&&m.id().startsWith("quad_lane_0/")).findFirst().orElseThrow().backend();
  var moving0=mounts.stream().filter(m->m.position().equals(moving.c.anchor.offset(base))&&m.id().startsWith("quad_lane_0/")).findFirst().orElseThrow().backend();
  ok(fixed0.present(level,1)&&moving0.present(level,1),"bound instances resolve their own address spaces");
  ok(fixed0.readout(level,1).reason()==CrewGunRules.R_NO_TARGET&&fixed0.rounds(level,1,100)[0]==1,"physical missile counted but no fabricated GPS readiness");
  ok(fixed0.tools(level,1).supports(CrewWeaponTools.GPS),"complete lane exposes GPS capability");
  fixed0.target(level,1,new Vec3(50,60,70));ok(fixed0.readout(level,1).ready(),"fixed launcher doesn't need a fake motor");
  level.campaign=true;ok(!fixed0.fire(level,1,100),"campaign authority respected");level.campaign=false;
  OrdinanceLaunch.accept=false;ok(!fixed0.fire(level,1,100)&&fixed0.rounds(level,1,100)[0]==1,"native reject preserves ammo");OrdinanceLaunch.accept=true;
  ok(fixed0.fire(level,1,100)&&fixed0.rounds(level,1,100)[0]==0,"fixed native shot removes one lane");
  ok(provider.weapons(level,1).size()==8&&fixed0.present(level,1),"empty engine frame remains selectable");
  moving0.target(level,1,new Vec3(150,160,170));ok(!moving0.fire(level,1,100),"moving weapon requires real turret lease");
  moving0.take(level,1,100);CrewRackTurretBackend.error=9;ok(!moving0.fire(level,1,100)&&moving0.readout(level,1).reason()==CrewGunRules.R_LAYING,"moving weapon retains servo gate");
  CrewRackTurretBackend.error=0;CrewRackTurretBackend.owner=CrewGunRules.OWNER_HAND;ok(!moving0.fire(level,1,100),"manual motor owner wins");CrewRackTurretBackend.owner=0;
  ok(moving0.fire(level,1,100),"aligned leased turret emits real native missile");
  var moving1=mounts.stream().filter(m->m.position().equals(moving.c.anchor.offset(base))&&m.id().startsWith("quad_lane_1/")).findFirst().orElseThrow().backend();
  ok(moving1.target(level,1).point()==null&&moving1.rounds(level,1,100)[0]==1,"other lane GPS and contents untouched");
  var group=new CrewWeaponGroup(List.of(moving0,moving1),true);group.target(level,1,new Vec3(1,2,3));
  ok(moving1.target(level,1).point()==null,"empty primary cannot redirect programming to another group member");
  moving1.target(level,1,new Vec3(100,100,100));ok(group.fire(level,1,100)&&moving1.rounds(level,1,100)[0]==0,"round robin skips empty member and consumes actual ready lane");
  TurretGunPort.ring.stowing=true;ok(!moving0.present(level,1)&&!moving1.fire(level,1,101),"stowing invalidates moving sources");TurretGunPort.ring.stowing=false;
  moving.removed=true;ok(!moving0.present(level,1),"destroyed source cannot be selected by old address");
  System.out.println("PASS "+checks+" shipping quad vehicle discovery/readiness/group/fire checks (world/steering/spawn doubles)");
 }
}'''

def main():
    cp=Path(os.environ.get('CREW_PROJECT_CLASSPATH','C:/Users/3k9s/.codex/build-cache/radar-import-1201/racks-classpath.txt')).read_text(encoding='utf-8').strip()
    with tempfile.TemporaryDirectory(prefix='crew-quad-backend-') as tmp:
        sources=[]
        for name,body in {**STUBS,BASE+'crew.backend.QuadBackendTest':HARNESS.split('\n',1)[1]}.items():
            pkg,simple=name.rsplit('.',1);p=Path(tmp)/(simple+'.java');p.write_text('package '+pkg+';\n'+body,encoding='utf-8');sources.append(str(p))
        src=ROOT/'src/main/java/com/yourname/radaraddon'
        sources += [str(src/'quad'/f'{n}.java') for n in PRODUCTION]
        sources += [str(src/'crew/backend/CrewQuadBackend.java'),str(src/'turret/TurretLease.java'),str(src/'contraption/ContraptionSnapshots.java')]
        r=subprocess.run(['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,*sources],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        r=subprocess.run(['java','-cp',tmp+os.pathsep+cp,BASE+'crew.backend.QuadBackendTest'],capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr

if __name__=='__main__':main()
