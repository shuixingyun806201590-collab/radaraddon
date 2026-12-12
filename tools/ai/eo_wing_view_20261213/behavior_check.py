"""Focused wing camera / seeker lifecycle checks of whole production classes.

Minecraft/Forge/VS integration is a recording fixture; JOML is the real 1.10.5
library. This is not a game, a complete Forge compile, or a visual acceptance.
The older evidence fixture is imported without changing its contract or logs.
"""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / 'src/main/java'
P = 'com/yourname/radaraddon/'
_spec = importlib.util.spec_from_file_location('old_eo_fixture', ROOT / 'tools/ai/eo_flight_overlay_20261213/behavior_check.py')
old = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(old)
S = dict(old.S)


def fixture(name, body):
    package, _ = name.rsplit('/', 1)
    S[name + '.java'] = 'package ' + package.replace('/', '.') + ';\n' + body


fixture('net/minecraft/client/gui/GuiGraphics', '''public class GuiGraphics {
 public final java.util.List<int[]> scissors=new java.util.ArrayList<>(), fills=new java.util.ArrayList<>();
 public final java.util.List<Object[]> blits=new java.util.ArrayList<>();
 public int guiWidth(){return net.minecraft.client.Minecraft.MC.window.width;}public int guiHeight(){return net.minecraft.client.Minecraft.MC.window.height;}
 public void enableScissor(int x,int y,int r,int b){scissors.add(new int[]{x,y,r,b});}public void disableScissor(){}
 public void fill(int a,int b,int c,int d,int color){fills.add(new int[]{a,b,c,d,color});}public void blit(Object... a){blits.add(a);}public void drawManaged(Runnable r){r.run();}
}''')
fixture('com/mojang/blaze3d/vertex/PoseStack', '''public class PoseStack {
 public final org.joml.Matrix4f matrix=new org.joml.Matrix4f().rotationY((float)Math.PI);
 public Pose last(){return new Pose(matrix);}public record Pose(org.joml.Matrix4f pose){}
}''')
fixture('com/mojang/blaze3d/systems/RenderSystem', '''public class RenderSystem {
 public static final org.joml.Matrix4f modelView=new org.joml.Matrix4f();
 public static org.joml.Matrix4f getModelViewMatrix(){return modelView;}
}''')
fixture('net/minecraftforge/client/event/RenderLevelStageEvent', '''public class RenderLevelStageEvent {
 public enum Stage {AFTER_PARTICLES,AFTER_LEVEL}private final Stage stage;
 public final com.mojang.blaze3d.vertex.PoseStack pose=new com.mojang.blaze3d.vertex.PoseStack();
 public final org.joml.Matrix4f projection=new org.joml.Matrix4f().perspective((float)Math.toRadians(70),960f/540f,.05f,10000f);
 public RenderLevelStageEvent(Stage s){stage=s;}public Stage getStage(){return stage;}
 public com.mojang.blaze3d.vertex.PoseStack getPoseStack(){return pose;}public org.joml.Matrix4f getProjectionMatrix(){return projection;}
 public net.minecraft.client.Camera getCamera(){return net.minecraft.client.Minecraft.MC.gameRenderer.camera;}
}''')
fixture('net/minecraftforge/client/event/ViewportEvent', '''public class ViewportEvent {
 public static class ComputeCameraAngles {public net.minecraft.client.Camera getCamera(){return net.minecraft.client.Minecraft.MC.gameRenderer.camera;}public double getPartialTick(){return .5;}public void setYaw(float v){}public void setPitch(float v){}public void setRoll(float v){}}
 public static class ComputeFov {public double fov=70;public boolean usedConfiguredFov(){return true;}public net.minecraft.client.Camera getCamera(){return net.minecraft.client.Minecraft.MC.gameRenderer.camera;}public double getFOV(){return fov;}public void setFOV(double v){fov=v;}}
}''')
fixture(P+'client/ShaderPipelineCompat', 'public class ShaderPipelineCompat {public static boolean shadow;public static boolean shadowPass(){return shadow;}}')

