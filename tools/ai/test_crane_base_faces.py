#!/usr/bin/env python3
"""RIG-6 (PL-013 flat crane): the crane base's four shaft faces and its redstone front - the real CraneBaseFaceMath
(with CraneRigLayout) through javac: left / right / back, which face drives what, the one direction rule (a creative motor
pointing in, set to v, reads v on every face; the bottom is the base's own speed), the gearbox factor as Create's;
mutations must be caught. Source checks of the block, block entity, reader, renderer and resources. RIG-6 card section 4.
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
SRC = {k: (J / k).read_text(encoding="utf-8") for k in (
    "crane/rig/CraneBaseFaceMath.java",
    "crane/rig/CraneRigLayout.java",
)}
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


# Directions as Minecraft's Direction 3D data values; the expectations below are Minecraft's own (getClockWise, the
# axis directions) and Create's convertToDirection, written out independently of the class under test.
HARNESS = r"""
package com.yourname.radaraddon.crane.rig;

public class FaceHarness {
	static int fails = 0;
	static final String[] N = {"down", "up", "north", "south", "west", "east"};
	static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
	// Create KineticBlockEntity.convertToDirection: the speed on a direction's axis (+ for up / south / east)
	static float conv(float s, int d) { return (d == 1 || d == 3 || d == 5) ? s : -s; }
	static int opp(int d) { return new int[]{1, 0, 3, 2, 5, 4}[d]; }

