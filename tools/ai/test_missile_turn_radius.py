"""Missile turn radius floor (10-21): trails folded into a sharp V because 60-190 G at 40-130 m/s gave ~20-block
turns. FlightKernelWork.turnDegCap now also caps by v/R. Source contract + the arithmetic.
Run: python tools/ai/test_missile_turn_radius.py
"""
from pathlib import Path
import math, sys

s = (Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/flight/FlightKernelWork.java").read_text(encoding="utf-8")
cap = s.split("private static double turnDegCap(")[1].split("\n    }\n")[0]
ok = all((
    "MIN_TURN_RADIUS = 70.0, MIN_TURN_RADIUS_TERMINAL = 40.0, MIN_TURN_RADIUS_AAM = 25.0;" in s,
    "sample.aam ? MIN_TURN_RADIUS_AAM : sample.terminal ? MIN_TURN_RADIUS_TERMINAL : MIN_TURN_RADIUS" in cap,
    "Math.toDegrees(vBps / radius) / 20.0" in cap,
    "Math.min(fromG, fromRadius)" in cap and "sample.maxTurnDegPerTick" in cap,
    "import net.minecraft" not in s,  # Work class stays free of Minecraft types (sealed core)
))
# a cruise round at 3 blocks/tick must need > 3 s for a reversal (was ~1.6 s)
w = math.degrees(3 * 20 / 70) / 20
ok = ok and 180 / w / 20 > 3.0
print(("PASS" if ok else "FAIL") + " missile_turn_radius")
sys.exit(0 if ok else 1)
