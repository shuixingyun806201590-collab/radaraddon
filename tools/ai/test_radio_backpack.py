"""BP-1 backpack radio offline checks.

Compiles the REAL radio net classes (same set and stand-ins as test_radio_r1) plus RadioWornKey / RadioWornStation and the
pure client mesh parser BackpackRadioMesh, then drives a worn radio through the net: key, equip / unequip, dimension
change, walkie preference, IFF / callsign on the item (wearer only), teammates within 4 m (signal, opening it from the
wearer's back), marks and calls from anywhere, the wearer's alert, re-sync after walking away from a block radio, that
syncNearNet no longer swaps a player's station by distance, and setting the radio down as a block (restore / ship IFF).
The mesh is parsed from the shipped OBJ; its UVs are checked against the shipped texture's alpha in Python.

Not a Forge/gradle compile and not an in-game test (armour layer, item icon and sounds are run-pending).

Usage: python tools/ai/test_radio_backpack.py            (current tree plus mutants)
       python tools/ai/test_radio_backpack.py --quick    (current tree only)
"""
from pathlib import Path
import math, subprocess, sys, tempfile

sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_radio_r1 as r1  # noqa: E402  (stand-ins and the real class list)

ROOT, SRC, P = r1.ROOT, r1.SRC, r1.P
RES = ROOT / 'src/main/resources/assets/radaraddon'
OBJ = RES / 'meshes/backpack_radio.obj'
PNG = RES / 'textures/entity/backpack_radio.png'

