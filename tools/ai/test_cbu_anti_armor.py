"""CBU-AT: cluster bomblets get an anti-armour bonus against our ground AI vehicles (user 11-06).

User: "然后新增一个机型 jh17的CBU集束炸弹型号 然后这个炸弹对ai坦克（这个是我们mod另外一个部分）有伤害加成".
The jh17-cbu type itself is GA-8 (already on the integration line). Asked and decided: every cluster bomb (player racks, AI,
250/500/1000 kg), a direct hit = about half the bar, two kill.

Compiles the REAL munitions/AiCombatMass.java (+ AiCombatDebit, combat/ShipDamageFraction) and ai/ground/GroundArmorProbe.java
with stand-ins for VS, TAOV's AI manager (reflected com.verr1.taov.unstable.AIServer), GroundPilots and Forge, then bursts bomblets
round a T-72-sized hull: on the hull, 3 m off its box, 10 m off, 50 m off; the same against a non-ground TAOV AI ship; before the
probe is registered; and two direct hits against the kill line TAOV checks (strictly below). Source contracts check the bomblet path
(ClusterSubOps.detonate -> onBomblet), the probe registration and that GroundPilots' tick path stays free of lambdas.

Not a Forge / gradle compile and not an in-game test.

Usage: python tools/ai/test_cbu_anti_armor.py            (current tree plus mutants)
       python tools/ai/test_cbu_anti_armor.py --quick    (current tree only)
"""
from pathlib import Path
import shutil, subprocess, sys, tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
P = 'com/yourname/radaraddon/'
REAL = ['munitions/AiCombatMass.java', 'munitions/AiCombatDebit.java', 'combat/ShipDamageFraction.java', 'ai/ground/GroundArmorProbe.java',
        'munitions/ClusterCarrier.java']  # CL-OWN (11-06): a canister opening next to its own carrier

S = {}


def stub(name, body):
    pkg = name.rsplit('/', 1)[0].replace('/', '.')
    S[name + '.java'] = 'package ' + pkg + ';\n' + body


stub('javax/annotation/Nullable', 'public @interface Nullable {}')
stub('net/minecraft/world/phys/Vec3', '''public class Vec3 { public final double x, y, z; public Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
 public double distanceToSqr(Vec3 o) { double a = x - o.x, b = y - o.y, c = z - o.z; return a * a + b * b + c * c; }
 public double distanceTo(Vec3 o) { return Math.sqrt(distanceToSqr(o)); } }''')
stub('net/minecraft/world/phys/AABB', '''public class AABB { public final double minX, minY, minZ, maxX, maxY, maxZ;
 public AABB(double a, double b, double c, double d, double e, double f) { minX = a; minY = b; minZ = c; maxX = d; maxY = e; maxZ = f; }
 public AABB inflate(double r) { return new AABB(minX - r, minY - r, minZ - r, maxX + r, maxY + r, maxZ + r); }
 public boolean contains(Vec3 v) { return v.x >= minX && v.x <= maxX && v.y >= minY && v.y <= maxY && v.z >= minZ && v.z <= maxZ; } }''')
stub('net/minecraft/core/BlockPos', '''public record BlockPos(int x, int y, int z) {
 public static BlockPos containing(net.minecraft.world.phys.Vec3 v) { return new BlockPos((int) Math.floor(v.x), (int) Math.floor(v.y), (int) Math.floor(v.z)); } }''')
stub('net/minecraft/util/Mth', 'public class Mth { public static double clamp(double v, double a, double b) { return v < a ? a : Math.min(v, b); } }')
stub('net/minecraft/world/level/LevelAccessor', 'public interface LevelAccessor { boolean isClientSide(); }')
stub('net/minecraft/server/level/ServerLevel', '''public class ServerLevel implements net.minecraft.world.level.LevelAccessor {
 public long now = 100; public boolean isClientSide() { return false; } public long getGameTime() { return now; } }''')
stub('net/minecraft/world/entity/EntityType', 'public class EntityType { public String toShortString() { return "e"; } }')
stub('net/minecraft/world/entity/Entity', '''public class Entity { public long launch; public java.util.UUID getUUID() { return new java.util.UUID(1, 2); }
 public EntityType getType() { return new EntityType(); } }''')
