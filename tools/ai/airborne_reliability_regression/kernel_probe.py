#!/usr/bin/env python3
"""Run the actual radar/propagation kernel with targeted diagnostics on and off.

Compiles the production entry, Work classes and pure snapshot types. No Minecraft
world or physics stub is used. Only SealLoad's unused packaged-class decryption
fallback is stubbed; both real Work classes are loaded directly from class files.
"""

from __future__ import annotations

import argparse
import re
import subprocess
import tempfile
from pathlib import Path


SENSOR = "com.yourname.radaraddon.sensor"
SOURCES = (
    "RadarKernel", "RadarKernelWork", "RadarSeal", "RadarKernelStats", "RadarQuery",
    "RadarDetectionTrace", "RadarFrame", "RadarSpan", "RadarTargetClass", "SensorSnapshot", "SensorBody",
    "SensorFace", "SensorAabbFaces", "SensorMath", "SensorHeightGrid", "SeenTerrainSlice",
    "EmClimateSlice", "RadarQueryMode", "AirframeGraph", "RadarAltitudeGain", "EchoRing",
    "EchoRingCache", "EchoVolume", "RadarJamVerdict", "SensorJamSource", "ClutterSample",
    "ClutterRayPlan", "SensorQuality", "IlluminatePulse", "IlluminateKind",
    "PropagationChannel", "PropagationChannelWork", "PropSeal",
    "RadarSignalModel", "AirborneAltitudeModel", "RadarMeasurementError", "RadarNoiseModel", "RadarTargetBudget", "RadarEmitterModel",
)

SEAL_STUB = r"""
package com.yourname.radaraddon.seal;
public final class SealLoad {
 public static byte[] open(String resource){throw new AssertionError("Unused sealed loader was called: "+resource);}
 public static String fingerprint(){return "UNUSED_TEST_STUB";}
 public static RuntimeException raise(Throwable failure){
  if(failure instanceof RuntimeException)return (RuntimeException)failure;
  return new RuntimeException(failure);
 }
}
"""

