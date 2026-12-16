"""VSPEED-2: is a player carried fast? (world/RiderTrack, the real class, no stand-ins: it has no game types.)

A player's place on the server is fed tick by tick as it would be seen there, and RiderTrack.faster is asked:
steady flight is fast within half a second and stays so through ticks run one upon the other and through a tick a
second late; a ship's 20 m/s is not, nor is that with the place going back and forth twenty blocks every tick or every fifth of a second (a client
behind its ship: the container showed such a player counted as fast when one tick's step was what was looked at); one
teleport is not, whether the player stood, walked or walked the same way; a stop ends it within half a second; a
turn of a right angle in flight breaks it for a moment only. Then the rules are broken one at a time in a copy
(mutations) and the checks must notice.
Run: python tools/ai/test_vspeed2_rider.py
"""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/world/RiderTrack.java"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


PROBE = """package com.yourname.radaraddon.world;
public class RiderProbe {
 static final long TICK=50_000_000L;
 /** Feeds `ticks` ticks from (x0, 0) at vx m/s east, `dt` ns apart; `wobble` blocks added every other tick. How many of them ended fast, and was the last one. */
 static long t; static double x, z; static RiderTrack r;
 static int every=1;
 static int[] fly(int ticks, double vx, double vz, long dt, double wobble, double speed){int n=0;boolean last=false;
  for(int i=0;i<ticks;i++){t+=dt;x+=vx*dt/1e9;z+=vz*dt/1e9;r.add(t,x+(((i/every)&1)==0?wobble:0),z);last=r.faster(speed);if(last)n++;}
  return new int[]{n,last?1:0};}
 static void fresh(){r=new RiderTrack();t=1_000_000_000_000L;x=0;z=0;}
 static int brake(int ticks,int seat,double vx,double vz,boolean lingering){
  int events=0; for(int i=0;i<ticks;i++) if(r.braking(seat,vx,vz,100,lingering)) events++; return events;
 }
 public static void main(String[] a){
  for(double[] v:new double[][]{{0,250,0},{0,-250,0},{150,200,0},{0,200,150},{250,0,0}}){
   fresh();for(int i=0;i<50;i++){t+=TICK;r.add(t,i*v[0]*.05,i*v[1]*.05,i*v[2]*.05);}
   if(!r.faster(100)||r.faster(400))throw new AssertionError("3D flight misclassified");
  }
  fresh();for(int i=0;i<100;i++){t+=TICK;r.add(t,0,i*10.,0);if(r.braking(7,0,200,0,100,true))throw new AssertionError("vertical flight treated as braking");}
  for(int i=0;i<100;i++){t+=TICK;r.add(t,0,1000,0);}
  if(r.faster(100))throw new AssertionError("3D stop remains fast");
  BrakeLead lift=new BrakeLead();long clock=0;
  for(int i=0;i<150;i++){
   double angle=i<50?0:Math.min(Math.PI/2,(i-50)*Math.PI/160);
   if(lift.distance(7,300*Math.cos(angle),300*Math.sin(angle),0,100,clock+=TICK)>0)
    throw new AssertionError("constant-speed pitch triggers brake prefetch");
  }

  fresh(); boolean stable=brake(100,7,0,-160,true)==0;
  int two=brake(2,7,0,-50,true), three=brake(1,7,0,-45,true), rest=brake(100,7,0,-40,true);
  boolean steady=brake(5,7,0,-160,true)==0 && brake(4,7,0,-45,true)==0;
  brake(45,7,0,-160,true); brake(2,7,0,-45,true); boolean brakeTurn=brake(5,7,45,0,true)==0;
  brake(45,7,160,0,true); brake(2,7,45,0,true); boolean faster=brake(5,7,55,0,true)==0;
  brake(45,7,160,0,true); brake(2,7,45,0,true); boolean seat=brake(5,8,45,0,true)==0;
  brake(45,8,160,0,true); brake(2,8,45,0,true); r.forget(); boolean world=brake(5,8,45,0,true)==0;
  brake(45,8,160,0,true); boolean dismount=brake(2,-1,0,0,true)==0 && brake(5,8,45,0,true)==0;
  brake(45,8,160,0,true); boolean expired=brake(6,8,45,0,false)==0;
  boolean aim=RiderTrack.brakeChunk(-3493,-1,45)==-222 && RiderTrack.brakeChunk(-.1,0,0)==-1
   && r.brakeTravel(1.9,2)==0 && r.brakeTravel(200,10)<=64;
  fresh();for(int i=0;i<55;i++){t+=50_000_000;r.add(t,0,0);r.braking(7,120,0,100,true);}
  for(int i=0;i<24;i++){t+=50_000_000;r.add(t,0,0);r.braking(7,120-i*3,0,100,true);}
  double predicted=r.brakeTravel(51,1.6);
  aim &= predicted>30 && predicted<60 && r.brakeTravel(50,.2)<12;
  fresh();brake(45,7,160,0,true);brake(3,7,40,0,true);r.brakeSampleTick=1000;
  boolean freshApproach=r.keepsApproach(1001) && !r.keepsApproach(1002);
  brake(1,7,0,40,true);boolean turned=!r.keepsApproach(1001);
  brake(45,7,160,0,true);brake(3,7,40,0,true);brake(1,7,20,0,false);
  boolean stillSlow=r.keepsApproach(1001);brake(1,7,23,0,false);
  boolean accelerating=!r.keepsApproach(1001);
  brake(45,7,160,0,true);brake(3,7,40,0,true);brake(1,8,40,0,true);
  boolean newSeat=!r.keepsApproach(1001);
  System.out.println("EARLY correct="+(stable && two==0 && three==1 && rest==0 && steady && brakeTurn && faster && seat && world && dismount && expired && aim && freshApproach && turned && stillSlow && accelerating && newSeat?1:0));
  fresh(); int[] f=fly(40,250,0,TICK,0,30); int first=40-f[0];
  System.out.println("FLIGHT fastTicks="+f[0]+" notFastAtFirst="+first+" last="+f[1]+" tooFast="+(r.faster(100)?1:0)+" notAt400="+(r.faster(400)?0:1));
  // ticks run one upon the other (1 ms apart), then a tick a second late: the clock is what is read
  int[] burst=fly(30,250,0,1_000_000L,0,30); int[] late=fly(3,250,0,1_000_000_000L,0,30);
  System.out.println("CLOCK burstAllFast="+(burst[0]==30?1:0)+" lateAllFast="+(late[0]==3?1:0));
  fresh(); int[] slow=fly(100,20,0,TICK,0,30); System.out.println("SLOW fastTicks="+slow[0]);
  // a ship at 20 m/s, the place twenty blocks back every other tick; and at one block's jitter
  fresh(); int[] pp=fly(200,20,0,TICK,-20,30); fresh(); int[] jit=fly(200,20,0,TICK,1.6,30);
  // the same, four ticks there and four back: each stretch is long enough by itself, the two go opposite ways
  fresh(); every=4; int[] pp4=fly(200,20,0,TICK,-20,30); every=1;
  System.out.println("BACKFORTH fastTicks="+pp[0]+" jitter="+jit[0]+" slowSwing="+pp4[0]);
  // one teleport of 600 blocks: standing, walking across it, walking the same way
  fresh(); fly(40,0,0,TICK,0,30); x+=600; int[] st=fly(40,0,0,TICK,0,30);
  fresh(); fly(40,0,4.3,TICK,0,30); x+=600; int[] wk=fly(40,0,4.3,TICK,0,30);
  fresh(); fly(40,4.3,0,TICK,0,30); x+=600; int[] wk2=fly(40,4.3,0,TICK,0,30);
  System.out.println("TELEPORT standing="+st[0]+" walkingAcross="+wk[0]+" walkingAlong="+wk2[0]);
  // flight, then a stop: over within half a second (10 ticks) and the rest
  fresh(); fly(40,250,0,TICK,0,30); int[] stop=fly(40,0,0,TICK,0,30);
  System.out.println("STOP fastTicksAfter="+stop[0]+" last="+stop[1]);
  // a right angle in flight: broken for a moment, fast again
  fresh(); fly(40,250,0,TICK,0,30); int[] turn=fly(40,0,250,TICK,0,30);
  System.out.println("TURN fastTicks="+turn[0]+" last="+turn[1]);
  // another world: forgotten
  fresh(); fly(40,250,0,TICK,0,30); r.forget(); t+=TICK; r.add(t,x,z); System.out.println("FORGET fast="+(r.faster(30)?1:0));
  // at the edge: 0.8 of the speed asked counts, 0.7 does not (a measured speed wavers about the true one)
  fresh(); int[] e8=fly(60,25,0,TICK,0,30); fresh(); int[] e7=fly(60,20.5,0,TICK,0,30);
  System.out.println("EDGE at083="+(e8[1])+" at068="+(e7[1]));
 } }"""

