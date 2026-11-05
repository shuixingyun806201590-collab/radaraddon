#!/usr/bin/env python3
"""GAN-1 (PL-015 gantry crane): the trolley joint - the real CraneRigLayout / CraneRigKinematics / CraneRigServo /
CraneRigDrive / CraneRigProbeMath through javac (card section 4 items 1-6), mutations that must be caught (item 8),
source checks (items 7 and 9).
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
FILES = (
    "crane/rig/CraneRigLayout.java",
    "crane/rig/CraneRigKinematics.java",
    "crane/rig/CraneRigServo.java",
    "crane/rig/CraneRigDrive.java",
    "crane/rig/CraneRigProbeMath.java",
    "crane/rig/CraneRigMath.java",
    "crane/CraneHoistMath.java",
    "crane/TelescopicBoomMath.java",
    "ordnance/KineticDriveMath.java",
)
SRC = {k: (J / k).read_text(encoding="utf-8") for k in FILES}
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
public class TrolleyHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static long P(int x, int y, int z) { return pack(x, y, z); }
    static final int DOWN = 0, UP = 1, EAST = 5, WEST = 4;
    static boolean near(double a, double b) { return Math.abs(a - b) < 1e-9; }
    /** Base at the origin facing up; a leg x=0 y=1..4; a 9-long girder y=5 x=0..8. */
    static Map<Long, Node> gantry() {
        Map<Long, Node> m = new LinkedHashMap<>();
        for (int y = 1; y <= 4; y++) m.put(P(0, y, 0), new Node(PLAIN, 0));
        for (int x = 0; x <= 8; x++) m.put(P(x, 5, 0), new Node(PLAIN, 0));
        return m;
    }
    static Part kind(Result r, int kind) { for (Part p : r.parts) if (p.kind == kind) return p; return null; }
    static List<Part> all(Result r, int kind) { List<Part> o = new ArrayList<>(); for (Part p : r.parts) if (p.kind == kind) o.add(p); return o; }
    static CraneRigKinematics.Row row(Part p, long base) {
        int[] b = unpack(base), j = unpack(p.joint), v = unpack(p.pivot);
        return new CraneRigKinematics.Row(p.kind, p.parent, new int[] {j[0] - b[0], j[1] - b[1], j[2] - b[2]}, p.cut,
                new int[] {v[0] - b[0], v[1] - b[1], v[2] - b[2]}, p.axis, 1);
    }
    public static void main(String[] a) {
        long base = P(0, 0, 0);
        // 1. on top of the girder, x = 3, facing east
        Map<Long, Node> m = gantry();
        m.put(P(3, 6, 0), new Node(TROLLEY_BLOCK, EAST, DOWN));
        m.put(P(3, 7, 0), new Node(PLAIN, 0));
        Result r = layout(m, base, UP);
        Part t = kind(r, TROLLEY);
        ok(r.error == OK && t != null && t.parent == 0, "1. one trolley part on the girder part (error " + r.error + ")");
        ok(t != null && t.blocks.contains(P(3, 6, 0)) && t.blocks.contains(P(3, 7, 0)) && t.blocks.size() == 2
           && t.pivot == P(3, 6, 0) && t.cut == EAST && t.axis == 0, "1. the trolley block and what it carries travel; pivot the trolley block, east");
        ok(t != null && t.maxSlide == 5 && t.back == 3, "1. limits ahead 5, back 3 (" + (t == null ? "-" : t.maxSlide + "/" + t.back) + ")");
        ok(!r.parts.get(0).blocks.contains(P(3, 6, 0)) && r.parts.get(0).blocks.contains(P(3, 5, 0)), "1. the girder cell stays in the parent");
        // under the girder: symmetric
        Map<Long, Node> u = gantry();
        u.put(P(3, 4, 0), new Node(TROLLEY_BLOCK, EAST, UP));
        u.put(P(3, 3, 0), new Node(PLAIN, 0));
        Result ru = layout(u, base, UP);
        Part tu = kind(ru, TROLLEY);
        ok(ru.error == OK && tu != null && tu.maxSlide == 5 && tu.back == 2 && tu.blocks.size() == 2 && tu.blocks.contains(P(3, 3, 0)),
           "1. hanging under the girder: the same blocks, back 2 - one short of the leg under x 0 (review 1)");
        // three cells long: limits shrink to the shortest run
        Map<Long, Node> w = gantry();
        w.put(P(3, 6, 0), new Node(TROLLEY_BLOCK, EAST, DOWN));
        w.put(P(2, 6, 0), new Node(PLAIN, 0));
        w.put(P(4, 6, 0), new Node(PLAIN, 0));
        Part tw = kind(layout(w, base, UP), TROLLEY);
        ok(tw != null && tw.blocks.size() == 3 && tw.maxSlide == 4 && tw.back == 2, "1. 3 long: ahead 4, back 2 (" + (tw == null ? "-" : tw.maxSlide + "/" + tw.back) + ")");
        // beside the girder, nothing under it
        Map<Long, Node> e = gantry();
        e.put(P(3, 5, 1), new Node(TROLLEY_BLOCK, EAST, DOWN));
        Result re = layout(e, base, UP);
        ok(re.error == EMPTY_JOINT && re.errorAt == P(3, 5, 1), "1. beside the girder with no girder under it: EMPTY_JOINT at the trolley");
        // review 1: legs one cell under both girder ends, trolley under the girder - stops one short of each leg
        Map<Long, Node> lg = gantry();
        lg.put(P(8, 4, 0), new Node(PLAIN, 0));
        lg.put(P(3, 4, 0), new Node(TROLLEY_BLOCK, EAST, UP));
        Part tl = kind(layout(lg, base, UP), TROLLEY);
        ok(tl != null && tl.maxSlide == 4 && tl.back == 2, "1. legs under both ends: ahead 4, back 2, one short of the girder (" + (tl == null ? "-" : tl.maxSlide + "/" + tl.back) + ")");
        // review 7: hung under the girder against the leg (the tower holding the seed) - refused
        Map<Long, Node> tw7 = gantry();
        tw7.put(P(1, 4, 0), new Node(TROLLEY_BLOCK, EAST, UP));
        Result r7 = layout(tw7, base, UP);
        ok(r7.error == JOINT_TAKEN && r7.errorAt == P(1, 4, 0), "1. against the leg: JOINT_TAKEN at the trolley (error " + r7.error + ")");
        // review suggestion 1: the girder side belongs to another part already - JOINT_TAKEN
        Map<Long, Node> jt = gantry();
        jt.put(P(3, 6, 0), new Node(TROLLEY_BLOCK, EAST, DOWN));
        jt.put(P(4, 6, 0), new Node(TROLLEY_BLOCK, EAST, DOWN));
        Result rj = layout(jt, base, UP);
        ok(rj.error == JOINT_TAKEN && rj.errorAt == P(4, 6, 0), "1. two trolley blocks touching: the second's girder cell is not its part's - JOINT_TAKEN");
        Map<Long, Node> nest = gantry();
        nest.put(P(3, 6, 0), new Node(TROLLEY_BLOCK, EAST, DOWN));
        nest.put(P(3, 7, 0), new Node(TROLLEY_BLOCK, EAST, DOWN));
        Result rn = layout(nest, base, UP);
        ok(rn.error == OK && all(rn, TROLLEY).size() == 2 && all(rn, TROLLEY).get(1).parent == all(rn, TROLLEY).get(0).index,
           "1. a trolley riding on a trolley: nested, valid");
        // 2. head + hook under a hanging trolley; two trolleys
        Map<Long, Node> h = gantry();
        h.put(P(3, 4, 0), new Node(TROLLEY_BLOCK, EAST, UP));
        h.put(P(3, 3, 0), new Node(HEAD_HOOK, 0));
        h.put(P(3, 2, 0), new Node(PLAIN, 0));
        Result rh = layout(h, base, UP);
        Part th = kind(rh, TROLLEY), hk = kind(rh, HOIST);
        ok(rh.error == OK && th != null && hk != null && th.blocks.contains(P(3, 3, 0)) && hk.parent == th.index && hk.pivot == P(3, 2, 0),
           "2. the head rides the trolley, the hook hangs from the trolley part");
        Map<Long, Node> two = gantry();
        two.put(P(2, 6, 0), new Node(TROLLEY_BLOCK, EAST, DOWN));
        two.put(P(6, 6, 0), new Node(TROLLEY_BLOCK, WEST, DOWN));
        Result r2 = layout(two, base, UP);
        List<Part> ts = all(r2, TROLLEY);
        ok(r2.error == OK && ts.size() == 2 && ts.get(0).blocks.size() == 1 && ts.get(1).blocks.size() == 1, "2. two trolleys, two parts, neither holds the other");
        // GAN-4 review: two trolleys under one girder, each with its own boom head and hook - two hoist parts, one per trolley
        Map<Long, Node> two2 = gantry();
        two2.put(P(8, 4, 0), new Node(PLAIN, 0));
        for (int x : new int[] {3, 6}) {
            two2.put(P(x, 4, 0), new Node(TROLLEY_BLOCK, EAST, UP));
            two2.put(P(x, 3, 0), new Node(HEAD_HOOK, 0));
            two2.put(P(x, 2, 0), new Node(PLAIN, 0));
        }
        Result rt = layout(two2, base, UP);
        List<Part> tt = all(rt, TROLLEY), hh = all(rt, HOIST);
        ok(rt.error == OK && tt.size() == 2 && hh.size() == 2 && hh.get(0).parent != hh.get(1).parent
           && tt.stream().anyMatch(p -> p.index == hh.get(0).parent) && tt.stream().anyMatch(p -> p.index == hh.get(1).parent),
           "2. two trolleys under one girder, each with a hook: two hoist parts, one on each trolley (" + rt.error + ")");
        Part west = ts.get(0).cut == WEST ? ts.get(0) : ts.get(1);
        ok(west.maxSlide == 6 && west.back == 2, "2. a west-facing trolley at x 6: ahead (west) 6, back 2");
        // 3. kinematics
        CraneRigKinematics.Row[] rows = new CraneRigKinematics.Row[rh.parts.size()];
        for (int i = 0; i < rows.length; i++) rows[i] = row(rh.parts.get(i), base);
        double[] v0 = new double[rows.length], v1 = new double[rows.length];
        v1[th.index] = 2.5;
        CraneRigKinematics.Pose[] p0 = CraneRigKinematics.solve(UP, rows, v0), p1 = CraneRigKinematics.solve(UP, rows, v1);
        ok(near(p1[th.index].anchor[0] - p0[th.index].anchor[0], 2.5) && near(p1[th.index].anchor[2], p0[th.index].anchor[2])
           && near(p1[th.index].anchor[1], p0[th.index].anchor[1]), "3. trolley 2.5 east");
        ok(near(p1[hk.index].anchor[0] - p0[hk.index].anchor[0], 2.5), "3. its hook follows");
        ok(near(p0[th.index].anchor[0], 3) && near(p0[th.index].anchor[1], 4) && near(p0[th.index].anchor[2], 0), "3. value 0 = where it was assembled");
        double[] s0 = new double[rows.length], s1 = new double[rows.length];
        s0[0] = 90; s1[0] = 90; s1[th.index] = 2.5;
        CraneRigKinematics.Pose[] q0 = CraneRigKinematics.solve(UP, rows, s0), q1 = CraneRigKinematics.solve(UP, rows, s1);
        double dx = q1[th.index].anchor[0] - q0[th.index].anchor[0], dz = q1[th.index].anchor[2] - q0[th.index].anchor[2];
        ok(near(dx, 0) && near(dz, -2.5), "3. slewed 90 deg: along the turned direction (" + dx + ", " + dz + ")");
        // 4. servo
        CraneRigServo s = new CraneRigServo(new int[] {ROOT, TROLLEY}, new int[] {0, 5}, new int[] {0, 3});
        ok(s.min(1) == -3 && s.max(1) == 5, "4. limits [-back, ahead]");
        ok(s.setTarget(1, 10) == 5 && s.setTarget(1, -10) == -3, "4. targets clamped");
        ok(s.setSpeed(1, 8) == 4, "4. trolley speed at most 4");
        CraneRigServo z = new CraneRigServo(new int[] {ROOT, TROLLEY}, new int[] {0, 0}, new int[] {0, 2});
        ok(z.max(1) == 0 && z.min(1) == -2, "4. ahead 0 stays 0 (review 2)");
        int[] k4 = {ROOT, LUFF, SLIDE, HOIST};
        CraneRigServo o = new CraneRigServo(k4, new int[] {0, 0, 5, 0}), n = new CraneRigServo(k4, new int[] {0, 0, 5, 0}, new int[] {0, 0, 0, 0});
        boolean same = true;
        for (int i = 0; i < 4; i++) same &= o.min(i) == n.min(i) && o.max(i) == n.max(i) && o.speed(i) == n.speed(i);
        ok(same && o.setSpeed(2, 8) == 8, "4. old kinds: the two-argument servo unchanged, slide still up to 8");
        // 5. drive
        CraneRigServo d = new CraneRigServo(new int[] {ROOT, SLIDE, TROLLEY}, new int[] {0, 5, 5}, new int[] {0, 0, 3});
        ok(CraneRigDrive.apply(d, SLIDE, 64, 1) && d.target(1) == 5 && d.target(2) == 5 && near(d.speed(2), 2.5) && near(d.speed(1), 2.5),
           "5. the slide's source drives slide and trolley: +64 RPM out / ahead at 2.5");
        ok(!CraneRigDrive.apply(d, SLIDE, 64, 1), "5. the same speed again changes nothing");
        CraneRigDrive.apply(d, SLIDE, 256, 1);
        ok(near(d.speed(2), 4) && near(d.speed(1), 8) && near(CraneRigDrive.rate(TROLLEY, 256), 4), "5. 256 RPM: trolley 4, slide 8");
        CraneRigDrive.apply(d, SLIDE, -64, 1);
        ok(d.target(2) == -3, "5. -RPM: back to -back");
        ok(CraneRigDrive.source(TROLLEY) == SLIDE && CraneRigDrive.source(HOIST) == HOIST && CraneRigDrive.source(ROOT) == ROOT, "5. sources");
        // 6. probe direction
        ok(CraneRigProbeMath.probeDir(CraneRigProbeMath.BOTH, false, 0, 1.0, 0.9) == -1, "6. moving back: probed -1");
        ok(CraneRigProbeMath.probeDir(CraneRigProbeMath.BOTH, false, 0, 1.0, 1.1) == 1, "6. moving ahead: probed +1");
        ok(CraneRigProbeMath.probeDir(CraneRigProbeMath.BOTH, false, 0, 1.0, 1.0) == 0, "6. standing: not probed");
        ok(CraneRigProbeMath.probeDir(CraneRigProbeMath.BOTH, true, -1, 1.0, 1.0) == -1, "6. stalled, standing: re-checked the way it was stopped");
        ok(CraneRigProbeMath.probeDir(CraneRigProbeMath.BOTH, true, 1, 1.0, 0.9) == -1, "6. stalled ahead, driven back: probed -1 (review 3)");
        ok(CraneRigProbeMath.probeDir(CraneRigProbeMath.BOTH, true, 1, 1.0, 1.1) == 1, "6. stalled ahead, still driven ahead: the re-check direction");
        ok(CraneRigProbeMath.probeDir(1, true, -1, 1.0, 0.9) == 1 && CraneRigProbeMath.probeDir(-1, false, 0, 1, 2) == -1
           && CraneRigProbeMath.probeDir(0, false, 0, 1, 2) == 0, "6. other kinds: their grow direction as before");
        boolean[] st = CraneRigProbeMath.plan(new double[] {0, 1.0}, new double[] {0, 0.9}, new int[] {0, -1}, (i, from, to) -> true);
        ok(!st[0] && st[1], "6. a trolley moving back into a block stalls");
        System.out.println(fails == 0 ? "HARNESS OK" : "HARNESS FAILS " + fails);
    }
}
"""


