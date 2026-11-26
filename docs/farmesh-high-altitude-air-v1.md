# High altitude air V1 (2026-11-26)

Base: feat/farmesh-v4e1-opt at 1257c89939fabe9dd64a3ec3e6bffd4dd8b8d46d. Separate branch, not merged into active island or V4f tests.

8 km and 35 km screenshots show blue/grey wash, hard sky latitude boundary and strong apparent curvature. Source: tint/zenith/opaque horizon overlays, distance haze in both mesh and pack compositor, density using curved geometry, cloud haze length saturating at 18 km. Default planet radius is a stylized 300 km. No radius or tile reach changes.

Changes: altitude weights, continuous angular sky dome, fade the legacy haze ring on CPU and opt-in GPU sky paths, height-adjusted cloud haze, bounded slant transmission in both paths, depth-clear blue daytime pack sky grade. Same pack transmittance for both seam references. No extra FBO, GL readback, texture, full-screen draw or terrain generation. Existing cloud classification, glint, tile generation, flight scheduling unchanged. Not full spectral Rayleigh/Mie/LUT or volume clouds; pack sky grade is conservative, not semantic cloud recognition. Sky object preservation and performance remain unverified.

Rollback: -Dradar.farmesh.noHighAir=true (restart). Compare same camera/FOV/time at 500, 2500, 8000, 12000, 35000m, pitch -90/-30/0/+30, noon/dusk/night/rain, BSL on/off. Include sky seam, sun/stars, clouds, glint, reach edge, resize/reload and flight frame trace. With a real Earth radius and ordinary FOV at 35 km nadir, a full disc should not be visible. Evaluate radius/reach independently.

Pre-submit: 4735 JS numeric/source checks including sampled bounds; no actual GLSL compiler, Gradle or Minecraft run. Candidate only.

Follow-up audit: separate sky weight and actual altitude from pack weather tone; dry daylight and opaque-depth guard on pack sky; use uncapped actual slant distance for high-air (bounded at 4 million blocks), legacy fog still clamps internally. Low-alt mesh bypasses extra optical calculations. 4166 additional JS numeric/source checks including fallback distance, bounds and uniforms. No compile or game run.

## V1 second iteration
Fix pack sky mode binding: cover/horizon use mesh texture, not Pic; sky grading now blend-only with frame dimensions, projection and depth gates. Actual horizontal range controls the sea-level optical column rather than artificial downward angle; ordinary mesh uses an independently reconstructed physical height and applies it to cloud shadow projection. Missing-depth fallback ramps from legacy estimate. Ordinary upper sky grade now depends on dry daylight; solar neighbourhood gets an angular opacity guard. These are artistic approximations; cloud/solar preservation and seam behavior need real captures. 2230 JS numerical/source assertions, including monotonic transmission and invariance to synthetic parabola, passed before commit. No Gradle or real game test. No extra textures, draw calls or chunk work.

Independent Java verification: copied the exact committed DhGroundHighAir.java (Git blob 2474a457a7a38b16a1ba0b15bcd20c3eaf9b2511 verified with git hash-object) into a temporary directory, compiled it with javac and ran HighAirTest. PASS 44709 assertions normal, PASS 48710 rollback. These are bounded parameter sweeps and helper-only checks, not thousands of distinct rendering tests. Reproduce from repo root with a temporary output directory:

```sh
out=$(mktemp -d)
javac -d "$out" src/main/java/com/yourname/radaraddon/dhground/client/DhGroundHighAir.java tools/ai/HighAirTest.java
java -cp "$out" com.yourname.radaraddon.dhground.client.HighAirTest
java -Dradar.farmesh.noHighAir=true -cp "$out" com.yourname.radaraddon.dhground.client.HighAirTest
rm -r "$out"
```

Still not compiled: full Forge integration or both real GLSL programs. Next test: one real build and a single consolidated set of 8km/35km captures, BSL blend and no pack, noon/rain/night, direct sun and vertical down, check low altitude and flight trace. If BSL cover/horizon mode is used, the pack sky intentionally remains unchanged. No changes to radius or generated cloud coverage.

