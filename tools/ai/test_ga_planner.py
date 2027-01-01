"""GA-1 ground-attack AI (user 10-25: "类似于SU25和A10的攻击方式 通场俯冲攻击 ... 两颗AGM ... 机炮扫射 ... 拉开800m的距离盘旋 然后找角度
发动新一轮攻击 并且有干扰弹"; virtual rounds; jh17 on by default).

- The production GaPlanner (Java) and the viewer's copy (tools/ai/tac_viewer.html, block ga_planner) decide the same on 700 random
  pictures: mode, direction, speed, weapons, aim points, flares and the memory they leave.
- Every mode is reached; the targeted pictures behave as specified (AGM window and one salvo per pass, dive start, rockets / gun windows,
  dive angle cap, pull-out, egress over the target with flares, 800 m orbit and turn-in at a new angle, missile beam, ground, patrol).
- Closed loop in the viewer (TAOV 0.7.21's law flies the aircraft): two AGMs one second apart on two VS hulls (or both on one), passes
  repeat from new angles after opening ~800 m, rockets and gun on players and hulls, flares, never below 80 m, no NaN.
- Wiring: jh17 in the jar and on the default list; old brains and the tactical AI stand down; PROGRAM owner; virtual weapons only.
"""
import ast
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


def constant_value(expression):
    """Read numeric Java/JS initializer arithmetic only; never execute source text."""
    def number(node):
        if isinstance(node, ast.Constant) and type(node.value) in (int, float):
            return float(node.value)
        if isinstance(node, ast.UnaryOp) and isinstance(node.op, (ast.UAdd, ast.USub)):
            return number(node.operand) * (-1 if isinstance(node.op, ast.USub) else 1)
        if isinstance(node, ast.BinOp) and isinstance(node.op, (ast.Add, ast.Sub, ast.Mult, ast.Div)):
            a, b = number(node.left), number(node.right)
            if isinstance(node.op, ast.Add): return a + b
            if isinstance(node.op, ast.Sub): return a - b
            if isinstance(node.op, ast.Mult): return a * b
            return a / b
        raise ValueError("not a numeric constant initializer: " + expression)
    return number(ast.parse(expression.strip(), mode="eval").body)


def named_constants(source, names, pattern):
    return {name: constant_value(re.search(pattern.format(name=name), source).group(1)) for name in names}


# Fixtures must describe the production drag classes. Their landing-distance requirements
# stay independent (-25..+25 m stick / reaching the target in a toss), even when k0 changes.
BOMB_DRAG = named_constants((SRC / "munition/BombDrag.java").read_text(encoding="utf-8"),
                            ("LOW", "NORMAL", "HIGH"), r"\b{name}\(([^,\n]+),")
BOMB_G = named_constants((SRC / "munition/BombBallistics.java").read_text(encoding="utf-8"),
                        ("G",), r"\b{name}\s*=\s*([^;,\n]+)")["G"]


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


MODES = ["PATROL", "APPROACH", "DIVE", "EGRESS", "ORBIT", "SEPARATE", "DEFEND_MISSILE", "FLOOR", "LOFT", "UTURN", "TOSS"]
PIC = ["t", "px", "py", "pz", "vx", "vy", "vz", "nx", "ny", "nz", "agl", "aglAhead", "cruise", "hasTarget", "tx", "ty", "tz", "tvx", "tvy", "tvz",
       "hasAgm", "ax", "ay", "az", "agm", "gun", "hasThreat", "mx", "my", "mz", "mvx", "mvy", "mvz",
       "hasNear", "nx2", "ny2", "nz2", "nvx", "nvy", "nvz", "nearGap", "aglNear", "blocked", "breakSide", "light", "heavy", "jdam", "bomb", "bombs", "nuke", "nukes", "hold"]
MEM = ["mode", "phase", "modeSince", "phaseSince", "lastAgm", "lastFlare", "lastTarget", "passHeading", "attackBearing", "orbitSide",
       "anchorSet", "anx", "any", "anz", "passes", "agmPass", "sideBreak", "diveBearing", "loftFrom", "uturnSide"]


def unitv(v):
    l = math.sqrt(sum(c * c for c in v))
    return [c / l for c in v] if l > 1e-9 else [0.0, 0.0, 1.0]


def random_case(rng):
    t = rng.uniform(0, 300)
    pos = [rng.uniform(-3000, 3000), rng.uniform(20, 900), rng.uniform(-3000, 3000)]
    nose = unitv([rng.uniform(-1, 1), rng.uniform(-0.7, 0.5), rng.uniform(-1, 1)])
    spd = rng.choice([rng.uniform(0, 30), rng.uniform(30, 90)])
    vel = [nose[k] * spd + rng.uniform(-5, 5) for k in range(3)]
    agl = rng.choice([rng.uniform(5, 120), rng.uniform(120, 900)])
    ahead = agl - rng.choice([0, rng.uniform(0, 250)])
    band = rng.choice([150, 300, 600, 900, 1300, 1600, 2500, 3500, 4500])
    d = nose if rng.random() < 0.5 else unitv([rng.uniform(-1, 1), rng.uniform(-0.6, 0.1), rng.uniform(-1, 1)])
    tpos = [pos[k] + d[k] * band * rng.uniform(0.8, 1.2) for k in range(3)]
    tpos[1] = pos[1] - agl + rng.uniform(0, 5)
    tvel = [rng.uniform(-8, 8), 0, rng.uniform(-8, 8)]
    has_a = rng.random() < 0.5
    apos = tpos if rng.random() < 0.5 else [pos[0] + rng.uniform(-4500, 4500), tpos[1], pos[2] + rng.uniform(-4500, 4500)]
    has_m = rng.random() < 0.2
    mdir = unitv([rng.uniform(-1, 1), rng.uniform(-0.3, 0.3), rng.uniform(-1, 1)])
    mdist = rng.uniform(100, 2000)
    has_n = rng.random() < 0.15
    ndir = unitv([rng.uniform(-1, 1), rng.uniform(-0.3, 0.3), rng.uniform(-1, 1)])
    nd = rng.uniform(20, 150)
    pic = [t] + pos + vel + nose + [agl, ahead, rng.choice([48.0, 60.0, 0.0]), 1 if rng.random() < 0.9 else 0] + tpos + tvel + \
          [1 if has_a else 0] + apos + [rng.choice([0, 1, 8]), 1 if rng.random() < 0.9 else 0, 1 if has_m else 0] + \
          [pos[k] + mdir[k] * mdist for k in range(3)] + [-mdir[k] * rng.uniform(150, 350) for k in range(3)] + \
          [1 if has_n else 0] + [pos[k] + ndir[k] * nd for k in range(3)] + [rng.uniform(-60, 60) for _ in range(3)] + [rng.choice([24.0, 30.0])] + \
          [agl - rng.choice([0, rng.uniform(0, 120)]), 1 if rng.random() < 0.25 else 0, rng.choice([-1, 1])] + \
          ([1, 0] if rng.random() < 0.5 else [0, rng.choice([0, 1, 4])])
    anchor = rng.random() < 0.7
    passes = rng.choice([0, 1, 2])
    phase = rng.choice([0, 1, 2, 3, 4])
    if rng.random() < 0.35:
        # diving with the nose near the target, 150-1000 m out (the AGM / rocket / gun windows and both pull-outs)
        phase = 2
        rr = rng.uniform(150, 1000)
        ang = math.radians(rng.uniform(10, 34))
        tpos = [pos[0], pos[1] - rr * math.sin(ang), pos[2] + rr * math.cos(ang)]
        agl = pos[1] - tpos[1]
        nose = unitv([rng.uniform(-0.04, 0.04), -math.sin(ang) + rng.uniform(-0.04, 0.04), math.cos(ang)])
        sp = rng.uniform(40, 80)
        pic[1 + 3:1 + 6] = [nose[k] * sp for k in range(3)]
        pic[1 + 6:1 + 9] = nose
        pic[10], pic[11] = agl, agl - rng.uniform(0, 160)
        pic[14:17] = tpos
        pic[13] = 1
        pic[25] = 1
        pic[PIC.index("aglNear")] = agl - rng.uniform(0, 70)
        if rng.random() < 0.5:
            pic[PIC.index("hasAgm")] = 1
            pic[PIC.index("ax"):PIC.index("az") + 1] = tpos
    mem = [rng.randrange(len(MODES)), phase, t - rng.uniform(0, 10), t - rng.choice([rng.uniform(0, 6), rng.uniform(0, 50)]),
           t - rng.uniform(0, 30), t - rng.uniform(0, 3), t - rng.uniform(0, 60), rng.uniform(-math.pi, math.pi), rng.uniform(-math.pi, math.pi),
           rng.choice([-1, 1]), 1 if anchor else 0] + ([pos[0] + rng.uniform(-1500, 1500), pos[1], pos[2] + rng.uniform(-1500, 1500)] if anchor else [0, 0, 0]) + \
          [passes, rng.choice([-1, passes, passes - 1]), 1 if rng.random() < 0.3 else 0, rng.uniform(-math.pi, math.pi)]
    # GA-5 JDAM toss loadout on a third of the pictures, in any phase including the pull-up and the U-turn
    jd = rng.random() < 0.33
    pic.append(1 if jd else 0)
    if jd:
        mem[1] = rng.choice([0, 1, 2, 3, 4, 8, 9, 8, 9])
    mem += [pic[2] - rng.choice([0, rng.uniform(0, 260)]), rng.choice([-1, 1])]
    # GA-6 high-drag bomb loadout on a quarter of the rest; half of those on a low level pass (the release gate: < 220 m, |vy| < 18)
    bm = not jd and rng.random() < 0.33
    pic += [1, rng.choice([0, 1, 3, 6])] if bm else [0, 0]
    if bm:
        mem[1] = rng.choice([0, 1, 2, 3, 4, 2, 3])
        if rng.random() < 0.5:
            mem[1] = 2
            agl, sp, rr = rng.uniform(50, 150), rng.uniform(60, 110), rng.uniform(100, 1200)
            hd = unitv([rng.uniform(-0.15, 0.15), 0, 1])
            pic[PIC.index("py")], pic[PIC.index("agl")], pic[PIC.index("aglAhead")], pic[PIC.index("aglNear")] = agl, agl, agl, agl
            pic[PIC.index("vx"):PIC.index("vz") + 1] = [hd[0] * sp, rng.uniform(-6, 6), hd[2] * sp]
            pic[PIC.index("nx"):PIC.index("nz") + 1] = hd
            pic[PIC.index("px")], pic[PIC.index("pz")] = 0, 0
            pic[PIC.index("tx"):PIC.index("tz") + 1] = [rng.uniform(-40, 40), 0, rr]
            pic[PIC.index("hasTarget")] = 1
    # GA-7 nuke loadout on a quarter of the rest: the run in, the over-the-shoulder loop at any flight-path angle, spent and flying out
    nk = not jd and not bm and rng.random() < 0.33
    pic += [1, rng.choice([0, 1, 1])] if nk else [0, 0]
    if nk:
        mem[1] = rng.choice([0, 1, 2, 3, 4, 9, 10, 10, 10])
        if mem[1] == 10 or rng.random() < 0.3:
            fpa, sp = math.radians(rng.uniform(-10, 170)), rng.uniform(60, 110)
            hd = rng.uniform(-math.pi, math.pi)
            h = [math.sin(hd), 0, math.cos(hd)]
            agl = rng.uniform(60, 400)
            pic[PIC.index("py")], pic[PIC.index("agl")], pic[PIC.index("aglAhead")], pic[PIC.index("aglNear")] = agl, agl, agl, agl
            pic[PIC.index("px")], pic[PIC.index("pz")] = 0, 0
            pic[PIC.index("vx"):PIC.index("vz") + 1] = [h[0] * math.cos(fpa) * sp, math.sin(fpa) * sp, h[2] * math.cos(fpa) * sp]
            pic[PIC.index("nx"):PIC.index("nz") + 1] = unitv(pic[PIC.index("vx"):PIC.index("vz") + 1])
            rr = rng.uniform(-300, 300)
            pic[PIC.index("tx"):PIC.index("tz") + 1] = [h[0] * rr + rng.uniform(-40, 40), 0, h[2] * rr + rng.uniform(-40, 40)]
            pic[PIC.index("hasTarget")] = 1
            mem[7] = hd
    # GF-1 formation hold on about one picture in seven (its own stream: the earlier fields stay as they were)
    pic.append(1 if random.Random(int(pic[0] * 1e6)).random() < 0.15 else 0)
    return pic, mem


DIVE_NOSE = unitv([0, -300, 700])
BASE = dict(t=100, px=0, py=500, pz=0, vx=0, vy=0, vz=48, nx=0, ny=0, nz=1, agl=500, aglAhead=500, cruise=48, hasTarget=1, tx=0, ty=0, tz=3000,
            tvx=0, tvy=0, tvz=0, hasAgm=1, ax=0, ay=0, az=3000, agm=8, gun=1, hasThreat=0, mx=0, my=0, mz=0, mvx=0, mvy=0, mvz=0,
            hasNear=0, nx2=0, ny2=0, nz2=0, nvx=0, nvy=0, nvz=0, nearGap=30, aglNear=500, blocked=0, breakSide=1, light=1, heavy=0, jdam=0, bomb=0, bombs=0, nuke=0, nukes=0, hold=0)
BMEM = dict(mode=0, phase=0, modeSince=-1e9, phaseSince=-1e9, lastAgm=-1e9, lastFlare=-1e9, lastTarget=-1e9, passHeading=0, attackBearing=0,
            orbitSide=1, anchorSet=1, anx=0, any=500, anz=0, passes=0, agmPass=-1, sideBreak=0, diveBearing=0, loftFrom=0, uturnSide=1)
