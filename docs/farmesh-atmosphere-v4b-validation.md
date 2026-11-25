# Guided Atmosphere V4b — DH dual-depth candidate
Code commit: ebc53a089849494afeb9b47bcfc2107d0f9743ba
Baseline: V4a `5a1e1ee98a93484943740fadeb39605717f7eed1`.

## Scope
This is an experimental DH-side candidate classifier, not a true BSL material ID. Oculus 1.20.1-new DHCompat#getDepthTex and #getDepthTexNoTranslucent expose the post- and pre-translucent DH depth. DHCompatInternal#copyTranslucents is called in LodRendererEvents before the separate transparent pass when the water framebuffer exists. See https://github.com/Asek3/Oculus/tree/1.20.1-new/src/main/java/net/irisshaders/iris/compat/dh and https://github.com/IrisShaders/docs/blob/main/src/content/docs/current/Reference/Mod%20Support/distant_horizons.mdx.

The pair must be distinct, have known projection planes and identical dimensions matching the main target. The source must have DH rendering enabled and a separate transparent framebuffer. This verifies availability, not per-frame snapshot freshness. The shader requires a positive depth difference above 2e-7 in normalized depth, at least max(0.5 block, 0.1% of front axial depth) for a finite background, and the existing sea-height and relief constraints. A cleared background is accepted if the front and sea-height evidence are valid. Opaque samples are rejected with a compatible pair. All reference search stages use the same classifier. Without a pair or for scene-owned pixels, V4a's geometric classification remains in effect. A water surface that does not write depth, near-sea translucent nonwater, depth quantization or stale snapshots may cause false negatives or false positives. BSL original pixels remain untouched. No new texture allocation, render pass or readback is introduced; extra sampling/reflection/state queries may cost GPU/CPU time.

## Completed checks
Numerical JS mirror of the shader predicate (not GLSL execution), thresholds cross-checked against the committed source:
- PASS: deep water (expected true, actual true)
- PASS: shallow <0.5 block (expected false, actual false)
- PASS: no seabed / clear behind (expected true, actual true)
- PASS: opaque flat ground (expected false, actual false)
- PASS: reversed pair (expected false, actual false)
- PASS: sky / invalid front (expected false, actual false)
- PASS: raised translucent (expected false, actual false)
- PASS: invalid back >1 (expected false, actual false)
- PASS: API absent fallback (expected true, actual true)
- PASS: scene-owned fallback (expected true, actual true)
- PASS: subprecision gap (expected false, actual false)
Static source checks:
- PASS: pack pixels discard
- PASS: mesh-only water correction
- PASS: fallback uniform reset
- PASS: restore borrowed texture binding
- PASS: restore borrowed compare mode

## Opus in-game acceptance
- Checkout code commit (or latest branch head), build via the project's normal Gradle workflow; verify Java compilation, shader compilation/linking and no GL errors.
- Same camera, world, time, settings and BSL version: capture V3.2, V4a and V4b at noon, dusk, midnight and rain. Include coastline, open sea with/without visible bed, low island, mountain/trees, shallow water, glass at sea level, and camera near/underwater.
- Run `/radar_farmesh status`. Record `DH dual-depth candidate` versus `geometric fallback`; check shader reload, DH disable/enable, resolution changes and world changes. A reported candidate path is not proof that the depth pair is fresh or that water writes depth.
- Verify V4b does not recolor pack-owned pixels, preserves mesh land, and does not introduce new bands. If water correction disappears while the candidate path is active, first inspect whether the DH water program writes depth and whether both textures represent the same current frame.
- Compare GPU frame time and FPS at identical settings; record median and 1% low FPS after warm-up. Do not assume zero overhead.
- If regression occurs, compare directly with V4a baseline above. No main/release branch changes.
- Next: verify BSL's actual material channel and encoding for the installed pack version, or capture a dedicated DH material mask during dh_water/dh_terrain; avoid assuming depth alone proves material identity.

No full Minecraft build, GLSL driver execution or GPU benchmark was performed in this session.
