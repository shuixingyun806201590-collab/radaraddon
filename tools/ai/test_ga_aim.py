"""JH-1 对地攻击机（jh17 / jh17-s25）落点：修前 / 修后在替身里飞真弹道，比落点离打击点多远。

    python tools/ai/test_ga_aim.py          # 当前树，应全过
    python tools/ai/test_ga_aim.py --old    # 对 b6ddde54（修前 integrate-20261014），应失败

做法：
- javac 编译该树的纯规则类（GaPlanner 及依赖；有 GaBallistics 就一起），Java 桩对每个开火局面给出发射方向：
  修前 = 该树 GaPilot 的做法（火箭 GaPlanner.rocketLaunch(rocketLead) 从机身中心连线；S-25O 连 heavyLead；机炮沿机头）；
  修后 = GaBallistics.solve（从真实炮口、带本机速度、按真实弹道解；机炮在 8° 锥内摆向解）。
- Python 用自己一份照抄游戏代码的弹道（AbstractArrow + Rocket_trailProcedure、S25OPhysics + 引信、CBC 机炮弹）把每发飞到地面，
  落点与"打击点"（目标 + GA-4 长方形内的偏移）比距离；目标为玩家时修前的提前量用服务端 deltaMovement（站立 (0,-0.0784,0) 格/tick）。
- 局面：①随机俯冲 3000 个（斜距 200–400 m、视线俯角 8–30°、速度 45–80 m/s、速度矢量偏机头 ±6°、机头跟踪误差 ±3°、
  玩家静止/走动、VS 车 0–8 m/s），开火门与 GaPlanner 一致；②机动台闭环（TAOV 0.7.21 飞控律，node 可用时）。
NOT_RUN：VS 物理与 6 片控制学舵面的真实气动、CBC/TAOV 运行时；游戏内按任务卡第 4 段测。
"""
import json
import math
import random
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = 'src/main/java/'
P = 'com/yourname/radaraddon/'
OLD_REV = 'b6ddde54'
OLD = '--old' in sys.argv
VIEWER = ROOT / 'tools/ai/tac_viewer.html'

passed = 0
failed = []


def check(cond, msg):
    global passed
    if cond:
        passed += 1
        print('PASS', msg)
    else:
        failed.append(msg)
        print('FAIL', msg)


def src(rel):
    if OLD:
        r = subprocess.run(['git', '-C', str(ROOT), 'show', f'{OLD_REV}:{JAVA}{P}{rel}'], capture_output=True, text=True, encoding='utf-8')
        return r.stdout if r.returncode == 0 else ''
    path = ROOT / JAVA / P / rel
    return path.read_text(encoding='utf-8') if path.exists() else ''


def viewer_text():
    if OLD:
        r = subprocess.run(['git', '-C', str(ROOT), 'show', f'{OLD_REV}:tools/ai/tac_viewer.html'], capture_output=True, text=True, encoding='utf-8')
        return r.stdout
    return VIEWER.read_text(encoding='utf-8')


def method(text, head):
    i = text.find(head)
    if i < 0:
        return ''
    j = text.find('{', i)
    depth = 0
    for k in range(j, len(text)):
        if text[k] == '{':
            depth += 1
        elif text[k] == '}':
            depth -= 1
            if depth == 0:
                return text[i:k + 1]
    return ''


def const(text, name):
    m = re.search(r'\b%s\s*=\s*([-0-9.]+)F?\b' % re.escape(name), text)
    return float(m.group(1)) if m else None


# ---------------------------------------------------------------- vectors
def add(a, b): return [a[0] + b[0], a[1] + b[1], a[2] + b[2]]
def sub(a, b): return [a[0] - b[0], a[1] - b[1], a[2] - b[2]]
def sc(a, k): return [a[0] * k, a[1] * k, a[2] * k]
def dot(a, b): return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
def ln(a): return math.sqrt(dot(a, a))
def unit(a):
    l = ln(a)
    return sc(a, 1 / l) if l > 1e-12 else [0.0, 0.0, 0.0]
def cross(a, b): return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]
def ang(a, b): return math.acos(max(-1.0, min(1.0, dot(unit(a), unit(b)))))


def tilt(v, pitch, yaw):
    """v turned up by pitch and right by yaw (rad)."""
    h = math.hypot(v[0], v[2])
    el = math.atan2(v[1], h) + pitch
    az = math.atan2(v[0], v[2]) + yaw
    return [math.sin(az) * math.cos(el), math.sin(el), math.cos(az) * math.cos(el)]


# ---------------------------------------------------------------- the game's laws (copied from the game code, not from GaBallistics)
HULL = (18.0, 6.0, 28.0)  # jh17: X -9..9, height, Z -13..14


