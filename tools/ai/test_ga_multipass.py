"""JH-2 jh17 多轮攻击一致性（玩家 10-29："第 1 轮完全正常；第 2 轮武器打高（落点越过目标）；第 3、4 轮什么都不打了"）。

    python tools/ai/test_ga_multipass.py          # 当前树，应全过
    python tools/ai/test_ga_multipass.py --old    # 用 OLD_REV（修前 integrate-20261014）的机动台规划器跑多轮门，应失败

内容：
1. 机动台闭环（tools/ai/tac_viewer.html 的 taov_flight_model / tac_planner / ga_planner / ga_sim，TAOV 0.7.21 飞控律）连续跑到 ≥ 6 轮：
   静止地面玩家、走动玩家、静止 / 移动 VS 车、站在静止 / 移动 VS 船上的玩家、S-25O 型打玩家；三种条件：标称、
   S1"盘旋偏紧 + 脱离多爬"（ORBIT_RADIUS 650、EGRESS_CLIMB 0.45：代表游戏里拉开 / 盘旋没按计划飞）、S2"脱离多爬"（EGRESS_CLIMB 0.5）。
   每轮记进入俯冲时高出目标、水平距、视线俯角、偏机头、速度，400 m 处高度 / 航迹角，开火 tick，落点（test_ga_aim 的
   Python 弹道替身照游戏公式飞；"新"= GaBallistics 解的方向，"旧"= JH-1 以前的直线瞄法 / 机炮沿机头），结束原因。
   门：前 6 轮每轮火箭 ≥ 5 发（S-25O 型 4 发）、机炮 ≥ 20 tick；每轮落点离打击点中位 ≤ max(3 m, 2 × 第 1 轮)；第 2 轮起进入视线俯角 ≤ ENTRY_MAX + 1°。
2. 修前复现（总是跑，读 OLD_REV 的机动台）：S1 下第 1 轮正常、第 2 轮起视线俯角 > 35°，旧瞄法机炮落点偏远（"打高"）、第 3 轮起一发不打。
3. 只改了对地机俯冲族的盘旋：同一批随机局面（test_ga_planner.random_case + 定向局面）旧 / 新机动台规划器逐项比较，只在
   "俯冲族、非编队等待、盘旋分支"上不同；JDAM / 高阻弹 / 核弹 / 编队等待完全相同（Java = 机动台由 test_ga_planner 对拍）。
4. GaAgmStock（AGM 按时间逐发补回）：javac 编译跑规则；接线检查（GaPilot / GaCommands / GaDriver）。
5. 新常量 Java = 机动台；变异（≥ 4）：每个变异必须让上面某条门 FAIL。
NOT_RUN：VS 物理与控制学舵面的真实气动、游戏运行时；游戏内按任务卡 docs/ai/tasks/2026-10-29-jh2-multipass.md 第 4 段测。
"""
import json
import math
import random
import re
import shutil
import subprocess
import sys
import tempfile
import types
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
ROOT = HERE.parents[1]
OLD_REV = '996b2d94'
OLD = '--old' in sys.argv
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
VIEWER = ROOT / 'tools/ai/tac_viewer.html'

_argv = sys.argv
sys.argv = [sys.argv[0]]
import test_ga_aim as AIM  # noqa: E402  (its flyers and harness; it reads the current tree)
sys.argv = _argv
# test_ga_planner runs its checks at import: take only its definitions (random_case, targeted, JS_DRIVER, PIC, MODES, close)
_tgp = (HERE / 'test_ga_planner.py').read_text(encoding='utf-8')
TGP = types.ModuleType('test_ga_planner_defs')
TGP.__file__ = str(HERE / 'test_ga_planner.py')
exec(compile(_tgp[:_tgp.index('\nrun()\n')], TGP.__file__, 'exec'), TGP.__dict__)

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


def git_show(rel):
    r = subprocess.run(['git', '-C', str(ROOT), 'show', f'{OLD_REV}:{rel}'], capture_output=True, text=True, encoding='utf-8')
    return r.stdout if r.returncode == 0 else ''


