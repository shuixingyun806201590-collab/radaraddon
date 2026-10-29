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
    path = rel if rel.startswith(('src/', 'tools/', 'docs/')) else JROOT + rel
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


# ---------------------------------------------------------------- N3
def n3():
    imp = src('munitions/big_cannon/NavalApImpact.java')
    check('tryMagazine' not in imp and 'tryMagazine' not in src('munitions/big_cannon/NavalApShellProjectile.java')
          and 'tryMagazine' not in src('munitions/big_cannon/NavalApShotProjectile.java'), 'N3: tryMagazine dead code removed')
    app = method(imp, 'public static AbstractCannonProjectile.ImpactResult apply(')
    check('NavalApEnergy.budget(' in app and 'NavalApEnergy.cost(' in app and 'NBT_ENERGY' in app,
          'N3: per-shell energy budget, per-layer cost')
    check('NavalShellBreach.punchLayer(level, pos, hit.getDirection(), scale)' in app, 'N3: spare energy scales the break dose')
    plug = app[app.index('if (kind == NavalArmorHitKind.PLUG)'):app.index('if (kind == NavalArmorHitKind.RICOCHET)')]
    check('self.setProjectileMass(0)' not in plug and 'return stop(' in plug, 'N3: an un-cleared plug stops via stop() (cabin burst), not a silent dead stop')
    st = method(imp, 'private static AbstractCannonProjectile.ImpactResult stop(')
    check('setExplosionCountdown(0)' in st and 'layers >= 1' in st, 'N3: AP shell stopped after a layer bursts in the cabin')
    onp = method(imp, 'private static void onPenetrated(')
    check('NavalApShotProjectile' in onp and 'onShotPenetrate' in onp and 'NBT_FUSE' in onp and 'DELAY_TICKS' in onp,
          'N3: shot only penetrates; shell arms a cabin fuse point + 6 tick fallback')
    check(re.search(r'DELAY_TICKS = 6;', imp), 'N3: delay stays 6 ticks')
    fuse = method(imp, 'public static void tickFuse(')
    check('NavalWarheadKind.AP_CABIN' in fuse and 'isClientSide' in fuse and 'setPos' not in fuse and 'moveTo' not in fuse,
          'N3: fuse bursts at the recorded point without moving the shell')
    check('NavalApImpact.tickFuse(this)' in src('munitions/big_cannon/NavalApShellProjectile.java'), 'N3: AP shell ticks its fuse')
    check('NavalWarhead' not in strip_code(src('munitions/big_cannon/NavalApShotProjectile.java')), 'N3: solid shot never bursts')
    energy = src('munitions/big_cannon/NavalApEnergy.java')
    harness = energy.replace('package com.yourname.radaraddon.munitions.big_cannon;', '') + '''
class ApProbe {
  static void c(boolean b,String m){ if(!b) throw new AssertionError(m); }
  // armour T19 / hardness 15 (pack CBC armour), deck plank T1 / hardness 1; AP shell mass 6, pen 6.5
  static int layers(double speed,double inc,double[][] hull){
    double e=NavalApEnergy.budget(6,speed,1e9,0); int n=0;
    for(double[] b:hull){ double cost=NavalApEnergy.cost(b[0],b[1],6.5,inc); if(e<cost) break; e-=cost; n++; }
    return n;
  }
  public static void main(String[] a){
    double[] A={19,15}, W={1,1};
    double[][] hull={A,A,W,W,W,W,W,W,A,A,A,A,A,A,A,A};
    int near=layers(22,1.0,hull), far=layers(14,1.0,hull), oblique=layers(22,0.6,hull);
    c(near>=4,"normal hit at 22 b/t gets through the 2-plate belt and the decks: "+near);
    c(near<hull.length,"but not through the whole armoured citadel: "+near);
    c(far<near && far>=2,"slower (long-range) shot penetrates less but still the belt: "+far);
    c(oblique<near,"oblique costs more (1/cos): "+oblique);
    double e=NavalApEnergy.budget(6,22,1e9,0), cost=NavalApEnergy.cost(19,15,6.5,1);
    c(NavalApEnergy.doseScale(e,cost)>1.0 && NavalApEnergy.doseScale(e,cost)<=NavalApEnergy.MAX_DOSE_SCALE,"spare energy -> bigger dose");
    c(NavalApEnergy.doseScale(cost,cost)==1.0,"just enough -> CBC dose");
    c(Math.abs(NavalApEnergy.speedFactor(e/4,e)-0.5)<1e-12,"quarter energy -> half speed");
    c(NavalApEnergy.budget(6,24,1e9,0)==NavalApEnergy.budget(6,48,1e9,0)/NavalApEnergy.VELOCITY_SCALE && NavalApEnergy.budget(6,24,1e9,0)==6*48,"x2: 24 b/t impact budgets like the old 48");
    c(NavalApEnergy.budget(0,24,0,0)==0 && NavalApEnergy.cost(Double.NaN,Double.NaN,6.5,Double.NaN)>0,"degenerate inputs safe");
    System.out.println("ap ok near="+near+" far="+far+" oblique="+oblique);
  }
}'''
    ok, out = javac_run('ap', {'NavalApEnergy.java': harness}, 'ApProbe')
    check(ok, 'N3 runtime: AP penetrates layer by layer on remaining energy (' + out.strip()[-200:] + ')')


