"""HA-1 attack-helicopter AI (user 10-25: "把AGM直升机和机炮直升机都重置了" — fixed gun "靠机头对准", no stiff stop-and-turn; gun ships
"远处悬停压制 + 俯冲通场", AGM ships "远距悬停发射 + 掩护机动" and "700m~900m会发射AGM"; flares; rseji-aa "4发近距离空空导弹 可以射击
空中的VS实体"; rseji-rk "携带了火箭巢 ... 玩家仇恨优先"; on by blueprint; viewer demo).

- The production HeliPlanner / HeliBody (Java) and the viewer's copies (tools/ai/tac_viewer.html, block heli_planner) decide and fly
  the same: 700 random pictures (command and memory) and 300 random bodies stepped 40 ticks.
- Every mode is reached; targeted pictures behave as specified (AGM window, fixed-gun cone, AAM window and rounds, players only for
  rseji-rk, flares, ground).
- Closed loop in the viewer (block heli_sim): smooth flight (yaw rate / acceleration, bank), gun ships hover then run then break round to a
  new angle, AGMs only 700-900 m with popups over a hill, AAM at an air target, rockets at the player first, flares, never into the
  ground, no NaN.
- Wiring: kinematic flight (static, posed, handed back), old brains stand down, campaign / transport helicopters never taken, virtual
  weapons only, the legacy helicopter classes untouched, rseji-aa / rseji-rk in the jar.
"""
import json
import math
import os
import random
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
VIEWER = ROOT / "tools/ai/tac_viewer.html"
PASS = FAIL = 0
sys.path.insert(0, str(Path(__file__).resolve().parent))


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


def javac():
    home = os.environ.get("JAVA_HOME")
    for cand in ([Path(home) / "bin"] if home else []) + [Path(p).parent for p in filter(None, [shutil.which("javac")])]:
        for exe in ("javac", "javac.exe"):
            if (cand / exe).exists():
                return cand / exe, cand / exe.replace("javac", "java")
    return None, None


MODES = ["PATROL", "TRANSIT", "HOVER", "RUN", "BREAK", "POPUP", "MASK", "AIR", "SEPARATE", "EVADE", "FLOOR"]
PIC = ["t", "px", "py", "pz", "vx", "vy", "vz", "yaw", "pitch", "agl", "aglAhead", "kind", "gun", "hasTarget", "tx", "ty", "tz", "tvx", "tvy", "tvz",
       "tSpan", "los", "agm", "aam", "hasAir", "ax", "ay", "az", "avx", "avy", "avz", "hasThreat", "mx", "my", "mz", "mvx", "mvy", "mvz",
       "hasNear", "nx", "ny", "nz", "nvx", "nvy", "nvz", "nearGap"]
MEM = ["mode", "phase", "modeSince", "phaseSince", "lastAgm", "lastAam", "lastFlare", "lastTarget", "sideSince", "standBearing", "runBearing",
       "breakHeading", "sideSign", "breakSide", "maskSide", "passes", "popups", "anchorSet", "anx", "any", "anz"]
P = MODES.index
DEG = math.pi / 180


def unitv(v):
    l = math.sqrt(sum(c * c for c in v))
    return [c / l for c in v] if l > 1e-9 else [0.0, 0.0, 1.0]


def random_case(rng):
    t = rng.uniform(0, 300)
    pos = [rng.uniform(-3000, 3000), rng.uniform(10, 300), rng.uniform(-3000, 3000)]
    yaw, pitch = rng.uniform(-math.pi, math.pi), rng.uniform(-0.6, 0.5)
    spd = rng.choice([0, rng.uniform(0, 15), rng.uniform(15, 65)])
    hd = yaw + rng.uniform(-1.5, 1.5)
    vel = [math.sin(hd) * spd, rng.uniform(-6, 6), math.cos(hd) * spd]
    agl = rng.choice([rng.uniform(3, 30), rng.uniform(30, 250)])
    ahead = agl - rng.choice([0, 0, rng.uniform(0, 60)])
    kind = rng.randrange(4)
    band = rng.choice([100, 200, 350, 500, 650, 800, 850, 1000, 1300, 2500])
    nose = [math.sin(yaw) * math.cos(pitch), math.sin(pitch), math.cos(yaw) * math.cos(pitch)]
    d = unitv([nose[0], rng.uniform(-0.4, 0.05), nose[2]]) if rng.random() < 0.5 else unitv([rng.uniform(-1, 1), rng.uniform(-0.4, 0.05), rng.uniform(-1, 1)])
    tpos = [pos[k] + d[k] * band * rng.uniform(0.9, 1.1) for k in range(3)]
    tpos[1] = pos[1] - agl + rng.uniform(0, 3)
    tvel = [rng.uniform(-6, 6), 0, rng.uniform(-6, 6)]
    da = unitv([nose[0] + rng.uniform(-0.3, 0.3), rng.uniform(-0.1, 0.5), nose[2] + rng.uniform(-0.3, 0.3)])
    ar = rng.choice([60, 200, 500, 790, 1100, 1500])
    apos = [pos[k] + da[k] * ar for k in range(3)]
    has_m = rng.random() < 0.2
    mdir = unitv([rng.uniform(-1, 1), rng.uniform(-0.3, 0.3), rng.uniform(-1, 1)])
    mdist = rng.uniform(100, 2000)
    has_n = rng.random() < 0.12
    ndir = unitv([rng.uniform(-1, 1), rng.uniform(-0.3, 0.3), rng.uniform(-1, 1)])
    nd = rng.uniform(15, 120)
    pic = [t] + pos + vel + [yaw, pitch, agl, ahead, kind, 1 if rng.random() < 0.9 else 0, 1 if rng.random() < 0.9 else 0] + tpos + tvel + \
          [rng.choice([1, 12, 40]), 1 if rng.random() < 0.7 else 0, rng.choice([0, 2, 16]), rng.choice([0, 1, 4]), 1 if rng.random() < 0.4 else 0] + apos + \
          [rng.uniform(-80, 80), rng.uniform(-10, 10), rng.uniform(-80, 80), 1 if has_m else 0] + [pos[k] + mdir[k] * mdist for k in range(3)] + \
          [-mdir[k] * rng.uniform(150, 350) for k in range(3)] + [1 if has_n else 0] + [pos[k] + ndir[k] * nd for k in range(3)] + \
          [rng.uniform(-30, 30) for _ in range(3)] + [rng.choice([20.0, 30.0])]
    phase = rng.choice([0, 1, 2, 3, 4, 5, 6])
    if rng.random() < 0.4:
        # nose (heading and pitch) on the target or the air target, 60-1000 m out: the gun, rocket, AGM and AAM windows
        rr = rng.uniform(60, 1000)
        el = -math.atan2(agl, rr)
        tpos = [pos[0] + math.sin(yaw) * rr, pos[1] - agl, pos[2] + math.cos(yaw) * rr]
        if kind == 2 and rng.random() < 0.5:
            el = rng.uniform(-0.1, 0.5)
            apos = [pos[0] + math.sin(yaw) * math.cos(el) * rr, pos[1] + math.sin(el) * rr, pos[2] + math.cos(yaw) * math.cos(el) * rr]
            pic[PIC.index("ax"):PIC.index("az") + 1] = apos
            pic[PIC.index("hasAir")] = 1
        pic[PIC.index("pitch")] = el + rng.uniform(-0.02, 0.02)
        pic[PIC.index("tx"):PIC.index("tz") + 1] = tpos
        pic[PIC.index("tvx"):PIC.index("tvz") + 1] = [0, 0, 0] if rng.random() < 0.6 else tvel
        pic[PIC.index("hasTarget")] = 1
        phase = rng.choice([2, 3, 5, 1])
    anchor = rng.random() < 0.7
    mem = [rng.randrange(len(MODES)), phase, t - rng.uniform(0, 10), t - rng.choice([rng.uniform(0, 4), rng.uniform(4, 25)]),
           t - rng.uniform(0, 12), t - rng.uniform(0, 8), t - rng.uniform(0, 2), t - rng.uniform(0, 60), t - rng.uniform(0, 8),
           rng.uniform(-math.pi, math.pi), rng.uniform(-math.pi, math.pi), rng.uniform(-math.pi, math.pi), rng.choice([-1, 1]),
           rng.choice([-1, 1]), rng.choice([-1, 1]), rng.randrange(4), rng.randrange(6), 1 if anchor else 0] + \
          ([pos[0] + rng.uniform(-900, 900), pos[1], pos[2] + rng.uniform(-900, 900)] if anchor else [0, 0, 0])
    return pic, mem