PROBE = r'''
import com.yourname.radaraddon.*;
import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.client.backpack.BackpackRadioMesh;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

public class BackpackProbe {
 static int n; static final List<String> FAIL = new ArrayList<>();
 static void ck(boolean b, String m) { n++; if (!b) FAIL.add(m); }
 static ServerLevel W;
 static TacticalRadioBlockEntity radio(int x, int iff, String cs) {
  BlockPos p = new BlockPos(x, 64, 0);
  W.states.put(p, new BlockState(RadarAddonMod.TACTICAL_RADIO.get()));
  TacticalRadioBlockEntity be = new TacticalRadioBlockEntity(p, null);
  be.setLevel(W); W.bes.put(p, be);
  var t = new net.minecraft.nbt.CompoundTag(); t.putInt("IffCode", iff); t.putString("Callsign", cs);
  be.load(t); be.onLoad();
  return be;
 }
 static ItemStack pack() { return new ItemStack(RadarAddonMod.BACKPACK_RADIO.get()); }
 static RadioNetSyncPacket lastSyncTo(ServerPlayer p) {
  RadioNetSyncPacket last = null;
  for (var s : RadarAddonNetwork.SENT) if (s.to() == p && s.msg() instanceof RadioNetSyncPacket k) last = k;
  return last;
 }
 static int syncsTo(ServerPlayer p) { int c = 0; for (var s : RadarAddonNetwork.SENT) if (s.to() == p && s.msg() instanceof RadioNetSyncPacket) c++; return c; }
 static RadioNetSavedData data() { return RadioNetSavedData.get(W); }
 static void fresh() { W = new ServerLevel("overworld"); RadarAddonNetwork.SENT.clear(); RadioNetFeed.clear(); RadioWornStation.clear(); IffRegistry.CODES.clear(); RadioNetIndex.clearDimension(W.dimension()); W.now += 1000; }
 static void move(ServerPlayer p, double x, double y, double z) { p.pos = new net.minecraft.world.phys.Vec3(x, y, z); }

 public static void main(String[] a) {
  // a mutant can derail later steps: keep the failed checks instead of only the stack trace
  try { body(a); } catch (Throwable t) { FAIL.add("probe stopped early: " + t); }
  if (!FAIL.isEmpty()) { System.out.println("FAIL " + FAIL.size() + "/" + n); for (String f : FAIL) System.out.println("  - " + f); System.exit(1); }
  System.out.println("PASS radio_backpack " + n + " assertions");
 }

 static void body(String[] a) throws Exception {
  // ---------------- key
  UUID u1 = UUID.nameUUIDFromBytes("alice".getBytes()), u2 = UUID.nameUUIDFromBytes("bob".getBytes());
  BlockPos k1 = RadioWornKey.of(u1);
  ck(k1.equals(RadioWornKey.of(u1)) && !k1.equals(RadioWornKey.of(u2)), "worn key is fixed per player and differs between players");
  ck(RadioWornKey.isKey(k1) && k1.getY() == RadioWornKey.Y && RadioWornKey.Y < -2032 && RadioWornKey.Y >= -2048, "worn key sits below any legal build height but inside BlockPos packing");
  ck(Math.abs(k1.getX()) <= RadioWornKey.SPAN && Math.abs(k1.getZ()) <= RadioWornKey.SPAN && BlockPos.of(k1.asLong()).equals(k1), "worn key survives BlockPos packing (index / packets)");
  ck(!RadioWornKey.isKey(new BlockPos(5, 64, 5)) && !RadioWornKey.isKey(new BlockPos(5, -64, 5)) && !RadioWornKey.isKey(null), "real block positions are never worn keys");
  int clash = 0; Set<BlockPos> seen = new HashSet<>();
  for (int i = 0; i < 20000; i++) if (!seen.add(RadioWornKey.of(new UUID(i * 0x9E3779B97F4A7C15L, ~i * 0xC2B2AE3D27D4EB4FL)))) clash++;
  ck(clash == 0, "20000 players get distinct worn keys");

  // ---------------- not worn = no radio
  fresh();
  ServerPlayer alice = new ServerPlayer("alice", W, 5000, 70, 5000);
  BlockPos ka = RadioWornKey.of(alice.getUUID());
  ck(RadioNetOps.findNear(alice) == null && !RadioNetOps.nearRadio(alice, ka), "no backpack, no block radio: no station");
  // ---------------- wearing: a station that follows the player, anywhere
  alice.chest = pack();
  RadioStationSnap st = RadioNetOps.findNear(alice);
  ck(st != null && st.pos.equals(ka) && RadioNetIndex.get(W, ka) != null, "walkie finds the worn station far from any block radio (and publishes it at once)");
  ck(st != null && Math.abs(st.wx - 5000) < 1e-9 && Math.abs(st.wz - 5000) < 1e-9 && st.shipId == 0L, "worn station sits at the wearer, not on a ship");
  ck(RadioNetOps.nearRadio(alice, ka), "wearer is always 'at' their backpack radio");
  ck(RadioNetOps.markAt(alice, ka, 5100, 64, 5100, 0).contains("IFF"), "no IFF yet: marks refused with the IFF hint");
  String r = RadioNetOps.setIff(alice, ka, 1234);
  ck(r.contains("背负电台") && r.contains("1234") && RadioWornStation.iff(alice.chest) == 1234 && alice.chest.getTag().getInt(RadioWornStation.NBT_IFF) == 1234, "IFF lands in the item NBT");
  ck(RadioNetIndex.get(W, ka).iff == 1234, "IFF republished to the index at once");
  r = RadioNetOps.setCallsign(alice, ka, "Alpha");
  ck(r.contains("Alpha") && "Alpha".equals(alice.chest.getTag().getString(RadioWornStation.NBT_CALLSIGN)) && RadioNetIndex.get(W, ka).label().contains("背负"), "callsign on the item; station labelled as a backpack radio");
  r = RadioNetOps.markAt(alice, ka, 5100, 64, 5100, 0);
  ck(r.contains("标记") && data().marks.size() == 1 && data().marks.get(0).iff == 1234, "mark placed through the backpack radio 7 km from any block radio");
  move(alice, -3000, 70, 2000);
  RadioWornStation.tick(alice);
  ck(Math.abs(RadioNetIndex.get(W, ka).wx + 3000) < 1e-9, "station follows the wearer on the refresh tick");

  // ---------------- teammates within 4 m share it (walkie signal, open from the back); settings stay with the wearer
  ServerPlayer bob = new ServerPlayer("bob", W, -3003, 70, 2000);
  ck(RadioNetOps.nearRadio(bob, ka), "teammate 3 m from the wearer has signal on the backpack radio");
  RadioStationSnap bs = RadioNetOps.findNear(bob);
  ck(bs != null && bs.pos.equals(ka), "teammate's walkie picks up the wearer's backpack radio");
  ck(RadioNetOps.markAt(bob, ka, -2900, 64, 2000, 0).contains("标记") && data().marks.size() == 2, "teammate marks through it");
  ck(RadioWornStation.NOT_OWNER.equals(RadioNetOps.setIff(bob, ka, 4321)) && RadioWornStation.iff(alice.chest) == 1234, "only the wearer changes the backpack's IFF");
  ck(RadioWornStation.NOT_OWNER.equals(RadioNetOps.setCallsign(bob, ka, "Zulu")), "only the wearer changes the backpack's callsign");
  RadarAddonNetwork.SENT.clear(); alice.bar.clear();
  ck(RadioWornStation.openFor(bob, alice) == null && lastSyncTo(bob) != null && lastSyncTo(bob).openGui && ka.equals(lastSyncTo(bob).radio), "right-clicking the wearer's back opens the backpack radio screen");
  ck(alice.bar.stream().anyMatch(x -> x.contains("bob")), "wearer is told who is using the radio");
  move(bob, -3005, 70, 2000);
  ck(!RadioNetOps.nearRadio(bob, ka) && RadioNetOps.findNear(bob) == null, "5 m from the wearer: no signal");
  String far = RadioWornStation.openFor(bob, alice);
  ck(far != null && far.contains("太远"), "5 m: too far to open from the back");
  ck(RadioNetOps.markAt(bob, ka, -2900, 64, 2000, 0).contains("背负电台") && data().marks.size() == 2, "op on the backpack key from 5 m refused");
  move(bob, -3001, 70, 2000);
  ck(RadioWornKey.onBack(0f, 0, 1.2, -0.3) && !RadioWornKey.onBack(0f, 0, 1.2, 0.3), "yaw 0 faces +Z: a hit on the -Z half is the back");
  ck(RadioWornKey.onBack(90f, 0.3, 1.2, 0) && !RadioWornKey.onBack(90f, -0.3, 1.2, 0), "yaw 90 faces -X: a hit on the +X half is the back");
  ck(!RadioWornKey.onBack(0f, 0, 0.3, -0.3) && !RadioWornKey.onBack(0f, 0, 1.9, -0.3), "legs and head are not the radio");
  bob.chest = pack();
  r = RadioNetOps.setIff(bob, RadioWornKey.of(bob.getUUID()), 1234);
  ck(RadioNetOps.setCallsign(bob, RadioWornKey.of(bob.getUUID()), "alpha").contains("占用"), "callsign unique across backpack radios of the net");
  var blockR = radio(0, 1234, "Base");
  ck(RadioNetOps.setCallsign(new ServerPlayer("op", W, 1, 64, 0), blockR.getBlockPos(), "ALPHA").contains("占用"), "block radio cannot take a backpack radio's callsign");
  bob.chest = null; RadioWornStation.tick(bob);

  // ---------------- calls both ways, alert on the wearer
  ServerPlayer carl = new ServerPlayer("carl", W, 1.5, 64, 0.5);
  r = RadioNetOps.call(alice, ka, blockR.getBlockPos(), 0, "", "");
  ck(r.contains("已呼叫") && data().calls.size() == 1 && ka.equals(data().calls.get(0).fromRadio), "backpack radio calls a block radio");
  alice.bar.clear();
  int id = data().calls.get(0).id;
  r = RadioNetOps.ack(carl, blockR.getBlockPos(), id, "wilco");
  ck(r.contains("已回复") && alice.bar.stream().anyMatch(s -> s.contains("背负电台来报")), "reply rings the wearer wherever they are");
  RadioNetOps.markAt(carl, blockR.getBlockPos(), 10, 64, 10, 0);
  r = RadioNetOps.callMarks(carl, blockR.getBlockPos(), ka, 0, new int[]{data().marks.get(data().marks.size() - 1).code}, "", "");
  RadioCallSnap toAlice = data().calls.get(data().calls.size() - 1);
  ck(r.contains("已呼叫") && ka.equals(toAlice.toRadio), "a block radio can call the backpack radio");
  ck(RadioNetOps.ack(alice, ka, toAlice.id, "").contains("已回复"), "wearer answers from anywhere");
  // ---------------- unequip / logout / dimension
  alice.chest = null;
  RadioWornStation.tick(alice);
  ck(RadioNetIndex.get(W, ka) == null && !RadioNetOps.nearRadio(alice, ka) && RadioNetOps.findNear(alice) == null, "taking it off removes the station");
  alice.bar.clear(); RadioNetOps.ring(W, ka);
  ck(alice.bar.isEmpty(), "no alert for a backpack that is not worn (call stays in the inbox)");
  alice.chest = pack(); RadioNetOps.setIff(alice, ka, 1234);
  ck(RadioNetIndex.get(W, ka) != null, "putting it back on restores the station");
  ServerLevel nether = new ServerLevel("nether");
  alice.lvl = nether; nether.players.add(alice); W.players.remove(alice);
  RadioWornStation.tick(alice);
  ck(RadioNetIndex.get(W, ka) == null && RadioNetIndex.get(nether, ka) != null, "changing dimension moves the station");
  RadioWornStation.logout(alice);
  ck(RadioNetIndex.get(nether, ka) == null && RadioWornStation.last(alice.getUUID()) == null && !RadioWornStation.live(alice.getUUID()), "logout removes the station and forgets the last radio");
  alice.lvl = W; W.players.add(alice); nether.players.remove(alice);

  // ---------------- walkie preference, re-sync, no swapping at a block radio
  fresh();
  var R = radio(0, 1234, "Base");
  ServerPlayer dan = new ServerPlayer("dan", W, 3.5, 64, 0.5);
  BlockPos kd = RadioWornKey.of(dan.getUUID());
  dan.chest = pack(); dan.chest.getOrCreateTag().putInt(RadioWornStation.NBT_IFF, 1234);
  RadioStationSnap pick = RadioNetOps.findNear(dan);
  ck(pick != null && pick.pos.equals(kd), "walkie prefers the backpack radio over a block radio 3 m away");
  RadarAddonNetwork.SENT.clear();
  RadioWornStation.tick(dan);
  ck(syncsTo(dan) == 1 && kd.equals(lastSyncTo(dan).radio), "first tick while worn sends the net picture for the backpack radio");
  RadioWornStation.tick(dan);
  ck(syncsTo(dan) == 1, "later ticks only keep the feed alive (no repeated full sync)");
  W.now += RadioNetFeed.SUBSCRIBE_TICKS + 100; RadioWornStation.tick(dan); RadioNetFeed.flush(dan);
  ck(RadioNetFeed.subscribedTo(dan.getUUID(), 1234) && syncsTo(dan) == 1, "worn radio keeps the feed subscription alive (no lapse, no full resync)");
  RadioNetOps.openGui(dan, R.getBlockPos());
  RadarAddonNetwork.SENT.clear();
  RadioWornStation.tick(dan);
  ck(syncsTo(dan) == 0, "standing at a block radio with its screen: the tick leaves it alone");
  ServerPlayer eve = new ServerPlayer("eve", W, 1.5, 64, 0.5);
  RadioNetOps.markAt(eve, R.getBlockPos(), 30, 64, 30, 0);
  ck(lastSyncTo(dan) != null && R.getBlockPos().equals(lastSyncTo(dan).radio), "net update keeps dan on the block radio he is using, not the nearer backpack");
  move(dan, 40, 64, 0);
  RadarAddonNetwork.SENT.clear();
  RadioWornStation.tick(dan);
  ck(lastSyncTo(dan) != null && kd.equals(lastSyncTo(dan).radio), "walking away from the block radio switches the client to the backpack radio");
  ck(RadioNetOps.markAt(dan, kd, 60, 64, 60, 0).contains("标记"), "and the walkie keeps marking out there");
  ServerPlayer fay = new ServerPlayer("fay", W, 1.5, 64, 0.5);
  RadioNetOps.sendSync(fay, R.getBlockPos());
  RadarAddonNetwork.SENT.clear();
  RadioNetOps.markAt(eve, R.getBlockPos(), 31, 64, 31, 0);
  ck(lastSyncTo(fay) != null && R.getBlockPos().equals(lastSyncTo(fay).radio), "players without a backpack are still synced to the block radio");

  // ---------------- set down as a block (same station logic as a tactical radio)
  fresh();
  radio(0, 1234, "Base");
  BlockPos bp = new BlockPos(50, 64, 0);
  W.states.put(bp, new BlockState(RadarAddonMod.BACKPACK_RADIO_BLOCK.get()));
  var placed = new TacticalRadioBlockEntity(bp, null); placed.setLevel(W); W.bes.put(bp, placed);
  placed.restore(1234, "Alpha");
  ck(placed.getIffCode() == 1234 && "Alpha".equals(placed.getCallsign()) && RadioNetIndex.get(W, bp) != null && RadioNetIndex.get(W, bp).iff == 1234, "placed backpack radio keeps the item's IFF / callsign and joins the net");
  ServerPlayer gil = new ServerPlayer("gil", W, 51.5, 64, 0.5);
  RadioStationSnap gp = RadioNetOps.findNear(gil);
  ck(RadioNetOps.nearRadio(gil, bp) && gp != null && gp.pos.equals(bp), "placed backpack radio is a station like a tactical radio");
  ck(RadioNetOps.setCallsign(gil, bp, "Bravo").contains("Bravo") && "Bravo".equals(placed.getCallsign()), "anyone at the placed radio may set it up (block radio rules)");
  BlockPos dp = new BlockPos(60, 64, 0);
  var dup = new TacticalRadioBlockEntity(dp, null); dup.setLevel(W); W.bes.put(dp, dup);
  dup.restore(1234, "Base");
  ck("".equals(dup.getCallsign()) && dup.getIffCode() == 1234, "a callsign already on the net is dropped when set down");
  BlockPos shp = new BlockPos(70, 64, 0); W.ships.put(shp, 88L); IffRegistry.CODES.put(88L, 5555);
  var onShip = new TacticalRadioBlockEntity(shp, null); onShip.setLevel(W); W.bes.put(shp, onShip);
  onShip.restore(1234, "");
  ck(onShip.getIffCode() == 5555 && IffRegistry.CODES.get(88L) == 5555, "set down on a ship it adopts the ship IFF and never rewrites it");

  // ---------------- mesh parser (synthetic OBJ)
  String obj = "o box\nv 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nvt 0.25 0.75\nvt 1 0.75\nvt 1 1\nvt 0.25 1\nf 1/1 2/2 3/3 4/4\no whip_a\nv 0 2 0\nv 0.1 2 0\nv 0 3 0\nf -3/1 -2/2 -1/3\nf 5/1 5/1 6/2\n";
  BackpackRadioMesh m = BackpackRadioMesh.parse(new java.io.BufferedReader(new java.io.StringReader(obj)));
  ck(m.count == 3 && m.iconCount == 2, "quad fan-split into 2 triangles, whip kept last, degenerate dropped");
  ck(Math.abs(m.tris[3] - 0.25f) < 1e-6 && Math.abs(m.tris[4] - 0.25f) < 1e-6, "texture v flipped to Minecraft's top-down convention");
  ck(Math.abs(m.tris[17] - 1f) < 1e-6, "counter-clockwise triangle gets +Z normal");
  ck(Math.abs(m.maxY - 3f) < 1e-6 && Math.abs(m.minY) < 1e-6, "bounds include the whip");
  BackpackRadioMesh real;
  try (var in = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of(a[0]))) { real = BackpackRadioMesh.parse(in); }
  ck(real.count == 1100 && real.iconCount == 1076, "shipped OBJ: 1100 triangles, 24 of them whip antenna");
  ck(Math.abs(real.minX + 0.321) < 0.002 && Math.abs(real.maxY - 2.2) < 0.002 && Math.abs(real.maxZ - 0.546) < 0.002 && Math.abs(real.minZ + 0.18) < 0.002, "shipped OBJ bounds match GPT's README (feet origin, back +Z)");
  double vol = 0; boolean unit = true;
  for (int t = 0; t < real.count; t++) {
   int o = t * BackpackRadioMesh.STRIDE; float[] q = real.tris;
   double ax = q[o], ay = q[o + 1], az = q[o + 2], bx = q[o + 5], by = q[o + 6], bz = q[o + 7], cx = q[o + 10], cy = q[o + 11], cz = q[o + 12];
   vol += (ax * (by * cz - bz * cy) - ay * (bx * cz - bz * cx) + az * (bx * cy - by * cx)) / 6;
   double len = Math.sqrt(q[o + 15] * q[o + 15] + q[o + 16] * q[o + 16] + q[o + 17] * q[o + 17]);
   unit &= Math.abs(len - 1) < 1e-4;
   for (int k = 0; k < 3; k++) unit &= q[o + k * 5 + 3] >= 0 && q[o + k * 5 + 3] <= 1 && q[o + k * 5 + 4] >= 0 && q[o + k * 5 + 4] <= 1;
  }
  ck(vol > 0.05 && unit, "shipped mesh winds outward, unit normals, UVs inside the texture");
 }
}
'''

