"""PL-008 ACM integration (A1/A2 brain + A3/A4 maneuver layer): compile the REAL ai/acm + ai/acm/maneuver classes
with the A1/A2 Minecraft stubs and run tools/ai/acm/AcmIntegrationHarness.java (units round trip through AcmBrain and
the actuator, install idempotent, omega mapping, virtual radar range model, tier SavedData round trip, persona ->
fire-control aggression); compile the real DsLaunchContext against tiny stubs and check the host-ship stamp; plus
source guards (omega write/restore, host_ship stamping path, no decoy cloud under ACM, tier command, logging,
maneuver purity guard demo).

Usage: python3 tools/ai/test_acm_integration.py [--jdk <JDK 17+>]
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'tools/ai'))
import test_acm_a1a2 as a12  # noqa: E402  (STUBS, PURE, STUBBED, tool(), strip_comments())

tool = a12.tool
strip = a12.strip_comments
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
ACM = SRC / 'ai/acm'
MAN = ACM / 'maneuver'
FIGHTER = SRC / 'ai/FighterAirPilot.java'
HARNESS = ROOT / 'tools/ai/acm/AcmIntegrationHarness.java'
WEZ = ROOT / 'src/main/resources/data/radaraddon/acm/wez.json'

failures = []


def fail(msg):
    failures.append(msg)
    print('FAIL ' + msg)


def ok(msg):
    print('PASS ' + msg)


def read(path: Path) -> str:
    return path.read_text(encoding='utf-8')


def body_of(text: str, signature: str) -> str:
    """Text of a Java method body starting at signature (brace matched)."""
    i = text.find(signature)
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
                return text[j:k + 1]
    return text[j:]


def javac(files, out: Path):
    return subprocess.run([tool('javac'), '-encoding', 'UTF-8', '--release', '17', '-nowarn', '-d', str(out)]
                          + [str(f) for f in files], capture_output=True, text=True)


# ---------------------------------------------------------------- harness
def harness():
    with tempfile.TemporaryDirectory() as d:
        tmp = Path(d)
        src = tmp / 'src'
        files = []
        for rel, text in a12.STUBS.items():
            p = src / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding='utf-8')
            files.append(p)
        pkg = src / 'com/yourname/radaraddon/ai/acm'
        (pkg / 'maneuver').mkdir(parents=True, exist_ok=True)
        for name in a12.PURE + a12.STUBBED:
            p = pkg / (name + '.java')
            p.write_text(read(ACM / (name + '.java')), encoding='utf-8')
            files.append(p)
        for path in sorted(MAN.glob('*.java')):
            p = pkg / 'maneuver' / path.name
            p.write_text(read(path), encoding='utf-8')
            files.append(p)
        h = pkg / 'AcmIntegrationHarness.java'
        h.write_text(read(HARNESS), encoding='utf-8')
        files.append(h)
        out = tmp / 'out'
        out.mkdir()
        r = javac(files, out)
        if r.returncode != 0:
            fail('compile real ai/acm + maneuver + integration harness\n' + r.stdout + r.stderr)
            return
        ok('real ai/acm + ai/acm/maneuver compile together (contract types once, from ai/acm)')
        r = subprocess.run([tool('java'), '-cp', str(out), 'com.yourname.radaraddon.ai.acm.AcmIntegrationHarness', 'all',
                            str(WEZ)], capture_output=True, text=True)
        print(r.stdout.strip())
        if r.returncode != 0 or 'PASS all' not in r.stdout:
            fail('integration harness ' + r.stderr.strip()[-400:])
        else:
            ok('integration harness')
    no_ring = re.search(r'NO_RING_RANGE = ([\d.]+);', read(SRC / 'ai/BvrRadarGate.java'))
    if not no_ring or float(no_ring.group(1)) != 400.0:
        fail('BvrRadarGate.NO_RING_RANGE changed; update BvrNoRing in the harness')


# ---------------------------------------------------------------- host ship stamp (real DsLaunchContext)
LAUNCH_STUBS = {
    'net/minecraft/nbt/CompoundTag.java': '''
package net.minecraft.nbt;
import java.util.HashMap;
public class CompoundTag {
  private final HashMap<String, Object> m = new HashMap<>();
  public void putBoolean(String k, boolean v) { m.put(k, v); }
  public boolean getBoolean(String k) { Object v = m.get(k); return v instanceof Boolean b && b; }
  public void putLong(String k, long v) { m.put(k, v); }
  public long getLong(String k) { Object v = m.get(k); return v instanceof Long l ? l : 0L; }
  public void putString(String k, String v) { m.put(k, v); }
  public boolean contains(String k) { return m.containsKey(k); }
}
''',
    'net/minecraft/world/entity/Entity.java': '''
package net.minecraft.world.entity;
import net.minecraft.nbt.CompoundTag;
public class Entity {
  public net.minecraft.world.level.Level level(){return null;}
  public boolean isRemoved(){return false;}
  public java.util.UUID getUUID(){return java.util.UUID.randomUUID();}
  private final CompoundTag tag = new CompoundTag();
  public CompoundTag getPersistentData() { return tag; }
}
''',
    'com/yourname/radaraddon/eo/OpticalWeaponService.java': '''
package com.yourname.radaraddon.eo;
public final class OpticalWeaponService {
  public static boolean owns(net.minecraft.world.entity.Entity e) { return false; }
}
''',
    'LaunchHarness.java': '''
import com.yourname.radaraddon.deadlystrike.DsLaunchContext;
import net.minecraft.world.entity.Entity;
public final class LaunchHarness {
  public static void main(String[] a) {
    int bad = 0;
    DsLaunchContext.begin(9L, true, 77L);
    Entity e = new Entity();
    DsLaunchContext.stampIfPending(e);
    DsLaunchContext.end();
    if (e.getPersistentData().getLong("radaraddon_host_ship") != 77L) { System.out.println("FAIL host not stamped"); bad++; }
    if (e.getPersistentData().getLong("target_ship") != 9L) { System.out.println("FAIL target stamp lost"); bad++; }
    DsLaunchContext.begin(9L, true);
    Entity f = new Entity();
    DsLaunchContext.stampIfPending(f);
    DsLaunchContext.end();
    if (f.getPersistentData().contains("radaraddon_host_ship")) { System.out.println("FAIL legacy begin stamps host"); bad++; }
    Entity g = new Entity();
    g.getPersistentData().putLong("radaraddon_host_ship", 5L);
    DsLaunchContext.begin(9L, true, 77L);
    DsLaunchContext.stampIfPending(g);
    DsLaunchContext.end();
    if (g.getPersistentData().getLong("radaraddon_host_ship") != 5L) { System.out.println("FAIL existing host overwritten"); bad++; }
    Entity h = new Entity();
    DsLaunchContext.stampIfPending(h);
    if (h.getPersistentData().contains("radaraddon_host_ship")) { System.out.println("FAIL stamped outside a launch"); bad++; }
    System.out.println(bad == 0 ? "launch ok" : "launch bad " + bad);
    System.exit(bad == 0 ? 0 : 1);
  }
}
''',
}


LAUNCH_STUBS.update({
    'net/minecraft/world/level/Level.java': 'package net.minecraft.world.level;public class Level {}',
    'net/minecraft/server/level/ServerLevel.java': 'package net.minecraft.server.level;public class ServerLevel extends net.minecraft.world.level.Level {public net.minecraft.world.entity.Entity getEntity(java.util.UUID id){return null;}}',
    'net/minecraft/world/entity/projectile/Projectile.java': 'package net.minecraft.world.entity.projectile;public class Projectile extends net.minecraft.world.entity.Entity {}',
    'com/yourname/radaraddon/munition/runtime/MunitionRuntime.java': 'package com.yourname.radaraddon.munition.runtime;public class MunitionRuntime {public static Object live(net.minecraft.world.entity.Entity e){return null;}}',
})

def host_ship():
    with tempfile.TemporaryDirectory() as d:
        tmp = Path(d)
        files = []
        for rel, text in LAUNCH_STUBS.items():
            p = tmp / 'src' / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding='utf-8')
            files.append(p)
        p = tmp / 'src/com/yourname/radaraddon/deadlystrike/DsLaunchContext.java'
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(read(SRC / 'deadlystrike/DsLaunchContext.java'), encoding='utf-8')
        files.append(p)
        out = tmp / 'out'
        out.mkdir()
        r = javac(files, out)
        if r.returncode != 0:
            fail('compile real DsLaunchContext\n' + r.stdout + r.stderr)
            return
        r = subprocess.run([tool('java'), '-cp', str(out), 'LaunchHarness'], capture_output=True, text=True)
        if r.returncode != 0:
            fail('DsLaunchContext host stamp: ' + r.stdout.strip())
        else:
            ok('DsLaunchContext stamps radaraddon_host_ship only for host-carrying launches, never overwrites')
    ctx = strip(read(SRC / 'deadlystrike/DsLaunchContext.java'))
    dmg = read(SRC / 'combat/ShipDamageEvents.java')
    if 'NBT_HOST_SHIP = "radaraddon_host_ship"' not in ctx or 'HOST_SHIP = "radaraddon_host_ship"' not in dmg:
        fail('host key differs from ShipDamageEvents.attackerShip')
    gate = strip(read(SRC / 'deadlystrike/DsFireGate.java'))
    if 'return fireSlot(level, slot, targetShipId, policy, airThreat, 0L);' not in gate:
        fail('DsFireGate 5-arg fireSlot must delegate with host 0 (non-ACM launches unchanged)')
    if 'DsLaunchContext.begin(targetShipId, sam, host);' not in gate:
        fail('DsFireGate.fireSlot does not pass the host to DsLaunchContext')
    racks = strip(read(ACM / 'AcmRacks.java'))
    if 'DsFireGate.fireSlot(sl, slot, targetShipId, policy, true, myId)' not in racks:
        fail('AcmRacks does not launch with hostShipId = myId')
    filt = strip(read(SRC / 'combat/IncomingMunitionFilter.java'))
    iff = strip(read(SRC / 'combat/MunitionIffRule.java'))
    if ('LaunchIdentity.facts(level, ownShipId, ownCode, e)' not in filt
            or 'if (MunitionIffRule.friendly(facts)) return true;' not in filt
            or 'f.hostShip == own' not in iff or 'own(f)' not in iff):
        fail('IncomingMunitionFilter no longer ignores own host-stamped munitions')
    sense = strip(read(ACM / 'AcmSense.java'))
    if 'IncomingMunitionFilter.ignoreForWarnAndAps(sl, myId, own, e)' not in sense:
        fail('AcmSense must drop own missiles through IncomingMunitionFilter')
    for path in sorted(ACM.rglob('*.java')):
        if 'radaraddon_host_ship' in strip(read(path)):
            fail(f'{path.name} reads radaraddon_host_ship (must never be a target hint)')
    ok('ACM AAMs carry radaraddon_host_ship = launch ship; own missiles filtered; ACM never reads it')


# ---------------------------------------------------------------- source guards
def guards():
    pilot = strip(read(ACM / 'AcmPilot.java'))
    fighter = strip(read(FIGHTER))
    tune = strip(read(SRC / 'deadlystrike/DsTaovTuneApply.java'))
    turn = strip(read(ACM / 'AcmTurnLimit.java'))
    # 2. install
    if pilot.count('AcmManeuverBrain.install()') != 1 or 'if (maneuver == null) maneuver = AcmManeuverBrain.install();' not in pilot:
        fail('AcmPilot must install the maneuver brain once (lazy, idempotent)')
    if 'acm.maneuver' in fighter:
        fail('FighterAirPilot must not import the maneuver layer directly')
    ok('maneuver brain installed lazily by AcmPilot')
    # 1. units at exactly one actuator point
    tick_acm = body_of(fighter, 'private boolean tickAcm(')
    if 'AcmUnits.toTaovSpeed(cmd.speed)' not in tick_acm or re.search(r'cmd\.speed\s*\*\s*20', fighter):
        fail('FighterAirPilot must convert AcmCommand.speed only via AcmUnits.toTaovSpeed')
    man = strip(read(MAN / 'AcmManeuverBrain.java'))
    others = [p.name for p in MAN.glob('*.java') if p.name != 'AcmManeuverBrain.java' and 'AcmUnits' in read(p)]
    if man.count('AcmUnits.toPerTick(') < 2 or 'AcmUnits.toPerSecond(self.speed)' not in man or others:
        fail('maneuver layer must convert contract units only in AcmManeuverBrain (found also in %s)' % others)
    # lastSeenTick 只许当航迹年龄用（senseOf 的 age）；与速度分量同式出现 = 二次外推
    if re.search(r'lastSeenTick[^;]*\bv[xyz]\b|\bv[xyz]\b[^;]*lastSeenTick', man):
        fail('AcmManeuverBrain must not re-extrapolate contacts from lastSeenTick (already extrapolated)')
    for name in ('AcmSelf', 'AcmContact', 'AcmCommand'):
        if 'blocks/TICK' not in read(ACM / (name + '.java')):
            fail(f'{name} javadoc must state blocks/TICK')
    ok('one unit (blocks/tick) in the contract; conversions only at AcmManeuverBrain and the TAOV actuator')
    # 3. omega write / restore
    apply_tl = body_of(pilot, 'private void applyTurnLimit(')
    restore = body_of(pilot, 'private void restoreTurnLimit(')
    release = body_of(pilot, 'public void release(')
    if 'DsTaovTuneApply.writeTurnOmega(sl, myId, yaw, pitch)' not in apply_tl or 'AcmTurnLimit.yawOmega(m.state.maxTurnDeg)' not in apply_tl:
        fail('AcmPilot.applyTurnLimit must write the energy turn rate into TAOV')
    if 'tickCounter % OMEGA_FORCE_EVERY == 0' not in apply_tl or 'OMEGA_FORCE_EVERY = 40' not in pilot \
            or 'tickCounter % 40 == 0' not in tick_acm:
        fail('omega must be re-forced on the ticks FighterAirPilot re-applies the program tune (every 40)')
    if 'DsTaovTuneApply.writeTurnOmega(' not in restore or 'DsTaovTuneApply.apply(sl, myId' not in restore:
        fail('AcmPilot.restoreTurnLimit must put the airframe omega back and re-apply the program tune')
    if 'AcmLaunchEvents.QUEUE.cancel(sl, this);' not in release or release.index('restoreTurnLimit(sl);') > release.index('maneuver.forget(myId)'):
        fail('AcmPilot.release must cancel launches and restore omega before forgetting maneuver state')
    if 'maneuver.account(self, cmd)' not in pilot or 'maneuver.setMaxTurn(myId, airframeYawDeg)' not in pilot:
        fail('energy must be stepped every tick and aligned to CFG_YAW_RATE')
    if 'acm.release(sl, worldPosition);' not in tick_acm or fighter.count('acm.release(sl, worldPosition);') < 2:
        fail('FighterAirPilot must release (restore) when ACM turns off / the aircraft leaves / is removed')
    if 'setMaxYawOmega' not in body_of(tune, 'public static void writeTurnOmega(') \
            or 'setMaxPitchOmega' not in body_of(tune, 'public static void writeTurnOmega('):
        fail('DsTaovTuneApply.writeTurnOmega must use the same TAOV setters as the knobs')
    # 10-25 (TK-006 fix #1): the knob mapping lives in TaovFlightEnvelope; DsTaovTuneApply calls it.
    env = strip(read(SRC / 'compat/taov/TaovFlightEnvelope.java'))
    if 'TaovFlightEnvelope.yawOmegaOfKnob(yaw)' not in tune or 'Math.max(OMEGA_MIN, knob / KNOB_PER_OMEGA)' not in env \
            or 'KNOB_PER_OMEGA = 5.0f' not in env or 'OMEGA_MIN = 0.1f' not in env \
            or 'yawDegPerTick / 5.0' not in turn or 'MIN_OMEGA = 0.1' not in turn:
        fail('AcmTurnLimit omega mapping drifted from DsTaovTuneApply (yaw / 5, floor 0.1)')
    ok('energy turn limit written to TAOV omega (DsTaovTuneApply setters, yaw/5) and restored on leave')
    # 5. decoys
    racks_decoy = body_of(fighter, 'private void dumpRackDecoys(')
    if 'dumpChaff(' in tick_acm or 'spawnFallbackChaff' in tick_acm or 'dumpRackDecoys(sl, worldPosition)' not in tick_acm:
        fail('tickAcm must use rack dispensers only (dumpRackDecoys), never dumpChaff / decoy cloud')
    if not racks_decoy or 'spawnFallbackChaff' in racks_decoy or 'CountermeasureLauncherOps.tryFireCommanded' not in racks_decoy:
        fail('dumpRackDecoys must only fire real CountermeasureLauncherOps dispensers')
    if 'dumpRackDecoys(sl, worldPosition)' not in body_of(fighter, 'private void dumpChaff('):
        fail('all AI modes must use physical decoy dispensers')
    ok('decoys under all AI modes: real dispensers only; R2 removes the legacy virtual fallback')
    # 6. radar
    radar = strip(read(ACM / 'AcmRadar.java'))
    model = read(ACM / 'AcmRadarModel.java')
    # ALT-1 (11-06): the query radius may be the altitude-bonus radius AcmRadarModel.queryRange(...), still from the model.
    if 'AcmRadarModel.detectRange(' not in radar or ('queryAround(sl, own, AcmRadarModel.MAX_RANGE' not in radar
                                                       and 'AcmRadarModel.queryRange(' not in radar):
        fail('virtual radar must use AcmRadarModel range / query radius')
    if 'BvrRadarGate.SCAN_RANGE' in radar:
        fail('virtual radar still capped at BvrRadarGate.SCAN_RANGE')
    if '待 GPT 6 Astra 复核' not in model:
        fail('AcmRadarModel constants must be marked for review')
    if 'AcmSense.clearLos(sl, own, p, myId, id)' not in radar or 'tickReal(' not in body_of(radar, 'public long tick('):
        fail('virtual radar must keep LOS; real airborne radar keeps priority')
    if 'ownRadarJammed(sl, own, myId)' not in radar:
        fail('virtual radar must respect jamming')
    search = re.search(r'SEARCH_RANGE = (\d+);', read(SRC / 'block/entity/AirborneRadarBlockEntity.java'))
    mx = float(re.search(r'MAX_RANGE = ([\d.]+);', model).group(1))
    if not search or mx >= float(search.group(1)):
        fail('virtual radar MAX_RANGE must stay inside the airborne radar block search range')
    alt = re.search(r'ALT_MAX_RANGE = ([\d.]+);', model)
    if alt and float(alt.group(1)) >= float(search.group(1)):
        fail('virtual radar ALT_MAX_RANGE (altitude bonus cap) must stay inside the airborne radar block search range')
    ok('virtual nose radar: size/ring model <= %.0f, LOS, gimbal, jamming; real radar first' % mx)
    # 7. tier command / status
    cmds = read(ACM / 'AcmCommands.java')
    for word in ('Commands.literal("tier")', '"rookie"', '"veteran"', '"ace"', '"mixed"', 'AcmTier.name(data.tier())'):
        if word not in cmds:
            fail('AcmCommands lacks ' + word)
    saved = read(ACM / 'AcmSavedData.java')
    if 'TAG_TIER = "Tier"' not in saved or 'NAME = "radaraddon_acm_v1"' not in saved:
        fail('tier must live in radaraddon_acm_v1 under Tier')
    ok('/radar_acm tier rookie|veteran|ace|mixed persisted (Tier) and shown in status')
    # 7/8. persona wiring
    if 'maneuver.setDifficultyTier(AcmToggle.tier())' not in pilot \
            or 'brain.aggression(AcmFireControl.personaAggression(AcmToggle.aggression(), persona.aggression))' not in pilot:
        fail('persona (ship id + tier) must feed the maneuver layer and fire-control aggression')
    ok('persona feeds maneuver (reaction/aim/aggression) and fire control (Rne..Rmax willingness)')
    # 8. logging
    if 'AcmBfm.name(m.bfm.mode)' not in pilot or '"maneuver "' not in pilot or 'LOG_BUDGET' not in body_of(pilot, 'private void flushLog('):
        fail('[acm] logs must carry the maneuver mode and stay rate limited')
    ok('[acm] rate-limited logs include maneuver mode (AcmBfm / AcmBvrTactics label) and energy status')


# ---------------------------------------------------------------- 9. sense guard covers maneuver
def sense_guard():
    r = subprocess.run([sys.executable, str(ROOT / 'tools/ai/check_ai_sense_guard.py')], capture_output=True, text=True)
    if r.returncode != 0:
        fail('ai sense guard on the real tree: ' + r.stdout.strip())
    else:
        ok(r.stdout.strip())
    plants = {
        'mc': 'package x;\nimport net.minecraft.server.level.ServerLevel;\nclass AcmPlant { }\n',
        'cache': 'package x;\nclass AcmPlant { Object f(Object sl) { return VsShipCache.queryAround(sl, null, 1, 0); } }\n',
        'mod': 'package x;\nimport com.yourname.radaraddon.ai.FighterAirPilot;\nclass AcmPlant { }\n',
        'nbt': 'package x;\nclass AcmPlant { long f(Object e) { return e.getPersistentData().getLong("x"); } }\n',
    }
    for label, text in plants.items():
        with tempfile.TemporaryDirectory() as d:
            dst = Path(d) / 'src/main/java/com/yourname/radaraddon/ai/acm/maneuver'
            dst.mkdir(parents=True)
            (dst / 'AcmPlant.java').write_text(text, encoding='utf-8')
            r = subprocess.run([sys.executable, str(ROOT / 'tools/ai/check_ai_sense_guard.py'), '--root', d],
                               capture_output=True, text=True)
            if r.returncode == 0:
                fail(f'sense guard misses a planted {label} read in ai/acm/maneuver')
            else:
                print(f'demo fail planted maneuver {label}: ' + r.stdout.splitlines()[0])
    ok('sense guard covers ai/acm/maneuver (world-blind)')


def main():
    harness()
    host_ship()
    guards()
    sense_guard()
    if failures:
        print(f'{len(failures)} failure(s)')
        return 1
    print('acm integration ok')
    return 0


if __name__ == '__main__':
    sys.exit(main())