stub(P + 'RadarAddonMod', '''public class RadarAddonMod { public static final String MOD_ID = "radaraddon";
 public static final Log LOGGER = new Log(); public static class Log { public void warn(String s, Object... a) {} public void info(String s, Object... a) {} } }''')
stub(P + 'vs2/TestWorld', '''public class TestWorld {
 public static final java.util.Map<Long, TestShip> SHIPS = new java.util.LinkedHashMap<>();
 public static class TestShip { public final long id; public final net.minecraft.world.phys.AABB box; public final double mass;
  public TestShip(long id, net.minecraft.world.phys.AABB box, double mass) { this.id = id; this.box = box; this.mass = mass; } } }''')
stub(P + 'vs2/VS2ReflectionHelper', '''public class VS2ReflectionHelper {
 public static Object getShipById(net.minecraft.server.level.ServerLevel l, long id) { return TestWorld.SHIPS.get(id); }
 public static Object getLoadedShipById(net.minecraft.server.level.ServerLevel l, long id) { return TestWorld.SHIPS.get(id); }
 public static net.minecraft.world.phys.AABB getShipAABB(Object s) { return s instanceof TestWorld.TestShip t ? t.box : null; } }''')
stub(P + 'vs2/VsPhysics', '''public class VsPhysics {
 public static double mass(Object s) { return s instanceof TestWorld.TestShip t ? t.mass : 0; }
 public static long shipId(Object s) { return s instanceof TestWorld.TestShip t ? t.id : 0L; }
 public static net.minecraft.world.phys.Vec3 worldPos(Object s) { if (!(s instanceof TestWorld.TestShip t)) return null; var b = t.box;
  return new net.minecraft.world.phys.Vec3((b.minX + b.maxX) / 2, (b.minY + b.maxY) / 2, (b.minZ + b.maxZ) / 2); }
 public static Object shipAt(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos p) { return null; } }''')
stub(P + 'vs2/VsShipCache', '''public class VsShipCache { public record CachedShip(long id, net.minecraft.world.phys.Vec3 pos, double maxDim) {}
 public static java.util.List<CachedShip> queryAround(net.minecraft.server.level.ServerLevel l, net.minecraft.world.phys.Vec3 at, double r, double minY) {
  java.util.List<CachedShip> out = new java.util.ArrayList<>();
  for (var t : TestWorld.SHIPS.values()) { var c = VsPhysics.worldPos(t); if (c.distanceTo(at) <= r) out.add(new CachedShip(t.id, c, 8)); }
  return out; } }''')
stub(P + 'combat/ShipDamageEvents', '''public class ShipDamageEvents { public static final java.util.List<double[]> MASS = new java.util.ArrayList<>();
 public static void mass(net.minecraft.server.level.ServerLevel l, long id, net.minecraft.world.entity.Entity s, double a) { MASS.add(new double[]{id, a}); }
 public static void sink(net.minecraft.server.level.ServerLevel l, long id, net.minecraft.world.entity.Entity s, double a) {}
 public static void discarded(net.minecraft.server.level.ServerLevel l, long id) {} }''')
stub(P + 'BreadMissileVsSafety', 'public class BreadMissileVsSafety { public static long launchShipId(net.minecraft.world.entity.Entity e) { return e == null ? 0L : e.launch; } }')
stub(P + 'combat/CombatRangeConfig', 'public class CombatRangeConfig { public static final double CIWS_AIR_HP_SHARE = 0.02; }')
stub(P + 'munitions/WeaponFxGate', 'public class WeaponFxGate { public static boolean isOurWeapon(net.minecraft.world.entity.Entity e) { return true; } }')
stub(P + 'munitions/AirDefenseTier', 'public enum AirDefenseTier { NONE; public double fraction(double base, boolean hull) { return base; } }')
stub(P + 'munitions/AirDefenseHit', '''public class AirDefenseHit { public static AirDefenseTier tierOf(net.minecraft.world.entity.Entity e) { return AirDefenseTier.NONE; }
 public static boolean hullLike(net.minecraft.server.level.ServerLevel l, Object s, long id) { return true; } }''')
