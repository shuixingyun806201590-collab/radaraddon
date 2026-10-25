"""Compile the production combined hull/terrain resolver against a Vec3 arithmetic boundary double."""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
VEC = '''package net.minecraft.world.phys;public class Vec3 {public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}public Vec3 add(double x,double y,double z){return new Vec3(this.x+x,this.y+y,this.z+z);}public Vec3 subtract(Vec3 v){return new Vec3(x-v.x,y-v.y,z-v.z);}}'''
HARNESS = r'''
import com.yourname.radaraddon.client.observer.ObserverCollision;import net.minecraft.world.phys.Vec3;
import java.util.function.*;
public class ObserverCollisionChecks {
 static int checks,rays;static void check(boolean b,String why){if(!b)throw new AssertionError(why);checks++;}
 static boolean near(double a,double b){return Math.abs(a-b)<1e-6;}
 static boolean hull(Vec3 p){return Math.abs(p.x)<11&&p.y>65&&p.y<71&&Math.abs(p.z)<21;}
 static Vec3 ground(Vec3 center,Vec3 at){rays++;if(at.y>=66)return at;double t=(66-center.y)/(at.y-center.y);double x=at.x-center.x,y=at.y-center.y,z=at.z-center.z;double length=Math.sqrt(x*x+y*y+z*z);t-=.35/length;return center.add(x*t,y*t,z*t);}
 public static void main(String[] args){
  Vec3 c=new Vec3(0,68,0),wing=new Vec3(12,64,0);Vec3 unsafe=ground(c,wing);check(hull(unsafe),"old terrain clip pulls wing camera back inside landed aircraft");
  rays=0;Vec3 safe=ObserverCollision.resolve(c,wing,24,p->ground(c,p),ObserverCollisionChecks::hull);check(safe!=null&&!hull(safe)&&safe.y>=66,"ground plus hull resolves to safe overhead camera");check(rays==2,"ground counterexample uses one bounded fallback");
  rays=0;Vec3 normal=new Vec3(40,80,0);safe=ObserverCollision.resolve(c,normal,24,p->{rays++;return p;},ObserverCollisionChecks::hull);check(safe==normal&&rays==1,"ordinary shot uses exactly one ray and preserves position");
  rays=0;safe=ObserverCollision.resolve(c,wing,24,p->{rays++;double t=.005;return c.add((p.x-c.x)*t,(p.y-c.y)*t,(p.z-c.z)*t);},ObserverCollisionChecks::hull);check(safe==null&&rays==ObserverCollision.MAX_RAYS,"low roof and enclosed hull exits at fixed budget");
  rays=0;safe=ObserverCollision.resolve(c,wing,24,p->{rays++;return p;},p->true);check(safe==null&&rays==ObserverCollision.MAX_RAYS,"unknown hull transform is occupied, never forced through");
  rays=0;safe=ObserverCollision.resolve(c,wing,24,p->{if(p.y<66)return ground(c,p);rays++;return p.y>90?c.add(0,.5,0):p;},ObserverCollisionChecks::hull);check(safe!=null&&!hull(safe)&&rays==3,"roof blocks overhead but safe side-above is found");
  for(double bad:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY}){
   rays=0;safe=ObserverCollision.resolve(new Vec3(bad,0,0),wing,24,p->{rays++;return p;},p->false);check(safe==null&&rays==0,"bad center rejected without world calls");
   safe=ObserverCollision.resolve(c,wing,bad,p->{rays++;return p;},p->false);check(safe==null&&rays==0,"bad radius rejected without world calls");
   rays=0;safe=ObserverCollision.resolve(c,wing,24,p->{rays++;return new Vec3(bad,0,0);},p->false);check(safe==null&&rays==ObserverCollision.MAX_RAYS,"invalid terrain results not rendered");
  }
  rays=0;safe=ObserverCollision.resolve(c,wing,24,p->{rays++;return null;},p->false);check(safe==null&&rays==ObserverCollision.MAX_RAYS,"missing terrain fails closed");
  rays=0;safe=ObserverCollision.resolve(c,wing,24,p->{rays++;return c;},p->false);check(safe==null&&rays==ObserverCollision.MAX_RAYS,"ray origin cannot masquerade as exterior camera");
  rays=0;safe=ObserverCollision.resolve(c,wing,24,p->{rays++;return c.add((p.x-c.x)*2,(p.y-c.y)*2,(p.z-c.z)*2);},p->false);check(safe==null&&rays==ObserverCollision.MAX_RAYS,"clipped point beyond endpoint rejected");
  rays=0;safe=ObserverCollision.resolve(c,wing,24,p->{rays++;return p.add(1,0,1);},p->false);check(safe==null&&rays==ObserverCollision.MAX_RAYS,"off-ray terrain point rejected");
  check(ObserverCollision.resolve(c,wing,-1,p->p,p->false)==null,"negative radius rejected");
  check(ObserverCollision.resolve(c,null,24,p->p,p->false)==null,"missing desired rejected");
  check(ObserverCollision.resolve(c,wing,24,null,p->false)==null,"missing callback rejected");
  Vec3 far=new Vec3(28_000_000,68,-28_000_000),out=far.add(40,12,0);safe=ObserverCollision.resolve(far,out,24,p->p,p->false);check(safe==out,"far world coordinates retain precision");
  System.out.println("PASS "+checks+" combined observer collision assertions; actual resolver, Vec3 boundary double");
 }
}
'''

def main():
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix='observer-collision-') as folder:
        work=Path(folder)
        vec=work/'net/minecraft/world/phys/Vec3.java';vec.parent.mkdir(parents=True);vec.write_text(VEC,encoding='utf-8')
        harness=work/'ObserverCollisionChecks.java';harness.write_text(HARNESS,encoding='utf-8')
        source=ROOT/'src/main/java/com/yourname/radaraddon/client/observer/ObserverCollision.java'
        subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'out'),str(source),str(vec),str(harness)],check=True)
        subprocess.run([java,'-cp',str(work/'out'),'ObserverCollisionChecks'],check=True)

if __name__=='__main__':main()
