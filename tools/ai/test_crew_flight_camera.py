"""Execute actual pod-exit, source-filter and native chase-entry methods.

Engine camera, mouse, shader and packet transport are observable doubles, not rendered game tests.
"""
from pathlib import Path
import shutil,subprocess,tempfile
from test_crew_optical import S as BASE,JAVA,P
from test_crew_fixed_native import method

S={k:BASE[k] for k in ['net/minecraft/core/BlockPos.java','net/minecraft/world/phys/Vec3.java','net/minecraft/nbt/CompoundTag.java']}
def stub(path,body):S[path+'.java']='package '+path.rsplit('/',1)[0].replace('/','.')+';\n'+body
stub('net/minecraft/client/CameraType','public enum CameraType {FIRST_PERSON,THIRD_PERSON_BACK,THIRD_PERSON_FRONT}')
stub('net/minecraft/client/Minecraft','''public class Minecraft {
 public static final Minecraft INSTANCE=new Minecraft();public static Minecraft getInstance(){return INSTANCE;}
 public final Options options=new Options();public Player player=new Player();public Object camera=new Object(),screen;public int cameraSets;
 public Mouse mouseHandler=new Mouse();public void setCameraEntity(Object c){camera=c;cameraSets++;}public void setScreen(Object s){screen=s;}
 public static class Options {public CameraType type=CameraType.FIRST_PERSON;public int sets;public CameraType getCameraType(){return type;}public void setCameraType(CameraType t){type=t;sets++;}}
 public static class Mouse {public int grabs;public void grabMouse(){grabs++;}}
 public static class Player {public float yaw=4,pitch=5;public int writes,movement;public final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();
  public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}public void setYRot(float v){yaw=v;writes++;}public void setXRot(float v){pitch=v;writes++;}
  public float getYRot(){return yaw;}public float getXRot(){return pitch;}public void setDeltaMovement(Object v){movement++;}}
}''')
stub(P+'client/EoClientSession','public class EoClientSession {public static int ends;public static void end(){ends++;}}')
stub(P+'client/EoKeyLatch','public class EoKeyLatch {public static void clear(){}}')
stub(P+'client/EoMouseInput','public class EoMouseInput {public static final Buffer BUFFER=new Buffer();public static class Buffer {public int clears;public void clear(){clears++;}}}')
stub(P+'client/LaserPodTrackClient','public class LaserPodTrackClient {public static void clear(){}}')
stub(P+'client/LaserPodFlirEffects','public class LaserPodFlirEffects {public static int changes;public static void onFlirChanged(boolean b){changes++;}}')
stub(P+'client/hmd/HudWorldProjector','public class HudWorldProjector {public static int writes;public static void setViewRoll(float v){writes++;}}')
stub(P+'client/eo/RackSeekerTile','public class RackSeekerTile {public static boolean handles;public static boolean onServerExit(Object p){return handles;}}')
stub(P+'network/ExitLaserPodPacket','public class ExitLaserPodPacket {public final net.minecraft.core.BlockPos pos;public ExitLaserPodPacket(net.minecraft.core.BlockPos p){pos=p;}}')
pod=method((JAVA/(P+'client/LaserPodClientController.java')).read_text(encoding='utf-8'),'private static void finishExit()')
pod_bools='isActive preCueAimPending fireGateOpen stabInit hasBodyLook mouseSlewing needsStabRecapture wasEscDown wasFDown wasLaseKeyDown wasGDown wasTDown wasNDown wasVDown wasLmbDown wasSpaceDown wasHDown wasJDown wasKDown wasUDown wasYDown wasBDown wasMDown wasCDown wsoSession pendingWsoSession flirMode'
pod_ints='wingmanEntityId exitGuardTicks cameraRestoreTicks fireSuppressTicks edgeGraceTicks stabIdleFrames selectedRack lastPodMunitionId'
S[P+'client/eo/EoLaserCommandState.java']=(JAVA/(P+'client/eo/EoLaserCommandState.java')).read_text(encoding='utf-8')
stub(P+'testflight/craft/client/CraftClient','public class CraftClient { public static void releasePodAim(){} }')
stub(P+'client/LaserPodClientController','''import net.minecraft.client.*;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.client.eo.EoLaserCommandState;
public class LaserPodClientController {
 public static final EoLaserCommandState LASER_COMMAND=new EoLaserCommandState();
 public static final Minecraft mc=Minecraft.getInstance();public static int mouseRestores;public static void restoreVanillaMouse(){mouseRestores++;}
 public static BlockPos activePodPos;public static Object wingmanLocalPod,lastWingmanState,lastPodMunitionUuid;public static Vec3 lastWingmanMount;
 public static boolean noseControl; public static int airborneSeat,requestedSeat;
 public static BlockPos noseRack; static void rememberPilotLook(){}
 public static final Reset RACK_CLEARANCE=new Reset();
 public static final Reset VIEW_ROLL=new Reset();public static class Reset {public void reset(){}}
 public static Camera cameraEntity;public static class Camera {public boolean discarded;public void discard(){discarded=true;}}
 public static CameraType savedCameraType=CameraType.THIRD_PERSON_FRONT;public static boolean isActive(){return isActive;}
 public static CameraType getReturnCameraType(){return savedCameraType;}public static void yieldCursorToSeeker(){}
 public static float lookRoll,bodyYaw=35,bodyPitch=16,pendingStabYaw,pendingStabPitch;public static long lastRenderNanos;
 public static boolean[] wasDigitDown=new boolean[10];public static java.util.List<?> rackSlots;public static String feedbackMsg;
 public static boolean '''+','.join(pod_bools.split())+';public static int '+','.join(pod_ints.split())+';'+pod+'''
 public static void forceExitFromServer(){finishExit();}
 public static void prepare(){isActive=hasBodyLook=flirMode=true;activePodPos=new BlockPos(1,2,3);cameraEntity=new Camera();mc.player.data.putBoolean("laser_pod_mode",true);}
}''')
hook=method((JAVA/(P+'client/ClientPacketHooks.java')).read_text(encoding='utf-8'),'public static void exitLaserPod(')
stub(P+'client/ClientPacketHooks','import com.yourname.radaraddon.network.ExitLaserPodPacket;public class ClientPacketHooks {'+hook+'}')
for name,flag,method_name in [('DesignatorRtsHudRenderer','rtsModeActive',None),('RtsHudRenderer','rtsModeActive',None),('PeriscopeClientController','isActive','exitPeriscopeMode'),('CarrierTacticalController','active','exit')]:
 stub(P+'client/'+name,'public class '+name+' {public static boolean '+flag+';'+('public static void '+method_name+'(){'+flag+'=false;}' if method_name else '')+'}')
