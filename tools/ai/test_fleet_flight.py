"""Production fleet profiles/course + production aero kernel; no Minecraft runtime claim."""
import ast, os, shutil, subprocess, tempfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java/com/yourname/radaraddon'
tree=ast.parse((ROOT/'tools/ai/probe_flight_kernel.py').read_text(encoding='utf-8'))
names=next(ast.literal_eval(n.value) for n in ast.walk(tree) if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='names' for t in n.targets))
names += ['MissileFlightProfile.java','fleet/FleetRound.java','fleet/FleetRackKinds.java','fleet/S25OPhysics.java','fleet/FleetLaunchCourse.java','fleet/FleetAimCommand.java','fleet/SpikeAttackPath.java','guidance/SurfacePass.java','guidance/SurfacePassSnap.java','fleet/FleetTerrainCourse.java','fleet/FleetTerrainSampler.java','fleet/FleetTerrainResult.java','guidance/ProportionalNav.java','guidance/ProportionalNavCmd.java']
STUBS={
 "com/yourname/radaraddon/fleet/Kh38Mount.java":"package com.yourname.radaraddon.fleet;public class Kh38Mount{public static final double HALF_LENGTH=2.1;}",
 'org/jetbrains/annotations/Nullable.java':'package org.jetbrains.annotations; public @interface Nullable {}',
 'net/minecraft/world/phys/Vec3.java':'package net.minecraft.world.phys; public class Vec3 {\n public final double x,y,z;public static final Vec3 ZERO=new Vec3(0,0,0);\n public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}\n public Vec3 add(double x,double y,double z){return new Vec3(this.x+x,this.y+y,this.z+z);} public Vec3 add(Vec3 v){return new Vec3(x+v.x,y+v.y,z+v.z);} public Vec3 subtract(Vec3 v){return new Vec3(x-v.x,y-v.y,z-v.z);}\n public Vec3 scale(double t){return new Vec3(x*t,y*t,z*t);}public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;}\n public double lengthSqr(){return dot(this);}public double length(){return Math.sqrt(lengthSqr());}\n public Vec3 normalize(){return length()<1e-12?ZERO:scale(1/length());}public double distanceTo(Vec3 v){return subtract(v).length();}\n public Vec3 cross(Vec3 v){return new Vec3(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x);}\n}',
 'net/minecraft/world/entity/Entity.java':'package net.minecraft.world.entity; public class Entity {}',
 'com/yourname/radaraddon/fleet/FleetCruisemissileEntity.java':'package com.yourname.radaraddon.fleet; public class FleetCruisemissileEntity extends net.minecraft.world.entity.Entity { public FleetRound round(){return FleetRound.HARPOON;} }',
 'com/yourname/radaraddon/fleet/S25RocketEntity.java':'package com.yourname.radaraddon.fleet; public class S25RocketEntity extends net.minecraft.world.entity.Entity {}',
 'com/yourname/radaraddon/fleet/SpikeTvguidedEntity.java':'package com.yourname.radaraddon.fleet; public class SpikeTvguidedEntity extends net.minecraft.world.entity.Entity {}',
 'com/yourname/radaraddon/deadlystrike/FoxGuideLog.java':'package com.yourname.radaraddon.deadlystrike; public final class FoxGuideLog {public static void emit(String h,String l,String m,String d){}}',
 'com/yourname/radaraddon/guidance/SeekerGLimit.java':'package com.yourname.radaraddon.guidance; public final class SeekerGLimit {public static final double AI_G_MUL=0.92;}',
 'com/yourname/radaraddon/munitions/TaovHeBlast.java':'package com.yourname.radaraddon.munitions; public class TaovHeBlast {public static final float AGM1_POWER=12;}',
}
HARNESS=r'''package com.yourname.radaraddon.flight;
import com.yourname.radaraddon.fleet.*;
public class FleetFlightProbe {
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 static void run(FleetRound round,boolean vertical,int heading,double height){
  var p=round.profile();FlightSample s=new FlightSample();
  double dx=Math.sin(heading*Math.PI/2),dz=Math.cos(heading*Math.PI/2),pitch=round==FleetRound.TERMIT?Math.toRadians(11.5):0;
  double ax=vertical?0:dx*Math.cos(pitch),ay=vertical?1:Math.sin(pitch),az=vertical?0:dz*Math.cos(pitch);
  s.vx=ax*1.17;s.vy=ay*1.17;s.vz=az*1.17;s.bodyX=ax;s.bodyY=ay;s.bodyZ=az;s.py=height;
  s.aero=true;s.powered=true;s.gravity=false;s.maxAoADeg=20;s.overshootRad=Math.PI;s.turnScale=1;s.distAim=1e9;
  s.maxTurnDegPerTick=p.maxTurnDegPerTick();s.thrustPerTick=p.thrustPerTick();s.maxSpeed=p.maxSpeed();s.minSpeed=p.minSpeed();s.maxDiveAngleDeg=p.maxDiveAngleDeg();
  s.boostTicks=p.boostTicks();s.burnTicks=p.burnTicks();s.boostThrustMultiplier=p.boostThrustMultiplier();s.poweredDrag=p.poweredDrag();s.coastDrag=p.coastDrag();s.turnEnergyLoss=p.turnEnergyLoss();s.structG=p.structGMid();s.minControlSpeed=p.minControlSpeed();s.dragCoeff=p.dragCoeff();s.inducedCoeff=p.inducedCoeff();
  double minY=height,finalSpeed=0;
  for(int tick=0;tick<240;tick++){
   s.engineTicks=tick;s.gameTime=tick;
   // AbstractArrow's air drag precedes the authoritative flight step.
   s.vx*=.99;s.vy*=.99;s.vz*=.99;
   double[] want=FleetLaunchCourse.direction(tick,false,ax,ay,az,dx,0,dz,s.vy);
   if(vertical)want=FleetLaunchCourse.departure(tick,ax,ay,az,want[0],want[1],want[2]);
   s.desiredX=want[0];s.desiredY=want[1];s.desiredZ=want[2];
   FlightWrite w=FlightKernelWork.integrate(s,1);
   check(Double.isFinite(w.vx+w.vy+w.vz),round+" finite");
   s.vx=w.vx;s.vy=w.vy;s.vz=w.vz;s.bodyX=w.bodyX;s.bodyY=w.bodyY;s.bodyZ=w.bodyZ;
   s.px+=w.vx;s.py+=w.vy;s.pz+=w.vz;minY=Math.min(minY,s.py);
   finalSpeed=Math.sqrt(w.vx*w.vx+w.vy*w.vy+w.vz*w.vz);
   check(finalSpeed<=p.maxSpeed()+1e-6,round+" speed cap");
   if(vertical&&tick<14)check(w.vy>0,round+" clear tube");
  }
  check(minY>height-1,round+" falls below launch plane: "+minY);
  check(finalSpeed>1.2,round+" sustain speed "+finalSpeed);
  check(s.vx*dx+s.vz*dz>1,round+" forward course");
  System.out.printf("%s %s h=%.0f dir=%d minimumDeltaY=%.3f finalSpeed=%.3f%n",round,vertical?"VLS":"rack",height,heading,minY-height,finalSpeed);
 }

 static void radar(FleetRound round,boolean vertical,int heading,double distance,double lateral,double heightDelta,boolean hill,double moving,int period){
  double height=82;
  var p=round.profile();FlightSample s=new FlightSample();
  double dx=Math.sin(heading*Math.PI/2),dz=Math.cos(heading*Math.PI/2),pitch=round==FleetRound.TERMIT?Math.toRadians(11.5):0;
  double ax=vertical?0:dx*Math.cos(pitch),ay=vertical?1:Math.sin(pitch),az=vertical?0:dz*Math.cos(pitch);
  s.vx=ax*1.17;s.vy=ay*1.17;s.vz=az*1.17;s.bodyX=ax;s.bodyY=ay;s.bodyZ=az;s.py=height;
  s.aero=true;s.powered=true;s.gravity=false;s.maxAoADeg=20;s.overshootRad=Math.PI;s.turnScale=1;s.distAim=1e9;
  s.maxTurnDegPerTick=p.maxTurnDegPerTick();s.thrustPerTick=p.thrustPerTick();s.maxSpeed=p.maxSpeed();s.minSpeed=p.minSpeed();s.maxDiveAngleDeg=p.maxDiveAngleDeg();
  s.boostTicks=p.boostTicks();s.burnTicks=p.burnTicks();s.boostThrustMultiplier=p.boostThrustMultiplier();s.poweredDrag=p.poweredDrag();s.coastDrag=p.coastDrag();s.turnEnergyLoss=p.turnEnergyLoss();s.structG=p.structGMid();s.minControlSpeed=p.minControlSpeed();s.dragCoeff=p.dragCoeff();s.inducedCoeff=p.inducedCoeff();

  double tx=dx*distance+dz*lateral,ty=height+heightDelta,tz=dz*distance-dx*lateral;
  double closest=1e9; boolean acquired=false; int hit=-1;double terrainSlope=Double.NEGATIVE_INFINITY;double[] lastCommand=null;double top=round==FleetRound.SPIKE?SpikeAttackPath.height(Math.hypot(distance,lateral),false):0,maxY=height;
  FleetTerrainSampler ground=(x,z)->(int)(64+(hill?40*Math.max(0,1-Math.abs(x*dx+z*dz-160)/60):0));
  var pass=new com.yourname.radaraddon.guidance.SurfacePassSnap();
  // Slower authored profiles need travel time beyond the former fixed 30 s.
  int travelTicks=Math.max(600,(int)Math.ceil(Math.hypot(distance,lateral)/(p.maxSpeed()*.6))+200);
  for(int tick=0;tick<travelTicks;tick++){
   s.engineTicks=tick;s.gameTime=tick;s.powered=tick<p.burnTicks();
   s.vx*=.99;s.vy*=.99;s.vz*=.99;
   double lx=tx-s.px,ly=ty-s.py,lz=tz-s.pz;
   double dist=Math.sqrt(lx*lx+ly*ly+lz*lz),speed=Math.sqrt(s.vx*s.vx+s.vy*s.vy+s.vz*s.vz);
   boolean terminal=dist<120;s.structG=terminal?p.structGTerminal():p.structGMid();
   double g=s.structG*Math.min(1,Math.max(.58,1-Math.max(0,s.py-63)/2300)*Math.pow(speed/p.minControlSpeed(),2));
   double rear=Math.acos(Math.max(-1,Math.min(1,(lx*s.vx+ly*s.vy+lz*s.vz)/(dist*speed))));
   com.yourname.radaraddon.guidance.SurfacePass.advance(pass,tick,tick,!acquired&&tick<140,true,1,dist,rear,speed,g);
   if(pass.phase==com.yourname.radaraddon.guidance.SurfacePassSnap.MISSED)break;
   acquired |= FleetAimCommand.acquired(lx,ly,lz,s.vx,s.vy,s.vz);
   if(!acquired&&tick>=140)break;
   var target=new net.minecraft.world.phys.Vec3(tx,ty,tz);
   var predicted=InterceptProbe.computeInterceptPoint(new net.minecraft.world.phys.Vec3(s.px,s.py,s.pz),Math.max(15,speed*20),target,new net.minecraft.world.phys.Vec3(dz*moving,0,-dx*moving));
   double cx=predicted.x-s.px,cy=predicted.y-s.py+SpikeAttackPath.offset(top,Math.hypot(predicted.x-s.px,predicted.z-s.pz),false),cz=predicted.z-s.pz;
   if(tick%4==0)terrainSlope=FleetTerrainCourse.scan(s.px,s.py,s.pz,cx,cz,Math.hypot(lx,lz),speed,ground).slope();
   if(Math.hypot(lx,lz)>24)cy=Math.max(cy,Math.hypot(cx,cz)*terrainSlope);
   double[] want=FleetAimCommand.direction(cx,cy,cz,g);
   if(lastCommand==null||tick<10||dist<=80||tick%period==0)lastCommand=want;
   want=lastCommand;
   if(vertical)want=FleetLaunchCourse.departure(tick,ax,ay,az,want[0],want[1],want[2]);
   s.desiredX=want[0];s.desiredY=want[1];s.desiredZ=want[2];s.distAim=dist;
   FlightWrite w=FlightKernelWork.integrate(s,1);
   double u=Math.max(0,Math.min(1,(lx*w.vx+ly*w.vy+lz*w.vz)/(w.vx*w.vx+w.vy*w.vy+w.vz*w.vz)));
   closest=Math.min(closest,Math.sqrt(Math.pow(lx-u*w.vx,2)+Math.pow(ly-u*w.vy,2)+Math.pow(lz-u*w.vz,2)));
   s.vx=w.vx;s.vy=w.vy;s.vz=w.vz;s.bodyX=w.bodyX;s.bodyY=w.bodyY;s.bodyZ=w.bodyZ;
   s.px+=w.vx;s.py+=w.vy;s.pz+=w.vz;
   check(s.py>ground.height(s.px,s.pz)+.5,round+" terrain collision at "+s.py+" range "+distance+" hill "+hill);
   tx+=dz*moving/20;tz-=dx*moving/20;
   maxY=Math.max(maxY,s.py);
   if(closest<(round==FleetRound.SPIKE?2:3)){hit=tick;break;}
  }
  if(top>0){check(maxY>=height+25,"early top attack climb");check(s.vy<-.25,"terminal downward attack");}
  check(hit>=0,round+" radar "+(vertical?"VLS":"rack")+" range="+distance+" lateral="+lateral+" dy="+heightDelta+" miss="+closest+" pass="+pass.phase);
 }
 public static void main(String[] args){
  for(int period:new int[]{1,3,4})for(FleetRound r:FleetRound.values())if(r!=FleetRound.MK62&&!r.unguided()&&!r.antiMissile())for(int d=0;d<4;d++)for(double range:new double[]{200,500,1000})for(double side:new double[]{0,80,-80})for(double dy:new double[]{-2,10,50})radar(r,(r==FleetRound.ONIKS||r==FleetRound.ESSM||r==FleetRound.SM6),d,range,side,dy,false,0,period);
  for(int period:new int[]{1,3,4})for(FleetRound r:FleetRound.values())if(r!=FleetRound.MK62&&!r.unguided()&&!r.antiMissile())for(int d=0;d<4;d++)for(double movement:new double[]{-8,0,8})radar(r,(r==FleetRound.ONIKS||r==FleetRound.ESSM||r==FleetRound.SM6),d,600,0,0,true,movement,period);
  var unknown=FleetTerrainCourse.scan(0,82,0,0,1,500,5,(x,z)->Integer.MIN_VALUE);
  check(unknown.unknown()&&unknown.slope()>=.25&&unknown.samples()<=147,"bounded unknown terrain cannot become clear");
  var terminal=FleetTerrainCourse.scan(0,82,0,0,1,20,5,(x,z)->100);
  check(terminal.samples()==0,"do not climb away from target surface in final 24 blocks");
  var missed=new com.yourname.radaraddon.guidance.SurfacePassSnap();missed.phase=2;missed.targetId=1;
  com.yourname.radaraddon.guidance.SurfacePass.advance(missed,100,100,true,true,1,20,0,2,85);
  check(missed.phase==2,"acquisition cannot revive missed target");
  var pn=com.yourname.radaraddon.guidance.ProportionalNav.compute(new net.minecraft.world.phys.Vec3(0,86,0),new net.minecraft.world.phys.Vec3(0,2,0),new net.minecraft.world.phys.Vec3(43,83,200),net.minecraft.world.phys.Vec3.ZERO,null,false,new net.minecraft.world.phys.Vec3(43,83,200));
  check(pn.desiredDir().y==1,"counterexample: old PN keeps VLS pointing up");
  System.out.println("PASS all-round hill/moving-target approaches + unknown/terminal/missed safeguards + old PN counterexample");
  System.out.println("PASS all-guided-round radar target approaches with production command, pass gate and aero kernel (SPIKE 2 / other 3 block swept tolerance)");
  for(FleetRound r:FleetRound.values())if(r!=FleetRound.MK62&&!r.unguided()&&!r.antiMissile())for(int d=0;d<4;d++)for(double h:new double[]{64,256})run(r,(r==FleetRound.ONIKS||r==FleetRound.ESSM||r==FleetRound.SM6),d,h);
  for(int i=0;i<14;i++){double[] v=FleetLaunchCourse.departure(i,0,1,0,0,-1,0);check(v[1]==1,"early target must not pitch into launcher");}
  double[] late=FleetLaunchCourse.departure(54,0,1,0,0,-1,0);check(late[1]==-1,"target controls after departure");
  System.out.println("PASS all-round fleet powered flights + targeted departure gate");
 }
}
'''

