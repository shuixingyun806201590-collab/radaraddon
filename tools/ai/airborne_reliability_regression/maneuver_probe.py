#!/usr/bin/env python3
"""Real Kernel -> Span -> TrackFile motion association, including the frozen old-file control.

The receiver and an ideal 48 m2 face stay 10 km apart to isolate association from
changing signal strength. Trajectories are explicit gameplay fixtures (300 m/s,
0 or 90 m/s2 circular acceleration), not real-aircraft performance claims.
All measurement error, filtering, quality, capture and memory behavior is actual
production Java. Only the unused sealed-class fallback loader is a boundary stub.
--baseline-track-file can compile an exact pre-fix file as a negative control.
The additional low-process-noise ablation changes one constant in a temporary
production source copy; it is labelled as an ablation, not an old-source replay.
"""
from __future__ import annotations

import argparse
import hashlib
import tempfile
from pathlib import Path

from kernel_probe import SOURCES, SEAL_STUB
from track_probe import CLASSES, compile_probe, run


HARNESS = r"""
import com.yourname.radaraddon.radar.*;
import com.yourname.radaraddon.sensor.*;

public final class ManeuverProbe {
 private static int checks;
 private static final long ID=42, START=1000;
 private static final double SPEED=300;
 private static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
 private static void near(double a,double b,double epsilon,String message){
  check(Math.abs(a-b)<=epsilon,message+": "+a+" != "+b);
 }
 private static RadarSpan echo(long tick,double acceleration,double jump){
  double t=(tick-START)/20.0;
  double x=SPEED*t,z=0,vx=SPEED,vz=0;
  if(acceleration>0&&t>0){
   double angle=acceleration*t/SPEED, radius=SPEED*SPEED/acceleration;
   x=radius*Math.sin(angle);z=radius*(1-Math.cos(angle));
   vx=SPEED*Math.cos(angle);vz=SPEED*Math.sin(angle);
  }
  x+=jump;
  RadarQuery q=new RadarQuery();
  q.dimKey=1;q.worldSeed=123;q.worldTick=tick;q.ownId=999;q.measurementKey=999;
  q.ox=x-10000;q.oy=63;q.oz=z;q.observerVx=vx;q.observerVz=vz;
  q.headingDeg=0;q.pitchDeg=0;q.halfAzDeg=10;q.halfElDeg=6;q.elBelowDeg=6;
  q.elPattern=RadarQuery.EL_PENCIL;q.maxRange=64000;
  q.peakPower=.35;q.gain=18;q.lambda=.03;q.procGain=900;
  q.referenceRangeM=10000;q.referenceSigmaM2=48;q.referenceProcGain=900;
  q.measurementPrecision=AirborneRadarProfile.AESA.precision;q.multiPrf=true;q.prfHz=0;
  SensorBody b=new SensorBody(ID,x,63,z,vx,0,vz,12,4,12,tick,
   new SensorFace[]{new SensorFace(0,0,0,-1,0,0,48)},false,false,false,"maneuver-fixture");
  SensorSnapshot snap=new SensorSnapshot(1,1,1,1,tick,123,63,new SensorBody[]{b},
   SensorHeightGrid.empty(63),new SensorJamSource[0],SeenTerrainSlice.EMPTY,EmClimateSlice.EMPTY);
  RadarSpan result=RadarKernel.query(snap,q).spanOf(ID);
  check(result!=null,"actual kernel produces a reference echo");
  near(result.margin,1,1e-6,"reference margin held constant");
  near(result.positionErrorMeters,22/1.4,1e-5,"actual AESA position uncertainty");
  near(result.velocityErrorMps,7.5/1.4,1e-5,"actual AESA velocity uncertainty");
  return result;
 }
 private static boolean observe(AirborneTrackFile f,RadarSpan s){
  return f.observe(ID,s.cx,s.cy,s.cz,s.vx,s.vy,s.vz,s.measurementTick,false,false,
    s.pd,s.margin,s.positionErrorMeters,s.velocityErrorMps);
 }
 private static AirborneTrackFile seed(int revisit){
  AirborneTrackFile f=new AirborneTrackFile();f.setSourceKey(999);f.setRevisitTicks(revisit);
  f.setCapturePolicy(AirborneRadarProfile.AESA.captureSamples,AirborneRadarProfile.AESA.captureMinTicks);
  check(observe(f,echo(START-10,0,0)),"first measured echo reliable");
  check(f.requestCapture(ID,START-10),"capture request after an actual echo");
  check(observe(f,echo(START,0,0)),"second measured echo reliable");
  check(f.observation(ID,START).stable(),"seed earns capture from two different measured ticks");
  return f;
 }
 private static void repeated(String name,double acceleration,int revisit,boolean shouldMaintain){
  AirborneTrackFile f=seed(revisit);int reliable=0,stable=0;
  for(int i=1;i<=12;i++){
   long tick=START+(long)i*revisit;
   f.prune(tick);
   boolean accepted=observe(f,echo(tick,acceleration,0));
   if(accepted)reliable++;
   f.requestCapture(ID,tick);
   RadarObservation value=f.observation(ID,tick);
   if(value.stable())stable++;
   if(i<=2)System.out.printf(java.util.Locale.ROOT,
     "SAMPLE %s tick=%d reliable=%s sampleQ=%.6f reliableTick=%d state=%d%n",
     name,tick,accepted,value.sampleQuality,value.reliableTick,value.captureState);
   if(shouldMaintain){
    check(accepted,"consistent "+name+" echo remains reliable at "+tick);
    check(value.stable(),"consistent "+name+" capture remains confirmed at "+tick);
   }
  }
  if(!shouldMaintain){
   check(reliable<6,name+" exposes rejected normal motion");
   check(stable==0,name+" does not earn stable recapture over 12 revisits");
  }
  System.out.println("RESULT "+name+" reliable="+reliable+"/12 stable="+stable+"/12");
 }
 private static void weakBetween(){
  AirborneTrackFile f=seed(60);RadarSpan weak=echo(START+30,0,0);
  check(!f.observe(ID,weak.cx,weak.cy,weak.cz,weak.vx,weak.vy,weak.vz,weak.measurementTick,
    false,false,.3f,.4,weak.positionErrorMeters,weak.velocityErrorMps),"weak middle echo stays weak");
  check(f.get(ID).lastReliableTick==START,"weak echo cannot move the association clock");
  check(observe(f,echo(START+60,0,0)),"straight 3s association survives a coast-biased weak display anchor");
  check(!f.observation(ID,START+60).stable(),"weak return still resets confirmation evidence");
  check(observe(f,echo(START+120,0,0)),"second real return remains reliable");
  check(f.observation(ID,START+120).stable(),"two new reliable returns restore capture");
 }
 private static void outlierAndCoast(){
  AirborneTrackFile f=seed(60);
  RadarObservation before=f.observation(ID,START+60);
  check(!observe(f,echo(START+60,0,2000)),"2km instantaneous displacement at 3s is not reliable");
  RadarObservation outlier=f.observation(ID,START+60);
  check(outlier.reliableTick==START&&!outlier.stable(),"outlier renews neither reliable lifetime nor capture");
  check(outlier.sampleQuality<AirborneTrackQuality.RELIABLE_MIN,"outlier quality is reduced");
  near(outlier.x,before.x,1e-6,"outlier does not teleport display x");
  near(outlier.z,before.z,1e-6,"outlier does not teleport display z");
  System.out.printf(java.util.Locale.ROOT,"OUTLIER sampleQ=%.6f reliableTick=%d%n",outlier.sampleQuality,outlier.reliableTick);
  check(observe(f,echo(START+120,0,0)),"return to coherent motion can begin reacquisition");
  check(!f.observation(ID,START+120).stable(),"one recovery echo cannot restore stable capture");
  check(observe(f,echo(START+180,0,0)),"second coherent return reliable");
  check(f.observation(ID,START+180).stable(),"recovery still needs two confirmations");
  f.loseObservations();
  double[] stopped=f.extrapolate(ID,START+240),later=f.extrapolate(ID,START+330);
  for(int axis=0;axis<3;axis++)near(stopped[axis],later[axis],1e-6,"display memory remains frozen axis "+axis);
  f.prune(START+340);
  check(f.get(ID)==null,"track still expires at 160 ticks");
  check(observe(f,echo(START+341,0,2000)),"expired internal association anchor cannot obstruct a new candidate");
  check(!f.observation(ID,START+341).stable(),"new candidate after expiry cannot inherit old confirmation");
  f.clear();check(observe(f,echo(START+342,0,-2000)),"clearing also clears internal association anchor");
  f.remove(ID);check(observe(f,echo(START+343,0,4000)),"removing also clears internal association anchor");
 }
 public static void main(String[] args){
  String mode=args.length==0?"current":args[0];
  if(mode.equals("old")){
   repeated("old-straight-60",0,60,false);repeated("old-turn90-60",90,60,false);
   System.out.println("PASS "+checks+" actual frozen-source negative-control assertions");return;
  }
  if(mode.equals("low-noise")){
   repeated("cv-only-straight-60",0,60,true);repeated("cv-only-turn90-60",90,60,false);
   System.out.println("PASS "+checks+" explicitly mutated low-process-noise ablation assertions");return;
  }
  repeated("straight-60",0,60,true);repeated("turn90-60",90,60,true);
  repeated("turn90-40",90,40,true);repeated("turn90-30",90,30,true);
  weakBetween();outlierAndCoast();
  System.out.println("PASS "+checks+" production kernel-to-track maneuver/weak/outlier/memory assertions");
 }
}
"""


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--baseline-track-file", type=Path)
    args = parser.parse_args()
    base = args.root.resolve() / "src/main/java/com/yourname/radaraddon"
    sensor = [base / "sensor" / (name + ".java") for name in SOURCES]
    radar = [base / "radar" / (name + ".java") for name in CLASSES]
    current_track = base / "radar/AirborneTrackFile.java"
    with tempfile.TemporaryDirectory(prefix="airborne-maneuver-") as tmp:
        root = Path(tmp)
        for mode in ("current", "low-noise", "old"):
            if mode == "old" and args.baseline_track_file is None:
                continue
            work = root / mode
            work.mkdir()
            sources = sensor + radar
            if mode == "old":
                old = args.baseline_track_file.resolve()
                sources = [old if path == current_track else path for path in sources]
                print("OLD_TRACK_SHA256", hashlib.sha256(old.read_bytes()).hexdigest())
            elif mode == "low-noise":
                text = current_track.read_text(encoding="utf-8")
                original = "ASSOCIATION_ACCELERATION_MPS2 = 90.0"
                if text.count(original) != 1:
                    raise AssertionError("update the explicit ablation when the gameplay parameter changes")
                low = work / "AirborneTrackFile.java"
                low.write_text(text.replace(original, "ASSOCIATION_ACCELERATION_MPS2 = 12.0"), encoding="utf-8")
                sources = [low if path == current_track else path for path in sources]
            output = compile_probe(work, sources, {"SealLoad": SEAL_STUB, "ManeuverProbe": HARNESS})
            print(run(["java", "-cp", str(output), "ManeuverProbe", mode]).stdout.strip())
    print("NOT_RUN live Forge/VS maneuvering; finite ideal geometry isolates the real production association")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
