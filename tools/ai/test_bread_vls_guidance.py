"""Bread ground VLS (10-20): channel lock was carried onto the missile but no ground-missile trail read it, so
channel-mode rounds flew unguided; a bystander's stale locked_ship replaced GPS aims. Source contracts.
Run: python tools/ai/test_bread_vls_guidance.py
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


rd = lambda rel: (J / rel).read_text(encoding="utf-8")
lock = rd("guidance/GroundChannelLock.java")
coord = 'if (immediatesourceentity.getPersistentData().getBoolean("\\u5750\\u6807\\u6A21\\u5F0F")) {'
for f in ("GroundMissile1trailProcedure", "GroundMissile2trailProcedure", "Ground_nuclear_cruise_missile_tanshe_trailProcedure"):
    s = rd(f"bread/procedures/{f}.java")
    check("GroundChannelLock.refresh(world, immediatesourceentity)" in s and s.index("GroundChannelLock.refresh") < s.index(coord), f"{f}: channel lock runs before the coordinate branch")
check("if (n.getBoolean(COORD) && !ours) return;" in lock, "a GPS shot is never re-aimed at a channel holder")
check("ChannelLivingLookup.nearest(world, missile.position(), missile, channel," in lock and "JAMED" in lock, "uses the shared channel index, skips jammed holders")
check("if (holder == null) return;" in lock, "holder lost: keeps the last aim")
check('n.putBoolean(COORD, true);' in lock and 'n.putDouble("x_target", p.x);' in lock, "feeds the existing coordinate homing")
mgs = rd("MissileGuidanceSystem.java")
check("Player nearest = ownAim ? null : findNearestLockingPlayer(level, entity, 10.0);" in mgs, "a stale player lock no longer replaces a GPS / assigned aim")
se = rd("ServerEvents.java")
check('if (nbt.getBoolean("\\u9501\\u5B9A\\u6A21\\u5F0F") && !nbt.getBoolean("\\u5750\\u6807\\u6A21\\u5F0F")) return false;' in se, "channel mode with a stale target_x still gets the nearby FCR lock")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} bread_vls_guidance {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
