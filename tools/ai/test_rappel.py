#!/usr/bin/env python3
"""RP-1 helicopter rappel (user 11-10 "做一个直升机的绳降"): a rappel anchor block hangs a rope straight down to the
ground / a deck; players climb it through the crane rope climb (RIG-9) and slide down fast.

The real RappelMath (with CraneRopeClimbMath) through javac: rope length from the downward ray, the fast slide (keys off
7 blocks/s, sneak brakes, forward / jump climbs, hanging at a short rope's end), following a moving / turning helicopter
from the rope's top, and the server's fall allowance. Mutants must be caught. Source checks of the block, block entity,
client, renderer, the climb wiring, registration and assets.
Run: python tools/ai/test_rappel.py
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
SRC = {k: (J / k).read_text(encoding="utf-8") for k in ("rappel/RappelMath.java", "rappel/RappelTrail.java", "crane/CraneRopeClimbMath.java")}
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
package com.yourname.radaraddon.rappel;

import com.yourname.radaraddon.crane.CraneRopeClimbMath;

public final class RappelHarness {
	static int fails;
	static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
	static boolean near(double a, double b) { return Math.abs(a - b) < 1e-9; }

	/**
	 * A player on a rope (top 100, bottom {@code bottom}, ground {@code ground}) for {@code ticks}: each tick vanilla's
	 * ladder slide (LADDER down unless sneaking / climbing; climbing 0.2 up), then extraDrop, the ground, hangLift.
	 * Returns the feet's y after each tick.
	 */
	static double[] slide(double feet, double bottom, double ground, int ticks, boolean sneak, boolean climb) {
		double[] ys = new double[ticks];
		for (int t = 0; t < ticks; t++) {
			boolean onGround = feet <= ground + 1e-9;
			if (climb) feet += 0.2; else if (!sneak && !onGround) feet -= RappelMath.LADDER;
			feet = Math.max(feet, ground);
			onGround = feet <= ground + 1e-9;
			feet -= RappelMath.extraDrop(sneak, climb, onGround, feet, bottom);
			feet = Math.max(feet, ground);
			feet += RappelMath.hangLift(feet, bottom);
			ys[t] = feet;
		}
		return ys;
	}

	public static void main(String[] a) {
		// 1. rope length from the downward ray
		ok(RappelMath.length(Double.NaN) == RappelMath.MAX_LENGTH && RappelMath.length(Double.POSITIVE_INFINITY) == RappelMath.MAX_LENGTH,
				"1. nothing under it: the longest rope");
		ok(RappelMath.length(30.0) == 30.0 && RappelMath.length(60.0) == RappelMath.MAX_LENGTH, "1. to the ground, at most 48");
		ok(RappelMath.length(0.6) == 0.0 && RappelMath.length(-1) == 0.0 && RappelMath.length(0.0) == 0.0,
				"1. floor right under it: no rope (placed over its own floor)");
		ok(RappelMath.MAX_LENGTH == 48.0, "1. 48 blocks");
		// 2. the slide: keys off - 0.35 a tick (7 blocks/s) to the ground 30 below
		double[] s = slide(98.0, 70.0, 70.0, 200, false, false);
		int landed = -1;
		for (int t = 0; t < s.length; t++) if (s[t] <= 70.0 + 1e-9) { landed = t + 1; break; }
		ok(landed > 0 && Math.abs(landed - 28.0 / RappelMath.SPEED) <= 2, "2. 28 blocks down in about " + 28.0 / RappelMath.SPEED + " ticks: " + landed);
		for (int t = 1; t < s.length; t++) ok(s[t - 1] - s[t] <= RappelMath.SPEED + 1e-9, "2. never faster than SPEED a tick at " + t);
		ok(RappelMath.SPEED == 0.35 && RappelMath.LADDER == 0.15, "2. 7 blocks/s, vanilla ladder 0.15");
		// sneak brakes, forward / jump climbs (no extra drop)
		double[] b = slide(90.0, 70.0, 70.0, 40, true, false);
		ok(near(b[39], 90.0), "2. sneak: stays (vanilla ladder hold, no extra drop) " + b[39]);
		double[] c = slide(90.0, 70.0, 70.0, 10, false, true);
		ok(c[9] > 90.0, "2. forward / jump: climbs " + c[9]);
		ok(RappelMath.extraDrop(false, false, true, 70.0, 70.0) == 0.0, "2. standing: no extra drop");
		ok(near(RappelMath.extraDrop(false, false, false, 90.0, 70.0), RappelMath.SPEED - RappelMath.LADDER), "2. mid-rope: SPEED - LADDER extra");
		// 3. a rope short of the ground (bottom 70, ground 40): the player hangs at its end, not dropped off it
		double[] h = slide(98.0, 70.0, 40.0, 300, false, false);
		double lowest = 1e9;
		for (double y : h) lowest = Math.min(lowest, y);
		ok(lowest >= 70.0 - RappelMath.HANG - 1e-9 && near(h[299], 70.0 - RappelMath.HANG), "3. hangs at the end: lowest " + lowest);
		ok(CraneRopeClimbMath.toPlayer(new double[] {0, 100, 0}, new double[] {0, 70, 0}, new double[] {0, h[299], 0})[2] <= 1e-9,
				"3. still on the rope there (hands on its last bit)");
		// 4. following a helicopter from the top: moves +2 x, +0.5 y; rope 30 -> 25 (ground rose); a player 10 below the top
		double[] a0 = {0, 100, 0}, b0 = {0, 70, 0}, a1 = {2, 100.5, 0}, b1 = {2, 75.5, 0};
		double[] pos = {0.3, 90, 0};
		double[] d = RappelMath.followTop(a0, b0, a1, b1, pos, 0.0);
		ok(near(d[0], 2.0) && near(d[1], 0.5) && near(d[2], 0.0), "4. carried with the top (not the moving bottom): " + d[0] + " " + d[1]);
		double[] deep = RappelMath.followTop(a0, b0, a1, b1, new double[] {0, 72, 0}, 0.0);
		ok(near(72 + deep[1], 75.5), "4. deeper than the new rope: at its end " + (72 + deep[1]));
		// turning 90 deg: the offset turns with the helicopter (yawOf grows by 90)
		double[] tr = RappelMath.followTop(a0, b0, a0, b0, new double[] {0, 90, 0.3}, 90.0);
		double y0 = CraneRopeClimbMath.yawOf(0, 0.3), y1 = CraneRopeClimbMath.yawOf(tr[0], 0.3 + tr[2]);
		ok(Math.abs(CraneRopeClimbMath.wrap(y1 - y0 - 90.0)) < 1e-6 && near(tr[1], 0.0), "4. turns with the helicopter");
		// a whole flight: a hovering helicopter drifting 0.3 / tick and turning 2 deg / tick: never lets go
		double[] top = {0, 100, 0}, pl = {0.25, 85, 0};
		double head = 0;
		for (int t = 0; t < 200; t++) {
			double[] nt = {top[0] + 0.3, top[1] + Math.sin(t * 0.1) * 0.05, top[2] + 0.1};
			double len0 = 30, len1 = 30 + Math.sin(t * 0.07) * 3;
			double[] mv = RappelMath.followTop(top, new double[] {top[0], top[1] - len0, top[2]}, nt,
					new double[] {nt[0], nt[1] - len1, nt[2]}, pl, 2.0);
			pl = new double[] {pl[0] + mv[0], pl[1] + mv[1], pl[2] + mv[2]};
			top = nt;
			head += 2;
			double dist = CraneRopeClimbMath.toPlayer(top, new double[] {top[0], top[1] - len1, top[2]}, pl)[2];
			ok(dist <= 0.25 + 1e-6, "4. stays on a drifting, turning helicopter's rope at " + t + ": " + dist);
			if (fails > 5) break;
		}
		// 5. the server's allowance: a player sliding at SPEED (or falling onto the rope a little faster) still counts
		ok(RappelMath.DROP > RappelMath.SPEED && RappelMath.DROP > CraneRopeClimbMath.SERVER_DROP, "5. server allows the slide (DROP > SPEED)");
		System.out.println("HARNESS fails=" + fails);
	}
}
"""

