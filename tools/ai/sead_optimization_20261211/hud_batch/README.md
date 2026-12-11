# Radar HUD dashed guides: batched GUI vertices

Candidate: `perf/sead-hud-dash-batch-20261211` from `integrate-sead-dead-20261210@f5ca72cf`.

## Reproduction (Spark 2026-12-11 20:11-20:15 SGT)
Client profile NBdOkGjUrX: `HudRadarScope.dashedV` ~4.67%, `dashedH` ~1.21% of Render thread inclusive samples in the default radar scope; `GuiGraphics.fill` dominates both subtrees. These percentages are inclusive and may overlap nested calls. No proof of GPU frame time saving.

## Exact change
- `HudRadarScope.dashedV/H`: default calls new `HudRadarDashBatch`, which appends **the same 1px×2px / 2px×1px rectangles** via existing `GuiShaderSafeMesh.quads()` and `quad()`. Same ARGB, pose, GUI `RenderType.gui()`, Z=0, dash positions/lengths and vertex winding; one buffer lookup per line rather than `g.fill()` for every dash.
- Unchanged radar model, occlusion, filters, contact physics, sensor updates, scan volumes, HUD layout/selection and weapons.
- JVM fallback `-Dradaraddon.hudLegacyDashes=true` restores exactly the old two `g.fill()` loops. Default (unset/false) is batching.
- No calls to GL state overrides, shader program changes or canvas-side allocations. Does not introduce client code to dedicated server.

## Evidence and limitations
- `python tools/ai/sead_optimization_20261211/hud_batch/run_check.py` compiles actual production helper with OpenJDK `--release 17` and only test-only GUI stubs, checks 24,072 random/edge cases vs original fill rectangles and normalized ARGB. Every non-empty line takes one buffer lookup, preserved ordering and winding. Fallback integration/source guards run separately.
- This does **not** run actual Forge, Embeddium, Oculus, BSL, a RenderType GUI flush, or the real item-model renderer; identical pixel output must still be verified in-game.
- The ~4.1% `StoresVisuals.blitIcon` hotspot comes from `GuiGraphics.renderItem()`. Do NOT naively batch or cache it as texture without testing NBT/glint/animated models, scissor and lighting. No change to icons this round.
- `reobfJar --offline`, sealCores, and matched-client Spark before/after FPS/P95/P99 still NOT_RUN in this environment. No game jar deployed. Only Grok4.6 deploys `integrate-*` according to AGENTS.

## Same-build A/B
Build once from the candidate. Run same seeded world/camera/seat/radar targets and BSL settings; set `-Dradaraddon.hudLegacyDashes=true` for old path and false for new path (separate launches). Measure client Spark `HudRadarScope.dashed*`, median and p99 frametime, FPS, 1%low, native GL time, note radar layout screenshots. Server/PAC/chunk/road results should remain unchanged. If scene has radar not visible, test is invalid.
