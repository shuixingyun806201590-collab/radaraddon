"""NG naval-gun reset (docs/ai/tasks/2026-10-26-naval-gun-reset-plan.md): N1/N2/N3/N5/D2/D3/N4 contracts.

Source contracts read the working tree; pure logic (recoil impulse, AP energy budget, ballistic calibration,
shake / sound falloff, barrel recoil curve, placeholder ring) is extracted from the REAL sources and compiled
with javac against tiny stubs.

  python tools/ai/test_naval_gun_reset.py          # must PASS
  python tools/ai/test_naval_gun_reset.py --old    # reads baseline 5aea2d02 instead; must FAIL

Does not claim Minecraft / CBC / VS runtime acceptance (mixin weaving, contraption assembly, rendering).
"""
from pathlib import Path
import math
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
JROOT = 'src/main/java/com/yourname/radaraddon/'
BASELINE = '5aea2d02'
OLD = '--old' in sys.argv
PASSED = []


def src(rel: str) -> str:
    path = rel if rel.startswith('src/') or rel.startswith('tools/') else JROOT + rel
    if OLD:
        out = subprocess.run(['git', 'show', BASELINE + ':' + path], cwd=ROOT, capture_output=True, text=True,
                             encoding='utf-8')
        return out.stdout if out.returncode == 0 else ''
    p = ROOT / path
    return p.read_text(encoding='utf-8') if p.exists() else ''


def check(cond, msg):
    if not cond:
        raise AssertionError(msg)
    PASSED.append(msg)


def strip_code(s: str) -> str:
    s = re.sub(r'"(?:\\.|[^"\\])*"', '""', s)
    s = re.sub(r'/\*.*?\*/', '', s, flags=re.S)
    s = re.sub(r'//[^\n]*', '', s)
    return re.sub(r'^package [\w.]+;', '', s.strip())


def method(s: str, start: str) -> str:
    i = s.find(start)
    if i < 0:
        return ''
    j = s.index('{', i)
    depth = 0
    for k in range(j, len(s)):
        if s[k] == '{':
            depth += 1
        elif s[k] == '}':
            depth -= 1
            if depth == 0:
                return s[i:k + 1]
    return ''


def constants(s: str, names) -> str:
    out = []
    for n in names:
        m = re.search(r'(public |private |protected )?static final (double|float|int|long) ' + n + r'\s*=[^;]+;', s)
        if not m:
            return ''
        out.append('static final ' + m.group(2) + ' ' + n + s[m.end(2) + len(n) + 1:m.end()])
    return '\n'.join(out)


def javac_run(name: str, files: dict, main: str):
    tmp = Path(tempfile.mkdtemp(prefix='ng-' + name + '-'))
    try:
        for rel, body in files.items():
            f = tmp / 'src' / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(body, encoding='utf-8')
        srcs = [str(p) for p in (tmp / 'src').rglob('*.java')]
        c = subprocess.run([shutil.which('javac'), '-encoding', 'UTF-8', '-d', str(tmp / 'out')] + srcs,
                           capture_output=True, text=True)
        if c.returncode != 0:
            return False, c.stderr[-1500:]
        r = subprocess.run([shutil.which('java'), '-cp', str(tmp / 'out'), main], capture_output=True, text=True)
        return r.returncode == 0, r.stdout + r.stderr
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


MTH = 'final class Mth { static double clamp(double v,double a,double b){return v<a?a:(v>b?b:v);} ' \
      'static float clamp(float v,float a,float b){return v<a?a:(v>b?b:v);} ' \
      'static int clamp(int v,int a,int b){return v<a?a:(v>b?b:v);} }\n'


