#!/usr/bin/env python3
"""Compile the exact production HUD dash helper against test-only GUI stubs."""
from pathlib import Path
import shutil
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/client/hmd"
helper = SRC / "HudRadarDashBatch.java"
scope = SRC / "HudRadarScope.java"
shader_helper = ROOT / "src/main/java/com/yourname/radaraddon/client/GuiShaderSafeMesh.java"

assert helper.exists() and scope.exists() and shader_helper.exists()
hud = scope.read_text(encoding="utf-8")
shader = shader_helper.read_text(encoding="utf-8")
assert 'Boolean.getBoolean("radaraddon.hudLegacyDashes")' in hud
assert "HudRadarDashBatch.vertical(g, x, y0, y1, color)" in hud
assert "HudRadarDashBatch.horizontal(g, x0, x1, y, color)" in hud
assert "g.fill(x, y, x + 1, Math.min(y1, y + 2), color)" in hud
assert "g.fill(x, y, Math.min(x1, x + 2), y + 1, color)" in hud
assert "g.bufferSource().getBuffer(RenderType.gui())" in shader
assert "RenderSystem.setShader(" not in helper.read_text(encoding="utf-8")
print("PASS source integration guards: fallback, order, legacy fill, RenderType.gui", flush=True)

javac = shutil.which("javac")
java = shutil.which("java")
if not javac or not java:
    raise RuntimeError("JDK 17+ required")
with tempfile.TemporaryDirectory(prefix="radar-hud-batch-") as out:
    classes = Path(out) / "classes"
    classes.mkdir()
    tests = [HERE / "HudRadarDashBatchTest.java"]
    tests += list((HERE / "stubs").rglob("*.java"))
    subprocess.run([javac, "-encoding", "UTF-8", "--release", "17",
                    "-d", str(classes), str(helper)] + list(map(str, tests)), check=True)
    subprocess.run([java, "-ea", "-cp", str(classes),
                    "com.yourname.radaraddon.client.hmd.HudRadarDashBatchTest"], check=True)
print("PASS isolated source geometry test; full Forge/BSL client build remains NOT_RUN", flush=True)
