"""OBS-05: the replay's tactical presets 1-7 sit relative to the selected vehicle (production ReplayTacticalView + ObserverView).

User 10-27 "那些视角按钮根本没有用": the tactical camera used a fixed world bearing, so tail / wing / side only changed the pitch.
Checks run the real class through the screen's own camera formula (camera = (sin h, ., -cos h) x horizontal); GL/game NOT_RUN.
"""
from pathlib import Path
import re
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "src/main/java/com/yourname/radaraddon"
PROBE = r'''
package com.yourname.radaraddon.client.observer;
import com.yourname.radaraddon.observer.ObserverView;
public class TacticalViewProbe {
    static int checks;
    static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    static void near(double a,double b,String why){check(Math.abs(a-b)<1e-9,why+" "+a+" vs "+b);}
    /** Flat camera offset the screen puts around the vehicle for this preset (unit horizontal length). */
    static double[] camera(ObserverView v,double fx,double fz){double h=ReplayTacticalView.heading(ReplayTacticalView.direction(v,fx,fz));return new double[]{Math.sin(h),-Math.cos(h)};}
    static double dot(double[] a,double fx,double fz){return a[0]*fx+a[1]*fz;}
    public static void main(String[] args){
        // vehicle heading east (+X): its left is north (-Z), its right south (+Z)
        double[] tail=camera(ObserverView.CHASE,1,0),front=camera(ObserverView.FRONT,1,0),left=camera(ObserverView.SIDE_LEFT,1,0),right=camera(ObserverView.SIDE_RIGHT,1,0);
        near(tail[0],-1,"1 tail: camera behind (west of) an east-bound vehicle");near(tail[1],0,"1 tail on the axis");
        near(front[0],1,"4 front: camera ahead (east)");
        near(left[1],-1,"5 left side: camera north of an east-bound vehicle");near(left[0],0,"5 square to the side");
        near(right[1],1,"6 right side: camera south");
        double[] wl=camera(ObserverView.WING_LEFT,1,0),wr=camera(ObserverView.WING_RIGHT,1,0);
        check(wl[0]<0&&wl[1]<0,"2 left wing: behind and left");check(wr[0]<0&&wr[1]>0,"3 right wing: behind and right");
        near(wl[0],wr[0],"wings mirror fore-aft");near(wl[1],-wr[1],"wings mirror left-right");
        double[] top=camera(ObserverView.TOP,1,0);near(top[0],-1,"7 top: from behind so the heading points up the screen");
        check(ReplayTacticalView.pitch(ObserverView.TOP)>=75,"7 top is steep");
        check(ReplayTacticalView.pitch(ObserverView.WING_LEFT)<ReplayTacticalView.pitch(ObserverView.CHASE),"wing views sit low");
        // the old bug: 2/5 and 3/6 gave the same picture, tail and wing differed only in pitch
        ObserverView[] presets={ObserverView.CHASE,ObserverView.WING_LEFT,ObserverView.WING_RIGHT,ObserverView.FRONT,ObserverView.SIDE_LEFT,ObserverView.SIDE_RIGHT,ObserverView.TOP};
        for(int i=0;i<presets.length;i++)for(int j=i+1;j<presets.length;j++){
            double[] a=camera(presets[i],1,0),b=camera(presets[j],1,0);
            boolean sameSpot=Math.abs(a[0]-b[0])<1e-6&&Math.abs(a[1]-b[1])<1e-6;
            check(!sameSpot||ReplayTacticalView.pitch(presets[i])!=ReplayTacticalView.pitch(presets[j]),"presets "+(i+1)+" and "+(j+1)+" differ");
            if(presets[i]!=ObserverView.TOP&&presets[j]!=ObserverView.TOP&&presets[i]!=ObserverView.CHASE&&presets[j]!=ObserverView.CHASE)check(!sameSpot,"presets "+(i+1)+" and "+(j+1)+" sit on different sides");
        }
        // relative to the vehicle: rotating the vehicle rotates every preset with it, whatever the heading
        for(int deg=0;deg<360;deg+=7){
            double r=Math.toRadians(deg),fx=Math.sin(r),fz=Math.cos(r),lx=fz,lz=-fx;
            for(ObserverView v:presets){
                double[] c=camera(v,fx*3,fz*3);
                near(Math.hypot(c[0],c[1]),1,"unit offset "+v);
                double ahead=dot(c,fx,fz),side=c[0]*lx+c[1]*lz;
                switch(v){
                    case FRONT->near(ahead,1,"front at "+deg);
                    case SIDE_LEFT->near(side,1,"left side at "+deg);
                    case SIDE_RIGHT->near(side,-1,"right side at "+deg);
                    case WING_LEFT->check(ahead<0&&side>0,"left wing at "+deg);
                    case WING_RIGHT->check(ahead<0&&side<0,"right wing at "+deg);
                    default->near(ahead,-1,"behind at "+deg+" for "+v);
                }
            }
        }
        double[] vertical=ReplayTacticalView.direction(ObserverView.CHASE,0,0);
        check(Double.isFinite(vertical[0])&&Double.isFinite(vertical[1])&&Math.abs(Math.hypot(vertical[0],vertical[1])-1)<1e-9,"a vertical vehicle (no flat heading) still gives a camera");
        double[] nan=ReplayTacticalView.direction(ObserverView.SIDE_LEFT,Double.NaN,1);
        check(Double.isFinite(nan[0])&&Double.isFinite(nan[1]),"non-finite heading falls back instead of poisoning the camera");
        System.out.println("PASS "+checks+" production tactical preset checks (relative to the vehicle; GL/game NOT_RUN)");
    }
}
'''


def main():
    source = (JAVA / "client/observer/ReplayScreen.java").read_text(encoding="utf-8")
    block = source[source.index("if(tactical&&!chase.active()&&!freeCamera.active())"):source.index("if(freeCamera.active()) {", source.index("if(tactical&&!chase.active()&&!freeCamera.active())"))]
    assert "ReplayTacticalView.heading(ReplayTacticalView.direction(view,forward.x,forward.z))" in block, "screen uses the relative presets"
    assert "ReplayTacticalView.pitch(view)" in block and "view==ObserverView.ORBIT" in block, "ORBIT keeps its world orbit, the rest use the preset pitch"
    assert re.search(r"camera=new ObserverPose\(Math\.sin\(heading\)\*horizontal,tacticalRadius\*Math\.sin\(pitch\),-Math\.cos\(heading\)\*horizontal", block), "camera formula matches the probe"
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="tactical-view-") as temp:
        work = Path(temp)
        probe = work / "TacticalViewProbe.java"
        probe.write_text(PROBE, encoding="utf-8")
        classes = work / "classes"
        classes.mkdir()
        files = [JAVA / "client/observer/ReplayTacticalView.java", JAVA / "observer/ObserverView.java", probe]
        subprocess.run([javac, "-encoding", "UTF-8", "-d", str(classes), *map(str, files)], check=True)
        subprocess.run([java, "-cp", str(classes), "com.yourname.radaraddon.client.observer.TacticalViewProbe"], check=True)


if __name__ == "__main__":
    main()