def run(src):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for rel, text in src.items():
            p = t / "com/yourname/radaraddon" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        h = t / "com/yourname/radaraddon/crane/rig/TrolleyHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(str(h))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-800:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.crane.rig.TrolleyHarness"],
                              capture_output=True, text=True, timeout=120).stdout


res = run(SRC)
if res is None:
    print("SKIP: no javac/java")
    sys.exit(0)
for line in res.splitlines():
    if line.startswith("FAIL") or line.startswith("compile:"):
        print(line)
check("HARNESS OK" in res, "items 1-6 on the real classes")

# 8. mutations
MUTANTS = [
    ("the trolley block stays in the parent", "crane/rig/CraneRigLayout.java",
     "List<Long> child = frontComponent(nodes, partOf, owner, g, opposite(jn.side), j);",
     "List<Long> child = frontComponent(nodes, partOf, owner, j, opposite(jn.side), offset(j, opposite(jn.side), 1));"),
    ("limits from the trolley block only", "crane/rig/CraneRigLayout.java",
     "int[] lim = trolleyLimits(partOf, p.index, p.parent, p.side, p.cut, p.blocks);",
     "int[] lim = trolleyLimits(partOf, p.index, p.parent, p.side, p.cut, List.of(p.joint));"),
    ("probed ahead only", "crane/rig/CraneRigProbeMath.java",
     "int m = (int) Math.signum(next - value);", "int m = 1;"),
    ("stalled: the reverse move not probed (review 3)", "crane/rig/CraneRigProbeMath.java",
     "return m != 0 && m != stallDir ? m : stallDir;", "return stallDir;"),
    ("parent cells not counted (review 1)", "crane/rig/CraneRigLayout.java",
     "ahead = Math.min(ahead, free(partOf, parent, c, facing));", ""),
    ("parent pivot not guarded (review 7)", "crane/rig/CraneRigLayout.java",
     "if (child.contains(r.parts.get(owner).pivot)) {", "if (false) {"),
    ("trolley reach lifted to 1 (review 2)", "crane/rig/CraneRigServo.java",
     "this.reach[i] = kinds[i] == CraneRigLayout.TROLLEY ? (i < reach.length ? Math.max(0, reach[i]) : 0)",
     "this.reach[i] = kinds[i] == CraneRigLayout.TROLLEY ? (i < reach.length ? Math.max(1, reach[i]) : 1)"),
    ("trolley rate cap back to 8", "crane/rig/CraneRigDrive.java",
     "return kind == CraneRigLayout.TROLLEY ? Math.min(CraneRigServo.TROLLEY_MAX, r) : r;", "return r;"),
    ("source does not put the trolley on the slide", "crane/rig/CraneRigDrive.java",
     "return kind == CraneRigLayout.TROLLEY ? CraneRigLayout.SLIDE : kind;", "return kind;"),
    ("trolley rigid in the kinematics", "crane/rig/CraneRigKinematics.java",
     "case CraneRigLayout.SLIDE, CraneRigLayout.TROLLEY -> {", "case CraneRigLayout.SLIDE -> {"),
    ("trolley limits [0, reach]", "crane/rig/CraneRigServo.java",
     "case CraneRigLayout.TROLLEY -> new double[] {-back[i], reach[i]};", "case CraneRigLayout.TROLLEY -> new double[] {0.0, reach[i]};"),
]
for name, f, old, new in MUTANTS:
    if old not in SRC[f]:
        check(False, "8. mutant site missing: " + name)
        continue
    m = dict(SRC)
    m[f] = SRC[f].replace(old, new)
    out = run(m)
    check(out is not None and "HARNESS" in out and "HARNESS OK" not in out, "8. mutant caught: " + name)