REAL_EXTRA = {'client/backpack/BackpackRadioMesh.java'}


def sources(overrides=None):
    files = dict(r1.S)
    for rel in r1.REAL + r1.REAL_NEW + sorted(REAL_EXTRA):
        files[P + rel] = (SRC / rel).read_text(encoding='utf-8')
    for k, v in (overrides or {}).items():
        files[P + k] = v
    files['BackpackProbe.java'] = PROBE
    return files


def run(files):
    javac, java = r1.jdk()
    with tempfile.TemporaryDirectory(prefix='radio-bp-') as d:
        paths = []
        for name, src in files.items():
            p = Path(d) / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(src, encoding='utf-8')
            paths.append(str(p))
        c = subprocess.run([javac, '-encoding', 'UTF-8', '-nowarn', '-d', d, *paths], capture_output=True, text=True)
        if c.returncode:
            return 2, c.stderr
        rr = subprocess.run([java, '-ea', '-cp', d, 'BackpackProbe', str(OBJ)], capture_output=True, text=True)
        return rr.returncode, rr.stdout + '\n'.join(l for l in rr.stderr.splitlines() if not l.startswith('Picked up'))


def mutate(rel, old, new):
    s = (SRC / rel).read_text(encoding='utf-8')
    assert s.count(old) == 1, (rel, old)
    return {rel: s.replace(old, new)}


