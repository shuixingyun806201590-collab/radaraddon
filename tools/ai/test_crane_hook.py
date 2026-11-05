"""Crane hook / hoist rope (BOOM-3, user 11-03: "加起升钢索和吊钩"). The hook hangs as its own level under a boom head:
its turn is the plumb angle (cancels the boom's luff), its controller value the rope length.
- javac harness on the real CraneHoistMath: plumb angle and hanging point composed through a turret -> luff -> boom ->
  head -> hook chain with Create's rotation convention (VecHelper.rotate = right-hand R(axis, +deg), TK-005); the hook
  stays upright and plumb below the guide sheave for every slew / luff / extension / rope length; mutations must fail;
  the old behaviour (no plumb turn, host-frame down) fails the same checks.
- source contracts for the tree, controller, seat keys, renderer; resources and model geometry.
Run: python tools/ai/test_crane_hook.py
"""
from pathlib import Path
import json
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
MATH = (J / "crane/CraneHoistMath.java").read_text(encoding="utf-8")
OPS = (J / "ordnance/OrdinanceTelNestOps.java").read_text(encoding="utf-8")
CTRL = (J / "ordnance/OrdinanceTelNestControl.java").read_text(encoding="utf-8")
HUB = (J / "ordnance/OrdinanceTelNestHub.java").read_text(encoding="utf-8")
GUN = (J / "ordnance/OrdinanceTelGunner.java").read_text(encoding="utf-8")
GCL = (J / "client/TelGunnerClient.java").read_text(encoding="utf-8")
KEYS = (J / "client/KeyBindings.java").read_text(encoding="utf-8")
EXT = (J / "network/ExtNetwork.java").read_text(encoding="utf-8")
REN = (J / "client/CraneCableRenderer.java").read_text(encoding="utf-8")
HEAD = (J / "crane/CraneBoomHeadBlock.java").read_text(encoding="utf-8")
HOOK = (J / "crane/CraneHookBlock.java").read_text(encoding="utf-8")
MOD = (J / "RadarAddonMod.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(src, sig):
    """Method body from its signature to the first closing brace at one tab."""
    return src.split(sig, 1)[1].split("\n\t}\n", 1)[0] if sig in src else ""


HARNESS = r"""
import com.yourname.radaraddon.crane.CraneHoistMath;
public class HoistHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    // Create's VecHelper.rotate: right-hand rotation by +deg about the axis (TK-005, test_tel_nest)
    static double[] rot(double[] v, double deg, int axis) {
        double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r);
        if (axis == 0) return new double[] {v[0], c * v[1] - s * v[2], s * v[1] + c * v[2]};
        if (axis == 1) return new double[] {c * v[0] + s * v[2], v[1], -s * v[0] + c * v[2]};
        return new double[] {c * v[0] - s * v[1], s * v[0] + c * v[1], v[2]};
    }
    static double[] add(double[] a, double[] b) { return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]}; }
    static double[] sc(double[] a, double k) { return new double[] {a[0] * k, a[1] * k, a[2] * k}; }
    static boolean near(double[] a, double[] b, double e) {
        return Math.abs(a[0] - b[0]) < e && Math.abs(a[1] - b[1]) < e && Math.abs(a[2] - b[2]) < e;
    }
    // A chain: root slew (Y, yaw), luff level (axis lx, angle luff), boom level (null axis), head level (null), hook level.
    // Rotation of the head's frame = Ry(yaw) . R(lx, luff); world -> host = inverse.
    static int lx;
    static double yaw, luff;
    static double[] host(double[] v) { return rot(rot(v, luff, lx), yaw, 1); }
    static double[] hostInv(double[] v) { return rot(rot(v, -yaw, 1), -luff, lx); }
    // run one pose: returns {upOk, plumbOk}
    static boolean[] pose(double len, boolean plumb, boolean worldDown) {
        double[] u = hostInv(new double[] {0, 1, 0});
        double a = plumb ? CraneHoistMath.plumbAngle(lx, u[0], u[1], u[2]) : 0.0;
        double[] up = host(rot(new double[] {0, 1, 0}, a, lx));          // hook's up in the world: parent o child
        double[] d = worldDown ? hostInv(new double[] {0, -1, 0}) : new double[] {0, -1, 0};
        double[] hang = CraneHoistMath.hang(len, d[0], d[1], d[2]);        // host frame, from the head centre
        double[] hook = host(hang);                                        // world, from the head centre
        double[] sheave = host(new double[] {0, -CraneHoistMath.PIVOT_DOWN, 0});
        double[] rel = new double[] {hook[0] - sheave[0], hook[1] - sheave[1], hook[2] - sheave[2]};
        double want = CraneHoistMath.HANG0 + len;
        return new boolean[] {near(up, new double[] {0, 1, 0}, 1e-6), near(rel, new double[] {0, -want, 0}, 1e-6)};
    }
    public static void main(String[] args) {
        boolean all = true, oldUp = true, oldHang = true;
        int n = 0;
        for (int ax : new int[] {0, 2}) {
            lx = ax;
            for (double y = -180; y < 180; y += 37) {
                for (double l = -10; l <= 80; l += 9) {
                    for (double len : new double[] {0, 0.3, 4.75, 16, 32}) {
                        yaw = y; luff = l;
                        boolean[] r = pose(len, true, true);
                        all &= r[0] && r[1];
                        n++;
                        if (Math.abs(l) > 1) {
                            oldUp &= pose(len, false, true)[0];
                            oldHang &= pose(len, true, false)[1];
                        }
                    }
                }
            }
        }
        ok(all, "hook upright and plumb below the guide sheave in every pose (" + n + " poses)");
        ok(!oldUp, "without the plumb turn the hook leans with the boom (old behaviour must fail)");
        ok(!oldHang, "hanging along the host's down instead of the world's leaves it off the plumb line");
        // assembly pose: rope 0, level boom -> the hook block's centre is the cell under the head (its seat)
        double[] h0 = CraneHoistMath.hang(0, 0, -1, 0);
        ok(Math.abs(h0[0]) < 1e-12 && Math.abs(h0[1] + 1) < 1e-12 && Math.abs(h0[2]) < 1e-12, "rope 0, level: seat = head - 1 block");
        ok(CraneHoistMath.plumbAngle(1, 0.3, 0.9, 0.1) == 0.0, "a Y axis has nothing to cancel");
        ok(CraneHoistMath.plumbAngle(0, 1, 0, 0) == 0.0, "world up along the axis: 0, no NaN");
        ok(Math.abs(CraneHoistMath.plumbAngle(0, 0, 1, 0)) < 1e-12 && Math.abs(CraneHoistMath.plumbAngle(2, 0, 1, 0)) < 1e-12, "level host: 0");
        ok(CraneHoistMath.clampLength(-3, 0, 16) == 0 && CraneHoistMath.clampLength(40, 0, 16) == 16
                && CraneHoistMath.clampLength(Double.NaN, 0, 16) == 0, "rope length clamped, NaN safe");
        double[] far = CraneHoistMath.hang(99, 0, -1, 0);
        ok(Math.abs(far[1] + CraneHoistMath.PIVOT_DOWN + CraneHoistMath.HANG0 + CraneHoistMath.REACH) < 1e-9, "hang never past REACH");
        ok(Math.abs(CraneHoistMath.PIVOT_DOWN + CraneHoistMath.HANG0 - 1.0) < 1e-12, "sheave + HANG0 = one block");
        // C2 cargo: heading of a frame turned by h about Y (VecHelper sense), and the pinned turn that cancels it
        boolean head = true, cancel = true;
        for (double h = -179; h < 180; h += 13) {
            double[] f = rot(new double[] {0, 0, 1}, h, 1);
            head &= Math.abs(CraneHoistMath.heading(f[0], f[2]) - h) < 1e-9;
            double c = CraneHoistMath.cargoAngle(f[0], f[2]);
            cancel &= near(rot(rot(new double[] {1, 0, 0}, c, 1), h, 1), new double[] {1, 0, 0}, 1e-5)
                    && near(rot(rot(new double[] {0, 0, 1}, c, 1), h, 1), new double[] {0, 0, 1}, 1e-5);
        }
        ok(head, "heading = the frame's turn about Y");
        ok(cancel, "cargo's pinned turn cancels the hook's heading: grabbed blocks keep their world orientation");
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

MUTATIONS = [
    ("plumb sign flipped (x)", "Math.toDegrees(Math.atan2(uz, uy))", "Math.toDegrees(Math.atan2(-uz, uy))"),
    ("plumb sign flipped (z)", "Math.toDegrees(Math.atan2(-ux, uy))", "Math.toDegrees(Math.atan2(ux, uy))"),
    ("plumb ignores the tilt", "return Math.hypot(uy, uz) < 1.0E-9 ? 0.0 : Math.toDegrees(Math.atan2(uz, uy));", "return 0.0;"),
    ("hang without the sheave offset", "return new double[] {dx * k, -PIVOT_DOWN + dy * k, dz * k};", "return new double[] {dx * k, dy * k, dz * k};"),
    ("hang in the head's own down", "return new double[] {dx * k, -PIVOT_DOWN + dy * k, dz * k};", "return new double[] {0, -PIVOT_DOWN - k, 0};"),
    ("rope not clamped", "double k = HANG0 + clampLength(length, 0.0F, REACH);", "double k = HANG0 + length;"),
    ("cargo angle not cancelling", "return (float) -heading(fx, fz);", "return (float) heading(fx, fz);"),
    ("heading axes swapped", "return Math.toDegrees(Math.atan2(fx, fz));", "return Math.toDegrees(Math.atan2(fz, fx));"),
    ("HANG0 off by the sheave", "public static final double HANG0 = 1.0 - PIVOT_DOWN;", "public static final double HANG0 = 1.0;"),
]


def run(src):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        pkg = t / "com/yourname/radaraddon/crane"
        pkg.mkdir(parents=True)
        (pkg / "CraneHoistMath.java").write_text(src, encoding="utf-8")
        (t / "HoistHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-d", str(t / "out"), str(pkg / "CraneHoistMath.java"), str(t / "HoistHarness.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-300:]
        return subprocess.run([java, "-cp", str(t / "out"), "HoistHarness"], capture_output=True, text=True, timeout=120).stdout


res = run(MATH)
if res is None:
    print("skip: no javac/java")
else:
    for line in res.splitlines():
        if line.startswith("FAIL"):
            print("  harness", line)
    check("HARNESS fails=0" in res, "CraneHoistMath harness passes")
    for name, a, b in MUTATIONS:
        check(a in MATH, "mutation site present: " + name)
        out = run(MATH.replace(a, b))
        check(out is not None and "HARNESS fails=0" not in out, "mutation caught: " + name)

# ---- tree wiring (TK-005) ----
check("public static final int KIND_HOIST = 6;" in HUB and "kind != KIND_BOOM && kind != KIND_HOIST && face != null" in HUB,
      "new hub kind 6, never a yaw axis (its cut face is DOWN)")
kof = body(OPS, "public static int kindOf(BlockState state) {")
cut = body(OPS, "public static Direction cutFace(BlockState state) {")
check("CraneBoomHeadBlock.hoists(state)" in kof and "KIND_HOIST" in kof and "CraneBoomHeadBlock.hoists(state)" in cut
      and "return Direction.DOWN;" in cut, "a boom head is a hub only with a hook below it (hook=true), cut face DOWN")
check("|| kind == OrdinanceTelNestHub.KIND_HOIST;" in body(OPS, "static boolean structural(int kind) {"), "spawned like a turret level")
check("public static final int MAX_LEVELS = 7;" in OPS, "levels 5 -> 7: turret, luff, boom, head, hook, cargo")
check("ctrl.hoist() || hoistLevel(p)" in body(OPS, "private static List<ControlledContraptionEntity> aimNodes("),
      "the hook is never an aim axis")
check("boomLevel(nested) || hoistLevel(nested)" in body(OPS, "private static boolean childYawAxis("),
      "a hook level (BearingContraption facing DOWN) is not a yaw child")
brp = body(OPS, "public static void bakeRestPose(")
check("hub.kind == OrdinanceTelNestHub.KIND_HOIST" in brp and "hoistLevel(nested)" in brp, "rest pose ignores the hook")
st = body(OPS, "private static void spawnTel(")
check("ctrl.makeHoist();" in st and "hoistAxis(oc, hub.localPos)" in st and "ctrl.snapTo(hoist ? 0.0F : child.getAngle(1.0F));" in st,
      "spawn: hoist controller, axis across the head, rope fully up")
check("return f.getClockWise().getAxis();" in body(OPS, "static Direction.Axis hoistAxis("), "hoist axis = head facing turned a quarter")
cf = body(OPS, "private static OrdinanceTelNestControl controlFor(")
check("hoistHub(nested) != null" in cf and "c.makeHoist();" in cf, "controlFor binds a hoist (saved rope via makeHoist)")
tk = body(OPS, "public static void tick(OrdinanceTelBlockEntity tel) {")
i_srv, i_pl, i_fs = tk.find("ctrl.holdFrozen();"), tk.find("nested.setAngle(hoistPlumb(host, nested, 1.0F));"), tk.rfind("followSeat(host, nested);")
check(0 <= i_srv < i_pl < i_fs, "plumb turn set every tick on both sides, after the servo, before the seat follows")
check("ctrl.makeHoist();" in tk and "hoistServer(world, host, nested, ctrl);" in tk and "!client && ctrl.hoist()" in tk,
      "late binding + server lowering probe")
hs = body(OPS, "private static void hoistServer(")
check("blockedWhy(world, host, child, new Vec3(0, -1, 0), delta)" in body(OPS, "private static String hoistBlockedWhy(")
      and "hoistBlockedWhy(world, host, child, ctrl, next - len)" in hs and "ctrl.stopHere();" in hs
      and 'warnOnce("hoist tick", t);' in hs, "lowering stops on what is below (world down), failures logged")
check("return blockedWhy(world, host, child, host.applyRotation(" in body(OPS, "static String boomBlockedWhy("),
      "boom probe now shares blockedAlong (same 3x3 face samples)")
ns = body(OPS, "public static Vec3 nestSeat(")
check("hoistHub(hc)" in ns and "parent.reverseRotation(new Vec3(0, -1, 0), partialTicks)" in ns
      and "CraneHoistMath.hang(len, down.x, down.y, down.z)" in ns and "hctrl.lengthAt(partialTicks)" in ns,
      "seat: plumb below the head's sheave by the (interpolated) rope, along the world's down in the host frame")
hp = body(OPS, "static float hoistPlumb(")
check("host.reverseRotation(new Vec3(0, 1, 0), partialTicks)" in hp and "VecHelper.rotate(new Vec3(0, 1, 0), a, ax)" in hp,
      "plumb from the host's pose, sense-checked against Create's VecHelper.rotate")
dh = body(OPS, "public static void driveHoists(")
check("ctrl.hoist()" in dh and "dir > 0 ? ctrl.min() : dir < 0 ? ctrl.max() : ctrl.angle()" in dh, "raise = haul in (min), lower = pay out")
check("ctrl.boom()" in body(OPS, "public static void driveBooms(") and "ctrl.luff()" in body(OPS, "public static void driveLuffs("),
      "boom / luff keys do not move the hook")
check(OPS.count("new OrdinanceTelNestControl(") == 4, "still the four controller construction sites (TK-005)")
# ---- controller ----
check("public boolean linear() {" in CTRL and "return boom() || hoist;" in CTRL, "linear = boom or hoist")
ts = body(CTRL, "public void tickServo() {")
check("prevAngle = angle;" in ts and "if (linear()) {" in ts and "hoist ? null : entity.get()" in ts,
      "hoist servo in blocks, never writes the entity's (plumb) angle")
check("if (hoist) {" in body(CTRL, "public void holdFrozen() {"), "holdFrozen leaves the plumb angle alone")
sv = body(CTRL, "public CompoundTag save() {")
check('static final String NBT_HOIST_LEN = "TelHoistLen";' in CTRL and "t.putFloat(NBT_HOIST_LEN, angle);" in sv,
      "rope length saved with the child (new key TelHoistLen)")
mh = body(CTRL, "public void makeHoist() {")
check("savedLength" in mh and "CraneHoistMath.REACH" in mh and "CraneHoistMath.DEFAULT_MAX" in mh, "makeHoist: saved rope, limits [0,16] of 32")
check("savedLength = nbt.getFloat(NBT_HOIST_LEN);" in CTRL and "savedLength = t.getFloat(NBT_HOIST_LEN);" in CTRL,
      "saved rope survives a controller made before it knew it is a hoist")
check("linear() ? Math.abs(angle - s[1])" in CTRL and "linear() ? TelescopicBoomMath.RESNAP : resnap" in CTRL,
      "client resync in blocks (0.25), not 12 deg")
# ---- seat keys / protocol ----
check("HOIST_UP = 9, HOIST_DOWN = 10, HOIST_HOLD = 11;" in GUN and "HOOK_TOGGLE = 12;" in GUN
      and "OrdinanceTelNestOps.driveHoists(root, dir);" in GUN and "OrdinanceTelNestOps.driveHoists(parent, 0);" in GUN,
      "seat actions 9/10/11 (+12 reserved), timeout stop")
check('PROTOCOL = "13"' in EXT, "ext protocol 12 -> 13")
check("KeyBindings.TEL_HOIST_UP.isDown()" in GCL and "hoist(mc, t);" in GCL and "event.register(TEL_HOIST_UP);" in KEYS
      and "GLFW.GLFW_KEY_R" in KEYS and "event.register(TEL_HOIST_DOWN);" in KEYS, "R / L keys, held + refreshed")
# ---- rope ----
hr = body(REN, "private static void hoistRopes(")
check("hoistRopes(be, levels, pt, ms, buffers);" in REN and "OrdinanceTelNestOps.hoistHub(n)" in hr
      and "host.toGlobalVector(" in hr and "n.toGlobalVector(" in hr and "cable(vc, ms.last().pose(), be, top, bottom, origin, SOCKET_B);" in hr,
      "hoist rope from the head's sheave (host) to the hook top (hook level), socket only at the hook")
# ---- blocks / resources ----
check("BooleanProperty.create(\"hook\")" in HEAD and "dir == Direction.DOWN" in HEAD and "CraneHookBlock.isHook(neighbor)" in HEAD
      and "getStateForPlacement" in HEAD, "head's hook flag follows the block below")
check('"crane_hook", com.yourname.radaraddon.crane.CraneHookBlock::new' in MOD and "EntityBlock" not in HOOK, "new block / item crane_hook, no BE")
hb = json.loads((RES / "assets/radaraddon/blockstates/crane_boom_head.json").read_text(encoding="utf-8"))
check(len(hb["variants"]) == 8 and all("hook=" in k and "facing=" in k for k in hb["variants"]), "head blockstate: full keys, 8 variants")
kb = json.loads((RES / "assets/radaraddon/blockstates/crane_hook.json").read_text(encoding="utf-8"))
check(len(kb["variants"]) == 4, "hook blockstate: 4 facings")
for p in ("assets/radaraddon/models/block/crane_hook.json", "assets/radaraddon/models/item/crane_hook.json",
          "assets/radaraddon/textures/block/crane_hook_plate.png", "data/radaraddon/loot_tables/blocks/crane_hook.json",
          "data/radaraddon/recipes/crane_hook.json"):
    check((RES / p).exists(), "resource " + p)
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    for k in ("block.radaraddon.crane_hook", "radaraddon.crane_hook.tooltip", "key.radaraddon.tel_hoist_up", "key.radaraddon.tel_hoist_down"):
        check(k in d, f"{lang} {k}")


def boxes(model):
    return {el["name"]: (el["from"], el["to"]) for el in model["elements"]}


def overlap(a, b):
    return all(a[0][i] < b[1][i] and b[0][i] < a[1][i] for i in range(3))


def num(name):
    m = re.search(name + r" = ([0-9.]+) / 16\.0", MATH)
    return float(m.group(1)) if m else None


hm = boxes(json.loads((RES / "assets/radaraddon/models/block/crane_boom_head.json").read_text(encoding="utf-8")))
gs = [v for k, v in hm.items() if k.startswith("guide sheave")]
cy = (min(b[0][1] for b in gs) + max(b[1][1] for b in gs)) / 2 if gs else None
cz = (min(b[0][2] for b in gs) + max(b[1][2] for b in gs)) / 2 if gs else None
rad = (max(b[1][1] for b in gs) - min(b[0][1] for b in gs)) / 2 if gs else None
check(gs and cy == 8 - num("PIVOT_DOWN") and cz == 8 and rad == num("SHEAVE_RADIUS"),
      f"guide sheave in the model where the rope leaves it (centre y {cy} z {cz}, r {rad})")
clash = [(g, k) for g, gv in hm.items() if g.startswith("guide sheave") for k, kv in hm.items()
         if (k.startswith("drum") or k.startswith("tie") or k.startswith("plate")) and overlap(gv, kv)]
check(not clash, f"guide sheave clear of the drum, ties and plates: {clash}")
ax = hm.get("guide axle")
check(ax and ax[0][0] <= 3 and ax[1][0] >= 13, "sheave axle pin reaches both side plates (joined, not floating)")
km = boxes(json.loads((RES / "assets/radaraddon/models/block/crane_hook.json").read_text(encoding="utf-8")))
top = max(v[1][1] for v in km.values())
check(top == 8 + num("HOOK_TOP"), f"hook top (y {top}) is where the rope's socket meets it (HOOK_TOP)")
check(all(-16 <= c <= 32 for v in km.values() for c in v[0] + v[1]), "hook model inside Minecraft's ranges")
sh = re.search(r"Block\.box\(4, 7, 4, 12, 15, 12\), Block\.box\(7, 1, 4, 9, 7, 9\)", HOOK)
check(sh is not None and max(v[1][1] for k, v in km.items() if k != "crosshead") <= 15, "collision shape matches the model")
# the plumb rope must not run through the boom behind the head (user 11-03: "穿模了"): head frame, boom behind along -f,
# rope from the sheave straight down; distance from the boom axis at s blocks behind the head centre = PIVOT_DOWN + s/tan
import math
worst_in = worst_out = 9.0
for deg in range(1, 81):
    t = math.tan(math.radians(deg))
    for k in range(0, 200):
        s_ = 0.5 + k * 0.05
        d = num("PIVOT_DOWN") / 16 + s_ / t
        worst_in, worst_out = min(worst_in, d - 7 / 16), min(worst_out, d - 8 / 16)
check(worst_in >= 0, f"rope clear of the inner section (7 px half width) up to 80 deg luff (margin {worst_in * 16:.2f} px)")
check(worst_out >= -0.125 / 16, f"rope at most 1/8 px into a retracted outer section at 80 deg (margin {worst_out * 16:.2f} px)")
# ---- C2 cargo grab / release ----
CARGO = (J / "ordnance/OrdinanceTelCargoOps.java").read_text(encoding="utf-8")
INTER = (J / "crane/CraneHookInteraction.java").read_text(encoding="utf-8")


def mbody(src, sig):
    """Method body for 4-space indented files."""
    return src.split(sig, 1)[1].split("\n    }\n", 1)[0] if sig in src else ""


pu = mbody(CARGO, "static void pickUp(")
check("VS2ReflectionHelper.isLiveMinecraftLevel(world)" in pu and "world.isClientSide()" in pu, "server, live levels only (no FakeLevel)")
check("OrdinanceTelNestOps.levelOf(node) + 1 > OrdinanceTelNestOps.MAX_LEVELS" in pu and "MAX_CARGO_BLOCKS" in pu,
      "level cap and 1024-block cap")
i_brk, i_rm = pu.find("new BlockEvent.BreakEvent(world, w, world.getBlockState(w), p)"), pu.find("load.removeBlocksFromWorld(world, BlockPos.ZERO);")
check(0 <= i_brk < i_rm and "w.equals(tel.getBlockPos())" in pu and pu[i_brk:i_rm].count("return;") >= 1,
      "every grabbed block posted as a break by the player before anything is removed; never the crane's base; one refusal stops all")
check("CraneHoistMath.cargoAngle(fwd.x, fwd.z)" in pu and "OrdinanceTelNestControl.cargo(" in pu and "cargo.setRotationAxis(Direction.Axis.Y);" in pu
      and "OrdinanceTelNestOps.adoptCargo(node, cargo, ctrl, hook, hookWorld, world);" in pu,
      "cargo level: Y axis pinned to cancel the hook's heading, hung under the hook as the next level")
rl = mbody(CARGO, "static void release(")
i_land, i_drop = rl.find("String refusal = landing(world, cells, p);"), rl.find("OrdinanceTelNestOps.dropLevel(cargo, r, anchor);")
check(0 <= i_land < i_drop and "if (refusal != null) {" in rl[i_land:i_drop], "release: every landing cell checked before anything is placed")
check("CraneHoistMath.heading(fwd.x, fwd.z)" in rl and "OrdinanceTelNestOps.quarter(Direction.Axis.Y" in rl, "put down turned to the nearest quarter")
ld = mbody(CARGO, "static String landing(")
check("world.isOutsideBuildHeight(w)" in ld and "canBeReplaced()" in ld and "VsPhysics.allShips(world)" in ld
      and "new BlockEvent.EntityPlaceEvent(snap" in ld, "landing: in the world, free, not on a VS ship, placeable by the player")
dl = body(OPS, "static void dropLevel(")
check("FLATTENING.add(n);" in dl and "park(n, r, anchor);" in dl and "n.disassemble();" in dl and "FLATTENING.remove(n);" in dl
      and 'warnOnce("release cargo", t);' in dl, "drop: bake, place, disassemble under the flatten guard; failures logged")
ad = body(OPS, "static void adoptCargo(")
check("bindNest(host.getContraption(), cargo" in ad and "cargo.startRiding(host, true);" in ad, "cargo recorded like any level (reload re-rides it)")
check('static final String NBT_CARGO = "TelCargo";' in CTRL and "t.putBoolean(NBT_CARGO, true);" in CTRL
      and "this.yawAxis = yawAxis && !cargo;" in CTRL and "public static OrdinanceTelNestControl cargo(" in CTRL,
      "cargo flag saved (new key TelCargo), never a yaw axis, angle pinned by its limits")
check("ctrl.cargo()" in body(OPS, "private static List<ControlledContraptionEntity> aimNodes("), "cargo never aimed")
allj = "".join(f.read_text(encoding="utf-8") for f in J.rglob("*.java") if f.name != "OrdinanceTelNestControl.java")
check(allj.count("new OrdinanceTelNestControl(") == 4, "no controller built outside the four OPS sites (cargo uses the factory)")
check("RadarAddonMod.CRANE_HOOK.get()" in OPS and "new com.yourname.radaraddon.crane.CraneHookInteraction()" in OPS
      and "CraneRopeOps.clickHook(sp, contraptionEntity, localPos);" in INTER, "right click on a hook in a structure: rope rules, C2 grab as the fallback (LIFT)")
check("OrdinanceTelCargoOps.toggle(root, p);" in GUN and "HOOK_GAP" in GUN and "KeyBindings.TEL_HOOK_TOGGLE.consumeClick()" in GCL
      and "event.register(TEL_HOOK_TOGGLE);" in KEYS and "GLFW.GLFW_KEY_M" in KEYS, "seat: M, one press one toggle (action 12)")
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    keys = ["key.radaraddon.tel_hook_toggle"] + [f"message.radaraddon.crane_hook.{k}" for k in
            ("picked", "released", "no_hook", "nothing", "too_big", "too_deep", "tilted", "blocked", "protected", "ship")]
    check(all(k in d for k in keys), f"{lang}: hook key and messages")
    check(all(f'"crane_hook.{k}"' in CARGO or f'say(p, "{k}")' in CARGO or k in ("blocked", "ship", "protected")
              for k in ("picked", "released", "no_hook", "nothing", "too_big", "too_deep", "tilted")), "every message key is used")
check((ROOT / "docs/ai/tasks/2026-11-03-crane-hook.md").exists(), "task card BOOM-3")

print(f"test_crane_hook: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
