"""Run actual ReplayScreen input method bodies with GLFW/widget boundaries and the real free camera.

This is an input seam probe, not a full Minecraft Screen/GL execution.
"""
from pathlib import Path
import os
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
import com.yourname.radaraddon.client.observer.replay.*;
import com.yourname.radaraddon.client.observer.replay.ReplaySkyStyle;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector4f;
public class ReplayScreenInputProbe extends ScreenBoundary {
    final ReplayShipLabels labelRange=new ReplayShipLabels();
    final ReplayPairView pairView=new ReplayPairView();
    boolean pairEnabled;Long neighbour;
    final Map<Long,BodyBoundary> bodies=Map.of(1L,new BodyBoundary(1),2L,new BodyBoundary(2));
    ButtonBoundary labelButton=new ButtonBoundary();
    ButtonBoundary skyButton=new ButtonBoundary();
    ButtonBoundary mapButton=new ButtonBoundary();
    MapBoundary mapLayer=new MapBoundary();
    boolean mapShown,tacticalZoomed,tactical=true;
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
    static boolean hasControlDown(){return false;}
'''
SUFFIX = r'''
    static int checks;
    static void check(boolean b,String message){checks++;if(!b)throw new AssertionError(message);}
    static void near(double a,double b,String message){check(Math.abs(a-b)<1e-9,message+" "+a+" vs "+b);}
    void press(int key){GLFW.down.add(key);keyPressed(key,0,0);}
    void release(int key){GLFW.down.remove(key);keyReleased(key,0,0);}
    static ReplayScreenInputProbe fresh(){GLFW.focus=true;GLFW.alt=false;GLFW.down.clear();ReplayChase.latestCalls=0;return new ReplayScreenInputProbe();}
    static ReplayScreenPose pose(long id,double x,double y,double z){return new ReplayScreenPose(id,new Vector3d(x,y,z),new Matrix3f());}
    static ReplayBody body(long id){return new ReplayBody(id,"vehicle",40,2,4,2,new ReplayVec3(0,0,0),List.of(),false,"");}
    static void geometry(){
        var labels=new ReplayShipLabels();var projected=Map.of(1L,new int[]{100,100},2L,new int[]{100,100},3L,new int[]{100,100});
        double farWorld=28_000_000;var own=pose(1,farWorld,63,farWorld);
        for(int metres:new int[]{500,1000,2000,4000,6000,8000}){
            var current=Map.of(1L,own,2L,pose(2,farWorld,63+metres,farWorld),3L,pose(3,farWorld,63+metres+.01,farWorld));
            check(labels.visible(projected,current,1,null).equals(List.of(1L,2L)),"3D range includes exact "+metres+"m and excludes just outside");
            check(labels.visible(projected,current,999,null).isEmpty(),"missing own pose cannot borrow camera coordinates");
            labels.next();
        }
        check(labels.hoverOnly()&&labels.visible(projected,Map.of(),1,null).isEmpty(),"hover mode has no labels in empty space");
        check(labels.visible(projected,Map.of(),1,2L).equals(List.of(2L)),"only hovered vehicle retains a label");
        var bodies=Map.of(1L,body(1),2L,body(2));
        var poses=Map.of(1L,pose(1,0,0,-40),2L,pose(2,0,0,-100));
        var projection=new Matrix4f().perspective((float)Math.toRadians(60),1,.1f,400);
        check(ReplayShipLabels.hovered(projected,poses,bodies,projection,new Vector3d(),100,100,0,0,10000)==1L,"stacked hulls pick nearer intersection");
        check(ReplayShipLabels.hovered(projected,poses,bodies,projection,new Vector3d(),140,100,.4f,0,10000)==1L,"cursor on wing away from centre picks hull");
        check(ReplayShipLabels.hovered(projected,poses,bodies,projection,new Vector3d(),180,16,.8f,.84f,10000)==null,"empty scene produces no hover");
        var offscreen=Map.of(1L,pose(1,31,0,-40));
        check(ReplayShipLabels.hovered(Map.of(),offscreen,bodies,projection,new Vector3d(),197,100,.97f,0,10000)==1L,"on-screen wing can be hovered while centre is outside scene");
        var rotated=Map.of(1L,new ReplayScreenPose(1L,new Vector3d(0,0,-40),new Matrix3f().rotationY((float)Math.PI/2)));
        check(ReplayShipLabels.hovered(projected,rotated,bodies,projection,new Vector3d(),140,100,.4f,0,10000)==null,"hull hit respects ship rotation");
        var pair=new ReplayPairView();
        var peers=new LinkedHashMap<Long,ReplayScreenPose>();peers.put(1L,own);peers.put(3L,pose(3,farWorld+100,63,farWorld));peers.put(2L,pose(2,farWorld-100,63,farWorld));
        var all=new HashMap<Long,ReplayBody>();for(long id=1;id<=3;id++)all.put(id,body(id));
        all.put(4L,new ReplayBody(4,"flap",4,1,2,2,new ReplayVec3(0,0,0),List.of(),false,"",1));
        peers.put(4L,pose(4,farWorld+1,63,farWorld));
        check(pair.nearest(peers,all,1)==2L,"same-airframe flap ignored; equal remaining distances choose stable id");
        peers.put(3L,pose(3,farWorld+99,63,farWorld));check(pair.nearest(peers,all,1)==2L,"tiny crossing does not alternate camera every frame");
        peers.put(3L,pose(3,farWorld+90,63,farWorld));check(pair.nearest(peers,all,1)==3L,"clearly nearer neighbour takes over");
        peers.remove(3L);check(pair.nearest(peers,all,1)==2L,"vanished neighbour falls back to live nearest");
        check(pair.nearest(Map.of(1L,own),all,1)==null&&pair.nearest(peers,all,99)==null,"missing own or partner yields normal camera");
        pair.reset();all.put(10L,body(10));all.put(20L,body(20));
        all.put(7L,new ReplayBody(7,"opposing wing",8,1,2,2,new ReplayVec3(0,0,0),List.of(),false,"",10));
        peers.clear();peers.put(1L,own);peers.put(10L,pose(10,farWorld+1000,63,farWorld));peers.put(7L,pose(7,farWorld+40,63,farWorld));peers.put(20L,pose(20,farWorld+900,63,farWorld));
        check(pair.nearest(peers,all,1)==20L,"near opposing wingtip cannot override its more distant observed group root");
        peers.remove(10L);check(pair.nearest(peers,all,1)==7L,"missing group root falls back to an observed member only");
        peers.put(10L,pose(10,farWorld+912,63,farWorld));
        check(pair.nearest(peers,all,1)==10L,"hysteresis follows group as its root returns, switching representative without selecting closer other group");
        for(double fov:new double[]{15,62,110})for(double aspect:new double[]{.5,1.78})
            for(Vector3d peer:List.of(new Vector3d(),new Vector3d(0,200,0),new Vector3d(-200,20,380),new Vector3d(500,0,40_000))){
                ObserverPose camera=pair.camera(peer,16,35,fov,aspect,1);
                var view=new Matrix4f().lookAt((float)camera.x(),(float)camera.y(),(float)camera.z(),
                        (float)camera.lookX(),(float)camera.lookY(),(float)camera.lookZ(),0,1,0);
                var vp=new Matrix4f().perspective((float)Math.toRadians(fov),(float)aspect,.08f,100000).mul(view);
                for(int i=0;i<2;i++)for(int axis=0;axis<3;axis++)for(int sign:new int[]{-1,1}){
                    Vector3d point=i==0?new Vector3d():new Vector3d(peer);
                    point.setComponent(axis,point.get(axis)+sign*(i==0?16:35));
                    Vector4f clip=new Vector4f((float)point.x,(float)point.y,(float)point.z,1).mul(vp);
                    check(clip.w>0&&Math.abs(clip.x)<clip.w&&Math.abs(clip.y)<clip.w,"two hulls framed in portrait/landscape, vertical and distant passes");
                }
            }
        pair.reset();ObserverPose before=pair.camera(new Vector3d(1,200,0),16,20,62,1.5,1);
        ObserverPose after=pair.camera(new Vector3d(-1,200,0),16,20,62,1.5,1);
        check(Math.hypot(before.x()-after.x(),before.z()-after.z())<1,"near-vertical crossing preserves camera side");
    }
    public static void main(String[] args){
        geometry();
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
        s=fresh();check(s.labelRange.label().contains("500"),"default range is 500 metres");
        check(!s.keyPressed(GLFW.GLFW_KEY_P,0,0),"P has no pin/lock action");
        s.measure=2;
        s.press(GLFW.GLFW_KEY_L);s.keyPressed(GLFW.GLFW_KEY_L,0,0);
        check(s.labelRange.label().contains("1000")&&s.measure==2&&s.tacticalRadius==180,"changing annotation range once preserves measurements and camera");
        s.press(GLFW.GLFW_KEY_J);s.keyPressed(GLFW.GLFW_KEY_J,0,0);check(s.pairEnabled,"J chooses pair camera once per press");
        s.release(GLFW.GLFW_KEY_J);s.press(GLFW.GLFW_KEY_J);check(!s.pairEnabled,"J restores normal framing");
        s.release(GLFW.GLFW_KEY_J);s.press(GLFW.GLFW_KEY_J);s.press(GLFW.GLFW_KEY_V);check(!s.pairEnabled&&s.chase.active(),"munition chase supersedes pair camera");
        s.release(GLFW.GLFW_KEY_J);s.press(GLFW.GLFW_KEY_J);check(s.pairEnabled&&!s.chase.active(),"J exits munition chase");
        s.press(GLFW.GLFW_KEY_W);check(!s.pairEnabled&&s.freeCamera.active(),"free camera supersedes pair camera");
        s.release(GLFW.GLFW_KEY_J);s.press(GLFW.GLFW_KEY_J);check(s.pairEnabled&&!s.freeCamera.active(),"J exits free camera");
        s.press(GLFW.GLFW_KEY_3);check(!s.pairEnabled&&s.view==ObserverView.WING_RIGHT,"numbered presets remain available");
        s=fresh();s.press(GLFW.GLFW_KEY_K);s.keyPressed(GLFW.GLFW_KEY_K,0,0);
        check(s.skyStyle==ReplaySkyStyle.DUSK,"K changes presentation sky once per press");
        check(s.renderNotice.contains("非战时天气"),"sky change does not claim recorded weather");
        s.release(GLFW.GLFW_KEY_K);s.press(GLFW.GLFW_KEY_K);
        check(s.skyStyle==ReplaySkyStyle.NIGHT,"second press chooses night");
        s.press(GLFW.GLFW_KEY_Z);s.release(GLFW.GLFW_KEY_K);s.press(GLFW.GLFW_KEY_K);
        check(s.fullscreen&&s.skyStyle==ReplaySkyStyle.OFF,"K works while fullscreen");
        s.release(GLFW.GLFW_KEY_K);s.press(GLFW.GLFW_KEY_K);
        check(s.skyStyle==ReplaySkyStyle.DAY,"four styles cycle back to day");
        s=fresh();s.refreshMapControls();
        check(!s.mapShown&&!s.mapButton.active&&s.mapButton.getMessage().getString().equals("地图：查找中"),"map check in progress disables toolbar and shows lookup text");
        s.mapLayer.resolved=true;s.refreshMapControls();
        check(s.mapShown&&s.mapButton.active&&s.mapButton.getMessage().getString().equals("地图：开"),"resolved map appears on next refresh without pressing its button");
        check(Double.isNaN(s.tacticalRadius),"newly visible map requests initial map-aware tactical framing");
        s.tacticalRadius=500;s.refreshMapControls();
        near(s.tacticalRadius,500,"normal frame refresh cannot repeatedly reset camera framing");
        s.mapLayer.visible=false;s.refreshMapControls();
        check(!s.mapShown&&s.mapButton.active&&s.mapButton.getMessage().getString().equals("地图：关"),"hiding a known map leaves the control available");
        s=fresh();s.refreshMapControls();
        check(s.mouseScrolled(100,80,2)&&s.tacticalZoomed,"scrolling during lookup records the real manual tactical zoom");
        double manual=s.tacticalRadius;s.mapLayer.resolved=true;s.refreshMapControls();
        near(s.tacticalRadius,manual,"source arriving after manual zoom preserves distance");
        s=fresh();s.mapLayer.resolved=false;s.refreshMapControls();
        check(!s.mapShown&&!s.mapButton.active&&s.mapButton.getMessage().getString().equals("地图：无图"),"missing source cannot be toggled");
        s=fresh();s.mapButton=null;s.mapLayer.resolved=true;s.refreshMapControls();
        check(s.mapShown&&Double.isNaN(s.tacticalRadius),"fullscreen with no toolbar still adopts map and updates framing");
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
class ScreenBoundary { boolean superClosed; public boolean keyPressed(int key,int scan,int modifiers){if(key==GLFW.GLFW_KEY_ESCAPE)superClosed=true;return false;}public boolean keyReleased(int key,int scan,int modifiers){return false;}public boolean mouseScrolled(double x,double y,double delta){return false;} }
class MinecraftBoundary { WindowBoundary getWindow(){return new WindowBoundary();} }
class WindowBoundary { long getWindow(){return 1;} }
class ButtonBoundary { boolean active=true;Component message=Component.literal("");void setMessage(Component value){message=value;}Component getMessage(){return message;} }
record Component(String getString) { static Component literal(String text){return new Component(text);} }
// This boundary supplies worker states only; real tile lookup and loading run in test_observer_map_layer.
class MapBoundary {
    Boolean resolved,published;boolean visible=true;
    void pollSource(){published=resolved;}
    boolean canToggle(){return Boolean.TRUE.equals(published);}
    boolean enabled(){return canToggle()&&visible;}
    String label(){return published==null?"地图：查找中":!published?"地图：无图":visible?"地图：开":"地图：关";}
}
class ClipBoundary { int floorFrame(long t){return 0;}List<BodyBoundary> bodies(){return List.of(new BodyBoundary(1),new BodyBoundary(2));} }
record BodyBoundary(long id){String name(){return "vehicle"+id;}}
class ReplayChase {
    static final int NONE=0,FOLLOWING=1;
    static int latestCalls;
    boolean active;UUID id;
    boolean active(){return active;}
    boolean follow(ClipBoundary clip,UUID id){this.id=id;active=true;return true;}
    void stop(){active=false;}UUID id(){return id;}
    ReplayChase rig(){return this;}void resetView(){}void zoom(double delta){}
    static UUID newest(ClipBoundary clip,int index){latestCalls++;return new UUID(1,2);}
    static UUID next(ClipBoundary clip,int index,UUID current){return new UUID(2,3);}
}
class GLFW {
    static boolean focus=true,alt;static final Set<Integer> down=new HashSet<>();
    static final int GLFW_PRESS=1,GLFW_FALSE=0,GLFW_FOCUSED=0x20001;
    static final int GLFW_KEY_W=87,GLFW_KEY_S=83,GLFW_KEY_A=65,GLFW_KEY_D=68,GLFW_KEY_F=70,GLFW_KEY_H=72,GLFW_KEY_V=86,GLFW_KEY_M=77,GLFW_KEY_L=76,GLFW_KEY_P=80,GLFW_KEY_K=75,GLFW_KEY_J=74;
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
             "held", "moveKey", "heightKey", "moveCamera", "keyPressed", "keyReleased", "cycleLabelRange", "togglePair", "focusY", "freeY", "infoY", "slots", "sceneBottom", "cycleSky", "toolbarWidth", "refreshMapControls", "mouseScrolled", "insideScene", "sceneLeft", "sceneTop", "sceneWidth"]
    production = [*[JAVA/f"client/observer/{name}.java" for name in ["ReplayFreeCamera","ReplayShipLabels","ReplayPairView","ReplayScreenPose"]],
                  *[JAVA/f"client/observer/replay/{name}.java" for name in ["ReplayVec3","ReplayPose","ReplayBody","ReplayBlock"]],
                  JAVA / "client/observer/replay/ReplaySkyStyle.java",
                  *[JAVA / f"observer/{name}.java" for name in ["ObserverPose", "ObserverView", "ObserverRig"]]]
    with tempfile.TemporaryDirectory(prefix="replay-input-") as tmp:
        work = Path(tmp)
        probe = work / "ReplayScreenInputProbe.java"
        probe.write_text(PREFIX + "\n".join(method(source, name) for name in names) + SUFFIX, encoding="utf-8")
        classes = work / "classes"
        classes.mkdir()
        cache = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home()/".gradle"))) / "caches/modules-2/files-2.1/org.joml/joml/1.10.5"
        jar = next(cache.glob("*/joml-1.10.5.jar"))
        subprocess.run([str(javac), "-encoding", "UTF-8", "-cp", str(jar), "-d", str(classes), *map(str, production), str(probe)], check=True)
        subprocess.run([str(java), "-cp", str(classes)+os.pathsep+str(jar), "com.yourname.radaraddon.client.observer.ReplayScreenInputProbe"], check=True)


if __name__ == "__main__":
    main()
