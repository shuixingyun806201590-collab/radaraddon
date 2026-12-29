"""100 m/s gameplay-scale contract and real production-kernel speed regressions.

Run with JDK 17 on PATH; --source-root selects another checkout for a negative control.
The class-name classifier, profiles and integrator are production code. Entity/NBT/log
boundaries use test doubles. This is a speed/energy test, NOT an in-game hit-rate test:
straight tail chases suppress gravity/turning, use 0.99 pre-step entity drag, and detect
relative longitudinal crossing without a proximity fuse. Live registration, seekers,
terrain, inherited velocity transforms and the separate rigid IR path need game QA.
"""
from pathlib import Path
import argparse
import json
import shutil
import subprocess
import tempfile
import test_fleet_flight as fleet

ROOT = Path(__file__).resolve().parents[2]
FLEET_CAPS = {
    'HARPOON': 80, 'SPIKE': 90, 'ONIKS': 280, 'TERMIT': 90, 'ESSM': 350, 'SM6': 400,
    'KH38MT': 220, 'LD10': 230, 'KH58': 300, 'KH31P': 320, 'AIM54': 400, 'AIM260': 450,
    'R37M': 500, 'S400_40N6': 450, 'S400_48N6': 400, 'S400_9M96E2': 350, 'PAC2': 350,
    'PAC3_MSE': 400, 'KH35U': 85, 'KH32': 450, 'VIKHR': 180,
    'SEA_SPARROW': 157.5, 'AIR_MEDIUM_ANTISHIP': 80,
}
STUBS = dict(fleet.STUBS)
# AamKind and AgmFamily themselves are compiled; these are only MC storage/API doubles.
STUBS['net/minecraft/nbt/CompoundTag.java'] = '''package net.minecraft.nbt;
public class CompoundTag {
 private final java.util.Map<String,Object> data=new java.util.HashMap<>();
 public boolean getBoolean(String k){return Boolean.TRUE.equals(data.get(k));}
 public void putBoolean(String k,boolean v){data.put(k,v);}
 public String getString(String k){return data.get(k) instanceof String s?s:"";}
 public void putString(String k,String v){data.put(k,v);}
 public void remove(String k){data.remove(k);}
}'''
STUBS['net/minecraft/world/entity/Entity.java'] = '''package net.minecraft.world.entity;
public class Entity {private final net.minecraft.nbt.CompoundTag tag=new net.minecraft.nbt.CompoundTag();
 public net.minecraft.nbt.CompoundTag getPersistentData(){return tag;}}
'''
HARNESS = r'''package com.yourname.radaraddon.flight;
import com.yourname.radaraddon.ColdEject;
import com.yourname.radaraddon.MissileFlightProfile;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.guidance.ir.IrSeekerSpec;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.fleet.FleetRound;
import java.util.*;
public class GameScaleProbe {
 static int checks;
 static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
 static void near(double a,double b,double tolerance,String message){check(Double.isFinite(a)&&Math.abs(a-b)<=tolerance,message+" actual="+a+" expected="+b);}
 static double speed(FlightWrite w){return Math.sqrt(w.vx*w.vx+w.vy*w.vy+w.vz*w.vz);}
 static FlightSample sample(MissileFlightProfile p,int tick,double velocity,boolean air,double platform){
  var s=new FlightSample();s.aero=true;s.powered=tick<p.burnTicks();s.engineTicks=tick;s.gameTime=tick;
  s.py=63;s.vx=velocity;s.bodyX=1;s.desiredX=1;s.gravity=true; // isolate propulsion; no gravity in this straight test
  s.aam=air;s.speedStack=platform;s.turnScale=1;s.distAim=1e9;s.maxAoADeg=20;s.overshootRad=Math.PI;
  s.maxSpeed=p.maxSpeed();s.minSpeed=p.minSpeed();s.thrustPerTick=p.thrustPerTick();
  s.boostTicks=p.boostTicks();s.burnTicks=p.burnTicks();s.boostThrustMultiplier=p.boostThrustMultiplier();
  s.poweredDrag=p.poweredDrag();s.coastDrag=p.coastDrag();s.turnEnergyLoss=p.turnEnergyLoss();
  s.structG=p.structGMid();s.minControlSpeed=p.minControlSpeed();s.maxTurnDegPerTick=p.maxTurnDegPerTick();
  s.maxDiveAngleDeg=p.maxDiveAngleDeg();s.dragCoeff=p.dragCoeff();s.inducedCoeff=p.inducedCoeff();
  // Fresh authored sample every tick: tuning happens once, never compounded onto a prior sample.
  return MissileFlightScale.WORLD_DEFAULT.apply(s);
 }
 static void hoverLaunch(MissileFlightProfile p){
  for(double mps:new double[]{0,2,40}){
   var v=ColdEject.releaseVelocity(mps/20,0,0,0,-1,0,1,0,0,ColdEject.slideBpt(mps/20));
   for(int i=0;i<10;i++){v[0]*=ColdEject.FREEFALL_DRAG;v[1]=(v[1]*.99-10./400)*ColdEject.freefallDragFix();}
   v=ColdEject.igniteVelocity(v[0],v[1],0,1,0,0);
   double initial=v[0];
   for(int i=0;i<10;i++){
    var s=sample(p,i,v[0],true,mps/20);s.gravity=false;s.vy=v[1];
    var w=FlightKernelWork.integrate(s,1);
    check(!w.gravity && w.vx>v[0],"powered forward acceleration without entity gravity "+mps);
    v[0]=w.vx*.99;v[1]=w.vy*.99;
   }
   System.out.printf(Locale.ROOT,"IGNITION %.0f m/s: forward %.2f -> %.2f m/s%n",mps,initial*20,v[0]*20);
  }
 }
 static void profile(String id,MissileFlightProfile p,double expected){
  var s=sample(p,0,1,false,0);near(s.maxSpeed*20,expected,1e-8,id+" default game cap");
  near(s.thrustPerTick,p.thrustPerTick()*2,1e-12,id+" acceleration once");
  near(s.dragCoeff,FlightAeroCoeff.balance(p.thrustPerTick(),p.maxSpeed())*2/6.25,1e-12,id+" authored drag balance");
  near(s.vx,1,0,id+" no instant velocity change");
  double velocity=1,peak=20,peakTime=0;int ticks=Math.max(3600,p.burnTicks()+1200);
  for(int t=0;t<ticks;t++){
   var step=sample(p,t,velocity*.99,false,0);var w=FlightKernelWork.integrate(step,1);double next=speed(w);
   check(Double.isFinite(w.px+w.py+w.pz+w.vx+w.vy+w.vz),id+" finite at "+t);
   check(next<=expected/20+1e-8,id+" actual speed bounded at "+t);
   if(t>=p.burnTicks())check(next<=velocity+1e-10,id+" unpowered cannot gain energy at "+t);
   if(next*20>peak){peak=next*20;peakTime=(t+1)/20.0;}velocity=next;
  }
  // Compare at the same speed: passive coefficients must actually decelerate, not merely avoid NaN.
  var coast=sample(p,p.burnTicks(),expected/20*.7,false,0);double initial=coast.vx;
  // The unpowered SEA_SPARROW has zero balanced quadratic drag. Check the
  // same native pre-step as the loop above, plus the kernel's no-thrust invariant.
  if(id.equals("SEA_SPARROW")){
   check(p.thrustPerTick()==0 && coast.dragCoeff==0,"unpowered Sea Sparrow profile");
   coast.vx*=.99;
   check(speed(FlightKernelWork.integrate(coast,1))<=coast.vx+1e-10,"passive round cannot accelerate");
  }
  check(speed(FlightKernelWork.integrate(coast,1))<initial,id+" drag removes energy");
  System.out.printf(Locale.ROOT,"FLIGHT %s %.6f %.6f %.6f %.6f%n",id,expected,peak,peakTime,p.burnTicks()/20.0);
 }
 static void chase(String id,MissileFlightProfile p,boolean air,double targetMps){
  double platform=air?105.0/20:0;double velocity=air?platform:1;
  double targetX=400,missileX=0,peak=velocity*20,elapsed=Double.NaN,remaining=400;
  for(int tick=0;tick<p.burnTicks();tick++){
   var s=sample(p,tick,velocity*.99,air,platform);var w=FlightKernelWork.integrate(s,1);
   double next=speed(w),nextTarget=targetX+targetMps/20,nextMissile=missileX+w.vx;
   check(Double.isFinite(next+nextTarget+nextMissile),id+" finite tail chase");
   check(next<=s.maxSpeed+(air?platform:0)+1e-8,id+" chase cap");
   peak=Math.max(peak,next*20);double nextRemaining=nextTarget-nextMissile;
   if(nextRemaining<=0){
    // Relative segment crossing, zero artificial fuse radius; moving target included in both endpoints.
    double fraction=remaining/(remaining-nextRemaining);elapsed=(tick+fraction)/20;break;
   }
   remaining=nextRemaining;targetX=nextTarget;missileX=nextMissile;velocity=next;
  }
  check(Double.isFinite(elapsed),id+" closes 400m tail gap on "+targetMps+"m/s before burnout");
  check(peak>targetMps,id+" has positive closing speed");
  System.out.printf(Locale.ROOT,"CHASE %s %.6f %.6f %.6f%n",id,targetMps,elapsed,peak);
 }
 static void platform(){
  var p=MissileFlightProfiles.forClass("Missile2tansheEntity");var s=sample(p,0,5.25,true,5.25);
  near(s.speedStack,5.25,0,"105m/s platform cap contribution is unscaled");near(s.vx,5.25,0,"inherited velocity is unscaled");
  near(s.maxSpeed+s.speedStack,300.0/20+5.25,1e-10,"platform added after authored cap scale");
  var authored=new FlightSample();authored.speedStack=5.25;authored.coastCap=7.75;authored.vx=5.25;
  MissileFlightScale.WORLD_DEFAULT.apply(authored);near(authored.coastCap,7.75,0,"measured coast cap unscaled");
  near(authored.speedStack,5.25,0,"platform does not get a second factor");
 }
 static void hover(String id,MissileFlightProfile p,double muzzle,int height,int range) {
  double x=0,y=height,vx=muzzle,vy=0,bx=1,by=0,min=height,slope=Double.NEGATIVE_INFINITY;
  double top=com.yourname.radaraddon.fleet.SpikeAttackPath.height(range,p==MissileFlightProfiles.LMUR_305);
  for(int tick=0;tick<500;tick++){
   double d=range-x, speed=Math.hypot(vx,vy);
   FlightSample s=sample(p,tick,speed,false,0);
   s.gravity=false;s.px=x;s.py=64+y;s.vx=vx;s.vy=vy;s.bodyX=bx;s.bodyY=by;
   s.distAim=Math.hypot(d,y);
   if(s.distAim<120)s.structG=p.structGTerminal();
   double offset=com.yourname.radaraddon.fleet.SpikeAttackPath.offset(top,d,p==MissileFlightProfiles.LMUR_305);
   if(tick%4==0)slope=com.yourname.radaraddon.fleet.FleetTerrainCourse.scan(x,64+y,0,d,0,d,speed,64,(a,b)->64).slope();
   double[] want=com.yourname.radaraddon.fleet.FleetAimCommand.direction(d,d<=24?offset-y:Math.max(offset-y,d*slope),0,FlightKernelWork.availableG(s,s.py,speed));
   boolean direct=p==MissileFlightProfiles.LMUR_305 && com.yourname.radaraddon.fleet.SpikeAttackPath.direct(d);
   if(direct)want=new double[]{d/s.distAim,-y/s.distAim,0};
   s.terminal=direct || s.distAim<=80;
   s.structG=p.structG(s.terminal);
   s.desiredX=want[0];s.desiredY=want[1];s.protectRackDeparture();
   check(s.rackClearance==(tick<18),"release window");
   var w=FlightKernelWork.integrate(s,1);
   if(height==20 && range==800)for(int at:new int[]{600,280,150,80})if(d>=at&&d-w.vx<at){
    check(speed(w)>=p.minControlSpeed(),"turn retains control "+id+" "+at);
    System.out.printf(Locale.ROOT,"TURN,%s,%d,%.4f,%.4f%n",id,at,speed,speed(w));
   }
   check(speed(w)>=p.minControlSpeed() && !w.gravity,"lost control "+id);
   vx=w.vx;vy=w.vy;bx=w.bodyX;by=w.bodyY;
   double u=Math.max(0,Math.min(1,(d*vx-y*vy)/(vx*vx+vy*vy)));
   if(vy<0 && y+vy<0)u=Math.min(u,-y/vy);
   double miss=Math.hypot(d-u*vx,y+u*vy);
   double step=1;
   x+=step*vx;y+=step*vy;
   if(tick<40) {
    min=Math.min(min,y);
    System.out.printf(Locale.ROOT,"HOVER,%s,%d,%d,%d,%.5f,%.5f%n",id,height,range,tick+1,y,speed(w));
    check(!w.gravity && speed(w)>=p.minControlSpeed() && (y>0 || d<10),"early drop/stall "+id);
   }
   if(height==20 && range==600 && id.equals("EO")){
    for(int at:new int[]{600,300,150,80,0})if(at==0?(y<=0||x>=range):(d>=at&&d-vx<at)){
     double normal=400*Math.abs(s.vx*vy-s.vy*vx)/speed;
     System.out.printf(Locale.ROOT,"DIVE,%d,t=%d,y=%.3f,v=%.4f,ay=%.3f,cap=%.0f,angle=%.3f,miss=%.4f%n",
          at,tick+1,s.py-64,speed(w),normal,s.structG,Math.toDegrees(Math.atan2(vy,vx)),miss);
    }
   }
   if(y<=0 || x>=range){
    check(miss<2,"segment miss "+id+" "+height+" "+range+" "+miss);
    check(vy<0,"terminal dive");
    System.out.printf(Locale.ROOT,"IMPACT,%s,%d,%d,%d,%.3f,%.3f,%.3f%n",id,height,range,tick+1,min,speed(w),miss);
    return;
   }
   check(y>0 && x<range,"miss "+id+" h="+height+" r="+range+" t="+tick+" x="+x+" y="+y+" miss="+miss);
  }
  throw new AssertionError(id+" timeout");
 }
 public static void main(String[] args){
  for(int height:new int[]{15,20,25})for(int range:new int[]{150,400,600,800}) {
   hover("SPIKE",FleetRound.SPIKE.profile(),.85,height,range);
   hover("EO",MissileFlightProfiles.LMUR_305,2,height,range);
  }
  near(MissileFlightScale.WORLD_DEFAULT.speed(),2.5,0,"world preset speed unchanged");
  near(MissileFlightScale.WORLD_DEFAULT.acceleration(),2,0,"world preset acceleration unchanged");
  Map<FleetRound,Double> targets=new EnumMap<>(FleetRound.class);
  __FLEET_TARGETS__
  check(targets.size()==23,"23 guided Fleet rounds covered");
  for(var r:FleetRound.values())if(r!=FleetRound.MK62&&!r.unguided()){
   check(targets.containsKey(r),"new guided round needs a target: "+r);profile(r.name(),r.profile(),targets.get(r));
  }
  var near=MissileFlightProfiles.forClass("Closemissile1tansheEntity");
  var second=MissileFlightProfiles.forClass("Closemissile2tansheEntity");
  check(near.equals(MissileFlightProfiles.forClass("closemissile_1")),"first airframe alias");
  check(second.equals(MissileFlightProfiles.forClass("closemissile_2")),"second airframe alias");
  check(near.maxTurnDegPerTick()==6 && second.maxTurnDegPerTick()==8.5,"turn tiers");
  check(near.burnTicks()==180 && second.burnTicks()==210,"burn tiers");
  check(near.structGMid()==220 && second.structGMid()==320,"midcourse tiers");
  check(near.structGTerminal()==265 && second.structGTerminal()==380,"terminal tiers");
  check(near.inducedCoeff()==.0032 && second.inducedCoeff()==.0026,"induced drag tiers");
  var third=MissileFlightProfiles.forClass("Closemissile3tansheEntity");
  check(third.equals(MissileFlightProfiles.forClass("radaraddon:closemissile_3tanshe")),"third entity alias");
  check(third.equals(MissileFlightProfiles.forClass("closemissile_3")),"third item alias");
  check(third.maxTurnDegPerTick()==11.5 && third.maxSpeed()==7 && third.thrustPerTick()==.14,"T4 turn and speed");
  check(third.boostTicks()==28 && third.burnTicks()==150 && third.thrustAt(27)>.14 &&
        third.thrustAt(28)==.14 && third.thrustAt(149)==.14 && third.thrustAt(150)==0,"T4 motor transitions");
  check(third.structGMid()==420 && third.structGTerminal()==500,"T4 structural limits");
  check(third.inducedCoeff()==.0042 && third.turnEnergyLoss()==.160,"T4 turn losses");
  check(near.boostTicks()==30 && second.boostTicks()==35 && near.thrustPerTick()==.09 &&
        second.thrustPerTick()==.11 && near.turnEnergyLoss()==.15 && second.turnEnergyLoss()==.13,"previous motor tiers");
  for(int rack:new int[]{13,16,88}){
   var spec=IrSeekerSpec.forRack(rack);
   var flight=IrSeekerSpec.forMissile(AamKind.IR_FOX2,rack==13?"closemissile_1":rack==16?"closemissile_2":"closemissile_3",false,true);
   var hud=AamProfile.forRack(AamKind.IR_FOX2,rack);
   check(flight==(rack==13?IrSeekerSpec.AIRCRAFT_FLIGHT_1:rack==16?IrSeekerSpec.AIRCRAFT_FLIGHT_2:IrSeekerSpec.AIRCRAFT_FLIGHT_3),"flight tier "+rack);
   check(spec.isAircraftRack() && !flight.isAircraftRack() && flight.aircraftHullHeat && spec.aircraftHullHeat,"rack and flight roles "+rack);
   check(spec.range==(rack==13?1000:rack==16?1400:1600) && spec.range==flight.range && spec.range==hud.seekerRange(),"lock limits "+rack);
   check(spec.searchHalfDeg==(rack==13?24:rack==16?42:55) && spec.searchHalfDeg==hud.railHalfConeDeg(),"rail cone "+rack);
   check(com.yourname.radaraddon.combat.CombatRangeConfig.closeAamFly(rack)==(rack==13?1600:rack==16?2200:2400),"travel budget "+rack);
   var scaled=flight.trackScaled(2.5);
   check(scaled.aircraftHullHeat && !scaled.isAircraftRack() && scaled.trackRateDegPerTick==spec.trackRateDegPerTick*2.5,"scaled flight role "+rack);
  }
  check(IrSeekerSpec.forRack(99)==IrSeekerSpec.AAM && IrSeekerSpec.aircraftKind("closemissile_10")==0,"unassigned tier");
  check(IrSeekerSpec.forMissile(AamKind.IR_FOX2,"closemissile_2",false,false)==IrSeekerSpec.AAM,"air-only guard");
  check(IrSeekerSpec.forMissile(AamKind.AA_IR_RADAR,"AntiairmissiletansheEntity",true,true)==IrSeekerSpec.DUAL,"dual tag priority");
  var medium=MissileFlightProfiles.forClass("Missile2tansheEntity");
  var far=MissileFlightProfiles.forClass("Farmissile1tansheEntity");
  var sam=MissileFlightProfiles.forClass("Groundmissile3tansheEntity");
  hoverLaunch(near);
  profile("GENERIC_IR",near,310);
  profile("GENERIC_IR_3",third,350);
  profile("GENERIC_IR_2",MissileFlightProfiles.forClass("Closemissile2tansheEntity"),330);
  profile("GENERIC_SHIP_AA",MissileFlightProfiles.forClass("AntiairmissiletansheEntity"),290);
  profile("GENERIC_DUAL",MissileFlightProfiles.forClass("portableantiairmissile_2"),340);
  profile("GENERIC_MEDIUM",medium,300);profile("GENERIC_FAR",far,400);profile("GENERIC_SAM",sam,350);
  profile("GENERIC_ARM",MissileFlightProfiles.forClass("ArmmissiletansheEntity"),250);
  var lmur=MissileFlightProfiles.forClass("com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity");
  check(lmur==MissileFlightProfiles.forClass("radaraddon:lmur_305"),"LMUR class and registry use one profile");
  check(lmur.maxSpeed()==3.0 && lmur.minSpeed()==1.05 && lmur.minControlSpeed()==.45
        && lmur.maxDiveAngleDeg()==90 && lmur.thrustPerTick()==.085 && lmur.boostTicks()==45
        && lmur.boostThrustMultiplier()==2.20 && lmur.burnTicks()==360 && lmur.maxTurnDegPerTick()==14
        && lmur.structGMid()==260 && lmur.structGTerminal()==380 && lmur.inducedCoeff()==.0022
        && lmur.poweredDrag()==.9992 && lmur.coastDrag()==.9945, "LMUR base values");
  profile("LMUR_305",lmur,150);
  profile("GENERIC_AGM",MissileFlightProfiles.forClass("Agm1tansheEntity"),120);
  profile("GENERIC_TOP_ATTACK",MissileFlightProfiles.forClass("Agm2tansheEntity"),120);
  check(MissileFlightProfiles.forClass("Agm2tansheEntity").topAttack(),"AGM top attack classification preserved");
  profile("GENERIC_CRUISE",MissileFlightProfiles.forClass("CruisemissiletansheEntity"),80);
  profile("GENERIC_GROUND",MissileFlightProfiles.forClass("Groundmissile1tansheEntity"),150);
  profile("GENERIC_CLOSE",MissileFlightProfiles.forClass("AntitanktansheEntity"),180);
  var launcher=new net.minecraft.world.entity.Entity();launcher.getPersistentData().putBoolean("radaraddon_manpads",true);
  profile("GENERIC_MANPADS",MissileFlightProfiles.forEntity(launcher),200);
  profile("ORDINANCE_SAM",MissileFlightProfiles.ordinanceSam(),350);
  var fallback=MissileFlightProfiles.forClass("UnknownProjectile");near(fallback.maxSpeed(),4,0,"fallback base cap unchanged");near(fallback.thrustPerTick(),.05,0,"fallback thrust unchanged");
  var bomb=MissileFlightProfiles.forClass("BombtansheEntity");near(bomb.thrustPerTick(),0,0,"legacy bomb unpowered");
  var rigidBomb=MunitionProfile.prototypeBomb();check(rigidBomb.withFlightScale(2.5,2)==rigidBomb,"unpowered rigid profile unchanged by scale");
  platform();
  for(double target:new double[]{60,105}){
   chase("GENERIC_IR",near,true,target);chase("GENERIC_MEDIUM",medium,true,target);chase("GENERIC_FAR",far,true,target);
   chase("GENERIC_SAM",sam,false,target);chase("ESSM",FleetRound.ESSM.profile(),false,target);
   chase("SM6",FleetRound.SM6.profile(),false,target);chase("AIM260",FleetRound.AIM260.profile(),true,target);
  }
  System.out.println("PASS "+checks+" game-scale assertions; no Minecraft runtime or full guidance hit-rate claim");
 }
}'''


