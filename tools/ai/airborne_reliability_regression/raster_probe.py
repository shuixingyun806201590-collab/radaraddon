#!/usr/bin/env python3
"""Exercise the actual pure raster/scheduler/profile classes, without Minecraft stubs."""

from __future__ import annotations

import argparse
import subprocess
import tempfile
from pathlib import Path


PACKAGE = "com.yourname.radaraddon.radar"

LEGACY = r"""
import com.yourname.radaraddon.radar.AirborneScanRaster;
public final class LegacyRasterProbe {
 public static void main(String[] args){
  int h=1;
  for(float az:new float[]{10,20,30,45,60})for(float el:new float[]{5,10,15,20,30}){
   h=31*h+AirborneScanRaster.frameTicks(az,el);
   for(long t=-21;t<121;t+=7){
    h=31*h+(AirborneScanRaster.dwellStart(t)?1:0);
    for(float v:AirborneScanRaster.dwell(t,az,el))h=31*h+Float.floatToIntBits(v);
    for(float v:AirborneScanRaster.beamAt(t+.375,az,el))h=31*h+Float.floatToIntBits(v);
   }
  }
  System.out.println("legacy-raster-fingerprint="+h);
 }
}
"""

BEHAVIOR = r"""
import com.yourname.radaraddon.radar.*;
import java.util.*;
public final class RasterScheduleProbe {
 private static int checks;
 private static void require(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}
 private static void near(double a,double b,String name){require(Math.abs(a-b)<1e-6,name);}
 public static void main(String[] args){
  require(AirborneScanRaster.frameTicks(60,20)==40,"default_frame_changed");
  require(AirborneScanRaster.frameTicks(45,15,20)==60,"sapfir_default_frame");
  require(AirborneScanRaster.frameTicks(45,20,20)==80,"sapfir_max_frame");
  AirborneRadarProfile n001=AirborneRadarProfile.N001;
  require(n001.dwellTicks==15 && AirborneScanRaster.dwellStart(15,n001.dwellTicks)
          && !AirborneScanRaster.dwellStart(10,n001.dwellTicks),"n001_15_tick_dwell");
  require(AirborneScanRaster.bars(n001.defaultElHalf)==5
          && AirborneScanRaster.frameTicks(n001.defaultAzHalf,n001.defaultElHalf,n001.dwellTicks)==75,
          "n001_default_5_bar_75_tick_frame");
  require(AirborneScanRaster.bars(n001.maxElHalf)==5
          && AirborneScanRaster.frameTicks(n001.maxAzHalf,n001.maxElHalf,n001.dwellTicks)==75,
          "n001_max_5_bar_75_tick_frame");
  for(float el:new float[]{n001.defaultElHalf,n001.maxElHalf}){
   int frame=AirborneScanRaster.frameTicks(n001.maxAzHalf,el,n001.dwellTicks);
   Set<Integer> n001Bars=new LinkedHashSet<>();
   for(long t=0;t<frame;t+=n001.dwellTicks){
    float[] cell=AirborneScanRaster.dwell(t,n001.maxAzHalf,el,n001.dwellTicks);
    n001Bars.add((int)cell[4]);
    float[] continuous=AirborneScanRaster.beamAt(t+.5,n001.maxAzHalf,el,n001.dwellTicks);
    require(continuous[2]==cell[4],"n001_client_server_bar_alignment");
   }
   require(n001Bars.size()==AirborneScanRaster.bars(el),"n001_missing_scan_bar");
  }
  require(AirborneScanRaster.dwellStart(10) && !AirborneScanRaster.dwellStart(10,20)
          && AirborneScanRaster.dwellStart(20,20),"profile_dwell_interval");
  require(!AirborneScanSchedule.trackDwell(19,10) && AirborneScanSchedule.trackDwell(20,10)
          && AirborneScanSchedule.trackDwell(29,10) && !AirborneScanSchedule.trackDwell(30,10),"track_slot_boundaries");
  near(AirborneScanSchedule.searchTick(20.25,10),20,"search_clock_not_frozen");
  near(AirborneScanSchedule.searchTick(29.75,10),20,"search_clock_advanced_during_track");
  near(AirborneScanSchedule.searchTick(30.25,10),20.25,"search_clock_did_not_resume");
  near(AirborneScanSchedule.searchTick(-.5,10),0,"negative_phase_not_continuous");
  near(AirborneScanSchedule.searchTick(Double.NaN,10),0,"nonfinite_ui_clock");
  float[] held1=AirborneScanRaster.beamAt(AirborneScanSchedule.searchTick(20.25,10),60,20,10);
  float[] held2=AirborneScanRaster.beamAt(AirborneScanSchedule.searchTick(29.75,10),60,20,10);
  require(Arrays.equals(held1,held2),"ui_search_beam_did_not_hold");

  List<float[]> cells=new ArrayList<>();List<Integer> bars=new ArrayList<>();int search=0,track=0;
  for(long t=0;t<60;t++){
   if(!AirborneScanRaster.dwellStart(t,10))continue;
   if(AirborneScanSchedule.trackDwell(t,10)){track++;continue;}
   search++;float[] cell=AirborneScanRaster.dwell((long)AirborneScanSchedule.searchTick(t,10),60,20,10);
   cells.add(cell);bars.add((int)cell[4]);
  }
  require(search==4 && track==2 && search+track==6,"query_budget_or_two_to_one_ratio");
  require(bars.equals(List.of(0,1,2,3)),"mixed_scan_skipped_or_repeated_search_bar");
  for(float az=-60;az<=60;az+=15)for(float el=-20;el<=20;el+=5){
   boolean covered=false;for(float[] cell:cells)covered|=AirborneScanRaster.covers(cell,az,el);
   require(covered,"nominal_search_volume_has_hole_at_"+az+"_"+el);
  }

  for(int dwell:new int[]{8,10,12,15,20})for(int count:new int[]{1,2,3,4,5,6}){
   int frame=count*dwell,limit=AirborneScanSchedule.mixedFrameTicks(frame,dwell),worst=0;
   long[] seen=new long[count];Arrays.fill(seen,-1);
   for(long t=0;t<frame*12L;t+=dwell){
    if(AirborneScanSchedule.trackDwell(t,dwell))continue;
    int slot=(int)(((long)AirborneScanSchedule.searchTick(t,dwell)/dwell)%count);
    if(seen[slot]>=0){int gap=(int)(t-seen[slot]);worst=Math.max(worst,gap);require(gap<=limit,"revisit_budget_underestimated");}
    seen[slot]=t;
   }
   require(worst==limit,"mixed_frame_bound_is_not_attained");
  }
  require(AirborneScanSchedule.mixedFrameTicks(40,10)==60,"aesa_mixed_revisit");
  require(AirborneScanSchedule.mixedFrameTicks(30,10)==50,"odd_search_frame_revisit");
  require(AirborneScanRaster.dwellStart(0,0),"invalid_dwell_should_not_divide_by_zero");
  require(AirborneRadarProfile.SAPFIR_23.dwellTicks==20 && AirborneRadarProfile.AESA.dwellTicks==10,
          "profile_schedule_contract");
  float[] azTargets={45,60,75,90,105,120},elTargets={20,25,30,35,45,60};
  for(int id=3;id<=8;id++){
   var fit=AirborneRadarProfile.fromId(id);
   near(fit.maxAzHalf,azTargets[id-3],"tier_horizontal_"+id);
   near(fit.maxElHalf,elTargets[id-3],"tier_vertical_"+id);
   near(fit.defaultAzHalf,fit.maxAzHalf,"fresh_default_sector_"+id);
   require(fit.captureSamples>=2,"capture_still_requires_distinct_echoes");
   int full=AirborneScanRaster.frameTicks(fit.maxAzHalf,fit.maxElHalf,fit.dwellTicks);
   require((fit.interleavedTws?AirborneScanSchedule.mixedFrameTicks(full,fit.dwellTicks):full)<160,"search_revisit_before_memory_expiry");
  }
  require(AirborneScanRaster.clampAzHalf(120)==120&&AirborneScanRaster.clampElHalf(60)==60,"wide_network_limits");
  int[] normalFrames={72,72,60,48},wideFrames={72,72,60,48};
  for(int id=5;id<=8;id++){
   AirborneRadarProfile fit=AirborneRadarProfile.fromId(id);
   require(AirborneScanRaster.frameTicks(fit.defaultAzHalf,fit.defaultElHalf,fit.dwellTicks)==normalFrames[id-5],
           "new_fit_default_frame_"+id);
   require(AirborneScanRaster.frameTicks(fit.maxAzHalf,fit.maxElHalf,fit.dwellTicks)==wideFrames[id-5],
           "new_fit_max_frame_"+id);
   for(float[] volume:new float[][]{{10,5},{fit.defaultAzHalf,fit.defaultElHalf},{fit.maxAzHalf,fit.maxElHalf}}){
    float az=volume[0],el=volume[1];int count=AirborneScanRaster.bars(el);
    int frame=AirborneScanRaster.frameTicks(az,el,fit.dwellTicks);
    int limit=fit.interleavedTws?AirborneScanSchedule.mixedFrameTicks(frame,fit.dwellTicks):frame;
    List<float[]> fitCells=new ArrayList<>();List<Integer> fitBars=new ArrayList<>();int queries=0;
    for(long t=0;t<limit && fitBars.size()<count;t++){
     if(!AirborneScanRaster.dwellStart(t,fit.dwellTicks))continue;
     queries++;
     if(fit.interleavedTws && AirborneScanSchedule.trackDwell(t,fit.dwellTicks)){
      near(AirborneScanSchedule.searchTick(t+.01,fit.dwellTicks),
           AirborneScanSchedule.searchTick(t+fit.dwellTicks-.01,fit.dwellTicks),"new_fit_search_clock_moved_in_track");
      continue;
     }
     double logical=fit.interleavedTws?AirborneScanSchedule.searchTick(t,fit.dwellTicks):t;
     float[] cell=AirborneScanRaster.dwell((long)logical,az,el,fit.dwellTicks);
     fitCells.add(cell);fitBars.add((int)cell[4]);
     double render=fit.interleavedTws?AirborneScanSchedule.searchTick(t+.5,fit.dwellTicks):t+.5;
     require(AirborneScanRaster.beamAt(render,az,el,fit.dwellTicks)[2]==cell[4],"new_fit_ui_query_bar_mismatch");
    }
    require(fitBars.size()==count && queries<=limit/fit.dwellTicks,"new_fit_frame_incomplete_or_exceeded_query_budget");
    for(int bar=0;bar<count;bar++)require(fitBars.get(bar)==bar,"new_fit_search_bar_skipped_or_repeated");
    for(float azOff=-az;azOff<=az;azOff+=5)for(float elOff=-el;elOff<=el;elOff+=5){
     boolean hit=false;for(float[] cell:fitCells)hit|=AirborneScanRaster.covers(cell,azOff,elOff);
     require(hit,"new_fit_volume_hole_"+id+"_"+azOff+"_"+elOff);
    }
   }
  }
  require(AirborneScanRaster.frameTicks(10,5,8)==8,"n036_narrow_volume_slower_than_default_aesa");
  System.out.println("PASS "+checks+" production-raster/schedule assertions; mixed search bars "+bars+"; 4 search + 2 track / 60 ticks");
 }
}
"""


