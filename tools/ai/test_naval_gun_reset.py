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


# ---------------------------------------------------------------- N2
def n2():
    wh = src('munitions/big_cannon/NavalWarhead.java')
    check('public final class NavalWarhead' in wh, 'N2: NavalWarhead is the naval terminal entry')
    check(not (ROOT / JROOT / 'munitions/big_cannon/NavalBurst.java').exists() or OLD, 'N2: NavalBurst removed')
    det = method(wh, 'public static boolean detonate(')
    body = strip_code(det)
    check(body.count('WeaponDestruction.withEntityDamage(') == 1, 'N2: one destruction+entity submission per shot')
    for banned in ('highExplosive', 'sphereBlast', 'punchShip', 'atStorage', 'directed('):
        check(banned not in body, 'N2: no second structural/impulse path (%s)' % banned)
    check(body.count('AiCombatMass.onPercent(') == 1 and body.count('splashNearbyShips(') == 1,
          'N2: AI debit once, ship impulse once')
    check(body.index('beginTerminal') < body.index('withEntityDamage'), 'N2: own-ship / claim veto before any effect')
    check('splashNearbyShips(level, source, at, kind.power, impulse, false)' in det, 'N2: splash does not debit AI a second time')
    kind = src('munitions/big_cannon/NavalWarheadKind.java')
    check(re.search(r'HE\(TaovHeBlast\.NAVAL_HE_POWER', kind) and 'NAVAL_HE_POWER = 30.0F' in src('munitions/TaovHeBlast.java'),
          'N2: HE power stays 30')
    check(re.search(r'AP_CABIN\(18\.0F', kind), 'N2/N3: AP cabin burst 18')
    check(re.search(r'SHATTER\(4\.0F', kind), 'N2: shatter 4 (unchanged)')
    for rel in ('NavalHeShellProjectile', 'NavalApShellProjectile', 'NavalApShotProjectile', 'NavalApImpact',
                'NavalFuzedShellProjectile', 'NavalShellBreach'):
        t = strip_code(src('munitions/big_cannon/%s.java' % rel))
        check('WeaponDestruction.' not in t and 'sphereBlast' not in t and 'NavalBurst' not in t,
              'N2: %s has no direct destruction submit' % rel)
    for rel in ('NavalHeShellProjectile', 'NavalApShellProjectile'):
        check('protected void detonate(' not in src('munitions/big_cannon/%s.java' % rel), 'N2: %s uses the base detonate' % rel)
    base = method(src('munitions/big_cannon/NavalFuzedShellProjectile.java'), 'protected void detonate(Position position)')
    check('NavalWarhead.detonate(sl, this, position, this.warheadKind())' in base, 'N2: base detonate -> NavalWarhead')
    svc = src('destruction/WeaponDestructionService.java')
    check('TaggedBlastTrace.take(r.id())' in svc, 'N2: crater trace emitted when the job finishes')
    wd = src('destruction/WeaponDestruction.java')
    check('mainBlastId(sourceId)' in wd and 'public static UUID mainBlastId' in wd, 'N2: one main-blast id formula')
    tagged = src('destruction/TaggedBlastTrace.java')
    harness = tagged.replace('package com.yourname.radaraddon.destruction;', '') + '''
class TraceProbe { public static void main(String[] a){
  java.util.UUID first=null;
  for(int i=0;i<300;i++){java.util.UUID u=java.util.UUID.randomUUID(); if(i==0)first=u; TaggedBlastTrace.tag(u,"naval-HE");}
  if(TaggedBlastTrace.take(first)!=null) throw new AssertionError("bounded: oldest aged out");
  java.util.UUID u=java.util.UUID.randomUUID(); TaggedBlastTrace.tag(u,"naval-AP_CABIN");
  if(!"naval-AP_CABIN".equals(TaggedBlastTrace.take(u))||TaggedBlastTrace.take(u)!=null) throw new AssertionError("take once");
  String l=TaggedBlastTrace.line("naval-HE","abcd1234",1,2,3,30,412,380,96,700,5);
  if(!l.contains("crater=412")||!l.contains("shipCrater=380")) throw new AssertionError(l);
  System.out.println("trace ok");
}}'''
    ok, out = javac_run('trace', {'TaggedBlastTrace.java': harness}, 'TraceProbe')
    check(ok, 'N2 runtime: crater trace tags are bounded and taken once (' + out.strip()[-200:] + ')')


def main():
    sections = [n1]
    for extra in ('n2', 'n3', 'n5', 'd2', 'd3', 'n4', 'e1e2'):
        fn = globals().get(extra)
        if fn:
            sections.append(fn)
    if OLD:
        # Every block must fail on the baseline on its own, not just the first one.
        failed = []
        for fn in sections:
            try:
                fn()
                print('OLD %s: passed on baseline (contract does not lock the change!)' % fn.__name__)
            except AssertionError as e:
                failed.append(fn.__name__)
                print('OLD %s: FAIL as required: %s' % (fn.__name__, str(e)[:160]))
        print('baseline %s: %d/%d sections fail' % (BASELINE, len(failed), len(sections)))
        sys.exit(1 if failed else 0)
    for fn in sections:
        fn()
    print('naval gun reset: %d checks passed' % len(PASSED))
    print('NOT_RUN: in-game mixin weaving, CBC contraption assembly, VS physics, client rendering/sound')


if __name__ == '__main__':
    try:
        main()
    except AssertionError as e:
        print('FAIL:', e)
        sys.exit(1)
