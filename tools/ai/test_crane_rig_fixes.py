#!/usr/bin/env python3
"""RIG-7 (PL-013 flat crane, in-game fixes 11-05): the real CraneRigLightMath (light box of a part in its pose, kept under
Create's light volume limit) and CraneRopeSim.collide / raise (slings pushed out of the lifted craft, previous positions
moved too) through javac; mutations must be caught. Source checks of the lighter, normals, probe rules, sling wiring and
the sheave cable. RIG-7 card section 4.
"""
import hashlib
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
SRC = {k: (J / k).read_text(encoding="utf-8") for k in (
    "crane/rig/CraneRigLightMath.java",
    "crane/rig/CraneRigMath.java",
    "crane/CraneRopeSim.java",
    "crane/CraneRopePush.java",
    "crane/CraneCellTest.java",
)}
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
package com.yourname.radaraddon.crane.rig;

import com.yourname.radaraddon.crane.CraneRopeSim;

public class FixHarness {
	static int fails = 0;
	static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
	static boolean covers(int[] b, double x, double y, double z) {
		return b[0] <= x && x <= b[3] && b[1] <= y && y <= b[4] && b[2] <= z && z <= b[5];
	}
	static long vol(int[] b) { return (long) (b[3] - b[0]) * (b[4] - b[1]) * (b[5] - b[2]); }

