#!/usr/bin/env python3
"""Execute the production unified radar kernel and optional real-old-Work controls.

No Minecraft, VS, terrain, or physics methods are stubbed. Fixtures are immutable
production snapshots. Only the unused sealed-bytecode fallback loader is stubbed.
--baseline-ref / --baseline-root substitute the actual previous Work source, not
a mirrored implementation, for legacy equivalence and intended-behavior negatives.
"""

from __future__ import annotations

import argparse
import hashlib
import re
import subprocess
import tempfile
from pathlib import Path

from kernel_probe import SENSOR, SEAL_STUB, SOURCES, run


PROBE = r"""
import com.yourname.radaraddon.sensor.*;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import java.util.*;
public final class UnifiedKernelProbe {
 static int checks;
 static void ok(boolean condition,String name){checks++;if(!condition)throw new AssertionError(name);}
 static void near(double actual,double expected,double epsilon,String name){
  ok(Double.isFinite(actual)&&Math.abs(actual-expected)<=epsilon,name+" actual="+actual+" expected="+expected);
 }
 static RadarQuery q(){
  RadarQuery q=new RadarQuery();q.dimKey=1;q.worldSeed=123;q.worldTick=100;q.ownId=999;q.measurementKey=999;
  q.ox=0;q.oy=63;q.oz=0;q.headingDeg=0;q.pitchDeg=0;q.halfAzDeg=10;q.halfElDeg=6;q.elBelowDeg=6;
  q.elPattern=RadarQuery.EL_PENCIL;q.maxRange=64000;q.peakPower=.35;q.gain=18;q.lambda=.03;
  q.procGain=900;q.referenceRangeM=10000;q.referenceSigmaM2=48;q.referenceProcGain=900;
  q.multiPrf=true;q.prfHz=0;q.jamAirPlatform=true;q.trace=new RadarDetectionTrace(42);return q;
 }
 static SensorBody body(RadarQuery q,double range,double sigma){
  return body(q,42,q.ox+range,q.oy,q.oz,80,sigma,0,0,q.worldTick);
 }
 static SensorBody body(RadarQuery q,long id,double x,double y,double z,double vx,double sigma,float bx,float bz,long tick){
  return new SensorBody(id,x,y,z,vx,0,0,12,4,12,tick,
   new SensorFace[]{new SensorFace(0,0,0,-1,0,0,sigma)},false,false,false,"probe",0,bx,bz,0,1,0);
 }
 static SensorSnapshot snap(RadarQuery q,SensorBody[] bodies,SensorJamSource[] jams,SensorHeightGrid terrain,EmClimateSlice c){
  return new SensorSnapshot(1,1,1,1,q.worldTick,123,63,bodies,terrain,jams,SeenTerrainSlice.EMPTY,c);
 }
 static RadarFrame frame(RadarQuery q,SensorBody b,SensorJamSource... jams){
  return RadarKernel.query(snap(q,new SensorBody[]{b},jams,SensorHeightGrid.empty(63),EmClimateSlice.EMPTY),q);
 }
 static SensorHeightGrid ridge(int cx,int cz,int height){
  short[] h=new short[101*101];Arrays.fill(h,(short)(height+1));return new SensorHeightGrid(cx,cz,50,63,h);
 }
 static SensorJamSource beam(double sourceRange,double power,double velocity,boolean pointsAtReceiver,double low,double high){
  return new SensorJamSource(SensorJamSource.KIND_VICTIM,77,
   pointsAtReceiver?0:sourceRange*2,63,0,power,64000,sourceRange,63,0,10,64000,
   true,sourceRange,63,0,velocity,0,0,8,0,600,low,high);
 }
 static EchoRing bake(int nx,int nz,byte material,int keepX){
  EchoVolume v=new EchoVolume(42,0,0,0,2,nx,2,nz);
  for(int z=0;z<nz;z++)for(int y=0;y<2;y++)for(int x=0;x<nx;x++)
   if(x<keepX)v.cells[(z*2+y)*nx+x]=material;
  v.complete=true;EchoRing ring=new EchoRing();ring.complete=true;
  for(int i=0;i<ring.az.length;i++)ring.az[i]=RadarKernel.sampleEcho(v,i);
  for(int b=0;b<EchoRing.BANDS;b++)ring.plan[b]=RadarKernel.sampleEcho(v,ring.az.length+b);
  return ring;
 }
 static SensorBody facing(RadarQuery q,int bin){
  double angle=Math.toRadians(180-bin*10);
  return body(q,42,10000,q.oy,0,80,48,(float)Math.cos(angle),(float)Math.sin(angle),q.worldTick);
 }
 static void calibration(){
  RadarQuery q=q();RadarSpan s=frame(q,body(q,10000,48)).spanOf(42);
  near(q.trace.preEnvironmentSnr,.85,1e-10,"reference_pre_environment_snr");
  near(q.trace.margin,1,1e-10,"reference_standard_margin");near(q.trace.pd,1-Math.exp(-1),1e-10,"reference_pd");
  ok(s!=null&&s.measurementTick==q.worldTick,"reference_measured_span");
  frame(q,body(q,5000,48));near(q.trace.margin,16,1e-9,"one_inverse_fourth_power");
  frame(q,body(q,11000,48));ok(q.trace.hasSpan&&q.trace.margin>.65,"standard_echo_beyond_reference");
  frame(q,body(q,20000,768));near(q.trace.margin,1,1e-9,"larger_sigma_beyond_legacy_16km");
  frame(q,body(q,1000,.048));near(q.trace.margin,10,1e-9,"small_positive_sigma_recovers_nearby");
  q.detectSnr=1.7;frame(q,body(q,10000,48));near(q.trace.margin,.5,1e-9,"detector_threshold_not_cancelled_by_calibration");
  int[] samples={0,3,2,4,3,3,3,2,2},ticks={0,30,10,60,40,30,24,12,8};
  double[] precision={0,1,1.4,.65,.85,1.05,1.25,1.55,1.8};
  for(int id=1;id<=8;id++){
   AirborneRadarProfile fit=AirborneRadarProfile.fromId(id);q=q();q.procGain=fit.procGain;q.multiPrf=fit.multiPrf;
   q.measurementPrecision=fit.precision;frame(q,body(q,10000,48));
   near(q.trace.margin,fit.procGain/900,1e-9,"fit_gain_ratio_"+id);
   ok(fit.captureSamples==samples[id]&&fit.captureMinTicks==ticks[id],"fit_capture_mapping_"+id);
   near(fit.precision,precision[id],1e-9,"fit_precision_"+id);
   frame(q,body(q,20000,768*900/fit.procGain));
   ok(q.trace.hasSpan&&q.trace.margin>.999,"all_fits_can_measure_large_target_beyond_old_caps_"+id);
  }
  q=q();q.referenceRangeM=1500;q.procGain=1;q.referenceProcGain=1;q.mode=RadarQueryMode.PITBULL;
  q.ox=5000;frame(q,body(q,1500,48));near(q.trace.margin,1,1e-9,"seeker_own_reference_origin");
  frame(q,body(q,3000,768));near(q.trace.margin,1,1e-9,"seeker_rcs_expands_past_reference");
  q.observerVx=7;q.observerVy=8;q.observerVz=9;q.targetBudget=3;q.measurementPrecision=1.7;q.altitudeMaxMultiplier=1.4;
  RadarQuery copy=q.copy();near(copy.referenceRangeM,1500,0,"copy_reference");near(copy.referenceProcGain,1,0,"copy_reference_processing");
  ok(copy.observerVx==7&&copy.observerVy==8&&copy.observerVz==9&&copy.targetBudget==3,"copy_observer_and_budget");
  ok(copy.measurementKey==q.measurementKey&&copy.measurementPrecision==1.7&&copy.altitudeMaxMultiplier==1.4,"copy_measurement_altitude");
 }
 static void altitude(){
  double previous=1;
  for(double h:new double[]{-100,0,100,299.999,300,300.001,500,800,1000,4000,6000,1000000}){
   double m=AirborneAltitudeModel.rangeMultiplier(h,1.5,2000);
   ok(m>=previous&&m>=1&&m<=1.5,"bounded_monotonic_altitude_"+h);previous=m;
  }
  near(AirborneAltitudeModel.rangeMultiplier(300.001,1.5,2000)-AirborneAltitudeModel.rangeMultiplier(299.999,1.5,2000),
   0,1e-6,"no_old_300m_jump");
  RadarQuery q=q();q.oy=863;SensorBody b=body(q,10000,48);frame(q,b);double base=q.trace.margin;
  q.altObsM=800;frame(q,b);double factor=AirborneAltitudeModel.rangeMultiplier(800,1.5,2000);
  near(q.trace.margin/base,Math.pow(factor,4),1e-9,"height_enters_once_as_fourth_power");
  ok(q.trace.margin/base<6,"no_legacy_625x_added_to_unified_height");
  q.altitudeMaxMultiplier=1;frame(q,b);near(q.trace.margin,base,1e-9,"height_tunable_off");
  q.altitudeMaxMultiplier=1.5;q.altObsM=Double.NaN;frame(q,b);near(q.trace.margin,base,1e-9,"seeker_altitude_optout");
  q.altObsM=800;SensorBody grounded=body(q,42,10000,65,0,80,48,0,0,q.worldTick);
  q.pitchDeg=SensorMath.elDeg(10000,65-q.oy,0);frame(q,grounded);double with=q.trace.margin;
  q.altObsM=Double.NaN;frame(q,grounded);near(q.trace.margin,with,1e-9,"grounded_target_no_height_bonus");
 }
 static void structureAndWeather(){
  RadarQuery q=q();EchoRing ring=bake(12,3,(byte)1,12);EchoRingCache.put(42,ring);
  int band=EchoRingCache.bandOf(q.lambda),lo=0,hi=0;
  for(int i=1;i<36;i++){if(ring.az[band*36+i]<ring.az[band*36+lo])lo=i;if(ring.az[band*36+i]>ring.az[band*36+hi])hi=i;}
  ok(ring.az[band*36+hi]>ring.az[band*36+lo],"actual_voxel_silhouette_is_directional");
  frame(q,facing(q,lo));double small=q.trace.sigma,lowMargin=q.trace.margin;
  frame(q,facing(q,hi));double large=q.trace.sigma;
  near(large,ring.az[band*36+hi],1e-6,"ordinary_uncoated_ring_used");
  near(q.trace.margin/lowMargin,large/small,1e-8,"orientation_sigma_enters_signal_once");
  EchoRingCache.put(42,bake(12,3,(byte)1,4));frame(q,facing(q,hi));
  ok(q.trace.sigma<large,"same_outer_grid_structural_damage_changes_sigma");
  EchoRingCache.put(42,bake(12,3,(byte)2,12));frame(q,facing(q,9));double coatedX=q.trace.sigma;
  q.lambda=.30;frame(q,facing(q,9));ok(q.trace.sigma>coatedX,"actual_coating_band_response");
  q=q();EchoRingCache.put(42,ring);
  RadarFrame blocked=RadarKernel.query(snap(q,new SensorBody[]{facing(q,hi)},new SensorJamSource[0],ridge(625,0,1800),EmClimateSlice.EMPTY),q);
  ok(blocked.spanOf(42)==null&&q.trace.reason.equals("terrain"),"cached_structure_does_not_bypass_terrain");
  EchoRingCache.clear(42);frame(q,body(q,10000,48));double dry=q.trace.snr;
  EmClimateSlice rain=new EmClimateSlice(1,0,1,.55f,2,1.333f,EmClimateSlice.DUCT_NONE,0,0,0,EmClimateSlice.BIOME_UNKNOWN,0,0,0,2);
  SensorSnapshot wet=snap(q,new SensorBody[]{body(q,10000,48)},new SensorJamSource[0],SensorHeightGrid.empty(63),rain);
  RadarKernel.query(wet,q);ok(q.trace.snr<dry,"weather_attenuates_real_echo");
  near(q.trace.snr/dry,PropagationChannel.rainMul(wet,q,10000)*PropagationChannel.fogMul(wet,q,10000),1e-9,"weather_each_applied_once");
  EmClimateSlice thunder=new EmClimateSlice(0,1,0,.55f,2,1.333f,EmClimateSlice.DUCT_NONE,0,0,0,EmClimateSlice.BIOME_UNKNOWN,1,0,0,3);
  RadarKernel.query(snap(q,new SensorBody[]{body(q,10000,48)},new SensorJamSource[0],SensorHeightGrid.empty(63),thunder),q);
  ok(q.trace.threshold>.85,"thunder_raises_threshold");
  q=q();q.headingDeg=180;frame(q,body(q,10000,48));ok(q.trace.reason.equals("az"),"reference_does_not_bypass_beam");
 }
 static void ew(){
  RadarQuery q=q();SensorBody target=body(q,10000,48);frame(q,target);double clear=q.trace.margin;
  RadarFrame jammed=frame(q,target,beam(10000,2,0,true,0,Double.POSITIVE_INFINITY));
  near(q.trace.jamNoise,2,1e-9,"jammer_power_reference_at_real_emitter");near(q.trace.margin,clear/3,1e-9,"signal_over_noise_plus_jammer");
  ok(!q.trace.burnRecovered&&jammed.jam.qualityBased&&!RadarJamRules.suppressed(jammed.jam),"jam_presence_not_global_lock_veto");
  near(RadarJamRules.lockState(jammed.jam).ordinal(),JamLockState.CLEAR.ordinal(),0,"quality_controls_lock_state");
  ok(RadarJamRules.anyJam(jammed.jam)&&!RadarJamRules.burnLamp(jammed.jam,false),"presence_does_not_light_burn");
  frame(q,target,beam(10000,2,-300,true,0,Double.POSITIVE_INFINITY));near(q.trace.margin,clear/3,1e-9,"jammer_speed_has_no_exemption");
  ok(!RadarKernel.jamVerdict(new SensorJamSource[]{beam(10000,2,-300,true,0,Double.POSITIVE_INFINITY)},q).hdn,"no_8mps_global_hdn_escape");
  frame(q,body(q,5000,48),beam(5000,2,-300,true,0,Double.POSITIVE_INFINITY));
  near(q.trace.jamNoise,8,1e-9,"self_jam_inverse_square");near(q.trace.margin,16.0/9,1e-9,"echo_recovers_faster_than_self_jam");
  ok(q.trace.burnRecovered,"instant_echo_recovery_candidate");
  frame(q,target,beam(10000,0,0,true,0,Double.POSITIVE_INFINITY));near(q.trace.margin,clear,1e-9,"power_off_removes_interference");
  frame(q,target,beam(10000,2,0,false,0,Double.POSITIVE_INFINITY));near(q.trace.jamNoise,0,0,"outside_transmit_beam");
  frame(q,target,beam(10000,2,0,true,1,2));near(q.trace.jamNoise,0,0,"out_of_band_source");
  frame(q,target,beam(10000,2,0,true,8,12));near(q.trace.jamNoise,2,1e-9,"matched_band_source");
  frame(q,target,beam(6000,2,0,true,0,Double.POSITIVE_INFINITY));double j=q.trace.jamNoise;
  near(j,2*Math.pow(10000.0/6000,2),1e-9,"support_jammer_uses_its_own_distance");
  frame(q,body(q,12000,48),beam(6000,2,0,true,0,Double.POSITIVE_INFINITY));near(q.trace.jamNoise,j,1e-9,"target_range_does_not_move_support_jammer");
  frame(q,target,beam(12000,2,0,true,0,Double.POSITIVE_INFINITY));near(q.trace.jamNoise,j/4,1e-9,"support_jammer_inverse_square");
  SensorJamSource side=new SensorJamSource(SensorJamSource.KIND_VICTIM,77,0,63,0,2,64000,0,63,10000,10,64000,true,0,63,10000,0,0,-300,8,0,600);
  frame(q,target,side);double sidelobe=q.trace.jamNoise;ok(sidelobe>0&&sidelobe<.1,"off_receive_axis_has_lower_coupling");
  RadarKernel.query(snap(q,new SensorBody[]{target},new SensorJamSource[]{side},ridge(0,625,1800),EmClimateSlice.EMPTY),q);
  ok(q.trace.jamNoise<sidelobe&&q.trace.hasSpan,"jammer_path_is_terrain_attenuated_independently");
  SensorJamSource dome=new SensorJamSource(SensorJamSource.KIND_DOME,77,1000,63,0,2,64000,1000,63,0,0,64000,false,0,0,0,0,0,0,0,0,6000);
  frame(q,body(q,1000,48),dome);ok(q.trace.jamNoise>100,"fixed_old_dome_burn_radius_is_not_immunity");
  RadarJamVerdict old=new RadarJamVerdict(true,false,false,false,1,77);
  ok(RadarJamRules.suppressed(old)&&RadarJamRules.lockState(old)==JamLockState.BEAM,"legacy_jam_rules_retained");
  old=new RadarJamVerdict(true,true,false,false,1,77);ok(!RadarJamRules.suppressed(old)&&RadarJamRules.burnLamp(old,false),"legacy_hdn_retained_only_on_legacy_path");
 }
 static void measurementsAndBudget(){
  RadarQuery q=q();RadarSpan s=frame(q,body(q,10000,48)).spanOf(42);
  ok(s!=null&&s.positionErrorMeters>0&&s.velocityErrorMps>0,"actual_measurement_has_error");
  double distance=Math.sqrt(Math.pow(s.cx-10000,2)+Math.pow(s.cy-63,2)+s.cz*s.cz);
  ok(distance>0&&distance<=s.positionErrorMeters,"centroid_is_an_estimate_inside_reported_bound");
  double velocity=Math.sqrt(Math.pow(s.vx-80,2)+s.vy*s.vy+s.vz*s.vz);
  ok(velocity>0&&velocity<=s.velocityErrorMps,"velocity_is_an_estimate_inside_reported_bound");
  RadarSpan repeat=frame(q,body(q,10000,48)).spanOf(42);near(repeat.cx,s.cx,0,"same_tick_same_measurement");
  q.worldTick++;RadarSpan next=frame(q,body(q,10000,48)).spanOf(42);
  ok(Math.abs(next.cx-s.cx)<s.positionErrorMeters*.08,"adjacent_tick_errors_are_correlated");
  q.worldTick=139;RadarSpan before=frame(q,body(q,10000,48)).spanOf(42);q.worldTick=140;
  RadarSpan knot=frame(q,body(q,10000,48)).spanOf(42);ok(Math.abs(knot.cx-before.cx)<s.positionErrorMeters*.02,"noise_knot_is_continuous");
  q.measurementKey=1000;RadarSpan receiver=frame(q,body(q,10000,48)).spanOf(42);ok(Math.abs(receiver.cx-knot.cx)>.001,"different_receivers_do_not_share_identical_errors");
  q=q();frame(q,body(q,10000,48));double error=q.trace.positionErrorMeters,margin=q.trace.margin;
  q.measurementPrecision=2;frame(q,body(q,10000,48));near(q.trace.positionErrorMeters,error/2,1e-6,"precision_reduces_error");
  near(q.trace.margin,margin,1e-9,"precision_does_not_secretly_add_gain");
  q.measurementPrecision=1;frame(q,body(q,12000,48));ok(q.trace.positionErrorMeters>error,"weak_far_measurement_less_precise");
  RadarSpan integrated=s.integrated(.95f,true);ok(integrated.measurementTick==s.measurementTick&&integrated.margin==s.margin&&integrated.positionErrorMeters==s.positionErrorMeters,"integration_preserves_actual_measurement_metadata");
  q=q();SensorBody stale=body(q,42,1000,63,0,80,48,0,0,q.worldTick-6);
  ok(frame(q,stale).spanOf(42)==null&&q.trace.reason.equals("stale"),"expired_snapshot_does_not_mint_new_observation");
  SensorBody fresh=body(q,42,1000,63,0,80,48,0,0,q.worldTick-5);
  ok(frame(q,fresh).spanOf(42).measurementTick==q.worldTick,"bounded_250ms_source_prediction");
  q=q();q.multiPrf=false;frame(q,body(q,10000,48));double absolute=q.trace.margin;
  q.observerVx=80;frame(q,body(q,10000,48));ok(q.trace.margin<absolute*.3,"moving_receiver_uses_relative_doppler");
  Set<Long> seen=new HashSet<>();q=q();q.targetBudget=2;
  for(int tick=0;tick<60;tick++){
   q.worldTick=100+tick*10;SensorBody[] bodies=new SensorBody[9];
   for(int i=0;i<9;i++)bodies[i]=body(q,40+i,1000+i*10,63,0,80,48,0,0,q.worldTick);
   RadarFrame f=RadarKernel.query(snap(q,bodies,new SensorJamSource[0],SensorHeightGrid.empty(63),EmClimateSlice.EMPTY),q);
   ok(f.quality.targetsEvaluated==2&&f.spans.size()==2,"target_budget_caps_expensive_evaluations_"+tick);
   ok(f.quality.targetsConsidered==9&&f.quality.budgetExhausted&&f.quality.targetCoverage01<.23f,"partial_target_coverage_is_explicit_"+tick);
   for(RadarSpan span:f.spans)seen.add(span.shipId);
  }
  ok(seen.size()==9,"rotating_budget_does_not_permanently_starve_tail");
  q.targetBudget=1;q.focusId=48;SensorBody[] bodies=new SensorBody[9];
  for(int i=0;i<9;i++)bodies[i]=body(q,40+i,1000+i*10,63,0,80,48,0,0,q.worldTick);
  RadarFrame focused=RadarKernel.query(snap(q,bodies,new SensorJamSource[0],SensorHeightGrid.empty(63),EmClimateSlice.EMPTY),q);
  ok(focused.spans.size()==1&&focused.spanOf(48)!=null,"focus_receives_first_budget_slot");
 }
 public static void main(String[] args){
  calibration();altitude();structureAndWeather();ew();measurementsAndBudget();
  System.out.println("PASS "+checks+" production unified-kernel assertions; actual snapshots, no MC/physics stubs");
 }
}
"""