P = MODES.index
DIVE = dict(py=300, agl=300, aglAhead=300, aglNear=300, vx=0, vy=DIVE_NOSE[1] * 55, vz=DIVE_NOSE[2] * 55, nx=0, ny=DIVE_NOSE[1], nz=DIVE_NOSE[2],
            tz=700, hasAgm=0)


def dive_at(r, **kw):
    """Diving along DIVE_NOSE with the target r m out on the nose (agl = height above it)."""
    h, z = r * -DIVE_NOSE[1], r * DIVE_NOSE[2]
    return dict(dict(DIVE, py=h, agl=h, aglAhead=h, aglNear=h, tz=z), **kw)


def area_dive(r, **kw):
    """dive_at(r) with the nose (and flight path) on the strike-area point GaPlanner.areaOffset puts the fire at r m out (t = 120 s: the
    across sweep at its centre), so the rocket launch needs no correction."""
    d = dive_at(r, t=120)
    walk = min(1, max(0, (400 - r) / 200))
    n = unitv([0, -d["py"], d["tz"] + 50 * (walk - 0.5)])
    return dict(dict(d, nx=n[0], ny=n[1], nz=n[2], vx=n[0] * 55, vy=n[1] * 55, vz=n[2] * 55), **kw)


AGM_AT = lambda r, **kw: dive_at(r, **dict(dict(hasAgm=1, ax=0, ay=0, az=r * DIVE_NOSE[2]), **kw))
def heavy_lead(own, speed, t):
    """GaPlanner.heavyLead for a still target (S-25O: our speed + 65 m/s, 9.8 m/s^2 drop, tof <= 6 s)."""
    rs = speed + 65
    s_ = min(math.dist(own, t) / rs, 6)
    aim = t
    for _ in range(2):
        aim = [t[0], t[1] + 0.5 * 9.8 * s_ * s_, t[2]]
        s_ = min(math.dist(own, aim) / rs, 6)
    return aim


def heavy_at(r, **kw):
    """Diving with the nose on the S-25O lead of a target r m out (slant, 22 degrees down), jh17-s25 loadout."""
    own, t = [0, r * math.sin(math.radians(22)), 0], [0, 0, r * math.cos(math.radians(22))]
    n = unitv([a - b for a, b in zip(heavy_lead(own, 55, t), own)])
    return dict(dict(DIVE, px=0, py=own[1], pz=0, agl=own[1], aglAhead=own[1], aglNear=own[1], tx=0, ty=0, tz=t[2], nx=n[0], ny=n[1], nz=n[2],
                     vx=n[0] * 55, vy=n[1] * 55, vz=n[2] * 55, light=0, heavy=4), **kw)


def bb_impact(pos, vel, ty, k0, ticks=600):
    """munition/BombBallistics.impact (blocks, ticks): where a bomb let go at pos (m) with vel (m/s) lands on height ty."""
    x, y, z = pos
    v = [c / 20.0 for c in vel]
    for t in range(ticks):
        ny = y + v[1]
        if ny <= ty:
            f = max(0, min(1, (ty - y) / v[1])) if abs(v[1]) > 1e-9 else 0
            return [x + v[0] * f, z + v[2] * f, t + f]
        x, y, z = x + v[0], ny, z + v[2]
        s_ = math.sqrt(sum(c * c for c in v))
        if s_ > 1e-9:
            dv = min(s_, k0 * max(.05, math.exp(-max(0, y - 63) / 2300)) * s_ * s_)
            v = [c - c / s_ * dv for c in v]
        v[1] -= BOMB_G
    return None


HIGH_K0, LOW_K0 = BOMB_DRAG["HIGH"], BOMB_DRAG["LOW"]
# a high-drag bomb let go from 80 m (77 m: GaPlanner.BOMB_DROP) level at 93 m/s (cruise 48 + BOOST_ADD 45) falls this far ahead
BOMB_THROW = bb_impact([0, 77, 0], [0, 0, 93], 0, HIGH_K0)[1]
# a low-drag JDAM let go 30 m into the toss (130 m) climbing at 45 degrees, 55 m/s, falls this far ahead
TOSS_THROW = bb_impact([0, 127, 0], [0, 55 * math.sin(math.radians(45)), 55 * math.cos(math.radians(45))], 0, LOW_K0)[1]


def bomb_at(stick_m, bombs=6, **kw):
    """Recompute the impact when varying height and vertical speed so the slot stays aligned."""
    p = dict(BM, bombs=bombs, **kw)
    throw = bb_impact([0, p["py"] - 3, 0], [0, p.get("vy", 0), p["vz"]], 0, HIGH_K0)
    p.setdefault("tz", throw[1] - stick_m)
    return p


def toss_at(fpa_deg, tz, **kw):
    """In the nuke loop: 170 m up, 100 m/s along the run in (north) at flight-path angle fpa_deg, the target tz m along the run in."""
    a = math.radians(fpa_deg)
    v = [0, 100 * math.sin(a), 100 * math.cos(a)]
    return dict(dict(NK, py=170, agl=170, aglAhead=170, aglNear=170, vx=0, vy=v[1], vz=v[2], nx=0, ny=math.sin(a), nz=math.cos(a), tz=tz), **kw)


def lands_back(fpa_deg, tz):
    """Would a low-drag bomb let go now in toss_at(fpa_deg, tz) land on or behind the target along the run in (GaPlanner's release test)?"""
    a = math.radians(fpa_deg)
    imp = bb_impact([0, 167, 0], [0, 100 * math.sin(a), 100 * math.cos(a)], 0, LOW_K0)
    return imp[1] - tz <= 0