PROBE = r"""
import com.yourname.radaraddon.sensor.*;
import java.util.Arrays;
public final class KernelTraceProbe {
 private static int checks;
 private static void require(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}
 private static void near(double a,double b,String name){require(Math.abs(a-b)<1e-6,name+" "+a+" vs "+b);}
 private static SensorBody target(long id,double x,double y,double z,SensorFace[] faces){
  return new SensorBody(id,x,y,z,80,0,0,12,4,12,100,faces,false,false,false,"probe");
 }
 private static SensorSnapshot snapshot(SensorBody body,SensorHeightGrid terrain){
  return new SensorSnapshot(1,1,1,1,100,123,63,new SensorBody[]{body},terrain,new SensorJamSource[0]);
 }
 private static RadarQuery query(){
  RadarQuery q=new RadarQuery();q.dimKey=1;q.ox=0;q.oy=163;q.oz=0;q.headingDeg=0;
  q.pitchDeg=0;q.halfAzDeg=10;q.halfElDeg=6;q.elBelowDeg=6;q.elPattern=RadarQuery.EL_PENCIL;
  q.maxRange=8000;q.peakPower=.35;q.gain=18;q.lambda=.03;q.procGain=900;q.multiPrf=true;
  q.worldTick=100;q.worldSeed=123;q.seaLevel=63;return q;
 }
 private static String fingerprint(RadarFrame f){
  StringBuilder b=new StringBuilder();
  for(RadarSpan s:f.spans)b.append(s.shipId).append('/').append(s.minAz).append('/').append(s.maxAz)
   .append('/').append(s.minRange).append('/').append(s.maxRange).append('/').append(s.cx).append('/')
   .append(s.cy).append('/').append(s.cz).append('/').append(s.vx).append('/').append(s.vy).append('/')
   .append(s.vz).append('/').append(s.peakPower).append('/').append(s.snr).append('/').append(s.pd)
   .append('/').append(s.pdPass).append('/').append(s.clutterMasked).append(';');
  for(ClutterSample c:f.clutter)b.append(c.az()).append('/').append(c.rng()).append('/').append(c.pwr()).append(';');
  return b.append(f.illuminates.size()).append('/').append(f.quality.raysUsed)
   .append('/').append(f.quality.stepsUsed).toString();
 }
 public static void main(String[] args){
  SensorSnapshot clear=snapshot(target(42,1000,163,0,null),SensorHeightGrid.empty(63));
  RadarQuery q=query();
  RadarFrame untraced=RadarKernel.query(clear,q);
  q.trace=new RadarDetectionTrace(42);
  RadarFrame traced=RadarKernel.query(clear,q);
  require(fingerprint(untraced).equals(fingerprint(traced)),"trace_changed_kernel_output");
  require(q.trace.matched && q.trace.hasSpan && q.trace.pdPass && q.trace.airborneAccepted,"accepted_flags_wrong");
  require(q.trace.reason.equals("accepted"),"accepted_reason_wrong");
  near(q.trace.range,1000,"accepted_range");near(q.trace.az,0,"accepted_az");near(q.trace.el,0,"accepted_el");
  near(q.trace.sigma,48,"accepted_sigma");
  require(Double.isFinite(q.trace.snr) && Double.isFinite(q.trace.threshold),"accepted_metrics_missing");
  require(q.copy().trace==q.trace,"query_copy_dropped_trace");
  System.out.println("ACCEPTED "+q.trace.summary());
  double strongSnr=q.trace.snr,strongThreshold=q.trace.threshold;

  q.headingDeg=180;
  require(RadarKernel.query(clear,q).spanOf(42)==null,"backside_target_reached_frame");
  require(q.trace.matched && !q.trace.hasSpan && q.trace.reason.equals("az"),"az_rejection_not_diagnosed");
  require(Double.isNaN(q.trace.snr),"stale_snr_survived_query_reset");
  System.out.println("AZ_REJECTED "+q.trace.summary());

  q=query();q.trace=new RadarDetectionTrace(42);q.maxRange=500;
  RadarKernel.query(clear,q);
  require(q.trace.reason.equals("range") && !q.trace.hasSpan,"range_rejection_not_diagnosed");
  near(q.trace.range,1000,"range_diagnostic_missing_distance");
  q=query();q.trace=new RadarDetectionTrace(42);q.pitchDeg=30;
  RadarKernel.query(clear,q);
  require(q.trace.reason.equals("el"),"elevation_rejection_not_diagnosed");
  q=query();q.trace=new RadarDetectionTrace(42);q.ownId=42;
  RadarKernel.query(clear,q);
  require(q.trace.matched && q.trace.reason.equals("own"),"own_filter_not_diagnosed");
  q=query();q.trace=new RadarDetectionTrace(42);q.mode=RadarQueryMode.STT;q.focusId=99;
  RadarKernel.query(clear,q);
  require(q.trace.reason.equals("focus"),"focus_filter_not_diagnosed");

  q=query();q.trace=new RadarDetectionTrace(42);
  SensorFace[] away={new SensorFace(0,0,0,1,0,0,48)};
  RadarKernel.query(snapshot(target(42,1000,163,0,away),SensorHeightGrid.empty(63)),q);
  require(q.trace.reason.equals("noEcho") && !q.trace.hasSpan,"no_echo_not_diagnosed");
  short[] ridge=new short[141*141];Arrays.fill(ridge,(short)1001);
  RadarKernel.query(snapshot(target(42,1000,163,0,null),new SensorHeightGrid(60,0,70,63,ridge)),q);
  require(q.trace.reason.equals("terrain") && !q.trace.hasSpan,"terrain_rejection_not_diagnosed");

  q=query();q.trace=new RadarDetectionTrace(42);
  q.procGain=900*(strongThreshold*-Math.log(.6))/strongSnr;
  RadarFrame weak=RadarKernel.query(clear,q);
  near(q.trace.pd,.4,"controlled_weak_echo_confidence");
  require(!q.trace.pdPass && q.trace.hasSpan && q.trace.airborneAccepted && weak.spanOf(42)!=null,
          "weak_span_was_confused_with_list_rejection");
  require(q.trace.reason.equals("weak"),"weak_echo_reason");
  System.out.println("WEAK_BUT_LISTED "+q.trace.summary());
  q.procGain*=.02;
  RadarKernel.query(clear,q);
  require(q.trace.reason.equals("weak") && !q.trace.hasSpan && !q.trace.airborneAccepted,"below_floor_flags_wrong");
  q=query();q.trace=new RadarDetectionTrace(999);
  RadarFrame missing=RadarKernel.query(clear,q);
  require(!q.trace.matched && q.trace.reason.equals("notInSnapshot"),"missing_input_not_diagnosed");
  require(missing.spanOf(42)!=null,"tracing_another_id_changed_targets");
  require(q.trace.summary().contains("input=false"),"trace_summary_missing_input_state");
  System.out.println("PASS "+checks+" real-kernel trace assertions; no MC stubs; sealed-loader fallback stub unused");
 }
}
"""


def run(command: list[str]) -> subprocess.CompletedProcess[str]:
    result = subprocess.run(command, text=True, capture_output=True)
    if result.returncode:
        raise RuntimeError(" ".join(command) + "\n" + result.stdout + result.stderr)
    return result


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    args = parser.parse_args()
    source_dir = args.root / "src/main/java" / Path(*SENSOR.split("."))
    with tempfile.TemporaryDirectory(prefix="airborne-kernel-probe-") as temp:
        work = Path(temp)
        output = work / "classes"
        output.mkdir()
        loader = work / "SealLoad.java"
        loader.write_text(SEAL_STUB, encoding="utf-8")
        harness = work / "KernelTraceProbe.java"
        harness.write_text(PROBE, encoding="utf-8")
        sources = [source_dir / f"{name}.java" for name in SOURCES]
        run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8",
             "-source", "17", "-target", "17", "-d", str(output),
             *(str(path) for path in sources), str(loader), str(harness)])
        print(run(["java", "-cp", str(output), "KernelTraceProbe"]).stdout.strip())
        for name in ("RadarDetectionTrace", "RadarQuery", "RadarKernelWork"):
            metadata = run(["java", "-m", "jdk.jdeps/com.sun.tools.javap.Main", "-classpath", str(output),
                            "-v", f"{SENSOR}.{name}"]).stdout
            flags = re.search(r"^\s*flags:.*$", metadata, re.MULTILINE)
            assert "major version: 61" in metadata and flags, name
            assert all(value in flags[0] for value in ("ACC_PUBLIC", "ACC_FINAL", "ACC_SUPER")), name
            assert not list((output / Path(*SENSOR.split("."))).glob(f"{name}$*.class")), name
            print(f"PASS class flags {name}: major 61, public final top-level")


if __name__ == "__main__":
    main()