	public static void main(String[] a) {
		// 1. left / right / back, standing at the front looking at it (front, left, right, back)
		int[][] lrb = {{2, 5, 4, 3}, {5, 3, 2, 4}, {3, 4, 5, 2}, {4, 2, 3, 5}};
		for (int[] r : lrb) {
			ok(CraneBaseFaceMath.left(r[0]) == r[1], "1. left of " + N[r[0]]);
			ok(CraneBaseFaceMath.right(r[0]) == r[2], "1. right of " + N[r[0]]);
			ok(CraneBaseFaceMath.back(r[0]) == r[3], "1. back of " + N[r[0]]);
		}
		// 2. what each face drives
		for (int[] r : lrb) {
			int f = r[0];
			ok(CraneBaseFaceMath.face(CraneRigLayout.ROOT, f) == 0, "2. slew on the bottom, front " + N[f]);
			ok(CraneBaseFaceMath.face(CraneRigLayout.LUFF, f) == r[3], "2. luff on the back, front " + N[f]);
			ok(CraneBaseFaceMath.face(CraneRigLayout.SLIDE, f) == r[1], "2. boom on the left, front " + N[f]);
			ok(CraneBaseFaceMath.face(CraneRigLayout.HOIST, f) == r[2], "2. hoist on the right, front " + N[f]);
			java.util.Set<Integer> used = new java.util.HashSet<>();
			for (int k = CraneRigLayout.ROOT; k <= CraneRigLayout.HOIST; k++) {
				int face = CraneBaseFaceMath.face(k, f);
				used.add(face);
				ok(CraneBaseFaceMath.source(face, f) == k, "2. source(face(k)) == k, k " + k + " front " + N[f]);
			}
			ok(used.size() == 4, "2. four different faces, front " + N[f]);
			ok(CraneBaseFaceMath.source(f, f) == -1, "2. the front drives nothing, front " + N[f]);
			ok(CraneBaseFaceMath.source(1, f) == -1, "2. the top drives nothing, front " + N[f]);
		}
		ok(CraneBaseFaceMath.face(CraneRigLayout.ROOT, 1) == -1, "2. no faces for a front that is not horizontal");
		// 3. a creative motor at the face, its shaft pointing into the base (FACING = opposite(face)), set to v, reads v
		float[] vs = {16.0F, -16.0F, 256.0F, -1.0F};
		for (int face : new int[]{0, 2, 3, 4, 5}) {
			for (float v : vs) {
				float axis = conv(v, opp(face));
				ok(CraneBaseFaceMath.rpm(face, axis) == v, "3. motor " + v + " at the " + N[face] + " face reads " + v);
			}
		}
		// the left and right faces of one front share an axis: one shaft speed reads with opposite signs
		for (int[] r : lrb) {
			ok(CraneBaseFaceMath.rpm(r[1], 12.0F) == -CraneBaseFaceMath.rpm(r[2], 12.0F), "3. left / right opposite, front " + N[r[0]]);
		}
		// 4. the bottom: the base's own speed (RIG-3 slew, a mechanical bearing facing up on the same shaft)
		ok(CraneBaseFaceMath.rpm(0, 10.0F) == 10.0F && CraneBaseFaceMath.rpm(0, -10.0F) == -10.0F, "4. bottom reads the base's speed");
		// gearbox factor = Create RotationPropagator.getAxisModifier for a gearbox (toward, source)
		ok(CraneBaseFaceMath.gearboxModifier(0, 0) == 1.0F, "gearbox: toward the source face +1");
		ok(CraneBaseFaceMath.gearboxModifier(1, 0) == -1.0F, "gearbox: far face on the source axis -1");
		ok(CraneBaseFaceMath.gearboxModifier(5, 0) == 1.0F, "gearbox: east, source down (other axis direction) +1");
		ok(CraneBaseFaceMath.gearboxModifier(4, 0) == -1.0F, "gearbox: west, source down (same axis direction) -1");
		ok(CraneBaseFaceMath.gearboxModifier(3, 5) == -1.0F, "gearbox: south, source east (both positive) -1");
		ok(CraneBaseFaceMath.gearboxModifier(2, 5) == 1.0F, "gearbox: north, source east +1");
		// RIG-6 review 1: source north, out south -1, east +1, west -1
		ok(CraneBaseFaceMath.gearboxModifier(3, 2) == -1.0F && CraneBaseFaceMath.gearboxModifier(5, 2) == 1.0F
				&& CraneBaseFaceMath.gearboxModifier(4, 2) == -1.0F && CraneBaseFaceMath.gearboxModifier(2, 2) == 1.0F, "4b. gearbox, source north");
		System.out.println("HARNESS fails=" + fails);
	}
}
"""

MUTATIONS = [
    ("left and right swapped", ("crane/rig/CraneBaseFaceMath.java", "\t\treturn clockwise(front);\n", "\t\treturn opposite(clockwise(front));\n")),
    ("reading ignores the face", ("crane/rig/CraneBaseFaceMath.java", "return step(opposite(face)) > 0 ? axisSpeed : -axisSpeed;", "return axisSpeed;")),
    ("every face flipped (bottom against the base's speed)", ("crane/rig/CraneBaseFaceMath.java",
                                                              "return step(opposite(face)) > 0 ? axisSpeed : -axisSpeed;",
                                                              "return step(face) > 0 ? axisSpeed : -axisSpeed;")),
    ("back = front", ("crane/rig/CraneBaseFaceMath.java", "\t\treturn opposite(front);\n", "\t\treturn front;\n")),
    ("the top taken for the slew shaft", ("crane/rig/CraneBaseFaceMath.java", "case CraneRigLayout.ROOT:\n\t\t\t\treturn DOWN;",
                                          "case CraneRigLayout.ROOT:\n\t\t\t\treturn UP;")),
    ("clockwise turned the wrong way", ("crane/rig/CraneBaseFaceMath.java", "case NORTH:\n\t\t\t\treturn EAST;", "case NORTH:\n\t\t\t\treturn WEST;")),
    ("gearbox side faces not flipped", ("crane/rig/CraneBaseFaceMath.java", "return step(toward) == step(source) ? -1.0F : 1.0F;", "return 1.0F;")),
    ("gearbox factor always 1", ("crane/rig/CraneBaseFaceMath.java", "\t\tif ((toward >> 1) == (source >> 1)) {", "\t\tif (true) {\n\t\t\treturn 1.0F;\n\t\t}\n\t\tif ((toward >> 1) == (source >> 1)) {")),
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
        h = t / "com/yourname/radaraddon/crane/rig/FaceHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(str(h))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-800:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.crane.rig.FaceHarness"],
                              capture_output=True, text=True, timeout=120).stdout


res = run(SRC)
if res is None:
    print("SKIP: no javac/java")
    sys.exit(0)
for line in res.splitlines():
    if line.startswith("FAIL") or line.startswith("compile"):
        print("  harness", line)
check("HARNESS fails=0" in res, "harness on the real class")
for name, (rel, old, new) in MUTATIONS:
    if SRC[rel].count(old) != 1:
        check(False, f"mutation anchor missing / not unique: {name}")
        continue
    mutated = dict(SRC)
    mutated[rel] = SRC[rel].replace(old, new, 1)
    out = run(mutated) or ""
    check("HARNESS fails=0" not in out and "compile:" not in out, f"mutation caught: {name}" + (" (compile error)" if "compile:" in out else ""))
check("import net.minecraft" not in SRC["crane/rig/CraneBaseFaceMath.java"], "CraneBaseFaceMath is pure")


# ---- source checks (card section 4) ----
def body(src, sig):
    if sig not in src:
        return ""
    return src.split(sig, 1)[1].split("\n\t}\n", 1)[0]


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


BLOCK = rd("crane/rig/CraneBaseBlock.java")
BE = rd("crane/rig/CraneBaseBlockEntity.java")
FACES = rd("crane/rig/CraneBaseFaces.java")
REN = rd("client/CraneBaseRenderer.java")
SETUP = rd("client/screen/ClientSetup.java")

# block
check("extends HorizontalKineticBlock implements IBE<CraneBaseBlockEntity>" in BLOCK
      and "public static final BooleanProperty POWERED = BlockStateProperties.POWERED;" in BLOCK, "block: horizontal front + POWERED")
cbs = body(BLOCK, "protected void createBlockStateDefinition(")
check("super.createBlockStateDefinition(builder);" in cbs and "builder.add(POWERED);" in cbs, "state definition: super, then POWERED")
check("return Direction.Axis.Y;" in body(BLOCK, "public Direction.Axis getRotationAxis(")
      and "return face == Direction.DOWN;" in body(BLOCK, "public boolean hasShaftTowards("), "only the bottom is a Create shaft, axis Y")
gp = body(BLOCK, "public BlockState getStateForPlacement(")
check("context.getHorizontalDirection().getOpposite()" in gp and "frontPowered(context.getLevel(), context.getClickedPos(), front)" in gp,
      "placed: front toward the player, POWERED from the signal already there (no assembly)")
check("return level.getSignal(pos.relative(front), front) > 0;" in body(BLOCK, "static boolean frontPowered("), "front signal as CBC reads a face")
nc = body(BLOCK, "public void neighborChanged(")
sc = body(BLOCK, "private void scheduleCheck(")
check("scheduleCheck(level, pos);" in nc and "setBlock" not in nc and "requestAssembly" not in nc
      and "!level.isClientSide() && !level.getBlockTicks().willTickThisTick(pos, this)" in sc and "level.scheduleTick(pos, this, 0);" in sc,
      "neighbour change only schedules a block tick (server, once per tick)")
op = body(BLOCK, "public void onPlace(")
check(op.find("super.onPlace(state, level, pos, oldState, isMoving);") >= 0
      and op.find("super.onPlace(") < op.find("scheduleCheck(level, pos);"), "onPlace: Create first, then the signal compared again (review 3)")
tk = body(BLOCK, "public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)")
check("frontPowered(level, pos, state.getValue(HORIZONTAL_FACING))" in tk and "if (powered == state.getValue(POWERED)) {\n\t\t\treturn;" in tk
      and 0 <= tk.find("level.setBlock(pos, state.setValue(POWERED, powered), 3);") < tk.find("withBlockEntityDo(level, pos, be -> be.requestAssembly(powered));"),
      "tick: changed only - the state first, then requestAssembly through withBlockEntityDo")
check("return side != null && side == state.getValue(HORIZONTAL_FACING).getOpposite();" in body(BLOCK, "public boolean canConnectRedstone("),
      "redstone dust connects to the front only")
# block entity
check("return Direction.UP;" in body(BE, "public Direction facing()") and "CraneBaseBlock.HORIZONTAL_FACING" in body(BE, "public Direction front()"),
      "facing() is always up (crane on top); front() reads the front")
ra = body(BE, "public void requestAssembly(boolean want)")
check("assemblyWant = want;" in ra and "sendData" not in ra and "toggle" not in ra, "requestAssembly only notes (no packet)")
tk2 = body(BE, "public void tick()")
i_player = tk2.find("if (toggleNextTick && level instanceof ServerLevel sl) {")
i_red = tk2.find("if (assemblyWant != null && level instanceof ServerLevel) {")
check(0 <= i_player < i_red < tk2.find("CraneRigServo s = servo;") and "if (want != assembled) {\n\t\t\t\ttoggle(null);" in tk2
      and "assemblyWant = null;" in tk2, "redstone after the player's click, before the assembled check; only when it differs, toggle(null)")
dr = body(BE, "private void drive(CraneRigServo s)")
check("float shaft = k == CraneRigLayout.ROOT ? getSpeed() : faceRpm(k, front);" in dr and "CraneRigDrive.pick(shaft, driveSlot[k])" in dr
      and "CraneBaseFaces.rpm(level, worldPosition, face)" in body(BE, "private float faceRpm("), "drive: bottom = own speed, three faces read, picked with the drive blocks")
check(BE.count("sendData();") == 4 and "requestAssembly" not in "".join(re.findall(r'put\w*\("([^"]+)"', BE)), "still 4 sendData; no new NBT key")
check(not re.search(r'NBT_\w+\s*=\s*"[^"]*(Front|Redstone|Powered|Assembly)', BE), "no NBT key for the redstone state")
# reader
sa = body(FACES, "public static KineticBlockEntity shaftAt(")
check(0 <= sa.find("level.isLoaded(at)") < sa.find("r.hasShaftTowards(level, at, st, face.getOpposite())"), "shaftAt: loaded first, then a shaft toward the base")
check("k.getSpeed() * axisModifier(k, face.getOpposite())" in body(FACES, "public static float axisSpeed(")
      and "CraneBaseFaceMath.rpm(face.get3DDataValue(), axisSpeed(k, face))" in body(FACES, "public static float rpm("),
      "rpm through the face modifier (review 1)")
am = body(FACES, "static float axisModifier(")
check("k.hasSource() || k.isSource()" in am and "instanceof DirectionalShaftHalvesBlockEntity" in am and "instanceof GearboxBlockEntity" in am
      and "CraneBaseFaceMath.gearboxModifier(" in am and "split.getRotationSpeedModifier(toward)" in am, "axisModifier as Create's three branches")
# renderer
check("extends SafeBlockEntityRenderer<CraneBaseBlockEntity>" in REN and "KineticBlockEntityRenderer {" not in REN
      and "CraneBaseFaces.shaftAt(level, be.getBlockPos(), face)" in REN and "CraneBaseFaces.axisSpeed(shaft, face)" in REN
      and "AllPartialModels.SHAFT_HALF" in REN, "renderer: not Create's kinetic renderer; the server's reader for the three faces")
check("RadarAddonMod.CRANE_BASE_BE.get(),\n                com.yourname.radaraddon.client.CraneBaseRenderer::new" in SETUP
      and ".configure(RadarAddonMod.CRANE_BASE_BE.get())" not in SETUP, "renderer registered; no Flywheel instance for the crane base")
check("net.minecraft.client" not in BLOCK + BE + FACES, "common classes carry no client classes")
# resources
bs = json.loads((RES / "assets/radaraddon/blockstates/crane_base.json").read_text(encoding="utf-8"))["variants"]
want = {"north": None, "east": 90, "south": 180, "west": 270}
check(len(bs) == 8 and all(bs[f"facing={f},powered={p}"].get("y") == y and bs[f"facing={f},powered={p}"]["model"]
                           == "radaraddon:block/crane_base" + ("_powered" if p == "true" else "")
                           for f, y in want.items() for p in ("false", "true")), "blockstate: 8 variants, y 0/90/180/270, lit model when powered")
mdl = json.loads((RES / "assets/radaraddon/models/block/crane_base.json").read_text(encoding="utf-8"))
pw = json.loads((RES / "assets/radaraddon/models/block/crane_base_powered.json").read_text(encoding="utf-8"))
TEX = {"create:block/bearing_top", "create:block/mechanical_bearing_side", "create:block/gearbox", "create:block/andesite_casing",
       "minecraft:block/redstone_lamp", "minecraft:block/redstone_lamp_on"}
check(set(mdl["textures"].values()) | set(pw["textures"].values()) <= TEX and pw["parent"] == "radaraddon:block/crane_base"
      and pw["textures"] == {"front": "minecraft:block/redstone_lamp_on"}, f"textures from the known list (reviewer checks the jar): {sorted(TEX)}")
core = [e for e in mdl["elements"] if e.get("name") == "Core"][0]
check(core["faces"]["north"]["texture"] == "#front" and all(core["faces"][d]["texture"] == "#shaft" for d in ("east", "south", "west", "down"))
      and core["faces"]["east"]["uv"][1] == 4 and core["from"][1] < 1 and core["to"][1] == 12,
      "model: lamp on the front (north), gearbox holes on the four shaft faces, centred on y = 8")
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    tip = d["radaraddon.crane_base.tooltip"]
    words = ("红石", "顶面", "底面", "后面", "左面", "右面", "扳手") if lang == "zh_cn" else ("redstone", "top", "bottom", "back", "left", "right", "wrench")
    check(all(w in tip for w in words), f"{lang}: tooltip names the faces, redstone and the wrench")

print(f"test_crane_base_faces: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
