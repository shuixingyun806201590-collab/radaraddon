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

## Subsequent review iterations
- 97553fb6: close initialization failure cleanup; verify actual private texture dimensions after allocation; skip invalid picture without leaving framebuffer bound.
- 0523c0bc: preserve twilight sky and align shader fallback with mesh/disk/haze; reject degenerate view/projection matrices.
- e064582b: gate DH L1 publication across forget/queue clear, suspend when disabled, stop batches on >=25 ms read and back off; verify 1x1 fog attachment.
- Final follow-up: synchronize the actual and cached GL texture unit before restoring bindings; add regression checks.
- Remote cross-check: 20 source contracts and 804 sampled twilight alpha points passed in chat. The checked-in Python test is expanded, not executed from a local repository. Still no full Forge/GLSL compilation or live visual/performance test.
- DH backoff is cooperative; an in-progress DH API call cannot be interrupted safely by this patch. No claim that DH internal locks or OOM are resolved.

## Visual target lock (reference-driven follow-up)
Reference images: Brown University Engineering balloon (~32 km), AirPano stratospheric flight (35–37 km), USRA Earth Science Picture of the Day 35 km balloon. Links: https://engineering.brown.edu/news/2017-09-29/space-engineering-group-launch-high-altitude-balloon ; https://www.airpano.com/360article/stratosphere/ ; https://epod.usra.edu/blog/2011/01/-weather-balloon-launch-into-the-stratosphere.html . These are qualitative references, not calibrated radiometry or exact 50 km captures. Do not copy lens flare or fisheye distortion.
- 8 km: blue zenith, continuous bright atmospheric horizon, readable terrain/clouds.
- 20 km: substantially darker upper sky, bright limb, clouds remain below viewer where appropriate.
- 35 km: almost black zenith, thin smooth blue atmospheric limb, visible earth/terrain/clouds, white sun without blue mask.
- 50 km: near-black zenith, narrow limb with smooth optical transition, distinct land/sea/cloud fields, no polygon boundaries or white seam. Keep the Minecraft square sun small, no fake camera streaks; shader pack owns its existing sun/bloom.
- 80 km: further gradual darkening; no altitude hard switch. Visual target is artistic, not exact Earth geometry. Keep approved low-altitude V4e.1 style.
- Use fixed FOV, exposure/time/weather and pitch/roll for A/B. 8/20/35/50/80 km, sun toward/away, noon/sunset/night, BSL on/off, sea and land; compare horizon width, zenith luminance, seams, cloud distribution, stability. Quantitative palette checks are not screenshots.
- 7999fcb8: exponential local-density zenith palette; optical column controls upper limb, underside-only transition; narrower high-altitude halo; BSL grade earlier and protects real pack geometry from coverage fade. The 525 sampled checks ran in chat (representative clear-day fog, 5 altitudes, finite/range/order/continuity). Calculated zenith RGB: 8 km 31/66/122, 20 km 7/14/27, 35 km 2/4/9, 50 km 1/3/6, 80 km 0/1/2. These are display-space model values, not calibrated camera results.

## Planet radius target (user-approved)
Default and unloaded-config fallback: 3000 km radius (6000 km diameter). One-time client migration of stored 300 km legacy default; other radii preserved, later explicit 300 km choices remain possible after migration. This works on remote multiplayer without relying on server-side migration. Normal mesh generation range unchanged; outer visual coverage/800 km extension remains a separate unimplemented task. At 50 km the unshifted parabolic tangent is about 548 km away, so edge mismatch is a known risk until coverage is extended. No actual game compile/test in this environment.

## Planet V3 analytic backdrop and cloud continuity
406ed28b implements a shared analytic, unclassified surface backdrop under the actual curved tangent, using the same shifted parabola as FarMesh, including depth-clear BSL path. The new outer layer is a visual fallback only: no new real terrain, no generated geography, no increase in chunk requests or visual claim of 800 km terrain coverage. 7272 sampled weight/angle/radius/start combinations passed in chat. Follow-up: high-altitude cloud octaves now tile exactly at the CPU's 192 km coordinate wrap, use 24/8/3/1.5 km scales with more separated cloud systems. Low-altitude pattern is unchanged; the transitional mix still inherits the legacy pattern's wrap limitation. Real extended cloud geometry and far terrain data beyond current reach are still outstanding. No full compile or game validation.

## Further Planet V3 review
600aea74: direct (non-pack) analytical outer cloud backdrop, bounded at 800 km or cloud tangent, same cloud field and terminal colour in sky/mesh. Existing cloud geometry is unchanged, overlap may need visual tuning; BSL owns clouds and is deliberately excluded. 2832 ray intersections checked in chat. Follow-up: altitude-aware far plane includes square diagonal, altitude and curved sag, preserves old low-altitude projection; BSL coverage uses separately supplied real ring reach instead of deriving it from projection far. No new actual terrain data; the analytical cloud cap is not a promise of real terrain coverage. Full Forge/GLSL compile and game validation remain required.