# 7 / 9. source checks
def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


part = rd("crane/rig/CraneRigPart.java")
asm = rd("crane/rig/CraneRigAssembler.java")
be = rd("crane/rig/CraneBaseBlockEntity.java")
blk = rd("crane/rig/CraneTrolleyBlock.java")
mod = rd("RadarAddonMod.java")
check('t.putInt("Back", back);' in part and 't.getInt("Back")' in part and "this(id, parent, kind, jointRel, cut, pivotRel, axis, maxSlide, up, 0);" in part,
      "7. Back saved (appended key) and read; a row without it reads 0 (getInt default); old constructor = back 0")
check("CraneTrolleyBlock.isTrolley(st)" in asm and "CraneRigLayout.TROLLEY_BLOCK" in asm and "part.maxSlide, upSign(part), part.back)" in asm,
      "9. classify knows the trolley; its back limit reaches the part table")
check("return new CraneRigServo(kinds, reach, back);" in be and "CraneRigProbeMath.probeDir(growDir(s.kind(i)), s.stalled(i), s.stallDir(i), v[i], next[i])" in be
      and "if (!s.stalled(i) || dir != s.stallDir(i)) {" in be, "9. base: servo with back limits, probe direction from probeDir, a reverse move of a stalled joint probed")
check("kind == CraneRigLayout.SLIDE || kind == CraneRigLayout.HOIST ? 1 : kind == CraneRigLayout.LUFF ? -1 : 0" in be
      and "KIND.length - 1" in rd("crane/rig/CraneRigCommands.java") and '"trolley"' in rd("crane/rig/CraneRigCommands.java"),
      "9. old grow directions kept; /joints names the trolley (review 8)")