def base(**kw):
    """Hovering 60 m up, nose north (+Z) level, a 12 m VS hull 500 m north on the ground; gun ship."""
    d = dict(t=100, px=0, py=60, pz=0, vx=0, vy=0, vz=0, yaw=0, pitch=0, agl=60, aglAhead=60, kind=0, gun=1, hasTarget=1, tx=0, ty=0, tz=500,
             tvx=0, tvy=0, tvz=0, tSpan=12, los=1, agm=0, aam=0, hasAir=0, ax=0, ay=0, az=0, avx=0, avy=0, avz=0, hasThreat=0, mx=0, my=0, mz=0,
             mvx=0, mvy=0, mvz=0, hasNear=0, nx=0, ny=0, nz=0, nvx=0, nvy=0, nvz=0, nearGap=30)
    d.update(kw)
    return d


BMEM = dict(mode=0, phase=0, modeSince=-1e9, phaseSince=-1e9, lastAgm=-1e9, lastAam=-1e9, lastFlare=-1e9, lastTarget=-1e9, sideSince=-1e9,
            standBearing=math.pi, runBearing=math.pi, breakHeading=0, sideSign=1, breakSide=1, maskSide=1, passes=0, popups=0, anchorSet=1, anx=0, any=60, anz=0)


def on_nose(r, kind=0, **kw):
    """The target r m out exactly on the nose (yaw 0, nose pitched down onto it), hovering 60 m up."""
    return base(**dict(dict(kind=kind, tz=r, pitch=-math.atan2(60, r)), **kw))


def hover(**kw):
    return dict(dict(BMEM, phase=P("HOVER"), phaseSince=99, sideSince=99), **kw)


def agm_pop(r, **kw):
    """rsAGM holding its spot r m out (standBearing pointing back at us), nose on the target, popped up."""
    return base(**dict(dict(kind=1, agm=16, tz=r, pitch=-math.atan2(60, r)), **kw))


