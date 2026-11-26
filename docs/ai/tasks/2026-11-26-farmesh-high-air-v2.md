# FarMesh High Altitude Air V2 — 2026-11-26

Owner: GPT / FarMesh high-air branch only. Base: 1b9ceb930 (V1). Freeze and integrate branches untouched.

Implementation commits:
- 76c9127a: analytic no-pack sky, independent square sun/neutral halo, curved optical column; legacy fallback.
- 6ec22648: after-pack coverage weight independent of material tags, pack-owned sun, high-altitude cloud/shadow clusters.
- 8b215b6a: temporary framebuffer retry, GL restore/abort, DH L1 landing pressure and epoch guards.
- 2614cf63: stable artistic curvature tangent, cloud-height tangent, direct sky terminal colour matching.

Checks performed in chat: 19 numeric assertions (finite/ordered optical columns, decreasing zenith density, tangent identity) and 12 source contracts on the remotely fetched files. No Forge compile, GL compile, deployment, or live game validation in this environment. Test script added for local repetition.

Acceptance matrix (not yet run):
1. No-pack and BSL, camera heights 8/20/35/50/80 km, noon, sunrise, night, rain; pitch/roll sweep; sun near frame edge.
2. Compare against V1 and frozen V4e.1. No blue solar cutout, duplicate bloom, hard polygons, white lines or sky/mesh mismatch. Direct renderer uses colour convergence and opaque depth, not alpha blending; pack uses actual composite coverage weight.
3. BSL enable/disable/reload, resize, world switch; confirm recovery and no stale scene use. FBO retry is not proof of VRAM causation.
4. Repeat both flight traces, high-speed cruise to normal speed/landing, compare p95/p99/max frame time and DH stack samples; pressure guard only limits FarMesh L1 reads, not DH internal lock contention.
5. Check land/water/cloud ownership, depth priming and cloud-shadow alignment; retain stable low-altitude path.
6. Run tools/ai/test_farmesh_high_air_v2.py, existing FarMesh tests, reobfJar --offline with sealCores in local authorized environment. No integrate merge until real visual/performance validation.
