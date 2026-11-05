"""TEL nested contraptions (multi-level turret, 10-21) - see 工作经验/tech/TK-005-nested-contraption.md.

Faults fixed: (1) only one pitch value was synced, yaw-axis children froze on the client; (2) the collision state summed
per-axis Euler angles, but Create builds Rx·Ry·Rz in fixed order, so a pitch child on a yaw base collided in the wrong
frame whenever the child axis follows the parent's in x-y-z order (Z-axis pitch on a yaw base); (3) cross-axis disassembly baked the parent turn into the child's blocks but left the child spinning about its
old world axis; (4) child servo settings were lost on reload; (5) the TEL packet read Create-frame yaw/pitch back as
world angles (pitch sign flipped on the client and after reload); (6) the parent's client servo overshot like the
radar antenna; (7) failures were swallowed silently.
Source contracts + numeric checks of the rotation algebra against Create 0.5.1.j conventions (no game here).
Run: python tools/ai/test_tel_nest.py
"""
from pathlib import Path
import math
import random
import sys

ROOT = Path(__file__).resolve().parents[2]
O = ROOT / "src/main/java/com/yourname/radaraddon/ordnance"
OPS = (O / "OrdinanceTelNestOps.java").read_text(encoding="utf-8")
BE = (O / "OrdinanceTelBlockEntity.java").read_text(encoding="utf-8")
CTRL = (O / "OrdinanceTelNestControl.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(src, head):
    return src.split(head)[1].split("\n\t}\n")[0]


# 1. client sync: every child, any axis, keyed by seat; re-snap only on a fresh packet
tick = body(OPS, "public static void tick(OrdinanceTelBlockEntity tel) {")
check("ctrl.yawAxis()" not in tick, "tick treats yaw and pitch children alike")
check("float[] synced = fresh ? tel.nestSync().get(nested.getUUID()) : null;" in tick and "ctrl.applySync(synced, RESNAP_DEG);" in tick,
      "client takes the synced servo once per packet")
check("ctrl.setSlew(tel.slewDegPerSec())" not in tick, "per-child slew (GUI) is not overwritten every tick")
check("if (!client)" not in tick, "CBC child pose is computed the same way on both sides")
check('compound.put("TelNestServos", OrdinanceTelNestOps.writeServos(this));' in BE and "if (clientPacket) {" in BE.split("TelNestServos")[0][-200:],
      "per-child servo list rides the client packet only")
check("nestSyncFresh = true;" in BE and "public boolean takeNestSyncFresh()" in BE, "fresh flag set on read, consumed by tick")
check('t.putUUID("Id", p.getUUID());' in OPS and "readServos(Map<UUID, float[]> into" in OPS, "servo entries keyed by structure UUID (unique at every level)")
check("nestCreate" not in BE + OPS and "hasPitchNest" not in BE + OPS, "single pitch-only sync removed")
sync = body(BE, "private void syncNest(long gt) {")
check("servoSignature(this)" in sync and "NEST_SEND_GAP" in sync and "NEST_RESYNC" in sync and "nestMoving(this)" in sync,
      "packets on change (throttled) + slow resync while slewing, not every other tick")
check("++nestSyncTicks" not in BE, "no fixed 2-tick full-BE resend")

# 2. persistence of child servo settings
check("compound.put(NBT_SERVO, ctrl.save());" in OPS and "RESTORED.put(passenger, servo);" in OPS, "child servo saved with the entity")
cf = body(OPS, "private static OrdinanceTelNestControl controlFor(")
check("RESTORED.remove(nested)" in cf and "c.adoptAngle(nested.getAngle(1.0F));" in cf, "restored child keeps its target")
check(OPS.count("controlFor(") >= 3 and OPS.count("new OrdinanceTelNestControl(") == 4, "tick and telController share controlFor")
check('if (nbt.contains(NBT_DRIVEN)) {' in CTRL, "hub NBT (no TelNestDriven) keeps the old snap-to-angle behaviour")

# 3. Create-frame vs world-frame yaw/pitch in the TEL packet
rd = body(BE, "protected void read(CompoundTag compound, boolean clientPacket) {")
check("lastCmdYaw = fromCreateYaw(compound.getFloat(NBT_YAW));" in rd and "lastCmdPitch = fromCreatePitch(compound.getFloat(NBT_PITCH));" in rd,
      "NBT_YAW/PITCH converted back to world frame")
check(rd.index('restYaw = compound.getFloat("TelRestYaw")') < rd.index("fromCreateYaw(compound"), "rest pose read before converting")
check("compound.putFloat(NBT_YAW, yaw());" in BE, "write keeps the legacy Create-frame meaning")

# 4. parent servo: no speed scale / diff pull on the client
spd = body(BE, "public float getAngularSpeed() {")
# KD-1: a shaft-driven turret spinning freely (no target) uses Create's bearing correction; the servo and the aim paths
# (both have a target to overshoot) must not
_ks = body(BE, "private float kineticStep() {")
_aim = _ks.split("if (kineticAiming()) {", 1)[1].split("\n\t\t}\n", 1)[0] if "if (kineticAiming()) {" in _ks else ""
_rest = BE.replace(_ks, "")
check("ServerSpeedProvider" not in _rest and "ServerSpeedProvider" not in _aim and "clientAngleDiff / 3.0F" not in spd
      and "clientAngleDiff / 3.0F" not in _aim and "CLIENT_RESNAP_DEG" in spd and "CLIENT_RESNAP_DEG" in _aim,
      "parent client servo cannot overshoot (free shaft spin excepted)")

# 5. collision matrix and disassembly in source
rs = body(OPS, "public static AbstractContraptionEntity.ContraptionRotationState nestRotationState(")
check("setMatrix(crs, own.multiply(world));" in rs and "up.asMatrix().copy()" in rs, "collision uses M(child)·M(parent)")
check('getDeclaredField("matrix")' in OPS, "matrix set through the package-private cache field")
pc = body(OPS, "public static void disassembleRiders(AbstractContraptionEntity top) {")
check("place(n, rot, at);" in pc and "quarterTurns" in OPS and "c.setAngle(0.0F);" in OPS, "parked levels get their whole snapped rotation baked (see test_tel_levels.py)")
check("catch (Throwable ignored)" not in body(OPS, "public static void disassembleRiders("), "disassembly failures are logged")
check(OPS.count("warnOnce(") >= 8, "nest failures warn once instead of vanishing")


# ---- numeric: Create conventions (VecHelper.rotate = standard R(axis, +deg); asMatrix = R(-deg)) ----
def rot(axis, deg):
    r = math.radians(deg)
    c, s = math.cos(r), math.sin(r)
    if axis == "x":
        return [[1, 0, 0], [0, c, -s], [0, s, c]]
    if axis == "y":
        return [[c, 0, s], [0, 1, 0], [-s, 0, c]]
    return [[c, -s, 0], [s, c, 0], [0, 0, 1]]


def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def app(m, v):
    return [sum(m[i][k] * v[k] for k in range(3)) for i in range(3)]


def close(a, b, eps=1e-9):
    return all(abs(x - y) < eps for x, y in zip(a, b))


def euler_sum(parts):  # old nestRotationState: per-axis sums, Create order Rx(-x)·Ry(-y)·Rz(-z)
    acc = {"x": 0.0, "y": 0.0, "z": 0.0}
    for ax, d in parts:
        acc[ax] += d
    return mul(mul(rot("x", -acc["x"]), rot("y", -acc["y"])), rot("z", -acc["z"]))


rnd = random.Random(7)
exact = old_wrong = old_right = 0
ORDER = "xyz"
for pa in "xyz":
    for ca in "xyz":
        for _ in range(40):
            dp, dc = rnd.uniform(-170, 170), rnd.uniform(-170, 170)
            p = [rnd.uniform(-5, 5) for _ in range(3)]
            world = app(rot(pa, dp), app(rot(ca, dc), p))           # nestApplyRotation: parent(child(p))
            new = mul(rot(ca, -dc), rot(pa, -dp))                   # M(child)·M(parent)
            exact += close(app(new, world), p)
            if pa != ca:
                bad = not close(app(euler_sum([(ca, dc), (pa, dp)]), world), p, 1e-6)
                if ORDER.index(ca) > ORDER.index(pa):
                    old_wrong += bad
                else:
                    old_right += not bad
check(exact == 9 * 40, f"composed matrix inverts parent∘child for every axis pair ({exact}/360)")
check(old_wrong == 3 * 40, f"old Euler sum wrong whenever the child axis follows the parent's in x-y-z order, e.g. Z pitch on a Y base ({old_wrong}/120)")
check(old_right == 3 * 40, "(and happened to be right for X pitch on a Y base, why it looked fine on most builds)")

# yaw offset folded in: parent world->local = M·Ry(-yo)
yo, dp, dc = 37.0, 25.0, -40.0
p = [1.0, 2.0, 3.0]
world = app(rot("y", yo), app(rot("y", dp), app(rot("x", dc), p)))
m = mul(rot("x", -dc), mul(rot("y", -dp), rot("y", -yo)))
check(close(app(m, world), p), "secondYRotation (yaw offset) folded into the parent matrix")

# disassembly: blocks baked with Rp, child spins about Rp·axis (sign kept)
axes = {"x": [1, 0, 0], "y": [0, 1, 0], "z": [0, 0, 1]}
ok = True
for pa in "xyz":
    for ca in "xyz":
        if pa == ca:
            continue
        for snap in (90, 180, -90):
            for dc in (90, -90, 180):
                along = app(rot(pa, snap), axes[ca])
                k = max(range(3), key=lambda i: abs(along[i]))
                turned, sign = "xyz"[k], 1 if along[k] > 0 else -1
                for p in ([1, 2, 3], [-2, 0, 5]):
                    want = app(rot(pa, snap), app(rot(ca, dc), p))
                    got = app(rot(turned, sign * dc), app(rot(pa, snap), p))
                    ok &= close(want, got)
check(ok, "parked child: Rp·Rc·p == R(turned axis, ±angle)·(Rp·p) for all 90° cases")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} tel_nest {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
