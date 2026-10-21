"""Tower / gantry cranes, phase 1 (docs/ai/tasks/2026-10-21-cranes.md): linear levels of the turret tree, drive blocks,
crane keys, cable. Source / resource contracts + numeric checks (no game here).
Run: python tools/ai/test_cranes.py
"""
from pathlib import Path
import json
import random
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
A = ROOT / "src/main/resources/assets/radaraddon"
D = ROOT / "src/main/resources/data/radaraddon"
OPS = (J / "ordnance/OrdinanceTelNestOps.java").read_text(encoding="utf-8")
CTRL = (J / "ordnance/OrdinanceTelNestControl.java").read_text(encoding="utf-8")
GUN = (J / "ordnance/OrdinanceTelGunner.java").read_text(encoding="utf-8")
CLI = (J / "client/TelGunnerClient.java").read_text(encoding="utf-8")
REN = (J / "client/OrdinanceTelRenderer.java").read_text(encoding="utf-8")
MOD = (J / "RadarAddonMod.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(src, head):
    return src.split(head)[1].split("\n\t}\n")[0]


# 1. blocks and resources
for bid, cls in (("crane_trolley_drive", "CraneTrolleyDriveBlock"), ("crane_hoist", "CraneHoistBlock")):
    check(f'"{bid}"' in MOD and f"crane.{cls}::new" in MOD, f"{bid} registered")
    bs = json.loads((A / f"blockstates/{bid}.json").read_text(encoding="utf-8"))
    check(all(v["model"] == f"radaraddon:block/{bid}" for v in bs["variants"].values()), f"{bid} blockstate -> model")
    check((A / f"models/block/{bid}.json").exists() and (A / f"models/item/{bid}.json").exists(), f"{bid} block + item model")
    check(json.loads((D / f"loot_tables/blocks/{bid}.json").read_text())["pools"][0]["entries"][0]["name"] == f"radaraddon:{bid}", f"{bid} drops itself")
tbs = json.loads((A / "blockstates/crane_trolley_drive.json").read_text())["variants"]
check(len(tbs) == 8 and all(k.startswith("facing=") and "vertical_direction=" in k for k in tbs), "trolley variants use the real property names (facing, vertical_direction)")
check(len(json.loads((A / "blockstates/crane_hoist.json").read_text())["variants"]) == 6, "hoist six facings")
for lang in ("zh_cn", "en_us"):
    d = json.loads((A / f"lang/{lang}.json").read_text(encoding="utf-8"))
    check(all(k in d for k in ("block.radaraddon.crane_trolley_drive", "block.radaraddon.crane_hoist", "message.radaraddon.tel_crane.on")), f"{lang} strings")
tdb = (J / "crane/CraneTrolleyDriveBlock.java").read_text(encoding="utf-8")
check("VERTICAL_DIRECTION" in tdb and "HORIZONTAL_FACING" in tdb and "getClockWise()" in tdb, "trolley: attach up/down, travel horizontal, wrench turns travel")

# 2. linear levels in the tree
check("KIND_LINEAR = 4" in (J / "ordnance/OrdinanceTelNestHub.java").read_text(encoding="utf-8"), "linear hub kind")
check("return kind != KIND_LINEAR && face != null" in (J / "ordnance/OrdinanceTelNestHub.java").read_text(encoding="utf-8"), "a hoist facing down is not a yaw hub")
check(OPS.count("structural(hub.kind)") >= 7, "every structure-hub branch accepts linear hubs")
st = OPS.split("private static void spawnTel(")[1].split("\n\t}\n")[0]
check("if (hub.kind != OrdinanceTelNestHub.KIND_LINEAR) {" in st and "child.setRotationAxis(hub.face.getAxis());" in st, "linear level keeps a null rotation axis")
check("new OrdinanceTelNestControl(tel.getBlockPos(), hub.yawAxis(), hub.nbt, travel)" in st, "linear controller knows its travel")
check("min = 0.0F;" in CTRL and "max = LINEAR_MAX;" in CTRL and "this.yawAxis = travel == null && !cargo && yawAxis;" in CTRL, "linear defaults 0..24 blocks, never a yaw servo")
ns = OPS.split("public static Vec3 nestSeat(")[1].split("\n\t}\n")[0]
check("getAngle(partialTicks)" in ns and "travel.getNormal()" in ns, "linear seat slides along travel (interpolated)")
pl = OPS.split("private static void place(")[1].split("\n\t}\n")[0]
check("seat.relative(travel, Math.round(" in pl, "flatten rounds the travel offset to blocks")
check("ctrl.linear() ||" in OPS.split("private static List<ControlledContraptionEntity> aimNodes(")[1][:600], "turret aim never drives a crane level")
check("cutFace(info.state()) == d" in OPS, "client finds the hub next to the seat (no hub record on the client)")

# 3. crane keys
check("CRANE_INPUT = 3" in GUN and "INPUT_TIMEOUT" in GUN and "now - in[1] > INPUT_TIMEOUT" in GUN, "keys time out (lost packet stops the crane)")
dl = GUN.split("private static void driveLevel(")[1].split("\n    }\n")[0]
check("(last != null && last == dir)" in dl and "ctrl.max() : dir < 0 ? ctrl.min() : ctrl.angle()" in dl, "a press sends the far limit, a release the current position")
check("keyJump" in CLI and "keySprint" in CLI and "KEEP_ALIVE" in CLI and "CRANE_INPUT, mask" in CLI, "client sends the key mask on change + keep-alive")
check('PROTOCOL = "6"' in (J / "network/ExtNetwork.java").read_text(encoding="utf-8"), "ext protocol 6 (packet gained arg)")


def mapping(root_free, horiz, vert_down, mask):
    """Port of OrdinanceTelGunner.driveCrane's key routing: returns {target: dir}."""
    ax = lambda p, m: 1 if mask & p and not mask & m else -1 if mask & m and not mask & p else 0
    lat, lon, up = ax(4, 8), ax(1, 2), ax(16, 32)
    out, nxt = {}, 0
    if root_free:
        out["root"] = lat
    elif horiz:
        out[horiz[0]] = lat
        nxt = 1
    if nxt < len(horiz):
        out[horiz[nxt]] = lon
    if vert_down is not None:
        out["hoist"] = -up if vert_down else up
    return out


tower = mapping(True, ["trolley"], True, 4 | 1 | 16)
check(tower == {"root": 1, "trolley": 1, "hoist": -1}, "tower: A slews, W runs the trolley out, Space raises the hook (offset down shrinks)")
gantry = mapping(False, ["bridge", "trolley"], True, 8 | 2 | 32)
check(gantry == {"bridge": -1, "trolley": -1, "hoist": 1}, "gantry: D moves the bridge, S the trolley, Ctrl lowers the hook")

# 4. flatten with travel: blocks land where the snapped live pose shows them
ok = True
rnd = random.Random(5)
for _ in range(300):
    travel = rnd.choice([(1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, -1, 0)])
    off = rnd.uniform(0, 24)
    seat = tuple(rnd.randint(-3, 3) for _ in range(3))
    host_at = tuple(rnd.randint(-40, 40) for _ in range(3))
    k = rnd.randint(0, 3)  # host turned about Y by k quarters
    c, s = [1, 0, -1, 0][k], [0, 1, 0, -1][k]
    R = lambda v: (c * v[0] + s * v[2], v[1], -s * v[0] + c * v[2])
    p = tuple(rnd.randint(-3, 3) for _ in range(3))
    n = round(off)
    live = tuple(h + q for h, q in zip(host_at, R(tuple(a + t * n + b for a, t, b in zip(seat, travel, p)))))
    anchor = tuple(h + q for h, q in zip(host_at, R(tuple(a + t * n for a, t in zip(seat, travel)))))
    flat = tuple(a + q for a, q in zip(anchor, R(p)))
    ok &= live == flat
check(ok, "flatten of a linear level under a turned host matches the snapped live pose")

# 5. cable
check("OrdinanceTelNestOps.cable(n, pt)" in REN and "entityCutoutNoCull(CABLE)" in REN and "CABLE_U1 = 3.0F / 16.0F" in REN,
      "cables drawn for every linear level (chain links are u 0..3 px)")
cb = OPS.split("public static Vec3[] cable(")[1].split("\n\t}\n")[0]
check("host.toGlobalVector(VecHelper.getCenterOf(hub), partialTicks)" in cb and "c.getAngle(partialTicks)" in cb, "cable from the drive block to the moving anchor")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} cranes {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
