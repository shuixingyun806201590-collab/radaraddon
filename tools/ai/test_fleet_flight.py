"""Production fleet profiles/course + production aero kernel; no Minecraft runtime claim."""
import ast, os, shutil, subprocess, tempfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java/com/yourname/radaraddon'
tree=ast.parse((ROOT/'tools/ai/probe_flight_kernel.py').read_text(encoding='utf-8'))
names=next(ast.literal_eval(n.value) for n in ast.walk(tree) if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='names' for t in n.targets))
names += ['MissileFlightProfile.java','fleet/FleetRound.java','fleet/FleetLaunchCourse.java']
STUBS={
 'net/minecraft/world/entity/Entity.java':'package net.minecraft.world.entity; public class Entity {}',
 'com/yourname/radaraddon/fleet/FleetCruisemissileEntity.java':'package com.yourname.radaraddon.fleet; public class FleetCruisemissileEntity extends net.minecraft.world.entity.Entity { public FleetRound round(){return FleetRound.HARPOON;} }',
 'com/yourname/radaraddon/fleet/SpikeTvguidedEntity.java':'package com.yourname.radaraddon.fleet; public class SpikeTvguidedEntity extends net.minecraft.world.entity.Entity {}',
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
 public static void main(String[] args){
  for(FleetRound r:FleetRound.values())for(int d=0;d<4;d++)for(double h:new double[]{64,256})run(r,r==FleetRound.ONIKS,d,h);
  for(int i=0;i<14;i++){double[] v=FleetLaunchCourse.departure(i,0,1,0,0,-1,0);check(v[1]==1,"early target must not pitch into launcher");}
  double[] late=FleetLaunchCourse.departure(54,0,1,0,0,-1,0);check(late[1]==-1,"target controls after departure");
  System.out.println("PASS 32 fleet powered flights + targeted departure gate");
 }
}
'''

def main():
 javac=shutil.which('javac');java=shutil.which('java')
 with tempfile.TemporaryDirectory(prefix='fleet-flight-') as tmp:
  dest=Path(tmp);files=[SRC/n for n in names]
  for name,text in STUBS.items():
   f=dest/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text,encoding='utf-8');files.append(f)
  harness=dest/'FleetFlightProbe.java';harness.write_text(HARNESS,encoding='utf-8');files.append(harness)
  subprocess.run([javac,'-encoding','UTF-8','-d',tmp,*map(str,files)],check=True)
  subprocess.run([java,'-cp',tmp,'com.yourname.radaraddon.flight.FleetFlightProbe'],check=True)
if __name__=='__main__':main()