for name in ['DesignatorRtsController','RtsCameraController']:stub(P+'client/'+name,'public class '+name+' {public static void exitRtsMode(){}}')
stub(P+'client/MitlFpvEffects','public class MitlFpvEffects {public static int changes;public static void onSessionChanged(boolean b){changes++;}}')
stub(P+'crew/client/CrewOpticalClient','''public class CrewOpticalClient {public static boolean crew=true;public static int entered;public static void flightEntered(){entered++;if(crew)net.minecraft.client.Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);}}''')
begin=method((JAVA/(P+'client/MissileChaseCamController.java')).read_text(encoding='utf-8'),'private static void beginSession(')
stub(P+'client/MissileChaseCamController','''import net.minecraft.client.*;import net.minecraft.world.phys.Vec3;
public class MissileChaseCamController {
 public static boolean active;public static boolean isActive(){return active;}public static final Minecraft mc=Minecraft.getInstance();public static CameraType previousCameraType;
 public static final Reset EO_SLEW=new Reset(),RIG=new Reset(),SOURCE=new Reset();public static class Reset {public void clear(){}public void reset(){}public void resetView(){}public void clearTrack(){}}
 public static long eoFrameNanos,poseGapNs,poseBaseNs,followNs;public static int mitlRemainTicks,mitlElapsedTicks,posePeriods,followLogs,lingerTicks,goneTicks,heartbeatTicks;
 public static final int MITL_MAX_TICKS=100;public static float returnYaw,returnPitch,freezeYaw,freezePitch;
 public static boolean sessionMitl,resumeLaserPod,hasFreezeLook,wasEscDown,wasVDown,wasBracketL,wasBracketR;
 public static boolean[] wasDigitDown=new boolean[10];public static Object lingerPos;
'''+begin+'public static void begin(boolean mitl){beginSession(mitl);active=true;}}')

