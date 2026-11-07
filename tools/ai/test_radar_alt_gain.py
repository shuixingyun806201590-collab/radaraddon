"""ALT-1 (user 11-06): airborne radar altitude bonus against air targets.

Compiles the REAL sensor sources (RadarAltitudeGain / RadarKernelWork / RadarQuery ...) with javac plus the
harness in tools/ai/radar_alt, and the REAL pure ai/acm/AcmRadarModel with a tiny inline harness. Static checks
cover the Minecraft-facing wiring (ScanContext, SensorScanOps, AirborneHmdHud, AcmRadar) that cannot compile here.
Mutants M1..M8 must each be caught.

    python tools/ai/test_radar_alt_gain.py [--jdk <JDK17+>] [--no-mutants]
"""
import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
SENSOR = SRC / 'sensor'
SEAL = SRC / 'seal/SealLoad.java'
DEBUG = SRC / 'debug'
HARNESS = Path(__file__).resolve().parent / 'radar_alt' / 'RadarAltGainHarness.java'
ACM_MODEL = SRC / 'ai/acm/AcmRadarModel.java'

ACM_HARNESS = '''
package com.yourname.radaraddon.ai.acm;
public final class AltAcmHarness {
  public static void main(String[] a) {
    // Small target whose model range is ~1200: back-solve the box from REF_RANGE * (area/ref)^(1/4).
    double s = Math.pow(1200.0 / AcmRadarModel.REF_RANGE, 2.0);
    double sx = AcmRadarModel.REF_X * s, sy = AcmRadarModel.REF_Y * s, sz = AcmRadarModel.REF_Z * s;
    StringBuilder b = new StringBuilder("{");
    b.append("\\"small_base\\":").append(AcmRadarModel.detectRange(sx, sy, sz, Double.NaN, false)).append(',');
    b.append("\\"small_x3\\":").append(AcmRadarModel.detectRange(sx, sy, sz, Double.NaN, false, 3.0)).append(',');
    b.append("\\"small_x1\\":").append(AcmRadarModel.detectRange(sx, sy, sz, Double.NaN, false, 1.0)).append(',');
    b.append("\\"fighter_base\\":").append(AcmRadarModel.detectRange(14, 4, 12, Double.NaN, false)).append(',');
    b.append("\\"fighter_x5\\":").append(AcmRadarModel.detectRange(14, 4, 12, Double.NaN, false, 5.0)).append(',');
    b.append("\\"fighter_x5_jam\\":").append(AcmRadarModel.detectRange(14, 4, 12, Double.NaN, true, 5.0)).append(',');
    b.append("\\"ring_x3\\":").append(AcmRadarModel.detectRange(14, 4, 12, 2000.0, false, 3.0)).append(',');
    b.append("\\"query_x5\\":").append(AcmRadarModel.queryRange(5.0)).append(',');
    b.append("\\"query_x1\\":").append(AcmRadarModel.queryRange(1.0)).append(',');
    b.append("\\"alt_cap\\":").append(AcmRadarModel.ALT_MAX_RANGE).append(',');
    b.append("\\"max_range\\":").append(AcmRadarModel.MAX_RANGE).append(',');
    b.append("\\"jam\\":").append(AcmRadarModel.JAM_BURN_RANGE);
    System.out.print(b.append('}'));
  }
}
'''