POP = dict(BMEM, phase=P("POPUP"), phaseSince=99)
TARGETED = [
    ("gun ship hovering 500 m: guns with the lead on the nose", on_nose(500), hover(), lambda c: c["mode"] == "HOVER" and c["fireGun"]),
    ("fixed gun: no fire with the lead 4 degrees off the nose", on_nose(500, tx=35), hover(), lambda c: c["mode"] == "HOVER" and not c["fireGun"]),
    ("fixed gun: nose and pitch asked onto the lead", on_nose(500, tx=35), hover(), lambda c: abs(c["yaw"] - math.atan2(35, 500)) < 0.01 and c["pitch"] is not None
     and c["pitch"] < 0),
    ("no gun beyond 600 m in a hover", on_nose(650), hover(), lambda c: not c["fireGun"]),
    ("hover ends in a run after HOVER_TIME", on_nose(500), hover(phaseSince=85), lambda c: c["mode"] == "RUN" and c["mem"]["phase"] == "RUN"),
    ("target closing inside 350 m: run", on_nose(300), hover(), lambda c: c["mode"] == "RUN"),
    ("big hull (40 m): run straight from transit inside 1100 m", base(tz=1000, tSpan=40), dict(BMEM, phase=P("TRANSIT"), phaseSince=99),
     lambda c: c["mode"] == "RUN"),
    ("run inside 150 m: break 90 degrees off with flares, a pass counted", on_nose(140, vz=60), dict(BMEM, phase=P("RUN"), phaseSince=95),
     lambda c: c["mode"] == "BREAK" and c["flare"] and c["mem"]["passes"] == 1 and abs(abs(c["mem"]["breakHeading"]) - math.pi / 2) < 1e-6),
    ("AGM salvo 800 m out, line clear, nose on (user: 700-900 m)", agm_pop(800), POP, lambda c: c["mode"] == "POPUP" and c["fireAgm"] and c["mem"]["phase"] == "MASK"),
    ("no AGM 650 m out", agm_pop(650), POP, lambda c: not c["fireAgm"]),
    ("no AGM 950 m out", agm_pop(950), POP, lambda c: not c["fireAgm"]),
    ("no AGM with the line blocked: climb", agm_pop(800, los=0), POP, lambda c: not c["fireAgm"] and c["vel"][1] > 3),
    ("no AGM 15 degrees off the nose", agm_pop(800, tx=210), POP, lambda c: not c["fireAgm"]),
    ("no AGM within 6 s of the last salvo", agm_pop(800), dict(POP, lastAgm=97), lambda c: not c["fireAgm"]),
    ("AGM ship out of rounds flies as a gun ship", agm_pop(500, agm=0), hover(), lambda c: c["mode"] == "HOVER" and c["fireGun"]),
    ("rseji-aa: AAM at a hull in the air 600 m on the nose", base(kind=2, aam=4, hasAir=1, az=600, ay=160, pitch=math.atan2(100, 600)), BMEM,
     lambda c: c["mode"] == "AIR" and c["fireAam"]),
    ("rseji-aa: no AAM 900 m out", base(kind=2, aam=4, hasAir=1, az=900, ay=160, pitch=math.atan2(100, 900)), BMEM, lambda c: c["mode"] == "AIR" and not c["fireAam"]),
    ("rseji-aa: no AAM with none left", base(kind=2, aam=0, hasAir=1, az=600, ay=160, pitch=math.atan2(100, 600)), BMEM, lambda c: not c["fireAam"]),
    ("rseji-aa: no AAM 30 degrees off the nose", base(kind=2, aam=4, hasAir=1, ax=350, az=600, ay=60), BMEM, lambda c: not c["fireAam"]),
    ("rseji-aa: nose (yaw and pitch) onto the air target", base(kind=2, aam=4, hasAir=1, ax=300, az=600, ay=260), BMEM,
     lambda c: abs(c["yaw"] - math.atan2(300, 600)) < 1e-6 and c["pitch"] > 0.2),
    ("gun ship ignores a hull in the air", base(kind=0, hasAir=1, az=600, ay=160), hover(), lambda c: c["mode"] != "AIR"),
    ("rseji-rk: rockets at the strike area 500 m out in a hover", base(kind=3, tz=500), hover(), lambda c: c["rocketAim"] is not None),
    ("missile 3 s out: beam it low, flares", base(hasThreat=1, mx=600, my=60, mz=0, mvx=-200), hover(), lambda c: c["mode"] == "EVADE" and c["flare"]
     and abs(c["vel"][0]) < 1e-6 and c["vel"][1] < 0),
    ("ground under 12 m: climb", base(agl=8, aglAhead=8, py=8), hover(), lambda c: c["mode"] == "FLOOR" and c["vel"][1] > 5),
    ("rising ground ahead: slow to 15 m/s", base(tz=3000, aglAhead=20), dict(BMEM, phase=P("TRANSIT"), phaseSince=99),
     lambda c: math.hypot(c["vel"][0], c["vel"][2]) <= 15 + 1e-9),
    ("no target: patrol", base(hasTarget=0), BMEM, lambda c: c["mode"] == "PATROL"),
]


def flat_case(d, mem):
    return [float(d[k]) for k in PIC], [float(mem[k]) for k in MEM]


