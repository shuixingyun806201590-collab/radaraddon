"""Run actual ReplayScreen input method bodies with GLFW/widget boundaries and the real free camera.

This is an input seam probe, not a full Minecraft Screen/GL execution.
"""
from pathlib import Path
import re
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "src/main/java/com/yourname/radaraddon"


def method(source, name):
    match = re.search(r"(?:    @Override )?    (?:private|public) (?:static )?[^\n{]+\b" + name + r"\([^\n]*\)\s*\{", source)
    if not match:
        # Single-line @Override declarations use just one indentation block.
        match = re.search(r"    (?:@Override )?(?:private|public) (?:static )?[^\n{]+\b" + name + r"\([^\n]*\)\s*\{", source)
    if not match:
        raise AssertionError(f"missing production input method {name}")
    start = source.index("{", match.start())
    depth = 1
    end = start + 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[match.start():end]


PREFIX = r'''
package com.yourname.radaraddon.client.observer;
import java.util.*;
import com.yourname.radaraddon.observer.*;
import com.yourname.radaraddon.client.observer.replay.ReplayFocus;
import com.yourname.radaraddon.client.observer.replay.ReplaySkyStyle;
public class ReplayScreenInputProbe extends ScreenBoundary {
    final ReplayFocus interest=new ReplayFocus();
    final Map<Long,BodyBoundary> bodies=Map.of(1L,new BodyBoundary(1),2L,new BodyBoundary(2));
    ButtonBoundary focusButton=new ButtonBoundary();
    ButtonBoundary skyButton=new ButtonBoundary();
    ReplaySkyStyle skyStyle=ReplaySkyStyle.DAY;
    final ReplayFreeCamera freeCamera=new ReplayFreeCamera();
    final Set<Integer> heldKeys=new HashSet<>();
    final ReplayChase chase=new ReplayChase();
    final ClipBoundary clip=new ClipBoundary();
    final MinecraftBoundary minecraft=new MinecraftBoundary();
    ObserverPose lastWorldCamera=new ObserverPose(10,100,20,10,100,21,0);
    ObserverView view=ObserverView.ORBIT,viewBeforeChase=ObserverView.ORBIT;
    ButtonBoundary freeButton=new ButtonBoundary();
    double lastCameraRange=180,time=1000,distanceScale=1,tacticalRadius=180,fov=62,orbit,elevation=35;
    boolean showLabels=true,timelineDrag,orbitDrag,fullscreen,closed;
    int chaseState,page,toggles,seeks,measureCycles,rebuilds;
    void rebuildWidgets(){rebuilds++;}
    long selected=1,measure;Object lastSelected;
    String renderNotice="";
    void togglePlay(){toggles++;}
    void seek(double t){time=t;seeks++;}
    void cycleMeasure(){measureCycles++;}
    int height=720,width=1280;
    static boolean hasAltDown(){return GLFW.alt;}
'''
SUFFIX = r'''
    static int checks;
    static void check(boolean b,String message){checks++;if(!b)throw new AssertionError(message);}
    static void near(double a,double b,String message){check(Math.abs(a-b)<1e-9,message+" "+a+" vs "+b);}
    void press(int key){GLFW.down.add(key);keyPressed(key,0,0);}
    void release(int key){GLFW.down.remove(key);keyReleased(key,0,0);}
    static ReplayScreenInputProbe fresh(){GLFW.focus=true;GLFW.alt=false;GLFW.down.clear();ReplayChase.latestCalls=0;return new ReplayScreenInputProbe();}
    public static void main(String[] args){
        ReplayScreenInputProbe s=fresh();
        s.press(GLFW.GLFW_KEY_W);
        check(s.freeCamera.active(),"W enters free mode via production key handler");
        near(s.freeCamera.pose().x(),10,"entry retains displayed world position");
        near(s.freeCamera.pose().z(),20,"entry does not teleport to selected vehicle");
        s.moveCamera(1.0/60);
        check(s.freeCamera.pose().z()>20,"W moves horizontally toward current view");
        near(s.freeCamera.pose().y(),100,"W does not rise");
        s.release(GLFW.GLFW_KEY_W);
        check(!s.heldKeys.contains(GLFW.GLFW_KEY_W),"release clears held movement");
        s.clearInput();double stopped=s.freeCamera.pose().z();s.moveCamera(.1);
        near(s.freeCamera.pose().z(),stopped,"explicit input clear stops smoothing velocity");
        s.press(GLFW.GLFW_KEY_LEFT_SHIFT);s.moveCamera(.1);
        check(s.freeCamera.pose().y()>100,"Shift moves upward through production input mapping");
        s.release(GLFW.GLFW_KEY_LEFT_SHIFT);s.clearInput();double y=s.freeCamera.pose().y();
        s.press(GLFW.GLFW_KEY_RIGHT_CONTROL);s.moveCamera(.1);
        check(s.freeCamera.pose().y()<y,"right Ctrl also descends");
        s.clearInput();GLFW.down.clear();
        s.press(GLFW.GLFW_KEY_LEFT_SHIFT);s.press(GLFW.GLFW_KEY_LEFT_CONTROL);y=s.freeCamera.pose().y();s.moveCamera(.1);
        near(s.freeCamera.pose().y(),y,"opposing vertical inputs cancel");
        s.clearInput();GLFW.down.clear();
        s.press(GLFW.GLFW_KEY_W);s.moveCamera(.1);GLFW.focus=false;
        ObserverPose before=s.freeCamera.pose();s.moveCamera(4);
        near(s.freeCamera.pose().z(),before.z(),"unfocused window cannot drift");
        check(s.heldKeys.isEmpty(),"focus loss clears keyboard state");
        GLFW.focus=true;s.moveCamera(.1);near(s.freeCamera.pose().z(),before.z(),"refocus cannot resume a stale held key");
        s.press(GLFW.GLFW_KEY_W);GLFW.down.remove(GLFW.GLFW_KEY_W);s.moveCamera(.1);
        check(!s.heldKeys.contains(GLFW.GLFW_KEY_W),"physical poll recovers a missed release event");
        s.press(GLFW.GLFW_KEY_W);s.timelineDrag=true;before=s.freeCamera.pose();s.moveCamera(.1);
        near(s.freeCamera.pose().z(),before.z(),"dragging timeline does not translate camera");s.timelineDrag=false;
        GLFW.alt=true;before=s.freeCamera.pose();s.moveCamera(.1);
        near(s.freeCamera.pose().z(),before.z(),"Alt optical-zoom chord suppresses movement");GLFW.alt=false;
        s.press(GLFW.GLFW_KEY_3);check(!s.freeCamera.active()&&s.view==ObserverView.WING_RIGHT,"numbered preset leaves free mode");
        s.release(GLFW.GLFW_KEY_3);s.press(GLFW.GLFW_KEY_F);check(s.freeCamera.active(),"F enters free camera");
        s.keyPressed(GLFW.GLFW_KEY_F,0,0);check(s.freeCamera.active(),"key repeat does not toggle free mode back off");
        s.release(GLFW.GLFW_KEY_F);s.press(GLFW.GLFW_KEY_F);check(!s.freeCamera.active(),"next distinct F press returns to follow");
        s=fresh();s.press(GLFW.GLFW_KEY_LEFT_CONTROL);check(!s.freeCamera.active(),"Ctrl FOV chord does not enter free mode from follow");
        s=fresh();s.press(GLFW.GLFW_KEY_V);s.keyPressed(GLFW.GLFW_KEY_V,0,0);s.keyPressed(GLFW.GLFW_KEY_V,0,0);
        check(ReplayChase.latestCalls==1,"holding V scans projectile history only once");
        check(s.chase.active()&&s.view==ObserverView.WEAPON,"V enters actual chase handler");
        s.release(GLFW.GLFW_KEY_V);s.press(GLFW.GLFW_KEY_W);
        check(s.freeCamera.active()&&!s.chase.active(),"free movement stops munition follow");
        s.press(GLFW.GLFW_KEY_9);check(!s.freeCamera.active()&&s.chase.active(),"9 leaves free mode and starts chase");
        s.cycleTarget(1);check(s.selected==2&&!s.chase.active(),"changing vehicle exits munition chase rather than leaving camera on old projectile");
        s.release(GLFW.GLFW_KEY_W);s.press(GLFW.GLFW_KEY_W);before=s.freeCamera.pose();s.cycleTarget(1);
        check(s.selected==1&&s.freeCamera.active(),"changing selection in free mode retains free movement");
        near(s.freeCamera.pose().z(),before.z(),"selection cannot teleport free camera");
        s.press(GLFW.GLFW_KEY_SPACE);s.keyPressed(GLFW.GLFW_KEY_SPACE,0,0);
        check(s.toggles==1,"space toggles playback once per press");
        s.press(GLFW.GLFW_KEY_RIGHT);s.keyPressed(GLFW.GLFW_KEY_RIGHT,0,0);
        check(s.seeks==1,"held time jump cannot race through recording");
        s.press(GLFW.GLFW_KEY_W);s.press(GLFW.GLFW_KEY_0);
        check(!s.freeCamera.active()&&s.distanceScale==1&&s.fov==ObserverRig.DEFAULT_FOV_DEGREES,"0 exits free camera and resets follow framing");
        s=fresh();s.lastWorldCamera=null;s.press(GLFW.GLFW_KEY_W);check(!s.freeCamera.active(),"cannot enter with no rendered camera");
        s=fresh();s.press(GLFW.GLFW_KEY_W);s.press(GLFW.GLFW_KEY_Z);
        check(s.fullscreen&&s.rebuilds==1&&!s.heldKeys.contains(GLFW.GLFW_KEY_W),"Z enters fullscreen, rebuilds the widgets and drops held movement");
        s.keyPressed(GLFW.GLFW_KEY_Z,0,0);s.keyPressed(GLFW.GLFW_KEY_Z,0,0);check(s.fullscreen&&s.rebuilds==1,"holding Z (key repeat) cannot flicker fullscreen");
        s.moveCamera(.1);check(s.heldKeys.contains(GLFW.GLFW_KEY_Z),"Z still physically held stays held across the poll");
        s.release(GLFW.GLFW_KEY_Z);s.press(GLFW.GLFW_KEY_ESCAPE);check(!s.fullscreen&&!s.superClosed&&s.rebuilds==2,"Esc in fullscreen only leaves fullscreen");
        s.keyPressed(GLFW.GLFW_KEY_ESCAPE,0,0);check(!s.superClosed,"holding Esc after leaving fullscreen does not close the replay");
        s.release(GLFW.GLFW_KEY_ESCAPE);s.press(GLFW.GLFW_KEY_ESCAPE);check(s.superClosed,"a new Esc press closes the replay as before");
        s=fresh();s.press(GLFW.GLFW_KEY_Z);s.release(GLFW.GLFW_KEY_Z);s.press(GLFW.GLFW_KEY_Z);check(!s.fullscreen&&s.rebuilds==2,"a second Z press leaves fullscreen");
        s=fresh();check(s.interest.focused(),"default view suppresses unrelated vehicles");
        check(s.interest.visible(1,1)&&!s.interest.visible(2,1),"only selected visible initially");
        s.press(GLFW.GLFW_KEY_P);s.keyPressed(GLFW.GLFW_KEY_P,0,0);
        check(s.interest.pinned(1),"P pins once despite key repeat");
        s.select(1);check(s.selected==2&&s.interest.visible(1,2)&&s.interest.visible(2,2),"pinned first + selected second form a duel");
        check(!s.interest.visible(3,2),"parked third vehicle cannot take a label");
        check(s.interest.order(List.of(3L,1L,2L),2).equals(List.of(2L,1L)),"stable selected/pinned priority independent of frame order");
        s.press(GLFW.GLFW_KEY_L);s.keyPressed(GLFW.GLFW_KEY_L,0,0);
        check(!s.interest.focused()&&s.interest.visible(3,2),"L restores all without repeat toggling");
        check(s.interest.order(List.of(3L,1L,2L),2).equals(List.of(2L,1L,3L)),"all view still prioritizes selected and pinned");
        s.release(GLFW.GLFW_KEY_L);s.press(GLFW.GLFW_KEY_L);
        s.pinBody(1);check(!s.interest.pinned(1)&&!s.interest.visible(1,2),"unpin removes former duel partner");
        s.pinBody(999);check(!s.interest.pinned(999),"unknown body cannot be pinned");
        s.pinBody(1);check(s.interest.order(List.of(3L,2L),2).equals(List.of(2L)),"missing recorded pose is not fabricated by pinning");
        check(Double.isNaN(s.tacticalRadius),"select/pin/mode invalidates initial framing");
        s=fresh();s.interest.toggleMode();s.measure=2;s.toggleFocus();
        check(s.measure==0,"focus clears measurement to an invisible object");
        s.pinBody(2);s.measure=2;s.pinBody(2);
        check(s.measure==0,"unpin clears stale measurement line");
        s=fresh();s.press(GLFW.GLFW_KEY_K);s.keyPressed(GLFW.GLFW_KEY_K,0,0);
        check(s.skyStyle==ReplaySkyStyle.DUSK,"K changes presentation sky once per press");
        check(s.renderNotice.contains("非战时天气"),"sky change does not claim recorded weather");
        s.release(GLFW.GLFW_KEY_K);s.press(GLFW.GLFW_KEY_K);
        check(s.skyStyle==ReplaySkyStyle.NIGHT,"second press chooses night");
        s.press(GLFW.GLFW_KEY_Z);s.release(GLFW.GLFW_KEY_K);s.press(GLFW.GLFW_KEY_K);
        check(s.fullscreen&&s.skyStyle==ReplaySkyStyle.OFF,"K works while fullscreen");
        s.release(GLFW.GLFW_KEY_K);s.press(GLFW.GLFW_KEY_K);
        check(s.skyStyle==ReplaySkyStyle.DAY,"four styles cycle back to day");
        for(int w=320;w<=1920;w+=16){
            s.width=w;int button=s.toolbarWidth();
            check(button>=30,"toolbar targets retain usable width at "+w);
            check(10+6*(button+4)+button<=w-2,"seventh sky button fits logical width "+w);
        }
        for(int h=240;h<=1200;h+=6){
            s.height=h;
            check(s.focusY()>=57+s.slots()*18+4,"focus button is below list hit area at GUI height "+h);
            check(s.freeY()>=s.focusY()+18+4,"free button does not cover focus at "+h);
            check(s.infoY()>=s.freeY()+18+4,"help does not cover buttons at "+h);
            check(s.freeY()+18<=s.height-79,"buttons do not cover paging at "+h);
        }
        System.out.println("PASS "+checks+" production Screen input seam checks; widgets/GLFW boundaries stubbed; game/GL NOT_RUN");
    }
}
class ScreenBoundary { boolean superClosed; public boolean keyPressed(int key,int scan,int modifiers){if(key==GLFW.GLFW_KEY_ESCAPE)superClosed=true;return false;}public boolean keyReleased(int key,int scan,int modifiers){return false;} }
class MinecraftBoundary { WindowBoundary getWindow(){return new WindowBoundary();} }
class WindowBoundary { long getWindow(){return 1;} }
class ButtonBoundary { void setMessage(Component value){} }
class Component { static Component literal(String text){return new Component();} }
class ClipBoundary { int floorFrame(long t){return 0;}List<BodyBoundary> bodies(){return List.of(new BodyBoundary(1),new BodyBoundary(2));} }
record BodyBoundary(long id){String name(){return "vehicle"+id;}}
class ReplayChase {
    static final int NONE=0,FOLLOWING=1;
    static int latestCalls;
    boolean active;UUID id;
    boolean active(){return active;}
    boolean follow(ClipBoundary clip,UUID id){this.id=id;active=true;return true;}
    void stop(){active=false;}UUID id(){return id;}
    ReplayChase rig(){return this;}void resetView(){}
    static UUID newest(ClipBoundary clip,int index){latestCalls++;return new UUID(1,2);}
    static UUID next(ClipBoundary clip,int index,UUID current){return new UUID(2,3);}
}
class GLFW {
    static boolean focus=true,alt;static final Set<Integer> down=new HashSet<>();
    static final int GLFW_PRESS=1,GLFW_FALSE=0,GLFW_FOCUSED=0x20001;
    static final int GLFW_KEY_W=87,GLFW_KEY_S=83,GLFW_KEY_A=65,GLFW_KEY_D=68,GLFW_KEY_F=70,GLFW_KEY_H=72,GLFW_KEY_V=86,GLFW_KEY_M=77,GLFW_KEY_L=76,GLFW_KEY_P=80,GLFW_KEY_K=75;
    static final int GLFW_KEY_0=48,GLFW_KEY_1=49,GLFW_KEY_3=51,GLFW_KEY_9=57;
    static final int GLFW_KEY_LEFT_SHIFT=340,GLFW_KEY_RIGHT_SHIFT=344,GLFW_KEY_LEFT_CONTROL=341,GLFW_KEY_RIGHT_CONTROL=345;
    static final int GLFW_KEY_ESCAPE=256,GLFW_KEY_Z=90;
    static final int GLFW_KEY_TAB=258,GLFW_KEY_BACKSPACE=259,GLFW_KEY_SPACE=32,GLFW_KEY_LEFT=263,GLFW_KEY_RIGHT=262,GLFW_KEY_LEFT_BRACKET=91,GLFW_KEY_RIGHT_BRACKET=93;
    static int glfwGetWindowAttrib(long window,int attribute){return focus?1:0;}
    static int glfwGetKey(long window,int key){return down.contains(key)?1:0;}
}
'''


