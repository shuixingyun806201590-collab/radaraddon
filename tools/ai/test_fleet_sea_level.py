"""Fleet anti-ship rounds must not reach the sea before the target (11-02 log, a9742c93).

Production FleetTerrainCourse / FleetAimCommand / SurfacePass / intercept + flight kernel at the world
flight scale (MissileFlightScale.WORLD_DEFAULT, 2.5x speed), with unloaded chunks away from the target.
Offline only: not a Minecraft/VS run.
"""
import importlib.util, re, shutil, subprocess, sys, tempfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java/com/yourname/radaraddon'
spec=importlib.util.spec_from_file_location('fleet_flight',ROOT/'tools/ai/test_fleet_flight.py')
ff=importlib.util.module_from_spec(spec);spec.loader.exec_module(ff)
NAMES=ff.names+['flight/MissileFlightScale.java']
HARNESS=r'''package com.yourname.radaraddon.flight;
import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.guidance.*;
import net.minecraft.world.phys.Vec3;
public class FleetSeaProbe {
 static int fails=0;
 static void check(boolean b,String s){if(!b){fails++;System.out.println("FAIL "+s);}}
 /** Loaded = within 96 blocks of the target (ship chunks) or 64 of the round (chase 9x9). Sea heightmap 63 (+1). */
 static FleetTerrainSampler world(double[] round,double tx,double tz,boolean allLoaded){
  return (x,z)->allLoaded||Math.hypot(x-tx,z-tz)<=96||Math.hypot(x-round[0],z-round[2])<=64?64:Integer.MIN_VALUE;
 }
 /** returns {minYBeforeTarget, closest, maxY, hit(1/0), endY, horizontalAtEnd} */
 static double[] fly(FleetRound round,boolean vertical,double range,double targetY,boolean allLoaded,boolean log){
  var p=round.profile();FlightSample s=new FlightSample();
  double ax=vertical?0:1,ay=vertical?1:0,az=0;double launchY=66;
  s.vx=ax*1.17;s.vy=ay*1.17;s.vz=az*1.17;s.bodyX=ax;s.bodyY=ay;s.bodyZ=az;s.py=launchY;
  s.aero=true;s.powered=true;s.gravity=false;s.maxAoADeg=20;s.overshootRad=Math.PI;s.turnScale=1;s.distAim=1e9;
  s.maxTurnDegPerTick=p.maxTurnDegPerTick();s.thrustPerTick=p.thrustPerTick();s.maxSpeed=p.maxSpeed();s.minSpeed=p.minSpeed();s.maxDiveAngleDeg=p.maxDiveAngleDeg();
  s.boostTicks=p.boostTicks();s.burnTicks=p.burnTicks();s.boostThrustMultiplier=p.boostThrustMultiplier();s.poweredDrag=p.poweredDrag();s.coastDrag=p.coastDrag();s.turnEnergyLoss=p.turnEnergyLoss();s.structG=p.structGMid();s.minControlSpeed=p.minControlSpeed();s.dragCoeff=p.dragCoeff();s.inducedCoeff=p.inducedCoeff();
  MissileFlightScale.WORLD_DEFAULT.apply(s);
  double tx=range,ty=targetY,tz=0;double[] at=new double[3];
  FleetTerrainSampler ground=world(at,tx,tz,allLoaded);
  var pass=new SurfacePassSnap();boolean acquired=false,missed=false;
  double closest=1e9,minY=1e9,maxY=s.py,slope=Double.NEGATIVE_INFINITY;int hit=0;
  int ticks=(int)(range/(s.maxSpeed*.5))+400;
  for(int tick=0;tick<ticks;tick++){
   s.engineTicks=tick;s.gameTime=tick;s.powered=tick<p.burnTicks();
   s.vx*=.99;s.vy*=.99;s.vz*=.99;
   at[0]=s.px;at[1]=s.py;at[2]=s.pz;
   double lx=tx-s.px,ly=ty-s.py,lz=tz-s.pz,dist=Math.sqrt(lx*lx+ly*ly+lz*lz),speed=Math.sqrt(s.vx*s.vx+s.vy*s.vy+s.vz*s.vz);
   boolean terminal=dist<120;s.structG=terminal?p.structGTerminal():p.structGMid();
   double g=s.structG*Math.min(1,Math.max(.58,1-Math.max(0,s.py-63)/2300)*Math.pow(speed/p.minControlSpeed(),2));
   double rear=Math.acos(Math.max(-1,Math.min(1,(lx*s.vx+ly*s.vy+lz*s.vz)/(dist*speed))));
   SurfacePass.advance(pass,tick,tick,!acquired&&tick<140,true,1,dist,rear,speed,g);
   missed=pass.phase==SurfacePassSnap.MISSED;
   acquired|=FleetAimCommand.acquired(lx,ly,lz,s.vx,s.vy,s.vz);
   double[] want;
   if(missed||(!acquired&&tick>=140)){double v=speed;want=new double[]{s.vx/v,s.vy/v,s.vz/v};}
   else{
    double cx=lx,cy=ly,cz=lz,remaining=Math.hypot(lx,lz);
    if(tick%4==0)slope=FleetTerrainCourse.scan(s.px,s.py,s.pz,cx,cz,remaining,speed,ty,ground).slope();
    if(remaining>24)cy=Math.max(cy,Math.hypot(cx,cz)*slope);
    want=FleetAimCommand.direction(cx,cy,cz,g);
    if(vertical)want=FleetLaunchCourse.departure(tick,ax,ay,az,want[0],want[1],want[2]);
   }
   s.desiredX=want[0];s.desiredY=want[1];s.desiredZ=want[2];s.distAim=dist;
   FlightWrite w=FlightKernelWork.integrate(s,1);
   double u=Math.max(0,Math.min(1,(lx*w.vx+ly*w.vy+lz*w.vz)/(w.vx*w.vx+w.vy*w.vy+w.vz*w.vz)));
   closest=Math.min(closest,Math.sqrt(Math.pow(lx-u*w.vx,2)+Math.pow(ly-u*w.vy,2)+Math.pow(lz-u*w.vz,2)));
   s.vx=w.vx;s.vy=w.vy;s.vz=w.vz;s.bodyX=w.bodyX;s.bodyY=w.bodyY;s.bodyZ=w.bodyZ;
   s.px+=w.vx;s.py+=w.vy;s.pz+=w.vz;maxY=Math.max(maxY,s.py);
   if(!missed)minY=Math.min(minY,s.py);
   if(log&&tick%10==0)System.out.printf("  t=%d x=%.0f y=%.1f slope=%.2f missed=%s%n",tick,s.px,s.py,slope,missed);
   if(closest<6){hit=1;break;}// production he_anchor_proximity radius 6
   if(s.py<63)break;
  }
  return new double[]{minY,closest,maxY,hit,s.py,s.px-tx};
 }
 public static void main(String[] a){
  boolean mutant=a.length>0;
  FleetRound[] rounds={FleetRound.ONIKS,FleetRound.KH32,FleetRound.HARPOON,FleetRound.KH35U,FleetRound.TERMIT,FleetRound.KH38MT,FleetRound.KH58,FleetRound.KH31P};
  int water=0,total=0;
  for(FleetRound r:rounds)for(double range:new double[]{400,800,1500,2500})for(double ty:new double[]{75,80,122,160}){
   boolean v=r==FleetRound.ONIKS;
   for(boolean loaded:new boolean[]{false,true}){
    double[] o=fly(r,v,range,ty,loaded,false);total++;
    boolean ok=o[3]>0&&o[0]>=63;
    if(!ok){water++;if(!mutant)System.out.printf("FAIL %s range=%.0f targetY=%.0f loaded=%s minY=%.1f maxY=%.1f miss=%.1f end=(dx=%.0f,y=%.1f)%n",r,range,ty,loaded,o[0],o[1]<0?0:o[2],o[1],o[5],o[4]);}
   }
  }
  System.out.printf("cases=%d sea/miss=%d%n",total,water);
  if(mutant){System.out.println(water>0?"MUTANT KILLED":"MUTANT SURVIVED");System.exit(water>0?0:1);}
  check(water==0,"every fleet anti-ship approach hits without entering the sea");
  System.exit(fails==0?0:1);
 }
}
'''

