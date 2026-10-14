"""Execute the production optical input, zoom and mechanical slew math on JDK 17."""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile
import unittest

JAVA = r'''
import com.yourname.radaraddon.client.eo.*;
public final class EoCameraCheck {
    static int checks;
    static void check(boolean value,String label) { checks++; if(!value)throw new AssertionError(label); }
    static void near(double a,double b,double epsilon,String label) { check(Math.abs(a-b)<=epsilon,label+": "+a+" != "+b); }
    static double play(int fps) {
        EoInputBuffer input=new EoInputBuffer(); double total=0; int event=0;
        for(int frame=1;frame<=fps;frame++) {
            int end=(int)Math.floor(frame*1000.0/fps);
            while(event<end) { input.add(0.001,0.0003); event++; }
            total+=input.takeYaw(); input.takePitch();
            near(input.takeYaw(),0,0,"single frame drain");
        }
        return total;
    }
    public static void main(String[] args) {
        for(int fps:new int[]{30,60,144}) {
            near(play(fps),1,1e-12,"small movements survive at "+fps);
            double zoom=1;
            for(int i=0;i<fps;i++)zoom=EoCameraMath.smoothZoom(zoom,.05,1.0/fps);
            near(zoom,.05+.95*Math.exp(-1/.08),1e-12,"zoom wall time "+fps);
            EoSlewLimiter limiter=new EoSlewLimiter(); double sum=0;
            for(int i=0;i<fps;i++){limiter.step(60.0/fps,0,1.0/fps);sum+=limiter.yaw();}
            near(sum,60,1e-10,"under-limit direct motion "+fps);
            limiter.clear(); limiter.step(500,0,1.0/fps);
            check(limiter.yaw()>0,"fast swipe never swallowed "+fps);
            check(limiter.yaw()<=120.0/fps+1e-9,"mechanical rate "+fps);
            for(int i=0;i<fps;i++)limiter.step(0,0,1.0/fps);
            near(limiter.yaw(),0,0,"no persistent tail "+fps);
        }
        EoInputBuffer b=new EoInputBuffer(); b.add(150,0.00001);
        near(b.takeYaw(),150,0,"large raw motion retained");
        near(b.takePitch(),.00001,0,"sub-dead-zone movement retained");
        b.add(Double.NaN,Double.POSITIVE_INFINITY);near(b.takeYaw(),0,0,"NaN rejected");near(b.takePitch(),0,0,"infinity rejected");
        b.add(2,3);b.clear();near(b.takeYaw(),0,0,"no cross-view carry");near(b.takePitch(),0,0,"no cross-view pitch");
        for(double zoom:new double[]{1,.25,.0625,.05}) {
            double fov=70*zoom, gain=EoCameraMath.screenGain(fov,70);
            near(gain/Math.tan(Math.toRadians(fov/2)),1/Math.tan(Math.toRadians(35)),1e-12,"constant screen movement "+zoom);
        }
        for(double startPitch:new double[]{0,45,80,85,-80}) {
            EoAngles whole=EoCameraMath.slewScreen(0,startPitch,3,2);
            for(int fps:new int[]{30,60,144}) {
                EoAngles split=new EoAngles(0,startPitch);
                for(int i=0;i<fps;i++)split=EoCameraMath.slewScreen(split.yaw(),split.pitch(),3.0/fps,2.0/fps);
                near(split.yaw(),whole.yaw(),1e-8,"screen stroke horizontal fps "+fps+" pitch "+startPitch);
                near(split.pitch(),whole.pitch(),1e-10,"screen stroke vertical fps "+fps);
            }
            EoAngles horizontal=EoCameraMath.slewScreen(0,startPitch,.01,0);
            near(horizontal.yaw()*Math.cos(Math.toRadians(startPitch)),.01,1e-11,"no high pitch horizontal dead zone");
            near(horizontal.pitch(),startPitch,1e-12,"horizontal stroke keeps image elevation");
        }
        for(double initialPitch:new double[]{0,45,85}) for(double speed:new double[]{.01,3,300}) {
            Double reference=null;
            for(int fps:new int[]{30,60,144}) {
                EoAngles actual=new EoAngles(0,initialPitch),goal=actual;
                for(int i=0;i<fps;i++) {
                    goal=EoCameraMath.slewScreenIntent(goal.yaw(),goal.pitch(),speed/fps,0);
                    // Mounted pod mechanical stops are applied before the motor rate constraint.
                    goal=new EoAngles(Math.max(-155,Math.min(155,goal.yaw())),goal.pitch());
                    EoAngles next=EoCameraMath.limitGimbal(actual.yaw(),actual.pitch(),goal.yaw(),goal.pitch(),1.0/fps);
                    check(Math.hypot(next.yaw()-actual.yaw(),next.pitch()-actual.pitch())<=120.0/fps+1e-9,"local mechanical cap");
                    actual=next;
                }
                if(reference==null)reference=actual.yaw();
                else near(actual.yaw(),reference,1e-7,"gain plus local motor endpoint "+fps+" "+initialPitch+" "+speed);
            }
        }
        near(EoCameraMath.smoothZoom(1,.05,.08),.05+.95/Math.E,1e-12,"80 ms time constant");
        near(EoCameraMath.smoothZoom(1,.05,0),1,0,"no elapsed time");
        near(EoCameraMath.deltaSeconds(1000000000,1100000000),.1,1e-12,"seconds conversion");
        System.out.println("PASS EO camera "+checks+" checks");
    }
}
'''


class EoCameraTest(unittest.TestCase):
    def test_actual_java(self):
        root = Path(__file__).resolve().parents[2]
        javac = shutil.which("javac")
        if not javac:
            for p in (Path(os.environ.get("JAVA_HOME", "")) / "bin/javac.exe",
                      Path("C:/Program Files/BellSoft/LibericaJDK-17/bin/javac.exe")):
                if p.is_file():
                    javac = str(p)
                    break
        self.assertIsNotNone(javac, "JDK 17 required")
        java = str(Path(javac).with_name("java.exe" if os.name == "nt" else "java"))
        folder = root / "src/main/java/com/yourname/radaraddon/client/eo"
        sources = [folder / (name + ".java") for name in ("EoAngles", "EoCameraMath", "EoInputBuffer", "EoSlewLimiter")]
        with tempfile.TemporaryDirectory(prefix="eo-camera-") as tmp:
            test = Path(tmp) / "EoCameraCheck.java"
            test.write_text(JAVA, encoding="utf-8")
            cp = subprocess.run([javac, "-encoding", "UTF-8", "-d", tmp, *map(str, sources), str(test)],
                                text=True, capture_output=True, timeout=60)
            self.assertEqual(cp.returncode, 0, cp.stdout + cp.stderr)
            run = subprocess.run([java, "-cp", tmp, "EoCameraCheck"], text=True, capture_output=True, timeout=30)
            self.assertEqual(run.returncode, 0, run.stdout + run.stderr)
            print(run.stdout.strip())


if __name__ == "__main__":
    unittest.main()
