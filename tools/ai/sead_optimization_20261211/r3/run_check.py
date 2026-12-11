#!/usr/bin/env python3
"""Compile and execute exact R3 production helpers with GUI-only test stubs."""
from pathlib import Path
import tempfile, subprocess
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
SRC=ROOT/"src/main/java/com/yourname/radaraddon"
draw=SRC/"client/hmd/StoresIconDraw.java"
cache=SRC/"client/hmd/StoresGroupSnapshotCache.java"
visual=(SRC/"client/hmd/StoresVisuals.java").read_text()
hud=(SRC/"client/hmd/HudStoresBar.java").read_text()
feed=(SRC/"client/display/SensorFeedCache.java").read_text()
assert "StoresIconDraw.draw(g, st, x, y, size, dim)" in visual
assert 'radaraddon.storesLegacyIconState' in draw.read_text()
assert "g.renderItem(stack, 0, 0)" in draw.read_text()
assert "g.enableScissor(x, y, x + size, y + size)" in draw.read_text()
assert "GROUPS.get(pylons)" in hud and "GROUPS.clear()" in hud
assert "ClientPlayerNetworkEvent.LoggingOut" in hud
assert "new ArrayList<>(pkt.pylons)" in feed
assert ".pylons.add(" not in feed and ".pylons.clear(" not in feed
assert "FleetIconCache" not in draw.read_text().split("final class")[1]
print("PASS R3 source boundary guards",flush=True)
tests=list((HERE/"stubs").rglob("*.java"))+[HERE/"R3ProductionCheck.java",draw,cache,SRC/"debug/CombatPerfProbe.java"]
with tempfile.TemporaryDirectory(prefix="radar-r3-") as tmp:
    subprocess.run(["javac","--release","17","-encoding","UTF-8","-d",tmp]+list(map(str,tests)),check=True)
    name="com.yourname.radaraddon.client.hmd.R3ProductionCheck"
    subprocess.run(["java","-ea","-cp",tmp,name],check=True)
    subprocess.run(["java","-ea","-Dradaraddon.storesLegacyIconState=true","-cp",tmp,name],check=True)
print("PASS isolated R3 source check; full Forge / BSL / FPS NOT_RUN",flush=True)