MUTATIONS = [
    ("the two stretches need not go the same way", "&& ax * bx + ay * by + az * bz >= 0.5 * la * lb", "", "BACKFORTH"),
    ("the stretch before the last is not looked at", "la >= need * t1 && lb >= need * t2 &&", "la >= need * t1 &&", "TELEPORT"),
    ("the last stretch is not looked at", "la >= need * t1 && lb >= need * t2 &&", "lb >= need * t2 &&", "STOP"),
    ("the last stretch is a tick, not a time", "if (now - at[k] >= HALF) a = k;", "a = k;", "TELEPORT"),
    ("every tick is kept, however close upon the last", "if (kept > 0 && now - at[(next - 1 + KEPT) % KEPT] < SPACING) return;", "", "CLOCK"),
    ("forgetting forgets nothing", "\t\tkept = 0;\n\t\twaitsForGround = false;", "\t\twaitsForGround = false;", "FORGET"),
]


def run(src, check_forecast=False):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        print("SKIP probe: no JDK")
        return None
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        d = t / "src/com/yourname/radaraddon/world"
        d.mkdir(parents=True)
        (d / "RiderTrack.java").write_text(src, encoding="utf-8")
        (d / "RiderProbe.java").write_text(PROBE, encoding="utf-8")
        sources = [d / "RiderTrack.java", SRC.with_name("BrakeLead.java"), d / "RiderProbe.java"]
        if check_forecast:
            sources.append(ROOT / "tools/ai/vspeed2/BrakeLeadCheck.java")
            sources.append(ROOT / "tools/ai/vspeed2/PlayerViewCheck.java")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-proc:none", "-nowarn", "-d", str(t / "out"), *map(str, sources)], capture_output=True, text=True, errors="replace")
        if r.returncode != 0:
            return "COMPILE " + r.stderr[-2000:]
        if check_forecast:
            r = subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.world.BrakeLeadCheck"], capture_output=True, text=True)
            check(r.returncode == 0 and "PASS forecast controls" in r.stdout, "straight braking window and forward area exclusion: " + r.stderr)
            r = subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.world.PlayerViewCheck"], capture_output=True, text=True)
            check(r.returncode == 0 and "PASS view hold" in r.stdout, "player view admission: " + r.stderr)
            print(r.stdout.strip())
        r = subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.world.RiderProbe"], capture_output=True, text=True)
        return r.stdout + ("\nRUN " + r.stderr[-2000:] if r.returncode != 0 else "")


