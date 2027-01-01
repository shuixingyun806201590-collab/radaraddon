"""Headless TV pass. Run with Python and JDK 17. No Gradle, world, game or GPU required."""
from pathlib import Path
import re
import subprocess
import tempfile

CLIENT = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/client"
EO = CLIENT / "eo"


def method(src, name):
    start = re.search(r"(?m)^    (?:private )?static (?:void|String) " + name + r"\(", src).start()
    return src[start:src.index("\n    }", start) + 6] + "\n"


# A deterministic orthographic camera makes the projected offset and the slant range independent
# test inputs. The production view, per-pixel drawing primitives and RWR branches execute unchanged.
FIXTURE = """
import java.util.*;
class Vec3 {
    double x,y,z;
    Vec3(double a,double b,double c){x=a;y=b;z=c;}
    static Vec3 directionFromRotation(float a,float b){return new Vec3(0,0,1);}
    Vec3 subtract(Vec3 v){return new Vec3(x-v.x,y-v.y,z-v.z);}
    double lengthSqr(){return x*x+y*y+z*z;}
    double distanceTo(Vec3 v){return Math.sqrt(subtract(v).lengthSqr());}
}
class Axis {static Axis ZP=new Axis(); int rotationDegrees(int a){return a;}}
class Mth {
    static double clamp(double a,int b,int c){return Math.max(b,Math.min(a,c));}
    static int clamp(int a,int b,int c){return Math.max(b,Math.min(a,c));}
}
class Font {
    int lineHeight=9;
    int width(String s){return 6*s.length();}
    String plainSubstrByWidth(String s,int w){return s.substring(0,Math.min(s.length(),w/6));}
}
class Minecraft {
    Font font=new Font(); Minecraft gameRenderer=this;
    Minecraft getMainCamera(){return this;} Vec3 getPosition(){return new Vec3(0,0,0);}
    float getXRot(){return 0;} float getYRot(){return 0;}
}
class GuiGraphics {
    int w,h,fills,passes,strings; int[][] pixels;
    Set<String> labels=new HashSet<>();
    GuiGraphics(int width,int height){w=width;h=height;pixels=new int[w][h];}
    int guiWidth(){return w;} int guiHeight(){return h;}
    void drawManaged(Runnable r){passes++;r.run();}
    GuiGraphics pose(){return this;} void pushPose(){} void popPose(){}
    void translate(int x,int y,int z){} void mulPose(int a){}
    void drawString(Font f,String s,int x,int y,int c){drawString(f,s,x,y,c,false);}
    void drawString(Font f,String s,int x,int y,int c,boolean shadow){
        assert !shadow && FlightPhotoTvLayout.clear(w,h,x,y,x+f.width(s),y+f.lineHeight):s;
        strings++;
        if(c!=EoTgpHud.SHADOW)labels.add(s);
    }
    void fill(int x,int y,int u,int v,int c){
        assert u-x<=3 || v-y<=3 : "opaque panel or matte";
        assert FlightPhotoTvLayout.clear(w,h,x,y,u-1,v-1) : "corner collision";
        fills++;
        for(int i=x;i<u;i++)for(int j=y;j<v;j++)pixels[i][j]=c;
    }
}
class RackSeekerProjection {
    Vec3 p;
    double screenX(int w){return w/2+p.x;} double screenY(int h){return h/2+p.y;}
}
class CraftFlightHud {
    static boolean projectPoint(Vec3 p,RackSeekerProjection out){out.p=p;return p!=null&&p.z>0;}
    static boolean projectDirection(Vec3 p,RackSeekerProjection out){return projectPoint(p,out);}
}
class FlightPhotoView {
    static String station="BELLY / C";
    static String mountLabel(){return station;}
    static boolean selected(){return true;}
    static Vec3 inputDirection(){return new Vec3(-32,14,1);}
    static Vec3 noseDirection(){return new Vec3(32,-13,1);}
}
class FlightPhotoRecognition {
    static int calls;
    static void draw(GuiGraphics g,Minecraft m,int w,int h,double b){assert g.fills==0; calls++;}
}
class EoClientSession {
    static boolean laserEnabled=true,fireReady=true; static boolean observationFresh(){return true;}
    static EoClientSession state(){return new EoClientSession();}
}
class FlightPhotoOptics {
    static Vec3 aim,stable; static Vec3 aimPoint(){return aim;}
    static Vec3 stabilized(){return stable;}
    static boolean controlsRack(){return FlightPhotoWeapons.rack!=null;}
    static boolean active(){return true;} static boolean illuminating(){return aim!=null;}
    static boolean physical,local;
    static boolean physicalSight(){return physical;}
    static boolean integral(){return local;}
    static boolean turretTracking(){return false;}
    static boolean turretLocked(){return false;}
}
class FlightPhotoSource {static BlockPos mount; static BlockPos turret(Minecraft mc){return mount;}}
class TurretSight {static Vec3 aimPoint(Minecraft mc){return FlightPhotoOptics.aim;}}
class AirbornePylonSnap {static String hudTag(byte kind){return kind==1?"BMB":kind==2?"RKT":"VKHR";}}
class LaserPodRackScan {
    static final byte KIND_VIKHR=47;
    static boolean isRocketKind(byte kind){return kind==2;}
}
class NordenRackGeometry {static boolean freeFall(byte kind){return kind==1;}}
class CcipHud {
    static int calls, confirmed;
    static void optical(GuiGraphics g,Minecraft mc,LaserPodRackEntry rack,Vec3 target){
        assert rack==FlightPhotoWeapons.selected();calls++;
        if(target!=null)confirmed++;
    }
}
record LaserLockClient(boolean active,int code,String reason,int locks,Vec3 spot){
    static LaserLockClient receipt;
    static LaserLockClient current(){return receipt;}
}
class HudWorldProjector {
    static int[] projectOnScreen(Minecraft mc,Vec3 spot,int w,int h){return new int[]{w/2+(int)spot.x,h/2+(int)spot.y};}
}
enum FleetLauncherKind {VIKHR_APU6; final int cells=6;}
record LaserPodRackEntry(byte kind,int count){boolean loaded(){return count>0;}}
class FlightPhotoWeapons {
    static LaserPodRackEntry rack;
    static boolean guns;
    static boolean hasActiveAutocannon(){return guns;}
    static LaserPodRackEntry display(){return rack;}
    static LaserPodRackEntry selected(){return rack;}
    // AMMO_TEXT
}
class KeyBindings {static String HUD_EO="T";}
class EoKeys {static String UNTRACK="G";}
class BlockPos {}
class AirborneMissileTrack { Vec3 pos(){return null;} }
class AirborneHmdHudPos { boolean onScreen; int x,y; }
class SensorFeedCache {
    static class AirborneFeed {
        boolean illuminated,missileThreatActive; int threatDirection=0,missileThreatDir=0;
        List<AirborneMissileTrack> missiles=new ArrayList<>();
    }
}
class HudLayoutPrefs {
    enum Piece {RWR}
    static float rwr(){return 1;} static boolean placed(Piece p){return false;}
    static int posX(Piece p){return 0;} static int posY(Piece p){return 0;} static int colorOf(Piece p){return 0;}
}
class HudLayoutEditor {static void recordCenter(Object... a){}}
class HmdSymbology {
    static int PHOS,AMBER,MISSILE, ticks,arcs,missiles;
    static Set<String> labels=new HashSet<>();
    static int pushPhos(int c){return 0;} static int withAlpha(int a,float alpha){return a;}
    static void line(Object... a){ticks++;} static void drawArc(Object... a){arcs++;}
    static void drawCaret(Object... a){missiles++;} static void drawTriangle(Object... a){missiles++;}
    static void textCentered(GuiGraphics g,Font f,String s,int x,int y,int c){labels.add(s);}
}
class Probe {
    static float acHeadingPpi(Minecraft m,BlockPos p){return 0;}
    static float relSector(int sector,float own){return 0;}
    static AirborneHmdHudPos projectHud(Object... a){return new AirborneHmdHudPos();}
    static void warnings(SensorFeedCache.AirborneFeed s,boolean tv){
        HmdSymbology.labels.clear();HmdSymbology.ticks=HmdSymbology.arcs=HmdSymbology.missiles=0;
        drawRwrRing(null,null,null,s,null,160,120,320,240,1,true,false,tv);
    }
    static String vikhr(int r,int n,String mode){
        String ammo="VKHR "+n+"/6", status=n>0?" RDY":" EMPTY";
        return 6*(ammo.length()+status.length()+mode.length())+15<=2*r ? ammo+status : ammo;
    }
    static void scene(int w,int h) {
        int x=w/2,y=h/2,r=FlightPhotoTvLayout.half(w,h),white=EoTgpHud.SYM,amber=EoTgpHud.CAUTION;
        assert !FlightPhotoTvLayout.clear(w,h,4,4,130,30);
        assert !FlightPhotoTvLayout.clear(w,h,w-30,15,w-12,60);
        assert !FlightPhotoTvLayout.clearText(w,h,x-r,y-r,x-r+40,y-r+14);
        assert !FlightPhotoTvLayout.clearText(w,h,x,y+r-12,x+22,y+r);
        assert FlightPhotoTvLayout.labelY(h)+10<y-r;
        assert FlightPhotoTvLayout.clearText(w,h,x-8,y-6,x+8,y+6);
        assert y+r+18<h-23;
        int pod=OpticalSightHud.half(r,1,false);
        r=OpticalSightHud.half(r,4,true);
        Minecraft mc=new Minecraft();
        FlightPhotoWeapons.rack=new LaserPodRackEntry((byte)47,6);
        FlightPhotoOptics.aim=new Vec3(0,6,702);
        GuiGraphics g=new GuiGraphics(w,h);
        FlightPhotoFrame.cinematic(g,mc,1,0,4,new Vec3(0,0,999),"PT",1);
        assert g.labels.equals(Set.of("BELLY / C",vikhr(r,6,"PT"),"PT","4.0x","LAS ON","R 702")):g.labels;
        assert g.strings==5*g.labels.size()&&g.passes==1&&g.fills<240:g.fills;
        assert g.pixels[x-32][y+2]==white&&g.pixels[x-32][y+14]==0;
        assert g.pixels[x+32][y-18]==white&&g.pixels[x+32][y-13]==0;
        assert g.pixels[x][y]==0&&g.pixels[x][y+6]==white&&g.pixels[x][y+r+10]==white;
        assert g.pixels[x][y+r+16]==0;
        for(int n=5;n>=0;n--){
            FlightPhotoView.station=(n%2==1?"WING / L":"WING / R");
            FlightPhotoWeapons.rack=new LaserPodRackEntry((byte)47,n);
            g=new GuiGraphics(w,h);
            FlightPhotoFrame.cinematic(g,mc,1,0,4,null,"SRCH",0);
            assert g.labels.contains(FlightPhotoView.station):g.labels;
            assert g.labels.contains(vikhr(r,n,"SRCH")) && !g.labels.contains("NO WPN"):g.labels;
        }
        FlightPhotoView.station="BELLY / C";
        FlightPhotoOptics.aim=null;FlightPhotoWeapons.rack=null;
        g=new GuiGraphics(w,h);
        FlightPhotoFrame.cinematic(g,mc,1,.6,1,new Vec3(0,0,999),"SRCH",0);
        assert g.pixels[x][y]==0&&g.pixels[x][y+6]==0&&g.pixels[x][y+pod+10]==0;
        assert g.labels.containsAll(Set.of("NO WPN","LAS ARM","SRCH","R -- km"));
        assert g.pixels[x][y+pod+16]==amber;
        g=new GuiGraphics(w,h);
        FlightPhotoFrame.cinematic(g,mc,0,0,1,null,null,0);
        assert g.passes==0;
        FlightPhotoFrame.background(g,mc,null,"SRCH");
        assert g.labels.contains("TGP SRCH");
    }
    static void highZoom(){
        Minecraft mc=new Minecraft();
        int w=1280,h=720,x=w/2,y=h/2,max=FlightPhotoTvLayout.half(w,h);
        int r=OpticalSightHud.half(max,10,true);
        assert r<OpticalSightHud.half(max,1,true) && r>OpticalSightHud.half(max,10,false);
        FlightPhotoOptics.stable=new Vec3(0,6,702);
        LaserLockClient.receipt=new LaserLockClient(true,1111,"",2,new Vec3(48,36,710));
        for(byte kind:new byte[]{47,1,2}){
            FlightPhotoWeapons.rack=new LaserPodRackEntry(kind,2);
            GuiGraphics g=new GuiGraphics(w,h);
            FlightPhotoFrame.cinematic(g,mc,1,0,10,new Vec3(-60,-40,710),"PT",1);
            assert g.labels.containsAll(Set.of("10.0x","STB","R 702","LSR 1111 · 2 LOCK")):g.labels;
            assert g.labels.stream().anyMatch(s->s.matches("LAS [0-9]{1,3}s")):g.labels;
            assert g.pixels[x+48][y+36]==EoTgpHud.SYM;
            assert g.pixels[x-r][y]==EoTgpHud.SYM && g.pixels[x+r][y]==EoTgpHud.SYM;
            int gate=kind==47?EoTgpHud.SYM:0;
            assert g.pixels[x-77][y-57]==gate && g.pixels[x][y+6]==gate;
        }
        assert CcipHud.calls==59 && CcipHud.confirmed==10;
        FlightPhotoOptics.stable=null;FlightPhotoWeapons.rack=null;LaserLockClient.receipt=null;
    }
    static void physicalPod(){
        Minecraft mc=new Minecraft();
        FlightPhotoWeapons.rack=null;
        FlightPhotoWeapons.guns=true;
        FlightPhotoSource.mount=null;
        FlightPhotoOptics.aim=new Vec3(0,6,702);
        FlightPhotoOptics.physical=false;
        GuiGraphics direct=new GuiGraphics(1280,720);
        FlightPhotoFrame.cinematic(direct,mc,1,0,2,null,"SRCH",0);
        assert direct.labels.isEmpty() && direct.fills>0 : direct.labels;
        FlightPhotoOptics.physical=true;
        GuiGraphics pod=new GuiGraphics(1280,720);
        FlightPhotoFrame.cinematic(pod,mc,1,0,2,null,"SRCH",0);
        assert pod.labels.containsAll(Set.of("LAS ON","R 702")) : pod.labels;
        FlightPhotoOptics.physical=false;
        FlightPhotoOptics.aim=null;
        FlightPhotoWeapons.guns=false;
    }
    public static void main(String[] args){
        for(int[] wh:new int[][]{{216,184},{320,240},{427,240},{640,360},{853,481},{1280,720},{1920,1080}})
            scene(wh[0],wh[1]);
        assert FlightPhotoRecognition.calls==56;
        assert CcipHud.calls==56 && CcipHud.confirmed==7;
        highZoom();
        physicalPod();
        for(String label:List.of("WING / L","WING / R","BELLY / C")){
            FlightPhotoView.station=label;
            GuiGraphics g=new GuiGraphics(640,360);
            FlightPhotoFrame.draw(g,new Font(),230,90,180,1,EoTgpHud.SYM,EoTgpHud.CAUTION);
            assert g.labels.contains(label):g.labels;
        }
        var s=new SensorFeedCache.AirborneFeed();
        warnings(s,false);
        assert HmdSymbology.labels.contains("SRCH")&&HmdSymbology.ticks==16;
        warnings(s,true);
        assert HmdSymbology.labels.isEmpty()&&HmdSymbology.ticks==0&&HmdSymbology.arcs==0;
        s.illuminated=true;s.missileThreatActive=true;s.missiles.add(new AirborneMissileTrack());
        warnings(s,true);
        assert HmdSymbology.labels.equals(Set.of("AI","MSL"))&&HmdSymbology.arcs==3;
        assert HmdSymbology.missiles==1&&HmdSymbology.ticks==0;
        System.out.println("FlightPhoto TV PASS: 7 GUI sizes, 56 TV passes, 6/6 to 0/6, 3 RWR states, 3 extra 10x sight modes, direct + physical pod");
    }
"""


