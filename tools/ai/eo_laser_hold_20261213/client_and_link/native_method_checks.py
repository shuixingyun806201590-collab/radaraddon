"""Execute exact native pod laser method bodies and its exact L/F/G routing block.

This intentionally does NOT compile the complete LaserPodClientController. It
compiles six unmodified method declarations extracted from that production file,
its contiguous L/F/G routing block, real client command/session/key/input classes,
and explicit surrounding-field/camera/GUI declarations.
"""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile

sys.dont_write_bytecode=True
ROOT=Path(__file__).resolve().parents[4]
JAVA=ROOT/'src/main/java'
P='com/yourname/radaraddon/'
CONTROLLER=P+'client/LaserPodClientController.java'
spec=importlib.util.spec_from_file_location('laser_client_environment',Path(__file__).with_name('client_checks.py'))
client=importlib.util.module_from_spec(spec);spec.loader.exec_module(client)
wing=client.wing


def exact_method(source,name):
    match=re.search(r'^    private static [^\n]+\b'+re.escape(name)+r'\([^\n]*\)\s*\{',source,re.M)
    if not match:raise ValueError('Production method not found: '+name)
    start=match.start();brace=source.index('{',match.start());depth=0;quote=None;line=False;block=False;i=brace
    while i<len(source):
        c=source[i];following=source[i+1:i+2]
        if line:
            if c=='\n':line=False
        elif block:
            if c=='*' and following=='/':block=False;i+=1
        elif quote:
            if c=='\\':i+=1
            elif c==quote:quote=None
        elif c=='/' and following=='/':line=True;i+=1
        elif c=='/' and following=='*':block=True;i+=1
        elif c in ('"',"'"):quote=c
        elif c=='{':depth+=1
        elif c=='}':
            depth-=1
            if depth==0:return source[start:i+1]
        i+=1
    raise ValueError('Unclosed production method: '+name)


FIELDS=r'''public class NativeLaserMethods {
 static final net.minecraft.client.Minecraft mc=net.minecraft.client.Minecraft.getInstance();
 static final EoLaserCommandState LASER_COMMAND=new EoLaserCommandState();
 static boolean isActive,hasBodyLook,wasLaseKeyDown,wasFDown,wasGDown,wasDeclutterDown;
 static boolean movedLastFrame,mouseSlewing,manualIntent,retargetOnRelease,sendRetarget,stabEnabled,stabPointValid,needsStabRecapture,lasing;
 static boolean bodyIntent,mechanicalLimited,enforceMechanical;
 static float pendingStabYaw,pendingStabPitch,trackSlewYaw,trackSlewPitch,yawOffset,pitchOffset,bodyGoalYaw,bodyGoalPitch;
 static double smoothFovMul=1,slewSensMul=1,frameSeconds=1.0/60,manualIdleSeconds,aimRange=800;
 static long lastSlewNanos,followBlockedUntilSeq=-1,renderPoseFrame,solvedPoseFrame=-1;
 static net.minecraft.core.BlockPos activePodPos;
 static Object followedTarget;
 static Vec3 worldLookDir=new Vec3(0,0,1),tipPos=new Vec3(100,500,0),stabPoint;
 static int poseCalls,cameraCalls,feedbackCalls;
 static final class SlewBoundary{int clears;void clear(){clears++;}}
 static final SlewBoundary SLEW=new SlewBoundary();
 static void onFeedback(String text){feedbackCalls++;}
 static void sendCurrentAim(){EoClientSession.sendAimWorld(0,0,1,false,null);}
 static void refreshMountBasis(float partial){}static float posePartial(){return 1;}
 static Vec3 mountToWorld(float yaw,float pitch){return worldLookDir;}
 static Vec3 slewWorldLook(Vec3 from,float yaw,float pitch){return from;}
 static void applyGimbalClamp(float yaw,float pitch){}static void refreshPose(){poseCalls++;}static void updateCameraEntity(){cameraCalls++;}
'''

