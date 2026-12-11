# SEAD R3: HUD stores icon state and grouping

Executor GPT-6; reviewer pending; builder/deployer Grok 4.6 after independent review.
Baseline integrate-sead-dead-20261210@7cac2954b2e16dcd03d60c6b5505ac84f5a9369e.
Owned production paths: client/hmd/StoresVisuals.java, HudStoresBar.java, StoresIconDraw.java (new), StoresGroupSnapshotCache.java (new).
Goal: reduce redundant RenderSystem state calls and per-frame pylon grouping without changing visual icon models, selection, image scale, item foil/glint, 20km battle or shader state.

Acceptance:
1. Test original item call/scissor/pose/dim and exact legacy property A/B, except unwind.
2. Test packet-snapshot invalidation on new array and logout.
3. Full mod Forge reobfJar+sealCores / dedicated client+server load / BSL/Oculus pixel and frame-time A/B.
4. No cached snapshots survive logout; do not regress custom item renderers or dynamic effects.
All unrun items NOT_RUN; no merge/deploy without independent review.
Tech index checked; the previous fleet-icon atlas GPU regression is the relevant invalid approach.

- 本机统一合线回执：R1/PR39、R2/PR40、R3/PR41、R4/PR42均包含于b238b4e73e54；完整编译/reobf/seal通过，27CE2B18已部署海猴并备份3781。专项结果与实机未验边界见[统一交付卡](2026-12-11-flight-stalls.md)。