MUTATIONS = [
    ("sneak does not brake", ("rappel/RappelMath.java", "if (sneak || climb || onGround) {", "if (climb || onGround) {")),
    ("no hang at a short rope's end", ("rappel/RappelMath.java", "return Math.max(0.0, bottomY - HANG - feetY);", "return 0.0;")),
    ("held from the bottom (crane hoist rule)",
     ("rappel/RappelMath.java", "double[] q1 = l1 < 1e-9 ? a1.clone() : add(a1, scale(d1, s1 / l1));",
      "double[] q1 = l1 < 1e-9 ? a1.clone() : add(b1, scale(d1, -(l0 - s0) / l1));")),
    ("no turn with the helicopter", ("rappel/RappelMath.java", "double rx = ox * c - oz * s, rz = ox * s + oz * c;",
                                     "double rx = ox, rz = oz;")),
    ("a rope over its own floor", ("rappel/RappelMath.java", "return l < MIN_LENGTH ? 0.0 : l;", "return l;")),
    ("slide too fast", ("rappel/RappelMath.java", "return Math.max(0.0, Math.min(SPEED - LADDER, room));", "return Math.max(0.0, Math.min(SPEED, room));")),
    ("server allowance below the slide", ("rappel/RappelMath.java", "public static final double DROP = 0.5;", "public static final double DROP = 0.3;")),
]


