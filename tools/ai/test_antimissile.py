"""ART-INT-1 batch 4 offline checks: Sea Sparrow medium anti-missile + SeaRAM in the ECS anti-missile system (no Minecraft).

1. Interceptor: Sea Sparrow is the bread portable anti-missile interceptor (subclass), recognised as OUR interceptor by every
   name rule (class name / entity id substrings, both entity tags), range scale 2 only through NBT_RANGE_SCALE; absent scale
   = 1 so VLS / AI ESM / far-rocket interceptors keep 400 m / 12 s; ballistic seek and life unscaled.
2. Launch numbers = ApsFireControl.fireAtThreat's (2.4 / 0.4 / damage 5 / knockback 1 / ship velocity / APS sounds).
3. Fleet: SEA_SPARROW appended last, antiMissile, not airDefense (so not a FLEET_SAM shooter), rack kind 79 (not a fleet
   code, unused elsewhere); request locks the ECS threat or the nearest one and skips the ship/aim intent; spawn branch.
4. SeaRAM geometry (javac-compiled SeaRamGeometry): tube mouths = the art caps drawn through SeaRamRenderer's chain for many
   yaw / pitch; direction = the drawn box axis; fire order / mask; ammo item = the VLS anti-missile round.
5. ECS: both are kind VLS shooters in the armory (placed, CBC-mounted, SeaRAM); the VLS pool asks the bread VLS once, then
   the new launchers; their fire uses the ECS track.
Mutants must each be caught.
"""
from pathlib import Path
import json
import math
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / 'src/main/java/com/yourname/radaraddon'
RES = ROOT / 'src/main/resources'
A = RES / 'assets/radaraddon'
FILES = {
    'ent': J / 'antimissile/SeaSparrowPortableantimissileEntity.java', 'launch': J / 'antimissile/AmLaunch.java',
    'guid': J / 'aps/ApsInterceptorGuidance.java', 'aps': J / 'aps/ApsFireControl.java', 'round': J / 'fleet/FleetRound.java',
    'flaunch': J / 'fleet/FleetLaunch.java', 'fbe': J / 'fleet/FleetLauncherBlockEntity.java', 'geo': J / 'antimissile/SeaRamGeometry.java',
    'render': J / 'antimissile/client/SeaRamRenderer.java', 'rambe': J / 'antimissile/SeaRamBlockEntity.java',
    'ramblock': J / 'antimissile/SeaRamBlock.java', 'armory': J / 'ecs2/EcsArmory.java', 'live': J / 'ecs2/EcsLiveWorld.java',
    'amfleet': J / 'ecs2/EcsAmFleetShooter.java', 'amram': J / 'ecs2/EcsSeaRamShooter.java', 'reg': J / 'antimissile/AmRegistry.java',
    'scan': J / 'LaserPodRackScan.java', 'mounts': J / 'ecs2/EcsAmMounts.java',
}


class Fail(Exception):
    pass


def check(ok, msg):
    if not ok:
        raise Fail(msg)


VEC3 = '''package net.minecraft.world.phys;
public class Vec3 { public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;} }'''
PROBE = '''import com.yourname.radaraddon.antimissile.SeaRamGeometry;
public class Probe { public static void main(String[] a){
 for(String s:a){String[] p=s.split(",");int c=Integer.parseInt(p[0]);float y=Float.parseFloat(p[1]),q=Float.parseFloat(p[2]);
  var m=SeaRamGeometry.mouth(c,y,q);var d=SeaRamGeometry.direction(y,q);
  System.out.println(m.x+" "+m.y+" "+m.z+" "+d.x+" "+d.y+" "+d.z+" "+SeaRamGeometry.yawOf(d)+" "+SeaRamGeometry.pitchOf(d));}}}'''


