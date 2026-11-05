#!/usr/bin/env python3
"""RIG-0 (PL-013 flat crane): offline checks of the crane part orientation maths.

1. The real CraneRigMath through javac: quaternion <-> matrix, rotate / unrotate, single-axis anchors of the Create
   collision angles, the |x|+|z| branch, continuity, gimbal lock, quarter-turn snapping, slerp.
2. Cross-check against Create's own production code: the angles from CraneRigMath fed to Create's
   ContraptionRotationState.asMatrix() (create.jar + three SRG-named stubs: Mth, Vec3, JOML Matrix4f) must give R^T.
   The jar comes from $CREATE_JAR or the session scratchpad; without it that part prints SKIP and counts nothing.
3. Mutations of CraneRigMath that must be caught.
4. Source checks on the entity / contraption / owners (supporting, not tests).
"""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
MATH = (J / "crane/rig/CraneRigMath.java").read_text(encoding="utf-8")
CREATE_JAR = os.environ.get("CREATE_JAR") or \
    "/tmp/claude-0/-home-user-radaraddon/a8f4663f-6863-584a-ba22-4d5e66014d68/scratchpad/createref/create.jar"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(src, sig):
    if sig not in src:
        return ""
    return src.split(sig, 1)[1].split("\n\t}\n", 1)[0]


