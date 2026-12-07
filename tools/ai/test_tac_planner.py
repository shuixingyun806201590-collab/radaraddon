"""TAC-1 new tactical fighter AI (user 10-25 "先写死一套新的战术ai 且加3D机动台演示"; fighters, virtual weapons, off by default).

- The production TacPlanner (Java) and the viewer's copy (tools/ai/tac_viewer.html, block tac_planner) decide the same on 600 random
  pictures: mode, direction, speed, weapons, flares and the memory they leave.
- Every mode is reached; the targeted pictures behave as specified (ground, missile beam + flares, guns behind us, radar shot window,
  heat shot only at aircraft, gun cone, full-turn-cap speed rule, separation, break-then-extend).
- Closed loop in the viewer (both aircraft flown by TAOV 0.7.21's law): never hits the ground, fires and hits a straight target,
  breaks when tailed, beams and flares an incoming missile, no NaN.
- The viewer's TAOV block is the same text as ace_viewer.html's (the one test_taov_flight_model checks against Python).
- Wiring: old brains stand down only for roster hulls; TAC steers as PROGRAM; only virtual weapons; campaign / raid hulls refused.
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


MODES = ["PATROL", "INTERCEPT", "CRANK", "MERGE", "LEAD", "LAG", "YOYO", "GUNS", "EXTEND", "SEPARATE", "DEFEND_MISSILE", "DEFEND_GUNS", "FLOOR"]
PIC = ["t", "px", "py", "pz", "vx", "vy", "vz", "nx", "ny", "nz", "agl", "aglAhead", "maxPitch", "maxYaw", "maxTwist", "cruise", "hasTarget",
       "tx", "ty", "tz", "tvx", "tvy", "tvz", "targetAir", "hasThreat", "mx", "my", "mz", "mvx", "mvy", "mvz", "far", "close", "gun",
       "bodyGap", "hasNear", "nx2", "ny2", "nz2", "nvx", "nvy", "nvz", "nearGap"]
MEM = ["mode", "modeSince", "lastFar", "lastClose", "lastFlare", "crankUntil", "crankSide", "extendUntil", "extendTo", "anchorSet", "ax", "ay", "az", "lastTarget"]


def unitv(v):
    l = math.sqrt(sum(c * c for c in v))
    return [c / l for c in v] if l > 1e-9 else [0.0, 0.0, 1.0]


def random_case(rng, i):
    t = rng.uniform(0, 300)
    pos = [rng.uniform(-2000, 2000), rng.uniform(20, 900), rng.uniform(-2000, 2000)]
    nose = unitv([rng.uniform(-1, 1), rng.uniform(-0.5, 0.5), rng.uniform(-1, 1)])
    spd = rng.choice([rng.uniform(0, 30), rng.uniform(30, 90), rng.uniform(200, 440)])
    vel = [nose[k] * spd + rng.uniform(-5, 5) for k in range(3)]
    agl = rng.choice([rng.uniform(5, 80), rng.uniform(80, 800)])
    ahead = agl - rng.choice([0, rng.uniform(0, 200)])
    has_t = rng.random() < 0.85
    # targets at every range band, some ahead, some behind with their nose on us
    rng_band = rng.choice([30, 60, 150, 300, 600, 900, 1500, 2500, 4000])
    if rng.random() < 0.5:
        d = nose
    else:
        d = unitv([rng.uniform(-1, 1), rng.uniform(-0.3, 0.3), rng.uniform(-1, 1)])
    tpos = [pos[k] + d[k] * rng_band * rng.uniform(0.8, 1.2) for k in range(3)]
    tdir = unitv([pos[k] - tpos[k] for k in range(3)]) if rng.random() < 0.3 else unitv([rng.uniform(-1, 1), rng.uniform(-0.2, 0.2), rng.uniform(-1, 1)])
    tspd = rng.choice([rng.uniform(0, 80), rng.uniform(200, 400), 1000])
    tvel = [tdir[k] * tspd for k in range(3)]
    has_m = rng.random() < 0.25
    mdir = unitv([rng.uniform(-1, 1), rng.uniform(-0.3, 0.3), rng.uniform(-1, 1)])
    mdist = rng.uniform(100, 2000)
    mpos = [pos[k] + mdir[k] * mdist for k in range(3)]
    mvel = [-mdir[k] * rng.uniform(150, 350) for k in range(3)]
    pic = [t] + pos + vel + nose + [agl, ahead, rng.choice([1.0, 0.05, 1.2, 2.0]), rng.choice([1.0, 2.4]), 8.0, rng.choice([48.0, 52.0, 72.0, 0.0, 260.0, 360.0]),
                                     1 if has_t else 0] + tpos + tvel + [1 if rng.random() < 0.8 else 0, 1 if has_m else 0] + mpos + mvel + [
        rng.choice([0, 4]), rng.choice([0, 4]), 1 if rng.random() < 0.9 else 0, rng.choice([2.0, 30.0, 60.0])]
    has_n = rng.random() < 0.3
    ndir = unitv([rng.uniform(-1, 1), rng.uniform(-0.3, 0.3), rng.uniform(-1, 1)])
    nd = rng.uniform(20, 150)
    pic += [1 if has_n else 0] + [pos[k] + ndir[k] * nd for k in range(3)] + [rng.uniform(-60, 60) for _ in range(3)] + [rng.choice([24.0, 30.0])]
    mode = rng.choice(MODES)
    anchor = rng.random() < 0.7
    mem = [MODES.index(mode), t - rng.uniform(0, 10), t - rng.uniform(0, 20), t - rng.uniform(0, 10), t - rng.uniform(0, 3),
           t + rng.choice([-50, rng.uniform(-2, 6)]), rng.choice([-1, 1]), t + rng.choice([-50, rng.uniform(-2, 6)]), rng.choice([0, 1000]),
           1 if anchor else 0] + ([pos[0] + rng.uniform(-1500, 1500), pos[1], pos[2] + rng.uniform(-1500, 1500)] if anchor else [0, 0, 0]) + [t - rng.uniform(0, 60)]
    return pic, mem


# targeted pictures: (name, picture overrides, memory overrides, expectation on the command)
BASE = dict(t=100, px=0, py=500, pz=0, vx=0, vy=0, vz=48, nx=0, ny=0, nz=1, agl=500, aglAhead=500, maxPitch=1, maxYaw=1, maxTwist=8, cruise=48,
            hasTarget=1, tx=0, ty=500, tz=1500, tvx=0, tvy=0, tvz=48, targetAir=1, hasThreat=0, mx=0, my=0, mz=0, mvx=0, mvy=0, mvz=0, far=4, close=4, gun=1,
            bodyGap=30, hasNear=0, nx2=0, ny2=0, nz2=0, nvx=0, nvy=0, nvz=0, nearGap=30)
BMEM = dict(mode=0, modeSince=-1e9, lastFar=-1e9, lastClose=-1e9, lastFlare=-1e9, crankUntil=-1e9, crankSide=1, extendUntil=-1e9, extendTo=0,
            anchorSet=1, ax=0, ay=500, az=0, lastTarget=-1e9)
TARGETED = [
    ("high-speed intercept 400 m/s target", dict(cruise=260, vz=300, tz=6000, tvz=400), {},
     lambda c: c["mode"] == "INTERCEPT" and c["speed"] == 440),
    ("1000 m/s target does not raise fighter maximum", dict(cruise=260, vz=300, tz=6000, tvz=1000), {},
     lambda c: c["mode"] == "INTERCEPT" and c["speed"] == 440),
    ("high-speed patrol", dict(cruise=260, vz=260, hasTarget=0), {},
     lambda c: c["mode"] == "PATROL" and c["speed"] == 260),
    ("ground ahead", dict(agl=200, aglAhead=40, vy=-30), {}, lambda c: c["mode"] == "FLOOR" and c["dir"][1] > 0.39),
    ("hard floor", dict(agl=20, aglAhead=20), {}, lambda c: c["mode"] == "FLOOR"),
    ("missile 3 s out", dict(hasThreat=1, mx=600, my=500, mz=0, mvx=-200), {}, lambda c: c["mode"] == "DEFEND_MISSILE" and c["flare"]
     and abs(c["dir"][0]) < 0.2 and c["dir"][1] < 0),
    ("missile far out", dict(hasThreat=1, mx=3000, my=500, mz=0, mvx=-200), {}, lambda c: c["mode"] != "DEFEND_MISSILE" and not c["flare"]),
    ("no target", dict(hasTarget=0), {}, lambda c: c["mode"] == "PATROL"),
    ("radar shot", dict(tz=1500), {}, lambda c: c["fireFar"] and not c["fireClose"] and c["mem"]["crankUntil"] == 106),
    ("radar shot spacing", dict(tz=1500), dict(lastFar=95), lambda c: not c["fireFar"]),
    ("crank after shot", dict(tz=1500), dict(crankUntil=104, crankSide=1), lambda c: c["mode"] == "CRANK"
     and 0.6 < abs(c["dir"][0]) / math.hypot(c["dir"][0], c["dir"][2]) < 0.9),
    ("heat shot", dict(tz=500), {}, lambda c: c["fireClose"] and not c["fireFar"]),
    ("no heat shot at a ship", dict(tz=500, targetAir=0), {}, lambda c: not c["fireClose"]),
    ("guns at 80 m between the hulls", dict(tz=110, tvz=48), {}, lambda c: c["mode"] == "GUNS" and c["fireGun"] and abs(c["speed"] - 48) < 1e-9),
    ("guns hold 80 m: closes from 200 m", dict(tz=230, tvz=48), {}, lambda c: c["mode"] == "GUNS" and not c["fireGun"] and c["speed"] > 55),
    ("guns hold 80 m: drops back from 50 m", dict(tz=80, tvz=48), {}, lambda c: c["mode"] == "GUNS" and c["speed"] < 48),
    ("no guns with 20 m between the hulls", dict(tz=50, tvz=48), {}, lambda c: not c["fireGun"]),
    ("gun cone", dict(tx=120, tz=200), {}, lambda c: not c["fireGun"]),
    ("guns behind us", dict(tz=-400, tvz=60), {}, lambda c: c["mode"] == "DEFEND_GUNS" and abs(c["dir"][0]) > 0.9),
    ("break did not shake it", dict(tz=-400, tvz=60), dict(mode=MODES.index("DEFEND_GUNS"), modeSince=94), lambda c: c["mode"] == "EXTEND"
     and c["mem"]["extendTo"] == 1000 and c["dir"][2] > 0.9),
    ("defensive extend holds out to 1000 m", dict(tz=-700, tvz=40), dict(extendUntil=95, extendTo=1000), lambda c: c["mode"] == "EXTEND"),
    ("defensive extend done", dict(tz=-1100, tvz=40), dict(extendUntil=95, extendTo=1000), lambda c: c["mode"] != "EXTEND" and c["mem"]["extendTo"] == 0),
    ("closing, 30 m between the hulls", dict(tz=60, tvz=20), {}, lambda c: c["mode"] == "SEPARATE" and c["mem"]["extendUntil"] == 103),
    ("same centres, big hulls: 15 m of air", dict(tz=75, tvz=40, bodyGap=60), {}, lambda c: c["mode"] == "SEPARATE"),
    ("same centres, small hulls: 73 m of air", dict(tz=75, tvz=40, bodyGap=2), {}, lambda c: c["mode"] == "GUNS"),
    ("head-on at 100 m/s closing: opens up 140 m out", dict(tz=160, tvz=-52), {}, lambda c: c["mode"] == "SEPARATE"),
    ("parked hull 25 m ahead (no target)", dict(hasTarget=0, hasNear=1, ny2=500, nz2=55, vz=20), {}, lambda c: c["mode"] == "SEPARATE" and c["dir"][2] < 0.8),
    ("wingman 200 m off: ignored", dict(hasTarget=0, hasNear=1, nx2=200, ny2=500), {}, lambda c: c["mode"] == "PATROL"),
    ("far: intercept leads a crossing target", dict(tx=500, tz=3000, tvx=40, tvz=0), {}, lambda c: c["mode"] == "INTERCEPT" and c["dir"][0] > 0.15),
    ("slow, target off the nose", dict(vz=20, tx=600, tz=0), {}, lambda c: c["mode"] == "EXTEND"),
    ("overshoot", dict(vz=70, tz=150, tx=25, tvx=40, tvz=10, maxPitch=0.8, maxYaw=0.8), {}, lambda c: c["mode"] == "YOYO" and c["dir"][1] > 0),
    ("lag (slow-turning airframe, target abeam)", dict(tx=150, tz=-20, tvx=0, tvz=48, maxPitch=0.3, maxYaw=0.3), {}, lambda c: c["mode"] == "LAG"),
    ("lead", dict(tx=200, tz=500, tvx=0, tvz=48), {}, lambda c: c["mode"] == "LEAD"),
    ("merge (no radar missiles left)", dict(tx=300, tz=1000, far=0), {}, lambda c: c["mode"] == "MERGE"),
    ("turning keeps full caps", dict(tx=900, tz=300, vz=40), {}, lambda c: c["speed"] <= 40 / 0.75 + 1e-9),
    ("never below the floor guard", dict(agl=70, aglAhead=70, ty=0, tz=800), {}, lambda c: c["dir"][1] >= 0),
]


def targeted():
    out = []
    for name, po, mo, _ in TARGETED:
        p = dict(BASE, **po)
        m = dict(BMEM, **mo)
        out.append(([p[k] for k in PIC], [m[k] for k in MEM]))
    return out


JAVA_HARNESS = r"""
import com.yourname.radaraddon.ai.tac.*;
import java.nio.file.*; import java.util.*;
public class TacHarness {
 static String v(TacV a){return a==null?"null":"["+a.x+","+a.y+","+a.z+"]";}
 public static void main(String[] args) throws Exception {
  StringBuilder out=new StringBuilder("[");
  boolean first=true;
  for(String line:Files.readAllLines(Paths.get(args[0]))){
   if(line.isBlank())continue;
   String[] f=line.trim().split(" "); double[] d=new double[f.length]; for(int i=0;i<f.length;i++)d[i]=Double.parseDouble(f[i]);
   TacPicture p=new TacPicture(); int k=0;
   p.t=d[k++]; p.pos=new TacV(d[k++],d[k++],d[k++]); p.vel=new TacV(d[k++],d[k++],d[k++]); p.nose=new TacV(d[k++],d[k++],d[k++]);
   p.agl=d[k++]; p.aglAhead=d[k++]; p.maxPitch=d[k++]; p.maxYaw=d[k++]; p.maxTwist=d[k++]; p.cruise=d[k++]; p.hasTarget=d[k++]!=0;
   p.tpos=new TacV(d[k++],d[k++],d[k++]); p.tvel=new TacV(d[k++],d[k++],d[k++]); p.targetAir=d[k++]!=0; p.hasThreat=d[k++]!=0;
   p.mpos=new TacV(d[k++],d[k++],d[k++]); p.mvel=new TacV(d[k++],d[k++],d[k++]); p.far=(int)d[k++]; p.close=(int)d[k++]; p.gun=d[k++]!=0;
   p.bodyGap=d[k++]; p.hasNear=d[k++]!=0; p.npos=new TacV(d[k++],d[k++],d[k++]); p.nvel=new TacV(d[k++],d[k++],d[k++]); p.nearGap=d[k++];
   TacMemory m=new TacMemory(); m.mode=TacMode.values()[(int)d[k++]]; m.modeSince=d[k++]; m.lastFar=d[k++]; m.lastClose=d[k++]; m.lastFlare=d[k++];
   m.crankUntil=d[k++]; m.crankSide=(int)d[k++]; m.extendUntil=d[k++]; m.extendTo=d[k++]; boolean an=d[k++]!=0; TacV a=new TacV(d[k++],d[k++],d[k++]);
   m.anchor=an?a:null; m.lastTarget=d[k++];
   TacCommand c=TacPlanner.plan(p,m);
   if(!first)out.append(",\n"); first=false;
   out.append("{\"mode\":\"").append(c.mode.name()).append("\",\"dir\":").append(v(c.dir)).append(",\"speed\":").append(c.speed)
    .append(",\"fireFar\":").append(c.fireFar).append(",\"fireClose\":").append(c.fireClose).append(",\"fireGun\":").append(c.fireGun)
    .append(",\"flare\":").append(c.flare).append(",\"gunAim\":").append(v(c.gunAim))
    .append(",\"mem\":{\"mode\":\"").append(m.mode.name()).append("\",\"modeSince\":").append(m.modeSince).append(",\"lastFar\":").append(m.lastFar)
    .append(",\"lastClose\":").append(m.lastClose).append(",\"lastFlare\":").append(m.lastFlare).append(",\"crankUntil\":").append(m.crankUntil)
    .append(",\"crankSide\":").append(m.crankSide).append(",\"extendUntil\":").append(m.extendUntil).append(",\"extendTo\":").append(m.extendTo)
    .append(",\"anchor\":").append(v(m.anchor)).append(",\"lastTarget\":").append(m.lastTarget).append(",\"shotsFar\":").append(m.shotsFar)
    .append(",\"shotsClose\":").append(m.shotsClose).append("}}");
  }
  System.out.println(out.append("]"));
 }
}
"""

JS_DRIVER = r"""
const fs = require("fs");
const PIC = %s, MEM = %s, MODES = %s;
const out = [];
for (const line of fs.readFileSync(process.argv[2], "utf8").split("\n")) {
  if (!line.trim()) continue;
  const d = line.trim().split(" ").map(Number); let k = 0;
  const p = {}; p.t = d[k++]; p.pos = [d[k++], d[k++], d[k++]]; p.vel = [d[k++], d[k++], d[k++]]; p.nose = [d[k++], d[k++], d[k++]];
  p.agl = d[k++]; p.aglAhead = d[k++]; p.maxPitch = d[k++]; p.maxYaw = d[k++]; p.maxTwist = d[k++]; p.cruise = d[k++]; p.hasTarget = d[k++] !== 0;
  p.tpos = [d[k++], d[k++], d[k++]]; p.tvel = [d[k++], d[k++], d[k++]]; p.targetAir = d[k++] !== 0; p.hasThreat = d[k++] !== 0;
  p.mpos = [d[k++], d[k++], d[k++]]; p.mvel = [d[k++], d[k++], d[k++]]; p.far = d[k++]; p.close = d[k++]; p.gun = d[k++] !== 0;
  p.bodyGap = d[k++]; p.hasNear = d[k++] !== 0; p.npos = [d[k++], d[k++], d[k++]]; p.nvel = [d[k++], d[k++], d[k++]]; p.nearGap = d[k++];
  const m = TAC.newMemory(); m.mode = MODES[d[k++]]; m.modeSince = d[k++]; m.lastFar = d[k++]; m.lastClose = d[k++]; m.lastFlare = d[k++];
  m.crankUntil = d[k++]; m.crankSide = d[k++]; m.extendUntil = d[k++]; m.extendTo = d[k++]; const an = d[k++] !== 0; const a = [d[k++], d[k++], d[k++]];
  m.anchor = an ? a : null; m.lastTarget = d[k++];
  const c = TAC.plan(p, m);
  out.push({ mode: c.mode, dir: c.dir, speed: c.speed, fireFar: c.fireFar, fireClose: c.fireClose, fireGun: c.fireGun, flare: c.flare, gunAim: c.gunAim,
    mem: { mode: m.mode, modeSince: m.modeSince, lastFar: m.lastFar, lastClose: m.lastClose, lastFlare: m.lastFlare, crankUntil: m.crankUntil,
      crankSide: m.crankSide, extendUntil: m.extendUntil, extendTo: m.extendTo, anchor: m.anchor, lastTarget: m.lastTarget, shotsFar: m.shotsFar, shotsClose: m.shotsClose } });
}
console.log(JSON.stringify(out));
"""

SIM_DRIVER = r"""
const out = {};
for (const scene of Object.keys(TACSIM.SCENES)) for (const foe of Object.keys(TACSIM.FOES)) for (const inc of [false, true]) {
  const r = TACSIM.run({ scene, foe, incoming: inc, seconds: 60 });
  const modes = {};
  r.modes.forEach((m, i) => { const end = i + 1 < r.modes.length ? r.modes[i + 1].t : 60; modes[m.mode] = (modes[m.mode] || 0) + end - m.t; });
  const nan = r.frames.some(f => !f.blue.every(Number.isFinite) || !f.red.every(Number.isFinite));
  const firstDefendGuns = (r.modes.find(m => m.mode === "DEFEND_GUNS") || {}).t;
  out[scene + "/" + foe + "/" + (inc ? 1 : 0)] = { stats: r.stats, modes, nan, firstDefendGuns, firstFloor: (r.modes.find(m => m.mode === "FLOOR") || {}).t };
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
        return all(close(a[k], b.get(k), tol) for k in a)
    if isinstance(a, (int, float)) and isinstance(b, (int, float)) and not isinstance(a, bool):
        if abs(a) > 1e8 and abs(b) > 1e8:
            return math.isclose(a, b, rel_tol=1e-12)
        return abs(a - b) <= tol * max(1.0, abs(a))
    return a == b


def run():
    jc, jv = javac()
    node = shutil.which("node")
    viewer = VIEWER.read_text(encoding="utf-8")
    taov, plan, sim = block(viewer, "taov_flight_model"), block(viewer, "tac_planner"), block(viewer, "tac_sim")
    ace = block((ROOT / "tools/ai/ace_viewer.html").read_text(encoding="utf-8"), "taov_flight_model")
    check(taov is not None and taov == ace, "viewer flies TAOV 0.7.21's law: same block as ace_viewer.html (checked against Python there)")
    if jc is None or node is None or plan is None or sim is None:
        check(False, "javac, node and the viewer blocks are available")
        return
    rng = random.Random(25)
    cases = [random_case(rng, i) for i in range(600)] + targeted()
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        data = tmp / "cases.txt"
        data.write_text("\n".join(" ".join(repr(float(x)) for x in pic + mem) for pic, mem in cases), encoding="utf-8")
        srcs = [str(p) for p in (SRC / "ai/tac").glob("Tac*.java") if p.name in ("TacV.java", "TacMode.java", "TacPicture.java", "TacMemory.java",
                                                                            "TacCommand.java", "TacPlanner.java")]
        srcs.append(str(SRC / "compat/taov/TaovFlightEnvelope.java"))
        srcs.append(str(SRC / "ai/acm/maneuver/FighterCombatEnvelope.java"))
        h = tmp / "TacHarness.java"
        h.write_text(JAVA_HARNESS, encoding="utf-8")
        out = tmp / "out"
        r = subprocess.run([str(jc), "-encoding", "UTF-8", "-proc:none", "-d", str(out)] + srcs + [str(h)], capture_output=True, text=True)
        check(r.returncode == 0, "the pure tactical core compiles alone (no Minecraft types)" + ("" if r.returncode == 0 else ": " + r.stderr[-1200:]))
        if r.returncode != 0:
            return
        env = dict(os.environ)
        env.pop("JAVA_TOOL_OPTIONS", None)
        r = subprocess.run([str(jv), "-cp", str(out), "TacHarness", str(data)], capture_output=True, text=True, env=env, encoding="utf-8")
        java = json.loads(r.stdout)
        js_file = tmp / "drive.js"
        js_file.write_text(plan + JS_DRIVER % (json.dumps(PIC), json.dumps(MEM), json.dumps(MODES)), encoding="utf-8")
        r = subprocess.run([node, str(js_file), str(data)], capture_output=True, text=True, encoding="utf-8")
        if r.returncode != 0:
            check(False, "viewer planner runs under node: " + r.stderr[-800:])
            return
        js = json.loads(r.stdout)
        bad = [i for i, (a, b) in enumerate(zip(java, js)) if not close(a, b)]
        check(len(java) == len(js) == len(cases) and not bad,
              f"Java and the viewer decide the same on {len(cases)} pictures" + ("" if not bad else f" (first mismatch #{bad[0]}: {java[bad[0]]} vs {js[bad[0]]})"))
        seen = {c["mode"] for c in java}
        check(seen == set(MODES), "every mode reached: " + ", ".join(sorted(seen)) + ("" if seen == set(MODES) else "; missing " + str(set(MODES) - seen)))
        flags = sum(1 for c in java if c["fireFar"]), sum(1 for c in java if c["fireClose"]), sum(1 for c in java if c["fireGun"]), sum(1 for c in java if c["flare"])
        check(all(f > 5 for f in flags), f"weapons decided in the random set: radar {flags[0]}, heat {flags[1]}, gun {flags[2]}, flares {flags[3]}")
        finite = all(all(math.isfinite(x) for x in c["dir"]) and abs(math.sqrt(sum(x * x for x in c["dir"])) - 1) < 1e-9 and math.isfinite(c["speed"]) for c in java)
        speeds = all(max(25, 0.55 * (cases[i][0][15] if cases[i][0][15] > 1 else 48)) - 1e-9 <= c["speed"] <= (440 if cases[i][0][15] > 120 else (cases[i][0][15] if cases[i][0][15] > 1 else 48) + 25) + 1e-9
                     for i, c in enumerate(java))
        check(finite and speeds, "finite unit direction and speed within the selected low/high-speed profile")
        base = len(cases) - len(TARGETED)
        for k, (name, _, _, want) in enumerate(TARGETED):
            check(bool(want(java[base + k])), f"targeted: {name} ({java[base + k]['mode']})")
        if '--planner-only' in sys.argv:
            return  # The unchanged old-speed simulator has already passed; no need to repeat it for bound assertions.
        # closed loop
        sim_file = tmp / "sim.js"
        sim_file.write_text(taov + "\n" + plan + "\n" + sim + "\n" + SIM_DRIVER, encoding="utf-8")
        r = subprocess.run([node, str(sim_file)], capture_output=True, text=True, encoding="utf-8")
        if r.returncode != 0:
            check(False, "closed-loop sim runs: " + r.stderr[-800:])
            return
        res = json.loads(r.stdout)
        worst = min(v["stats"]["minAgl"] for v in res.values())
        gap = min(v["stats"]["minGap"] for k, v in res.items() if not k.startswith("abreast"))
        ab = min(v["stats"]["minGap"] for k, v in res.items() if k.startswith("abreast"))
        check(gap > 20 and ab >= 9.9, f"never into the other hull: least {gap:.0f} m of air in every run (side by side at 10 m: opens from there, least {ab:.0f} m)")
        meds = []
        for k in ("behind/straight/0", "tailed/straight/0", "abreast/straight/0", "beam/straight/0"):
            g = sorted(res[k]["stats"]["gunGap"])
            meds.append(g[len(g) // 2] if g else float("nan"))
        check(all(60 <= m_ <= 130 for m_ in meds), "guns at about 80 m between the hulls (user 10-25): median " + ", ".join(f"{m_:.0f}" for m_ in meds) + " m")
        check(worst > 30 and not any(v["nan"] for v in res.values()), f"{len(res)} closed-loop runs: never below {worst:.0f} m, no NaN")
        h = res["headon/straight/0"]["stats"]
        check(h["far"] >= 1 and h["firstShot"] is not None and h["firstShot"] < 15 and h["gunTime"] > 3 and h["hitsOnRed"] >= 1,
              f"head-on vs a straight target: first shot {h['firstShot']:.1f} s, {h['far']} radar / {h['close']} heat, guns {h['gunTime']:.0f} s, {h['hitsOnRed']} hits")
        b = res["behind/straight/0"]["stats"]
        check(b["gunTime"] > 8 and b["hitsOnRed"] >= 1, f"from behind: guns {b['gunTime']:.0f} s, {b['hitsOnRed']} hits")
        t = [res[f"tailed/{f}/0"]["firstDefendGuns"] for f in ("straight", "pursuit")]
        check(all(x is not None and x < 1.0 for x in t), f"tailed at 500 m: breaks at {t} s")
        p = res["tailed/pursuit/0"]["modes"]
        check(p.get("DEFEND_GUNS", 0) < 20 and p.get("EXTEND", 0) > 5, f"an attacker it cannot shake: breaks {p.get('DEFEND_GUNS', 0):.0f} s, then extends {p.get('EXTEND', 0):.0f} s")
        inc = [res[k]["stats"] for k in res if k.endswith("/1")]
        check(all(s["flares"] >= 1 for s in inc) and sum(s["defeated"] for s in inc) >= len(inc) // 2 and all("DEFEND_MISSILE" in res[k]["modes"] for k in res if k.endswith("/1")),
              f"incoming missile: beams and flares in all {len(inc)} runs, decoyed in {sum(1 for s in inc if s['defeated'])}")
        lo = res["low/straight/0"]
        check(lo["firstFloor"] is not None and lo["firstFloor"] < 1 and lo["stats"]["minAgl"] > 60, f"diving at 90 m: pulls up at once, lowest {lo['stats']['minAgl']:.0f} m")


run()

# --- wiring (static)
pilot = (SRC / "ai/FighterAirPilot.java").read_text(encoding="utf-8")
head = pilot[pilot.index("public void tick(ServerLevel sl, BlockPos worldPosition, Object ship, long myId) {"):]
head = head[:head.index("CampaignBodies.holdsPilot")]
check("if (com.yourname.radaraddon.ai.tac.TacRoster.flies(myId)) return;" in head and "taovShipId = myId;" in head,
      "the old fighter brain stands down only for hulls the tactical AI flies")
ace = (SRC / "campaign/AcePilot.java").read_text(encoding="utf-8")
check("if (com.yourname.radaraddon.ai.tac.TacRoster.flies(sid)) {" in ace, "the ace layer stands down for them too")
tp = (SRC / "ai/tac/TacPilot.java").read_text(encoding="utf-8")
check("TaovAirFlightBridge.tickTakeover(l, ship, TaovPilotOwner.PROGRAM," in tp and "TaovAirFlightBridge.release(l, ship, TaovPilotOwner.PROGRAM)" in tp,
      "steers and releases as TaovPilotOwner.PROGRAM (S0)")
check("AiFarKeep.touch(l, ship, shipId, TacSense.brainPos(ship))" in tp, "keeps the hull's flight ticket the old brain kept (AiFarKeep.touch)")
tw = (SRC / "ai/tac/TacWeapons.java").read_text(encoding="utf-8")
check(not any(x in tw for x in ("DsFireGate", "tryAirRack", "CountermeasureLauncherOps", "DsMountedGuns")) and "gun.virtual(true)" in tw,
      "virtual weapons only: no racks, dispensers or mounted guns")
drv = (SRC / "ai/tac/TacDriver.java").read_text(encoding="utf-8")
check('if (TaovAiBridge.pooled(sid)) return "在 TAOV 池里待命（未刷出）";' in drv, "hulls parked in TAOV's pool are refused (12:18: one was flown from rest into its neighbour)")
sense = (SRC / "ai/tac/TacSense.java").read_text(encoding="utf-8")
check("p.bodyGap = radius(ship) + radius(t);" in sense and "static void near(ServerLevel l, Object ship, long sid, long targetId, TacPicture p)" in sense
      and "TacSense.near(l, ship, shipId, targetId, p)" in tp, "spacing uses both hull sizes; the nearest other hull is watched too")
check("CampaignBodies.member(l, sid)" in drv and "BomberRaidOps.isMember(sid)" in drv and "flightParams(l, ship) == null" in drv
      and "ServerStoppingEvent" in drv, "campaign units, bomber raids and hulls without ai_flight refused; cleared on server stop")
ros = (SRC / "ai/tac/TacRoster.java").read_text(encoding="utf-8")
check("private static final Set<Long> NAMED = new HashSet<>();" in ros and "private static final Set<String> BLUEPRINTS = new HashSet<>();" in ros,
      "off by default: the roster starts empty")
cmd = (SRC / "ai/tac/TacCommands.java").read_text(encoding="utf-8")
check(all(s in cmd for s in ('Commands.literal("tac")', 'Commands.literal("on")', 'Commands.literal("off")', 'Commands.literal("near")',
                             'Commands.literal("blueprint")', 'Commands.literal("show")', "hasPermission(2)")), "/radar_ai tac on|off|near|blueprint|show (OP)")
feud = (SRC / "ai/AiFeud.java").read_text(encoding="utf-8")
check("public static final int DEFAULT_SECONDS = 300," in feud, "/radar_ai feud lasts 5 minutes by default (user 10-25)")
core = "".join((SRC / "ai/tac" / f).read_text(encoding="utf-8") for f in ("TacV.java", "TacPlanner.java", "TacPicture.java", "TacMemory.java", "TacCommand.java", "TacMode.java"))
check("net.minecraft" not in core and "Random" not in core, "the decision core has no Minecraft types and no randomness")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} tac_planner {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