def run(command: list[str]) -> subprocess.CompletedProcess[str]:
    result = subprocess.run(command, text=True, capture_output=True)
    if result.returncode:
        raise RuntimeError(" ".join(command) + "\n" + result.stdout + result.stderr)
    return result


def compile_at(work: Path, sources: list[Path], harnesses: dict[str, str]) -> Path:
    output = work / "classes"
    output.mkdir(parents=True)
    for name, code in harnesses.items():
        path = work / f"{name}.java"
        path.write_text(code, encoding="utf-8")
        sources.append(path)
    run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8",
         "-source", "17", "-target", "17", "-d", str(output), *(str(p) for p in sources)])
    return output


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--baseline-root", type=Path, help="Original checkout used to verify unchanged old raster APIs")
    args = parser.parse_args()
    source_dir = args.root / "src/main/java" / Path(*PACKAGE.split("."))
    with tempfile.TemporaryDirectory(prefix="airborne-raster-probe-") as temp:
        work = Path(temp)
        current = compile_at(work / "current", [source_dir / f"{name}.java" for name in
                             ("AirborneScanRaster", "AirborneScanSchedule", "AirborneRadarProfile")],
                             {"LegacyRasterProbe": LEGACY, "RasterScheduleProbe": BEHAVIOR})
        print(run(["java", "-cp", str(current), "RasterScheduleProbe"]).stdout.strip())
        fingerprint = next(line for line in run(["java", "-cp", str(current), "LegacyRasterProbe"]).stdout.splitlines()
                           if line.startswith("legacy-raster-fingerprint="))
        if args.baseline_root:
            old_source = args.baseline_root / "src/main/java" / Path(*PACKAGE.split(".")) / "AirborneScanRaster.java"
            old = compile_at(work / "legacy", [old_source], {"LegacyRasterProbe": LEGACY})
            original = next(line for line in run(["java", "-cp", str(old), "LegacyRasterProbe"]).stdout.splitlines()
                            if line.startswith("legacy-raster-fingerprint="))
            assert fingerprint == original, f"old API behavior changed: {original} -> {fingerprint}"
            print("PASS current and supplied baseline old raster API fingerprints identical: " + fingerprint)
        else:
            print("SKIP original-checkout comparison; pass --baseline-root to enable it")
        for name in ("AirborneScanRaster", "AirborneScanSchedule"):
            data = (current / Path(*PACKAGE.split(".")) / f"{name}.class").read_bytes()
            assert int.from_bytes(data[6:8], "big") == 61, name
            assert not list((current / Path(*PACKAGE.split("."))).glob(f"{name}$*.class")), name
            print(f"PASS {name}: Java 17 top-level class, no emitted inner classes")


if __name__ == "__main__":
    main()
