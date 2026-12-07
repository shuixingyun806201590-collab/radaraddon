#!/usr/bin/env python3
"""Compile the production pure-Java track classes and exercise observation/loss behavior.

Uses the JDK compiler module when a javac launcher or ct.sym is unavailable. Also runs
the same legacy-API contract against the c22af195 baseline as a negative control.
No Forge stubs, live world, network, or repository outputs are needed.
"""

from __future__ import annotations

import argparse
import re
import subprocess
import tempfile
from pathlib import Path


PACKAGE = "com.yourname.radaraddon.radar"
CLASSES = ("AirborneTrackFile", "AirborneTrackSlot", "AirborneTrackQuality", "AirborneRadarProfile",
           "AirborneCaptureState", "RadarObservation")

# Exact pre-change behavior at c22af195: these two small fixtures only serve the
# negative control; production checks always compile the real current sources.
LEGACY_SLOT = r"""
package com.yourname.radaraddon.radar;
public final class AirborneTrackSlot {
 public final long id; public final double x,y,z,vx,vy,vz; public final long tick;
 public final boolean jammed,friend;
 public AirborneTrackSlot(long id,double x,double y,double z,double vx,double vy,double vz,
                          long tick,boolean jammed,boolean friend) {
  this.id=id;this.x=x;this.y=y;this.z=z;this.vx=vx;this.vy=vy;this.vz=vz;
  this.tick=tick;this.jammed=jammed;this.friend=friend;
 }
}
"""
LEGACY_FILE = r"""
package com.yourname.radaraddon.radar;
import java.util.*;
public final class AirborneTrackFile {
 public static final int MEMORY_TICKS=100,MAX_EXTRAP_TICKS=60;
 private final Map<Long,AirborneTrackSlot> slots=new LinkedHashMap<>();
 public void paint(long id,double x,double y,double z,double vx,double vy,double vz,
                   long tick,boolean jammed,boolean friend) {
  slots.put(id,new AirborneTrackSlot(id,x,y,z,vx,vy,vz,tick,jammed,friend));
 }
 public AirborneTrackSlot get(long id){return slots.get(id);}
 public int age(long id,long now){AirborneTrackSlot s=slots.get(id);
  return s==null?-1:(int)Math.max(0L,Math.min(Integer.MAX_VALUE,now-s.tick));}
 public double[] extrapolate(long id,long now){AirborneTrackSlot s=slots.get(id);
  return s==null?null:extrapolate(s,now);}
 public static double[] extrapolate(AirborneTrackSlot s,long now){
  double sec=Math.max(0L,Math.min(MAX_EXTRAP_TICKS,now-s.tick))/20.0;
  return new double[]{s.x+s.vx*sec,s.y+s.vy*sec,s.z+s.vz*sec};}
 public void prune(long now){Iterator<AirborneTrackSlot> it=slots.values().iterator();
  while(it.hasNext()){AirborneTrackSlot s=it.next();if(now-s.tick>MEMORY_TICKS||now<s.tick)it.remove();}}
}
"""

CONTRACT = r"""
import com.yourname.radaraddon.radar.*;
public final class LegacyContractProbe {
 private static int failed;
 private static void require(boolean ok,String name){if(!ok){failed++;System.out.println("FAIL "+name);}}
 public static void main(String[] args){
  AirborneTrackFile unseen=new AirborneTrackFile();
  unseen.paint(1,9000,200,0,100,0,0,10,true,false);
  require(unseen.get(1)==null,"jam_created_target");
  AirborneTrackFile known=new AirborneTrackFile();
  known.paint(2,0,200,0,40,0,0,0,false,false);
  known.paint(2,9000,200,0,400,0,0,10,true,false);
  require(known.extrapolate(2,10)[0]<100,"jam_revealed_hidden_position");
  require(known.age(2,10)==10,"jam_renewed_observation_time");
  AirborneTrackFile coast=new AirborneTrackFile();
  coast.paint(3,0,200,0,40,0,0,0,false,false);
  double x0=coast.extrapolate(3,0)[0],x20=coast.extrapolate(3,20)[0];
  double x40=coast.extrapolate(3,40)[0],x60=coast.extrapolate(3,60)[0];
  require(x20-x0>x40-x20 && x40-x20>x60-x40 && x60>x40,"coast_did_not_slow");
  require(Math.abs(coast.extrapolate(3,140)[0]-x60)<1e-8,"coast_did_not_freeze");
  if(failed>0)throw new AssertionError(failed+" legacy-contract failures");
  System.out.println("PASS legacy-compatible observation and coast contract");
 }
}
"""

