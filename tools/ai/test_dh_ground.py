#!/usr/bin/env python3
"""PL-024 B: the parts of the rough-ground code that hold no game types, run as they are (javac + a probe).

DhGroundLane (which tiles, in what order), DhGroundMotion (speed by the clock), DhGroundBudget (what a client may
cost the server), DhGroundTile (keys, how far down a cell is drawn). With mutations: each must be noticed.
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DIR = ROOT / "src/main/java/com/yourname/radaraddon/dhground"
NAMES = ["DhGroundLane", "DhGroundMotion", "DhGroundBudget", "DhGroundTile"]
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


PROBE = r"""package com.yourname.radaraddon.dhground;
import java.util.*;
public class Probe {
 static boolean has(long[] a,int x,int z){ for(long k:a) if(k==DhGroundTile.key(x,z)) return true; return false; }
 static int at(long[] a,int x,int z){ for(int i=0;i<a.length;i++) if(a[i]==DhGroundTile.key(x,z)) return i; return -1; }
 public static void main(String[] a){
  // LANE, straight along +x from the middle of tile (0,0): rows -1..2, one to either side
  long[] l=DhGroundLane.wanted(64,64,250,0,1,2);
  Set<Long> s=new HashSet<>(); for(long k:l) s.add(k);
  System.out.println("STRAIGHT n="+l.length+" distinct="+s.size()+" behind="+has(l,-1,0)+" far="+(has(l,2,-1)&&has(l,2,1))+" tooFar="+has(l,3,0)+" tooWide="+has(l,0,2)
   +" nearFirst="+(at(l,0,0)<at(l,2,0)&&at(l,-1,0)<at(l,0,0))+" middleFirst="+(at(l,1,0)<at(l,1,1)&&at(l,1,0)<at(l,1,-1)));
  // LANE, every way across the grid: no tile whose middle is well inside the lane is left out, none is named twice, none is far outside
  int holes=0, twice=0, outside=0, most=0;
  for(int deg=0;deg<360;deg+=7){ double ux=Math.cos(Math.toRadians(deg)), uz=Math.sin(Math.toRadians(deg)); int half=6, ahead=14; double x=-777.3, z=4321.9;
   long[] w=DhGroundLane.wanted(x,z,200*ux,200*uz,half,ahead); Set<Long> seen=new HashSet<>(); for(long k:w) if(!seen.add(k)) twice++; most=Math.max(most,w.length);
   for(long k:w){ double dx=(DhGroundTile.keyX(k)+0.5)*128-x, dz=(DhGroundTile.keyZ(k)+0.5)*128-z, al=(dx*ux+dz*uz)/128, si=(-dx*uz+dz*ux)/128; if(al<-1.6||al>ahead+0.6||Math.abs(si)>half+0.6) outside++; }
   int cx=(int)Math.floor(x/128), cz=(int)Math.floor(z/128);
   for(int i=-30;i<=30;i++) for(int j=-30;j<=30;j++){ double dx=(cx+i+0.5)*128-x, dz=(cz+j+0.5)*128-z, al=(dx*ux+dz*uz)/128, si=(-dx*uz+dz*ux)/128;
    if(al>=-1.4&&al<=ahead+0.4&&Math.abs(si)<=half+0.4&&!seen.contains(DhGroundTile.key(cx+i,cz+j))) holes++; } }
  System.out.println("ASKEW holes="+holes+" twice="+twice+" outside="+outside+" most="+most+" still="+DhGroundLane.wanted(0,0,0,0,6,14).length);
  // the order askew: what is nearer along the way comes first
  long[] d=DhGroundLane.wanted(64,64,100,100,2,6); int bad=0; double last=-9;
  for(long k:d){ double dx=(DhGroundTile.keyX(k)+0.5)*128-64, dz=(DhGroundTile.keyZ(k)+0.5)*128-64, al=(dx+dz)/Math.sqrt(2)/128; if(Math.floor(al+1.5)<last) bad++; last=Math.floor(al+1.5); }
  System.out.println("ORDER bad="+bad+" away="+DhGroundLane.away(DhGroundTile.key(10,-3),64,64)+" awayNeg="+DhGroundLane.away(DhGroundTile.key(-1,-1),-1,-1));
  // MOTION
  DhGroundMotion m=new DhGroundMotion(); long t=1_000_000_000L;
  for(int i=0;i<=20;i++) m.add(t+i*50_000_000L, i*12.5, 100-i*2.5);
  System.out.println(String.format(Locale.ROOT,"FLY vx=%.0f vz=%.0f speed=%.0f",m.vx,m.vz,m.speed()));
  // the camera's place is a frame's: the same for three ticks running, and older than the tick by a time that changes (0 or 80 ms)
  DhGroundMotion b=new DhGroundMotion(); long tb=5_000_000_000L; double xb=0; double worst=0;
  for(int i=0;i<90;i++){ tb+=50_000_000L; if(i%3==0){ long lag=(i%2==0)?0:80_000_000L; xb=250*(tb-lag-5_000_000_000L)/1e9; } b.add(tb,xb,0); if(i>30) worst=Math.max(worst,Math.abs(b.speed()-250)); }
  for(int i=0;i<30;i++){ tb+=50_000_000L; b.add(tb,xb,0); }
  System.out.println(String.format(Locale.ROOT,"BUNCHED worst=%.0f stopped=%.0f",worst,b.speed()));
  // a teleport: nothing of the speed before, and no speed made of the jump
  m.add(t+21*50_000_000L, 9000, 9000); double afterJump=m.speed();
  m.add(t+22*50_000_000L, 9000, 9000); double afterJump2=m.speed();
  for(int i=23;i<=40;i++) m.add(t+i*50_000_000L, 9000+(i-22)*5.0, 9000);
  System.out.println(String.format(Locale.ROOT,"TELEPORT after=%.0f after2=%.0f later=%.0f",afterJump,afterJump2,m.speed()));
  DhGroundMotion st=new DhGroundMotion(); for(int i=0;i<20;i++) st.add(t+i*50_000_000L, 5, 5);
  // a long pause (the game stood still): not one journey
  st.add(t+60_000_000_000L, 500, 5); System.out.println(String.format(Locale.ROOT,"STILL speed=%.0f",st.speed()));
  // BUDGET
  DhGroundBudget g=new DhGroundBudget(); int first=0; while(first<1000&&g.take(0,60)) first++;
  int half=0; while(half<1000&&g.take(500_000_000L,60)) half++;
  int idle=0; while(idle<1000&&g.take(3_600_000_000_000L,60)) idle++;
  int back=0; while(back<1000&&g.take(3_500_000_000_000L,60)) back++;
  System.out.println("BUDGET first="+first+" half="+half+" idle="+idle+" back="+back);
  // TILE
  long k=DhGroundTile.key(-5,7), k2=DhGroundTile.key(Integer.MIN_VALUE,Integer.MAX_VALUE);
  short[] h=new short[DhGroundTile.LATTICE*DhGroundTile.LATTICE]; Arrays.fill(h,(short)70); h[DhGroundTile.at(3,4)]=90; h[DhGroundTile.at(2,4)]=40; h[DhGroundTile.at(-1,0)]=-63; h[DhGroundTile.at(8,7)]=30;
  DhGroundTile tile=new DhGroundTile(-5,7,(short)63,(short)-64,h,new short[64]);
  System.out.println("TILE x="+DhGroundTile.keyX(k)+" z="+DhGroundTile.keyZ(k)+" x2="+DhGroundTile.keyX(k2)+" z2="+DhGroundTile.keyZ(k2)+" key="+(tile.key()==k)+" middle="+DhGroundTile.middle(-5,0)+","+DhGroundTile.middle(2,7)+","+DhGroundTile.middle(0,-1)
   +" foot="+tile.foot(3,4)+","+tile.foot(0,0)+","+tile.foot(7,7)+","+tile.foot(5,5)+" slots="+new HashSet<>(Arrays.asList(DhGroundTile.at(-1,-1),DhGroundTile.at(8,8),DhGroundTile.at(0,0))).size()+" last="+DhGroundTile.at(8,8));
  // cells without ground (the void): not drawn, and no reason to draw the one next to them down to the world's floor
  short[] hv=new short[DhGroundTile.LATTICE*DhGroundTile.LATTICE]; Arrays.fill(hv,(short)70); hv[DhGroundTile.at(4,3)]=DhGroundTile.NONE; hv[DhGroundTile.at(3,2)]=DhGroundTile.NONE;
  DhGroundTile tv=new DhGroundTile(0,0,(short)63,(short)-64,hv,new short[64]);
  short[] hn=new short[DhGroundTile.LATTICE*DhGroundTile.LATTICE]; Arrays.fill(hn,DhGroundTile.NONE); hn[DhGroundTile.at(-1,3)]=70;
  System.out.println("VOID foot="+tv.foot(3,3)+" has="+tv.has(4,3)+","+tv.has(3,3)+" empty="+tv.empty()+" allEmpty="+new DhGroundTile(0,0,(short)63,(short)-64,hn,new short[64]).empty());
  short[] h1=hn.clone(); h1[DhGroundTile.at(0,5)]=70;
  System.out.println("VOID1 empty="+new DhGroundTile(0,0,(short)63,(short)-64,h1,new short[64]).empty());
  boolean threw=false; try{ new DhGroundTile(0,0,(short)0,(short)0,new short[99],new short[64]); }catch(IllegalArgumentException e){ threw=true; }
  System.out.println("SHAPE threw="+threw);
 } }
