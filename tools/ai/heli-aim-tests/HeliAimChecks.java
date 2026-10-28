import com.yourname.radaraddon.flight.*;
import com.yourname.radaraddon.guidance.*;
import com.yourname.radaraddon.*;
import net.minecraft.world.phys.Vec3;
public class HeliAimChecks {
 static FlightSample sample(Vec3 p,Vec3 v,Vec3 b,Vec3 d,int tick,double dist,boolean old){
  var profile=MissileFlightProfiles.forClass("missiletansheentity");
  FlightSample s=new FlightSample(); s.px=p.x;s.py=p.y;s.pz=p.z;s.vx=v.x;s.vy=v.y;s.vz=v.z;s.bodyX=b.x;s.bodyY=b.y;s.bodyZ=b.z;
  s.desiredX=d.x;s.desiredY=d.y;s.desiredZ=d.z;s.gameTime=tick;s.aero=true;s.maxAoADeg=20;s.turnScale=1;s.powered=tick<300;s.engineTicks=tick;
  s.thrustPerTick=profile.thrustPerTick();s.boostTicks=profile.boostTicks();s.burnTicks=profile.burnTicks();s.boostThrustMultiplier=profile.boostThrustMultiplier();
  s.maxSpeed=old?Math.max(7,profile.maxSpeed()):profile.maxSpeed();s.minSpeed=profile.minSpeed();s.poweredDrag=profile.poweredDrag();s.coastDrag=profile.coastDrag();
  s.turnEnergyLoss=profile.turnEnergyLoss();s.structG=profile.structG(!old&&dist<=80);s.minControlSpeed=profile.minControlSpeed();s.maxTurnDegPerTick=profile.maxTurnDegPerTick();
  s.maxDiveAngleDeg=profile.maxDiveAngleDeg();s.overshootRad=Math.toRadians(80);s.distAim=dist;s.terminal=!old&&dist<=80;s.dragCoeff=profile.dragCoeff();s.inducedCoeff=profile.inducedCoeff();
  return MissileFlightScale.WORLD_DEFAULT.apply(s);
 }
 static double launchSide;
 static double fly(boolean old,double range,double speed,double height){
  Vec3 origin=new Vec3(0,64+height,0), target=new Vec3(range,65,0),tv=new Vec3(0,0,speed);
  Vec3 p=origin,v=target.subtract(p).normalize().scale(2.8).add(0,0,old?0:launchSide/20.0),b=v.normalize();double min=1e9;
  for(int i=0;i<300;i++){
   // Entity schedule: AbstractArrow moves with last velocity, then applies air drag; trail publishes NEXT velocity.
   Vec3 t=target.add(tv.scale(i/20.0)),q=p.add(v),rel=p.subtract(t),dv=v.subtract(tv.scale(.05));
   double u=Math.max(0,Math.min(1,-rel.dot(dv)/dv.lengthSqr()));min=Math.min(min,rel.add(dv.scale(u)).length());
   if(q.y<64||min<.2)break;
   p=q;v=v.scale(.99F);double dist=p.distanceTo(t.add(tv.scale(.05)));
   if(old&&i<10){v=v.scale(Math.min(1+(Math.pow(7,.1)-1)*2,11.25/v.length()));b=v.normalize();continue;}
   Vec3 aim=old?target:target.add(tv.scale(((i+1)/2*2)/20.0));
   var pn=ProportionalNav.compute(p,v,aim,tv,null,false,null);
   Vec3 d=SeekerGLimit.clamp(pn,v.length(),120).desiredDir();
   if(!old){
    var dir=com.yourname.radaraddon.ai.tac.HeliAgmAim.direction(
     new com.yourname.radaraddon.ai.tac.TacV(p.x,p.y,p.z),new com.yourname.radaraddon.ai.tac.TacV(v.x,v.y,v.z),
     new com.yourname.radaraddon.ai.tac.TacV(aim.x,aim.y,aim.z),new com.yourname.radaraddon.ai.tac.TacV(tv.x,tv.y,tv.z),dist<80?145:120);
    d=new Vec3(dir.x,dir.y,dir.z);
   }
   var sample=sample(p,v,b,d,i,p.distanceTo(aim),old);var w=FlightKernelWork.integrate(sample,1);
   if(w.overshot)break;
   v=new Vec3(w.vx,w.vy,w.vz);b=new Vec3(w.bodyX,w.bodyY,w.bodyZ);
  }return min;
 }

