"""CA-1 ruled-out hypothesis: "the campaign AA fuze (MF-1) misses a fast jet, so the round flies through with no burst".

The ship branch of CampaignCombat.step (integrate @ 67ccaae2) clips the round's world segment against the hull frozen at its
current pose and looks for the hull at two points (the first one inside the 6-block shell round the world AABB, and the
segment end). This probe replays those lines (a replica: CampaignCombat cannot compile outside Forge) against a voxel jet
(fuselage 12x2x2 + wing 3x1x13) at 4/8/12 blocks per tick, rounds at 6.5 and 10 blocks per tick, head-on / crossing / tail /
oblique / climbing, 0-4 block offsets, ten sub-tick phases, VS pose read before or after the hull's move this tick.
Result 2026-10-28: every pass within 4 blocks of the hull bursts, on the plating. The fuze is not why AA rounds did no damage.
Run: python tools/ai/probe_campaign_aa_fuze.py
"""
from pathlib import Path
import shutil
import subprocess
import tempfile

SOURCES = {
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;
public class Vec3 { public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 o){return new Vec3(x+o.x,y+o.y,z+o.z);} public Vec3 subtract(Vec3 o){return new Vec3(x-o.x,y-o.y,z-o.z);}
 public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);} public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());}
 public double distanceTo(Vec3 o){return subtract(o).length();} public Vec3 normalize(){double l=length();return l<1e-4?new Vec3(0,0,0):scale(1/l);} }""",
    "net/minecraft/world/phys/AABB.java": """package net.minecraft.world.phys;
public class AABB { public final double minX,minY,minZ,maxX,maxY,maxZ;
 public AABB(double a,double b,double c,double d,double e,double f){minX=a;minY=b;minZ=c;maxX=d;maxY=e;maxZ=f;} }""",
    "probe/Jet.java": """package probe;
import net.minecraft.world.phys.*;
/** Voxel jet in its own frame (centre at the origin): fuselage 12x2x2 along x, wing 3 (x) by 13 (z) by 1. */
public final class Jet {
 public Vec3 at; public final Vec3 vel; public Jet(Vec3 at,Vec3 vel){this.at=at;this.vel=vel;}
 static boolean solid(int x,int y,int z){ if(x>=-6&&x<6&&y>=-1&&y<1&&z>=-1&&z<1)return true; return x>=-2&&x<1&&y==-1&&z>=-6&&z<7; }
 public AABB box(){return new AABB(at.x-6,at.y-1,at.z-6,at.x+6,at.y+1,at.z+7);}
 boolean in(Vec3 p){Vec3 l=p.subtract(at);return solid((int)Math.floor(l.x),(int)Math.floor(l.y),(int)Math.floor(l.z));}
 /** ShipAimContact.raycast: first solid point on a->b at this pose. */
 public Vec3 raycast(Vec3 a,Vec3 b){int n=Math.max(1,(int)Math.ceil(a.distanceTo(b)/0.02));
  for(int i=0;i<=n;i++){Vec3 p=a.add(b.subtract(a).scale(i/(double)n));if(in(p))return p;}return null;}
 /** ShipHullRange.contactToward: first solid point on p -> centre within reach. */
 public Vec3 toward(Vec3 p,double reach){Vec3 d=at.subtract(p);double len=d.length();if(len<1e-6)return p;return raycast(p,len>reach?p.add(d.scale(reach/len)):at);}
 public double hullDistance(Vec3 p){double best=1e9;for(int x=-6;x<7;x++)for(int y=-1;y<1;y++)for(int z=-6;z<7;z++)if(solid(x,y,z)){
  double cx=Math.max(x,Math.min(p.x-at.x,x+1)),cy=Math.max(y,Math.min(p.y-at.y,y+1)),cz=Math.max(z,Math.min(p.z-at.z,z+1));
  best=Math.min(best,new Vec3(cx,cy,cz).distanceTo(p.subtract(at)));}return best;}
}""",
    "probe/Mf1Fuze.java": """package probe;
