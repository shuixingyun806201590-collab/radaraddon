"""PL-008 A1+A2: compile the REAL pure ACM classes with javac + tiny stubs and check perception, threat
inference, defense, WEZ, fire control, support, brain, toggle; plus source guards and mutation demos.

Usage: python3 tools/ai/test_acm_a1a2.py [--jdk <JDK 17+>] [--no-demo] [--radar-only]
--radar-only restricts only the WEZ source comparison. All harness checks still run.
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'tools/ai'))


def tool(name: str) -> str:
    """--jdk, then JAVA_HOME, then PATH; with or without .exe (W1/EW-10 convention)."""
    jdk = None
    if '--jdk' in sys.argv:
        jdk = sys.argv[sys.argv.index('--jdk') + 1]
    jdk = jdk or os.environ.get('JAVA_HOME')
    if jdk:
        for cand in (name, name + '.exe'):
            path = Path(jdk) / 'bin' / cand
            if path.exists():
                return str(path)
    found = shutil.which(name)
    if found:
        return found
    raise SystemExit('No ' + name + ' found; pass --jdk <JDK 17> or set JAVA_HOME')


ACM = ROOT / 'src/main/java/com/yourname/radaraddon/ai/acm'
FIGHTER = ROOT / 'src/main/java/com/yourname/radaraddon/ai/FighterAirPilot.java'
WEZ = ROOT / 'src/main/resources/data/radaraddon/acm/wez.json'
HARNESS = ROOT / 'tools/ai/acm/AcmHarness.java'
# AcmObservation / AcmTrack use the real, Minecraft-independent radar estimate.
PURE_RADAR = [ACM.parents[1] / 'radar' / (name + '.java') for name in (
    'RadarObservation', 'AirborneTrackSlot', 'AirborneTrackFile', 'AirborneTrackQuality', 'AirborneCaptureState')]
PURE = [
    'AcmSelf', 'AcmContact', 'AcmThreatView', 'AcmCommand', 'AcmManeuverHook', 'AcmManeuvers', 'AcmKinds',
    'AcmMissileSpec', 'AcmMissileModel', 'AcmObservation', 'AcmTrack', 'AcmRwr', 'AcmPerception',
    'AcmDatalinkEntry', 'AcmDatalink', 'AcmMissileSighting', 'AcmMissileTrack', 'AcmThreat', 'AcmGeo',
    'AcmDefenseChoice', 'AcmDefense', 'AcmM39', 'AcmBeamHoldParams', 'AcmBeamHold', 'AcmJson', 'AcmWez', 'AcmShot',
    'AcmShotBook', 'AcmLoadout', 'AcmFireInput',
    'AcmFireDecision', 'AcmFireControl', 'AcmBrainInput', 'AcmBrain',
    # PL-008 integration: unit contract, difficulty tier, virtual radar model, TAOV omega mapping.
    'AcmUnits', 'AcmTier', 'AcmRadarModel', 'AcmTurnLimit',
    # ACM training: tunable genome, per-ship genome registry, tiers.json book.
    'AcmGenome', 'AcmGenomes', 'AcmTierBook',
]
# Minecraft-facing but compiled against the stubs below for the SavedData / toggle round trip.
STUBBED = ['AcmSavedData', 'AcmToggle']
ADAPTERS = ['AcmPilot', 'AcmSense', 'AcmRadar', 'AcmRacks', 'AcmSpecs', 'AcmCommands']

STUBS = {
    'net/minecraft/nbt/CompoundTag.java': '''
package net.minecraft.nbt;
import java.util.HashMap;
public class CompoundTag {
  private final HashMap<String, Object> m = new HashMap<>();
  public void putBoolean(String k, boolean v) { m.put(k, v); }
  public boolean getBoolean(String k) { Object v = m.get(k); return v instanceof Boolean b && b; }
  public void putDouble(String k, double v) { m.put(k, v); }
  public double getDouble(String k) { Object v = m.get(k); return v instanceof Double d ? d : 0.0; }
  public void putInt(String k, int v) { m.put(k, v); }
  public int getInt(String k) { Object v = m.get(k); return v instanceof Integer i ? i : 0; }
  public boolean contains(String k) { return m.containsKey(k); }
}
''',
    'net/minecraft/world/level/saveddata/SavedData.java': '''
package net.minecraft.world.level.saveddata;
import net.minecraft.nbt.CompoundTag;
public abstract class SavedData {
  private boolean dirty;
  public abstract CompoundTag save(CompoundTag tag);
  public void setDirty() { dirty = true; }
  public boolean isDirty() { return dirty; }
}
''',
    'net/minecraft/world/level/storage/DimensionDataStorage.java': '''
package net.minecraft.world.level.storage;
import java.util.HashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;
public class DimensionDataStorage {
  private final HashMap<String, SavedData> m = new HashMap<>();
  @SuppressWarnings("unchecked")
  public <T extends SavedData> T computeIfAbsent(Function<CompoundTag, T> load, Supplier<T> make, String name) {
    SavedData d = m.get(name);
    if (d == null) { d = make.get(); m.put(name, d); }
    return (T) d;
  }
}
''',
    'net/minecraft/server/MinecraftServer.java': '''
package net.minecraft.server;
import net.minecraft.server.level.ServerLevel;
public class MinecraftServer {
  private final ServerLevel overworld = new ServerLevel(this);
  public ServerLevel overworld() { return overworld; }
}
''',
    'net/minecraft/server/level/ServerLevel.java': '''
package net.minecraft.server.level;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.DimensionDataStorage;
public class ServerLevel {
  private final MinecraftServer server;
  private final DimensionDataStorage storage = new DimensionDataStorage();
  public ServerLevel(MinecraftServer s) { server = s; }
  public MinecraftServer getServer() { return server; }
  public DimensionDataStorage getDataStorage() { return storage; }
}
''',
}

failures = []


def fail(msg):
    failures.append(msg)
    print('FAIL ' + msg)


def ok(msg):
    print('PASS ' + msg)


def strip_comments(text):
    text = re.sub(r'/\*.*?\*/', '', text, flags=re.S)
    return re.sub(r'//[^\n]*', '', text)


def build(tmp: Path, sources: dict) -> bool:
    for rel, body in STUBS.items():
        p = tmp / 'src' / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(body, encoding='utf-8')
    pkg = tmp / 'src/com/yourname/radaraddon/ai/acm'
    pkg.mkdir(parents=True, exist_ok=True)
    for name, text in sources.items():
        (pkg / (name + '.java')).write_text(text, encoding='utf-8')
    (pkg / 'AcmHarness.java').write_text(HARNESS.read_text(encoding='utf-8'), encoding='utf-8')
    files = [str(p) for p in (tmp / 'src').rglob('*.java')]
    files.extend(str(p) for p in PURE_RADAR)
    out = tmp / 'out'
    out.mkdir(exist_ok=True)
    r = subprocess.run([tool('javac'), '-encoding', 'UTF-8', '--release', '17', '-nowarn', '-d', str(out)] + files,
                       capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stdout + r.stderr)
        return False
    return True


def run(tmp: Path, group: str):
    return subprocess.run([tool('java'), '-cp', str(tmp / 'out'), 'com.yourname.radaraddon.ai.acm.AcmHarness', group,
                           str(WEZ)], capture_output=True, text=True)


def real_sources() -> dict:
    return {n: (ACM / (n + '.java')).read_text(encoding='utf-8') for n in PURE + STUBBED}


def harness_checks():
    with tempfile.TemporaryDirectory() as d:
        tmp = Path(d)
        if not build(tmp, real_sources()):
            fail('compile real pure ACM classes')
            return
        ok('real pure ACM classes compile with stubs')
        r = run(tmp, 'all')
        print(r.stdout.strip())
        if r.returncode != 0:
            fail('harness checks (see FAIL lines above) ' + r.stderr.strip()[-400:])
        else:
            ok('harness checks')


def source_guards():
    # Purity: the brain classes never touch Minecraft.
    before = len(failures)
    for path in PURE_RADAR:
        text = strip_comments(path.read_text(encoding='utf-8')).replace('package com.yourname.radaraddon.radar;', '')
        if re.search(r'\bnet\.minecraft|com\.yourname\.radaraddon\.', text):
            fail(f'{path.stem} is not pure')
    for n in PURE:
        text = strip_comments((ACM / (n + '.java')).read_text(encoding='utf-8'))
        if n in ('AcmObservation', 'AcmTrack'):
            text = text.replace('import com.yourname.radaraddon.radar.RadarObservation;', '')
        if re.search(r'\bnet\.minecraft|\bnet\.minecraftforge|com\.yourname\.radaraddon\.(?!ai\.acm)', text):
            fail(f'{n} is not pure')
    if len(failures) == before:
        ok('pure ACM and radar observation classes import no Minecraft or unrelated mod types')
    # Top-level only: no nested types, records, enums or switch in the ACM package (tick-path rule).
    for path in sorted(ACM.glob('*.java')):
        text = strip_comments(path.read_text(encoding='utf-8'))
        if re.search(r'\n[ \t]+(?:public |private |protected |static |final |abstract )*(?:class|interface|enum|record)\s+\w',
                     text):
            fail(f'{path.name} declares a nested type')
        if re.search(r'^\s*(?:public\s+)?(?:enum|record)\s', text, re.M) or re.search(r'\bswitch\s*\(', text):
            fail(f'{path.name} uses enum/record/switch')
    ok('ACM package: top-level classes only, no enum/record/switch')
    # Launch only through racks.
    for path in sorted(ACM.glob('*.java')):
        text = strip_comments(path.read_text(encoding='utf-8'))
        for bad in ('addFreshEntity', 'EntityType', 'ForgeRegistries', 'MissileGuidanceSystem', '.create(',
                    'tryAirRack', 'spawnFallbackChaff', 'DecoyCloudIndex'):
            if bad in text:
                fail(f'{path.name} uses {bad} (ACM must launch through racks only)')
    racks = strip_comments((ACM / 'AcmRacks.java').read_text(encoding='utf-8'))
    if 'DsFireGate.fireSlot(' not in racks:
        fail('AcmRacks does not use DsFireGate.fireSlot')
    pilot = strip_comments((ACM / 'AcmPilot.java').read_text(encoding='utf-8'))
    if 'AcmRacks.fire(' not in pilot:
        fail('AcmPilot does not launch through AcmRacks')
    ok('ACM launches only through real racks (DsFireGate.fireSlot)')
    # Fair sensing: no NBT, no omniscient enumeration in the ACM package.
    for path in sorted(ACM.glob('*.java')):
        text = strip_comments(path.read_text(encoding='utf-8'))
        for bad in ('getAllShips', 'target_ship', 'getPersistentData', 'RwrScan', 'DsAirSense', 'RadiatingEmitterIndex',
                    'TargetReservations', 'DsV2Bindings', 'pickNearestGun', 'refreshAim'):
            if bad in text:
                fail(f'{path.name} uses {bad}')
    sense = strip_comments((ACM / 'AcmSense.java').read_text(encoding='utf-8'))
    for need in ('AiRwrSense.sense(', 'CiwsVsTargeting.clearLos(', 'AcmPerception.visualAllowed(', 'threat.observe('):
        if need not in sense:
            fail(f'AcmSense lacks {need}')
    ok('ACM perception uses only radar / RWR / visual LOS / datalink, never missile NBT')
    # Commands + SavedData.
    cmd = (ACM / 'AcmCommands.java').read_text(encoding='utf-8')
    if '"radar_acm"' not in cmd or 'hasPermission(2)' not in cmd or '@Mod.EventBusSubscriber' not in cmd:
        fail('AcmCommands registration')
    for word in ('"on"', '"off"', '"status"'):
        if word not in cmd:
            fail('AcmCommands lacks ' + word)
    saved = (ACM / 'AcmSavedData.java').read_text(encoding='utf-8')
    if '"radaraddon_acm_v1"' not in saved or 'overworld().getDataStorage()' not in saved:
        fail('AcmSavedData name / storage')
    ok('/radar_acm on|off|status (op 2) on SavedData radaraddon_acm_v1')
    fighter_guard()
    spec_guard()
    wez_check = [sys.executable, str(ROOT / 'tools/ai/acm_wez_gen.py'), '--check']
    if '--radar-only' in sys.argv:
        print('WEZ source comparison restricted to radar rows (--radar-only)')
        wez_check.append('--radar-only')
    r = subprocess.run(wez_check, capture_output=True, text=True)
    if r.returncode != 0:
        fail('wez.json vs source: ' + r.stdout.strip())
    else:
        ok(r.stdout.strip())
    r = subprocess.run([sys.executable, str(ROOT / 'tools/ai/check_ai_sense_guard.py')], capture_output=True, text=True)
    if r.returncode != 0:
        fail('ai sense guard: ' + r.stdout.strip())
    else:
        ok(r.stdout.strip())


def fighter_guard():
    text = FIGHTER.read_text(encoding='utf-8')
    body = strip_comments(text)
    calls = body.count('tickAcm(sl, ship, worldPosition, myId)')
    if calls != 1 or body.count('private boolean tickAcm(') != 1:
        fail(f'tickAcm must have exactly one call site (found {calls})')
    m = re.search(r'tickComposed\(sl, ship, worldPosition, myId\)\) \{\s*return;\s*\}\s*'
                  r'if \(tickAcm\(sl, ship, worldPosition, myId\)\) \{\s*return;\s*\}\s*'
                  # 台架专用：只在 BenchAcmGate.watches(myId)（台架本局的船）时清死目标，平时不进
                  r'(?:if \(com\.yourname\.radaraddon\.bench\.BenchAcmGate\.watches\(myId\)[^{]*\{[^{}]*\}\s*)?'
                  r'refreshAim\(sl\);', body)
    if not m:
        fail('tickAcm hook is not the single call between tickComposed and refreshAim')
    decl = body[body.find('private boolean tickAcm('):]
    first = decl[decl.find('{') + 1:].lstrip()
    # ACM training (per-side ACM on/off in driven bench rounds) widened the toggle to the per-ship form;
    # without a bench override AcmToggle.enabled(sl, myId) == AcmToggle.enabled(sl).
    if not first.startswith('if (!AcmToggle.enabled(sl, myId) || !acmEligible(sl, worldPosition, myId)) {'):
        fail('tickAcm does not check the toggle first')
    if 'TaovAirFlightBridge.tickTakeover(sl, ship, cmd.dx, cmd.dy, cmd.dz, AcmUnits.toTaovSpeed(cmd.speed))' not in body:
        fail('ACM command not applied through TaovAirFlightBridge.tickTakeover with the AcmUnits actuator conversion')
    # OFF path unchanged: while developing on an acm-* branch, against the integrate base the file only
    # gains lines. On integrate itself (or any other branch) other work legitimately edits this file,
    # and the merge base is HEAD, so the diff check is meaningless there; the structural checks above stay.
    br = subprocess.run(['git', '-C', str(ROOT), 'rev-parse', '--abbrev-ref', 'HEAD'], capture_output=True, text=True)
    if br.returncode != 0 or not br.stdout.strip().startswith('acm-'):
        ok('FighterAirPilot hook shape (OFF-path diff check only runs on acm-* branches)')
        return
    base = None
    for ref in ('origin/integrate-20261014', 'integrate-20261014'):
        r = subprocess.run(['git', '-C', str(ROOT), 'merge-base', 'HEAD', ref], capture_output=True, text=True)
        if r.returncode == 0:
            base = r.stdout.strip()
            break
    if not base:
        print('WARN no integrate base ref; OFF-path diff check skipped')
        ok('FighterAirPilot hook shape')
        return
    r = subprocess.run(['git', '-C', str(ROOT), 'diff', '-U0', base, '--', str(FIGHTER.relative_to(ROOT))],
                       capture_output=True, text=True)
    # The only line allowed to change is the ACM hook's own toggle check (per-ship form, see above).
    toggle_old = '-\t\tif (!AcmToggle.enabled(sl) || !acmEligible(sl, worldPosition, myId)) {'
    removed = [l for l in r.stdout.splitlines() if l.startswith('-') and not l.startswith('---')
               and l != toggle_old]
    added = [l[1:] for l in r.stdout.splitlines() if l.startswith('+') and not l.startswith('+++')]
    if removed:
        fail('FighterAirPilot lost lines vs integrate base (OFF path must be unchanged): ' + removed[0])
    if added and not any('tickAcm' in l or 'AcmToggle.enabled(sl, myId)' in l for l in added):
        fail('FighterAirPilot diff does not contain the ACM hook')
    ok(f'FighterAirPilot: only additions vs {base[:8]} ({len(added)} lines), hook between tickComposed and refreshAim')


def spec_guard():
    import acm_wez_gen
    before = len(failures)
    specs = acm_wez_gen.load_specs()
    # AcmSpecs builds IR from rack 13. The generic IR_FOX2 branch is a different fallback.
    src = acm_wez_gen.SRC
    consts = acm_wez_gen.java_constants(src / 'combat/CombatRangeConfig.java')
    profiles = strip_comments((src / 'MissileFlightProfiles.java').read_text(encoding='utf-8'))
    ir = re.search(r'if \(ir == IrSeekerSpec\.AIRCRAFT_FLIGHT_1\)\s*\{\s*return p\(([^;]+)\);', profiles)
    if not ir or len(acm_wez_gen.split_args(ir[1])) != len(acm_wez_gen.P_FIELDS):
        fail('missing or malformed AIRCRAFT_FLIGHT_1 profile')
        return
    fields = dict(zip(acm_wez_gen.P_FIELDS, acm_wez_gen.split_args(ir[1])))
    specs['IR_FOX2'] = {name: acm_wez_gen.evaluate(fields[name], consts) for name in
                        ('thrust', 'boostTicks', 'burnTicks', 'boostMul', 'maxSpeed', 'minSpeed',
                         'coastDrag', 'minControlSpeed')}
    specs['IR_FOX2']['maxFly'] = acm_wez_gen.evaluate('CLOSE_AAM_1_FLY', consts)
    text = (ACM / 'AcmMissileSpec.java').read_text(encoding='utf-8')
    blocks = re.findall(r'new AcmMissileSpec\(kind, ([^;]+)\);', text)
    names = ['IR_FOX2', 'SARH_FOX1', 'ARH_FOX3_MED', 'ARH_FOX3_FAR', 'ARH_FOX3_MED_2']
    if len(blocks) != len(names):
        fail(f'expected {len(names)} ACM fallback profiles, found {len(blocks)}')
        return
    for key, blk in zip(names, blocks):
        args = [a.strip() for a in acm_wez_gen.split_args(blk)]
        s = specs[key]
        want = [s['thrust'], s['boostTicks'], s['burnTicks'], s['boostMul'], s['maxSpeed'], s['minSpeed'],
                s['coastDrag']]
        got = [float(a) for a in args[:7]]
        if any(abs(a - b) > 1e-9 for a, b in zip(got, want)) or abs(float(args[8]) - s['minControlSpeed']) > 1e-9 \
                or abs(float(args[9]) - s['maxFly']) > 1e-9:
            fail(f'AcmMissileSpec.defaults({key}) drifted from MissileFlightProfiles: {got} vs {want}')
    if len(failures) == before:
        ok('AcmMissileSpec.defaults match MissileFlightProfiles / CombatRangeConfig')


DEMOS = [
    ('fire control without the Rmax limit', 'AcmFireControl', 'if (!(in.range <= rmax)) {', 'if (false) {', 'fire'),
    ('IR missile needs no visual', 'AcmFireControl', 'if (!in.visual) {', 'if (false) {', 'fire'),
    ('radar missile without lock', 'AcmFireControl', 'if (!in.radarLocked) {', 'if (false) {', 'fire'),
    ('three missiles per target', 'AcmShotBook', 'MAX_IN_AIR_PER_TARGET = 2;', 'MAX_IN_AIR_PER_TARGET = 3;', 'fire'),
    ('no launch spacing', 'AcmShotBook', 'MIN_SPACING = 40L;', 'MIN_SPACING = 0L;', 'fire'),
    ('coasting missile visible', 'AcmThreat', 'return burning && clearLos', 'return clearLos', 'threat'),
    ('inbound ignores closing', 'AcmThreat', 'if (closing <= 0.05) return false;', '', 'threat'),
    ('contacts never dropped', 'AcmTrack', 'DROP_TICKS = 200L;', 'DROP_TICKS = 2000000L;', 'perception'),
    ('visual beyond 2000', 'AcmPerception', 'range <= VISUAL_RANGE', 'range <= 1.0e9', 'perception'),
    ('datalink crosses teams', 'AcmDatalink', 'Map<Long, AcmDatalinkEntry> mates = teams == null ? null : teams.get(team);',
     'Map<Long, AcmDatalinkEntry> mates = teams == null ? null : teams.values().iterator().next();', 'datalink'),
    ('flares against radar', 'AcmDefense', 'int decoy = radar ? AcmCommand.DECOY_CHAFF', 'int decoy = radar ? AcmCommand.DECOY_FLARE',
     'defense'),
    ('drag even with energy left', 'AcmDefense', 'if (v.visual && dragDefeats) {', 'if (v.visual) {', 'defense'),
    ('support ends at launch', 'AcmShotBook', 'if (spec.illumination) {', 'if (false) {', 'support'),
    ('unlimited decoys', 'AcmBrain', 'decoysUsed < DECOY_BUDGET', 'decoysUsed < 100000', 'brain'),
    ('toggle default on', 'AcmSavedData', 'private boolean enabled;', 'private boolean enabled = true;', 'toggle'),
]


def demos():
    for name, cls, old, new, group in DEMOS:
        src = real_sources()
        if old not in src[cls]:
            fail(f'demo "{name}": anchor missing in {cls}')
            continue
        src[cls] = src[cls].replace(old, new, 1)
        with tempfile.TemporaryDirectory() as d:
            tmp = Path(d)
            if not build(tmp, src):
                fail(f'demo "{name}" did not compile')
                continue
            r = run(tmp, group)
            if r.returncode == 0:
                fail(f'demo "{name}" was NOT caught')
            else:
                caught = [l for l in r.stdout.splitlines() if l.startswith('FAIL')]
                print(f'demo fail {name}: ' + (caught[0][5:] if caught else 'exit != 0'))
    # Guard demo: a planted omniscient read in the ACM package is flagged.
    with tempfile.TemporaryDirectory() as d:
        root = Path(d)
        dst = root / 'src/main/java/com/yourname/radaraddon/ai/acm'
        dst.mkdir(parents=True)
        (dst / 'AcmPlanted.java').write_text(
            'package x; class AcmPlanted { void f(Object sl) { VS2ReflectionHelper.getAllShips(sl); '
            'long t = e.getPersistentData().getLong("target_ship"); } }\n', encoding='utf-8')
        r = subprocess.run([sys.executable, str(ROOT / 'tools/ai/check_ai_sense_guard.py'), '--root', str(root)],
                           capture_output=True, text=True)
        if r.returncode == 0:
            fail('guard demo: planted getAllShips / target_ship not flagged')
        else:
            print('demo fail planted ACM omniscient read: ' + r.stdout.splitlines()[0])


def main():
    harness_checks()
    source_guards()
    if '--no-demo' not in sys.argv:
        demos()
    if failures:
        print(f'{len(failures)} failure(s)')
        return 1
    print('acm a1a2 ok')
    return 0


if __name__ == '__main__':
    sys.exit(main())
