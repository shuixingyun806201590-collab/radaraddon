"""Campaign arrivals (user 10-22: "战区里的ai 目前更像是刷出来的 ... 不像是长途奔袭来的 而且确认一下导弹船是否真的会刷").

- Template lookup only searched TAOV's five built-in lists; this mod's own pool (ai_vehicles/bundled.json: noxes-FOX2/3,
  il-28 variants, rseji-AGM, xgetl) is a list of its own. 10-21 logs: "TAOV blueprint default:noxes-FOX2 not found".
- Ships were placed on the sea with no distance check: within `materialize` of a player they became real on the spot.
- Virtual aircraft waiting for a live slot orbited the player on the standoff ring and came in from any bearing.
Source contracts + the hold-point geometry (no game here). Run: python tools/ai/test_campaign_arrival.py
"""
from pathlib import Path
import math
import sys

ROOT = Path(__file__).resolve().parents[2]
C = ROOT / "src/main/java/com/yourname/radaraddon/campaign"
BODIES = (C / "CampaignBodies.java").read_text(encoding="utf-8")
TERRAIN = (C / "CampaignTerrain.java").read_text(encoding="utf-8")
RUNTIME = (C / "CampaignRuntime.java").read_text(encoding="utf-8")
BUNDLED = (ROOT / "src/main/resources/data/radaraddon/ai_vehicles/bundled.json").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


# 1. templates from this mod's own pool are found
find = BODIES.split("public static AIVehicleUnit find(String key){")[1].split("\n    }\n")[0]
check(find.index("AIVehicleUnitList.COMMON_AIRCRAFT") < find.index("AIVehicleUnitList.view()"), "TAOV lists first, then every list")
check("key.equals(u.namespace+\":\"+u.name)" in find.split("AIVehicleUnitList.view()")[1], "same exact key match in the fallback")
check("catch(RuntimeException ignored)" in find and find.rstrip().endswith("return null;"), "older TAOV without view(): unchanged")
for name in ("noxes-FOX2", "noxes-FOX3", "xgetl", "il-28torpedo"):
    check(f'"name":"{name}"' in BUNDLED, f"{name} is in the bundled pool")
check('"default:xgetl"' in RUNTIME and "default:noxes-FOX3" in RUNTIME, "campaign asks for the bundled keys")

# 2. ships are placed out of sight
ship = TERRAIN.split("public static boolean spawnShip(ServerLevel l,CampaignSavedData d,CampaignNode n){")[1].split("\n    }\n")[0]
check("CampaignRuntime.near(l,p)<d.config.get(\"virtualize\"))continue;" in ship, "no ship placed within virtualize of a player")
check(ship.index("near(l,p)") < ship.index("newUnit(d,n,CampaignKind.SHIP"), "checked before the unit exists")

# 3. hold on the inbound axis
hold = RUNTIME.split("if(hd<standoff+300){")[1].split("}}")[0]
check("u.home.x-pp.x" in hold and "if(bd>standoff){ox=bx/bd;oz=bz/bd;}" in hold, "axis = player -> unit's base")
check("-oz*400" not in hold and "HOLD_SPREAD" in hold, "no orbit offset; wingmen abreast")
check("static final double HOLD_SPREAD=150;" in RUNTIME, "spread constant")


def hold_point(unit, home, player, contact, standoff=1260.0, spread=150.0):
    hx, hz = unit[0] - player[0], unit[1] - player[1]
    hd = math.hypot(hx, hz)
    bx, bz = home[0] - player[0], home[1] - player[1]
    bd = math.hypot(bx, bz)
    if bd > standoff:
        ox, oz = bx / bd, bz / bd
    else:
        ox, oz = (1, 0) if hd < 1 else (hx / hd, hz / hd)
    a = (contact % 5 - 2) * spread
    return player[0] + ox * standoff - oz * a, player[1] + oz * standoff + ox * a


def old_point(unit, player, standoff=1260.0):
    hx, hz = unit[0] - player[0], unit[1] - player[1]
    hd = math.hypot(hx, hz)
    ox, oz = hx / hd, hz / hd
    return player[0] + ox * standoff - oz * 400, player[1] + oz * standoff + ox * 400


def fly(start, goal_fn, steps=600, speed=70 / 20):
    p = list(start)
    for _ in range(steps):
        gx, gz = goal_fn(p)
        dx, dz = gx - p[0], gz - p[1]
        d = math.hypot(dx, dz)
        if d > speed:
            p[0] += dx / d * speed
            p[1] += dz / d * speed
    return p


player, home = (0.0, 0.0), (8000.0, 0.0)          # base due east
start = (1500.0, 0.0)                                # arrived from the east
old = fly(start, lambda p: old_point(p, player))
new = fly(start, lambda p: hold_point(p, home, player, contact=2))
bearing = lambda p: math.degrees(math.atan2(p[1] - player[1], p[0] - player[0]))
check(abs(bearing(old)) > 60, f"old ring drifted round the player (bearing {bearing(old):.0f} deg after 30 s): the bug")
check(abs(bearing(new)) < 1 and abs(math.hypot(*new) - 1260) < 5, f"new hold stays east on the base axis ({bearing(new):.1f} deg)")
w = [hold_point(start, home, player, c) for c in range(5)]
check(len({round(p[1]) for p in w}) == 5 and all(abs(p[0] - 1260) < 1e-6 for p in w), "five wingmen abreast, 150 apart")
on_base = hold_point((-900.0, 300.0), (200.0, 0.0), player, contact=2)
check(on_base[0] < 0, "player on the base: unit keeps its own bearing")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_arrival {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