 static int fails,checks;
 static void check(boolean b,String name){checks++;if(!b){fails++;System.out.println("FAIL "+name);}}
 static double percentile(java.util.List<Double> v,double q){java.util.Collections.sort(v);return v.get((int)((v.size()-1)*q));}
 static void stats(String name,java.util.List<Double> v){System.out.printf(java.util.Locale.ROOT,"%s n=%d median=%.3f p90=%.3f max=%.3f%n",name,v.size(),percentile(v,.5),percentile(v,.9),percentile(v,1));}
 static double gunMiss(Vec3 muzzle,Vec3 d,Vec3 target,Vec3 tv){
  Vec3 p=muzzle,v=d.scale(14);double min=1e9;
  // Independent CBC integration, not GaBallistics.cross: continuous relative segment closest approach.
  for(int i=0;i<100;i++){
   Vec3 f=v.scale(-.01).add(0,-.025,0),q=p.add(v).add(f.scale(.5));
   Vec3 rel=p.subtract(target.add(tv.scale(i/20.0))),dv=q.subtract(p).subtract(tv.scale(.05));
   double u=Math.max(0,Math.min(1,-rel.dot(dv)/dv.lengthSqr()));min=Math.min(min,rel.add(dv.scale(u)).length());
   if(q.y<target.y-5)break;p=q;v=v.add(f);
  }return min;
 }
 static double gunLanding(Vec3 p,Vec3 d,Vec3 target,Vec3 tv){
  Vec3 v=d.scale(14);
  for(int i=0;i<100;i++){
   Vec3 f=v.scale(-.01).add(0,-.025,0),q=p.add(v).add(f.scale(.5));
   if(q.y<=target.y&&p.y>target.y){double u=(p.y-target.y)/(p.y-q.y);Vec3 at=p.add(q.subtract(p).scale(u)),t=target.add(tv.scale((i+u)/20.0));return Math.hypot(at.x-t.x,at.z-t.z);}
   p=q;v=v.add(f);
  }return 1e6;
 }
 public static void main(String[] args){
  boolean baseline=args.length>0;
  var oldGun=new java.util.ArrayList<Double>();var newGun=new java.util.ArrayList<Double>();
  var oldLanding=new java.util.ArrayList<Double>();var newLanding=new java.util.ArrayList<Double>();
  var oldAgm=new java.util.ArrayList<Double>();var newAgm=new java.util.ArrayList<Double>();
  for(double r:new double[]{150,300,450,600})for(double h:new double[]{40,80})for(double speed:new double[]{0,5,15,25})for(double error:new double[]{-2,0,2}){
   var from=new com.yourname.radaraddon.ai.tac.TacV(0,h+65,0);var at=new com.yourname.radaraddon.ai.tac.TacV(r,65,0);var tv=new com.yourname.radaraddon.ai.tac.TacV(0,0,speed);
   var lead=com.yourname.radaraddon.ai.tac.TacPlanner.gunLead(from,at,tv).sub(from).unit();
   double pitch=Math.atan2(lead.y,Math.hypot(lead.x,lead.z))+Math.toRadians(error),yaw=Math.atan2(lead.x,lead.z);
   Vec3 nose=new Vec3(Math.sin(yaw)*Math.cos(pitch),Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch));
   Vec3 muzzle=new Vec3(from.x,from.y,from.z).add(nose.scale(12.5)); // controlled hull: half=10, muzzle offset=2.5
   var solve=com.yourname.radaraddon.ai.tac.GaBallistics.solve(2,new com.yourname.radaraddon.ai.tac.TacV(muzzle.x,muzzle.y,muzzle.z),null,at,tv,null);
   check(solve!=null,"reachable cannon");if(solve==null)continue;
   Vec3 corrected=new Vec3(solve.x,solve.y,solve.z),t=new Vec3(at.x,at.y,at.z),vt=new Vec3(tv.x,tv.y,tv.z);
   oldLanding.add(gunLanding(muzzle,nose,t,vt));newLanding.add(gunLanding(muzzle,baseline?nose:corrected,t,vt));
   oldGun.add(gunMiss(muzzle,nose,t,vt));newGun.add(gunMiss(muzzle,baseline?nose:corrected,t,vt));
  }
  for(double r:new double[]{700,800,900})for(double v:new double[]{0,5,15,25})for(double h:new double[]{20,40,80}){oldAgm.add(fly(true,r,v,h));newAgm.add(fly(baseline,r,v,h));}
  var movingLauncher=new java.util.ArrayList<Double>();
  for(double carrier:new double[]{-20,20})for(double range:new double[]{700,900})for(double speed:new double[]{0,25})for(double height:new double[]{40,80}){launchSide=carrier;movingLauncher.add(fly(false,range,speed,height));}
  launchSide=0;stats("AGM inherited lateral velocity",movingLauncher);check(percentile(movingLauncher,1)<1,"moving launcher max < 1 block");
  stats("gun old",oldGun);stats("gun corrected (before cone)",newGun);stats("gun aim-plane old",oldLanding);stats("gun aim-plane corrected",newLanding);stats("AGM fixed-point branch",oldAgm);stats("AGM observed+incidence",newAgm);
  check(percentile(newLanding,.9)<1,"cannon aim-plane p90 < 1 block");
  check(percentile(newGun,.9)<.25,"cannon p90 < .25 blocks");check(percentile(newAgm,1)<1,"AGM max < 1 block");
  var g=com.yourname.radaraddon.ai.tac.HeliAgmGuidance.observedVelocity(new Vec3(0,65,0),10,new Vec3(0,65,.5),12,Vec3.ZERO);
  check(Math.abs(g.z-5)<1e-8,"observed player velocity m/s");
  check(com.yourname.radaraddon.ai.tac.HeliAgmGuidance.observedVelocity(Vec3.ZERO,1,new Vec3(28000000,0,0),2,g).length()==0,"teleport estimate reset");
  check(com.yourname.radaraddon.ai.tac.HeliAgmGuidance.observedVelocity(Vec3.ZERO,1,Vec3.ZERO,30,g).length()==0,"stale estimate reset");
  check(com.yourname.radaraddon.ai.tac.HeliAgmGuidance.observedVelocity(Vec3.ZERO,1,Vec3.ZERO,1,g).equals(g),"same tick retains launch estimate");
  check(com.yourname.radaraddon.ai.tac.HeliAgmAim.direction(null,null,null,null,120)==null,"bad command rejected");
  // Kernel's g/v radius, not guessed real-life G: world preset increases radius by 6.25.
  System.out.printf("rocket-profile radius at cap: neutral %.1f, speed x2.5 %.1f blocks%n",90.*90/120,225.*225/120);
  System.out.println("math "+checks+" checks, "+fails+" failed");if(fails>0)System.exit(1);
 }
}
