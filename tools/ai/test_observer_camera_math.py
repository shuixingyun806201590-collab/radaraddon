"""Execute production clearance/input math against the reported asymmetric boundary and pitch lock counterexamples."""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
HARNESS = r'''
import com.yourname.radaraddon.client.observer.ObserverCameraMath;
public class CameraMathChecks {
 static int n;
 static void check(boolean v,String why){n++;if(!v)throw new AssertionError(why);}
 static boolean inside(double x,double y,double z){return x>=-6&&x<6&&y>=-3&&y<3&&z>=-11&&z<11;}
 public static void main(String[] a){
  double old=-5.5*(6/5.5);check(inside(old,0,0),"old projection lands on inclusive min face");
  for(int i=0;i<3600;i++){
   double t=i*Math.PI/1800,x=5.5*Math.cos(t),y=1.5*Math.sin(3*t),z=8*Math.sin(t);
   double s=ObserverCameraMath.exteriorScale(x,y,z,5,2,10,1);
   check(Double.isFinite(s)&&s>=1&&!inside(x*s,y*s,z*s),"both sides and corners project outside");
   check(Math.abs(s-ObserverCameraMath.exteriorScale(-x,-y,-z,5,2,10,1))<1e-9,"symmetric clearance");
  }
  for(double center:new double[]{0,28_000_000,-28_000_000})for(int sign:new int[]{-1,1}){
   double s=ObserverCameraMath.exteriorScale(sign*5.5,0,0,5,2,10,1);
   double projected=center+sign*5.5*s;
   check(projected<center-6||projected>center+6,"rounding cannot re-enter at world coordinate scale");
  }
  check(ObserverCameraMath.exteriorScale(50,0,0,5,2,10,1)==1,"safe camera remains unchanged");
  check(Double.isNaN(ObserverCameraMath.exteriorScale(0,0,0,5,2,10,1)),"undefined ray does not invent an axis");
  check(Double.isNaN(ObserverCameraMath.exteriorScale(Double.NaN,0,0,5,2,10,1)),"bad input rejected");
  double base=-79.8,off=0;
  for(int i=0;i<100;i++) off=ObserverCameraMath.pitchOffset(base,off,-5);
  check(Math.abs(base+off+88)<1e-9,"top view saturates at actual pitch limit");
  off=ObserverCameraMath.pitchOffset(base,off,1);
  check(Math.abs(base+off+87)<1e-9,"first reverse input moves immediately; no 56 degree dead zone");
  base=79.8;off=0;
  for(int i=0;i<100;i++)off=ObserverCameraMath.pitchOffset(base,off,5);
  off=ObserverCameraMath.pitchOffset(base,off,-1);
  check(Math.abs(base+off-87)<1e-9,"lower limit is symmetric");
  check(Double.isFinite(ObserverCameraMath.pitchOffset(Double.NaN,Double.NaN,Double.NaN)),"invalid input recovers");
  System.out.println("PASS "+n+" production camera clearance and pitch-input checks");
 }
}'''

def main():
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix='observer-camera-math-') as folder:
        work=Path(folder)
        test=work/'CameraMathChecks.java';test.write_text(HARNESS,encoding='utf-8')
        source=ROOT/'src/main/java/com/yourname/radaraddon/client/observer/ObserverCameraMath.java'
        subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'out'),str(source),str(test)],check=True)
        subprocess.run([java,'-cp',str(work/'out'),'CameraMathChecks'],check=True)

if __name__=='__main__':main()