stub(P + 'munitions/TaovHitCredit', 'public class TaovHitCredit { public static void note(net.minecraft.server.level.ServerLevel l, long id, net.minecraft.world.entity.Entity s, double a) {} }')
stub(P + 'munitions/AiGasBlind', 'public class AiGasBlind { public static void mark(long id, long t) {} }')
stub(P + 'destruction/TerminalDiag', 'public class TerminalDiag { public static void note(String k, String s) {} }')
stub(P + 'observer/ReplayCombatHooks','public class ReplayCombatHooks { public static int contacts;public static long target;public static void contact(Object level,Object source,long id,Object point){contacts++;target=id;} }')
stub(P + 'strike/StrikeZoneOps', 'public class StrikeZoneOps { public static void noteWeapon(net.minecraft.server.level.ServerLevel l, net.minecraft.world.phys.Vec3 at, net.minecraft.world.entity.Entity s, float p) {} }')
stub(P + 'deadlystrike/DsLearnHits', 'public class DsLearnHits { public static void ship(net.minecraft.server.level.ServerLevel l, java.util.UUID u, long id, double a, boolean b) {} }')
stub(P + 'radar/OwnAirframe', 'public class OwnAirframe { public static long[] members(net.minecraft.server.level.ServerLevel l, long id) { return new long[]{id}; } }')
stub('com/verr1/taov/unstable/AIServer', '''public class AIServer { public static final Manager MANAGER = new Manager();
 public static class Manager { public final java.util.Set<Long> ai = new java.util.HashSet<>();
  public boolean isAI(long id) { return ai.contains(id); } public void discard(long id) {} } }''')
stub(P + 'ai/ground/GroundPilot', 'public class GroundPilot {}')
stub(P + 'ai/ground/GroundPilots', '''public class GroundPilots { public static final java.util.Map<Long, GroundPilot> PILOTS = new java.util.HashMap<>();
 public static GroundPilot pilot(long id) { return PILOTS.get(id); } }''')
stub('net/minecraftforge/event/server/ServerStartingEvent', 'public class ServerStartingEvent {}')
stub('net/minecraftforge/eventbus/api/SubscribeEvent', '@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME) public @interface SubscribeEvent {}')
stub('net/minecraftforge/fml/common/Mod', '''public @interface Mod { String value() default "";
 @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME) @interface EventBusSubscriber { String modid() default ""; Bus bus() default Bus.FORGE;
  enum Bus { FORGE, MOD } } }''')

