# Guided Atmosphere V4e — local full-resolution seam reconstruction

Code 5013a36656f69e7ce88d00141f1acad457f8f8ea; baseline V4d a8614957a836eca2bb4cbe9dee33e7db83b2a378 (doc head 0bcc11fbd0f2428610c038ced73da60c7d632448). Experimental branch only.

## Motivation
V4d dusk report from the user: underlying sea tone warmer; dark contour reduced; residual bright line and granular diagonal band; center/right maximum pixel jump 8.7/29.0 vs V4c 7.3/23.0. These figures are the tester's reported results, not reproduced measurements. No assumption about the exact source of residual artifacts.

## Changes
- Preserve V4d regional air, weather/depth haze and water material tag. Quarter-resolution MRT remains broad mesh-only color matching in the new path; pack alpha ratio now carries a padded search hint (18..28 px falloff), not reverse share.
- For candidate full-resolution receiver pixels use a bounded directional local distance estimate (four rings, eight rays, max 18 screen pixels and limited by EdgeReach). Refine actual ownership crossing with five bisection steps, veto protected/mesh-land crossings, estimate normal by a symmetric owner stencil, select inset material-qualified anchors, average symmetric tangent samples with depth/height/color rejection. This is not a global SDF or an exact Euclidean distance transform.
- Use a continuous distance falloff at fixed confidence and a shared local target. Pack share at most 30%, target RGB component correction capped .035 and display luma -0.012/+0.025; full-resolution receiver must pass the existing strict dual-depth and neighborhood guard. Mesh converges near the seam while retaining increasing local residual away from it. Broad field remains a prior/fallback. No proof of monotone output for spatially varying references/guards.
- Coarse hint and nearby-owner probes avoid most expensive local searches away from the seam. Can miss very thin/complex seams or candidates when both hints fail. A material-rejected local pair falls back to broad mesh correction and no pack write. No true BSL material ID; dual depth is evidence, not identity. No added persistent GL textures, draw calls or readback sites; per-pixel cost may increase.
- No edits to main/release branch.

## A/B and diagnostic flags (JVM, restart)
- Default V4e local reconstruction on. -Dradar.farmesh.v4e.noReconstruct=true restores V4d normal path (same other settings).
- Existing v4d.noRegion/noSeam and v4c.noHybrid remain accepted. noSeam by itself does not disable the new local algorithm; use noReconstruct for exact V4d comparison.
- -Dradar.farmesh.v4e.debug=N : previous 1 ownership, 2 depth candidates, 5 base mesh tone, 6 distance, 7 haze, 8 air, 9 pre-seam. 4 absolute correction and 10/15 signed luma of new path; 11 coarse search hint in V4e (old share in legacy); 13 signed local distance (cyan mesh, magenta pack, dark beyond support), 14 local blend (white strongest). 3 is old broad field, not local pack blend; use 14 for local. 12 pack guard. 0 normal.

