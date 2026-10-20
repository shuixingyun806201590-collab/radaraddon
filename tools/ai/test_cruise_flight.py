"""Conventional cruise tuning through production profiles and FlightKernelWork; not a game test."""
import subprocess
import tempfile
from pathlib import Path
from test_fleet_flight import STUBS, names
from test_munition_runtime import STUBS as RUNTIME
from test_weapon_destruction import tool

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
STUBS = dict(STUBS)
STUBS.update({k: v for k, v in RUNTIME.items() if k.startswith("net/minecraft/nbt/")})
STUBS["net/minecraft/world/entity/Entity.java"] = """package net.minecraft.world.entity;
public class Entity {private final net.minecraft.nbt.CompoundTag tag=new net.minecraft.nbt.CompoundTag();
public net.minecraft.nbt.CompoundTag getPersistentData(){return tag;}}"""
STUBS["com/yourname/radaraddon/combat/CombatRangeConfig.java"] = """package com.yourname.radaraddon.combat;
public class CombatRangeConfig {public static final double VLS_SAM_THRUST=.07,VLS_SAM_MAX_BPT=4.5,
FAR_AAM_THRUST=.07,FAR_AAM_MAX_BPT=6,AAM_THRUST=.07,AAM_MAX_BPT=5,IR_AAM_MAX_BPT=4;}"""
HARNESS = """package com.yourname.radaraddon.flight;
import com.yourname.radaraddon.*;
public class CruiseFlightTest {
 static int count;static void check(boolean b,String m){count++;if(!b)throw new AssertionError(m);}
 static FlightSample sample(MissileFlightProfile p,double speed,boolean terminal){
  var s=new FlightSample();s.aero=true;s.powered=true;s.py=180;s.vx=speed;s.bodyX=1;s.desiredZ=1;
  s.maxAoADeg=20;s.overshootRad=Math.PI;s.turnScale=1;s.distAim=1000;
  s.maxTurnDegPerTick=p.maxTurnDegPerTick();s.thrustPerTick=p.thrustPerTick();s.maxSpeed=p.maxSpeed();
  s.minSpeed=p.minSpeed();s.maxDiveAngleDeg=p.maxDiveAngleDeg();s.boostTicks=p.boostTicks();
  s.burnTicks=p.burnTicks();s.boostThrustMultiplier=p.boostThrustMultiplier();
  s.poweredDrag=p.poweredDrag();s.coastDrag=p.coastDrag();s.turnEnergyLoss=p.turnEnergyLoss();
  s.structG=p.structG(terminal);s.minControlSpeed=p.minControlSpeed();s.dragCoeff=p.dragCoeff();s.inducedCoeff=p.inducedCoeff();
  return s;
 }
 static int quarterTurn(MissileFlightProfile p,double speed,boolean terminal){
  var s=sample(p,speed,terminal);
  for(int t=0;t<600;t++){
   s.gameTime=t;s.engineTicks=t;s.powered=t<p.burnTicks();
   var w=FlightKernelWork.integrate(s,1);
   double sp=Math.sqrt(w.vx*w.vx+w.vy*w.vy+w.vz*w.vz);
   check(Double.isFinite(sp)&&sp<=p.maxSpeed()+1e-8,"finite capped speed");
   s.vx=w.vx;s.vy=w.vy;s.vz=w.vz;s.bodyX=w.bodyX;s.bodyY=w.bodyY;s.bodyZ=w.bodyZ;s.py=w.py;
   if(Math.atan2(w.vz,w.vx)>=Math.toRadians(85))return t+1;
  }
  return 600;
 }
 public static void main(String[] args){
  var p=MissileFlightProfiles.forClass("com.yourname.radaraddon.bread.entity.CruisemissiletansheEntity");
  var old=MissileFlightProfiles.forClass("com.yourname.radaraddon.bread.entity.NuclearcruisemissiletansheEntity");
  check(old.structGMid()==60&&old.structGTerminal()==78&&old.maxDiveAngleDeg()==45,"nuclear profile unchanged");
  check(p.maxSpeed()==old.maxSpeed()&&p.thrustPerTick()==old.thrustPerTick()&&p.burnTicks()==old.burnTicks(),"not a speed or range buff");
  for(boolean terminal:new boolean[]{false,true})for(double speed:new double[]{1.5,3.2}){
   int before=quarterTurn(old,speed,terminal),after=quarterTurn(p,speed,terminal);
   check(after<before*.85,"material turn response improvement");
   check(after>10,"no instant turn");
   System.out.printf("turn85 terminal=%s initial=%.1f old=%d new=%d ticks%n",terminal,speed,before,after);
  }
  var low=sample(p,.1,true);var fast=sample(p,3.2,true);
  check(FlightKernelWork.availableG(low,180,.1)<FlightKernelWork.availableG(fast,180,3.2)*.01,"low speed has no artificial authority floor");
  var coast=sample(p,3.2,true);coast.powered=false;coast.gravity=true;
  var w=FlightKernelWork.integrate(coast,1);
  check(Math.sqrt(w.vx*w.vx+w.vy*w.vy+w.vz*w.vz)<3.2,"unpowered turning cannot create energy");
  var pass=new com.yourname.radaraddon.guidance.SurfacePassSnap();
  com.yourname.radaraddon.guidance.SurfacePass.advance(pass,1,100,false,true,7,10,0,3.2,117);
  for(int t=2;t<=6;t++)com.yourname.radaraddon.guidance.SurfacePass.advance(pass,t,100+t,false,true,7,10+t*2,Math.PI,3.2,117);
  check(pass.phase==com.yourname.radaraddon.guidance.SurfacePassSnap.MISSED,"overshoot still latches");
  System.out.println("PASS cruise flight "+count+" (includes per-tick bounds)");
 }
}"""

def main():
    sources = list(dict.fromkeys(names + ["MissileFlightProfiles.java", "guidance/AgmFamily.java", "guidance/aam/AamKind.java"]))
    with tempfile.TemporaryDirectory(prefix="cruise-flight-") as temp:
        dest = Path(temp)
        files = [SRC / n for n in sources]
        for n, s in STUBS.items():
            f = dest / n
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(s, encoding="utf-8")
            files.append(f)
        h = dest / "CruiseFlightTest.java"
        h.write_text(HARNESS, encoding="utf-8")
        subprocess.run([tool("javac"), "-encoding", "UTF-8", "-d", temp, *map(str, files), str(h)], check=True)
        subprocess.run([tool("java"), "-cp", temp, "com.yourname.radaraddon.flight.CruiseFlightTest"], check=True)

if __name__ == "__main__":
    main()