BEHAVIOR = r"""
import com.yourname.radaraddon.radar.*;
public final class TrackBehaviorProbe {
 private static int checks;
 private static void require(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}
 private static void near(double a,double b,String name){require(Math.abs(a-b)<1e-7,name);}
 private static boolean observe(AirborneTrackFile f,long tick,double x,float q,boolean jam){
  return f.observe(7,x,200,0,40,0,0,tick,jam,false,q);}
 private static void captures(){
  for(int id=3;id<=8;id++){
   AirborneRadarProfile p=AirborneRadarProfile.fromId(id);
   AirborneTrackFile tracks=new AirborneTrackFile();tracks.setCapturePolicy(p.captureSamples,p.captureMinTicks);
   observe(tracks,0,0,.95f,false);require(tracks.requestCapture(7,0),"capture_request_"+id);
   for(int repeat=0;repeat<10;repeat++)observe(tracks,0,0,.95f,false);
   require(tracks.observation(7,0).captureState!=AirborneCaptureState.TRACKING,"same_tick_is_not_multiple_echoes_"+id);
   int expected=Math.max(p.captureSamples-1,(p.captureMinTicks+p.dwellTicks-1)/p.dwellTicks)*p.dwellTicks;
   int locked=-1;
   for(int tick=p.dwellTicks;tick<=200;tick+=p.dwellTicks){
    observe(tracks,tick,tick*2,.95f,false);
    if(tracks.observation(7,tick).captureState==AirborneCaptureState.TRACKING){locked=tick;break;}
   }
   require(locked==expected,"capture_dwell_schedule_"+id+" actual="+locked+" expected="+expected);
   System.out.println("CAPTURE profile="+id+" ideal_ticks="+locked+" dwell="+p.dwellTicks);
  }
 }
 public static void main(String[] args){
  captures();
  AirborneTrackFile f=new AirborneTrackFile();
  f.setRevisitTicks(80);
  require(observe(f,100,0,.9f,false),"reliable_sample_not_accepted");
  require(f.get(7).hasReliable,"reliable_flag_missing");
  require(AirborneTrackQuality.state(f.get(7),180)==AirborneTrackQuality.LIVE,
          "normal_full_scan_was_marked_lost");
  require(!observe(f,110,1000,.3f,false),"weak_sample_renewed_lock");
  double weak=f.extrapolate(7,110)[0];
  require(weak>20 && weak<40,"weak_correction_not_bounded_or_not_applied");
  require(f.age(7,110)==10 && f.get(7).lastReliableTick==100,"weak_reset_reliable_age");
  require(AirborneTrackQuality.state(f.get(7),110)==AirborneTrackQuality.WEAK,"weak_state_missing");
  long anchor=f.get(7).tick,observed=f.get(7).observedTick;
  double beforeJam=f.extrapolate(7,120)[0];
  require(!observe(f,120,9000,.95f,true),"jam_sample_accepted");
  near(f.extrapolate(7,120)[0],beforeJam,"jam_shifted_estimate");
  require(f.get(7).tick==anchor && f.get(7).observedTick==observed,"jam_changed_anchor");
  require(AirborneTrackQuality.state(f.get(7),120)==AirborneTrackQuality.COAST,"jam_not_coasting");
  require(!observe(f,105,-500,.95f,false),"old_sample_accepted");
  require(f.age(7,120)==20,"old_sample_reset_age");
  for(long t=130;t<=160;t+=10)observe(f,t,t*100,.3f,false);
  double frozen=f.extrapolate(7,160)[0];
  for(long t=170;t<260;t+=10){
   observe(f,t,t*100,.3f,false);
   near(f.extrapolate(7,t)[0],frozen,"weak_return_restarted_frozen_motion");
   require(f.get(7).lastReliableTick==100,"weak_extended_last_reliable_tick");
  }
  require(AirborneTrackQuality.state(f.get(7),240)==AirborneTrackQuality.FROZEN,"frozen_state_missing");
  float fadeEarly=AirborneTrackQuality.confidence(f.get(7),230);
  float fadeLate=AirborneTrackQuality.confidence(f.get(7),259);
  require(fadeEarly>fadeLate && fadeLate>0,"stale_track_did_not_fade");
  near(AirborneTrackQuality.confidence(f.get(7),260),0,"expired_confidence_not_zero");
  for(long t=260;t<=500;t+=10){observe(f,t,t*100,.3f,false);f.prune(t);
   require(f.get(7)==null,"expired_weak_track_recreated_itself");}
  require(observe(f,510,700,.8f,false),"reliable_reacquisition_blocked");
  near(f.extrapolate(7,510)[0],700,"reacquisition_did_not_refresh_position");
  require(f.age(7,510)==0,"reacquisition_age_not_reset");

  AirborneTrackFile tentative=new AirborneTrackFile();
  require(!observe(tentative,0,10,.3f,false),"initial_weak_return_became_reliable");
  require(tentative.get(7)!=null && !tentative.get(7).hasReliable,"initial_weak_echo_missing");
  tentative.prune(160);
  require(!observe(tentative,170,999,.3f,false) && tentative.get(7)==null,
          "pruned_tentative_track_recreated");
  tentative.clear();
  observe(tentative,180,55,.3f,false);
  require(tentative.get(7)!=null,"explicit_reset_did_not_clear_retirement");
  require(!tentative.observe(9,Double.NaN,0,0,0,0,0,190,false,false,1),"invalid_position_accepted");
  require(tentative.observe(10,1,2,3,0,0,0,190,true,true,0),"friendly_iff_observation_blocked");
  AirborneTrackFile marginal=new AirborneTrackFile();
  require(!observe(marginal,0,10,.05f,false) && marginal.get(7)==null,
          "sub_minimum_lucky_echo_created_track");
  require(!observe(marginal,10,10,.28f,false) && marginal.get(7)!=null
          && !marginal.get(7).hasReliable,"listed_point_28_echo_missing_or_confirmed");
  require(AirborneTrackQuality.state(marginal.get(7),10)==AirborneTrackQuality.WEAK
          && AirborneTrackQuality.confidence(marginal.get(7),10)>0f,
          "listed_point_28_echo_not_visible_as_weak");
  near(AirborneTrackQuality.fromEcho(.3f,1f,true,false),.3f,"lucky_pdpass_promoted_weak_echo");
  near(AirborneTrackQuality.fromEcho(.99f,1f,true,true),0,"jam_confidence_not_suppressed");
  require(AirborneTrackQuality.coastSeconds(.5)>AirborneTrackQuality.coastSeconds(.25),
          "fractional_prediction_did_not_advance");
  require(AirborneTrackQuality.coastSeconds(20.5)>AirborneTrackQuality.coastSeconds(20.25),
          "fractional_prediction_stalled_in_deceleration");
  near(AirborneTrackQuality.coastSeconds(60.5),AirborneTrackQuality.coastSeconds(60L),
       "fractional_prediction_moved_after_freeze");

  AirborneTrackFile antenna=new AirborneTrackFile();
  observe(antenna,100,25,.9f,false);
  antenna.observe(8,5,6,7,1,2,3,100,false,true,1f);
  AirborneTrackSlot beforeLoss=antenna.get(7),friendly=antenna.get(8);
  double lossPosition=antenna.extrapolate(7,110)[0];
  antenna.loseObservations();
  AirborneTrackSlot lost=antenna.get(7);
  require(lost.quality==0f && !lost.jammed,"receiver_loss_faked_jam_or_kept_quality");
  require(lost.tick==beforeLoss.tick && lost.lastReliableTick==beforeLoss.lastReliableTick
          && lost.observedTick==beforeLoss.observedTick,"receiver_loss_renewed_track_time");
  near(antenna.extrapolate(7,110)[0],lossPosition,"receiver_loss_changed_estimated_position");
  require(AirborneTrackQuality.state(lost,110)==AirborneTrackQuality.COAST,"receiver_loss_stayed_live");
  require(AirborneTrackQuality.state(lost,160)==AirborneTrackQuality.FROZEN,"receiver_loss_did_not_freeze");
  require(antenna.get(8)==friendly,"receiver_loss_changed_friendly_track");
  observe(antenna,170,9000,.95f,true);
  antenna.loseObservations();
  require(!antenna.get(7).jammed && antenna.age(7,170)==70,"receiver_loss_kept_old_jam_or_renewed_age");
  antenna.prune(260);
  require(antenna.get(7)==null,"receiver_loss_extended_ttl");

  AirborneTrackFile schedule=new AirborneTrackFile();
  schedule.setRevisitTicks(40);
  observe(schedule,100,25,.9f,false);
  schedule.setRevisitTicks(60);
  require(AirborneTrackQuality.state(schedule.get(7),160)==AirborneTrackQuality.LIVE,
          "mixed_schedule_kept_old_short_revisit_grace");
  require(schedule.age(7,160)==60 && schedule.get(7).tick==100
          && schedule.get(7).observedTick==100,"schedule_change_renewed_observation_time");
  near(schedule.extrapolate(7,170)[0],schedule.extrapolate(7,160)[0],
       "longer_revisit_grace_restarted_frozen_motion");

  require(AirborneTrackFile.MEMORY_TICKS==160 && AirborneTrackFile.COAST_TICKS==60,"shared_time_constants_changed");
  require(AirborneRadarProfile.fromId(2)==AirborneRadarProfile.AESA,"aesa_profile_id");
  require(AirborneRadarProfile.fromId(3)==AirborneRadarProfile.SAPFIR_23,"sapfir_profile_id");
  require(AirborneRadarProfile.fromId(4)==AirborneRadarProfile.N001,"n001_profile_id");
  require(AirborneRadarProfile.fromId(0)==AirborneRadarProfile.MECHANICAL_PD,"unknown_profile_fallback");
  require(AirborneRadarProfile.fromId(AirborneRadarProfile.MAX_ID+1)==AirborneRadarProfile.MECHANICAL_PD
          && AirborneRadarProfile.fromId(255)==AirborneRadarProfile.MECHANICAL_PD,"invalid_profile_fallback");
  require(AirborneRadarProfile.labelOf(0).equals("未识别射频天线")
          && AirborneRadarProfile.shortLabelOf(0).equals("RF ?"),"unknown_profile_label_claimed_pd");
  AirborneRadarProfile s=AirborneRadarProfile.SAPFIR_23,a=AirborneRadarProfile.AESA;
  require(s.procGain<a.procGain && !s.multiPrf && a.multiPrf,"profile_signal_tiers_not_distinct");
  require(s.dwellTicks>a.dwellTicks && s.candidates<a.candidates,"profile_scan_tiers_not_distinct");
  require(s.defaultAzHalf<=s.maxAzHalf && s.defaultElHalf<=s.maxElHalf,"sapfir_volume_outside_limits");
  require(AirborneRadarProfile.labelOf(3).equals("机载雷达"),"sapfir_label_missing");
  require(AirborneRadarProfile.shortLabelOf(1).equals("PD")
          && AirborneRadarProfile.shortLabelOf(2).equals("AESA")
          && AirborneRadarProfile.shortLabelOf(3).equals("SAPFIR-23")
          && AirborneRadarProfile.shortLabelOf(4).equals("N001"),"compact_profile_labels");
  AirborneRadarProfile n=AirborneRadarProfile.N001;
  require(AirborneRadarProfile.labelOf(4).equals("倒卡雷达"),"n001_label");
  require(n.procGain==360 && !n.multiPrf && n.searchCap==8000 && n.lockRange==3300,
          "n001_gameplay_signal_contract");
  require(n.candidates==4 && n.dwellTicks==15 && n.defaultAzHalf==60 && n.defaultElHalf==25
          && n.maxAzHalf==60 && n.maxElHalf==25,"n001_gameplay_scan_contract");
  AirborneTrackFile n001=new AirborneTrackFile();n001.setRevisitTicks(5*n.dwellTicks);
  observe(n001,100,0,.9f,false);
  require(AirborneTrackQuality.state(n001.get(7),175)==AirborneTrackQuality.LIVE,
          "n001_normal_max_volume_revisit_marked_lost");
  near(n001.extrapolate(7,175)[0],n001.extrapolate(7,160)[0],"n001_grace_moved_after_freeze");
  AirborneTrackFile bounded=new AirborneTrackFile();
  for(long id=1000;id<3048;id++)bounded.observe(id,0,200,0,0,0,0,0,false,false,.3f);
  bounded.prune(160);
  try {
   var field=AirborneTrackFile.class.getDeclaredField("retired");field.setAccessible(true);
   require(((java.util.Set<?>)field.get(bounded)).size()<=1024,"retired_ids_grew_without_bound");
  } catch(ReflectiveOperationException e){throw new AssertionError(e);}
  require(!bounded.observe(3047,9000,200,0,0,0,0,170,false,false,.3f) && bounded.get(3047)==null,
          "retirement_bound_broke_recent_weak_ttl");
  System.out.println("PASS "+checks+" observation/loss/profile assertions");
 }
}
"""