def run(srcs):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for rel, text in dict(srcs, **{"rappel/RappelHarness.java": HARNESS}).items():
            p = t / "com/yourname/radaraddon" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-1200:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.rappel.RappelHarness"],
                              capture_output=True, text=True, timeout=120).stdout


res = run(SRC)
if res is None:
    print("SKIP: no javac/java")
    sys.exit(0)
for line in res.splitlines()[:15]:
    if line.startswith("FAIL") or line.startswith("compile"):
        print("  harness", line)
check("HARNESS fails=0" in res, "1-5 on the real RappelMath")
for name, (rel, old, new) in MUTATIONS:
    if SRC[rel].count(old) != 1:
        check(False, f"mutation anchor missing / not unique: {name}")
        continue
    out = run(dict(SRC, **{rel: SRC[rel].replace(old, new, 1)})) or ""
    check("HARNESS fails=0" not in out and "compile:" not in out, f"mutation caught: {name}" + (" (compile error)" if "compile:" in out else ""))


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


def body(text, head):
    i = text.index(head)
    return text[i:text.index("\n\t}\n", i)]


MATH = SRC["rappel/RappelMath.java"]
check("import " not in MATH, "6. RappelMath is pure")
NEW = {n: rd(p) for n, p in (("RappelMath", "rappel/RappelMath.java"), ("RappelAnchorBlock", "rappel/RappelAnchorBlock.java"),
                             ("RappelAnchorBlockEntity", "rappel/RappelAnchorBlockEntity.java"), ("RappelRegistry", "rappel/RappelRegistry.java"), ("RappelTrail", "rappel/RappelTrail.java"),
                             ("RappelClient", "client/RappelClient.java"), ("RappelClientSetup", "client/RappelClientSetup.java"),
                             ("RappelAnchorRenderer", "client/RappelAnchorRenderer.java"))}
for name, src in NEW.items():
    decl = re.findall(r"^\s*(?:public |private |protected |static |final |abstract )*(?:class|record|enum|interface) \w+", src, re.M)
    check(len(decl) == 1 and ("class " + name) in decl[0], f"6. {name}: one top-level class")
common = NEW["RappelMath"] + NEW["RappelAnchorBlock"] + NEW["RappelAnchorBlockEntity"] + NEW["RappelRegistry"]
check("net.minecraft.client" not in common, "6. common classes carry no client classes")
check(not re.search(r"\.put(?:Int|Long|Double|Float|String|UUID|Boolean)?\(\"", common + NEW["RappelClient"])
      and "SimpleChannel" not in common and "registerMessage" not in common and "saveAdditional" not in common,
      "6. no saved keys, no packets (the deployed flag is the block state)")

# block
BL = NEW["RappelAnchorBlock"]
nc = body(BL, "public void neighborChanged(")
check("boolean powered = level.hasNeighborSignal(pos);" in nc and "if (powered != state.getValue(POWERED)) {" in nc
      and "state.setValue(POWERED, powered).setValue(DEPLOYED, powered)" in nc, "7. redstone: the edge sets the rope down / up (a lever holds it)")
check("set(level, pos, state.cycle(DEPLOYED));" in body(BL, "public InteractionResult use(") and "if (!level.isClientSide()) {" in body(BL, "public InteractionResult use("),
      "7. right click toggles (server)")
