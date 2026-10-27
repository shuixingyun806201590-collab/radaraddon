"""Real offline camera math: orientation, elapsed time, input release and world precision."""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
HARNESS = r'''
import com.yourname.radaraddon.client.observer.ReplayFreeCamera;
import com.yourname.radaraddon.observer.ObserverPose;
public class FreeCameraChecks {
 static int n;
 static void ok(boolean b,String msg){n++;if(!b)throw new AssertionError(msg);}
 static void near(double a,double b,double eps,String msg){ok(Double.isFinite(a)&&Math.abs(a-b)<=eps,msg+" "+a+" != "+b);}
 static ObserverPose start(){return new ObserverPose(0,100,0,0,100,1,0);}
 static ReplayFreeCamera camera(){var c=new ReplayFreeCamera();c.enter(start(),100);return c;}
 static double distance(ObserverPose p){return Math.hypot(Math.hypot(p.x(),p.y()-100),p.z());}
 public static void main(String[] args){
  var c=camera();ok(c.active(),"explicit enter");near(c.pose().x(),0,0,"no jump x");near(c.pose().y(),100,0,"no jump y");
  c.move(1,0,0,.1);ok(c.pose().z()>0,"W follows displayed horizontal heading");near(c.pose().y(),100,0,"W no altitude drift");
  c=camera();c.move(0,1,0,.1);ok(c.pose().x()<0,"D is actual camera right when looking +Z");near(c.pose().z(),0,1e-12,"strafe independent");
  c=camera();c.move(0,0,1,.1);ok(c.pose().y()>100,"Shift rises world Y");
  c=camera();c.move(0,0,-1,.1);ok(c.pose().y()<100,"Ctrl descends world Y");
  var straight=camera();straight.move(1,0,0,.1);c=camera();c.move(1,1,1,.1);near(distance(c.pose()),distance(straight.pose()),1e-10,"diagonal not faster");
  var at30=camera();var at120=camera();for(int i=0;i<30;i++)at30.move(1,0,0,1.0/30);for(int i=0;i<120;i++)at120.move(1,0,0,1.0/120);
  near(at30.pose().z(),at120.pose().z(),1e-10,"integrated smoothing frame invariant");
  c=camera();c.move(1,0,0,60);near(c.pose().z(),straight.pose().z(),1e-12,"long stall capped to .1 seconds");
  c.stopMotion();var stopped=c.pose();c.move(0,0,0,.1);near(c.pose().z(),stopped.z(),0,"focus loss clears velocity");
  c.leave();c.move(1,0,0,.1);ok(!c.active(),"leave inactive");near(c.pose().z(),stopped.z(),0,"preset exits movement");
  c=camera();c.look(0,10000);var low=c.pose();ok(low.lookY()<low.y(),"look down");ok(Math.hypot(low.lookX()-low.x(),low.lookZ()-low.z())>.01,"no lookAt pole singularity");
  c.move(1,0,0,.1);near(c.pose().y(),100,0,"looking down still moves on horizontal plane");
  c=camera();c.look(90/.24,0);c.move(1,0,0,.1);ok(c.pose().x()<0,"rightward mouse turns heading right");near(c.pose().z(),0,1e-10,"rotated forward");
  c=camera();c.enter(new ObserverPose(28000000.125,100,-28000000.125,28000000.125,100,-27999999.125,0),2);c.move(1,0,0,.01);
  ok(c.pose().z()>-28000000.125&&c.pose().z()<-28000000.12,"small movement retained at VS world-scale coordinates");
  c.scrollSpeed(10000);ok(c.speed()<=ReplayFreeCamera.MAX_SPEED,"bounded speed up");for(int i=0;i<4;i++)c.scrollSpeed(-1000);near(c.speed(),2,0,"bounded speed down");
  var before=c.pose();c.move(Double.NaN,1,1,.1);near(c.pose().x(),before.x(),0,"invalid input ignored");c.look(Double.NaN,0);near(c.pose().lookX(),before.lookX(),0,"invalid mouse ignored");
  c.enter(new ObserverPose(Double.NaN,0,0,0,0,1,0),100);near(c.pose().x(),before.x(),0,"bad enter cannot poison world pose");
  c=camera();c.enter(new ObserverPose(29999999.9,0,0,30000000.9,0,0,0),4096);for(int i=0;i<10;i++)c.move(1,0,0,.1);near(c.pose().x(),30000000,0,"world overflow clamp");
  c=camera();c.move(1,0,0,.05);double first=c.pose().z();for(int i=0;i<120;i++)c.move(0,0,0,1.0/60);double finalZ=c.pose().z();c.move(0,0,0,.1);near(c.pose().z(),finalZ,1e-8,"release eases to stop");ok(finalZ>first,"release is smooth not abrupt");
  System.out.println("PASS "+n+" free camera production checks");
 }
}
'''

def main():
    home = Path(os.environ.get('JAVA_HOME', 'C:/Program Files/BellSoft/LibericaJDK-17'))
    javac = str(home/'bin/javac.exe') if (home/'bin/javac.exe').exists() else shutil.which('javac')
    java = str(home/'bin/java.exe') if (home/'bin/java.exe').exists() else shutil.which('java')
    with tempfile.TemporaryDirectory(prefix='replay-free-camera-') as tmp:
        p=Path(tmp); harness=p/'FreeCameraChecks.java';harness.write_text(HARNESS,encoding='utf-8')
        subprocess.run([javac,'--release','17','-encoding','UTF-8','-d',tmp,str(SRC/'observer/ObserverPose.java'),str(SRC/'client/observer/ReplayFreeCamera.java'),str(harness)],check=True)
        subprocess.run([java,'-cp',tmp,'FreeCameraChecks'],check=True)

if __name__=='__main__':main()
