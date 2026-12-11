# SEAD cockpit HUD dash batching / 2026-12-11

**Executor:** GPT-6 (isolated code branch), **independent reviewer:** pending; **builder/deployer:** Grok 4.6 after integration sign-off.
**Base:** `integrate-sead-dead-20261210@f5ca72cf26c341580d11b16a6ffe3b3c91f5d122`.
**Owned files:** `client/hmd/HudRadarScope.java` limited to two dashed private functions + A/B property, new `client/hmd/HudRadarDashBatch.java`, and `tools/ai/sead_optimization_20261211/hud_batch/` tests/docs. No other HUD/network/physics edits.

## Evidence/target
Spark NBdOkGjUrX Render inclusive `dashedV` 4.67%, `dashedH` 1.21%, both dominated by tiny GUI fill. Profile thread percentages do not equal guaranteed FPS improvements; cross-branch performance still unknown. Avoid repeating false claims about an installed PR37 build: the actual source tree is checked separately.

## Invariants
Same raster-dash geometry, alpha, bounds, ordering and integer rounding; use the existing shader-safe GUI buffer. Keep no cross-world state/cached HUD images. Preserve icon rendering as-is (per-item animation/glint/scissor risk). Don't change weapon parameters, display selection, stored options, network or VS/20km combat behavior. Do not change shader programs or lower detail.

## Implementation
Optimized path emits the old rectangles into one shared RenderType.gui buffer per line, instead of individual managed fill. JVM opt-out restores the unchanged old loops for single-jar A/B.

## Tests/acceptance
`python tools/ai/sead_optimization_20261211/hud_batch/run_check.py`: 24,072 exact rectangle/ARGB/winding checks with real production helper + stubs, baseline source checks. One buffer lookup per line. Test-only stubs NOT present in src/main.
- Static integration and isolated Java17 compile PASS. Must preserve expected old counterexample on baseline (old code has no helper). Real Forge build, Oculus/BSL pixel equality, client Spark A/B and low-altitude gameplay **NOT_RUN**; not signed off, not deployed.
- Future: inspect separate `StoresVisuals.blitIcon` 4.1% inclusive hotspot under real GL test before considering item icon caching. Also prioritize C2ME / vanilla terrain generation concurrency with a separate owner. No multi-system blind tuning.

- 本机统一合线回执：R1/PR39、R2/PR40、R3/PR41、R4/PR42均包含于b238b4e73e54；完整编译/reobf/seal通过，27CE2B18已部署海猴并备份3781。专项结果与实机未验边界见[统一交付卡](2026-12-11-flight-stalls.md)。