def block(text, name):
    m = re.search(r'// BEGIN %s\n(.*?)// END %s' % (name, name), text, re.S)
    return m.group(0) if m else None


# ---------------------------------------------------------------- 1 closed loop, pass by pass
SCENES = {
    'player': "[{kind:'player', p:[200,1,2500], v:[0,0,0], hits:0}]",
    'walker': "[{kind:'player', p:[200,1,2500], v:[3.2,0,2.4], hits:0}]",
    'car': "[{kind:'ship', p:[150,3,3500], v:[0,0,0], hits:0}]",
    'car_moving': "[{kind:'ship', p:[150,3,3500], v:[0,0,6], hits:0}]",
    'on_ship': "[{kind:'player', p:[200,4,2500], v:[0,0,0], hits:0}]",
    'on_ship_moving': "[{kind:'player', p:[200,4,2500], v:[-4,0,3], hits:0}]",
    'heavy_player': "[{kind:'player', p:[200,1,2500], v:[0,0,0], hits:0}]",
}
STRESS = {'nominal': {}, 'S1': {'ORBIT_RADIUS': 650, 'EGRESS_CLIMB': 0.45}, 'S2': {'EGRESS_CLIMB': 0.5}}
SECONDS = 420
HOOK = 'const nose = TAOV.noseOf(s);'
LOG_JS = r'''
if (globalThis.LOG) globalThis.LOG.push({t, phase: mem.phase, was: wasPhase, p: s.p.slice(), v: s.v.slice(), nose: nose.slice(), tp: cur ? cur.p.slice() : null,
  tv: cur ? cur.v.slice() : null, kind: cur ? cur.kind : null, fr: !!c.fireRockets && k - lastRocket >= ROCKET_EVERY, fg: !!c.fireGun,
  fh: heavyOn && !!c.fireHeavy && !!c.heavyAim && heavyLeft > 0 && k - lastHeavy >= HEAVY_GAP, hl: heavyLeft, why: c.why});
'''


def sim_js(viewer, runs):
    blocks = [block(viewer, n) for n in ('taov_flight_model', 'tac_planner', 'ga_planner', 'ga_sim')]
    if None in blocks or HOOK not in blocks[3]:
        return None
    sim = blocks[3].replace(HOOK, HOOK + LOG_JS, 1)
    driver = ['const OUT = {};']
    for key, scene, stress in runs:
        heavy = 'true' if scene.startswith('heavy') else 'false'
        driver.append('{ const C0 = Object.assign({}, GA.C); Object.assign(GA.C, %s); GASIM.SCENES.__t = { heavy: %s, targets: () => %s };'
                      ' globalThis.LOG = []; GASIM.run({ scene: "__t", seconds: %d }); OUT[%s] = globalThis.LOG; globalThis.LOG = null;'
                      ' for (const k in GA.C) GA.C[k] = C0[k]; }' % (json.dumps(stress), heavy, SCENES[scene], SECONDS, json.dumps(key)))
    driver.append('console.log(JSON.stringify(OUT));')
    return '\n'.join(blocks[:3]) + '\n' + sim + '\n' + '\n'.join(driver)


def run_sim(viewer, runs, tmp):
    js = sim_js(viewer, runs)
    if js is None:
        return None
    f = tmp / ('loop_%d.js' % abs(hash(js)))
    f.write_text(js, encoding='utf-8')
    r = subprocess.run([shutil.which('node'), str(f)], capture_output=True, text=True, encoding='utf-8')
    if r.returncode != 0:
        print(r.stderr[-1500:])
        return None
    return json.loads(r.stdout)


def ln(a):
    return math.sqrt(sum(x * x for x in a))


def sub(a, b):
    return [a[i] - b[i] for i in range(3)]