check("createTickerHelper(type, RappelRegistry.ANCHOR_BE.get(), RappelAnchorBlockEntity::tick)" in BL and "RenderShape.MODEL" in BL,
      "7. ticks both sides; drawn as a model")
check("box(5.3, 0, 5.6, 10.7, 4.5, 10.4)" in BL, "7. the fairlead and exit eye reach the bottom face (the rope starts under it)")
# block entity
BE = NEW["RappelAnchorBlockEntity"]
tk = body(BE, "private void tick(Level level, BlockState state) {")
check(tk.find("!VS2ReflectionHelper.isLiveMinecraftLevel(level)") >= 0 and tk.find("isLiveMinecraftLevel") < tk.find("VsPhysics.shipAt("),
      "8. FakeLevel guard first")
check("VsPhysics.pointToWorld(ship, local, client)" in tk and "worldPosition.getY() - RappelMath.START_DOWN" in tk,
      "8. the rope's top: under the anchor, through its ship (server: its transform; client: the render transform, r2)")
check("WorldShipRayClip.clip(level, from, from.add(0.0, -RappelMath.MAX_LENGTH, 0.0), -1L)" in BE,
      "8. hangs to terrain or any ship's deck (its own too), 48 at most")
check("--recast <= 0 || top == null || t.distanceToSqr(top) > 0.25" in tk and "recast = RappelMath.RECAST_TICKS;" in tk, "8. re-cast every 4 ticks or when it moved")
check(re.search(r"if \(length > 0\.0\) \{\s*CraneRopeClimb\.trackRappel\(this\);", tk) is not None
      and "DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.client.RappelClient.posed(this))" in tk,
      "8. climbable while it has a rope; the client carry through DistExecutor")
check("new CraneRopeSeg(worldPosition.asLong(), CraneRopeSeg.RAPPEL_ROW, -1, t, t.add(0.0, -length, 0.0), heading)" in BE,
      "8. the rope as a climb segment, straight down in the world")
check("return INFINITE_EXTENT_AABB;" in BE, "8. not culled by the block's box")
# climb wiring
CL = rd("crane/CraneRopeClimb.java")
SEG = rd("crane/CraneRopeSeg.java")
GR = rd("crane/CraneRopeGrip.java")
check("public static final int RAPPEL_ROW = -1;" in SEG and "return row == RAPPEL_ROW;" in SEG, "9. rappel rope row -1 (crane rows >= 0)")
check("return player >= 0 && row == CraneRopeSeg.RAPPEL_ROW;" in GR, "9. grip knows a rappel rope")
sg = body(CL, "public static void segments(Level level, List<CraneRopeSeg> out) {")
check(sg.find("rappels(level, out);") >= 0 and sg.find("rappels(level, out);") < sg.find("if (set.isEmpty()) {"),
      "9. rappel ropes are climb segments even with no crane around")
cm = body(CL, "public static boolean climbing(Player p) {")
check("if (!eligible(p) || none(0)) {" in cm and "|| rappelNear(p, y0);" in cm
      and "RappelMath.DROP + a.trailDescent(ticks)" in CL, "9. server: no fall damage while sliding a rappel rope (its own drop allowance; r2: by its trail, test_rappel_mp)")
check("if (none(0)) {\n\t\t\tLAST_Y.remove(sp);" in CL and "RAPPEL[0].clear();" in CL and "RAPPEL[1].clear();" in CL,
      "9. server tick runs with only rappel ropes; static state cleared (server stop, client logout / unload)")
# client
RC = NEW["RappelClient"]
check("value = Dist.CLIENT" in RC and "MoverType.SHULKER" in RC and "MoverType.SELF" not in RC, "10. client only; moves collide (SHULKER, as the crane rope)")
po = body(RC, "public static void posed(RappelAnchorBlockEntity a) {")
check("!CraneRopeGrip.is(s)" in po and "RappelMath.followTop(" in po and "CraneRopeGrip.remember(s);" in po and "CraneRopeClimbMath.LET_GO" in po,
      "10. carried from the top with its own anchor's rope only; let go when torn off")
