"""EO-R1: run the real OpticalTuning / OpticalRayBudget / OpticalLaserSources against the repo's MC boundary
doubles, then guard the deleted legacy paths. On the pre-EO-R1 base this fails (classes and rules absent)."""
from pathlib import Path
import sys, tempfile, subprocess
sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_eo_environment import PKG, jdk_tools
from test_eo_weapons import S as BOUNDARIES

SRC = PKG.parent
FAILS = []


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


PROBE = r'''package com.yourname.radaraddon.eo;
import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
public class EoResetChecks {
 static int n;static void ok(boolean b,String s){if(!b)throw new AssertionError(s);n++;}
 public static void main(String[] a){
  // Memory and extrapolation agree (old: cue memory 120 ticks but extrapolation frozen at 20).
  ok(OpticalTuning.memoryTicks(true,false)==60&&OpticalTuning.memoryTicks(true,true)==20&&OpticalTuning.memoryTicks(false,false)==20,"memory windows");
  ok(OpticalTuning.extrapolationTicks(60,60)==60&&OpticalTuning.extrapolationTicks(61,60)==-1,"cue extrapolates for its whole memory, then is lost");
  ok(OpticalTuning.extrapolationTicks(21,20)==-1&&OpticalTuning.extrapolationTicks(-1,20)==-1,"captured memory ends at 20 ticks; clock skew is loss");
  // Tolerances keep their old values, now named by meaning.
  ok(Math.abs(OpticalTuning.SURFACE_HIT_TOLERANCE_SQ-.04)<1e-12&&Math.abs(OpticalTuning.SAME_SPOT_TOLERANCE_SQ-4)<1e-12,"surface hit 0.2 vs same spot 2.0");
  ok(OpticalTuning.AIM_POINT_RANGE==OpticalTuning.ACQUIRE_RANGE+64&&OpticalTuning.DEFAULT_LASER_CODE==1688&&OpticalTuning.DEFAULT_LASER_GROUP==0,"ranges and default laser");
  ok(Math.abs(Math.cos(Math.toRadians(OpticalTuning.FLIGHT_CONE_DEGREES))-.5)<1e-12,"flight cone is the old dot>=0.5 (60 deg)");
  // Ray budget: interactive work always runs, background waits once the tick is full; a new tick resets.
  ServerLevel l=new ServerLevel();l.time=10;OpticalRayBudget b=OpticalRayBudget.of(l);
  b.charge(OpticalRayBudget.RAYS_PER_TICK-1);ok(b.tryCharge(1)&&!b.tryCharge(1)&&b.deferred==1,"background deferred when full");
  b.charge(17);ok(b.used()==OpticalRayBudget.RAYS_PER_TICK+17,"operator capture gate still runs and is counted");
  l.time=11;b=OpticalRayBudget.of(l);ok(b.used()==0&&b.tryCharge(5),"next tick starts empty");
  // Shared in-flight observations: a salvo from the same 4-block cell looking at the same target costs one ray.
  OpticalTargetRef ship=OpticalTargetRef.ship(l.dimension().location(),7,new Vec3(1,2,3));
  int before=OpticalVisibilityService.calls;
  OpticalObservation o1=b.observeShared(l,new Vec3(100.2,64,100.9),ship,OpticalChannel.TV,0,OpticalSensorSpec.WEAPON_SEEKER);
  OpticalObservation o2=b.observeShared(l,new Vec3(101.7,65,102.1),ship,OpticalChannel.TV,0,OpticalSensorSpec.WEAPON_SEEKER);
  ok(o1!=null&&o1==o2&&OpticalVisibilityService.calls==before+1&&b.reused==1,"same tick, cell and target share one ray");
  b.observeShared(l,new Vec3(140,64,100),ship,OpticalChannel.TV,0,OpticalSensorSpec.WEAPON_SEEKER);
  b.observeShared(l,new Vec3(100.2,64,100.9),ship,OpticalChannel.THERMAL,0,OpticalSensorSpec.WEAPON_SEEKER);
  ok(OpticalVisibilityService.calls==before+3,"different cell or channel is a new ray");
  b.charge(OpticalRayBudget.RAYS_PER_TICK);
  ok(b.observeShared(l,new Vec3(300,64,100),ship,OpticalChannel.TV,0,OpticalSensorSpec.WEAPON_SEEKER)==null,"exhausted budget returns null (seeker coasts on memory)");
  ok(b.observeShared(l,new Vec3(100.2,64,100.9),ship,OpticalChannel.TV,0,OpticalSensorSpec.WEAPON_SEEKER)==o1,"already-shared result is still free when full");
  // One laser rule (code + group) and one pod publication path (station spots).
  UUID pod=UUID.randomUUID(),hand=UUID.randomUUID();
  OpticalLaserSpot podSpot=new OpticalLaserSpot(pod,1511,3,Vec3.ZERO,new Vec3(0,0,90),ship,l.time,null,42L,true);
  OpticalLaserSpot bridged=new OpticalLaserSpot(hand,1688,0,Vec3.ZERO,new Vec3(0,0,80),ship,l.time,null);
  ok(!bridged.station()&&bridged.ownerShip()==0L,"bridged handheld/gun spot is not an EO station");
  OpticalLaserSources.publish(l,podSpot);OpticalLaserSources.publish(l,bridged);
  ok(OpticalLaserSources.matches(podSpot,1511,3)&&!OpticalLaserSources.matches(podSpot,1511,0)&&!OpticalLaserSources.matches(podSpot,1688,3),"code and group must both match");
  var stations=OpticalLaserSources.liveStations(l);
  ok(stations.size()==1&&stations.get(0).sourceId().equals(pod)&&stations.get(0).ownerShip()==42L,"only EO station spots are listed for legacy consumers");
  ok(OpticalLaserSources.get(l,pod,1511)!=null&&OpticalLaserSources.get(l,pod,1688)==null,"exact source lookup enforces code");
  l.time+=6;ok(OpticalLaserSources.get(l,hand,1688)==null,"handheld retains its original timeout");
  l.time+=12;ok(OpticalLaserSources.liveStations(l).size()==1,"station return remains valid at 18 ticks");
  l.time++;ok(OpticalLaserSources.liveStations(l).isEmpty(),"station return expires after 18 ticks");
  System.out.println("EO-R1 production checks: "+n+" passed");
 }
}'''

