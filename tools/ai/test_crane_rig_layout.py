#!/usr/bin/env python3
"""RIG-1 (PL-013 flat crane): offline checks of the crane partition (the real CraneRigLayout through javac).

Built crane (the user's 11-03 screenshot): base at the origin facing up, a wooden tower on it, a luff hinge on the tower
side facing east, five telescopic sections with the tip at the far end facing east, a boom head with a hook in front of
the tip, the crane hook below the head, a sheave on the tower top. Cases: one glue box (all blocks in one search),
reversed boom, a strut that touches both tower and boom, empty joint, no hook, too many parts, input order, packing.
Mutations of CraneRigLayout must be caught.
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
LAYOUT = (J / "crane/rig/CraneRigLayout.java").read_text(encoding="utf-8")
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
public class LayoutHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static long P(int x, int y, int z) { return pack(x, y, z); }
    static final int UP = 1, EAST = 5, WEST = 4, DOWN = 0;
    /** The user's crane; reversed = boom sections face west (tip against the hinge). */
    static Map<Long, Node> crane(boolean reversed, boolean hook, boolean strut) {
        Map<Long, Node> m = new LinkedHashMap<>();
        for (int y = 1; y <= 10; y++) m.put(P(0, y, 0), new Node(PLAIN, 0));
        m.put(P(0, 11, 0), new Node(PLAIN, 0));                       // sheave on the tower top
        m.put(P(1, 5, 0), new Node(HINGE, EAST));
        for (int x = 2; x <= 6; x++) {
            boolean tip = reversed ? x == 2 : x == 6;
            m.put(P(x, 5, 0), new Node(tip ? TIP : SECTION, reversed ? WEST : EAST));
        }
        m.put(P(7, 5, 0), new Node(hook ? HEAD_HOOK : PLAIN, EAST));
        if (hook) m.put(P(7, 4, 0), new Node(PLAIN, 0));               // crane hook
        if (strut) { m.put(P(1, 4, 0), new Node(PLAIN, 0)); m.put(P(2, 4, 0), new Node(PLAIN, 0)); }
        return m;
    }
    static Part kind(Result r, int kind) { for (Part p : r.parts) if (p.kind == kind) return p; return null; }
    static String sig(Result r) {
        StringBuilder sb = new StringBuilder("e" + r.error);
        for (Part p : r.parts) sb.append("|").append(p.index).append(",").append(p.parent).append(",").append(p.kind).append(",")
                .append(p.joint).append(",").append(p.cut).append(",").append(p.pivot).append(",").append(p.axis).append(",")
                .append(p.maxSlide).append(",").append(p.blocks);
        return sb.toString();
    }
    public static void main(String[] a) {
        long base = P(0, 0, 0);
        // packing = Minecraft BlockPos.asLong
        ok(pack(1, 2, 3) == ((1L & 0x3FFFFFFL) << 38 | (2L & 0xFFFL) | (3L & 0x3FFFFFFL) << 12), "pack like BlockPos.asLong");
        int[] u = unpack(pack(-30000000, -64, 29999999));
        ok(u[0] == -30000000 && u[1] == -64 && u[2] == 29999999, "unpack round trip (shipyard-size, negative y)");
        ok(offset(P(5, 5, 5), EAST, 2) == P(7, 5, 5) && offset(P(5, 5, 5), DOWN, 1) == P(5, 4, 5), "offset along a facing");
        // 1. the user's crane, one glue box
        Result r = layout(crane(false, true, false), base, UP);
        ok(r.error == OK && r.parts.size() == 4, "4 parts (" + sig(r) + ")");
        Part root = r.parts.get(0), luff = kind(r, LUFF), slide = kind(r, SLIDE), hoist = kind(r, HOIST);
        ok(root.kind == ROOT && root.parent == -1 && root.pivot == P(0, 1, 0) && root.axis == 1, "base part: pivot = cell above the base, y axis");
        ok(luff != null && luff.parent == 0 && luff.joint == P(1, 5, 0) && luff.pivot == P(1, 5, 0) && luff.axis == 2,
           "luff part on the hinge, pivot = the hinge itself (its pin, as the old art), axis across the boom (z for an east hinge)");
        ok(slide != null && slide.parent == luff.index && slide.joint == P(6, 5, 0) && slide.pivot == P(7, 5, 0) && slide.cut == EAST
           && slide.maxSlide == 5, "slide part in front of the tip, travels east, 5 sections");
        ok(hoist != null && hoist.parent == slide.index && hoist.joint == P(7, 5, 0) && hoist.pivot == P(7, 4, 0) && hoist.cut == DOWN,
           "hook part under the boom head, hangs from the slide part");
        ok(root.blocks.contains(P(1, 5, 0)) && root.blocks.contains(P(0, 11, 0)) && root.blocks.size() == 12,
           "base part keeps tower, hinge and sheave (" + root.blocks.size() + ")");
        ok(luff.blocks.size() == 5 && luff.blocks.contains(P(2, 5, 0)) && luff.blocks.contains(P(6, 5, 0)), "luff part = the 5 sections");
        ok(slide.blocks.equals(List.of(P(7, 5, 0))) && hoist.blocks.equals(List.of(P(7, 4, 0))), "slide part = head, hook part = hook");
        ok(r.turned.isEmpty(), "a forward boom is not turned");
        // 2. reversed boom: turned round, same layout
        Map<Long, Node> rev = crane(true, true, false);
        Result rr = layout(rev, base, UP);
        ok(rr.turned.size() == 5 && rr.turned.get(P(6, 5, 0))[1] == 1 && rr.turned.get(P(2, 5, 0))[1] == 0
           && rr.turned.get(P(4, 5, 0))[0] == EAST, "reversed boom: all 5 turned east, far end is the new tip");
        ok(sig(rr).equals(sig(r)), "reversed boom lays out exactly like the forward one");
        // 3. a strut touching tower and boom: the boom stays in the child
        Result rs = layout(crane(false, true, true), base, UP);
        Part sl = kind(rs, LUFF);
        ok(rs.error == OK && sl != null && sl.blocks.contains(P(2, 4, 0)) && !sl.blocks.contains(P(1, 4, 0))
           && rs.parts.get(0).blocks.contains(P(1, 4, 0)) && sl.blocks.containsAll(List.of(P(2, 5, 0), P(6, 5, 0))),
           "strut: what is in front of the hinge goes with the boom, behind it stays with the tower");
        // 4. errors and smaller cranes
        Map<Long, Node> empty = crane(false, true, false);
        for (int x = 2; x <= 7; x++) empty.remove(P(x, 5, 0));
        empty.remove(P(7, 4, 0));
        Result re = layout(empty, base, UP);
        ok(re.error == EMPTY_JOINT && re.errorAt == P(1, 5, 0), "hinge with nothing in front -> EMPTY_JOINT at the hinge");
        // two hinges feeding one boom: the nearer one takes it, the other one's front cell is taken
        Map<Long, Node> two = crane(false, true, false);
        two.put(P(1, 4, 0), new Node(HINGE, EAST));
        two.put(P(2, 4, 0), new Node(PLAIN, 0));
        Result rt = layout(two, base, UP);
        ok(rt.error == JOINT_TAKEN && rt.errorAt == P(1, 5, 0), "second hinge onto a boom already taken -> JOINT_TAKEN (" + rt.error + ")");
        // known limit, recorded: a platform in front of the hinge plane touching tower ledge and boom goes with the boom
        Map<Long, Node> plat = crane(false, true, false);
        plat.put(P(1, 7, 0), new Node(PLAIN, 0));
        plat.put(P(2, 7, 0), new Node(PLAIN, 0));
        plat.put(P(2, 6, 0), new Node(PLAIN, 0));
        Result rp = layout(plat, base, UP);
        ok(rp.error == OK && kind(rp, LUFF).blocks.containsAll(List.of(P(2, 6, 0), P(2, 7, 0))) && rp.parts.get(0).blocks.contains(P(1, 7, 0)),
           "known limit: platform blocks in front of the hinge plane go with the boom, the ledge stays");
        Result rn = layout(crane(false, false, false), base, UP);
        ok(rn.error == OK && rn.parts.size() == 3 && kind(rn, HOIST) == null, "no hook -> 3 parts");
        Map<Long, Node> chain = new LinkedHashMap<>();
        chain.put(P(0, 1, 0), new Node(PLAIN, 0));
        for (int i = 0; i < 9; i++) { chain.put(P(1 + 2 * i, 1, 0), new Node(HINGE, EAST)); chain.put(P(2 + 2 * i, 1, 0), new Node(PLAIN, 0)); }
        ok(layout(chain, base, UP).error == TOO_MANY_PARTS, "nine hinges in a row -> TOO_MANY_PARTS");
        ok(layout(new LinkedHashMap<>(), base, UP).error == NO_STRUCTURE, "nothing on the base -> NO_STRUCTURE");
        // 5. order independence
        boolean same = true;
        Random rnd = new Random(3);
        for (int k = 0; k < 10; k++) {
            List<Map.Entry<Long, Node>> es = new ArrayList<>(crane(true, true, true).entrySet());
            Collections.shuffle(es, rnd);
            Map<Long, Node> m = new LinkedHashMap<>();
            for (Map.Entry<Long, Node> e : es) m.put(e.getKey(), e.getValue());
            if (!sig(layout(m, base, UP)).equals(sig(layout(crane(true, true, true), base, UP)))) same = false;
        }
        ok(same, "same result whatever the input order");
        // two booms at the same distance (hinges east and west of the tower): ties broken by position, any input order
        Map<Long, Node> twin = crane(false, true, false);
        twin.put(P(-1, 5, 0), new Node(HINGE, WEST));
        for (int x = -2; x >= -4; x--) twin.put(P(x, 5, 0), new Node(PLAIN, 0));
        String want = sig(layout(twin, base, UP));
        boolean tie = layout(twin, base, UP).parts.size() == 5;
        for (int k = 0; k < 20; k++) {
            List<Map.Entry<Long, Node>> es = new ArrayList<>(twin.entrySet());
            Collections.shuffle(es, rnd);
            Map<Long, Node> m = new LinkedHashMap<>();
            for (Map.Entry<Long, Node> e : es) m.put(e.getKey(), new Node(e.getValue().kind, e.getValue().facing));
            if (!sig(layout(m, base, UP)).equals(want)) tie = false;
        }
        ok(tie, "two booms at the same distance: same parts, same order, whatever the input order");
        // parents always come before children
        boolean order = true;
        for (Part p : r.parts) if (p.parent >= p.index) order = false;
        ok(order, "parents listed before children");
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

MUTATIONS = [
    ("no half-space rule", "if ((p[0] - j[0]) * d[0] + (p[1] - j[1]) * d[1] + (p[2] - j[2]) * d[2] <= 0) {",
     "if ((p[0] - j[0]) * d[0] + (p[1] - j[1]) * d[1] + (p[2] - j[2]) * d[2] < -1000000) {"),
    ("joints far to near", "int c = Integer.compare(dist.getOrDefault(a, Integer.MAX_VALUE), dist.getOrDefault(b, Integer.MAX_VALUE));",
     "int c = Integer.compare(dist.getOrDefault(b, Integer.MAX_VALUE), dist.getOrDefault(a, Integer.MAX_VALUE));"),
    ("reversed boom not turned", "if (front != base && (fn == null || fn.kind != HINGE)) {", "if (true) {"),
    ("slide limit counted the wrong way", "Node b = nodes.get(offset(tip, facing, -n));", "Node b = nodes.get(offset(tip, facing, n));"),
    ("children hung on the base part", "int owner = partOf.get(j);", "int owner = 0;"),
    ("luff axis along the boom", "return facing <= 1 ? 0 : axisOf(facing) == 2 ? 0 : 2;", "return axisOf(facing);"),
    ("unpack y unsigned", "(int) (p << 52 >> 52)", "(int) (p & 0xFFFL)"),
    ("no tie-break by position", "return c != 0 ? c : Long.compare(a, b);", "return c;"),
    ("luff pivot = front cell", "Part part = new Part(idx, owner, kind, j, cut, kind == LUFF ? j : start, axis, slide);",
     "Part part = new Part(idx, owner, kind, j, cut, start, axis, slide);"),
    ("taken joint reported as empty", "r.error = nodes.containsKey(start) ? JOINT_TAKEN : EMPTY_JOINT;", "r.error = EMPTY_JOINT;"),
]


def run(src):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        pkg = t / "com/yourname/radaraddon/crane/rig"
        pkg.mkdir(parents=True)
        (pkg / "CraneRigLayout.java").write_text(src, encoding="utf-8")
        (pkg / "LayoutHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-d", str(t / "out"), str(pkg / "CraneRigLayout.java"), str(pkg / "LayoutHarness.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-500:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.crane.rig.LayoutHarness"],
                              capture_output=True, text=True, timeout=120).stdout


res = run(LAYOUT)
if res is None:
    print("SKIP: no javac/java")
else:
    for line in res.splitlines():
        if line.startswith("FAIL") or line.startswith("compile"):
            print("  harness", line)
    check("HARNESS fails=0" in res, "CraneRigLayout harness passes")
    for name, a, b in MUTATIONS:
        check(a in LAYOUT, "mutation site present: " + name)
        out = run(LAYOUT.replace(a, b))
        check(out is not None and "HARNESS fails=0" not in out, "mutation caught: " + name)
check("net.minecraft" not in LAYOUT and "simibubi" not in LAYOUT, "CraneRigLayout is plain Java (the offline test runs it)")

print(f"test_crane_rig_layout: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
