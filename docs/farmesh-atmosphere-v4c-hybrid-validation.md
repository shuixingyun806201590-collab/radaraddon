# Guided Atmosphere V4c hybrid: V3.2 visual convergence + V4b protection

Code: 76647e4ae9c14d948d12d2c8120c5343cf6053d3; V4b baseline f2b85bd4ef0fda11361f7ce575b831b37d876af4. V4c one-way prototype 63f4c63e91398fe6eeb326fa5fd34f9886a4de1c. No release-branch changes.

## Goal
The supplied Opus frozen-time dusk measurements favored V3.2 for seam jumps (center 4.3 / right 19.7 vs V4b 9.3 / 28.3) but V4b for original tree/water red-channel deviations (+1/+1 vs -15/-11). These numbers are tester reports, not measurements reproduced here. Preserve V4b for protected surfaces, recover V3.2 shared-tone convergence at eligible open-water seams.

## Implementation
- Directional search/refined owner boundary, inset water anchors, inward local mean, path veto, confidence-adaptive reach, four-tap color-guided reconstruction, correction interval to avoid added overshoot.
- Shared effective display-space atmospheric transmittance using the existing weather/distance haze model and bounded transport of the observed pack reference; NOT physical BSL LUT or true radiance reconstruction.
- Borrow Oculus scene depthtex1 via optional reflection to IrisRenderingPipeline.renderTargets, getDepthTextureNoTranslucents().getTextureId(); verify current scene copy, main depth identity, distinct texture and dimensions. DH uses existing V4b depth pair. Both are translucent-surface evidence, NOT material IDs or proof of current-frame freshness. See https://github.com/Asek3/Oculus/blob/1.20.1-new/src/main/java/net/irisshaders/iris/pipeline/IrisRenderingPipeline.java.
- For reverse correction, require dual-depth candidate at full-resolution receiver, sea confidence >= .85, >=2 same-source coherent neighbor samples, and reject any same-owner neighbor that fails. Geometry-only fallback can guide mesh but cannot authorize a pack write.
- Shared target = mix(pack mean, mesh mean, share), share <= 0.30, encoded in existing second MRT alpha; field reverse share tapers from 2 to 14 screen pixels (quarter-size reconstruction may extend the effective band slightly). Mesh takes the larger correction; pack change capped at .06 per channel (~15/255) with guard, field confidence and target envelope. Mesh has modest residual damping near strongly supported seams. The pack outside the supported narrow band is discarded in normal mode. No depth writes or extra framebuffer, texture allocations, passes or synchronous readbacks. Extra shader work/samplers may increase cost.
- These are provisional coefficients; shallow water, non-depth-writing water, same-height translucent nonwater, stale copies and complex coverage can cause false negatives/positives. Original BSL pixels are intentionally NOT invariant within eligible water band. Actual material protection and performance require in-game measurement.

## Local A/B flags (JVM arguments, restart)
- Default: hybrid on, atmospheric transport on, geometry-only candidate override off, debug off.
- -Dradar.farmesh.v4c.noHybrid=true : disable reverse correction and mesh residual damping (one-way comparison, not exact V4b).
- -Dradar.farmesh.v4c.noTransport=true : disable bounded atmosphere transport.
- -Dradar.farmesh.v4c.geometryFallback=true : allow low-confidence geometry-only DH anchors for mesh matching; does not authorize reverse pack writes.
- -Dradar.farmesh.v4c.debug=1 : ownership, blue mesh water, brown mesh land, purple pack, dark protected.
- debug=2 : depth candidate green, rejected red, unavailable yellow (pack only).
- debug=3 : mesh field weight grayscale, pack correction support red.
- debug=4 : absolute RGB correction amplified x4.
- debug=0 : normal; debug views deliberately replace normal image for diagnostics.

## Checks performed
Numerical mirror and static source checks only (no shader driver execution, Gradle build or game run).
- PASS: ideal paired means converge
- PASS: reverse cap per channel
- PASS: no reverse correction without guard
- PASS: no reverse correction with missing share
- PASS: no reverse correction with hybrid off
- PASS: no reverse correction beyond 14-pixel field reach
- PASS: full mesh correction when no reverse share
- PASS: field share round trip
- PASS: no added overshoot at existing glint
- PASS: zero field confidence leaves both owners unchanged
- PASS: envelope exhaustive sample
- PASS: no added render draw calls
- PASS: no added texture allocations
- PASS: no added synchronous texture readbacks
- PASS: receiver requires strict dual candidate
- PASS: sky / near protected
- PASS: unit 9 binding restored
- PASS: unit 9 compare mode restored
- PASS: debug default off

## Opus acceptance
1. Build latest branch and check GLSL compilation/linking; compare identical frozen-time camera with V3.2, V4b, V4c default and V4c noHybrid. Include noon/rain/night and coast/low island/glass/trees/bed/no-bed. Record status for scene depthtex1 and DH pair; capture debug 1–4 at dusk.
2. Primary targets: center jump <=4.3, right <=19.7 initially (stretch <=10), tree and water outside the correction strip near 0 red-channel deviation, no new halo. Check nonwater per-pixel diff against noHybrid and baseline. Do not treat targets as results.
3. Check camera motion, resolution changes, shader reload, DH toggle, same-frame freshness and actual depth writes. Record GPU frame time and FPS. No assumption of zero overhead.
4. If right still fails, inspect debug 2 and 3 to distinguish unavailable depth candidate, rejected pairing and insufficient support before tuning strength. BSL material ID/LUT integration remains outstanding.