JAVA_HARNESS = r"""
import com.yourname.radaraddon.ai.tac.*;
import java.nio.file.*;
public class HeliHarness {
 static String v(TacV a){return a==null?"null":"["+a.x+","+a.y+","+a.z+"]";}
 static String n(double x){return Double.isNaN(x)?"null":Double.toString(x);}
 public static void main(String[] args) throws Exception {
  StringBuilder out=new StringBuilder("["); boolean first=true;
  for(String line:Files.readAllLines(Paths.get(args[0]))){
   if(line.isBlank())continue;
   String[] f=line.trim().split(" "); double[] d=new double[f.length]; for(int i=0;i<f.length;i++)d[i]=Double.parseDouble(f[i]);
   HeliPicture p=new HeliPicture(); int k=0;
   p.t=d[k++]; p.pos=new TacV(d[k++],d[k++],d[k++]); p.vel=new TacV(d[k++],d[k++],d[k++]); p.yaw=d[k++]; p.pitch=d[k++];
   p.agl=d[k++]; p.aglAhead=d[k++]; p.kind=(int)d[k++]; p.gun=d[k++]!=0; p.hasTarget=d[k++]!=0; p.tpos=new TacV(d[k++],d[k++],d[k++]); p.tvel=new TacV(d[k++],d[k++],d[k++]);
   p.tSpan=d[k++]; p.los=d[k++]!=0; p.agm=(int)d[k++]; p.aam=(int)d[k++]; p.hasAir=d[k++]!=0; p.apos=new TacV(d[k++],d[k++],d[k++]); p.avel=new TacV(d[k++],d[k++],d[k++]);
   p.hasThreat=d[k++]!=0; p.mpos=new TacV(d[k++],d[k++],d[k++]); p.mvel=new TacV(d[k++],d[k++],d[k++]);
   p.hasNear=d[k++]!=0; p.npos=new TacV(d[k++],d[k++],d[k++]); p.nvel=new TacV(d[k++],d[k++],d[k++]); p.nearGap=d[k++];
   HeliMemory m=new HeliMemory(); m.mode=HeliMode.values()[(int)d[k++]]; m.phase=HeliMode.values()[(int)d[k++]]; m.modeSince=d[k++]; m.phaseSince=d[k++];
   m.lastAgm=d[k++]; m.lastAam=d[k++]; m.lastFlare=d[k++]; m.lastTarget=d[k++]; m.sideSince=d[k++]; m.standBearing=d[k++]; m.runBearing=d[k++];
   m.breakHeading=d[k++]; m.sideSign=(int)d[k++]; m.breakSide=(int)d[k++]; m.maskSide=(int)d[k++]; m.passes=(int)d[k++]; m.popups=(int)d[k++];
   boolean an=d[k++]!=0; TacV a=new TacV(d[k++],d[k++],d[k++]); m.anchor=an?a:null;
   HeliCommand c=HeliPlanner.plan(p,m);
   if(!first)out.append(",\n"); first=false;
   out.append("{\"mode\":\"").append(c.mode.name()).append("\",\"vel\":").append(v(c.vel)).append(",\"yaw\":").append(c.yaw).append(",\"pitch\":").append(n(c.pitch))
    .append(",\"fireGun\":").append(c.fireGun).append(",\"fireAgm\":").append(c.fireAgm).append(",\"fireAam\":").append(c.fireAam).append(",\"fireRockets\":").append(c.fireRockets)
    .append(",\"flare\":").append(c.flare).append(",\"gunAim\":").append(v(c.gunAim)).append(",\"rocketAim\":").append(v(c.rocketAim))
    .append(",\"mem\":{\"mode\":\"").append(m.mode.name()).append("\",\"phase\":\"").append(m.phase.name()).append("\",\"modeSince\":").append(m.modeSince)
    .append(",\"phaseSince\":").append(m.phaseSince).append(",\"lastAgm\":").append(m.lastAgm).append(",\"lastAam\":").append(m.lastAam).append(",\"lastFlare\":").append(m.lastFlare)
    .append(",\"lastTarget\":").append(m.lastTarget).append(",\"sideSince\":").append(m.sideSince).append(",\"standBearing\":").append(m.standBearing)
    .append(",\"runBearing\":").append(m.runBearing).append(",\"breakHeading\":").append(m.breakHeading).append(",\"sideSign\":").append(m.sideSign)
    .append(",\"breakSide\":").append(m.breakSide).append(",\"maskSide\":").append(m.maskSide).append(",\"passes\":").append(m.passes).append(",\"popups\":").append(m.popups)
    .append(",\"anchor\":").append(v(m.anchor)).append("}}");
  }
  System.out.println(out.append("]"));
  // bodies: pos3 vel3 yaw pitch, then the command (vWant3 yawWant pitchWant|nan-flag) stepped STEPS times
  StringBuilder b=new StringBuilder("["); first=true;
  for(String line:Files.readAllLines(Paths.get(args[1]))){
   if(line.isBlank())continue;
   String[] f=line.trim().split(" "); double[] d=new double[f.length]; for(int i=0;i<f.length;i++)d[i]=Double.parseDouble(f[i]);
   HeliBody h=new HeliBody(new TacV(d[0],d[1],d[2]),new TacV(d[3],d[4],d[5]),d[6],d[7]);
   int steps=(int)d[8];
   for(int s=0;s<steps;s++){int o=9+s*6; h.step(new TacV(d[o],d[o+1],d[o+2]),d[o+3],d[o+5]!=0?Double.NaN:d[o+4]);}
   if(!first)b.append(",\n"); first=false;
   b.append("{\"pos\":").append(v(h.pos)).append(",\"vel\":").append(v(h.vel)).append(",\"acc\":").append(v(h.acc)).append(",\"yaw\":").append(h.yaw)
    .append(",\"yawRate\":").append(h.yawRate).append(",\"pitch\":").append(h.pitch).append(",\"roll\":").append(h.roll).append("}");
  }
  System.out.println(b.append("]"));
 }
}
"""

JS_DRIVER = r"""
const fs = require("fs");
const MODES = %s;
const out = [];
for (const line of fs.readFileSync(process.argv[2], "utf8").split("\n")) {
  if (!line.trim()) continue;
  const d = line.trim().split(" ").map(Number); let k = 0;
  const p = {}; p.t = d[k++]; p.pos = [d[k++], d[k++], d[k++]]; p.vel = [d[k++], d[k++], d[k++]]; p.yaw = d[k++]; p.pitch = d[k++];
  p.agl = d[k++]; p.aglAhead = d[k++]; p.kind = d[k++]; p.gun = d[k++] !== 0; p.hasTarget = d[k++] !== 0; p.tpos = [d[k++], d[k++], d[k++]]; p.tvel = [d[k++], d[k++], d[k++]];
  p.tSpan = d[k++]; p.los = d[k++] !== 0; p.agm = d[k++]; p.aam = d[k++]; p.hasAir = d[k++] !== 0; p.apos = [d[k++], d[k++], d[k++]]; p.avel = [d[k++], d[k++], d[k++]];
  p.hasThreat = d[k++] !== 0; p.mpos = [d[k++], d[k++], d[k++]]; p.mvel = [d[k++], d[k++], d[k++]];
  p.hasNear = d[k++] !== 0; p.npos = [d[k++], d[k++], d[k++]]; p.nvel = [d[k++], d[k++], d[k++]]; p.nearGap = d[k++];
  const m = HELI.newMemory(); m.mode = MODES[d[k++]]; m.phase = MODES[d[k++]]; m.modeSince = d[k++]; m.phaseSince = d[k++];
  m.lastAgm = d[k++]; m.lastAam = d[k++]; m.lastFlare = d[k++]; m.lastTarget = d[k++]; m.sideSince = d[k++]; m.standBearing = d[k++]; m.runBearing = d[k++];
  m.breakHeading = d[k++]; m.sideSign = d[k++]; m.breakSide = d[k++]; m.maskSide = d[k++]; m.passes = d[k++]; m.popups = d[k++];
  const an = d[k++] !== 0; const a = [d[k++], d[k++], d[k++]]; m.anchor = an ? a : null;
  const c = HELI.plan(p, m);
  out.push({ mode: c.mode, vel: c.vel, yaw: c.yaw, pitch: Number.isNaN(c.pitch) ? null : c.pitch, fireGun: c.fireGun, fireAgm: c.fireAgm, fireAam: c.fireAam,
    fireRockets: c.fireRockets, flare: c.flare, gunAim: c.gunAim, rocketAim: c.rocketAim, mem: { mode: m.mode, phase: m.phase, modeSince: m.modeSince,
      phaseSince: m.phaseSince, lastAgm: m.lastAgm, lastAam: m.lastAam, lastFlare: m.lastFlare, lastTarget: m.lastTarget, sideSince: m.sideSince,
      standBearing: m.standBearing, runBearing: m.runBearing, breakHeading: m.breakHeading, sideSign: m.sideSign, breakSide: m.breakSide,
      maskSide: m.maskSide, passes: m.passes, popups: m.popups, anchor: m.anchor } });
}
console.log(JSON.stringify(out));
const bodies = [];
for (const line of fs.readFileSync(process.argv[3], "utf8").split("\n")) {
  if (!line.trim()) continue;
  const d = line.trim().split(" ").map(Number);
  const h = HELI.newBody([d[0], d[1], d[2]], [d[3], d[4], d[5]], d[6], d[7]);
  for (let s = 0; s < d[8]; s++) { const o = 9 + s * 6; HELI.step(h, [d[o], d[o + 1], d[o + 2]], d[o + 3], d[o + 5] !== 0 ? NaN : d[o + 4]); }
  bodies.push({ pos: h.pos, vel: h.vel, acc: h.acc, yaw: h.yaw, yawRate: h.yawRate, pitch: h.pitch, roll: h.roll });
}
console.log(JSON.stringify(bodies));
"""