def passes_of(log, scene):
    out, cur = [], None
    for e in log:
        if e['phase'] == 'DIVE' and e['was'] != 'DIVE' and e['tp']:
            rel = sub(e['tp'], e['p'])
            rh = math.hypot(rel[0], rel[2])
            n = e['nose']
            off = math.degrees(math.acos(max(-1.0, min(1.0, (n[0] * rel[0] + n[2] * rel[2]) / max(1e-9, math.hypot(n[0], n[2]) * rh)))))
            cur = {'t': e['t'], 'above': -rel[1], 'rh': rh, 'los': math.degrees(math.atan2(-rel[1], rh)), 'off': off, 'v': ln(e['v']),
                   'shots': [], 'rockets': 0, 'gun': 0, 'heavy': 0, 'end': None, 'at400': None}
            out.append(cur)
        if cur is not None and e['phase'] == 'DIVE':
            r = ln(sub(e['tp'], e['p']))
            if cur['at400'] is None and r <= 400:
                cur['at400'] = (e['p'][1] - e['tp'][1], math.degrees(math.atan2(e['v'][1], math.hypot(e['v'][0], e['v'][2]))))
            player = e['kind'] == 'player'
            for w, on in (('r', e['fr']), ('g', e['fg']), ('h', e['fh'])):
                if not on:
                    continue
                cur['rockets' if w == 'r' else 'gun' if w == 'g' else 'heavy'] += 1
                cur['shots'].append({'own': e['p'], 'vel': e['v'], 'nose': e['nose'], 'tpos': e['tp'], 'tvel': e['tv'],
                                     'seenOld': AIM.SERVER_STAND if player else e['tv'], 'seenNew': e['tv'], 't': e['t'], 'heavy': e['hl'],
                                     'kind': e['kind'], 'kind_w': w, 'scene': scene})
        if cur is not None and e['was'] == 'DIVE' and e['phase'] != 'DIVE':
            cur['end'] = (ln(sub(e['tp'], e['p'])) if e['tp'] else 0, e['why'])
            cur = None
    return out


