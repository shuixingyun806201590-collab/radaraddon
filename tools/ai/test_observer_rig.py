"""Compile and execute the production observer math with JDK 17; no Minecraft doubles."""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = ROOT / 'src/main/java/com/yourname/radaraddon/observer'

HARNESS = r'''
import com.yourname.radaraddon.observer.*;
import java.util.Random;

public class ObserverRigChecks {
    private static int checks;
    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }
    private static void near(double got, double expected, double tolerance, String message) {
        check(Double.isFinite(got) && Math.abs(got - expected) <= tolerance,
                message + ": got=" + got + " expected=" + expected);
    }
    private static void finite(ObserverPose p) {
        check(Double.isFinite(p.x()) && Double.isFinite(p.y()) && Double.isFinite(p.z())
                && Double.isFinite(p.lookX()) && Double.isFinite(p.lookY()) && Double.isFinite(p.lookZ())
                && Double.isFinite(p.rollDegrees()), "finite pose");
        check(Math.abs(p.rollDegrees()) <= 3, "limited cinematic roll");
    }
    private static ObserverPose pose(ObserverView v, double w, double h, double l) {
        return ObserverRig.solve(v, 100,200,300, 0,0,1, 0,1,0, w,h,l, 1,0,70);
    }
    private static double dist(ObserverPose p) {
        return Math.hypot(Math.hypot(p.x()-100,p.y()-200),p.z()-300);
    }
    private static double aimDistance(ObserverPose p) {
        return Math.hypot(Math.hypot(p.x()-p.lookX(),p.y()-p.lookY()),p.z()-p.lookZ());
    }
    private static double[] localPose(ObserverPose p, double[] frame) {
        double fx=frame[0],fy=frame[1],fz=frame[2],ux=frame[3],uy=frame[4],uz=frame[5];
        double rx=fy*uz-fz*uy,ry=fz*ux-fx*uz,rz=fx*uy-fy*ux;
        double x=p.x()-100,y=p.y()-200,z=p.z()-300;
        double tx=p.lookX()-100,ty=p.lookY()-200,tz=p.lookZ()-300;
        return new double[]{x*rx+y*ry+z*rz,x*ux+y*uy+z*uz,x*fx+y*fy+z*fz,
                tx*rx+ty*ry+tz*rz,tx*ux+ty*uy+tz*uz,tx*fx+ty*fy+tz*fz};
    }
    public static void main(String[] args) {
        check(ObserverView.values().length == 9 && ObserverView.WEAPON.ordinal() == 8, "eight vehicle presets plus WEAPON on key 9 (OBS-03)");
        for (ObserverView v : ObserverView.values()) {
            ObserverPose small=pose(v,2,.5,5), large=pose(v,20,5,50);
            finite(small); finite(large);
            check(dist(large)>dist(small)*4, "ship-size adaptive " + v);
        }
        ObserverPose left=pose(ObserverView.WING_LEFT,8,2,12);
        ObserverPose right=pose(ObserverView.WING_RIGHT,8,2,12);
        check(left.x()>108 && left.y()<198 && left.lookX()<left.x() && left.lookY()>left.y(),
                "left wing outside, below, looking inward/up");
        check(right.x()<92 && right.y()<198 && right.lookX()>right.x() && right.lookY()>right.y(),
                "right wing outside, below, looking inward/up");
        near(pose(ObserverView.CHASE,8,2,12).rollDegrees(),0,0,"chase adds no camera roll");
        near(pose(ObserverView.FRONT,8,2,12).rollDegrees(),0,0,"front adds no camera roll");
        ObserverPose top=pose(ObserverView.TOP,8,2,12);
        check(top.y()>top.lookY() && Math.hypot(top.x()-top.lookX(),top.z()-top.lookZ())>.1,
                "top look retains a horizontal heading");
        ObserverPose narrow=ObserverRig.solve(ObserverView.CHASE,100,200,300,0,0,1,0,1,0,8,2,12,1,0,30);
        ObserverPose wide=ObserverRig.solve(ObserverView.CHASE,100,200,300,0,0,1,0,1,0,8,2,12,1,0,100);
        check(dist(narrow)>dist(wide),"narrow FOV backs off to frame target");
        ObserverPose orbit0=pose(ObserverView.ORBIT,8,2,12);
        ObserverPose orbit180=ObserverRig.solve(ObserverView.ORBIT,100,200,300,0,0,1,0,1,0,8,2,12,1,180,70);
        near(orbit0.z()+orbit180.z(),600,1e-9,"orbit opposite sides");
        near(orbit0.y(),orbit180.y(),1e-9,"orbit constant height");
        near(ObserverRig.MIN_DISTANCE_SCALE,.10,0,"shared minimum dolly");
        near(ObserverRig.MAX_DISTANCE_SCALE,16,0,"shared maximum dolly");
        near(ObserverRig.MIN_FOV_DEGREES,15,0,"shared narrow FOV");
        near(ObserverRig.MAX_FOV_DEGREES,110,0,"shared wide FOV");
        near(ObserverRig.DEFAULT_FOV_DEGREES,62,0,"shared default FOV");

        // Cinematic body-relative composition must survive a 90-degree dive/climb,
        // heading change, bank and inverted flight. A horizontal-heading offset can
        // remain outside the box yet silently turn a tail/front shot into a side shot.
        double almostVertical=Math.toRadians(89.999999);
        double[][] compositionFrames={{0,0,1,0,1,0},{1,0,0,0,1,0},{0,0,-1,0,1,0},
                {0,1,0,0,0,-1},{0,-1,0,0,0,1},{0,0,1,1,0,0},{0,0,1,0,-1,0},
                {0,Math.sin(almostVertical),Math.cos(almostVertical),0,Math.cos(almostVertical),-Math.sin(almostVertical)},
                {0,-Math.sin(almostVertical),Math.cos(almostVertical),0,Math.cos(almostVertical),Math.sin(almostVertical)}};
        ObserverView[] bodyViews={ObserverView.CHASE,ObserverView.FRONT,ObserverView.SIDE_LEFT,ObserverView.SIDE_RIGHT};
        for(ObserverView v:bodyViews) for(double zoom:new double[]{.1,1,16}) {
            double[] baseline=null;
            for(double[] basis:compositionFrames) {
                ObserverPose p=ObserverRig.solve(v,100,200,300,basis[0],basis[1],basis[2],basis[3],basis[4],basis[5],
                        8,2,12,zoom,0,ObserverRig.DEFAULT_FOV_DEGREES);
                finite(p);
                double[] local=localPose(p,basis);
                if(baseline==null)baseline=local;
                else for(int axis=0;axis<local.length;axis++)
                    near(local[axis],baseline[axis],1e-9,"body-local composition follows attitude: "+v+" / "+axis);
                if(v==ObserverView.CHASE) {
                    check(local[2]<0 && local[1]<local[4] && local[4]<0,"tail shot stays aft and below the belly");
                    check(-local[2]>Math.abs(local[1])*5,"tail shot remains shallow, not a top/bottom view");
                    near(local[0],0,1e-9,"tail shot remains on body centreline");
                } else if(v==ObserverView.FRONT) {
                    check(local[2]>0 && local[1]<0,"front shot stays ahead and slightly under the nose");
                    check(Math.abs(local[1]/local[2])<.05,"front shot stays near body centre height");
                    near(local[0],0,1e-9,"front shot remains on body centreline");
                } else {
                    double side=v==ObserverView.SIDE_LEFT?-1:1;
                    check(local[0]*side>0 && local[2]<0 && local[1]>0,"side shot stays outboard, slightly aft and above");
                    check(Math.abs(local[0])>Math.abs(local[2])*5,"side shot remains predominantly side-on");
                }
                near(p.rollDegrees(),0,0,"body-relative presets do not add roll");
                if(zoom==1)check(dist(p)>Math.hypot(Math.hypot(8,2),12),"default composition retains whole-hull framing");
            }
        }

        // Each preset's dolly must keep the same aim ray and respond at BOTH ends of
        // the slider. The former bounding-sphere floor produced identical near positions.
        double[] zooms={.10,.11,.15,.2,.35,.65,1,2,6,10,16};
        double[][] frames={{0,0,1,0,1,0},{0,0,1,1,0,0},{0,1,0,0,0,-1},
                {0,-1,0,1,0,0},{0,0,-1,0,-1,0},{1e-9,1,0,1,0,0}};
        double[][] zoomSizes={{.35,.35,.35},{8,2,12},{32,2,1000},{10000,.35,10000},{.35,300,.35}};
        for(double[] basis:frames) for(double[] size:zoomSizes) for(ObserverView v:ObserverView.values())
            for(double fov:new double[]{15,62,110}) {
                ObserverPose first=null;
                double previous=-1;
                for(double zoom:zooms) {
                    ObserverPose p=ObserverRig.solve(v,100,200,300,basis[0],basis[1],basis[2],basis[3],basis[4],basis[5],
                            size[0],size[1],size[2],zoom,73,fov);
                    finite(p);
                    double separation=aimDistance(p);
                    check(separation>previous+1e-9,"strict dolly response at scale "+zoom+" / "+v);
                    previous=separation;
                    if(first==null)first=p;
                    else {
                        near(p.lookX(),first.lookX(),0,"dolly keeps aim X");
                        near(p.lookY(),first.lookY(),0,"dolly keeps aim Y");
                        near(p.lookZ(),first.lookZ(),0,"dolly keeps aim Z");
                        double dot=(p.x()-p.lookX())*(first.x()-first.lookX())
                                +(p.y()-p.lookY())*(first.y()-first.lookY())+(p.z()-p.lookZ())*(first.z()-first.lookZ());
                        near(dot/(separation*aimDistance(first)),1,1e-9,"dolly keeps original camera heading");
                        near(p.rollDegrees(),first.rollDegrees(),0,"dolly keeps roll");
                    }
                }
            }
        ObserverPose nearSide=ObserverRig.solve(ObserverView.SIDE_LEFT,100,200,300,0,0,1,0,1,0,8,2,200,.1,0,62);
        check(dist(nearSide)<Math.hypot(Math.hypot(8,2),200)*.4,"long hull permits a side close-up inside old sphere floor");
        for(ObserverView v:ObserverView.values()) {
            ObserverPose minimum=ObserverRig.solve(v,100,200,300,0,0,1,0,1,0,8,2,12,.1,35,15);
            ObserverPose under=ObserverRig.solve(v,100,200,300,0,0,1,0,1,0,8,2,12,-5,35,-5);
            check(minimum.equals(under),"dolly and FOV lower bounds "+v);
            ObserverPose maximum=ObserverRig.solve(v,100,200,300,0,0,1,0,1,0,8,2,12,16,35,110);
            ObserverPose over=ObserverRig.solve(v,100,200,300,0,0,1,0,1,0,8,2,12,100,35,200);
            check(maximum.equals(over),"dolly and FOV upper bounds "+v);
        }

        // Exercise actual orthonormal body frames including 90 degree roll/pitch and arbitrary
        // orientations. A camera must sit outside the body-local box, not merely a flat box.
        Random random=new Random(60251025L);
        double[][] sizes={{.35,.35,.35},{8,2,12},{32,16,120},{8000,300,20000}};
        for(int orientation=0;orientation<100;orientation++) {
            double yaw=orientation==0?0:random.nextDouble()*Math.PI*2;
            double pitch=orientation==1?Math.PI/2:(random.nextDouble()-.5)*Math.PI;
            double bank=orientation==2?Math.PI/2:random.nextDouble()*Math.PI*2;
            double fx=Math.sin(yaw)*Math.cos(pitch),fy=Math.sin(pitch),fz=Math.cos(yaw)*Math.cos(pitch);
            double baseUx=-Math.sin(yaw)*Math.sin(pitch),baseUy=Math.cos(pitch),baseUz=-Math.cos(yaw)*Math.sin(pitch);
            double baseRx=fy*baseUz-fz*baseUy,baseRy=fz*baseUx-fx*baseUz,baseRz=fx*baseUy-fy*baseUx;
            double ux=baseUx*Math.cos(bank)+baseRx*Math.sin(bank);
            double uy=baseUy*Math.cos(bank)+baseRy*Math.sin(bank);
            double uz=baseUz*Math.cos(bank)+baseRz*Math.sin(bank);
            double rx=fy*uz-fz*uy,ry=fz*ux-fx*uz,rz=fx*uy-fy*ux;
            for(double[] size:sizes) for(ObserverView v:ObserverView.values()) {
                double w=size[0],h=size[1],l=size[2],scale=orientation%3==0?.10:.10+random.nextDouble()*15.9;
                double fov=orientation%4==0?15:orientation%4==1?110:15+random.nextDouble()*95;
                ObserverPose p=ObserverRig.solve(v,2.8e7,200,-2.8e7,fx,fy,fz,ux,uy,uz,w,h,l,scale,
                        random.nextDouble()*100000,fov);
                finite(p);
                double x=p.x()-2.8e7,y=p.y()-200,z=p.z()+2.8e7;
                double r=x*rx+y*ry+z*rz,u=x*ux+y*uy+z*uz,f=x*fx+y*fy+z*fz;
                check(Math.abs(r)>w+ObserverRig.MIN_HULL_CLEARANCE || Math.abs(u)>h+ObserverRig.MIN_HULL_CLEARANCE
                                || Math.abs(f)>l+ObserverRig.MIN_HULL_CLEARANCE,
                        "camera outside oriented box: "+v+" / "+orientation);
                check(Math.hypot(p.lookX()-p.x(),p.lookZ()-p.z())>.0001,
                        "look direction has a defined yaw: "+v);
                if(v==ObserverView.CHASE) near(p.rollDegrees(),0,0,"no chase roll when target banks");
            }
        }
        for(double bad:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,0,1e308})
            for(ObserverView v:ObserverView.values())
                finite(ObserverRig.solve(v,bad,bad,bad,bad,bad,bad,bad,bad,bad,bad,bad,bad,bad,bad,bad));
        finite(ObserverRig.solve(null,0,0,0,0,1,0,0,1,0,-10,-2,-5,1,0,70));
        finite(ObserverRig.solve(ObserverView.TOP,0,0,0,0,0,0,0,0,0,0,0,0,1,0,70));
        ObserverPose repeat=pose(ObserverView.WING_LEFT,8,2,12);
        check(left.equals(repeat),"solver has no retained/mutable input state");

        double expected=100*(1-Math.pow(.5,2/.25));
        for(int fps:new int[]{30,60,144}) {
            double position=0,angle=170;
            for(int i=0;i<fps*2;i++) {
                position=ObserverRig.smooth(position,100,1.0/fps,.25);
                angle=ObserverRig.smoothAngle(angle,-170,1.0/fps,.25);
            }
            near(position,expected,1e-9,"frame-rate independent position at "+fps+" FPS");
            near(angle,ObserverRig.wrapDegrees(170+20*(1-Math.pow(.5,8))),1e-9,
                    "frame-rate independent wrap at "+fps+" FPS");
        }
        near(ObserverRig.smooth(0,100,.25,.25),50,1e-10,"one half-life");
        near(ObserverRig.smooth(12,100,0,.25),12,0,"paused delta");
        near(ObserverRig.smooth(12,100,-1,.25),12,0,"negative delta");
        near(ObserverRig.smooth(12,100,1,0),100,0,"zero half-life snaps");
        near(ObserverRig.smooth(Double.NaN,100,1,.25),100,0,"invalid current recovers");
        near(ObserverRig.smooth(12,Double.NaN,1,.25),12,0,"invalid target preserves current");
        near(ObserverRig.smoothAngle(170,-170,1,1),-180,1e-9,"short arc across 180");
        near(ObserverRig.smoothAngle(-170,170,1,1),-180,1e-9,"reverse short arc across 180");
        near(ObserverRig.smoothAngle(0,180,1,1),-90,1e-9,"antipode has deterministic direction");
        near(ObserverRig.wrapDegrees(180),-180,0,"180 canonical");
        near(ObserverRig.wrapDegrees(-540),-180,0,"negative wrapping");
        near(ObserverRig.wrapDegrees(360),0,0,"full turn");
        double[] edge={Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,0,Double.MAX_VALUE,-Double.MAX_VALUE};
        for(double a:edge) for(double b:edge) {
            check(Double.isFinite(ObserverRig.smooth(a,b,.1,.2)),"finite smoothing for corrupt inputs");
            check(Double.isFinite(ObserverRig.smoothAngle(a,b,.1,.2)),"finite angle smoothing for corrupt inputs");
            check(Double.isFinite(ObserverRig.wrapDegrees(a)),"finite wrap for corrupt inputs");
        }
        System.out.println("PASS: "+checks+" observer rig geometry/smoothing checks (production Java, no game runtime).");
    }
}
'''


def java_tool(name):
    executable = name + ('.exe' if os.name == 'nt' else '')
    if os.environ.get('JAVA_HOME'):
        candidate = Path(os.environ['JAVA_HOME']) / 'bin' / executable
        if candidate.is_file():
            return str(candidate)
    available = shutil.which(name)
    if available:
        return available
    candidate = Path('C:/Program Files/BellSoft/LibericaJDK-17/bin') / executable
    if candidate.is_file():
        return str(candidate)
    raise RuntimeError('JDK 17 required: missing ' + name)


def main():
    with tempfile.TemporaryDirectory(prefix='observer-rig-') as directory:
        temporary = Path(directory)
        harness = temporary / 'ObserverRigChecks.java'
        harness.write_text(HARNESS, encoding='utf-8')
        sources = [PACKAGE / (name + '.java') for name in ('ObserverView', 'ObserverPose', 'ObserverRig')]
        subprocess.run([java_tool('javac'), '--release', '17', '-encoding', 'UTF-8', '-d', directory,
                        *map(str, sources), str(harness)], check=True)
        subprocess.run([java_tool('java'), '-cp', directory, 'ObserverRigChecks'], check=True)


if __name__ == '__main__':
    main()