## Follow-up recovery review
Guard all six BSL texture allocations against inherited pixel-unpack PBO binding; restore it even on exception. Scene-depth allocation failure observes the existing retry cooldown. Edge MRT now validates both allocated sizes and retries independently instead of permanently disabling the correction pass. Clear pack fog history and resources on world exit/switch. Start diagnostic query after the fog sample. No extra per-frame queries for PBO handling (allocation only). These are source-level corrections; no GL execution yet.

## High-altitude cloud pattern scale review
The 192 km repeat from Cloud V3 is too short for a view extending hundreds of km. High-air cloud noise now uses a separate 3072 km wrap and integer cell hash, with common offset in sky, mesh shadows, normal and dynamic cloud shaders. The legacy low-altitude coordinates remain unchanged; the old pattern's wrap limitations remain during partial blend. No extra noise octave or texture, but visual appearance and shader compilation require real tests.

## Sun V3-B / Twilight V3 / BSL V3 first pass (after 8 user screenshots)
User approved starburst concept. Maintain radius 3000 km and noon terrain. Smaller angular square core (0.037 vs 0.054), antialiased edge, two narrow orthogonal primary rays and weaker diagonal rays, bounded halo and warm horizon colour, no lens ring/flare sprites. Directional twilight palette and opacity separate from weather and daylight; hide vanilla flat lower sky at deep night while preserving overhead vanilla stars. Shared direct terrain terminal colour. BSL blend mode uses depth-clear angular grade with compact pack-sun protection rather than protecting all white pixels; no second BSL sun or bloom, attenuate false cloud mixing and share directional terminal colour. This is a post-tone compatibility patch, not pre-HDR Iris integration or full physical scattering LUT. Screenshots not reproduced here; compile and game validation outstanding.

## Sun V3-B follow-up iterations
c5224b8: antialias fine rays using angular pixel footprint, warm core and per-ray solar-disc occultation. 2400 sampled occlusion points passed in chat. 777506f: shared BSL terminal target, reduced high-altitude inherited fog density, compact solar protection; direct twilight water/haze and outer cloud use the directional palette. Final review: guard BSL coverage/terminal target when replacement sky unavailable, use one directional haze target for non-optical water and terrain, add zero-mean 4x4 sub-LSB sky color dither (not applied to material alpha/depth or strong solar core), extend source/numeric regression tests. No game or actual GLSL compile performed; BSL's already-baked bloom cannot be reconstructed from the final LDR image. Dither does not fix BSL bloom quantization itself.

## Sun V3-B.2 / BSL V3.2 — stability and ownership follow-up
- Preserve square orientation on the normal sun orbit; use a nondegenerate tangent basis near the Z poles, limit projection denominators for back-facing derivative lanes, and guard invalid solar vectors.
- BSL keeps the visible part of its own solar disc per ray and a weaker continuous angular halo shoulder; no new bloom or second sun. Exact per-attachment depth sampling for sky eligibility protects DH and opaque silhouettes. No change to the low-altitude owner classifier, material alpha, planet radius or pass count.
- 13032 solar basis directions, 15075 mask samples and 5 shared GLSL function comparisons passed via independent in-chat numerical/source checks. Checked-in Python suite extended; not executed as a local suite. No actual GLSL compilation or game validation; post-tone correction still cannot recover baked HDR/bloom. Pole fallback orientation may change close to the Z pole; normal Minecraft solar orbit is unchanged.

## Sun V3-B.3 — direct mesh water and twilight stability
Guard direct mesh solar vector using the same fallback as direct sky and pack; use its normalized elevation consistently for terrain haze and optional reflective water, reuse twilight blend rather than recompute it, and regularize the degenerate light/view half-vector to avoid invalid water glints. 3608 independent numerical half-vector samples passed in chat, and the direct-path unguarded expressions were replaced. Normal finite unit vectors outside the tiny regularized region retain their previous glint. No extra render pass or texture lookup; actual compile and game validation still pending.

## Cross-path review
The immediate source re-read found the private after-pack water branch still had the older halfway normalization. Consolidated both sites into waterHalfSpec and verified exactly two call sites and zero occurrences of the old direct or pack-water expressions. The existing numerical test covers the shared formula. No change to existing material alpha or low-altitude normal lighting beyond the near-zero regularization.

