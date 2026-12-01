"""Actual seat replica store and unchanged CrewGun rackCoordinate accessors.

Seat BEs, loaded-seat discovery and ownership are boundary doubles; NBT, config,
coordinate frames, migration, store synchronization and accessors are shipping code.
"""
from pathlib import Path
import os,subprocess,tempfile
from test_crew_rack_gps import S as BASE,ROOT,B,CP_FILE,method

S=dict(BASE)
S['net.minecraft.world.level.block.state.BlockState']=S['net.minecraft.world.level.block.state.BlockState'].replace('public byte kind=5;', '''public byte kind=5;public net.minecraft.core.Direction forward=net.minecraft.core.Direction.NORTH;
 public boolean hasProperty(Object p){return true;}public net.minecraft.core.Direction getValue(Object p){return forward;}''')
S[B+'crew.CrewSeatBlock']='public class CrewSeatBlock {public static final Object FACING=new Object();}'
S[B+'crew.CrewSeatBlockEntity']='''public class CrewSeatBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public net.minecraft.nbt.CompoundTag profile=new net.minecraft.nbt.CompoundTag();
 public CrewSeatBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){super(p,s);}
 public net.minecraft.nbt.CompoundTag armament(){return profile;}
 public void setArmament(net.minecraft.nbt.CompoundTag n){profile=n.copy();setChanged();}}'''
S[B+'crew.CrewBoarding']='''public class CrewBoarding {public static boolean crewSeat(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.cells.get(p) instanceof CrewSeatBlockEntity;}}'''
S[B+'crew.TestBackend']='''public class TestBackend {
 public boolean pending,owns=true;public boolean ownsMount(Object l,Object s,Object p){return owns;}public boolean firePending(Object l,Object s){return pending;}}'''
S[B+'crew.CrewGunSession']='''public class CrewGunSession {public net.minecraft.server.level.ServerLevel level;public CrewArmamentStore armament;public TestBackend backend=new TestBackend();}'''
gun=(ROOT/'crew/CrewGun.java').read_text(encoding='utf-8')
S[B+'crew.CrewGun']='''import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
 import com.yourname.radaraddon.vs2.VsPhysics;
 public class CrewGun {
 public static final java.util.Map<Long,CrewGunSession> SESSIONS=new java.util.HashMap<>();public static boolean owned=true;
 public static boolean crewOwnsMount(Object l,Object p){return owned;}public static boolean crewHolds(Object l,Object p){return owned;}
 public static net.minecraft.server.level.ServerPlayer mountOperator(Object l,Object p){return null;}
 public static void register(CrewGunBackend b,int p){}
 %METHODS%}'''.replace('%METHODS%','\n'.join(method(gun,sig) for sig in ['public static CrewRackCoordinate rackCoordinate(', 'public static void rackCoordinate(']))