PROBE = r'''
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.munitions.ClusterCarrier;
import com.yourname.radaraddon.ai.ground.*;
import com.yourname.radaraddon.vs2.TestWorld;
import com.verr1.taov.unstable.AIServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import java.util.*;

public class CbuProbe {
 static int n; static final List<String> FAIL = new ArrayList<>();
 static void ck(boolean b, String m) { n++; if (!b) FAIL.add(m); }
 static final double TANK_MASS = 14000, SPAN = TANK_MASS * 0.25;   // GroundTankBuild: bar = full mass x (1 - MASS_DEADLINE 0.75)
 static ServerLevel W = new ServerLevel();
 /** Share of the bar debited on ship id by one bomblet at (x, y, z). */
 static double hit(long id, double x, double y, double z) {
  double before = TANK_MASS - AiCombatMass.effectiveMass(id, TANK_MASS);
  AiCombatMass.onBomblet(W, x, y, z, 4.0F);
  return (TANK_MASS - AiCombatMass.effectiveMass(id, TANK_MASS) - before) / SPAN;
 }
 static void reset() { AiCombatMass.clearAll(); AiCombatMass.noteHpSpan(7, SPAN); AiCombatMass.noteHpSpan(8, SPAN); }

 public static void main(String[] a) {
  // a T-72-sized GV tank (ship 7) at x 0..7, y 64..67, z 0..3.6; a TAOV AI ship that is no ground vehicle (ship 8) far away
  TestWorld.SHIPS.put(7L, new TestWorld.TestShip(7, new AABB(0, 64, 0, 7, 67, 3.6), TANK_MASS));
  TestWorld.SHIPS.put(8L, new TestWorld.TestShip(8, new AABB(500, 64, 0, 507, 67, 3.6), TANK_MASS));
  AIServer.MANAGER.ai.add(7L); AIServer.MANAGER.ai.add(8L);
  GroundPilots.PILOTS.put(7L, new GroundPilot());

  // before the server registered the probe: no bonus (munitions never depends on ai.ground)
  reset();
  ck(Math.abs(hit(7, 3, 66, 1.8) - 0.08) < 1e-9, "probe not registered yet: a bomblet on the tank keeps the old 8 %");
  GroundArmorProbe.onStarting(null);
  ck(new GroundArmorProbe().test(7) && !new GroundArmorProbe().test(8) && !new GroundArmorProbe().test(0), "probe = has a GV pilot");

  reset();
  int receipts=com.yourname.radaraddon.observer.ReplayCombatHooks.contacts;
  double on = hit(7, 3, 66, 1.8);
  ck(com.yourname.radaraddon.observer.ReplayCombatHooks.contacts==receipts+1&&com.yourname.radaraddon.observer.ReplayCombatHooks.target==7,"positive awarded debit records actual struck vehicle");
  ck(Math.abs(on - AiCombatMass.BOMBLET_DIRECT_FRACTION) < 1e-9 && Math.abs(AiCombatMass.BOMBLET_DIRECT_FRACTION - 0.525) < 1e-12,
     "bomblet on the tank hull: penetrating hit, 52.5 % of the bar (" + on + ")");
  reset();
  ck(Math.abs(hit(7, 10, 64.5, 1.8) - 0.525) < 1e-9, "3 m off the hull box: still a direct hit");
  reset();
  ck(Math.abs(hit(7, 11.5, 64.5, 1.8) - 0.08) < 1e-9, "4.5 m off: a near miss, the old 8 %");
  reset();
  ck(Math.abs(hit(7, 17, 64.5, 1.8) - 0.08) < 1e-9, "10 m off: a near miss, the old 8 %");
  reset();
  receipts=com.yourname.radaraddon.observer.ReplayCombatHooks.contacts;
  ck(Math.abs(hit(7, 60, 64.5, 1.8)) < 1e-12, "50 m off: no hit at all");
  ck(com.yourname.radaraddon.observer.ReplayCombatHooks.contacts==receipts,"zero damage cannot emit a hit receipt");
  reset();
  ck(Math.abs(hit(8, 503, 66, 1.8) - 0.08) < 1e-9, "the same bomblet on a TAOV AI ship that is not a ground vehicle: unchanged 8 %");

  // two direct hits destroy it: TAOV sinks when the effective mass is strictly below the deadline
  reset();
  hit(7, 3, 66, 1.8);
  ck(!AiCombatMass.belowDeadline(7, TANK_MASS, TANK_MASS, 0.75), "one direct hit: badly hurt, still alive");
  hit(7, 4, 66, 1.0);
  ck(AiCombatMass.belowDeadline(7, TANK_MASS, TANK_MASS, 0.75), "two direct hits: below TAOV's kill line (destroyed)");
  // the old ladder needed 13 bomblets
  reset();
  int k = 0; while (!AiCombatMass.belowDeadline(7, TANK_MASS, TANK_MASS, 0.75) && k < 40) { hit(7, 12, 64.5, 1.8); k++; }
  ck(k == 13, "near misses alone still need 13 bomblets, as before: " + k);

  // non-finite / no power / client side: nothing
  reset();
  ck(Math.abs(hit(7, Double.NaN, 66, 1.8)) < 1e-12, "NaN point ignored");
  AiCombatMass.groundAi(null);
  reset();
  ck(Math.abs(hit(7, 3, 66, 1.8) - 0.08) < 1e-9, "probe cleared: back to 8 %");

  // ---------------- CL-OWN (user 11-06 "集束炸弹全炸自己身上了"): the opening of a canister next to its own carrier is the dispenser only
  ck(Math.abs(ClusterCarrier.clearance(10f) - 30) < 1e-9 && Math.abs(ClusterCarrier.clearance(4f) - 16) < 1e-9, "carrier clearance: 30 m for a 500 kg canister, never under 16 m");
  // the log: canister 1848 grazed ship 224 at (189.3, 144.8, -978.2) at age 12; a canister opened at (187.6, 137.2, -980.2) and broke 31 of its blocks
  TestWorld.SHIPS.put(224L, new TestWorld.TestShip(224, new AABB(182, 142.5, -985, 196, 147.5, -971), 100000));
  var can = new net.minecraft.world.entity.Entity(); can.launch = 224;
  ck(ClusterCarrier.near(W, can, new net.minecraft.world.phys.Vec3(187.6, 137.2, -980.2), 10f), "the logged opening next to ship 224 (its carrier) counts as next to the carrier");
  ck(!ClusterCarrier.near(W, can, new net.minecraft.world.phys.Vec3(187.6, 80, -980.2), 10f), "57 m below the carrier: an ordinary opening (full blast)");
  var other = new net.minecraft.world.entity.Entity(); other.launch = 7;
  ck(!ClusterCarrier.near(W, other, new net.minecraft.world.phys.Vec3(187.6, 137.2, -980.2), 10f), "next to some other ship (not the one that dropped it): ordinary opening");
  var untagged = new net.minecraft.world.entity.Entity();
  ck(!ClusterCarrier.near(W, untagged, new net.minecraft.world.phys.Vec3(187.6, 137.2, -980.2), 10f) && !ClusterCarrier.near(W, null, null, 10f), "no launch ship stamped: ordinary opening");

  if (!FAIL.isEmpty()) { System.out.println("FAIL " + FAIL.size() + "/" + n); for (String f : FAIL) System.out.println("  - " + f); System.exit(1); }
  System.out.println("PASS cbu_anti_armor " + n + " assertions");
 }
}
'''