# ---------------------------------------------------------------- N5
def cbc_range(v0, deg, g, d):
    """CBC 5.8.2 AbstractCannonProjectile tick: F = -v^ * min(d*|v|, |v|) + g; pos += v + F/2; v += F."""
    a = math.radians(deg)
    vx, vy, x, y = v0 * math.cos(a), v0 * math.sin(a), 0.0, 0.0
    for t in range(1, 40000):
        v = math.hypot(vx, vy)
        dr = min(d * v, v)
        ax, ay = -vx / v * dr, -vy / v * dr + g
        nx, ny = x + vx + 0.5 * ax, y + vy + 0.5 * ay
        if ny < 0 and t > 1:
            f = y / (y - ny)
            return x + (nx - x) * f, t - 1 + f
        x, y, vx, vy = nx, ny, vx + ax, vy + ay
    return None


def naval_json(name):
    import json
    return json.loads(src('src/main/resources/data/radaraddon/munition_properties/projectiles/%s.json' % name) or '{}')


def n5():
    mz = src('cannon/naval/NavalMuzzle.java')
    check(re.search(r'MAX_BPT = 24\.0;', mz) and 'isNavalProjectile' in mz, 'N5: muzzle cap 24 b/t for naval projectiles only')
    check('NavalMuzzle.clamp(projectile, requested)' in src('cannon/naval/NavalCbcBridge.java'), 'N5: bridge clamps')
    fire = src('mixin/cbc/MixinMountedBigCannonFire.java')
    red = method(fire, 'private void radaraddon$stackSpread(')
    check('proj.shoot(x, y, z, muzzle, inacc + extra)' in red and 'proj, vel)' in red,
          'N5: shoot with the clamped speed; recoil/FX get the charge speed')
    old = {'ap': (-0.05, 0.01)}
    for name in ('naval_ap_shell', 'naval_he_shell', 'naval_nuke_shell', 'naval_ap_shot'):
        j = naval_json(name)
        check(j.get('gravity') == -0.0129 and j.get('drag') == 0.005 and j.get('quadratic_drag') is False,
              'N5: %s gravity -0.0129 drag 0.005' % name)
    pod = naval_json('naval_landing_pod')
    check(pod.get('gravity') == -0.0129 and pod.get('drag') == 0.006, 'N5: landing pod scaled the same (drag 0.012 -> 0.006)')
    # calibration: max range preserved at 15/30/45 deg and overall
    for deg in (15, 30, 45):
        r0, t0 = cbc_range(48, deg, -0.05, 0.01)
        r1, t1 = cbc_range(24, deg, -0.0129, 0.005)
        check(abs(r1 / r0 - 1) < 0.005, 'N5: range at %d deg kept (%.0f -> %.0f blocks, flight %.0f -> %.0f t)' % (deg, r0, r1, t0, t1))
    m0 = max(cbc_range(48, a, -0.05, 0.01)[0] for a in range(5, 60))
    m1 = max(cbc_range(24, a, -0.0129, 0.005)[0] for a in range(5, 60))
    check(abs(m1 / m0 - 1) < 0.005, 'N5: max range kept (%.0f -> %.0f)' % (m0, m1))
    pr0 = cbc_range(48, 30, -0.05, 0.012)[0]
    pr1 = cbc_range(24, 30, -0.0129, 0.006)[0]
    check(abs(pr1 / pr0 - 1) < 0.01, 'N5: landing pod 30 deg range kept (%.0f -> %.0f)' % (pr0, pr1))
    # tracking + tracer
    mod = src('RadarAddonMod.java')
    for name in ('naval_ap_shell', 'naval_he_shell', 'naval_nuke_shell', 'naval_ap_shot', 'naval_landing_pod'):
        check('clientTrackingRange(32).build("%s")' % name in mod, 'N5: %s tracked 32 chunks' % name)
    trail = src('munitions/big_cannon/NavalShellTrail.java')
    check('ParticleTypes.END_ROD' in method(trail, 'private static void tracer(') and 'STREAK' in trail,
          'N5: client tracer (glow head + streak)')
    # fire control sync
    probe = src('firecontrol/MunitionProbe.java')
    check('navalShell ? com.yourname.radaraddon.cannon.naval.NavalMuzzle.MAX_BPT' in probe, 'N5: FC muzzle cap = firing clamp (one constant)')
    load = src('firecontrol/MunitionLoadout.java')
    check('public boolean solverQuadratic()' in load and 'ABS_MAX_FLIGHT_TICKS' in method(load, 'public int flightTicksNavalFc'),
          'N5: naval FC maps CBC linear drag and simulates long flights')
    check('load.solverQuadratic()' in src('navalfc/NavalFcSlewBridgeInner.java')
          and 'load.solverQuadratic()' in src('navalfc/NavalFcPlotFxServer.java'), 'N5: naval solve + plotted arc use the same model')
    check('ABS_MAX_FLIGHT_TICKS = 2400;' in src('firecontrol/FireControlSolver.java'), 'N5: solver tick ceiling 2400')
    sys.path.insert(0, str(ROOT / 'tools/ai'))
    import test_firecontrol_solver as fcs
    files = {'net/minecraft/world/phys/Vec3.java': fcs.VEC3}
    for name in ('FireControlSolver', 'FireControlSolution', 'FireControlSimHit', 'FireControlPitchResult',
                 'FireControlWarmStart', 'FireControlWarmEntry'):
        files['com/yourname/radaraddon/firecontrol/%s.java' % name] = src('firecontrol/%s.java' % name)
    targets = []
    for deg in (15, 30, 45):
        r, t = cbc_range(24, deg, -0.0129, 0.005)
        targets.append('{%f,%f,%d}' % (r, t, deg))
    files['com/yourname/radaraddon/firecontrol/NavalFcProbe.java'] = '''package com.yourname.radaraddon.firecontrol;
import net.minecraft.world.phys.Vec3;
public class NavalFcProbe {
  static void c(boolean b,String m){ if(!b) throw new AssertionError(m); }
  /** Closest approach of the CBC 5.8.2 tick path (drag proportional to speed) to (tx,0,0); gun at origin. */
  static double cbcMiss(double pitch,double tx){
    double r=Math.toRadians(pitch),vx=24*Math.cos(r),vy=24*Math.sin(r),x=0,y=0,best=1e18;
    for(int t=1;t<40000&&y>-200;t++){double v=Math.hypot(vx,vy),dr=Math.min(0.005*v,v),ax=-vx/v*dr,ay=-vy/v*dr-0.0129;
      x+=vx+0.5*ax;y+=vy+0.5*ay;vx+=ax;vy+=ay;best=Math.min(best,Math.hypot(x-tx,y));}
    return best;
  }
  public static void main(String[] a){
    double[][] T={%s};
    int solved=0;
    for(double[] t:T){
      for(boolean high:new boolean[]{false,true}){
        FireControlSolution s=FireControlSolver.solveCbc(Vec3.ZERO,Vec3.ZERO,new Vec3(t[0],0,0),Vec3.ZERO,24,-0.0129,0.005,true,2400,high);
        if(!s.ok())continue;
        solved++;
        double miss=cbcMiss(s.pitchDeg(),t[0]);
        c(miss<6,"pitch "+s.pitchDeg()+(high?" (high)":"")+" passes "+miss+" from the target at "+t[0]);
        FireControlSolution old=FireControlSolver.solveCbc(Vec3.ZERO,Vec3.ZERO,new Vec3(t[0],0,0),Vec3.ZERO,24,-0.0129,0.005,false,2400,high);
        c(!old.ok()||cbcMiss(old.pitchDeg(),t[0])>50,"constant-drag model would miss ("+old.pitchDeg()+")");
      }
    }
    c(solved>=4,"low and high solutions found: "+solved);
    System.out.println("fc ok solved="+solved);
  }
}''' % ','.join(targets)
    ok, out = javac_run('fc', files, 'com.yourname.radaraddon.firecontrol.NavalFcProbe')
    check(ok, 'N5 runtime: FireControlSolver with the naval mapping hits CBC-model impact points at 15/30/45 deg (' + out.strip()[-300:] + ')')


