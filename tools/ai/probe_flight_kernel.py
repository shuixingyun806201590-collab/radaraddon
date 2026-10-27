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
import com.yourname.radaraddon.guidance.AamPass;
import com.yourname.radaraddon.guidance.AamPassSnap;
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
  FlightSample aiG=role(false); aiG.ai=true;
  FlightSample plG=role(false);
  double gAi=FlightKernelWork.availableG(aiG, 80, 5);
  double gPl=FlightKernelWork.availableG(plG, 80, 5);
  check("ai factor applies once", Math.abs(gAi-gPl*0.32)<1.0e-6 && gAi<gPl);
  FlightSample small=base(); small.desiredX=Math.cos(Math.toRadians(2)); small.desiredZ=Math.sin(Math.toRadians(2));
  small.bodyX=1; small.maxAoADeg=20;
  FlightSample wide=base(); wide.desiredX=Math.cos(Math.toRadians(20)); wide.desiredZ=Math.sin(Math.toRadians(20));
  wide.bodyX=1; wide.maxAoADeg=20;
  System.out.printf(java.util.Locale.ROOT, "aoa yaw small=%.4f wide=%.4f%n", yaw(fly(small)), yaw(fly(wide)));
  check("small aoa turns less than a wide command", Math.abs(yaw(fly(small)))<Math.abs(yaw(fly(wide)))-0.01);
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
 static FlightSample roleKind(int kind) {
  if (kind==0) return role(true);
  FlightSample s=role(false);
  if (kind==2) {
   s.structG=FlightAeroCoeff.SAM_G_MID; s.maxSpeed=6.25; s.thrustPerTick=0.16;
   s.dragCoeff=FlightAeroCoeff.balance(0.16, 6.25); s.inducedCoeff=FlightAeroCoeff.SAM_INDUCED;
  }
  return s;
 }
 static double cruise(int kind) { return kind==0?3.3:kind==2?6.0:5.0; }
 // Planar fixtures: gravity is disabled, so these are the production world-vector angles in X/Z.
 static double angleRad(double ax, double az, double bx, double bz) {
  double a=Math.hypot(ax, az), b=Math.hypot(bx, bz);
  if (a<=1e-6 || b<=1e-6) return 0;
  return Math.acos(Math.max(-1, Math.min(1, (ax*bx+az*bz)/(a*b))));
 }
 static final class Shot {
  boolean early, firstHit, separated, second, steeredAfter, overshot, wasAft;
  double approachMin=1e9, reopenMin=1e9, jinkDist, sepDist, sepOpeningDeg, sepRadius, contactLosDeg;
  double maxLosDeg, turnPathDeg, signedTurnDeg, maxHeadingExcursionDeg;
  int sepTick=-1, endTick, phase=-1;
 }
 static void resetHistory(Shot s, double losRad) {
  s.maxLosDeg=Math.toDegrees(losRad);
  s.wasAft=losRad>Math.PI/2;
  s.turnPathDeg=0; s.signedTurnDeg=0; s.maxHeadingExcursionDeg=0;
 }
 static void observeHistory(Shot s, double beforeLos, double afterLos,
                            double oldVx, double oldVz, double vx, double vz) {
  s.maxLosDeg=Math.max(s.maxLosDeg, Math.toDegrees(Math.max(beforeLos, afterLos)));
  s.wasAft |= beforeLos>Math.PI/2 || afterLos>Math.PI/2;
  if (Math.hypot(oldVx, oldVz)>1e-6 && Math.hypot(vx, vz)>1e-6) {
   // Unwrap each tick rather than comparing only the two endpoint headings.
   double delta=Math.toDegrees(Math.atan2(oldVx*vz-oldVz*vx, oldVx*vx+oldVz*vz));
   s.turnPathDeg+=Math.abs(delta);
   s.signedTurnDeg+=delta;
   s.maxHeadingExcursionDeg=Math.max(s.maxHeadingExcursionDeg, Math.abs(s.signedTurnDeg));
  }
 }
 static Shot flyShot(int kind, boolean gate, double tx0, double tz0, double flee, int tJink, boolean jink) {
  Shot out=new Shot();
  Body m=new Body(); m.y=80; m.vx=cruise(kind); m.bx=1;
  double tx=tx0, tz=tz0, tvx=1.1, tvz=0;
  SurfacePassSnap snap=new SurfacePassSnap();
  AamPassSnap aamSnap=new AamPassSnap();
  boolean separated=false;
  int aft=0;
  for (int t=0;t<220;t++) {
   if (jink && t==tJink) tvz=flee;
   double dx=tx-m.x, dz=tz-m.z, dist=Math.hypot(dx, dz);
   if (jink && t==tJink && dist<4) { out.early=true; out.firstHit=true; out.jinkDist=dist; out.endTick=t; break; }
   double sp=Math.hypot(m.vx, m.vz);
   double relativeOpening=angleRad(m.vx-tvx, m.vz-tvz, dx, dz);
   double losAspect=angleRad(m.vx, m.vz, dx, dz);
   if (!separated && dist<out.approachMin) {
    out.approachMin=dist;
    resetHistory(out, losAspect);
   }
   FlightSample probe=roleKind(kind);
   probe.vx=m.vx; probe.vy=m.vy; probe.vz=m.vz; probe.py=m.y;
   double lat=FlightKernelWork.availableG(probe, m.y, sp);
   if (kind==0) SurfacePass.advance(snap, t, t, false, true, 7L, dist, relativeOpening, sp, lat);
   if (kind!=0) AamPass.advance(aamSnap, t, t, false, true, 8L, dist, relativeOpening);
   boolean allow=true;
   if (gate) {
    if (kind==0) allow=snap.phase!=SurfacePassSnap.MISSED;
    else if (aamSnap.phase==AamPassSnap.MISSED) allow=false;
    else {
     // Player medium-AAM/SAM fixtures: match markOvershoot's persistent loss of this target.
     // AI IR's explicit exemption is not represented by these fixtures.
     if (!out.overshot && !AamRecover.allow(losAspect, Math.toRadians(90), sp, lat, dist)) {
      out.overshot=true;
     }
     allow=!out.overshot;
    }
   }
   FlightSample s=roleKind(kind);
   s.px=m.x; s.py=m.y; s.pz=m.z; s.vx=m.vx; s.vy=m.vy; s.vz=m.vz;
   s.bodyX=m.bx; s.bodyY=m.by; s.bodyZ=m.bz;
   if (allow && dist>1e-6) { s.desiredX=dx/dist; s.desiredZ=dz/dist; }
   else { s.desiredX=sp>1e-6?m.vx/sp:1; s.desiredZ=sp>1e-6?m.vz/sp:0; }
   double oldVx=m.vx, oldVz=m.vz;
   FlightWrite w=fly(s);
   m.x+=w.vx; m.y+=w.vy; m.z+=w.vz; m.vx=w.vx; m.vy=w.vy; m.vz=w.vz;
   m.bx=w.bodyX; m.by=w.bodyY; m.bz=w.bodyZ;
   tx+=tvx; tz+=tvz;
   dx=tx-m.x; dz=tz-m.z; dist=Math.hypot(dx, dz);
   sp=Math.hypot(m.vx, m.vz);
   relativeOpening=angleRad(m.vx-tvx, m.vz-tvz, dx, dz);
   double afterLos=angleRad(m.vx, m.vz, dx, dz);
   if (!separated && dist<out.approachMin) {
    out.approachMin=dist;
    resetHistory(out, afterLos);
   } else {
    observeHistory(out, losAspect, afterLos, oldVx, oldVz, m.vx, m.vz);
   }
   FlightSample now=roleKind(kind);
   now.vx=m.vx; now.vy=m.vy; now.vz=m.vz; now.py=m.y;
   double latNow=FlightKernelWork.availableG(now, m.y, sp);
   if (jink && t==tJink) out.jinkDist=dist;
   if (!separated) {
    if (dist<4) {
     if (t<tJink) out.early=true;
     out.firstHit=true; out.endTick=t; break;
    }
    boolean opening=dist>out.approachMin+6 && out.approachMin>6 && out.approachMin<48;
    if (jink && t>tJink+3 && relativeOpening>Math.toRadians(100) && opening) aft++;
    else aft=0;
    if (aft>=4) {
     separated=true; out.separated=true; out.sepTick=t; out.sepDist=dist;
     out.sepOpeningDeg=Math.toDegrees(relativeOpening);
     double vBps=sp*20.0;
     out.sepRadius=latNow>1.0?(vBps*vBps)/latNow:1.0e9;
    }
   } else {
    if (allow) out.steeredAfter=true;
    if (dist<4) {
     out.second=true; out.reopenMin=dist; out.contactLosDeg=Math.toDegrees(afterLos); out.endTick=t;
     break;
    }
    if (dist<out.reopenMin) out.reopenMin=dist;
   }
   out.endTick=t;
  }
  if (kind==0) out.phase=snap.phase;
  return out;
 }
 static int[] matrix(int kind, boolean gate) {
  int second=0, valid=0, early=0, first=0, aft=0, largeTurn=0, n=0;
  double[] flee={2.4, 3.2, 4.0};
  double[] z0={1.0, 2.5};
  int[] when={20, 28};
  String name=kind==0?"AGM":kind==2?"SAM":"AAM";
  for (double f : flee) for (double z : z0) for (int tJink : when) {
   n++;
   double tx=28 + (cruise(kind)-1.1)*tJink;
   Shot s=flyShot(kind, gate, tx, z, f, tJink, true);
   boolean validMiss=s.separated && !s.firstHit && s.approachMin>6 && s.approachMin<48;
   if (s.early) early++;
   if (s.firstHit) first++;
   if (validMiss) valid++;
   if (validMiss && s.second) second++;
   if (validMiss && s.second && s.wasAft) aft++;
   if (validMiss && s.second && s.maxHeadingExcursionDeg>=90) largeTurn++;
   System.out.printf(java.util.Locale.ROOT,
    "%s gate=%s case %d flee=%.1f z=%.1f when=%d jinkDist=%.2f approach=%.2f sep=%s sepTick=%d sepDist=%.2f opening=%.1f radius=%.1f reopen=%.2f second=%s steered=%s overshot=%s contactLos=%.1f maxLos=%.1f wasAft=%s turnPath=%.1f maxHeadingExcursion=%.1f first=%s early=%s phase=%d%n",
    name, gate, n, f, z, tJink, s.jinkDist, s.approachMin, s.separated, s.sepTick, s.sepDist, s.sepOpeningDeg, s.sepRadius,
    s.reopenMin>1e8?-1:s.reopenMin, s.second, s.steeredAfter, s.overshot, s.contactLosDeg, s.maxLosDeg, s.wasAft,
    s.turnPathDeg, s.maxHeadingExcursionDeg, s.firstHit, s.early, s.phase);
  }
  return new int[]{second, valid, early, first, aft, largeTurn};
 }
 static void gates() {
  check("agm g below medium aam", FlightAeroCoeff.AGM_G_MID<FlightAeroCoeff.AAM_MED_G_MID);
  check("agm induced above medium aam", FlightAeroCoeff.AGM_INDUCED>FlightAeroCoeff.AAM_MED_INDUCED);
  Shot straight=flyShot(0, true, 70, 2, 0, 0, false);
  System.out.printf(java.util.Locale.ROOT, "straight chase approach=%.2f first=%s%n", straight.approachMin, straight.firstHit);
  check("straight chase still reaches", straight.firstHit);
  int[] agm=matrix(0, true);
  int[] aam=matrix(1, true);
  int[] sam=matrix(2, true);
  int[] open=matrix(0, false);
  check("no contacts before evasion", agm[2]==0 && aam[2]==0 && sam[2]==0 && open[2]==0);
  check("agm second hits are zero", agm[0]==0 && agm[1]==12 && agm[3]==0);
  check("aam and sam matrix has valid first misses", aam[1]==12 && sam[1]==12);
  // Keep the proposed total-contact limit; diagnostic geometry must not exempt failed samples.
  check("aam and sam second contacts stay rare", aam[0]<=2 && sam[0]<=2);
  AamPassSnap switched=new AamPassSnap();
  switched.phase=AamPassSnap.MISSED; switched.targetId=8L; switched.minDist=10; switched.recede=4; switched.stamp=5;
  AamPass.advance(switched, 5, 40, false, true, 9L, 30, 0);
  check("a reachable new target can be intercepted after a miss", switched.phase!=AamPassSnap.MISSED && switched.targetId==9L && switched.minDist==30 && switched.recede==0);
  AamPassSnap sameTick=new AamPassSnap();
  sameTick.targetId=8L; sameTick.minDist=20; sameTick.recede=3; sameTick.stamp=6;
  AamPass.advance(sameTick, 6, 40, false, true, 9L, 200, Math.toRadians(140));
  check("a same-tick target change clears the old pass", sameTick.targetId==9L && sameTick.recede==0 && sameTick.phase!=AamPassSnap.MISSED);
  check("ungated baseline still reintercepts", open[0]>0 && open[1]==12);
  System.out.printf(java.util.Locale.ROOT,
   "second contacts aam=%d (aft history=%d, large turn=%d) sam=%d (aft history=%d, large turn=%d)%n",
   aam[0], aam[4], aam[5], sam[0], sam[4], sam[5]);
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
  boolean leadOvershot=false;
  for (int t=0;t<80;t++) {
   double tx=20+t*2.0, dx=tx-lead.x, dist=Math.abs(dx);
   double sp=Math.abs(lead.vx);
   double rear=dx*lead.vx<0 && sp>1e-6 && dist>1e-6 ? Math.PI : 0;
   if (!leadOvershot && !AamRecover.allow(rear, Math.toRadians(90), sp, FlightAeroCoeff.AAM_MED_G_MID, dist)) {
    leadOvershot=true;
   }
   boolean allow=!leadOvershot;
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
  System.out.println("aamValid="+aam[1]+" aamSecond="+aam[0]+" aamAftHistory="+aam[4]+" agmEarly="+agm[2]);
 }
 static void closeMissile() {
  MunitionProfile v1=MunitionProfile.prototypeCloseMissileV1();
  MunitionProfile v2=MunitionProfile.prototypeCloseMissile();
  check("close missile profile is version 2", v2.version==2 && v1.version==1);
  double q=0.5*1.225*132*132;
  double v1Lift=q*v1.referenceArea*v1.maxLiftCoefficient/12;
  double v2Lift=q*v2.referenceArea*v2.maxLiftCoefficient/12;
  double v2Drag=q*v2.referenceArea*v2.zeroLiftDragCoefficient;
  System.out.printf(java.util.Locale.ROOT, "close lift v1=%.2f v2=%.2f drag=%.2f%n", v1Lift, v2Lift, v2Drag);
  check("version 2 lift is above the rocket copy", v2Lift>80 && v1Lift<5);
  check("version 2 zero-lift drag still matches sustain thrust", Math.abs(v2Drag-38.42)<0.2);
  double lat=track(v2);
  double old=track(v1);
  System.out.printf(java.util.Locale.ROOT, "close track lateral v1=%.2f v2=%.2f%n", old, lat);
  check("version 2 track develops lateral speed", lat>25 && lat>old*4);
  survey();
 }
 static void survey() {
  double[] speeds={40, 132, 200};
  double[] densities={1.225, 0.70};
  int[] phases={MunitionState.ENGINE_SUSTAIN, MunitionState.ENGINE_COAST};
  double[] fuels={2, 0};
  int[] signs={1, -1};
  for (double speed : speeds) for (double density : densities) for (int phase : phases)
   for (double fuel : fuels) for (int sign : signs) {
    if (phase==MunitionState.ENGINE_COAST && fuel>0) continue;
    if (phase==MunitionState.ENGINE_SUSTAIN && fuel<=0) continue;
    ShotRow row=runRow(MunitionProfile.prototypeCloseMissile(), speed, density, phase, fuel, sign, 40);
    System.out.printf(java.util.Locale.ROOT,
     "close row v0=%.1f dens=%.3f phase=%d fuel=%.1f sign=%d lat=%.2f vend=%.2f loss=%.2f lift=%.2f induced=%.2f drag0=%.2f cross=%.2f thrust=%.2f g=%.2f valid=%s%n",
     speed, density, phase, fuel, sign, row.lat, row.end, row.loss, row.lift, row.induced, row.drag0, row.cross, row.thrust, row.gravity, row.valid);
    check("close row stays finite", row.valid && Double.isFinite(row.end));
    if (phase==MunitionState.ENGINE_COAST) check("coast turn does not add speed", row.end<=speed+0.05);
    if (sign>0) check("positive command gains +X", row.vx>0.0);
    else check("negative command gains -X", row.vx<0.0);
   }
  ShotRow slow=runRow(MunitionProfile.prototypeCloseMissile(), 8, 1.225, MunitionState.ENGINE_COAST, 0, 1, 20);
  System.out.printf(java.util.Locale.ROOT, "close cold lat=%.3f vend=%.3f%n", slow.lat, slow.end);
  check("cold low speed stays slow", slow.valid && slow.end<12);
 }
 static final class ShotRow {
  double lat, end, loss, lift, induced, drag0, cross, thrust, gravity, vx;
  boolean valid;
 }
 static ShotRow runRow(MunitionProfile profile, double speed, double density, int phase, double fuel, int sign, int ticks) {
  ShotRow row=new ShotRow();
  MunitionState state=new MunitionState();
  state.velocityZ=speed; state.quaternionW=1; state.fuelMassKg=fuel;
  state.massKg=profile.dryMassKg+fuel;
  state.enginePhase=phase; state.elapsedSeconds=1; state.engineElapsedSeconds=phase==MunitionState.ENGINE_COAST?20:2;
  FlightCommand command=new FlightCommand();
  command.guidance.set(sign, 0, 0, true, Math.PI, 30);
  EnvironmentSnapshot env=new EnvironmentSnapshot();
  env.gravityY=0; env.densityKgPerBlock3=density;
  FlightStepResult out=new FlightStepResult();
  FlightScratch scratch=new FlightScratch();
  row.valid=true;
  for (int i=0;i<ticks;i++) {
   FlightKernelWork.step(profile, state, command, env, out, scratch);
   if (!out.valid) { row.valid=false; break; }
   state.copyFrom(out.nextState);
  }
  row.vx=state.velocityX; row.lat=Math.hypot(state.velocityX, state.velocityY); row.end=Math.hypot(state.velocityX, Math.hypot(state.velocityY, state.velocityZ));
  row.loss=speed-row.end; row.lift=scratch.diagLiftN; row.induced=scratch.diagInducedN; row.drag0=scratch.diagZeroDragN;
  row.cross=scratch.diagCrossflowN; row.thrust=scratch.diagThrustN; row.gravity=env.gravityY;
  return row;
 }
 static double track(MunitionProfile profile) {
  MunitionState state=new MunitionState();
  state.velocityZ=132; state.quaternionW=1; state.fuelMassKg=2; state.massKg=12;
  state.enginePhase=MunitionState.ENGINE_SUSTAIN; state.elapsedSeconds=1; state.engineElapsedSeconds=2;
  FlightCommand command=new FlightCommand();
  command.guidance.set(1, 0, 0, true, Math.PI, 30);
  EnvironmentSnapshot env=new EnvironmentSnapshot();
  env.gravityY=0;
  FlightStepResult out=new FlightStepResult();
  FlightScratch scratch=new FlightScratch();
  for (int i=0;i<40;i++) {
   FlightKernelWork.step(profile, state, command, env, out, scratch);
   if (!out.valid) return -1;
   state.copyFrom(out.nextState);
  }
  return Math.hypot(state.velocityX, state.velocityY);
 }
 public static void main(String[] args) {
  units();
  continuity();
  closeMissile();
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
        "guidance/AamPassSnap.java", "guidance/AamPass.java",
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
