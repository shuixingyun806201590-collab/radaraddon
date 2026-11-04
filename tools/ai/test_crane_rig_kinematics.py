#!/usr/bin/env python3
"""RIG-2 (PL-013 flat crane): offline checks of the crane's forward kinematics and joint servos - the real
CraneRigKinematics / CraneRigServo (with CraneRigMath, CraneRigLayout, CraneHoistMath, TelescopicBoomMath) through javac.

Crane: the user's 11-03 crane of test_crane_rig_layout (tower, luff hinge, five telescopic sections, boom head with a hook,
the hook below it), laid out by the real CraneRigLayout, also turned onto every base facing and every hinge heading.
RIG-2 card section 4 items 1-8; mutations of both classes must be caught.
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
SRC = {
    "crane/rig/CraneRigMath.java": None,
    "crane/rig/CraneRigLayout.java": None,
    "crane/rig/CraneRigKinematics.java": None,
    "crane/rig/CraneRigServo.java": None,
    "crane/CraneHoistMath.java": None,
    "crane/TelescopicBoomMath.java": None,
}
for k in SRC:
    SRC[k] = (J / k).read_text(encoding="utf-8")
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
import com.yourname.radaraddon.crane.CraneHoistMath;
import static com.yourname.radaraddon.crane.rig.CraneRigLayout.*;
import com.yourname.radaraddon.crane.rig.CraneRigKinematics.Row;
import com.yourname.radaraddon.crane.rig.CraneRigKinematics.Pose;
public class KinHarness {
    static int fails = 0;
    static final double EPS = 1e-6;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static long P(int x, int y, int z) { return pack(x, y, z); }
    static final int D = 0, U = 1, N = 2, S = 3, W = 4, E = 5;
    // integer rotations taking up onto each facing (cells about the base at the origin)
    static int[] rot(int f, int[] p) {
        int x = p[0], y = p[1], z = p[2];
        switch (f) {
            case D: return new int[] {x, -y, -z};
            case N: return new int[] {x, z, -y};
            case S: return new int[] {x, -z, y};
            case W: return new int[] {-y, x, z};
            case E: return new int[] {y, -x, z};
            default: return new int[] {x, y, z};
        }
    }
    // a quarter turn about +y (k times): heading of the crane on an upright base
    static int[] yaw(int k, int[] p) { int[] q = p.clone(); for (int i = 0; i < k; i++) q = new int[] {q[2], q[1], -q[0]}; return q; }
    static int face(int[] v) { for (int f = 0; f < 6; f++) if (DIR[f][0] == v[0] && DIR[f][1] == v[1] && DIR[f][2] == v[2]) return f; return -1; }
    /** The user's crane (base facing up), turned by yaw k then onto base facing f; the hook hung under the head if free. */
    static Map<Long, Node> crane(int f, int k) {
        Map<Long, Node> m = new LinkedHashMap<>();
        List<int[]> cells = new ArrayList<>(); List<Node> nodes = new ArrayList<>();
        for (int y = 1; y <= 11; y++) { cells.add(new int[] {0, y, 0}); nodes.add(new Node(PLAIN, 0)); }
        cells.add(new int[] {1, 5, 0}); nodes.add(new Node(HINGE, E));
        for (int x = 2; x <= 6; x++) { cells.add(new int[] {x, 5, 0}); nodes.add(new Node(x == 6 ? TIP : SECTION, E)); }
        cells.add(new int[] {7, 5, 0}); nodes.add(new Node(HEAD_HOOK, 0));
        int[] head = null;
        for (int i = 0; i < cells.size(); i++) {
            int[] c = rot(f, yaw(k, cells.get(i)));
            Node n = nodes.get(i);
            int fac = n.kind == HINGE || n.kind == TIP || n.kind == SECTION ? face(rot(f, yaw(k, DIR[n.facing]))) : 0;
            m.put(P(c[0], c[1], c[2]), new Node(n.kind, fac));
            if (n.kind == HEAD_HOOK) head = c;
        }
        long under = P(head[0], head[1] - 1, head[2]);
        if (!m.containsKey(under)) m.put(under, new Node(PLAIN, 0));
        else m.put(P(head[0], head[1], head[2]), new Node(PLAIN, 0));   // no room for a hook: a plain head
        return m;
    }
    static Result lay(int f, int k) { return layout(crane(f, k), P(0, 0, 0), f); }
    static Row[] rows(Result r) {
        Row[] out = new Row[r.parts.size()];
        for (int i = 0; i < out.length; i++) {
            Part p = r.parts.get(i);
            int up = 1;
            if (p.kind == LUFF) {
                int[][] b = new int[p.blocks.size()][];
                for (int j = 0; j < b.length; j++) b[j] = unpack(p.blocks.get(j));
                up = CraneRigKinematics.luffUpSign(unpack(p.joint), p.axis, b);
            }
            out[i] = new Row(p.kind, p.parent, unpack(p.joint), p.cut, unpack(p.pivot), p.axis, up);
        }
        return out;
    }
    static double[] sub(double[] a, double[] b) { return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
    static double len(double[] a) { return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]); }
    static boolean near(double[] a, double[] b, double eps) { return len(sub(a, b)) < eps; }
    static boolean qnear(double[] a, double[] b) { double d = Math.abs(a[0]*b[0]+a[1]*b[1]+a[2]*b[2]+a[3]*b[3]); return d > 1 - 1e-9; }
    /** World (base-frame) centre of a block cell of row i's part. */
    static double[] blockAt(Row[] rows, Pose[] p, int i, int[] cell) {
        return CraneRigKinematics.point(p[i], cell[0] - rows[i].pivot[0], cell[1] - rows[i].pivot[1], cell[2] - rows[i].pivot[2]);
    }
    /** Every joint relation of the card (pin, tip front, sheave and plumb, root on its axis). Returns the failures. */
    static int joints(int f, Row[] rows, Pose[] p, double[] v) {
        int bad = 0;
        for (int i = 0; i < rows.length; i++) {
            Row r = rows[i];
            if (r.kind == ROOT) {
                int[] n = DIR[f];
                if (!near(p[i].anchor, new double[] {r.pivot[0], r.pivot[1], r.pivot[2]}, EPS)) bad++;
                if (!qnear(p[i].q, CraneRigMath.axisAngle(n[0], n[1], n[2], v[i]))) bad++;
                continue;
            }
            Pose pp = p[r.parent]; Row pr = rows[r.parent];
            double[] fixed = CraneRigKinematics.point(pp, r.pivot[0] - pr.pivot[0], r.pivot[1] - pr.pivot[1], r.pivot[2] - pr.pivot[2]);
            if (r.kind == LUFF && !near(fixed, p[i].anchor, EPS)) bad++;
            if (r.kind == SLIDE) {
                int[] n = DIR[r.cut];
                double[] t = CraneRigMath.rotate(pp.q, n[0] * v[i], n[1] * v[i], n[2] * v[i]);
                if (!near(new double[] {fixed[0] + t[0], fixed[1] + t[1], fixed[2] + t[2]}, p[i].anchor, EPS) || !qnear(pp.q, p[i].q)) bad++;
            }
            if (r.kind == HOIST) {
                double[] head = CraneRigKinematics.point(pp, r.joint[0] - pr.pivot[0], r.joint[1] - pr.pivot[1], r.joint[2] - pr.pivot[2]);
                double[] off = CraneRigMath.rotate(pp.q, 0, -CraneHoistMath.PIVOT_DOWN, 0);
                double[] sh = {head[0] + off[0], head[1] + off[1], head[2] + off[2]};
                double[] a = p[i].anchor;
                if (Math.abs(a[0] - sh[0]) > EPS || Math.abs(a[2] - sh[2]) > EPS) bad++;
                if (Math.abs(sh[1] - a[1] - (CraneHoistMath.HANG0 + v[i])) > EPS) bad++;
                double[] upv = CraneRigMath.rotate(p[i].q, 0, 1, 0);
                if (!near(upv, new double[] {0, 1, 0}, 1e-9)) bad++;
            }
        }
        return bad;
    }
    static int idx(Row[] rows, int kind) { for (int i = 0; i < rows.length; i++) if (rows[i].kind == kind) return i; return -1; }
    static double[] centroid(Row[] rows, Pose[] p, int i, Part part) {
        double[] s = new double[3];
        for (long b : part.blocks) { double[] w = blockAt(rows, p, i, unpack(b)); s[0] += w[0]; s[1] += w[1]; s[2] += w[2]; }
        int n = part.blocks.size();
        return new double[] {s[0] / n, s[1] / n, s[2] / n};
    }
    public static void main(String[] a) {
        Random rnd = new Random(7);
        Result r0 = lay(U, 0);
        Row[] rows = rows(r0);
        int iL = idx(rows, LUFF), iS = idx(rows, SLIDE), iH = idx(rows, HOIST);
        ok(r0.error == OK && rows.length == 4 && iL > 0 && iS > iL && iH > iS, "the user's crane: root, luff, slide, hoist");
        // 1. rest
        Pose[] rest = CraneRigKinematics.solve(U, rows, new double[4]);
        boolean r1 = true;
        for (int i = 0; i < rows.length; i++) r1 &= near(rest[i].anchor, new double[] {rows[i].pivot[0], rows[i].pivot[1], rows[i].pivot[2]}, 1e-9) && qnear(rest[i].q, CraneRigMath.IDENTITY);
        ok(r1, "1. all joints 0: every anchor = its pivot, identity");
        // 2. slew and the disassembly pose, every base facing
        int cases = 0, badBlocks = 0, badQ = 0, badInt = 0, badHook = 0, overlap = 0, hooks = 0, badGlue = 0, glueCells = 0;
        for (int f = 0; f < 6; f++) {
            Result rf = lay(f, 0);
            if (rf.error != OK) { ok(false, "2. layout on facing " + f + " error " + rf.error); continue; }
            Row[] rr = rows(rf);
            int[] n = DIR[f];
            for (int k = 0; k < 4; k++) {
                double slew = k * 90 + (rnd.nextDouble() * 88 - 44);
                Pose[] p = CraneRigKinematics.restPose(f, rr, slew);
                Pose[] raw = CraneRigKinematics.solve(f, rr, new double[] {k * 90, 0, 0, 0, 0, 0, 0, 0}, true);
                double[] rk = CraneRigMath.axisAngle(n[0], n[1], n[2], k * 90);
                int[] seed = rr[0].pivot;
                Set<List<Long>> cells = new HashSet<>();
                int count = 0;
                for (int i = 0; i < rr.length; i++) {
                    cases++;
                    if (rr[i].kind == HOIST) hooks++;
                    if (CraneRigMath.singleAxisQuarter(p[i].q) == null) badQ++;
                    if (!near(p[i].anchor, raw[i].anchor, 1e-6)) badInt++;
                    for (long b : rf.parts.get(i).blocks) {
                        int[] c = unpack(b);
                        double[] got = blockAt(rr, p, i, c);
                        double[] w = CraneRigMath.rotate(rk, c[0] - seed[0], c[1] - seed[1], c[2] - seed[2]);
                        double[] want = {seed[0] + w[0], seed[1] + w[1], seed[2] + w[2]};
                        if (!near(got, want, 1e-6)) { if (rr[i].kind == HOIST) badHook++; else badBlocks++; }
                        cells.add(List.of(Math.round(got[0]), Math.round(got[1]), Math.round(got[2])));
                        // 11-04 glue fix: a glue box over this block as built comes back over the block's rest cell
                        double[] gb = CraneRigKinematics.restBox(f, slew, new double[] {c[0], c[1], c[2], c[0] + 1, c[1] + 1, c[2] + 1});
                        double[] cell = {Math.round(got[0]), Math.round(got[1]), Math.round(got[2])};
                        glueCells++;
                        if (!near(new double[] {gb[0], gb[1], gb[2]}, cell, 1e-6)
                                || !near(new double[] {gb[3], gb[4], gb[5]}, new double[] {cell[0] + 1, cell[1] + 1, cell[2] + 1}, 1e-6)) badGlue++;
                        count++;
                    }
                }
                if (cells.size() != count) overlap++;
            }
        }
        ok(cases >= 6 * 4 * 3 && badBlocks == 0, "2. disassembly pose: every block = the original turned k quarters about the base axis (" + badBlocks + " off)");
        ok(hooks >= 8 && badHook == 0, "2. disassembly pose: the hook turned with the crane as one rigid body, every base facing (" + badHook + " off, " + hooks + " hooks)");
        ok(overlap == 0, "2. disassembly pose: no two blocks of the crane in one cell (" + overlap + " poses)");
        ok(glueCells > 100 && badGlue == 0, "2. glue put back (restBox) over the same cells as the blocks, every facing and slew (" + badGlue + " of " + glueCells + " off)");
        ok(badQ == 0, "2. disassembly pose: every part a single-axis quarter turn (" + badQ + " refused)");
        ok(badInt == 0, "2. disassembly pose: snapped slew, anchors already whole blocks before rounding (" + badInt + ")");
        // 3. luff: pin fixed, up raises the boom for every hinge heading, default limits
        int upBad = 0, pinBad = 0;
        for (int k = 0; k < 4; k++) {
            Result rk = lay(U, k);
            Row[] rr = rows(rk);
            int l = idx(rr, LUFF);
            for (double th : new double[] {-10, 5, 30, 80}) {
                double[] v = new double[rr.length]; v[l] = th;
                Pose[] p = CraneRigKinematics.solve(U, rr, v);
                pinBad += joints(U, rr, p, v);
                double y0 = centroid(rr, CraneRigKinematics.solve(U, rr, new double[rr.length]), l, rk.parts.get(l))[1];
                double y1 = centroid(rr, p, l, rk.parts.get(l))[1];
                if (Math.signum(y1 - y0) != Math.signum(th)) upBad++;
            }
        }
        ok(pinBad == 0, "3. luff: the hinge centre (parent frame) stays the luff part's pivot (" + pinBad + ")");
        ok(upBad == 0, "3. luff: a positive angle raises the boom for all four hinge headings (" + upBad + ")");
        int[] pin = {0, 0, 0};
        ok(CraneRigKinematics.luffUpSign(pin, 0, new int[][] {{0, 1, 0}, {0, 2, 0}}) == 1
           && CraneRigKinematics.luffUpSign(pin, 2, new int[][] {{0, -1, 0}, {0, -3, 0}}) == 1
           && CraneRigKinematics.luffUpSign(pin, 2, new int[][] {{3, -1, 0}}) == 1
           && CraneRigKinematics.luffUpSign(pin, 2, new int[][] {{-3, -1, 0}}) == -1
           && CraneRigKinematics.luffUpSign(pin, 0, new int[][] {{0, -2, 3}}) == -1
           && CraneRigKinematics.luffUpSign(pin, 0, new int[][] {{0, 2, -3}}) == 1,
           "3. luffUpSign: vertical arm up / down +1; below the pin but in front: (axis x arm).y decides");
        CraneRigServo sv = new CraneRigServo(new int[] {ROOT, LUFF, SLIDE, HOIST}, new int[] {0, 0, 5, 0});
        ok(sv.min(1) == -10 && sv.max(1) == 80 && sv.min(2) == 0 && sv.max(2) == 5 && sv.min(3) == 0 && sv.max(3) == 16
           && sv.wraps(0), "3. default limits: luff [-10, 80], slide [0, N], hoist [0, 16], root unlimited");
        // 4. slide: along R_parent n; at 0 the slide part sits where it was in the parent's frame
        int slBad = 0;
        for (int t = 0; t < 50; t++) {
            double[] v = {rnd.nextDouble() * 360 - 180, rnd.nextDouble() * 90 - 10, rnd.nextDouble() * 5, 0};
            slBad += joints(U, rows, CraneRigKinematics.solve(U, rows, v), v);
            double[] v0 = v.clone(); v0[iS] = 0;
            Pose[] p0 = CraneRigKinematics.solve(U, rows, v0);
            for (long b : r0.parts.get(iS).blocks) {
                int[] c = unpack(b);
                if (!near(blockAt(rows, p0, iS, c), blockAt(rows, p0, iL, c), 1e-6)) slBad++;
            }
        }
        ok(slBad == 0, "4. slide: moved by the extension along the parent's turned tip facing; continuous at 0 (" + slBad + ")");
        // 5. hoist: plumb, under the sheave by HANG0 + rope; rope 0 and no luff = the hook cell
        int hBad = 0;
        for (int t = 0; t < 50; t++) {
            double[] v = {rnd.nextDouble() * 720 - 360, rnd.nextDouble() * 90 - 10, rnd.nextDouble() * 5, rnd.nextDouble() * 32};
            hBad += joints(U, rows, CraneRigKinematics.solve(U, rows, v), v);
        }
        double[] vh = {90, 0, 0, 0};
        Pose[] ph = CraneRigKinematics.solve(U, rows, vh);
        int[] hc = rows[iH].pivot, sd = rows[0].pivot;
        ok(hBad == 0 && near(ph[iH].anchor, new double[] {sd[0] + (hc[2] - sd[2]), hc[1], sd[2] - (hc[0] - sd[0])}, 1e-9),
           "5. hoist: plumb, under the sheave by HANG0 + rope; rope 0 at 90 deg slew = the turned hook cell (" + hBad + ")");
        // 6. 200 random joint sets: every relation, deterministic; on an upright base the slew never changes a height
        int cBad = 0, hBad2 = 0; boolean same = true;
        for (int t = 0; t < 200; t++) {
            double[] v = {rnd.nextDouble() * 720 - 360, rnd.nextDouble() * 90 - 10, rnd.nextDouble() * 5, rnd.nextDouble() * 32};
            Pose[] p = CraneRigKinematics.solve(U, rows, v), q = CraneRigKinematics.solve(U, rows, v);
            cBad += joints(U, rows, p, v);
            double[] v2 = v.clone(); v2[0] = rnd.nextDouble() * 360;
            Pose[] p2 = CraneRigKinematics.solve(U, rows, v2);
            for (int i = 0; i < rows.length; i++) {
                same &= Arrays.equals(p[i].anchor, q[i].anchor) && Arrays.equals(p[i].q, q[i].q);
                for (long b : r0.parts.get(i).blocks) {
                    int[] c = unpack(b);
                    if (Math.abs(blockAt(rows, p, i, c)[1] - blockAt(rows, p2, i, c)[1]) > 1e-6) hBad2++;
                }
            }
        }
        ok(cBad == 0, "6. 200 random joint sets: pin, tip front, sheave, plumb, root (" + cBad + ")");
        ok(hBad2 == 0, "6. upright base: the slew never changes a block's height (" + hBad2 + ")");
        ok(same, "6. same input, same result");
        // 7. servos
        CraneRigServo s = new CraneRigServo(new int[] {ROOT, LUFF, SLIDE, HOIST}, new int[] {0, 0, 5, 0});
        s.setTarget(1, 10);
        boolean over = false; int ticks = 0;
        while (s.value(1) != 10 && ticks < 100) { s.step(); ticks++; if (s.value(1) > 10) over = true; }
        ok(!over && ticks == 14 && s.value(1) == 10 && !s.moving(), "7. luff 0 -> 10 at 15 deg/s: 14 ticks, exactly on, never past (" + ticks + ")");
        ok(s.setTarget(1, 100) == 80 && s.setTarget(1, -50) == -10, "7. luff target clamped to [-10, 80]");
        s.setLimits(1, -95, 120);
        ok(s.min(1) == -80 && s.max(1) == 80, "7. luff limits clamped to the hard range [-80, 80]");
        ok(s.setSpeed(1, 500) == 180 && s.setSpeed(2, 0.01) == 20.0 / 512.0 && s.setSpeed(3, 99) == 8, "7. speeds clamped (linear floor 20/512 from RIG-3)");
        CraneRigServo w = new CraneRigServo(new int[] {ROOT}, new int[] {0});
        w.setTarget(0, 720);
        double turned = 0; int wt = 0; boolean inRange = true;
        while (w.moving() && wt < 1000) { double b = w.value(0); w.step(); turned += CraneRigMath.wrap(w.value(0) - b); wt++; inRange &= w.value(0) >= -180 && w.value(0) < 180; }
        ok(Math.abs(turned - 720) < 1e-6 && wt == 320 && inRange && w.value(0) == 0.0,
           "7. unlimited root: 720 from 0 is two whole turns, value kept in [-180, 180) (turned " + turned + ", " + wt + " ticks)");
        // client starts k ticks late: same end
        int lagBad = 0;
        for (int k = 1; k <= 6; k++) {
            CraneRigServo sr = new CraneRigServo(new int[] {ROOT, LUFF, SLIDE, HOIST}, new int[] {0, 0, 5, 0});
            CraneRigServo cl = new CraneRigServo(new int[] {ROOT, LUFF, SLIDE, HOIST}, new int[] {0, 0, 5, 0});
            sr.setTarget(0, 400); sr.setTarget(1, 55); sr.setTarget(2, 4.3); sr.setTarget(3, 12.7);
            for (int t = 0; t < 2000; t++) {
                sr.step(); cl.step();
                if (t == k) cl.resync(sr, false);
            }
            for (int i = 0; i < 4; i++) if (sr.value(i) != cl.value(i)) lagBad++;
        }
        ok(lagBad == 0, "7. a client a few ticks late ends exactly where the server does (" + lagBad + ")");
        CraneRigServo sa = new CraneRigServo(new int[] {ROOT, LUFF, SLIDE}, new int[] {0, 0, 5});
        CraneRigServo cb = new CraneRigServo(new int[] {ROOT, LUFF, SLIDE}, new int[] {0, 0, 5});
        sa.load(0, -179, -179, 45, Double.NaN, Double.NaN); sa.load(1, 20, 20, 15, Double.NaN, Double.NaN); sa.load(2, 1.0, 1.0, 2, Double.NaN, Double.NaN);
        cb.load(0, 179, 179, 45, Double.NaN, Double.NaN); cb.load(1, 29, 29, 15, Double.NaN, Double.NaN); cb.load(2, 1.2, 1.2, 2, Double.NaN, Double.NaN);
        cb.resync(sa, false);
        ok(Math.abs(CraneRigMath.wrap(cb.value(0) - sa.value(0)) - (-2)) < 1e-9 && Math.abs(cb.value(0) - sa.value(0)) < 3
           && cb.value(1) == 29 && cb.value(2) == 1.2, "7. resync: inside the threshold the client keeps its value (root across +-180 on the server's turn)");
        cb.load(1, 33, 33, 15, Double.NaN, Double.NaN); cb.load(2, 1.7, 1.7, 2, Double.NaN, Double.NaN);
        cb.resync(sa, false);
        ok(cb.value(1) == 20 && cb.value(2) == 1.0, "7. resync: past max(12 deg, 0.3 s) / max(0.25, 0.3 s) the client takes the server's value");
        CraneRigServo fs = new CraneRigServo(new int[] {ROOT, LUFF}, new int[] {0, 0});
        CraneRigServo fc = new CraneRigServo(new int[] {ROOT, LUFF}, new int[] {0, 0});
        fs.load(1, 20, 60, 180, Double.NaN, Double.NaN); fc.load(1, 35, 60, 180, Double.NaN, Double.NaN);
        fc.resync(fs, false);
        boolean fastKeep = fc.value(1) == 35;
        fs.load(1, 20, 60, 45, Double.NaN, Double.NaN); fc.load(1, 35, 60, 45, Double.NaN, Double.NaN);
        fc.resync(fs, false);
        ok(fastKeep && fc.value(1) == 20, "7. threshold follows the speed: 15 deg off kept at 180 deg/s, taken at 45 deg/s");
        cb.load(1, 21, 21, 15, Double.NaN, Double.NaN);
        cb.resync(sa, true);
        ok(cb.value(1) == 20, "7. resync: the first packet is taken as it is");
        CraneRigServo ld = new CraneRigServo(new int[] {ROOT, LUFF, SLIDE, HOIST}, new int[] {0, 0, 5, 0});
        ld.load(1, 200, Double.NaN, Double.NaN, Double.NaN, Double.NaN); ld.load(2, Double.NaN, 9, 0.01, Double.NaN, Double.NaN);
        ok(ld.value(1) == 80 && ld.speed(1) == 15 && ld.value(2) == 0 && ld.target(2) == 5 && ld.speed(2) == 20.0 / 512.0 && ld.wraps(0),
           "7. saved values back in: clamped, missing ones default");
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

MUTATIONS = [
    ("glue turned about the base corner, not its centre",
     ("crane/rig/CraneRigKinematics.java", "double x = Math.round((v[k] + 0.5) * 1.0e6) / 1.0e6;", "double x = Math.round((v[k] + 0.5 - 0.5) * 1.0e6) / 1.0e6;")),
    ("glue not turned with the slew",
     ("crane/rig/CraneRigKinematics.java", "double[] q = CraneRigMath.axisAngle(n[0], n[1], n[2], snapSlew(slew));", "double[] q = CraneRigMath.IDENTITY;")),
    ("luff composed the wrong way",
     ("crane/rig/CraneRigKinematics.java", "CraneRigMath.mul(p.q, CraneRigMath.axisAngle(e[0], e[1], e[2], r.up * val))",
      "CraneRigMath.mul(CraneRigMath.axisAngle(e[0], e[1], e[2], r.up * val), p.q)")),
    ("slide along the rest direction",
     ("crane/rig/CraneRigKinematics.java", "at = add(p.anchor, CraneRigMath.rotate(p.q, r.pivot[0] - pr.pivot[0] + n[0] * val,\n"
      "\t\t\t\t\t\t\tr.pivot[1] - pr.pivot[1] + n[1] * val, r.pivot[2] - pr.pivot[2] + n[2] * val));",
      "at = add(add(p.anchor, CraneRigMath.rotate(p.q, r.pivot[0] - pr.pivot[0], r.pivot[1] - pr.pivot[1], r.pivot[2] - pr.pivot[2])),"
      " new double[] {n[0] * val, n[1] * val, n[2] * val});")),
    ("hook turned with its parent (not plumb)",
     ("crane/rig/CraneRigKinematics.java", "q = CraneRigLayout.axisOf(baseFacing) == 1 ? q0 : CraneRigMath.IDENTITY;", "q = p.q;")),
    ("luff up sign ignored", ("crane/rig/CraneRigKinematics.java", "r.up * val", "val")),
    ("luff pivot = the hinge's front cell",
     ("crane/rig/CraneRigKinematics.java", "at = add(p.anchor, CraneRigMath.rotate(p.q, r.pivot[0] - pr.pivot[0], r.pivot[1] - pr.pivot[1],\n"
      "\t\t\t\t\t\t\tr.pivot[2] - pr.pivot[2]));\n\t\t\t\t}\n\t\t\t\tcase CraneRigLayout.SLIDE",
      "at = add(p.anchor, CraneRigMath.rotate(p.q, r.pivot[0] + DIR[r.cut][0] - pr.pivot[0], r.pivot[1] + DIR[r.cut][1] - pr.pivot[1],\n"
      "\t\t\t\t\t\t\tr.pivot[2] + DIR[r.cut][2] - pr.pivot[2]));\n\t\t\t\t}\n\t\t\t\tcase CraneRigLayout.SLIDE")),
    ("hook ignores the sheave offset",
     ("crane/rig/CraneRigKinematics.java", "double[] sheave = add(head, CraneRigMath.rotate(p.q, 0.0, -CraneHoistMath.PIVOT_DOWN, 0.0));",
      "double[] sheave = add(head, new double[] {0.0, -CraneHoistMath.PIVOT_DOWN, 0.0});")),
    ("disassembly hook hung plumb under its head (not rigid)", ("crane/rig/CraneRigKinematics.java", "if (rest) {", "if (false) {")),
    ("disassembly pose not snapped", ("crane/rig/CraneRigKinematics.java", "v[0] = snapSlew(slew);", "v[0] = slew;")),
    ("servo overshoots (no exact last step)",
     ("crane/rig/CraneRigServo.java", "return Math.abs(d) <= s ? dest : value[i] + Math.copySign(s, d);",
      "return d == 0 ? dest : value[i] + Math.copySign(s, d);")),
    ("resync takes every server value",
     ("crane/rig/CraneRigServo.java", "if (first || !Double.isFinite(diff) || Math.abs(diff) > threshold(i)) {", "if (true) {")),
    ("wrap leaves the target behind", ("crane/rig/CraneRigServo.java", "\t\tprev[i] -= k;\n\t\ttarget[i] -= k;", "\t\tprev[i] -= k;")),
    ("resync threshold not scaled with the speed",
     ("crane/rig/CraneRigServo.java", "return Math.max(angular(kind[i]) ? ANGLE_RESNAP : LINEAR_RESNAP, speed[i] * RESNAP_SECONDS);",
      "return angular(kind[i]) ? ANGLE_RESNAP : LINEAR_RESNAP;")),
    ("luff limits not clamped to the hard range",
     ("crane/rig/CraneRigServo.java", "double a = clamp(Double.isFinite(lo) ? lo : h[0], h[0], h[1]);", "double a = Double.isFinite(lo) ? lo : h[0];")),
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
        h = t / "com/yourname/radaraddon/crane/rig/KinHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(str(h))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-800:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.crane.rig.KinHarness"],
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
    if old not in SRC[rel]:
        check(False, f"mutation anchor missing: {name}")
        continue
    mutated = dict(SRC)
    mutated[rel] = SRC[rel].replace(old, new, 1)
    out = run(mutated) or ""
    check("HARNESS fails=0" not in out and "compile:" not in out, f"mutation caught: {name}" + (" (compile error)" if "compile:" in out else ""))

# source checks on the two pure classes
check("import net.minecraft" not in SRC["crane/rig/CraneRigKinematics.java"] + SRC["crane/rig/CraneRigServo.java"],
      "kinematics and servo are pure (no game classes)")
check("LINEAR_RESNAP = TelescopicBoomMath.RESNAP" in SRC["crane/rig/CraneRigServo.java"] and "ANGLE_RESNAP = 12.0" in SRC["crane/rig/CraneRigServo.java"]
      and "RESNAP_SECONDS = 0.3" in SRC["crane/rig/CraneRigServo.java"],
      "re-snap thresholds: at least TK-005's 12 deg / TelescopicBoomMath.RESNAP, and 0.3 s of travel (review 4)")
print(f"test_crane_rig_kinematics: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
