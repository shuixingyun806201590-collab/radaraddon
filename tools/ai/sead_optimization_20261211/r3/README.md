# R3 / SEAD weapons stores GUI

Base: integrate-sead-dead-20261210@7cac2954b2e16dcd03d60c6b5505ac84f5a9369e.
Branch: perf/sead-r3-stores-render-20261211.

Original Spark 0f6OLcYwvj recorded ~8.9% inclusive Render thread in HudStoresBar, ~6.8% in its 3D icon path; these are sample ratios, not predicted FPS gains.

Changes:
- No texture-atlas reimplementation: the existing FleetIconCache A/B said cached fleet icons could be +0.7ms GPU / +1.0ms CPU.
- `StoresIconDraw`: real `GuiGraphics.renderItem` remains for every shown icon; per-item scissor, 3D pose, foil, item renderer and dim overlay unchanged. The default removes only redundant outer Lighting and RenderSystem depth state toggles. The Forge/NeoForge 1.20 GuiGraphics API handles these internally. JVM fallback `-Dradaraddon.storesLegacyIconState=true` restores the exact original wrapper. **Potential shader pack differences require actual BSL/Oculus pixel validation.**
- `StoresGroupSnapshotCache`: identity-based caching of the current replace-on-packet `SensorFeedCache.AirborneFeed.pylons` only within `HudStoresBar.render`. The selection and input transforms remain independent; logout retires the cache and screen state. No cache of mutable NBT and no weapon UI state changes.

Tests:
- `python tools/ai/sead_optimization_20261211/r3/run_check.py`: compiles exact production StoresIconDraw + StoresGroupSnapshotCache with isolated Java17 stubs, 11,805 assertions normal and 11,805 with legacy flag; checks exception unwind, clipping, draw count, pose, dim overlay, and cache packet invalidation.
- Local Java17 fixture output and source git blob SHA recorded under test-results.txt.
- **NOT_RUN** full Forge Gradle reobf/seal, shader-pack pixels, dedicated server and real 3D model/GL profiling. This change cannot be reported as an FPS gain until same-JAR BSL A/B has passed.
- Existing PR #39 HUD dashed batching is separately pending; no overlap.

No network, registry, dimension, VS physics, save, damage or render distance changes.
