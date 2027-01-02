"""GA-8 jh17-cbu (user 11-05 "做一个JH17的衍生型号 投放CBU集束炸弹 大概投放8枚 500kg 成一字型范围"; chose ~160 m, the jh17-bomb low pass,
the name jh17-cbu, "主要是为了接入那个支援电台的支援ai飞机使用").

1. Pins: GaPlanner's bomblet constants = ClusterBombletKinematics, the viewer's opening age = ClusterSubOps.AIRBURST_TICKS, its scatter
   square = ClusterSubOps.spreadFor(16 per 500 kg), the stick numbers the same in Java and the viewer.
2. Java <-> viewer: the real GaPlanner (pure core, javac) and the viewer's ga_planner block (node) on the same cluster-pass pictures give
   the same commands, memory and GaPlanner.clusterImpact.
3. Independent ballistics: Python flies a canister from the game's own constants (BombBallistics.step on BombDrag.NORMAL for
   AIRBURST_TICKS, then the middle bomblet as ClusterSubOps.advance / NordenCcip.bombletCentre) and must land where clusterImpact says.
4. Closed loop (viewer ga_sim, TAOV flight law, three scenes x 200 s): every pass 8 canisters at ~80 m, opened ~67 m up, pattern centres
   in one line along the track ~20 m apart, the line ~160 m long with the target inside it, bomblets reach the target, no ground contact.
5. Wiring: roster / loadout, GaPilot, GaWeapons.cluster (KG CLUSTER500, no rack fuse), formation family, R6 catalog index 4, blueprint,
   flaps, names.
6. Mutants: each must fail one of the above.
Run: python tools/ai/test_ga_cbu.py
"""
import json, math, os, random, re, shutil, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
VIEWER = ROOT / "tools/ai/tac_viewer.html"
PASS = FAIL = 0


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what, flush=True)
    else:
        FAIL += 1
        print("FAIL", what, flush=True)


def rd(p):
    return Path(p).read_text(encoding="utf-8")


def const(text, name):
    m = re.search(r"\b%s\s*=\s*([-+0-9.eE]+)" % name, text)
    return float(m.group(1)) if m else None


def block(text, name):
    return re.search(r"// BEGIN %s\n(.*?)// END %s" % (name, name), text, re.S).group(1)


# ---------------------------------------------------------------- 1 pins
gpl, ckin, csub = rd(SRC / "ai/tac/GaPlanner.java"), rd(SRC / "munition/ClusterBombletKinematics.java"), rd(SRC / "munitions/ClusterSubOps.java")
bb, bd = rd(SRC / "munition/BombBallistics.java"), rd(SRC / "munition/BombDrag.java")
viewer = rd(VIEWER)
pairs = {"BOMBLET_G": "GRAVITY", "BOMBLET_DAMP": "DAMP", "BOMBLET_VY_MIN": "VY_MIN", "BOMBLET_VY_START": "VY_START", "BOMBLET_DY": "BURST_DY",
         "BOMBLET_CAP": "SPEED_CAP"}
check(all(const(gpl, a) is not None and const(gpl, a) == const(ckin, b) for a, b in pairs.items()),
      "GaPlanner bomblet constants = ClusterBombletKinematics " + str({a: const(gpl, a) for a in pairs}))
check(all(re.search(r"\b%s: %s\b" % (a, re.escape(m.group(1))), viewer) for a in pairs
          for m in [re.search(r"\b%s = ([-+0-9.eE]+)" % a, gpl)]), "viewer ga_planner bomblet constants = GaPlanner's")
air = const(csub, "AIRBURST_TICKS")
if air is None:  # CLU-1 (11-06): ClusterSubOps.AIRBURST_TICKS = ClusterHobFuze.TIMER_TICKS (the untimed default, unchanged)
    check("AIRBURST_TICKS = com.yourname.radaraddon.munition.ClusterHobFuze.TIMER_TICKS" in csub, "ClusterSubOps timer comes from ClusterHobFuze")
    air = const(rd(SRC / "munition/ClusterHobFuze.java"), "TIMER_TICKS")
air = int(air)
ref_kg, ref_n, base, minc = const(csub, "REFERENCE_KG"), const(csub, "REFERENCE_COUNT"), const(csub, "BASE_SPREAD"), const(csub, "MIN_COUNT")
n500 = int(ref_n * 500 / ref_kg)
check(f"CBU_OPEN = {air}," in viewer and f"CBU_BOMBLETS = {n500}," in viewer and f"CBU_SPREAD = {int(base)} * Math.sqrt({n500} / {int(minc)})" in viewer,
      f"viewer canister: opens on tick {air} (ClusterSubOps.AIRBURST_TICKS) into {n500} bomblets over spreadFor({n500})")