def half_along(n):
    """Half the world AABB of the jh17 hull (its +Z on n) along n, as GaWeapons.muzzle / AiNoseGun measure it."""
    z = unit(n)
    x = unit([z[2], 0.0, -z[0]]) if math.hypot(z[0], z[2]) > 1e-6 else [1.0, 0.0, 0.0]
    y = cross(z, x)
    size = [abs(x[i]) * HULL[0] + abs(y[i]) * HULL[1] + abs(z[i]) * HULL[2] for i in range(3)]
    return abs(n[0]) * size[0] / 2 + abs(n[1]) * size[1] / 2 + abs(n[2]) * size[2] / 2, size


def rocket_muzzle(own, nose, side):
    """GaWeapons.muzzle: along the nose past the box + 6, 2.5 to the side, then out of the hull and one more block along the nose."""
    n = unit(nose)
    along, _ = half_along(n)
    right = unit([-n[2], 0.0, n[0]])
    return add(add(add(own, sc(n, along + 6.0)), sc(right, 2.5 * side)), n)


def gun_muzzle(own, nose):
    """AiNoseGun.fireCounted: centre + nose x (half + 2.5), stepped out of the box (inflated 1) by 1.2."""
    n = unit(nose)
    half, size = half_along(n)
    p = add(own, sc(n, max(4.0, half) + 2.5))
    for _ in range(24):
        if all(abs(p[i] - own[i]) <= size[i] / 2 + 1.0 for i in range(3)):
            p = add(p, sc(n, 1.2))
        else:
            break
    return p


def fly_pod(muzzle, carrier_mps, d, ground):
    """RocketstanshewuEntity: shoot 3.4 b/t, + launch ship velocity (b/t), stepped .55 along the launch axis; AbstractArrow move then x0.99F;
    Rocket_trailProcedure: age <= 14 speed = min(spd/0.99 + 0.10, cap), else min(spd/0.99*0.998, cap) and vy -= 0.005; cap = 4.6 + |carrier|."""
    c = sc(carrier_mps, 1 / 20)
    v = add(sc(d, 3.4), c)
    p = add(muzzle, sc(d, 0.55))
    cap = 4.6 + ln(c)
    drag = 0.9900000095367432
    for age in range(1, 251):
        q = add(p, v)
        if q[1] <= ground:
            u = (p[1] - ground) / (p[1] - q[1])
            return add(p, sc(sub(q, p), u))
        p = q
        v = sc(v, drag)
        s = ln(v)
        e = sc(v, 1 / s)
        if age <= 14:
            v = sc(e, min(s / 0.99 + 0.10, cap))
        else:
            nx = min(s / 0.99 * 0.998, cap)
            v = [e[0] * nx, e[1] * nx - 0.005, e[2] * nx]
    return None


# Read the independent replay's inputs from the actual projectile, never from the aiming solver.
# The constant-equality check below still detects any drift in GaBallistics' pure numeric copy.
_s25_source = src('fleet/S25OPhysics.java')
S25_GAME = {name: const(_s25_source, name) for name in (
    'MUZZLE_SPEED', 'MAX_SPEED', 'THRUST', 'GRAVITY', 'DRAG', 'BURN_TICKS', 'MAX_AGE', 'ARM_TICKS')}
assert all(value is not None for value in S25_GAME.values()), 'S25OPhysics authoritative constants missing'


def fly_s25(muzzle, carrier_mps, d, ground, *, return_time=False):
    """FleetLaunch S25RocketEntity: projectile-authoritative launch speed + carrier inertia, stepped .55;
    S25OPhysics dry-flight step from age 0. Fuze: descending faster than .02 b/t and within five blocks
    after ARM_TICKS; contact as backup. With return_time, also returns flight ticks; legacy callers still receive only the position."""
    v = add(sc(d, S25_GAME['MUZZLE_SPEED']), sc(carrier_mps, 1 / 20))
    p = add(muzzle, sc(d, 0.55))
    for age in range(0, int(S25_GAME['MAX_AGE'])):
        s = ln(v)
        f = S25_GAME['DRAG']
        if age < S25_GAME['BURN_TICKS'] and s > 1e-8:
            f += min(S25_GAME['THRUST'], max(0.0, S25_GAME['MAX_SPEED'] - s)) / s
        v = [v[0] * f, v[1] * f - S25_GAME['GRAVITY'], v[2] * f]
        q = add(p, v)
        if q[1] <= ground:
            u = (p[1] - ground) / (p[1] - q[1])
            at = add(p, sc(sub(q, p), u))
            return (at, age + u) if return_time else at
        p = q
        if age + 1 >= S25_GAME['ARM_TICKS'] and v[1] < -0.02 and p[1] - ground <= 5:
            return (p, age + 1) if return_time else p
    return None


