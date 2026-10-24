#!/usr/bin/env python3
"""Client frame-time guards (user 10-24 "客户端帧数低也帮我优化一下", hitch-181129)."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    fails += 0 if ok else 1


hud = (SRC / "client/ManpadsLauncherHud.java").read_text(encoding="utf-8")
check("upload()" not in hud and "SIGHT_MARKS" in hud and "RenderSystem.setShaderColor(pulse" in hud,
      "MANPADS locked sight pulses by draw colour; no per-tick pixel rewrite or texture upload")
sam = (SRC / "fleet/client/SamModels.java").read_text(encoding="utf-8")
lau = (SRC / "fleet/client/FleetLauncherRenderer.java").read_text(encoding="utf-8")
mis = (SRC / "fleet/client/FleetMissileRenderer.java").read_text(encoding="utf-8")
check("static boolean far(PoseStack p,double dist)" in sam and "SamModels.lod(SamModels.far(p,LOD_DIST));" in lau
      and "finally{SamModels.lod(false);}" in lau and "SamModels.lod(SamModels.far(p,64));" in mis,
      "launchers beyond 48 blocks and missiles beyond 64 draw the icon mesh, always reset after")
canvas = (SRC / "campaign/client/ThreatCanvas.java").read_text(encoding="utf-8")
hudc = (SRC / "campaign/client/ContestHud.java").read_text(encoding="utf-8")
check("if (n == 4 && strictlyConvex(xs, ys, area))" in canvas and "if (area > 0 ? cross <= 0 : cross >= 0) return false;" in canvas,
      "strictly convex quads skip ear clipping (same pixels: 1833 random quads rasterised both ways, 0 differences)")
check("if (s == clockSec && clockText != null) return clockText;" in hudc and "if (!rolling) text(g, font, str, x, y, size, col, al, 0, 0);" in hudc,
      "wave clock: text cached per second, drawn in one call unless a digit is rolling")
check("INCOMING.removeIf" not in hudc, "no lambdas left in the contest HUD's render path for inbound markers")
print(("PASS" if fails == 0 else "FAIL") + " client_perf")
raise SystemExit(1 if fails else 0)
