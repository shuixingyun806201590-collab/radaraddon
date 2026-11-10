#!/usr/bin/env python3
"""RIG-S1 (user 11-06, a flat crane on a VS ship on the dedicated server: "伸缩臂伸出去就会这样" - boom head and hook adrift
above the boom, "伸缩臂来回抽搐", "钢索无法攀爬", single player fine). Evidence (server + client latest.log): base in the
shipyard (ship 2359), slide part pivot at chunk-local z 15 so any extension puts its entity in the next chunk, past the
hull - a chunk VS never sends the client (no ship blocks). After rejoining the client claimed rows 0 and 1 only.
Root cause: a part entity in a chunk this side has not loaded does not tick, so (1) its previous pose froze where it
left the loaded chunks and every frame was drawn between that and the base's current pose, (2) it never claimed its row,
so the base never posed it and the climbable rope (hook part) did not exist on the client.
Checks: the owner keeps the previous pose when the part did not tick; the base binds unclaimed rows itself (server by
UUID, client near the expected pose); evidence lines; nothing else changed (sync calls, old anchors); plus a numeric model
of the frame-to-frame jump with and without the fix.
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


part = (J / "crane/rig/CranePartEntity.java").read_text(encoding="utf-8")
be = (J / "crane/rig/CraneBaseBlockEntity.java").read_text(encoding="utf-8")

# 1. the owner keeps the previous pose when the part did not tick (setPose itself untouched: RIG-2's test_crane_rig
#    still holds - prevRot is the tick's snapshot, never written by setPose; beforePose is the one sanctioned exception)
bp = part.split("public void beforePose() {", 1)[1].split("\n\t}\n", 1)[0]
check("if (!tickedSincePose) {" in bp and "System.arraycopy(rot, 0, prevRot, 0, prevRot.length);" in bp
      and "xo = xOld = getX();" in bp and "yo = yOld = getY();" in bp and "zo = zOld = getZ();" in bp,
      "1. beforePose: a part that did not tick takes the snapshot (previous rotation and position = the last pose)")
check(bp.rstrip().endswith("tickedSincePose = false;"), "1. beforePose clears the flag")
sp = part.split("public void setPose(Vec3 anchor, double[] q) {", 1)[1].split("\n\t}\n", 1)[0]
check("prevRot" not in sp and "tickedSincePose" not in sp, "1. setPose unchanged (no previous-pose write: RIG-2)")
tc = part.split("protected void tickContraption() {", 1)[1].split("\n\t}\n", 1)[0]
check(tc.strip().startswith("prevRot = rot.clone();\n\t\ttickedSincePose = true;"),
      "1. tickContraption: snapshot first (RIG-2), then the flag")
check("private boolean tickedSincePose = true;" in part, "1. a new entity counts as ticked (its first pose is not double-booked)")
check("public void snapPose(Vec3 anchor, double[] q) {\n\t\tsetPose(anchor, q);\n\t\tprevRot = rot.clone();" in part,
      "1. snapPose still writes the previous pose after setPose (RIG-2 review 2)")
loop = be.split("rebind(pose);", 1)[1]
bpm = re.search(r"^\s*e\.beforePose\(\);\s*$", loop, re.M)
spm = re.search(r"^\s*e\.setPose\(", loop, re.M)
check(bpm is not None and spm is not None and bpm.start() < spm.start(), "1. the base calls beforePose right before setPose")

# 2. the base binds rows whose part never claimed itself
tick = be.split("CraneRigKinematics.Pose[] pose = CraneRigKinematics.solve(facing().get3DDataValue(), rows, s.values());", 1)[1]
check(re.match(r"\s*rebind\(pose\);", tick) is not None and tick.find("rebind(pose);") < tick.find("e.setPose("),
      "2. rebind runs after the kinematics and before the parts are posed")
rb = be.split("private void rebind(CraneRigKinematics.Pose[] pose) {", 1)[1].split("\n\t}\n", 1)[0]
check("level.getGameTime() % REBIND_TICKS != 0L" in rb and "static final int REBIND_TICKS = 10;" in be,
      "2. throttled (every 10 ticks)")
check("have != null && have.isAlive()" in rb and "continue;" in rb, "2. a bound live part is left alone")
check("sl.getEntity(id) instanceof CranePartEntity e && e.isAlive()" in rb, "2. server: by UUID")
check("level.getEntitiesOfClass(CranePartEntity.class, box," in rb and "id.equals(c.getUUID())" in rb
      and "worldPosition.getX() + a[0]" in rb and ".inflate(REBIND_REACH)" in rb, "2. client: the UUID near where the pose puts it")
check("bound.put(id, new WeakReference<>(found));" in rb, "2. found: bound like a claim")
check("bound by the base" in rb and "not ticked or sent to players" in rb and "unloadedLogged |= 1L << i;" in rb,
      "2. evidence lines: bound by the base / server part in a chunk not loaded (once per row)")
check("unloadedLogged = 0L;" in be.split("private void setTable(", 1)[1].split("\n\t}\n", 1)[0], "2. once per assembly")
check("posed while not ticking" in bp and "notTickingLogged = true;" in bp, "1. evidence line: posed while not ticking (once per entity)")
check("level.isLoaded(BlockPos.containing(have" in rb and "getChunk" not in rb and "addRegionTicket" not in rb,
      "2. reads only: no chunk is loaded (TK-013 / probe rule)")

# 5. extras drawn by the root part (a part past the hull is never rendered by vanilla: its section is never built)
RR = (J / "client/CraneRigRenderer.java").read_text(encoding="utf-8")
rd = RR.split("public static void render(CranePartEntity part, float pt, PoseStack ms, MultiBufferSource buffers) {", 1)[1]
rd = rd.split("\n\t}\n", 1)[0]
check(re.search(r"if \(base\.rowOf\(part\.getUUID\(\)\) != 0\) \{\s*return;", rd) is not None,
      "5. render: only the root part draws (the others return)")
check("CranePartEntity p = base.boundPart(r);" in rd and re.search(r"^\s*extras\(base, p, origin, pt, ms, buffers\);", rd, re.M),
      "5. render: the root draws every bound part's extras, relative to its own origin")
ex = RR.split("private static void extras(", 1)[1].split("\n\t}\n", 1)[0]
check("UnaryOperator<Vec3> map = l -> part.renderPoint(l, pt).subtract(origin);" in ex and "foot(part, row," in ex
      and "sleeves(part, row, child, (float) base.jointValue(c, pt)," in ex and "rope(part, row, parts.get(row.parent), base.boundPart(row.parent)," in ex
      and "sheaveCables(base, part, i, level, pt, m, nm, origin, buffers);" in ex and "slingRopes(level, base.getBlockPos(), mine, eye," in ex,
      "5. extras: the same foot / inner sections / hoist rope / sheave cables / slings, positions relative to the drawer's origin")
cb = RR.split("public static AABB cullBox(CranePartEntity part) {", 1)[1].split("\n\t}\n", 1)[0]
check("if (i == 0) {" in cb and "box = box.minmax(b);" in cb and "cullBox(p)" in cb and "for (int r = 1; r < parts.size(); r++)" in cb,
      "5. cullBox: the root's box holds every part's box (drawn whenever any part is on screen)")
check(RR.count("CraneRigDraw.panels(") == 2 and RR.count("CraneRigDraw.chords(") == 2, "5. no extra draw calls (RIG-8 counts)")

# 3. nothing else changed
check(be.count("sendData();") == 4, "3. sendData() still 4 calls (RIG-2 sync)")
check("public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {" in part
      and "if (level != null && level.isClientSide() && !owned) {" in part, "3. lerpTo rule unchanged")

# 4. numeric model: a part moving 0.4 block per tick, not ticking from tick 5 on. Drawn = prev + pt * (now - prev):
# the span swept between partial tick 0 and 1 of one tick is |now - prev| - with a frozen prev it grows every tick
# (the head drawn anywhere between where it left the loaded chunks and where it is: adrift, twitching).
def spans(fixed):
    x = prev = 0.0
    ticked = True
    out = []
    for t in range(1, 40):
        if t < 5:
            prev = x
            ticked = True
        if fixed and not ticked:
            prev = x
        ticked = False
        x = 0.4 * t
        out.append(abs(x - prev))
    return out


old, new = max(spans(False)), max(spans(True))
check(old > 5.0 and new <= 0.4 + 1e-9,
      f"4. model: without the fix one tick sweeps {old:.1f} blocks (frozen previous pose); with it {new:.2f}, the part's own step")

# 6. round 3 (user 11-06 "服务器里面会出现部分会有神秘的黑色阴影"): the client has no chunk past the hull, light there
#    reads 0. (a) the part's light volume - grown by Create's 2 cells - lies only on loaded columns (Flywheel samples
#    it mirror-repeated outside, so a volume with dead cells stripes the part); (b) ropes and inner sections drawn by the
#    root take the base's light where there is no chunk.
LH = r"""
package com.yourname.radaraddon.crane.rig;