check(be.count("sendData();") == 4, "9. RIG-2 sync: sendData(); still 4 times")
check("public class CraneTrolleyBlock extends Block implements IWrenchable" in blk and "EntityBlock" not in blk
      and "BlockStateProperties.VERTICAL_DIRECTION" in blk and "BlockStateProperties.HORIZONTAL_FACING" in blk,
      "9. trolley block: top-level, no block entity, facing + girder side")
ids = re.findall(r'BLOCKS\.register\(\s*"([a-z0-9_]+)"', mod)
base_mod = subprocess.run(["git", "-C", str(ROOT), "show", "f023c49a7:src/main/java/com/yourname/radaraddon/RadarAddonMod.java"],
                          capture_output=True, text=True)
old_ids = re.findall(r'BLOCKS\.register\(\s*"([a-z0-9_]+)"', base_mod.stdout) if base_mod.returncode == 0 else []
check("crane_trolley" in ids and "crane_trolley" not in old_ids and set(old_ids) <= set(ids), "9. crane_trolley is a new ID; no existing ID changed")
check('ITEMS.register(\n      "crane_trolley"' in mod and "RadarAddonMod.CRANE_TROLLEY_ITEM" in rd("RadarAddonCreativeTabs.java"), "9. item + creative tab")
need = ["assets/radaraddon/blockstates/crane_trolley.json", "assets/radaraddon/models/block/crane_trolley.json",
        "assets/radaraddon/models/item/crane_trolley.json", "data/radaraddon/loot_tables/blocks/crane_trolley.json",
        "data/radaraddon/recipes/crane_trolley.json"]
check(all((RES / n).exists() for n in need), "9. block state, models, loot table, recipe")
bs = (RES / need[0]).read_text(encoding="utf-8")
check(all(f"facing={f},vertical_direction={v}" in bs for f in ("north", "east", "south", "west") for v in ("up", "down")), "9. all 8 block states")
for lang in ("en_us", "zh_cn"):
    lt = (RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8")
    check('"block.radaraddon.crane_trolley"' in lt and '"radaraddon.crane_trolley.tooltip"' in lt, f"9. {lang}: name and tooltip")
changed = "".join(rd(f) for f in ("crane/rig/CraneTrolleyBlock.java", "crane/rig/CraneRigLayout.java", "crane/rig/CraneRigDrive.java",
                                  "crane/rig/CraneRigServo.java", "crane/rig/CraneRigProbeMath.java"))
check("SimpleChannel" not in changed and "registerMessage" not in changed and "Trolley" not in (RES / "mixins.radaraddon.json").read_text(encoding="utf-8"),
      "9. no channel, packet or mixin")
print(f"test_crane_trolley: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
