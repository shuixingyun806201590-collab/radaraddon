# R10: flight performance regression and local seated player render observations

Base: eb9ea3f2f664fa209123d476d5031cbf201fa52a (integration includes R9 f16abd7). Independent branch: fix/farmesh-r10-stalls. No changes to physics, collision, gameplay, chunk ticket rules, LOD geometry or DH synchronization.

## Evidence and scope
- 1795756971549: 15,294 AFTER_SKY intervals, 67.19 Hz, P99 55.72 ms, max 305.49 ms.
- 1795757014236: 2,861 intervals, 76.93 Hz, P99 53.88 ms, max 393.92 ms. The slow-frame stack capture identifies repeated DH MovableGridRingList read-lock waits in two intervals. Capture itself can perturb timing. A separate sample identified DhGroundMesh.rings collection cleanup. These are observations, not proof of continuous CPU load or the cause of missing player pixels.
- Server spark report: docs/ai/reports/spark/2026-11-27-T7VF3tUi1N/README.md on base commit. Server thread only; no lock owner evidence. WorldEdit startup work is not sustained flight load.

## Implemented
- Replace EVER_ASKED diagnostic-only membership with a fastutil primitive long set and iterator. Same retention rule; no change to actual wanted tile set, ordering or request rules. No measured speedup yet.
- Optional -Dradar.farmesh.trace.lockOwner=true for slow stack traces only: attempts at most one targeted owner lookup per sampled interval, only after a fast initial capture matching DH read-lock signature. JVM may not report an owner; evidence is non-atomic. Not a lock fix.
- Optional -Dradar.farmesh.opt.noDhL1Feed=true isolates our optional DH database reader, not DH's own renderer or L0 terrain. Existing suspension/cancellation used. A/B only: disabling L1 can affect surface accuracy. Default off.
- Optional -Dradar.farmesh.trace.seatedPlayer=true records local player's front/back third-person completed observation windows, missing Pre/Post, observed cancellation and entity lookup mismatch. Filters shadow stages, incomplete windows, world/player change. No force-rendering, loads, positions, or GL mutations. Appends counts to manual trace TXT. No pixels or entity visibility conclusion from events alone.

## Checks and limits
- Exact source blob 2ed9b3db3106cafb4d5002984229b56a50336bc3 and test blob 79bdf138b45dbe5f424100fbf2c60ebb217dcde1 compiled with javac --release 17 (JDK 21); StallSamplerCheck 13 checks PASS, repeated with lockOwner=true, 13 PASS. Tests exercise signature and boundaries, not actual DH ownership capture.
- 20/20 structural source checks on the integration-based branch. No full Forge build; fastutil integration and Forge event registration require actual build. No runtime GPU or DH lock-owner verification.
- Build from this branch, preserve integration base and frozen V4e.1. Compare normal traces at identical route, height, camera, speed, rendering/shader settings. Use /radar_farmesh trace start and /radar_farmesh trace stop. Separate /radar_farmesh trace start stacks with lockOwner flag; do not treat it as a clean performance benchmark. For visibility enable seatedPlayer flag and use normal manual trace; note exact visual disappearance time and camera direction, and compare loaded/unloaded terrain. If event counts are zero, validate instrumentation against stationary seated baseline before interpretation. A/B noDhL1Feed in separate run; restore off afterwards. Send TXT/CSV and log. No full performance or player model repair claimed until real-world validation.

## Follow-up: diagnostic defaults
Lock-owner observation and local seated-player event auditing now default true, scoped to manual traces (lock-owner only with `trace start stacks`). Disable separately with `-Dradar.farmesh.trace.lockOwner=false` or `-Dradar.farmesh.trace.seatedPlayer=false`. Normal play outside traces still performs no diagnostic collection. The `noDhL1Feed` isolation flag remains false by design; it disables the optional terrain data source and is not diagnostic collection. Earlier source hash and test results above refer to the preceding revision; this defaults-only follow-up has source checks, not a fresh Java/Forge build.
