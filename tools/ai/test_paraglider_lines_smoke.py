#!/usr/bin/env python3
"""Parachute fixes, user 11-14:
1. "感觉这个滑翔伞的线那个建模有点问题有两个黑线是什么都没有连接上的" - the paraglider's two steering lines ended at a
   guessed hand point (0.36 out, 0.78 over the shoulder line, 0.10 ahead) about 0.45 blocks above where the pose really
   holds the hands, so they hung in the air. Now ParachuteRenderer ends them at ParachuteShape.hand(), the vanilla arm
   turned by the pose's own angles (ParachutePose.arms, shared with the pose).
2. "其次就是这个灰色的烟太少了" - the retro rockets' smoke: RetroExhaust.extraSmoke puffs a nozzle a tick on top of the
   chance one (5 times the smoke at full thrust, more at low), the ignition ring twice as full; the web demo the same.
Checks: ParachuteShape.hand through javac against an independent build of the vanilla transform chain (pose stack order,
any heading, wide and slim arms); the old end point measured off by more than 0.3; mutants; the pose still sets the same
numbers; the smoke counts, budget and demo mirror; the old pinned exhaust strings still there.
Run: python tools/ai/test_paraglider_lines_smoke.py
"""
import math
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
SHAPE = (J / "parachute/ParachuteShape.java").read_text(encoding="utf-8")
POSE = (J / "client/ParachutePose.java").read_text(encoding="utf-8")
REND = (J / "client/ParachuteRenderer.java").read_text(encoding="utf-8")
EXH = (J / "parachute/RetroExhaust.java").read_text(encoding="utf-8")
DEMO = (ROOT / "tools/ai/build_parachute_demo.py").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


