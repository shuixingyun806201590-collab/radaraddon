#!/usr/bin/env python3
"""User 10-22: a spent missile slowed to ~0 km/h and hung in the air; bombs never killed a node Tor.

1. MissileBurnout.coastSpeedCap gives back the speed of the height lost since burnout (v^2 + 2 g drop), so the
   bled cap no longer clips the fall gravity adds. Simulated here with the unguided coast step
   (applyCoastLimit: next = min(speed * drag, cap), entity gravity 0.05 b/t^2).
2. CampaignProtection.explosion prefilters on the component's own position, not a 128-block box around the node
   (vehicles stand 200-800 blocks out).
3. MixinQueryableShipDataRemoveSafe traces who removes a ship (fighters vanishing ~5 s after spawn).
"""
import math
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
fails = 0


def check(ok, name):
    global fails
    print(("PASS " if ok else "FAIL ") + name)
    if not ok:
        fails += 1


def fall(new_cap, ticks=200, v0=2.5, drag=0.97, g=0.05, y0=156.0):
    """Burnout at y0 flying level at v0 b/t; returns (lowest speed seen, height lost)."""
    vx, vy, y, low = v0, 0.0, y0, v0
    for c in range(1, ticks + 1):
        vy -= g                                   # entity gravity (AbstractArrow tick)
        bled = v0 * drag ** c
        drop = y0 - y
        cap = math.sqrt(bled * bled + 2 * g * drop) if new_cap and drop > 0 else bled
        sp = math.hypot(vx, vy)
        nxt = min(sp * drag, cap)
        if nxt < sp:
            vx, vy = vx * nxt / sp, vy * nxt / sp
        y += vy
        low = min(low, math.hypot(vx, vy))
        if y <= 0:
            break
    return low, y0 - y


old_low, old_drop = fall(False)
new_low, new_drop = fall(True)
check(old_low < 0.02 and old_drop < 60, f"old cap hangs the missile (min {old_low*72:.1f} km/h, fell {old_drop:.0f} m in 10 s)")
check(new_low > 0.5 and new_drop > 150, f"energy cap lets it fall (min {new_low*72:.0f} km/h, fell {new_drop:.0f} m)")

burn = (SRC / "munition/MissileBurnout.java").read_text(encoding="utf-8")
check('NBT_COAST_Y = "radar_coast_y"' in burn and "tag.putDouble(NBT_COAST_Y, worldY(e))" in burn,
      "burnout height is recorded with the coast speed")
check("Math.sqrt(bled * bled + 2.0 * FALL_G * drop)" in burn, "coast cap adds back the fall energy")
check(re.search(r"FALL_G = 0\.05;", burn) is not None, "fall gravity matches entity gravity")

prot = (SRC / "campaign/CampaignProtection.java").read_text(encoding="utf-8")
check("Math.abs(u.pos.x-at.x)>16+reach" in prot and "n.pos.x-at.x)>128" not in prot,
      "explosion damage prefilters on the component, not the node centre")

trace = (SRC / "mixin/vs/MixinQueryableShipDataRemoveSafe.java").read_text(encoding="utf-8")
check("[ship-remove] id={} by {}" in trace and '"Server thread".equals' in trace and ">= 96" in trace,
      "server ship removals are traced, capped")

cam = (SRC / "client/MissileChaseCamController.java").read_text(encoding="utf-8")
check("Math.max(step, missile.getDeltaMovement().length()) * 20.0 * 3.6" in cam,
      "weapon camera speed falls back to the position step")

print(("ALL PASS" if fails == 0 else f"{fails} FAILED") + " coast_fall")
sys.exit(1 if fails else 0)
