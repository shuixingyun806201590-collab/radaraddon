"""NB-1 诺顿投弹瞄准器：纯 Java 求解器离线测试 + 旧预测对照 + 变异测试。

    python tools/ai/test_norden_bombsight.py            # 当前树：应全过，再跑旧预测（应失败）与变异（每个都应失败）
    python tools/ai/test_norden_bombsight.py --quick    # 只跑当前树

做法：javac 编译纯类（munition/BombDrag、BombBallistics、BombReleaseKinematics、firecontrol/norden/*）与
tools/ai/norden-tests/NordenChecks.java（自己一份照游戏代码写的"逐 tick 真实实体"：VS 子步飞机、finishDrop 初速、
AbstractArrow+BombAero、tickLaunchNoclip），比求解器落点、自动投放落点、同步测速。
--legacy：预测换成旧的 BombBallistics.impact（只用载机速度、无挂架推离、无出膛 noclip 重力）——应失败，作为回归对照。
变异：把源码复制到临时目录逐条改一处，编译运行，必须 FAIL（变异被杀）。NOT_RUN：Minecraft/VS 运行时、渲染、网络。
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java'
PKG = 'com/yourname/radaraddon/'
FILES = [PKG + 'munition/BombDrag.java', PKG + 'munition/BombBallistics.java', PKG + 'munition/BombReleaseKinematics.java',
         PKG + 'munition/ClusterBombletKinematics.java', PKG + 'munition/ClusterHobFuze.java',
         PKG + 'firecontrol/norden/NordenBallistics.java', PKG + 'firecontrol/norden/NordenImpact.java',
         PKG + 'firecontrol/norden/NordenReleaseClock.java', PKG + 'firecontrol/norden/NordenSync.java',
         PKG + 'firecontrol/norden/NordenGround.java', PKG + 'firecontrol/norden/NordenCcip.java']
TEST = ROOT / 'tools/ai/norden-tests/NordenChecks.java'

MUTATIONS = [
    ('no age-0 END no-clip gravity', PKG + 'firecontrol/norden/NordenBallistics.java',
     'if (phase == PHASE_BLOCK_ENTITY && BombReleaseKinematics.noclipGravityAt(0)) v[1] -= BombReleaseKinematics.NOCLIP_GRAVITY;', ''),
    ('no-clip window one tick long', PKG + 'munition/BombReleaseKinematics.java', 'return age < NOCLIP_TICKS;', 'return age <= NOCLIP_TICKS;'),
    ('no no-clip gravity at all', PKG + 'munition/BombReleaseKinematics.java', 'NOCLIP_GRAVITY = 0.05;', 'NOCLIP_GRAVITY = 0.0;'),
    ('drag step at the height before the move', PKG + 'firecontrol/norden/NordenBallistics.java',
     '            x += v[0];\n            y = ny;\n            z += v[2];\n            BombBallistics.step(v, y, k0);',
     '            BombBallistics.step(v, y, k0);\n            x += v[0];\n            y = ny;\n            z += v[2];'),
    ('impact at the end of the tick segment', PKG + 'firecontrol/norden/NordenBallistics.java',
     'double f = Math.max(0, Math.min(1, (targetY - y) / v[1]));', 'double f = 1;'),
    ('no rack hang push', PKG + 'munition/BombReleaseKinematics.java', 'HANG_PUSH = 0.12;', 'HANG_PUSH = 0.0;'),
    ('no eject push', PKG + 'munition/BombReleaseKinematics.java', 'EJECT_DOWN = 0.32;', 'EJECT_DOWN = 0.0;'),
    ('no inherited-speed cap', PKG + 'munition/BombReleaseKinematics.java', 'if (s2 > SPEED_CAP * SPEED_CAP) {', 'if (false) {'),
    ('release a tick early', PKG + 'firecontrol/norden/NordenReleaseClock.java', 'if (ttg <= 0.5 && ', 'if (ttg <= 1.5 && '),
    ('lead sign', PKG + 'firecontrol/norden/NordenReleaseClock.java', 'double ttg = along / step - lead;', 'double ttg = along / step + lead;'),
    ('sync ground velocity sign', PKG + 'firecontrol/norden/NordenSync.java', 'vx = -sx; vz = -sz;', 'vx = sx; vz = sz;'),
    ('sync uses the slant offset', PKG + 'firecontrol/norden/NordenSync.java', 'double k = height / -ly;', 'double k = height;'),
    ('cross-track sign', PKG + 'firecontrol/norden/NordenReleaseClock.java', 'double cross = ex * -az + ez * ax;', 'double cross = ex * az - ez * ax;'),
    ('drag class ignored (vacuum)', PKG + 'firecontrol/norden/NordenBallistics.java', 'BombBallistics.step(v, y, k0);', 'BombBallistics.step(v, y, 0);'),
    ('terrain: ground tested only at the segment end', PKG + 'firecontrol/norden/NordenBallistics.java',
     'int n = Math.max(1, (int) Math.ceil(len / GROUND_STEP));', 'int n = 1;'),
    ('terrain: ground read under the spawn only', PKG + 'firecontrol/norden/NordenBallistics.java',
     'double h = g.at(x, z);', 'double h = g.at(0, 0);'),
    ('terrain: no bisection', PKG + 'firecontrol/norden/NordenBallistics.java',
     'for (int it = 0; it < 12; it++) {', 'for (int it = 0; it < 0; it++) {'),
    ('CCIP: packet release taken as a block-entity tick release', PKG + 'firecontrol/norden/NordenCcip.java',
     'PHASE = NordenBallistics.PHASE_BEFORE_ENTITIES;', 'PHASE = NordenBallistics.PHASE_BLOCK_ENTITY;'),
    ('CCIP: cluster burst one tick early', PKG + 'firecontrol/norden/NordenBallistics.java',
     ': age >= burstAge)) {', ': age >= burstAge - 1)) {'),
    ('cluster: aim at the burst point in the air (R13, before bomblets fell)', PKG + 'firecontrol/norden/NordenCcip.java',
     'return bombletCentre(canister, ground, fallback, estimated);', 'return canister;'),
    ('cluster bomblets: no horizontal damping', PKG + 'munition/ClusterBombletKinematics.java', 'DAMP = .99,', 'DAMP = 1.0,'),
    ('cluster bomblets: start at the burst point, not its mean height', PKG + 'firecontrol/norden/NordenCcip.java',
     'y = burst.y + ClusterBombletKinematics.BURST_DY / 2,', 'y = burst.y,'),
    ('HOB: no arming delay', PKG + 'munition/ClusterHobFuze.java', 'if (age < ARM_TICKS) return false;', ''),
    ('HOB: absolute height instead of height above ground', PKG + 'munition/ClusterHobFuze.java',
     'return y - groundY <= hob;', 'return y <= hob;'),
    ('HOB: no timer fallback without ground', PKG + 'munition/ClusterHobFuze.java',
     'if (Double.isNaN(groundY)) return age >= TIMER_TICKS;', 'if (Double.isNaN(groundY)) return false;'),
    ('HOB: solver ignores the height (timer)', PKG + 'firecontrol/norden/NordenBallistics.java',
     '(hob > 0 ? com.yourname.radaraddon.munition.ClusterHobFuze.opens(age, y, ground.at(x, z), hob)', '(false ? null'),
    ('HOB: spread reach without damping', PKG + 'munition/ClusterHobFuze.java',
     'return eject(hob) * (1 - Math.pow(d, Math.max(0, ticks))) / (1 - d);', 'return eject(hob) * Math.max(0, ticks);'),
]


def run(tree, legacy=False):
    out = Path(tempfile.mkdtemp(prefix='nb1_cls_'))
    try:
        srcs = [str(tree / f) for f in FILES] + [str(TEST)]
        c = subprocess.run(['javac', '-nowarn', '-d', str(out)] + srcs, capture_output=True, text=True)
        if c.returncode != 0:
            return 2, c.stderr[-2000:]
        cmd = ['java', '-cp', str(out)] + (['-Dnorden.legacy=true'] if legacy else []) + ['NordenChecks']
        r = subprocess.run(cmd, capture_output=True, text=True, timeout=600)
        return r.returncode, r.stdout
    finally:
        shutil.rmtree(out, ignore_errors=True)


def last(text, n=14):
    return '\n'.join([l for l in text.splitlines() if not l.startswith('FAIL ') or 'FAIL ' == l[:5] and l.count('/') == 1][-n:])


def main():
    code, out = run(SRC)
    print(last(out, 16))
    ok = code == 0
    print('current tree:', 'PASS' if ok else 'FAIL')
    if '--quick' in sys.argv:
        return 0 if ok else 1
    code_l, out_l = run(SRC, legacy=True)
    fails = [l for l in out_l.splitlines() if l.startswith('FAIL ') and '/' not in l[:12]]
    summary = out_l.strip().splitlines()[-1] if out_l.strip() else ''
    print(f'legacy predictor: exit={code_l} {summary} (expected FAIL); first: {fails[0] if fails else "-"}')
    for l in out_l.splitlines():
        if l.startswith(('A predicted', 'B single', 'C stick', 'H CCIP flat', 'H CCIP hills')):
            print('  legacy', l)
    legacy_ok = code_l == 1
    killed = 0
    for name, rel, old, new in MUTATIONS:
        tmp = Path(tempfile.mkdtemp(prefix='nb1_mut_'))
        try:
            for f in FILES:
                dst = tmp / f
                dst.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy(SRC / f, dst)
            p = tmp / rel
            s = p.read_text(encoding='utf-8')
            if s.count(old) < 1:  # a law written in two places (fall and onGround) is mutated in both
                print(f'MUTATION SETUP ERROR {name}: pattern not found')
                ok = False
                continue
            p.write_text(s.replace(old, new), encoding='utf-8')
            c, o = run(tmp)
            dead = c != 0
            killed += dead
            tail = o.strip().splitlines()[-1] if o.strip() else ''
            print(f'mutation {"KILLED" if dead else "SURVIVED"}: {name}  ({tail})')
        finally:
            shutil.rmtree(tmp, ignore_errors=True)
    print(f'mutations killed {killed}/{len(MUTATIONS)}')
    all_ok = ok and legacy_ok and killed == len(MUTATIONS)
    print('RESULT', 'PASS' if all_ok else 'FAIL')
    return 0 if all_ok else 1


if __name__ == '__main__':
    sys.exit(main())
