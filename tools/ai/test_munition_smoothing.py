#!/usr/bin/env python3
"""Client flight smoothing for fast weapons (user 10-23: fast weapon models twitch / stutter with the server tick rate).

Compiles the real MunitionTrack (no game types) and flies a 15 blocks/tick missile through a server whose tick rate
drops (20 -> 8 TPS), stalls for 600 ms and then catches up in a burst, with network jitter, drawn at 60 FPS. Compares
the old client behaviour (snap to every server position, fly the clamped 3.9 blocks/tick velocity in between, 20 Hz) with
the track: the track must never draw the model moving backwards and must keep frame steps even; the old behaviour must
show the backward jumps (positive control). Static checks cover the wiring.
"""
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
FAILS = []


def check(ok, name):
    print(("PASS " if ok else "FAIL ") + name)
    if not ok:
        FAILS.append(name)


HARNESS = r"""
package com.yourname.radaraddon.client;
public class TrackHarness {
  // server tick times (ms): 20 TPS, then 8 TPS, a 600 ms stall, a 12-tick catch-up burst, 20 TPS again
  static java.util.List<double[]> packets(double speed, long seed){
    java.util.Random rnd=new java.util.Random(seed); java.util.List<double[]> pk=new java.util.ArrayList<>();
    int tick=0; double t=0;
    java.util.List<Double> times=new java.util.ArrayList<>();
    for(t=0;t<1000;t+=50)times.add(t);
    for(t=1000;t<2000;t+=125)times.add(t);
    for(int i=0;i<12;i++)times.add(2600.0+i*0.3);
    for(t=2650;t<4000;t+=50)times.add(t);
    for(double tt:times){tick++;pk.add(new double[]{tt+rnd.nextDouble()*12,tick*speed});}
    pk.sort((x,y)->Double.compare(x[0],y[0]));
    return pk;
  }
  static void run(String tag,double speed){
    java.util.List<double[]> pk=packets(speed,7);
    MunitionTrack tr=new MunitionTrack(); double[] out=new double[3];
    double xOld=0,x=0,acc=0; double clampV=Math.min(speed,3.9);
    int k=0,backN=0,backO=0; double prevN=0,prevO=0;
    java.util.List<Double> stepsN=new java.util.ArrayList<>(),stepsO=new java.util.ArrayList<>(),slowN=new java.util.ArrayList<>(),slowO=new java.util.ArrayList<>();
    for(double f=0; f<4000; f+=1000.0/60){
      while(k<pk.size()&&pk.get(k)[0]<=f){ tr.server(pk.get(k)[1],0,0,(long)(pk.get(k)[0]*1e6)); x=pk.get(k)[1]; k++; }
      acc+=1000.0/60; while(acc>=50){acc-=50; xOld=x; x+=clampV;}       // old client: 20 Hz ticks at the clamped velocity
      double oldShown=xOld+(x-xOld)*(acc/50);
      tr.display((long)(f*1e6),out);
      if(f>300){
        double sn=out[0]-prevN, so=oldShown-prevO;
        if(sn<-1e-6)backN++; if(so<-1e-6)backO++;
        if(f<950){stepsN.add(sn);stepsO.add(so);}                         // steady 20 TPS phase
        if(f>1300&&f<1950){slowN.add(sn);slowO.add(so);}                   // steady 8 TPS phase
      }
      prevN=out[0]; prevO=oldShown;
    }
    System.out.println(tag+"_BACK_NEW "+backN); System.out.println(tag+"_BACK_OLD "+backO);
    System.out.printf("%s_CV_NEW %.3f%n%s_CV_OLD %.3f%n",tag,cv(stepsN),tag,cv(stepsO));
    System.out.printf("%s_CV8_NEW %.3f%n%s_CV8_OLD %.3f%n",tag,cv(slowN),tag,cv(slowO));
    System.out.printf("%s_END %.1f %.1f%n",tag,out[0],pk.get(pk.size()-1)[1]);
  }
  static double cv(java.util.List<Double> s){double m=0;for(double v:s)m+=v;m/=s.size();double q=0;for(double v:s)q+=(v-m)*(v-m);return Math.sqrt(q/s.size())/Math.max(1e-9,Math.abs(m));}
  static void near(double actual,double expected,String reason){
    if(!Double.isFinite(actual) || Math.abs(actual-expected)>1e-5)throw new AssertionError(reason+" "+actual+" != "+expected);
  }
  static void timestamped(){
    NativeFlightSamples s=new NativeFlightSamples();
    double[] p={7,0,0};
    s.add(500,0,1,0,0,0,10,0,0);
    if(s.sample(500,p,true))throw new AssertionError("one sample displaced the existing launch pose");
    s.add(502,100_000_000,1,20,0,0,10,0,0);
    s.sample(502,p,true);near(p[0],7,"release handoff");
    s.sample(502.5,p,true);if(p[0]<=7)throw new AssertionError("held after handoff");
    s.add(506,300_000_000,1,60,0,0,10,0,0);
    s.add(504,300_000_000,1,-5000,0,0,10,0,0); // late delivery
    s.sample(506,p,true);
    if (p[0]<38 || p[0]>45)throw new AssertionError("stamp in a skipped packet interval");
    double previous=p[0];
    for(int f=1;f<=8;f++){
      s.sample(506+f*.25,p,true);
      if(p[0]-previous<1.99||p[0]-previous>2.71)throw new AssertionError("coalesced update speed");
      previous=p[0];
    }
    s.sample(520,p,true);
    if(p[0]>70.001||p[0]<67)throw new AssertionError("stale extrapolation unbounded "+p[0]);
    double held=p[0];
    s.add(518,900_000_000,1,172,0,0,10,0,0);
    s.sample(520,p,true);near(p[0],held,"late real point changed the prior rendered frame");
    s.add(520,1_000_000_000,1,192,0,0,10,0,0);
    s.sample(520.25,p,true);
    if(p[0]<=held)throw new AssertionError("failed to resume after a gap");
    s.add(522,1_100_000_000,1,1200,0,0,0,0,0);s.sample(522,p,true);
    near(p[0],1200,"actual teleport must not draw through the intervening space");
    s.add(524,1_200_000_000,1,1200,0,0,0,0,0);
    s.sample(528,p,true);near(p[0],1200,"stopped entity extrapolated");
    MunitionTrack angle=new MunitionTrack();float[] rot=new float[2];
    angle.attitude(0,.01,0,-1,rot);
    angle.attitude(16_000_000,-.01,0,-1,rot);
    if(Math.abs(rot[0])<179)throw new AssertionError("yaw interpolated the long way");
    System.out.println("timestamped native frames, birth, catch-up, gap, teleport, stop, yaw PASS");
  }
  static void fastRecovery(){
    NativeFlightSamples s=new NativeFlightSamples();
    double[] p=new double[3];
    s.add(0,0,1,0,0,0,0,0,18);
    s.add(2,100_000_000L,1,0,0,36,0,0,18);
    // First sample uses the initial two-tick reserve. Continuous travel for .75, then taper to one tick.
    if(!s.sample(4.75,p,false))throw new AssertionError("missing native track");
    near(p[2],49.5,"short lead started slowing early");
    s.sample(4.875,p,false);
    if(!(p[2]>49.5 && p[2]<49.5+18*.125*1.08))throw new AssertionError("missing lead taper");
    s.sample(16,p,false);
    near(p[2],54,"native one-tick horizon");
    MunitionTrack pose=new MunitionTrack();
    float[] rot=new float[2];
    pose.attitude(100_000_000L,s.vx,s.vy,s.vz,rot);
    // A 90-degree bend arrived in a burst after a gap. Receipt must not steer the rendered pose.
    s.add(14,800_000_000L,1,172.8,129.6,36,14.4,10.8,0);
    s.add(16,800_000_000L,1,201.6,151.2,36,14.4,10.8,0);
    for(long stale:new long[]{16,15,4,14})
      if(s.add(stale,801_000_000L,1,-1000,500,2000,-50,-50,-50))
        throw new AssertionError("duplicate/reordered snapshot accepted");
    near(s.vx,0,"packet overwrote vx");near(s.vy,0,"packet overwrote vy");near(s.vz,18,"packet overwrote vz");
    s.sample(16,p,true);
    near(p[0],0,"burst moved X");near(p[1],0,"burst moved Y");near(p[2],54,"burst moved Z");
    double maxYaw=0,maxPitch=0;
    for(int i=1;i<=60;i++){
      s.sample(16+i/6.0,p,true);
      if(i==1 && !(s.vx>0 && s.vx<7.2 && s.vy>0 && s.vy<5.4 && s.vz>9 && s.vz<18))
        throw new AssertionError("segment velocity must ease after a gap");
      double yaw=rot[0],pitch=rot[1];
      pose.attitude(800_000_000L+i*8_333_333L,s.vx,s.vy,s.vz,rot);
      maxYaw=Math.max(maxYaw,Math.abs(MunitionTrack.wrap(rot[0]-yaw)));
      maxPitch=Math.max(maxPitch,Math.abs(rot[1]-pitch));
    }
    if(!(maxYaw<20 && maxPitch<15 && Math.abs(rot[0]-90)<1 && Math.abs(rot[1]-36.87)<1))
      throw new AssertionError("pose snapped or failed to converge: "+maxYaw+" "+maxPitch+" "+rot[0]+" "+rot[1]);
    System.out.printf("18 b/t stale burst recovery: max frame yaw %.2f pitch %.2f%n",maxYaw,maxPitch);
  }
  static void vanilla(){
    double[] out=new double[3];
    MunitionTrack t=new MunitionTrack();
    t.seed(0,0,0,18,0,0,0,0,0,0);
    t.display(37_500_000L,out);near(out[0],13.5,"fast vanilla slowed early");
    t.display(50_000_000L,out);
    if(!(out[0]>13.5 && out[0]<18))throw new AssertionError("fast vanilla missing lead taper");
    t.display(500_000_000L,out);near(out[0],18,"fast vanilla extrapolation horizon");
    t=new MunitionTrack();
    t.seed(0,0,0,10,0,0,0,0,0,0);
    t.display(100_000_000L,out);near(out[0],20,"slow vanilla must bridge two full steps");
    t.display(500_000_000L,out);near(MunitionTrack.LEAD_MAX,4,"slow vanilla reserve");
    if(!(out[0]>30 && out[0]<=40))throw new AssertionError("slow vanilla fallback horizon");
    t=new MunitionTrack();
    t.server(0,0,0,0);t.server(18,0,0,50_000_000L);
    for(int i=1;i<=5;i++){
      t.server(18+i*4,3-i,i,50_000_000L+i*1000L);
      near(t.sx,18+i*4,"coalesced position lost");
      t.rate(out);near(out[0],360,"coalesced X speed");near(out[1],0,"coalesced Y speed");near(out[2],0,"coalesced Z speed");
    }
  }
  static boolean frame(MunitionTrack t,long ns,double[] p){
    boolean stamped=t.sample(ns,ns/50_000_000.0,p);
    t.drawX=p[0];t.drawY=p[1];t.drawZ=p[2];t.drawable=true;
    return stamped;
  }
  static void handoff(){
    MunitionTrack t=new MunitionTrack();double[] p=new double[3];
    t.seed(0,70,0,0,0,18,2,69,3,0);
    t.flight=new NativeFlightSamples();
    t.flight.add(0,0,1,0,70,0,1,1,17.95);
    if(frame(t,0,p))throw new AssertionError("single snapshot took over");
    t.server(0,70,18,50_000_000L);t.server(0,70,36,100_000_000L);
    frame(t,100_000_000L,p);double[] prior=p.clone();
    t.flight.add(2,100_000_000L,1,2,72,35.9,1,1,17.95);
    t.lastStampedPacket=100_000_000L;
    if(!frame(t,100_000_000L,p))throw new AssertionError("usable stamps did not take over");
    for(int i=0;i<3;i++)near(p[i],prior[i],"takeover snapped");
    near(t.flight.vx,0,"takeover vx");near(t.flight.vy,0,"takeover vy");near(t.flight.vz,18,"takeover vz");
    double ox=t.ox,oy=t.oy,oz=t.oz;
    for(int i=3;i<=6;i++){
      long ns=i*50_000_000L;
      t.server(0,70,i*18,ns);
      if(i==3){ t.server(2,69,i*18-1,ns);t.server(0,70,i*18,ns); }
      if(!frame(t,ns,p))throw new AssertionError("premature stamp timeout");
      near(t.ox,ox,"double correction X");near(t.oy,oy,"double correction Y");near(t.oz,oz,"double correction Z");
    }
    prior=p.clone();
    double vx=t.flight.vx,vy=t.flight.vy,vz=t.flight.vz;
    if(frame(t,301_000_000L,p) || t.flight!=null)throw new AssertionError("fresh vanilla failed to take over");
    for(int i=0;i<3;i++)near(p[i],prior[i],"fallback snapped");
    near(t.vx,vx,"fallback vx");near(t.vy,vy,"fallback vy");near(t.vz,vz,"fallback vz");
    frame(t,309_333_333L,p);
    // Catch-up can add at most 65% of this frame's normal forward travel.
    if(!(p[2]>prior[2] && p[2]-prior[2]<=vz/6*1.65+1e-5))
      throw new AssertionError("fallback failed to resume smoothly: "+(p[2]-prior[2]));
    t=new MunitionTrack();t.flight=new NativeFlightSamples();
    t.flight.add(0,0,1,0,0,0,18,0,0);t.flight.add(2,100_000_000L,1,36,0,0,18,0,0);
    t.lastStampedPacket=100_000_000L;
    if(!frame(t,100_000_000L,p) || !frame(t,1_200_000_000L,p))
      throw new AssertionError("no fresh vanilla evidence should not revoke stamped playback");
    near(p[0],54,"isolated snapshot reserve");
    // An entire ring of bunched positions can advance beyond the old playout cursor.
    for(int i=4;i<=26;i+=2)t.flight.add(i,1_200_000_000L,1,i*18,0,0,18,0,0);
    p[0]=9000;
    if(!frame(t,1_200_000_000L,p))throw new AssertionError("ring rollover lost authority");
    near(p[0],54,"burst ring reused another track's render buffer");
    System.out.println("PASS vanilla short/long horizons, burst velocity, single-owner handoff and timeout");
  }
  public static void main(String[] a){
    timestamped();
    fastRecovery();
    vanilla();
    handoff();
    run("FAST",15); run("SLOW",2);
    MunitionTrack burst = new MunitionTrack();
    for (int i = 0; i < 6; i++) burst.server(0, 130 - i * 2, i * 12, i * 50_000_000L);
    for (int i = 6; i < 10; i++) burst.server(0, 130 - i * 2, i * 12, 450_000_000L + i * 1000L);
    double[] burstRate = new double[3];
    burst.rate(burstRate);
    if (Math.abs(burstRate[2] * burst.period / 1e9 - 12) > 1e-5)
        throw new AssertionError("coalesced positions multiplied flight speed");
    MunitionTrack drag = new MunitionTrack();
    drag.seed(0, 200, 0, 0, -2, 0, 0, 198, 0, 0);
    drag.server(0, 199.8, 0, 50_000_000L);
    double[] fall = new double[3];
    drag.display(50_000_000L,fall); double before = fall[1];
    drag.display(66_000_000L,fall);
    if (!(fall[1] < before - 0.01)) throw new AssertionError("moving descent held after deceleration");
    MunitionTrack fast = new MunitionTrack();
    double[] frame = new double[3];
    for (int i=0;i<6;i++) fast.server(i*54.111,0,0,i*50_000_000L);
    fast.display(250_000_000L,frame); double first=frame[0];
    fast.display(275_000_000L,frame);
    if (frame[0]-first < 20) throw new AssertionError("fast native track froze between packets");
    MunitionTrack gap = new MunitionTrack();
    for(int i=0;i<=4;i++) gap.server(i*10,0,0,i*50_000_000L);
    gap.display(450_000_000L,frame); double beforeGap=frame[0];
    if(beforeGap > 40 + 10*MunitionTrack.LEAD_MAX || beforeGap <= 60)
        throw new AssertionError("missed updates must carry through two steps and remain bounded");
    gap.server(90,0,0,450_000_000L);
    gap.display(450_000_000L,frame);
    if(Math.abs(frame[0]-beforeGap)>0.01) throw new AssertionError("late packet snapped the model");
    gap.rate(frame);
    if(Math.abs(frame[0]-200)>1) throw new AssertionError("late displacement distorted speed");
    MunitionTrack seed = new MunitionTrack();
    seed.seed(100,0,0,54.111,0,0,208,0,0,0);
    seed.display(0,frame);
    if (Math.abs(frame[0]-208) > 0.001) throw new AssertionError("first frame missed drawn pylon");
    seed.server(100,0,0,5_000_000L);
    seed.server(100.0001,0,0,12_000_000L);
    seed.display(25_000_000L,frame);
    if (frame[0]<=208) throw new AssertionError("paired track waited for a position update");
    seed.server(100,0,0,200_000_000L);
    seed.rate(frame);
    if(Math.abs(frame[0])>.01)throw new AssertionError("sustained stop must still be honored");
    MunitionTrack tp=new MunitionTrack(); double[] out=new double[3];
    tp.server(0,0,0,0); tp.server(15,0,0,50_000_000L); tp.server(30,0,0,100_000_000L); tp.server(530,0,0,150_000_000L);
    tp.display(150_000_000L,out); System.out.printf("TELEPORT %.1f%n", out[0]);
    // a bomb released heading yaw 0, falling ever steeper until almost vertical with jittery horizontal drift
    java.util.Random jr=new java.util.Random(3); MunitionTrack w=new MunitionTrack(); float[] ro=new float[2];
    double bx=0,by=0,bz=0,vh=4,vy=0; float yawMin=999,yawMax=-999; double pitchEnd=0; long tt=0;
    for(int i=0;i<120;i++){ vh*=0.93; vy-=0.5; double jx=(jr.nextDouble()-.5)*0.05, jz=(jr.nextDouble()-.5)*0.05;
      bx+=jx; bz+=vh+jz; by+=vy; tt=i*50_000_000L; w.server(bx,by,bz,tt);
      for(int f=0;f<3;f++){ if(w.attitude(tt+f*16_000_000L,ro)&&i>40){ yawMin=Math.min(yawMin,ro[0]); yawMax=Math.max(yawMax,ro[0]); } }
      pitchEnd=ro[1]; }
    System.out.printf("FALL_YAW_SPREAD %.1f%nFALL_PITCH %.1f%n", yawMax-yawMin, pitchEnd);
    // raw arrow-tick yaw for the same fall (atan2 of the noisy horizontal step)
    java.util.Random jr2=new java.util.Random(3); double rmin=999,rmax=-999; vh=4;
    for(int i=0;i<120;i++){ vh*=0.93; double jx=(jr2.nextDouble()-.5)*0.05, jz=(jr2.nextDouble()-.5)*0.05; if(i>40){ double y=Math.toDegrees(Math.atan2(jx, vh+jz)); rmin=Math.min(rmin,y); rmax=Math.max(rmax,y);} }
    System.out.printf("RAW_YAW_SPREAD %.1f%n", rmax-rmin);
    MunitionTrack nw=new MunitionTrack(); nw.server(0,0,0,0); nw.server(0,0,-5,50_000_000L); nw.attitude(50_000_000L,ro);
    System.out.printf("NORTH_YAW %.1f%n", ro[0]);
    MunitionTrack r=new MunitionTrack(); for(int i=0;i<10;i++) r.server(i*15,0,0,i*50_000_000L); r.rate(out); System.out.printf("RATE %.1f%n", out[0]);
  }
}
"""