check("CLUSTER500(\"cluster500\", 500, false, 24)" in rd(SRC / "munitions/kg/KgBombType.java"), "the canister is the 500 kg KG cluster mark")
stick, step = int(const(gpl, "CBU_STICK")), const(gpl, "CBU_STEP")
check(stick == 8 and step == 20 and f"CBU_STICK: {stick}, CBU_STEP: {int(step)}," in viewer,
      f"stick: {stick} canisters, {step} m apart (user: 8 x 500 kg, ~160 m), the same in the viewer")


# ---------------------------------------------------------------- tools
def tools():
    javac, java = shutil.which("javac"), shutil.which("java")
    home = os.environ.get("JAVA_HOME")
    if home:
        sfx = ".exe" if os.name == "nt" else ""
        if (Path(home) / "bin" / ("javac" + sfx)).is_file():
            javac, java = str(Path(home) / "bin" / ("javac" + sfx)), str(Path(home) / "bin" / ("java" + sfx))
    return javac, java, shutil.which("node")


JAVAC, JAVA, NODE = tools()
ENV = dict(os.environ)
ENV.pop("JAVA_TOOL_OPTIONS", None)

HARNESS = r"""
package com.yourname.radaraddon.ai.tac;
import java.nio.file.*;
public class CbuHarness {
 static String v(TacV a){return a==null?"null":"["+a.x+","+a.y+","+a.z+"]";}
 static String arr(double[] a){if(a==null)return "null";StringBuilder b=new StringBuilder("[");for(int i=0;i<a.length;i++){if(i>0)b.append(",");b.append(a[i]);}return b.append("]").toString();}
 public static void main(String[] args) throws Exception {
  StringBuilder out=new StringBuilder("["); boolean first=true;
  for(String line:Files.readAllLines(Paths.get(args[0]))){
   if(line.isBlank())continue;
   String[] f=line.trim().split(" "); double[] d=new double[f.length]; for(int i=0;i<f.length;i++)d[i]=Double.parseDouble(f[i]);
   GaPicture p=new GaPicture(); int k=0;
   p.t=d[k++]; p.pos=new TacV(d[k++],d[k++],d[k++]); p.vel=new TacV(d[k++],d[k++],d[k++]); p.nose=new TacV(d[k++],d[k++],d[k++]);
   p.agl=d[k++]; p.aglAhead=d[k++]; p.aglNear=d[k++]; p.cruise=d[k++]; p.hasTarget=true; p.tpos=new TacV(d[k++],d[k++],d[k++]); p.tvel=new TacV(d[k++],d[k++],d[k++]);
   p.gun=false; p.light=false; p.bomb=true; p.bombs=(int)d[k++]; p.stick=(int)d[k++]; p.stickStep=d[k++]; p.burst=(int)d[k++];
   boolean sample=d[k++]!=0; TacV bp=new TacV(d[k++],d[k++],d[k++]), bv=new TacV(d[k++],d[k++],d[k++]); if(sample){p.bombPos=bp;p.bombVel=bv;}
   GaMemory m=new GaMemory(); m.mode=GaMode.DIVE; m.phase=GaMode.DIVE; m.modeSince=d[k++]; m.phaseSince=d[k++]; m.passes=(int)d[k++]; m.anchor=new TacV(0,0,0);
   p.dt=k<d.length?d[k++]:0;
   double[] ci=p.burst>0?GaPlanner.clusterImpact(p):null;
   GaCommand c=GaPlanner.plan(p,m);
   if(!first)out.append(",\n"); first=false;
   out.append("{\"mode\":\"").append(c.mode.name()).append("\",\"dir\":").append(v(c.dir)).append(",\"speed\":").append(c.speed)
    .append(",\"fireBomb\":").append(c.fireBomb).append(",\"bombAim\":").append(v(c.bombAim)).append(",\"boost\":").append(c.boost)
    .append(",\"why\":\"").append(c.why).append("\",\"ci\":").append(arr(ci))
    .append(",\"phase\":\"").append(m.phase.name()).append("\",\"passes\":").append(m.passes).append("}");
  }
  System.out.println(out.append("]"));
 }
}
"""

