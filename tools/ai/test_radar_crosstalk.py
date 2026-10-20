"""Airborne radar crosstalk (10-20): two jets close together swapped radar picture and controls.
Panels send the radar's world position; the server converts it into the player's ship yard. The player's
ship came from "box containing the player, nearest centre" -> the other jet when boxes overlap, and a
same-blueprint radar sits on the same yard cell there. Source contracts. Run: python tools/ai/test_radar_crosstalk.py
"""
from pathlib import Path
import sys

J = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


ebe = (J / "world/ExistingBlockEntities.java").read_text(encoding="utf-8")
rsp = (J / "network/RequestSyncPacket.java").read_text(encoding="utf-8")
ps = ebe.split("public static Object playerShip(")[1].split("\n\t}\n")[0]
check(ps.index("CampaignPlayerShip.ship(player)") < ps.index("shipContaining(level, player.position())"), "seat / VS mount decides the ship before any bounding box")
check(ebe.count("Object ship = playerShip(player);") == 2 and "Object at = playerShip(player);" in ebe, "sensorFor, lookupShipRadar and sameShip all use it")
check("getShipManagingPos(level, player.blockPosition());\n\t\tif (ship == null) ship = shipContaining" not in ebe.replace(ps, ""), "no call site keeps the old nearest-box guess")
check("ExistingBlockEntities.playerShip(sender)" in rsp, "picture requests resolve the radar on the requester's own ship")
check("catch (Throwable ignored)" in ps, "a campaign-class failure never blocks the radar lookup")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} radar_crosstalk {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