def fly_gun(muzzle, d, ground):
    """AiNoseGun.spawnAlong: CBC autocannon round at 14 b/t along d, no aircraft velocity; CBC tick: F = -.01 v + (0, -.025, 0),
    position += v + F/2, v += F (munition_properties ap/flak_autocannon, GP-1 javap)."""
    v = sc(d, 14.0)
    p = list(muzzle)
    for _ in range(80):
        f = [-0.01 * v[0], -0.01 * v[1] - 0.025, -0.01 * v[2]]
        q = [p[i] + v[i] + f[i] / 2 for i in range(3)]
        v = add(v, f)
        if q[1] <= ground:
            u = (p[1] - ground) / (p[1] - q[1])
            return add(p, sc(sub(q, p), u))
        p = q
    return None


# ---------------------------------------------------------------- scenes
AREA_LEN, AREA_WID, AREA_FROM, PULL, SWEEP = 50.0, 20.0, 400.0, 200.0, 1.2
DEG = math.pi / 180
SERVER_STAND = [0.0, -0.0784 * 20, 0.0]  # what pl.getDeltaMovement().scale(20) reads for a player on the ground


def area_offset(rel_h, walk, t):
    f = unit([rel_h[0], 0.0, rel_h[2]])
    side = [f[2], 0.0, -f[0]]
    w = min(1.0, max(0.0, walk))
    return add(sc(f, AREA_LEN * (w - 0.5)), sc(side, AREA_WID / 2 * math.sin(2 * math.pi * t / SWEEP)))


def random_scenes(n, seed=1028):
    rng = random.Random(seed)
    out = []
    for i in range(n):
        tpos = [rng.uniform(-3000, 3000), rng.uniform(40, 120), rng.uniform(-3000, 3000)]
        kind = rng.choice(['player', 'walker', 'vehicle'])
        if kind == 'player':
            tvel = [0.0, 0.0, 0.0]
        else:
            h = rng.uniform(0, 2 * math.pi)
            sp = rng.uniform(3.5, 5.6) if kind == 'walker' else rng.uniform(0, 8)
            tvel = [sp * math.sin(h), 0.0, sp * math.cos(h)]
        seen_old = SERVER_STAND if kind != 'vehicle' else tvel
        r = rng.uniform(200, 400)
        gam = rng.uniform(8, 30) * DEG
        az = rng.uniform(-math.pi, math.pi)
        los = [math.sin(az) * math.cos(gam), -math.sin(gam), math.cos(az) * math.cos(gam)]
        own = sub(tpos, sc(los, r))
        speed = rng.uniform(45, 80)
        vel = sc(tilt(los, rng.uniform(-6, 6) * DEG, rng.uniform(-3, 3) * DEG), speed)
        out.append({'own': own, 'vel': vel, 'tpos': tpos, 'tvel': tvel, 'seenOld': seen_old, 'seenNew': tvel, 't': rng.uniform(0, 100),
                    'pitchErr': rng.uniform(-3, 3) * DEG, 'yawErr': rng.uniform(-3, 3) * DEG, 'heavy': rng.randrange(1, 5), 'kind': kind})
    return out


HARNESS = r"""
package com.yourname.radaraddon.ai.tac;
import java.nio.file.*;
import java.util.*;
public class GaAimHarness {
 static String v(TacV a){return a==null?"null":"["+a.x+","+a.y+","+a.z+"]";}
 static TacV t(double[] d,int k){return new TacV(d[k],d[k+1],d[k+2]);}
 public static void main(String[] a) throws Exception {
  boolean solver = %(solver)s;
  StringBuilder out=new StringBuilder("[");boolean first=true;
  for(String line:Files.readAllLines(Paths.get(a[0]))){
   if(line.isBlank())continue;
   String[] f=line.trim().split(" ");double[] d=new double[f.length];for(int i=0;i<f.length;i++)d[i]=Double.parseDouble(f[i]);
   TacV own=t(d,0),vel=t(d,3),tpos=t(d,6),seenOld=t(d,9),seenNew=t(d,12),off=t(d,15),hoff=t(d,18),rm=t(d,21),hm=t(d,24),gm=t(d,27);
   TacV rLead=GaPlanner.rocketLead(own,vel,tpos,seenOld).add(off);
   TacV rAim=GaPlanner.rocketLaunch(own,vel,rLead);
   TacV hAim=GaPlanner.heavyLead(own,vel,tpos,seenOld).add(hoff);
   TacV gAim=TacPlanner.gunLead(own,tpos,seenOld).add(off);
   TacV nr=null,nh=null,ng=null;
   %(new)s
   if(!first)out.append(",");first=false;
   out.append("{\"rAim\":").append(v(rAim)).append(",\"hAim\":").append(v(hAim)).append(",\"gAim\":").append(v(gAim))
      .append(",\"oldR\":").append(v(rAim.sub(own).unit())).append(",\"oldH\":").append(v(hAim.sub(own).unit()))
      .append(",\"newR\":").append(v(nr)).append(",\"newH\":").append(v(nh)).append(",\"newG\":").append(v(ng)).append("}");
  }
  System.out.println(out.append("]"));
 }
}
"""
NEW_CODE = r"""
   if(solver){
    TacV strike=tpos.add(off),hstrike=tpos.add(hoff).add(new TacV(0,GaBallistics.S25_FUZE,0));
    nr=GaBallistics.solve(GaBallistics.POD,rm,vel,strike,seenNew,null);
    nh=GaBallistics.solve(GaBallistics.S25,hm,vel,hstrike,seenNew,null);
    ng=GaBallistics.solve(GaBallistics.GUN,gm,TacV.ZERO,strike,seenNew,null);
   }
"""