pt = body(RC, "public static void onPlayerTick(TickEvent.PlayerTickEvent event) {")
check("event.phase != TickEvent.Phase.END" in pt and "!CraneRopeGrip.rappel()" in pt and "RappelMath.extraDrop(p.isShiftKeyDown(), climb, p.onGround(), p.getY(), bottom.y)" in pt
      and "RappelMath.hangLift(p.getY(), bottom.y)" in pt and "p.input.forwardImpulse > 0.0F || p.input.jumping" in pt,
      "10. tick END: the fast slide on a rappel rope only (sneak / forward / jump from the input), hanging at the end")
RR = NEW["RappelAnchorRenderer"]
check("VsPhysics.directionToLocal(ship, down, true)" in RR and "CraneRigDraw.cable(" in RR and "CraneCableRenderer.CABLE" in RR,
      "11. the rope drawn straight down in the world (turned into the ship), the crane's steel rope")
check(re.search(r"CraneRigDraw\.fallbackLight = light;\s*try \{.*\} finally \{\s*CraneRigDraw\.fallbackLight = was;", RR, re.S) is not None,
      "11. past the ship's chunks the rope takes the anchor's light; put back after")
check("e.registerBlockEntityRenderer(RappelRegistry.ANCHOR_BE.get(), RappelAnchorRenderer::new);" in NEW["RappelClientSetup"]
      and "Bus.MOD" in NEW["RappelClientSetup"], "11. renderer registered (MOD bus, client)")
# registration and assets
MOD = rd("RadarAddonMod.java")
REG = NEW["RappelRegistry"]
check("com.yourname.radaraddon.rappel.RappelRegistry.register(bus);" in MOD and len(re.findall(r'\.register\("rappel_anchor",', REG)) == 3,
      "12. new ids only: block / item / block entity rappel_anchor, registered from the mod constructor")
bs = json.loads((RES / "assets/radaraddon/blockstates/rappel_anchor.json").read_text(encoding="utf-8"))
check(set(bs["variants"]) == {"deployed=false", "deployed=true"}, "12. block state: stowed / deployed models")
for m in ("models/block/rappel_anchor.json", "models/block/rappel_anchor_stowed.json", "models/item/rappel_anchor.json",
          "textures/block/rappel_anchor.png", "textures/block/rappel_anchor_coil.png"):
    check((RES / "assets/radaraddon" / m).exists(), "12. asset " + m)
check((RES / "data/radaraddon/loot_tables/blocks/rappel_anchor.json").exists() and (RES / "data/radaraddon/recipes/rappel_anchor.json").exists(),
      "12. loot table and recipe")
for lang in ("en_us", "zh_cn"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    check(all(k in d for k in ("block.radaraddon.rappel_anchor", "radaraddon.rappel_anchor.tooltip", "radaraddon.rappel_anchor.tooltip2")),
          f"12. {lang}: name and tooltips")
stowed = json.loads((RES / "assets/radaraddon/models/block/rappel_anchor_stowed.json").read_text(encoding="utf-8"))
deployed = json.loads((RES / "assets/radaraddon/models/block/rappel_anchor.json").read_text(encoding="utf-8"))
def coil_r(m):
    return max(e["to"][1] - 10 for e in m["elements"] if e.get("name") == "rope coil")


check(coil_r(stowed) > coil_r(deployed) and stowed["textures"]["coil"] == "radaraddon:block/rappel_anchor_coil"
      and stowed["textures"]["rope"] == "radaraddon:block/crane_cable", "12. v2: a fat rope coil stowed, a few turns deployed")
rp = [e for e in deployed["elements"] if e.get("name") == "rope"]
check(len(rp) == 1 and rp[0]["from"][1] == 0 and abs(rp[0]["from"][0] + rp[0]["to"][0] - 16) < 1e-9
      and abs(rp[0]["to"][0] - rp[0]["from"][0] - 1.44) < 0.01, "12. deployed: the rope leaves the bottom face's centre, as wide as the drawn rope")
names = {e.get("name") for e in deployed["elements"]}
check({"mount plate", "cheek", "drum", "motor", "axle cap", "fairlead bar", "roller", "exit eye"} <= names,
      "12. v2 parts: plate, cheeks, drum, motor, axle cap, fairlead, rollers, exit eye (user 11-10 \"建模有点粗糙\")")
print(f"test_rappel: {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