	public static void main(String[] a) {
		// 1. light box: one block, turned about Y / X, covers its corners, padded one cell
		double[][] qs = {CraneRigMath.IDENTITY, CraneRigMath.axisAngle(0, 1, 0, 45), CraneRigMath.axisAngle(0, 1, 0, 90),
				CraneRigMath.axisAngle(1, 0, 0, 45), CraneRigMath.axisAngle(1, 0, 0, 90)};
		double[] anchor = {100, 64, -20};
		for (double[] q : qs) {
			int[] b = CraneRigLightMath.box(new int[] {0, 0, 0}, new int[] {0, 0, 0}, q, anchor, 16384);
			for (int c = 0; c < 8; c++) {
				double[] v = CraneRigMath.rotate(q, (c & 1) - 0.5, ((c >> 1) & 1) - 0.5, ((c >> 2) & 1) - 0.5);
				ok(covers(b, anchor[0] + 0.5 + v[0] - 1, anchor[1] + 0.5 + v[1] - 1, anchor[2] + 0.5 + v[2] - 1)
						&& covers(b, anchor[0] + 0.5 + v[0] + 1, anchor[1] + 0.5 + v[1] + 1, anchor[2] + 0.5 + v[2] + 1),
						"1. one block: every corner inside, one cell of pad");
			}
		}
		// a 1x1x8 boom along +z turned 90 deg about X points along -y: the box follows the pose
		int[] up = CraneRigLightMath.box(new int[] {0, 0, 0}, new int[] {0, 0, 7}, CraneRigMath.axisAngle(1, 0, 0, 90), anchor, 16384);
		ok(up[4] - up[1] >= 8 && up[5] - up[2] <= 3, "1. the box turns with the part (boom along z turned to y)");
		// a 30-block boom at 45 deg: at most half the limit, same centre
		int[] lo = {0, 0, 0}, hi = {0, 0, 29};
		double[] q45 = CraneRigMath.axisAngle(0, 1, 0, 45);
		int[] big = CraneRigLightMath.box(lo, hi, q45, anchor, 1000);
		int[] free = CraneRigLightMath.box(lo, hi, q45, anchor, Integer.MAX_VALUE);
		ok(vol(big) <= 500 && vol(free) > 500, "1. shrunk to at most half the limit (" + vol(big) + ")");
		for (int k = 0; k < 3; k++) {
			ok(Math.abs((big[k] + big[k + 3]) / 2.0 - (free[k] + free[k + 3]) / 2.0) <= 1.0, "1. shrunk about the same centre, axis " + k);
		}
		// 2. slings pushed out of a solid cell: a rope laid through the cell (0..1)^3 of a craft, up +y
		CraneRopeSim s = new CraneRopeSim(9);
		s.step(-2.0, 0.5, 0.5, 3.0, 0.5, 0.5, 0, -1, 0, 6.0, 0.05, 10);
		double[] ex = {s.x(0), s.y(0), s.z(0), s.x(8), s.y(8), s.z(8)};
		final com.yourname.radaraddon.crane.CraneCellTest one = (x, y, z) -> x == 0 && y == 0 && z == 0;
		boolean anyInside = false;
		for (int i = 1; i < 8; i++) anyInside |= one.solid((int) Math.floor(s.x(i)), (int) Math.floor(s.y(i)), (int) Math.floor(s.z(i)));
		ok(anyInside, "2. setup: the rope runs through the solid cell");
		double[] before = new double[27];
		for (int i = 0; i < 9; i++) { before[i * 3] = s.x(i); before[i * 3 + 1] = s.y(i); before[i * 3 + 2] = s.z(i); }
		s.collide((x, y, z) -> CraneRopeSim.raise(x, y, z, one), 0, 1, 0);
		for (int i = 1; i < 8; i++) {
			boolean in = one.solid((int) Math.floor(s.x(i)), (int) Math.floor(s.y(i)), (int) Math.floor(s.z(i)));
			ok(!in, "2. node " + i + " out of the solid cell");
			boolean wasIn = one.solid((int) Math.floor(before[i * 3]), (int) Math.floor(before[i * 3 + 1]), (int) Math.floor(before[i * 3 + 2]));
			if (wasIn) ok(s.y(i) >= 1.0 && s.x(i) == before[i * 3] && s.z(i) == before[i * 3 + 2], "2. pushed up onto the top face, not sideways");
			else ok(s.x(i) == before[i * 3] && s.y(i) == before[i * 3 + 1] && s.z(i) == before[i * 3 + 2], "2. a node outside is not moved");
		}
		ok(s.x(0) == ex[0] && s.y(0) == ex[1] && s.z(0) == ex[2] && s.x(8) == ex[3] && s.y(8) == ex[4] && s.z(8) == ex[5], "2. the ends stay pinned");
		// even when every point (ends too) asks to be pushed: the ends stay where they are pinned
		s.collide((x, y, z) -> 1.0, 0, 1, 0);
		ok(s.x(0) == ex[0] && s.y(0) == ex[1] && s.z(0) == ex[2] && s.x(8) == ex[3] && s.y(8) == ex[4] && s.z(8) == ex[5], "2. the ends stay pinned under any push");
		// two cells thick: pushed out of both
		final com.yourname.radaraddon.crane.CraneCellTest two = (x, y, z) -> x == 0 && z == 0 && (y == 0 || y == 1);
		double r2 = CraneRopeSim.raise(0.5, 0.2, 0.5, two);
		ok(r2 > 1.8 && !two.solid(0, (int) Math.floor(0.2 + r2), 0), "2. two solid cells: raised out of both (" + r2 + ")");
		ok(CraneRopeSim.raise(0.5, 3.0, 0.5, two) == 0.0, "2. not in a solid cell: 0");
		// slanted up: pushed along up
		CraneRopeSim t = new CraneRopeSim(9);
		t.step(-2.0, 0.5, 0.5, 3.0, 0.5, 0.5, 0, -1, 0, 6.0, 0.05, 10);
		double ux = Math.sqrt(0.5), uy = Math.sqrt(0.5);
		double[] t4 = {t.x(4), t.y(4), t.z(4)};
		t.collide((x, y, z) -> one.solid((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)) ? 0.75 : 0.0, ux, uy, 0);
		boolean along = true;
		for (int i = 1; i < 8; i++) {
			double dx = t.x(i) - before[i * 3], dy = t.y(i) - before[i * 3 + 1];
			if (Math.abs(dx) > 1e-12 || Math.abs(dy) > 1e-12) along &= Math.abs(dx - dy) < 1e-9 && dx > 0;
		}
		ok(along && t.x(4) != t4[0], "2. slanted up: pushed along up");
		// pushed, then one more step: the node does not jump up (previous position moved too)
		CraneRopeSim j = new CraneRopeSim(9);
		for (int k = 0; k < 40; k++) j.step(-2.0, 0.5, 0.5, 2.0, 0.5, 0.5, 0, -1, 0, 6.0, 0.05, 10);
		double yBefore = j.y(4);
		j.collide((x, y, z) -> 2.0, 0, 1, 0);
		double yPushed = j.y(4);
		j.step(-2.0, 0.5, 0.5, 2.0, 0.5, 0.5, 0, -1, 0, 6.0, 0.05, 10);
		ok(yPushed - yBefore > 1.9 && j.y(4) <= yPushed + 1e-6, "2. after the push one step does not throw the node up (" + (j.y(4) - yPushed) + ")");
		System.out.println("HARNESS fails=" + fails);
	}
}
"""

MUTATIONS = [
    ("light box ignores the pose", ("crane/rig/CraneRigLightMath.java", "double[] v = CraneRigMath.rotate(q, lx, ly, lz);",
                                    "double[] v = {lx, ly, lz};")),
    ("light box not shrunk to the limit", ("crane/rig/CraneRigLightMath.java", "if (vol > cap) {", "if (false) {")),
    ("push moves the ends", ("crane/CraneRopeSim.java", "for (int i = 1; i < n - 1; i++) {\n\t\t\tint k = i * 3;\n\t\t\tdouble d = push.lift(",
                             "for (int i = 0; i < n; i++) {\n\t\t\tint k = i * 3;\n\t\t\tdouble d = push.lift(")),
    ("pushed the wrong way", ("crane/CraneRopeSim.java", "\t\t\t\tx[k + 1] += uy * d;\n", "\t\t\t\tx[k + 1] -= uy * d;\n")),
    ("raised one cell only", ("crane/CraneRopeSim.java", "\t\t\tat = cy + 1.0 + RAISE_GAP;\n\t\t}", "\t\t\tat = cy + 1.0 + RAISE_GAP;\n\t\t\tbreak;\n\t\t}")),
    ("previous position not moved", ("crane/CraneRopeSim.java", "\t\t\t\tpx[k + 1] += uy * d;\n", "")),
]


def run(srcs):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for rel, text in srcs.items():
            p = t / "com/yourname/radaraddon" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        h = t / "com/yourname/radaraddon/crane/rig/FixHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(str(h))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-800:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.crane.rig.FixHarness"],
                              capture_output=True, text=True, timeout=120).stdout


res = run(SRC)
if res is None:
    print("SKIP: no javac/java")
    sys.exit(0)
for line in res.splitlines():
    if line.startswith("FAIL") or line.startswith("compile"):
        print("  harness", line)
check("HARNESS fails=0" in res, "harness on the real classes")
for name, (rel, old, new) in MUTATIONS:
    if SRC[rel].count(old) != 1:
        check(False, f"mutation anchor missing / not unique: {name}")
        continue
    mutated = dict(SRC)
    mutated[rel] = SRC[rel].replace(old, new, 1)
    out = run(mutated) or ""
    check("HARNESS fails=0" not in out and "compile:" not in out, f"mutation caught: {name}" + (" (compile error)" if "compile:" in out else ""))
for rel in ("crane/rig/CraneRigLightMath.java", "crane/CraneRopeSim.java"):
    check("import net.minecraft" not in SRC[rel], f"{rel} is pure")


# ---- source checks (card section 4) ----
def body(src, sig):
    if sig not in src:
        return ""
    return src.split(sig, 1)[1].split("\n\t}\n", 1)[0]


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


CON = rd("crane/rig/CranePartContraption.java")
LIT = rd("crane/rig/CranePartLighter.java")
BE = rd("crane/rig/CraneBaseBlockEntity.java")
PRB = rd("crane/rig/CraneRigProbe.java")
RR = rd("client/CraneRigRenderer.java")
DRAW = rd("client/CraneRigDraw.java")
CCR = rd("client/CraneCableRenderer.java")
TBR = rd("client/TelescopicBoomRenderer.java")

# 3.1 lighter
check("return new CranePartLighter(this);" in body(CON, "public com.simibubi.create.content.contraptions.render.ContraptionLighter<?> makeLighter()"),
      "3.1 the part's lighter follows it (not Create's 1x1x1 EmptyLighter)")
tl = body(LIT, "public boolean tickLightListener()")
check("bounds.sameAs(next, 2)" in tl and "return false;" in tl and "maxContraptionLightVolume" not in tl
      and tl.find("bounds.assign(next);") < tl.find("growBoundsForEdgeData(bounds);") < tl.find("lightVolume.move(bounds);"),
      "3.1 moved only when changed, at tolerance 2 (review 1), no volume early-out")
cb = body(LIT, "public GridAlignedBB getContraptionBounds()")
check("CraneRigLightMath.box(lo, hi, part.rotation()," in cb and "AllConfigs.client().maxContraptionLightVolume.get()" in cb
      and "super.getContraptionBounds()" in cb and "@OnlyIn" not in LIT, "3.1 box from the pose, under the limit; falls back without an entity")
# 3.2 normals
check(DRAW.count(".normal(nm, (float) n.x, (float) n.y, (float) n.z)") == 1 and ".normal((float) n.x" not in DRAW,
      "3.2 the flat crane's extras write normals through the normal matrix")
check("Matrix3f nm = ms.last().normal();" in RR and "TelescopicBoomRenderer.panels(" not in RR and "TelescopicBoomRenderer.chords(" not in RR
      and "CraneCableRenderer.cable(" not in RR and RR.count("CraneRigDraw.panels(") == 2 and RR.count("CraneRigDraw.chords(") == 2,
      "3.2 foot, sleeves, rope, cables drawn with nm (CraneRigDraw)")
check("vertex(vc, m, p0, 0.0F, v0, light, n);" in TBR and ".normal((float) n.x, (float) n.y, (float) n.z)" in TBR
      and ".normal(nm" not in TBR, "3.2 the loose boom / turret lattice drawing is unchanged")
li = body(DRAW, "static int light(Level level, Vec3 at)")
check("p.above()" in li and "Math.max(LightTexture.block(a), LightTexture.block(b))" in li and "Math.max(LightTexture.sky(a), LightTexture.sky(b))" in li,
      "3.2 light: the brighter of the cell and the one above")
# 3.3 / 3.6 probe rules
ps = body(BE, "private CraneRigProbe.Result probeStep(")
check(ps.find("CraneRigLift.loadResting(") < ps.find("CraneRigProbe.probe(")
      and "parts.get(i).kind == CraneRigLayout.HOIST ? java.util.Set.of() : hangingShips(sl, sub);" in ps
      and "heldShips(i)" not in ps, "3.3 HOIST: set down first, then every craft blocks (no ignore); 3.6 others: hanging crafts only")
hs = body(BE, "java.util.Set<Long> hangingShips(ServerLevel sl, java.util.Set<Integer> rows)")
check("!CraneRigLift.loadResting(sl, worldPosition, hook, legs)" in hs and "out.addAll(heldShips(r));" in hs
      and "CraneRigLayout.HOIST" in hs, "3.6 a set-down craft still blocks the boom (review 2)")
check("start inside" not in PRB.lower() and "inside the voxel" not in PRB.lower(), "3.3 no 'ray starting inside is skipped' rule (review 3)")
fb = body(PRB, "private static String frameBlocks(")
check("if (at.equals(base)) {" in fb and "getCollisionShape(level, at).toAabbs()" in fb
      and "b.move(at).inflate(SHAPE_MARGIN).contains(f)" in fb and "SHAPE_MARGIN = 1.0 / 16.0" in PRB,
      "3.6 own base skipped, blocks by their real shape (grown 1/16)")
# 3.4 slings
sl_new = body(CCR, "static void slingRopes(net.minecraft.world.level.Level level")
sl_old = CCR.split("/** The shared slings as before RIG-7", 1)[1].split("\n\t}\n", 1)[0] if "/** The shared slings as before RIG-7" in CCR else ""
check("boolean collide," in CCR and "collide ? craft : null" in sl_new and "slingRopes(level, cranePos, mine, eye, key, pt, vc, m, origin, false, null);" in sl_old,
      "3.4 the shared slings take collide / nm at the end; the old 9-argument overload passes false, null")
check("slingRopes(be.getLevel(), be.getBlockPos(), mine, eye, hook.getUUID().toString(), pt, vc, m, origin);"
      in body(CCR, "private static void slingRopes(OrdinanceTelBlockEntity be"), "3.4 the turret's call text unchanged")
ds = body(CCR, "private static void drawSling(")
check("if (craft != null) {\n\t\t\tpushOut(sim, level, crane, craft);" in ds and ds.find("sim.step(") < ds.find("pushOut(")
      and "cable(vc, m, level, p0, p1, origin," in ds, "3.4 pushed out after the step, only with a craft")
po = body(CCR, "private static void pushOut(")
check("CraneRopeSim.raise(l.x, l.y, l.z, solid)" in po and "pointToWorld(crane" in po and "pointToLocal(craft, w, true)" in po
      and "directionToWorld(craft, new Vec3(0, 1, 0), true)" in po, "3.4 crane frame -> world -> craft, up = the craft's +Y")
check("origin, true, nm);" in RR, "3.4 the flat crane's slings collide")
STEP_HASH = "c6a648a0fc89ef19c6a4ae065ae979cebf5984ecfea0fd3601996612fce41fa0"
step = SRC["crane/CraneRopeSim.java"].split("\tpublic void step(", 1)[1].split("\n\t}\n", 1)[0]
check(hashlib.sha256(step.encode("utf-8")).hexdigest() == STEP_HASH, "3.4 CraneRopeSim.step unchanged (hash)")
# 3.5 sheave cables
lk = body(RR, "static CraneRigSheaveLinks links(CraneBaseBlockEntity base)")
check("CraneCableMath.link(row, parent, pos.toArray(new int[0][]))" in lk and "parts.get(r).pivotRel.offset(en.getKey())" in lk
      and "have.ids.equals(ids)" in lk and "return null;" in lk, "3.5 link over rows, assembly-pose positions, cached per base")
sc = body(RR, "private static void sheaveCables(")
check("if (links.row[pr[0]] != i) {" in sc and "part.renderPoint(CraneCableRenderer.anchor(part" in sc
      and "l -> part.renderPoint(l, pt)" in sc and "l -> other.renderPoint(l, pt)" in sc and "toGlobalVector" not in sc
      and "CraneRigDraw.cable(" in sc, "3.5 each pair once (deeper end), drums through renderPoint (review 6)")
check("box = box.minmax(other.getBoundingBox());" in body(RR, "public static AABB cullBox(CranePartEntity part)"),
      "3.5 the cull box reaches the other end")
check(CCR.count("private static void drum(") == 1 and "n.toGlobalVector(" in body(CCR, "private static void drum("),
      "3.5 the turret's drum unchanged")
# RIG-8 (user 11-05): no coplanar faces with the block models (z-fighting), turns geared down
check("static final float INSET = 0.5F / 16.0F;" in RR and "TelescopicBoomRenderer.FOOT_CELL.clone();\n\t\tcell[2] -= INSET;" in body(RR, "private static void foot(")
      and "c[2] -= INSET;" in body(RR, "private static void sleeves("), "RIG-8 foot and inner sections half a pixel inside the model faces")
check("SLEEVE_HALF = 0.4375F" in rd("crane/TelescopicBoomMath.java") and "FOOT_CELL = {-1.0F, 0.0F, 0.5F, 0.0F}" in TBR,
      "RIG-8 the turret / loose boom cell sizes unchanged")
DRV = rd("crane/rig/CraneRigDrive.java")
check("TURN_RATIO = 1.0 / 8.0, TURN_MAX = 30.0" in DRV and "Math.min(TURN_MAX, KineticDriveMath.degPerSecond(rpm, Float.MAX_VALUE) * TURN_RATIO)" in DRV
      and "ANGLE_SPEED_MIN = 0.5" in rd("crane/rig/CraneRigServo.java"), "RIG-8 turns at 1/8 of a bearing, at most 30 deg/s")
# invariants
check(BE.count("sendData();") == 4, "sendData still 4")
check("net.minecraft.client" not in CON + LIT + BE + PRB, "common classes carry no client classes")
for rel in ("client/CraneRigDraw.java", "client/CraneRigSheaveLinks.java", "crane/CraneRopePush.java", "crane/CraneCellTest.java",
            "crane/rig/CranePartLighter.java", "crane/rig/CraneRigLightMath.java"):
    src = rd(rel)
    check(re.search(r"^(public )?(final )?(class|interface) ", src, re.M) is not None and "\n\tstatic class" not in src
          and "\n\trecord " not in src, f"top-level type, no nested data types: {rel}")

print(f"test_crane_rig_fixes: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