deg = math.degrees
# GA-7 nuke over-the-shoulder toss: 100 m, 93 m/s north (the boost), one nuke
NK = dict(nuke=1, nukes=1, light=0, gun=0, hasAgm=0, agm=0, py=100, agl=100, aglAhead=100, aglNear=100, vz=93)
# GA-6 low-level high-drag bombs: 80 m, boosted, 6 a pass
BM = dict(bomb=1, bombs=6, light=0, gun=0, hasAgm=0, agm=0, py=80, agl=80, aglAhead=80, aglNear=80, vz=93)
# GA-5 JDAM toss: level at 250 m, 48 m/s north, target on the ground ahead
JD = dict(jdam=1, light=0, gun=0, hasAgm=0, agm=0, py=100, agl=100, aglAhead=100, aglNear=100)
LOFT_AT = lambda h, vy, tz, **kw: dict(dict(JD, py=h, agl=h, aglAhead=h, aglNear=h, vy=vy, vz=max(1, math.sqrt(max(0, 55 * 55 - vy * vy))), tz=tz), **kw)
TARGETED = [
    ("JDAM: run in level at 100 m (a low-level toss), no pull-up 650 m out", dict(JD, tz=650), dict(phase=P("DIVE")), lambda c: c["mode"] == "DIVE" and abs(c["dir"][1]) < 0.05
     and not (c["fireJdam"] or c["fireGun"] or c["fireRockets"] or c["fireAgm"] or c["fireBomb"] or c["boost"])),
    ("JDAM: run in from 250 m comes down to 100 m", dict(JD, py=250, agl=250, aglAhead=250, aglNear=250, tz=1200), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "DIVE" and c["dir"][1] < -0.2),
    ("JDAM: pull up 590 m out at 45 degrees (user: \"离目标还有600m时 拉起机头 大仰角\")", dict(JD, tz=590), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "LOFT" and abs(c["dir"][1] - math.sin(math.radians(45))) < 0.02 and c["mem"]["phase"] == "LOFT" and c["mem"]["loftFrom"] == 100
     and not c["fireJdam"]),
    (f"JDAM: toss solution - release once a JDAM let go now falls as far as the target ({TOSS_THROW:.0f} m from 30 m up)", LOFT_AT(130, 39, TOSS_THROW - 10),
     dict(phase=P("LOFT"), phaseSince=99, loftFrom=100), lambda c: c["fireJdam"] and c["jdamAim"] == [0, 0, TOSS_THROW - 10] and c["mem"]["phase"] == "UTURN"
     and c["mem"]["passes"] == 1),
    ("JDAM: no release while it would fall short, still climbing", LOFT_AT(130, 39, TOSS_THROW + 60), dict(phase=P("LOFT"), phaseSince=99, loftFrom=100),
     lambda c: c["mode"] == "LOFT" and not c["fireJdam"]),
    ("JDAM: release at the latest 300 m above the pull-up", LOFT_AT(402, 30, 3000), dict(phase=P("LOFT"), phaseSince=95, loftFrom=100), lambda c: c["fireJdam"]),
    ("JDAM: release when the climb dies (under 8 m/s)", LOFT_AT(300, 5, 3000), dict(phase=P("LOFT"), phaseSince=97, loftFrom=100), lambda c: c["fireJdam"]),
    ("JDAM: release after 8 s of pull-up at the latest", LOFT_AT(300, 30, 3000), dict(phase=P("LOFT"), phaseSince=91.9, loftFrom=100), lambda c: c["fireJdam"]),
    ("bomb: run in at 80 m at the boost (user: \"低空通场时直接再加速\"), no bomb while it would land short", bomb_at(-60), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "DIVE" and c["boost"] and abs(c["speed"] - 93) < 1e-9 and abs(c["dir"][1]) < 0.05 and not c["fireBomb"]
     and not (c["fireJdam"] or c["fireGun"] or c["fireRockets"] or c["fireAgm"])),
    ("bomb: the first goes when a bomb let go now lands 25 m short (6 over 50 m across the target)", bomb_at(-24), dict(phase=P("DIVE")),
     lambda c: c["fireBomb"] and c["bombAim"] == [0, 0, BOMB_THROW + 24] and c["mode"] == "DIVE"),
    ("bomb: not 27 m short", bomb_at(-27), dict(phase=P("DIVE")), lambda c: not c["fireBomb"]),
    ("bomb: second at -14 m", bomb_at(-14, bombs=5), dict(phase=P("DIVE")), lambda c: c["fireBomb"]),
    ("bomb: third at -4 m", bomb_at(-4, bombs=4), dict(phase=P("DIVE")), lambda c: c["fireBomb"]),
    ("bomb: fifth at +16 m", bomb_at(16, bombs=2), dict(phase=P("DIVE")), lambda c: c["fireBomb"]),
    ("bomb: late first release 300 m beyond target rejected", bomb_at(300), dict(phase=P("DIVE")), lambda c: not c["fireBomb"]),
    ("bomb: the fourth waits for its 10 m step (+5 m)", bomb_at(3, bombs=3), dict(phase=P("DIVE")), lambda c: not c["fireBomb"]),
    ("bomb: the fourth at +6 m", bomb_at(6, bombs=3), dict(phase=P("DIVE")), lambda c: c["fireBomb"]),
    ("bomb: the last at +26 m", bomb_at(26, bombs=1), dict(phase=P("DIVE")), lambda c: c["fireBomb"]),
    *[(f"bomb: release gate at {h} m, vy={vy}, cross={cross}",
       bomb_at(-24, py=h, agl=h, aglAhead=h, aglNear=h, vy=vy, tx=cross), dict(phase=P("DIVE")),
       lambda c, expected=ok: c["mode"] == "DIVE" and c["fireBomb"] == expected)
      for h, vy, cross, ok in [(219, 0, 0, True), (220, 0, 0, False), (150, -17.9, 0, True),
                               (150, -18, 0, False), (150, 17.9, 0, True), (150, 18, 0, False),
                               (80, 0, 25, True), (80, 0, 25.1, False)]],
    ("bomb: six gone - fly on over the target, still boosted, pass counted", bomb_at(40, bombs=0), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "EGRESS" and c["boost"] and abs(c["speed"] - 93) < 1e-9 and c["mem"]["passes"] == 1 and c["flare"] and abs(c["mem"]["passHeading"]) < 1e-9),
    ("bomb: target overflown with bombs left - egress", bomb_at(0, tz=-200, bombs=2), dict(phase=P("DIVE")), lambda c: c["mode"] == "EGRESS"),
    ("bomb: the boost holds until 1000 m out", dict(BM, tz=-999), dict(phase=P("EGRESS"), phaseSince=90), lambda c: c["mode"] == "EGRESS" and c["boost"] and c["dir"][1] > 0.1),
    ("bomb: beyond 1000 m the boost ends, orbit at cruise", dict(BM, tz=-1001), dict(phase=P("EGRESS"), phaseSince=90),
     lambda c: c["mode"] == "ORBIT" and not c["boost"] and c["speed"] <= 48 + 25 + 1e-9),
    ("bomb: approach at 250 m, no boost", dict(BM, py=250, agl=250, aglAhead=250, aglNear=250, vz=48, tz=3000), {}, lambda c: c["mode"] == "APPROACH" and not c["boost"]),
    ("bomb: missile in the run in - beam, the pass flies on", bomb_at(-200, hasThreat=1, mx=600, my=80, mz=0, mvx=-200), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "DEFEND_MISSILE" and c["mem"]["phase"] == "EGRESS" and not c["fireBomb"]),
    ("jh17 (rockets) never bombs or boosts", dive_at(380), dict(phase=P("DIVE")), lambda c: not c["fireBomb"] and not c["boost"] and c["bombAim"] is None),
    ("nuke: run in at 100 m, boosted, straight at the target, nothing fired", dict(NK, tz=1000), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "DIVE" and c["boost"] and abs(c["speed"] - 93) < 1e-9 and abs(c["dir"][1]) < 0.05 and c["dir"][2] > 0.99
     and not (c["fireNuke"] or c["fireBomb"] or c["fireJdam"] or c["fireGun"] or c["fireRockets"] or c["fireAgm"])),
    ("nuke: run in from 250 m comes down to 100 m", dict(NK, py=250, agl=250, aglAhead=250, aglNear=250, tz=1500), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "DIVE" and c["dir"][1] < -0.2),
    ("nuke: a moving target is led across the loop (aim where it will be when the bomb comes down)", dict(NK, tz=1000, tvx=5), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "DIVE" and c["dir"][0] > 0.1),
    ("nuke: over the target the loop starts (user: 过肩抛投)", dict(NK, tz=20), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "TOSS" and c["mem"]["phase"] == "TOSS" and abs(c["mem"]["passHeading"]) < 1e-9 and c["mem"]["loftFrom"] == 100
     and c["dir"][1] > 0.8 and not c["fireNuke"]),
    ("nuke: passed 150 m abeam with the target behind: the loop starts anyway", dict(NK, tx=150, tz=-10), dict(phase=P("DIVE")), lambda c: c["mode"] == "TOSS"),
    ("nuke: below the vertical no release, the pull goes on over the top", toss_at(80, -70), dict(phase=P("TOSS"), phaseSince=99, loftFrom=100),
     lambda c: c["mode"] == "TOSS" and not c["fireNuke"] and c["dir"][2] < 0 and c["dir"][1] > 0.5),
    (f"nuke: just past the vertical it would not yet land back on the target ({'back' if lands_back(90.5, -70) else 'not back'}): no release",
     toss_at(90.5, -70), dict(phase=P("TOSS"), phaseSince=99, loftFrom=100), lambda c: c["mode"] == "TOSS" and not c["fireNuke"]),
    ("nuke: 100 degrees, a bomb let go now falls back onto the target: release, then out the way we came", toss_at(100, -70),
     dict(phase=P("TOSS"), phaseSince=99, loftFrom=100),
     lambda c: c["fireNuke"] and c["nukeAim"] == [0, 0, -70] and c["mem"]["phase"] == "EGRESS" and c["mem"]["passes"] == 1
     and abs(abs(c["mem"]["passHeading"]) - math.pi) < 1e-9),
    ("nuke: 130 degrees with the target far behind: still no release", toss_at(130, -3000), dict(phase=P("TOSS"), phaseSince=99, loftFrom=100), lambda c: not c["fireNuke"]),
    ("nuke: release at the latest 135 degrees", toss_at(136, -3000), dict(phase=P("TOSS"), phaseSince=99, loftFrom=100), lambda c: c["fireNuke"]),
    ("nuke: release at the latest 8 s into the loop", toss_at(60, -3000), dict(phase=P("TOSS"), phaseSince=91.5, loftFrom=100), lambda c: c["fireNuke"]),
    ("nuke: a missile during the loop does not break it off (flares)", toss_at(60, -70, hasThreat=1, mx=300, my=170, mz=0, mvx=-300),
     dict(phase=P("TOSS"), phaseSince=99, loftFrom=100), lambda c: c["mode"] == "TOSS" and c["flare"]),
    ("nuke: a missile in the run in turns it round, the nuke kept", dict(NK, tz=900, hasThreat=1, mx=600, my=100, mz=0, mvx=-200), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "DEFEND_MISSILE" and c["mem"]["phase"] == "UTURN"),
    ("nuke gone: out the way we came, boosted, never round again (user: 撤离后消失)", dict(NK, nukes=0, vz=-93, nz=-1, tz=-500),
     dict(phase=P("ORBIT"), phaseSince=90, passHeading=math.pi),
     lambda c: c["mode"] == "EGRESS" and c["dir"][2] < -0.95 and c["boost"] and abs(c["speed"] - 93) < 1e-9 and c["mem"]["phase"] == "EGRESS"),
    ("nuke gone, no target: still flying out", dict(NK, nukes=0, hasTarget=0, vz=-93, nz=-1), dict(phase=P("EGRESS"), phaseSince=90, passHeading=math.pi),
     lambda c: c["mode"] == "EGRESS" and c["dir"][2] < -0.95),
    ("jh17 (rockets) never fires a nuke", dive_at(380), dict(phase=P("DIVE")), lambda c: not c["fireNuke"] and c["nukeAim"] is None),
    ("JDAM: U-turn keeps turning one way, diving back down (not over the target)", dict(JD, py=450, agl=450, aglAhead=450, aglNear=450, tz=450),
     dict(phase=P("UTURN"), phaseSince=99, passHeading=math.pi, uturnSide=1), lambda c: c["mode"] == "UTURN" and c["dir"][1] < -0.25 and abs(c["dir"][0]) > 0.9),
    ("JDAM: egress dives back to 250 m and runs out", dict(JD, py=450, agl=450, aglAhead=450, aglNear=450, vz=-48, nz=-1, tz=500), dict(phase=P("EGRESS"), phaseSince=99, passHeading=math.pi),
     lambda c: c["mode"] == "EGRESS" and c["dir"][1] < -0.25 and c["dir"][2] < 0),
    ("JDAM: missile in the run in turns round, never over the target", dict(JD, tz=900, hasThreat=1, mx=0, my=250, mz=2000, mvz=-300), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "DEFEND_MISSILE" and c["mem"]["phase"] == "UTURN"),
    ("jh17-s25: S-25O 390 m out on its lead (user: 400 m, 4 a pass)", heavy_at(390), dict(phase=P("DIVE")), lambda c: c["mode"] == "DIVE"
     and c["fireHeavy"] and c["heavyAim"] is not None and c["heavyAim"][1] > 30 and not c["fireRockets"]),
    ("jh17-s25: no S-25O 450 m out", heavy_at(450), dict(phase=P("DIVE")), lambda c: not c["fireHeavy"]),
    ("jh17-s25: none left this pass", heavy_at(390, heavy=0), dict(phase=P("DIVE")), lambda c: not c["fireHeavy"] and c["heavyAim"] is None),
    ("jh17-s25 carries no pod rockets", dive_at(380, light=0, heavy=4), dict(phase=P("DIVE")), lambda c: not c["fireRockets"]),
    ("jh17 (pod rockets) never fires S-25O", dive_at(380), dict(phase=P("DIVE")), lambda c: c["fireRockets"] and not c["fireHeavy"] and c["heavyAim"] is None),
    ("AGM salvo 590 m out in the dive (user: 600 m)", AGM_AT(590), dict(phase=P("DIVE")), lambda c: c["mode"] == "DIVE" and c["fireAgm"]
     and c["mem"]["agmPass"] == 0),
    ("no AGM 650 m out", AGM_AT(650), dict(phase=P("DIVE")), lambda c: not c["fireAgm"]),
    ("no AGM inside 250 m", AGM_AT(235), dict(phase=P("DIVE")), lambda c: not c["fireAgm"]),
    ("no AGM from afar any more (3 km)", {}, {}, lambda c: c["mode"] == "APPROACH" and not c["fireAgm"]),
    ("one salvo per pass", AGM_AT(500), dict(phase=P("DIVE"), agmPass=0), lambda c: not c["fireAgm"]),
    ("salvos at least 12 s apart", AGM_AT(500), dict(phase=P("DIVE"), passes=1, agmPass=0, lastAgm=95), lambda c: not c["fireAgm"]),
    ("next pass may fire again", AGM_AT(500), dict(phase=P("DIVE"), passes=1, agmPass=0), lambda c: c["fireAgm"]),
    ("AGM not off the nose", AGM_AT(500, ax=400), dict(phase=P("DIVE")), lambda c: not c["fireAgm"]),
    ("no VS hull (a player): no AGM", dive_at(500), dict(phase=P("DIVE")), lambda c: not c["fireAgm"] and c["mode"] == "DIVE"),
    ("no rounds left: no AGM", AGM_AT(500, agm=0), dict(phase=P("DIVE")), lambda c: not c["fireAgm"]),
    ("approach climbs back to 500 m", dict(agl=300, aglAhead=300, py=300), {}, lambda c: c["mode"] == "APPROACH" and c["dir"][1] > 0.15),
    ("approach comes down to 500 m", dict(agl=750, aglAhead=750, py=750), {}, lambda c: c["mode"] == "APPROACH" and c["dir"][1] < -0.1),
    ("dive starts 1.5 km out with the target ahead", dict(tz=1400, hasAgm=0), dict(phase=P("APPROACH")), lambda c: c["mode"] == "DIVE"
     and c["mem"]["phase"] == "DIVE" and c["dir"][1] < -0.2),
    ("dive: rockets and gun 380 m out on the nose (user: 400 m)", dive_at(380), dict(phase=P("DIVE")), lambda c: c["mode"] == "DIVE"
     and c["fireRockets"] and c["fireGun"] and c["gunAim"] is not None and c["rocketAim"] is not None),
    ("dive: rockets and gun still 210 m out (nose on the strike area's far end)", area_dive(210), dict(phase=P("DIVE")), lambda c: c["mode"] == "DIVE" and c["fireRockets"] and c["fireGun"]),
    ("dive: no rockets or gun 450 m out", dive_at(450), dict(phase=P("DIVE")), lambda c: c["mode"] == "DIVE" and not c["fireRockets"] and not c["fireGun"]),
    ("dive: no fire off the cone", dive_at(380, tx=120), dict(phase=P("DIVE")), lambda c: not c["fireRockets"] and not c["fireGun"]),
    ("dive no steeper than 35 deg", dict(py=900, agl=900, aglAhead=900, aglNear=900, tz=300, hasAgm=0), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "DIVE" and c["dir"][1] >= -math.sin(math.radians(35)) - 1e-9),
    ("pull out inside 200 m: egress over the target, pass counted, flares", dive_at(190), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "EGRESS" and c["mem"]["phase"] == "EGRESS" and c["mem"]["passes"] == 1 and c["flare"] and not c["mem"]["sideBreak"]
     and abs(c["mem"]["passHeading"]) < 1e-9),
    ("no pull-out 230 m out with a clear front", dive_at(230), dict(phase=P("DIVE")), lambda c: c["mode"] == "DIVE"),
    ("something in front: pull out 100 m sooner (290 m) and break to the clear side", dive_at(290, blocked=1, breakSide=-1), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "EGRESS" and c["mem"]["sideBreak"] and abs(c["mem"]["passHeading"] + math.radians(75)) < 1e-9),
    ("blocked, other side", dive_at(290, blocked=1, breakSide=1), dict(phase=P("DIVE")), lambda c: abs(c["mem"]["passHeading"] - math.radians(75)) < 1e-9),
    ("blocked but 320 m out: still diving", dive_at(320, blocked=1), dict(phase=P("DIVE")), lambda c: c["mode"] == "DIVE"),
    ("side-break egress turns away and climbs harder", dict(tz=-100, hasAgm=0), dict(phase=P("EGRESS"), phaseSince=99, passHeading=-math.radians(75), sideBreak=1),
     lambda c: c["mode"] == "EGRESS" and c["dir"][0] < -0.85 and c["dir"][1] > 0.3),
    ("in a dive the 4 s look does not end it (aglAhead 20, aglNear 120)", dive_at(380, aglAhead=20, aglNear=120), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "DIVE" and c["fireRockets"]),
    ("in a dive the 1.5 s look does (aglNear 30)", dive_at(380, aglNear=30), dict(phase=P("DIVE")), lambda c: c["mode"] == "FLOOR" and c["mem"]["phase"] == "EGRESS"),
    ("pull out when the descent would reach 40 m within 1.5 s", dict(DIVE, agl=60, aglAhead=60, aglNear=60, vy=-30), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "EGRESS" and c["mem"]["passes"] == 1),
    ("out of a dive the 4 s look still rules", dict(aglAhead=40), dict(phase=P("APPROACH")), lambda c: c["mode"] == "FLOOR"),
    ("target fell behind in the dive: egress", dict(tz=-400, hasAgm=0), dict(phase=P("DIVE")), lambda c: c["mode"] == "EGRESS"),
    ("turn-in from the orbit: the dive holds while the nose comes round", dict(px=800, pz=0, tx=0, tz=0, py=450, agl=450, aglAhead=450, vx=15, vz=-45,
     nx=0.3, ny=0, nz=-0.954, hasAgm=0), dict(phase=P("DIVE"), phaseSince=99), lambda c: c["mode"] == "DIVE" and c["mem"]["passes"] == 0),
    ("egress flies on over the target, climbing", dict(tz=-300, hasAgm=0), dict(phase=P("EGRESS"), phaseSince=99, passHeading=0),
     lambda c: c["mode"] == "EGRESS" and c["dir"][2] > 0.9 and c["dir"][1] > 0.1),
    ("egress flares every 0.7 s for 3 s", dict(tz=-300, hasAgm=0), dict(phase=P("EGRESS"), phaseSince=99, lastFlare=99.2), lambda c: c["flare"]),
    ("egress flares not after 3 s", dict(tz=-300, hasAgm=0), dict(phase=P("EGRESS"), phaseSince=96, lastFlare=90), lambda c: not c["flare"]),
    ("egress ends 800 m beyond: orbit, new attack angle 90 deg round", dict(tz=-850, hasAgm=0), dict(phase=P("EGRESS"), phaseSince=90),
     lambda c: c["mode"] == "ORBIT" and c["mem"]["phase"] == "ORBIT" and c["mem"]["orbitSide"] == -1 and abs(c["mem"]["attackBearing"] + math.pi / 2) < 1e-9),
    ("after a pass the new angle is 90 deg off the last dive, not off where the break left us", dict(tx=0, tz=0, px=-850, pz=-200, hasAgm=0),
     dict(phase=P("EGRESS"), phaseSince=90, passes=1, diveBearing=math.pi, passHeading=-math.radians(105), sideBreak=1),
     lambda c: c["mode"] == "ORBIT" and min(abs(math.remainder(c["mem"]["attackBearing"] - math.pi - s_ * math.pi / 2, 2 * math.pi)) for s_ in (1, -1)) < 1e-9),
    ("egress 600 m beyond: still egress", dict(tz=-600, hasAgm=0), dict(phase=P("EGRESS"), phaseSince=90), lambda c: c["mode"] == "EGRESS"),
    ("orbit flies round at 800 m", dict(px=800, pz=0, tx=0, tz=0, py=450, agl=450, aglAhead=450, vx=0, vz=48, hasAgm=0), dict(phase=P("ORBIT"), phaseSince=99, attackBearing=3),
     lambda c: c["mode"] == "ORBIT" and abs(c["dir"][0]) < 0.1),
    ("orbit pulls in from 1.1 km", dict(px=1100, pz=0, tx=0, tz=0, py=450, agl=450, aglAhead=450, hasAgm=0), dict(phase=P("ORBIT"), phaseSince=99, attackBearing=3),
     lambda c: c["mode"] == "ORBIT" and c["dir"][0] < -0.2),
    ("orbit turns in at the new angle", dict(px=800, pz=0, tx=0, tz=0, py=450, agl=450, aglAhead=450, hasAgm=0),
     dict(phase=P("ORBIT"), phaseSince=90, attackBearing=math.pi / 2 + 0.1), lambda c: c["mode"] == "DIVE" and c["mem"]["phase"] == "DIVE" and c["dir"][0] < -0.9),
    ("orbit at least 4 s", dict(px=800, pz=0, tx=0, tz=0, py=450, agl=450, aglAhead=450, hasAgm=0), dict(phase=P("ORBIT"), phaseSince=98, attackBearing=math.pi / 2),
     lambda c: c["mode"] == "ORBIT"),
    ("orbit at most 40 s", dict(px=800, pz=0, tx=0, tz=0, py=450, agl=450, aglAhead=450, hasAgm=0), dict(phase=P("ORBIT"), phaseSince=55, attackBearing=-1),
     lambda c: c["mode"] == "DIVE"),
    ("target 700 m behind: orbit to set up", dict(tz=-700, hasAgm=0), {}, lambda c: c["mode"] == "ORBIT" and c["mem"]["phase"] == "ORBIT"),
    ("missile 3 s out: beam + flares, dive abandoned", dict(DIVE, hasThreat=1, mx=600, my=300, mz=0, mvx=-200), dict(phase=P("DIVE")),
     lambda c: c["mode"] == "DEFEND_MISSILE" and c["flare"] and c["mem"]["phase"] == "EGRESS"),
    ("ground: pull up, the dive ends", dict(DIVE, agl=20, aglAhead=20), dict(phase=P("DIVE")), lambda c: c["mode"] == "FLOOR" and c["mem"]["phase"] == "EGRESS"),
    ("no target: patrol, the pass is dropped", dict(hasTarget=0, hasAgm=0), dict(phase=P("ORBIT")), lambda c: c["mode"] == "PATROL" and c["mem"]["phase"] == "PATROL"),
    ("parked hull 25 m ahead: separate", dict(hasNear=1, ny2=500, nz2=55, vz=20), {}, lambda c: c["mode"] == "SEPARATE"),
    # GF-1 formation hold (user 10-27 "在远距离组成编队队形后才来攻击玩家")
    *[(f"orbit: {angle} degrees after {elapsed}s -> {mode}",
       dict(py=h, agl=h, aglAhead=h, aglNear=h, tz=800, hasAgm=0),
       dict(phase=P("ORBIT"), phaseSince=100-elapsed),
       lambda c, expected=mode: c["mode"] == expected)
      for angle, elapsed, mode in [(65, 50, "DIVE"), (66, 79, "ORBIT"), (66, 80, "DIVE")]
      for h in [800 * math.tan(math.radians(angle))]],
    ("hold: the approach stops 1.2 km out and orbits, no dive", dict(tz=1199, hasAgm=0, hold=1), dict(phase=P("APPROACH")),
     lambda c: c["mode"] == "ORBIT" and c["mem"]["phase"] == "ORBIT"),
    ("hold: no dive from patrol with the target 1.2 km ahead", dict(tz=1200, hasAgm=0, hold=1), {}, lambda c: c["mode"] == "ORBIT" and c["mem"]["phase"] == "ORBIT"),
    ("hold: the orbit runs at 1.2 km (pulls out from 0.8 km)", dict(px=800, pz=0, tx=0, tz=0, py=450, agl=450, aglAhead=450, hasAgm=0, hold=1),
     dict(phase=P("ORBIT"), phaseSince=99, attackBearing=3), lambda c: c["mode"] == "ORBIT" and c["dir"][0] > 0.2),
    ("hold: no turn-in at the new angle or after 40 s", dict(px=2500, pz=0, tx=0, tz=0, py=450, agl=450, aglAhead=450, hasAgm=0, hold=1),
     dict(phase=P("ORBIT"), phaseSince=50, attackBearing=math.pi / 2), lambda c: c["mode"] == "ORBIT" and c["mem"]["phase"] == "ORBIT"),
    ("hold lifted 2.5 km out: approach first (the pass starts 1.5 km out as ever)", dict(px=2500, pz=0, tx=0, tz=0, py=450, agl=450, aglAhead=450, hasAgm=0),
     dict(phase=P("ORBIT"), phaseSince=50, attackBearing=math.pi / 2), lambda c: c["mode"] == "APPROACH" and c["mem"]["phase"] == "APPROACH" and c["dir"][0] < -0.9),
    ("hold lifted 1.7 km out (a JDAM orbit): turns straight in", dict(JD, px=1700, pz=0, tx=0, tz=0, py=250, agl=250, aglAhead=250, aglNear=250, vx=0, vz=48),
     dict(phase=P("ORBIT"), phaseSince=50, attackBearing=math.pi / 2), lambda c: c["mode"] == "DIVE" and c["mem"]["phase"] == "DIVE"),
    ("hold never touches a running dive", dive_at(380, hold=1), dict(phase=P("DIVE")), lambda c: c["mode"] == "DIVE" and c["fireRockets"]),
    ("hold: bomb loadout holds at 1.2 km too", dict(BM, py=250, agl=250, aglAhead=250, aglNear=250, vz=48, tz=1199, hold=1), dict(phase=P("APPROACH")),
     lambda c: c["mode"] == "ORBIT" and not c["boost"]),
    ("turning keeps full caps", dict(px=800, pz=0, tx=0, tz=0, py=450, agl=450, aglAhead=450, vx=0, vz=40, nx=0, nz=1, hasAgm=0),
     dict(phase=P("ORBIT"), phaseSince=90, attackBearing=math.pi / 2), lambda c: c["speed"] <= 40 / 0.75 + 1e-9),
]


