"""Execute exact production reachability method bodies with mount/ship transforms as boundary doubles.

This is a method harness, not a claim to compile either full block/entity adapter.
EoGimbalMath is compiled in full from production. Source hashes bind the extracted
methods to the physical BE and wingman adapter reviewed for this change.
"""
from pathlib import Path
import hashlib, json, os, re, subprocess, sys, tempfile
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
sys.path.insert(0,str(ROOT/'tools/ai'))
from test_eo_weapons import S
BASE=ROOT/'src/main/java/com/yourname/radaraddon'

def method(source,signature):
    start=source.index(signature);brace=source.index('{',start);depth=1;end=brace+1
    while depth:
        if source[end]=='{':depth+=1
        elif source[end]=='}':depth-=1
        end+=1
    return source[start:end]

def main():
    be=BASE/'block/entity/LaserTargetingPodBlockEntity.java';wm=BASE/'eo/EoWingmanDevice.java';math=BASE/'eo/EoGimbalMath.java'
    be_text=be.read_text();wm_text=wm.read_text()
    constants='\n'.join(re.findall(r'public static final float (?:MAX_YAW|MIN_PITCH|MAX_PITCH|OVER_PITCH)\s*=\s*[^;]+;',be_text))
    method_be=method(be_text,'public boolean eoCanAimAt(Vec3 worldPoint)')
    method_wm=method(wm_text,'public boolean eoCanAimAt(Vec3 worldPoint)')
    header='''import net.minecraft.world.phys.Vec3;import com.yourname.radaraddon.eo.EoGimbalMath;
      class Direction {final int x,z;Direction(int x,int z){this.x=x;this.z=z;}int getStepX(){return x;}int getStepZ(){return z;}}
      class BlockState {Direction face=new Direction(0,1);Direction getValue(Object key){return face;}}
      class LaserTargetingPodBlock {static Object FACING=new Object();}
      class OpticalTargetRef {static boolean finite(Vec3 p){return p!=null&&Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z);}}
      class Mth {static double clamp(double x,double a,double b){return Math.max(a,Math.min(b,x));}
        static float wrapDegrees(float x){return (float)EoGimbalMath.wrap(x);}}
      class Pose {double yaw,pitch,roll;Pose(double y,double p,double r){yaw=y;pitch=p;roll=r;}
        Vec3 apply(Vec3 v){return z(x(y(v,yaw),pitch),roll);}
        Vec3 reverseRotation(Vec3 v,int ignored){return y(x(z(v,-roll),-pitch),-yaw);}
        static Vec3 x(Vec3 v,double a){a=Math.toRadians(a);return new Vec3(v.x,v.y*Math.cos(a)-v.z*Math.sin(a),v.y*Math.sin(a)+v.z*Math.cos(a));}
        static Vec3 y(Vec3 v,double a){a=Math.toRadians(a);return new Vec3(v.x*Math.cos(a)+v.z*Math.sin(a),v.y,-v.x*Math.sin(a)+v.z*Math.cos(a));}
        static Vec3 z(Vec3 v,double a){a=Math.toRadians(a);return new Vec3(v.x*Math.cos(a)-v.y*Math.sin(a),v.x*Math.sin(a)+v.y*Math.cos(a),v.z);}}
      class VsPhysics {static Object shipAt(Object level,Object pos){return level;}
        static Vec3 directionToLocal(Object ship,Vec3 world,boolean ignored){return ((Pose)ship).reverseRotation(world,1);}}
    '''
    common='''Vec3 origin=new Vec3(30,50,70);Object worldPosition=new Object();BlockState state=new BlockState();
      Vec3 eoOrigin(){return origin;}BlockState getBlockState(){return state;}
      Vec3 point(Pose transform,double yaw,double pitch){double base=Math.toDegrees(Math.atan2(-state.face.x,state.face.z));
        double[] d=EoGimbalMath.direction(base+yaw,pitch);return origin.add(transform.apply(new Vec3(d[0],d[1],d[2])).scale(900));}
    '''
    wrappers='class PodReach { '+constants+common+'Object level;double yawOffset=0,pitchOffset=35;'+method_be+'}\n'
    wrappers+='class WingReach { '+constants+common+'Pose wingman;'+method_wm+'}\n'
    probe='''public class ReachProbe {
      static int count;static void ok(boolean value,String why){count++;if(!value)throw new AssertionError(why);}
      public static void main(String[] args){
        Direction[] faces={new Direction(0,1),new Direction(1,0),new Direction(0,-1),new Direction(-1,0)};
        Pose[] poses={new Pose(0,0,0),new Pose(60,20,35),new Pose(-145,-42,118),new Pose(180,90,180)};
        for(Direction face:faces)for(Pose pose:poses){
          PodReach pod=new PodReach();pod.state.face=face;pod.level=pose;
          WingReach wing=new WingReach();wing.state.face=face;wing.wingman=pose;
          ok(pod.eoCanAimAt(pod.point(pose,0,0)),"pod center reachable");
          ok(pod.eoCanAimAt(pod.point(pose,155,0)),"pod inclusive max yaw");
          ok(pod.eoCanAimAt(pod.point(pose,-155,0)),"pod inclusive negative yaw");
          ok(!pod.eoCanAimAt(pod.point(pose,155.01,0)),"pod rejects yaw outside range");
          ok(!pod.eoCanAimAt(pod.point(pose,-155.01,0)),"pod rejects negative yaw outside range");
          ok(pod.eoCanAimAt(pod.point(pose,0,-12)),"pod inclusive upward pitch");
          ok(!pod.eoCanAimAt(pod.point(pose,0,-12.01)),"pod rejects excessive upward pitch");
          ok(pod.eoCanAimAt(pod.point(pose,0,90)),"pod nadir reachable");
          ok(pod.eoCanAimAt(pod.point(pose,0,150)),"pod over-top 150 limit reachable");
          ok(!pod.eoCanAimAt(pod.point(pose,0,150.01)),"pod rejects rear-down outside over-top limit");
          ok(!pod.eoCanAimAt(pod.point(pose,180,0)),"pod rejects rear horizon");
          ok(wing.eoCanAimAt(wing.point(pose,0,0)),"wing center reachable");
          ok(wing.eoCanAimAt(wing.point(pose,155,0)),"wing inclusive max yaw");
          ok(!wing.eoCanAimAt(wing.point(pose,155.01,0)),"wing rejects outside yaw");
          ok(wing.eoCanAimAt(wing.point(pose,0,89.5)),"wing inclusive 89.5 pitch");
          ok(!wing.eoCanAimAt(wing.point(pose,0,89.51)),"wing rejects beyond own pitch limit");
          ok(!wing.eoCanAimAt(wing.point(pose,0,90)),"wing has no physical over-top travel");
          ok(wing.eoCanAimAt(wing.point(pose,0,-12)),"wing inclusive upward pitch");
          ok(!wing.eoCanAimAt(wing.point(pose,0,-12.01)),"wing rejects excessive upward pitch");
          ok(!pod.eoCanAimAt(pod.origin)&&!wing.eoCanAimAt(wing.origin),"coincident emitter point is invalid");
          ok(!pod.eoCanAimAt(new Vec3(Double.NaN,0,0))&&!wing.eoCanAimAt(new Vec3(0,Double.POSITIVE_INFINITY,0)),"nonfinite point invalid");
        }
        System.out.println("EO production reachability method assertions: "+count+" passed");
      }}'''
    javac=os.environ.get('RADAR_JAVAC','/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2/bin/javac')
    with tempfile.TemporaryDirectory(prefix='eo-reachability-') as temp:
        work=Path(temp);v=work/'net/minecraft/world/phys/Vec3.java';v.parent.mkdir(parents=True);v.write_text(S['net/minecraft/world/phys/Vec3.java'])
        p=work/'ReachProbe.java';p.write_text(header+wrappers+probe)
        transcript=[]
        for command in ([javac,'-encoding','UTF-8','-d',str(work/'out'),str(v),str(math),str(p)],
                        [str(Path(javac).with_name('java')),'-cp',str(work/'out'),'ReachProbe']):
            run=subprocess.run(command,text=True,capture_output=True);out=run.stdout+run.stderr;print(out,end='');transcript.append(out)
            if run.returncode:
                (HERE/'reachability-output.log').write_text(''.join(transcript));raise SystemExit(run.returncode)
    (HERE/'reachability-output.log').write_text(''.join(transcript))
    (HERE/'reachability-source-sha256.json').write_text(json.dumps({str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in (be,wm,math)},indent=2)+'\n')

if __name__=='__main__':main()