NEGATIVE = r"""
import com.yourname.radaraddon.sensor.*;
public final class UnifiedNegativeProbe {
 static int failures;
 static void check(boolean ok,String name){if(!ok){failures++;System.out.println("NEGATIVE "+name);}}
 public static void main(String[] args){
  RadarQuery q=UnifiedKernelProbe.q();UnifiedKernelProbe.frame(q,UnifiedKernelProbe.body(q,10000,48));
  check(Math.abs(q.trace.snr/.85-1)<1e-9,"old_work_does_not_have_shared_reference");
  q=UnifiedKernelProbe.q();RadarSpan s=UnifiedKernelProbe.frame(q,UnifiedKernelProbe.body(q,1000,48)).spanOf(42);
  check(s!=null&&s.positionErrorMeters>0&&s.cx!=1000,"old_work_emits_exact_truth");
  SensorBody stale=UnifiedKernelProbe.body(q,42,1000,63,0,80,48,0,0,q.worldTick-6);
  check(UnifiedKernelProbe.frame(q,stale).spanOf(42)==null,"old_work_refreshes_stale_sources");
  check(!RadarKernel.jamVerdict(new SensorJamSource[]{UnifiedKernelProbe.beam(1000,2,-300,true,0,Double.POSITIVE_INFINITY)},q).hdn,
   "old_work_grants_velocity_hdn_immunity");
  q=UnifiedKernelProbe.q();q.oy=863;SensorBody b=UnifiedKernelProbe.body(q,1000,48);
  UnifiedKernelProbe.frame(q,b);double noHeight=q.trace.snr;q.altObsM=800;UnifiedKernelProbe.frame(q,b);
  check(q.trace.snr/noHeight<6,"old_work_uses_625x_altitude_snr");
  q=UnifiedKernelProbe.q();EchoRing ring=UnifiedKernelProbe.bake(12,3,(byte)1,12);ring.radar=true;EchoRingCache.put(42,ring);
  SensorBody aligned=UnifiedKernelProbe.body(q,42,1000,63,0,80,48,1,0,q.worldTick);
  RadarFrame blocked=RadarKernel.query(UnifiedKernelProbe.snap(q,new SensorBody[]{aligned},new SensorJamSource[0],UnifiedKernelProbe.ridge(60,0,1800),EmClimateSlice.EMPTY),q);
  check(blocked.spanOf(42)==null,"old_cached_ring_bypasses_terrain");EchoRingCache.clear(42);
  System.out.println("CONTROL failures="+failures);if(failures!=0)System.exit(2);
 }
}
"""