def targeted():
    out = []
    for _, po, mo, _ in TARGETED:
        p = dict(BASE, **po)
        m = dict(BMEM, **mo)
        out.append(([p[k] for k in PIC], [m[k] for k in MEM]))
    return out


JAVA_HARNESS = r"""
import com.yourname.radaraddon.ai.tac.*;
import java.nio.file.*;
public class GaHarness {
 static String v(TacV a){return a==null?"null":"["+a.x+","+a.y+","+a.z+"]";}
 public static void main(String[] args) throws Exception {
  StringBuilder out=new StringBuilder("["); boolean first=true;
  for(String line:Files.readAllLines(Paths.get(args[0]))){
   if(line.isBlank())continue;
   String[] f=line.trim().split(" "); double[] d=new double[f.length]; for(int i=0;i<f.length;i++)d[i]=Double.parseDouble(f[i]);
   GaPicture p=new GaPicture(); int k=0;
   p.t=d[k++]; p.pos=new TacV(d[k++],d[k++],d[k++]); p.vel=new TacV(d[k++],d[k++],d[k++]); p.nose=new TacV(d[k++],d[k++],d[k++]);
   p.agl=d[k++]; p.aglAhead=d[k++]; p.cruise=d[k++]; p.hasTarget=d[k++]!=0; p.tpos=new TacV(d[k++],d[k++],d[k++]); p.tvel=new TacV(d[k++],d[k++],d[k++]);
   p.hasAgm=d[k++]!=0; p.apos=new TacV(d[k++],d[k++],d[k++]); p.agm=(int)d[k++]; p.gun=d[k++]!=0; p.hasThreat=d[k++]!=0;
   p.mpos=new TacV(d[k++],d[k++],d[k++]); p.mvel=new TacV(d[k++],d[k++],d[k++]);
   p.hasNear=d[k++]!=0; p.npos=new TacV(d[k++],d[k++],d[k++]); p.nvel=new TacV(d[k++],d[k++],d[k++]); p.nearGap=d[k++];
   p.aglNear=d[k++]; p.blocked=d[k++]!=0; p.breakSide=(int)d[k++]; p.light=d[k++]!=0; p.heavy=(int)d[k++]; p.jdam=d[k++]!=0; p.bomb=d[k++]!=0; p.bombs=(int)d[k++]; p.nuke=d[k++]!=0; p.nukes=(int)d[k++]; p.hold=d[k++]!=0;
   GaMemory m=new GaMemory(); m.mode=GaMode.values()[(int)d[k++]]; m.phase=GaMode.values()[(int)d[k++]]; m.modeSince=d[k++]; m.phaseSince=d[k++];
   m.lastAgm=d[k++]; m.lastFlare=d[k++]; m.lastTarget=d[k++]; m.passHeading=d[k++]; m.attackBearing=d[k++]; m.orbitSide=(int)d[k++];
   boolean an=d[k++]!=0; TacV a=new TacV(d[k++],d[k++],d[k++]); m.anchor=an?a:null; m.passes=(int)d[k++]; m.agmPass=(int)d[k++]; m.sideBreak=d[k++]!=0; m.diveBearing=d[k++];
   m.loftFrom=d[k++]; m.uturnSide=(int)d[k++];
   GaCommand c=GaPlanner.plan(p,m);
   if(!first)out.append(",\n"); first=false;
   out.append("{\"mode\":\"").append(c.mode.name()).append("\",\"dir\":").append(v(c.dir)).append(",\"speed\":").append(c.speed)
    .append(",\"fireAgm\":").append(c.fireAgm).append(",\"fireRockets\":").append(c.fireRockets).append(",\"fireGun\":").append(c.fireGun)
    .append(",\"flare\":").append(c.flare).append(",\"rocketAim\":").append(v(c.rocketAim)).append(",\"gunAim\":").append(v(c.gunAim))
    .append(",\"fireHeavy\":").append(c.fireHeavy).append(",\"heavyAim\":").append(v(c.heavyAim))
    .append(",\"fireJdam\":").append(c.fireJdam).append(",\"jdamAim\":").append(v(c.jdamAim))
    .append(",\"fireBomb\":").append(c.fireBomb).append(",\"bombAim\":").append(v(c.bombAim)).append(",\"boost\":").append(c.boost)
    .append(",\"fireNuke\":").append(c.fireNuke).append(",\"nukeAim\":").append(v(c.nukeAim))
    .append(",\"strikeAt\":").append(v(c.strikeAt)).append(",\"heavyAt\":").append(v(c.heavyAt))
    .append(",\"mem\":{\"mode\":\"").append(m.mode.name()).append("\",\"phase\":\"").append(m.phase.name()).append("\",\"modeSince\":").append(m.modeSince)
    .append(",\"phaseSince\":").append(m.phaseSince).append(",\"lastAgm\":").append(m.lastAgm).append(",\"lastFlare\":").append(m.lastFlare)
    .append(",\"lastTarget\":").append(m.lastTarget).append(",\"passHeading\":").append(m.passHeading).append(",\"attackBearing\":").append(m.attackBearing)
    .append(",\"orbitSide\":").append(m.orbitSide).append(",\"anchor\":").append(v(m.anchor)).append(",\"passes\":").append(m.passes)
    .append(",\"shotsAgm\":").append(m.shotsAgm).append(",\"agmPass\":").append(m.agmPass).append(",\"sideBreak\":").append(m.sideBreak).append(",\"diveBearing\":").append(m.diveBearing)
    .append(",\"loftFrom\":").append(m.loftFrom).append(",\"uturnSide\":").append(m.uturnSide).append("}}");
  }
  System.out.println(out.append("]"));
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
  const p = {}; p.t = d[k++]; p.pos = [d[k++], d[k++], d[k++]]; p.vel = [d[k++], d[k++], d[k++]]; p.nose = [d[k++], d[k++], d[k++]];
  p.agl = d[k++]; p.aglAhead = d[k++]; p.cruise = d[k++]; p.hasTarget = d[k++] !== 0; p.tpos = [d[k++], d[k++], d[k++]]; p.tvel = [d[k++], d[k++], d[k++]];
  p.hasAgm = d[k++] !== 0; p.apos = [d[k++], d[k++], d[k++]]; p.agm = d[k++]; p.gun = d[k++] !== 0; p.hasThreat = d[k++] !== 0;
  p.mpos = [d[k++], d[k++], d[k++]]; p.mvel = [d[k++], d[k++], d[k++]];
  p.hasNear = d[k++] !== 0; p.npos = [d[k++], d[k++], d[k++]]; p.nvel = [d[k++], d[k++], d[k++]]; p.nearGap = d[k++];
  p.aglNear = d[k++]; p.blocked = d[k++] !== 0; p.breakSide = d[k++]; p.light = d[k++] !== 0; p.heavy = d[k++]; p.jdam = d[k++] !== 0; p.bomb = d[k++] !== 0; p.bombs = d[k++]; p.nuke = d[k++] !== 0; p.nukes = d[k++]; p.hold = d[k++] !== 0;
  const m = GA.newMemory(); m.mode = MODES[d[k++]]; m.phase = MODES[d[k++]]; m.modeSince = d[k++]; m.phaseSince = d[k++];
  m.lastAgm = d[k++]; m.lastFlare = d[k++]; m.lastTarget = d[k++]; m.passHeading = d[k++]; m.attackBearing = d[k++]; m.orbitSide = d[k++];
  const an = d[k++] !== 0; const a = [d[k++], d[k++], d[k++]]; m.anchor = an ? a : null; m.passes = d[k++]; m.agmPass = d[k++]; m.sideBreak = d[k++] !== 0; m.diveBearing = d[k++];
  m.loftFrom = d[k++]; m.uturnSide = d[k++];
  const c = GA.plan(p, m);
  out.push({ mode: c.mode, dir: c.dir, speed: c.speed, fireAgm: c.fireAgm, fireRockets: c.fireRockets, fireGun: c.fireGun, flare: c.flare,
    rocketAim: c.rocketAim, gunAim: c.gunAim, fireHeavy: c.fireHeavy, heavyAim: c.heavyAim, fireJdam: c.fireJdam, jdamAim: c.jdamAim, fireBomb: c.fireBomb, bombAim: c.bombAim, boost: c.boost, fireNuke: c.fireNuke, nukeAim: c.nukeAim, strikeAt: c.strikeAt, heavyAt: c.heavyAt, mem: { mode: m.mode, phase: m.phase, modeSince: m.modeSince, phaseSince: m.phaseSince, lastAgm: m.lastAgm,
      lastFlare: m.lastFlare, lastTarget: m.lastTarget, passHeading: m.passHeading, attackBearing: m.attackBearing, orbitSide: m.orbitSide,
      anchor: m.anchor, passes: m.passes, shotsAgm: m.shotsAgm, agmPass: m.agmPass, sideBreak: m.sideBreak, diveBearing: m.diveBearing,
      loftFrom: m.loftFrom, uturnSide: m.uturnSide } });
}
console.log(JSON.stringify(out));
"""