def jdk():
    return shutil.which('javac'), shutil.which('java')


def sources(overrides=None):
    files = dict(S)
    for rel in REAL:
        files[P + rel] = (SRC / rel).read_text(encoding='utf-8')
    for k, v in (overrides or {}).items():
        files[P + k] = v
    files['CbuProbe.java'] = PROBE
    return files


def run(files):
    javac, java = jdk()
    with tempfile.TemporaryDirectory(prefix='cbu-at-') as d:
        paths = []
        for name, src in files.items():
            p = Path(d) / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(src, encoding='utf-8')
            paths.append(str(p))
        c = subprocess.run([javac, '-encoding', 'UTF-8', '-nowarn', '-d', d, *paths], capture_output=True, text=True)
        if c.returncode:
            return 2, c.stderr
        r = subprocess.run([java, '-ea', '-cp', d, 'CbuProbe'], capture_output=True, text=True)
        return r.returncode, r.stdout + '\n'.join(l for l in r.stderr.splitlines() if not l.startswith('Picked up'))


def mutate(rel, old, new):
    s = (SRC / rel).read_text(encoding='utf-8')
    assert s.count(old) == 1, (rel, old)
    return {rel: s.replace(old, new)}


def expect_fail(label, overrides, needle):
    code, out = run(sources(overrides))
    assert code == 1 and needle in out, (label, code, out[-3000:])
    print('EXPECTED FAILURE [' + label + ']: ' + needle)