VIS = '''package com.yourname.radaraddon.eo;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
public class OpticalVisibilityService {
 public static final double MAX_RANGE=OpticalTuning.ACQUIRE_RANGE;public static int calls;
 public static OpticalObservation observe(ServerLevel l,Vec3 o,OpticalTargetRef r,OpticalChannel c,long skip,OpticalSensorSpec spec){
  calls++;return new OpticalObservation(r,new Vec3(0,0,100),Vec3.ZERO,l.getGameTime(),c,1,new OpticalVisibilityResult(OpticalVisibility.CLEAR,new Vec3(0,0,100),1,"fixture"));}
}'''


def run_probe():
    names = ['OpticalTuning', 'OpticalRayBudget', 'OpticalLaserSpot', 'OpticalLaserSources', 'LaserLockLedger', 'OpticalTargetRef', 'OpticalTargetKind',
             'OpticalChannel', 'OpticalObservation', 'OpticalVisibility', 'OpticalVisibilityResult', 'OpticalSensorSpec', 'OpticalEnvironment']
    missing = [n for n in names if not (PKG / (n + '.java')).exists()]
    if missing:
        check(False, 'EO-R1 production classes exist: missing ' + ', '.join(missing))
        return
    javac, java = jdk_tools()
    with tempfile.TemporaryDirectory(prefix='eo-reset-') as temp:
        work = Path(temp)
        sources = {k: v for k, v in BOUNDARIES.items() if k.startswith('net/')}
        sources['com/yourname/radaraddon/eo/OpticalVisibilityService.java'] = VIS
        sources['com/yourname/radaraddon/eo/EoResetChecks.java'] = PROBE
        for name, text in sources.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding='utf-8')
        files = [str(PKG / (n + '.java')) for n in names] + [str(p) for p in work.rglob('*.java')]
        r = subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(work / 'out'), *files], capture_output=True, text=True)
        if r.returncode != 0:
            print((r.stdout + r.stderr)[-3000:])
            check(False, 'EO-R1 classes compile against MC doubles')
            return
        r = subprocess.run([java, '-cp', str(work / 'out'), 'com.yourname.radaraddon.eo.EoResetChecks'], capture_output=True, text=True)
        print((r.stdout + r.stderr).strip()[-2000:])
        check(r.returncode == 0, 'EO-R1 production behaviour (budget, memory, laser rule)')