# name: (relative file, old, new, what it breaks)
MUTANTS = {
    'M1': ('sensor/RadarAltitudeGain.java', 'MUL_MID = 3.0;', 'MUL_MID = 2.5;', 'curve point 500 m'),
    'M2': ('sensor/RadarAltitudeGain.java', 'return Math.max(mul(observerAltM), mul(targetAltM));',
           'return mul(observerAltM);', 'pair max rule'),
    'M3': ('sensor/RadarKernelWork.java', 'boolean lookDownCell = q.lookDown &&',
           'boolean lookDownCell = Double.isNaN(q.altObsM) && q.lookDown &&', 'bonus cancels look-down clutter'),
    'M4': ('sensor/RadarAltitudeGain.java', '        if (!airByHeight(bottom, floor)) return 1.0;\n', '',
           'air-only gate'),
    'M5': ('sensor/RadarKernelWork.java', 'if (R < q.minRange || R > q.maxRange) continue;',
           'if (R < q.minRange || R > q.maxRange * (Double.isNaN(q.altObsM) ? 1.0 : 5.0)) continue;',
           'range cap'),
    'M6': ('sensor/RadarAltitudeGain.java', '        if (Double.isNaN(observerAltM)) return 1.0;\n', '',
           'airborne-observer gate (ground radars)'),
    'M7': ('client/hmd/AirborneHmdHud.java', 'RadarAltitude.shipAltM(mc.level, radarPos, mc.player.position())',
           'mc.player.getY()', 'HUD / radar altitude drift'),
    'M8': ('ai/acm/AcmRadarModel.java', 'if (altMul > 1.0) r = Math.min(Math.max(r, ALT_MAX_RANGE), r * altMul);',
           'if (altMul > 1.0) r = r * altMul;', 'ACM boosted cap'),
}


def tool(jdk, name):
    jdk = jdk or os.environ.get('JAVA_HOME')
    suffix = '.exe' if os.name == 'nt' else ''
    if jdk:
        p = Path(jdk) / 'bin' / (name + suffix)
        if p.is_file():
            return str(p)
    found = shutil.which(name)
    if not found:
        raise SystemExit('No ' + name + ' found; pass --jdk <JDK 17+>')
    return found


def stage(work: Path, mutant):
    """Copy sources to work/src (mutated if asked); return (sensor files, acm files, text overrides)."""
    texts = {}
    if mutant:
        rel, old, new, _ = MUTANTS[mutant]
        text = (SRC / rel).read_text(encoding='utf-8')
        if text.count(old) != 1:
            raise SystemExit('mutant ' + mutant + ' does not apply (count=' + str(text.count(old)) + ')')
        texts[rel] = text.replace(old, new, 1)

    def read(rel):
        return texts.get(rel) or (SRC / rel).read_text(encoding='utf-8')

    src = work / 'src'
    sensor = src / 'com/yourname/radaraddon/sensor'
    sensor.mkdir(parents=True)
    files = []
    for f in sorted(SENSOR.glob('*.java')):
        t = sensor / f.name
        t.write_text(read('sensor/' + f.name), encoding='utf-8')
        files.append(t)
    seal = src / 'com/yourname/radaraddon/seal'
    seal.mkdir(parents=True)
    shutil.copyfile(SEAL, seal / 'SealLoad.java')
    files.append(seal / 'SealLoad.java')
    dbg = src / 'com/yourname/radaraddon/debug'
    dbg.mkdir(parents=True)
    for name in ('TickOccupancyProbe.java', 'DebugProbe.java'):
        shutil.copyfile(DEBUG / name, dbg / name)
        files.append(dbg / name)
    h = sensor / HARNESS.name
    shutil.copyfile(HARNESS, h)
    files.append(h)
    acm = src / 'com/yourname/radaraddon/ai/acm'
    acm.mkdir(parents=True)
    (acm / 'AcmRadarModel.java').write_text(read('ai/acm/AcmRadarModel.java'), encoding='utf-8')
    (acm / 'AltAcmHarness.java').write_text(ACM_HARNESS, encoding='utf-8')
    files += [acm / 'AcmRadarModel.java', acm / 'AltAcmHarness.java']
    return files, read


def run_all(jdk, mutant=None):
    work = Path(tempfile.mkdtemp(prefix='radar-alt-'))
    try:
        files, read = stage(work, mutant)
        out = work / 'out'
        out.mkdir()
        r = subprocess.run([tool(jdk, 'javac'), '--release', '17', '-encoding', 'UTF-8', '-nowarn', '-d', str(out)]
                           + [str(f) for f in files], capture_output=True, text=True)
        if r.returncode != 0:
            return None, ['compile failed:\n' + r.stdout + r.stderr]
        java = tool(jdk, 'java')
        k = subprocess.run([java, '-cp', str(out), 'com.yourname.radaraddon.sensor.RadarAltGainHarness'],
                           capture_output=True, text=True)
        if k.returncode != 0:
            return None, ['kernel harness failed:\n' + k.stdout + k.stderr]
        a = subprocess.run([java, '-cp', str(out), 'com.yourname.radaraddon.ai.acm.AltAcmHarness'],
                           capture_output=True, text=True)
        if a.returncode != 0:
            return None, ['acm harness failed:\n' + a.stdout + a.stderr]
        data = json.loads(k.stdout)
        acm = json.loads(a.stdout)
        return (data, acm, read), check(data, acm, read)
    finally:
        shutil.rmtree(work, ignore_errors=True)


