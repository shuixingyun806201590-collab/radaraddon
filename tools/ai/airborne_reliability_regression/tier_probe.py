#!/usr/bin/env python3
"""Verify AR-U2 fits with the real pure kernel and compare old fits with a26.

The 12/16 km cases use an explicit ideal snapshot: uncoated 12 x 4 x 12 target,
both aircraft 800 m above sea, level beam, no terrain/weather/jammers, X-band
feed settings. They demonstrate an operative range cap, not a guaranteed range.
No Minecraft or physics stub is used. The only stub is the unused sealed-class
loader, shared with kernel_probe.py; both production Work classes run directly.

For the old 1-4 comparison, pass --baseline-root pointing at integration commit
a26e75e6b3ab0937be37748824fd3b57ca472ced. Exact fetched source hashes are checked
before compiling it. This exercises each old fit's own 10/15/20 tick overloads,
including fractional render time and the search/track schedule, not just the
default raster API. It also demonstrates failure with the actual old raster
plus the new N036 fit as a negative control for the faster schedule.
"""

from __future__ import annotations

import argparse
import hashlib
import tempfile
from pathlib import Path

from kernel_probe import SENSOR, SOURCES, SEAL_STUB
from track_probe import compile_probe, run


PACKAGE = "com.yourname.radaraddon.radar"
PURE = ("AirborneRadarProfile", "AirborneScanRaster", "AirborneScanSchedule")
BASELINE_REF = "a26e75e6b3ab0937be37748824fd3b57ca472ced"
BASELINE_HASHES = {
    "AirborneRadarProfile": "605e38b89023e6f1c483e0c2396ca445c0483e004aa24579018c7535c58884e8",
    "AirborneScanRaster": "29a37dae944c8c8e15de867e68e2fb249e33cee15786d59a0deab6f36fa135a6",
    "AirborneScanSchedule": "dcd461fccfa9035d36b8c7351f6c57c4d141188712b6580c14a99f0b2d87a56a",
}

FINGERPRINT = r"""
import com.yourname.radaraddon.radar.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
public final class OldTierFingerprint {
 private static MessageDigest md;
 private static void value(long n){for(int i=0;i<8;i++)md.update((byte)(n >>> (i*8)));}
 private static void value(double n){value(Double.doubleToLongBits(n));}
 private static void array(float[] values){for(float n:values)value(Float.floatToIntBits(n));}
 public static void main(String[] args)throws Exception{
  for(int id=1;id<=4;id++){
   md=MessageDigest.getInstance("SHA-256");
   AirborneRadarProfile p=AirborneRadarProfile.fromId(id);
   value(p.id);md.update(p.name.getBytes(StandardCharsets.UTF_8));
   value(p.procGain);value(p.multiPrf?1:0);value(p.searchCap);value(p.lockRange);
   value(p.candidates);value(p.dwellTicks);value(p.maxAzHalf);value(p.maxElHalf);
   value(p.defaultAzHalf);value(p.defaultElHalf);
   for(float az:new float[]{10,20,30,45,60})for(float el:new float[]{5,10,15,20,25,30}){
    if(az>p.maxAzHalf || el>p.maxElHalf)continue;
    int frame=AirborneScanRaster.frameTicks(az,el,p.dwellTicks);
    value(frame);value(AirborneScanRaster.barTicks(az,AirborneScanRaster.bars(el),p.dwellTicks));
    value(AirborneScanSchedule.mixedFrameTicks(frame,p.dwellTicks));
    for(long t=-97;t<241;t++){
     value(AirborneScanRaster.dwellStart(t,p.dwellTicks)?1:0);
     array(AirborneScanRaster.dwell(t,az,el,p.dwellTicks));
     value(AirborneScanSchedule.trackDwell(t,p.dwellTicks)?1:0);
     for(double fraction:new double[]{-.375,0,.125,.999}){
      array(AirborneScanRaster.beamAt(t+fraction,az,el,p.dwellTicks));
      double logical=AirborneScanSchedule.searchTick(t+fraction,p.dwellTicks);
      value(logical);array(AirborneScanRaster.beamAt(logical,az,el,p.dwellTicks));
     }
    }
   }
   System.out.println("old-fit-"+id+"="+HexFormat.of().formatHex(md.digest()));
  }
 }
}
"""