# ---------------------------------------------------------------- D2
def d2():
    fx = strip_code(src('cannon/naval/NavalCannonFireFx.java'))
    for banned in ('playSound', 'playNotifySound', 'SoundSource.WEATHER', 'ScreenShakePacket', 'camera_shake'):
        check(banned not in fx, 'D2: server fire FX no longer does %s' % banned)
    check('NavalGunFx.send(level, NavalGunFxKinds.FIRE' in fx, 'D2: one FX packet per shot')
    cl = src('client/NavalGunFxClient.java')
    snd = method(cl, 'private static void sound(')
    check(snd.count('level.playLocalSound(') == 2 and 'SoundSource.BLOCKS' in snd and 'WEATHER' not in snd,
          'D2: one layered fire sound (BLOCKS), one splash sound; no notify stacking')
    fire = method(cl, 'private static void fire(')
    check('soundDelayTicks(dist)' in fire and 'shakeFactor(dist)' in fire and fire.count('WHAT_SOUND') == 1,
          'D2: sound + shake arrive at 340 m/s, once')
    check('ClientRecoilHandler.triggerScreenShake' in cl and 'camera_shake' not in cl, 'D2: one shake system')
    for name in ('smokeRing', 'waterDust', 'splash(', 'impact(', 'flash('):
        check('private static void ' + name.rstrip('(') in cl, 'D2: client %s' % name.rstrip('('))
    ext = src('network/ExtNetwork.java')
    check(re.search(r'PROTOCOL = "([6-9]|[1-9][0-9])"', ext) and 'NavalGunFxPacket::encode' in ext, 'D2: FX packet on ext channel, protocol >= 6 (7 since SH-3)')
    main = src('network/RadarAddonNetwork.java')
    check('NavalGunFx' not in main and main.count('INSTANCE.registerMessage(') <= 256,
          'D2: FX packet not on the main channel (main stays under 256)')
    pkt = src('network/NavalGunFxPacket.java')
    enc, dec = method(pkt, 'public static void encode'), method(pkt, 'public static NavalGunFxPacket decode')
    check(enc.count('buf.write') == 9 and dec.count('buf.read') == 9, 'D2: packet encode/decode symmetric (9 fields)')
    body = strip_code(pkt)
    check(body.count('class ') == 1, 'D2: packet top-level, no nested types')
    for rel in ('munitions/big_cannon/NavalFuzedShellProjectile.java', 'munitions/big_cannon/NavalApShotProjectile.java'):
        check('NavalGunFx.splash(' in src(rel), 'D2: %s water splash' % rel)
    check('NavalGunFx.send(level, kind == NavalWarheadKind.HE' in src('munitions/big_cannon/NavalWarhead.java'), 'D2: impact fireball/sparks')
    kinds = src('cannon/naval/NavalGunFxKinds.java').replace('package com.yourname.radaraddon.cannon.naval;', '').replace('public final class', 'final class')
    trail = src('munitions/big_cannon/NavalShellTrail.java')
    tconst = constants(trail, ['MAX_STEPS', 'LIFE_SHORT', 'LIFE_LONG'])
    harness = kinds + MTH + 'class TrailFns {\n' + tconst + '\n' + method(trail, 'public static int smokeSteps(') + '\n' + \
        method(trail, 'public static int lifetime(') + '''
}
class FxProbe {
  static void c(boolean b,String m){ if(!b) throw new AssertionError(m); }
  public static void main(String[] a){
    c(NavalGunFxKinds.shakeFactor(0)==1&&NavalGunFxKinds.shakeFactor(20)==1,"full shake within 20");
    c(Math.abs(NavalGunFxKinds.shakeFactor(90)-0.5)<1e-9,"half at 90");
    c(NavalGunFxKinds.shakeFactor(160)==0&&NavalGunFxKinds.shakeFactor(500)==0,"none from 160");
    for(double d=20;d<160;d+=5)c(NavalGunFxKinds.shakeFactor(d+5)<NavalGunFxKinds.shakeFactor(d),"monotone");
    c(NavalGunFxKinds.soundDelayTicks(340)==20&&NavalGunFxKinds.soundDelayTicks(17)==1&&NavalGunFxKinds.soundDelayTicks(0)==0,"340 m/s");
    c(NavalGunFxKinds.soundLayer(50)==0&&NavalGunFxKinds.soundLayer(300)==1&&NavalGunFxKinds.soundLayer(1500)==2,"three layers");
    c(NavalGunFxKinds.layerPitch(0)>NavalGunFxKinds.layerPitch(1)&&NavalGunFxKinds.layerPitch(1)>NavalGunFxKinds.layerPitch(2),"far is lower");
    c(TrailFns.smokeSteps(48,false)<=12&&TrailFns.smokeSteps(24,false)==12&&TrailFns.smokeSteps(24,true)==6,"<=12/tick, far halved");
    c(TrailFns.lifetime(false,false,19)<=120&&TrailFns.lifetime(false,true,19)<=60&&TrailFns.lifetime(true,false,0)==60,"life <=120, far halved");
    System.out.println("fx ok");
  }
}'''
    ok, out = javac_run('fx', {'FxProbe.java': harness}, 'FxProbe')
    check(ok, 'D2 runtime: shake falloff 20->160, 340 m/s delay, 3 sound layers, trail <=12/tick life <=120 (' + out.strip()[-200:] + ')')


