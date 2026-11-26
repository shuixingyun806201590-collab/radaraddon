# FarMesh regression R2 — 2026-11-27
Continue R1 on the isolated fix branch, deployed source anchor 017295eca. Do not merge unrelated integration work or modify world/config files.

## Implemented
- After-pack owner, material tags, depth distances, regional probes and water guards use exact texels at each attachment's own resolution. The primed mesh-owner path short-circuits before irrelevant scene/DH reads. No extension of pack reverse-write authority, no new fog pass.
- Shared depth prime samples DH at main pixel centres rather than integer corner mapping. Stable perspective depth inversion replaces cancellation-prone formula in prime and legacy DH cover. Existing sky cutoffs and depth biases unchanged intentionally.
- Camera height for PackFog.z independent of optional weather tone; avoid incorrect 64m geometry confidence with weather tone disabled.
- Run the full-resolution seam proximity gate once; retain receiver checks, broad mesh-only prior and fine search.
- Water-only direct composite skips a part only if its build emitted no water triangles, including old/new morph and adaptive fine samples. Unknown metadata conservatively draws. Identical-byte VBO reuse preserves metadata. Entire dry tiers skip shader setup. Ground pass, legacy, pack, water depth prime, clouds and haze remain unchanged. Status exposes dry water-pass parts skipped last frame. A/B switch -Dradar.farmesh.opt.noWaterPartCull=true.

## Validation
Executed source-contract assertions against retrieved R2 source and equivalent JS numeric checks: 12 source assertions, 225 float32 depth cases, 180 pixel mapping cases, all 417 passed. Worst relative float32 depth-inversion error 8.67e-8 in these synthetic cases; old formula could divide by zero for extreme tested plane ratios. Added persistent Python regression test tools/ai/test_farmesh_regression_r2.py for local reruns; Python test itself not executed here. No full Forge compile, GLSL compile or game test. No measured FPS gain or confirmed screenshot fix yet.

## Next build/acceptance
Build branch independently, record JAR hash. Compare exact same world, weather, time, pack, render distance, DH settings, resolution, FPS cap and route vs deployed baseline and R1. At 1000 height inspect DH/FarMesh seam, moving/rotating camera, thin silhouettes, sea and islands, both no-pack and BSL. Repeat low flight trace and fixed-position trace; use /radar_farmesh trace start and stop, separate stacks diagnostic run. Compare status dry water-pass skips and draw calls; cull opt-out A/B isolates this change. Keep HDR/macro disabled for baseline. All-water scenes may show little benefit from dry culling. If color seam persists, use owner/depth diagnostics and matched screenshots to distinguish color calibration from geometry mismatch; do not arbitrarily enlarge blending across land. No change to low-altitude radius from R1.