JS_DRIVER = r"""
const fs = require("fs");
%s
const rows = fs.readFileSync(process.argv[2], "utf8").split("\n").filter(l => l.trim()).map(l => l.trim().split(" ").map(Number));
const out = [];
for (const d of rows) {
  let k = 0; const n = () => d[k++], v3 = () => [n(), n(), n()];
  const p = { t: n(), pos: v3(), vel: v3(), nose: v3(), agl: n(), aglAhead: n(), aglNear: n(), cruise: n(), hasTarget: true, tpos: v3(), tvel: v3(),
    gun: false, light: false, bomb: true, bombs: n(), stick: n(), stickStep: n(), burst: n(), hasAgm: false, apos: [0, 0, 0], agm: 0, heavy: 0, jdam: false,
    nuke: false, nukes: 0, hasThreat: false, mpos: [0, 0, 0], mvel: [0, 0, 0], hasNear: false, npos: [0, 0, 0], nvel: [0, 0, 0], nearGap: 30,
    blocked: false, breakSide: 1, hold: false };
  const sample = n() !== 0, bp = v3(), bv = v3(); if (sample) { p.bombPos = bp; p.bombVel = bv; }
  const m = GA.newMemory(); m.mode = "DIVE"; m.phase = "DIVE"; m.modeSince = n(); m.phaseSince = n(); m.passes = n(); m.anchor = [0, 0, 0];
  p.dt = k < d.length ? n() : 0;
  const ci = p.burst > 0 ? GA.clusterImpact(p) : null;
  const c = GA.plan(p, m);
  out.push({ mode: c.mode, dir: c.dir, speed: c.speed, fireBomb: c.fireBomb, bombAim: c.bombAim, boost: c.boost, why: c.why, ci, phase: m.phase, passes: m.passes });
}
console.log(JSON.stringify(out));
"""


# ---------------------------------------------------------------- independent canister flight (used by the pictures and check 3)
G = 9.81 / 400.0
K_NORMAL = 9.81 / (115.0 * 115.0)
CK = {b: const(ckin, b) for b in pairs.values()}


def density(y):
    return max(.05, math.exp(-max(0, y - 63) / 2300))


def canister(px, py, pz, vx, vy, vz, ty):
    """The game: the arrow moves by its velocity, BombAero.after takes one BombBallistics step; ClusterSubOps.tickAirburst opens it on
    its AIRBURST_TICKS-th tick at its position with its velocity; each bomblet: vy floored (gravity), move, horizontal damping."""
    x, y, z, v = px, py, pz, [vx / 20, vy / 20, vz / 20]
    for t in range(air):
        if y + v[1] <= ty:
            f = max(0, min(1, (ty - y) / v[1])) if abs(v[1]) > 1e-9 else 0
            return x + v[0] * f, z + v[2] * f
        x, y, z = x + v[0], y + v[1], z + v[2]
        s = math.sqrt(sum(c * c for c in v))
        if s > 1e-9:
            dv = min(s, K_NORMAL * density(y) * s * s)
            v = [c - c / s * dv for c in v]
        v[1] -= G
    s = math.sqrt(sum(c * c for c in v))
    if s > CK["SPEED_CAP"]:
        v = [c * CK["SPEED_CAP"] / s for c in v]
    v[1] = min(CK["VY_START"], v[1])
    y += CK["BURST_DY"] / 2
    for age in range(1, 2000):
        v[1] = max(CK["VY_MIN"], v[1] - CK["GRAVITY"])
        if y + v[1] <= ty:
            f = (ty - y) / v[1]
            return x + v[0] * f, z + v[2] * f
        x, y, z = x + v[0], y + v[1], z + v[2]
        v[0] *= CK["DAMP"]
        v[2] *= CK["DAMP"]
    return None



def pictures(n, seed=8):
    """Bomb-pass pictures round the release window: our run at ~80 m towards the target, cluster stick or plain bombs."""
    rng = random.Random(seed)
    rows = []
    for i in range(n):
        cbu = i % 4 != 3
        tx, tz = rng.uniform(-300, 300), rng.uniform(2000, 4000)
        head = rng.uniform(-math.pi, math.pi)
        r = rng.choice([rng.uniform(150, 500), rng.uniform(500, 1200), rng.uniform(-120, 150)])
        hx, hz = math.sin(head), math.cos(head)
        off = rng.uniform(-30, 30)
        px, pz = tx - hx * r + hz * off, tz - hz * r - hx * off
        agl = rng.choice([80, 82, rng.uniform(60, 160)])
        sp = rng.uniform(70, 105)
        vy = rng.choice([0.0, rng.uniform(-6, 6)])
        vel = (hx * sp, vy, hz * sp)
        nose = (hx, vy / sp, hz)
        ty = rng.choice([0.0, 3.0, 1.0])
        tvel = rng.choice([(0, 0, 0), (rng.uniform(-6, 6), 0, rng.uniform(-6, 6))])
        bombs = rng.randint(0, 8 if cbu else 6)
        sample = rng.random() < 0.5
        bpos = (px + rng.uniform(-3, 3), ty + agl - 3, pz)
        bvel = (vel[0] + rng.uniform(-2, 2), vel[1], vel[2] + rng.uniform(-2, 2))
        t = rng.uniform(100, 400)
        if cbu and i % 3 == 0 and bombs > 0:
            # placed in the release window: level at ~80 m on the line, shifted along the track so the predicted pattern centre (the
            # independent canister flight below) sits mid-window past this canister's slot
            off, vy, agl = 0.0, 0.0, rng.uniform(78, 84)
            vel, nose, sample = (hx * sp, 0.0, hz * sp), (hx, 0.0, hz), False
            px, pz = tx - hx * rng.uniform(300, 600), tz - hz * rng.uniform(300, 600)
            for _ in range(3):
                gx, gz = canister(px, ty + agl - 3, pz, *vel, ty)
                tick = 0.0
                aimx, aimz = tx, tz
                along = (gx - aimx) * hx + (gz - aimz) * hz
                slot = (stick - bombs - (stick - 1) / 2.0) * step
                window = max(2, sp / 20.0 + 1)
                shift = slot + window / 2 - along
                px, pz = px + hx * shift, pz + hz * shift
            tvel = (0, 0, 0)
            bpos = (px, ty + agl - 3, pz)
            bvel = vel
        row = [t, px, ty + agl, pz, *vel, *nose, agl, agl - 5, agl - 2, 55, tx, ty, tz, *tvel, bombs,
               stick if cbu else 0, step if cbu else 0, air if cbu else 0, 1 if sample else 0, *bpos, *bvel,
               t - rng.uniform(0, 20), t - rng.uniform(0.05, 20), rng.randint(0, 3)]
        rows.append(" ".join(repr(float(x)) for x in row))
    return rows


