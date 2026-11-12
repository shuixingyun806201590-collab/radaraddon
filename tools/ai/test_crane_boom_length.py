#!/usr/bin/env python3
"""BOOM-LEN (user 11-12 "吊机结构好像只能支持4格伸缩方块 ... 接不到 4 节以上").

The code never capped a boom at 4 (CraneRigLayout / TelescopicBoomMath: 16). The likely cause: the rig is found by
Create's own structure search, which only crosses glue (or an attachment rule); sections added after the crane was glued
were left out - and the old tip, a plain section once another is in front of it, left the found boom with no tip at all.
The fix: a telescopic boom's sections in a row are attached to each other for Create (RadarCreateMovement.boomChain),
so the whole boom goes with the crane glued or not; the assembly message says how many sections each boom was
recognised with; a boom over 16 is refused by name instead of being cut short.
Checks: the real CraneRigLayout through javac (1..16 sections either way round: one slide part reaching N; 17+ refused
at its tip; the old 5-section crane unchanged); a model of Create's search (glue box over 4 of 7 sections: 4 without the
rule, all 7 with it, nothing past the boom's ends); mutants; source checks (the rule's registration and shape, the
message, lang).
Run: python tools/ai/test_crane_boom_length.py
"""
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources/assets/radaraddon"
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
public class BoomLenHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; if (fails < 20) System.out.println("FAIL " + m); } }
    static long P(int x, int y, int z) { return pack(x, y, z); }
    static final int UP = 1, EAST = 5, WEST = 4;
    /** A tower, a luff hinge, n sections (reversed: facing the hinge), a boom head with a hook. */
    static Map<Long, Node> crane(int n, boolean reversed) {
        Map<Long, Node> m = new LinkedHashMap<>();
        for (int y = 1; y <= 10; y++) m.put(P(0, y, 0), new Node(PLAIN, 0));
        m.put(P(1, 5, 0), new Node(HINGE, EAST));
        for (int x = 2; x < 2 + n; x++) {
            boolean tip = reversed ? x == 2 : x == 1 + n;
            m.put(P(x, 5, 0), new Node(tip ? TIP : SECTION, reversed ? WEST : EAST));
        }
        m.put(P(2 + n, 5, 0), new Node(HEAD_HOOK, EAST));
        m.put(P(2 + n, 4, 0), new Node(PLAIN, 0));
        return m;
    }
    public static void main(String[] a) {
        for (int n = 1; n <= MAX_SECTIONS; n++) for (boolean rev : new boolean[] {false, true}) {
            Result r = layout(crane(n, rev), P(0, 0, 0), UP, ROOT);
            int slides = 0; Part slide = null, luff = null;
            for (Part p : r.parts) { if (p.kind == SLIDE) { slides++; slide = p; } if (p.kind == LUFF) luff = p; }
            ok(r.error == OK && slides == 1 && slide.maxSlide == n && luff != null && luff.blocks.size() == n && slide.blocks.size() == 1,
                    "B1 " + n + " sections" + (rev ? " (reversed)" : "") + ": one slide part reaching " + n + ", the luff part carries all " + n
                    + " (error " + r.error + ", slide " + (slide == null ? -1 : slide.maxSlide) + ")");
        }
        for (int n : new int[] {17, 20, 30}) for (boolean rev : new boolean[] {false, true}) {
            Result r = layout(crane(n, rev), P(0, 0, 0), UP, ROOT);
            long tip = rev ? P(2, 5, 0) : P(1 + n, 5, 0);
            ok(r.error == BOOM_TOO_LONG && r.errorAt == tip, "B2 " + n + " sections" + (rev ? " (reversed)" : "") + ": refused at its tip, not cut short (error " + r.error + ")");
        }
        // B3 two booms on one crane, each its own length
        Map<Long, Node> m = crane(6, false);
        m.put(P(0, 11, 0), new Node(HINGE, WEST));
        for (int x = -1; x >= -9; x--) m.put(P(x, 11, 0), new Node(x == -9 ? TIP : SECTION, WEST));
        m.put(P(-10, 11, 0), new Node(PLAIN, 0));
        Result two = layout(m, P(0, 0, 0), UP, ROOT);
        List<Integer> reach = new ArrayList<>();
        for (Part p : two.parts) if (p.kind == SLIDE) reach.add(p.maxSlide);
        Collections.sort(reach);
        ok(two.error == OK && reach.equals(List.of(6, 9)), "B3 two booms, 6 and 9 sections: " + reach + " error " + two.error);
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

MUTATIONS = [
    ("16 refused", "			while (n <= MAX_SECTIONS) {\n				Node b = nodes.get(offset(e.getKey(), tip.facing, -n));",
     "			while (n < MAX_SECTIONS) {\n				Node b = nodes.get(offset(e.getKey(), tip.facing, -n));"),
    ("no length check", "		if (tooLong != Long.MIN_VALUE) {", "		if (false) {"),
    ("capped at 4", "		int n = 1;\n		while (n < MAX_SECTIONS) {\n			Node b = nodes.get(offset(tip, facing, -n));",
     "		int n = 1;\n		while (n < 4) {\n			Node b = nodes.get(offset(tip, facing, -n));"),
]


def run(layout_src):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        d = t / "com/yourname/radaraddon/crane/rig"
        d.mkdir(parents=True)
        (d / "CraneRigLayout.java").write_text(layout_src, encoding="utf-8")
        (d / "BoomLenHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-d", str(t / "out"), str(d / "CraneRigLayout.java"), str(d / "BoomLenHarness.java")], capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-1200:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.crane.rig.BoomLenHarness"], capture_output=True, text=True, timeout=120).stdout


res = run(LAYOUT)
if res is None:
    print("SKIP: no javac/java")
    sys.exit(0)
for line in res.splitlines():
    if line.startswith("FAIL") or line.startswith("compile"):
        print("  harness", line[:300])
check("HARNESS fails=0" in res, "1..16 sections laid out in full, 17+ refused, two booms each their own length")
for name, old, new in MUTATIONS:
    if LAYOUT.count(old) != 1:
        check(False, f"mutation anchor missing / not unique: {name}")
        continue
    out = run(LAYOUT.replace(old, new, 1)) or ""
    check("HARNESS fails=0" not in out and "compile:" not in out, f"mutation caught: {name}")


# M1 a model of Create's structure search: a block joins when glued to one already found, or attached towards it
def search(blocks, glued, rule):
    """blocks: {pos: (kind, facing)}; glued: set of frozenset pairs. Breadth-first from the seed (the first block)."""
    seed = next(iter(blocks))
    found, todo = {seed}, [seed]
    dirs = [(1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)]
    while todo:
        p = todo.pop()
        for d in dirs:
            q = (p[0] + d[0], p[1] + d[1], p[2] + d[2])
            if q not in blocks or q in found:
                continue
            attached = rule and blocks[p][0] == "boom" and blocks[q][0] == "boom" and blocks[p][1] == blocks[q][1] \
                and abs(d[0]) == abs(blocks[p][1][0]) and abs(d[1]) == abs(blocks[p][1][1]) and abs(d[2]) == abs(blocks[p][1][2])
            if frozenset((p, q)) in glued or attached:
                found.add(q)
                todo.append(q)
    return found


EAST = (1, 0, 0)
blocks = {(1, 5, 0): ("hinge", EAST)}
for x in range(2, 9):
    blocks[(x, 5, 0)] = ("boom", EAST)                     # 7 sections, the tip at x = 8
blocks[(9, 5, 0)] = ("head", EAST)                          # the boom head in front of the tip
blocks[(3, 6, 0)] = ("boom", (0, 1, 0))                     # a section of some other boom, upright, beside it
cells = list(blocks)
glued = {frozenset((a, b)) for a in cells for b in cells if a != b and sum(abs(a[i] - b[i]) for i in range(3)) == 1
         and a[0] <= 5 and b[0] <= 5 and a[1] == 5 and b[1] == 5}   # the glue box: the hinge and the first 4 sections only
without, with_rule = search(blocks, glued, False), search(blocks, glued, True)
check(len([p for p in without if blocks[p][0] == "boom"]) == 4, "M1 glued over 4 of 7 sections, Create's search finds only those 4 (the reported 4)")
check(all((x, 5, 0) in with_rule for x in range(2, 9)), "M1 with the boom rule all 7 sections go with the crane")
check((9, 5, 0) not in with_rule and (3, 6, 0) not in with_rule, "M1 nothing past the boom's ends: not the head in front of the tip, not a crossing boom")


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


MOV, ASM = rd("compat/create/RadarCreateMovement.java"), rd("crane/rig/CraneRigAssembler.java")
rule = MOV[MOV.index("public static boolean boomChain("):]
rule = rule[:rule.index("\n    }\n")]
check("boomChain(state, world, pos, direction) ? BlockMovementChecks.CheckResult.SUCCESS : BlockMovementChecks.CheckResult.PASS" in MOV
      and "registerAttachedCheck((state, world, pos, direction) ->\n                boomChain(" in MOV, "S1 the boom rule is a Create attachment check, registered at boot")
check("direction.getAxis() != f.getAxis()" in rule and "TelescopicBoomBlock.isBoom(next) && TelescopicBoomBlock.facingOf(next) == f" in rule,
      "S1 only along the boom's own axis, only to a same-facing section")
check("com.yourname.radaraddon.compat.create.RadarCreateMovement.boot();" in rd("RadarAddonMod.java"), "S1 RadarCreateMovement booted at setup")
check("return new Outcome(table, withBooms(done, r), List.copyOf(glueBoxes));" in ASM and 'msg("boom", p.maxSlide, p.maxSlide)' in ASM
      and 'case CraneRigLayout.BOOM_TOO_LONG -> msg("boom_too_long", at, CraneRigLayout.MAX_SECTIONS);' in ASM,
      "S2 the assembly message reports each boom's sections and reach; a too-long boom is named")
check("public static final int MAX_SECTIONS = 16;" in LAYOUT and "public static final int MAX_SECTIONS = 16;" in rd("crane/TelescopicBoomMath.java"),
      "S3 16 sections on both the rig and the block boom")
for lang in ("en_us", "zh_cn"):
    L = json.loads((RES / f"lang/{lang}.json").read_text(encoding="utf-8"))
    check(all(L.get(f"message.radaraddon.crane_base.{k}", "").count("%s") == 2 for k in ("boom", "boom_too_long")), f"S4 {lang}: the two messages, two arguments each")

print(f"{PASS}/{PASS + FAIL} passed")
sys.exit(1 if FAIL else 0)