TIMING = r"""
import com.yourname.radaraddon.radar.*;
public final class NewFitTimingProbe {
 public static void main(String[] args){
  AirborneRadarProfile p=AirborneRadarProfile.N036_BYELKA;
  int narrow=AirborneScanRaster.frameTicks(10,5,p.dwellTicks);
  int normal=AirborneScanRaster.frameTicks(p.defaultAzHalf,p.defaultElHalf,p.dwellTicks);
  int wide=AirborneScanRaster.frameTicks(p.maxAzHalf,p.maxElHalf,p.dwellTicks);
  if(narrow!=8 || normal!=48 || wide!=48)
   throw new AssertionError("N036 frame ticks expected 8/48/48; actual "+narrow+"/"+normal+"/"+wide);
  System.out.println("PASS N036 actual raster: narrow/default/max = 8/48/48 ticks");
 }
}
"""

KERNEL = r"""
import com.yourname.radaraddon.radar.*;
import com.yourname.radaraddon.sensor.*;
public final class TierKernelProbe {
 private static int checks;
 private static void require(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
 private static void near(double a,double b,String name){require(Math.abs(a-b)<1e-7,name+": "+a+" vs "+b);}
 private static RadarDetectionTrace angle(AirborneRadarProfile p,double az,double el){
  double a=Math.toRadians(az),e=Math.toRadians(el),x=1000*Math.cos(a)*Math.cos(e),y=1000*Math.sin(e),z=1000*Math.sin(a)*Math.cos(e);
  SensorBody body=new SensorBody(42,x,3000+y,z,x*.08,y*.08,z*.08,12,4,12,100,null,false,false,false,"angle");
  SensorSnapshot snapshot=new SensorSnapshot(1,1,1,1,100,123,63,new SensorBody[]{body},SensorHeightGrid.empty(63),new SensorJamSource[0]);
  RadarQuery q=new RadarQuery();q.dimKey=1;q.oy=3000;q.halfAzDeg=p.maxAzHalf;q.halfElDeg=p.maxElHalf;q.elBelowDeg=p.maxElHalf;
  q.maxRange=p.searchCap;q.peakPower=.35;q.gain=18;q.lambda=.03;q.prfHz=8000;q.procGain=p.procGain;q.multiPrf=p.multiPrf;
  q.altObsM=2937;q.worldTick=100;q.worldSeed=123;q.seaLevel=63;q.trace=new RadarDetectionTrace(42);
  RadarKernel.query(snapshot,q);return q.trace;
 }
 private static void angularVolumes(){
  for(int id=3;id<=8;id++){
   AirborneRadarProfile p=AirborneRadarProfile.fromId(id);
   for(int side:new int[]{-1,1}){
    RadarDetectionTrace inside=angle(p,side*(p.maxAzHalf-1),0);
    require(inside.airborneAccepted,"inside_az_"+id+" "+inside.summary());
    require(angle(p,side*(p.maxAzHalf+1),0).reason.equals("az"),"outside_az_"+id);
    require(angle(p,0,side*(p.maxElHalf-1)).airborneAccepted,"inside_el_"+id);
    require(angle(p,0,side*(p.maxElHalf+2)).reason.equals("el"),"outside_el_"+id);
   }
  }
  require(angle(AirborneRadarProfile.N036_BYELKA,110,0).airborneAccepted,"240_degree_rear_quarter");
  require(angle(AirborneRadarProfile.N036_BYELKA,121,0).reason.equals("az"),"240_degree_outer_gate");
 }
 private static RadarDetectionTrace observe(AirborneRadarProfile p,double range,double altitude,double radial){
  double y=63+altitude;
  SensorBody body=new SensorBody(42,range,y,0,radial,0,0,12,4,12,100,null,false,false,false,"probe");
  SensorSnapshot snapshot=new SensorSnapshot(1,1,1,1,100,123,63,new SensorBody[]{body},
      SensorHeightGrid.empty(63),new SensorJamSource[0]);
  RadarQuery q=new RadarQuery();q.dimKey=1;q.ox=0;q.oy=y;q.oz=0;q.headingDeg=0;
  q.pitchDeg=0;q.halfAzDeg=10;q.halfElDeg=6;q.elBelowDeg=6;q.elPattern=RadarQuery.EL_PENCIL;
  q.maxRange=p.searchCap;q.peakPower=.35;q.gain=18;q.lambda=.03;q.prfHz=8000;
  q.procGain=p.procGain;q.multiPrf=p.multiPrf;q.altObsM=altitude;
  q.lookDown=true; // Actual airborne query marks a level +/-6-degree beam as reaching below the horizon.
  q.worldTick=100;q.worldSeed=123;q.seaLevel=63;q.trace=new RadarDetectionTrace(42);
  RadarFrame frame=RadarKernel.query(snapshot,q);
  require(q.trace.matched,"target_missing_from_controlled_snapshot");
  require(q.trace.hasSpan==(frame.spanOf(42)!=null),"trace_disagrees_with_real_kernel_span");
  near(q.trace.range,range,"target_actual_range");
  return q.trace;
 }
 private static void rangeRejected(AirborneRadarProfile p,double range){
  RadarDetectionTrace t=observe(p,range,800,80);
  require(t.reason.equals("range") && !t.hasSpan && !t.airborneAccepted,
      "fit_"+p.id+"_hard_cap_not_enforced_at_"+range);
  require(Double.isNaN(t.snr),"out_of_range_target_reached_signal_formula");
 }
 private static void listed(AirborneRadarProfile p,double range){
  RadarDetectionTrace t=observe(p,range,800,80);
  require(t.hasSpan && t.airborneAccepted,"fit_"+p.id+"_not_listed_in_ideal_case_at_"+range+" "+t.summary());
  near(t.sigma,48,"uncoated_front_face_rcs");
  System.out.println("IDEAL "+AirborneRadarProfile.shortLabelOf(p.id)+" "+t.summary());
 }
 public static void main(String[] args){
  AirborneRadarProfile[] fits={AirborneRadarProfile.ZHUK_ME,AirborneRadarProfile.N011M_BARS,
      AirborneRadarProfile.N035_IRBIS,AirborneRadarProfile.N036_BYELKA};
  require(AirborneRadarProfile.MAX_ID==8 && AirborneRadarProfile.MAX_CANDIDATES==12,"wire_or_candidate_contract");
  angularVolumes();
  for(int id=1;id<=8;id++)require(AirborneRadarProfile.isKnownId(id)
      && AirborneRadarProfile.fromId(id).id==id,"lost_valid_profile_"+id);
  for(int id:new int[]{-1,0,9,255}){
   require(!AirborneRadarProfile.isKnownId(id),"invalid_id_is_known_"+id);
   require(AirborneRadarProfile.fromId(id)==AirborneRadarProfile.MECHANICAL_PD,"invalid_arithmetic_fallback_"+id);
  }
  require(AirborneRadarProfile.labelOf(0).equals("未识别射频天线")
      && AirborneRadarProfile.shortLabelOf(0).equals("RF ?"),"unknown_label_regressed");
  require(AirborneRadarProfile.AESA.interleavedTws && !AirborneRadarProfile.MECHANICAL_PD.interleavedTws
      && !AirborneRadarProfile.SAPFIR_23.interleavedTws && !AirborneRadarProfile.N001.interleavedTws,
      "old_interleaving_capabilities_changed");
  for(int i=0;i<fits.length;i++){
   AirborneRadarProfile p=fits[i];
   require(p.id==i+5,"new_profile_id_order");
   require(p.candidates<=AirborneRadarProfile.MAX_CANDIDATES,"candidate_wire_capacity");
   require(p.interleavedTws==(p.id!=5),"new_interleaved_capability_"+p.id);
   require(p.multiPrf==(p.id!=5),"new_prf_capability_"+p.id);
   require(p.defaultAzHalf<=p.maxAzHalf && p.defaultElHalf<=p.maxElHalf,"default_outside_fit_volume");
   require(p.maxAzHalf<=AirborneScanRaster.AZ_HALF_MAX && p.maxElHalf<=AirborneScanRaster.EL_HALF_MAX,
       "fit_claims_unimplemented_scan_volume");
   rangeRejected(p,p.searchCap+1);
  }
  rangeRejected(AirborneRadarProfile.AESA,10000);
  rangeRejected(AirborneRadarProfile.ZHUK_ME,10000);
  listed(AirborneRadarProfile.N011M_BARS,10000);
  listed(AirborneRadarProfile.N011M_BARS,12000);
  rangeRejected(AirborneRadarProfile.N011M_BARS,14000);
  listed(AirborneRadarProfile.N035_IRBIS,14000);
  listed(AirborneRadarProfile.N036_BYELKA,14000);
  listed(AirborneRadarProfile.N035_IRBIS,16000);
  listed(AirborneRadarProfile.N036_BYELKA,16000);
  RadarDetectionTrace low=observe(AirborneRadarProfile.N036_BYELKA,14000,100,80);
  require(!low.airborneAccepted && low.pd<.28,"long_range_cap_became_guaranteed_detection");
  System.out.println("LOW_ALTITUDE_LIMIT N036 "+low.summary());

  double aesa=observe(AirborneRadarProfile.AESA,3000,100,80).snr;
  double bars=observe(AirborneRadarProfile.N011M_BARS,3000,100,80).snr;
  double irbis=observe(AirborneRadarProfile.N035_IRBIS,3000,100,80).snr;
  double byelka=observe(AirborneRadarProfile.N036_BYELKA,3000,100,80).snr;
  near(bars/aesa,800.0/900.0,"bars_signal_gain_not_applied");
  near(irbis/aesa,1300.0/900.0,"irbis_signal_gain_not_applied");
  near(byelka/aesa,1600.0/900.0,"byelka_signal_gain_not_applied");
  require(byelka>irbis && irbis>aesa && aesa>bars,"existing_aesa_signal_advantage_over_bars_lost");
  System.out.println("SNR_AT_3KM_ALT100 AESA="+aesa+" BARS="+bars+" N035="+irbis+" N036="+byelka);

  double zhukClear=observe(AirborneRadarProfile.ZHUK_ME,3000,100,80).snr;
  double zhukBlind=observe(AirborneRadarProfile.ZHUK_ME,3000,100,120).snr;
  require(zhukBlind<zhukClear*.6,"single_prf_blind_speed_behavior_removed");
  for(AirborneRadarProfile p:new AirborneRadarProfile[]{AirborneRadarProfile.N011M_BARS,
      AirborneRadarProfile.N035_IRBIS,AirborneRadarProfile.N036_BYELKA}){
   near(observe(p,3000,100,120).snr,observe(p,3000,100,80).snr,
       "multi_prf_clear_beam_blind_speed_behavior_"+p.id);
  }
  System.out.println("PASS "+checks+" actual profile/kernel assertions; no MC or physics stubs; no guaranteed range claim");
 }
}
"""


