"""Production flight-rack/physical-pod bridge contract in a recording environment.

This runs the complete bridge, rack device and routing/directory classes. World,
physical runtime, munitions and transport are explicit recording boundaries.
"""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import os
import shutil
import subprocess
import sys
import tempfile

ROOT=Path(__file__).resolve().parents[4]
JAVA=ROOT/'src/main/java'
P='com/yourname/radaraddon/'
sys.dont_write_bytecode=True
spec=importlib.util.spec_from_file_location('link_environment',Path(__file__).with_name('link_fixtures.py'))
environment=importlib.util.module_from_spec(spec);spec.loader.exec_module(environment)

CHECKS=r'''import java.util.*;
import net.minecraft.core.*;import net.minecraft.world.phys.*;import net.minecraft.server.level.*;import net.minecraft.world.level.block.state.*;
import com.yourname.radaraddon.*;import com.yourname.radaraddon.eo.*;import com.yourname.radaraddon.eo.net.*;
import com.yourname.radaraddon.block.entity.*;import com.yourname.radaraddon.network.*;
public class LinkChecks {
 static final BlockPos RACK=new BlockPos(10,60,10);static final long SHIP=7;
 static ServerLevel world;static ServerPlayer player;static UUID nonce;static long sequence;static int checks,failures;
 static void ok(boolean value,String description){checks++;if(!value){failures++;System.out.println("FAIL "+description);}}
 static void reset(){
  EoStations.stop(new net.minecraftforge.event.server.ServerStoppedEvent());EoRackStations.stop(new net.minecraftforge.event.server.ServerStoppedEvent());
  LaserPodRackScan.SLOTS.clear();RadarAddonNetwork.sent.clear();OpticalWeaponService.fires=0;OpticalWeaponService.firedContext=null;
  OpticalLaserSources.clear(null);OpticalWeaponService.failFire=false;
  com.yourname.radaraddon.crew.CrewGun.owned=false;com.yourname.radaraddon.munition.MunitionLoad.denied=null;
  world=new ServerLevel();world.time=100;player=new ServerPlayer(world);player.at=Vec3.atCenterOf(RACK);player.seatedShip=SHIP;
  world.ships.put(RACK,SHIP);LaserPodRackScan.SLOTS.put(RACK,new LaserPodRackScan.Slot((byte)2,true));
  nonce=UUID.randomUUID();sequence=0;
 }
 static LaserTargetingPodBlockEntity pod(int x,long ship){
  BlockPos pos=new BlockPos(x,60,10);LaserTargetingPodBlockEntity p=new LaserTargetingPodBlockEntity(pos,new BlockState());p.setLevel(world);
  world.ships.put(pos,ship);world.entities.put(pos,p);EoStations.touch(world,p);return p;
 }
 static EoIntentPacket packet(EoAction action,int mode){return new EoIntentPacket(RACK,nonce,sequence++,action,0,0,.25f,mode,1688,0,null);}
 static EoRackDevice begin(int mode){EoStations.handle(player,packet(EoAction.BEGIN,mode));return EoRackStations.get(world,RACK);}
 static void action(EoAction action){EoStations.handle(player,packet(action,0));}
 static void entry(){
  reset();EoRackDevice d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);
  ok(d!=null&&d.eo().hasSession(),"mode 2 creates an immediate owned rack subview session");
  ok(RadarAddonNetwork.sent.stream().noneMatch(p->p instanceof EnterLaserPodPacket),"mode 2 never emits full-screen pod entry");
  ok(!d.eoCanIlluminate(),"flight rack remains a nonemitting seeker adapter");
  d.eoPublishObservation();ok(d.publications==0,"rack publication never fabricates a physical laser observation");
  action(EoAction.LASER);ok(d.eoLaserDelegate()==null&&!d.eo().enabled,"L without a loaded real pod cannot fabricate a source");
  reset();LaserTargetingPodBlockEntity real=pod(12,SHIP);d=begin(EoIntentPacket.BEGIN_SUBVIEW);action(EoAction.LASER);
  ok(d.eoLaserDelegate()==null&&!real.eo().enabled,"ordinary I subview does not opt into the flight-to-pod bridge");
  reset();d=begin(0);ok(d!=null&&!d.eo().hasSession()&&RadarAddonNetwork.sent.stream().anyMatch(p->p instanceof EnterLaserPodPacket),"legacy full view keeps the existing entry packet path");
 }
 static void selection(){
  reset();LaserTargetingPodBlockEntity wrong=pod(11,SHIP+1),busy=pod(12,SHIP),removed=pod(13,SHIP),unloaded=pod(14,SHIP),denied=pod(15,SHIP),silent=pod(16,SHIP),valid=pod(30,SHIP);
  busy.setUser(UUID.randomUUID());removed.removed=true;world.unloaded.add(unloaded.getBlockPos());denied.canUse=false;silent.illuminator=false;
  EoRackDevice d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);
  ok(d.eoLaserDelegate()==valid.eo()&&valid.eo().enabled,"selection uses an available emitting physical pod on the seated aircraft");
  ok(!wrong.eo().enabled&&!busy.eo().enabled&&!removed.eo().enabled&&!unloaded.eo().enabled&&!denied.eo().enabled&&!silent.eo().enabled,"wrong ship, busy, removed, unloaded, inaccessible and nonemitting devices remain untouched");
  ok(world.chunkLoads==0,"selection uses loaded device references without chunk-loading APIs");
  reset();LaserTargetingPodBlockEntity stale=pod(11,SHIP);world.entities.put(stale.getBlockPos(),new Object());d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);
  ok(d.eoLaserDelegate()==null&&!stale.eo().enabled,"stale directory objects cannot replace the actual loaded block entity");
  reset();LaserTargetingPodBlockEntity available=pod(11,SHIP);player.seatedShip=null;d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);
  ok(d.eoLaserDelegate()==null&&!available.eo().enabled,"nearby on-foot player cannot command an aircraft designator through the rack");
  reset();available=pod(11,SHIP);player.seatedShip=SHIP+1;d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);
  ok(d.eoLaserDelegate()==null&&!available.eo().enabled,"player seated on another aircraft cannot command this pod");
  reset();available=pod(11,0);world.ships.put(RACK,0L);player.seatedShip=0L;d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);
  ok(d.eoLaserDelegate()==null&&!available.eo().enabled,"zero ship identity does not qualify as a shared aircraft");
  reset();available=new LaserTargetingPodBlockEntity(new BlockPos(11,60,10),new BlockState());available.setLevel(world);world.entities.put(available.getBlockPos(),available);world.ships.put(available.getBlockPos(),SHIP);
  d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);
  ok(d.eoLaserDelegate()==null&&!available.eo().enabled,"selection does not scan an unregistered physical block into the loaded directory");
 }
 static void delegation(){
  reset();LaserTargetingPodBlockEntity real=pod(12,SHIP);EoRackDevice d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);
  ok(real.eo().enableCalls==1&&real.eo().enabled&&d.eo().enabled,"L arms a real pod and mirrors its requested state to the rack");
  ok(d.eo().selectedSource.equals(real.eo().sourceId()),"rack selects the exact physical source UUID");
  Vec3 measured=new Vec3(12.25,20.75,-850.125),forged=new Vec3(999999,999999,999999);d.eo().capture=measured;
  EoStations.handle(player,new EoIntentPacket(RACK,nonce,sequence++,EoAction.TRACK,0,0,1,0,1688,0,null,forged));
  ok(d.eo().captureCalls==1&&measured.equals(real.eo().held)&&measured.equals(d.eo().held),"F freezes the server rack measurement in the real pod and local seeker state");
  ok(!forged.equals(real.eo().held),"F never treats packet.point as an authoritative laser coordinate");
  action(EoAction.UNTRACK);ok(real.eo().held==null&&d.eo().held==null&&real.eo().enabled,"G releases the point while keeping the physical laser requested");
  d.eo().capture=measured;action(EoAction.TRACK);action(EoAction.LASER);
  ok(!real.eo().enabled&&real.eo().held==null&&!d.eo().enabled&&d.eo().held==null,"L off clears both requested laser and mirrored point");
  action(EoAction.LASER);ok(real.eo().enabled&&player.id.equals(real.getUser()),"L off/on reclaims the physical pod reservation before resuming control");
  reset();real=pod(12,SHIP);d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);d.eo().capture=null;action(EoAction.TRACK);
  ok(real.eo().holdCalls==0&&real.eo().held==null,"failed F measurement cannot defer a future arbitrary point capture");
 }
 static void exitAndNonce(){
  reset();LaserTargetingPodBlockEntity real=pod(12,SHIP);EoRackDevice d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);
  Vec3 point=new Vec3(10,15,-800);d.eo().capture=point;action(EoAction.TRACK);UUID oldNonce=nonce;
  EoStations.handle(player,packet(EoAction.BEGIN,EoIntentPacket.BEGIN_SUBVIEW));
  ok(d.eoLaserDelegate()==real.eo(),"duplicate BEGIN cannot downgrade the opted-in nonce");
  action(EoAction.EXIT);ok(real.eo().enabled&&point.equals(real.eo().held),"T/I EXIT leaves a physical pod's existing world hold active");
  ok(d.eoLaserDelegate()==null&&!d.eoFireReady(world),"T/I EXIT immediately retires rack release authority while the physical hold survives");
  nonce=UUID.randomUUID();sequence=0;d=begin(EoIntentPacket.BEGIN_SUBVIEW);int before=real.eo().enableCalls;
  EoStations.handle(player,new EoIntentPacket(RACK,oldNonce,80,EoAction.BEGIN,0,0,1,EoIntentPacket.BEGIN_FLIGHT_SUBVIEW,1688,0,null));
  action(EoAction.LASER);ok(real.eo().enableCalls==before&&d.eoLaserDelegate()==null,"retired BEGIN cannot opt a new ordinary session into physical-pod control");
 }
 static void lifecycle(){
  reset();LaserTargetingPodBlockEntity real=pod(12,SHIP),alternative=pod(14,SHIP);EoRackDevice d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);
  real.removed=true;int changes=real.eo().enableCalls;
  ok(d.eoLaserDelegate()==null&&!alternative.eo().enabled,"loss of a bound physical source does not silently select a same-code alternative");
  ok(real.eo().enableCalls==changes&&!d.eo().enabled,"invalidated binding clears the rack mirror without commanding the stale physical device");
  reset();real=pod(12,SHIP);d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);real.setUser(null);UUID other=UUID.randomUUID();real.setUser(other);changes=real.eo().enableCalls;
  ok(d.eoLaserDelegate()==null&&real.eo().enableCalls==changes&&other.equals(real.getUser()),"later native pod ownership cannot be disabled or stolen by the old flight lease");
  reset();real=pod(30,SHIP);alternative=pod(11,SHIP);Vec3 held=new Vec3(8,15,-800);real.eo().owner=player.id;real.eo().enabled=true;real.eo().held=held;
  d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);
  ok(d.eoLaserDelegate()==real.eo()&&held.equals(d.eo().held)&&!alternative.eo().enabled,"new flight view resumes its owner's existing held mission ahead of a closer idle pod");
  action(EoAction.EXIT);nonce=UUID.randomUUID();sequence=0;d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);
  ok(held.equals(real.eo().held)&&held.equals(d.eo().held),"closing and reopening the flight pane preserves the same physical world point");
  reset();real=pod(12,SHIP);d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);action(EoAction.EXIT);
  ok(!real.eo().enabled,"closing a free manual beam without a fixed point releases its transient illumination");
 }
 static void replacementAndModes(){
  reset();LaserTargetingPodBlockEntity real=pod(12,SHIP);EoRackDevice d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);
  Vec3 point=new Vec3(8,15,-800);d.eo().capture=point;action(EoAction.TRACK);UUID old=nonce;
  nonce=UUID.randomUUID();sequence=0;EoRackDevice same=begin(EoIntentPacket.BEGIN_SUBVIEW);
  ok(d==same&&!d.eo().enabled&&d.eo().held==null&&d.eoLaserDelegate()==null,"accepted flight-to-manual BEGIN clears only the rack's laser mirror and lease");
  ok(real.eo().enabled&&point.equals(real.eo().held),"flight-to-manual transition preserves the physical fixed-point mission");
  EoStations.handle(player,new EoIntentPacket(RACK,old,60,EoAction.BEGIN,0,0,1,EoIntentPacket.BEGIN_FLIGHT_SUBVIEW,1688,0,null));
  ok(d.eo().session().id().equals(nonce)&&d.eoLaserDelegate()==null,"retired BEGIN cannot reverse a mode transition on the same adapter");
  reset();real=pod(12,SHIP);d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);int oldCalls=real.eo().enableCalls;
  LaserTargetingPodBlockEntity replacement=new LaserTargetingPodBlockEntity(real.getBlockPos(),new BlockState());replacement.setLevel(world);world.entities.put(replacement.getBlockPos(),replacement);EoStations.touch(world,replacement);
  ok(d.eoLaserDelegate()==null&&replacement.eo().enableCalls==0&&real.eo().enableCalls==oldCalls,"a different physical block at the same coordinates does not inherit the old source lease");
  action(EoAction.LASER);ok(d.eoLaserDelegate()==replacement.eo()&&replacement.eo().enabled,"only a new explicit L may bind the replacement physical device");
  reset();real=pod(12,SHIP);d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);real.runtime=new EoStationRuntime(real);real.eo().enabled=true;real.eo().owner=player.id;
  ok(d.eoLaserDelegate()==null&&real.eo().enabled&&real.eo().enableCalls==0,"source UUID replacement within a physical block is not silently adopted or disabled");
  reset();real=pod(12,SHIP);d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);real.eo().held=point;real.eo().begin(player,UUID.randomUUID());int calls=real.eo().enableCalls;
  action(EoAction.LASER);action(EoAction.EXIT);
  ok(real.eo().hasSession()&&real.eo().enabled&&point.equals(real.eo().held)&&real.eo().enableCalls==calls,"same-user native pod view is neither seized nor closed by stale rack L/EXIT");
 }
 static void logout(){
  reset();LaserTargetingPodBlockEntity own=pod(12,SHIP),other=pod(14,SHIP),adopted=pod(16,SHIP);UUID stranger=UUID.randomUUID();
  own.eo().owner=player.id;own.eo().enabled=true;own.eo().held=new Vec3(8,15,-800);own.setUser(player.id);
  other.eo().owner=stranger;other.eo().enabled=true;other.eo().held=new Vec3(9,15,-800);other.setUser(stranger);
  adopted.eo().owner=player.id;adopted.eo().enabled=true;adopted.eo().held=new Vec3(10,15,-800);adopted.setUser(stranger);
  EoStations.logout(new net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player));
  ok(own.eo().removes==1&&!own.eo().enabled&&own.eo().held==null&&own.getUser()==null,"logout immediately removes the departing owner's physical laser task");
  ok(other.eo().removes==0&&other.eo().enabled&&stranger.equals(other.getUser()),"logout leaves another owner's physical task intact");
  ok(adopted.eo().removes==0&&adopted.eo().enabled&&stranger.equals(adopted.getUser()),"logout cannot remove a physical device now operated by someone else");
  reset();own=pod(12,SHIP);own.eo().owner=player.id;own.eo().enabled=true;own.eo().held=new Vec3(8,15,-800);
  EoStations.logout(new net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player));
  ok(own.eo().removes==1&&!own.eo().enabled,"logout also removes an autonomous held task with no current pod viewer");
 }
 static void tickRetirement(){
  reset();EoRackDevice old=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);UUID oldNonce=nonce;
  world.players.remove(player.id);EoRackStations.tick(new net.minecraftforge.event.TickEvent.LevelTickEvent(world));
  ok(EoRackStations.get(world,RACK)==null&&!old.eo().hasSession(),"invalid viewer tick retires and removes its rack adapter");
  world.players.put(player.id,player);EoStations.handle(player,new EoIntentPacket(RACK,oldNonce,99,EoAction.BEGIN,0,0,1,EoIntentPacket.BEGIN_FLIGHT_SUBVIEW,1688,0,null));
  ok(EoRackStations.get(world,RACK)==null,"reconnected viewer cannot reopen the nonce retired by tick cleanup");
  nonce=UUID.randomUUID();sequence=0;EoRackDevice fresh=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);
  ok(fresh!=null&&fresh.eo().hasSession()&&nonce.equals(fresh.eo().session().id()),"reconnected viewer can open a new legitimate nonce after tick cleanup");
 }
 static void spot(LaserTargetingPodBlockEntity pod,UUID owner,boolean station,long ship,int group,Vec3 point,int code){
  OpticalLaserSources.spots.put(pod.eo().sourceId(),new OpticalLaserSpot(owner,station,ship,group,point,code));
 }
 static void inventory(){
  reset();LaserPodRackScan.SLOTS.put(RACK,new LaserPodRackScan.Slot(LaserPodRackScan.KIND_VIKHR,true));
  LaserTargetingPodBlockEntity real=pod(12,SHIP);EoRackDevice d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);
  LaserTargetingPodBlockEntity nearer=pod(11,SHIP);
  d.eo().launch=new WeaponLaunchContext(WeaponSeekerMode.LASER,real.eo().sourceId(),1688,0,player.id);
  spot(real,player.id,true,SHIP,0,real.eoOrigin().add(0,0,-500),1688);
  OpticalWeaponService.failFire=true;d.tryFireSelectedRack(player);
  ok(OpticalWeaponService.fires==1&&real.refreshes==0&&real.syncs==0,"rejected Vikhr spawn cannot refresh or send inventory");
  OpticalWeaponService.failFire=false;OpticalWeaponService.lastTube=true;d.tryFireSelectedRack(player);
  OpticalWeaponService.lastTube=false;ok(!d.usable(),"last tube empties the rack before its inventory is sent");
  ok(real.refreshes==1&&real.syncs==1&&real.syncedRevision==1&&player.id.equals(real.syncedTo),"successful Vikhr release syncs the refreshed physical inventory exactly once");
  ok(nearer.refreshes==0&&nearer.syncs==0,"a closer same-aircraft pod cannot take over the inventory update");
 }
 static void release(){
  reset();LaserTargetingPodBlockEntity real=pod(12,SHIP);EoRackDevice d=begin(EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);action(EoAction.LASER);
  Vec3 point=real.eoOrigin().add(0,0,-500);UUID source=real.eo().sourceId();
  WeaponLaunchContext valid=new WeaponLaunchContext(WeaponSeekerMode.LASER,source,1688,0,player.id);d.eo().launch=valid;
  spot(real,player.id,true,SHIP,0,point,1688);
  ok(d.eoFireReady(world)&&real.eo().tickCalls>0,"server release readiness rechecks the live linked physical pod");
  ok(source.equals(OpticalLaserSources.requestedSource)&&OpticalLaserSources.requestedCode==1688,"release queries the exact linked source and code");
  d.tryFireSelectedRack(player);ok(OpticalWeaponService.fires==1&&OpticalWeaponService.firedContext==valid,"valid physical source permits the selected laser weapon context to reach release");
  ok(real.refreshes==0&&real.syncs==0,"other laser weapons leave the linked pod inventory alone");
  d.eo().launch=new WeaponLaunchContext(WeaponSeekerMode.LASER,UUID.randomUUID(),1688,0,player.id);
  ok(!d.eoFireReady(world),"cached context from another same-code source cannot release");
  d.eo().launch=new WeaponLaunchContext(WeaponSeekerMode.LASER,source,1688,0,UUID.randomUUID());ok(!d.eoFireReady(world),"cached context from another operator cannot release");
  d.eo().launch=new WeaponLaunchContext(WeaponSeekerMode.LASER,source,1555,0,player.id);ok(!d.eoFireReady(world),"cached context with another laser code cannot release");d.eo().launch=valid;
  OpticalLaserSources.spots.clear();OpticalLaserSources.spots.put(UUID.randomUUID(),new OpticalLaserSpot(player.id,true,SHIP,0,point,1688));
  ok(!d.eoFireReady(world),"another live emitter with the same code cannot substitute for the linked source");
  spot(real,player.id,true,SHIP,1,point,1688);ok(!d.eoFireReady(world),"wrong collaboration group rejects the live return");
  spot(real,UUID.randomUUID(),true,SHIP,0,point,1688);ok(!d.eoFireReady(world),"a different spot operator cannot borrow flight release authority");
  spot(real,player.id,false,SHIP,0,point,1688);ok(!d.eoFireReady(world),"non-station source does not qualify as the physical pod");
  spot(real,player.id,true,SHIP+1,0,point,1688);ok(!d.eoFireReady(world),"spot owner aircraft must still match the rack");
  spot(real,player.id,true,SHIP,0,real.eoOrigin().add(0,0,-5000),1688);ok(d.eoFireReady(world),"a valid physical return exactly 5 km away remains within range");
  spot(real,player.id,true,SHIP,0,real.eoOrigin().add(0,0,-5000.01),1688);ok(!d.eoFireReady(world),"a return beyond 5 km cannot authorize release");
  spot(real,player.id,true,SHIP,0,new Vec3(Double.NaN,0,0),1688);ok(!d.eoFireReady(world),"nonfinite return cannot authorize release");
  spot(real,player.id,true,SHIP,0,point,1688);real.canAim=false;ok(!d.eoFireReady(world),"current physical gimbal bounds are checked before release");real.canAim=true;
  EoStationRuntime actual=real.eo();actual.onTick=()->actual.enabled=false;ok(!d.eoFireReady(world),"laser disabled by the physical runtime's authoritative tick cannot use a previously cached launch");
  reset();d=begin(EoIntentPacket.BEGIN_SUBVIEW);d.eo().launch=new WeaponLaunchContext(WeaponSeekerMode.LASER,UUID.randomUUID(),1688,0,player.id);
  ok(!d.eoFireReady(world),"ordinary rack view cannot acquire physical laser release authority");
  d.eo().launch=new WeaponLaunchContext(WeaponSeekerMode.VISIBLE,null,0,0,player.id);ok(d.eoFireReady(world),"legacy optical seeker readiness remains available without a pod link");
 }
 public static void main(String[]args){
  if(args.length>0&&args[0].equals("tick_retirement"))tickRetirement();
  else{entry();selection();delegation();exitAndNonce();lifecycle();replacementAndModes();logout();release();inventory();tickRetirement();}
  System.out.println("Production flight/pod bridge: "+checks+" checks, "+failures+" failed");if(failures>0)System.exit(1);
 }
}'''


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--runtime',type=Path,default=Path('/workspace/scratch/6437c2debb1a/weather-vis3-runtime'))
    parser.add_argument('--keep',type=Path)
    parser.add_argument('--case',choices=('all','tick_retirement'),default='all')
    args=parser.parse_args()
    javac=os.environ.get('RADAR_JAVAC') or shutil.which('javac')
    if not javac:raise SystemExit('Set RADAR_JAVAC to a Java 17 compiler')
    java=str(Path(javac).with_name('java'))
    jars=[args.runtime/'client-mojmap-1.20.1.jar',*sorted((args.runtime/'libraries').rglob('*.jar'))]
    if not jars[0].is_file():raise SystemExit('Real Minecraft 1.20.1 Mojmap jar is required')
    classpath=os.pathsep.join(map(str,jars))
    paths=[P+'eo/'+name+'.java' for name in ('EoFlightLaserLink','EoRackDevice','EoRackStations','EoStations','EoControlSession','OpticalTargetRef','OpticalTargetKind','OpticalTuning','net/EoAction')]
    for name in ('EoRackSessionHistory',):
        path=P+'eo/'+name+'.java'
        if (JAVA/path).is_file():paths.append(path)
    fixtures={path:source for path,source in environment.S.items() if path not in paths}
    hashes,logs={},[]
    with tempfile.TemporaryDirectory(prefix='eo-flight-pod-link-') as temp:
        work=Path(temp);files=[]
        for path,source in fixtures.items():
            dest=work/'fixture'/path;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(source);files.append(str(dest))
        for path in paths:
            source=(JAVA/path).read_text();dest=work/'production'/path;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(source);files.append(str(dest))
            hashes['src/main/java/'+path]=hashlib.sha256(source.encode()).hexdigest()
        dest=work/'LinkChecks.java';dest.write_text(CHECKS);files.append(str(dest))
        result=subprocess.run([javac,'--release','17','-encoding','UTF-8','-cp',classpath,'-d',str(work/'out'),*files],capture_output=True,text=True)
        logs.append(result.stdout+result.stderr)
        if result.returncode:
            print(logs[-1]);raise SystemExit(result.returncode)
        logs.append(f'Compiled {len(paths)} complete production classes; real Minecraft Vec3, BlockPos, Direction and Mth.')
        logs.append('World, physical pod/runtime, release and transport are recording boundaries in link_fixtures.py.')
        command=[java,'-cp',os.pathsep.join([str(work/'out'),classpath]),'LinkChecks']
        if args.case!='all':command.append(args.case)
        logs.append('Selected case: '+args.case)
        result=subprocess.run(command,capture_output=True,text=True,timeout=30)
        logs.append(result.stdout+result.stderr);print('\n'.join(logs))
        if args.keep:
            args.keep.mkdir(parents=True,exist_ok=True)
            (args.keep/'output.log').write_text('\n'.join(logs))
            (args.keep/'source-sha256.json').write_text(json.dumps(hashes,indent=2)+'\n')
        raise SystemExit(result.returncode)


if __name__=='__main__':main()