SIM_DRIVER = r"""
const out = {};
// GA-8: the cluster-stick scenes (ga_cbu_*) are checked by test_ga_cbu.py
for (const scene of Object.keys(GASIM.SCENES).filter(k => !GASIM.SCENES[k].cbu)) for (const inc of [false, true]) {
  const r = GASIM.run({ scene, incoming: inc, seconds: 200 });
  // Only measure recovery after 15 uninterrupted seconds without another boosted pass.
  const recovered = [];
  let coast = null;
  for (const [i, frame] of r.frames.entries()) {
    if (frame.speedCmd === 100) coast = null;
    else if (i && r.frames[i-1].speedCmd === 100) coast = frame.t;
    if (coast !== null && frame.t - coast >= 15) { recovered.push(frame.bv); coast = null; }
  }
  r.stats.recovered = recovered;
  const modes = {};
  r.modes.forEach((m, i) => { const end = i + 1 < r.modes.length ? r.modes[i + 1].t : 200; modes[m.mode] = (modes[m.mode] || 0) + end - m.t; });
  const nan = r.frames.some(f => !f.blue.every(Number.isFinite) || !f.bnose.every(Number.isFinite));
  const agmT = r.events.filter(e => e.msg.startsWith("AGM →")).map(e => e.t);
  out[scene + "/" + (inc ? 1 : 0)] = { stats: r.stats, modes, nan, agmT, kinds: r.targets.map(g => g.kind) };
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


def adiff(a, b):
    return abs((a - b + 180) % 360 - 180)


def run():
    jc, jv = javac()
    node = shutil.which("node")
    viewer = VIEWER.read_text(encoding="utf-8")
    taov, tac, ga, sim = (block(viewer, n) for n in ("taov_flight_model", "tac_planner", "ga_planner", "ga_sim"))
    if jc is None or node is None or None in (taov, tac, ga, sim):
        check(False, "javac, node and the viewer blocks are available")
        return
    rng = random.Random(1025)
    cases = [random_case(rng) for _ in range(700)] + targeted()
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        data = tmp / "cases.txt"
        data.write_text("\n".join(" ".join(repr(float(x)) for x in pic + mem) for pic, mem in cases), encoding="utf-8")
        srcs = [str(SRC / "ai/tac" / f) for f in ("TacV.java", "TacMode.java", "TacPicture.java", "TacMemory.java", "TacCommand.java", "TacPlanner.java",
                                                  "GaMode.java", "GaPicture.java", "GaMemory.java", "GaCommand.java", "GaPlanner.java", "GaDropOrder.java", "GaDropRun.java")]
        srcs += [str(SRC / "radionet/AirdropCatalog.java"), str(SRC / "compat/taov/TaovFlightEnvelope.java"), str(SRC / "munition/BombBallistics.java"), str(SRC / "munition/BombDrag.java")]
        h = tmp / "GaHarness.java"
        h.write_text(JAVA_HARNESS, encoding="utf-8")
        out = tmp / "out"
        r = subprocess.run([str(jc), "-encoding", "UTF-8", "-proc:none", "-d", str(out)] + srcs + [str(h)], capture_output=True, text=True)
        check(r.returncode == 0, "the pure ground-attack core compiles alone (no Minecraft types)" + ("" if r.returncode == 0 else ": " + r.stderr[-1200:]))
        if r.returncode != 0:
            return
        env = dict(os.environ)
        env.pop("JAVA_TOOL_OPTIONS", None)
        r = subprocess.run([str(jv), "-cp", str(out), "GaHarness", str(data)], capture_output=True, text=True, env=env, encoding="utf-8")
        java = json.loads(r.stdout)
        js_file = tmp / "drive.js"
        js_file.write_text(tac + ga + JS_DRIVER % json.dumps(MODES), encoding="utf-8")
        r = subprocess.run([node, str(js_file), str(data)], capture_output=True, text=True, encoding="utf-8")
        if r.returncode != 0:
            check(False, "viewer planner runs under node: " + r.stderr[-800:])
            return
        js = json.loads(r.stdout)
        bad = [i for i, (a, b) in enumerate(zip(java, js)) if not close(a, b)]
        check(len(java) == len(js) == len(cases) and not bad,
              f"Java and the viewer decide the same on {len(cases)} pictures" + ("" if not bad else f" ({len(bad)} differ; first #{bad[0]}: {java[bad[0]]} vs {js[bad[0]]})"))
        seen = {c["mode"] for c in java}
        check(seen == set(MODES), "every mode reached: " + ", ".join(sorted(seen)) + ("" if seen == set(MODES) else "; missing " + str(set(MODES) - seen)))
        flags = [sum(1 for c in java if c[k]) for k in ("fireAgm", "fireRockets", "fireGun", "flare", "fireJdam", "fireBomb", "boost", "fireNuke")]
        check(all(f > 5 for f in flags), f"weapons decided in the random set: AGM {flags[0]}, rockets {flags[1]}, gun {flags[2]}, flares {flags[3]}, "
              f"JDAM {flags[4]}, bombs {flags[5]}, boost {flags[6]}, nuke {flags[7]}")
        finite = all(all(math.isfinite(x) for x in c["dir"]) and abs(math.sqrt(sum(x * x for x in c["dir"])) - 1) < 1e-9 and math.isfinite(c["speed"]) for c in java)
        cr = lambda i: cases[i][0][PIC.index("cruise")] if cases[i][0][PIC.index("cruise")] > 1 else 48
        speeds = all(max(25, 0.55 * cr(i)) - 1e-9 <= c["speed"] <= cr(i) + (45 if c["boost"] else 25) + 1e-9 for i, c in enumerate(java))
        lone = all((cases[i][0][PIC.index("bomb")] or cases[i][0][PIC.index("nuke")] or not c["boost"]) and (cases[i][0][PIC.index("bomb")] or not c["fireBomb"])
                   and (cases[i][0][PIC.index("nuke")] or not c["fireNuke"]) for i, c in enumerate(java))
        check(finite and speeds and lone, "always a finite unit direction and a speed inside [max(25, cruise x 0.55), cruise + 25] (+45 only on a bomb / nuke boost); "
              "only the bomb loadout bombs, only the nuke loadout nukes, only those two boost")
        base = len(cases) - len(TARGETED)
        for k, (name, _, _, want) in enumerate(TARGETED):
            check(bool(want(java[base + k])), f"targeted: {name} ({java[base + k]['mode']})")
        # closed loop
        sim_file = tmp / "sim.js"
        sim_file.write_text(taov + "\n" + tac + "\n" + ga + "\n" + sim + "\n" + SIM_DRIVER, encoding="utf-8")
        r = subprocess.run([node, str(sim_file)], capture_output=True, text=True, encoding="utf-8")
        if r.returncode != 0:
            check(False, "closed-loop sim runs: " + r.stderr[-800:])
            return
        res = json.loads(r.stdout)
        worst = min(v["stats"]["minClear"] for v in res.values())
        check(worst > 30 and not any(v["nan"] for v in res.values()), f"{len(res)} closed-loop runs of 200 s: never closer than {worst:.0f} m to the ground / a block, no NaN")
        two = res["ga_two/0"]
        locks, ts = two["stats"]["agmLocks"], two["agmT"]
        check(len(locks) >= 2 and locks[0] != locks[1] and abs(ts[1] - ts[0] - 1.0) < 1e-6,
              f"two VS hulls: AGM salvo at {two['stats']['firstAgm']:.1f} s, locks {locks[:2]}, second round {ts[1] - ts[0]:.2f} s later")
        salvo = [r_ for v in res.values() for r_ in v["stats"]["salvoR"]]
        check(salvo and max(salvo) <= 605 and min(salvo) >= 245, f"AGM only from 600 m in: {len(salvo)} salvos at {min(salvo):.0f}-{max(salvo):.0f} m")
        fire = max(v["stats"]["fireMaxR"] for v in res.values())
        check(0 < fire <= 405, f"rockets and gun only from 400 m in (first fire at most {fire:.0f} m)")
        pulls = [p_ for k, v in res.items() if not k.startswith(("ga_tower", "ga_ridge", "ga_jdam", "ga_bomb", "ga_nuke")) and k.endswith("/0") for p_ in v["stats"]["pulls"]]
        clean = [p_ for p_ in pulls if not p_["side"]]
        check(clean and all(150 <= p_["r"] <= 206 for p_ in clean) and sorted(p_["fire"] for p_ in clean)[len(clean) // 2] >= 2.0,
              f"clear front: pulls out {min(p_['r'] for p_ in clean):.0f}-{max(p_['r'] for p_ in clean):.0f} m from the target (200 m), "
              f"fires {sorted(p_['fire'] for p_ in clean)[len(clean) // 2]:.1f} s a pass (median)")
        for sc in ("ga_tower", "ga_ridge"):
            bl = [p_ for p_ in res[sc + "/0"]["stats"]["pulls"] if p_["side"]]
            check(bl and all(250 <= p_["r"] <= 302 and (p_["turn"] is None or p_["turn"] >= 45) for p_ in bl)
                  and res[sc + "/0"]["stats"]["minClear"] > 20,
                  f"{sc}: blocked passes pull out at {', '.join(str(round(p_['r'])) for p_ in bl)} m (300) and break "
                  f"{', '.join(str(round(p_['turn'] or 0)) for p_ in bl)} deg aside, never within 20 m of the block")
        one = res["ga_one/0"]["stats"]["agmLocks"]
        check(len(one) >= 2 and one[0] == one[1] == 0, f"one VS hull: both rounds on it ({one[:2]})")
        pl = res["ga_player/0"]["stats"]
        check(pl["agm"] == 0 and pl["rockets"] > 20 and pl["gunTime"] > 5 and pl["rocketHits"] > 0,
              f"player on the ground: no AGM, {pl['rockets']} rockets ({pl['rocketHits']} hits), guns {pl['gunTime']:.0f} s")
        mx = res["ga_mixed/0"]["stats"]
        check(mx["agm"] >= 2 and all(i == res["ga_mixed/0"]["kinds"].index("ship") for i in mx["agmLocks"]) and mx["rockets"] > 20,
              f"diving at a player with a VS vehicle beside him: AGMs only at the vehicle ({mx['agm']}), rockets {mx['rockets']}")
        reps = []
        for k, v in res.items():
            if k.startswith(("ga_jdam", "ga_bomb", "ga_nuke")):
                continue
            st = v["stats"]
            b = st["diveBearings"]
            reps.append((k, st["passes"], st["maxOut"], min((adiff(b[i], b[i + 1]) for i in range(len(b) - 1)), default=0), st["flares"]))
        check(all(p >= 2 and 760 <= o <= 1000 and dmin >= 45 and fl >= p for _, p, o, dmin, fl in reps),
              "every run: repeated passes, opens to ~800 m, each new pass from a new angle, flares on every egress: "
              + "; ".join(f"{k} {p} passes, {o:.0f} m, >= {dmin:.0f} deg, {fl} flares" for k, p, o, dmin, fl in reps))
        for sc in ("ga_heavy_one", "ga_heavy_player"):
            st = res[sc + "/0"]["stats"]
            check(st["heavyPass"] and all(n_ == 4 for n_ in st["heavyPass"]) and 0 < st["heavyMaxR"] <= 401 and st["rockets"] == 0
                  and len(st["impacts"]) == st["heavy"],
                  f"{sc}: {st['heavyPass']} S-25O a pass from {st['heavyMaxR']:.0f} m in ({st['heavyHits']}/{st['heavy']} within the hit radius), no pod rockets")
        # strike area (user 10-25 "把打击点改成打击面（长方形）", "长度不超过50m"): rounds land over a <= 50 m x 20 m rectangle round the
        # target, long side along the run in, not on one point; MARGIN = a round's blast / the sim's one-tick ground step
        MARGIN = 7
        for sc, what, spread in (("ga_player", "rockets", 30), ("ga_one", "rockets", 30), ("ga_heavy_player", "S-25O", 25), ("ga_heavy_one", "S-25O", 25)):
            im = res[sc + "/0"]["stats"]["impacts"]
            al, ac = [i[0] for i in im], [i[1] for i in im]
            inside = sum(1 for x, y, *_ in im if abs(x) <= 25 + MARGIN and abs(y) <= 10 + MARGIN)
            check(len(im) >= 12 and inside >= 0.9 * len(im) and max(al) - min(al) >= spread and max(ac) - min(ac) >= 10,
                  f"{sc}: {len(im)} {what} land over the strike area, {inside} inside 50 x 20 m (+{MARGIN}), "
                  f"along {min(al):.0f}..{max(al):.0f} m, across {min(ac):.0f}..{max(ac):.0f} m")
        # GA-5 JDAM toss (user 10-25)
        for sc in ("ga_jdam_one", "ga_jdam_two", "ga_jdam_moving", "ga_jdam_player"):
            st = res[sc + "/0"]["stats"]
            full = len(st["releaseClimb"])
            check(full >= 3 and st["jdam"] == full and all(560 <= r_ <= 601 for r_ in st["loftR"]) and all(20 <= c_ <= 305 for c_ in st["releaseClimb"])
                  and all(p_ >= 40 for p_ in st["releasePitch"]) and st["rockets"] == 0 and st["gunTime"] == 0 and st["agm"] == 0,
                  f"{sc}: {full} tosses, pull-up {', '.join(str(round(x)) for x in st['loftR'])} m out (600), toss release {', '.join(str(round(x)) for x in st['releaseClimb'])} m "
                  f"higher at {', '.join(str(round(x)) for x in st['releasePitch'])} deg nose up, {st['jdam']} JDAMs (one a toss, user \"只需要投下一颗就够了\"), nothing else fired")
            check(st["passMin"] and min(st["passMin"]) >= 200 and all(b_ <= 15 for b_ in st["backDown"]) and st["minClear"] > 30,
                  f"{sc}: never over the target (closest {min(st['passMin']):.0f} m after a release), back near 250 m in {', '.join(str(round(b_)) for b_ in st['backDown'])} s")
        hit = {sc: res[sc + "/0"]["stats"] for sc in ("ga_jdam_one", "ga_jdam_player", "ga_jdam_moving", "ga_jdam_two")}
        landed = {sc: s_["jdamHits"] + len(s_["jdamMiss"]) for sc, s_ in hit.items()}
        # BombAero physics (fins turn the velocity, no energy added): still targets at least half; moving ones reported as they come
        check(all(hit[sc]["jdamHits"] >= 0.5 * landed[sc] and landed[sc] >= 2 for sc in ("ga_jdam_one", "ga_jdam_player")) and all(landed[sc] >= 2 for sc in hit),
              "JDAM hits on BombAero's real flight (GPS point led by time to target, tracked 3 s): "
              + ", ".join(f"{sc} {hit[sc]['jdamHits']}/{landed[sc]}" for sc in hit)
              + "; misses " + ", ".join(f"{sc} " + "/".join(str(round(x)) for x in hit[sc]["jdamMiss"]) + " m" for sc in hit if hit[sc]["jdamMiss"]))
        # GA-6 low-level high-drag bombs (user 10-25 "低空通场飞跃目标 投下两侧机翼下方的高阻炸弹 一共6颗", "低通通场时直接再加速 播放音爆效果 直至拉开了距离后结束")
        for sc in ("ga_bomb_one", "ga_bomb_player", "ga_bomb_two"):
            st = res[sc + "/0"]["stats"]
            im = st["bombImpacts"]
            al = [i[0] for i in im]
            check(len(st["bombPass"]) >= 2 and all(n_ == 6 for n_ in st["bombPass"]) and st["bombs"] == 6 * len(st["bombPass"])
                  and all(55 <= a_ < 220 for a_ in st["bombAgl"]) and st["rockets"] == 0 and st["gunTime"] == 0 and st["agm"] == 0 and st["jdam"] == 0,
                  f"{sc}: {st['bombPass']} bombs a pass (6), released {min(st['bombAgl']):.0f}-{max(st['bombAgl']):.0f} m up (80), nothing else fired")
            check(st["booms"] - 1 <= len(st["bombPass"]) <= st["booms"] and st["boostMax"] > 55 + 30 and st["recovered"] and all(v_ < 55 + 10 for v_ in st["recovered"])
                  and st["selfMin"] >= 60 and st["minClear"] > 30,
                  f"{sc}: one sonic boom a pass ({st['booms']} booms, {len(st['bombPass'])} passes done), boost to {st['boostMax']:.0f} m/s, back to {', '.join(str(round(v_)) for v_ in st['recovered'])} m/s once clear, "
                  f"own bombs burst {st['selfMin']:.0f} m from us at the closest")
            check(len(im) == st["bombs"] and max(al) - min(al) >= 30 and min(al) <= 15 and max(al) >= -15,
                  f"{sc}: the stick runs {min(al):.0f}..{max(al):.0f} m along the track (target at 0), across {min(i[1] for i in im):.0f}..{max(i[1] for i in im):.0f} m")
        bh = {sc: res[sc + "/0"]["stats"] for sc in ("ga_bomb_one", "ga_bomb_player", "ga_bomb_two")}
        check(all(bh[sc]["bombHits"] >= len(bh[sc]["bombPass"]) for sc in ("ga_bomb_one", "ga_bomb_player")),
              "high-drag bomb hits (within 8 m): " + ", ".join(f"{sc} {bh[sc]['bombHits']}/{bh[sc]['bombs']}" for sc in bh) + " (still targets: at least one a pass)")
        # GA-7 nuke over-the-shoulder toss (user 10-25 "做JH17的核炸弹抛投", "JH17核弹只有一发", 过肩抛投, "撤离后消失")
        for sc in ("ga_nuke_one", "ga_nuke_moving", "ga_nuke_node"):
            for inc in (0, 1):
                st = res[f"{sc}/{inc}"]["stats"]
                ok = (st["nukes"] == 1 and len(st["nukeFpa"]) == 1 and 90 <= st["nukeFpa"][0] <= 135 and st["nukePullR"] and st["nukePullR"][0] <= 200
                      and st["nukeMiss"] and st["nukeMiss"][0] <= 60 and st["nukeStandoff"][0] >= 1000 and st["goneT"] is not None
                      and (st["goneD"] or 0) >= 3000 and st["minClear"] > 30 and st["booms"] == 0
                      and st["rockets"] == 0 and st["gunTime"] == 0 and st["agm"] == 0 and st["jdam"] == 0 and st["bombs"] == 0)
                check(ok, f"{sc}{' (missile)' if inc else ''}: loop {st['nukePullR'][0]:.0f} m from the target, one nuke at "
                          f"{st['nukeFpa'][0]:.0f} deg ({st['nukeAgl'][0]:.0f} m up), {st['nukeTof'][0]:.1f} s fall, lands {st['nukeMiss'][0]:.0f} m off, "
                          f"we are {st['nukeStandoff'][0]:.0f} m out at the blast (kill +-100, fire +-200), removed at {st['goneT']:.0f} s "
                          f"{st['goneD']:.0f} m clear; nothing else fired, no sonic boom" if st["nukes"] and st["nukeMiss"] and st["goneT"] and st["goneD"] else f"{sc}/{inc}: {st}")
        lt = res["ga_one/0"]["stats"]
        check(lt["heavy"] == 0 and lt["rockets"] > 20, "jh17 keeps its pod rockets and fires no S-25O")
        inc = [res[k] for k in res if k.endswith("/1")]
        check(all("DEFEND_MISSILE" in v["modes"] and v["stats"]["flares"] >= 1 for v in inc) and sum(v["stats"]["defeated"] for v in inc) >= len(inc) // 2,
              f"incoming missile: beams and flares in all {len(inc)} runs, decoyed in {sum(v['stats']['defeated'] for v in inc)}")
        close_ = res["ga_close/0"]["modes"]
        check(list(close_)[0] == "ORBIT" if close_ else False, "target behind at 700 m: orbits out to set up before the first dive")
        # the viewer glue matches GaPilot's
        gp = (SRC / "ai/tac/GaPilot.java").read_text(encoding="utf-8")
        m = re.search(r"AGM_ROUNDS = (\d+), SALVO_GAP = (\d+), ROCKET_EVERY = (\d+)", gp)
        c = re.search(r"SECOND_MAX = (\d+), CRUISE = (\d+), BLOCK_RANGE = (\d+);", gp)
        gs_ = (SRC / "ai/tac/GaSense.java").read_text(encoding="utf-8")
        g = re.search(r"CORRIDOR = (\d+), CORRIDOR_STEP = (\d+), CORRIDOR_RISE = (\d+), LOS_STEP = (\d+), LOS_SHORT = (\d+), BREAK_LOOK = (\d+);", gs_)
        check(m and c and g and f"AGM_ROUNDS = {m.group(1)}, SALVO_GAP = {m.group(2)}, ROCKET_EVERY = {m.group(3)}, CRUISE = {c.group(2)}, "
              f"BLOCK_RANGE = {c.group(3)}, SECOND_CONE = 60 * Math.PI / 180, SECOND_MAX = {c.group(1)};" in sim
              and f"CORRIDOR = {g.group(1)}, CORRIDOR_STEP = {g.group(2)}, CORRIDOR_RISE = {g.group(3)}, LOS_STEP = {g.group(4)}, LOS_SHORT = {g.group(5)}, "
              f"BREAK_LOOK = {g.group(6)};" in sim and m.group(2) == "20",
              "viewer glue: same magazine, 20-tick (1 s) salvo, rocket cadence, cruise, second-lock reach and obstruction sensing as GaPilot / GaSense")
        hv = re.search(r"HEAVY_ROUNDS = (\d+), HEAVY_GAP = (\d+);", gp)
        phys = (SRC / "fleet/S25OPhysics.java").read_text(encoding="utf-8")
        fields = {"MUZZLE_SPEED": "MUZZLE", "MAX_SPEED": "MAX", "THRUST": "THRUST", "GRAVITY": "G", "DRAG": "DRAG", "BURN_TICKS": "BURN", "ARM_TICKS": "ARM"}
        ph = named_constants(phys, fields, r"\b{name}\s*=\s*([^;,\n]+)")
        s25_js = re.search(r"const S25 = \{([^}]+)\}", sim).group(1)
        js_ph = named_constants(s25_js, fields.values(), r"\b{name}:\s*([^,]+)")
        ballistics = (SRC / "ai/tac/GaBallistics.java").read_text(encoding="utf-8")
        aim_fields = {"S25_FUZE": "FUZE", **{k: k for k in ("LAUNCH_STEP", "MAX_TICKS", "NEWTON", "LEAD_PASSES", "PROBE", "CLOSE")}}
        aim_ph = named_constants(ballistics, aim_fields, r"\b{name}\s*=\s*([^;,\n]+)")
        aim_js = re.search(r"const S25_AIM = \{([^}]+)\}", sim).group(1)
        js_aim = named_constants(aim_js, aim_fields.values(), r"\b{name}:\s*([^,]+)")
        check(hv and hv.group(1) == "4" and f"HEAVY_ROUNDS = {hv.group(1)}, HEAVY_GAP = {hv.group(2)};" in sim
              and all(math.isclose(ph[k], js_ph[v], rel_tol=1e-12, abs_tol=1e-15) for k, v in fields.items())
              and all(math.isclose(aim_ph[k], js_aim[v], rel_tol=1e-12, abs_tol=1e-15) for k, v in aim_fields.items()),
              "viewer: four S-25O a pass at GaPilot's spacing, S25OPhysics flight and GaBallistics aiming constants")


run()

# --- wiring (static)
gp = (SRC / "ai/tac/GaPilot.java").read_text(encoding="utf-8")
check("CRUISE = 55," in gp and "final double cruise = CRUISE;" in gp and "p.cruise = drop != null && drop.heavyCargo ? GaDropRun.CARGO_CRUISE : cruise;" in gp and "nativeCruise" not in gp,
      "cruise forced to 55 m/s (user 10-25 \"强行给他数值为55m/s\"), not the hull's own idealSpeed")
check("TaovAirFlightBridge.tickTakeover(l, ship, TaovPilotOwner.PROGRAM," in gp and "TaovAirFlightBridge.release(l, ship, TaovPilotOwner.PROGRAM)" in gp
      and "AiFarKeep.touch(l, ship, shipId, TacSense.brainPos(ship))" in gp, "steers and releases as PROGRAM (S0) and keeps the flight ticket")
check("salvoAt = now + SALVO_GAP;" in gp and "fireAgm(l, ship, GaSense.now(l, salvoSecond, own))" in gp and "!g.same(agmT)" in gp
      and "GaTarget second = agmT;" in gp, "AGM salvo: second round 1 s later at the next VS hull in range, else the same hull")
gw = (SRC / "ai/tac/GaWeapons.java").read_text(encoding="utf-8")
check("new MissiletansheEntity(" in gw and "MissileGuidanceSystem.register(missile, tgtId);" in gw and "new RocketstanshewuEntity(" in gw
      and not any(x in gw for x in ("DsFireGate", "tryAirRack", "RocketpodOps.fire(", "fireAssembled", "CountermeasureLauncherOps", "DsMountedGuns")),
      "virtual weapons only: AGM and pod rockets spawned, never racks, pods or dispensers")
heli = (SRC / "ai/AiHeliAgmLegacy.java").read_text(encoding="utf-8")
same = all(x in gw and x in heli for x in ('nbt.putBoolean("radaraddon_gps_only", true);', "nbt.putFloat(TaovHeBlast.NBT_AI_HE, TaovHeBlast.AGM1_POWER);",
                                           "McreatorArrow.of(", "20, 5)", "2.8f, 0.0f", "DsLaunchContext.begin(tgtId, false);", "PendingPgBind.onSpawned(missile);"))
check(same and "launchOne" not in heli, "the helicopters' virtual AGM (same entity, tags, power, guidance), AiHeliAgmLegacy itself untouched")
gs = (SRC / "ai/tac/GaSense.java").read_text(encoding="utf-8")
check("AiMissileTargeting.stillLegalBvr(l, brain, sid, oid, MIN_RANGE, SCAN)" in gs and "AiMissileTargeting.stillLegalBvrPlayer(l, brain, sid, pl, MIN_RANGE, SCAN)" in gs
      and "isCreative" not in gs and "GROUND_AGL = 25" in gs, "targets: hostile VS hulls on the ground / sea and players on foot, creative players included")
ros = (SRC / "ai/tac/GaRoster.java").read_text(encoding="utf-8")
check('DEFAULT_BLUEPRINTS = List.of("jh17", ' in ros and "new HashSet<>(DEFAULT_BLUEPRINTS)" in ros, "jh17 is flown by the ground-attack AI by default")
res = ROOT / "src/main/resources/data/radaraddon"
idx = (res / "ai_schematics/index.txt").read_text(encoding="utf-8").split()
pool = json.loads((res / "ai_vehicles/bundled.json").read_text(encoding="utf-8"))
rows = [r for r in (pool if isinstance(pool, list) else pool.get("values", pool.get("vehicles", []))) if "jh17" in json.dumps(r)]
check("default-jh17.nbt" in idx and (res / "ai_schematics/default-jh17.nbt").exists() and rows and all('"weight": 0' in json.dumps(r) for r in rows),
      "default-jh17.nbt ships in the jar (index + pool row, weight 0: no natural spawns)")
tr = (SRC / "ai/tac/TacRoster.java").read_text(encoding="utf-8")
td = (SRC / "ai/tac/TacDriver.java").read_text(encoding="utf-8")
gd = (SRC / "ai/tac/GaDriver.java").read_text(encoding="utf-8")
check("return ACTIVE.contains(shipId) || GaRoster.flies(shipId) || HeliRoster.flies(shipId);" in tr and 'if (GaRoster.flies(sid)) return "对地攻击 AI 在飞";' in td
      and 'if (TacRoster.tacActive(sid)) return "战术 AI 在飞";' in gd and "return TacDriver.eligible(l, ship, sid);" in gd,
      "old brains stand down for ground-attack hulls; one new AI per hull; same eligibility (campaign, raid, pool, ai_flight)")
check("GaRoster.reset();" in gd and "ServerStoppingEvent" in gd, "back to the default list on server stop")
cmd = (SRC / "ai/tac/GaCommands.java").read_text(encoding="utf-8")
check(all(s in cmd for s in ('Commands.literal("strike")', 'Commands.literal("on")', 'Commands.literal("off")', 'Commands.literal("near")',
                             'Commands.literal("blueprint")', 'Commands.literal("show")', "hasPermission(2)")), "/radar_ai strike on|off|near|blueprint|show (OP)")
# GA-2 (user 10-25): continuous strafe, rockets not setting each other off, control surfaces
nose = (SRC / "ai/AiNoseGun.java").read_text(encoding="utf-8")
check("gun.continuous(true);" in gp and "if (!continuous) {\n\t\t\tburstLeft--;" in nose and nose.count("if (!continuous) acc = 0.0f;") == 3
      and "continuous(true)" not in (SRC / "ai/tac/TacPilot.java").read_text(encoding="utf-8")
      and "continuous(" not in (SRC / "ai/FighterAirPilot.java").read_text(encoding="utf-8"),
      "continuous strafe: no 3 s burst / 5 s cool-down for the ground-attack gun only (\"做成连续的扫射\")")
check("LIGHT_MOTOR_CAP + (float) BreadMissileVsSafety.launchSpeedStackBpt(r)" in gw
      and gw.index("stampShipVelocityBeforeSpawn(r, sl, brain, false)") < gw.index("LIGHT_MOTOR_CAP + (float) BreadMissileVsSafety.launchSpeedStackBpt(r)"),
      "ground-attack rockets: top speed adds ours after the launch stamp (stream ~14 m apart, not ~6 m); salvo exclusion is the general rule (test_munition_same_launcher)")
_, flaps = __import__("jar_ai_blueprint").read_nbt((res / "ai_contraptions/default-jh17.nbt").read_bytes()) if (res / "ai_contraptions/default-jh17.nbt").exists() else (None, None)
_, jbp = __import__("jar_ai_blueprint").read_nbt((res / "ai_schematics/default-jh17.nbt").read_bytes())
ok = False
if flaps:
    import struct as _st
    import rotate_ai_blueprint as _rb
    cc = jbp["schematicsContent"][1]
    ctrls = {_rb.unpack(e[1]["pos"][1]) for k_, e in cc["block_data"][1].items() if k_ != "size"
             and cc["offset_palette"][1][str(e[1]["paletteId"][1])][1]["Name"][1] == "vscontrolcraft:compact_flap"}
    rows = flaps["entities"][1][1]
    ok = len(rows) == 6
    for row in rows:
        xyz = [math.floor(_st.unpack(">d", row[k_][1])[0]) for k_ in "xyz"]
        cr = row["entity"][1]["ControllerRelative"][1]
        ok = ok and (xyz[0] + cr["X"][1], xyz[1] + cr["Y"][1], xyz[2] + cr["Z"][1]) in ctrls and row["entity"][1]["id"][1] == "vscontrolcraft:flap_contraption"
check(ok, "jh17's six ControlCraft flaps (from JF-17_Block2.vschem) each sit on a compact_flap of its blueprint (\"没有兼容控制学的部分结构\")")
# GA-3 jh17-s25
check('DEFAULT_BLUEPRINTS = List.of("jh17", "jh17-s25", ' in ros and 'HEAVY_BLUEPRINTS = Set.of("jh17-s25");' in ros
      and "new GaPilot(sid, GaRoster.loadout(AiInfoName.of(ship)))" in gd and gd.count("GaRoster.loadout(") == 2
      and "HEAVY_BLUEPRINTS.contains(k) ? S25 : JDAM_BLUEPRINTS.contains(k) ? JDAM : BOMB_BLUEPRINTS.contains(k) ? BOMB" in ros,
      "jh17-s25 flown by default with the S-25O loadout (by its live blueprint name)")
check("FleetLaunch.create(sl, FleetRound.S25O)" in gw and "FleetLaunch.spawn(sl, round, brain," in gw
      and "if (memory.phase == GaMode.DIVE && lastPhase != GaMode.DIVE) { // a new pass: four S-25O, six bombs\n\t\t\theavyLeft = HEAVY_ROUNDS;" in gp
      and "p.light = !heavy && !jdam && !bomb && !nuke;" in gp,
      "S-25O: the fleet's own round and launch (launch-ship stamp, inertia, fuze), four reloaded each pass, pod rockets off")
_, s25 = __import__("jar_ai_blueprint").read_nbt((res / "ai_schematics/default-jh17-s25.nbt").read_bytes())
be = s25["schematicsContent"][1]["saved_be_tags"][1]
names = [x[1]["saveloads"][1]["name"][1]["value"][1] for x in be.values() if isinstance(x[1], dict) and x[1].get("id", (0, ""))[1].endswith(":ai_schematic")]
check(s25["schematicsKey"][1]["name"][1] == "jh17-s25" and names == ["jh17-s25"] and "default-jh17-s25.nbt" in idx
      and (res / "ai_contraptions/default-jh17-s25.nbt").read_bytes() == (res / "ai_contraptions/default-jh17.nbt").read_bytes(),
      "jh17-s25 in the jar: jh17's hull under its own key (ai_schematic name too) with the same six flaps")
gpl = (SRC / "ai/tac/GaPlanner.java").read_text(encoding="utf-8")
tpl = (SRC / "ai/tac/TacPlanner.java").read_text(encoding="utf-8")
check(re.search(r"FLOOR_LOOK = (\d+)", gpl).group(1) == re.search(r"FLOOR_LOOK = (\d+)", tpl).group(1),
      "the dive's ground look-ahead is the span TacSense.own fills aglAhead over (TacPlanner.FLOOR_LOOK)")
core = "".join((SRC / "ai/tac" / f).read_text(encoding="utf-8") for f in ("GaPlanner.java", "GaPicture.java", "GaMemory.java", "GaCommand.java", "GaMode.java"))
check("net.minecraft" not in core and "Random" not in core, "the decision core has no Minecraft types and no randomness")
viewer_txt = VIEWER.read_text(encoding="utf-8")
am = re.search(r"AREA_LEN = (\d+), AREA_WID = (\d+), AREA_FROM = (\d+), SWEEP_PERIOD = ([\d.]+), HEAVY_SPREAD = (\d+);", core)
check(am and int(am.group(1)) <= 50 and int(am.group(2)) <= int(am.group(1)) and am.group(3) == "400"
      and f"AREA_LEN: {am.group(1)}, AREA_WID: {am.group(2)}, AREA_FROM: {am.group(3)}, SWEEP_PERIOD: {am.group(4)}, HEAVY_SPREAD: {am.group(5)}," in viewer_txt
      and core.count("areaOffset(relH, ") == 2 and ".add(off)), gAim = TacPlanner.gunLead(p.pos, p.tpos, p.tvel).add(off);" in core,
      "strike area at most 50 m long (user 10-25 \"长度不超过50m\"), opened where the rockets and gun do, rockets / gun / S-25O all on it, viewer the same")
check("ROCKET_MUZZLE = 68;" in core and "LIGHT_SPEED = 3.4F" in (SRC / "bread/cannon/RocketpodOps.java").read_text(encoding="utf-8")
      and "rocketLaunch(p.pos, p.vel, rocketLead(" in core,
      "rocket launch direction allows for our velocity added at launch (the pod's own 3.4 b/t), so rounds land where aimed, not long")

# GA-5 JDAM toss wiring
check('JDAM_BLUEPRINTS = Set.of("jh17-jdam", "noxes-jdam");' in ros and '"jh17-jdam", "noxes-jdam"' in ros.split("DEFAULT_BLUEPRINTS = ")[1].split("\n")[0]
      and 'this.jdam = loadout == GaRoster.JDAM;' in gp, "jh17-jdam and noxes-jdam flown by default with the JDAM loadout (by their live blueprint names)")
check("new Jdam2TansheEntity(" in gw and "TaovHeBlast.JDAM2_POWER" in gw and "AirbornePgBoard.applyGps(bomb, aim)" in gw and 'nbt.putBoolean("radaraddon_gps_only", true);' in gw
      and "RackVsLaunch.tagBombDrop(bomb, sl, brain, null);" in gw and "PendingPgBind.onSpawned(bomb);" in gw,
      "JDAM: the AI's virtual Jdam2 (power, GPS coordinate mode, gps-only, flight budget), dropped from under the hull with our velocity (the toss)")
check("JDAM_TRACK = 60;" in gp and "JDAM_LEAD_MIN = 20;" in gp
      and "Math.hypot(g.pos.x - bp.x, g.pos.z - bp.z) / Math.max(JDAM_LEAD_MIN, Math.hypot(bv.x, bv.z) * 20.0)" in gp
      and gp.count("dropJdam(l, ship,") == 1 and "JDAM_SECOND" not in gp
      and "now <= b.until" in gp and "p.gun = !jdam && !bomb && !nuke;" in gp and "p.agm = jdam || bomb || nuke ? 0 : agm.rounds;" in gp
      and "const JDAM_TRACK = 60, JDAM_LEAD_MIN = 20, BOMB_STICK = 6, BOMB_WING = 3;" in VIEWER.read_text(encoding="utf-8")
      and "hlen(sub(b.g.p, b.p)) / Math.max(JDAM_LEAD_MIN, hlen(b.v) * 20)" in VIEWER.read_text(encoding="utf-8"),
      "JDAM: one a release at the pass target, GPS point follows the target led by the bomb's own time to it (horizontal distance / its "
      "horizontal speed) for 3 s then stays (\"短暂跟踪目标\"); no AGM / rockets / gun; viewer the same")
_jsrc = (ROOT / "src/main/java/com/yourname/radaraddon/guidance/JdamGpsSteer.java").read_text(encoding="utf-8")
check("CMD_SPEED = 2.6;" in _jsrc and "ARROW_GRAVITY = 0.05;" in _jsrc and "FOV_DEG = 95.0;" in _jsrc and "Math.min(900.0 / Math.max(angle, 1.0), 6.0)" in _jsrc
      and "const JD = { SPEED: 2.6, G: 0.05, FOV: 95, ARM: 10, HIT: 8 };" in VIEWER.read_text(encoding="utf-8"),
      "viewer JDAM steers by JdamGpsSteer's own numbers")
# GA-6: bombs in the viewer fly BombAero / BombBallistics (the GA-5 sim flew a vanilla arrow kept at 2.6 b/t: its hit counts are void)
_bb = (SRC / "munition/BombBallistics.java").read_text(encoding="utf-8")
_bd = (SRC / "munition/BombDrag.java").read_text(encoding="utf-8")
_ba = (SRC / "munition/BombAero.java").read_text(encoding="utf-8")
_bb_js = re.search(r"const BB = \{([^}]+)\}", VIEWER.read_text(encoding="utf-8")).group(1)
_js_drag = named_constants(_bb_js, BOMB_DRAG, r"\b{name}:\s*([^,]+)")
_js_g = named_constants(_bb_js, ("G", "LIFT_PER_DRAG", "MAX_LATERAL"), r"\b{name}:\s*([^,]+)")
check("G = 9.81 / 400.0;" in _bb and "LIFT_PER_DRAG = 8.0, MAX_LATERAL = 4 * G;" in _bb and "Math.max(.05, Math.exp(-Math.max(0, y - 63) / 2300))" in _bb
      and all(math.isclose(BOMB_DRAG[k], _js_drag[k], rel_tol=1e-12, abs_tol=1e-15) for k in BOMB_DRAG)
      and "if (e instanceof HighresistancebombtansheEntity) return BombDrag.HIGH;" in _ba
      and math.isclose(_js_g["G"], BOMB_G, rel_tol=1e-12) and _js_g["LIFT_PER_DRAG"] == 8.0 and math.isclose(_js_g["MAX_LATERAL"], 4 * BOMB_G, rel_tol=1e-12)
      and "Math.max(.05, Math.exp(-Math.max(0, y - 63) / 2300))" in VIEWER.read_text(encoding="utf-8"),
      "viewer bombs (JDAM and high-drag) fly BombBallistics' own drag classes, gravity and air density; the planner's toss / stick solution is the same integration")
# GA-7 nuke wiring
check('NUKE_BLUEPRINTS = Set.of("jh17-nuke");' in ros and '"jh17-nuke");' in ros.split("DEFAULT_BLUEPRINTS = ")[1].split("\n")[0]
      and "NUKE_BLUEPRINTS.contains(k) ? NUKE : POD" in ros and "this.nuke = loadout == GaRoster.NUKE;" in gp,
      "jh17-nuke flown by default with the nuke loadout (by its live blueprint name)")
check("new NuclearbombtansheEntity(MianbaosModernwarfareModEntities.NUCLEARBOMBTANSHE.get(), sl)" in gw and "nbt.putBoolean(AiNukeTag.AI, true);" in gw
      and "if (node) nbt.putBoolean(AiNukeTag.NODE, true);" in gw and gw.count("RackVsLaunch.tagBombDrop(bomb, sl, brain, null);") == 3
      and "nukeBomb = GaWeapons.nuke(l, ship, fixed != null);" in gp and "nukesLeft = 0;" in gp and "int nukesLeft = 1;" in gp
      and "p.nukes = nuke ? nukesLeft : 0;" in gp and "p.gun = !jdam && !bomb && !nuke;" in gp and "if (!nuke || g.shipId > 0)" in gp,
      "nuke: one virtual nuclear bomb (its own blast, BombAero LOW) from under the hull with our velocity, marked as the AI's, never reloaded; "
      "VS hulls only (\"先做成打击VS船\"); no AGM / rockets / gun")
check("boost(l, bomb && c.boost, own);" in gp, "the boost stays the bomb loadout's (the nuke run in is boosted silently)")
gdr = (SRC / "ai/tac/GaDriver.java").read_text(encoding="utf-8")
check("NUKE_GONE = 3000, NUKE_GONE_T = 90;" in gp and "burstAt != null && own.distanceTo(burstAt) >= NUKE_GONE || now - nukeAt > NUKE_GONE_T * 20" in gp
      and "if (p.gone()) {" in gdr and "AiCombatMass.discardAi(l, sid);" in gdr and "VS2ShipOps.deleteShipById(l, sid);" in gdr
      and gdr.index("p.release(l, ship,") < gdr.index("VS2ShipOps.deleteShipById(l, sid);") and "SPENT.add(sid);" in gdr
      and "!SPENT.contains(sid)" in gdr and "if (SPENT.contains(sid)) return" in gdr and "SPENT.clear();" in gdr
      and "const NUKE_GONE = 3000, NUKE_GONE_T = 90," in VIEWER.read_text(encoding="utf-8"),
      "nuke ship: once its bomb has burst and it is 3 km clear (90 s at the latest) it is handed back and removed (discardAi + deleteShipById, "
      "as the campaign removes hulls) and never taken again (\"撤离后消失\"); viewer the same")
nst = (SRC / "munitions/TaovNukeStrike.java").read_text(encoding="utf-8")
ntag = (SRC / "munitions/AiNukeTag.java").read_text(encoding="utf-8")
ngd = (SRC / "munitions/NukeDetonationGuard.java").read_text(encoding="utf-8")
ntr = (SRC / "munitions/NukeDetonationTrack.java").read_text(encoding="utf-8")
ndy = (SRC / "bread/procedures/Nuke_dynamite_explodeProcedure.java").read_text(encoding="utf-8")
ai_blk = nst[nst.index("if (aiNuke) {"):nst.index("ServerPlayer actor = actorOf(sl, bomb, at);")] if "if (aiNuke) {" in nst else ""
check(bool(ai_blk) and "return;" in ai_blk and "CampaignFront.nukeHit(sl, at)" in ai_blk and "CampaignNuke.strike(" not in ai_blk and ai_blk.index("if (aiNode) {") < ai_blk.index("CampaignFront.nukeHit(")
      and "actorOf(" not in ai_blk and "sinkAiShips(" not in ai_blk and "finishBattle(" not in ai_blk
      and "onNuclearBomb(world, x, y, z, bomb, detonationId, AiNukeTag.ai(bomb), AiNukeTag.node(bomb));" in nst
      and 'AI = "radaraddon_ai_nuke", NODE = "radaraddon_ai_nuke_node";' in ntag and "import com.verr1" not in ntag,
      "AI nuke (\"只算爆炸，不记到玩家头上\"): no player taken as the bomber, no TAOV battle / island settlement, no AI ships sunk; only a node strike "
      "(GaDriver.nukeAt) strikes the campaign, with no owner")
check("execute(world,x,y,z,!com.yourname.radaraddon.munitions.AiNukeTag.ai(source)," in ndy and "tr.airbomb&&!tr.ai" in ngd
      and "TaovNukeStrike.onNuclearBomb(level, p.x, p.y, p.z, entity, tr.id, tr.ai, tr.aiNode);" in ngd
      and "this.ai = AiNukeTag.ai(e);" in ntr and "this.aiNode = AiNukeTag.node(e);" in ntr,
      "AI nuke: not announced to the server (\"有人投下了核炸弹\"), the blast itself unchanged; the flight track keeps the marks for a detonation "
      "after the entity is gone")
gtg = (SRC / "ai/tac/GaTarget.java").read_text(encoding="utf-8")
gcm = (SRC / "ai/tac/GaCommands.java").read_text(encoding="utf-8")
check("static GaTarget point(Vec3 at, double dist)" in gtg and "if (g.point) return GaTarget.point(g.pos, g.pos.distanceTo(own));" in gs
      and "public static String nukeAt(ServerLevel l, long sid, net.minecraft.world.phys.Vec3 center)" in gdr and "p.strikeAt(center);" in gdr
      and "if (fixed != null) {" in gp and 'Commands.literal("nuke")' not in gcm
      and "if(nuke)GaDriver.nukeAt(l,sid,centre);" in (SRC / "campaign/CampaignAiPilots.java").read_text(encoding="utf-8"),
      "node strike hook (\"要留打击节点中心\"): GaDriver.nukeAt gives a nuke ship a fixed point (a CampaignNode's pos) it attacks instead of what "
      "it sees; the campaign calls it (the /radar_ai strike nuke test command was removed 10-25)")
_nk = re.search(r"NUKE_AGL = (\d+), NUKE_PULL = (\d+), NUKE_ABEAM = (\d+), NUKE_LEAD = (\d+) \* DEG, NUKE_RELEASE_MIN = (\d+) \* DEG, NUKE_RELEASE_MAX = (\d+) \* DEG,\s+NUKE_TOSS_MAX = (\d+), NUKE_TOF = (\d+);", gpl)
check(bool(_nk) and f"NUKE_AGL: {_nk.group(1)}, NUKE_PULL: {_nk.group(2)}, NUKE_ABEAM: {_nk.group(3)}, NUKE_LEAD: {_nk.group(4)} * DEG, NUKE_RELEASE_MIN: {_nk.group(5)} * DEG, "
      f"NUKE_RELEASE_MAX: {_nk.group(6)} * DEG, NUKE_TOSS_MAX: {_nk.group(7)}, NUKE_TOF: {_nk.group(8)}," in viewer_txt and _nk.group(5) == "90",
      "nuke toss numbers the same in GaPlanner and the viewer; release no sooner than past the vertical (over the shoulder)")
# GA-6 low-level high-drag bomb wiring
check('BOMB_BLUEPRINTS = Set.of("jh17-bomb", "noxes-bomb");' in ros and '"jh17-bomb", "noxes-bomb"' in ros.split("DEFAULT_BLUEPRINTS = ")[1].split("\n")[0]
      # GA-8: the cluster stick (jh17-cbu) is flown as the bomb loadout too
      and "this.bomb = loadout == GaRoster.BOMB || loadout == GaRoster.CBU;" in gp, "jh17-bomb and noxes-bomb flown by default with the bomb loadout (by their live blueprint names)")
check("new HighresistancebombtansheEntity(MianbaosModernwarfareModEntities.HIGHRESISTANCEBOMBTANSHE.get(), sl)" in gw
      and gw.count("RackVsLaunch.tagBombDrop(bomb, sl, brain, null);") == 3 and "center.add(right.scale(WING_OFF * side))" in gw and "WING_OFF = 3.0;" in gw
      and "TaovHeBlast.HIGHRES_POWER" in gw and "wing = -wing;" in gp and "GaWeapons.bomb(l, ship, nose, wing)" in gp
      and "BOMB_ROUNDS = GaPlanner.BOMB_STICK" in gp and "return cbu ? GaPlanner.CBU_STICK : BOMB_ROUNDS;" in gp
      and gp.count("bombsLeft = stick();") == 2 and "int bombsLeft = BOMB_ROUNDS," in gp
      and "let bombLeft = stick," in VIEWER.read_text(encoding="utf-8") and "stick = cbuOn ? GA.C.CBU_STICK : BOMB_STICK," in VIEWER.read_text(encoding="utf-8") and "p.bombs = bomb ? bombsLeft : 0;" in gp,
      "bombs: the virtual high-resistance bomb (its own blast, BombAero HIGH) from under alternate wings 3 m out with our velocity, six reloaded each pass")
# User 10-30 ("ai机 不再因加力就播放了 现在音爆改成100m/s 才会音爆"): the boost plays no boom and no vapour from the server;
# SonicBoomClient booms once if the jet really passes 100 m/s.
check("if (on && !boosting) {" in gp and "boost(l, bomb && c.boost, own);" in gp
      and not any(x in gp for x in ("SONIC_BOOM_NEAR", "SONIC_BOOM_MID", "SONIC_BOOM_FAR", "SONIC_BOOM_VAPOR", "crackAt", "BOOM_GAP")),
      "boost: no server sonic boom or vapour on afterburner (the client booms by real speed, 100 m/s)")
_snd = (SRC / "init/ModSounds.java").read_text(encoding="utf-8")
check('registerFixed("sonic_boom_near", 360f)' in _snd and 'registerFixed("sonic_boom_mid", 900f)' in _snd and 'registerFixed("sonic_boom_far", 2000f)' in _snd,
      "the three sonic boom sounds' hearing ranges (SonicBoomClient bands)")
for new, src_ in (("jh17-jdam", "jh17"), ("noxes-jdam", "noxes"), ("jh17-bomb", "jh17"), ("noxes-bomb", "noxes"), ("jh17-nuke", "jh17")):
    _, bp = __import__("jar_ai_blueprint").read_nbt((res / f"ai_schematics/default-{new}.nbt").read_bytes())
    _, og = __import__("jar_ai_blueprint").read_nbt((res / f"ai_schematics/default-{src_}.nbt").read_bytes())
    be = bp["schematicsContent"][1]["saved_be_tags"][1]
    names = [x[1]["saveloads"][1]["name"][1]["value"][1] for x in be.values() if isinstance(x[1], dict) and x[1].get("id", (0, ""))[1].endswith(":ai_schematic")]
    rows = [r_ for r_ in pool if r_.get("name") == new]
    check(bp["schematicsKey"][1]["name"][1] == new and names == [new] and bp["schematicsContent"][1]["block_data"] == og["schematicsContent"][1]["block_data"]
          and f"default-{new}.nbt" in idx and rows and rows[0]["weight"] == 0 and not __import__("re").search(r"il-?_?28|bomber|ye28|beagle", new),
          f"{new} in the jar: {src_}'s hull under its own key and ai_schematic name, pool row weight 0")
check(all((res / f"ai_contraptions/default-{n_}.nbt").read_bytes() == (res / "ai_contraptions/default-jh17.nbt").read_bytes() for n_ in ("jh17-jdam", "jh17-bomb", "jh17-nuke")),
      "jh17-jdam, jh17-bomb and jh17-nuke keep jh17's six flaps")
print(f"{'PASS' if FAIL == 0 else 'FAIL'} ga_planner {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)