SIM_DRIVER = r"""
const out = {};
for (const scene of Object.keys(HELISIM.SCENES)) for (const inc of [false, true]) {
  const r = HELISIM.run({ scene, incoming: inc, seconds: 200 });
  out[scene + "/" + (inc ? 1 : 0)] = { stats: r.stats, modes: r.modes.map(m => m.mode), kind: r.kind,
    run: r.frames.filter(f => f.phase === "RUN").length, hover: r.frames.filter(f => f.mode === "HOVER" && f.gun).length };
}
console.log(JSON.stringify(out));
"""


def block(text, name):
    m = re.search(r"// BEGIN %s\n(.*?)// END %s" % (name, name), text, re.S)
    return m.group(0) if m else None


def close(a, b, tol=1e-7):
    if isinstance(a, list) or isinstance(b, list):
        return a is not None and b is not None and len(a) == len(b) and all(close(x, y, tol) for x, y in zip(a, b))
    if isinstance(a, dict):
        return isinstance(b, dict) and a.keys() == b.keys() and all(close(a[k], b[k], tol) for k in a)
    if isinstance(a, float) or isinstance(b, float):
        if a is None or b is None:
            return False
        if abs(a) > 1e8 and abs(b) > 1e8:
            return math.isclose(a, b, rel_tol=1e-12)
        return abs(a - b) <= tol * max(1.0, abs(a))
    return a == b