def expect_fail(label, overrides, needle):
    code, out = run(sources(overrides))
    assert code == 1 and needle in out, (label, code, out[-3000:])
    print('EXPECTED FAILURE [' + label + ']: ' + needle)


def texture_checks():
    """UV centroids must land on opaque texels with the v flip, and visibly fewer without it."""
    from PIL import Image
    im = Image.open(PNG).convert('RGBA')
    w, h = im.size
    px = im.load()
    vt, faces = [], []
    for line in OBJ.read_text(encoding='utf-8').splitlines():
        p = line.split()
        if p and p[0] == 'vt':
            vt.append((float(p[1]), float(p[2])))
        elif p and p[0] == 'f':
            faces.append([int(q.split('/')[1]) - 1 for q in p[1:]])

    def opaque(flip):
        ok = 0
        for f in faces:
            u = sum(vt[i][0] for i in f) / len(f)
            v = sum(vt[i][1] for i in f) / len(f)
            v = 1 - v if flip else v
            ok += px[min(w - 1, int(u * w)), min(h - 1, int(v * h))][3] > 0
        return ok

    good, bad = opaque(True), opaque(False)
    assert (w, h) == (256, 256) and good == len(faces) and bad < 0.9 * len(faces), (w, h, good, bad, len(faces))
    print('TEXTURE OK: %d/%d triangles sample opaque texels with v flipped (%d without the flip)' % (good, len(faces), bad))


