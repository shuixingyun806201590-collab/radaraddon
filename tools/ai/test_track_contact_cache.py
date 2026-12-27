"""Exercise real contact memoization and pre-dust tick conditions with a moving transform."""
import subprocess
import tempfile
from pathlib import Path

root = Path(__file__).resolve().parents[2] / 'src/main/java/com/yourname/radaraddon'
vehicle = root / 'vehicle/wheel'
state = (root / 'client/TrackFxState.java').read_text('utf8')
be = (vehicle / 'TrackBlockEntity.java').read_text('utf8')
wheel = (vehicle / 'WheelVec.java').read_text('utf8')
fx = (root / 'client/TrackEffects.java').read_text('utf8')


def standalone(s):
    return '\n'.join(line for line in s.splitlines()
                     if not line.startswith(('package ', 'import '))).replace('public final class', 'final class')


source = standalone(wheel) + '\n' + standalone(state) + """
class Vector3d { double x,y,z; }
class Vec3 {
 final double x,y,z;
 Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 double distanceToSqr(double a,double b,double c){return (x-a)*(x-a)+(y-b)*(y-b)+(z-c)*(z-c);}
}
record BlockPos(int x,int y,int z) {
 BlockPos immutable(){return this;}
}
record Direction(int dx,int dz) {
 int getStepX(){return dx;}
 int getStepZ(){return dz;}
}
record BlockState(Direction facing,boolean right) {
 Direction getValue(int k){return facing;}
}
class TrackBlock {static final int FACING=0;}
class TrackPose { static double dropM(int n){return n/16.0;} }
class TrackBlockEntity {
 double hydroShown,dispComp;
 int drop,anchors;
 static final class Kind{double travel=.45,radius=.35;}
 final Kind kind=new Kind();
 BlockPos worldPosition=new BlockPos(123,66,77);
 BlockState state=new BlockState(new Direction(0,1),true);
 BlockState getBlockState(){return state;}
 int activeDrop(){return drop;}
 boolean grounded(){return true;}
 boolean isLeader(){return true;}
 double beltSpeed(){return 0;}
 WheelVec anchorShip(Kind k,WheelVec f){
  anchors++;
  return new WheelVec(worldPosition.x()+(state.right()?.8:.2),worldPosition.y()+.6,worldPosition.z()+.5);
 }
""" + be[be.index('private BlockState contactState;'):be.index('public boolean grounded()')] + """
}
class VsPhysics {
 static double x;
 static boolean valid=true;
 static boolean renderPointToWorld(Object ship,Vec3 c,Vector3d out) {
  if(!valid)return false;
  out.x=c.x+x;out.y=c.y;out.z=c.z;return true;
 }
}
class ContactCheck {
 static final double NEAR=72, SEG=.5;
 static final java.util.WeakHashMap<TrackBlockEntity,TrackFxState> STATES=new java.util.WeakHashMap<>();
 static final Object ship=new Object();
 static final ContactCheck mc=new ContactCheck(),player=mc;
 static final Vec3 pos=new Vec3(123,66,77);
 Vec3 position(){return pos;}
 static int emitted;
 static void tick(TrackBlockEntity be){
""" + fx[fx.index('TrackFxState st = STATES.get(be)'):fx.index('Direction f = be.getBlockState()')] + """
  emitted++;
 }
 public static void main(String[] args) {
  TrackBlockEntity be=new TrackBlockEntity(); tick(be);
  TrackFxState st=STATES.get(be); st.hasMark=true;st.markX=st.lastX;st.markZ=st.lastZ;
  WheelVec first=be.contactShip(); Vec3 local=st.localContact(first);
  for(int i=0;i<10000;i++) {
   tick(be);
   if(first!=be.contactShip() || local!=st.localContact(first))throw new AssertionError("cache");
  }
  if(be.anchors!=1 || emitted!=1)throw new AssertionError("stationary");
  VsPhysics.x=.5;
  tick(be);
  if(st.lastX!=first.x+.5 || emitted!=2)throw new AssertionError("moving hull");
  VsPhysics.valid=false;VsPhysics.x=8; tick(be);
  if(st.lastX!=first.x+.5)throw new AssertionError("failed conversion");
  VsPhysics.valid=true; tick(be);
  if(st.hasMark || emitted!=2)throw new AssertionError("teleport");
  VsPhysics.x=100;tick(be);
  if(st.hasLast)throw new AssertionError("outside range");
  for(int i=0;i<900;i++){
   be.drop=i%16;be.hydroShown=i%5*.01;be.dispComp=i%3*.02;
   be.worldPosition=new BlockPos(i/7,66,i/4);
   if(i%13==0)be.state=new BlockState(be.state.facing(),!be.state.right());
   var c=st.localContact(be.contactShip());
   if(c.x!=i/7+(be.state.right()?.8:.2) || c.y!=66.6-(.45-be.dispComp)-.35-be.hydroShown-be.drop/16.0 || c.z!=i/4+.5)
    throw new AssertionError("stale point "+i);
  }
  System.out.println("PASS 10000 stable, 900 changed, moving hull, invalid transform, teleport and range");
 }
}
"""
with tempfile.TemporaryDirectory() as directory:
    java = Path(directory) / 'ContactCheck.java'
    java.write_text(source, encoding='utf8')
    subprocess.run(['javac', '-encoding', 'UTF-8', str(java)], check=True)
    subprocess.run(['java', '-cp', directory, 'ContactCheck'], check=True)