def run():
    jc, jv = javac()
    node = shutil.which("node")
    viewer = VIEWER.read_text(encoding="utf-8")
    tac, ga, heli, sim = (block(viewer, n) for n in ("tac_planner", "ga_planner", "heli_planner", "heli_sim"))
    if jc is None or node is None or None in (tac, ga, heli, sim):
        check(False, "javac, node and the viewer blocks are available")
        return
    rng = random.Random(2510)
    cases = [random_case(rng) for _ in range(700)] + [flat_case(d, m) for _, d, m, _ in TARGETED]
    bodies = []
    for _ in range(300):
        steps = 40
        row = [rng.uniform(-500, 500), rng.uniform(20, 200), rng.uniform(-500, 500)] + [rng.uniform(-40, 40), rng.uniform(-8, 8), rng.uniform(-40, 40)] + \
              [rng.uniform(-math.pi, math.pi), rng.uniform(-0.4, 0.4), steps]
        cmdv = [rng.uniform(-80, 80), rng.uniform(-20, 20), rng.uniform(-80, 80), rng.uniform(-4, 4), rng.uniform(-1, 1), 1 if rng.random() < 0.5 else 0]
        for s in range(steps):
            if rng.random() < 0.1:
                cmdv = [rng.uniform(-80, 80), rng.uniform(-20, 20), rng.uniform(-80, 80), rng.uniform(-4, 4), rng.uniform(-1, 1), 1 if rng.random() < 0.5 else 0]
            row += cmdv
        bodies.append(row)
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        data, bdata = tmp / "cases.txt", tmp / "bodies.txt"
        data.write_text("\n".join(" ".join(repr(float(x)) for x in pic + mem) for pic, mem in cases), encoding="utf-8")
        bdata.write_text("\n".join(" ".join(repr(float(x)) for x in b) for b in bodies), encoding="utf-8")
        srcs = [str(SRC / "ai/tac" / f) for f in ("TacV.java", "TacMode.java", "TacPicture.java", "TacMemory.java", "TacCommand.java", "TacPlanner.java",
                                                  "GaMode.java", "GaPicture.java", "GaMemory.java", "GaCommand.java", "GaPlanner.java", "HeliMode.java",
                                                  "HeliPicture.java", "HeliMemory.java", "HeliCommand.java", "HeliBody.java", "HeliPlanner.java")]
        srcs += [str(SRC / f) for f in ("ai/tac/GaDropOrder.java","ai/tac/GaDropRun.java","radionet/AirdropCatalog.java")]
        srcs += [str(SRC / "compat/taov/TaovFlightEnvelope.java"), str(SRC / "munition/BombBallistics.java"), str(SRC / "munition/BombDrag.java")]
        h = tmp / "HeliHarness.java"
        h.write_text(JAVA_HARNESS, encoding="utf-8")
        out = tmp / "out"
        r = subprocess.run([str(jc), "-encoding", "UTF-8", "-proc:none", "-d", str(out)] + srcs + [str(h)], capture_output=True, text=True)
        check(r.returncode == 0, "the pure helicopter core compiles alone (no Minecraft types)" + ("" if r.returncode == 0 else ": " + r.stderr[-1200:]))
        if r.returncode != 0:
            return
        env = dict(os.environ)
        env.pop("JAVA_TOOL_OPTIONS", None)
        r = subprocess.run([str(jv), "-cp", str(out), "HeliHarness", str(data), str(bdata)], capture_output=True, text=True, env=env, encoding="utf-8")
        # two JSON arrays, one after the other
        txt = r.stdout.strip()
        split = txt.index("]\n[") + 1
        java, jbody = json.loads(txt[:split]), json.loads(txt[split:])
        js_file = tmp / "drive.js"
        js_file.write_text(tac + ga + heli + JS_DRIVER % json.dumps(MODES), encoding="utf-8")
        r = subprocess.run([node, str(js_file), str(data), str(bdata)], capture_output=True, text=True, encoding="utf-8")
        if r.returncode != 0:
            check(False, "viewer helicopter core runs under node: " + r.stderr[-800:])
            return
        js, jsb = (json.loads(x) for x in r.stdout.strip().split("\n"))
        bad = [i for i, (a, b) in enumerate(zip(java, js)) if not close(a, b)]
        check(len(java) == len(js) == len(cases) and not bad,
              f"Java and the viewer decide the same on {len(cases)} pictures" + ("" if not bad else f" ({len(bad)} differ; first #{bad[0]}: {java[bad[0]]} vs {js[bad[0]]})"))
        badb = [i for i, (a, b) in enumerate(zip(jbody, jsb)) if not close(a, b, 1e-6)]
        check(len(jbody) == len(jsb) == len(bodies) and not badb,
              f"HeliBody: Java and the viewer fly the same 300 bodies 40 ticks" + ("" if not badb else f" ({len(badb)} differ; first #{badb[0]}: {jbody[badb[0]]} vs {jsb[badb[0]]})"))
        seen = {c["mode"] for c in java}
        check(seen == set(MODES), "every mode reached: " + ", ".join(sorted(seen)) + ("" if seen == set(MODES) else "; missing " + str(set(MODES) - seen)))
        flags = [sum(1 for c in java if c[k]) for k in ("fireGun", "fireAgm", "fireAam", "fireRockets", "flare")]
        check(all(f > 1 for f in flags), f"weapons decided in the random set: gun {flags[0]}, AGM {flags[1]}, AAM {flags[2]}, rockets {flags[3]}, flares {flags[4]}")
        finite = all(all(math.isfinite(x) for x in c["vel"]) and math.isfinite(c["yaw"]) and math.hypot(c["vel"][0], c["vel"][2]) <= 65 + 1e-9
                     and -15 - 1e-9 <= c["vel"][1] <= 12 + 1e-9 for c in java)
        check(finite, "always a finite velocity inside the body's envelope (65 m/s, +12 / -15 m/s) and a finite heading")
        # rules over the random set
        pics = [dict(zip(PIC, p)) for p, _ in cases]
        agm_bad = [i for i, c in enumerate(java) if c["fireAgm"] and not (pics[i]["kind"] == 1 and pics[i]["los"] and 700 - 1e-6 <= math.dist(
            [pics[i][k] for k in ("px", "py", "pz")], [pics[i][k] for k in ("tx", "ty", "tz")]) <= 900 + 1e-6)]
        check(not agm_bad and flags[1] > 0, f"AGM only from rsAGM, line clear, 700-900 m out (user: \"700m~900m会发射AGM\"; {flags[1]} salvos in the random set)")
        aam_bad = [i for i, c in enumerate(java) if c["fireAam"] and not (pics[i]["kind"] == 2 and pics[i]["aam"] > 0 and 85 - 1e-6 <= math.dist(
            [pics[i][k] for k in ("px", "py", "pz")], [pics[i][k] for k in ("ax", "ay", "az")]) <= 800 + 1e-6)]
        check(not aam_bad and flags[2] > 0, f"AAM only from rseji-aa with rounds left, 85-800 m out ({flags[2]} in the random set)")
        rk_bad = [i for i, c in enumerate(java) if c["fireRockets"] and pics[i]["kind"] != 3]
        check(not rk_bad, "rockets only from rseji-rk")

        def nose_of(p):
            return [math.sin(p["yaw"]) * math.cos(p["pitch"]), math.sin(p["pitch"]), math.cos(p["yaw"]) * math.cos(p["pitch"])]
        gun_line = all(not c["fireGun"] or c["gunAim"] is not None and math.dist(
            c["gunAim"], [pics[i][k] + nose_of(pics[i])[j] * math.dist([pics[i][q] for q in ("px", "py", "pz")], [pics[i][q] for q in ("tx", "ty", "tz")] if c["mode"] != "AIR" else [pics[i][q] for q in ("ax", "ay", "az")])
                          for j, k in enumerate(("px", "py", "pz"))]) < 1e-6 for i, c in enumerate(java))
        check(gun_line, "fixed gun: every burst goes down the nose (gunAim on the nose line, user \"靠机头对准\")")
        base_i = len(cases) - len(TARGETED)
        for k, (name, _, _, want) in enumerate(TARGETED):
            check(bool(want(java[base_i + k])), f"targeted: {name} ({java[base_i + k]['mode']})")
        # body limits under random commands
        rates = max(abs(b["yawRate"]) for b in jbody)
        rolls = max(abs(b["roll"]) for b in jbody)
        check(rates <= 45 * DEG + 1e-9 and rolls <= 30 * DEG + 1e-9, f"HeliBody: yaw rate at most 45 deg/s ({math.degrees(rates):.1f}), bank at most 30 deg ({math.degrees(rolls):.1f})")
        # closed loop
        sim_file = tmp / "sim.js"
        sim_file.write_text(block(viewer, "taov_flight_model") + "\n" + tac + "\n" + ga + "\n" + heli + "\n" + sim + "\n" + SIM_DRIVER, encoding="utf-8")
        r = subprocess.run([node, str(sim_file)], capture_output=True, text=True, encoding="utf-8")
        if r.returncode != 0:
            check(False, "closed-loop sim runs: " + r.stderr[-800:])
            return
        res = json.loads(r.stdout)
        st = {k: v["stats"] for k, v in res.items()}
        worst = min(s["minClear"] for s in st.values())
        check(worst > 20 and not any(s["nan"] for s in st.values()), f"{len(res)} closed-loop runs of 200 s: never under {worst:.0f} m over the ground / a block, no NaN")
        yr, ya, rl = (max(s[k] for s in st.values()) for k in ("yawRateMax", "yawAccMax", "rollMax"))
        check(yr <= 45 + 1e-6 and ya <= 90 + 1e-6 and rl <= 30 + 1e-6, f"smooth: yaw rate <= 45 deg/s ({yr:.1f}), yaw acceleration <= 90 deg/s^2 ({ya:.1f}), bank <= 30 deg ({rl:.1f})")
        acc = max(s["accMax"] for s in st.values())
        check(acc <= math.hypot(6, 4) + 1e-6, f"accelerations stay within the body's 6 / 4 m/s^2 ({acc:.1f})")
        for sc in ("he_gun", "he_aa", "he_rk"):
            s = st[sc + "/0"]
            check(s["passes"] >= 2 and s["hoverBeforeRun"] >= 2 and s["flares"] >= s["passes"],
                  f"{sc}: hovers then runs, again from a new angle ({s['passes']} passes, {s['hoverBeforeRun']} hovers before a run, {s['flares']} flares)")
        g = st["he_gun/0"]
        check(g["gunTime"] > 20 and g["gunOnTarget"] >= 0.8 * g["gunTime"] and g["gunMaxCone"] <= 2.5 + 1e-6,
              f"he_gun: fixed gun {g['gunTime']:.0f} s, nose line through the lead {g['gunOnTarget']:.0f} s (lead never more than {g['gunMaxCone']:.1f} deg off)")
        big = st["he_gun_big/0"]
        check(big["runs"] >= 3 and big["hoverBeforeRun"] == 0, f"he_gun_big (40 m hull, \"血量高\"): straight to runs ({big['runs']}), no hover first")
        for sc in ("he_agm", "he_agm_hill"):
            s = st[sc + "/0"]
            check(s["agm"] == 16 and s["agmR"] and all(700 - 1e-6 <= x <= 900 + 1e-6 for x in s["agmR"]) and s["popups"] == 8,
                  f"{sc}: 16 AGMs in 8 popups, salvos {min(s['agmR']):.0f}-{max(s['agmR']):.0f} m out (user: 700-900 m)")
        hill = st["he_agm_hill/0"]
        check(hill["maxPopAgl"] > 60 and hill["minClear"] > 30, f"he_agm_hill: pops up to {hill['maxPopAgl']:.0f} m to see over the 50 m hill, never under {hill['minClear']:.0f} m")
        check("RUN" in res["he_agm/0"]["modes"], "rsAGM out of AGMs goes on as a gun ship")
        aa = st["he_aa/0"]
        check(aa["aam"] >= 1 and aa["aamHits"] >= 1 and all(85 <= x <= 800 + 1e-6 for x in aa["aamR"]) and "AIR" in res["he_aa/0"]["modes"],
              f"he_aa: AAM at the hull in the air ({aa['aam']} fired at {', '.join(str(round(x)) for x in aa['aamR'])} m, {aa['aamHits']} hit), then the ground target")
        rk = st["he_rk/0"]
        im = rk["impacts"]
        inside = sum(1 for x, y in im if abs(x) <= 32 and abs(y) <= 17)
        check(rk["firstRocketAt"] == "player" and rk["rockets"] > 50 and im and inside >= 0.8 * len(im),
              f"he_rk: rockets at the player first (\"玩家仇恨优先\"), {rk['rockets']} rockets, {inside}/{len(im)} ground impacts in the 50 x 20 m strike area (+7 m)")
        inc = [res[k] for k in res if k.endswith("/1")]
        check(all("EVADE" in v["modes"] and v["stats"]["flares"] >= 1 for v in inc) and sum(v["stats"]["hitsOnBlue"] for v in inc) == 0,
              f"incoming missile: beams low and flares in all {len(inc)} runs, hit in none")
        # viewer glue matches HeliPilot
        hp = (SRC / "ai/tac/HeliPilot.java").read_text(encoding="utf-8")
        m = re.search(r"AGM_ROUNDS = (\d+), SALVO_GAP = (\d+), AAM_ROUNDS = (\d+), ROCKET_EVERY = (\d+)", hp)
        m2 = re.search(r"AAM_REFILL = (\d+), SECOND_MAX = (\d+);", hp)
        check(m and m2 and f"AGM_ROUNDS = {m.group(1)}, SALVO_GAP = {m.group(2)}, AAM_ROUNDS = {m.group(3)}, AAM_REFILL = {m2.group(1)}, ROCKET_EVERY = {m.group(4)}," in sim
              and f"SECOND_MAX = {m2.group(2)};" in sim and m.group(3) == "4", "viewer glue: same magazines (16 AGM, 4 AAM), salvo gap, AAM refill, rocket cadence as HeliPilot")


