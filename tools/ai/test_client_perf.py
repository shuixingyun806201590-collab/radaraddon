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
      and "LOD_DIST=48;" in lau and "finally{SamModels.lod(false);CombatPerfProbe.end(CombatPerfProbe.MODEL_NS,start);}" in lau
      and "SamModels.lod(SamModels.far(p,64));" in mis and "finally{SamModels.lod(false);}" in mis,
      "launchers beyond 48 blocks and missiles beyond 64 draw the icon mesh, always reset after")
canvas = (SRC / "campaign/client/ThreatCanvas.java").read_text(encoding="utf-8")
hudc = (SRC / "campaign/client/ContestHud.java").read_text(encoding="utf-8")
check("if (n == 4 && strictlyConvex(xs, ys, area))" in canvas and "if (area > 0 ? cross <= 0 : cross >= 0) return false;" in canvas,
      "strictly convex quads skip ear clipping (same pixels: 1833 random quads rasterised both ways, 0 differences)")
check("if (s == clockSec && clockText != null) return clockText;" in hudc and "if (!rolling) text(g, font, str, x, y, size, col, al, 0, 0);" in hudc,
      "wave clock: text cached per second, drawn in one call unless a digit is rolling")
check("INCOMING.removeIf" not in hudc, "no lambdas left in the contest HUD's render path for inbound markers")
probe = (SRC / "client/perf/GpuProbe.java").read_text(encoding="utf-8")
check("GL33C.glQueryCounter(ids[slot][n], GL33C.GL_TIMESTAMP)" in probe and "GL_QUERY_RESULT_AVAILABLE) == 0" in probe
      and "dropped++" in probe and "glGetQueryObjecti64" in probe,
      "GPU probe: timestamp queries read RING frames later, never waited on (unavailable slot is dropped)")
check("public static boolean off(int feature) {\n\t\treturn abFeature == feature && abOff;" in probe and "abOff = (block & 1) == 0;" in probe
      and not (SRC / "client/perf/GpuProbeClient.java").exists(),
      "A/B runs switch one feature off every other block; off() is one comparison when no run is on; /gpuprobe removed (10-25), the probe stays idle")
lau2 = (SRC / "fleet/client/FleetLauncherRenderer.java").read_text(encoding="utf-8")
mis2 = (SRC / "fleet/client/FleetMissileRenderer.java").read_text(encoding="utf-8")
trail = (SRC / "client/MissileFarTrail.java").read_text(encoding="utf-8")
check("GpuProbe.off(com.yourname.radaraddon.client.perf.GpuProbe.AB_LAUNCHERS)" in lau2
      and "GpuProbe.off(com.yourname.radaraddon.client.perf.GpuProbe.AB_MISSILES)" in mis2
      and "GpuProbe.off(com.yourname.radaraddon.client.perf.GpuProbe.AB_TRAILS)" in trail
      and "finally{com.yourname.radaraddon.client.perf.GpuProbe.end(com.yourname.radaraddon.client.perf.GpuProbe.TRAILS);}" in trail
      and "if (GpuProbe.off(GpuProbe.AB_CONTEST)) return;" in hudc and "GpuProbe.end(GpuProbe.CONTEST);" in hudc,
      "probe hooks on launchers, missiles, far trails and the contest HUD; timed sections always closed")
icon = (SRC / "fleet/client/FleetIconCache.java").read_text(encoding="utf-8")
mixin = (SRC / "mixin/client/MixinGuiGraphicsFleetIcon.java").read_text(encoding="utf-8")
mixins = (ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8")
item = (SRC / "fleet/client/FleetItemRenderer.java").read_text(encoding="utf-8")
check('"m_280405_(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V"' in mixin
      and "remap = false, require = 0" in mixin and '"client.MixinGuiGraphicsFleetIcon"' in mixins,
      "icon mixin on GuiGraphics.renderItem (SRG m_280405_), registered as a client mixin, optional")
check("if (baking || failed || stack.isEmpty() || GpuProbe.off(GpuProbe.AB_ICONS)) return false;" in icon
      and "if (scale <= 0 || !aligned(g.pose().last().pose())) return false;" in icon and "stack.hasFoil()" in icon
      and "if (!model.isCustomRenderer()) return false;" in icon,
      "icon cache falls back to normal rendering when it cannot reproduce the pixels (baking, failure, scaled pose, fractional scale, glint, replaced model)")
check("px = CELL_GUI * scale;" in icon and "setOrtho(-MARGIN, 16 + MARGIN, 16 + MARGIN, -MARGIN, 1000F, far)" in icon
      and "img.getPixelRGBA(x, px - 1 - y)" in icon and "(c >>> 24) == 0 ? 0 : c | 0xFF000000" in icon
      and "g.blit(ATLAS, x - MARGIN, y - MARGIN, CELL_GUI, CELL_GUI, u, v, px, px, side, side);" in icon,
      "cells are 1:1 pixels (GUI units x scale), flipped from GL row order, covered pixels opaque, blitted back cell for cell")
check("mc.getMainRenderTarget().bindWrite(true);" in icon and "RenderSystem.restoreProjectionMatrix();" in icon
      and "&&!FleetIconCache.baking()" in item and "FleetIconCache.invalidate();" in (SRC / "fleet/client/FleetIconReload.java").read_text(encoding="utf-8"),
      "bake restores the main target and projection; baked from the full mesh; resource reload re-bakes")
check("if (SamModels.missed) continue;" in icon and "SamModels.missed = false;" in icon,
      "a model still parsing in the background is not baked as a blank icon (the bake uses the async parse, no render-thread load)")
check("static List<String> verdict(double intervalMs, double cpuMs, double gpuMs)" in probe and "gpuMs >= .85 * intervalMs" in probe
      and "gpuMs < .6 * cpuMs" in probe,
      "probe report names the bottleneck (user 10-24 run: 9.05 ms frames, 4.40 ms render CPU, 1.10 ms GPU -> CPU)")
check("->" not in icon and "::" not in icon and "->" not in probe and "::" not in probe,
      "no lambdas in the icon cache or the probe's render path")
check("g.flush();" not in icon.split("public static boolean draw(")[1].split("\n\t}\n")[0],
      "the cached icon does not flush the GUI batch per item (10-25 A/B: the flush made the cache slower than no cache)")
glstate = (SRC / "client/display/FeedCaptureGlState.java").read_text(encoding="utf-8")
check("if (mainShrunk(mc)) forceFullRestore(mc);" in glstate, "no main-target rebind every idle client tick")
flip = (SRC / "mixin/client/MixinRenderSystemFlipProbe.java").read_text(encoding="utf-8")
check('method = "flipFrame"' in flip and 'method = "pollEvents"' in flip and "require = 0" in flip
      and '"client.MixinRenderSystemFlipProbe"' in mixins and "out.addAll(present(flipNs / 1e6 / flips, pollNs / 1e6 / flips" in probe,
      "the GPU probe splits the frame hand-off: input/window message pump vs swap to the driver")
loader = (SRC / "client/ManpadsSightLoader.java").read_text(encoding="utf-8")
check("net.minecraft.Util.backgroundExecutor().execute(loader);" in hud and "NativeImage.read(in)" in loader and "NativeImage.read" not in hud
      and "if (l == null || !l.done) return false;" in hud,
      "MANPADS sight decoded off the render thread, started when a launcher is held; plain sight until ready (10-25: 200 ms first aim)")
print(("PASS" if fails == 0 else "FAIL") + " client_perf")
raise SystemExit(1 if fails else 0)
