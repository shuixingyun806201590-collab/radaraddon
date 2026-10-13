"""Compile the production flight formulas and fail on regression.

Run: python tools/ai/probe_flight_kernel.py [--jdk <JDK directory>]
The harness calls FlightKernelWork, SurfacePass and AamRecover. It does not copy their math.
"""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

SOURCE = r'''package com.yourname.radaraddon.flight;
import com.yourname.radaraddon.guidance.AamRecover;
import com.yourname.radaraddon.guidance.SurfacePass;
import com.yourname.radaraddon.guidance.SurfacePassSnap;
public class AeroProbe {
 static int fails;
 static void check(String name, boolean ok) {
  if (!ok) { fails++; System.out.println("FAIL "+name); }
  else System.out.println("OK "+name);
 }
 static FlightSample base() {
  FlightSample s=new FlightSample();
  s.aero=true; s.py=80; s.vx=5; s.bodyX=1; s.desiredX=1;
  s.maxSpeed=100; s.minSpeed=0; s.structG=200; s.minControlSpeed=1;
  s.maxTurnDegPerTick=8; s.turnScale=1; s.maxDiveAngleDeg=89; s.maxAoADeg=20;
  s.overshootRad=Math.PI; s.dragCoeff=0; s.inducedCoeff=0;
  s.gravity=true;
  return s;
 }
 static FlightWrite fly(FlightSample s) { return FlightKernelWork.integrate(s, 1); }
 static double yaw(FlightWrite w) { return Math.toDegrees(Math.atan2(w.vz, w.vx)); }
 static double speed(FlightWrite w) { return Math.sqrt(w.vx*w.vx+w.vy*w.vy+w.vz*w.vz); }
 static void units() {
  FlightSample a=base(); a.desiredZ=Math.sin(Math.toRadians(20)); a.desiredX=Math.cos(Math.toRadians(20));
  a.bodyZ=a.desiredZ; a.bodyX=a.desiredX;
  FlightWrite w=fly(a);
  double sp=speed(w);
  check("pure turn keeps speed", Math.abs(sp-5)<1.0e-6);
  check("pure turn is finite", Double.isFinite(w.vx)&&Double.isFinite(w.vy)&&Double.isFinite(w.vz));
  FlightSample drag=base(); drag.dragCoeff=0.002; drag.desiredX=1;
  FlightWrite d=fly(drag);
  check("drag removes energy", speed(d)<4.99);
  FlightSample g=base(); g.gravity=false; g.py=100; g.desiredX=1; g.bodyX=1;
  FlightWrite gw=fly(g);
  double vBps2=speed(gw)*speed(gw)*400;
  double ke0=200*25;
  double ke1=0.5*vBps2;
  double pe0=10*100;
  double pe1=10*gw.py;
  check("gravity energy stays near conserved", Math.abs((ke1+pe1)-(ke0+pe0))<2.0);
  FlightSample hi=base(); hi.py=3000; hi.vx=2; hi.minControlSpeed=4; hi.structG=200;
  hi.desiredZ=1; hi.desiredX=0; hi.bodyX=1;
  FlightSample lo=base(); lo.py=63; lo.vx=2; lo.minControlSpeed=4; lo.structG=200;
  lo.desiredZ=1; lo.desiredX=0; lo.bodyX=1;
  check("thin air turns less", Math.abs(yaw(fly(hi)))<Math.abs(yaw(fly(lo)))-0.01);
  FlightSample ai=base(); ai.ai=true; ai.desiredZ=1; ai.desiredX=0;
  FlightSample pl=base(); pl.desiredZ=1; pl.desiredX=0;
  check("ai command is weaker", Math.abs(yaw(fly(ai)))<Math.abs(yaw(fly(pl)))-0.05);
 }
 static void continuity() {
  FlightSample a=base(); a.desiredX=Math.cos(Math.toRadians(0.49)); a.desiredZ=Math.sin(Math.toRadians(0.49));
  FlightSample b=base(); b.desiredX=Math.cos(Math.toRadians(0.51)); b.desiredZ=Math.sin(Math.toRadians(0.51));
  double ya=yaw(fly(a)), yb=yaw(fly(b));
  check("0.49 deg stays small", ya>0 && ya<1.0);
  check("0.51 turns at least as far", yb+1.0e-6>=ya && yb<1.0);
  FlightSample rev=base(); rev.desiredX=-1; rev.desiredZ=0;
  FlightWrite rw=fly(rev);
  double rsp=speed(rw);
  double deflection=rsp>1e-9?Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,rw.vx/rsp)))):180;
  System.out.printf(java.util.Locale.ROOT, "reverse deflection=%.6f%n", deflection);
  check("reverse does not stick or flip", deflection>0.05 && deflection<90);
  FlightSample slow=base(); slow.vx=0.05; slow.minControlSpeed=2.5; slow.desiredX=0; slow.desiredZ=1; slow.bodyX=1;
  check("low dynamic pressure does not spin", Math.abs(yaw(fly(slow)))<0.5);
  FlightSample z=base(); z.vx=0; z.bodyX=1; z.desiredX=1; z.powered=false;
  check("coast does not invent speed", speed(fly(z))<1.0e-6);
  FlightSample p=base(); p.vx=0; p.bodyX=1; p.desiredX=1; p.powered=true; p.thrustPerTick=0.05;
  p.burnTicks=100; p.boostTicks=0; p.minSpeed=2;
  double ps=speed(fly(p));
  check("thrust adds speed without min-speed fill", ps>0.04 && ps<0.08);
 }
 static FlightSample role(boolean agm) {
  FlightSample s=base();
  s.py=80; s.maxAoADeg=20; s.turnScale=1; s.powered=true;
  s.burnTicks=500; s.boostTicks=10; s.boostThrustMultiplier=1.25; s.engineTicks=20;
  if (agm) {
   s.structG=FlightAeroCoeff.AGM_G_MID; s.maxSpeed=3.8; s.minSpeed=1.05; s.minControlSpeed=2.5;
   s.maxTurnDegPerTick=6; s.thrustPerTick=0.045;
   s.dragCoeff=FlightAeroCoeff.balance(0.045, 3.8); s.inducedCoeff=FlightAeroCoeff.AGM_INDUCED;
  } else {
   s.structG=FlightAeroCoeff.AAM_MED_G_MID; s.maxSpeed=5.25; s.minSpeed=1.5; s.minControlSpeed=1.15;
   s.maxTurnDegPerTick=8; s.thrustPerTick=0.08; s.aam=true;
   s.dragCoeff=FlightAeroCoeff.balance(0.08, 5.25); s.inducedCoeff=FlightAeroCoeff.AAM_MED_INDUCED;
  }
  return s;
 }
 static final class Body { double x,y,z,vx,vy,vz,bx,by,bz; }
 static int[] evade(boolean agm) {
  int second=0, valid=0, immediate=0;
  double[] flee={2.4, 3.2, 4.0};
  int[] jinkZ={28, 44};
  int[] when={14, 20};
  int n=0;
  for (double f : flee) for (int z : jinkZ) for (int tJink : when) {
   n++;
   Body m=new Body(); m.y=80; m.vx=agm?3.3:5.0; m.bx=1;
   double tx=36, tz=z*0.15, tvx=0, tvz=0;
   SurfacePassSnap snap=new SurfacePassSnap();
   boolean separated=false; double minAfter=1e9; boolean hitSecond=false; boolean firstHit=false;
   for (int t=0;t<160;t++) {
    if (t==tJink) tvz=f;
    double dx=tx-m.x, dz=tz-m.z, dist=Math.hypot(dx, dz);
    double sp=Math.hypot(m.vx, m.vz);
    double rear=0;
    double rvx=m.vx-tvx, rvz=m.vz-tvz, rsp=Math.hypot(rvx, rvz);
    if (rsp>1e-6 && dist>1e-6) {
     double dot=(rvx*dx+rvz*dz)/(rsp*dist);
     rear=Math.acos(Math.max(-1, Math.min(1, dot)));
    }
    boolean shaping=false;
    FlightSample probe=role(agm);
    probe.vx=m.vx; probe.vy=m.vy; probe.vz=m.vz; probe.py=m.y;
    double lat=FlightKernelWork.availableG(probe, m.y, sp);
    if (agm) SurfacePass.advance(snap, t, t, shaping, true, 7L, dist, rear, sp, lat);
    boolean allow=true;
    if (agm) allow=snap.phase!=SurfacePassSnap.MISSED;
    else allow=AamRecover.allow(rear, Math.toRadians(90), sp, lat, dist);
    FlightSample s=role(agm);
    s.px=m.x; s.py=m.y; s.pz=m.z; s.vx=m.vx; s.vy=m.vy; s.vz=m.vz;
    s.bodyX=m.bx; s.bodyY=m.by; s.bodyZ=m.bz;
    if (allow && dist>1e-6) { s.desiredX=dx/dist; s.desiredZ=dz/dist; }
    else { s.desiredX=sp>1e-6?m.vx/sp:1; s.desiredZ=sp>1e-6?m.vz/sp:0; }
    FlightWrite w=fly(s);
    m.x+=w.vx; m.y+=w.vy; m.z+=w.vz; m.vx=w.vx; m.vy=w.vy; m.vz=w.vz;
    m.bx=w.bodyX; m.by=w.bodyY; m.bz=w.bodyZ;
    tx+=tvx; tz+=tvz;
    dx=tx-m.x; dz=tz-m.z; dist=Math.hypot(dx, dz);
    if (t<tJink) continue;
    if (dist<minAfter) minAfter=dist;
    if (!separated && rear>Math.toRadians(100) && t>tJink+3 && dist>minAfter+6) separated=true;
    if (!separated && dist<4) { firstHit=true; break; }
    if (separated && dist<4) { hitSecond=true; break; }
   }
   if (!firstHit && minAfter>6) valid++;
   if (hitSecond) second++;
   if (firstHit) immediate++;
   System.out.printf(java.util.Locale.ROOT, "%s case %d jink=%d flee=%.1f when=%d min=%.2f second=%s first=%s phase=%d%n",
    agm?"AGM":"AAM", n, z, f, tJink, minAfter, hitSecond, firstHit, agm?snap.phase:-1);
  }
  return new int[]{second, valid, immediate};
 }
 static void gates() {
  check("agm g below medium aam", FlightAeroCoeff.AGM_G_MID<FlightAeroCoeff.AAM_MED_G_MID);
  check("agm induced above medium aam", FlightAeroCoeff.AGM_INDUCED>FlightAeroCoeff.AAM_MED_INDUCED);
  int[] agm=evade(true);
  int[] aam=evade(false);
  check("agm second hits are zero", agm[0]==0);
  check("agm matrix has valid misses", agm[1]>=12);
  System.out.println("forwardHemisphereAamContacts="+aam[0]);
  check("close aft aspect is denied", !AamRecover.allow(Math.PI, Math.toRadians(90), 5, FlightAeroCoeff.AAM_MED_G_MID, 24));
  check("far aft aspect can still be allowed", AamRecover.allow(Math.PI, Math.toRadians(90), 5, FlightAeroCoeff.AAM_MED_G_MID, 200));
  Body m=new Body(); m.y=80; m.vx=2.4; m.bx=1;
  double min=1e9; SurfacePassSnap snap=new SurfacePassSnap();
  for (int t=0;t<220;t++) {
   double dx=90-m.x, dz=0-m.z, dist=Math.hypot(Math.hypot(dx, dz), 80-m.y);
   double sp=Math.sqrt(m.vx*m.vx+m.vy*m.vy+m.vz*m.vz);
   FlightSample gate=role(true); gate.vx=m.vx; gate.vy=m.vy; gate.vz=m.vz; gate.py=m.y;
   double rear=0;
   if (sp>1e-6 && dist>1e-6) {
    double dot=(m.vx*dx+m.vy*(80-m.y)+m.vz*dz)/(sp*dist);
    rear=Math.acos(Math.max(-1, Math.min(1, dot)));
   }
   SurfacePass.advance(snap, t, t, false, true, 3L, dist, rear, sp, FlightKernelWork.availableG(gate, m.y, sp));
   FlightSample s=role(true); s.gravity=false;
   s.px=m.x; s.py=m.y; s.pz=m.z; s.vx=m.vx; s.vy=m.vy; s.vz=m.vz;
   s.bodyX=m.bx; s.bodyY=m.by; s.bodyZ=m.bz;
   if (dist>1e-6) { s.desiredX=dx/dist; s.desiredY=(80-m.y)/dist; s.desiredZ=dz/dist; }
   FlightWrite w=fly(s);
   m.x+=w.vx; m.y+=w.vy; m.z+=w.vz; m.vx=w.vx; m.vy=w.vy; m.vz=w.vz;
   m.bx=w.bodyX; m.by=w.bodyY; m.bz=w.bodyZ;
   double after=Math.hypot(Math.hypot(90-m.x, -m.z), 80-m.y);
   min=Math.min(min, after);
   if (after<4) break;
  }
  System.out.printf(java.util.Locale.ROOT, "ship attack min=%.3f phase=%d%n", min, snap.phase);
  check("reachable ship attack hits", min<4 && snap.phase!=SurfacePassSnap.MISSED);
  Body lead=new Body(); lead.y=80; lead.vx=5.0; lead.bx=1;
  double leadMin=1e9;
  for (int t=0;t<80;t++) {
   double tx=20+t*2.0, dx=tx-lead.x, dist=Math.abs(dx);
   double sp=Math.abs(lead.vx);
   double rear=dx*lead.vx<0 && sp>1e-6 && dist>1e-6 ? Math.PI : 0;
   boolean allow=AamRecover.allow(rear, Math.toRadians(90), sp, FlightAeroCoeff.AAM_MED_G_MID, dist);
   FlightSample s=role(false);
   s.px=lead.x; s.py=lead.y; s.pz=lead.z; s.vx=lead.vx; s.vy=lead.vy; s.vz=lead.vz;
   s.bodyX=lead.bx; s.bodyY=lead.by; s.bodyZ=lead.bz;
   if (allow && dist>1e-6) s.desiredX=Math.copySign(1, dx);
   else s.desiredX=lead.vx>=0?1:-1;
   FlightWrite w=fly(s);
   lead.x+=w.vx; lead.vx=w.vx; lead.bx=w.bodyX; lead.by=w.bodyY; lead.bz=w.bodyZ;
   leadMin=Math.min(leadMin, dist);
   if (dist<4) break;
  }
  check("aam can still catch a reachable lead", leadMin<4);
  check("sam keeps the aam recover gate", FlightAeroCoeff.SAM_G_MID>FlightAeroCoeff.AGM_G_MID
   && AamRecover.allow(0, Math.toRadians(90), 5, FlightAeroCoeff.SAM_G_MID, 40));
  SurfacePassSnap skim=new SurfacePassSnap();
  for (int t=0;t<30;t++) SurfacePass.advance(skim, t, t, true, true, 9L, 80, Math.toRadians(140), 3, 40);
  check("sea skim shaping is not a miss", skim.phase!=SurfacePassSnap.MISSED);
  SurfacePassSnap pop=new SurfacePassSnap();
  for (int t=0;t<30;t++) SurfacePass.advance(pop, t, t, true, true, 9L, 70, Math.toRadians(150), 3, 40);
  check("top attack shaping is not a miss", pop.phase!=SurfacePassSnap.MISSED);
  SurfacePassSnap once=new SurfacePassSnap();
  SurfacePass.advance(once, 40, 40, false, true, 4L, 20, Math.toRadians(140), 3.2, 50);
  int recede=once.recede; int phase=once.phase;
  SurfacePass.advance(once, 40, 40, false, true, 4L, 30, Math.toRadians(150), 3.2, 50);
  check("same tick does not double count", once.recede==recede && once.phase==phase);
  SurfacePassSnap copy=new SurfacePassSnap();
  copy.phase=once.phase; copy.minDist=once.minDist; copy.recede=once.recede; copy.stamp=Long.MIN_VALUE; copy.targetId=once.targetId;
  SurfacePass.advance(copy, 41, 41, false, true, 4L, once.minDist+4, Math.toRadians(140), 3.2, 40);
  check("restored snap continues", copy.targetId==4L && copy.phase>=once.phase);
  check("stale write loses to sync", !FlightStepGuard.accept(8, 8, 7, 8));
  check("sync write replaces pending", FlightStepGuard.accept(8, 7, 8, 8));
  check("old bank write is rejected", !FlightStepGuard.accept(0, 0, 3, 8));
  System.out.println("aamValid="+aam[1]+" aamSecond="+aam[0]+" agmImmediate="+agm[2]);
 }
 public static void main(String[] args) {
  units();
  continuity();
  gates();
  if (fails!=0) { System.out.println("FAILED "+fails); System.exit(1); }
  System.out.println("ALL PASSED");
 }
}
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", help="JDK directory containing bin/javac and bin/java")
    args = parser.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        parser.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    root = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
    names = [
        "flight/FlightSample.java", "flight/FlightWrite.java", "flight/FlightKernelWork.java",
        "flight/FlightAeroCoeff.java", "flight/FlightStepGuard.java",
        "flight/MunitionProfile.java", "flight/MunitionState.java", "flight/FlightCommand.java",
        "flight/FlightGuidance.java", "flight/ControlSurfaceProfile.java", "flight/FlightMassCenters.java",
        "flight/FlightAssemblyInput.java", "flight/FlightAssemblyModule.java", "flight/FlightAssemblyEngine.java",
        "flight/EnvironmentSnapshot.java", "flight/FlightStepResult.java", "flight/FlightScratch.java",
        "guidance/SurfacePassSnap.java", "guidance/SurfacePass.java", "guidance/AamRecover.java",
    ]
    files = [root / name for name in names]
    for file in files:
        print(file.name, "SHA256", hashlib.sha256(file.read_bytes()).hexdigest(), flush=True)
    with tempfile.TemporaryDirectory(prefix="radar-aero-probe-") as folder:
        harness = Path(folder) / "AeroProbe.java"
        harness.write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, files), str(harness)], check=True)
        subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.flight.AeroProbe"], check=True)


if __name__ == "__main__":
    main()