def armour_transform_checks():
    """Vanilla entity transform then our torso-bone transform must leave GPT's feet-origin coordinates in place."""
    def mul(a, b):
        return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]

    def S(x, y, z):
        return [[x, 0, 0, 0], [0, y, 0, 0], [0, 0, z, 0], [0, 0, 0, 1]]

    def T(x, y, z):
        return [[1, 0, 0, x], [0, 1, 0, y], [0, 0, 1, z], [0, 0, 0, 1]]

    def rx(a):
        c, s = math.cos(a), math.sin(a)
        return [[1, 0, 0, 0], [0, c, -s, 0], [0, s, c, 0], [0, 0, 0, 1]]

    ent = mul(S(-1, -1, 1), T(0, -1.501, 0))           # LivingEntityRenderer, after the body-yaw turn
    ours = mul(S(-1, -1, 1), T(0, -1.5, 0))             # BackpackRadioArmorModel, after body.translateAndRotate

    def apply(m, p):
        return [sum(m[i][k] * (p + [1])[k] for k in range(4)) for i in range(3)]
    for p in ([0.0, 1.2, 0.46], [0.3, 0.73, -0.18], [0.2, 2.2, 0.33]):
        q = apply(mul(ent, ours), p)
        assert all(abs(q[i] - p[i]) < 0.002 for i in range(3)), (p, q)
    # crouch: HumanoidModel body.xRot = 0.5, body.y = 3.2 px. The pack must stay glued to the torso cube: the vanilla
    # back-bottom corner of the torso (bone space 0, 12, 2 px) and the same spot in GPT coordinates land on one point.
    bone = mul(T(0, 3.2 / 16, 0), rx(0.5))
    vanilla = apply(mul(ent, bone), [0.0, 12 / 16, 2 / 16])
    pack = apply(mul(ent, mul(bone, ours)), [0.0, 1.5 - 12 / 16, 2 / 16])
    assert all(abs(vanilla[i] - pack[i]) < 1e-9 for i in range(3)), (vanilla, pack)
    top = apply(mul(ent, mul(bone, ours)), [0.0, 1.45, 0.46])
    bottom = apply(mul(ent, mul(bone, ours)), [0.0, 0.85, 0.46])
    assert bottom[2] > top[2] + 0.2, (top, bottom)  # hips swing back (+Z), shoulders forward: the pack leans with them
    src = (SRC / 'client/backpack/BackpackRadioArmorModel.java').read_text(encoding='utf-8')
    assert 'm.body.translateAndRotate(pose);\n        pose.scale(-1f, -1f, 1f);\n        pose.translate(0f, -NECK, 0f);' in src and 'NECK = 1.5f' in src
    print('ARMOUR TRANSFORM OK: standing pose keeps GPT coordinates (<2 mm); crouching, the pack stays on the vanilla torso cube')