run()

# --- wiring (static)
hp = (SRC / "ai/tac/HeliPilot.java").read_text(encoding="utf-8")
hd = (SRC / "ai/tac/HeliDriver.java").read_text(encoding="utf-8")
hr = (SRC / "ai/tac/HeliRoster.java").read_text(encoding="utf-8")
tr = (SRC / "ai/tac/TacRoster.java").read_text(encoding="utf-8")
td = (SRC / "ai/tac/TacDriver.java").read_text(encoding="utf-8")
gd = (SRC / "ai/tac/GaDriver.java").read_text(encoding="utf-8")
check("VsPhysics.setStatic(ship, true);" in hp and "VS2ShipOps.teleportKinematic(l, ship, vec(body.pos), q, vel);" in hp and "KinematicShipVelocity.put(shipId, vel);" in hp
      and "new Quaterniond().rotationY(body.yaw).rotateX(-body.pitch).rotateZ(body.roll)" in hp and "body.step(c.vel, c.yaw, c.pitch);" in hp,
      "kinematic flight: hull static, posed every tick from HeliBody (heading, pitch, bank) with its velocity published")
rel = hp[hp.index("void release("):hp.index("private static Quaterniond rotation")]
check("VsPhysics.setStatic(ship, false);" in rel and "teleportKinematic(l, ship, vec(body.pos), q, vec(body.vel))" in rel and "KinematicShipVelocity.remove(shipId);" in rel
      and "TaovAirFlightBridge.release(l, ship, TaovPilotOwner.PROGRAM);" in rel, "release hands the hull back to physics with the body's velocity and frees TAOV")