# ---------------------------------------------------------------- N1
def n1():
    bridge = src('cannon/naval/NavalCbcBridge.java')
    check('public final class NavalCbcBridge' in bridge, 'N1: NavalCbcBridge exists (one reflection bridge)')
    mixins = {
        'mixin/cbc/MixinMountedBigCannonFire.java': ['pushPoce', 'popPoce', 'extraSpreadFromPoce', 'isAllNavalCannon',
                                                     'maxSafeStress', 'muzzleVelocity', 'onProjectileShot'],
        'mixin/cbc/MixinBigCannonNavalMunition.java': ['isNavalMunition', 'isNavalBlock'],
        'mixin/cbc/MixinCannonBehaviorNavalJoin.java': ['allowsJoin', 'isLiveLevel'],
    }
    for rel, methods in mixins.items():
        m = src(rel)
        names = set(re.findall(r'Class\.forName\(\s*"([\w.]+)"', m))
        check(names == {'com.yourname.radaraddon.cannon.naval.NavalCbcBridge'},
              'N1: %s reflects only NavalCbcBridge (%s)' % (rel, sorted(names)))
        check('com.yourname' not in strip_code(m), 'N1: %s has no hard radaraddon type reference' % rel)
        check('5_000_000_000L' in m and 'radar$retryAt' in m, 'N1: %s retries a failed resolve after 5 s' % rel)
        for name in methods:
            check('getMethod("%s"' % name in m, 'N1: %s resolves %s' % (rel, name))
            check(re.search(r'public static \w+ %s\(' % name, bridge), 'N1: bridge declares %s' % name)
    fire = src('mixin/cbc/MixinMountedBigCannonFire.java')
    res = method(fire, 'private static void radar$resolve')
    check('radar$resolved = true;' not in res.split('try {')[0], 'N1: fire mixin does not mark resolved before trying')

    ids = src('cannon/naval/NavalCannonIds.java')
    np = method(ids, 'public static boolean isNavalProjectile')
    check('getSimpleName' not in np and 'instanceof' in np and 'NavalFuzedShellProjectile' in np
          and 'NavalApShotProjectile' in np and 'NavalLandingPodProjectile' in np,
          'N1: isNavalProjectile is type based (no class-name string)')

    util = src('munitions/big_cannon/CbcSynchedData.java')
    check('public final class CbcSynchedData' in util and 'unreflectSpecial' in util, 'N1: CbcSynchedData top-level hook')
    for rel in ('munitions/big_cannon/NavalFuzedShellProjectile.java', 'munitions/big_cannon/NavalApShotProjectile.java',
                'munitions/big_cannon/NavalLandingPodProjectile.java'):
        s = src(rel)
        check('unreflectSpecial' not in s and 'getDeclaredFields' not in s, 'N1: %s no private reflection copy' % rel)
        check('CbcSynchedData.define(CBC_DEFINE_SYNCHED_DATA, this, this.entityData)' in s, 'N1: %s uses the shared hook' % rel)

    rec = src('cannon/naval/NavalCannonRecoil.java')
    consts = constants(rec, ['REF_SHIP_MASS', 'REF_MUZZLE_BPT', 'REF_DV_MPS', 'REF_SHELL_MASS', 'SHELL_FACTOR_MIN',
                             'SHELL_FACTOR_MAX', 'IMPULSE_K', 'DV_CAP_MPS'])
    imp = method(rec, 'public static double impulse(')
    dv = method(rec, 'public static double deltaV(')
    check(consts and imp and dv, 'N1: recoil impulse/deltaV pure functions present')
    tor = method(rec, 'private static void applyYawTorque')
    check('impulse * TORQUE_FROM_LEVER' in tor, 'N1: torque uses the same impulse')
    harness = MTH + 'public class RecoilProbe {\n' + consts + '\n' + imp + '\n' + dv + '''
  static void c(boolean b,String m){ if(!b) throw new AssertionError(m); }
  public static void main(String[] a){
    double ref=deltaV(impulse(REF_SHELL_MASS,48),6000);
    c(Math.abs(ref-2.4)<1e-9,"6 t, full charge, ref shell -> 2.4 m/s: "+ref);
    double heavy=deltaV(impulse(REF_SHELL_MASS,48),60000);
    c(Math.abs(heavy-0.24)<1e-9,"10x mass -> 1/10 dv: "+heavy);
    c(deltaV(impulse(REF_SHELL_MASS,24),6000)<ref,"less charge, less recoil");
    c(deltaV(impulse(20,48),500)==DV_CAP_MPS,"tiny boat capped at "+DV_CAP_MPS);
    c(impulse(2,48)<impulse(6,48),"heavier shell, more impulse");
    c(deltaV(0,6000)==0 && deltaV(impulse(4,48),0)==0 && impulse(4,Double.NaN)==0,"degenerate inputs -> 0");
    System.out.println("recoil ok");
  }
}'''
    ok, out = javac_run('recoil', {'RecoilProbe.java': harness}, 'RecoilProbe')
    check(ok, 'N1 runtime: recoil dv = impulse / ship mass, calibrated 6 t -> 2.4, capped (' + out.strip()[-300:] + ')')


def main():
    sections = [n1]
    for extra in ('n2', 'n3', 'n5', 'd2', 'd3', 'n4'):
        fn = globals().get(extra)
        if fn:
            sections.append(fn)
    for fn in sections:
        fn()
    print('naval gun reset: %d checks passed%s' % (len(PASSED), ' (OLD baseline!)' if OLD else ''))
    print('NOT_RUN: in-game mixin weaving, CBC contraption assembly, VS physics, client rendering/sound')


if __name__ == '__main__':
    try:
        main()
    except AssertionError as e:
        print('FAIL:', e)
        sys.exit(1)