# ---------------------------------------------------------------- D3
def d3():
    mx = src('mixin/cbc/MixinPitchOrientedRecoilAnim.java')
    check(mx and 'com.yourname' not in strip_code(mx) and set(re.findall(r'Class\.forName\(\s*"([\w.]+)"', mx))
          == {'com.yourname.radaraddon.cannon.naval.NavalCbcBridge'}, 'D3: recoil mixin reflects only the bridge')
    check('priority = 1100' in mx and 'require = 0' in mx and 'at = @At("TAIL")' in mx and '5_000_000_000L' in mx,
          'D3: applied after CBC applyLocalTransforms, optional, retried')
    check('setPos' not in mx and 'stack.translate(' in mx, 'D3: render-only translate, entity untouched')
    import json
    cfg = json.loads(src('src/main/resources/mixins.radaraddon.json'))
    check('cbc.MixinPitchOrientedRecoilAnim' in cfg['client'], 'D3: registered client-only')
    check('NavalRecoilAnimState.offset(cannonEntity, partialTicks)' in src('cannon/naval/NavalCbcBridge.java'), 'D3: bridge exposes recoil')
    for rel in ('client/NavalScrewBreechRenderer.java', 'client/NavalScrewBreechInstance.java'):
        t = src(rel)
        check('NavalRecoilAnim.breechAngle(offset)' in t and 'NavalRecoilAnim.breechWithdraw(offset)' in t and '360.0f' not in t,
              'D3: %s turn-then-withdraw breech' % rel)
    anim = src('cannon/naval/NavalRecoilAnim.java').replace('package com.yourname.radaraddon.cannon.naval;', '')
    harness = anim + '''
class AnimProbe {
  static void c(boolean b,String m){ if(!b) throw new AssertionError(m); }
  public static void main(String[] a){
    c(NavalRecoilAnim.barrelOffset(0)==0,"starts at 0");
    c(Math.abs(NavalRecoilAnim.barrelOffset(1.6)-0.6)<1e-9,"0.6 back at 0.08 s");
    c(NavalRecoilAnim.barrelOffset(29.6)==0&&NavalRecoilAnim.barrelOffset(40)==0,"home after 1.48 s");
    double prev=0.6; for(double t=1.6;t<=29.6;t+=0.5){double o=NavalRecoilAnim.barrelOffset(t);c(o<=prev+1e-12,"return monotone");prev=o;}
    c(NavalRecoilAnim.barrelOffset(-1)==0&&NavalRecoilAnim.barrelOffset(Double.NaN)==0,"safe");
    c(NavalRecoilAnim.breechWithdraw(0.3)==0&&NavalRecoilAnim.breechAngle(0.35)==75,"turn first");
    c(Math.abs(NavalRecoilAnim.breechWithdraw(1)-0.5)<1e-12&&NavalRecoilAnim.breechAngle(1)==75,"then withdraw 0.5");
    c(NavalRecoilAnim.breechAngle(0)==0&&NavalRecoilAnim.breechWithdraw(0)==0,"closed at 0");
    System.out.println("anim ok");
  }
}'''
    ok, out = javac_run('anim', {'NavalRecoilAnim.java': harness}, 'AnimProbe')
    check(ok, 'D3 runtime: barrel 0.6 back in 0.08 s, home in 1.4 s; breech turn then withdraw (' + out.strip()[-200:] + ')')