# Execute the actual same-target entry branch, including conversion from native MITL to crew observation.
S['net/minecraft/client/Minecraft.java']=S['net/minecraft/client/Minecraft.java'].replace('public static final Minecraft INSTANCE=', 'public Object level=new Object();public static final Minecraft INSTANCE=')
stub('net/minecraft/world/entity/Entity','public class Entity {public int getId(){return 1;}public java.util.UUID getUUID(){return new java.util.UUID(0,1);}}')
stub(P+'client/MitlFlightRoster','public class MitlFlightRoster {public static void noteSpawn(Object...args){}}')
stub(P+'crew/client/CrewFlightClient','public class CrewFlightClient {public static boolean crew;public static boolean controls(){return crew;}public static void nativeEntry(){}}')
entry=method((JAVA/(P+'client/MissileChaseCamController.java')).read_text(encoding='utf-8'),'private static void enter(Entity missile, boolean mitl)')
src=S[P+'client/MissileChaseCamController.java'];S[P+'client/MissileChaseCamController.java']=src[:-1]+"public static int noSignalTicks,binds;public static java.util.UUID targetId;public static String munitionLabel(net.minecraft.world.entity.Entity e){return \"round\";}private static void bindTarget(int i,java.util.UUID u,net.minecraft.world.entity.Entity e,boolean m,boolean switching){binds++;sessionMitl=m;targetId=u;active=true;}public static void enterTest(net.minecraft.world.entity.Entity e,boolean m){enter(e,m);}"+entry.replace('Entity missile','net.minecraft.world.entity.Entity missile')+'}'

