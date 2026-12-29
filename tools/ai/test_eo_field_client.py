"""Run the production lost-signal branch and thermal vertex adapter with explicit client boundaries.

The controller's signal-loss block is extracted unchanged; it is not a full Minecraft camera test.
This catches the stale-roster auto-jump that previously reattached an expired missile camera.
"""
from pathlib import Path
import os, shutil, subprocess, tempfile

ROOT=Path(__file__).resolve().parents[2]
JAVA=ROOT/'src/main/java/com/yourname/radaraddon'

def jdk_tools():
    javac=os.environ.get('RADAR_JAVAC') or shutil.which('javac') or r'C:\Program Files\BellSoft\LibericaJDK-17\bin\javac.exe'
    java=str(Path(javac).with_name('java.exe' if str(javac).lower().endswith('.exe') else 'java'))
    return javac, java

def block(source, marker):
    start=source.index(marker)
    opening=source.index('{',start)
    depth=1;end=opening+1
    while depth:
        if source[end]=='{':depth+=1
        elif source[end]=='}':depth-=1
        end+=1
    return source[start:end]

def main():
    controller=(JAVA/'client/MissileChaseCamController.java').read_text(encoding='utf-8')
    tick=block(controller,'public static void onClientTick(')
    lost=block(tick,'if (noSignalTicks > 0)')
    pod=(JAVA/'client/LaserPodClientController.java').read_text(encoding='utf-8')
    camera_hooks='\n'.join(block(pod, marker) for marker in (
        'public static void forceCameraToPod(', 'public static void onCameraAngles(',
        'public static void onFov(')).replace('net.minecraft.client.Camera','Camera').replace(
        'com.yourname.radaraddon.client.display.MissileChaseFeedCapture','MissileChaseFeedCapture')
    preview=r'''class PreviewProbe {
 static boolean isActive=true;static Vec3 cameraTip=new Vec3();static void solveRenderPose(){}static float lookYaw=17,lookPitch=-6,lookRoll=4;
 static Object cameraEntity=new Object();static Minecraft mc=new Minecraft();static double smoothFovMul=.25,lastFovDeg;
 static void trySetPositionVS(Camera c,Vec3 p){c.pins++;}
 static boolean nestedFeedCapture(){return com.yourname.radaraddon.client.display.PeriscopeFeedCapture.isCapturing();}
 __HOOKS__
 static void run(){
  var c=new Camera();var a=new ViewportEvent.ComputeCameraAngles(c);var f=new ViewportEvent.ComputeFov();
  mc.gameRenderer.main=c;mc.camera=cameraEntity;MissileChaseFeedCapture.capturing=true;
  forceCameraToPod(c);onCameraAngles(a);onFov(f);
  FieldClientProbe.check(c.pins==0,"pod camera setup cannot replace seeker preview position");
  FieldClientProbe.check(a.yaw==0&&a.pitch==0,"pod aim cannot replace seeker preview angles");
  FieldClientProbe.check(f.fov==70&&LaserPodTrackClient.notes==0,"preview cannot consume pod zoom or alter pod FOV memory");
  MissileChaseFeedCapture.capturing=false;
  forceCameraToPod(c);onCameraAngles(a);onFov(f);
  FieldClientProbe.check(c.pins==2&&a.yaw==17&&a.pitch==-6,"normal pod pose resumes after nested capture");
  FieldClientProbe.check(f.fov==17.5&&lastFovDeg==17.5&&LaserPodTrackClient.notes==1,"normal pod zoom resumes after capture");
  FieldClientProbe.check(a.roll==4&&com.yourname.radaraddon.client.hmd.HudWorldProjector.roll==4,"pod picture roll is applied outside nested capture");
  var wide=new ViewportEvent.ComputeFov();wide.fov=110;onFov(wide);
  FieldClientProbe.check(wide.fov==17.5,"pod optics ignore the player's own FOV setting");
 }
}
class EoCameraMath {static final double REF_FOV=70.0;}
class Camera {int pins;}
class MissileChaseFeedCapture {static boolean capturing;static boolean isCapturing(){return capturing;}}
class MissileChaseCamController {static boolean isActive(){return false;}}
class LaserPodTrackClient {static int notes;static void noteFov(double f){notes++;}}
class ViewportEvent {
 static class ComputeCameraAngles {Camera c;float yaw,pitch,roll;ComputeCameraAngles(Camera c){this.c=c;}
  void setYaw(float f){yaw=f;}void setPitch(float f){pitch=f;}void setRoll(float f){roll=f;}Camera getCamera(){return c;}}
 static class ComputeFov {double fov=70;double getFOV(){return fov;}void setFOV(double f){fov=f;}}
}
'''.replace('__HOOKS__',camera_hooks)
    probe=r'''import com.yourname.radaraddon.client.thermal.ThermalVertexConsumer;
public class FieldClientProbe {
 static int n;static void check(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
 static boolean active=true,sessionMitl=true,wasNoSignalLmb,wasEscDown;static int noSignalTicks,exits,jumps,poses;
 static Minecraft mc=new Minecraft();
 static void exit(){exits++;active=false;noSignalTicks=0;}
 static void skipNoSignalToPod(){LaserPodClientController.holdFireUntilClickRelease();exit();}
 static void updateCamera(){poses++;}
 static void enterSlot(MitlFlightSlot slot,boolean mitl){jumps++;active=true;}
 static void tick(){__LOST__}
 public static void main(String[]args){
  noSignalTicks=3;
  tick();tick();check(exits==0,"white-out lasts its configured ticks");
  tick();check(exits==1&&!active,"expiry exits view despite stale in-flight roster");
  check(jumps==0,"no automatic selection of another missile");
  check(LaserPodClientController.gates==1,"return gates held fire button");
  tick();check(exits==1,"return exactly once");
  active=true;noSignalTicks=8;wasNoSignalLmb=false;GLFW.mouse=1;tick();
  check(exits==2&&noSignalTicks==0,"fresh click skips animation and returns");
  GLFW.mouse=0;active=true;noSignalTicks=8;wasEscDown=false;GLFW.key=1;tick();
  check(exits==3&&jumps==0,"escape returns, never selects a roster entry");
  Capture c=new Capture();var v=new ThermalVertexConsumer(c,220);
  v.vertex(.125,.5,-2).uv(.33f,.77f).normal(0,1,0).color(255,0,255,1).endVertex();
  check(c.x==.125&&c.y==.5&&c.z==-2,"model geometry is preserved, no bounding box substitution");
  check(Math.abs(c.u-.33)<.00001&&Math.abs(c.v-.77)<.00001,"texture cutout UV retained");
  check(c.r==220&&c.g==220&&c.b==220&&c.a==255,"magenta model tint does not become temperature");
  new ThermalVertexConsumer(null,220).vertex(0,0,0).endVertex();check(c.count==1,"unsupported material is skipped without proxy boxes");
  PreviewProbe.run();
  System.out.println("EO field client: "+n+" checks passed");
 }
}
class Minecraft {static class Renderer {Camera main;Camera getMainCamera(){return main;}} Renderer gameRenderer=new Renderer();Player player=new Player();Object camera;Object getCameraEntity(){return camera;}Window getWindow(){return new Window();}}
class Window {long getWindow(){return 1;}}
class Player {void setDeltaMovement(Vec3 v){}}
class Vec3 {static final Vec3 ZERO=new Vec3();double lengthSqr(){return 4;}}
class GLFW {static int mouse,key;static final int GLFW_KEY_ESCAPE=256,GLFW_MOUSE_BUTTON_LEFT=0,GLFW_PRESS=1;
 static int glfwGetKey(long w,int k){return key;}static int glfwGetMouseButton(long w,int b){return mouse;}}
class LaserPodClientController {static int gates;static void holdFireUntilClickRelease(){gates++;}}
class MitlFlightSlot {}
class MitlFlightRoster {static void prune(){}static MitlFlightSlot selectedSlot(){return new MitlFlightSlot();}}
class Capture implements com.mojang.blaze3d.vertex.VertexConsumer {
 double x,y,z;float u,v;int r,g,b,a,count;
 public Capture vertex(double x,double y,double z){this.x=x;this.y=y;this.z=z;return this;}
 public Capture color(int r,int g,int b,int a){this.r=r;this.g=g;this.b=b;this.a=a;return this;}
 public Capture uv(float u,float v){this.u=u;this.v=v;return this;}
 public Capture overlayCoords(int u,int v){return this;}public Capture uv2(int u,int v){return this;}
 public Capture normal(float x,float y,float z){return this;}public void endVertex(){count++;}
 public void defaultColor(int r,int g,int b,int a){}public void unsetDefaultColor(){}
}
'''.replace('__LOST__',lost)+preview
    consumer='''package com.mojang.blaze3d.vertex;public interface VertexConsumer {
      VertexConsumer vertex(double x,double y,double z);VertexConsumer color(int r,int g,int b,int a);
      VertexConsumer uv(float u,float v);VertexConsumer overlayCoords(int u,int v);VertexConsumer uv2(int u,int v);
      VertexConsumer normal(float x,float y,float z);void endVertex();void defaultColor(int r,int g,int b,int a);void unsetDefaultColor();}'''
    extras={
        'com/yourname/radaraddon/client/hmd/HudWorldProjector.java': '''package com.yourname.radaraddon.client.hmd;
public final class HudWorldProjector {public static float roll;public static void setViewRoll(float d){roll=d;}}''',
        'com/yourname/radaraddon/client/display/PeriscopeFeedCapture.java': '''package com.yourname.radaraddon.client.display;
public final class PeriscopeFeedCapture {public static boolean isCapturing(){return false;}}''',
        'com/yourname/radaraddon/client/display/DesignatorFeedCapture.java': '''package com.yourname.radaraddon.client.display;
public final class DesignatorFeedCapture {public static boolean isCapturing(){return false;}}''',
        'com/yourname/radaraddon/client/display/FcrBarrelFeedCapture.java': '''package com.yourname.radaraddon.client.display;
public final class FcrBarrelFeedCapture {public static boolean isCapturing(){return false;}}''',
        'com/yourname/radaraddon/client/display/WingmanEoFeedCapture.java': '''package com.yourname.radaraddon.client.display;
public final class WingmanEoFeedCapture {public static boolean isCapturing(){return false;}}''',
    }
    javac, java = jdk_tools()
    with tempfile.TemporaryDirectory(prefix='eo-field-client-') as tmp:
        w=Path(tmp);(w/'FieldClientProbe.java').write_text(probe,encoding='utf-8');(w/'VertexConsumer.java').write_text(consumer,encoding='utf-8')
        extra_files=[]
        for rel, text in extras.items():
            path=w/rel;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text,encoding='utf-8');extra_files.append(str(path))
        subprocess.run([javac,'-encoding','UTF-8','-d',str(w/'out'),str(w/'FieldClientProbe.java'),str(w/'VertexConsumer.java'),str(JAVA/'client/thermal/ThermalVertexConsumer.java'),*extra_files],check=True)
        subprocess.run([java,'-cp',str(w/'out'),'FieldClientProbe'],check=True)

if __name__=='__main__':main()