def javac_geometry(src, cases):
    javac = shutil.which('javac')
    check(javac is not None, 'javac on PATH')
    with tempfile.TemporaryDirectory(prefix='searam-geo-') as d:
        root = Path(d)
        files = {'net/minecraft/world/phys/Vec3.java': VEC3, 'com/yourname/radaraddon/antimissile/SeaRamGeometry.java': src['geo'], 'Probe.java': PROBE}
        paths = []
        for n, t in files.items():
            p = root / n
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(t, encoding='utf-8')
            paths.append(str(p))
        r = subprocess.run([javac, '-encoding', 'UTF-8', '-d', d, *paths], capture_output=True, text=True)
        check(r.returncode == 0, 'SeaRamGeometry compiles: ' + r.stderr[:400])
        r = subprocess.run(['java', '-cp', d, 'Probe', *['%d,%s,%s' % c for c in cases]], capture_output=True, text=True)
        check(r.returncode == 0, 'probe runs: ' + r.stderr[:400])
        return [list(map(float, line.split())) for line in r.stdout.split('\n') if line.strip()]


def rx(p, deg):
    t = math.radians(deg)
    x, y, z = p
    return (x, y * math.cos(t) - z * math.sin(t), y * math.sin(t) + z * math.cos(t))


def ry(p, deg):
    t = math.radians(deg)
    x, y, z = p
    return (x * math.cos(t) + z * math.sin(t), y, -x * math.sin(t) + z * math.cos(t))


def drawn(src, p_pitch_frame, yaw, pitch):
    """KgBay-style: parse SeaRamRenderer's chain after the base pop: YP(180 - yaw), translate(0, PIVOT_Y, 0), XP(pitch)."""
    r = src['render']
    check('p.mulPose(Axis.YP.rotationDegrees(180 - yp[0]));' in r and 'p.translate(0, SeaRamGeometry.PIVOT_Y, 0);' in r
          and 'p.mulPose(Axis.XP.rotationDegrees(yp[1]));' in r, 'renderer chain')
    check(r.index('rotationDegrees(180 - yp[0])') < r.index('translate(0, SeaRamGeometry.PIVOT_Y, 0)') < r.index('rotationDegrees(yp[1])'), 'chain order')
    pivot = float(re.search(r'PIVOT_Y = ([\d.]+);', src['geo']).group(1))
    q = rx(p_pitch_frame, pitch)
    q = (q[0], q[1] + pivot, q[2])
    return ry(q, 180 - yaw)