ROWS = pictures(800)


def stall_pictures(n, seed=86):
    """GA-8b (user 11-06 "投不下去", server 40-56 ticks behind): level cluster runs on the line with the predicted pattern centre placed
    S  just after a stalled tick (dt 0.25-0.8 s): past the 1/20 s window, inside one real tick of flight -> must release;
    B  mid-stick (1..7 canisters gone), behind a slot a stall jumped over, before the stick's last slot -> catch up (release);
    L  the first canister late by more than one tick of flight on a normal tick -> still goes round (no dump after a late entry).
    Returns (rows, kinds)."""
    rng = random.Random(seed)
    rows, kinds = [], []
    for i in range(n):
        kind = "SBL"[i % 3]
        tx, tz = rng.uniform(-300, 300), rng.uniform(2000, 4000)
        head = rng.uniform(-math.pi, math.pi)
        hx, hz = math.sin(head), math.cos(head)
        sp, agl, ty = rng.uniform(70, 105), rng.uniform(78, 84), rng.choice([0.0, 3.0, 1.0])
        vel, nose = (hx * sp, 0.0, hz * sp), (hx, 0.0, hz)
        dt = rng.uniform(0.25, 0.8) if kind == "S" else 0.0
        bombs = stick if kind in "SL" else rng.randint(1, stick - 1)
        if kind == "S" and rng.random() < 0.5:
            bombs = rng.randint(1, stick)
        win = max(2, sp / 20.0 + 1)
        slot = (stick - bombs - (stick - 1) / 2.0) * step
        last = (stick - 1) / 2.0 * step
        if kind == "S":
            want = slot + rng.uniform(win + 1, max(win + 1.5, sp * dt + 1 - 1))
        elif kind == "B":
            want = rng.uniform(slot + win + 1, last + win - 1) if slot + win + 1 < last + win - 1 else None
        else:
            want = slot + rng.uniform(win + 1, win + step)
        if want is None:
            continue
        back = rng.uniform(300, 600)  # one distance: the run lies on the line through the target (cross 0)
        px, pz = tx - hx * back, tz - hz * back
        for _ in range(4):
            gx, gz = canister(px, ty + agl - 3, pz, *vel, ty)
            along = (gx - tx) * hx + (gz - tz) * hz
            shift = want - along
            px, pz = px + hx * shift, pz + hz * shift
        t = rng.uniform(100, 400)
        row = [t, px, ty + agl, pz, *vel, *nose, agl, agl - 5, agl - 2, 55, tx, ty, tz, 0, 0, 0, bombs,
               stick, step, air, 0, px, ty + agl - 3, pz, *vel, t - 5, t - 2, 1, dt]
        rows.append(" ".join(repr(float(x)) for x in row))
        kinds.append(kind)
    return rows, kinds


STALL_ROWS, STALL_KINDS = stall_pictures(300)


