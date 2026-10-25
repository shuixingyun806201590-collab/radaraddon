"""Compose actual Rig -> strict clearance -> Collision code with VS transform/terrain boundary doubles."""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools
from test_observer_collision import VEC

ROOT = Path(__file__).resolve().parents[2]
HARNESS = r'''
import com.yourname.radaraddon.observer.*;
import com.yourname.radaraddon.client.observer.*;
import net.minecraft.world.phys.Vec3;
public class ObserverCameraPathChecks {
 static int checks,rays;static void check(boolean b,String message){if(!b)throw new AssertionError(message);checks++;}
 static Vec3 v(double x,double y,double z){return new Vec3(x,y,z);}
 static double length(Vec3 a){return Math.hypot(Math.hypot(a.x,a.y),a.z);}
 static double distance(Vec3 a,Vec3 b){return length(a.subtract(b));}
 static Vec3 air(Vec3 a,Vec3 b){rays++;return b;}
 static boolean finite(Vec3 p){return p!=null&&Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z);}
 // This fixture is a VS render-transform boundary, including nonuniform scale and a distant shipyard anchor.
 static class Ship {
  final Vec3 center,anchor,x,y,z;final double hx,hy,hz,sx,sy,sz;
  Ship(double far,double roll,double yaw,double hx,double hy,double hz,double sx,double sy,double sz){
   this.center=v(far,68,-far);this.anchor=v(28_000_000,100,-28_000_000);this.hx=hx;this.hy=hy;this.hz=hz;this.sx=sx;this.sy=sy;this.sz=sz;
   double r=Math.toRadians(roll),a=Math.toRadians(yaw);
   x=v(Math.cos(a)*Math.cos(r),Math.sin(r),-Math.sin(a)*Math.cos(r));
   y=v(-Math.cos(a)*Math.sin(r),Math.cos(r),Math.sin(a)*Math.sin(r));z=v(Math.sin(a),0,Math.cos(a));
  }
  double dot(Vec3 a,Vec3 b){return a.x*b.x+a.y*b.y+a.z*b.z;}
  Vec3 local(Vec3 p){Vec3 d=p.subtract(center);return anchor.add(dot(d,x)/sx,dot(d,y)/sy,dot(d,z)/sz);}
  Vec3 world(Vec3 p){Vec3 d=p.subtract(anchor);return center.add(x.x*d.x*sx+y.x*d.y*sy+z.x*d.z*sz,x.y*d.x*sx+y.y*d.y*sy+z.y*d.z*sz,x.z*d.x*sx+y.z*d.y*sy+z.z*d.z*sz);}
  double ex(){return hx+ObserverRig.MIN_HULL_CLEARANCE/sx;}double ey(){return hy+ObserverRig.MIN_HULL_CLEARANCE/sy;}double ez(){return hz+ObserverRig.MIN_HULL_CLEARANCE/sz;}
  boolean inside(Vec3 p){Vec3 d=local(p).subtract(anchor);return d.x>=-ex()&&d.x<ex()&&d.y>=-ey()&&d.y<ey()&&d.z>=-ez()&&d.z<ez();}
  boolean cross(Vec3 a,Vec3 b){Vec3 p=local(a).subtract(anchor),q=local(b).subtract(anchor);double[] f={p.x,p.y,p.z},t={q.x,q.y,q.z},h={ex(),ey(),ez()};double lo=0,hi=1;
   for(int i=0;i<3;i++){double d=t[i]-f[i];if(Math.abs(d)<1e-12){if(f[i]<-h[i]||f[i]>h[i])return false;}else{double u=(-h[i]-f[i])/d,w=(h[i]-f[i])/d;lo=Math.max(lo,Math.min(u,w));hi=Math.min(hi,Math.max(u,w));if(lo>hi)return false;}}return true;}
  Vec3 project(Vec3 p){Vec3 d=local(p).subtract(anchor);double k=ObserverCameraMath.exteriorScale(d.x,d.y,d.z,ex(),ey(),ez(),0);
   return k>1?world(anchor.add(d.x*k,d.y*k,d.z*k)):p;}
  double radius(){return Math.hypot(Math.hypot(hx*sx,hy*sy),hz*sz);}
  ObserverPose pose(ObserverView view,double zoom){return ObserverRig.solve(view,center.x,center.y,center.z,z.x,z.y,z.z,y.x,y.y,y.z,hx*sx,hy*sy,hz*sz,zoom,0,ObserverRig.DEFAULT_FOV_DEGREES);}
  Vec3 goal(ObserverView view,double zoom,double orbit){ObserverPose p=pose(view,zoom);Vec3 d=v(p.x(),p.y(),p.z()).subtract(center);double yaw=Math.atan2(-d.x,d.z)+Math.toRadians(orbit),base=Math.toDegrees(Math.atan2(-d.y,Math.hypot(d.x,d.z)));
   double pitch=Math.toRadians(base+ObserverCameraMath.pitchOffset(base,0,0)),r=length(d);return project(center.add(-Math.sin(yaw)*Math.cos(pitch)*r,-Math.sin(pitch)*r,Math.cos(yaw)*Math.cos(pitch)*r));}
  Vec3 resolve(Vec3 goal,Vec3 old){rays=0;return ObserverCollision.resolve(center,goal,radius(),old==null?null:old.subtract(center),old,1.0/60,ObserverCameraPathChecks::air,this::inside,this::cross);}
 }
 public static void main(String[]args){
  Ship[] ships={new Ship(0,0,0,6,2,20,1,1,1),new Ship(28_000_000,63,37,6,2,20,.5,2,3),new Ship(0,90,71,2,40,2,1,1,1)};
  for(Ship ship:ships)for(ObserverView view:ObserverView.values())for(double zoom:new double[]{ObserverRig.MIN_DISTANCE_SCALE,1,ObserverRig.MAX_DISTANCE_SCALE}){
   for(int angle=0;angle<=360;angle+=15){Vec3 wanted=ship.goal(view,zoom,angle);check(finite(wanted)&&!ship.inside(wanted),"strict projection outside scaled hull: "+view+" "+zoom+" "+angle);
    Vec3 out=ship.resolve(wanted,null);check(finite(out)&&!ship.inside(out),"all eight presets have a safe air candidate");check(distance(out,wanted)<1e-5,"clear desired candidate never changes to overhead fallback");check(rays<=ObserverCollision.MAX_RAYS,"joint ray budget");}
  }
  // Reproduce the old negative-face asymmetry; run the real strict helper and resolver together.
  Ship cube=new Ship(0,0,0,5.65,5.65,5.65,1,1,1);
  for(double side:new double[]{-1,1}){Vec3 requested=cube.center.add(side*5.8,0,0),out=cube.resolve(cube.project(requested),null);
   check(finite(out)&&side*(out.x-cube.center.x)>6,"strictly past inclusive/exclusive face");
   check(Math.abs(out.y-cube.center.y)<1e-8&&Math.abs(out.z-cube.center.z)<1e-8,"negative face does not jump to top");}
  Ship unit=new Ship(0,0,0,1,1,1,1,1,1);Vec3 engulfed=unit.center.add(.5,.5,.5);
  Vec3 recovered=ObserverCollision.resolve(unit.center,unit.center.add(3,3,3),unit.radius(),engulfed.subtract(unit.center),engulfed,0,ObserverCameraPathChecks::air,unit::inside,unit::cross);
  check(finite(recovered)&&!unit.inside(recovered),"radial recovery upper bound covers three-axis inflated corner");
  Vec3 r=recovered.subtract(unit.center);check(Math.abs(r.x-r.y)<1e-6&&Math.abs(r.y-r.z)<1e-6,"corner recovery stays on original radial direction");
  Vec3 farGoal=unit.center.add(10000,0,0);
  Vec3 shortened=ObserverCollision.resolve(unit.center,farGoal,unit.radius(),null,null,0,(from,to)->distance(from,to)>2048?null:to,unit::inside,unit::cross);
  check(finite(shortened)&&shortened.x>unit.center.x&&shortened.x-unit.center.x<=2048,"initial over-budget zoom finds a shorter verified ray");
  check(Math.abs(shortened.y-unit.center.y)<1e-8&&Math.abs(shortened.z-unit.center.z)<1e-8,"initial zoom shortening does not change requested heading");
  // A physical path must make progress around the complete hull, not merely validate isolated endpoints.
  Ship ship=ships[0];Vec3 old=null;
  for(int angle=0;angle<=360;angle+=15){Vec3 goal=ship.goal(ObserverView.WING_LEFT,ObserverRig.MIN_DISTANCE_SCALE,angle);int ticks=0;
   while(old==null||distance(old,goal)>.01){Vec3 next=ship.resolve(goal,old);check(finite(next)&&!ship.inside(next),"continuous full circle remains outside hull");
    if(old!=null){double limit=Math.max(8,Math.min(160,(ship.radius()+2)*2))/60;
     check(distance(old,next)<=limit+1e-5,"continuous turn has bounded displacement, no hidden top cut");check(!ship.cross(old,next),"continuous turn does not cross long hull corner");}
    check(rays<=ObserverCollision.MAX_RAYS,"continuous query budget");old=next;
    if(++ticks>4000)throw new AssertionError("no progress toward full-circle angle "+angle+" distance="+distance(old,goal));
   }
   check(distance(old,goal)<=.01,"full-circle waypoint reached "+angle);
  }
  // An absolute pitch clamp consumes overshoot instead of leaving an invisible accumulator to unwind.
  double base=-79.8,offset=ObserverCameraMath.pitchOffset(base,0,-100);
  check(Math.abs(base+offset+88)<1e-8,"top view reaches pitch boundary");
  offset=ObserverCameraMath.pitchOffset(base,offset,1);check(Math.abs(base+offset+87)<1e-8,"one reverse input immediately releases pitch limit");
  // The historical ORBIT post-elevation step also needs strict projection, after applying the new angle.
  Ship tall=new Ship(0,0,0,2,40,2,1,1,1);ObserverPose p=tall.pose(ObserverView.ORBIT,ObserverRig.MIN_DISTANCE_SCALE);
  Vec3 d=v(p.x(),p.y(),p.z()).subtract(tall.center);double flat=Math.hypot(d.x,d.z),angle=Math.toRadians(88);
  Vec3 before=tall.center.add(d.x*Math.cos(angle),flat*Math.sin(angle),d.z*Math.cos(angle));
  check(tall.inside(before),"old replay elevation-only path enters tall hull");
  Vec3 after=tall.project(before);check(!tall.inside(after),"replay post-elevation projection restores clearance");
  System.out.println("PASS "+checks+" combined observer camera path assertions (production Rig/CameraMath/Collision; VS and terrain boundary doubles, no Forge runtime claim)");
 }
}
'''


def main():
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix='observer-camera-path-') as folder:
        work = Path(folder)
        vector = work / 'net/minecraft/world/phys/Vec3.java'
        vector.parent.mkdir(parents=True)
        vector.write_text(VEC, encoding='utf-8')
        harness = work / 'ObserverCameraPathChecks.java'
        harness.write_text(HARNESS, encoding='utf-8')
        base = ROOT / 'src/main/java/com/yourname/radaraddon'
        sources = [base / 'observer' / f'{name}.java' for name in ['ObserverRig', 'ObserverPose', 'ObserverView']]
        sources += [base / 'client/observer' / f'{name}.java' for name in ['ObserverCameraMath', 'ObserverCollision']]
        subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(work / 'out'), *map(str, sources), str(vector), str(harness)], check=True)
        subprocess.run([java, '-cp', str(work / 'out'), 'ObserverCameraPathChecks'], check=True)


if __name__ == '__main__':
    main()
