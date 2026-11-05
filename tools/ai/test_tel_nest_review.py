"""Multi-level turret review fixes (11-03) - see docs/ai/reviews/2026-11-03-tel-nest-review.md and TK-005.

Covers: (R1) root bounds lose Create's axis expansion after peeling; (R2) a nested child can be adopted by the primary
TEL block entity (Create's controller fallback) before its vehicle is known; (R3) assembling / removing a level from
world positions after the host has turned; (R4) WeakHashMap values pinned their own keys; (R5) stabilizedSubContraptions
not turned with the baked blocks; (R6) child limits / slew lost on disassembly; (R7) FCR scan stopped at level 3.
Source contracts + numeric checks (no game here). Each numeric check also runs the pre-fix formula and expects it to fail.
Run: python tools/ai/test_tel_nest_review.py
"""
from pathlib import Path
import itertools
import math
import random
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
OPS = (J / "ordnance/OrdinanceTelNestOps.java").read_text(encoding="utf-8")
BE = (J / "ordnance/OrdinanceTelBlockEntity.java").read_text(encoding="utf-8")
CON = (J / "ordnance/OrdinanceTelContraption.java").read_text(encoding="utf-8")
CTRL = (J / "ordnance/OrdinanceTelNestControl.java").read_text(encoding="utf-8")
CBC = (J / "ordnance/OrdinanceTelCbcControl.java").read_text(encoding="utf-8")
FCR = (J / "ordnance/OrdinanceTelFcr.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(src, head):
    return src.split(head)[1].split("\n\t}\n")[0] if head in src else ""


def before(s, a, b):
    return a in s and b in s and s.index(a) < s.index(b)


# ---- R1 root bounds -------------------------------------------------------------------------------------------------
rb = body(CON, "public void rebuildBounds() {")
check("expandAroundAxis();" in rb and "expandBoundsAroundAxis(f.getAxis());" in CON, "rebuildBounds restores the axis expansion")
check("expandAroundAxis();" in body(CON, "public void readNBT(Level world, CompoundTag nbt, boolean spawnData) {"),
      "saved structures (tight box) are widened again on load, both sides")


def rot90y(p, k):
    x, y, z = p
    for _ in range(k % 4):
        x, z = z, -x
    return (x, y, z)


rnd = random.Random(5)
tight_misses = expanded_misses = 0
for _ in range(300):
    # an asymmetric structure: a long arm from the anchor along +x (plus a few random blocks)
    blocks = {(i, 0, 0) for i in range(1, rnd.randint(4, 20))} | {tuple(rnd.randint(-2, 2) for _ in range(3)) for _ in range(5)}
    lo = [min(b[i] for b in blocks) for i in range(3)]
    hi = [max(b[i] for b in blocks) + 1 for i in range(3)]
    tight = ([v - 1 for v in lo], [v + 1 for v in hi])  # rebuildBounds: minmax + inflate(1)
    r = math.ceil(math.sqrt(max(b[0] * b[0] + b[2] * b[2] for b in blocks)))  # expandBoundsAroundAxis(Y)
    exp = ([-r - 1, tight[0][1], -r - 1], [r + 2, tight[1][1], r + 2])
    for k in (1, 2, 3):
        for b in blocks:
            c = [v + 0.5 for v in rot90y(b, k)]
            tight_misses += not all(tight[0][i] <= c[i] <= tight[1][i] for i in range(3))
            expanded_misses += not all(exp[0][i] <= c[i] <= exp[1][i] for i in range(3))
check(expanded_misses == 0, f"axis-expanded box holds every block at 90/180/270 ({expanded_misses} misses)")
check(tight_misses > 0, f"pre-fix tight box lets turned blocks leave the entity box ({tight_misses} misses: collider / raytrace miss them)")

# ---- R2 controller adoption ---------------------------------------------------------------------------------------------
tc = body(OPS, "public static IControlContraption telController(Object entity) {")
check("if (!ridingTel(cce) && !hasSeat(cce)) {" in tc, "a seat-marked child gets its own controller even before its vehicle is known")
at = body(BE, "public void attach(ControlledContraptionEntity contraption) {")
check(before(at, "OrdinanceTelNestOps.isNestedChild(contraption)", "super.attach(contraption)"),
      "the primary TEL never adopts a nested child (MechanicalBearingBlockEntity.attach would drag it to the anchor)")
check("public static boolean isNestedChild(" in OPS and "TEL.containsKey(e) || hasSeat(e)" in OPS, "nested = mapped controller or seat marker")

# ---- R3 assembly-frame guard --------------------------------------------------------------------------------------------
sub = body(OPS, "private static BearingContraption assembleTelSub(")
check(before(sub, "if (!atAssemblyPose(parent, hub.localPos)) {", "world.getBlockState(front)"),
      "no world search / ingest unless the host shows the hub where it was assembled")
cbc = body(OPS, "private static void spawnCbc(OrdinanceTelBlockEntity tel, AbstractContraptionEntity parent,")
check(before(cbc, "atAssemblyPose(parent, hub.localPos)", "assemblyPos(world, hub)"), "CBC mount assembly guarded the same way")
check("static boolean atAssemblyPose(" in OPS and "host.toGlobalVector(VecHelper.getCenterOf(local), 1.0F)" in OPS
      and "VecHelper.getCenterOf(c.anchor.offset(local))" in OPS and "< 1.0E-4" in body(OPS, "static boolean atAssemblyPose("),
      "pose test = current world centre of the hub block vs its assembly-frame centre")


def rot(axis, deg):
    r = math.radians(deg)
    c, s = math.cos(r), math.sin(r)
    return {"x": [[1, 0, 0], [0, c, -s], [0, s, c]], "y": [[c, 0, s], [0, 1, 0], [-s, 0, c]], "z": [[c, -s, 0], [s, c, 0], [0, 0, 1]]}[axis]


def app(m, v):
    return [sum(m[i][k] * v[k] for k in range(3)) for i in range(3)]


# host pose model: world(local) = anchor + R(local + c - c) + c, c = (.5,.5,.5); at rest R = I
ok_rest = ok_turned = True
for _ in range(200):
    anchor = [rnd.randint(-40, 40) for _ in range(3)]
    local = [rnd.randint(-6, 6) for _ in range(3)]
    then = [anchor[i] + local[i] + 0.5 for i in range(3)]
    now = [anchor[i] + app(rot("y", 0.0), local)[i] + 0.5 for i in range(3)]
    ok_rest &= sum((now[i] - then[i]) ** 2 for i in range(3)) < 1e-4
    deg = rnd.choice((1, -1)) * rnd.uniform(3, 180)
    if local[0] == 0 and local[2] == 0:
        continue  # a hub on the axis never moves; the guard cannot (and need not) tell
    now = [anchor[i] + app(rot("y", deg), local)[i] + 0.5 for i in range(3)]
    ok_turned &= sum((now[i] - then[i]) ** 2 for i in range(3)) >= 1e-4
check(ok_rest, "guard passes at assembly pose")
check(ok_turned, "guard refuses once the host has turned 3 degrees or more (off-axis hub)")

# ---- R4 weak controllers ------------------------------------------------------------------------------------------------
check("WeakReference<ControlledContraptionEntity> entity" in CTRL and "this.entity = new WeakReference<>(contraption);" in CTRL
      and "private ControlledContraptionEntity entity;" not in CTRL, "nest controller holds its entity weakly (it is the value of a WeakHashMap keyed by that entity)")
check("WeakReference<PitchOrientedContraptionEntity> poce" in CBC and "private PitchOrientedContraptionEntity poce;" not in CBC,
      "CBC controller holds its entity weakly")
dr = body(OPS, "public static void disassembleRiders(AbstractContraptionEntity top) {")
tail = dr.split("n.disassemble();")[1] if "n.disassemble();" in dr else ""
check("TEL.remove(n);" in tail and "SEAT.remove(n);" in tail and before(tail, "\n\t\t\t\t}\n", "CBC.remove(n);"),
      "map entries dropped for every node, CBC mounts included")

# ---- R5 baked sub-contraption faces ------------------------------------------------------------------------------------
bf = body(OPS, "private static void bakeFacing(ControlledContraptionEntity child, StructureTransform tx) {")
check("Map<UUID, BlockFace> subs = subs(child.getContraption());" in bf and "tx.applyWithoutOffset(f.getConnectedPos())" in bf
      and "Direction.fromDelta(" in bf and "subs.putAll(turned);" in bf, "stabilizedSubContraptions turned with the blocks")

IDENT = (1, 0, 0, 0, 1, 0, 0, 0, 1)


def quarter(axis, deg):
    k = round(deg / 90) % 4
    if axis is None or k == 0:
        return IDENT
    c = -1 if k == 2 else 0
    s = 1 if k == 1 else -1 if k == 3 else 0
    return {"x": (1, 0, 0, 0, c, -s, 0, s, c), "y": (c, 0, s, 0, 1, 0, -s, 0, c), "z": (c, -s, 0, s, c, 0, 0, 0, 1)}[axis]


def mul(a, b):
    return tuple(sum(a[i * 3 + k] * b[k * 3 + j] for k in range(3)) for i in range(3) for j in range(3))


def apply(m, v):
    return tuple(sum(m[i * 3 + k] * v[k] for k in range(3)) for i in range(3))


group = {IDENT}
while True:
    new = {mul(quarter(a, 90), g) for g in group for a in "xyz"} | group
    if new == group:
        break
    group = new
faces = [(1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)]
ok = True
old_wrong = 0
for r in group:
    for hub in itertools.product((-3, 0, 4), repeat=3):
        for f in faces:
            seat = tuple(h + d for h, d in zip(hub, f))
            pos, conn = apply(r, hub), apply(r, seat)
            delta = tuple(c - p for c, p in zip(conn, pos))
            ok &= delta in faces and conn == tuple(p + d for p, d in zip(pos, delta))  # a unit face again, connected pos = baked seat
            old_wrong += (r != IDENT) and seat != conn  # pre-fix: Create placed the mount at the unbaked seat
check(ok, "for all 24 rotations the turned (pos, face) is a valid BlockFace whose connected pos is the baked seat")
check(old_wrong > 0, f"pre-fix: unbaked seat != baked seat in {old_wrong} cases (CBC mount away from its block)")

# ---- R6 child servo write-back ---------------------------------------------------------------------------------------
st = body(OPS, "private static void stashServo(ControlledContraptionEntity n) {")
check(all(k in st for k in ('"TelTarget"', '"TelSlew"', '"TelMin"', '"TelMax"')) and "TelNestDriven" not in st
      and "hc.getBlocks().put(hub, new StructureBlockInfo(info.pos(), info.state(), nbt));" in st,
      "limits / slew / target written into the hub block (existing TEL keys only, no new NBT key)")
check(before(dr, "stashServo(c);", "park(n, rot.get(n), at.get(n));"), "written before the level is parked / its host baked")
ctor = body(CTRL, "public OrdinanceTelNestControl(BlockPos controllerPos, boolean yawAxis, CompoundTag nbt) {")
check('nbt.contains("TelSlew")' in ctor and 'nbt.contains("TelMin")' in ctor, "next assembly reads them back through hub.nbt")

# ---- R7 FCR scan ------------------------------------------------------------------------------------------------------
fp = body(FCR, "private static PitchOrientedContraptionEntity firstPoce(")
check("OrdinanceTelNestOps.tree(moved)" in fp and "for (Entity n : ace.getPassengers())" not in fp, "FCR looks for AA / ordnance mounts on every level")

# ---- invariants kept --------------------------------------------------------------------------------------------------
check(OPS.count("new OrdinanceTelNestControl(") == 4, "no new controller construction outside controlFor / keepAlive / remount / spawn")
check("KIND_LINEAR" not in OPS and "linear" not in OPS.lower(), "no residue of the withdrawn translation level")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} tel_nest_review {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