SUPPORT = old.SUPPORT[:old.SUPPORT.index(' static void shortTContract()')] + '''
 static void finish(){System.out.println("Production wing view behavior: "+checks+" checks, "+failures+" failed");if(failures>0)System.exit(1);}
}
'''
IMPORTS = old.SUPPORT.split('class Env {')[0]

CHECKS = r'''public class WingBehavior {
 static Object motion()throws Exception{return Env.field(FlightPhotoView.class,"motion");}
 static Object get(String name)throws Exception{Field f=motion().getClass().getDeclaredField(name);f.setAccessible(true);return f.get(motion());}
 static void put(String name,Object value)throws Exception{Field f=motion().getClass().getDeclaredField(name);f.setAccessible(true);f.set(motion(),value);}
 static boolean selected()throws Exception{return (boolean)get("selected");}
 static double blend(long at)throws Exception{Method m=motion().getClass().getDeclaredMethod("blend",long.class);m.setAccessible(true);return (double)m.invoke(motion(),at);}
 static Vec3 camera(){CraftClient.camera(new ViewportEvent.ComputeCameraAngles());return Env.mc.gameRenderer.camera.at;}
 static void settled()throws Exception{put("transition",System.nanoTime()-900_000_000L);}
 static void cameraContract()throws Exception{
  Env.init();Vec3 normal=camera();Env.tapT();
  Env.ok(selected(),"short T retains wing camera selection when an optical seeker exists");
  Env.ok(RackSeekerTile.flightFollowing(),"the same short T opens the seeker alongside the wing camera");
  long transition=(long)get("transition");
  Env.near(blend(transition),0,1e-12,"camera transition starts at the previous normal view");
  Env.near(blend(transition+210_000_000L),.5,1e-12,"camera has a smooth intermediate pose at 210 ms");
  Env.near(blend(transition+420_000_000L),1,1e-12,"camera completes its original 420 ms move");
  put("transition",System.nanoTime()-210_000_000L);Vec3 middle=camera();settled();Vec3 wing=camera();
  Env.ok(wing.distanceTo(normal)>1,"actual main camera moves away from the normal aircraft view");
  Env.ok(middle.distanceTo(normal)>0.05&&middle.distanceTo(wing)>0.05,"actual camera samples an intermediate position instead of teleporting");
  double t=middle.subtract(normal).dot(wing.subtract(normal))/wing.distanceToSqr(normal);
  Env.ok(t>.45&&t<.55,"actual midpoint lies between the normal and wing camera endpoints");
  Env.ok(Env.count(EoAction.BEGIN)==1&&Env.count(EoAction.ENTER)==0,"combined view opens one subview and never the full pod");
  double yaw=Env.aim().yaw();EoMouseInput.capture(20,0);Env.near(Env.aim().yaw()-yaw,3,1e-9,"combined view preserves aircraft mouse sensitivity");
 }
 static GuiGraphics pane(){GuiGraphics g=new GuiGraphics();RackSeekerTile.onRenderGui(new RenderGuiEvent.Post(g));return g;}
 static void renderContract()throws Exception{
  Env.init();Env.tapT();settled();Vec3 cam=camera();
  Env.ok(pane().scissors.isEmpty(),"wing seeker waits for a valid main-world projection sample");
  Vec3 eye=(Vec3)Env.field(RackSeekerTile.class,"eye");Vec3 target=eye.add(20,-10,100);
  Env.ack(-1,"TRACKING",target).target=new com.yourname.radaraddon.eo.OpticalTargetRef(com.yourname.radaraddon.eo.OpticalTargetKind.SHIP);long sends=EoNetwork.sent.size();
  RackSeekerTile.onWorldRender(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_PARTICLES));
  GuiGraphics g=pane();Env.ok(!g.scissors.isEmpty(),"main world render supplies a visible seeker pane");
  if(!g.scissors.isEmpty()){
   int[] box=g.scissors.get(0);int x=(box[0]+box[2])/2,y=(box[1]+box[3])/2;
   double scale=270.0/Math.tan(Math.toRadians(35));Vec3 v=target.subtract(cam);
   Env.near(x,480-v.x/v.z*scale,1.1,"pane follows the finite weapon sight projection horizontally");
   Env.near(y,270-v.y/v.z*scale,1.1,"pane includes actual rack-camera vertical parallax");
   Env.ok(Math.abs(x-480)>20&&Math.abs(y-270)>10,"weapon pane can separate from the fixed mouse control circle");
   MissileChaseFeedCapture.capturing=true;RenderLevelStageEvent nested=new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_PARTICLES);nested.pose.matrix.identity();
   RackSeekerTile.onWorldRender(nested);MissileChaseFeedCapture.capturing=false;GuiGraphics after=pane();
   Env.ok(!after.scissors.isEmpty()&&java.util.Arrays.equals(box,after.scissors.get(0)),"nested feed camera cannot overwrite the main projection");
   ShaderPipelineCompat.shadow=true;RackSeekerTile.onWorldRender(nested);ShaderPipelineCompat.shadow=false;after=pane();
   Env.ok(!after.scissors.isEmpty()&&java.util.Arrays.equals(box,after.scissors.get(0)),"shader shadow camera cannot overwrite the main projection");
  }
  Env.ok(EoNetwork.sent.size()==sends,"per-frame pose and projection sampling sends no extra network packets");
  Env.press(EoKeys.UNTRACK);Env.rackTick();Env.release(EoKeys.UNTRACK);
  RackSeekerTile.onWorldRender(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_PARTICLES));g=pane();
  Env.ok(!g.scissors.isEmpty(),"local G release immediately restores the free seeker pane");
  if(!g.scissors.isEmpty()){
   int[] free=g.scissors.get(0);
   Env.ok((free[0]+free[2])/2==480&&(free[1]+free[3])/2==270,"old TRACKING snapshot cannot reapply target parallax after local G release");
  }
  // Partial clipping preserves the real center rather than moving the aim point inward.
  target=cam.add(115,0,100);Env.ack(EoClientSession.lastSentSequence(),"TRACKING",target).target=new com.yourname.radaraddon.eo.OpticalTargetRef(com.yourname.radaraddon.eo.OpticalTargetKind.SHIP);
  RackSeekerTile.onWorldRender(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_PARTICLES));g=pane();
  Env.ok(!g.scissors.isEmpty()&&!g.blits.isEmpty(),"near-edge projection retains the visible part of its pane");
  if(!g.scissors.isEmpty()&&!g.blits.isEmpty()){
   int[] clipped=g.scissors.get(0);Object[] video=g.blits.get(0);
   Env.ok(clipped[0]==0&&clipped[1]>=0&&clipped[2]<=960&&clipped[3]<=540,"near-edge pane is clipped within the GUI viewport");
   Env.near(((Number)video[1]).doubleValue()+((Number)video[3]).doubleValue()/2,480-115.0/100*270/Math.tan(Math.toRadians(35)),1.1,"clipping does not pull the optical center away from its actual projection");
  }
  target=cam.add(400,0,100);Env.ack(EoClientSession.lastSentSequence(),"TRACKING",target).target=new com.yourname.radaraddon.eo.OpticalTargetRef(com.yourname.radaraddon.eo.OpticalTargetKind.SHIP);
  RackSeekerTile.onWorldRender(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_PARTICLES));
  Env.ok(pane().scissors.isEmpty(),"offscreen actual weapon direction does not become a false screen-edge aim point");
  // A view behind the main camera cannot become a falsely centered or edge-clamped direction.
  Env.init();Env.tapT();settled();camera();com.yourname.radaraddon.vs2.VsPhysics.yaw=180;
  RackSeekerTile.onWorldRender(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_PARTICLES));
  Env.ok(pane().scissors.isEmpty(),"behind-camera weapon view is hidden instead of pretending to point at screen center");
 }
 public static void main(String[] args)throws Exception{
  cameraContract();if(args.length>0&&args[0].equals("baseline")){Env.finish();return;}
  // A normal exit starts the reverse curve at its current pose, not at zero.
  Env.init();Env.tapT();settled();Env.tapT();long out=(long)get("transition");
  Env.ok(!selected()&&!RackSeekerTile.flightFollowing(),"second T closes the seeker and selects normal camera");
  Env.near(blend(out),1,1e-12,"normal T exit starts at the wing endpoint");
  Env.near(blend(out+210_000_000L),.5,1e-12,"normal T exit remains smooth");
  put("transition",System.nanoTime()-210_000_000L);Env.tapT();long back=(long)get("transition");
  Env.ok(selected()&&blend(back)>.45&&blend(back)<.55,"reversing the exit retains its intermediate camera pose");
  // I only closes/reopens the seeker while T's camera remains selected.
  Env.init();Env.tapT();settled();Vec3 wing=camera();RackSeekerTile.toggleControl();
  Env.ok(selected()&&!RackSeekerTile.flightFollowing()&&!RackSeekerTile.controlling(),"I closes only the seeker and keeps wing observation");
  Env.near(camera().distanceTo(wing),0,1e-9,"I close leaves the actual wing camera in place");
  double yaw=Env.aim().yaw();EoMouseInput.capture(20,0);Env.near(Env.aim().yaw()-yaw,3,1e-9,"I close retains aircraft mouse ownership");
  RackSeekerTile.toggleControl();Env.ok(selected()&&RackSeekerTile.flightFollowing(),"I reopens a wing seeker without entering manual takeover");
  yaw=Env.aim().yaw();EoMouseInput.capture(20,0);Env.near(Env.aim().yaw()-yaw,3,1e-9,"I reopen retains aircraft mouse ownership");
  RackSeekerTile.toggleControl();long begins=Env.count(EoAction.BEGIN);Env.tapT();
  Env.ok(!selected()&&!RackSeekerTile.flightFollowing()&&Env.count(EoAction.BEGIN)==begins,"T after I close exits camera instead of reopening seeker");
  // A silent server refusal times out only the pane; next T still exits camera.
  Env.init();Env.tapT();Env.setField(RackSeekerTile.class,"sessionStartedNanos",System.nanoTime()-6_000_000_000L);Env.rackTick();
  Env.ok(selected()&&!RackSeekerTile.flightFollowing(),"seeker timeout leaves the independently selected camera intact");
  begins=Env.count(EoAction.BEGIN);Env.tapT();
  Env.ok(!selected()&&!RackSeekerTile.flightFollowing()&&Env.count(EoAction.BEGIN)==begins,"T after timeout exits without silently retrying BEGIN");
  // Empty / no imaging rack cannot manufacture a takeover. A restored rack must not invert T.
  Env.init();Env.tapT();HudRadarScope.selected=new AirbornePylonSnap(Env.RACK,"empty",(byte)1,(byte)0,(byte)1,false);Env.rackTick();
  Env.ok(selected()&&!RackSeekerTile.flightFollowing(),"empty rack closes the pane but preserves the selected camera");
  HudRadarScope.selected=new AirbornePylonSnap(Env.RACK,"restored",(byte)1,(byte)1,(byte)1,true);Env.rackTick();begins=Env.count(EoAction.BEGIN);Env.tapT();
  Env.ok(!selected()&&!RackSeekerTile.flightFollowing()&&Env.count(EoAction.BEGIN)==begins,"T after rack recovery exits camera without inverted pane toggle");
  Env.init();HudRadarScope.selected=null;Env.rackTick();Env.tapT();RackSeekerTile.toggleControl();
  Env.ok(selected()&&!RackSeekerTile.controlling(),"no-rack wing observation remains available without manual seeker state");
  Env.init();RackSeekerTile.toggleControl();yaw=Env.aim().yaw();EoMouseInput.capture(20,0);
  Env.near(Env.aim().yaw(),yaw,0,"standalone I outside wing mode retains original manual seeker ownership");
  // Restoring wing selection also restores its existing zoom route, not throttle wheel input.
  Env.init();Env.tapT();settled();InputEvent.MouseScrollingEvent wheel=new InputEvent.MouseScrollingEvent(3);CraftClient.scroll(wheel);
  Env.ok(wheel.canceled&&(double)get("steps")>0,"combined mode routes the wheel to wing camera zoom");
  Env.near((double)Env.field(CraftClient.class,"wheel"),0,0,"wing zoom does not leave queued throttle steps");
  put("lastZoom",System.nanoTime()-100_000_000L);ViewportEvent.ComputeFov lens=new ViewportEvent.ComputeFov();FlightPhotoView.lens(lens);
  Env.ok(lens.fov>0&&lens.fov<70,"actual FOV event applies smooth wing zoom while the seeker is open");
  Env.press(CraftKeys.UP);Env.craftTick();Env.release(CraftKeys.UP);
  CraftInputPacket input=(CraftInputPacket)CraftNetwork.CHANNEL.sent.get(CraftNetwork.CHANNEL.sent.size()-1);
  Env.ok((input.keys()&1)!=0&&input.steps()==0,"PgUp still controls throttle during wing zoom");
  // Large old photographic framing must not cover the separate optical pane.
  GuiGraphics g=new GuiGraphics();FlightPhotoView.framing(new RenderGuiEvent.Pre(g));
  Env.ok(g.fills.isEmpty(),"active seeker hides the large photo framing mask");
  RackSeekerTile.toggleControl();g=new GuiGraphics();FlightPhotoView.framing(new RenderGuiEvent.Pre(g));
  Env.ok(g.fills.isEmpty(),"I closing the pane does not flash the old dark framing mask");
  Env.tapT();put("transition",System.nanoTime()-210_000_000L);g=new GuiGraphics();FlightPhotoView.framing(new RenderGuiEvent.Pre(g));
  Env.ok(g.fills.isEmpty(),"normal T blend-out does not flash the old dark framing mask");
  Env.init();HudRadarScope.selected=null;Env.rackTick();Env.tapT();settled();g=new GuiGraphics();FlightPhotoView.framing(new RenderGuiEvent.Pre(g));
  Env.ok(!g.fills.isEmpty(),"photo-only entry without an optical rack retains original framing");
  // Normal loss of flight ownership still clears both modes, and long T keeps its old route.
  Env.init();Env.tapT();Env.mc.windowActive=false;Env.craftTick();Env.rackTick();
  Env.ok(!selected()&&!RackSeekerTile.flightFollowing(),"focus loss clears camera and seeker selection");
  Env.init();Env.tapT();Env.press(KeyBindings.HUD_EO);FlightPhotoView.routeKey();put("pressed",System.nanoTime()-1_600_000_000L);
  Env.ok(FlightPhotoView.routeKey()&&!selected()&&!RackSeekerTile.flightFollowing(),"long T retains old pod routing and releases combined view");Env.release(KeyBindings.HUD_EO);
  renderContract();
  Env.finish();
 }
}'''