def build(tmp,glide_source=None):
 dest=Path(tmp);files=[SRC/n for n in NAMES if n!='fleet/FleetTerrainCourse.java']
 course=(SRC/'fleet/FleetTerrainCourse.java').read_text(encoding='utf-8')
 if glide_source is not None:course=glide_source(course)
 f=dest/'FleetTerrainCourse.java';f.write_text(course,encoding='utf-8');files.append(f)
 for name,text in ff.STUBS.items():
  f=dest/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text,encoding='utf-8');files.append(f)
 h=dest/'FleetSeaProbe.java';h.write_text(HARNESS,encoding='utf-8');files.append(h)
 subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',tmp,*map(str,files)],check=True)

def run(tmp,*args):
 return subprocess.run([shutil.which('java'),'-cp',tmp,'com.yourname.radaraddon.flight.FleetSeaProbe',*args],capture_output=True,text=True)

def source_checks():
 course=(SRC/'fleet/FleetTerrainCourse.java').read_text(encoding='utf-8')
 avoid=(SRC/'fleet/FleetTerrainAvoidance.java').read_text(encoding='utf-8')
 assert 'if(unknown)slope=Math.max(slope,.25);' not in course,'unbounded unknown-terrain climb is back'
 assert re.search(r'remaining,speed,target\.y,\(x,z\)->',avoid),'production scan must receive the target height'
 assert 'getChunkNow' in avoid and 'getChunk(' not in avoid.replace('getChunkNow','') ,'terrain lookahead must not load chunks'
 assert 'UNKNOWN_SLOPE=.25' in course,'unknown terrain must not climb faster than the old floor'
 print('PASS source: bounded unknown rise, target height wired, no chunk loading')

OLD_FLOOR=lambda c:c.replace('  if(unknown){','  if(unknown)slope=Math.max(slope,.25);\n  if(false){',1)
NO_GLIDE=lambda c:c.replace('if(remaining-d<glideRun)continue;','',1)
NO_PITCH=lambda c:c.replace('+PITCH_RUN*speed*speed','',1)
MUTANTS={'old fixed .25 unknown floor (10-16 code)':OLD_FLOOR,'no descent-line yield':NO_GLIDE,'no speed pitch-over run':NO_PITCH}

def main():
 source_checks()
 with tempfile.TemporaryDirectory(prefix='fleet-sea-') as tmp:
  build(tmp);r=run(tmp);print(r.stdout,end='')
  if r.returncode:print(r.stderr);sys.exit(1)
 for name,mut in MUTANTS.items():
  with tempfile.TemporaryDirectory(prefix='fleet-sea-m-') as tmp:
   src=(SRC/'fleet/FleetTerrainCourse.java').read_text(encoding='utf-8')
   assert mut(src)!=src,'mutation did not apply: '+name
   build(tmp,mut);r=run(tmp,'mutant');last=r.stdout.strip().splitlines()[-2:]
   print('mutant',name,'->',' '.join(last))
   if r.returncode:sys.exit('mutant survived: '+name)
 print('PASS fleet sea-level: world-scale approaches, source checks, mutants killed (offline only, not a game run)')
if __name__=='__main__':main()
