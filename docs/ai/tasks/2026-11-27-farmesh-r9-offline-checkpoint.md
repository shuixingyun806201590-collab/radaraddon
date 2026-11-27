# R9 — final offline audit checkpoint (2026-11-27)
Baseline R8 ba3852dae7312eb7192c3087c13a79762d134c4c.
- 2d02393cb2a15da8f21166e08738fbedb8c20108: composite FBO setup restores renderbuffer and read/draw bindings on success/failure; invalid allocation falls back; depth clear temporarily disables scissor.
- d75f962a3c315e93cc19b1f36c033aa6d53f8179: world/on guard for composite, nested cleanup of uniform/VBO/state/textures, clear frame flags on failure and world teardown.
- No changes to VS physics, player tracking or geometry.
- Recompiled and ran exact R8 trim selector and reference test (Git blobs f857280ce541d5e63b9539c9f62b659751e0ca81 and b9cc99749067f29af86dd49460a00c4d19957ea0): 336 cases, 1,087,632 candidates, conditional removal check PASS. 13/13 source assertions for R9; these are structural checks, not actual GL behavior.
- Local original offline Python trace audit 10 assertions and original interval audit 12 assertions pass; raw latest trace reprocessed: 10863 single flip/poll intervals, 2 multi, zero timestamp mismatches. The older local interval script uses linear quantile interpolation; repository R5 script uses nearest rank. Do not conflate results.
- No full Forge compile, live OpenGL test or matched A/B performance test available in this environment. Do not label this a confirmed repair.

## Remaining integration acceptance
1. Compile candidate using the existing project build, confirm jar identity. Use same hardware, shader config, render distance, seed, equivalent fresh route and seated third-person camera. Preserve frozen e576983 as baseline.
2. Run ordinary stationary and 200 m/s terrain flight, then additional speed/higher-altitude checks only after baseline passes. Record player front/back third-person visibility, ordinary entity/particle/audio controls and terrain coverage, including chunk transitions. No gameplay changes.
3. Verified from DhGroundMesh command registration: /radar_farmesh trace start, /radar_farmesh trace stop. For separate observational stall run use /radar_farmesh trace start stacks (sampling affects timings); stop as above. Keep TXT, CSV, latest.log, Spark all-thread report. Capture actual server tick data, not only frame-sampled last tick. Run 3 matched repeats, compare frozen versus current; use isolation flags from R6/R8 only when failure reproduces. Keep settings unchanged within a pair.
4. Check world reload, resize, BSL on/off, water and land coverage, no stale framebuffer, no new GL errors. Require no intermittent player disappearance before declaring visibility fixed. Performance target is historical range, not guaranteed.
5. If live validation fails, record exact timestamp and failing config; do not make further speculative performance tradeoffs without evidence.