def contracts():
    item = (SRC / 'item/BackpackRadioItem.java').read_text(encoding='utf-8')
    assert 'ArmorItem.Type.CHESTPLATE' in item and 'BackpackRadioClientExtensions()' in item and 'return TEXTURE;' in item
    assert '"RadioIff"' in item and '"RadioCallsign"' in item
    ext = (SRC / 'client/backpack/BackpackRadioClientExtensions.java').read_text(encoding='utf-8')
    assert 'getGenericArmorModel' in ext and 'BackpackRadioArmorModel.with(original)' in ext and 'BackpackRadioItemRenderer.instance()' in ext
    mod = (SRC / 'RadarAddonMod.java').read_text(encoding='utf-8')
    assert '"backpack_radio", com.yourname.radaraddon.item.BackpackRadioItem::new' in mod
    assert 'RadarAddonMod.BACKPACK_RADIO);' in (SRC / 'RadarAddonCreativeTabs.java').read_text(encoding='utf-8')
    ev = (SRC / 'radionet/RadioWornEvents.java').read_text(encoding='utf-8')
    for needle in ('@Mod.EventBusSubscriber', 'RadioWornStation.tick(p)', 'LivingEquipmentChangeEvent', 'RadioWornStation.logout(p)', 'RadioWornStation.clear()'):
        assert needle in ev, needle
    walkie = (SRC / 'bread/item/FiresupportcallermortarItem.java').read_text(encoding='utf-8')
    i, j = walkie.index('if (player.isShiftKeyDown())'), walkie.index('player.startUsingItem(hand);')
    assert i < walkie.index('RadioNetOps.openGui(sp, near.pos);') < j, 'sneak-use opens the radio screen before any wheel/tap'
    ops = (SRC / 'radionet/RadioNetOps.java').read_text(encoding='utf-8')
    assert 'BlockPos anchor = RadioWornKey.isKey(radio) ? player.blockPosition() : radio;' in ops and 'resolveFcr(sl, player, anchor)' in ops
    model = json_load(RES / 'models/item/backpack_radio.json')
    assert model.get('parent') == 'builtin/entity'
    for lang in ('zh_cn', 'en_us'):
        d = json_load(RES / ('lang/%s.json' % lang))
        for k in ('item.radaraddon.backpack_radio', 'item.radaraddon.backpack_radio.description_0',
                  'item.radaraddon.backpack_radio.description_1', 'item.radaraddon.firesupportcallermortar.description_2'):
            assert k in d, (lang, k)
    blk = (SRC / 'block/BackpackRadioBlock.java').read_text(encoding='utf-8')
    for needle in ('.instabreak()', 'RenderShape.ENTITYBLOCK_ANIMATED', 'RadarAddonMod.BACKPACK_RADIO_BE.get(),', 'RadioNetOps.openGui(sp, pos);',
                   'getHorizontalDirection().getOpposite()'):
        assert needle in blk, needle
    assert '"backpack_radio", com.yourname.radaraddon.block.BackpackRadioBlock::new' in mod
    assert 'BackpackRadioBlockEntity::new, new Block[]{(Block)BACKPACK_RADIO_BLOCK.get()}' in mod
    assert 'be.restore(RadioWornStation.iff(stack), RadioWornStation.callsign(stack));' in item and 'return InteractionResult.PASS;' in item
    cli = (SRC / 'client/backpack/BackpackRadioClient.java').read_text(encoding='utf-8')
    assert 'registerBlockEntityRenderer(RadarAddonMod.BACKPACK_RADIO_BE.get(), BackpackRadioBlockRenderer::new)' in cli and 'Dist.CLIENT' in cli
    for needle in ('PlayerInteractEvent.EntityInteractSpecific', 'RadioWornKey.onBack(wearer.yBodyRot, hit.x, hit.y, hit.z)',
                   'event.setCanceled(true);', 'RadioWornStation.openFor(viewer, w)'):
        assert needle in ev, needle
    loot = json_load(ROOT / 'src/main/resources/data/radaraddon/loot_tables/blocks/backpack_radio.json')
    entry = loot['pools'][0]['entries'][0]
    ops = {o['source']: o['target'] for o in entry['functions'][0]['ops']}
    be = (SRC / 'radionet/TacticalRadioBlockEntity.java').read_text(encoding='utf-8')
    assert entry['name'] == 'radaraddon:backpack_radio' and entry['functions'][0]['source'] == 'block_entity'
    assert ops == {'IffCode': 'RadioIff', 'Callsign': 'RadioCallsign'} and 'tag.putInt("IffCode"' in be and 'tag.putString("Callsign"' in be
    st = json_load(RES / 'blockstates/backpack_radio.json')
    assert sorted(st['variants']) == ['facing=east', 'facing=north', 'facing=south', 'facing=west']
    assert 'block.radaraddon.backpack_radio' in json_load(RES / 'lang/zh_cn.json')
    print('CONTRACT OK: chest-slot item, armour/item/block renderers, registry + tab, tick/equip/back-click/logout events, '
          'walkie sneak-open, placed block (instant break, NBT kept by loot), lang')