# ---------------------------------------------------------------- P0 + N4
def registry_ids(text):
    return set(re.findall(r'(?:BLOCKS|ITEMS|ENTITIES|BLOCK_ENTITIES)\.register\(\s*"([a-z0-9_]+)"', text))


def n4():
    hull = src('cannon/naval/NavalCannonHullBlock.java')
    check('RenderShape.INVISIBLE' in hull and 'return Shapes.empty();' in method(hull, 'public VoxelShape getShape(')
          and 'return Shapes.block();' in method(hull, 'public VoxelShape getCollisionShape('),
          'N4: hull invisible, unselectable, full collision')
    check('isMoving' in method(hull, 'public void onRemove(') and 'NavalHullOps.onHullBroken' in hull,
          'N4: hull broken (not moved) damages its owner')
    check('class ' not in strip_code(hull).split('public class NavalCannonHullBlock', 1)[1], 'N4: hull block has no nested types')
    mod = src('RadarAddonMod.java')
    new_ids = registry_ids(mod)
    old_ids = registry_ids(subprocess.run(['git', 'show', BASELINE + ':' + JROOT + 'RadarAddonMod.java'], cwd=ROOT,
                                          capture_output=True, text=True, encoding='utf-8').stdout)
    # IDs added by later cards on the integrate line (each listed by name, so anything unexpected still fails).
    later_cards = {'standard_wheel',  # VW-0 docs/ai/tasks/2026-10-26-vs-wheels-plan.md
                   'landing_gear_nose', 'landing_gear_main', 'landing_gear_tail', 'landing_gear_flat', 'landing_gear_tandem', 'landing_gear_pod', 'landing_gear_nose_big', 'landing_gear_main_big', 'landing_gear_tail_big', 'landing_gear',  # VW-1 docs/ai/tasks/2026-10-26-landing-gear.md
                   'campaign_smerch',  # MLRS-1 docs/ai/tasks/2026-10-26-mlrs-side-mission.md
                   'emals_track', 'emals_controller',  # EM-1 docs/ai/tasks/2026-10-27-emals-deck.md
                   'arrest_sheave', 'tailhook', 'landing_lens',  # AG-1 docs/ai/tasks/2026-10-27-arresting-gear.md
                   'car_tire_small', 'car_tire_medium', 'car_tire_large', 'car_tire',  # CT-1 docs/ai/tasks/2026-10-28-car-tires.md
                   'track_light', 'track_heavy', 'track',  # TR-1 docs/ai/tasks/2026-10-28-tracks.md
                   'thrown_track',  # TR-4 docs/ai/tasks/2026-10-29-tracks-tr4.md
                   'thrown_wheel'}  # TR-6 H docs/ai/tasks/2026-10-29-tracks-tr6.md
    check(old_ids and old_ids <= new_ids and (new_ids - old_ids) - later_cards == {'naval_cannon_hull'},
          'N4: only one new registry id (naval_cannon_hull); every old id kept (%d)' % len(old_ids))
    check('noLootTable()' in mod[mod.index('"naval_cannon_hull"'):mod.index('"naval_cannon_hull"') + 600], 'N4: hull drops nothing')
    for f in ('src/main/resources/assets/radaraddon/blockstates/naval_cannon_hull.json',
              'src/main/resources/assets/radaraddon/models/block/naval_cannon_hull.json'):
        check(src(f), 'N4: asset %s' % f.rsplit('/', 1)[1])
    import json
    for lang in ('zh_cn', 'en_us'):
        d = json.loads(src('src/main/resources/assets/radaraddon/lang/%s.json' % lang))
        check(all(k in d for k in ('block.radaraddon.naval_cannon_hull', 'message.radaraddon.naval_hull.blocked',
                                   'message.radaraddon.naval_hull.thin')), 'N4: %s lang keys' % lang)
    tube = src('cannon/naval/NavalCannonTubeBlock.java')
    check(tube.count('Shapes.block());') == 3, 'N4: tube/chamber collision back to 1 block (visual kept)')
    breech = src('cannon/naval/NavalScrewBreechBlock.java')
    check('return Shapes.block();' in method(breech, 'public VoxelShape getCollisionShape('), 'N4: breech collision 1 block')
    for rel, t in (('tube', tube), ('breech', breech)):
        gp = method(t, 'public BlockState getStateForPlacement(')
        check('NavalHullOps.blocked(' in gp and 'return null;' in gp and 'tellBlocked' in gp, 'N4: %s refuses placement without 3x3 room' % rel)
        op = method(t, 'public void onPlace(')
        check('if (!isMoving)' in op and 'NavalHullOps.placeRing' in op, 'N4: %s lays its ring (not when moved by a contraption)' % rel)
        rm = method(t, 'public void onRemove(')
        check('!isMoving' in rm and 'NavalHullOps.clearRing' in rm and 'super.onRemove' in rm, 'N4: %s removal clears its ring' % rel)
    for fn in ('NavalHeShellBlock', 'NavalApShellBlock', 'NavalNukeShellBlock', 'NavalApShotBlock', 'NavalPowderChargeBlock'):
        check('Shapes.block()' in method(src('munitions/big_cannon/%s.java' % fn), 'getCollisionShape('),
              'N4: %s collision 1 block' % fn)
    fire = src('mixin/cbc/MixinMountedBigCannonFire.java')
    hk = method(fire, 'private void radaraddon$navalHulls(')
    check('@Inject(method = "assemble", at = @At("RETURN")' in fire and 'radar$hulls.invoke' in hk
          and 'getMethod("addHulls", MountedBigCannonContraption.class, Level.class, BlockPos.class)' in fire,
          'N4: hulls joined to the CBC contraption after assemble (bridge)')
    ops = src('cannon/naval/NavalHullOps.java')
    ah = method(ops, 'public static void addHulls(')
    check('blocks.put(l, new StructureTemplate.StructureBlockInfo(l, s, null))' in ah and 'inflateBounds' in ah
          and 'noteThin' in ah, 'N4: addHulls backfills, joins, widens bounds, notes thin mode')
    check('THIN_NOTIFIED.add(' in method(ops, 'private static void noteThin('), 'N4: thin-mode notice once')
    check('NavalHullOps.checkLegacy' in src('cannon/naval/NavalCbcBridge.java'), 'N4: legacy mounted cannon noticed on fire')
    check('NavalCannonHullBlock' in method(src('munitions/big_cannon/NavalLandingPodProjectile.java'),
                                           'private static boolean isCannonStructure('), 'N4: landing pod ignores hull as cannon structure')
    geo = src('cannon/naval/NavalHullGeometry.java').replace('package com.yourname.radaraddon.cannon.naval;', '').replace('public final class', 'final class')
    harness = geo + '''
public class HullProbe {
  static void c(boolean b,String m){ if(!b) throw new AssertionError(m); }
  public static void main(String[] a){
    for(int axis=0;axis<3;axis++){
      int[][] r=NavalHullGeometry.ring(axis); c(r.length==8,"8 cells");
      java.util.Set<String> seen=new java.util.HashSet<>();
      for(int[] o:r){ c(o[axis]==0,"perpendicular to the bore"); c(NavalHullGeometry.inRing(o[0],o[1],o[2],axis),"inRing");
        c(seen.add(o[0]+","+o[1]+","+o[2]),"distinct"); }
      // a 6-segment gun along the axis: every hull cell has exactly one owner segment
      java.util.Map<String,Integer> owners=new java.util.HashMap<>();
      for(int k=0;k<6;k++) for(int[] o:r){ int[] p={o[0],o[1],o[2]}; p[axis]+=k; owners.merge(p[0]+","+p[1]+","+p[2],1,Integer::sum); }
      for(var e:owners.entrySet()){ String[] q=e.getKey().split(","); int cnt=0;
        for(int k=0;k<6;k++){ int[] d={Integer.parseInt(q[0]),Integer.parseInt(q[1]),Integer.parseInt(q[2])}; d[axis]-=k;
          if(NavalHullGeometry.inRing(d[0],d[1],d[2],axis))cnt++; }
        c(cnt==1,"unique owner for "+e.getKey()); }
      c(!NavalHullGeometry.inRing(axis==0?1:0,axis==1?1:0,axis==2?1:0,axis),"bore neighbour is not hull");
    }
    for(double t:new double[]{0.5,3,12,19,50}){int d=NavalHullGeometry.ownerDamage(t);
      c(d*8>=10*t && d*8<10*t+8,"8 hull cells = owner break line for T"+t);}
    System.out.println("hull ok");
  }
}'''
    ok, out = javac_run('hull', {'HullProbe.java': harness}, 'HullProbe')
    check(ok, 'N4 runtime: 3x3 ring, unique owner along a 6-segment gun, 8 cells = owner break line (' + out.strip()[-200:] + ')')