## Integrated high-altitude and flight candidate (V2–V5 work)
20/50 km: replace coarse solar-hole mesh with analytic sky quad; omit legacy disk at full high-air; match terminal fog; exact parabola tangent at altitude; horizontal edge fade. BSL blend uses altitude-dependent limb width and reduces cloud classification at limb. Existing far clouds get cheap density relief and horizon fade, not volume geometry. Far-water glint broadened and weakened; skip ripple noise at zero weight. No radius change. New shader replaces old high sky draw, except transition where both draw. BSL cloud/bloom remain pack-owned. No full physical atmosphere LUT.
Flight 1795655462921 and 1795655650818: 13 >100ms frames all near 353m above sea; second trace 25/30 stack samples at DH 2.4.5-b read lock in MovableGridRingList via QuadTree/buildRenderList. GC recorded on 21/26 and 16/22 >50ms frames. Prior pacer 28/5562, 22/4463. Add 250ms severe-stall/fast-flight backlog recovery; preserve fair rotating lane and old disable switch. No direct DH lock fix: unsafe to skip individual locked iterators or reuse render buffers without lifetime audit. Need exact DH version source and on/off route A/B. 1895 JS numerical/source assertions, no full Forge/GLSL/game run. Rollback high-air and landing-pacer flags unchanged.

### Follow-up: recovery replay and conservative sky edge
The initial 250 ms hold was too aggressive on the supplied traces: approximate offline replay marks 1,898/5,562 and 1,545/4,463 frames. Use 160 ms after >=80 ms stall, or 60 ms after >=33 ms fast-flight/backlog outlier; preserve later expiry, no retrigger on missing median. Offline replay estimates about 9% of recorded frames in recovery rather than ~34%; this predicts policy duty cycle, not FPS, because the traces were produced by a different policy. BSL lower depth-clear sky converges toward the sampled terminal fog only when the sample is fresh; no change to pack native cloud ownership. Broaden smooth solar guard to protect square corners; actual texture size/FOV needs capture verification. Test source: tools/ai/FarMeshRecoveryTest.java; 11 JS policy/source checks before submission. No direct DH lock fix: public tag identified at GitLab core 2.4.5b (eb231793), source endpoint was inaccessible in this session. Avoid unverified mixin; root remains open.

### Verified after submission
Exact committed blobs (verified by git hash-object): DhGroundUploadPacer.java 7cb676df5105027fe69e20dc59284bc7a1a82974 and FarMeshRecoveryTest.java 5b91a4de556be6bd50bc606a3d7454f07a487ddf compiled with javac; PASS recovery boundaries and fairness. Exact far_high_sky.vsh 9f578a490299a3d3ff1939eb91e0633616ed4ff2 and far_high_sky.fsh c7ca8f43aaa3a4328688f482b8f8d890ccde9f90 compiled and linked in standalone Mesa 25.0.7 OpenGL 4.5 Core via EGL surfaceless software context; all four uniform locations active. This is not Forge shader registration or BSL runtime verification. Other changed shader programs and full Forge build remain unverified.
Replay using the previous CSV row as policy input and upper median of up to 8 prior whole frame times: recovery window active on 525/5562 (9.44%) and 398/4463 (8.92%), with 8/7 severe and 67/52 cruise triggers respectively. This is recovery-window duty only (not combined existing pacer), not performance prediction. Capture same route with DH enabled and disabled, and the original and new pacers; record P99, P99.9, >100 ms counts, backlog and near-tier lag. At 20/50 km capture sun, limb, nadir, dusk/rain/night, BSL blend and vanilla. Do not certify visual target or DH lock fix until real tests.

### Integrated iteration 2: optical consistency and fallback
Separate fog history from this-frame sampling flag; use current-frame fog for new pack transport/sky. Match the mesh tone for high-air fog and the lower sky, instead of relying on per-pixel bright cloud/solar picture as the fog source. Plain non-art path now has altitude-aware slant/edge haze too. Guard inverse projection determinant before analytic sky and preserve CPU fallback. Discard nearly transparent clouds after high-air edge fade. 3609 JS source/parameter assertions; not actual GLSL or Forge compilation. No change in low-alt legacy formula; no DH lock modification.