def run_java(rows, gpl_text=None):
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        pkg = tmp / "src/com/yourname/radaraddon/ai/tac"
        pkg.mkdir(parents=True)
        srcs = []
        for f in ("TacV.java", "TacMode.java", "TacPicture.java", "TacMemory.java", "TacCommand.java", "TacPlanner.java",
                  "GaMode.java", "GaPicture.java", "GaMemory.java", "GaCommand.java", "GaPlanner.java", "GaDropOrder.java", "GaDropRun.java"):
            text = rd(SRC / "ai/tac" / f)
            if f == "GaPlanner.java" and gpl_text is not None:
                text = gpl_text
            (pkg / f).write_text(text, encoding="utf-8")
            srcs.append(str(pkg / f))
        (pkg / "CbuHarness.java").write_text(HARNESS, encoding="utf-8")
        srcs += [str(SRC / "radionet/AirdropCatalog.java"), str(pkg / "CbuHarness.java"), str(SRC / "compat/taov/TaovFlightEnvelope.java"), str(SRC / "munition/BombBallistics.java"),
                 str(SRC / "munition/BombDrag.java")]
        out = tmp / "out"
        r = subprocess.run([JAVAC, "-encoding", "UTF-8", "-proc:none", "-nowarn", "-d", str(out)] + srcs, capture_output=True, text=True)
        if r.returncode:
            return None, r.stderr[-1500:]
        data = tmp / "rows.txt"
        data.write_text("\n".join(rows), encoding="utf-8")
        r = subprocess.run([JAVA, "-Dfile.encoding=UTF-8", "-cp", str(out), "com.yourname.radaraddon.ai.tac.CbuHarness", str(data)], capture_output=True, text=True,
                           env=ENV, encoding="utf-8")
        return (json.loads(r.stdout), "") if r.returncode == 0 else (None, r.stderr[-1500:])


def run_js(rows, viewer_text):
    js = JS_DRIVER % "\n".join(block(viewer_text, b) for b in ("taov_flight_model", "tac_planner", "ga_planner"))
    with tempfile.TemporaryDirectory() as tmp:
        f, d = Path(tmp) / "drive.js", Path(tmp) / "rows.txt"
        f.write_text(js, encoding="utf-8")
        d.write_text("\n".join(rows), encoding="utf-8")
        r = subprocess.run([NODE, str(f), str(d)], capture_output=True, text=True, encoding="utf-8")
        return (json.loads(r.stdout), "") if r.returncode == 0 else (None, r.stderr[-1500:])


def close(a, b, tol=1e-6):
    if a is None or b is None:
        return a is None and b is None
    if isinstance(a, list):
        return len(a) == len(b) and all(close(x, y, tol) for x, y in zip(a, b))
    if isinstance(a, (int, float)) and isinstance(b, (int, float)) and not isinstance(a, bool):
        return abs(a - b) <= tol * max(1.0, abs(a), abs(b))
    return a == b


def compare(java, js):
    bad = [i for i, (a, b) in enumerate(zip(java, js)) if not all(close(a[k], b[k]) for k in a)]
    return bad




def agreement(viewer_text, gpl_text=None, label="current", rows=None):
    rows = ROWS + STALL_ROWS if rows is None else rows
    java, err = run_java(rows, gpl_text)
    if java is None:
        return False, "javac/java: " + err
    js, err = run_js(rows, viewer_text)
    if js is None:
        return False, "node: " + err
    bad = compare(java, js)
    return not bad, f"{len(rows) - len(bad)}/{len(rows)} agree" + (f"; first #{bad[0]}: java {java[bad[0]]} js {js[bad[0]]}" if bad else "")


def stall_ok(gpl_text=None):
    """GA-8b gates on the Java planner: S and B rows release, the same S rows on a 1/20 s tick go round, L rows go round."""
    java, _ = run_java(STALL_ROWS, gpl_text)
    zero = [r.rsplit(" ", 1)[0] + " 0.0" for r in STALL_ROWS]
    java0, _ = run_java(zero, gpl_text)
    if java is None or java0 is None:
        return {}
    by = lambda k, res, f: [f(r) for r, kk in zip(res, STALL_KINDS) if kk == k]
    rel = lambda r: r["fireBomb"]
    miss = lambda r: (not r["fireBomb"]) and r["why"] == "错过投放窗口，重新进入"
    first = [int(float(r.split()[20])) == stick for r in STALL_ROWS]  # the first canister of the stick (no catch-up applies)
    s0 = [miss(r) for r, kk, f in zip(java0, STALL_KINDS, first) if kk == "S" and f]
    return {"S": all(by("S", java, rel)), "S0": bool(s0) and all(s0), "B": all(by("B", java, rel)), "L": all(by("L", java, miss)),
            "n": {k: STALL_KINDS.count(k) for k in "SBL"}, "first": len(s0)}


ok, msg = agreement(viewer)
check(ok, "Java GaPlanner = viewer ga_planner on cluster-pass pictures incl. GA-8b stalled ticks (commands, memory, clusterImpact): " + msg)
st = stall_ok()
check(st.get("S") and st.get("S0"), f"GA-8b: after a stalled tick (dt 0.25-0.8 s) the canister goes; on a 1/20 s tick the same picture missed the "
      f"window (the in-game \"这一轮没打出去\") {st.get('n')}")
