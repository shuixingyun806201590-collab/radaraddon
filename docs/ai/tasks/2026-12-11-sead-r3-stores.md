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