# ---------------------------------------------------------------- E1 / E2 small fixes
def e1e2():
    pod = src('munitions/big_cannon/NavalLandingPodProjectile.java')
    pen = method(pod, 'protected AbstractCannonProjectile.ImpactResult calculateBlockPenetration(')
    check('punchLayers(' not in pen and 'for (int i = 0; grief && i < layers; i++)' in pen and 'passesThrough' in pen,
          'E1-L1: pod breaks layer by layer and stops at the last cleared cell')
    check('GriefState.NO_DAMAGE' in pen, 'E1-L2: pod respects CBC NO_DAMAGE')
    check('NavalLandingPodOps.toWorld(this.level(), Vec3.atCenterOf(dest))' in pen, 'E1-L3: pod lands in world coordinates')
    ops = src('munitions/big_cannon/NavalLandingPodOps.java')
    join = method(ops, 'public static void onJoin')
    check('loadedFromDisk()' in join and 'isLiveMinecraftLevel' in join, 'E1-L6: reloaded pods never adopt; FakeLevel first')
    check('getChunkAt(' not in method(ops, 'public static NavalLandingPodBlockEntity podBe('), 'E1-L7: podBe reads existing BEs only')
    intel = src('navalfc/NavalFcWeaponIntel.java')
    check('contains("he")' not in intel and 'isHeName(' in intel, 'E2-B4: "shell" no longer reads as HE')
    for name, he in (('naval_he_shell', True), ('naval_ap_shell', False), ('naval_nuke_shell', False),
                     ('createbigcannons:he_shell', True), ('naval_ap_shot', False)):
        low = name.lower()
        got = ('_he_' in low or low.startswith('he_') or ':he_' in low or ' he_' in low or low == 'he' or low.endswith('_he'))
        check(got == he, 'E2-B4: %s -> HE=%s' % (name, he))
    for card in ('docs/ai/tasks/2026-10-26-naval-gun-reset-e1-landing-pod-audit.md',
                 'docs/ai/tasks/2026-10-26-naval-gun-reset-e2-naval-fc-audit.md'):
        check(src(card), 'E1/E2: audit card ' + card.rsplit('/', 1)[1])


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