def compile_harness(tmp, solver):
    names = ['ai/tac/TacV.java', 'ai/tac/TacMode.java', 'ai/tac/TacPicture.java', 'ai/tac/TacMemory.java', 'ai/tac/TacCommand.java',
             'ai/tac/TacPlanner.java', 'ai/tac/GaMode.java', 'ai/tac/GaPicture.java', 'ai/tac/GaMemory.java', 'ai/tac/GaCommand.java',
             'ai/tac/GaPlanner.java', 'ai/tac/GaDropOrder.java', 'ai/tac/GaDropRun.java', 'radionet/AirdropCatalog.java', 'compat/taov/TaovFlightEnvelope.java', 'munition/BombBallistics.java', 'munition/BombDrag.java']
    if solver:
        names.append('ai/tac/GaBallistics.java')
    files = []
    for rel in names:
        text = src(rel)
        if not text:
            return None, 'missing ' + rel
        p = tmp / 'src' / P / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding='utf-8')
        files.append(str(p))
    h = tmp / 'GaAimHarness.java'
    h.write_text(HARNESS % {'solver': 'true' if solver else 'false', 'new': NEW_CODE if solver else ''}, encoding='utf-8')
    out = tmp / 'out'
    r = subprocess.run([shutil.which('javac'), '-encoding', 'UTF-8', '-proc:none', '-nowarn', '-d', str(out)] + files + [str(h)],
                       capture_output=True, text=True, encoding='utf-8')
    if r.returncode != 0:
        return None, r.stderr[-1500:]
    return out, None


def run_harness(out, rows, tmp):
    data = tmp / 'rows.txt'
    data.write_text('\n'.join(' '.join(repr(float(x)) for x in row) for row in rows), encoding='utf-8')
    env = {k: v for k, v in __import__('os').environ.items() if k != 'JAVA_TOOL_OPTIONS'}
    r = subprocess.run([shutil.which('java'), '-cp', str(out), 'com.yourname.radaraddon.ai.tac.GaAimHarness', str(data)], capture_output=True, text=True, encoding='utf-8', env=env)
    if r.returncode != 0:
        raise RuntimeError(r.stderr[-1500:])
    return json.loads(r.stdout)


def prepare(sc_list, aims=None):
    """Offsets, the nose each shot is fired with (as flown in the closed loop; in the random set the planner's steer point - rAim beyond
    300 m, gAim inside, hAim for the S-25O - tilted by the airframe's tracking error) and the muzzles on it; rows for the Java harness."""
    rows = []
    for i, s in enumerate(sc_list):
        rel_h = [s['tpos'][0] - s['own'][0], 0.0, s['tpos'][2] - s['own'][2]]
        r = ln(sub(s['tpos'], s['own']))
        s['off'] = [0.0, 0.0, 0.0] if r > AREA_FROM else area_offset(rel_h, (AREA_FROM - r) / (AREA_FROM - PULL), s['t'])
        s['hoff'] = area_offset(rel_h, (4 - s['heavy']) / 3.0, s['t'])
        s['side'] = 1 if int(s['t'] * 20) % 2 else -1
        if 'nose' in s:
            n = s['nose']
        elif aims is not None:
            j = aims[i]
            steer = j['hAim'] if s['kind_w'] == 'h' else j['rAim'] if r > 300 else j['gAim']
            n = tilt(unit(sub(steer, s['own'])), s['pitchErr'], s['yawErr'])
        else:
            n = unit(sub(s['tpos'], s['own']))
        s['fly'] = n
        s['rm'] = rocket_muzzle(s['own'], n, s['side'])
        s['hm'] = s['rm']
        s['gm'] = gun_muzzle(s['own'], n)
        rows.append(s['own'] + s['vel'] + s['tpos'] + s['seenOld'] + s['seenNew'] + s['off'] + s['hoff'] + s['rm'] + s['hm'] + s['gm'])
    return rows