CHECKS=r'''
 static void ready()throws Exception{
  Env.init();EoClientSession.begin(new net.minecraft.core.BlockPos(20,60,10));
  activePodPos=EoClientSession.position();EoStatePacket s=Env.ack(-1,"SEARCHING",new Vec3(100,500,800));
  s.laserEnabled=false;s.laserHold=null;s.laser=false;
  LASER_COMMAND.reset();EoMouseInput.BUFFER.clear();EoKeyLatch.clear();SLEW.clear();
  LaserPodClientController.active=true;isActive=hasBodyLook=stabEnabled=true;wasLaseKeyDown=wasFDown=wasGDown=wasDeclutterDown=false;
  movedLastFrame=mouseSlewing=manualIntent=retargetOnRelease=sendRetarget=stabPointValid=needsStabRecapture=lasing=bodyIntent=mechanicalLimited=false;
  pendingStabYaw=pendingStabPitch=trackSlewYaw=trackSlewPitch=0;followedTarget=null;followBlockedUntilSeq=-1;
  renderPoseFrame=0;solvedPoseFrame=-1;manualIdleSeconds=0;poseCalls=cameraCalls=feedbackCalls=0;
 }
 static EoStatePacket state(boolean enabled,Vec3 held,long seq){
  EoStatePacket s=Env.ack(seq,held==null?"SEARCHING":"TRACKING",held==null?new Vec3(100,500,800):held);
  s.laserEnabled=enabled;s.laserHold=held;s.laser=enabled&&held!=null;return s;
 }
 static void tap(net.minecraft.client.KeyMapping key){Env.press(key);Env.release(key);}
 static void keyRules()throws Exception{
  ready();tap(EoKeys.LASER);routeLfg();Env.ok(Env.count(EoAction.LASER)==1,"native short L reaches the LASER intent");
  Env.ok(laserEnabled(EoClientSession.state()),"native L uses the pending desired mode before acknowledgement");
  ready();Env.press(EoKeys.LASER);routeLfg();routeLfg();Env.release(EoKeys.LASER);Env.ok(Env.count(EoAction.LASER)==1,"native held L toggles once");
  var key=EoKeys.LASER.getKey();EoKeys.LASER.setKey(new com.mojang.blaze3d.platform.InputConstants.Key(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,90));
  ready();tap(EoKeys.LASER);routeLfg();Env.ok(Env.count(EoAction.LASER)==1,"native short L honors a rebound key");EoKeys.LASER.setKey(key);
  ready();EoStatePacket tracked=Env.ack(-1,"TRACKING",new Vec3(100,500,800));tracked.laserEnabled=false;
  tap(EoKeys.LASER);tap(EoKeys.TRACK);routeLfg();
  Env.ok(Env.count(EoAction.LASER)==1&&Env.count(EoAction.TRACK)==1&&Env.count(EoAction.UNTRACK)==0,"native L/F same-tick enters laser capture despite a previous ordinary TRACKING state");
  Env.ok(Env.last(EoAction.LASER).sequence()<Env.last(EoAction.TRACK).sequence(),"exact native route processes L before F");
  ready();Env.ack(-1,"TRACKING",new Vec3(100,500,800));tap(EoKeys.TRACK);routeLfg();
  Env.ok(Env.count(EoAction.UNTRACK)==1&&Env.count(EoAction.TRACK)==0,"native ordinary F still releases an established nonlaser track");
 }
 static void commandAcks()throws Exception{
  ready();tap(EoKeys.LASER);routeLfg();Vec3 fixed=new Vec3(100,470,800);EoStatePacket old=state(true,fixed,EoClientSession.lastSentSequence());
  Env.ok(fixedLaserPoint()==fixed,"native accepted fixed point is exposed without a visual target requirement");
  tap(EoKeys.LASER);routeLfg();Env.ok(!laserEnabled(old)&&fixedLaserPoint()==null,"native pending L off immediately suppresses an older point snapshot");
  long off=EoClientSession.lastSentSequence();EoStatePacket stopped=state(false,null,off);EoClientSession.receive(old);
  Env.ok(EoClientSession.state()==stopped&&fixedLaserPoint()==null,"native L-off acknowledgement cannot be replaced by a delayed old held state");
  ready();tap(EoKeys.LASER);routeLfg();old=state(true,fixed,EoClientSession.lastSentSequence());
  tap(EoKeys.UNTRACK);routeLfg();Env.ok(Env.count(EoAction.UNTRACK)==1&&fixedLaserPoint()==null,"native sub-tick G releases immediately despite the old held snapshot");
 }
 static void mouseAndRetarget()throws Exception{
  ready();tap(EoKeys.LASER);routeLfg();Vec3 fixed=new Vec3(100,470,800);state(true,fixed,EoClientSession.lastSentSequence());
  EoMouseInput.BUFFER.add(4,3);pendingStabYaw=pendingStabPitch=trackSlewYaw=trackSlewPitch=7;
  movedLastFrame=mouseSlewing=manualIntent=retargetOnRelease=sendRetarget=true;followedTarget=new Object();
  stealMouseLook();
  Env.ok(EoMouseInput.BUFFER.takeYaw()==0&&EoMouseInput.BUFFER.takePitch()==0,"native fixed hold drains mouse movement without moving the laser point");
  Env.ok(pendingStabYaw==0&&pendingStabPitch==0&&trackSlewYaw==0&&trackSlewPitch==0,"native hold clears delayed stabilization and target-slew deltas");
  Env.ok(!movedLastFrame&&!mouseSlewing&&!manualIntent&&!retargetOnRelease&&!sendRetarget,"native hold clears automatic retarget intent");
  sendRetarget=true;manualIdleSeconds=.2;long tracks=Env.count(EoAction.TRACK);renderPoseFrame++;solveRenderPose();
  Env.ok(Env.count(EoAction.TRACK)==tracks&&fixedLaserPoint()==fixed,"exact render solve cannot auto-TRACK a fixed laser point even with a stale retarget flag");
  Env.ok(poseCalls==1&&cameraCalls==1&&!enforceMechanical,"native render solve retains its pose update and restores the mechanical guard");
  tap(EoKeys.UNTRACK);routeLfg();EoMouseInput.BUFFER.add(4,3);stealMouseLook();
  Env.ok(pendingStabYaw!=0&&pendingStabPitch!=0&&manualIntent,"native G immediately restores mouse slewing before the old state is acknowledged");
  sendRetarget=true;manualIdleSeconds=.2;renderPoseFrame++;solveRenderPose();
  Env.ok(Env.count(EoAction.TRACK)==tracks+1,"ordinary automatic reacquisition remains available after point release");
 }
 public static void main(String[]args)throws Exception{
  keyRules();commandAcks();mouseAndRetarget();
  System.out.println("Native controller exact-method/block checks: "+Env.checks+" checks, "+Env.failures+" failed");if(Env.failures>0)System.exit(1);
 }
}'''


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--keep',type=Path)
    parser.add_argument('--joml',type=Path,default=Path('/workspace/scratch/6437c2debb1a/weather-vis3-runtime/libraries/org/joml/joml/1.10.5/joml-1.10.5.jar'))
    args=parser.parse_args()
    javac=os.environ.get('RADAR_JAVAC') or shutil.which('javac')
    if not javac:raise SystemExit('Set RADAR_JAVAC to a Java 17 compiler')
    java=str(Path(javac).with_name('java'))
    controller=(JAVA/CONTROLLER).read_text()
    names=('laserEnabled','fixedLaserPoint','releaseLaserOrTrack','handleLaserKey','stealMouseLook','solveRenderPose')
    extracts={name:exact_method(controller,name) for name in names}
    start=controller.index('        handleLaserKey();')
    marker='        wasGDown = g;';end=controller.index(marker,start)+len(marker)
    block=controller[start:end];extracts['L_F_G_block']=block
    paths=wing.old.ACTUAL+[P+'client/eo/RackFlightFollowState.java',P+'client/eo/RackSeekerProjection.java',P+'client/eo/EoLaserCommandState.java',P+'eo/net/EoAction.java']
    fixtures={path:source for path,source in client.S.items() if path not in paths}
    fixtures['net/minecraft/client/Options.java']=fixtures['net/minecraft/client/Options.java'].replace('public class Options {','public class Options {public static class Fov {public int get(){return 70;}}public Fov fov(){return new Fov();}')
    fixtures[P+'client/eo/EoTgpHud.java']=fixtures[P+'client/eo/EoTgpHud.java'].replace('public class EoTgpHud {','public class EoTgpHud {public static void toggleDeclutter(){}public static boolean full(){return true;}')
    fixtures[P+'client/eo/EoTgpClientConfig.java']='package com.yourname.radaraddon.client.eo;public class EoTgpClientConfig {public static void setFullHud(boolean value){}}'
    hashes,logs={},[]
    with tempfile.TemporaryDirectory(prefix='eo-native-methods-') as temp:
        work=Path(temp);files=[]
        for path,source in fixtures.items():
            dest=work/'fixture'/path;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(source);files.append(str(dest))
        for path in paths:
            source=(JAVA/path).read_text();dest=work/'production'/path;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(source);files.append(str(dest));hashes['src/main/java/'+path]=hashlib.sha256(source.encode()).hexdigest()
        harness=wing.IMPORTS+FIELDS+'\n'.join(extracts[name] for name in names)+'\nprivate static void routeLfg(){\n'+block+'\n}\n'+CHECKS
        for name,source in (('Env',wing.SUPPORT),('NativeLaserMethods',harness)):
            dest=work/(name+'.java');dest.write_text(source);files.append(str(dest))
        result=subprocess.run([javac,'--release','17','-encoding','UTF-8','-cp',str(args.joml),'-d',str(work/'out'),*files],capture_output=True,text=True)
        logs.append(result.stdout+result.stderr)
        if result.returncode:
            print(logs[-1]);raise SystemExit(result.returncode)
        logs.append(f'Compiled {len(paths)} complete client support production classes plus 6 exact native-controller methods and 1 exact contiguous L/F/G block.')
        logs.append('The complete LaserPodClientController is NOT compiled here. Surrounding fields, pose/camera helpers and GUI are recording declarations.')
        result=subprocess.run([java,'-cp',os.pathsep.join([str(work/'out'),str(args.joml)]),'NativeLaserMethods'],capture_output=True,text=True,timeout=30)
        logs.append(result.stdout+result.stderr);print('\n'.join(logs))
        if args.keep:
            args.keep.mkdir(parents=True,exist_ok=True)
            (args.keep/'output.log').write_text('\n'.join(logs))
            (args.keep/'source-sha256.json').write_text(json.dumps(hashes,indent=2)+'\n')
            receipt={'controller':'src/main/java/'+CONTROLLER,'controller_sha256':hashlib.sha256(controller.encode()).hexdigest(),'exact_extracted_sha256':{name:hashlib.sha256(body.encode()).hexdigest() for name,body in extracts.items()},'coverage':'6 exact method declarations and one exact contiguous L/F/G block; NOT the complete controller'}
            (args.keep/'method-source-sha256.json').write_text(json.dumps(receipt,indent=2)+'\n')
        raise SystemExit(result.returncode)


if __name__=='__main__':main()