## Checks
23 numerical mirror/static checks passed: ideal planar ray search on 40 points at five angles (using true normal for projection, max error 0.213 px; does not validate shader's estimated normal or real geometry), signs, fixed-confidence falloff, caps, zero-share and equal-tone cases, hint taper, code invariants and unchanged resource-call counts. No Java build, full GLSL compile/link, Minecraft render or GPU timing in this session.

## Opus acceptance
1. Build current branch, confirm Java/GLSL and no GL errors. Same frozen dusk/noon camera as V4d. Capture V4d, V4e default, V4e noReconstruct, optionally noHybrid. Compare full-resolution crops, not just resized montage.
2. Save debug 1/2/9/10/11/13/14 at dusk. In particular compare the marked dark/bright contour and right diagonal. Use debug 13/14 to verify distance estimate/support follows actual seam rather than coarse-cell grid.
3. Measure center/right jump, signed luminance extrema, 2-5 px and 8-16 px side mean difference, foliage RGB and orange water outside seam; include multiple cross-seam scanlines rather than a single maximum. Desired center <=4.3, right <=17 first / <=10 stretch, foliage R within +/-2, no visible dark/bright ridge or speckles, maintain V4d regional color. Goals not achieved measurements.
4. Check coastline, thin island, tree silhouette, shallow/no-bed water, camera motion, multiple resolutions, DH reload, real GPU timings. If geometry is rejected, do not raise reverse-write strength indiscriminately. Diagnose owner/anchor/field support first.


## V4e.1 review follow-up
Code e576983849aba9320e467295204b658587aefc59. Supersedes the original V4e code for the next test.

- Fixed the dependency of the fine seam search hint on a successful coarse color pair. Independent coarse ownership probes now populate the existing pack alpha even on early color-pair rejection; zero mesh alpha still excludes hint-only texels from color reconstruction. Valid color means remain premultiplied by their actual alpha. Debug 11 shows the absolute alpha difference scaled by four, including hint-only cells. This is a sparse bounded hint, not complete geometric coverage.
- Fine search now checks candidate endpoint and intermediate material evidence, requires scene dual-depth evidence when available, continues past grazing ring hits, and retries the search ray normal if the stencil normal fails either anchor. Estimated normal projection is bounded to 70–100% of the ray distance. This improves rejection of unrelated foliage and reduces missed valid edges, but strict tests may reject shallow or non-depth-writing water. Broad mesh-only fallback still applies.
- Pack receiver guard is checked before costly local search, after a spatial gate. The direct fallback includes diagonal and immediate owner probes. Extra ownership checks can still raise cost; no additional passes, texture allocations or synchronous readback sites.
- 19 further numerical mirror/static checks passed (hint-only support, premultiplied color recovery, legacy path, endpoint/segment predicates, normal fallback, receiver guard ordering, existing protection and resource-call counts). No full GLSL driver compile/link, Java build or GPU benchmark performed for V4e.1.
- Test V4e.1 by default; compare with V4d using noReconstruct. If possible also test original V4e code 5013a36656f69e7ce88d00141f1acad457f8f8ea. Save debug 2/11/13/14 to distinguish no hint from rejected depth/material/anchor. In particular confirm the right diagonal does not disappear from the local distance view due to stricter depth tests. No claim that the seam is already visually fixed.


## User-selected freeze — 2026-11-26
- User decision: freeze the atmosphere work at V4e.1 and use it as the selected integration baseline. Exact tested source: e576983849aba9320e467295204b658587aefc59, preserved by branch `freeze/farmesh-atmosphere-v4e1`. Do not advance this freeze ref for further experiments.
- Valid BSL dusk bench report: [28-v4e1](https://github.com/shuixingyun806201590-collab/radaraddon/blob/bench/fullbench-b-results/docs/ai/tasks/img/farmesh/fullbench-b/28-v4e1-e57698384/README.md). The first DH-disabled run was invalid; the corrected rerun had zero Java/GLSL errors and reduced the visible staircase/bright seam. Not a full real-GPU or all-scene acceptance.
- V4f tested experimental source 0e9e96467807d84db806fb268ec5f14d012ff847 remains on `feat/farmesh-atmosphere-v4` (documentation may advance). [30-v4f report](https://github.com/shuixingyun806201590-collab/radaraddon/blob/bench/fullbench-b-results/docs/ai/tasks/img/farmesh/fullbench-b/30-v4f-0e9e96467/README.md): land field changes mesh-land pixels, but no scoreable land seam and water/protected-pixel differences comparable to repeat-capture noise; no demonstrated incremental seam benefit. Do not integrate V4f by default. Preserve its implementation for controlled future A/B, not a finding that it cannot work.
- Keep FCL on `issue/farmesh-far-island-flat`, independently iterated; integrate with the frozen V4e.1 only after focused compatibility/regression checks. No main/release merge, jar build, deployment or branch deletion in this freeze decision.