def land(s, kind, d):
    """Fly one round; return (miss from the strike point, miss from the target, along, across) on the ground at the target's height, or None."""
    g = s['tpos'][1]
    flight_seconds = None
    if d is None:
        return None
    if kind == 'r':
        at = fly_pod(s['rm'], s['vel'], d, g)
        strike0 = add(s['tpos'], s['off'])
    elif kind == 'h':
        hit = fly_s25(s['hm'], s['vel'], d, g, return_time=True)
        if hit is None:
            return None
        at, flight_ticks = hit
        flight_seconds = flight_ticks / 20.0
        strike0 = add(s['tpos'], s['hoff'])
    else:
        at = fly_gun(s['gm'], d, g)
        strike0 = add(s['tpos'], s['off'])
    if at is None:
        return None
    # S-25 uses the independent projectile replay's actual flight clock, not the old 120 m/s guess.
    # The pod/gun fixture remains unchanged by this S-25 recalibration.
    tof = flight_seconds if flight_seconds is not None else ln(sub(at, s['own'])) / (140.0 if kind == 'r' else 250.0)
    move = sc(s['tvel'], tof)
    strike = add(strike0, move)
    tgt = add(s['tpos'], move)
    f = unit([tgt[0] - s['own'][0], 0.0, tgt[2] - s['own'][2]])
    dv = sub(at, tgt)
    return (math.hypot(at[0] - strike[0], at[2] - strike[2]), math.hypot(dv[0], dv[2]), dv[0] * f[0] + dv[2] * f[2], dv[0] * f[2] - dv[2] * f[0])


def stats(xs):
    if not xs:
        return 'n=0'
    a = sorted(xs)
    q = lambda k: a[min(len(a) - 1, int(k * len(a)))]
    return f'n={len(a)} 中位 {q(.5):.1f} p90 {q(.9):.1f} 最大 {a[-1]:.1f}'


def evaluate(sc_list, res, gun_bias=0.0):
    """Per weapon: old / new misses (from the strike point; from the target; along / across) of the shots the planner's gates let go.
    The gun's nose can be biased further (gun_bias, rad up) to stand for an airframe that flies off its command (flaps, sink)."""
    out = {k: {'old': [], 'new': []} for k in 'rhg'}
    for s, j in zip(sc_list, res):
        nose = s['fly']
        r = ln(sub(s['tpos'], s['own']))
        w = s['kind_w']
        if not 200 <= r <= 400:
            continue
        if w == 'h' and ang(nose, sub(j['hAim'], s['own'])) < 4 * DEG:
            out['h']['old'].append(land(s, 'h', j['oldH']))
            out['h']['new'].append(land(s, 'h', j['newH']) if j['newH'] else None)
        if w == 'r' and ang(nose, sub(j['rAim'], s['own'])) < 4 * DEG:
            out['r']['old'].append(land(s, 'r', j['oldR']))
            out['r']['new'].append(land(s, 'r', j['newR']) if j['newR'] else None)
        gn = tilt(nose, gun_bias, 0.0)
        if (w == 'g' or 'scene' not in s) and ang(gn, sub(j['gAim'], s['own'])) < 8 * DEG:
            s2 = dict(s)
            s2['gm'] = gun_muzzle(s['own'], gn)
            out['g']['old'].append(land(s2, 'g', unit(gn)))
            ng = j['newG']
            out['g']['new'].append(land(s, 'g', ng) if ng and ang(ng, gn) <= 8 * DEG else 'quiet')
    return out


def summary(label, ev):
    rows = {}
    for k, name in (('r', '火箭弹'), ('h', 'S-25O'), ('g', '机炮')):
        for which in ('old', 'new'):
            xs = [x for x in ev[k][which] if isinstance(x, tuple)]
            rows[(k, which)] = xs
            quiet = sum(1 for x in ev[k][which] if x == 'quiet')
            lost = sum(1 for x in ev[k][which] if x is None)
            print(f'  {label} {name} {"修前" if which == "old" else "修后"}：离打击点 {stats([x[0] for x in xs])}；离目标 {stats([x[1] for x in xs])}'
                  + (f'；不开火 {quiet}' if quiet else '') + (f'；没落地 {lost}' if lost else ''))
    return rows


def in_area(x, margin):
    return abs(x[2]) <= AREA_LEN / 2 + margin and abs(x[3]) <= AREA_WID / 2 + margin


