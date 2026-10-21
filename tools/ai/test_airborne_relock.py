"""Airborne radar HUD re-locks one VS ship at any distance (player report relayed 10-21, flagged as possibly a
misread; the code paths below were real).

1. F with nothing near the crosshair fell back to selectedShipId, which was never cleared, and the server's
   antenna-bound lock() locked it with no range check; the track loop dropped it after RANGE_MISS, next F again.
2. consumeClick also fires on key-repeat: holding F flipped lock / unlock every 280 ms.
3. The WSO cue was never cleared and its handoff skipped every check.
Source contracts (no game here). Run: python tools/ai/test_airborne_relock.py
"""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
BE = (J / "block/entity/AirborneRadarBlockEntity.java").read_text(encoding="utf-8")
HUD = (J / "client/hmd/HudRadarScope.java").read_text(encoding="utf-8")
KEYS = (J / "client/screen/HeadTrackRenderer.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


lock = BE.split("public void lock(long shipId, ServerLevel level, Player actor) {")[1].split("\n    }\n")[0]
check("if (inLockRange(home, shipId)) applyLock(shipId, home, actor, true);" in lock, "antenna-bound lock is range checked")
rng = BE.split("private boolean inLockRange(ServerLevel level, long shipId) {")[1].split("\n    }\n")[0]
check("predictedPos(level.getGameTime()).distanceToSqr(airborneOrigin(level)) <= reach * reach" in rng
      and "Math.max(LOCK_RANGE, Math.max(EXTENDED_LOCK_RANGE, SCR_LOCK_RANGE))" in rng, "same reach the track loop keeps")
wso = BE.split("public boolean acceptWsoHandoff(long shipId, ServerLevel level) {")[1].split("\n    }\n")[0]
check("if (id == lastWsoCueId) lastWsoCueId = 0L;" in wso and "if (!inLockRange(level, id)) return false;" in wso,
      "WSO handoff once, in range")
check("sel != 0 && inFeed(feed, sel)" in HUD and "only != 0 && inFeed(feed, only)" in HUD, "fallbacks need a ship still on the radar")
check("!cueIds.contains(wso) && inFeed(feed, wso)" in HUD, "WSO cue only when the radar shows it")
check("selectedShipId != locked && !inFeed(feed, selectedShipId)) selectedShipId = 0;" in HUD, "stale selection cleared")
keys = KEYS.split("private static void tickRadarKeys(Minecraft mc) {")[1].split("\n    }\n")[0]
check("if (presses > 0 && !lockKeyHeld) {" in keys and "lockKeyHeld = lockDown;" in keys, "F acts on the press edge only")
check(keys.count("HudRadarScope.cueOrLock(mc, activeRadarPos);") == 1, "one call site")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} airborne_relock {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