"""

MUTATIONS = [
    ("the lane is a tile narrower than asked", "Math.abs(side) > half + 0.5", "Math.abs(side) > half - 0.5", "DhGroundLane", "ASKEW"),
    ("the lane ends a tile short", "along > ahead + 0.5", "along > ahead - 0.5", "DhGroundLane", "ASKEW"),
    ("tiles are not put in order", "java.util.Arrays.sort(ranked, 0, n);", "", "DhGroundLane", "STRAIGHT"),
    ("rows laid along the lane and rounded (holes when askew)", "double dx = cx + i + 0.5 - px, dz = cz + j + 0.5 - pz, along = dx * ux + dz * uz, side = -dx * uz + dz * ux;",
     "double dx = Math.round((i * ux - j * uz)) + 0.5 + cx - px, dz = Math.round((i * uz + j * ux)) + 0.5 + cz - pz, along = i, side = j; if (true) { if (i < -1 || i > ahead || Math.abs(j) > half) continue; long rk = (long) ((i + 1) * 64 + Math.abs(j)); ranked[n++] = rk << 32 | (long) ((int) Math.round(i * ux - j * uz) + reach) << 16 | ((int) Math.round(i * uz + j * ux) + reach); continue; }",
     "DhGroundLane", "ASKEW"),
    ("a teleport counts as speed", "if (now - at[last] > GAP || dt > 0 && step / dt > JUMP || dt <= 0 && step > 64) forget();", "if (false) forget();", "DhGroundMotion", "TELEPORT"),
    ("a long pause counts as one journey", "now - at[last] > GAP || ", "", "DhGroundMotion", "STILL"),
    ("a place that stays the same is never taken down again (stopped is not seen)", "step < 1e-4 && now - at[last] < SAME", "step < 1e-4", "DhGroundMotion", "BUNCHED"),
    ("speed from one step, not over a stretch of time", "if (now - at[i] >= SPAN) break;", "break;", "DhGroundMotion", "BUNCHED"),
    ("an idle client saves up without end", "Math.min(perSecond * 2.0, have", "Math.min(perSecond * 2000.0, have", "DhGroundBudget", "BUDGET"),
    ("nothing is taken from the allowance", "have -= 1;", "", "DhGroundBudget", "BUDGET"),
    ("a cell is not drawn down to a lower one next to it (gaps on a slope)", "if (has(i - 1, j)) low = Math.min(low, height(i - 1, j));", "", "DhGroundTile", "TILE"),
    ("a cell is drawn down below the world", "return Math.max(floor, low - 2);", "return low - 2;", "DhGroundTile", "TILE"),
    ("a cell next to the void is drawn down to the world's floor", "if (has(i + 1, j)) low = Math.min(low, height(i + 1, j));", "low = Math.min(low, height(i + 1, j));", "DhGroundTile", "VOID"),
    ("a tile with one cell of ground counts as empty", "for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) if (has(i, j)) return false;", "for (int i = 1; i < N; i++) for (int j = 0; j < N; j++) if (has(i, j)) return false;", "DhGroundTile", "VOID"),
]


def run(sources):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        print("SKIP probe: no JDK")
        return None
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        d = t / "src/com/yourname/radaraddon/dhground"
        d.mkdir(parents=True)
        for name, text in sources.items():
            (d / (name + ".java")).write_text(text, encoding="utf-8")
        (d / "Probe.java").write_text(PROBE, encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-proc:none", "-nowarn", "-d", str(t / "out")] + [str(x) for x in d.glob("*.java")], capture_output=True, text=True)
        if r.returncode != 0:
            return "COMPILE " + r.stderr[-2000:]
        r = subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.dhground.Probe"], capture_output=True, text=True, timeout=120)
        return r.stdout + ("\nRUN " + r.stderr[-1500:] if r.returncode != 0 else "")


def field(out, line, key):
    for row in out.splitlines():
        if row.startswith(line + " "):
            for part in row.split()[1:]:
                k, _, v = part.partition("=")
                if k == key:
                    return v
    return None


def verdicts(out):
    f = lambda line, key: field(out, line, key)
    num = lambda line, key: float(f(line, key) or "nan")
    return {
        "STRAIGHT": f("STRAIGHT", "n") == "12" and f("STRAIGHT", "distinct") == "12" and f("STRAIGHT", "behind") == "true" and f("STRAIGHT", "far") == "true" and f("STRAIGHT", "tooFar") == "false"
        and f("STRAIGHT", "tooWide") == "false" and f("STRAIGHT", "nearFirst") == "true" and f("STRAIGHT", "middleFirst") == "true",
        "ASKEW": f("ASKEW", "holes") == "0" and f("ASKEW", "twice") == "0" and f("ASKEW", "outside") == "0" and 190 <= num("ASKEW", "most") <= 230 and f("ASKEW", "still") == "0",
        "ORDER": f("ORDER", "bad") == "0" and f("ORDER", "away") == "10" and f("ORDER", "awayNeg") == "0",
        "FLY": f("FLY", "vx") == "250" and f("FLY", "vz") == "-50" and f("FLY", "speed") == "255",
        "BUNCHED": num("BUNCHED", "worst") <= 45 and f("BUNCHED", "stopped") == "0",
        "TELEPORT": f("TELEPORT", "after") == "0" and f("TELEPORT", "after2") == "0" and f("TELEPORT", "later") == "100",
        "STILL": f("STILL", "speed") == "0",
        "BUDGET": f("BUDGET", "first") == "60" and f("BUDGET", "half") == "30" and f("BUDGET", "idle") == "120" and f("BUDGET", "back") == "0",
        "TILE": f("TILE", "x") == "-5" and f("TILE", "z") == "7" and f("TILE", "x2") == "-2147483648" and f("TILE", "z2") == "2147483647" and f("TILE", "key") == "true"
        and f("TILE", "middle") == "-632,376,-8" and f("TILE", "foot") == "38,-64,28,68" and f("TILE", "slots") == "3" and f("TILE", "last") == "99",
        "SHAPE": f("SHAPE", "threw") == "true",
        "VOID": f("VOID", "foot") == "68" and f("VOID", "has") == "false,true" and f("VOID", "empty") == "false" and f("VOID", "allEmpty") == "true" and f("VOID1", "empty") == "false",
    }


sources = {n: (DIR / (n + ".java")).read_text(encoding="utf-8") for n in NAMES}
out = run(sources)
if out is not None:
    print(out)
    check(not out.startswith("COMPILE") and "\nRUN " not in out, "the four classes compile on their own (no game types) and the probe runs")
    v = verdicts(out)
    names = {
        "STRAIGHT": "a lane straight along the grid: every tile of it once, nearest row first, the middle of a row before its sides",
        "ASKEW": "a lane any way across the grid (52 headings): no holes, no tile twice, none outside it; nothing when standing still",
        "ORDER": "askew too, what is nearer along the way comes first; distance in tiles",
        "FLY": "speed and heading from places by the clock",
        "BUNCHED": "places that are a frame's (stale, and by a changing time): the speed stays near the true one; stopped is stopped",
        "TELEPORT": "a teleport is no speed, and what was before it is forgotten",
        "STILL": "a long pause is not one journey",
        "BUDGET": "a second's worth at once, then at the rate, never more than two seconds' worth saved up; a clock that steps back gives nothing",
        "TILE": "tile keys there and back (negative, extreme), the middle of a cell, how far down a cell is drawn (never below the world)",
        "SHAPE": "a tile of the wrong size is refused",
        "VOID": "a cell without ground is known as such; the one next to it is not drawn down to the world's floor for it; a tile with none at all is empty",
    }
    for k, text in names.items():
        check(v.get(k), text)
    if all(v.values()):
        for what, old, new, name, line in MUTATIONS:
            if sources[name].count(old) != 1:
                check(False, f"mutation '{what}': its place in the source was not found exactly once")
                continue
            m = run({**sources, name: sources[name].replace(old, new)})
            bad = m is None or m.startswith("COMPILE") or "\nRUN " in m or not verdicts(m).get(line)
            check(bad, f"mutation '{what}' goes unnoticed by {line}")

print(("PASS" if FAIL == 0 else "FAIL"), "dh_ground", PASS, "passed,", FAIL, "failed")
sys.exit(1 if FAIL else 0)