def java_sources(root: Path, package: str, names: tuple[str, ...]) -> list[Path]:
    directory = root / "src/main/java" / Path(*package.split("."))
    return [directory / f"{name}.java" for name in names]


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--baseline-root", type=Path, help="Real a26 integration checkout; hashes checked")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="airborne-tier-probe-") as temp:
        work = Path(temp)
        sources = java_sources(args.root, PACKAGE, PURE) + java_sources(args.root, SENSOR, SOURCES)
        current = compile_probe(work / "current", sources, {
            "SealLoad": SEAL_STUB, "OldTierFingerprint": FINGERPRINT,
            "NewFitTimingProbe": TIMING, "TierKernelProbe": KERNEL,
        })
        print(run(["java", "-cp", str(current), "NewFitTimingProbe"]).stdout.strip())
        print(run(["java", "-cp", str(current), "TierKernelProbe"]).stdout.strip())
        fingerprint = run(["java", "-cp", str(current), "OldTierFingerprint"]).stdout.strip()
        if args.baseline_root:
            old_sources = java_sources(args.baseline_root, PACKAGE, PURE)
            for name, source in zip(PURE, old_sources):
                actual = hashlib.sha256(source.read_bytes()).hexdigest()
                assert actual == BASELINE_HASHES[name], f"Not the fetched {BASELINE_REF} baseline: {source}"
            old = compile_probe(work / "old", old_sources, {"OldTierFingerprint": FINGERPRINT})
            original = run(["java", "-cp", str(old), "OldTierFingerprint"]).stdout.strip()
            assert fingerprint == original, f"Old 1-4 fit behavior changed:\n{original}\nvs\n{fingerprint}"
            print(f"PASS actual {BASELINE_REF} source hashes and old 1-4 overload fingerprints identical")
            print(fingerprint)
            negative = compile_probe(work / "negative", [
                java_sources(args.root, PACKAGE, ("AirborneRadarProfile",))[0],
                java_sources(args.baseline_root, PACKAGE, ("AirborneScanRaster",))[0],
            ], {"NewFitTimingProbe": TIMING})
            result = run(["java", "-cp", str(negative), "NewFitTimingProbe"], check=False)
            assert result.returncode and "actual 16/64/96" in result.stderr, result.stdout + result.stderr
            print("PASS negative control: real a26 raster fails N036 timing (16/64/96 instead of 8/32/48)")
            for name in ("RadarKernelWork", "PropagationChannelWork", "SensorMath", "RadarAltitudeGain"):
                before = java_sources(args.baseline_root, SENSOR, (name,))[0].read_bytes()
                after = java_sources(args.root, SENSOR, (name,))[0].read_bytes()
                assert before == after, f"Unrelated physics source changed: {name}"
            print("PASS radar/propagation/angle/altitude formulas are byte-identical to the baseline sources")
        else:
            print("SKIP real a26 old-fit comparison and negative control; pass --baseline-root")
        for name in PURE:
            directory = current / Path(*PACKAGE.split("."))
            data = (directory / f"{name}.class").read_bytes()
            assert int.from_bytes(data[6:8], "big") == 61, name
            assert not list(directory.glob(f"{name}$*.class")), name
            print(f"PASS {name}: Java 17 top-level class, no emitted inner classes")


if __name__ == "__main__":
    main()