check(st.get("B"), "GA-8b: mid-stick, a slot a stall jumped over is caught up (one a tick) before the stick's last slot")
check(st.get("L"), "GA-8b: a late first canister on a normal tick still goes round (no dump after a late entry)")
java_now, _ = run_java(ROWS)
check(java_now is not None and any(r["fireBomb"] for r in java_now) and any(r["ci"] for r in java_now)
      and any(not r["fireBomb"] and r["phase"] == "DIVE" for r in java_now),
      f"the pictures exercise the release window ({sum(r['fireBomb'] for r in java_now or [])} releases of {len(ROWS)})")


# ---------------------------------------------------------------- 3 independent ballistics
check(f"G = 9.81 / 400.0;" in bb and "NORMAL(9.81 / (115.0 * 115.0)" in bd, "Python uses the game's gravity and NORMAL drag")


def independent(java):
    worst = 0
    for r, row in zip(java, ROWS):
        if not r["ci"]:
            continue
        d = [float(x) for x in row.split()]
        # row: t, pos 1-3, vel 4-6, nose 7-9, agl, ahead, near, cruise, tpos 14-16, tvel 17-19, bombs 20, stick 21, step 22, burst 23,
        # sample 24, bombPos 25-27, bombVel 28-30, modeSince, phaseSince, passes
        sample = d[24] != 0
        if sample:
            pos, vel = d[25:28], d[28:31]
        else:
            pos, vel = (d[1], d[2] - 3, d[3]), d[4:7]
        ty = d[15]
        got = canister(*pos, *vel, ty)
        worst = max(worst, math.hypot(got[0] - r["ci"][0], got[1] - r["ci"][1]))
    return worst


worst = independent(java_now or [])
check(java_now is not None and worst < 0.05, f"clusterImpact = the game's canister + middle-bomblet flight flown independently (worst {worst:.4f} m)")


# ---------------------------------------------------------------- 4 closed loop
SIM = r"""
%s
const centre = q => [q.pts.reduce((a, x) => a + x[0], 0) / q.pts.length, q.pts.reduce((a, x) => a + x[1], 0) / q.pts.length];
const res = {};
for (const sc of ["ga_cbu_one", "ga_cbu_moving", "ga_cbu_player"]) {
  const r = GASIM.run({ scene: sc, seconds: 200 });
  const st = r.stats, passes = {};
  for (const q of st.patterns) if (q.pts.length) (passes[q.pass] ||= []).push({ c: centre(q), pts: q.pts });
  const nan = r.frames.some(f => !f.blue.every(Number.isFinite));
  res[sc] = { pass: st.bombPass, rel: st.bombAgl, open: st.openAgl, hits: st.bombletHits, minClear: st.minClear, passes, nan };
}
console.log(JSON.stringify(res));
"""


def closed_loop(viewer_text):
    js = SIM % "\n".join(block(viewer_text, b) for b in ("taov_flight_model", "tac_planner", "ga_planner", "ga_sim"))
    with tempfile.TemporaryDirectory() as tmp:
        f = Path(tmp) / "sim.js"
        f.write_text(js, encoding="utf-8")
        r = subprocess.run([NODE, str(f)], capture_output=True, text=True, encoding="utf-8")
        return json.loads(r.stdout) if r.returncode == 0 else {"error": r.stderr[-1500:]}


def loop_ok(res, verbose):
    if "error" in res:
        if verbose:
            check(False, "closed loop ran: " + res["error"])
        return False
    allok = True
    for sc, r in res.items():
        full = [p for p in r["pass"]][:-1] or r["pass"]  # the last pass may be cut by the 200 s end
        lines = []
        for k, ps in r["passes"].items():
            if len(ps) != stick:
                continue
            along = sorted(p["c"][0] for p in ps)
            steps = [b - a for a, b in zip(along, along[1:])]
            allpts = [x[0] for p in ps for x in p["pts"]]
            lines.append((along, steps, max(abs(p["c"][1]) for p in ps), max(allpts) - min(allpts)))
        conds = [
            (len(r["pass"]) >= 2 and all(n == stick for n in full), f"{sc}: {stick} canisters every full pass {r['pass']}"),
            (r["rel"] and min(r["rel"]) > 70 and max(r["rel"]) < 220, f"{sc}: released {min(r['rel'] or [0]):.0f}..{max(r['rel'] or [0]):.0f} m up (target 80 m, release below 220 m)"),
            (r["open"] and min(r["open"]) > 50 and max(r["open"]) < 85, f"{sc}: canisters open {min(r['open'] or [0]):.0f}..{max(r['open'] or [0]):.0f} m up"),
            (len(lines) >= 2, f"{sc}: {len(lines)} complete lines of {stick} patterns"),
            (all(min(s) > step * 0.6 and max(s) < step * 1.5 and abs(sum(s) / len(s) - step) < 3 for _, s, _, _ in lines),
             f"{sc}: pattern centres ~{step:.0f} m apart along the track " + str([[round(x) for x in s] for _, s, _, _ in lines])),
            (all(c < 10 for _, _, c, _ in lines), f"{sc}: one line (centres within 10 m of the track) " + str([round(c, 1) for _, _, c, _ in lines])),
            (all(a[0] < 0 < a[-1] and abs((a[0] + a[-1]) / 2) < 20 for a, _, _, _ in lines),
             f"{sc}: the target inside the line, its middle within 20 m " + str([[round(a[0]), round(a[-1])] for a, _, _, _ in lines])),
            (all(140 <= L <= 190 for _, _, _, L in lines), f"{sc}: bomblets cover a {[round(L) for *_, L in lines]} m line (user ~160 m)"),
            (r["hits"] > 0, f"{sc}: bomblets reach the target ({r['hits']})"),
            (r["minClear"] > 30 and not r["nan"], f"{sc}: never under 30 m ({r['minClear']:.0f}), no NaN"),
        ]
        for ok, what in conds:
            if verbose:
                check(ok, what)
            allok &= bool(ok)
    return allok


