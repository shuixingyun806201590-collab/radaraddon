"""Bread VLS GPS shots turn onto a wrong heading (user 10-21: "发射井里设坐标（GPS 坐标模式）转了弯但飞向错误的方向").

Faults: (1) at pitch-over the missile still climbs almost vertically; PN coasts (closing < 0.5) or barely bends that
velocity, and BreadPnSteer flattened the result to (vel.x, 0, vel.z) = the launch drift, not the bearing to the aim;
(2) a ship-mounted silo's coordinate was replaced by the own ship's radar lock / fire-control cue;
(3) channel mode with a leftover target_x on the cell was copied as a coordinate shot.
Source contracts + the heading decision replayed. Run: python tools/ai/test_vls_gps_heading.py
"""
from pathlib import Path
import math
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
PN = (J / "guidance/BreadPnSteer.java").read_text(encoding="utf-8")
RVL = (J / "bread/procedures/RackVsLaunch.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


flat = PN.split("if (flattenHoriz) {")[1].split("\n\t\t}\n")[0]
check("cmd.closingMps() < 0.5" in flat and "velH.lengthSqr() < 0.25 * vel.lengthSqr()" in flat and "velH.dot(losH) <= 0.0" in flat,
      "pitch-over = coasting, still mostly vertical, or drifting away")
check("dir = pitchOver ? losH : new Vec3(dir.x, 0.0, dir.z);" in flat, "pitch-over takes the horizontal bearing to the aim")
check("dir = new Vec3(dir.x, 0.0, dir.z);\n" not in flat, "the bare flatten of the PN vector is gone")

copy = RVL.split("public static void copyVlsCellTarget(")[1].split("\n    }\n")[0]
check('boolean channel = src.getBoolean("\\u9501\\u5B9A\\u6A21\\u5F0F") && !src.getBoolean("\\u5750\\u6807\\u6A21\\u5F0F");' in copy
      and "|| !channel && (src.contains(\"target_x\")" in copy, "channel mode leftovers are not an aim")
check('cellAim = src.getBoolean("\\u5750\\u6807\\u6A21\\u5F0F");' in copy, "only a player-set coordinate (坐标模式) counts")
guard = copy.index('if (cellAim && dst.getLong("target_ship") == 0L) {')
check(copy.index("PendingPgBind.alreadyBound(missile)) return;") < guard < copy.index("NavalFcSavedData.get(sl)")
      and copy.index("TrackingRadarBlockEntity.getActiveRadars(sl)") > guard, "returns before the own-ship board / radar override")
check('dst.putBoolean("radaraddon_gps_only", true);' in copy[guard:guard + 200], "marked GPS-only (no join-time lock theft)")


# replay: vertical climb with a little launch drift, aim 600 blocks to the north-east, below the missile
def heading(vel, pos, aim, closing):
    losh = (aim[0] - pos[0], aim[2] - pos[2])
    velh = (vel[0], vel[2])
    v2 = sum(c * c for c in vel)
    pitch_over = closing < 0.5 or velh[0] ** 2 + velh[1] ** 2 < 0.25 * v2 or velh[0] * losh[0] + velh[1] * losh[1] <= 0
    d = losh if pitch_over else velh  # (PN horizontal ~ velh when not pitching over)
    return math.degrees(math.atan2(d[1], d[0]))


pos, aim = (0.0, 200.0, 0.0), (424.0, 64.0, 424.0)  # bearing 45 deg
vel = (-0.15, 2.0, 0.05)                              # drift west from a rolled hull / cell tilt
los = [a - p for a, p in zip(aim, pos)]
n = math.sqrt(sum(c * c for c in los))
closing = sum(v * 20 * l / n for v, l in zip(vel, los))
old = math.degrees(math.atan2(vel[2], vel[0]))
check(abs(old - 45) > 90, f"old flatten heading {old:.0f} deg: the wrong way (the bug)")
check(abs(heading(vel, pos, aim, closing) - 45) < 1, "new: bearing to the aim")
cruise = (1.4, 0.0, 1.5)                              # already cruising toward the aim: PN keeps authority
check(heading(cruise, pos, aim, 40.0) == math.degrees(math.atan2(1.5, 1.4)), "level cruise keeps the PN heading")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} vls_gps_heading {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