def main():
    with tempfile.TemporaryDirectory(prefix="flight-photo-tv-") as directory:
        temp = Path(directory)
        for file in [EO / name for name in ("FlightPhotoFrame.java", "FlightPhotoTvLayout.java",
                                            "RackSeekerMath.java", "OpticalSightHud.java")] + [CLIENT.parent / "eo/OpticalTuning.java"]:
            src = file.read_text(encoding="utf-8")
            # All isolated HUD classes share the fixture's default package. Keep each production call intact.
            for dep in ("bombsight.NordenRackGeometry", "LaserPodRackScan", "client.hmd.CcipHud", "cannon.client.TurretSight"):
                src = src.replace("com.yourname.radaraddon." + dep, dep.split(".")[-1])
            (temp / file.name).write_text(re.sub(r"(?m)^(?:package|import) .*;\n", "", src), encoding="utf-8")
        hud = (CLIENT / "hmd/AirborneHmdHud.java").read_text(encoding="utf-8")
        eo = (EO / "EoTgpHud.java").read_text(encoding="utf-8")
        weapons = (EO / "FlightPhotoWeapons.java").read_text(encoding="utf-8")
        src = FIXTURE.replace("// AMMO_TEXT", method(weapons, "ammoText"))
        src += method(hud, "drawRwrRing") + "}\nclass EoTgpHud {\n"
        src += "static String key(String s){return s;}\n"
        src += "\n".join(re.findall(r"(?m)^    static final int .*;", eo)) + "\n"
        for name in ("hLine", "vLine", "box", "brackets", "dot", "text", "centered"):
            src += method(eo, name)
        (temp / "Probe.java").write_text(src + "}\n", encoding="utf-8")
        subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", *temp.glob("*.java")], check=True, cwd=temp)
        subprocess.run(["java", "-ea", "-cp", str(temp), "Probe"], check=True, cwd=temp)


if __name__ == "__main__":
    main()