## Planet V4 — user-approved 5000 km radius
Default and config-unloaded fallback are now 5000 km radius (10000 km diameter). One-time client migration updates 3000 km settings and unmigrated 300 km legacy settings; other choices remain unchanged, including a previously migrated explicit 300 km. Later edits to 3000 km are preserved once the 5000 marker is set. An existing explicitly chosen 3000 km is indistinguishable from the prior default and migrates once, by the user's request. Terrain, horizon, cloud and projection already derive from the common configured radius; actual mesh reach, chunk requests and 800 km outer-cloud cap are unchanged. At 50 km the unshifted parabolic tangent increases from 547.7 km to 707.1 km. At 80 km the ideal tangent exceeds the existing 800 km cloud cap; no claim of complete cloud or terrain coverage. 15 tangent comparisons and 28 modeled migration cases passed in chat; test suite expanded to cover 5000 km in surface and cloud ray geometry. No Forge/GLSL compilation or in-game validation performed.

## Atmosphere V5 A — layered twilight and wider analytical clouds
Preserve existing noon palette; add directional local solar elevation at the limb, broad Rayleigh-like angular lobe, narrower aerosol forward lobe, weak antisolar rose band, and a deep-night gate found necessary during numerical checks. This is artistic display-space approximation, not physical ozone radiative transfer or a global terminator. All three sky/terrain/pack GLSL atmosphere functions remain identical. Direct analytic outer cloud cap increases from 800 km to 1000 km, clipped to the cloud tangent and faded before its cap; BSL still owns its clouds. No terrain reach, pass count or texture allocations changed. 630 illumination comparisons, 1515 cloud weights and 5 shared function comparisons passed in chat. Local Python suite, GLSL/game compile and GPU timing remain unrun.

## Atmosphere V5 B — solar optical halo and noon fast path
Preserve B's square core and primary/secondary rays. Derive solar halo amplitude and warmth from the existing curved atmospheric column along the solar direction, with tighter diffuse halo in thin air and smooth forward cutoff. Keep per-ray occultation and derivative AA. At noon, all three atmosphere paths bypass twilight calculations with identical weather desaturation. 3620 solar optical-halo samples and shared atmosphere parity passed in chat. No second bloom, new render pass, or texture. Extra solar-column work requires GPU measurement; the fast-path performance benefit is unmeasured. Still no real compile or live game test.

## V5 C/D architecture notes — not implemented
Repository inspection: DhGroundMeshAfterPack captures depth at AFTER_WEATHER and composes after Iris final at AFTER_LEVEL; sceneOpaqueDepth borrows Iris private RenderTargets by reflection. A pre-tonemap integration must negotiate the exact installed Iris/Oculus version, shader-pack attachments, ping-pong ownership, GL formats, projection/depth conventions, and handoff before final tonemap/Bloom. Do not write an arbitrary colortex or disable the working after-pack path. Add an opt-in capability probe and fail closed when unsupported. Existing DhGroundTile has nine tiers (8–2048 block cells), and DhGroundConfig meshKm is bounded 4–128 km, default 64. Do not add a fourth tier or blindly increase the existing server radius. Design a separate coarse, truth-backed macro terrain cache with explicit unknown/coverage mask, bounded memory/request quotas and seam blend; preserve existing rings/packet schema and never fabricate geography. Benchmark landing with both prior flight traces before enlarging real coverage. Current 1000 km is only the analytical no-pack cloud cap.

## Atmosphere V5 B.1 — repeated edge-case review
Azimuth at zenith/nadir or a vertical sun is undefined; fade the directional twilight term in a small pole neighbourhood. 2005 modeled pole samples and three-way atmosphere source parity passed. Reject singular/nonfinite after-pack inverse projection before composite work, using existing finally cleanup; no new GL allocation or pass. The matrix guard is source-reviewed, not tested against a live GL context. Actual compile and game validation still outstanding.

## Atmosphere V5 B.2 — immediate compile-contract and ownership review
B.1 used an enhanced for loop on MATRIX; the declaration is FloatBuffer, not float[]. Corrected to absolute indexed reads (does not change buffer position). Added the existing borrowed DH opaque-depth attachment to the sky eligibility predicate when available; no new texture allocation or readback. 19208 modeled depth/availability cases passed in chat; actual GL formats and Java/GLSL compile still unverified. The previous B.1 intermediate commit is superseded and should not be built alone.

## Atmosphere V5 B.3 — compositor hot path review
Fail closed for a zero-size depth attachment; discard non-clear sky before evaluating its colour. Both remaining highSkyGradeClear call sites have an explicit clear-depth gate (direct or via fractional highCoverage). Remove the duplicate depth sampling in the mesh fade path and skip the optical target on zero-strength pixels. 384 modeled coverage cases and call-site contracts passed in chat. This is a source-level optimization; actual GPU performance and shader compilation remain unmeasured. No change to existing water ownership/alpha or new pass.
