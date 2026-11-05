#!/usr/bin/env python3
"""GAN-2 (PL-015 gantry crane): gantry base + heavy rail - the real CraneRigLayout / CraneRigKinematics / CraneRigServo /
CraneRigDrive / CraneRigProbeMath / CraneBaseFaceMath through javac (card section 4 items 1-6), mutations that must be
caught (item 7), source checks (item 8).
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
RES = ROOT / "src/main/resources"
BASELINE = "3d073df48"
FILES = (
    "crane/rig/CraneRigLayout.java",
    "crane/rig/CraneRigKinematics.java",
    "crane/rig/CraneRigServo.java",
    "crane/rig/CraneRigDrive.java",
    "crane/rig/CraneRigProbeMath.java",
    "crane/rig/CraneBaseFaceMath.java",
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
public class GantryHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static long P(int x, int y, int z) { return pack(x, y, z); }
    static final int DOWN = 0, UP = 1, NORTH = 2, SOUTH = 3, WEST = 4, EAST = 5;
    static boolean near(double a, double b) { return Math.abs(a - b) < 1e-9; }
    /** Gantry base at the origin facing east; near leg x 1 z 0, far leg x 1 z 8, girder y 5 along z, trolley under it. */
    static Map<Long, Node> gantry(boolean wideFoot) {
        Map<Long, Node> m = new LinkedHashMap<>();
        for (int y = 0; y <= 4; y++) { m.put(P(1, y, 0), new Node(PLAIN, 0)); m.put(P(1, y, 8), new Node(PLAIN, 0)); }
        for (int z = 0; z <= 8; z++) m.put(P(1, 5, z), new Node(PLAIN, 0));
        m.put(P(1, 4, 4), new Node(TROLLEY_BLOCK, SOUTH, UP));
        m.put(P(1, 3, 4), new Node(HEAD_HOOK, 0));
        m.put(P(1, 2, 4), new Node(PLAIN, 0));
        if (wideFoot) m.put(P(2, 0, 0), new Node(PLAIN, 0));
        return m;
    }
    static Part kind(Result r, int kind) { for (Part p : r.parts) if (p.kind == kind) return p; return null; }
    static CraneRigKinematics.Row[] rows(Result r, long base) {
        CraneRigKinematics.Row[] out = new CraneRigKinematics.Row[r.parts.size()];
        int[] b = unpack(base);
        for (int i = 0; i < out.length; i++) {
            Part p = r.parts.get(i);
            int[] j = unpack(p.joint), v = unpack(p.pivot);
            out[i] = new CraneRigKinematics.Row(p.kind, p.parent, new int[] {j[0] - b[0], j[1] - b[1], j[2] - b[2]}, p.cut,
                    new int[] {v[0] - b[0], v[1] - b[1], v[2] - b[2]}, p.axis, 1);
        }
        return out;
    }
    static String sig(Result r) {
        StringBuilder sb = new StringBuilder("e" + r.error);
        for (Part p : r.parts) sb.append("|").append(p.kind).append(",").append(p.parent).append(",").append(p.pivot).append(",")
                .append(p.cut).append(",").append(p.axis).append(",").append(p.maxSlide).append(",").append(p.back).append(",").append(p.blocks);
        return sb.toString();
    }
    public static void main(String[] a) {
        long base = P(0, 0, 0);
        // 1. layout
        Result r = layout(gantry(false), base, EAST, TRAVEL);
        Part root = r.parts.get(0), tr = kind(r, TROLLEY), hk = kind(r, HOIST);
        ok(r.error == OK && root.kind == TRAVEL && root.pivot == P(1, 0, 0) && root.maxSlide == MAX_TRAVEL && root.back == 1,
           "1. root TRAVEL, pivot the seed, reach 128, near foot 1 (" + sig(r) + ")");
        ok(tr != null && tr.parent == 0 && hk != null && hk.parent == tr.index, "1. trolley and hook as GAN-1");
        ok(layout(gantry(true), base, EAST, TRAVEL).parts.get(0).back == 2, "1. a foot two long along the rail: F = 2");
        Result old3 = layout(gantry(false), base, EAST), old4 = layout(gantry(false), base, EAST, ROOT);
        ok(sig(old3).equals(sig(old4)) && old3.parts.get(0).kind == ROOT && old3.parts.get(0).back == 0, "1. the 3-argument layout is the crane base's (ROOT, no foot)");
        // 2. kinematics
        CraneRigKinematics.Row[] rw = rows(r, base);
        double[] v0 = new double[rw.length], v1 = new double[rw.length];
        v1[0] = 7.5;
        CraneRigKinematics.Pose[] p0 = CraneRigKinematics.solve(EAST, rw, v0), p1 = CraneRigKinematics.solve(EAST, rw, v1);
        boolean moved = true, upright = true;
        for (int i = 0; i < rw.length; i++) {
            moved &= near(p1[i].anchor[0] - p0[i].anchor[0], 7.5) && near(p1[i].anchor[1], p0[i].anchor[1]) && near(p1[i].anchor[2], p0[i].anchor[2]);
            upright &= near(p1[i].q[0], 1) && near(p1[i].q[1], 0) && near(p1[i].q[2], 0) && near(p1[i].q[3], 0);
        }
        ok(moved && upright, "2. travel 7.5: every part 7.5 east, none turned");
        CraneRigKinematics.Pose[] rest = CraneRigKinematics.restPose(EAST, rw, 67.0);
        boolean home = true;
        for (int i = 0; i < rw.length; i++) home &= near(rest[i].anchor[0], p0[i].anchor[0]) && near(rest[i].anchor[2], p0[i].anchor[2]);
        ok(home, "2. disassembly pose: back where it was assembled, whatever the travel");
        double[] gb = CraneRigKinematics.restBox(EAST, 0.0, new double[] {1, 0, 0, 2, 6, 9});
        ok(near(gb[0], 1) && near(gb[3], 2) && near(gb[2], 0) && near(gb[5], 9), "2. glue box with slew 0 not turned");
        // 3. servo
        CraneRigServo s = new CraneRigServo(new int[] {TRAVEL}, new int[] {MAX_TRAVEL}, new int[] {1});
        ok(s.min(0) == 0 && s.max(0) == 128 && s.setSpeed(0, 8) == 2 && !s.wraps(0), "3. limits [0, 128], at most 2 blocks/s, no wrap");
        s.stall(0, 3.0, 1);
        ok(s.stalled(0), "3. the travel can stall");
        CraneRigServo sr = new CraneRigServo(new int[] {ROOT}, new int[] {0});
        sr.stall(0, 3.0, 1);
        ok(sr.wraps(0) && !sr.stalled(0), "3. a crane base's root still wraps and never stalls");
        // 4. drive
        CraneRigServo d = new CraneRigServo(new int[] {TRAVEL, HOIST}, new int[] {MAX_TRAVEL, 0}, new int[] {1, 0});
        ok(CraneRigDrive.source(TRAVEL) == ROOT && CraneRigDrive.apply(d, ROOT, 64, 1) && d.target(0) == 128 && near(d.speed(0), 2)
           && near(CraneRigDrive.rate(TRAVEL, 64), 2), "4. +64 RPM, axis +: forward to 128 at 2 blocks/s");
        ok(!CraneRigDrive.apply(d, ROOT, 64, 1), "4. the same speed again changes nothing");
        CraneRigDrive.apply(d, ROOT, 64, -1);
        ok(d.target(0) == 0, "4. axis -: the same RPM goes back toward the base");
        CraneRigServo sl = new CraneRigServo(new int[] {ROOT}, new int[] {0});
        CraneRigDrive.apply(sl, ROOT, 16, 1);
        ok(near(sl.target(0), CraneRigDrive.TURN_AHEAD) && near(sl.speed(0), 12), "4. a crane base's slew as before (carried on 3600, 12 deg/s at 16 RPM)");
        // 5. rail
        ok(CraneRigProbeMath.railAllows(1, 9.0, 10, 1) && !CraneRigProbeMath.railAllows(1, 9.01, 10, 1), "5. 10 rails, foot 1: 9 yes, 9.01 no");
        ok(!CraneRigProbeMath.railAllows(1, 0.05, 0, 1) && CraneRigProbeMath.railAllows(1, 7.0, 10, 3) && !CraneRigProbeMath.railAllows(1, 7.5, 10, 3), "5. no rail: no step; foot 3: 7");
        ok(CraneRigProbeMath.railAllows(-1, 50.0, 0, 1) && CraneRigProbeMath.railAllows(0, 50.0, 0, 1), "5. back toward the base (or standing): never checked (review 6)");
        // 6. faces
        int[][] want = {{NORTH, SOUTH, WEST, EAST}, {EAST, WEST, NORTH, SOUTH}, {SOUTH, NORTH, EAST, WEST}, {WEST, EAST, SOUTH, NORTH}};
        boolean faces = true;
        for (int[] w : want) {
            faces &= CraneBaseFaceMath.gantryFace(ROOT, w[0]) == w[1] && CraneBaseFaceMath.gantryFace(SLIDE, w[0]) == w[2]
                    && CraneBaseFaceMath.gantryFace(HOIST, w[0]) == w[3] && CraneBaseFaceMath.gantryFace(LUFF, w[0]) == -1;
        }
        ok(faces, "6. back / left / right as seen behind the base looking along the rail; no luff face");
        ok(CraneBaseFaceMath.face(ROOT, NORTH) == DOWN && CraneBaseFaceMath.face(LUFF, NORTH) == SOUTH && CraneBaseFaceMath.face(SLIDE, NORTH) == EAST
           && CraneBaseFaceMath.face(HOIST, NORTH) == WEST, "6. the crane base's faces unchanged");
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
        h = t / "com/yourname/radaraddon/crane/rig/GantryHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(str(h))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-800:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.crane.rig.GantryHarness"],
                              capture_output=True, text=True, timeout=120).stdout


res = run(SRC)
if res is None:
    print("SKIP: no javac/java")
    sys.exit(0)
for line in res.splitlines():
    if line.startswith("FAIL") or line.startswith("compile:"):
        print(line)
check("HARNESS OK" in res, "items 1-6 on the real classes")

MUTANTS = [
    ("travel root not moved", "crane/rig/CraneRigKinematics.java", "double t = r.kind == CraneRigLayout.TRAVEL ? val : 0.0;", "double t = 0.0;"),
    ("disassembly still snaps the travel as a slew", "crane/rig/CraneRigKinematics.java",
     "\t\t\tif (rows[0].kind == CraneRigLayout.TRAVEL) {\n\t\t\t\t// GAN-2", "\t\t\tif (false) {\n\t\t\t\t// GAN-2"),
    ("travel not capped at 2", "crane/rig/CraneRigDrive.java", "r = Math.min(CraneRigServo.TRAVEL_MAX, r);", "r = r + 0.0;"),
    ("travel direction not signed by the facing", "crane/rig/CraneRigDrive.java",
     "target = dir * (axisSign < 0 ? -1 : 1) > 0 ? s.max(i) : s.min(i);", "target = dir > 0 ? s.max(i) : s.min(i);"),
    ("rail rule without the foot", "crane/rig/CraneRigProbeMath.java", "return dir <= 0 || next <= rails - foot + 1.0e-9;", "return dir <= 0 || next <= rails + 1.0e-9;"),
    ("rail checked going back too", "crane/rig/CraneRigProbeMath.java", "return dir <= 0 || next <= rails - foot + 1.0e-9;", "return next <= rails - foot + 1.0e-9;"),
    ("left and right swapped", "crane/rig/CraneBaseFaceMath.java", "return opposite(clockwise(travel));", "return clockwise(travel);"),
    ("foot always 1", "crane/rig/CraneRigLayout.java", "return Math.max(1, n);", "return 1;"),
    ("travel source not the root's", "crane/rig/CraneRigDrive.java", "return CraneRigLayout.ROOT; // GAN-2", "return kind; // GAN-2"),
]
for name, f, old, new in MUTANTS:
    if SRC[f].count(old) != 1:
        check(False, "7. mutant site missing: " + name)
        continue
    m = dict(SRC)
    m[f] = SRC[f].replace(old, new)
    out = run(m)
    check(out is not None and "HARNESS" in out and "HARNESS OK" not in out, "7. mutant caught: " + name)


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


def git_show(path):
    r = subprocess.run(["git", "-C", str(ROOT), "show", f"{BASELINE}:{path}"], capture_output=True, text=True)
    return r.stdout if r.returncode == 0 else None


be = rd("crane/rig/CraneBaseBlockEntity.java")
asm = rd("crane/rig/CraneRigAssembler.java")
gb = rd("crane/rig/CraneGantryBaseBlock.java")
rail = rd("crane/rig/CraneRailBlock.java")
mod = rd("RadarAddonMod.java")
old_base = git_show("src/main/java/com/yourname/radaraddon/crane/rig/CraneBaseBlock.java")
check(old_base is None or old_base == rd("crane/rig/CraneBaseBlock.java"), "8. CraneBaseBlock unchanged")
fac = be.split("public Direction facing() {", 1)[1].split("\n\t}\n", 1)[0]
check("if (gantry()) {\n\t\t\treturn front();" in fac and "return Direction.UP;" in fac and "instanceof CraneGantryBaseBlock" in be,
      "8. facing(): a gantry base's front, else up")
check("if (!table.isEmpty() && table.get(0).kind == CraneRigLayout.TRAVEL) {\n\t\t\t// GAN-2" in asm and "slew = 0.0;" in asm
      and "CraneRigLayout.layout(nodes, base.asLong(), facing.get3DDataValue(), rootKind)" in asm and "instanceof CraneGantryBaseBlock" in asm,
      "8. assembly with the travel root; disassembly back where it was assembled (slew 0, glue not turned)")
check("under.relative(t, n + 1), t.getAxis())" in be and "BlockPos under = worldPosition.below();" in be and "st.getValue(AXIS) == axis" in rail,
      "8. rails counted one below the base along the front, same axis")
pst = be.split("private CraneRigProbe.Result probeStep(", 1)[1].split("\n\t}\n", 1)[0]
check("CraneRigProbeMath.railAllows(dir, next, railRun(parts.get(i).back), parts.get(i).back)" in pst and "dir > 0" in pst
      and pst.find("railAllows") < pst.find("CraneRigProbe.probe("), "8. the rail check inside probeStep, before the world probe (review 1: the stall re-check goes through it)")
check("&& !(next instanceof com.yourname.radaraddon.crane.rig.CraneGantryBaseBlock)" in rd("crane/CraneDriveBlock.java"),
      "8. a drive block never puts its shaft into a gantry base (review 3)")
check("d != front && level.getSignal(pos.relative(d), d) > 0" in gb and "boolean powered = powered(level, pos, state.getValue(HORIZONTAL_FACING));" in gb
      and "hasNeighborSignal" not in gb, "8. redstone from every face but the front (review 2: the gantry's foot is there)")
check("be != null && be.assembled()" in gb and "public InteractionResult onWrenched(" in gb, "8. no wrench turn while assembled (review 4)")
check("PushReaction.BLOCK" in rail, "8. the rail cannot be moved by Create (glue over it fails the assembly)")
check("kind == CraneRigLayout.ROOT && gantry() && facing().getAxisDirection() == Direction.AxisDirection.NEGATIVE" in be and "rpm = -rpm;" in be,
      "8. a drive block's turret channel positive = forward on a gantry, whichever way it faces (review suggestion 2)")
check("!level.isLoaded(pivot) || !level.isLoaded(pivot.relative(facing, travel))" in asm, "8. a part out along the rail in an unloaded chunk refuses the putting back (review 8)")
check("gantry() ? CraneBaseFaces.gantryFace(source, front) : CraneBaseFaces.face(source, front)" in be
      and "be.driveFace(k)" in rd("client/CraneBaseRenderer.java"), "8. drive and renderer use the gantry table")
check("face == state.getValue(HORIZONTAL_FACING).getOpposite()" in gb and "state.getValue(HORIZONTAL_FACING).getAxis()" in gb
      and "RadarAddonMod.CRANE_GANTRY_BASE_BE.get()" in gb and "IBE<CraneBaseBlockEntity>" in gb,
      "8. gantry base: shaft only at the back, axis along the rail, its own BE type of the same class")
ids = re.findall(r'(?:BLOCKS|ITEMS|BLOCK_ENTITIES)\.register\(\s*"([a-z0-9_]+)"', mod)
old_mod = git_show("src/main/java/com/yourname/radaraddon/RadarAddonMod.java") or ""
old_ids = re.findall(r'(?:BLOCKS|ITEMS|BLOCK_ENTITIES)\.register\(\s*"([a-z0-9_]+)"', old_mod)
new = sorted(set(ids) - set(old_ids))
# subset, not equality: a later integration line adds IDs of its own (code review 1: backpack_radio)
check(set(old_ids) <= set(ids) and {"crane_gantry_base", "crane_rail"} <= set(new) and ids.count("crane_gantry_base") == 3 and ids.count("crane_rail") == 2,
      "8. new IDs: crane_gantry_base (block, item, BE type), crane_rail (block, item); no existing ID changed (" + str(new) + ")")
check("RadarAddonMod.CRANE_GANTRY_BASE_BE.get(),\n                com.yourname.radaraddon.client.CraneBaseRenderer::new" in rd("client/screen/ClientSetup.java"),
      "8. the gantry base's half shafts drawn")
need = ["assets/radaraddon/blockstates/crane_gantry_base.json", "assets/radaraddon/blockstates/crane_rail.json",
        "assets/radaraddon/models/block/crane_gantry_base.json", "assets/radaraddon/models/block/crane_gantry_base_powered.json",
        "assets/radaraddon/models/block/crane_rail.json", "assets/radaraddon/models/item/crane_gantry_base.json",
        "assets/radaraddon/models/item/crane_rail.json", "data/radaraddon/loot_tables/blocks/crane_gantry_base.json",
        "data/radaraddon/loot_tables/blocks/crane_rail.json", "data/radaraddon/recipes/crane_gantry_base.json",
        "data/radaraddon/recipes/crane_rail.json"]
check(all((RES / n).exists() for n in need), "8. block states, models, item models, loot tables, recipes")
bs = json.loads((RES / need[0]).read_text(encoding="utf-8"))["variants"]
check(all(f"facing={f},powered={p}" in bs for f in ("north", "east", "south", "west") for p in ("true", "false"))
      and set(json.loads((RES / need[1]).read_text(encoding="utf-8"))["variants"]) == {"axis=x", "axis=z"}, "8. all block states")
for lang in ("en_us", "zh_cn"):
    lt = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    keys = ["block.radaraddon.crane_gantry_base", "radaraddon.crane_gantry_base.tooltip", "block.radaraddon.crane_rail",
            "radaraddon.crane_rail.tooltip"] + [f"message.radaraddon.crane_gantry_base.{k}" for k in ("assembled", "no_structure", "assembled_root_only")]
    check(all(k in lt for k in keys), f"8. {lang}: names, tooltips, gantry messages")
check(be.count("sendData();") == 4, "8. RIG-2 sync: sendData(); still 4 times")
changed = gb + rail + rd("crane/rig/CraneRigLayout.java") + rd("crane/rig/CraneRigDrive.java")
check("SimpleChannel" not in changed and "registerMessage" not in changed and "Gantry" not in (RES / "mixins.radaraddon.json").read_text(encoding="utf-8"),
      "8. no channel, packet or mixin")
print(f"test_crane_gantry: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