def viewer_s25_parity(text, tmp, scenes, java_results):
    """Compare the actual viewer port with Java on identical inputs, without replacing either shot path."""
    node = shutil.which('node')
    if node is None:
        return False, 'node missing'
    blocks = []
    for name in ('taov_flight_model', 'tac_planner', 'ga_planner', 'ga_sim'):
        match = re.search(r'// BEGIN %s\n(.*?)// END %s' % (name, name), text, re.S)
        if match is None:
            return False, f'viewer block missing: {name}'
        blocks.append(match.group(0))
    fuze = const(src('ai/tac/GaBallistics.java'), 'S25_FUZE')
    if fuze is None:
        return False, 'Java fuze height missing'
    data = []
    for scene in scenes:
        strike = add(add(scene['tpos'], scene['hoff']), [0, fuze, 0])
        data.append({'from': scene['hm'], 'carrier': scene['vel'], 'strike': strike, 'tvel': scene['seenNew']})
    inputs = tmp / 's25_port_inputs.json'
    inputs.write_text(json.dumps(data), encoding='utf-8')
    script = tmp / 's25_port.js'
    script.write_text('\n'.join(blocks) + r"""
const inputs = JSON.parse(require('fs').readFileSync(process.argv[2], 'utf8'));
console.log(JSON.stringify(inputs.map(s => GASIM.s25Solve(s.from, s.carrier, s.strike, s.tvel))));
""", encoding='utf-8')
    result = subprocess.run([node, str(script), str(inputs)], capture_output=True, text=True, encoding='utf-8')
    if result.returncode != 0:
        return False, result.stderr[-500:]
    actual = json.loads(result.stdout)
    if len(actual) != len(java_results):
        return False, f'port result count {len(actual)} != Java {len(java_results)}'
    worst = 0.0
    nulls = 0
    for index, (ported, java) in enumerate(zip(actual, java_results)):
        expected = java['newH']
        if (ported is None) != (expected is None):
            return False, f'null mismatch at scene {index}'
        if expected is None:
            nulls += 1
            continue
        if len(ported) != 3 or not all(math.isfinite(axis) for axis in ported):
            return False, f'nonfinite/malformed port direction at scene {index}'
        error = max(abs(ported[axis] - expected[axis]) for axis in range(3))
        worst = max(worst, error)
        if error > 1e-9:
            return False, f'scene {index} max axis difference {error:.12g} > 1e-9'
    return True, f'{len(actual)} scenes, null pairs {nulls}, max axis difference {worst:.3g}'


def closed_loop(text, tmp):
    """Viewer closed loop (TAOV law): the shots it fires on ga_player / ga_one / ga_heavy_player, with the target velocity the old code sees."""
    node = shutil.which('node')
    if node is None:
        return None
    blocks = []
    for name in ('taov_flight_model', 'tac_planner', 'ga_planner', 'ga_sim'):
        m = re.search(r'// BEGIN %s\n(.*?)// END %s' % (name, name), text, re.S)
        if not m:
            return None
        blocks.append(m.group(0))
    sim = blocks[3]
    hooks = {
        'const dir = unit(sub(c.rocketAim, s.p)), right = unit([dir[2], 0, -dir[0]]);':
            "globalThis.SHOTS.push({w:'r',t,own:s.p.slice(),vel:s.v.slice(),nose:nose.slice(),tpos:cur.p.slice(),tvel:cur.v.slice(),kind:cur.kind});",
        'lastHeavy = k; heavyLeft--; stats.heavy++; side = -side;':
            "globalThis.SHOTS.push({w:'h',t,own:s.p.slice(),vel:s.v.slice(),nose:nose.slice(),tpos:cur.p.slice(),tvel:cur.v.slice(),kind:cur.kind,heavy:heavyLeft+1});",
        'if (c.fireGun) stats.gunTime += TICK;':
            "if (c.fireGun && cur) globalThis.SHOTS.push({w:'g',t,own:s.p.slice(),vel:s.v.slice(),nose:nose.slice(),tpos:cur.p.slice(),tvel:cur.v.slice(),kind:cur.kind});",
    }
    for k, v in hooks.items():
        if k not in sim:
            return None
        sim = sim.replace(k, k + '\n' + v, 1)
    driver = r"""
globalThis.SHOTS = [];
const out = [];
for (const sc of ["ga_player", "ga_one", "ga_heavy_player"]) { globalThis.SHOTS.length = 0; GASIM.run({ scene: sc, seconds: 200 }); for (const s of globalThis.SHOTS) out.push(Object.assign({ scene: sc }, s)); }
console.log(JSON.stringify(out));
"""
    js = tmp / 'loop.js'
    js.write_text('globalThis.SHOTS = [];\n' + '\n'.join(blocks[:3]) + '\n' + sim + '\n' + driver, encoding='utf-8')
    r = subprocess.run([node, str(js)], capture_output=True, text=True, encoding='utf-8')
    if r.returncode != 0:
        return None
    shots = json.loads(r.stdout)
    out = []
    for s in shots:
        player = s['kind'] == 'player'
        # the viewer's targets stand on y = 0..3; put them on a ground at their own height
        s2 = {'own': s['own'], 'vel': s['vel'], 'nose': s['nose'], 'tpos': s['tpos'], 'tvel': s['tvel'], 'seenOld': SERVER_STAND if player else s['tvel'],
              'seenNew': s['tvel'], 't': s['t'], 'heavy': s.get('heavy', 4), 'kind': s['kind'], 'kind_w': s['w'], 'scene': s['scene']}
        out.append(s2)
    return out


