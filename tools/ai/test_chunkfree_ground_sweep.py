"""Compile the production sweep; check native high-speed paths without game stubs."""
from pathlib import Path
import shutil, subprocess, tempfile
ROOT=Path(__file__).resolve().parents[2]
SOURCE=ROOT/'src/main/java/com/yourname/radaraddon/world/ChunkFreeGroundSweep.java'
PROBE=r'''
import com.yourname.radaraddon.world.ChunkFreeGroundSweep;
public class Probe {
 static int n;
 static void ok(boolean v,String m){n++;if(!v)throw new AssertionError(m);}
 public static void main(String[] a){
  var s=new ChunkFreeGroundSweep();
  ok(s.sweep(1,80,1,63,80,1,(x,z)->x==1?100:30),"crossed ridge missed");
  ok(s.hitX==16 && s.hitZ==1,"ridge first entry");
  ok(s.sweep(1,120,1,1,-40,1,(x,z)->60),"vertical dive");
  ok(s.hitX==1 && s.hitY==60,"vertical intersection");
  ok(!s.sweep(1,120,1,1,400,1,(x,z)->60),"climb above ground");
  ok(!s.sweep(1,120,1,63,40,1,(x,z)->Integer.MIN_VALUE) && s.missing,"unknown must not block");
  ok(!s.sweep(1,120,1,63,40,1,(x,z)->Integer.MAX_VALUE) && !s.missing,"loaded stays native");
  ok(s.sweep(-1,80,-1,-63,80,-1,(x,z)->x==-2?100:30) && s.hitX==-16,"negative coordinates");
  ok(s.sweep(1,80,1,47,80,47,(x,z)->x==1&&z==0?100:30),"corner touch");
  ok(s.hitX==16 && s.hitZ==16,"corner intersection");
  ok(!s.sweep(1,80,1,1,80,1,(x,z)->30),"stationary above ground");
  ok(!s.sweep(Double.NaN,0,0,0,0,0,(x,z)->100),"invalid position");
  java.util.Random r=new java.util.Random(42);
  for(int i=0;i<1000;i++){
   double x=r.nextDouble()*200-100, z=r.nextDouble()*200-100;
   double ex=x+r.nextDouble()*800-400, ez=z+r.nextDouble()*800-400;
   double y=100+r.nextDouble()*100,ey=-r.nextDouble()*100;
   ok(s.sweep(x,y,z,ex,ey,ez,(cx,cz)->60),"flat-ground hit "+i);
   double t=(60-y)/(ey-y);
   ok(Math.abs(s.hitX-(x+(ex-x)*t))<1e-8 && Math.abs(s.hitZ-(z+(ez-z)*t))<1e-8,"flat-ground exact fraction "+i);
  }
  System.out.println("PASS "+n+" production swept-contact assertions");
 }
}
'''
with tempfile.TemporaryDirectory(prefix='chunkfree-sweep-') as td:
 p=Path(td);(p/'Probe.java').write_text(PROBE,encoding='utf-8')
 javac=shutil.which('javac');java=shutil.which('java')
 if not javac or not java: raise SystemExit('Java 17 tools required')
 subprocess.run([javac,'-encoding','UTF-8','-d',td,str(SOURCE),str(p/'Probe.java')],check=True)
 subprocess.run([java,'-cp',td,'Probe'],check=True)