def med(xs):
    xs = sorted(xs)
    return xs[len(xs) // 2] if xs else float('nan')


def land_all(passes, out, tmp):
    """Each pass's shots flown by test_ga_aim's copy of the game's laws: median miss from the strike point and from the target, mean along
    (+ = long, past the target along the run in) for the new (GaBallistics) and the old (pre-JH-1) aim; gun 'quiet' counts."""
    shots = [s for p in passes for s in p['shots']]
    res = AIM.run_harness(out, AIM.prepare(shots), tmp) if shots else []
    k = 0
    for p in passes:
        n = len(p['shots'])
        ev = AIM.evaluate(p['shots'], res[k:k + n])
        k += n
        for which in ('new', 'old'):
            xs = [x for w in 'rhg' for x in ev[w][which] if isinstance(x, tuple)]
            gun = [x for x in ev['g'][which] if isinstance(x, tuple)]
            p[which] = {'strike': med([x[0] for x in xs]), 'target': med([x[1] for x in xs]),
                        'gunAlong': sum(x[2] for x in gun) / len(gun) if gun else float('nan'), 'n': len(xs),
                        'quiet': sum(1 for x in ev['g'][which] if x == 'quiet')}


def table(name, passes):
    print(f'  {name}')
    print('   轮 | 进入:高出目标 水平 m 俯角 偏机头 速度 | 400 m:高 航迹角 | 火箭 S25 炮tick | 新:离打击点/离目标 | 旧:离打击点/机炮纵向(+远) | 结束')
    for i, p in enumerate(passes):
        a4 = p['at400'] or (float('nan'), float('nan'))
        nw, od = p.get('new', {}), p.get('old', {})
        end = p['end'] or (float('nan'), '')
        print(f"   {i + 1:2d} | {p['above']:6.0f} {p['rh']:5.0f} {p['los']:5.1f}° {p['off']:5.1f}° {p['v']:4.0f} | {a4[0]:5.0f} {a4[1]:6.1f}° | "
              f"{p['rockets']:3d} {p['heavy']:3d} {p['gun']:4d} | {nw.get('strike', float('nan')):5.1f}/{nw.get('target', float('nan')):5.1f} | "
              f"{od.get('strike', float('nan')):5.1f}/{od.get('gunAlong', float('nan')):+6.1f} | {end[0]:.0f} m {end[1][:14]}")


def gate(passes, scene, entry_max_deg):
    """Every one of the first six passes fires its weapons with pass-1-like misses; returns the reasons it fails (empty = pass)."""
    bad = []
    if len(passes) < 6:
        bad.append(f'只跑了 {len(passes)} 轮')
    p1 = passes[0] if passes else None
    for i, p in enumerate(passes[:6]):
        heavy = scene.startswith('heavy')
        if heavy and p['heavy'] < 4 or not heavy and p['rockets'] < 5 or p['gun'] < 20:
            bad.append(f"第 {i + 1} 轮开火不足（火箭 {p['rockets']} S-25O {p['heavy']} 炮 {p['gun']} tick）")
        lim = max(3.0, 2 * p1['new']['strike']) if p1 and p1.get('new') and math.isfinite(p1['new']['strike']) else 3.0
        if not (p.get('new') and p['new']['strike'] <= lim):
            bad.append(f"第 {i + 1} 轮落点离打击点中位 {p.get('new', {}).get('strike', float('nan')):.1f} m > {lim:.1f}")
        if i > 0 and p['los'] > entry_max_deg + 1:
            bad.append(f"第 {i + 1} 轮进入俯角 {p['los']:.1f}° > {entry_max_deg + 1:.0f}°")
    return bad


def multipass(viewer, tmp, out, label, show=True, only=None):
    runs = [(f'{sc}/{st}', sc, STRESS[st]) for sc in SCENES for st in STRESS if only is None or (sc, st) in only]
    res = run_sim(viewer, runs, tmp)
    if res is None:
        return None
    em = const_js(viewer, 'ENTRY_MAX')
    entry_max = math.degrees(em) if em is not None else 30.0
    result = {}
    for key, sc, _ in runs:
        ps = passes_of(res[key], sc)
        land_all(ps, out, tmp)
        if show:
            table(f'{label} {key}', ps)
        result[key] = (ps, gate(ps, sc, entry_max))
    return result


def const_js(viewer, name):
    g = block(viewer, 'ga_planner') or ''
    m = re.search(r'\b%s: ([-0-9.]+)( \* DEG)?' % name, g)
    if not m:
        return None
    return float(m.group(1)) * (math.pi / 180 if m.group(2) else 1)


def const_java(java, name):
    m = re.search(r'\b%s = ([-0-9.]+)( \* DEG)?' % name, java)
    if not m:
        return None
    return float(m.group(1)) * (math.pi / 180 if m.group(2) else 1)


# ---------------------------------------------------------------- 3 old / new planner on the same pictures
def planner_outputs(viewer, cases, tmp):
    tac, ga = block(viewer, 'tac_planner'), block(viewer, 'ga_planner')
    data = tmp / 'cases.txt'
    data.write_text('\n'.join(' '.join(repr(float(x)) for x in pic + mem) for pic, mem in cases), encoding='utf-8')
    js = tmp / ('drive_%d.js' % abs(hash(ga)))
    js.write_text(tac + ga + TGP.JS_DRIVER % json.dumps(TGP.MODES), encoding='utf-8')
    r = subprocess.run([shutil.which('node'), str(js), str(data)], capture_output=True, text=True, encoding='utf-8')
    return json.loads(r.stdout) if r.returncode == 0 else None


def isolation(new_viewer, old_viewer, tmp):
    # Isolate the JH-2 orbit change under the same current bomb physics. The
    # untouched historical viewer still reproduces the original multipass bug
    # in run(); changing drag is not a change to the orbit rules checked here.
    bb_pattern = r'\bconst BB = \{[^}]+\};'
    current_bb = re.findall(bb_pattern, new_viewer)
    if len(current_bb) != 1 or len(re.findall(bb_pattern, old_viewer)) != 1:
        check(False, '盘旋隔离对照：旧 / 新规划器各有一份完整 BB 物理常量')
        return
    old_viewer = re.sub(bb_pattern, lambda _: current_bb[0], old_viewer, count=1)
    # Compare dive-orbit logic at identical route and release settings.
    for key in ('HOLD_RANGE', 'JDAM_EXTEND', 'JDAM_ORBIT', 'BOMB_GATE', 'BOMB_LEVEL'):
        pattern = rf'\b{key}: [0-9]+'
        value, = re.findall(pattern, new_viewer)
        old_viewer, count = re.subn(pattern, value, old_viewer)
        assert count == 1, key
    # The pre-GA-8 viewer released even after overshooting a slot. Use the
    # same release window on both sides of this orbit-only comparison.
    start = new_viewer.index('        const n = p.stick > 0')
    old_start = old_viewer.index('        const imp = impact(p, BB.HIGH);')
    stop = '        return c;'
    old_viewer = (old_viewer[:old_start] + new_viewer[start:new_viewer.index(stop, start)]
                  + old_viewer[old_viewer.index(stop, old_start):])
    rng = random.Random(1029)
    cases = [TGP.random_case(rng) for _ in range(2500)] + TGP.targeted()
    a, b = planner_outputs(old_viewer, cases, tmp), planner_outputs(new_viewer, cases, tmp)
    if a is None or b is None:
        check(False, '旧 / 新机动台规划器能在 node 下跑')
        return
    P = TGP.PIC
    diff, outside, low_or_hold = 0, [], 0
    for i, (x, y) in enumerate(zip(a, b)):
        pic = cases[i][0]
        lowh = pic[P.index('jdam')] or pic[P.index('bomb')] or pic[P.index('nuke')] or pic[P.index('hold')]
        low_or_hold += 1 if lowh else 0
        if TGP.close(x, y):
            continue
        diff += 1
        if lowh or 'ORBIT' not in (x['mode'], y['mode']):
            outside.append(i)
    check(diff > 20 and not outside, f'旧 / 新规划器 {len(cases)} 个局面：{diff} 个不同，全在俯冲族非编队等待的盘旋分支'
          + ('' if not outside else f'；分支外不同 {len(outside)} 个，首个 #{outside[0]}: {a[outside[0]]} vs {b[outside[0]]}'))
    check(low_or_hold > 300 and not outside, f'其中 JDAM / 高阻弹 / 核弹 / 编队等待局面 {low_or_hold} 个，统一投弹与航线参数后无额外差异')


# ---------------------------------------------------------------- 4 AGM refill
AGM_HARNESS = r"""
package com.yourname.radaraddon.ai.tac;
public class GaAgmHarness {
 public static void main(String[] a) {
  StringBuilder o = new StringBuilder("{");
  GaAgmStock s = new GaAgmStock();
  o.append("\"start\":").append(s.rounds).append(",\"every\":").append(GaAgmStock.every());
  for (int i = 0; i < 8; i++) s.take();
  o.append(",\"empty\":").append(s.rounds).append(",\"take0\":").append(s.take());
  for (int i = 0; i < 20 * 120; i++) s.tick(GaMode.DIVE, 0.05);
  o.append(",\"dive120\":").append(s.rounds);
  for (GaMode m : new GaMode[]{GaMode.LOFT, GaMode.UTURN, GaMode.TOSS}) for (int i = 0; i < 20 * 60; i++) s.tick(m, 0.05);
  o.append(",\"passOnly\":").append(s.rounds);
  int t19 = 0; for (int i = 0; i < 20 * 19; i++) s.tick(GaMode.EGRESS, 0.05);
  o.append(",\"egress19\":").append(s.rounds);
  for (int i = 0; i < 20 * 2; i++) s.tick(GaMode.ORBIT, 0.05);
  o.append(",\"orbit21\":").append(s.rounds);
  // a pass in between keeps the part-second: 1 s left over + 10 s egress, 30 s dive, 9 s orbit = one more round
  for (int i = 0; i < 20 * 10; i++) s.tick(GaMode.EGRESS, 0.05);
  for (int i = 0; i < 20 * 30; i++) s.tick(GaMode.DIVE, 0.05);
  for (int i = 0; i < 20 * 9; i++) s.tick(GaMode.ORBIT, 0.05);
  o.append(",\"split\":").append(s.rounds);
  for (int i = 0; i < 20 * 20; i++) s.tick(GaMode.ORBIT, 0.05);
  o.append(",\"split2\":").append(s.rounds);
  int came = 0; for (int i = 0; i < 20 * 1000; i++) if (s.tick(GaMode.ORBIT, 0.05)) came++;
  o.append(",\"full\":").append(s.rounds).append(",\"came\":").append(came).append(",\"clockFull\":").append(s.clock);
  boolean set10 = GaAgmStock.setEvery(10), set0 = GaAgmStock.setEvery(0), setNaN = GaAgmStock.setEvery(Double.NaN), setBig = GaAgmStock.setEvery(4000);
  o.append(",\"set10\":").append(set10).append(",\"set0\":").append(set0).append(",\"setNaN\":").append(setNaN).append(",\"setBig\":").append(setBig).append(",\"every10\":").append(GaAgmStock.every());
  GaAgmStock q = new GaAgmStock(); q.take(); q.take();
  int k10 = 0; for (int i = 0; i < 20 * 10; i++) q.tick(GaMode.EGRESS, 0.05);
  o.append(",\"ten\":").append(q.rounds);
  GaAgmStock.reset();
  o.append(",\"reset\":").append(GaAgmStock.every()).append("}");
  System.out.println(o);
 }
}
"""


def agm_rules(stock_src, tmp):
    d = tmp / ('agm_%d' % abs(hash(stock_src)))
    (d / 'src').mkdir(parents=True, exist_ok=True)
    (d / 'src/GaAgmStock.java').write_text(stock_src, encoding='utf-8')
    (d / 'src/GaMode.java').write_text((SRC / 'ai/tac/GaMode.java').read_text(encoding='utf-8'), encoding='utf-8')
    (d / 'src/GaAgmHarness.java').write_text(AGM_HARNESS, encoding='utf-8')
    r = subprocess.run([shutil.which('javac'), '-encoding', 'UTF-8', '-proc:none', '-nowarn', '-d', str(d / 'out')] + [str(x) for x in (d / 'src').glob('*.java')],
                       capture_output=True, text=True, encoding='utf-8')
    if r.returncode != 0:
        return None, r.stderr[-800:]
    env = {k: v for k, v in __import__('os').environ.items() if k != 'JAVA_TOOL_OPTIONS'}
    r = subprocess.run([shutil.which('java'), '-cp', str(d / 'out'), 'com.yourname.radaraddon.ai.tac.GaAgmHarness'], capture_output=True, text=True, env=env)
    return (json.loads(r.stdout), None) if r.returncode == 0 else (None, r.stderr[-800:])


def agm_ok(j):
    """The refill rule: 8 rounds, none back in a pass, one every 20 s out of it (egress / orbit), the part kept
    through a pass, never more than 8 (the clock stops when full), the interval settable within [1, 3600] s and back to 20 on reset."""
    if j is None:
        return ['未运行']
    want = {'start': 8, 'every': 20.0, 'empty': 0, 'take0': False, 'dive120': 0, 'passOnly': 0, 'egress19': 0, 'orbit21': 1, 'split': 2, 'split2': 3,
            'full': 8, 'came': 5, 'clockFull': 0.0, 'set10': True, 'set0': False, 'setNaN': False, 'setBig': False, 'every10': 10.0, 'ten': 7, 'reset': 20.0}
    return [f'{k}={j.get(k)}（应 {v}）' for k, v in want.items() if j.get(k) != v]


def agm_wiring():
    pilot = (SRC / 'ai/tac/GaPilot.java').read_text(encoding='utf-8')
    cmd = (SRC / 'ai/tac/GaCommands.java').read_text(encoding='utf-8')
    drv = (SRC / 'ai/tac/GaDriver.java').read_text(encoding='utf-8')
    stock = (SRC / 'ai/tac/GaAgmStock.java').read_text(encoding='utf-8')
    check('AGM_ROUNDS = 8,' in pilot and 'ROUNDS = 8;' in stock, 'GaPilot.AGM_ROUNDS = GaAgmStock.ROUNDS = 8（AGM 仍是 8 发，不是无限）')
    check('REFILL_IDLE' not in pilot and 'agm.tick(memory.phase, c.mode, 1 / 20.0)' in pilot and 'agm.take();' in pilot and 'p.agm = jdam || bomb || nuke ? 0 : agm.rounds;' in pilot,
          'GaPilot：AGM 改由 GaAgmStock 每 tick 按本机阶段补（去掉"30 秒无目标补满"），发射扣 1')
    check('Commands.literal("agm_refill")' in cmd and 'GaAgmStock.setEvery(seconds)' in cmd and 'GaAgmStock.reset();' in drv,
          '`/radar_ai strike agm_refill [秒]` 查看 / 设置补弹间隔，停服恢复默认')
    check('import net.minecraft' not in stock and 'public final class GaAgmStock' in stock, 'GaAgmStock：纯规则顶层类，无 Minecraft 类型')
    check('passLog(l, p, wasPhase, c);' in pilot and '轮转入：高出目标' in pilot and '轮结束：火箭' in pilot,
          '`strike show` 记每轮转入几何（高出目标 / 水平距 / 俯角 / 偏机头）与本轮火箭、炮弹数和结束原因')


# ---------------------------------------------------------------- run
NEW_CONSTS = ('ENTRY_LOS', 'ENTRY_MAX', 'ORBIT_FLOOR', 'ORBIT_K', 'ORBIT_SINK', 'ENTRY_WAIT')


def parity(java, viewer):
    bad = [(n, const_java(java, n), const_js(viewer, n)) for n in NEW_CONSTS
           if const_java(java, n) is None or const_js(viewer, n) is None or abs(const_java(java, n) - const_js(viewer, n)) > 1e-12]
    return bad


def run():
    if not shutil.which('node') or not shutil.which('javac'):
        check(False, 'node 与 javac 可用')
        return
    old_viewer = git_show('tools/ai/tac_viewer.html')
    new_viewer = old_viewer if OLD else VIEWER.read_text(encoding='utf-8')
    java = git_show('src/main/java/com/yourname/radaraddon/ai/tac/GaPlanner.java') if OLD else (SRC / 'ai/tac/GaPlanner.java').read_text(encoding='utf-8')
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        out, err = AIM.compile_harness(tmp, True)
        check(out is not None, '落点替身（test_ga_aim 的 GaBallistics 桩）编译' + ('' if out else ': ' + str(err)))
        if out is None:
            return
        # 2 the report, reproduced on the old planner
        rep = multipass(old_viewer, tmp, out, '修前', only={('player', 'S1'), ('player', 'nominal')})
        ps = rep['player/S1'][0] if rep else []
        if len(ps) >= 6:
            late = [p['rockets'] + p['gun'] for p in ps[3:6]]
            long2, long3 = ps[1]['old']['gunAlong'], ps[2]['old']['gunAlong']
            los = ', '.join(f"{p['los']:.0f}" for p in ps[1:6])
            check(ps[0]['rockets'] >= 5 and ps[0]['gun'] >= 20 and ps[0]['los'] < 20 and all(p['los'] > 35 for p in ps[1:6]) and all(p['rockets'] == 0 for p in ps[1:6])
                  and long2 > 20 and ps[1]['new']['n'] > 0 and ps[2]['new']['n'] == 0 and ps[2]['new']['quiet'] > 0 and all(n == 0 for n in late),
                  f'修前复现（S1）：第 1 轮从进场 {ps[0]["los"]:.0f}° 俯冲照常开火；第 2–6 轮进入俯角 {los}°（> DIVE_MAX 35°）一发火箭都没有；'
                  f'第 2 轮机炮：JH-1 前沿机头打平均偏远 {long2:+.0f} m（"打高"），JH-1 后照解算方向打；第 3 轮：JH-1 前偏远 {long3:+.0f} m，'
                  f'JH-1 后解算方向偏机头 > 8° 全部静默（{ps[2]["new"]["quiet"]} tick）；第 4–6 轮开火门一次都没开 {late}')
        else:
            check(False, f'修前复现：只跑了 {len(ps)} 轮')
        nom = rep['player/nominal'][0] if rep else []
        check(len(nom) >= 6 and not rep['player/nominal'][1],
              '修前标称条件（平地、飞控律照计划飞）6 轮都开火：离线台平地不出问题，问题在盘旋→转入几何没有余量（S1/S2 把它推过边缘）')
        # 1 multipass gate on this tree
        res = multipass(new_viewer, tmp, out, '修后' if not OLD else '本树(--old)')
        if res is None:
            check(False, '闭环机动台能跑')
            return
        for key, (ps, bad) in res.items():
            check(not bad, f'多轮一致 {key}：{len(ps)} 轮，前 6 轮每轮开火、落点与第 1 轮同量级、进入俯角受控' + ('' if not bad else '：' + '；'.join(bad[:3])))
        # 3 nothing else changed
        if not OLD:
            isolation(new_viewer, old_viewer, tmp)
        # 5 constants
        bad = parity(java, new_viewer)
        check(not bad, 'JH-2 新常量 Java = 机动台：' + ', '.join(NEW_CONSTS) + ('' if not bad else f'：{bad}'))
        # 4 AGM
        stock = '' if OLD else (SRC / 'ai/tac/GaAgmStock.java').read_text(encoding='utf-8')
        j, e = agm_rules(stock, tmp) if stock else (None, 'GaAgmStock 不存在')
        bad = agm_ok(j)
        check(not bad, 'AGM 补弹：8 发上限、俯冲中不补、脱离 / 盘旋 / 巡逻 / 进场每 20 s 补 1 发、跨轮保留零头、满了停钟、间隔可设 [1, 3600] s、停服恢复 20 s'
              + ('' if not bad else '：' + '；'.join(bad[:4]) + (f' {e}' if e else '')))
        if not OLD:
            agm_wiring()
            mutations(new_viewer, java, stock, tmp, out)


def mutations(viewer, java, stock, tmp, out):
    """Each mutation must make one of the gates above fail."""
    stress = {('player', 'S1'), ('car_moving', 'S1'), ('player', 'S2')}

    def gate_fails(v):
        r = multipass(v, tmp, out, '', show=False, only=stress)
        return r is None or any(bad for _, bad in r.values())

    muts = [
        ('机动台 ORBIT_SINK 0.35 → 0（盘旋只升不降，脱离多爬就一直高）', lambda: gate_fails(viewer.replace('ORBIT_SINK: 0.35', 'ORBIT_SINK: 0', 1))),
        ('机动台 ORBIT_K 0.004 → 0（盘旋不调高度）', lambda: gate_fails(viewer.replace('ORBIT_K: 0.004', 'ORBIT_K: 0', 1))),
        ('机动台 orbitHold 换回旧的 hold(agl, ORBIT_AGL)（盘旋高度不对目标）',
         lambda: gate_fails(viewer.replace(': orbitHold(p, rh);', ': hold(p.agl, C.ORBIT_AGL);', 1))),
        ('机动台 ENTRY_LOS 25° → 34°（与 Java 不一致）', lambda: bool(parity(java, viewer.replace('ENTRY_LOS: 25 * DEG', 'ENTRY_LOS: 34 * DEG', 1)))),
        ('Java ENTRY_MAX 65° → 67°（与机动台不一致）', lambda: bool(parity(java.replace('ENTRY_MAX = 65 * DEG', 'ENTRY_MAX = 67 * DEG', 1), viewer))),
        ('GaAgmStock 俯冲中也补弹', lambda: bool(agm_ok(agm_rules(stock.replace('return phase == GaMode.EGRESS', 'return phase == GaMode.DIVE || phase == GaMode.EGRESS', 1), tmp)[0]))),
        ('GaAgmStock 默认 20 s → 30 s', lambda: bool(agm_ok(agm_rules(stock.replace('DEFAULT_EVERY = 20', 'DEFAULT_EVERY = 30', 1), tmp)[0]))),
        ('GaAgmStock 满了不停钟（补到 9 发）', lambda: bool(agm_ok(agm_rules(stock.replace('		if (rounds >= ROUNDS) {\n			rounds = ROUNDS;\n			clock = 0;\n			return false;\n		}\n', '', 1), tmp)[0]))),
    ]
    for name, fails in muts:
        check(fails(), f'变异 {name} → 门 FAIL')


if __name__ == '__main__':
    run()
    print(f'ga_multipass {passed} passed, {len(failed)} failed' + (f' (--old {OLD_REV})' if OLD else ''))
    sys.exit(1 if failed else 0)