# A3-A6 from the earlier delivered behavior contract remain byte-for-byte tests,
# except for their entry call: that old call asserted the now-superseded fixed
# screen-center pane instead of the restored wing camera. The new camera contract
# above covers entry; all later ACK, session, key, and lifecycle checks are kept.
COMPATIBILITY = old.FULL.replace('public class OverlayBehavior', 'public class OverlayCompatibility').replace('Env.shortTContract();', 'Env.init();Env.tapT();', 1)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--baseline-ref', help='Run the same camera contract against a pinned old local snapshot; failure is required')
    parser.add_argument('--keep', type=Path)
    parser.add_argument('--joml', type=Path, default=Path('/workspace/scratch/6437c2debb1a/weather-vis3-runtime/libraries/org/joml/joml/1.10.5/joml-1.10.5.jar'))
    args = parser.parse_args()
    javac = os.environ.get('RADAR_JAVAC') or shutil.which('javac')
    if not javac:
        raise SystemExit('Set RADAR_JAVAC to a JDK 17 compiler')
    java = str(Path(javac).with_name('java.exe' if os.name == 'nt' else 'java'))
    if not args.joml.is_file():
        raise SystemExit('Real JOML jar required: --joml <joml-1.10.5.jar>')
    paths = old.ACTUAL + [P+'client/eo/RackFlightFollowState.java']
    if not args.baseline_ref:
        paths += [str(p.relative_to(JAVA)) for p in (JAVA/P/'client/eo').glob('RackSeekerProject*.java')]
    hashes, log = {}, []
    with tempfile.TemporaryDirectory(prefix='eo-wing-behavior-') as temp:
        work = Path(temp)
        files = []
        for path, body in S.items():
            dest = work/'fixture'/path
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_text(body, encoding='utf-8')
            files.append(str(dest))
        for path in paths:
            body = subprocess.check_output(['git','show',args.baseline_ref+':src/main/java/'+path],cwd=ROOT,text=True) if args.baseline_ref else (JAVA/path).read_text(encoding='utf-8')
            dest = work/'production'/path
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_text(body, encoding='utf-8')
            hashes['src/main/java/'+path] = hashlib.sha256(body.encode()).hexdigest()
            files.append(str(dest))
        runners=[('Env',SUPPORT), ('WingBehavior',IMPORTS+CHECKS)]
        if not args.baseline_ref:runners.append(('OverlayCompatibility',IMPORTS+COMPATIBILITY))
        for name, body in runners:
            dest=work/(name+'.java')
            dest.write_text(body,encoding='utf-8')
            files.append(str(dest))
        run=subprocess.run([javac,'--release','17','-encoding','UTF-8','-cp',str(args.joml),'-d',str(work/'out'),*files],capture_output=True,text=True)
        log.append(run.stdout+run.stderr)
        print(log[-1],end='')
        if run.returncode:
            raise SystemExit(run.returncode)
        header=f'Compiled {len(paths)} complete production classes with Java 17 and real JOML; remaining environment is isolated fixtures.'
        print(header);log.append(header)
        command=[java,'-cp',os.pathsep.join([str(work/'out'),str(args.joml)]),'WingBehavior']
        if args.baseline_ref:command.append('baseline')
        run=subprocess.run(command,capture_output=True,text=True,timeout=30)
        print(run.stdout+run.stderr,end='');log.append(run.stdout+run.stderr)
        passed=run.returncode==0
        if args.baseline_ref:
            passed=run.returncode!=0 and 'FAIL short T retains wing camera selection' in run.stdout
            marker='EXPECTED BASELINE CAMERA REGRESSION' if passed else 'BASELINE DID NOT DEMONSTRATE THE REQUIRED CAMERA REGRESSION'
            print(marker);log.append(marker)
        else:
            run=subprocess.run([java,'-cp',os.pathsep.join([str(work/'out'),str(args.joml)]),'OverlayCompatibility'],capture_output=True,text=True,timeout=30)
            print('Unchanged prior ACK/session/input/lifecycle contract:');log.append('Unchanged prior ACK/session/input/lifecycle contract:')
            print(run.stdout+run.stderr,end='');log.append(run.stdout+run.stderr)
            passed=passed and run.returncode==0
        if args.keep:
            args.keep.mkdir(parents=True,exist_ok=True)
            (args.keep/'output.log').write_text('\n'.join(log),encoding='utf-8')
            (args.keep/'source-sha256.json').write_text(json.dumps(hashes,indent=2)+'\n',encoding='utf-8')
        if not passed:raise SystemExit(1)


if __name__=='__main__':
    main()