def near(a, b, rel=0.01):
    return a is not None and b is not None and abs(a - b) <= rel * max(abs(b), 1e-9)


def strip(text):
    text = re.sub(r'/\*.*?\*/', '', text, flags=re.S)
    return re.sub(r'//[^\n]*', '', text)


def check(d, acm, read):
    bad = []

    def need(cond, msg):
        if not cond:
            bad.append(msg)

    # 1. curve points
    for alt, want in ((200, 1.0), (299, 1.0), (300, 1.1), (400, 2.05), (500, 3.0), (650, 4.0), (800, 5.0),
                      (1000, 5.0), (5000, 5.0), (0, 1.0)):
        need(near(d['mul_%d' % alt], want, 1e-9), 'curve f(%d)=%s want %s' % (alt, d['mul_%d' % alt], want))
    need(d['mul_nan'] == 1.0, 'curve f(NaN) must be 1')
    need(near(d['alt_y'], 500.0, 1e-12), 'altitudeM must be y - sea')
    # 2. 1200 m base x 500 m altitude = 3600 m (real kernel sweep, 5 m steps)
    need(near(d['free_base'], 1200.0, 0.01), 'free-space base range %s != ~1200' % d['free_base'])
    need(near(d['free_obs500'], 3600.0, 0.01), '1200 m x 500 m altitude = %s, want ~3600' % d['free_obs500'])
    need(near(d['free_obs300'], 1320.0, 0.01), '300 m altitude: %s, want ~1320' % d['free_obs300'])
    need(near(d['free_obs1000'], 6000.0, 0.01), '1000 m altitude: %s, want ~6000' % d['free_obs1000'])
    need(near(d['free_obs100'], d['free_base'], 0.005), 'below 300 m must be x1.0')
    need(near(d['free_snrmul_320'], d['free_snrmul_320_expect'], 1e-4), 'SNR multiplier must be mul^4')
    # 3. pair max rule
    need(near(d['pair_100_500'], 3.0, 1e-9) and near(d['pair_500_100'], 3.0, 1e-9), 'pair max(100,500) != 3')
    need(near(d['pair_800_300'], 5.0, 1e-9), 'pair max(800,300) != 5')
    need(near(d['pair_lowobs_hightgt'], 3.0 * d['pair_base'], 0.01),
         'low observer must see a 500 m target x3: %s vs base %s' % (d['pair_lowobs_hightgt'], d['pair_base']))
    need(near(d['pair_hiobs_hightgt'], 5.0 * d['pair_base'], 0.01), 'observer 800 / target 500 must be x5')
    # 4. ground / surface targets and non-airborne radars unaffected
    need(near(d['ground_sea_ratio'], 1.0, 1e-6), 'surface ship got the bonus (%s)' % d['ground_sea_ratio'])
    need(near(d['ground_plateau_ratio'], 1.0, 1e-6), 'ground vehicle on a plateau got the bonus (%s)'
         % d['ground_plateau_ratio'])
    need(near(d['air_plateau_ratio'], d['air_plateau_expect'], 1e-3),
         'aircraft 50 m over a plateau must get its target-term bonus (%s vs %s)'
         % (d['air_plateau_ratio'], d['air_plateau_expect']))
    need(near(d['pair_nan_800'], 5.0, 1e-9), 'pure pairMul keeps the target term (gate lives in kernelSnrMul)')
    need(near(d['pair_base'], 1200.0, 0.01), 'non-airborne query (altObsM NaN) must be x1 even vs a 500 m target: %s'
         % d['pair_base'])
    # 5. caps
    need(d['cap_last'] is not None and d['cap_last'] <= d['cap_max'], 'bonus exceeded maxRange: %s > %s'
         % (d['cap_last'], d['cap_max']))
    need(d['cap8000_last'] is not None and d['cap8000_last'] <= 8000.0, 'bonus exceeded the 8000 cap')
    need(near(d['boost_3000_5'], 8000.0, 1e-9) and near(d['boost_1200_3'], 3600.0, 1e-9), 'boostRange cap')
    # 6. clutter still applies after the bonus, unchanged
    need(d['clutter_hit'] is not None and d['clutter_hit'] > 0, 'clutter scene: no ground return')
    need(near(d['clutter_snr_ratio'], d['clutter_snr_expect'], 1e-3), 'clutter scene: SNR bonus %s != %s'
         % (d['clutter_snr_ratio'], d['clutter_snr_expect']))
    need(d['clutter_thresh_base'] > 1.5 * d['clutter_detect_snr'],
         'clutter scene: look-down clutter did not raise the threshold (%s)' % d['clutter_thresh_base'])
    need(d['clutter_thresh_nolook'] < 0.8 * d['clutter_thresh_base'],
         'clutter scene: the look-down clutter cell is not active (%s vs %s)'
         % (d['clutter_thresh_nolook'], d['clutter_thresh_base']))
    need(d['ksm_nan_air'] == 1.0, 'kernelSnrMul: non-airborne observer (NaN) must be x1 even vs an 800 m target')
    need(near(d['ksm_500_air'], 81.0, 1e-9), 'kernelSnrMul: 500 m observer vs air target = 3^4')
    need(near(d['clutter_thresh_bonus'], d['clutter_thresh_base'], 1e-4),
         'clutter threshold changed under the bonus (%s vs %s)' % (d['clutter_thresh_bonus'], d['clutter_thresh_base']))
    need(d['clutter_range_loss'] < 0.9, 'low target in clutter must still lose range with the bonus (%s)'
         % d['clutter_range_loss'])
    need(d['ridge_masked'] == 1.0, 'terrain-masked target became visible under a x5 bonus')
    # 7. ACM virtual nose radar
    need(near(acm['small_base'], 1200.0, 0.01), 'ACM small target base %s' % acm['small_base'])
    need(near(acm['small_x3'], 3600.0, 0.01), 'ACM 1200 x 3 = %s' % acm['small_x3'])
    need(acm['small_x1'] == acm['small_base'], 'ACM altMul 1 must equal the old model')
    need(near(acm['fighter_x5'], acm['alt_cap'], 1e-9), 'ACM boosted range must cap at ALT_MAX_RANGE')
    need(acm['fighter_x5_jam'] == acm['jam'], 'ACM jamming burn-through must still cap after the bonus')
    need(near(acm['ring_x3'], 6000.0, 1e-9), 'ACM ring range x3')
    need(acm['query_x1'] == acm['max_range'] and acm['query_x5'] == acm['alt_cap'], 'ACM query radius')
    need(acm['alt_cap'] < 8000.0, 'ACM ALT_MAX_RANGE must stay inside the 8000 airborne search range')
    # 8. static wiring (Minecraft-facing, cannot compile here)
    gain = read('sensor/RadarAltitudeGain.java')
    rule = read('radar/AirTargetRule.java')
    g = re.search(r'AIR_CLEARANCE = ([\d.]+);', gain)
    r = re.search(r'AIR_CLEARANCE = ([\d.]+);', rule)
    need(g and r and float(g.group(1)) == float(r.group(1)), 'AIR_CLEARANCE must match AirTargetRule')
    hud = strip(read('client/hmd/AirborneHmdHud.java'))
    m = re.search(r'private static float ownAlt\(.*?\n    }', hud, flags=re.S)
    need(m and 'RadarAltitude.shipAltM(mc.level, radarPos, mc.player.position())' in m.group(0),
         'HUD ALT must come from RadarAltitude.shipAltM')
    alt = strip(read('radar/RadarAltitude.java'))
    need('RadarAltitudeGain.altitudeM(' in alt and 'getShipPos(ship)' in alt, 'RadarAltitude must use the pure helper')
    sc = strip(read('radar/ScanContext.java'))
    fa = re.search(r'public static ScanContext forAirborne\(.*?\n    }', sc, flags=re.S)
    need(fa and 'ctx.observerAltM = RadarAltitude.shipAltM(level, pos, ctx.origin)' in fa.group(0),
         'ScanContext.forAirborne must stamp observerAltM')
    need(sc.count('observerAltM = RadarAltitude') == 1, 'only the airborne factory may stamp observerAltM')
    need('c.observerAltM = observerAltM;' in sc, 'withBeam must carry observerAltM')
    ops = strip(read('radar/SensorScanOps.java'))
    need(ops.count('q.altObsM = ctx.observerAltM;') == 2, 'queryFrom and trackingQuery must pass altObsM')
    kq = strip(read('sensor/RadarQuery.java'))
    need('public double altObsM = Double.NaN;' in kq and 'q.altObsM = altObsM;' in kq, 'RadarQuery.altObsM + copy')
    kw = strip(read('sensor/RadarKernelWork.java'))
    i_bonus = kw.find('RadarAltitudeGain.kernelSnrMul(')
    i_look = kw.find('boolean lookDownCell')
    need(0 < i_bonus < i_look, 'kernel bonus must sit before the clutter / look-down thresholds')
    acm_r = strip(read('ai/acm/AcmRadar.java'))
    need('RadarAltitude.shipAltM(sl, worldPosition, own)' in acm_r and 'RadarAltitudeGain.pairMul(' in acm_r
         and 'jammed, altMul)' in acm_r and 'AcmRadarModel.queryRange(' in acm_r, 'AcmRadar wiring')
    need(acm_r.find('AcmSense.airborne(') > acm_r.find('jammed, altMul)'), 'ACM air gate / LOS must stay after range')
    return bad


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--jdk')
    ap.add_argument('--no-mutants', action='store_true')
    args = ap.parse_args()
    res, bad = run_all(args.jdk)
    if res:
        d, acm, _ = res
        print('free-space: base %.0f  obs300 %.0f  obs500 %.0f  obs1000 %.0f' % (
            d['free_base'], d['free_obs300'], d['free_obs500'], d['free_obs1000']))
        print('pair: base %.0f  low-obs/500m-tgt %.0f  800-obs/500m-tgt %.0f' % (
            d['pair_base'], d['pair_lowobs_hightgt'], d['pair_hiobs_hightgt']))
        print('clutter: thresh %.3f (detectSnr %.2f) -> range loss x%.3f with bonus; ridge masked=%s' % (
            d['clutter_thresh_bonus'], d['clutter_detect_snr'], d['clutter_range_loss'], d['ridge_masked'] == 1.0))
        print('clutter diag: hit %.0f target R %.0f thresh base %.3f no-lookdown %.3f' % (
            d['clutter_hit'], d['clutter_R'], d['clutter_thresh_base'], d['clutter_thresh_nolook']))
        print('ACM: small %.0f -> x3 %.0f; fighter x5 %.0f (cap); jammed %.0f' % (
            acm['small_base'], acm['small_x3'], acm['fighter_x5'], acm['fighter_x5_jam']))
    if bad:
        for b in bad:
            print('FAIL', b)
        return 1
    print('OK all checks')
    if args.no_mutants:
        return 0
    escaped = []
    for name, (_, _, _, what) in MUTANTS.items():
        _, mbad = run_all(args.jdk, name)
        if mbad:
            print('mutant %s (%s) caught: %s' % (name, what, mbad[0].splitlines()[0]))
        else:
            escaped.append(name)
            print('mutant %s (%s) ESCAPED' % (name, what))
    if escaped:
        print('FAIL mutants escaped: ' + ', '.join(escaped))
        return 1
    print('OK %d/%d mutants caught' % (len(MUTANTS), len(MUTANTS)))
    return 0


if __name__ == '__main__':
    sys.exit(main())
