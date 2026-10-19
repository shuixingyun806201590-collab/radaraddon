"""Source contracts for the far-range EO lock fixes and the named-missile integration fixes (2026-10-16).

Contract checks only (the behaviour needs a running server/client): each guards one reported defect against a
silent revert. Run: python tools/ai/test_far_lock_fixes.py
"""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def src(rel):
    return (J / rel).read_text(encoding="utf-8")


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


vis = src("eo/OpticalVisibilityService.java")
check('"surface_estimate"' in vis and "OpticalTerrainEstimate.surface(world" in vis,
      "unloaded terrain uses the generator surface instead of ending the ray (B1/B6)")
check('if (pos.getY() >= surface) return null;' in vis, "ray continues above the estimated surface")
check('"hull_bounds"' in vis, "unloaded shipyard chunk still counts as hull (B5)")
check("OpticalTrack.MIN_QUALITY" in vis, "measured() uses the same quality bar as OpticalTrack (A3)")
est = src("eo/OpticalTerrainEstimate.java")
check("BUDGET_PER_TICK" in est and "WORLD_SURFACE_WG" in est, "estimate is budgeted per tick and counts water")
cache = src("eo/OpticalTerrainCache.java")
check("REFRESH_TICKS = 6000" in cache and "return data == null ? null : data.get(pos);" in cache,
      "saved terrain is served while refreshing, not dropped every 10 s (B3)")
track = src("eo/OpticalTrack.java")
tuning = src("eo/OpticalTuning.java")
# EO-R1 moved the 2-block (squared 4) tolerance into OpticalTuning; the invariant is unchanged.
check("case WORLD_POINT -> a.point().distanceToSqr(b.point()) <= OpticalTuning.SAME_SPOT_TOLERANCE_SQ;" in track
      and "SAME_SPOT_TOLERANCE = 2.0" in tuning, "ground spot tolerance for moving carriers (B4)")
st = src("eo/EoStationRuntime.java")
check("acquirePin" in st and "desiredWorld=acquirePin.subtract(origin)" in st, "capture holds the first ground spot (B4)")
check("acquisitionUntil=now+10" in st, "capture window extends while far data is pending (B2)")
check('displayClientMessage(net.minecraft.network.chat.Component.literal(reason),true)' in st,
      "failed capture is told to the operator (A2)")
hud = src("client/eo/EoTgpHud.java")
check('"ACQ".equals(code) || "SRCH".equals(code)' in hud, "HUD shows the reason while capturing/searching (A2)")
pod = src("client/LaserPodClientController.java")
check('EoKeyLatch.consume(EoKeys.TRACK)' in pod, "F taps are latched (A4)")
check(re.search(r'else if \("TRACKING"\.equals\(ts\)\) \{\s*untrackByF = true;', pod) is not None
      and '"ACQUIRING".equals(ts) || "MEMORY".equals(ts)' not in pod,
      "F releases only an established track; a slow capture is restarted, not cancelled (A1)")
tile = src("client/eo/RackSeekerTile.java")
check("ZOOM = FOV / 70f" in tile and ".28f" not in tile, "rack seeker tells the server its real narrow field (R2)")
check("aimDirty" in tile and "following" in tile, "rack head follows its own track instead of re-aiming it (R1)")
check("s.reason" in tile, "rack tile shows why a press did not lock (R3)")
check("onServerExit" in tile and "RackSeekerTile.onServerExit" in src("client/ClientPacketHooks.java"),
      "closed rack session resets the tile (R5)")
mitl = src("client/MissileChaseCamController.java")
check("if (hit.distanceToSqr(to) < 1.0e-6) { lastWorldAim = null; return dir; }" in mitl,
      "MITL box miss steers by direction, not a phantom 2 km point (M1)")
check("超出视距，保持最后位置" in mitl, "MITL says when the tracked ship leaves the client's view (M2)")
check("++t.misses >= 4" in src("client/LaserPodTrackClient.java"), "ID phase tolerates a few misses (M2)")

frg = src("fleet/FleetRadarGuidance.java")
check("antiRadiation()?age(e):0" in frg and "guidedAge(e)>=WINDOW" in frg,
      "anti-radiation round's 140-tick window starts at its first emitter lock (D3)")
for f in ("network/AirborneRackFirePacket.java", "network/FcrWeaponActionPacket.java"):
    check("hit.kind() == LaserPodRackScan.KIND_KH38MT" in src(f), f"{f}: Kh-38MT refused with pod instructions (D1)")
check("if (kind == KIND_KH38MT) return false;" in src("LaserPodRackScan.java"), "Kh-38MT not a GPS/PG weapon (D2/D7)")
check("lastDropTick = now + 28;" in src("airborne/AirbornePgBoard.java"), "failed auto drop backs off (D2)")
check("rackKind == 46" in src("deadlystrike/DsWeaponSlot.java"), "AI treats Kh-38MT as an AGM (D4)")
ai = src("eo/OpticalAiLaunches.java")
check("pending.infrared?WeaponSeekerMode.INFRARED" in ai and "OpticalChannel.THERMAL" in ai, "AI Kh-38MT gets an infrared context (D4)")
fcr = src("network/FcrWeaponActionPacket.java")
check("named.range" in fcr and "named.speed * 20.0" in fcr, "FCR envelope uses the named round's range/speed (D5)")
check('"r37m_rack".equals(p)' in src("ai/BvrAirFitScan.java"), "AI fit scan sees named AAM racks (D8)")
check("namedRound != null && namedRound.airToAir()" in src("MissileGuidanceSystem.java"), "named AAMs use AAM fuse/decoy rules (D9)")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} far_lock_fixes {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
