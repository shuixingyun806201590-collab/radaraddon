#!/usr/bin/env python3
"""Execute the production receiver-observation/capture contract independently of the BE.

Compiles complete TrackFile/Slot/Quality/Observation/CaptureState/Profile and Target
sources. Vec3 is only a value-container boundary fixture for Target. No capture,
filter, motion, clock, or error algorithm is rewritten in the test harness.
This does not run the live sensor query, fire-control BE, weapon guidance or Forge.
"""
from __future__ import annotations

import argparse
import tempfile
from pathlib import Path

from track_probe import compile_probe, run


VECTOR = r"""
package net.minecraft.world.phys;
public final class Vec3 {
 public static final Vec3 ZERO=new Vec3(0,0,0);
 public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
}
"""

HARNESS = r"""
import com.yourname.radaraddon.radar.*;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import net.minecraft.world.phys.Vec3;

public final class ObservationContractProbe {
 private static int checks;
 private static int failedGroups;
 private static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
 private static void near(double actual,double expected,String message){
  check(Math.abs(actual-expected)<1e-6,message+": "+actual+" != "+expected);
 }
 private static boolean sample(AirborneTrackFile file,long id,long tick,float q,double margin){
  return file.observe(id,tick*2,200,20,40,0,0,tick,false,false,q,margin,0,0);
 }
 private static RadarObservation picture(AirborneTrackFile file,long tick){
  RadarObservation value=file.observation(7,tick);check(value!=null,"expected target picture at "+tick);return value;
 }
 private static AirborneTrackFile confirmed(){
  AirborneTrackFile file=new AirborneTrackFile();file.setSourceKey(11);file.setCapturePolicy(3,20);
  check(sample(file,7,1000,.95f,3),"seed reliable observation");
  check(file.requestCapture(7,1000),"request current observation");
  sample(file,7,1010,.95f,3);sample(file,7,1020,.95f,3);
  check(picture(file,1020).stable(),"fixture earns actual capture from three measured ticks and twenty ticks");
  return file;
 }

 private static void captureConfirmation(){
  AirborneTrackFile file=new AirborneTrackFile();file.setSourceKey(21);file.setCapturePolicy(3,20);
  check(!file.requestCapture(7,1000)&&!file.requestCapture(0,1000),"unobserved IDs cannot start capture");
  sample(file,7,1000,.95f,3);
  RadarObservation candidate=picture(file,1000);
  check(candidate.captureState==AirborneCaptureState.CANDIDATE&&candidate.fresh()&&!candidate.stable(),
      "fresh high quality candidate is not a firing solution");
  near(candidate.captureProgress,0,"candidate progress is zero");
  check(!file.requestCapture(7,999),"future observation cannot be requested in an earlier tick");
  check(file.requestCapture(7,1000),"visible candidate accepts capture request");
  for(int i=0;i<20;i++){
   check(!sample(file,7,1000,.99f,9),"duplicate measured tick is not a new confirmation "+i);
   check(!picture(file,1000).stable(),"same tick cannot complete capture "+i);
  }
  sample(file,7,1001,.95f,3);sample(file,7,1002,.95f,3);
  RadarObservation acquiring=picture(file,1002);
  check(acquiring.captureState==AirborneCaptureState.ACQUIRING&&!acquiring.stable(),"sample count alone cannot skip capture duration");
  near(acquiring.captureProgress,.1,"progress reflects actual observed duration");
  check(!picture(file,1020).stable(),"waiting without another measured sample cannot advance confirmation");
  check(file.requestCapture(7,1010),"repeat operator request is idempotent");
  sample(file,7,1020,.95f,3);
  check(picture(file,1020).stable(),"enough different ticks and measured duration complete capture");
  near(picture(file,1020).captureProgress,1,"confirmed capture progress");
  file.setCapturePolicy(3,20);check(picture(file,1020).stable(),"unchanged policy does not reset a stable receiver");
  file.releaseCapture(999);check(picture(file,1020).stable(),"releasing another ID does not unlock current receiver");
  file.releaseCapture(7);
  check(picture(file,1020).captureState==AirborneCaptureState.CANDIDATE&&!picture(file,1020).stable(),"release preserves contact but removes stable capture");

  AirborneTrackFile delayed=new AirborneTrackFile();delayed.setCapturePolicy(3,20);
  sample(delayed,7,1000,.3f,.4);delayed.requestCapture(7,1000);
  sample(delayed,7,1100,.95f,3);sample(delayed,7,1101,.95f,3);sample(delayed,7,1102,.95f,3);
  check(!picture(delayed,1102).stable(),"waiting for a first good echo is not twenty ticks of continuous confirmation");
  sample(delayed,7,1120,.95f,3);
  check(picture(delayed,1120).stable(),"delayed first usable echo can earn capture after a real confirmation interval");
 }

 private static void lossAndRecovery(){
  AirborneTrackFile file=confirmed();
  RadarObservation before=picture(file,1020);
  check(!sample(file,7,1030,.3f,.4),"weak sample does not renew reliable observation");
  RadarObservation weak=picture(file,1030);
  check(!weak.stable()&&!weak.fresh()&&weak.captureProgress==0,"weak return resets capture progress");
  check(weak.measurementTick==1030&&weak.reliableTick==1020&&weak.ageTicks==10,"weak correction does not renew reliable lifetime");
  double predicted=picture(file,1040).x;
  file.observe(7,900000,900000,900000,9000,9000,9000,1040,true,false,1,100,1,1);
  RadarObservation jam=picture(file,1040);
  check(jam.captureState==AirborneCaptureState.MEMORY&&jam.jammed&&!jam.fresh()&&!jam.stable(),"suppression retains inertial memory only");
  near(jam.x,predicted,"suppressed raw coordinates never move the stored estimate");
  check(jam.measurementTick==1030&&jam.reliableTick==1020,"suppression cannot redate observation");
  sample(file,7,1041,.99f,100);
  RadarObservation restored=picture(file,1041);
  check(restored.fresh()&&!restored.stable()&&restored.captureState==AirborneCaptureState.ACQUIRING,
      "high-margin burn recovery is a new acquisition, not immediate stable guidance");
  sample(file,7,1050,.99f,100);
  check(!picture(file,1050).stable(),"burn recovery still needs continuous confirmation duration");
  sample(file,7,1061,.99f,100);
  check(picture(file,1061).stable(),"burn recovery may become stable only after new confirmed samples");

  AirborneTrackFile loss=confirmed();RadarObservation last=picture(loss,1020);
  loss.loseObservations();RadarObservation off=picture(loss,1030);
  check(off.captureState==AirborneCaptureState.MEMORY&&!off.jammed&&!off.stable(),"receiver loss is memory without fabricated jamming");
  check(off.measurementTick==last.measurementTick&&off.reliableTick==last.reliableTick,"receiver loss does not renew timestamps");
  near(off.x,last.at(1030).x,"receiver loss preserves only measured extrapolation");
  sample(loss,7,1100,.95f,3);sample(loss,7,1101,.95f,3);sample(loss,7,1102,.95f,3);
  check(!picture(loss,1102).stable(),"restoring power cannot spend time off as capture duration");
  sample(loss,7,1120,.95f,3);check(picture(loss,1120).stable(),"receiver recovery can reacquire normally");

  AirborneTrackFile gap=confirmed();
  check(picture(gap,1081).captureState==AirborneCaptureState.MEMORY,"freshness gap before another return is memory");
  sample(gap,7,1090,.95f,3);sample(gap,7,1091,.95f,3);sample(gap,7,1092,.95f,3);
  check(!picture(gap,1092).stable(),"a gap beyond receiver freshness resets sustained capture");
  sample(gap,7,1110,.95f,3);check(picture(gap,1110).stable(),"capture resumes after a new measured interval");
  AirborneTrackFile lowMargin=confirmed();sample(lowMargin,7,1030,.99f,.9);
  check(!picture(lowMargin,1030).fresh()&&!picture(lowMargin,1030).stable(),"high apparent confidence cannot bypass actual echo margin");
 }

 private static void clocksAndMemory(){
  AirborneTrackFile file=confirmed();RadarObservation anchor=picture(file,1020);
  check(anchor.at(1020)==anchor,"same evaluation tick retains immutable snapshot");
  for(int age:new int[]{0,1,10,20,40,59,60,61,100,159,160,1000}){
   RadarObservation direct=anchor.at(1020+age),chained=anchor.at(1025).at(1035).at(1020+age);
   near(chained.x,direct.x,"at chains never apply extrapolation twice "+age);
   near(chained.vx,direct.vx,"at chains use original velocity anchor "+age);
   near(chained.positionErrorMeters,direct.positionErrorMeters,"at chains do not double-age uncertainty "+age);
   check(chained.measurementTick==1020&&chained.reliableTick==1020,"at cannot renew either measurement clock "+age);
   check(chained.ageTicks==age&&chained.observationAgeTicks==age,"snapshot exposes original age "+age);
   check(chained.usable()==(age<160),"strict reliable-observation TTL "+age);
   check(chained.stable()==(age<=60),"stable receiver freshness expires before memory TTL "+age);
   if(age>=60){near(chained.x,anchor.x+80,"finite maximum coast displacement "+age);near(chained.vx,0,"frozen instantaneous velocity "+age);}
   if(age>=160)check(chained.captureState==AirborneCaptureState.LOST,"expired observation is LOST "+age);
  }
  RadarObservation backward=anchor.at(1019);
  check(!backward.usable()&&!backward.fresh()&&backward.captureState==AirborneCaptureState.LOST,"future anchor cannot provide a past firing solution");
  RadarObservation memory=anchor.memoryAt(1030);
  check(memory.captureState==AirborneCaptureState.MEMORY&&memory.usable()&&!memory.fresh()&&!memory.stable(),"explicit receiver loss keeps only memory");
  check(!memory.at(1040).fresh()&&!memory.at(1040).stable(),"memoryAt cannot regain freshness by reevaluation");
  near(memory.at(1070).x,anchor.at(1070).x,"forced memory still has exactly one bounded prediction");
  check(memory.at(1180).captureState==AirborneCaptureState.LOST,"forced memory cannot extend TTL");
  check(!file.requestCapture(7,1180),"expired contact cannot be recaptured without a new echo");
  file.prune(1180);check(file.get(7)==null&&file.observation(7,1180)==null,"pruning removes expired capture source");

  for(int revisit:new int[]{1,8,12,40,60,120}){
   AirborneTrackFile narrow=confirmed();narrow.setRevisitTicks(revisit);
   RadarObservation current=picture(narrow,1020);int freshness=Math.max(10,Math.min(60,revisit+10));
   check(current.at(1020+freshness).stable(),"freshness includes receiver boundary "+revisit);
   check(!current.at(1021+freshness).stable(),"freshness cannot grow to the full 160-tick memory window "+revisit);
  }
 }

 private static void sourceAndCaptureIdentity(){
  AirborneTrackFile file=confirmed();RadarObservation original=picture(file,1020);
  file.setSourceKey(11);check(picture(file,1020).stable(),"same receiver key does not reset established capture");
  sample(file,9,1020,.95f,3);check(file.requestCapture(9,1020),"another observed contact may be selected");
  check(picture(file,1020).captureState==AirborneCaptureState.CANDIDATE&&!picture(file,1020).stable(),
      "a receiver has one capture request, not a stable lock for every candidate");
  check(!file.observation(9,1020).stable(),"switching request cannot inherit previous target confirmation");
  file.setSourceKey(12);
  check(file.size()==0&&file.observation(7,1020)==null&&!file.requestCapture(7,1020),"changed receiver source clears stale targets and capture");
  check(original.sourceKey==11,"a cached immutable snapshot never changes source identity");
  sample(file,7,1030,.95f,3);file.requestCapture(7,1030);
  check(picture(file,1030).sourceKey==12&&!picture(file,1030).stable(),"same target under new receiver begins fresh acquisition");
  file.remove(7);check(file.observation(7,1030)==null&&!file.requestCapture(7,1030),"removing contact also releases its capture");
  AirborneTrackFile policy=confirmed();policy.setCapturePolicy(4,40);
  check(!picture(policy,1020).stable()&&picture(policy,1020).captureProgress==0,"changed capture policy cannot reuse old completed progress");
 }

 private static void measurementFiltering(){
  AirborneTrackFile file=new AirborneTrackFile();file.setSourceKey(31);
  check(file.observe(7,0,200,0,40,0,0,1000,false,false,.95f,3,20,2),"first bounded receiver measurement");
  check(file.observe(7,30,200,0,50,0,0,1010,false,false,.95f,3,20,2),"consistent uncertain measurement remains reliable");
  RadarObservation filtered=picture(file,1010);
  check(filtered.x>20&&filtered.x<30,"measurement blends predicted and noisy position rather than copying raw coordinates");
  check(filtered.vx>40&&filtered.vx<50,"measurement velocity is filtered with the same prior");
  check(filtered.positionErrorMeters>0&&filtered.positionErrorMeters<20,"consistent observations reduce uncertainty");
  RadarObservation aged=filtered.at(1050);
  check(aged.positionErrorMeters>filtered.positionErrorMeters&&aged.velocityErrorMps>filtered.velocityErrorMps,
      "uncertainty grows during coasting without a fresh observation");
  double predicted=picture(file,1020).x;long reliable=file.get(7).lastReliableTick;
  check(!file.observe(7,900000,200,0,9000,0,0,1020,false,false,.99f,20,1,1),"inconsistent high-margin raw measurement cannot be accepted at face value");
  RadarObservation outlier=picture(file,1020);
  check(Math.abs(outlier.x-predicted)<32&&outlier.reliableTick==reliable,"gross outlier neither teleports nor renews reliable lifetime");
  check(!outlier.fresh()&&!outlier.stable()&&outlier.sampleQuality<AirborneTrackQuality.RELIABLE_MIN,
      "position residual feeds the one observation quality and capture decision");
  long measured=outlier.measurementTick;
  for(float invalid:new float[]{Float.NaN,Float.POSITIVE_INFINITY,-1f}){
   check(!file.observe(8,0,0,0,0,0,0,1030,false,false,1,3,invalid,1),"invalid position uncertainty cannot create a target "+invalid);
   check(!file.observe(8,0,0,0,0,0,0,1030,false,false,1,3,1,invalid),"invalid velocity uncertainty cannot create a target "+invalid);
  }
  for(double invalid:new double[]{Double.NaN,Double.POSITIVE_INFINITY,-1})
   check(!file.observe(8,0,0,0,0,0,0,1030,false,false,1,invalid,1,1),"invalid echo margin cannot create an observation "+invalid);
  check(file.get(8)==null&&picture(file,1020).measurementTick==measured,"invalid unrelated measurements leave existing estimate intact");
  check(!file.observe(0,0,0,0,0,0,0,1030,false,false,1,3,1,1),"suppression snow ID zero is never a real track");
 }

 private static void targetBoundary(){
  AirborneRadarTarget legacy=new AirborneRadarTarget(7,new Vec3(1,2,3),new Vec3(4,5,6),30,false,false,0,1,0);
  check(legacy.captureState()==AirborneCaptureState.CANDIDATE&&legacy.captureProgress()==0,"old Target constructor cannot claim tracking");
  AirborneRadarTarget full=new AirborneRadarTarget(7,new Vec3(1,2,3),new Vec3(4,5,6),30,false,false,
      7,.8f,1,1,.4f,23.5f,4.5f,2.75,1000);
  AirborneRadarTarget age=full.withMemoryAge(31),compat=full.withObservation(32,.7f,2);
  for(AirborneRadarTarget copy:new AirborneRadarTarget[]{age,compat}){
   check(copy.captureState()==1&&copy.captureProgress()==.4f,"copy retains capture metadata");
   near(copy.positionErrorMeters(),23.5,"copy retains position uncertainty");near(copy.velocityErrorMps(),4.5,"copy retains velocity uncertainty");
   check(copy.echoMargin==2.75&&copy.measurementTick==1000,"copy retains server-only measurement provenance");
  }
  AirborneRadarTarget updated=full.withObservation(2,.95f,0,2,1,12,2);
  check(updated.captureState()==2&&updated.captureProgress()==1&&updated.memoryAge()==2,"extended observation copy accepts explicit server confirmation");
  check(updated.echoMargin==2.75&&updated.measurementTick==1000,"client metadata update does not manufacture a newer raw sample");
  for(int invalid:new int[]{-1,5,255}){
   AirborneRadarTarget bad=new AirborneRadarTarget(7,Vec3.ZERO,Vec3.ZERO,30,false,false,0,1,0,invalid,1,1,1);
   check(bad.captureState()==4&&bad.trackState()==3&&bad.quality()==0&&bad.captureProgress()==0,"invalid target capture state fails closed "+invalid);
  }
  for(float invalid:new float[]{Float.NaN,Float.POSITIVE_INFINITY,-1f}){
   AirborneRadarTarget p=new AirborneRadarTarget(7,Vec3.ZERO,Vec3.ZERO,30,false,false,0,1,0,2,1,invalid,1);
   AirborneRadarTarget v=new AirborneRadarTarget(7,Vec3.ZERO,Vec3.ZERO,30,false,false,0,1,0,2,1,1,invalid);
   check(p.captureState()==4&&v.captureState()==4&&p.quality()==0&&v.quality()==0,"invalid error metadata cannot imply stable high quality "+invalid);
   near(p.positionErrorMeters(),AirborneCaptureState.MAX_POSITION_ERROR,"invalid position uncertainty stays conservative");
   near(v.velocityErrorMps(),AirborneCaptureState.MAX_VELOCITY_ERROR,"invalid velocity uncertainty stays conservative");
  }
  near(AirborneCaptureState.positionError(Float.MAX_VALUE),AirborneCaptureState.MAX_POSITION_ERROR,"finite position bound");
  near(AirborneCaptureState.velocityError(Float.MAX_VALUE),AirborneCaptureState.MAX_VELOCITY_ERROR,"finite velocity bound");
  near(AirborneCaptureState.progress(Float.NaN),0,"invalid capture progress cannot advance");
 }

 private static void group(String name,Runnable test){
  try{test.run();}catch(AssertionError failure){failedGroups++;System.err.println("FAIL "+name+": "+failure.getMessage());}
 }
 public static void main(String[] args){
  group("capture",ObservationContractProbe::captureConfirmation);
  group("loss/recovery",ObservationContractProbe::lossAndRecovery);
  group("aging",ObservationContractProbe::clocksAndMemory);
  group("source",ObservationContractProbe::sourceAndCaptureIdentity);
  group("filter",ObservationContractProbe::measurementFiltering);
  group("target",ObservationContractProbe::targetBoundary);
  if(failedGroups!=0)throw new AssertionError(failedGroups+" observation contract groups failed after "+checks+" checks");
  System.out.println("PASS "+checks+" production receiver observation/capture/uncertainty/provenance assertions");
 }
}
"""


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    args = parser.parse_args()
    base = args.root.resolve() / "src/main/java/com/yourname/radaraddon"
    production = [base / "radar" / (name + ".java") for name in (
        "AirborneTrackFile", "AirborneTrackSlot", "AirborneTrackQuality", "AirborneCaptureState",
        "RadarObservation", "AirborneRadarProfile")]
    production.append(base / "block/entity/AirborneRadarTarget.java")
    with tempfile.TemporaryDirectory(prefix="airborne-observation-") as directory:
        work = Path(directory)
        vector = work / "Vec3.java"
        vector.write_text(VECTOR, encoding="utf-8")
        output = compile_probe(work, production + [vector], {"ObservationContractProbe": HARNESS})
        print(run(["java", "-cp", str(output), "ObservationContractProbe"]).stdout.strip())
    print("NOT_RUN live query/BE/weapon integration; Target Vec3 is a value-only API fixture")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