def main():
    javac, java = java_tools()
    source = (JAVA / "client/observer/ReplayScreen.java").read_text(encoding="utf-8")
    names = ["choosePreset", "startChase", "endChase", "enterFree", "leaveFree", "toggleFree", "clearInput", "toggleFullscreen", "select", "cycleTarget",
             "held", "moveKey", "heightKey", "moveCamera", "keyPressed", "keyReleased", "focusLabel", "toggleFocus", "pinBody", "clearHiddenMeasure", "focusY", "freeY", "infoY", "slots", "sceneBottom", "cycleSky", "toolbarWidth"]
    production = [JAVA / "client/observer/ReplayFreeCamera.java",JAVA / "client/observer/replay/ReplayFocus.java",
                  JAVA / "client/observer/replay/ReplaySkyStyle.java",
                  *[JAVA / f"observer/{name}.java" for name in ["ObserverPose", "ObserverView", "ObserverRig"]]]
    with tempfile.TemporaryDirectory(prefix="replay-input-") as tmp:
        work = Path(tmp)
        probe = work / "ReplayScreenInputProbe.java"
        probe.write_text(PREFIX + "\n".join(method(source, name) for name in names) + SUFFIX, encoding="utf-8")
        classes = work / "classes"
        classes.mkdir()
        subprocess.run([str(javac), "-encoding", "UTF-8", "-d", str(classes), *map(str, production), str(probe)], check=True)
        subprocess.run([str(java), "-cp", str(classes), "com.yourname.radaraddon.client.observer.ReplayScreenInputProbe"], check=True)


if __name__ == "__main__":
    main()
