"""Compile production collision resolver; exercise continuous orbit/terrain geometry, not a replica."""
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
 static int checks,rays,corners;static void check(boolean b,String why){if(!b)throw new AssertionError(why);checks++;}
 static boolean near(double a,double b){return Math.abs(a-b)<1e-6;}
 static double dist(Vec3 a,Vec3 b){return Math.hypot(Math.hypot(a.x-b.x,a.y-b.y),a.z-b.z);}
 static boolean hull(Vec3 p){return Math.abs(p.x)<11&&p.y>65&&p.y<71&&Math.abs(p.z)<21;}
 static Vec3 ground(Vec3 from,Vec3 to){rays++;if(to.y>=66)return to;if(from.y<=66)return null;double t=(66-from.y)/(to.y-from.y)-.35/dist(from,to);return t<=0?null:from.add((to.x-from.x)*t,(to.y-from.y)*t,(to.z-from.z)*t);}
 static Vec3 air(Vec3 from,Vec3 to){rays++;return to;}
 static double intersect(Vec3 from,Vec3 to,double[] box){
  double lo=0,hi=1;double[] a={from.x,from.y,from.z},b={to.x,to.y,to.z};
  for(int i=0;i<3;i++){double d=b[i]-a[i];if(Math.abs(d)<1e-12){if(a[i]<box[i]||a[i]>box[i+3])return Double.NaN;}else{double l=(box[i]-a[i])/d,h=(box[i+3]-a[i])/d;if(l>h){double t=l;l=h;h=t;}lo=Math.max(lo,l);hi=Math.min(hi,h);if(lo>hi)return Double.NaN;}}
  return lo;
 }
 static boolean inside(Vec3 p,double[] b){return p.x>=b[0]&&p.x<b[3]&&p.y>=b[1]&&p.y<b[4]&&p.z>=b[2]&&p.z<b[5];}
 static boolean cross(Vec3 a,Vec3 b,double[] hull){boolean hit=!Double.isNaN(intersect(a,b,hull));if(hit)corners++;return hit;}
 static Vec3 wall(Vec3 from,Vec3 to,double[] box){rays++;double t=intersect(from,to,box);if(Double.isNaN(t))return to;t-=.01/dist(from,to);return t<=0?null:from.add((to.x-from.x)*t,(to.y-from.y)*t,(to.z-from.z)*t);}
 static Vec3 run(Vec3 c,Vec3 goal,double radius,Vec3 old,double dt,BiFunction<Vec3,Vec3,Vec3> terrain,Predicate<Vec3> hull,BiPredicate<Vec3,Vec3> cross){return ObserverCollision.resolve(c,goal,radius,old==null?null:old.subtract(c),old,dt,terrain,hull,cross);}
 public static void main(String[] args){
  Vec3 c=new Vec3(0,68,0),wing=new Vec3(12,64,0);Vec3 unsafe=ground(c,wing);check(hull(unsafe),"old terrain clip pulls wing camera inside landed aircraft");
  rays=0;Vec3 safe=ObserverCollision.resolve(c,wing,24,p->ground(c,p),ObserverCollisionChecks::hull);check(safe!=null&&!hull(safe)&&safe.y>=66,"ground and hull both clear");check(safe.x>11&&Math.abs(safe.z)<1e-6&&safe.y<70,"landed wing remains same side instead of jumping to fixed top view");check(rays<=ObserverCollision.MAX_RAYS,"fallback bounded");
  Vec3 zero=new Vec3(0,0,0);double[] symmetric={-6,-2,-8,6,2,8};Vec3 negative=new Vec3(-6,0,0);check(inside(negative,symmetric)&&!inside(new Vec3(6,0,0),symmetric),"min-inclusive max-exclusive boundary reproduces asymmetric fallback");
  safe=ObserverCollision.resolve(zero,negative,11,p->p,p->inside(p,symmetric));check(safe!=null&&safe.x< -6&&near(safe.y,0)&&near(safe.z,0),"negative boundary adds radial clearance without top cut");
  rays=0;Vec3 normal=new Vec3(40,80,0);safe=ObserverCollision.resolve(c,normal,24,p->{rays++;return p;},ObserverCollisionChecks::hull);check(safe==normal&&rays==1,"ordinary initial shot uses one ray");
  rays=0;safe=ObserverCollision.resolve(c,new Vec3(-5000,68,0),44,p->{rays++;return dist(c,p)<=1500?p:null;},p->inside(p,new double[]{-16,65,-40,16,71,40}));check(safe!=null&&near(safe.x,-1250)&&near(safe.y,68)&&near(safe.z,0),"new target with excessive retained zoom contracts on the same ray into loaded terrain");check(rays<=ObserverCollision.MAX_RAYS,"initial zoom contraction bounded");
  safe=ObserverCollision.resolve(c,new Vec3(100,68,0),44,p->dist(c,p)<=15?p:null,p->inside(p,new double[]{-16,65,-40,16,71,40}));check(safe==null,"zoom contraction never accepts a point inside the hull");
  Vec3 old=new Vec3(13,67,0);for(int i=0;i<60;i++){rays=0;safe=run(c,wing,24,old,1.0/60,ObserverCollisionChecks::ground,ObserverCollisionChecks::hull,(a,b)->cross(a,b,new double[]{-11,65,-21,11,71,21}));check(safe!=null&&!hull(safe)&&safe.y>=66,"continuous landed-wing path clear");check(dist(old,safe)<=52.0/60+1e-5,"fallback displacement bounded by dt");check(safe.x>11&&Math.abs(safe.z)<.01&&safe.y<70,"fallback preserves side/azimuth");check(rays<=ObserverCollision.MAX_RAYS,"frame budget");old=safe;}
  check(dist(old,new Vec3(12.569,66.583,0))<.03,"landed wing converges to nearby available angle");
  // Projected 360-degree orbit around a wide/long airframe, including all four AABB corners.
  double[] wide={-16,65,-40,16,71,40};Predicate<Vec3> wideHull=p->inside(p,wide);BiPredicate<Vec3,Vec3> wideCross=(a,b)->cross(a,b,wide);
  old=new Vec3(17,68,0);Vec3 goal=old;corners=0;
  for(int degree=1;degree<=360;degree++){
   double theta=Math.toRadians(degree),x=Math.cos(theta),z=Math.sin(theta);double r=Math.min(16/Math.max(Math.abs(x),1e-12),40/Math.max(Math.abs(z),1e-12))+1;goal=c.add(x*r,0,z*r);
   for(int frame=0;frame<3;frame++){rays=0;safe=run(c,goal,44,old,1.0/60,ObserverCollisionChecks::air,wideHull,wideCross);check(safe!=null&&!wideHull.test(safe),"360 orbit outside wide hull");check(Double.isNaN(intersect(old,safe,wide)),"360 orbit cannot cut hull corner");check(dist(old,safe)<=92.0/60+1e-5,"360 orbit continuous");check(near(safe.y,68),"open orbit never invents overhead fallback");check(rays<=ObserverCollision.MAX_RAYS,"360 orbit ray budget");old=safe;}
  }
  for(int frame=0;frame<180&&dist(old,goal)>.03;frame++){safe=run(c,goal,44,old,1.0/60,ObserverCollisionChecks::air,wideHull,wideCross);check(safe!=null&&Double.isNaN(intersect(old,safe,wide)),"orbit settles safely");old=safe;}
  check(dist(old,goal)<.03,"full orbit converges instead of holding forever");
  old=new Vec3(16.1,68,39.8);goal=new Vec3(15.8,68,40.1);corners=0;
  for(int frame=0;frame<300&&dist(old,goal)>.01;frame++){safe=run(c,goal,44,old,1.0/60,ObserverCollisionChecks::air,wideHull,wideCross);check(safe!=null&&Double.isNaN(intersect(old,safe,wide)),"sharp corner path outside");check(dist(old,safe)<=92.0/60+1e-5,"sharp corner never teleports");old=safe;}
  check(corners>0&&dist(old,goal)<.01,"blocked hull corner escapes radially and converges: hits="+corners+" remaining="+dist(old,goal)+" at="+old.x+","+old.y+","+old.z);
  // Both endpoints are visible from the target, but transport crosses a thin wall between them.
  double[] narrow={-.02,67,1,.02,69,3};old=new Vec3(-2,68,2);Vec3 translated=new Vec3(2,68,2);rays=0;
  safe=ObserverCollision.resolve(c,translated,4,translated.subtract(c),old,1.0/60,(a,b)->wall(a,b,narrow),p->false,(a,b)->false);check(safe==old,"target translation cannot carry lens through thin wall");check(rays<=ObserverCollision.MAX_RAYS,"transport sweep budget");
  safe=ObserverCollision.resolve(c,translated,4,translated.subtract(c),old,1.0/60,(a,b)->wall(a,b,narrow),p->p.x<0,(a,b)->false);check(safe==null,"blocked transport plus invalid old point exits");
  old=new Vec3(0,68,0);translated=new Vec3(20,68,0);final int[] sweptHull={0};
  safe=ObserverCollision.resolve(c,translated,24,translated.subtract(c),old,1.0/60,ObserverCollisionChecks::air,p->p.x<10,(a,b)->{sweptHull[0]++;return true;});check(safe!=null&&near(safe.x,20)&&sweptHull[0]==0,"target transport checks terrain not final static hull");
  final int[] tinySweeps={0};safe=ObserverCollision.resolve(c,new Vec3(20,68,0),24,new Vec3(20,0,0),new Vec3(19.9999,68,0),1.0/60,(a,b)->{if(dist(a,b)<.001)tinySweeps[0]++;return b;},p->false,(a,b)->false);check(safe!=null&&near(safe.x,20)&&tinySweeps[0]==1,"tiny target translation is swept and applied immediately without accumulated jitter");
  double[] rotated={-20,65,-4,20,71,4};old=new Vec3(12,68,0);final int[] recoveryQueries={0};rays=0;
  safe=run(c,new Vec3(22,68,0),22,old,1.0/60,ObserverCollisionChecks::air,p->{recoveryQueries[0]++;return inside(p,rotated);},(a,b)->cross(a,b,rotated));check(safe!=null&&safe.x>=20&&safe.x<21&&near(safe.y,68)&&near(safe.z,0),"rotating hull engulfment recovers along shortest same-azimuth exit");check(recoveryQueries[0]<40&&rays<=ObserverCollision.MAX_RAYS,"engulfment recovery has bounded hull/ray work");
  double[] recoveryWall={15,64,-2,15.1,72,2};safe=run(c,new Vec3(22,68,0),22,old,1.0/60,(a,b)->wall(a,b,recoveryWall),p->inside(p,rotated),(a,b)->cross(a,b,rotated));check(safe==null,"radial engulfment recovery cannot cross world wall");
  double[] paddedCube={-1.35,-1.35,-1.35,1.35,1.35,1.35};Vec3 diagonal=new Vec3(1,1,1);rays=0;
  safe=run(zero,new Vec3(1.5,1.5,1.5),Math.sqrt(3),diagonal,0,ObserverCollisionChecks::air,p->inside(p,paddedCube),(a,b)->cross(a,b,paddedCube));check(safe!=null&&safe.x>1.35&&near(safe.x,safe.y)&&near(safe.y,safe.z),"three-axis clearance requires sqrt(3) times margin in recovery bound");check(rays<=ObserverCollision.MAX_RAYS,"diagonal recovery remains within ray budget");
  // A thin wall along the camera's relative orbit also needs a movement sweep, beyond target-centre visibility.
  old=new Vec3(-2,68,2);for(int frame=0;frame<90;frame++){rays=0;safe=run(c,new Vec3(2,68,2),4,old,1.0/60,(a,b)->wall(a,b,narrow),p->false,(a,b)->false);check(safe!=null&&Double.isNaN(intersect(old,safe,narrow)),"relative orbit cannot cut thin wall");check(dist(old,safe)<=12.0/60+1e-5,"relative wall avoidance stays continuous");check(rays<=ObserverCollision.MAX_RAYS,"relative wall budget");old=safe;}
  old=new Vec3(20,68,0);final Vec3 stable=old;rays=0;
  safe=run(c,new Vec3(0,68,25),24,old,1.0/60,(a,b)->{rays++;return dist(b,stable)<1e-8?b:null;},p->false,(a,b)->false);check(safe!=null&&dist(safe,old)<1e-8,"temporary obstacle holds validated history");check(rays<=ObserverCollision.MAX_RAYS,"blocked history budget");
  safe=run(c,new Vec3(0,68,25),24,old,1.0/60,(a,b)->null,p->false,(a,b)->false);check(safe==null,"unknown history terrain fails closed");
  safe=run(c,new Vec3(0,68,25),24,old,0,ObserverCollisionChecks::air,p->false,(a,b)->false);check(dist(safe,old)<1e-8,"paused camera revalidates history");
  rays=0;safe=ObserverCollision.resolve(c,wing,24,p->{rays++;return p;},p->true);check(safe==null&&rays<=ObserverCollision.MAX_RAYS,"unknown hull never forced through");
  for(double bad:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY}){
   rays=0;safe=ObserverCollision.resolve(new Vec3(bad,0,0),wing,24,p->{rays++;return p;},p->false);check(safe==null&&rays==0,"bad center rejected before world calls");safe=ObserverCollision.resolve(c,wing,bad,p->{rays++;return p;},p->false);check(safe==null&&rays==0,"bad radius rejected before world calls");
   rays=0;safe=ObserverCollision.resolve(c,wing,24,p->{rays++;return new Vec3(bad,0,0);},p->false);check(safe==null&&rays<=ObserverCollision.MAX_RAYS,"nonfinite terrain rejected");safe=run(c,wing,24,old,bad,ObserverCollisionChecks::air,p->false,(a,b)->false);check(safe==null,"nonfinite dt rejected");
  }
  rays=0;safe=ObserverCollision.resolve(c,wing,24,p->{rays++;return null;},p->false);check(safe==null&&rays<=ObserverCollision.MAX_RAYS,"missing terrain fails closed");
  check(ObserverCollision.resolve(c,wing,24,p->c,p->false)==null,"ray origin is not exterior camera");check(ObserverCollision.resolve(c,wing,24,p->c.add((p.x-c.x)*2,(p.y-c.y)*2,(p.z-c.z)*2),p->false)==null,"beyond-endpoint clip rejected");check(ObserverCollision.resolve(c,wing,24,p->p.add(1,0,1),p->false)==null,"off-ray clip rejected");
  check(ObserverCollision.resolve(c,wing,-1,p->p,p->false)==null,"negative radius rejected");check(ObserverCollision.resolve(c,null,24,p->p,p->false)==null,"missing desired rejected");check(ObserverCollision.resolve(c,wing,24,null,p->false)==null,"missing callback rejected");
  Vec3 far=new Vec3(28_000_000,68,-28_000_000),out=far.add(40,12,0);safe=ObserverCollision.resolve(far,out,24,p->p,p->false);check(safe==out,"far coordinates retain precision");
  System.out.println("PASS "+checks+" production observer collision assertions; continuous 360 orbit, corner escape, swept terrain, fixed ray budget");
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