def field(out, line, key):
    for row in out.splitlines():
        if row.startswith(line + " "):
            for part in row.split()[1:]:
                k, _, v = part.partition("=")
                if k == key:
                    return v
    return None


def verdicts(out):
    f = lambda line, key: int(field(out, line, key) or -1)
    return {
        "EARLY": f("EARLY","correct")==1,
        "FLIGHT": f("FLIGHT", "last") == 1 and 0 < f("FLIGHT", "notFastAtFirst") <= 10 and f("FLIGHT", "tooFast") == 1 and f("FLIGHT", "notAt400") == 1,
        "CLOCK": f("CLOCK", "burstAllFast") == 1 and f("CLOCK", "lateAllFast") == 1,
        "SLOW": f("SLOW", "fastTicks") == 0,
        "BACKFORTH": f("BACKFORTH", "fastTicks") == 0 and f("BACKFORTH", "jitter") == 0 and f("BACKFORTH", "slowSwing") == 0,
        "TELEPORT": f("TELEPORT", "standing") == 0 and f("TELEPORT", "walkingAcross") == 0 and f("TELEPORT", "walkingAlong") == 0,
        "STOP": f("STOP", "last") == 0 and 0 <= f("STOP", "fastTicksAfter") <= 4,
        "TURN": f("TURN", "last") == 1 and f("TURN", "fastTicks") >= 28,
        "FORGET": f("FORGET", "fast") == 0,
        "EDGE": f("EDGE", "at083") == 1 and f("EDGE", "at068") == 0,
    }


src = SRC.read_text(encoding="utf-8")
out = run(src, check_forecast=True)
if out is not None:
    print(out)
    check(not out.startswith("COMPILE") and "\nRUN " not in out, "RiderTrack compiles and runs on its own (no game types)")
    v = verdicts(out)
    names = {
        "EARLY": "one early opportunity after sustained braking; stable speed, turns, renewed acceleration, seat/world changes or expired linger cannot authorize one",
        "FLIGHT": "250 m/s: fast within half a second, and too fast for new chunks (100), not at 400",
        "CLOCK": "ticks 1 ms apart and a tick a second late: still fast (the clock is read, not the tick)",
        "SLOW": "20 m/s: never fast",
        "BACKFORTH": "20 m/s with the place twenty blocks back every other tick, or jittering: never fast",
        "TELEPORT": "one teleport of 600 blocks, standing or walking either way: never fast",
        "STOP": "a stop ends it within a quarter of a second",
        "TURN": "a right angle in flight: fast again after a moment",
        "FORGET": "another world: forgotten",
        "EDGE": "0.83 of the speed asked counts as it, 0.68 does not",
    }
    for k, text in names.items():
        check(v.get(k), text)
    if all(v.values()):
        for what, old, new, line in MUTATIONS:
            if src.count(old) != 1:
                check(False, f"mutation '{what}': its place in the source was not found exactly once")
                continue
            m = run(src.replace(old, new))
            check(m is None or m.startswith("COMPILE") or "\nRUN " in m or not verdicts(m).get(line), f"mutation '{what}' goes unnoticed by {line}")

print(("PASS" if FAIL == 0 else "FAIL"), "vspeed2_rider", PASS, "passed,", FAIL, "failed")
sys.exit(1 if FAIL else 0)