TEST='''package com.yourname.radaraddon.crew;
import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;import net.minecraft.world.phys.Vec3;
public class RackGpsStoreTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static CrewSeatBlockEntity seat(ServerLevel l,BlockPos p,Direction d){var state=new BlockState(new Block(false,true),0);state.forward=d;var be=new CrewSeatBlockEntity(p,state);l.cells.put(p,be);return be;}
 public static void main(String[] args){
  var l=new ServerLevel();var first=seat(l,new BlockPos(28000000,64,28000000),Direction.NORTH);var second=seat(l,first.pos.east(5),Direction.WEST);
  var old=new CrewWeaponConfig();old.ensureGroup();old.current().name="old group";old.revision=7;var tag=old.save();tag.putInt("Version",1);first.profile=tag;
  var session=new CrewGunSession();session.level=l;session.armament=CrewArmamentStore.load(l,1L,first.pos);CrewGun.SESSIONS.put(1L,session);
  ok(session.armament.config.revision==7&&session.armament.config.current().name.equals("old group"),"native store adopts v1 groups");
  var mount=first.pos.offset(3,2,-8);var point=new Vec3(10,71,-222);CrewGun.rackCoordinate(l,1L,mount,point);
  ok(first.changed>0&&second.changed>0&&first.profile.getInt("Version")==2&&second.profile.getInt("Version")==2,"setter immediately saves both actual loaded seat replicas");
  for(var seat:new CrewSeatBlockEntity[]{first,second}){var config=CrewWeaponConfig.read(seat.profile);var entry=config.rackCoordinates.entrySet().iterator().next();ok(CrewArmamentStore.frame(seat).absolute(entry.getKey().offset()).equals(mount)&&entry.getValue().point().equals(point),"each seat frame resolves same rack and world target");}
  int dirty=first.changed;long revision=session.armament.config.revision;CrewGun.rackCoordinate(l,1L,mount,point);ok(first.changed==dirty&&session.armament.config.revision==revision,"unchanged program not rewritten");
  l.cells.remove(first.pos);session.armament=CrewArmamentStore.load(l,1L,second.pos);ok(CrewGun.rackCoordinate(l,1L,mount).point().equals(point),"other seat reload retains physical rack address");
  var future=seat(l,second.pos.east(),Direction.SOUTH);future.profile.putInt("Version",99);future.profile.putString("Unknown","keep");var bytes=future.profile.copy();
  var newer=seat(l,second.pos.north(),Direction.EAST);var config=CrewWeaponConfig.read(second.profile).rebase(CrewArmamentStore.frame(second),CrewArmamentStore.frame(newer));config.revision+=100;
  var ref=config.rackCoordinates.keySet().iterator().next();config.rackCoordinates.put(ref,new CrewRackCoordinate("minecraft:overworld",Vec3.ZERO));newer.profile=config.save();
  session.armament.refresh(l,1L,100);ok(CrewGun.rackCoordinate(l,1L,mount).point().equals(Vec3.ZERO),"later loaded newer replica adopted");ok(future.profile.equals(bytes)&&future.changed==0,"unknown future seat schema never overwritten");
  for(int mode=0;mode<5;mode++){
   session.backend.pending=mode==0;session.backend.owns=mode!=1;CrewGun.owned=mode!=2;var world=mode==3?new ServerLevel():l;
   var wanted=mode==4?new Vec3(Double.NaN,0,0):point;CrewGun.rackCoordinate(world,1L,mount,wanted);
   ok(CrewGun.rackCoordinate(l,1L,mount).point().equals(Vec3.ZERO),"accessor refuses pending/foreign mount/no ownership/dimension/nonfinite "+mode);
  }
  session.backend.pending=false;session.backend.owns=true;CrewGun.owned=true;CrewGun.rackCoordinate(l,1L,mount,null);
  session.armament=CrewArmamentStore.load(l,1L,second.pos);ok(CrewGun.rackCoordinate(l,1L,mount)==null&&CrewWeaponConfig.read(newer.profile).rackCoordinates.isEmpty(),"clear saved to all supported replicas and survives reload");
  System.out.println("PASS "+checks+" production rack-coordinate accessor/seat replica persistence checks (explicit seat/discovery/ownership boundaries)");
 }
}'''

def main():
    cp=CP_FILE.read_text(encoding='utf-8').strip()
    with tempfile.TemporaryDirectory(prefix='crew-rack-gps-store-') as tmp:
        sources=[str(ROOT/'crew/CrewArmamentStore.java')]
        for name,body in {**S,B+'crew.RackGpsStoreTest':TEST.split('\n',1)[1]}.items():
            package,simple=name.rsplit('.',1);p=Path(tmp)/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
            p.write_text('package '+package+';\n'+body,encoding='utf-8');sources.append(str(p))
        r=subprocess.run(['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,*sources],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        r=subprocess.run(['java','-cp',tmp+os.pathsep+cp,B+'crew.RackGpsStoreTest'],capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr

if __name__=='__main__':main()