import java.util.*;

public final class ShipLightHarness {
	static int fails;
	static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }

	static void prop(int[] b, int edge, Set<Long> on, int[] fb, String tag) {
		java.util.function.BiPredicate<Integer, Integer> ld = (x, z) -> on.contains(((long) x << 32) ^ (z & 0xffffffffL));
		int[] r = CraneRigLightMath.clampToLoaded(b, edge, ld, fb);
		ok(r[3] > r[0] && r[4] > r[1] && r[5] > r[2], tag + " non-empty " + Arrays.toString(r));
		long vb = (long) (b[3] - b[0]) * (b[4] - b[1]) * (b[5] - b[2]), vr = (long) (r[3] - r[0]) * (r[4] - r[1]) * (r[5] - r[2]);
		ok(vr <= vb, tag + " no bigger than the box");
		boolean all = true, any = false;
		for (int cx = Math.floorDiv(b[0] - edge, 16); cx <= Math.floorDiv(b[3] + edge - 1, 16); cx++)
			for (int cz = Math.floorDiv(b[2] - edge, 16); cz <= Math.floorDiv(b[5] + edge - 1, 16); cz++) {
				boolean l = ld.test(cx, cz);
				all &= l;
				any |= l;
			}
		if (all) { ok(Arrays.equals(r, b), tag + " all loaded: box unchanged"); return; }
		if (!any) {
			ok(r[1] == fb[1] && r[4] == fb[1] + 1 && r[3] - r[0] == 1 && r[5] - r[2] == 1, tag + " none loaded: one cell at the base");
			ok(Math.floorDiv(r[0] - edge, 16) == Math.floorDiv(fb[0], 16) && Math.floorDiv(r[3] + edge - 1, 16) == Math.floorDiv(fb[0], 16)
					&& Math.floorDiv(r[2] - edge, 16) == Math.floorDiv(fb[2], 16) && Math.floorDiv(r[5] + edge - 1, 16) == Math.floorDiv(fb[2], 16),
					tag + " none loaded: the cell grown stays in the base's column " + Arrays.toString(r));
			return;
		}
		ok(r[1] == b[1] && r[4] == b[4], tag + " heights kept");
		for (int cx = Math.floorDiv(r[0] - edge, 16); cx <= Math.floorDiv(r[3] + edge - 1, 16); cx++)
			for (int cz = Math.floorDiv(r[2] - edge, 16); cz <= Math.floorDiv(r[5] + edge - 1, 16); cz++)
				ok(ld.test(cx, cz), tag + " grown volume on an unloaded column " + cx + "," + cz + " " + Arrays.toString(r));
		ok(r[0] - edge < b[3] + edge && r[3] + edge > b[0] - edge && r[2] - edge < b[5] + edge && r[5] + edge > b[2] - edge,
				tag + " grown volume still meets the part's grown box");
	}

	public static void main(String[] a) {
		// the server case: slide part pivot at chunk-local z 15 of column 768127, boom out along +z past the hull
		Set<Long> ship = new HashSet<>();
		for (int cx = -1390978; cx <= -1390975; cx++) for (int cz = 768124; cz <= 768127; cz++) ship.add(((long) cx << 32) ^ (cz & 0xffffffffL));
		int[] fb = {-22255623, 99, 12290041};
		int[] boom = {-22255626, 96, 12290040, -22255619, 102, 12290066};
		int[] r = CraneRigLightMath.clampToLoaded(boom, 2, (x, z) -> ship.contains(((long) x << 32) ^ (z & 0xffffffffL)), fb);
		ok(r[5] + 2 <= 768128 * 16 && r[5] > r[2], "ship: the boom's volume stops 2 short of the hull's last column " + Arrays.toString(r));
		ok(r[0] == boom[0] && r[3] == boom[3], "ship: across the boom unchanged");
		prop(boom, 2, ship, fb, "ship boom");
		prop(new int[] {-22255626, 96, 12290050, -22255619, 102, 12290066}, 2, ship, fb, "ship head (pivot 2 past the hull)");
		prop(new int[] {-22255626, 96, 12290060, -22255619, 102, 12290080}, 2, ship, fb, "ship head (all past the hull)");
		prop(new int[] {-22255626, 96, 12290040, -22255619, 102, 12290047}, 2, ship, fb, "inside the hull, edge out");
		prop(new int[] {-22255626, 96, 12290040, -22255619, 102, 12290045}, 2, ship, fb, "inside the hull");
		prop(new int[] {-22255626, 96, 12290060, -22255619, 102, 12290080}, 2, ship, new int[] {-22255632, 99, 12290047}, "fallback at a column corner");
		// random: boxes and loaded maps around the origin and in negative coordinates
		Random rnd = new Random(7);
		for (int t = 0; t < 4000; t++) {
			Set<Long> on = new HashSet<>();
			int ox = rnd.nextBoolean() ? 0 : -50, oz = rnd.nextBoolean() ? 0 : -50;
			for (int cx = ox - 4; cx <= ox + 4; cx++) for (int cz = oz - 4; cz <= oz + 4; cz++)
				if (rnd.nextInt(10) < 6) on.add(((long) cx << 32) ^ (cz & 0xffffffffL));
			int x0 = ox * 16 + rnd.nextInt(80) - 40, z0 = oz * 16 + rnd.nextInt(80) - 40, y0 = rnd.nextInt(40);
			int[] b = {x0, y0, z0, x0 + 1 + rnd.nextInt(40), y0 + 1 + rnd.nextInt(20), z0 + 1 + rnd.nextInt(40)};
			int[] f = {ox * 16 + rnd.nextInt(64) - 32, 64, oz * 16 + rnd.nextInt(64) - 32};
			prop(b, 2, on, f, "random " + t);
			if (fails > 20) break;
		}
		System.out.println("HARNESS fails=" + fails);
	}
}
"""
LIGHT_SRC = {k: (J / k).read_text(encoding="utf-8") for k in ("crane/rig/CraneRigLightMath.java", "crane/rig/CraneRigMath.java")}
LIGHT_MUTANTS = [
    ("no room for Create's grow(2)", ("int gx0 = b[0] - edge, gz0 = b[2] - edge, gx1 = b[3] + edge, gz1 = b[5] + edge;",
                                       "int gx0 = b[0], gz0 = b[2], gx1 = b[3], gz1 = b[5];")),
    ("not shrunk back by the grow", ("int lo = Math.max(g0, r0) + edge, hi = Math.min(g1, r1) - edge;",
                                     "int lo = Math.max(g0, r0), hi = Math.min(g1, r1);")),
    ("strip grown over an unloaded column", ("\t\t\t\tif (!loaded.test(cx, cz)) {\n\t\t\t\t\treturn false;\n\t\t\t\t}\n", "")),
    ("fallback cell at a column edge", ("return Math.max(c + edge, Math.min(c + 15 - edge, v));", "return v;")),
    ("narrow cut not slid inside", ("int c = Math.max(r0 + edge, Math.min(r1 - edge - 1, (Math.max(g0, r0) + Math.min(g1, r1)) / 2));",
                                    "int c = (Math.max(g0, r0) + Math.min(g1, r1)) / 2;")),
]


def run_light(srcs):
    import shutil
    import subprocess
    import tempfile
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for rel, text in dict(srcs, **{"crane/rig/ShipLightHarness.java": LH}).items():
            p = t / "com/yourname/radaraddon" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-800:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.crane.rig.ShipLightHarness"],
                              capture_output=True, text=True, timeout=120).stdout


res = run_light(LIGHT_SRC)
if res is None:
    print("SKIP: no javac/java (light harness)")
else:
    for line in res.splitlines()[:12]:
        if line.startswith("FAIL") or line.startswith("compile"):
            print("  harness", line)
    check("HARNESS fails=0" in res, "6a. clampToLoaded on the real class: grown volume only on loaded columns, base cell when none")
    for name, (old_s, new_s) in LIGHT_MUTANTS:
        src = LIGHT_SRC["crane/rig/CraneRigLightMath.java"]
        if src.count(old_s) != 1:
            check(False, f"6a. mutation anchor missing / not unique: {name}")
            continue
        out = run_light(dict(LIGHT_SRC, **{"crane/rig/CraneRigLightMath.java": src.replace(old_s, new_s, 1)})) or ""
        check("HARNESS fails=0" not in out and "compile:" not in out,
              f"6a. mutation caught: {name}" + (" (compile error)" if "compile:" in out else ""))
check("import net.minecraft" not in LIGHT_SRC["crane/rig/CraneRigLightMath.java"], "6a. CraneRigLightMath stays pure")
LT = (J / "crane/rig/CranePartLighter.java").read_text(encoding="utf-8")
gb = LT.split("public GridAlignedBB getContraptionBounds() {", 1)[1].split("\n\t}\n", 1)[0]
check("static final int EDGE = 2;" in LT and "CraneRigLightMath.clampToLoaded(b, EDGE, lv::hasChunk," in gb
      and "part.owner().above()" in gb and gb.index("CraneRigLightMath.box(") < gb.index("clampToLoaded("),
      "6a. lighter: the pose box cut to this client's chunks (Create's grow 2 allowed for), base top as fallback")
tl = LT.split("public boolean tickLightListener() {", 1)[1].split("\n\t}\n", 1)[0]
check("growBoundsForEdgeData(bounds);" in tl and "bounds.sameAs(next, 2)" in tl, "6a. lighter: the tick still grows by Create's edge")
DR = (J / "client/CraneRigDraw.java").read_text(encoding="utf-8")
lt = DR.split("static int light(Level level, Vec3 at) {", 1)[1].split("\n\t}\n", 1)[0]
check(re.search(r"if \(!level\.hasChunkAt\(p\)\) \{\s*return fallbackLight;\s*\}", lt) is not None
      and lt.index("hasChunkAt") < lt.index("getLightColor"), "6b. CraneRigDraw.light: no chunk here -> the fallback light")
check("static final int OPEN_SKY = LightTexture.pack(0, 15);" in DR and "static int fallbackLight = OPEN_SKY;" in DR,
      "6b. fallback defaults to open sky")
check(re.search(r"CraneRigDraw\.fallbackLight = lv\.hasChunkAt\(above\) \? CraneRigDraw\.light\(lv, Vec3\.atCenterOf\(above\)\) : "
                r"CraneRigDraw\.OPEN_SKY;\s*try \{\s*for \(int r = 0; r < base\.parts\(\)\.size\(\); r\+\+\) \{", rd) is not None
      and re.search(r"\} finally \{\s*CraneRigDraw\.fallbackLight = CraneRigDraw\.OPEN_SKY;\s*\}", rd) is not None,
      "6b. render: the base's light while the root draws the extras, reset after (finally)")

# 7. the rope texture (user 11-06 "钢索的材质 感觉很脏", then "还是很脏 而且需要黑灰色"): a rope face is 0.09 block wide,
#    so a pattern across x aliases to noise - each row one colour, black-grey, rows close together
from PIL import Image  # noqa: E402

cab = Image.open(ROOT / "src/main/resources/assets/radaraddon/textures/block/crane_cable.png").convert("RGBA")
px = [[cab.getpixel((x, y)) for x in range(16)] for y in range(16)]
check(cab.size == (16, 16) and all(len(set(row)) == 1 for row in px), "7. cable texture: the same across x (no aliasing)")
cols = {row[0] for row in px}
check(all(c[3] == 255 and max(c[:3]) <= 0x50 and min(c[:3]) >= 0x30 and max(c[:3]) - min(c[:3]) <= 8 for c in cols),
      "7. cable texture: black-grey (dark, unsaturated), opaque")
lum = [sum(c[:3]) / 3 for c in cols]
check(max(lum) - min(lum) <= 16, "7. cable texture: rows within 16 levels (no banding)")
gen = (ROOT / "tools/ai/gen_telescopic_boom_art.py").read_text(encoding="utf-8")
check('rows = [hx("#46494c"), hx("#46494c"), hx("#414447"), hx("#3b3e41")]' in gen, "7. generator holds the same colours")
print(f"test_crane_rig_ship: {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