def source_contracts(source):
    """Glue is not executed by the harness; protect its one-scaling ownership explicitly."""
    for n in (1, 2):
        entity = (source / f'bread/entity/Closemissile{n}tansheEntity.java').read_text(encoding='utf8')
        tick = entity.split('public void tick()', 1)[1].split('if (this.inGround)', 1)[0]
        assert 'MunitionRuntime.entityTick(this)' not in tick
        assert tick.index('super.tick();') < tick.index('CloseMissile1trailProcedure.execute(')
    admission = (source / 'munition/runtime/MunitionSpawnAdmission.java').read_text(encoding='utf8')
    assert admission.index('instanceof Closemissile1tansheEntity) return;') < admission.index('PENDING.computeIfAbsent')
    trail = (source / 'bread/procedures/CloseMissile1trailProcedure.java').read_text(encoding='utf8')
    assert trail.index('AamDropSafe.tickSuppressFlight(') < trail.index('IrSeekerFlight.tick(')
    drop = (source / 'AamDropSafe.java').read_text(encoding='utf8').split('boolean tickSuppressFlight(', 1)[1]
    assert drop.index('ff + 1') < drop.index('igniteColdEject(missile)') < drop.index('kickstartAfterFreefall(missile)') < drop.index('missile.setNoGravity(true)')
    publisher = (source / 'flight/FlightPublisher.java').read_text(encoding='utf8')
    tuning = (source / 'flight/MissileTuning.java').read_text(encoding='utf8')
    assert publisher.count('MissileTuning.sample(') == 3, 'hold/stepUnlocked/steerNow each own one scaling call; review any pipeline change'
    assert 's.maxSpeed = profile.maxSpeed();' in publisher, 'capture starts from authored profile'
    assert 'return get(e).apply(s);' in tuning, 'tuning applies one world snapshot at boundary'
    assert 's.speedStack = s.aam && kind != AamKind.VLS_SAM ? BreadMissileVsSafety.launchSpeedStackBpt(missile) : 0.0;' in publisher, 'unscaled platform contribution captured separately'


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--source-root', type=Path, default=ROOT)
    ap.add_argument('--report', type=Path)
    args = ap.parse_args()
    source = args.source_root.resolve() / 'src/main/java/com/yourname/radaraddon'
    source_contracts(source)
    names = list(dict.fromkeys(fleet.names + ['ColdEject.java', 'MissileFlightProfiles.java', 'guidance/ir/IrSeekerSpec.java', 'combat/CombatRangeConfig.java',
        'flight/MissileFlightScale.java', 'guidance/aam/AamProfile.java', 'guidance/aam/AamKind.java', 'guidance/aam/MediumAamSource.java', 'guidance/AgmFamily.java']))
    java_targets = '\n'.join('targets.put(FleetRound.%s,%.1f);' % (key, value) for key, value in FLEET_CAPS.items())
    with tempfile.TemporaryDirectory(prefix='game-scale-missiles-') as tmp:
        tmp = Path(tmp)
        files = [source / n for n in names]
        for name, content in STUBS.items():
            f = tmp / name
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(content, encoding='utf8')
            files.append(f)
        f = tmp / 'GameScaleProbe.java'
        f.write_text(HARNESS.replace('__FLEET_TARGETS__', java_targets), encoding='utf8')
        subprocess.run([shutil.which('javac'), '-encoding', 'UTF-8', '-d', str(tmp), *map(str, files), str(f)], check=True)
        result = subprocess.run([shutil.which('java'), '-cp', str(tmp), 'com.yourname.radaraddon.flight.GameScaleProbe'],
            text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        print(result.stdout, end='')
        flights, chases = [], []
        for line in result.stdout.splitlines():
            p = line.split()
            if p and p[0] == 'FLIGHT':
                flights.append(dict(id=p[1], cap_mps=float(p[2]), measured_peak_mps=float(p[3]),
                    peak_time_seconds=float(p[4]), burn_seconds=float(p[5])))
            if p and p[0] == 'CHASE':
                chases.append(dict(id=p[1], target_mps=float(p[2]), closure_seconds=float(p[3]), measured_peak_mps=float(p[4])))
        if args.report:
            args.report.parent.mkdir(parents=True, exist_ok=True)
            args.report.write_text(json.dumps(dict(passed=result.returncode == 0, source_root=str(args.source_root.resolve()),
                method='production aero kernel; straight sea-level flight; 0.99 pre-step drag; no gravity/turning/seeker/fuze',
                fleet_guided_count=len(FLEET_CAPS), flights=flights, chases=chases, minecraft_runtime='NOT_RUN',
                limitations=['Separate rigid IR runtime not simulated', 'Entity/NBT/log boundaries stubbed; live registration not exercised',
                    'Tail closure is not a guided intercept or a combat hit-rate result']), ensure_ascii=False, indent=2))
        raise SystemExit(result.returncode)


if __name__ == '__main__':
    main()