# ---------------------------------------------------------------- an independent vanilla transform chain
def mat_mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def rot_y(deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    return [[c, 0, s, 0], [0, 1, 0, 0], [-s, 0, c, 0], [0, 0, 0, 1]]


def rot_x(r):
    c, s = math.cos(r), math.sin(r)
    return [[1, 0, 0, 0], [0, c, -s, 0], [0, s, c, 0], [0, 0, 0, 1]]


def rot_z(r):
    c, s = math.cos(r), math.sin(r)
    return [[c, -s, 0, 0], [s, c, 0, 0], [0, 0, 1, 0], [0, 0, 0, 1]]


def scale(x, y, z):
    return [[x, 0, 0, 0], [0, y, 0, 0], [0, 0, z, 0], [0, 0, 0, 1]]


def trans(x, y, z):
    return [[1, 0, 0, x], [0, 1, 0, y], [0, 0, 1, z], [0, 0, 0, 1]]


def apply(m, p):
    v = [p[0], p[1], p[2], 1.0]
    return [sum(m[i][k] * v[k] for k in range(4)) for i in range(3)]


# PlayerModel.createMesh: right arm box (-3,-2,-2) 4x12x4 at (-5,2,0); left (-1,-2,-2) at (5,2,0); slim 3 wide at y 2.5
ARMS = {(-1, False): ((-5, 2.0, 0), -1.0), (1, False): ((5, 2.0, 0), 1.0), (-1, True): ((-5, 2.5, 0), -0.5), (1, True): ((5, 2.5, 0), 0.5)}


def vanilla_hand(side, x_rot, z_rot, slim, yaw_deg, shoulder=1.45):
    """LivingEntityRenderer: rotY(180 - body yaw), scale(-1,-1,1), PlayerRenderer scale 0.9375, translate(0,-1.501,0);
    ModelPart: translate(pivot/16), rotationZYX(z, y, x); the fist's end (centre x, 10 px down, 0). Rider's feet at the
    canopy's position, body yaw = heading. Then into the canopy's frame: undo rotY(-heading), down by the shoulder line."""
    (px, py, pz), cx = ARMS[(side, slim)]
    m = rot_y(180.0 - yaw_deg)
    for t in (scale(-1, -1, 1), scale(0.9375, 0.9375, 0.9375), trans(0, -1.501, 0), trans(px / 16, py / 16, pz / 16),
              rot_z(z_rot), rot_x(x_rot)):
        m = mat_mul(m, t)
    world = apply(m, (cx / 16, 10 / 16, 0))
    f = apply(rot_y(yaw_deg), world)            # the canopy frame is rotY(-heading): undo it
    return [f[0], f[1] - shoulder, f[2]]


HARNESS = r"""
package com.yourname.radaraddon.parachute;
public class HandHarness {
    public static void main(String[] a) {
        double[][] cases = {{-1, -2.7, 0.18, 0}, {1, -2.7, -0.18, 0}, {-1, -2.7, 0.18, 1}, {1, -2.7, -0.18, 1},
            {-1, -2.15, 0.18, 0}, {1, -2.4, -0.18, 1}, {-1, 0.0, 0.0, 0}, {1, -1.57, -0.3, 0}, {-1, -2.95, 0.10, 1}};
        for (double[] c : cases) {
            double[] h = ParachuteShape.hand((int) c[0], c[1], c[2], c[3] > 0.5);
            System.out.println("HAND " + c[0] + " " + c[1] + " " + c[2] + " " + c[3] + " " + h[0] + " " + h[1] + " " + h[2]);
        }
    }
}
"""

MUTANTS = [
    ("no player scale", "static final double MODEL_SCALE = 0.9375, MODEL_LIFT = 1.501;", "static final double MODEL_SCALE = 1.0, MODEL_LIFT = 1.501;"),
    ("forward taken as back", "return new double[] {MODEL_SCALE * mx, MODEL_SCALE * (MODEL_LIFT - my) - SHOULDER, -MODEL_SCALE * mz};",
     "return new double[] {MODEL_SCALE * mx, MODEL_SCALE * (MODEL_LIFT - my) - SHOULDER, MODEL_SCALE * mz};"),
    ("z turn ignored", "double x2 = hx * cz - y1 * sz, y2 = hx * sz + y1 * cz;", "double x2 = hx, y2 = y1;"),
    ("slim pivot ignored", "py = (slim ? 2.5 : 2.0) / 16.0;", "py = 2.0 / 16.0;"),
]


def run(shape_src):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        d = t / "com/yourname/radaraddon/parachute"
        d.mkdir(parents=True)
        (d / "ParachuteShape.java").write_text(shape_src, encoding="utf-8")
        (d / "HandHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-d", str(t / "out"), str(d / "ParachuteShape.java"), str(d / "HandHarness.java")], capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-800:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.parachute.HandHarness"], capture_output=True, text=True, timeout=60).stdout


def agrees(out):
    worst = 0.0
    rows = [ln.split()[1:] for ln in out.splitlines() if ln.startswith("HAND ")]
    if len(rows) != 9:
        return False, 9e9
    for row in rows:
        side, xr, zr, slim, hx, hy, hz = (float(x) for x in row)
        for yaw in (0.0, 37.0, -128.0):
            v = vanilla_hand(int(side), xr, zr, slim > 0.5, yaw)
            worst = max(worst, math.dist(v, (hx, hy, hz)))
    return worst < 1e-9, worst


out = run(SHAPE)
if out is None:
    print("NOT RUN: no javac/java - this is not a pass")
    sys.exit(2)
good, worst = agrees(out)
check(good, f"H1 ParachuteShape.hand = the vanilla arm's fist through the renderer chain, any heading, wide and slim (worst {worst:.2e})")
# the old end point against the real hand (full paraglider pose, no bank, no sway)
for side, zr in ((-1, 0.18), (1, -0.18)):
    real = vanilla_hand(side, -2.7, zr, False, 0.0)
    old = [0.36 * side, 0.78, 0.10]
    check(math.dist(real, old) > 0.3, f"H2 the old end ({old}) was {math.dist(real, old):.2f} off the hand {[round(x, 3) for x in real]} (the reported gap)")
for name, old, new in MUTANTS:
    if SHAPE.count(old) != 1:
        check(False, f"mutation anchor missing / not unique: {name}")
        continue
    good_m, w = agrees(run(SHAPE.replace(old, new, 1)) or "")
    print(f"  mutant {'caught' if not good_m else 'SURVIVED'}: {name} (worst {w:.3f})")
    check(not good_m, f"mutation caught: {name}")

# the renderer ends the steering lines at those hands, with the pose's own angles
st = REND[REND.index("// steering lines:"):]
st = st[:st.index("ms.popPose();")]
check("ParachutePose.arms(e, rider.tickCount + pt)" in st and "ParachuteShape.hand(-1, arm[0], arm[2], slim)" in st
      and "ParachuteShape.hand(1, arm[1], -arm[2], slim)" in st and "line(vc, m, nm, hand, p, light, 0x9C9C92);" in st
      and '"slim".equals(player.getModelName())' in st and "0.78" not in st, "R1 steering lines end at the pose's hands (no guessed point left)")
check("e.getFirstPassenger() instanceof LivingEntity rider" in st, "R1 no rider, no hands: no steering lines")
# the pose: the same numbers as before, now from arms()
ar = POSE[POSE.index("public static float[] arms("):]
check("float up = (round ? -2.95F : -2.7F) * open;" in ar and "float out = (round ? 0.10F : 0.18F) * open;" in ar
      and "float sway = Mth.sin(age * 0.11F) * 0.05F;" in ar and "sway *= 0.6F;" in ar
      and "return new float[] {up + Math.max(0.0F, -bank) * 0.55F + sway, up + Math.max(0.0F, bank) * 0.55F - sway, out, sway};" in ar,
      "P1 arms(): the pose's numbers unchanged")
ap = POSE[POSE.index("public static void apply("):POSE.index("public static float[] arms(")]
check("model.rightArm.xRot = arm[0];" in ap and "model.leftArm.xRot = arm[1];" in ap and "model.rightArm.zRot = arm[2];" in ap
      and "model.leftArm.zRot = -arm[2];" in ap and "float sway = arm[3];" in ap and "boolean round = chute.kind() == ParachuteEntity.ROUND;" in ap,
      "P1 apply(): the arms from arms(), legs as before")
check("import net.minecraft" not in SHAPE and "import org.joml" not in SHAPE, "P2 ParachuteShape stays pure")

# ---------------------------------------------------------------- the smoke
def chance(t):
    return min(1.0, max(0.15, 0.1 + 1.2 * t))


def extra(t):
    return 2 + round(2.0 * min(1.0, max(0.0, t)))


check("return 2 + (int) Math.round(2.0 * Math.min(1.0, Math.max(0.0, throttle)));" in EXH, "K1 extraSmoke: 2 while it barely pushes, 4 at full")
tk = EXH[EXH.index("static void tick(RetroCanopyEntity e) {"):EXH.index("static void flash(RetroCanopyEntity e) {")]
check("for (int k = extraSmoke(thr); k > 0; k--) {" in tk and tk.count("ParachuteRegistry.RETRO_SMOKE.get()") == 2 and "r.nextDouble() < smoke" in tk,
      "K1 the extra puffs per nozzle on top of the chance one, through the same budgeted spawn")
for t in (0.0, 0.3, 0.6, 1.0):
    before, after = 4 * chance(t), 4 * (chance(t) + extra(t))
    check(after / before >= 4.5 - 1e-9, f"K2 throttle {t}: {before:.1f} -> {after:.1f} smoke puffs a tick ({after / before:.1f} times)")
check(4 * (chance(1.0) + extra(1.0)) + 4 <= 256, "K2 at most 24 smoke and dust a tick from one pack, far under the budget's 256")
fl = EXH[EXH.index("static void flash(RetroCanopyEntity e) {"):]
check("for (int k = 0; k < 16; k++) {" in fl and "k * Math.PI / 8.0" in fl, "K3 the ignition ring twice as full (16 puffs)")
check("extraSmoke: t => 2 + Math.round(2 * Math.min(1, Math.max(0, t)))" in DEMO and "for (let k = RX.extraSmoke(thr); k > 0; k--) {" in DEMO
      and "for (let k = 0; k < 16; k++) { const a = k * Math.PI / 8" in DEMO and "for (let i = 0; i < 2000; i++)" in DEMO,
      "K4 the web demo the same (and a pool big enough for it)")
check("smoke: t => Math.min(1, Math.max(0.15, 0.1 + 1.2 * t))" in DEMO and "return Math.min(1.0, Math.max(0.15, 0.1 + 1.2 * throttle));" in EXH,
      "K5 the old chance puff unchanged (old tests pin it)")

print(f"{PASS}/{PASS + FAIL} passed")
sys.exit(1 if FAIL else 0)