def guards():
    def read(rel):
        p = SRC / rel
        return p.read_text(encoding='utf-8') if p.exists() else ''
    pod = read('block/entity/LaserTargetingPodBlockEntity.java')
    check(pod and 'findNearbyMunition' not in pod and 'TickTask' not in pod and 'Laserpoint4Entity' not in pod
          and 'putPod' not in pod and 'tagNearby' not in pod, 'pod: no proximity binding, no retry ticks, no spot entity, no legacy laser index')
    check('PendingPgBind.begin(gps, radarKind ? shipLock : 0L);' in pod and 'LaserSpotGuidance.beginBind(eo.sourceId(), eo.laserCode(), eo.laserGroup(), bindIndexPos());' in pod,
          'pod: non-optical racks bind at spawn (lock / GPS / exact laser source)')
    wing = read('wingman/WingmanOps.java')
    check('tagNearby' not in wing and 'getSpotId' not in wing, 'wingman: no proximity tagging')
    lsg = read('guidance/LaserSpotGuidance.java')
    check('if (munition.getPersistentData().getBoolean(NBT_FROM_POD)) return null;' in lsg and 'resolvePodAim' not in lsg
          and 'podSourcePoint' in lsg, 'pod-fired rounds follow only their bound source')
    net = read('network/RadarAddonNetwork.java')
    check(int(__import__("re").search(r'PROTOCOL_VERSION = "(\d+)"', net).group(1)) >= 361 and not any(x in net for x in ('LaserPodAimPacket', 'LaserPodLockPacket', 'LaserPodLasePacket', 'LaserPodFirePacket', 'MissileManualSteerPacket')),
          'main channel 361 without the five deleted packets')
    check(not any((SRC / ('network/' + n + '.java')).exists() for n in ('LaserPodAimPacket', 'LaserPodLockPacket', 'LaserPodLasePacket', 'LaserPodFirePacket', 'MissileManualSteerPacket')),
          'deleted packet classes are gone')
    check(int(__import__('re').search(r'VERSION="(\d+)"', read('eo/net/EoNetwork.java')).group(1)) >= 6 and 'fireReady' in read('eo/net/EoStatePacket.java'), 'EO channel 6 carries the server fire-ready verdict')
    check('MissileManualSteerPacket' not in read('client/MissileChaseCamController.java') and 'legacy(player,missile,p,session)' in read('eo/EoTvSessions.java'),
          'one MITL channel (EoTvIntentPacket) for EO and non-EO rounds')
    ows = read('eo/OpticalWeaponService.java')
    check('mode(level,rack)==WeaponSeekerMode.TV' not in ows and 'public static boolean retarget' not in ows and 'clearPreset' not in ows,
          'no targetless TV launch outside a scope; dead retarget/clearPreset removed')
    check('LaserPodRegistry' not in read('guidance/WeaponAssignment.java') and 'getPainted' not in read('LaserPodRegistry.java'),
          'nearby launches no longer steal a pod track')
    typo = [p for p in SRC.rglob('*.java') if '\\u5F0D' in p.read_text(encoding='utf-8', errors='ignore')]
    check(not typo, 'no writer of the misspelled 锁定模弍 key remains')
    seek = read('eo/OpticalSeekerAdapter.java')
    check('reanchor(level, e, s, ref' in seek and 'observeShared' in seek, 'weapon seeker re-anchors on the same ship and uses the shared ray budget')
    check('OpticalRayBudget.of(level).tryCharge(1)' in read('eo/OpticalAiLaunches.java'), 'AI prelaunch observation is budgeted')


def main():
    run_probe()
    guards()
    print(('FAIL %d' % len(FAILS)) if FAILS else 'PASS eo reset')
    return 1 if FAILS else 0


if __name__ == '__main__':
    sys.exit(main())