def run(src, mesh):
    e, g = src['ent'], src['guid']
    check(re.search(r'public class (\w+) extends PortableantimissilemissiletansheEntity', e), 'subclass of the bread interceptor')
    cls = re.search(r'public class (\w+) ', e).group(1).lower()
    eid = re.search(r'ENTITY_TYPES\.register\("([a-z0-9_]+)"', src['reg']).group(1)
    check('portableantimissile' in cls and 'antimissile' in cls, 'class name rule (isInterceptor / AirDefenseTier)')
    check('portableantimissilemissile' in eid, 'entity id rule (IncomingMunitionFilter / MissileBurnout / FcrStrikeTracker)')
    for tag in ('missile', 'no_effect_by_aps'):
        t = json.loads((RES / f'data/radaraddon/tags/entity_types/{tag}.json').read_text(encoding='utf-8'))
        check('radaraddon:' + eid in {v['id'] for v in t['values']}, 'tag ' + tag)
    check(re.search(r'RANGE_SCALE = 2\.0;', e) and 'putDouble(ApsInterceptorGuidance.NBT_RANGE_SCALE, RANGE_SCALE)' in e, 'Sea Sparrow scale 2 via NBT')
    check('return k > 1.0 && k <= 4.0 ? k : 1.0;' in g, 'absent / bad scale = 1')
    check('return isBallisticThreat(threat) ? BALLISTIC_SEEK_M : MAX_SEEK_M * rangeScale(interceptor);' in g, 'seek scaled, ballistic not')
    check('int guideEnd = ballistic ? 20 * 35 : (int) Math.round(GUIDE_END * rangeScale(interceptor));' in g, 'life scaled, ballistic not')
    check(not re.search(r'seekRangeOf\((e|tagged|threat)\)', g), 'every seek check passes the interceptor')
    check(re.search(r'MAX_SEEK_M = 400\.0;', g) and re.search(r'GUIDE_END = 20 \* 12;', g), 'base interceptor numbers unchanged')

    l, aps = src['launch'], src['aps']
    for frag in ['shoot(d.x, d.y, d.z, 2.4f, 0.4f)', 'setBaseDamage(5)', 'setKnockback(1)', 'stampShipVelocityBeforeSpawn(arrow, level, launcher)',
                 'APS_FIRE.get(), SoundSource.BLOCKS, 3.0f, 1.05f', 'MISSILELAUNCH.get(), SoundSource.BLOCKS, 4.0f, 0.9f']:
        check(frag in l, 'launch ' + frag)
    for frag in ['2.4f, 0.4f', 'setBaseDamage(5)', 'setKnockback(1)']:
        check(frag in aps, 'ApsFireControl still ' + frag)
    check('ignoreForWarnAndAps(level, ownShip, at, e)' in l and 'isValidThreat(e)' in l, 'nearest threat uses the ECS / APS filters')

    r = src['round']
    entries = re.findall(r'^    ([A-Z0-9_]+)\(', r, re.M)
    check(entries[-1] == 'SEA_SPARROW', 'round appended last')
    check('public boolean antiMissile(){return this==SEA_SPARROW;}' in r, 'antiMissile')
    ad = re.search(r'public boolean airDefense\(\)\{return (.*?);\}', r).group(1)
    check('SEA_SPARROW' not in ad, 'not air defence (no FLEET_SAM shooter, no SAM handoff)')
    check('this==SEA_SPARROW?FleetRackKinds.ANTI_MISSILE:' in r, 'legacy kind 79 (FleetRound stays pure Java for the javac stub tests)')
    fk = (J / 'fleet/FleetRackKinds.java').read_text(encoding='utf-8')
    check('public static final byte ANTI_MISSILE = 79;' in fk and 'LAST = KIND_RANGE_GUARD' not in fk and re.search(r'LAST = KH31P;', fk), '79 outside the fleet table')
    check('case SEA_SPARROW->' in r.split('span()')[1].split(';};}')[0] + ';};}' and r.count('case SEA_SPARROW->') == 2, 'span / halfLength cases')
    s = src['scan']
    check('public static final byte KIND_ANTI_MISSILE = com.yourname.radaraddon.fleet.FleetRackKinds.ANTI_MISSILE;' in s and 'case KIND_ANTI_MISSILE ->' in s, 'kind 79 named')
    others = ''.join(p.read_text(encoding='utf-8', errors='ignore') for p in J.rglob('*.java') if p.name not in ('LaserPodRackScan.java', 'FleetRackKinds.java'))
    check(not re.search(r'(kind|KIND\w*)\s*==\s*79\b|\(byte\)\s*79\b', others), 'no other rack kind 79')
    fl = src['flaunch']
    check('case SEA_SPARROW->com.yourname.radaraddon.antimissile.AmRegistry.SEA_SPARROW.get().create(l);' in fl, 'create')
    i_branch = fl.index('instanceof com.yourname.radaraddon.antimissile.SeaSparrowPortableantimissileEntity)return com.yourname.radaraddon.antimissile.AmLaunch.spawn(')
    check(i_branch < fl.index('FleetFlight.initialize(arrow,dir);'), 'interceptor spawn before the fleet missile path')
    fb = src['fbe']
    req = fb[fb.index('public boolean request('):fb.index('pending=new CompoundTag();arrow.save(pending);')]
    check('if(kind().round.antiMissile()){' in req and 'AmLaunch.lockFor(sl,original,at,arrow)' in req and 'if(threat==null)return false;' in req
          and 'ApsInterceptorGuidance.tagLock(arrow,threat);' in req, 'request locks a threat or refuses')
    check(req.index('if(kind().round.antiMissile()){') < req.index('}else{') < req.index('OpticalWeaponService.bindBeforeSpawn'), 'ship / aim intent only for other rounds')

    # SeaRAM geometry against the art caps; the pivot must be the one the importer read from the GLB
    art_pivot = float(re.search(r'pitch pivot frame \([\d.-]+, ([\d.-]+), [\d.-]+\)', mesh['source']).group(1))
    check(abs(float(re.search(r'PIVOT_Y = ([\d.]+);', src['geo']).group(1)) - art_pivot) < 1e-4, 'PIVOT_Y = art pitch pivot')
    caps = {}
    for n in mesh['nodes']:
        m = re.match(r'cap_(\d+)$', n['name'])
        if m:
            pts = [(q[i], q[i + 1], q[i + 2]) for q in n['q'] for i in range(0, 32, 8)]
            caps[int(m.group(1))] = tuple((min(p[k] for p in pts) + max(p[k] for p in pts)) / 2 for k in range(3))
            check(n['cell'] == int(m.group(1)), 'cap cell')
    check(sorted(caps) == list(range(11)), 'eleven caps')
    cases = [(c, y, p) for c in range(11) for (y, p) in [(180, 0), (0, 30), (90, 60), (-45, -10), (137, 75)]]
    res = javac_geometry(src, cases)
    for (c, y, p), out in zip(cases, res):
        want = drawn(src, (caps[c][0], caps[c][1], caps[c][2] - 0.0), y, p)
        mouth = out[0:3]
        # caps sit just ahead of the mouth along the box axis: compare across the axis, and along it within the cap depth
        d = out[3:6]
        diff = [want[k] - mouth[k] for k in range(3)]
        along = sum(diff[k] * d[k] for k in range(3))
        across = math.sqrt(max(0, sum(x * x for x in diff) - along * along))
        check(across < 2e-3 and -0.08 < along < 0.06, 'cell %d yaw %s pitch %s: across %.4f along %.4f' % (c, y, p, across, along))
        axis_tip = drawn(src, (0, 0, -1), y, p)
        axis_root = drawn(src, (0, 0, 0), y, p)
        dd = [axis_tip[k] - axis_root[k] for k in range(3)]
        check(max(abs(dd[k] - d[k]) for k in range(3)) < 1e-6, 'direction = drawn box axis (yaw %s pitch %s)' % (y, p))
        check(abs(((out[6] - y + 180) % 360) - 180) < 1e-3 and abs(out[7] - p) < 1e-3, 'yawOf / pitchOf invert direction')
    be = src['rambe']
    check('public int nextCell() { return SeaRamGeometry.CELLS - ammo(); }' in be, 'fires cell 0 first')
    check('for (int c = SeaRamGeometry.CELLS - ammo; c < SeaRamGeometry.CELLS; c++) mask |= 1 << c;' in src['render'], 'mask = loaded cells')
    check('COOLDOWN_TICKS = 30;' in be and 'private static final int COOLDOWN_TICKS = 30;' in aps, 'cooldown = VLS cell cooldown')
    check('tagLock(arrow, threat)' in be and 'AmLaunch.spawn(sl, arrow, pos, from, dir)' in be and 'new PortableantimissilemissiletansheEntity(' in be,
          'SeaRAM fires the bread interceptor locked on the threat')
    # RAM-1: right-click and the hopper feed take exactly the round breaking the block returns (bread portable anti-missile).
    check('SeaRamBlockEntity.isAmmo(held)' in src['ramblock'] and 'stack.is(MianbaosModernwarfareModItems.PORTABLEANTIMISSILEMISSILE.get())' in be,
          'SeaRAM loads the VLS anti-missile round')

    a, lw = src['armory'], src['live']
    check('EcsAmFleetShooter.controllable(f)' in a and 'EcsAmMounts.collect(level, console, out, MAX_EACH);' in a and 'new EcsSeaRamShooter(r, console)' in a, 'armory')
    check(a.index('new EcsFleetShooter(f)') < a.index('new EcsAmFleetShooter(') < a.index('new EcsCiwsShooter(g)'), 'armory order')
    for k in ('amfleet', 'amram'):
        check('public EcsShooterKind kind() { return EcsShooterKind.VLS; }' in src[k], k + ' is an anti-missile shooter')
        check('ActiveMissileIndex.resolve(level, track.id())' in src[k], k + ' fires at the ECS track')
    check('AmPendingThreat.begin(threat);' in src['amfleet'] and 'AmPendingThreat.end();' in src['amfleet'], 'threat handed to the box request')
    check('instanceof MountedRackContraption c' in src['mounts'] and 'anchor.offset(e.getKey().getX(), e.getKey().getY(), e.getKey().getZ())' in src['mounts'], 'CBC-mounted boxes')
    vls = lw[lw.index('if (item.kind() == EcsShooterKind.VLS) {'):]
    vls = vls[:vls.index('return -1;\n        }') + 10]
    check('if (s instanceof EcsVlsShooter) {' in vls and 'if (vlsAsked) continue;' in vls and 'if (res >= 0) return res;' in vls, 'VLS pool: bread once, then the rest')


