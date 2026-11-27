# R6 — historical FarMesh performance regression isolation (2026-11-27)

Baseline frozen source e576983849aba9320e467295204b658587aefc59; previous tested candidate 7596724ed1c2168d1c5217bd94ed8056a069206e; R5 7266129b602c27918e65ace1cbb6f10586667d15. Source identity of the historical trace jars is not proven. No raw user files copied into repository.

## Recovered trace measurements
Speed-estimate bands inclusive; linear percentile interpolation; FPS is reciprocal mean sampling interval, not proof of GPU presentation. Server tick observations repeat the last tick across frames, not independent server samples.

| trace | speed band | rows | seconds | interval rate Hz | P99 ms | >50 ms % | sampled server P99 ms | median height above sea |
|---|---|---:|---:|---:|---:|---:|---:|---:|
|1795651888464|900–1100|20944|275.19|76.11|35.62|0.45|16.41|287.12|
|1795655462921|900–1100|5272|53.73|98.12|40.22|0.44|47.53|352.77|
|1795655650818|900–1100|4381|47.53|92.18|42.22|0.48|40.15|352.77|
|1795651888464|180–220|8317|91.94|90.46|37.20|0.46|15.46|287.76|
|1795719888150|180–220|360|6.91|52.13|62.05|2.22|116.94|34.88|
|1795729867018|180–220|3631|70.52|51.49|75.55|3.61|141.66|126.08|

Latest 200-band: all flip/poll counts exactly 1. Compare older A 200-band vs latest: median level-end offset 1.364 -> 7.015 ms; median remainder 7.74 -> 8.42 ms; median FarMesh render stage 0.573 -> 2.911 ms; median part draws 176 -> 402, shader applies 8 -> 18. A composite timers zero, latest nonzero, height and render paths differ; cannot attribute difference entirely to a version. 64 of 131 latest >50ms intervals spend over half after the recorded level-end offset. Main conclusion: both ordinary world render workload and long-tail stalls matter. Latest stationary-ish (<5m/s) interval rate 54.89, P99 59.39 ms, so slowdown not limited to speed. No temporal markers for missing player model; no causal claim.

## Code isolation
Commit 37886c766f78810589f57946c5b60679c4be6cfb adds opt-in -Dradar.farmesh.opt.legacyPermitGovernor=true to DhGroundServer. Outside urgent mode, checks permits every 20 ticks and acquires missing half all-or-nothing as in frozen code. Default unchanged. Urgent priority remains in effect unless explicitly disabled for A/B via existing -Dradar.farmesh.opt.noVsPriority=true. Verify reported legacy permit governor status. This is an isolation switch, not a demonstrated speed improvement. Six source assertions passed; no Forge build or real GL test.

## Matched acceptance
Run R5/R6-default first, then legacy governor only, then noVsPriority only, then both only if required to isolate. Frozen V4e.1 independently as historical anchor. Same world seed and fresh equivalent route, identical altitude, renderer settings, shaders, camera, JVM and hardware; 3 repeats per cell; run ordinary terrain-flight and seated player visibility checks without additional gameplay effects. Record raw trace CSV/TXT, latest.log and Spark all threads. Use opt-in slow-frame stack sampling separately (command registration must be verified before use; capture can affect timing). Compare frame interval rate, P95/P99, >50ms rate, level/remainder, per-pass CPU timings and server tick sample distribution; record actual server tick metrics separately. Include player visibility and ordinary particles/audio as controls. Do not alter player/chunk tracking, gameplay, collision or physical terrain rules for this audit. No production merge or release claim until measured. Preserve frozen branch.