def main():
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        check(False, "javac/java available")
        return 1
    with tempfile.TemporaryDirectory() as tmp:
        src = pathlib.Path(tmp) / "src/com/yourname/radaraddon/client"
        out = pathlib.Path(tmp) / "out"
        src.mkdir(parents=True)
        shutil.copy2(SRC / "client/MunitionTrack.java", src / "MunitionTrack.java")
        shutil.copy2(SRC / "client/NativeFlightSamples.java", src / "NativeFlightSamples.java")
        shutil.copy2(SRC / "client/FlightPlayout.java", src / "FlightPlayout.java")
        shutil.copy2(SRC / "client/ReleaseAnimationTime.java", src / "ReleaseAnimationTime.java")
        shutil.copy2(ROOT / "tools/ai/hse/FlightPlayoutChecks.java", src / "FlightPlayoutChecks.java")
        (src / "TrackHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), *map(str, src.glob("*.java"))], capture_output=True, text=True)
        check(r.returncode == 0, "MunitionTrack compiles on its own" + ("" if r.returncode == 0 else ": " + r.stderr[-1500:]))
        if r.returncode != 0:
            return 1
        simulation = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.client.FlightPlayoutChecks"],
                                    capture_output=True, text=True, timeout=60)
        print(simulation.stdout)
        check(simulation.returncode == 0, "adaptive playout: known latency, jitter, loss, burst, pause and low TPS"
              + ("" if simulation.returncode == 0 else ": " + simulation.stderr[-1200:]))
        r = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.client.TrackHarness"], capture_output=True, text=True, timeout=60)
        if r.returncode: raise RuntimeError(r.stderr)
        txt = r.stdout
        print(txt)
        val = lambda k: float(re.search(k + r" (-?[\d.]+)", txt).group(1))
        check(val("FAST_CV_OLD") > 0.5 and val("SLOW_BACK_OLD") > 3,
              "positive control: the old client stutters on a fast round (uneven frame steps) and pulls a slow one backwards at 8 TPS")
        check(val("FAST_BACK_NEW") == 0 and val("SLOW_BACK_NEW") == 0, "smoothed: never drawn moving backwards (TPS drop, stall, catch-up burst, jitter)")
        check(val("FAST_CV_NEW") < val("FAST_CV_OLD") / 3, "smoothed: even frame steps at 20 TPS for a 15 blocks/tick round")
        check(val("FAST_CV8_NEW") < 0.35 and val("FAST_CV8_NEW") < val("FAST_CV8_OLD") / 2, "smoothed: even frame steps at 8 TPS too (the model slows with the server instead of twitching)")
        end = re.search(r"FAST_END ([\d.]+) ([\d.]+)", txt)
        check(end is not None and abs(float(end.group(1)) - float(end.group(2))) < 40, "smoothed: ends where the server is (no drift)")
        check(val("TELEPORT") > 500, "a teleport-sized jump snaps instead of sliding across the map")
        check(abs(val("RATE") - 300) < 15, "travel rate: 15 blocks per 50 ms update = 300 blocks/s")
        check(val("RAW_YAW_SPREAD") > 60, "positive control: the arrow tick's velocity yaw swings wildly in a near-vertical fall")
        check(val("FALL_YAW_SPREAD") < 10 and val("FALL_PITCH") < -80, "falling bomb: yaw holds steady while the nose pitches down to the fall")
        check(abs(abs(val("NORTH_YAW")) - 180) < 1, "projectile yaw convention: atan2(vx, vz) (flying -Z = 180)")
    rd = lambda rel: (SRC / rel).read_text(encoding="utf-8")
    mx = rd("mixin/client/MixinClientPacketListenerMunitionSmooth.java")
    check('{"handleMoveEntity", "m_7865_"}' in mx and '{"handleTeleportEntity", "m_6435_"}' in mx and 'at = @At("TAIL")' in mx,
          "server positions taken after the vanilla handlers (official + SRG names)")
    check('"client.MixinClientPacketListenerMunitionSmooth"' in (ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8"), "mixin registered client-side")
    sm = rd("client/MunitionSmoothing.java")
    check("!onRail && t.sample(now, presentation, OUT)" in sm and "t.display(now," not in sm
          and "if (t.flight.add(" in sm,
          "single off-rail position owner and only accepted stamps extend the native feed")
    check("RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS" in sm and "e.setPos(" not in sm
          and "MunitionSmoothing.renderOffset" in rd("mixin/client/MixinEntityRenderDispatcherSeekerHide.java"),
          "sample the actual world render stage without moving the tick entity")
    check("RadarAddonMod.MOD_ID.equals(id.getNamespace())" in sm and "isFlameProjectile(e)" in sm and "Math.abs(pos.x) > FAR" in sm,
          "only this mod's projectiles, not flames/decoys, not shipyard coordinates")
    check("MunitionDisplay.tracked(e.getUUID())) return false;" in sm,
          "munition-runtime kinds stay on MunitionDisplay's snapshot interpolation (user 10-23: those already fall smoothly)")
    check("t.attitude(now, t.flight.vx" in sm and "if (!ownAnimation(e))" in sm and
          "long now = MunitionFrameClock.frameNanos();" in sm and "MunitionFrameClock.receiptNanos()" in sm and
          all(x not in sm for x in ("e.setYRot(", "e.setXRot(", "entity.setDeltaMovement(")),
          "renderers read smoothed attitude without writing client simulation state or changing tumbling/float animation")
    check("MunitionSmoothing.yaw" in rd("bread/client/renderer/AamMissileRender.java") and
          "applyFlightPose" in rd("bread/client/renderer/Jdam2TansheRenderer.java") and
          "MunitionSmoothing.pitch" in rd("bread/client/renderer/Kh101Renderer.java"),
          "air-launched AAM, JDAM and KH101 draw their frame attitude")
    for name in ("MunitionTrack", "MunitionSmoothing"):
        check(re.search(r"^public final class " + name + r"\b", rd("client/" + name + ".java"), re.M) is not None, f"{name} is a top-level class")
    return 1 if FAILS else 0


if __name__ == "__main__":
    rc = main()
    print(("FAILED: " + "; ".join(FAILS)) if FAILS else "ALL PASS")
    sys.exit(rc)