def main():
    real = {k: p.read_text(encoding='utf-8') for k, p in FILES.items()}
    mesh = json.loads((A / 'sam_models/searam_pitch.json').read_text(encoding='utf-8'))
    run(real, mesh)
    mutants = [
        ('ent', 'RANGE_SCALE = 2.0;', 'RANGE_SCALE = 1.0;'),
        ('guid', 'MAX_SEEK_M * rangeScale(interceptor);', 'MAX_SEEK_M;'),
        ('guid', 'return k > 1.0 && k <= 4.0 ? k : 1.0;', 'return k > 0 ? k : 1.0;'),
        ('launch', 'shoot(d.x, d.y, d.z, 2.4f, 0.4f)', 'shoot(d.x, d.y, d.z, 3.0f, 0.4f)'),
        ('round', 'public boolean airDefense(){return this==ESSM', 'public boolean airDefense(){return this==SEA_SPARROW||this==ESSM'),
        ('fbe', 'if(threat==null)return false;', ''),
        ('geo', 'PIVOT_Y = 1.5312;', 'PIVOT_Y = 1.25;'),
        ('geo', '{-.4462, .2688}, {-.1487, .2688}', '{-.1487, .2688}, {-.4462, .2688}'),
        ('geo', 'return new Vec3(-Math.cos(p) * Math.sin(y)', 'return new Vec3(Math.cos(p) * Math.sin(y)'),
        ('render', 'p.mulPose(Axis.XP.rotationDegrees(yp[1]));', 'p.mulPose(Axis.XP.rotationDegrees(-yp[1]));'),
        ('rambe', 'public int nextCell() { return SeaRamGeometry.CELLS - ammo(); }', 'public int nextCell() { return ammo() - 1; }'),
        ('live', 'if (vlsAsked) continue;', ''),
        ('amram', 'public EcsShooterKind kind() { return EcsShooterKind.VLS; }', 'public EcsShooterKind kind() { return EcsShooterKind.CIWS; }'),
        ('reg', 'ENTITY_TYPES.register("rim7_portableantimissilemissile"', 'ENTITY_TYPES.register("rim7_interceptor"'),
    ]
    caught = 0
    for key, old, new in mutants:
        assert real[key].count(old) >= 1, (key, old)
        m = dict(real)
        m[key] = real[key].replace(old, new)
        try:
            run(m, mesh)
        except Fail:
            caught += 1
        else:
            raise SystemExit('MUTANT SURVIVED: %s -> %s' % (old, new))
    print('PASS antimissile; %d/%d mutants caught' % (caught, len(mutants)))


if __name__ == '__main__':
    main()