def wiring():
    pilot, weapons, sense, gun = src('ai/tac/GaPilot.java'), src('ai/tac/GaWeapons.java'), src('ai/tac/GaSense.java'), src('ai/AiNoseGun.java')
    planner, command = src('ai/tac/GaPlanner.java'), src('ai/tac/GaCommand.java')
    ball = src('ai/tac/GaBallistics.java')
    check(bool(ball) and 'public final class GaBallistics' in ball and 'import net.minecraft' not in ball,
          'GaBallistics: pure top-level class, no Minecraft types')
    check('public TacV strikeAt, heavyAt;' in command and 'c.strikeAt = p.tpos.add(off);' in planner and 'c.heavyAt = p.tpos.add(hOff);' in planner,
          'GaPlanner hands the strike point itself (target + GA-4 area offset, no lead / launch correction) to the pilot')
    check('GaWeapons.rocketAt(l, ship, own, nose, vec(c.strikeAt), tv, side)' in pilot and 'GaWeapons.heavy(l, ship, own, nose, vec(c.heavyAt), tv, side)' in pilot,
          'GaPilot fires rockets and S-25O at the strike point with the target velocity (not the planner\'s straight-line aim)')
    ra = method(weapons, 'static boolean rocketAt(')
    hv = method(weapons, 'static boolean heavy(')
    laid = method(weapons, 'static Vec3 laid(')
    check('laid(GaBallistics.POD, ship, at, strike, tvel)' in ra and 'Vec3 at = muzzle(sl, ship, own, n, side);' in ra
          and 'laid(GaBallistics.S25, ship, at, strike.add(0, GaBallistics.S25_FUZE, 0), tvel)' in hv and 'FleetLaunch.spawn(sl, round, brain, at, dir)' in hv
          and 'VsPhysics.pointVelocity(ship, at)' in laid and 'GaBallistics.solve(kind' in laid,
          'GaWeapons lays each round from its real muzzle with this hull\'s velocity there (what the launch stamp adds) through GaBallistics')
    gl = method(weapons, 'static Vec3 gunLay(')
    check('laid(GaBallistics.GUN, ship, at, strike, tvel)' in gl and '<= cone ? dir : null' in gl
          and 'GaWeapons.gunLay(ship, nose, vec(c.strikeAt), tv, GaPlanner.GUN_CONE)' in pilot and 'gun.lay(lay);' in pilot,
          'gun: rounds leave along their solution, only within the planner\'s 8 degree gun cone of the nose (else quiet)')
    fc = method(gun, 'public int fireCounted(')
    check('private Vec3 lay;' in gun and 'if (lay != null) nose = lay;' in fc and fc.index('if (lay != null) nose = lay;') > fc.index('Vec3 spawn = center.add(')
          and fc.index('if (lay != null) nose = lay;') < fc.index('boolean ap = spawnAlong(sl, spawn, nose, myId, true);'),
          'AiNoseGun: a laid direction only replaces the nose for the spawned rounds (spawn point and gates unchanged; null for every other pilot)')
    check('pl.getDeltaMovement()' not in sense and 'playerVel(pl, l.getGameTime())' in sense and sense.count('playerVel(pl, l.getGameTime())') == 2,
          'GaSense: a player\'s velocity from where the server saw them, not the server deltaMovement (standing reads (0,-1.57,0) m/s)')
    pv = method(sense, 'static Vec3 playerVel(')
    check('PLAYER_JUMP' in pv and 'if (pl.onGround()) t[5] = 0;' in pv and 'GaSense.forgetPlayers();' in src('ai/tac/GaDriver.java'),
          'player velocity: teleports reset it, level on the ground, forgotten on server stop')


def constants():
    ball = src('ai/tac/GaBallistics.java')
    trail = src('bread/procedures/Rocket_trailProcedure.java')
    pod = src('bread/cannon/RocketpodOps.java')
    s25 = src('fleet/S25OPhysics.java')
    gun = src('ai/AiNoseGun.java')
    cbc = src('rcws/GunPodBallistics.java')
    pairs = [('POD_MOTOR', trail, 'MOTOR_TICKS'), ('POD_BOOST', trail, 'MOTOR_BOOST'), ('POD_CRUISE_DRAG', trail, 'CRUISE_DRAG'),
             ('POD_GRAVITY', trail, 'CRUISE_GRAVITY'), ('POD_SPEED', pod, 'LIGHT_SPEED'), ('POD_CAP', pod, 'LIGHT_MOTOR_CAP'),
             ('S25_SPEED', s25, 'MUZZLE_SPEED'), ('S25_MAX', s25, 'MAX_SPEED'), ('S25_THRUST', s25, 'THRUST'), ('S25_GRAVITY', s25, 'GRAVITY'),
             ('S25_DRAG', s25, 'DRAG'), ('S25_BURN', s25, 'BURN_TICKS'), ('GUN_SPEED', gun, 'MUZZLE'), ('GUN_GRAVITY', cbc, 'GRAVITY'), ('GUN_DRAG', cbc, 'DRAG')]
    bad = [(a, const(ball, a), b, const(t, b)) for a, t, b in pairs if const(ball, a) is None or const(t, b) is None or abs(const(ball, a) - const(t, b)) > 1e-12]
    check(bool(ball) and not bad, 'GaBallistics constants = the game\'s (Rocket_trailProcedure, RocketpodOps, S25OPhysics, AiNoseGun, CBC autocannon)'
          + ('' if not bad else f': {bad}'))
    check('return Math.min(spd / 0.99 + MOTOR_BOOST, cap)' not in trail and 'double next = Math.min(spd / 0.99 + MOTOR_BOOST, cap);' in trail
          and 'v = new Vec3(dir.x * next, dir.y * next - CRUISE_GRAVITY, dir.z * next);' in trail,
          'the pod rocket still falls CRUISE_GRAVITY a tick after burnout (what the old straight-line lead left out)')


