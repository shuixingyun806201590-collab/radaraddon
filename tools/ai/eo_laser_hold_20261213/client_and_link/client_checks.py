"""Whole production client L/F routing checks in a recording MC/Forge/VS environment.

The real JOML library is used for projection. This is not a game or full Forge
compile. Historical fixtures are imported unchanged; no old result is rewritten.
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

ROOT = Path(__file__).resolve().parents[4]
JAVA = ROOT / 'src/main/java'
P = 'com/yourname/radaraddon/'
sys.dont_write_bytecode = True
spec = importlib.util.spec_from_file_location('wing_fixture', ROOT/'tools/ai/eo_wing_view_20261213/behavior_check.py')
wing = importlib.util.module_from_spec(spec)
spec.loader.exec_module(wing)
S = dict(wing.S)
S[P+'eo/net/EoIntentPacket.java'] = S[P+'eo/net/EoIntentPacket.java'].replace(
    'BEGIN_SUBVIEW=1,AIM_SLEWING=1', 'BEGIN_SUBVIEW=1,BEGIN_FLIGHT_SUBVIEW=2,AIM_SLEWING=1')
S[P+'eo/net/EoStatePacket.java'] = S[P+'eo/net/EoStatePacket.java'].replace(
    'public class EoStatePacket {',
    'public class EoStatePacket {public boolean laser,laserEnabled,fireReady;public net.minecraft.world.phys.Vec3 laserHold;')

CHECKS = r'''public class LaserClientChecks {
 static void ready()throws Exception{
  Env.init();Env.tapT();Env.ack(-1,"SEARCHING",new Vec3(100,500,800));
 }
 static EoStatePacket laser(boolean enabled,Vec3 point,long ack)throws Exception{
  EoStatePacket s=Env.ack(ack,point==null?"SEARCHING":"TRACKING",point==null?new Vec3(100,500,800):point);
  s.laserEnabled=enabled;s.laser=enabled&&point!=null;s.laserHold=point;
  if(point!=null)s.target=new com.yourname.radaraddon.eo.OpticalTargetRef(com.yourname.radaraddon.eo.OpticalTargetKind.WORLD_POINT);
  return s;
 }
 static void tapLaser(){Env.press(EoKeys.LASER);Env.release(EoKeys.LASER);Env.rackTick();}
 static void basic()throws Exception{
  ready();
  Env.ok(Env.last(EoAction.BEGIN).mode()==EoIntentPacket.BEGIN_FLIGHT_SUBVIEW,"wing entry explicitly asks for flight subview authority");
  tapLaser();
  Env.ok(Env.count(EoAction.LASER)==1,"sub-tick L press reaches exactly one authoritative LASER action");
  EoIntentPacket p=Env.last(EoAction.LASER);
  if(p!=null)Env.ok(p.pos().equals(Env.RACK)&&p.session().equals(EoClientSession.sessionId()),"L uses the current owned rack nonce and position");
  Env.ok(Env.count(EoAction.ENTER)==0&&!LaserPodClientController.active,"L never enters the full pod camera");
  double yaw=Env.aim().yaw();EoMouseInput.capture(20,0);
  Env.near(Env.aim().yaw()-yaw,3,1e-9,"L preserves aircraft mouse ownership and sensitivity");
 }
 static void keyContract()throws Exception{
  ready();Env.press(EoKeys.LASER);Env.rackTick();Env.rackTick();Env.rackTick();Env.release(EoKeys.LASER);
  Env.ok(Env.count(EoAction.LASER)==1,"holding L across client ticks toggles only once");
  var original=EoKeys.LASER.getKey();
  EoKeys.LASER.setKey(new com.mojang.blaze3d.platform.InputConstants.Key(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,90));
  ready();tapLaser();Env.ok(Env.count(EoAction.LASER)==1,"short L action honors a rebound keyboard key");
  Env.ok(RackSeekerTile.ownsBinding(EoKeys.LASER),"active flight seeker owns its actual laser binding");
  EoKeys.LASER.setKey(original);
  Env.init();Env.tapT();tapLaser();
  Env.ok(Env.count(EoAction.LASER)==0,"unconfirmed subview cannot send laser authority commands");
  Env.ack(-1,"SEARCHING",new Vec3(100,500,800));Env.rackTick();
  Env.ok(Env.count(EoAction.LASER)==0,"pre-confirmation tap is not replayed on a later session acknowledgement");
  ready();Env.press(EoKeys.LASER);Env.release(EoKeys.LASER);RackSeekerTile.toggleControl();RackSeekerTile.toggleControl();
  Env.ack(-1,"SEARCHING",new Vec3(100,500,800));Env.rackTick();
  Env.ok(Env.count(EoAction.LASER)==0,"closing a pane clears a queued laser key before reopening");
 }
 static void pointContract()throws Exception{
  ready();tapLaser();laser(true,null,EoClientSession.lastSentSequence());
  Env.press(EoKeys.TRACK);Env.release(EoKeys.TRACK);Env.rackTick();
  EoIntentPacket track=Env.last(EoAction.TRACK);Env.ok(track!=null,"F in armed laser mode requests a server-authoritative fixed point");
  Vec3 eye=(Vec3)Env.field(RackSeekerTile.class,"eye"),fixed=eye.add(30,-15,500);
  EoStatePacket held=laser(true,fixed,EoClientSession.lastSentSequence());Env.due();Env.rackTick();
  long aims=Env.count(EoAction.AIM_WORLD);double before=Env.aim().yaw();EoMouseInput.capture(60,10);Env.due();Env.rackTick();
  Env.ok(Env.aim().yaw()!=before,"pilot can maneuver while a fixed laser point is held");
  Env.ok(Env.count(EoAction.AIM_WORLD)==aims,"pilot mouse does not overwrite the confirmed fixed laser point");
  Vec3 dir=fixed.subtract(MissileChaseFeedCapture.eye).normalize();
  Env.near(dir.dot(MissileChaseFeedCapture.look.normalize()),1,1e-5,"seeker video follows the frozen world point while pilot aim moves");
  Vec3 previousOrigin=com.yourname.radaraddon.vs2.VsPhysics.origin;
  com.yourname.radaraddon.vs2.VsPhysics.origin=previousOrigin.add(50,10,20);Env.due();Env.rackTick();
  dir=fixed.subtract(MissileChaseFeedCapture.eye).normalize();
  Env.near(dir.dot(MissileChaseFeedCapture.look.normalize()),1,1e-5,"carrier translation recomputes sight direction to the same fixed world coordinate");
  Env.ok(held.laserHold==fixed&&Env.count(EoAction.AIM_WORLD)==aims,"client does not replace the held coordinate or send tracking-overriding aim");
  com.yourname.radaraddon.vs2.VsPhysics.origin=previousOrigin;
  // Local G must win over an old snapshot until its acknowledgement arrives.
  Env.press(EoKeys.UNTRACK);Env.release(EoKeys.UNTRACK);Env.rackTick();Env.due();Env.rackTick();
  Env.ok(Env.count(EoAction.UNTRACK)==1,"G sends one explicit point release");
  Env.ok(Env.count(EoAction.AIM_WORLD)>aims,"old laserHold cannot override local G release before ACK");
  Env.near(CraftClient.aimDirection().normalize().dot(MissileChaseFeedCapture.look.normalize()),1,1e-5,"local G returns the seeker to current pilot aim despite an old held snapshot");
  // Acknowledged L off must not be resurrected by a delayed older LASER/point snapshot.
  ready();tapLaser();Vec3 pin=new Vec3(100,480,500);EoStatePacket old=laser(true,pin,EoClientSession.lastSentSequence());Env.rackTick();
  tapLaser();long off=Env.last(EoAction.LASER).sequence();EoStatePacket stopped=laser(false,null,off);Env.due();Env.rackTick();
  EoClientSession.receive(old);Env.due();Env.rackTick();
  Env.ok(EoClientSession.state()==stopped&&!EoClientSession.state().laserEnabled&&EoClientSession.state().laserHold==null,"acknowledged L off rejects an older held-point snapshot");
  Env.near(CraftClient.aimDirection().normalize().dot(MissileChaseFeedCapture.look.normalize()),1,1e-5,"acknowledged L off frees the seeker from the old laser coordinate");
 }
 static void latencyContract()throws Exception{
  ready();tapLaser();Vec3 pin=new Vec3(100,480,500);EoStatePacket old=laser(true,pin,EoClientSession.lastSentSequence());Env.rackTick();
  tapLaser();long aims=Env.count(EoAction.AIM_WORLD);Env.due();Env.rackTick();
  Env.ok(EoClientSession.state()==old&&Env.count(EoAction.AIM_WORLD)>aims,"local L off permits free aim while the old held snapshot awaits acknowledgement");
  Env.near(CraftClient.aimDirection().normalize().dot(MissileChaseFeedCapture.look.normalize()),1,1e-5,"pending L off immediately releases the old world-point view");
  tapLaser();Env.due();Env.rackTick();
  Env.ok(Env.count(EoAction.LASER)==3,"rapid off/on before server acknowledgement emits each intentional toggle once");
  Env.near(CraftClient.aimDirection().normalize().dot(MissileChaseFeedCapture.look.normalize()),1,1e-5,"rapid on does not resurrect a point belonging to an older laser command");
  ready();Env.ack(-1,"TRACKING",new Vec3(100,480,500));
  Env.press(EoKeys.LASER);Env.release(EoKeys.LASER);Env.press(EoKeys.TRACK);Env.release(EoKeys.TRACK);Env.rackTick();
  Env.ok(Env.count(EoAction.LASER)==1&&Env.count(EoAction.TRACK)==1&&Env.count(EoAction.UNTRACK)==0,"same-tick L then F captures a laser point despite a previous ordinary track");
  Env.rackTick();Env.ok(Env.count(EoAction.ACQUIRE_WEAPON)==0,"laser F does not queue an unrelated seeker acquisition");
  ready();tapLaser();Vec3 fixed=new Vec3(130,480,600);EoStatePacket obscured=laser(true,fixed,EoClientSession.lastSentSequence());
  obscured.aim=new Vec3(50,550,1000);obscured.target=null;obscured.trackState="MEMORY";obscured.laser=false;Env.due();Env.rackTick();
  Vec3 expected=fixed.subtract(MissileChaseFeedCapture.eye).normalize();
  Env.near(expected.dot(MissileChaseFeedCapture.look.normalize()),1,1e-5,"explicit requested fixed point wins over transient visible return and ordinary aim");
  aims=Env.count(EoAction.AIM_WORLD);Env.due();Env.rackTick();
  Env.ok(Env.count(EoAction.AIM_WORLD)==aims,"temporarily absent laser return does not resume flight-driven AIM_WORLD while a point remains requested");
 }
 static void exitContract()throws Exception{
  ready();tapLaser();laser(true,new Vec3(100,490,500),EoClientSession.lastSentSequence());Env.rackTick();
  long lasers=Env.count(EoAction.LASER),untracks=Env.count(EoAction.UNTRACK);RackSeekerTile.toggleControl();
  Env.ok(!RackSeekerTile.flightFollowing()&&Env.count(EoAction.EXIT)==1,"I closes the owned subview normally");
  Env.ok(Env.count(EoAction.LASER)==lasers&&Env.count(EoAction.UNTRACK)==untracks,"I closing the display does not silently cancel a physical pod hold");
  ready();tapLaser();laser(true,new Vec3(100,490,500),EoClientSession.lastSentSequence());Env.rackTick();
  lasers=Env.count(EoAction.LASER);untracks=Env.count(EoAction.UNTRACK);Env.tapT();
  Env.ok(!RackSeekerTile.flightFollowing()&&Env.count(EoAction.EXIT)==1,"T closes the subview during normal smooth camera exit");
  Env.ok(Env.count(EoAction.LASER)==lasers&&Env.count(EoAction.UNTRACK)==untracks,"T camera exit does not fabricate laser-off or point-release commands");
  Env.init();RackSeekerTile.toggleControl();
  Env.ok(Env.last(EoAction.BEGIN).mode()==EoIntentPacket.BEGIN_SUBVIEW,"standalone I retains ordinary subview authority");
 }
 public static void main(String[] args)throws Exception{
  basic();if(args.length>0&&args[0].equals("baseline")){Env.finish();return;}
  keyContract();pointContract();latencyContract();exitContract();Env.finish();
 }
}'''


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--baseline-ref')
    parser.add_argument('--keep',type=Path)
    parser.add_argument('--joml',type=Path,default=Path('/workspace/scratch/6437c2debb1a/weather-vis3-runtime/libraries/org/joml/joml/1.10.5/joml-1.10.5.jar'))
    args=parser.parse_args()
    javac=os.environ.get('RADAR_JAVAC') or shutil.which('javac')
    if not javac:raise SystemExit('Set RADAR_JAVAC to a Java 17 compiler')
    java=str(Path(javac).with_name('java'))
    if not args.joml.is_file():raise SystemExit('A real JOML jar is required')
    paths=wing.old.ACTUAL+[P+'client/eo/RackFlightFollowState.java',P+'client/eo/RackSeekerProjection.java',P+'eo/net/EoAction.java']
    extra=JAVA/P/'client/eo/EoLaserCommandState.java'
    if not args.baseline_ref and extra.exists():paths.append(str(extra.relative_to(JAVA)))
    fixtures={p:s for p,s in S.items() if p not in paths}
    hashes,logs={},[]
    with tempfile.TemporaryDirectory(prefix='eo-laser-client-') as temp:
        work=Path(temp);files=[]
        for path,body in fixtures.items():
            dest=work/'fixture'/path;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(body);files.append(str(dest))
        for path in paths:
            body=subprocess.check_output(['git','show',args.baseline_ref+':src/main/java/'+path],cwd=ROOT,text=True) if args.baseline_ref else (JAVA/path).read_text()
            dest=work/'production'/path;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(body);files.append(str(dest))
            hashes['src/main/java/'+path]=hashlib.sha256(body.encode()).hexdigest()
        runners=[('Env',wing.SUPPORT),('LaserClientChecks',wing.IMPORTS+CHECKS)]
        if not args.baseline_ref:
            runners += [('WingBehavior',wing.IMPORTS+wing.CHECKS),('OverlayCompatibility',wing.IMPORTS+wing.COMPATIBILITY)]
        for name,body in runners:
            dest=work/(name+'.java');dest.write_text(body);files.append(str(dest))
        result=subprocess.run([javac,'--release','17','-encoding','UTF-8','-cp',str(args.joml),'-d',str(work/'out'),*files],capture_output=True,text=True)
        logs.append(result.stdout+result.stderr)
        if result.returncode:
            print(logs[-1]);raise SystemExit(result.returncode)
        logs.append(f'Compiled {len(paths)} complete production classes; Java 17, real JOML, recording Minecraft/Forge/VS boundaries.')
        command=[java,'-cp',os.pathsep.join([str(work/'out'),str(args.joml)]),'LaserClientChecks']
        if args.baseline_ref:command.append('baseline')
        result=subprocess.run(command,capture_output=True,text=True,timeout=30);logs.append(result.stdout+result.stderr)
        passed=result.returncode==0
        if args.baseline_ref:
            passed=result.returncode!=0 and 'FAIL sub-tick L press reaches exactly one' in result.stdout
            logs.append('EXPECTED BASELINE L ROUTING REGRESSION' if passed else 'BASELINE DID NOT DEMONSTRATE L ROUTING REGRESSION')
        else:
            for name in ('WingBehavior','OverlayCompatibility'):
                result=subprocess.run([java,'-cp',os.pathsep.join([str(work/'out'),str(args.joml)]),name],capture_output=True,text=True,timeout=30)
                logs.append(name+':\n'+result.stdout+result.stderr);passed=passed and result.returncode==0
        print('\n'.join(logs))
        if args.keep:
            args.keep.mkdir(parents=True,exist_ok=True)
            (args.keep/'output.log').write_text('\n'.join(logs))
            (args.keep/'source-sha256.json').write_text(json.dumps(hashes,indent=2)+'\n')
        if not passed:raise SystemExit(1)


if __name__=='__main__':main()
