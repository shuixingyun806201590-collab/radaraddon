#!/usr/bin/env python3
"""Compile the exact production pacing helper with a test-only event stub (JDK17+)."""
import subprocess
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
budget = SRC / "campaign/CampaignPlanningBudget.java"
dh = SRC / "dhground/DhGroundServer.java"
priority = SRC / "world/FlightWorkPressure.java"

text = budget.read_text(encoding="utf-8")
pressure = priority.read_text(encoding="utf-8")
ground = dh.read_text(encoding="utf-8")
assert "FlightWorkPressure.active()" in text
assert "boolean flight = FlightWorkPressure.active();" in text
assert "restNanos(worked, flight || pressure >= 2, spareCore && pressure == 0)" in text
assert "RiderWorldHeight.isFlightSeat(seat)" in pressure
assert "RiderChunkGate.movingSeat(player, seat)" in pressure
assert "RiderChunkGate.tooFast(player)" in pressure
assert "VsPhysics.viewerPosition(player)" in pressure
assert "getChunk(" not in pressure and "getChunkNow(" not in pressure and "getBaseHeight(" not in pressure
assert "onServerStopped(ServerStoppedEvent event)" in pressure
assert 'radaraddon.lowFlightWorkPriority' in pressure
assert "boolean lowFlight=FlightWorkPressure.active()" in ground
assert "int target=lowFlight ? Math.max(0,poolThreads-(background >= 2 ? 1 : 2))" in ground
assert "if (LEGACY_PERMIT_GOVERNOR && !urgent && !lowFlight)" in ground
assert "gate.release(heldBack-half); heldBack=half;" in ground
assert "if (heldBack>target)" in ground
assert "if (closingGate != null && heldBack > 0) closingGate.release(heldBack);" in ground
assert ground.index("closingGate.release(heldBack)") < ground.index("if (pool != null) pool.shutdownNow()")
print("PASS low-flight source guards: no chunk loads, original permit governor restored, opt-out present", flush=True)

with tempfile.TemporaryDirectory(prefix="sead-lowflight-") as temp:
    classes = Path(temp) / "classes"
    classes.mkdir()
    cmd = [
        "javac", "-encoding", "UTF-8", "-source", "17", "-target", "17",
        "-d", str(classes), str(budget), str(SRC / "world/BackgroundBudget.java"),
        str(HERE / "FlightWorkPressure.java"), str(HERE / "LowFlightBudgetCheck.java"),
    ]
    subprocess.run(cmd, check=True)
    subprocess.run(["java", "-ea", "-cp", str(classes),
                    "com.yourname.radaraddon.campaign.LowFlightBudgetCheck"], check=True)
print("PASS standalone budget fixture; not a Forge/Mixin launch, JVM hot path or FPS measurement", flush=True)
