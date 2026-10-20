"""Rack cruise missile (10-20): locked rounds dropped close and high fell 40 ticks unguided and hit the sea short /
overshot (log: lock on ship#67, ProNav commanded <=18 against a 60/78 G limit). Locked rounds now steer after
release + 4 ticks; unlocked ones keep the 40-tick drop. Run: python tools/ai/test_cruise_drop_window.py
"""
from pathlib import Path
import sys

s = (Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/BombDropSafe.java").read_text(encoding="utf-8")
ok = True
for cond, msg in (
    ("CRUISE_MOTOR_TICKS = 40;" in s, "unlocked cruise drop unchanged"),
    ("CRUISE_MOTOR_TICKS_LOCKED = RELEASE_TICKS + 4;" in s, "locked: steer right after the release attitude hold"),
    ("e.tickCount < (hasAim(e) ? CRUISE_MOTOR_TICKS_LOCKED : CRUISE_MOTOR_TICKS)" in s, "window picked by lock state"),
    ('n.getLong("target_ship") != 0L' in s and '"\\u5750\\u6807\\u6A21\\u5F0F"' in s, "ship lock or coordinate aim counts"),
    ("if (com.yourname.radaraddon.fleet.FleetRound.of(e) != null) return false;" in s, "fleet rounds still excluded"),
):
    if not cond:
        ok = False
        print("FAIL", msg)
print(("PASS" if ok else "FAIL") + " cruise_drop_window")
sys.exit(0 if ok else 1)