RES_LOOP = closed_loop(viewer)
loop_ok(RES_LOOP, True)


# ---------------------------------------------------------------- 5 wiring
ros, gp, gw, gf = rd(SRC / "ai/tac/GaRoster.java"), rd(SRC / "ai/tac/GaPilot.java"), rd(SRC / "ai/tac/GaWeapons.java"), rd(SRC / "ai/tac/GaFlight.java")
check('CBU_BLUEPRINTS = Set.of("jh17-cbu");' in ros and '"jh17-cbu"' in ros.split("DEFAULT_BLUEPRINTS = ")[1].split("\n")[0]
      and "CBU = 5;" in ros and "CBU_BLUEPRINTS.contains(k) ? CBU" in ros, "jh17-cbu flown by default with the CBU loadout (appended as 5)")
check("this.bomb = loadout == GaRoster.BOMB || loadout == GaRoster.CBU;" in gp and "this.cbu = loadout == GaRoster.CBU;" in gp
      and "p.stick = GaPlanner.CBU_STICK;" in gp and "p.stickStep = GaPlanner.CBU_STEP;" in gp
      and "p.burst = com.yourname.radaraddon.munitions.ClusterSubOps.AIRBURST_TICKS;" in gp
      and "cbu ? GaWeapons.cluster(l, ship, nose, wing) : GaWeapons.bomb(l, ship, nose, wing)" in gp and "return cbu ? GaPlanner.CBU_STICK : BOMB_ROUNDS;" in gp,
      "GaPilot: the CBU loadout flies the bomb pass with the cluster stick, opening age and canisters")
cl = gw[gw.index("static boolean cluster("):gw.index("\n\t}\n", gw.index("static boolean cluster("))]
check("KgBombRegistry.create(com.yourname.radaraddon.munitions.kg.KgBombType.CLUSTER500, sl)" in cl and 'nbt.putBoolean("ai_controlled", true);' in cl
      and "RackVsLaunch.tagBombDrop(round, sl, brain, null);" in cl and "bombOrigin(ship, nose, side)" in cl and "finishDrop" not in cl,
      "GaWeapons.cluster: one virtual KG CLUSTER500 canister from under the wing with our velocity, no rack fuse (opens on tick 30)")
check("loadout == GaRoster.BOMB || loadout == GaRoster.CBU ? BOMB" in gf and "loadout === LBOMB || loadout === LCBU ? BOMB" in viewer,
      "formation: jh17-cbu flies in the low-level bomb family (Java and viewer)")
cat = rd(SRC / "radionet/AirSupportCatalog.java")
check('List.of("jh17", "noxes-FOX2", "noxes-jdam", "rseji-AGM", "jh17-cbu", "ch53-lift")' in cat and "List.of(0, 1, 0, 2, 0, 2)" in cat and "JH-17 集束轰炸" in cat,
      "R6 radio support: jh17-cbu appended as type 4 on the ground-attack AI (menu and wheel read the catalog)")
