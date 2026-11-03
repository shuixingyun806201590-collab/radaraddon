"""Boom luff hinge (PL-011 变幅铰座, user 11-03: "a block that raises / lowers the boom"): a hub of the turret tree
(KIND_LUFF) whose next level turns about the hinge's horizontal axis like a wall-mounted turret, but is never an aim
axis - only GUI / CC / the seat's luff keys (ext protocol 12) drive it.
Covers: which way is "up" for any hinge facing, boom side and host yaw (numeric, mirrors luffUpSign), source contracts
(hub kind, structural sites, aim / rest-pose exclusions, late binding, defaults, keys, timeout, GUI, resources).
No game here: compile pending (Grok 4.6). Run: python tools/ai/test_boom_luff.py
"""
from pathlib import Path
import json
import math
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
OPS = (J / "ordnance/OrdinanceTelNestOps.java").read_text(encoding="utf-8")
CTRL = (J / "ordnance/OrdinanceTelNestControl.java").read_text(encoding="utf-8")
HUB = (J / "ordnance/OrdinanceTelNestHub.java").read_text(encoding="utf-8")
GUN = (J / "ordnance/OrdinanceTelGunner.java").read_text(encoding="utf-8")
GCL = (J / "client/TelGunnerClient.java").read_text(encoding="utf-8")
KEYS = (J / "client/KeyBindings.java").read_text(encoding="utf-8")
EXT = (J / "network/ExtNetwork.java").read_text(encoding="utf-8")
BLOCK = (J / "crane/BoomLuffHingeBlock.java").read_text(encoding="utf-8")
MOD = (J / "RadarAddonMod.java").read_text(encoding="utf-8")
NDATA = (J / "menu/OrdinanceTelNestData.java").read_text(encoding="utf-8")
MENU = (J / "menu/OrdinanceTelMenu.java").read_text(encoding="utf-8")
SCR = (J / "client/screen/OrdinanceTelScreen.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(src, head):
    return src.split(head)[1].split("\n\t}\n")[0] if head in src else ""


# ---- which way is up (mirrors luffUpSign: sign of (axis_world x arm_world).y) -------------------------------------------
def rot(axis, deg, v):
    r = math.radians(deg)
    c, s = math.cos(r), math.sin(r)
    x, y, z = v
    if axis == "x":
        return (x, y * c - z * s, y * s + z * c)
    if axis == "y":
        return (x * c + z * s, y, -x * s + z * c)
    return (x * c - y * s, x * s + y * c, z)


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


AX = {"north": "z", "south": "z", "east": "x", "west": "x"}
UNIT = {"x": (1, 0, 0), "y": (0, 1, 0), "z": (0, 0, 1)}
ok_all, cases = True, 0
for facing, ax in AX.items():
    # the boom arm lies in the plane perpendicular to the hinge axis, horizontal at angle 0
    for arm in ([(1, 0, 0), (-1, 0, 0)] if ax == "z" else [(0, 0, 1), (0, 0, -1)]):
        for host_yaw in (0, 37, 90, 200):
            sign = 1 if cross(rot("y", host_yaw, UNIT[ax]), rot("y", host_yaw, arm))[1] > 0 else -1
            # turn the child by +5 deg about its own axis, then the host yaw: does the arm tip go up?
            tip = rot("y", host_yaw, rot(ax, 5 * sign, arm))
            ok_all &= tip[1] > 0
            cases += 1
check(ok_all, f"luffUpSign: a positive step times the sign raises the boom for every facing / arm side / host yaw ({cases})")
# without the sign, half the cases would lower the boom on "up"
wrong = sum(1 for facing, ax in AX.items() for arm in ([(1, 0, 0), (-1, 0, 0)] if ax == "z" else [(0, 0, 1), (0, 0, -1)])
            if rot(ax, 5, arm)[1] < 0)
check(wrong == 4, "a fixed +angle = up would lower the boom in half of the builds (why the sign exists)")

# ---- luff about the pin (hinge front-top edge) = own turn about the seat + seat swung round the pin ------------------
import random
rnd = random.Random(3)
worst = 0.0
for _ in range(500):
    ax = rnd.choice("xyz")
    ang = rnd.uniform(-90, 90)
    hinge = (rnd.randint(-5, 5) + 0.5, rnd.randint(-5, 5) + 0.5, rnd.randint(-5, 5) + 0.5)
    fdir = rnd.choice([(1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1)])
    seat = tuple(h + d for h, d in zip(hinge, fdir))
    pin = tuple(h + 0.5 * d + (0.5 if i == 1 else 0) for i, (h, d) in enumerate(zip(hinge, fdir)))
    arm = tuple(s_ - p for s_, p in zip(seat, pin))  # luffArm: 0.5 f - 0.5 up
    local = (rnd.uniform(-4, 4), rnd.uniform(-4, 4), rnd.uniform(-4, 4))
    swung = tuple(s_ - a + r for s_, a, r in zip(seat, arm, rot(ax, ang, arm)))
    got = tuple(a + b for a, b in zip(swung, rot(ax, ang, local)))
    rel = tuple(s_ + l - p for s_, l, p in zip(seat, local, pin))
    want = tuple(p + r for p, r in zip(pin, rot(ax, ang, rel)))
    worst = max(worst, max(abs(a - b) for a, b in zip(got, want)))
check(worst < 1e-9, f"seat swing + own turn = turn about the pin (500 random poses, max err {worst:.1e})")

# raising never cuts back into the hinge: with the pin on the front-top edge, every point of the root block stays in
# front of the hinge face for any raise 0..90 (boom along -z, hinge cell z in [0, 1], pin at y 1, z 0; raise = tip up)
def raise_(p, deg):
    r = math.radians(deg)
    y, z = p[1] - 1.0, p[2]
    return (p[0], 1.0 + y * math.cos(r) - z * math.sin(r), y * math.sin(r) + z * math.cos(r))
worst_back = -1.0
for deg in range(0, 91, 5):
    for y in (0.0, 0.25, 0.5, 0.75, 1.0):
        for z in (0.0, -0.25, -0.5, -0.75, -1.0):
            worst_back = max(worst_back, raise_((0, y, z), deg)[2])
check(worst_back <= 1e-9, f"raising 0..90 deg keeps the boom root in front of the hinge (max {worst_back:.3f})")
def raise_about(p, piv, deg):
    r = math.radians(deg)
    y, z = p[1] - piv[0], p[2] - piv[1]
    return (piv[0] + y * math.cos(r) - z * math.sin(r), piv[1] + y * math.sin(r) + z * math.cos(r))
old_back = max(raise_about((0, 1.0, 0.0), (0.5, 0.5), d)[1] for d in range(0, 91, 5))
check(old_back > 0.2, f"the old hinge-centre pivot swept the root's top-back corner {old_back:.2f} into the hinge (the user's close-up)")

# quarter turns about the edge pin land the root on whole blocks (flatten)
ok_grid = True
for k in range(4):
    for f in ((0, 0, -1), (0, 0, 1), (1, 0, 0), (-1, 0, 0)):
        arm = (0.5 * f[0], -0.5, 0.5 * f[2])
        axis = "x" if f[0] == 0 else "z"
        r = rot(axis, 90 * k, arm)
        ok_grid &= all(abs((a - b) - round(a - b)) < 1e-9 for a, b in zip(r, arm))
check(ok_grid, "flatten: a quarter turn of the half-block arm is a whole-block shift")

# ---- source contracts -------------------------------------------------------------------------------------------------
check("KIND_LUFF = 5" in HUB, "hub kind 5")
check("BoomLuffHingeBlock.isHinge(state)" in body(OPS, "public static Direction cutFace(BlockState state) {")
      and "OrdinanceTelNestHub.KIND_LUFF" in body(OPS, "public static int kindOf(BlockState state) {"), "hinge is a hub, cut face = FACING")
check("kind == OrdinanceTelNestHub.KIND_LUFF" in body(OPS, "static boolean structural(int kind) {"), "spawn / peel sites take hinges like turrets")
st = body(OPS, "private static void spawnTel(")
check("hub.kind == OrdinanceTelNestHub.KIND_LUFF" in st and "ctrl.makeLuff();" in st
      and "hub.kind == OrdinanceTelNestHub.KIND_LUFF ? luffAxis(hub.face) : hub.face.getAxis()" in st,
      "a hinge's level turns about the pin (horizontal, across the boom) and is marked luffing")
ns = body(OPS, "public static Vec3 nestSeat(")
check("luffFace(lc)" in ns and "luffArm(luff)" in ns and "VecHelper.rotate(d, lc.getAngle(partialTicks), lc.getRotationAxis())" in ns,
      "luff level: the seat swings round the pin, so the boom turns about the pin")
check("add(0.0, -0.5, 0.0)" in body(OPS, "public static Vec3 luffArm(Direction face) {"), "the pin is the hinge's front-top edge")
st2 = body(OPS, "private static void spawnTel(")
check("luffUpSign(child)" in st2 and "LUFF_DOWN" in st2, "fresh hinge: 80 deg up, 10 deg down, per build")
pl = body(OPS, "private static void place(")
check("luffFace(lc)" in pl and "luffArm(luff)" in pl and "Math.round(rd.x - d.x)" in pl, "flatten: a luff level lands where its swung seat is")
check("luffHub(nested) != null" in body(OPS, "private static OrdinanceTelNestControl controlFor(") and "c.makeLuff();" in OPS,
      "reloaded / client-made controllers turn luffing too")
check("ctrl.makeLuff();" in body(OPS, "public static void tick(OrdinanceTelBlockEntity tel) {"), "late client binding")
check("ctrl.luff() || luffLevel(p)" in body(OPS, "private static List<ControlledContraptionEntity> aimNodes("), "aim never drives a hinge")
rp = body(OPS, "public static void bakeRestPose(")
check("KIND_LUFF" in rp and "luffLevel(nested)" in rp, "rest pose ignores hinges")
check(OPS.count("new OrdinanceTelNestControl(") == 4, "still the four controller construction sites (TK-005)")
dl = body(OPS, "public static void driveLuffs(")
check("luffUpSign(c)" in dl and "ctrl.max()" in dl and "ctrl.min()" in dl and "ctrl.setTarget(ctrl.angle())" in dl, "keys: up / down to the right limit, hold here")
us = body(OPS, "static int luffUpSign(")
check("axis.cross(arm).y" in us and "host.applyRotation(" in us, "up = sign of (world axis x world arm).y")
mk = body(CTRL, "public void makeLuff() {")
check("LUFF_SLEW" in mk and "-LUFF_LIMIT, LUFF_LIMIT" in mk and "min == -180.0F && max == 180.0F" in mk,
      "defaults +-80 deg, 15 deg/s, saved values kept")
check("LUFF_UP = 6, LUFF_DOWN = 7, LUFF_HOLD = 8" in GUN and 'PROTOCOL = "12"' in EXT, "luff actions 6/7/8 on ext protocol 12")
act = body(GUN, "public static void action(ServerPlayer p, int action) {")
check("driveLuffs(root, dir)" in act and "root(p.getVehicle())" in act, "luff keys only reach the structure the sender rides")
check("driveLuffs(parent, 0)" in GUN and "LUFF_KEY" in body(GUN, "public static void tick(OrdinanceTelBlockEntity tel) {"),
      "server stops the hinges when the held key stops refreshing")
check("TEL_LUFF_UP.isDown()" in GCL and "LUFF_HOLD" in GCL and "BOOM_REFRESH" in body(GCL, "private static void luff(Minecraft mc, long t) {"),
      "client: press / refresh while held / release = hold")
check("GLFW.GLFW_KEY_RIGHT" in KEYS and "GLFW.GLFW_KEY_LEFT" in KEYS and "event.register(TEL_LUFF_UP);" in KEYS
      and "event.register(TEL_LUFF_DOWN);" in KEYS, "keys registered (Right / Left by default, rebindable)")
check("nestLuff(tel, nestLocal) ? 3" in NDATA and "YAW_AXIS) == 3" in MENU and "menu.luff()" in SCR, "GUI: hinge flagged in the axis slot (3), labelled")
check("HORIZONTAL_FACING" in BLOCK and "getHorizontalDirection()" in BLOCK and "getClockWise()" in BLOCK, "horizontal hinge axis; wrench turns it")
check('"boom_luff_hinge", com.yourname.radaraddon.crane.BoomLuffHingeBlock::new' in MOD and "BOOM_LUFF_HINGE_BE" in MOD, "new block / item / block entity IDs")
check("RadarAddonMod.BOOM_LUFF_HINGE.get()" in body(OPS, "public static void boot() {"), "hinge in a structure: right click assembles / opens GUI")
bs = json.loads((RES / "assets/radaraddon/blockstates/boom_luff_hinge.json").read_text(encoding="utf-8"))
check(len(bs["variants"]) == 4, "blockstate: 4 horizontal facings")
m = json.loads((RES / "assets/radaraddon/models/block/boom_luff_hinge.json").read_text(encoding="utf-8"))
check(len(m["elements"]) >= 4 and all(0 <= u <= 16 for el in m["elements"] for fc in el["faces"].values() for u in fc["uv"]),
      "hinge model: several parts; UVs inside the texture")
els = {el["name"]: el for el in m["elements"]}
check(all(-16 <= v <= 32 for el in m["elements"] for v in el["from"] + el["to"]), "model elements inside Minecraft's -16..32 range")
pin = els.get("pin")
check(pin is not None and pin["from"][1] + pin["to"][1] == 32 and pin["from"][2] + pin["to"][2] == 0
      and pin["to"][0] - pin["from"][0] >= 16, "the pin runs across the boom on the hinge's front-top edge (y 16, z 0)")
ew, ee = els.get("ear west"), els.get("ear east")
check(ew is not None and ee is not None and ew["to"][0] <= 0 and ee["from"][0] >= 16 and ew["from"][2] < 0,
      "clevis ears just outside the boom's width, reaching forward along its foot")
check(all(el["from"][2] >= 3 for n, el in els.items() if not n.startswith("ear") and n != "pin"),
      "pedestal stays behind the face (the root never sweeps back into it)")
for p in ("assets/radaraddon/models/item/boom_luff_hinge.json", "assets/radaraddon/textures/block/telescopic_boom_hinge_plate.png",
          "data/radaraddon/loot_tables/blocks/boom_luff_hinge.json", "data/radaraddon/recipes/boom_luff_hinge.json"):
    check((RES / p).exists(), "resource " + p)
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    for k in ("block.radaraddon.boom_luff_hinge", "radaraddon.boom_luff_hinge.tooltip", "gui.radaraddon.boom_luff_hinge.axis",
              "key.radaraddon.tel_luff_up", "key.radaraddon.tel_luff_down"):
        check(k in d, f"{lang} {k}")

print(f"test_boom_luff: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