check("p.release(l, ship, p.rotors == 0 ?" in hd and "DOWN.add(sid);" in hd and "rotors == 0 || TaovAirFlightBridge.flightParams(l, ship) == null" in hp
      and 'if (DOWN.contains(sid)) return "已被击毁坠落（重启前不再接管）";' in hd, "rotors or ai_flight shot off: back to physics (it falls), not taken again")
stop = hd[hd.index("public static void onStop"):]
check("row.getValue().release(l, ship, \"服务器关闭\");" in stop and "HeliRoster.reset();" in stop,
      "server stop hands every hull back first (VS saves \"static\": no helicopter frozen in the air after a restart), then the defaults")
check("TaovAirFlightBridge.tickHoverYaw(l, ship, TaovPilotOwner.PROGRAM, 0.0);" in hp and "AiFarKeep.touch(l, ship, shipId, TacSense.brainPos(ship))" in hp
      and "AiHeliRotor.keep(l, ship, shipId);" in hp, "TAOV muted as PROGRAM with the lease and flight ticket kept; rotors spun (what the old brain did before standing down)")
check("|| HeliRoster.flies(shipId);" in tr and 'if (HeliRoster.flies(sid)) return "攻击直升机 AI 在飞";' in td and 'if (HeliRoster.flies(sid)) return "攻击直升机 AI 在飞";' in gd
      and "return TacDriver.eligible(l, ship, sid);" in hd and "TacRoster.flies(myId)) return;" in (SRC / "ai/FighterAirPilot.java").read_text(encoding="utf-8"),
      "old brains stand down (FighterAirPilot's heli branch); one new AI per hull; same eligibility (campaign units, raids, pooled hulls refused)")
check("if (!SEEN.getOrDefault(world, Set.of()).contains(sid)) continue;" in hd and "SEEN.put(world, seen);" in hd
      and "CampaignBodies.member(l, sid)" in td and "HeliRoster" not in (SRC / "campaign/CampaignHeliSteer.java").read_text(encoding="utf-8"),
      "campaign helicopters are never taken (TacDriver.eligible; a hull is taken on its second eligible scan, after the campaign has registered it), CampaignHeliSteer untouched")
check('DEFAULT_BLUEPRINTS = List.of("rseji", "rsagm", "rseji-agm", "rseji-aa", "rseji-rk");' in hr and "ch53" not in hr.split("DEFAULT_BLUEPRINTS = ")[1].split(";")[0]
      and '"rseji-aa", HeliPlanner.KIND_AA, "rseji-rk", HeliPlanner.KIND_RK' in hr, "on by default for rseji / rsAGM / rseji-aa / rseji-rk, not the ch53 transports")
hw = hp[hp.index("private void fire("):hp.index("void release(")]
check("HeliWeapons.agm(" in hp and "TacWeapons.missile(l, ship, shipId, air.shipId, own, nose, air.pos, true)" in hw and "HeliWeapons.rocket(" in hw
      and "TacWeapons.gun(gun, l, ship, shipId, vec(c.gunAim))" in hw and "gun.continuous(true);" in hp
      and not any(x in hp for x in ("DsFireGate", "DsMountedGuns", "RocketpodOps.fire(", "AiHeliGun", "AiHeliAgm")),
      "virtual weapons only: AGM (the helicopters' own virtual round), FOX2, pod rockets, nose gun; never racks, pods or mounted guns")
check("if (players && g.shipId <= 0" in hp and "boolean players = kind == HeliPlanner.KIND_RK;" in hp and "if (g.shipId <= 0) continue;" in hp,
      "targets: rseji-rk the nearest player first, then hulls; the other loadouts VS hulls only")
lg = (SRC / "ai/AiHeliGunLegacy.java").read_text(encoding="utf-8") + (SRC / "ai/AiHeliAgmLegacy.java").read_text(encoding="utf-8")
check("HeliPilot" not in lg and "HeliPlanner" not in lg and "HeliRoster" not in (SRC / "ai/FighterAirPilot.java").read_text(encoding="utf-8"),
      "legacy helicopter code untouched (AiHeliGunLegacy / AiHeliAgmLegacy, FighterAirPilot's heli branch)")
cmd = (SRC / "ai/tac/HeliCommands.java").read_text(encoding="utf-8")
check(all(s in cmd for s in ('Commands.literal("heli")', 'Commands.literal("on")', 'Commands.literal("off")', 'Commands.literal("near")',
                             'Commands.literal("blueprint")', 'Commands.literal("show")', "hasPermission(2)")), "/radar_ai heli on|off|near|blueprint|show (OP)")
core = "".join((SRC / "ai/tac" / f).read_text(encoding="utf-8") for f in ("HeliPlanner.java", "HeliBody.java", "HeliPicture.java", "HeliMemory.java", "HeliCommand.java", "HeliMode.java"))
check("net.minecraft" not in core and "Random" not in core, "the decision core and body have no Minecraft types and no randomness")
import jar_ai_blueprint as jab
res = ROOT / "src/main/resources/data/radaraddon"
idx = (res / "ai_schematics/index.txt").read_text(encoding="utf-8").split()
pool = json.loads((res / "ai_vehicles/bundled.json").read_text(encoding="utf-8"))
import gzip
for new in ("rseji-aa", "rseji-rk"):
    _, bp = jab.read_nbt((res / f"ai_schematics/default-{new}.nbt").read_bytes())
    be = bp["schematicsContent"][1]["saved_be_tags"][1]
    names = [x[1]["saveloads"][1]["name"][1]["value"][1] for x in be.values() if isinstance(x[1], dict) and x[1].get("id", (0, ""))[1].endswith(":ai_schematic")]
    _, orig = jab.read_nbt((res / "ai_schematics/default-rseji.nbt").read_bytes())
    same = bp["schematicsContent"][1]["block_data"] == orig["schematicsContent"][1]["block_data"]
    rows = [r for r in pool if r.get("name") == new]
    check(bp["schematicsKey"][1]["name"][1] == new and names == [new] and same and f"default-{new}.nbt" in idx and rows and rows[0]["weight"] == 0,
          f"{new} in the jar: rseji's hull (same blocks) under its own key and ai_schematic name, pool row weight 0")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} heli_planner {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