def run():
    wiring()
    constants()
    solver = bool(src('ai/tac/GaBallistics.java'))
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        out, err = compile_harness(tmp, solver)
        check(out is not None, 'pure aiming core compiles (javac, no Minecraft types)' + ('' if out is not None else ': ' + str(err)))
        if out is None:
            return
        # 1 random dives: a third each pod rockets / S-25O / gun-only geometry
        scenes = random_scenes(3000)
        for i, s in enumerate(scenes):
            s['kind_w'] = 'h' if i % 3 == 1 else 'r'
        res = run_harness(out, prepare(scenes, run_harness(out, prepare(scenes), tmp)), tmp)
        port_ok, port_details = viewer_s25_parity(viewer_text(), tmp, scenes, res)
        check(port_ok, 'viewer S-25 solve matches Java on the same 3000 random scenes: ' + port_details)
        print('随机俯冲 3000 局（斜距 200–400 m，视线俯角 8–30°，机头误差 ±3°，速度偏机头 ±6°）：')
        ev = evaluate(scenes, res)
        rows = summary('随机', ev)
        old_r = [x[0] for x in rows[('r', 'old')]]
        old_g = [x[0] for x in rows[('g', 'old')]]
        new_all = {k: rows[(k, 'new')] for k in 'rhg'}
        q90 = lambda xs: sorted(xs)[int(0.9 * len(xs))] if xs else float('inf')
        # what this tree does in the game: the new solution when the pilot is wired to it, else the old straight lines
        use = 'new' if solver and passed_wiring() else 'old'
        for k, name, lim in (('r', '火箭弹', 6.0), ('h', 'S-25O', 6.0), ('g', '机炮', 6.0)):
            xs = [x[0] for x in rows[(k, use)]]
            check(len(xs) > 100 and q90(xs) <= lim and max(xs) <= 3 * lim,
                  f'随机俯冲 {name}：本树落点离打击点 p90 {q90(xs):.1f} m（≤ {lim}）、最大 {max(xs) if xs else float("nan"):.1f} m（≤ {3 * lim}）')
            inside = [x for x in rows[(k, use)] if in_area(x, 8)]
            check(len(inside) == len(rows[(k, use)]), f'随机俯冲 {name}：本树落点全在目标为中心的 50×20 m 打击面（含 8 m 余量）内 '
                  f'{len(inside)}/{len(rows[(k, use)])}')
        check(q90(old_g) > 30 and q90(old_r) > 15, f'修前确实打偏（复现）：机炮 p90 {q90(old_g):.0f} m、火箭弹 p90 {q90(old_r):.0f} m')
        # 2 closed loop in the viewer (TAOV 0.7.21 law flies it), nose as flown, then 2 degrees off either way
        loop = closed_loop(viewer_text(), tmp)
        check(loop is not None and len(loop) > 200, '机动台闭环取到开火局面（node + 机动台三个场景）')
        if loop:
            res2 = run_harness(out, prepare(loop), tmp)
            for bias in (0.0, 2.0, -2.0):
                print(f'机动台闭环（ga_player / ga_one / ga_heavy_player，机炮机头再偏 {bias:+.0f}°）：')
                ev2 = evaluate(loop, res2, bias * DEG)
                rows2 = summary('闭环', ev2)
                for k, name in (('r', '火箭弹'), ('h', 'S-25O'), ('g', '机炮')):
                    xs = [x[0] for x in rows2[(k, use)]]
                    check(not xs or q90(xs) <= 8.0, f'闭环 {name}（机头偏 {bias:+.0f}°）：本树落点离打击点 p90 {q90(xs):.1f} m（≤ 8）')


_WIRED = None


def passed_wiring():
    global _WIRED
    if _WIRED is None:
        pilot = src('ai/tac/GaPilot.java')
        _WIRED = 'GaWeapons.rocketAt(' in pilot and 'GaWeapons.gunLay(' in pilot and 'vec(c.heavyAt)' in pilot
    return _WIRED


if __name__ == '__main__':
    if shutil.which('javac') is None:
        print('FAIL javac not found')
        sys.exit(1)
    run()
    print(f'ga_aim {passed} passed, {len(failed)} failed' + (' (--old ' + OLD_REV + ')' if OLD else ''))
    sys.exit(1 if failed else 0)

