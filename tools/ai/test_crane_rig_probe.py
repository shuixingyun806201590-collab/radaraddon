#!/usr/bin/env python3
"""RIG-4 (PL-013 flat crane): offline checks of the obstruction probe geometry and the servo stall - the real
CraneRigProbeMath, CraneRigServo, CraneRigDrive, CraneRigKinematics (and their pure dependencies) through javac.
RIG-4 card section 4 items 1-4; mutations must be caught; source checks of the wiring in the crane base.
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
SRC = {k: (J / k).read_text(encoding="utf-8") for k in (
    "crane/rig/CraneRigProbeMath.java",
    "crane/rig/CraneRigServo.java",
    "crane/rig/CraneRigDrive.java",
    "crane/rig/CraneRigKinematics.java",
    "crane/rig/CraneRigLayout.java",
    "crane/rig/CraneRigMath.java",
    "crane/CraneHoistMath.java",
    "crane/TelescopicBoomMath.java",
    "ordnance/KineticDriveMath.java",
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
import java.util.*;
import static com.yourname.radaraddon.crane.rig.CraneRigLayout.*;
import com.yourname.radaraddon.crane.rig.CraneRigKinematics.Pose;
public class ProbeHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static Pose pose(double x, double y, double z, double[] q) { return new Pose(new double[] {x, y, z}, q); }
    static Set<Long> cells(int[][] b) { Set<Long> s = new HashSet<>(); for (int[] c : b) s.add(pack(c[0], c[1], c[2])); return s; }
    static long cellOf(double[] p) { return pack((int) Math.round(p[0]), (int) Math.round(p[1]), (int) Math.round(p[2])); }
    static List<double[]>[] run(int[][] blocks, Pose a, Pose b) {
        List<double[]> nx = new ArrayList<>(), nw = new ArrayList<>();
        CraneRigProbeMath.samples(blocks, cells(blocks), a, b, nx, nw, new int[] {CraneRigProbeMath.PROBE_BLOCKS});
        return new List[] {nx, nw};
    }
    /** a sample in its block's local frame at pose p: offset from the nearest block centre */
    static double[] local(Pose p, double[] w) {
        double[] l = CraneRigMath.unrotate(p.q, w[0] - p.anchor[0], w[1] - p.anchor[1], w[2] - p.anchor[2]);
        return new double[] {l[0] - Math.round(l[0]), l[1] - Math.round(l[1]), l[2] - Math.round(l[2])};
    }
    public static void main(String[] x) {
        double[] I = CraneRigMath.IDENTITY;
        double e = 1e-9;
        // 1a. a 5-section boom along +x slides 0.1 out: only the front face leads, 9 samples in the cell ahead
        int[][] boom = {{0, 0, 0}, {1, 0, 0}, {2, 0, 0}, {3, 0, 0}, {4, 0, 0}};
        List<double[]>[] r = run(boom, pose(10, 5, 0, I), pose(10.1, 5, 0, I));
        boolean inAhead = r[0].size() == 9;
        for (double[] p : r[0]) inAhead &= cellOf(p) == pack(15, 5, 0);
        ok(inAhead, "1a. slide: only the front face leads, its 9 samples in the cell ahead (" + r[0].size() + ")");
        // 1b. the hook lowered 0.1: its bottom face, the cell below
        r = run(new int[][] {{0, 0, 0}}, pose(0, 10, 0, I), pose(0, 9.9, 0, I));
        boolean below = r[0].size() == 9;
        for (double[] p : r[0]) below &= cellOf(p) == pack(0, 9, 0);
        ok(below, "1b. hoist: the bottom face, samples in the cell below");
        // 1c. a level east boom luffed 1 deg down (about +z by -1): every block's underside leads
        int[][] arm = {{1, 0, 0}, {2, 0, 0}, {3, 0, 0}, {4, 0, 0}, {5, 0, 0}};
        Pose a = pose(0, 0, 0, I), b = pose(0, 0, 0, CraneRigMath.axisAngle(0, 0, 1, -1));
        r = run(arm, a, b);
        boolean down = r[0].size() == 45;
        for (double[] w : r[0]) { double[] l = local(b, w); down &= Math.abs(l[1] + 0.45) < e; }
        ok(down, "1c. luff down: the whole boom's underside leads, every sample on it (" + r[0].size() + ")");
        // 1e. the boom at 60 deg luffing down: every sample in its block's next local frame at y = -0.45, |x|,|z| <= 0.45
        Pose a6 = pose(0, 0, 0, CraneRigMath.axisAngle(0, 0, 1, 60)), b6 = pose(0, 0, 0, CraneRigMath.axisAngle(0, 0, 1, 59));
        r = run(arm, a6, b6);
        boolean sixty = r[0].size() == 45;
        for (double[] w : r[0]) { double[] l = local(b6, w); sixty &= Math.abs(l[1] + 0.45) < e && Math.abs(l[0]) <= 0.45 + e && Math.abs(l[2]) <= 0.45 + e; }
        ok(sixty, "1e. boom at 60 deg luffing down: samples on each block's underside in its own frame (" + r[0].size() + ")");
        // 1f. an off-axis block (3, 2, 0) luffed down: its travel is oblique - bottom and front faces both probed
        r = run(new int[][] {{3, 2, 0}}, a, b);
        int bottom = 0, front = 0;
        for (double[] w : r[0]) { double[] l = local(b, w); if (Math.abs(l[1] + 0.45) < e) bottom++; if (Math.abs(l[0] - 0.45) < e) front++; }
        ok(r[0].size() == 18 && bottom >= 9 && front >= 9, "1f. off-axis block: bottom and front faces sampled (" + bottom + "/" + front + ")");
        // 1d. turned 37 deg, any travel: every probed face point (inset 0.45) within 0.32 of a sample of the same pose
        Random rnd = new Random(11);
        int bad = 0;
        for (int t = 0; t < 200; t++) {
            double[] q = CraneRigMath.axisAngle(rnd.nextDouble() - 0.5, rnd.nextDouble() - 0.5, rnd.nextDouble() - 0.5, 37);
            double[] d = {rnd.nextDouble() - 0.5, rnd.nextDouble() - 0.5, rnd.nextDouble() - 0.5};
            double n = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
            Pose p0 = pose(0, 0, 0, q), p1 = pose(d[0] / n * 0.2, d[1] / n * 0.2, d[2] / n * 0.2, q);
            List<double[]> s = run(new int[][] {{0, 0, 0}}, p0, p1)[0];
            double[] c = CraneRigMath.unrotate(q, d[0] / n, d[1] / n, d[2] / n);
            int faces = 0;
            for (int k = 0; k < 3; k++) {
                if (Math.abs(c[k]) <= CraneRigProbeMath.FACE_MIN) continue;
                faces++;
                int ea = (k + 1) % 3, eb = (k + 2) % 3;
                for (int i = 0; i <= 10; i++) for (int j = 0; j <= 10; j++) {
                    double[] l = new double[3];
                    l[k] = Math.signum(c[k]) * 0.45; l[ea] = -0.45 + 0.09 * i; l[eb] = -0.45 + 0.09 * j;
                    double[] w = CraneRigKinematics.point(p1, l[0], l[1], l[2]);
                    double best = 9;
                    for (double[] sp : s) best = Math.min(best, Math.sqrt(Math.pow(sp[0] - w[0], 2) + Math.pow(sp[1] - w[1], 2) + Math.pow(sp[2] - w[2], 2)));
                    if (best > 0.3183) bad++;
                }
            }
            if (s.size() != 9 * faces || faces == 0) bad++;
        }
        ok(bad == 0, "1d. turned 37 deg, any travel: each probed face fully covered (within 0.32 of a sample) (" + bad + ")");
        ok(run(boom, pose(1, 1, 1, I), pose(1, 1, 1, I))[0].isEmpty(), "1. a part that does not move has no samples");
        // subtree: the probed row and what hangs from it, not its parent or a sibling
        Set<Integer> st = CraneRigProbeMath.subtree(new int[] {-1, 0, 1, 2, 0}, 1);
        ok(st.equals(new LinkedHashSet<>(List.of(1, 2, 3))), "1. subtree(1) = {1, 2, 3} (" + st + ")");
        // 2. servo stall
        CraneRigServo s = new CraneRigServo(new int[] {ROOT, LUFF, SLIDE, HOIST}, new int[] {0, 0, 5, 0});
        s.setTarget(2, 5);
        for (int t = 0; t < 40; t++) { if (s.peek(2) > 3.0 && !s.stalled(2)) { s.stall(2, s.value(2), 1); } s.step(); }
        double held = s.value(2);
        ok(s.stalled(2) && held <= 3.0 && held > 2.8 && !s.moving() && s.target(2) == 5, "2. stalled near 3.0 with target 5: holds, not moving, target kept (" + held + ")");
        s.setTarget(2, 1);
        for (int t = 0; t < 60; t++) s.step();
        ok(s.value(2) == 1, "2. a command back the other way still moves");
        s.setTarget(2, 5);
        for (int t = 0; t < 60; t++) s.step();
        boolean stillHeld = s.value(2) == held;
        s.clearStall(2);
        for (int t = 0; t < 60; t++) s.step();
        ok(stillHeld && s.value(2) == 5, "2. back out stops at the stall again; cleared, it goes on to 5");
        CraneRigServo a1 = new CraneRigServo(new int[] {ROOT, SLIDE}, new int[] {0, 5});
        a1.setTarget(1, 5); a1.stall(1, 2.5, 1);
        CraneRigServo b1 = new CraneRigServo(new int[] {ROOT, SLIDE}, new int[] {0, 5});
        b1.loadStall(1, a1.stallAt(1), a1.stallDir(1));
        CraneRigServo c1 = new CraneRigServo(new int[] {ROOT, SLIDE}, new int[] {0, 5});
        c1.resync(a1, false);
        ok(b1.stalled(1) && b1.stallAt(1) == 2.5 && b1.stallDir(1) == 1 && c1.stalled(1) && c1.stallAt(1) == 2.5 && c1.stallDir(1) == 1,
           "2. stall read back from save and from the server's packet");
        CraneRigServo pk = new CraneRigServo(new int[] {ROOT, SLIDE}, new int[] {0, 5});
        pk.setTarget(1, 5); pk.step();
        double v0 = pk.value(1), pv0 = pk.value(1, 0f), tg0 = pk.target(1);
        double p1 = pk.peek(1), p2 = pk.peek(1);
        ok(p1 == p2 && pk.value(1) == v0 && pk.value(1, 0f) == pv0 && pk.target(1) == tg0, "2. peek leaves value, previous value and target alone");
        pk.step();
        ok(pk.value(1) == p1, "2. the step goes where peek said");
        CraneRigServo rt = new CraneRigServo(new int[] {ROOT, SLIDE}, new int[] {0, 5});
        rt.stall(0, 10, 1);
        ok(!rt.stalled(0), "2. the slew never stalls");
        rt.stall(1, 2, 1); rt.snapTo(1, 0);
        ok(!rt.stalled(1), "2. snapTo (disassembly) clears the stall");
        CraneRigServo sv = new CraneRigServo(new int[] {ROOT, SLIDE}, new int[] {0, 5});
        sv.load(1, 2.0, 5, 2, Double.NaN, Double.NaN); sv.stall(1, 2.0, 1);
        CraneRigServo cv = new CraneRigServo(new int[] {ROOT, SLIDE}, new int[] {0, 5});
        cv.load(1, 2.1, 5, 2, Double.NaN, Double.NaN);
        cv.resync(sv, false);
        ok(cv.value(1) == 2.0 && cv.value(1, 0f) == 2.0, "2. a client already past the stall is put on it, not walked back");
        // 2b. cumulative plan: two joints each clear alone, colliding together - the second is stalled
        CraneRigProbeMath.Blocker together = (i, from, to) -> to[0] + to[1] > 1.0;
        boolean[] st2 = CraneRigProbeMath.plan(new double[] {0, 0}, new double[] {0.6, 0.6}, new int[] {1, 1}, together);
        ok(!st2[0] && st2[1], "2b. plan: joints that only collide together stall the second (" + Arrays.toString(st2) + ")");
        boolean[] st3 = CraneRigProbeMath.plan(new double[] {0, 0}, new double[] {0.6, -0.6}, new int[] {1, 1}, together);
        ok(!st3[0] && !st3[1], "2b. plan: a joint not growing this step is not probed");
        // 3. stalled under a turning drive: no lurch
        CraneRigServo d = new CraneRigServo(new int[] {ROOT, LUFF, SLIDE, HOIST}, new int[] {0, 0, 5, 0});
        boolean first = CraneRigDrive.apply(d, SLIDE, 64, 1);
        d.stall(2, 0.0, 1);
        int extra = 0; double dv = d.value(2);
        for (int t = 0; t < 100; t++) { if (CraneRigDrive.apply(d, SLIDE, 64, 1)) extra++; d.step(); if (d.value(2) != dv) extra += 100; }
        ok(first && extra == 0, "3. stalled with the drive turning: no new command, never moves (" + extra + ")");
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

MUTATIONS = [
    ("dest ignores the stall", ("crane/rig/CraneRigServo.java",
                                "if (!Double.isNaN(stallAt[i]) && (d - stallAt[i]) * stallDir[i] > 0.0) {", "if (false) {")),
    ("leading test reversed", ("crane/rig/CraneRigProbeMath.java",
                               "if (cells.contains(CraneRigLayout.pack(b[0] + n[0], b[1] + n[1], b[2] + n[2]))) {",
                               "if (!cells.contains(CraneRigLayout.pack(b[0] + n[0], b[1] + n[1], b[2] + n[2]))) {")),
    ("no probe depth", ("crane/rig/CraneRigProbeMath.java",
                        "double[] l = {b[0] + n[0] * TelescopicBoomMath.PROBE, b[1] + n[1] * TelescopicBoomMath.PROBE,\n"
                        "\t\t\t\t\t\t\tb[2] + n[2] * TelescopicBoomMath.PROBE};", "double[] l = {b[0], b[1], b[2]};")),
    ("only the face with the largest share", ("crane/rig/CraneRigProbeMath.java", "if (Math.abs(c[k]) <= FACE_MIN) {",
        "if (Math.abs(c[k]) < Math.max(Math.abs(c[0]), Math.max(Math.abs(c[1]), Math.abs(c[2])))) {")),
    ("in-face axis includes the normal", ("crane/rig/CraneRigProbeMath.java", "int ea = (k + 1) % 3, eb = (k + 2) % 3;", "int ea = k, eb = (k + 2) % 3;")),
    ("peek steps", ("crane/rig/CraneRigServo.java",
                    "\t\treturn Math.abs(d) <= s ? dest : value[i] + Math.copySign(s, d);\n\t}",
                    "\t\treturn value[i] = Math.abs(d) <= s ? dest : value[i] + Math.copySign(s, d);\n\t}")),
    ("resync drops the stall", ("crane/rig/CraneRigServo.java",
                                "\t\t\tstallAt[i] = server.stallAt[i];\n\t\t\tstallDir[i] = server.stallDir[i];\n", "")),
    ("no accumulation (each joint from the current values)", ("crane/rig/CraneRigProbeMath.java",
        "double[] to = acc.clone();\n\t\t\tto[i] = nexts[i];\n\t\t\tif (blocker.blocked(i, acc, to)) {",
        "double[] to = values.clone();\n\t\t\tto[i] = nexts[i];\n\t\t\tif (blocker.blocked(i, values, to)) {")),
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
        h = t / "com/yourname/radaraddon/crane/rig/ProbeHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(str(h))
        r = subprocess.run([javac, "-nowarn", "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-800:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.crane.rig.ProbeHarness"],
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
check("import net.minecraft" not in SRC["crane/rig/CraneRigProbeMath.java"], "CraneRigProbeMath is pure")


# ---- source checks: the wiring (card section 4) ----
def body(src, sig):
    if sig not in src:
        return ""
    return src.split(sig, 1)[1].split("\n\t}\n", 1)[0]


BE = (J / "crane/rig/CraneBaseBlockEntity.java").read_text(encoding="utf-8")
PR = (J / "crane/rig/CraneRigProbe.java").read_text(encoding="utf-8")
PL = (J / "crane/rig/CraneRigProbeLog.java").read_text(encoding="utf-8")
SP = (J / "crane/rig/CraneRigSpike.java").read_text(encoding="utf-8")
CM = (J / "crane/rig/CraneRigCommands.java").read_text(encoding="utf-8")
tk = body(BE, "public void tick()")
pb = body(BE, "private void probe(CraneRigServo s)")
check("if (!client) {\n\t\t\tdrive(s);\n\t\t\tprobe(s);\n\t\t}" in tk and tk.find("probe(s);") < tk.find("s.step();"),
      "probe after drive(), before the servos step, server only")
gd = body(BE, "static int growDir(int kind)")
check("kind == CraneRigLayout.SLIDE || kind == CraneRigLayout.HOIST ? 1 : kind == CraneRigLayout.LUFF ? -1 : 0" in gd,
      "probed: slide out, rope out, luff down only")
check("CraneRigProbeMath.plan(v, next, dirs," in pb and "CraneRigProbeMath.subtree(parents, i)" in body(BE, "private CraneRigProbe.Result probeStep("),
      "cumulative plan over the subtree of each joint")
check("s.stall(i, v[i], dirs[i]);" in pb and "setTarget" not in pb and "if (changed) {\n\t\t\tcommanded(\"probe\");" in pb and "sendData" not in pb,
      "blocked: stall in the servo, target untouched, synced through commanded()")
check("(gt + i) % STALL_RETRY_TICKS != 0L" in pb and "from[i] = at;" in pb and '"stall on its limit"' in pb and "STALL_RETRY_TICKS = 20L" in BE,
      "retry every 20 ticks by game time, from the stall value; a stall on its limit clears")
check("VS2ReflectionHelper.isShipyardClaimChunk(level" in PR and "o.equals(cp.owner())" in PR and "RAYS = 64" in PR
      and "otherShipsNear(" in PR and "WorldShipRayClip.clipWorld(level, a, b)" in PR and "ignoreShips.contains(hit.shipId())" in PR
      and "long skip = crane == null ? -1L : VsPhysics.shipId(crane);" in PR, "probe: shipyard claim chunks empty, own parts out, broadphase, 64 rays, own ship skipped, held craft only world")
check('t.putDouble("Sa", s.stallAt(i));' in BE and 't.putDouble("Sd", s.stallDir(i));' in BE and 'got.loadStall(i, num(t, "Sa"), num(t, "Sd"));' in BE,
      "stall saved and synced (Sa / Sd as doubles)")
check("CraneRigProbeLog.on() && gt - stallLogTick[i] >= CraneRigProbeLog.JOINT_TICKS" in pb and "CraneRigProbeLog.clear(" in pb
      and "CraneRigProbeLog.reset();" in SP and "s.stalled(i) ?" in CM, "stall / clear probe lines (2 s per joint), switch reset on stop, stall in /joints")
check("net.minecraft.client" not in BE + PR + PL and "SimpleChannel" not in BE + PR + PL, "no client classes, no new packet")
print(f"test_crane_rig_probe: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