def json_load(p):
    import json
    return json.loads(Path(p).read_text(encoding='utf-8'))


if __name__ == '__main__':
    code, out = run(sources())
    print('\n'.join(l for l in out.splitlines() if not l.startswith('Picked up JAVA_TOOL_OPTIONS')))
    assert code == 0, out
    texture_checks()
    armour_transform_checks()
    contracts()
    if '--quick' in sys.argv:
        sys.exit(0)
    W = 'radionet/RadioWornStation.java'
    O = 'radionet/RadioNetOps.java'
    expect_fail('anyone may use a worn key', mutate(O, 'if (RadioWornKey.isKey(pos)) return RadioWornStation.usable(player, pos);',
                'if (RadioWornKey.isKey(pos)) return true;'), '5 m from the wearer: no signal')
    expect_fail('share range 6 m', mutate(W, 'SHARE_RANGE = 4.0;', 'SHARE_RANGE = 6.0;'), '5 m from the wearer: no signal')
    expect_fail('no sharing at all', mutate(W, '        if (own(player, pos)) return true;\n        if (player == null || !RadioWornKey.isKey(pos)) return false;',
                '        if (own(player, pos)) return true;\n        if (true) return false;'), 'teammate 3 m from the wearer')
    expect_fail('teammate rewrites IFF', mutate(W, '    public static String setIff(ServerPlayer player, BlockPos key, int code) {\n        if (!own(player, key)) return NOT_OWNER;\n        ItemStack s = worn(player);',
                '    public static String setIff(ServerPlayer player, BlockPos key, int code) {\n        ItemStack s = worn(wearer(player.serverLevel(), key));'),
                "only the wearer changes the backpack's IFF")
    expect_fail('back test inverted', mutate('radionet/RadioWornKey.java', 'return lx * fx + lz * fz < 0;', 'return lx * fx + lz * fz > 0;'), 'is the back')
    expect_fail('placed block not a station', mutate(O, '\n                || state.is(RadarAddonMod.BACKPACK_RADIO_BLOCK.get()); // BP-1：放在地上的背负电台', ';'),
                'station like a tactical radio')
    expect_fail('restore rewrites ship', mutate('radionet/TacticalRadioBlockEntity.java', '        setChanged();\n        rebindShipIff();\n        if (level instanceof ServerLevel sl && !this.callsign.isEmpty()',
                '        setChanged();\n        if (level instanceof ServerLevel sl && !this.callsign.isEmpty()'), 'adopts the ship IFF')
    expect_fail('restore keeps duplicate callsign', mutate('radionet/TacticalRadioBlockEntity.java', '            this.callsign = "";\n        }\n        publish();\n    }\n\n    public void serverTick',
                '        }\n        publish();\n    }\n\n    public void serverTick'), 'dropped when set down')
    expect_fail('unequipped still a radio', mutate(W, 'pos.equals(RadioWornKey.of(player.getUUID())) && worn(player) != null;',
                'pos.equals(RadioWornKey.of(player.getUUID()));'), 'taking it off removes the station')
    expect_fail('walkie ignores the backpack', mutate(O, '        RadioStationSnap worn = RadioWornStation.station(player);\n        if (worn != null) return worn;\n', ''),
                'walkie finds the worn station')
    expect_fail('syncNearNet by distance', mutate(O, 'RadioStationSnap n = current(p, all);', 'RadioStationSnap n = findNear(p, all);'),
                'keeps dan on the block radio')
    expect_fail('no switch after walking away', mutate(W, ': cur != null && RadioNetOps.nearRadio(player, cur)) {', ': cur != null) {'),
                'switches the client to the backpack radio')
    expect_fail('feed lapses while worn', mutate(W, '            RadioNetFeed.touch(id, sl.getGameTime());\n', ''), 'keeps the feed subscription alive')
    expect_fail('ring ignores the wearer', mutate(O, '            w.displayClientMessage(Component.literal("§c■ 背负电台来报"), true);\n', ''),
                'rings the wearer')
    expect_fail('unequip keeps index', mutate(W, 'if (was != null) RadioNetIndex.remove(was, RadioWornKey.of(player.getUUID()));', ''),
                'taking it off removes the station')
    expect_fail('old dimension keeps station', mutate(W, '        if (was != null && !was.equals(sl.dimension())) RadioNetIndex.remove(was, snap.pos);\n', ''),
                'changing dimension moves the station')
    expect_fail('IFF not saved on the item', mutate(W, '        t.putInt(NBT_IFF, iff);\n', ''), 'IFF lands in the item NBT')
    expect_fail('setIff hits block path', mutate(O, '        if (RadioWornKey.isKey(pos)) return RadioWornStation.setIff(player, pos, code);\n', ''),
                'IFF lands in the item NBT')
    M = 'client/backpack/BackpackRadioMesh.java'
    expect_fail('v not flipped', mutate(M, 'out[o + 4] = 1f - uv[1];', 'out[o + 4] = uv[1];'), 'texture v flipped')
    expect_fail('whip not separated', mutate(M, '(inWhip ? whip : body).add(t);', 'body.add(t);'), 'whip kept last')
    expect_fail('clockwise normal', mutate(M, 'float nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx;',
                                           'float nx = uz * wy - uy * wz, ny = ux * wz - uz * wx, nz = uy * wx - ux * wy;'), '+Z normal')
    print('ALL radio_backpack checks done')