def run(args: list[str], *, check: bool = True) -> subprocess.CompletedProcess[str]:
    result = subprocess.run(args, text=True, capture_output=True)
    if check and result.returncode:
        raise RuntimeError(" ".join(args) + "\n" + result.stdout + result.stderr)
    return result


def compile_probe(work: Path, sources: list[Path], harnesses: dict[str, str]) -> Path:
    output = work / "classes"
    output.mkdir(parents=True)
    for name, content in harnesses.items():
        path = work / f"{name}.java"
        path.write_text(content, encoding="utf-8")
        sources.append(path)
    run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8",
         "-source", "17", "-target", "17", "-d", str(output), *(str(p) for p in sources)])
    return output


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--baseline-root", type=Path,
                        help="Compile the two original classes from an actual c22af195 checkout instead of fixtures")
    args = parser.parse_args()
    source_dir = args.root / "src/main/java" / Path(*PACKAGE.split("."))
    with tempfile.TemporaryDirectory(prefix="airborne-track-probe-") as tmp:
        work = Path(tmp)
        current = work / "current"
        current.mkdir()
        output = compile_probe(current, [source_dir / f"{name}.java" for name in CLASSES],
                               {"LegacyContractProbe": CONTRACT, "TrackBehaviorProbe": BEHAVIOR})
        for name in ("LegacyContractProbe", "TrackBehaviorProbe"):
            print(run(["java", "-cp", str(output), name]).stdout.strip())
        emitted = output / Path(*PACKAGE.split("."))
        assert not list(emitted.glob("*$*.class")), "production classes unexpectedly contain inner classes"
        for name in CLASSES:
            data = run(["java", "-m", "jdk.jdeps/com.sun.tools.javap.Main", "-classpath", str(output),
                        "-v", f"{PACKAGE}.{name}"]).stdout
            flags = re.search(r"^\s*flags:.*$", data, re.MULTILINE)
            assert "major version: 61" in data, f"{name}: not Java 17 bytecode"
            assert flags and all(flag in flags[0] for flag in ("ACC_PUBLIC", "ACC_FINAL", "ACC_SUPER")), name
            print(f"PASS class flags {name}: major 61, public final top-level")

        legacy = work / "legacy"
        legacy.mkdir()
        legacy_sources = []
        for name, content in (("AirborneTrackSlot", LEGACY_SLOT), ("AirborneTrackFile", LEGACY_FILE)):
            if args.baseline_root:
                original = args.baseline_root / "src/main/java" / Path(*PACKAGE.split(".")) / f"{name}.java"
                content = original.read_text(encoding="utf-8")
            source = legacy / f"{name}.java"
            source.write_text(content, encoding="utf-8")
            legacy_sources.append(source)
        old_output = compile_probe(legacy, legacy_sources, {"LegacyContractProbe": CONTRACT})
        negative = run(["java", "-cp", str(old_output), "LegacyContractProbe"], check=False)
        assert negative.returncode != 0, "negative control unexpectedly passed; regression probe is ineffective"
        for failure in ("jam_created_target", "jam_revealed_hidden_position", "jam_renewed_observation_time",
                        "coast_did_not_slow"):
            assert f"FAIL {failure}" in negative.stdout, f"old-code counterexample missing: {failure}"
        origin = "checkout" if args.baseline_root else "fixture"
        print(f"PASS old-code negative control ({origin}): jam creates/leaks/renews, coasting stays linear (4 failures reproduced)")


if __name__ == "__main__":
    main()
