"""Turret on turret up to five levels (user 10-21). See 工作经验/tech/TK-005-nested-contraption.md ("多级").

Source contracts for the tree walk (tick / sync / aim / fire / reload / GUI / render / gunner / assembly) and a numeric
check of the disassembly flatten: every level's snapped rotation is the product of the levels above and its own, its
anchor is its seat under the host's snapped rotation; a block must land exactly where the snapped live pose shows it.
Run: python tools/ai/test_tel_levels.py
"""
from pathlib import Path
import itertools
import random
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
OPS = (J / "ordnance/OrdinanceTelNestOps.java").read_text(encoding="utf-8")
BE = (J / "ordnance/OrdinanceTelBlockEntity.java").read_text(encoding="utf-8")
GUN = (J / "ordnance/OrdinanceTelGunner.java").read_text(encoding="utf-8")
REN = (J / "mixin/create/MixinControlledContraptionTelNestRender.java").read_text(encoding="utf-8")
NEST = (J / "ordnance/OrdinanceTelNestContraption.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(head):
    return OPS.split(head)[1].split("\n\t}\n")[0]


# 1. tree walk, bounded
check("public static final int MAX_LEVELS = 7;" in OPS, "seven levels (five turret levels; BOOM-3: turret, luff, boom, head, hook, cargo)")
tr = body("public static List<AbstractContraptionEntity> tree(@Nullable AbstractContraptionEntity top) {")
check("if (level >= MAX_LEVELS) {" in tr and "ridingTel(child)" in tr and "levels.add(level + 1);" in tr, "tree is breadth-first, parents first, never past level 5")
tick = body("public static void tick(OrdinanceTelBlockEntity tel) {")
check("for (AbstractContraptionEntity p : tree(parent)) {" in tick and "followSeat(host, nested);" in tick, "every level ticks and follows its own host's seat")
for name in ("writeServos", "servoSignature", "nestMoving"):
    check("tree(parent)" in body(f"public static {'ListTag' if name == 'writeServos' else 'int' if name == 'servoSignature' else 'boolean'} {name}("), f"{name} covers every level")
check("tree(parent)" in body("public static void fireRiders(ServerLevel sl, AbstractContraptionEntity parent) {"), "fire reaches every level")
check("OrdinanceTelNestOps.tree(movedContraption)" in BE, "reload reaches every level")
check("java.util.Map<java.util.UUID, float[]> nestSync" in BE, "client sync keyed by UUID (seat positions repeat across levels)")
an = body("private static List<ControlledContraptionEntity> aimNodes(AbstractContraptionEntity root, boolean yaw) {")
check("level < best" in an and "out.clear();" in an, "aim drives the shallowest level of each axis")

# 2. assembly recursion
st = body("private static void spawnTel(OrdinanceTelBlockEntity tel, AbstractContraptionEntity parent,")
check("if (level > MAX_LEVELS) {" in st and "spawnInside(tel, child, world, level);" in st, "a new level brings up the next one")
si = body("private static void spawnInside(OrdinanceTelBlockEntity tel, AbstractContraptionEntity host, Level world, int level) {")
check("level >= MAX_LEVELS" in si and "spawnTel(tel, host, hub, world, level + 1);" in si and "alreadyRiding(host, hub.localPos)" in si, "recursion bounded and idempotent")
sub = OPS.split("private static BearingContraption assembleTelSub(")[1].split("\n\t}\n")[0]
check(sub.index("peelHost(live, world);") < sub.index("live.removeBlocksFromWorld"), "next level's blocks are peeled before the level leaves the world")
check("if (level < MAX_LEVELS) {" in sub, "level 5 keeps its turret blocks as plain blocks")
check("public final List<OrdinanceTelNestHub> nests" in NEST, "nested contraption remembers its hubs")
ph = body("private static void peelHost(OrdinanceTelNestContraption c, Level world) {")
_pa = body("private static void peelAll(Contraption c, List<OrdinanceTelNestHub> nests, @Nullable Level world) {")
check("peelAll(c, c.nests, world);" in ph and "peelInFront(c, hub);" in _pa and "prepareCbc(c, world, hub);" in _pa,
      "turrets and CBC mounts inside a level both peel (shared peelAll, 11-03)")
check('getDeclaredField("stabilizedSubContraptions")' in OPS and "rememberNest(oc, e.getUUID(), hub.localPos, hub.face);" in OPS,
      "every level records its riders' hubs (saved by Create, used for remount)")
ana = body("public static boolean assembleNestAt(AbstractContraptionEntity parent, BlockPos localPos) {")
check("int level = levelOf(parent) + 1;" in ana and "level > MAX_LEVELS" in ana and "rootOf(parent)" in ana, "right-click assembly works on any level, capped")

# 3. GUI addresses, render, gunner
check("hc.anchor.offset(local).subtract(rc.anchor)" in OPS and "BlockPos addr = address(root, parent, localPos);" in OPS, "GUI address = root assembly frame (unchanged for level 2)")
check("nodeAt(tel == null ? null : tel.moved(), local)" in OPS, "GUI controls resolve at any level")
check("chain.add(0, up);" in REN and "OrdinanceTelNestOps.MAX_LEVELS" in REN, "render applies every level above, outermost first")
check("OrdinanceTelNestOps.rootOf(ace)" in GUN and "OrdinanceTelNestOps.tree(parent)" in GUN, "gunner seat on any level")

# 4. flatten in source
dr = body("public static void disassembleRiders(AbstractContraptionEntity top) {")
check("for (int i = nodes.size() - 1; i >= 0; i--) {" in dr and dr.index("place(n, rot, at);") < dr.index("FLATTENING.add(top);"),
      "all placements computed before anything moves; deepest disassembled first")
check("FLATTENING.contains(top)" in dr, "inner disassemble hooks do not redo the subtree")


# ---- numeric port of quarter / mul / apply / quarterTurns / place ----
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


def quarter_turns(r):
    if r == IDENT:
        return []
    gens = [(a, d) for a in "xyz" for d in (90, 180, -90)]
    for n in (1, 2, 3):
        for picks in itertools.product(range(9), repeat=n):
            m = IDENT
            for p in picks:
                m = mul(quarter(*gens[p]), m)
            if m == r:
                return [gens[p] for p in picks]
    return None


# the 24 rotations, all decomposable in <= 3 quarter turns, and applying them in order reproduces r
group = {IDENT}
while True:
    new = {mul(quarter(a, 90), g) for g in group for a in "xyz"} | group
    if new == group:
        break
    group = new
check(len(group) == 24, "24 axis-aligned rotations")
ok = True
for r in group:
    seq = quarter_turns(r)
    m = IDENT
    for g in seq or []:
        m = mul(quarter(*g), m)
    ok &= seq is not None and m == r and len(seq) <= 3
check(ok, "every rotation bakes as <= 3 single-axis quarter turns, applied in list order")

# chains of 2..5 levels: flatten placement == snapped live pose
rnd = random.Random(11)
ok = True
for _ in range(400):
    depth = rnd.randint(2, 5)
    axes = [rnd.choice("xyz") for _ in range(depth)]
    angles = [rnd.choice((0, 90, 180, -90)) + rnd.uniform(-40, 40) for _ in range(depth)]
    seats = [None] + [tuple(rnd.randint(-4, 4) for _ in range(3)) for _ in range(depth - 1)]
    root_anchor = tuple(rnd.randint(-50, 50) for _ in range(3))
    snapped = [round(a / 90) * 90 for a in angles]
    # place(): host first
    rot, at = [], []
    for lv in range(depth):
        own = quarter(axes[lv], snapped[lv])
        if lv == 0:
            rot.append(own)
            at.append(root_anchor)
        else:
            at.append(tuple(x + y for x, y in zip(at[lv - 1], apply(rot[lv - 1], seats[lv]))))
            rot.append(mul(rot[lv - 1], own))
    p = tuple(rnd.randint(-5, 5) for _ in range(3))
    # live pose, snapped: world = A0 + R0·(s1 + R1·(s2 + ... Rn·p))
    v = apply(quarter(axes[-1], snapped[-1]), p)
    for lv in range(depth - 2, -1, -1):
        v = apply(quarter(axes[lv], snapped[lv]), tuple(a + b for a, b in zip(seats[lv + 1], v)))
    live = tuple(a + b for a, b in zip(root_anchor, v))
    flat = tuple(a + b for a, b in zip(at[-1], apply(rot[-1], p)))
    ok &= live == flat
check(ok, "flatten: every block of every level (2-5) lands where the snapped live pose shows it")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} tel_levels {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