def contracts():
    sub = (SRC / 'munitions/ClusterSubOps.java').read_text(encoding='utf-8')
    i = sub.index('private static void detonate(ServerLevel sl, double x, double y, double z, boolean blocksAllowed)')
    body = sub[i:sub.index('\n\t}\n', i)]
    assert 'AiCombatMass.onBomblet(sl, x, y, z, he);' in body and 'AiCombatMass.onBurst' not in body, 'every bomblet goes through onBomblet'
    assert sub.count('AiCombatMass.onBomblet(') == 1, 'only the bomblet burst (the canister opening stays onBurst)'
    assert 'AiCombatMass.onBurst(world, center.x, center.y, center.z, power, src);' in sub, 'canister opening unchanged away from its carrier'
    # only the timed airburst (canister still next to the jet) counts; a contact opening on the carrier's own hull keeps its blast
    assert 'openCanister(world, x, y, z, src, TaovHeBlast.bombHe(src), countFor(src), spreadFor(countFor(src)), true);' in sub, 'CL-OWN: the airburst path passes airburst=true'
    assert sub.count('openCanister(world, x, y, z, src, he, bombs, spread, false);') == 1 and sub.count('spreadFor(countFor(src)), true);') == 1, \
        'CL-OWN: every public (contact / warhead) opening passes airburst=false; only tickAirburst passes true'
    i = sub.index('boolean carrier = airburst && ClusterCarrier.near(sl, src, center, power);')
    j = sub.index('scatter(sl, center.x, center.y, center.z, bombs, blocksAllowed, spread, velocity,')
    body2 = sub[i:j]
    assert 'else if (!com.yourname.radaraddon.destruction.WeaponDestruction.withEntityDamage(' in body2 and 'if (!carrier) {' in body2, 'CL-OWN: blast / debit / splash / crater only away from the carrier'
    for k in ('AiCombatMass.onBurst(', 'TaovHeBlast.splashNearbyShips(', 'TaovHeBlast.craterForHe('):
        assert body2.index(k) > body2.index('if (!carrier) {'), k
    pop = (SRC / 'munitions/ClusterSubPop.java').read_text(encoding='utf-8')
    assert 'ClusterSubOps.detonate(level, x, y, z);' in pop
    pilots = (SRC / 'ai/ground/GroundPilots.java').read_text(encoding='utf-8')
    assert '->' not in pilots and '::' not in pilots and 'AiCombatMass' not in pilots, 'GroundPilots tick path untouched (no lambdas)'
    probe = (SRC / 'ai/ground/GroundArmorProbe.java').read_text(encoding='utf-8')
    assert '@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)' in probe and 'ServerStartingEvent' in probe
    acm = (SRC / 'munitions/AiCombatMass.java').read_text(encoding='utf-8')
    assert 'import com.yourname.radaraddon.ai.ground' not in acm and 'GroundPilots' not in acm, 'munitions does not depend on ai.ground'
    # every cluster kind feeds this one queue
    for rel in ('bread/entity/ClusterbombtansheEntity.java', 'ordnance/OrdinanceWarhead.java'):
        assert 'ClusterSubOps.' in (SRC / rel).read_text(encoding='utf-8'), rel
    # the KG 250 / 500 / 1000 canisters (jh17-cbu drops CLUSTER500) are the bread canister: same airburst and bomblet queue
    assert 'extends ClusterbombtansheEntity' in (SRC / 'munitions/kg/KgClusterBombtansheEntity.java').read_text(encoding='utf-8')
    assert 'KgBombType.CLUSTER500' in (SRC / 'ai/tac/GaWeapons.java').read_text(encoding='utf-8'), 'jh17-cbu drops the KG 500 kg canister'
    print('CONTRACT OK: all cluster kinds -> ClusterSubOps bomblets -> AiCombatMass.onBomblet; canister opening unchanged; probe registered at '
          'server start; GroundPilots untouched; munitions independent of ai.ground')


if __name__ == '__main__':
    code, out = run(sources())
    print(out.strip())
    assert code == 0, out
    contracts()
    if '--quick' in sys.argv:
        sys.exit(0)
    A = 'munitions/AiCombatMass.java'
    expect_fail('no bonus', mutate(A, 'return groundVehicle && hullDist <= BOMBLET_DIRECT_M ? Math.max(base, BOMBLET_DIRECT_FRACTION) : base;', 'return base;'), 'penetrating hit')
    expect_fail('bonus at any range', mutate(A, 'return groundVehicle && hullDist <= BOMBLET_DIRECT_M ? Math.max(base, BOMBLET_DIRECT_FRACTION) : base;',
                                       'return groundVehicle ? Math.max(base, BOMBLET_DIRECT_FRACTION) : base;'), '10 m off: a near miss')
    expect_fail('bonus for every AI ship', mutate(A, 'boolean ground = g != null && (g.test(shipId) || g.test(canonical(sl, shipId)));', 'boolean ground = true;'),
                'not a ground vehicle')
    expect_fail('exactly 50 %', mutate(A, 'BOMBLET_DIRECT_FRACTION = 0.525;', 'BOMBLET_DIRECT_FRACTION = 0.50;'), 'two direct hits')
    expect_fail('probe never registered', mutate('ai/ground/GroundArmorProbe.java', '		AiCombatMass.groundAi(new GroundArmorProbe());\n', ''), 'penetrating hit')
    expect_fail('probe ignores the GV pilot', mutate('ai/ground/GroundArmorProbe.java', 'return shipId > 0L && GroundPilots.pilot(shipId) != null;', 'return shipId > 0L;'),
                'probe = has a GV pilot')
    C = 'munitions/ClusterCarrier.java'
    expect_fail('CL-OWN clearance 2 m', mutate(C, 'return Math.max(16.0, 3.0 * power);', 'return 2.0;'), 'counts as next to the carrier')
    expect_fail('CL-OWN any ship is the carrier', mutate(C, 'Object ship = VS2ReflectionHelper.getShipById(sl, launch);', 'Object ship = VS2ReflectionHelper.getShipById(sl, 224L);'),
                'next to some other ship')
    print('ALL cbu_anti_armor checks done')
