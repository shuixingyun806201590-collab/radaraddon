"""Airborne radar own-airframe exclusion: ControlCraft flap / servo companion ships of the own aircraft
must never come back as contacts, and the kernel must extrapolate a body from its sample tick.
Compiles the production sensor + seal packages only (no Minecraft types) and runs the real kernel."""
from pathlib import Path
import os, shutil, subprocess, tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
JDK = Path('C:/Program Files/BellSoft/LibericaJDK-17/bin')

def tool(name):
    for exe in (JDK / (name + '.exe'), Path(os.environ.get('JAVA_HOME', '')) / 'bin' / name):
        if exe.is_file():
            return str(exe)
    return shutil.which(name) or name

HARNESS = r'''
package com.yourname.radaraddon.sensor;
public class SelfExclusionTest {
 static int n;static void check(boolean v,String m){n++;if(!v)throw new AssertionError(m);}
 static SensorBody body(long id,double x,double y,double z,double vx,double s,long gt){
  return new SensorBody(id,x,y,z,vx,0,0,s,s*0.4,s,gt,SensorAabbFaces.box(s,s*0.4,s),false,false,false,null);}
 static RadarQuery query(long tick){
  RadarQuery q=new RadarQuery();q.ox=0;q.oy=1000;q.oz=0;q.headingDeg=0;q.pitchDeg=0;
  q.halfAzDeg=60;q.halfElDeg=20;q.elBelowDeg=20;q.elPattern=RadarQuery.EL_PENCIL;q.maxRange=8000;
  q.mode=RadarQueryMode.TWS;q.ownId=1;q.seaLevel=63;q.worldTick=tick;q.worldSeed=7;q.prfHz=8000;q.lambda=0.03;
  q.peakPower=1.0;q.gain=30;q.rayBudget=8;q.minRange=16;return q;}
 public static void main(String[] a){
  // Graph: flap hangs off a servo that hangs off the main hull; radar may sit on any of them.
  AirframeGraph g=new AirframeGraph();
  g.link(1,2);g.link(2,5);g.link(7,8);g.link(1,1);g.link(0,9);
  long[] own=g.members(1);
  check(AirframeGraph.contains(own,1)&&AirframeGraph.contains(own,2)&&AirframeGraph.contains(own,5),"whole airframe");
  check(!AirframeGraph.contains(own,7)&&!AirframeGraph.contains(own,8)&&!AirframeGraph.contains(own,9),"other aircraft kept");
  check(own[0]==1,"own first");
  long[] fromFlap=g.members(5);
  check(AirframeGraph.contains(fromFlap,1),"radar on companion still finds main hull");
  check(g.members(42).length==1&&g.members(42)[0]==42,"unlinked ship is only itself");
  check(g.members(0).length==0,"no own ship");
  AirframeGraph big=new AirframeGraph();for(int i=1;i<500;i++)big.link(i,i+1);
  check(big.members(1).length==AirframeGraph.MAX_MEMBERS,"bounded");

  // Kernel: flap 40 m ahead of the radar (high-speed lag / joint stretch puts it past the 16 m gate).
  long tick=1000;
  SensorBody[] bodies={body(1,0,1000,0,0,20,tick),body(2,40,1000,0,0,6,tick),body(3,900,1000,30,0,20,tick)};
  SensorSnapshot snap=new SensorSnapshot(0,1,1,1,tick,7,63,bodies,SensorHeightGrid.empty(63),new SensorJamSource[0]);
  RadarQuery oldQ=query(tick);
  RadarFrame before=RadarKernelWork.query(snap,oldQ);
  check(before.spanOf(1)==null,"main hull excluded by ownId");
  check(before.spanOf(2)!=null,"reproduced: without airframe ids the own flap is a contact");
  RadarQuery fixed=query(tick);fixed.ownIds=g.members(1);
  RadarFrame after=RadarKernelWork.query(snap,fixed);
  check(after.spanOf(2)==null,"own flap excluded");
  check(after.spanOf(1)==null,"main hull still excluded");
  check((before.spanOf(3)!=null)==(after.spanOf(3)!=null),"other target unaffected");
  for(IlluminatePulse p:after.illuminates)check(p.targetId!=2,"no self illumination");
  check(fixed.copy().isOwn(5)&&!fixed.copy().isOwn(3)&&!fixed.isOwn(0),"copy keeps airframe");

  // Sample-tick stamp: body sampled 2 ticks ago at 300 m/s is painted where it is now (+30 m).
  SensorBody[] fast={body(3,900,1000,30,300,20,tick-2)};
  SensorSnapshot s2=new SensorSnapshot(0,1,1,1,tick,7,63,fast,SensorHeightGrid.empty(63),new SensorJamSource[0]);
  RadarSpan sp=RadarKernelWork.query(s2,query(tick)).spanOf(3);
  check(sp!=null,"fast target seen");
  check(Math.abs(sp.cx-930)<12,"extrapolated from sample tick: cx="+sp.cx);
  System.out.println("self exclusion checks "+n);
 }
}
'''

def main():
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        src = tmp / 'src/com/yourname/radaraddon'
        (src / 'sensor').mkdir(parents=True)
        shutil.copytree(SRC / 'seal', src / 'seal')
        for f in (SRC / 'sensor').glob('*.java'):
            shutil.copy(f, src / 'sensor' / f.name)
        (src / 'sensor/SelfExclusionTest.java').write_text(HARNESS, encoding='utf-8')
        out = tmp / 'out'
        files = [str(p) for p in (tmp / 'src').rglob('*.java')]
        subprocess.run([tool('javac'), '-encoding', 'UTF-8', '-d', str(out)] + files, check=True)
        r = subprocess.run([tool('java'), '-cp', str(out), 'com.yourname.radaraddon.sensor.SelfExclusionTest'],
                           capture_output=True, text=True)
        print(r.stdout.strip())
        if r.returncode != 0:
            print(r.stderr)
            raise SystemExit(1)

if __name__ == '__main__':
    main()