import net.minecraft.world.phys.*;
/** Replica of CampaignCombat.step's ship branch (segmentToBox, MF-1 lines 149-162 @ 67ccaae2), level calls -> the jet. */
public final class Mf1Fuze {
 static double segmentToBox(Vec3 from,Vec3 to,AABB box,double fuse){int n=Math.max(2,(int)Math.ceil(from.distanceTo(to)/2));
  for(int i=0;i<=n;i++){double t=i/(double)n;Vec3 q=from.add(to.subtract(from).scale(t));
   double dx=Math.max(Math.max(box.minX-q.x,0),q.x-box.maxX),dy=Math.max(Math.max(box.minY-q.y,0),q.y-box.maxY),dz=Math.max(Math.max(box.minZ-q.z,0),q.z-box.maxZ);
   if(dx*dx+dy*dy+dz*dz<=fuse*fuse)return t;}return -1;}
 public static Vec3 burst(Vec3 pos,Vec3 next,Jet jet,double fuse){
  double tHit=segmentToBox(pos,next,jet.box(),fuse);if(tHit<0)return null;
  Vec3 hullAt=jet.raycast(pos,next);
  for(double tq:new double[]{tHit,1}){if(hullAt!=null)break;hullAt=jet.toward(pos.add(next.subtract(pos).scale(tq)),fuse);}
  if(hullAt==null)return null;Vec3 back=pos.subtract(hullAt);return back.lengthSqr()>1e-6?hullAt.add(back.normalize().scale(.5)):hullAt;}
}""",
    "probe/FuzeProbe.java": """package probe;
import net.minecraft.world.phys.*;
public final class FuzeProbe {
 static final double FUSE=6;
 /** {burst tick or -1, burst distance to the hull, closest approach to the hull}. */
 static double[] pass(double jetSpeed,double roundSpeed,boolean poseAfter,Vec3 dir,double offY,double offZ,double phase){
  Jet jet=new Jet(new Vec3(0,100,0),new Vec3(jetSpeed,0,0));double tc=20.3+phase;Vec3 w=dir.normalize().scale(roundSpeed);
  Vec3 m=jet.at.add(jet.vel.scale(tc)).add(new Vec3(0,offY,offZ)).subtract(w.scale(tc));double closest=1e9;
  for(int k=0;k<40;k++){Vec3 next=m.add(w);
   for(int i=0;i<=50;i++){double f=i/50.0;closest=Math.min(closest,new Jet(jet.at.add(jet.vel.scale(f)),jet.vel).hullDistance(m.add(w.scale(f))));}
   Jet pose=poseAfter?new Jet(jet.at.add(jet.vel),jet.vel):jet;Vec3 b=Mf1Fuze.burst(m,next,pose,FUSE);
   if(b!=null)return new double[]{k,pose.hullDistance(b),closest};
   m=next;jet.at=jet.at.add(jet.vel);}
  return new double[]{-1,-1,closest};}
 public static void main(String[] a){
  Vec3[] dirs={new Vec3(-1,0,0),new Vec3(0,0,1),new Vec3(1,0,0),new Vec3(-1,0,1),new Vec3(-1,.3,0)};
  int near=0,missed=0,through=0;double worst=0;
  for(double[] sp:new double[][]{{4,6.5},{8,6.5},{12,6.5},{8,10}})for(int pa=0;pa<2;pa++)for(Vec3 d:dirs)
   for(double off=0;off<=4.01;off+=0.5)for(int ph=0;ph<10;ph++){double[] r=pass(sp[0],sp[1],pa==1,d,off*.4,off,ph/10.0);
    if(r[2]>4)continue;near++;if(r[2]<1e-6)through++;if(r[0]<0)missed++;else worst=Math.max(worst,r[1]);}
  System.out.printf("MF-1 fuze vs a moving jet: %d passes within 4 blocks (%d through the hull), %d without a burst, bursts at most %.2f blocks off the hull%n",near,through,missed,worst);
  if(near<1000||through<100||missed!=0||worst>1.0)throw new AssertionError("MF-1 fuze geometry changed: re-check CA-1");
 }
}""",
}

with tempfile.TemporaryDirectory() as t:
    t = Path(t)
    for rel, body in SOURCES.items():
        (t / "src" / rel).parent.mkdir(parents=True, exist_ok=True)
        (t / "src" / rel).write_text(body, encoding="utf-8")
    javac, java = shutil.which("javac"), shutil.which("java")
    r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(t / "out")] + [str(p) for p in (t / "src").rglob("*.java")],
                       capture_output=True, text=True)
    assert r.returncode == 0, r.stderr
    r = subprocess.run([java, "-cp", str(t / "out"), "probe.FuzeProbe"], capture_output=True, text=True, timeout=600)
    print(r.stdout, end="")
    assert r.returncode == 0, r.stderr
    print("PASS probe_campaign_aa_fuze (fuze not the cause)")