HARNESS = r"""
package com.yourname.radaraddon.crane.rig;
import java.util.Random;
public class RigHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static double angDiff(double a, double b) { return Math.abs(CraneRigMath.wrap(a - b)); }
    static double[] randQ(Random r) {
        return CraneRigMath.normalize(new double[] {r.nextGaussian(), r.nextGaussian(), r.nextGaussian(), r.nextGaussian()});
    }
    static boolean sameRot(double[] a, double[] b, double eps) {
        return CraneRigMath.maxDiff(CraneRigMath.matrix(a), CraneRigMath.matrix(b)) < eps;
    }
    public static void main(String[] args) {
        Random r = new Random(42);
        // 1. quaternion <-> matrix, orthonormal, rotate / unrotate
        double worst = 0, worstInv = 0, worstOrtho = 0;
        for (int i = 0; i < 1000; i++) {
            double[] q = randQ(r);
            double[] m = CraneRigMath.matrix(q);
            worst = Math.max(worst, CraneRigMath.maxDiff(CraneRigMath.matrix(CraneRigMath.quaternion(m)), m));
            double[] mtm = CraneRigMath.mul3(CraneRigMath.transpose(m), m);
            worstOrtho = Math.max(worstOrtho, CraneRigMath.maxDiff(mtm, new double[] {1, 0, 0, 0, 1, 0, 0, 0, 1}));
            double[] v = {r.nextGaussian(), r.nextGaussian(), r.nextGaussian()};
            double[] w = CraneRigMath.rotate(q, v[0], v[1], v[2]);
            double[] back = CraneRigMath.unrotate(q, w[0], w[1], w[2]);
            worstInv = Math.max(worstInv, Math.abs(back[0] - v[0]) + Math.abs(back[1] - v[1]) + Math.abs(back[2] - v[2]));
        }
        ok(worst < 1e-9, "quaternion <-> matrix round trip (" + worst + ")");
        ok(worstOrtho < 1e-9, "matrix orthonormal (" + worstOrtho + ")");
        ok(worstInv < 1e-9, "unrotate(rotate(v)) = v (" + worstInv + ")");
        // axis-angle is the standard right-handed rotation
        ok(CraneRigMath.maxDiff(CraneRigMath.matrix(CraneRigMath.axisAngle(1, 0, 0, 33)), CraneRigMath.rx(33)) < 1e-12
                && CraneRigMath.maxDiff(CraneRigMath.matrix(CraneRigMath.axisAngle(0, 1, 0, 33)), CraneRigMath.ry(33)) < 1e-12
                && CraneRigMath.maxDiff(CraneRigMath.matrix(CraneRigMath.axisAngle(0, 0, 1, 33)), CraneRigMath.rz(33)) < 1e-12,
           "axisAngle = standard Rx / Ry / Rz");
        double[] yx = CraneRigMath.rotate(CraneRigMath.axisAngle(0, 1, 0, 90), 1, 0, 0);
        ok(Math.abs(yx[0]) < 1e-12 && Math.abs(yx[2] + 1) < 1e-12, "+90 deg about Y takes +X to -Z (as Create's VecHelper.rotate)");
        // 2. single-axis anchors: (θ,0,0) / (0,θ,0) / (0,0,θ), the others exactly 0
        boolean anchors = true;
        String bad = "";
        for (int axis = 0; axis < 3; axis++) {
            for (double th = -360; th <= 360; th += 7.5) {
                double[] a = CraneRigMath.createAngles(CraneRigMath.axisAngle(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0, th));
                boolean gimbal = axis == 1 && Math.abs(Math.abs(CraneRigMath.wrap(th)) - 90) < 1e-9;
                for (int k = 0; k < 3; k++) {
                    double want = k == axis ? th : 0;
                    if (angDiff(a[k], want) > 1e-7) { anchors = false; bad = "axis " + axis + " th " + th + " -> " + a[0] + "," + a[1] + "," + a[2]; }
                }
                if (gimbal && (a[0] != 0 || angDiff(a[2], 0) > 1e-7)) { anchors = false; bad = "gimbal " + th; }
            }
        }
        ok(anchors, "single-axis anchors decompose onto their own axis only " + bad);
        double[] y120 = CraneRigMath.createAngles(CraneRigMath.axisAngle(0, 1, 0, 120));
        ok(y120[0] == 0 || Math.abs(y120[0]) < 1e-9, "pure yaw 120 keeps x = z = 0 (no hasVerticalRotation) " + y120[0] + "," + y120[1] + "," + y120[2]);
        // 3. recompose: Create's composition of the angles is R^T, random and near gimbal lock
        double worstRe = 0;
        for (int i = 0; i < 2000; i++) {
            double[] q = i < 1000 ? randQ(r) : CraneRigMath.mul(CraneRigMath.axisAngle(0, 1, 0, (r.nextBoolean() ? 90 : -90) + r.nextGaussian() * 2),
                    CraneRigMath.axisAngle(r.nextGaussian(), r.nextGaussian(), r.nextGaussian(), r.nextGaussian() * 30));
            double[] a = CraneRigMath.createAngles(q);
            worstRe = Math.max(worstRe, CraneRigMath.maxDiff(CraneRigMath.createMatrix(a), CraneRigMath.transpose(CraneRigMath.matrix(q))));
        }
        ok(worstRe < 1e-9, "Rx(-x)Ry(-y)Rz(-z) of the angles = R^T (" + worstRe + ")");
        double[] exact = CraneRigMath.createAngles(CraneRigMath.axisAngle(0, 1, 0, 90));
        ok(CraneRigMath.maxDiff(CraneRigMath.createMatrix(exact), CraneRigMath.transpose(CraneRigMath.ry(90))) < 1e-12 && exact[0] == 0,
           "exact gimbal lock: x = 0, still R^T");
        double[] gq = CraneRigMath.mul(CraneRigMath.axisAngle(0, 1, 0, 90), CraneRigMath.axisAngle(1, 0, 0, 30));
        double[] ga = CraneRigMath.createAngles(gq);
        ok(ga[0] == 0 && CraneRigMath.maxDiff(CraneRigMath.createMatrix(ga), CraneRigMath.transpose(CraneRigMath.matrix(gq))) < 1e-9,
           "gimbal lock with a twist: the twist goes to z, x stays 0, still R^T (" + ga[0] + "," + ga[1] + "," + ga[2] + ")");
        // 4. continuity about an oblique axis: no branch jumps outside +-5 deg of gimbal lock
        boolean cont = true;
        double[] prev = null;
        String jump = "";
        for (int k = 0; k <= 360; k++) {
            double[] a = CraneRigMath.createAngles(CraneRigMath.axisAngle(1, 1, 0.3, k), prev);
            if (prev != null && Math.abs(Math.abs(a[1]) - 90) > 5 && Math.abs(Math.abs(prev[1]) - 90) > 5) {
                for (int c = 0; c < 3; c++) {
                    if (angDiff(a[c], prev[c]) > 10) { cont = false; jump = "k " + k + " c " + c + " " + prev[c] + " -> " + a[c]; }
                }
            }
            prev = a;
        }
        ok(cont, "angles continuous along a turn about an oblique axis (following the last tick's branch) " + jump);
        // a crane: slewed 120 deg, then the boom luffs up 0..40 deg - the angles must not jump (seated view)
        double[] hist = CraneRigMath.createAngles(CraneRigMath.axisAngle(0, 1, 0, 120));
        boolean smooth = true;
        String sj = "";
        for (double l = 0.5; l <= 40; l += 0.5) {
            double[] a = CraneRigMath.createAngles(CraneRigMath.mul(CraneRigMath.axisAngle(0, 1, 0, 120), CraneRigMath.axisAngle(1, 0, 0, l)), hist);
            if (CraneRigMath.distance(a, hist) > 3) { smooth = false; sj = "luff " + l + ": " + hist[1] + " -> " + a[1]; }
            hist = a;
        }
        ok(smooth, "slew 120 then luff up: no branch jump " + sj);
        // a pure yaw stays (0, θ, 0) even when the history is on the other branch
        double[] yawHist = CraneRigMath.createAngles(CraneRigMath.axisAngle(0, 1, 0, 100), new double[] {180, 80, 180});
        ok(Math.abs(yawHist[0]) < 1e-9 && Math.abs(yawHist[2]) < 1e-9, "pure yaw wins over history (players stay grounded)");
        // without history the branch for a tilted pose is the |x|+|z| one; with history the nearer one
        double[] tq = CraneRigMath.mul(CraneRigMath.axisAngle(0, 1, 0, 120), CraneRigMath.axisAngle(1, 0, 0, 20));
        double[] t0 = CraneRigMath.createAngles(tq);
        double[] other = {CraneRigMath.wrap(t0[0] + 180), CraneRigMath.wrap(180 - t0[1]), CraneRigMath.wrap(t0[2] + 180)};
        double[] t1 = CraneRigMath.createAngles(tq, other);
        ok(CraneRigMath.distance(t1, other) < 1e-6 && Math.abs(t0[0]) + Math.abs(t0[2]) <= Math.abs(other[0]) + Math.abs(other[2]) + 1e-9,
           "history picks the nearer branch; no history the smaller |x|+|z|");
        // 5. quarter turns
        boolean snaps = true, member = true;
        for (int i = 0; i < 2000; i++) {
            double[] base = CraneRigMath.quaternion(CraneRigMath.QUARTERS[i % 24]);
            double[] q = CraneRigMath.mul(base, CraneRigMath.axisAngle(r.nextGaussian(), r.nextGaussian(), r.nextGaussian(), r.nextDouble() * 40 - 20));
            double[] s = CraneRigMath.snapQuarter(q);
            if (!sameRot(s, base, 1e-9)) snaps = false;
            double[] t = CraneRigMath.snapQuarter(randQ(r));
            boolean in = false;
            for (double[] c : CraneRigMath.QUARTERS) in |= CraneRigMath.maxDiff(CraneRigMath.matrix(t), c) < 1e-9;
            if (!in) member = false;
        }
        ok(CraneRigMath.QUARTERS.length == 24, "24 right-angle rotations");
        ok(snaps, "a right-angle rotation turned by < 20 deg snaps back to it");
        ok(member, "snapping always gives one of the 24");
        int[] y90 = CraneRigMath.singleAxisQuarter(CraneRigMath.axisAngle(0, 1, 0, 90));
        int[] xm90 = CraneRigMath.singleAxisQuarter(CraneRigMath.axisAngle(1, 0, 0, -90));
        int[] id = CraneRigMath.singleAxisQuarter(CraneRigMath.IDENTITY);
        ok(y90 != null && y90[0] == 1 && y90[1] == 1 && xm90 != null && xm90[0] == 0 && xm90[1] == 3 && id != null && id[0] == -1,
           "single-axis quarter turns recognised (axis, quarters)");
        ok(CraneRigMath.singleAxisQuarter(CraneRigMath.mul(CraneRigMath.axisAngle(1, 0, 0, 90), CraneRigMath.axisAngle(0, 1, 0, 90))) == null
                && CraneRigMath.singleAxisQuarter(CraneRigMath.axisAngle(0, 1, 0, 45)) == null,
           "two-axis or non-right turns refused");
        // 6. slerp
        double[] qa = CraneRigMath.axisAngle(0, 1, 0, 10), qb = CraneRigMath.axisAngle(0, 1, 0, 70);
        ok(sameRot(CraneRigMath.slerp(qa, qb, 0), qa, 1e-12) && sameRot(CraneRigMath.slerp(qa, qb, 1), qb, 1e-12)
                && sameRot(CraneRigMath.slerp(qa, qb, 0.5), CraneRigMath.axisAngle(0, 1, 0, 40), 1e-12), "slerp ends and middle");
        double[] near = CraneRigMath.slerp(qa, CraneRigMath.axisAngle(0, 1, 0, 10.5), 0.5);
        double n = Math.sqrt(near[0] * near[0] + near[1] * near[1] + near[2] * near[2] + near[3] * near[3]);
        ok(Math.abs(n - 1) < 1e-12, "slerp of close poses stays unit length (" + n + ")");
        double[] flip = {-qb[0], -qb[1], -qb[2], -qb[3]};
        ok(sameRot(CraneRigMath.slerp(qa, flip, 0.5), CraneRigMath.axisAngle(0, 1, 0, 40), 1e-12), "slerp takes the short way");
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

CREATE_CHECK = r"""
import com.simibubi.create.content.contraptions.AbstractContraptionEntity.ContraptionRotationState;
import com.simibubi.create.foundation.collision.Matrix3d;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import net.minecraft.world.phys.Vec3;
import java.util.Random;
public class CreateCheck {
    static int fails = 0;
    static double dev(double[] q) {
        double[] a = CraneRigMath.createAngles(q);
        ContraptionRotationState s = new ContraptionRotationState();
        s.xRotation = (float) a[0]; s.yRotation = (float) a[1]; s.zRotation = (float) a[2];
        Matrix3d m = s.asMatrix();
        double[] rt = CraneRigMath.transpose(CraneRigMath.matrix(q));
        double w = 0;
        for (int col = 0; col < 3; col++) {
            Vec3 v = m.transform(new Vec3(col == 0 ? 1 : 0, col == 1 ? 1 : 0, col == 2 ? 1 : 0));
            w = Math.max(w, Math.abs(v.f_82479_ - rt[col]));
            w = Math.max(w, Math.abs(v.f_82480_ - rt[3 + col]));
            w = Math.max(w, Math.abs(v.f_82481_ - rt[6 + col]));
        }
        return w;
    }
    public static void main(String[] args) {
        Random r = new Random(7);
        double worst = 0;
        for (int axis = 0; axis < 3; axis++)
            for (double th = -360; th <= 360; th += 7.5)
                worst = Math.max(worst, dev(CraneRigMath.axisAngle(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0, th)));
        double anchors = worst;
        for (int i = 0; i < 1000; i++)
            worst = Math.max(worst, dev(CraneRigMath.normalize(new double[] {r.nextGaussian(), r.nextGaussian(), r.nextGaussian(), r.nextGaussian()})));
        if (anchors > 2e-6) { fails++; System.out.println("FAIL Create matrix on single-axis anchors (" + anchors + ")"); }
        if (worst > 2e-6) { fails++; System.out.println("FAIL Create matrix on random poses (" + worst + ")"); }
        ContraptionRotationState yaw = new ContraptionRotationState();
        double[] a = CraneRigMath.createAngles(CraneRigMath.axisAngle(0, 1, 0, 135));
        yaw.xRotation = (float) a[0]; yaw.yRotation = (float) a[1]; yaw.zRotation = (float) a[2];
        if (yaw.hasVerticalRotation()) { fails++; System.out.println("FAIL a pure yaw counts as vertical rotation in Create"); }
        System.out.println("CREATE worst=" + worst + " fails=" + fails);
    }
}
"""

STUBS = {
    "net/minecraft/util/Mth.java": "package net.minecraft.util;\n"
        "public class Mth { public static float m_14031_(float f) { return (float) Math.sin(f); }\n"
        " public static float m_14089_(float f) { return (float) Math.cos(f); } }\n",
    "net/minecraft/world/phys/Vec3.java": "package net.minecraft.world.phys;\n"
        "public class Vec3 { public final double f_82479_, f_82480_, f_82481_;\n"
        " public Vec3(double x, double y, double z) { f_82479_ = x; f_82480_ = y; f_82481_ = z; } }\n",
    "org/joml/Matrix4f.java": "package org.joml;\n"
        "public class Matrix4f { public Matrix4f() {} public Matrix4f setTransposed(float[] a) { return this; } }\n",
}


def tools():
    javac, java = shutil.which("javac"), shutil.which("java")
    return (javac, java) if javac and java else (None, None)


def run_harness(math_src):
    javac, java = tools()
    if not javac:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        pkg = t / "com/yourname/radaraddon/crane/rig"
        pkg.mkdir(parents=True)
        (pkg / "CraneRigMath.java").write_text(math_src, encoding="utf-8")
        (pkg / "RigHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-d", str(t / "out"), str(pkg / "CraneRigMath.java"), str(pkg / "RigHarness.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-400:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.crane.rig.RigHarness"],
                              capture_output=True, text=True, timeout=120).stdout


def run_create(math_src):
    javac, java = tools()
    if not javac or not Path(CREATE_JAR).is_file():
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for rel, src in STUBS.items():
            p = t / "src" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(src, encoding="utf-8")
            files.append(str(p))
        pkg = t / "src/com/yourname/radaraddon/crane/rig"
        pkg.mkdir(parents=True)
        (pkg / "CraneRigMath.java").write_text(math_src, encoding="utf-8")
        (t / "src/CreateCheck.java").write_text(CREATE_CHECK, encoding="utf-8")
        files += [str(pkg / "CraneRigMath.java"), str(t / "src/CreateCheck.java")]
        r = subprocess.run([javac, "-nowarn", "-cp", CREATE_JAR, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-600:]
        cp = str(t / "out") + os.pathsep + CREATE_JAR
        return subprocess.run([java, "-cp", cp, "CreateCheck"], capture_output=True, text=True, timeout=120).stdout


# ---- 1 / 2: the real maths, and against Create's own collision matrix ----
res = run_harness(MATH)
if res is None:
    print("SKIP harness: no javac/java")
else:
    for line in res.splitlines():
        if line.startswith("FAIL") or line.startswith("compile"):
            print("  harness", line)
    check("HARNESS fails=0" in res, "CraneRigMath harness passes")
cres = run_create(MATH)
if cres is None:
    print("SKIP Create cross-check: no create.jar at " + CREATE_JAR + " (set CREATE_JAR) - not counted")
else:
    for line in cres.splitlines():
        if line.startswith("FAIL") or line.startswith("compile") or line.startswith("CREATE"):
            print("  create", line)
    check(" fails=0" in cres and "CREATE worst=" in cres,
          "Create's ContraptionRotationState.asMatrix() of our angles is R^T (anchors, 1000 poses, yaw not vertical)")

# ---- 3: mutations that must be caught ----
MUTATIONS = [
    ("collision matrix from R instead of R^T", "public static double[] createAngles(double[] q, double[] prev) {\n\t\tdouble[] m = matrix(q);",
     "public static double[] createAngles(double[] q, double[] prev) {\n\t\tdouble[] m = transpose(matrix(q));"),
    ("no pure-yaw / |x|+|z| branch choice", "if (yawA != yawB) {\n\t\t\treturn yawA ? a : b;\n\t\t}",
     "if (false) {\n\t\t\treturn yawA ? a : b;\n\t\t}"),
    ("history ignored", "return distance(b, prev) < distance(a, prev) - 1.0e-9 ? b : a;", "return a;"),
    ("quaternion -> matrix sign", "1 - 2 * (y * y + z * z), 2 * (x * y - w * z), 2 * (x * z + w * y),",
     "1 - 2 * (y * y + z * z), 2 * (x * y + w * z), 2 * (x * z + w * y),"),
    ("slerp not normalised", "return normalize(new double[] {wa * a[0] + wb * e[0], wa * a[1] + wb * e[1], wa * a[2] + wb * e[2],",
     "return (new double[] {wa * a[0] + wb * e[0], wa * a[1] + wb * e[1], wa * a[2] + wb * e[2],"),
    ("snap picks the farthest", "if (score > bestScore) {", "if (score < bestScore || bestScore == Double.NEGATIVE_INFINITY) {"),
    ("gimbal lock puts the turn in x", "return new double[] {0.0, Math.toDegrees(y), wrap(Math.toDegrees(z))};",
     "return new double[] {wrap(Math.toDegrees(z)), Math.toDegrees(y), 0.0};"),
]
for name, a, b in MUTATIONS:
    check(a in MATH, "mutation site present: " + name)
    src = MATH.replace(a, b)
    h = run_harness(src)
    cx = run_create(src)
    caught = (h is not None and "HARNESS fails=0" not in h) or (cx is not None and " fails=0" not in cx)
    check(caught, "mutation caught: " + name)

# ---- 4: source checks (supporting) ----
ENT = (J / "crane/rig/CranePartEntity.java").read_text(encoding="utf-8")
CON = (J / "crane/rig/CranePartContraption.java").read_text(encoding="utf-8")
SPK = (J / "crane/rig/CraneRigSpike.java").read_text(encoding="utf-8")
CLI = (J / "client/CraneRigSpikeClient.java").read_text(encoding="utf-8")
REN = (J / "client/CranePartRenderer.java").read_text(encoding="utf-8")
MOD = (J / "RadarAddonMod.java").read_text(encoding="utf-8")
TYPES = (J / "bread/cannon/RadarAddonContraptionTypes.java").read_text(encoding="utf-8")
SETUP = (J / "client/screen/ClientSetup.java").read_text(encoding="utf-8")
check("CraneRigMath.rotate(rotation(partialTicks)" in body(ENT, "public Vec3 applyRotation(")
      and "CraneRigMath.unrotate(rotation(partialTicks)" in body(ENT, "public Vec3 reverseRotation(")
      and "double[] q = rotation(partialTicks);" in body(ENT, "public void applyLocalTransforms(")
      and "CraneRigMath.createAngles(rot, lastAngles)" in body(ENT, "public ContraptionRotationState getRotationState()"),
      "one pose source: render / applyRotation / reverseRotation interpolate it, collision uses the current one")
gr = body(ENT, "public ContraptionRotationState getRotationState()")
check("s.secondYRotation = 0.0F;" in gr and "getYawOffset" not in ENT, "no second yaw, no yaw offset")
tc = body(ENT, "protected void tickContraption()")
check(tc.strip().lstrip("{").strip().startswith("prevRot = rot.clone();") and "prevRot" not in body(ENT, "public void setPose(")
      and ENT.count("prevRot = rot.clone();") == 3 and "prevRot = rot.clone();" in body(ENT, "protected void readAdditional(")
      and "prevRot = rot.clone();" in body(ENT, "public void snapPose("),
      "prevRot: snapshot first thing in tickContraption, seeded once on load, never by setPose (RIG-2: snapPose for disassembly)")
lt = body(ENT, "public void lerpTo(")
check("level.isClientSide() && !owned" in lt and lt.count("setPos(") == 1 and "lerp" not in lt.replace("lerpTo", ""),
      "lerpTo: no vanilla position sync while an owner poses the part (RIG-2: an ownerless client part takes the tracked position)")
check("public void teleportTo(double x, double y, double z) {\n\t}" in ENT, "teleportTo does nothing")
check("positionRider(passenger);" in body(ENT, "public void setPos(") and "setPos(x, y, z);" in body(ENT, "protected void handleStallInformation(")
      and "return 0.0F;" in body(ENT, "protected float getStalledAngle()"), "riders follow on the client; a stall keeps the pose")
check("CraneRigMath.singleAxisQuarter(rot) == null" in body(ENT, "public void disassemble()") and "warnOnce" in body(ENT, "public void disassemble()"),
      "disassembly refused unless a single-axis quarter turn")
check("rotationBounds(getBlocks().keySet())" in CON and "rotationBounds(getBlocks().keySet())" in body(CON, "public void readNBT(")
      and "return RadarAddonContraptionTypes.CRANE_PART;" in CON, "bounds hold every orientation (also after loading); own ContraptionType")
# 11-04 in-game crash (Contraption.addBlock:644, "this.bounds" is null): Create's constructor leaves bounds null and its
# own search sets it before the first addBlock (javap); a part filled by us must do the same before its loop
for sig in ("public boolean fillBox(", "public boolean fillFromWorld("):
    fb = body(CON, sig)
    check(0 <= fb.find("bounds = new AABB(BlockPos.ZERO);") < fb.find("addBlock(at, captured);"),
          f"{sig.split()[-1]} bounds set before the first addBlock (11-04 crash)")
check('new ResourceLocation("radaraddon", "crane_part").toString(),' in TYPES
      and TYPES.index("CRANE_PART") > TYPES.index("ORDINANCE_TEL"), "ContraptionType appended, not reordered")
check('"crane_part",' in MOD and "setShouldReceiveVelocityUpdates(false)" in MOD.split('"crane_part",', 1)[1].split("build(", 1)[0]
      and "setCustomClientFactory" in MOD.split('"crane_part",', 1)[1].split("build(", 1)[0], "entity type registered like the wingman, no velocity packets")
check("RadarAddonMod.CRANE_PART.get()" in SETUP and "CranePartRenderer::new" in SETUP and "extends ContraptionEntityRenderer<CranePartEntity>" in REN,
      "renderer registered")
check("event.phase != TickEvent.Phase.END" in body(SPK, "public static void onLevelTick(") and "e.setPose(" in body(SPK, "public static void onLevelTick(")
      and "event.phase != TickEvent.Phase.END" in body(CLI, "public static void onClientTick(") and "e.setPose(" in body(CLI, "public static void onClientTick("),
      "owners pose parts after the entities ticked, both sides")
check("isLiveMinecraftLevel" in body(SPK, "private static int spike(") and "isLiveMinecraftLevel" in body(SPK, "public static void onLevelTick(")
      and "isLiveMinecraftLevel" in body(CLI, "public static void onClientTick(") and "isLiveMinecraftLevel" in body(ENT, "public void tick()"),
      "every entry point checks isLiveMinecraftLevel")
check("IntegerArgumentType.integer()" in SPK and "BlockPosArgument" not in SPK, "spike coordinates are plain block coordinates (no ~)")
check("REPHASE_DEG = 2.0" in CLI and "run.rephased(server, synced)" in CLI, "client re-phases only on > 2 deg against the server's pose")
check("PARTS.clear();" in body(CLI, "private static void clear(") and "LoggingOut" in CLI and "LevelEvent.Unload" in CLI
      and "PARTS.clear();" in body(SPK, "public static void onServerStopped(") and "PARTS.remove(level);" in body(SPK, "public static void onUnload("),
      "static tables cleared on unload / logout / server stop")
check("net.minecraft.client" not in ENT + CON + SPK + MATH, "common classes carry no client classes")
check("org.joml" not in MATH and "net.minecraft" not in MATH, "CraneRigMath is plain Java (the offline test runs it)")

print(f"test_crane_rig: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
