# V4d — regional twilight atmosphere and dark seam control

Code: a8614957a836eca2bb4cbe9dee33e7db83b2a378; V4c baseline 76647e4ae9c14d948d12d2c8120c5343cf6053d3 (validation doc head a75d27d293e645b869afc736d39438bf9c92eab3). Experimental branch feat/farmesh-atmosphere-v4.

## Motivation
Opus' frozen-time BSL 8.4.02.2 test: V4c center/right jump 7.3/23.0, foliage red deviation -9, orange water +1, no large fog blobs. New visible dark contour follows the seam; right-side mesh looks gray-green. Reference: bench/fullbench-b-results docs/ai/tasks/img/farmesh/fullbench-b/25-v4c-76647e4ae/README.md. Underlying cause is not established by the screenshot alone.

## Implementation
- Regional air: reuse up to 8 horizon UV probes, sample slightly above them only where scene and DH depth are clear, smooth weights in screen x, clamp probe colors against temporally smoothed global sky. On tagged mesh water only, mix this regional haze source into the old haze color. Strength is twilight-dependent, rain-attenuated, zero at noon/midnight. Maximum haze-source per-channel adjustment 0.15, actual composite adjustment further reduced by existing haze factor. No changes to the cloud detection, base lighting or distance fog formula. If no clear probe contributes, regional estimate falls back to global sky. This is an empirical display-space approximation, not a physical BSL LUT.
- Dark contour: disable V4c's distance-dependent target transport in default seam mode; match the observed reference instead. Limit the shared target's pack-side negative luminance budget to .012, cap the actual pack correction after the color envelope clamp to -.012/+ .025 in normalized display-space luminance. Mesh cap -.09/+ .24 times field weight. Use continuous quadratic residual damping rather than the previous high-weight threshold. Stronger color-guided interpolation reduces unrelated reference contribution. These controls reduce risk of a dark or bright ridge; they do not mathematically guarantee a monotone spatial profile.
- Vegetation: retain dual-depth receiver and sea confidence checks; additionally veto cardinal and diagonal samples of protected/mesh land pixels and require same-source water evidence for sampled pack pixels. No true BSL material IDs; same-height translucent nonwater remains a possible false positive.
- No extra persistent textures, passes or synchronous readbacks; regional probes and diagonal checks add shader sampling cost, measure on hardware.
- Signed-delta debug reflects the final pack write-band cutoff. No main/release branch changes.

## JVM flags (restart)
- Default: regional and seam fixes both on.
- -Dradar.farmesh.v4d.noRegion=true : isolate seam fix; preserve old haze source.
- -Dradar.farmesh.v4d.noSeam=true : isolate regional fix; restore V4c seam behavior (including transport, unless disabled separately).
- Both flags true: V4c normal-path A/B control with same existing V4c flags.
- Existing -Dradar.farmesh.v4c.noHybrid=true and -Dradar.farmesh.v4c.noTransport=true still recognized. Transport is bypassed when V4d seam guard is on; the status "atmosphere on" refers to the legacy transport setting, not the regional toggle.
- -Dradar.farmesh.v4d.debug=N (0 normal, 1-4 prior ownership/candidate/weight/absolute delta, 5 raw tinted mesh water, 6 log distance 0..60km including sea-plane fallback if depth invalid, 7 haze amount, 8 selected haze RGB, 9 pre-seam composite, 10 signed luma delta: red darkens/green brightens, 11 shared pack fraction normalized to .30, 12 full-resolution pack guard). Debug outputs intentionally replace normal rendering.

## Verification in this session
20 numerical mirror/static checks passed for twilight gating, rain reduction, nonwater unchanged, regional cap, luminance budgets, share taper, damping, receiver guards, and unchanged GL allocation/draw/readback call counts; 3 follow-up static checks passed for the cardinal veto, signed diagnostic, and protected-owner discard. No full Java build, driver GLSL compile/link, real Minecraft run or GPU benchmark performed in this session.

## Opus acceptance
At the same camera and settings as V4c, compare V4c, V4d default, noRegion, noSeam, and both off. Include dusk and noon; add rain/night if feasible. Capture full-resolution debug 1/5/6/7/8/9/10/11/12, particularly the marked center dark contour and right diagonal. Establish whether the dark line is already in debug 9, or only in signed correction 10. If the gray-green area is not owner 1 water, do not tune regional mesh haze to fix it. Compare scanlines perpendicular to seam for signed luminance extrema, center/right jumps, foliage RGB deviation and orange water outside seam. Targets (not achieved results): center <=4.3, right <=17 first / <=10 stretch, foliage red within +/-2, orange water within +/-2, no visible dark/bright contour or broad fog. Verify noon remains acceptable and GPU frame time on actual graphics hardware.