def main():
 javac=shutil.which('javac');java=shutil.which('java')
 with tempfile.TemporaryDirectory(prefix='fleet-flight-') as tmp:
  dest=Path(tmp);files=[SRC/n for n in names]
  for name,text in STUBS.items():
   f=dest/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text,encoding='utf-8');files.append(f)
  # Compile the exact production intercept method, extracted without reimplementing its math.
  mgs=(SRC/'MissileGuidanceSystem.java').read_text(encoding='utf-8')
  start=mgs.index('    public static Vec3 computeInterceptPoint(');end=mgs.index('    private static boolean isBreadModMissile',start)
  intercept=dest/'InterceptProbe.java';intercept.write_text('package com.yourname.radaraddon.flight; import net.minecraft.world.phys.Vec3; public class InterceptProbe { private static final double LEAD_MAX_SECONDS=8.0;'+mgs[start:end]+'}',encoding='utf-8');files.append(intercept)
  harness=dest/'FleetFlightProbe.java';harness.write_text(HARNESS,encoding='utf-8');files.append(harness)
  subprocess.run([javac,'-encoding','UTF-8','-d',tmp,*map(str,files)],check=True)
  subprocess.run([java,'-cp',tmp,'com.yourname.radaraddon.flight.FleetFlightProbe'],check=True)
if __name__=='__main__':main()