TEST='''package com.yourname.radaraddon.client;
import net.minecraft.client.*;import net.minecraft.core.BlockPos;import com.yourname.radaraddon.network.ExitLaserPodPacket;import com.yourname.radaraddon.client.hmd.HudWorldProjector;
public class FlightCameraTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 public static void main(String[] args){
  var mc=Minecraft.getInstance();LaserPodClientController.prepare();var podCamera=LaserPodClientController.cameraEntity;Object missileCamera=new Object();mc.camera=missileCamera;
  MissileChaseCamController.active=true;ClientPacketHooks.exitLaserPod(new ExitLaserPodPacket(new BlockPos(9,9,9)));
  ok(LaserPodClientController.isActive&&EoClientSession.ends==0,"old source cannot exit current source");
  ClientPacketHooks.exitLaserPod(new ExitLaserPodPacket(null));ok(LaserPodClientController.isActive,"source-less exit ignored");
  ClientPacketHooks.exitLaserPod(new ExitLaserPodPacket(LaserPodClientController.activePodPos));
  ok(!LaserPodClientController.isActive&&LaserPodClientController.activePodPos==null&&EoClientSession.ends==1,"own empty rack session still closes");
  ok(podCamera.discarded&&LaserPodClientController.cameraEntity==null&&!mc.player.data.getBoolean("laser_pod_mode"),"own proxy and flag released");
  ok(mc.camera==missileCamera&&mc.cameraSets==0&&mc.options.sets==0&&mc.player.writes==0,"rack exit cannot steal missile camera or body orientation");
  ok(EoMouseInput.BUFFER.clears==0&&LaserPodClientController.mouseRestores==0,"rack exit cannot reset missile input");
  ok(LaserPodFlirEffects.changes==0&&HudWorldProjector.writes==0&&!LaserPodClientController.flirMode,"rack exit preserves missile shader and roll");
  MissileChaseCamController.active=false;LaserPodClientController.prepare();ClientPacketHooks.exitLaserPod(new ExitLaserPodPacket(LaserPodClientController.activePodPos));
  ok(mc.camera==mc.player&&mc.options.type==CameraType.THIRD_PERSON_FRONT&&mc.player.yaw==35&&mc.player.pitch==16,"ordinary rack exit restores camera and body");
  ok(EoMouseInput.BUFFER.clears==1&&LaserPodClientController.mouseRestores==1&&LaserPodFlirEffects.changes==1&&HudWorldProjector.writes==1,"ordinary exit restores input shader roll");
  LaserPodClientController.prepare();com.yourname.radaraddon.client.eo.RackSeekerTile.handles=true;
  ClientPacketHooks.exitLaserPod(new ExitLaserPodPacket(LaserPodClientController.activePodPos));ok(LaserPodClientController.isActive,"tile exit remains in tile domain");
  com.yourname.radaraddon.client.eo.RackSeekerTile.handles=false;LaserPodClientController.forceExitFromServer();
  mc.options.type=CameraType.FIRST_PERSON;MissileChaseCamController.begin(false);
  ok(MissileChaseCamController.previousCameraType==CameraType.THIRD_PERSON_BACK,"crew sight yields before native return camera capture");
  ok(mc.options.type==CameraType.FIRST_PERSON&&mc.mouseHandler.grabs==1,"native camera entry retained");
  LaserPodClientController.prepare();MissileChaseCamController.begin(true);
  ok(MissileChaseCamController.previousCameraType==CameraType.THIRD_PERSON_FRONT&&MissileChaseCamController.resumeLaserPod,"native pod return-camera preference retained");
  ok(mc.player.movement==1&&MitlFpvEffects.changes==1,"native MITL entry retained");
  var round=new net.minecraft.world.entity.Entity();MissileChaseCamController.targetId=round.getUUID();MissileChaseCamController.active=true;MissileChaseCamController.sessionMitl=true;com.yourname.radaraddon.crew.client.CrewFlightClient.crew=true;
  MissileChaseCamController.enterTest(round,false);ok(MissileChaseCamController.binds==1&&!MissileChaseCamController.sessionMitl,"same UUID crew observation clears previous steering mode");
  MissileChaseCamController.enterTest(round,false);ok(MissileChaseCamController.binds==2,"new exact crew request rebinds even for same UUID");
  com.yourname.radaraddon.crew.client.CrewFlightClient.crew=false;MissileChaseCamController.enterTest(round,false);ok(MissileChaseCamController.binds==2,"ordinary duplicate observation entry retains old no-op");
  MissileChaseCamController.sessionMitl=true;MissileChaseCamController.enterTest(round,false);ok(MissileChaseCamController.binds==3&&!MissileChaseCamController.sessionMitl,"changing MITL mode cannot be skipped by same UUID");
  System.out.println("PASS "+checks+" actual native camera lifetime checks; explicit graphics/input boundaries");
 }
}'''

def main():
 files={**S,P+'client/FlightCameraTest.java':TEST};javac=shutil.which('javac');java=str(Path(javac).with_name('java.exe'))
 with tempfile.TemporaryDirectory(prefix='crew-flight-camera-') as tmp:
  out=Path(tmp);paths=[]
  for path,body in files.items():
   f=out/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');paths.append(str(f))
  def compile(paths):
   r=subprocess.run([javac,'-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
  run=[java,'-cp',str(out/'classes'),'com.yourname.radaraddon.client.FlightCameraTest'];compile(paths)
  r=subprocess.run(run,cwd=out,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
  for name,old,new in [('LaserPodClientController','boolean seekerOwnsView=MissileChaseCamController.isActive();','boolean seekerOwnsView=false;'),('ClientPacketHooks','if(pkt.pos!=null && pkt.pos.equals(LaserPodClientController.activePodPos))',''),('MissileChaseCamController','com.yourname.radaraddon.crew.client.CrewOpticalClient.flightEntered();',''),('MissileChaseCamController',' && !com.yourname.radaraddon.crew.client.CrewFlightClient.controls()',''),('MissileChaseCamController',' && sessionMitl==mitl','')]:
   key=P+'client/'+name+'.java';f=out/key;assert old in files[key];f.write_text(files[key].replace(old,new,1),encoding='utf-8');compile([str(f)])
   r=subprocess.run(run,cwd=out,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(old,r.stdout,r.stderr);print('KILLED',old)
   f.write_text(files[key],encoding='utf-8');compile([str(f)])
if __name__=='__main__':main()