LEGACY = r"""
import com.yourname.radaraddon.sensor.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
public final class LegacyKernelFingerprint {
 public static void main(String[] args)throws Exception{
  StringBuilder out=new StringBuilder();int scenarios=0,jammedScenarios=0;
  for(int range:new int[]{800,3000,6500})for(boolean multi:new boolean[]{false,true})for(int mode=0;mode<3;mode++)
   for(boolean jam:new boolean[]{false,true})for(boolean height:new boolean[]{false,true})for(boolean weather:new boolean[]{false,true}){
    RadarQuery q=UnifiedKernelProbe.q();q.referenceRangeM=0;q.oy=563;q.maxRange=8000;q.prfHz=400;q.multiPrf=multi;
    q.mode=mode==0?RadarQueryMode.RWS:mode==1?RadarQueryMode.STT:RadarQueryMode.PITBULL;
    q.altObsM=height?500:Double.NaN;
    SensorBody b=UnifiedKernelProbe.body(q,range,48);SensorJamSource[] jams=jam?new SensorJamSource[]{UnifiedKernelProbe.beam(3000,2,-100,true,0,Double.POSITIVE_INFINITY)}:new SensorJamSource[0];
    EmClimateSlice climate=weather?new EmClimateSlice(.6f,.2f,.3f,.55f,2,1.333f,EmClimateSlice.DUCT_NONE,0,0,0,EmClimateSlice.BIOME_UNKNOWN,.1f,0,0,5):EmClimateSlice.EMPTY;
    RadarFrame f=RadarKernel.query(UnifiedKernelProbe.snap(q,new SensorBody[]{b},jams,SensorHeightGrid.empty(63),climate),q);
    if(f.jam.inBeam)jammedScenarios++;
    for(RadarSpan s:f.spans)out.append(s.shipId).append('/').append(s.minAz).append('/').append(s.maxAz).append('/').append(s.minRange)
     .append('/').append(s.maxRange).append('/').append(s.cx).append('/').append(s.cy).append('/').append(s.cz).append('/')
     .append(s.vx).append('/').append(s.vy).append('/').append(s.vz).append('/').append(s.peakPower).append('/').append(s.snr)
     .append('/').append(s.pd).append('/').append(s.pdPass).append('/').append(s.clutterMasked).append(';');
    out.append(f.jam.inBeam).append('/').append(f.jam.hdn).append('/').append(f.jam.dome).append('/').append(f.jam.strength)
     .append('/').append(f.quality.budgetExhausted).append('/').append(f.quality.coverage01).append('/').append(f.quality.stepsUsed).append('|');scenarios++;
   }
  if(jammedScenarios!=72)throw new AssertionError("Legacy control did not exercise the actual in-beam path: "+jammedScenarios);
  System.out.println("LEGACY scenarios="+scenarios+" inBeam="+jammedScenarios+" sha256="+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(out.toString().getBytes(StandardCharsets.UTF_8))));
 }
}
"""