sys.path.insert(0, str(ROOT / "tools/ai"))
import jar_ai_blueprint as jab  # noqa: E402
_, bp = jab.read_nbt((RES / "data/radaraddon/ai_schematics/default-jh17-cbu.nbt").read_bytes())
_, og = jab.read_nbt((RES / "data/radaraddon/ai_schematics/default-jh17-bomb.nbt").read_bytes())
be = bp["schematicsContent"][1]["saved_be_tags"][1]
names = [x[1]["saveloads"][1]["name"][1]["value"][1] for x in be.values() if isinstance(x[1], dict) and x[1].get("id", (0, ""))[1].endswith(":ai_schematic")]
pool = json.loads(rd(RES / "data/radaraddon/ai_vehicles/bundled.json"))
rows = [r for r in (pool if isinstance(pool, list) else []) if r.get("name") == "jh17-cbu"]
check(bp["schematicsKey"][1]["name"][1] == "jh17-cbu" and names == ["jh17-cbu"]
      and bp["schematicsContent"][1]["block_data"] == og["schematicsContent"][1]["block_data"]
      and "default-jh17-cbu.nbt" in rd(RES / "data/radaraddon/ai_schematics/index.txt") and rows and rows[0]["weight"] == 0,
      "blueprint default-jh17-cbu: jh17-bomb's hull under its own key and ai_schematic name, in the index, pool weight 0 (no natural spawn)")
check((RES / "data/radaraddon/ai_contraptions/default-jh17-cbu.nbt").read_bytes() == (RES / "data/radaraddon/ai_contraptions/default-jh17.nbt").read_bytes(),
      "jh17-cbu keeps jh17's six control flaps")
en, zh = json.loads(rd(RES / "assets/radaraddon/lang/en_us.json")), json.loads(rd(RES / "assets/radaraddon/lang/zh_cn.json"))
check(en.get("ship.default.jh17-cbu") and zh.get("ship.default.jh17-cbu") == "JH-17 集束轰炸型", "name plate: JH-17 集束轰炸型 / JH-17 cluster bomber")


# ---------------------------------------------------------------- 6 mutants
def mutant(name, kind, old, new):
    if kind == "viewer":
        assert viewer.count(old) >= 1, (name, old)
        v2 = viewer.replace(old, new, 1)
        ok_a, _ = agreement(v2)
        ok_l = loop_ok(closed_loop(v2), False)
        caught = not (ok_a and ok_l)
    else:
        assert gpl.count(old) == 1, (name, old)
        ok_a, msg = agreement(viewer, gpl.replace(old, new, 1))
        java_m, _ = run_java(ROWS, gpl.replace(old, new, 1))
        w = independent(java_m) if java_m else 1e9
        st_m = stall_ok(gpl.replace(old, new, 1))
        caught = not ok_a or w >= 0.05 or not (st_m.get("S") and st_m.get("S0") and st_m.get("B") and st_m.get("L"))
    check(caught, f"mutant caught: {name}")


mutant("viewer CBU_STEP 20 -> 30", "viewer", "CBU_STICK: 8, CBU_STEP: 20,", "CBU_STICK: 8, CBU_STEP: 30,")
mutant("viewer planner ignores the cluster (high-drag solution)", "viewer", "const imp = p.burst > 0 ? clusterImpact(p) : impact(p, BB.HIGH);",
       "const imp = impact(p, BB.HIGH);")
mutant("viewer canister opens on tick 60", "viewer", "const CBU_OPEN = 30,", "const CBU_OPEN = 60,")
mutant("viewer stick of 6 like the high-drag pass", "viewer", "const cbuOn = !!sc.cbu, stick = cbuOn ? GA.C.CBU_STICK : BOMB_STICK,",
       "const cbuOn = !!sc.cbu, stick = cbuOn ? 6 : BOMB_STICK,")
mutant("Java clusterImpact without bomblet damping", "java", "\t\t\tvx *= BOMBLET_DAMP;\n\t\t\tvz *= BOMBLET_DAMP;\n", "")
mutant("Java clusterImpact on high drag", "java", "BombBallistics.step(v, y, BombDrag.NORMAL.k0);", "BombBallistics.step(v, y, BombDrag.HIGH.k0);")
mutant("Java stick slot by the six-bomb constants", "java", "double slot = (n - p.bombs - (n - 1) / 2.0) * step;",
       "double slot = (BOMB_STICK - p.bombs - (BOMB_STICK - 1) / 2.0) * STICK_STEP;")

mutant("GA-8b Java window back to 1/20 s", "java", "double window = Math.max(2, p.vel.flat().len() * tick + 1);",
       "double window = Math.max(2, p.vel.flat().len() / 20.0 + 1);")
mutant("GA-8b Java no catch-up after a stall", "java", "boolean behind = p.bombs < n && along > slot + window && along <= (n - 1) / 2.0 * step + window;",
       "boolean behind = false;")
mutant("GA-8b Java catch-up for the first canister too", "java", "boolean behind = p.bombs < n && along > slot + window", "boolean behind = along > slot + window")
mutant("GA-8b viewer window back to 1/20 s", "viewer", "const window = Math.max(2, len(flat(p.vel)) * tick + 1);", "const window = Math.max(2, len(flat(p.vel)) / 20 + 1);")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} ga_cbu {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
