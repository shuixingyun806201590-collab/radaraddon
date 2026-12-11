#!/usr/bin/env python3
"""Actual production queue/policy javac fixture, plus source boundary checks."""
from pathlib import Path
import tempfile
import subprocess

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
SRC=ROOT / "src/main/java/com/yourname/radaraddon"
files=[SRC/"world/FlightVisualBudget.java"]
files += [SRC/"dhground"/f for f in [
    "DhGroundObjectPrepareQueue.java", "DhGroundObjectPrepareBackend.java",
    "DhGroundObjectPrepareEntry.java", "DhGroundObjectPrepareKey.java"]]
files += [HERE/"R2VisualQueueCheck.java"]
for path in files: assert path.is_file(), path
poi=(SRC/"dh/DhPoiServer.java").read_text()
objects=(SRC/"dhground/DhGroundObjectServer.java").read_text()
ammo=(SRC/"munition/terrain/AmmoBaseHeightService.java").read_text()
policy=files[0].read_text()
assert 'radaraddon.lowFlightVisualAdmit' in policy
for code, c, mspt in [
    (poi,"DhConfig.poiConcurrency()","DhConfig.poiMaxMspt()"),
    (objects,"DhGroundConfig.meshObjectsGenerationConcurrency()",
        "DhGroundConfig.meshObjectsGenerationMaxMspt()")]:
    assert "FlightWorkPressure.active()" in code
    assert f"FlightVisualBudget.concurrency({c}, lowFlight)" in code
    assert (f"FlightVisualBudget.maxMspt({mspt}, lowFlight, "
            + ("ticks, 0" if "DhConfig.poiConcurrency()" in code else "tick, 100") + ")") in code
    assert 'PREPARE.tick(' in code
assert "if (drainResults || pendingCount >= MAX_PENDING - 16) drain(level);" in ammo
assert "enqueue(level, cx, cz, false, true, false)" in ammo
assert "enqueue(level, cx + sx, cz, false, true, false)" in ammo
assert "enqueue(level, cx, cz + sz, false, true, false)" in ammo
assert "        drain(level);\n        return accepted;" in ammo
assert "return enqueue(level, chunkX, chunkZ, true, false) >= 0;" in ammo
assert "QUEUE.offerFirst(job)" in ammo and "QUEUE.offerLast(job)" in ammo
print("PASS static source guards: gameplay boundaries, leases, exact worker priority",flush=True)
with tempfile.TemporaryDirectory(prefix="sead-r2-") as directory:
    out=Path(directory)
    subprocess.run(["javac","-encoding","UTF-8","--release","17",
                    "-d",str(out),*map(str,files)],check=True)
    name="com.yourname.radaraddon.dhground.R2VisualQueueCheck"
    subprocess.run(["java","-ea","-cp",str(out),name],check=True)
    subprocess.run(["java","-ea","-Dradaraddon.lowFlightVisualAdmit=false",
                    "-cp",str(out),name,"disabled"],check=True)
print("PASS R2 isolated, NOT Forge/Mixin/gameplay FPS",flush=True)