def compile_suite(root: Path, work: Path, old_work: str | None = None) -> Path:
    source_dir = root / "src/main/java" / Path(*SENSOR.split("."))
    work.mkdir(parents=True)
    output = work / "classes"
    output.mkdir()
    sources = [source_dir / f"{name}.java" for name in (*SOURCES, "RadarJamRules", "JamLockState")]
    sources.append(source_dir.parent / "radar/AirborneRadarProfile.java")
    if old_work is not None:
        previous = work / "RadarKernelWork.java"
        previous.write_text(old_work, encoding="utf-8")
        sources[sources.index(source_dir / "RadarKernelWork.java")] = previous
    for name, content in (("SealLoad", SEAL_STUB), ("UnifiedKernelProbe", PROBE),
                          ("UnifiedNegativeProbe", NEGATIVE), ("LegacyKernelFingerprint", LEGACY)):
        path = work / f"{name}.java"
        path.write_text(content, encoding="utf-8")
        sources.append(path)
    run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8", "-source", "17",
         "-target", "17", "-d", str(output), *(str(path) for path in sources)])
    return output


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--baseline-root", type=Path)
    parser.add_argument("--baseline-ref", help="git ref containing the actual old Work source")
    args = parser.parse_args()
    relative = "src/main/java/com/yourname/radaraddon/sensor/RadarKernelWork.java"
    old = None
    if args.baseline_root:
        old = (args.baseline_root / relative).read_text(encoding="utf-8")
    elif args.baseline_ref:
        old = run(["git", "-C", str(args.root), "show", f"{args.baseline_ref}:{relative}"]).stdout
    with tempfile.TemporaryDirectory(prefix="unified-radar-kernel-") as temporary:
        work = Path(temporary)
        current = compile_suite(args.root, work / "current")
        print(run(["java", "-cp", str(current), "UnifiedKernelProbe"]).stdout.strip())
        print(run(["java", "-cp", str(current), "UnifiedNegativeProbe"]).stdout.strip())
        checked = ("RadarQuery", "RadarSpan", "RadarKernelWork", "SensorQuality", "SensorJamSource",
                   "RadarJamVerdict", "RadarJamRules", "RadarSignalModel", "AirborneAltitudeModel",
                   "RadarMeasurementError", "RadarNoiseModel", "RadarTargetBudget", "RadarEmitterModel")
        for name in checked:
            metadata = run(["java", "-m", "jdk.jdeps/com.sun.tools.javap.Main", "-classpath", str(current),
                            "-v", f"{SENSOR}.{name}"]).stdout
            flags = re.search(r"^\s*flags:.*$", metadata, re.MULTILINE)
            if "major version: 61" not in metadata or not flags or not all(
                    value in flags[0] for value in ("ACC_PUBLIC", "ACC_FINAL", "ACC_SUPER")):
                raise AssertionError("Pure production class flags changed: "+name)
            if list((current / Path(*SENSOR.split("."))).glob(f"{name}$*.class")):
                raise AssertionError("Unexpected inner class: "+name)
        print(f"PASS {len(checked)} public final top-level production class flags, Java 17")
        current_legacy = run(["java", "-cp", str(current), "LegacyKernelFingerprint"]).stdout.strip()
        print(current_legacy)
        if old is not None:
            previous = compile_suite(args.root, work / "previous", old)
            old_legacy = run(["java", "-cp", str(previous), "LegacyKernelFingerprint"]).stdout.strip()
            if old_legacy != current_legacy:
                raise AssertionError(f"Non-opt-in legacy behavior changed: {current_legacy} != {old_legacy}")
            print("PASS actual old-Work legacy fingerprint equality")
            negative = subprocess.run(["java", "-cp", str(previous), "UnifiedNegativeProbe"], text=True, capture_output=True)
            print(negative.stdout.strip())
            if negative.returncode != 2 or "CONTROL failures=6" not in negative.stdout:
                raise AssertionError("Actual old Work must fail all six unified-behavior controls\n"+negative.stdout+negative.stderr)
            print("PASS actual old-Work negative controls; old source sha256="+hashlib.sha256(old.encode()).hexdigest())
        else:
            print("SKIP old-source controls: provide --baseline-root or --baseline-ref for the actual previous Work")


if __name__ == "__main__":
    main()
