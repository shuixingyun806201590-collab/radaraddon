# FarMesh R4 repeated review — 2026-11-27
Continues R1–R3 on the same branch; no merge or game installation.

## Confirmed source defects addressed
1. A short suspend/resume could revive an L1 pass that was still blocked in DH. Add pause serial (distinct from world epoch) and reject publication/retry writes from cancelled passes, including macro results. Keep SEEN cache across ordinary pause. This does not interrupt a single blocking DH API call.
2. The tier builder caught RuntimeException and published a potentially partial buffer. End/release if possible, then propagate to outer FAILED marker; preserve live tier rather than swap partial output. A cleanup failure is attached as suppressed; no attempt to reuse invalid builder.
3. Old 1.5*reach far plane and high-air interpolation did not guarantee inclusion of outer tiles. Bound by outer square diagonal + full top-tile diagonal, altitude, curvature sag and safety margin, never below old 1.5*reach. This is a conservative geometric estimate for intended rings, not a guarantee for arbitrary stale/teleported live buffers or GPU visibility.
4. Fog estimate could average occupied horizon pixels. Sample exact scene/DH depth at each probe, skip occupied samples before bright-outlier selection, use previous fallback when no candidates; restore DH texture compare mode. No extra render pass/readback; an additional DH texture lookup/state query may add CPU overhead. A depth-clear cloud can still affect sky tone.
5. World teardown directly destroys retired live/staging buffers instead of creating then discarding new fences; preserve shared-buffer dedup.

## Validation
Actual OpenJDK 21 javac run of source DhGroundHighAir.java verified identical Git blob 8f73fde32a31160cd19e669850b281f5be994208 and FarBoundCheck.java blob aafd58c2fb7c03c33ae9c260a3daaf886841fde6. 769,920 projection scenarios passed default and again with noLowRadiusRestore (1,539,840 total). These validate the formula over a synthetic range, not render output. Source contract 17 assertions and simulated cancellation 54 scenarios passed using fetched branch contents; not a real multithreaded test. Full Forge/GLSL and runtime not executed.

## Forecast and validation matrix
- P0 persistent slow frames after landing: original trace has spikes with little FarMesh upload work. DH's own chunk generation/database, GPU queue, GC, integrated server can still dominate. Repeat normal vs L1 disabled; compare P95/P99/1% lows, stage time and stacks. Do not claim that FarMesh caused all delay.
- P0 near 1000m color mismatch: no-pack haze correction is physical-model approximation; DH final RGB is not sampled. BSL guarded reference only valid if sky/depth availability and water predicates agree; broad ocean color bands or land seams may remain. Capture matched time/weather, fixed camera and owner/depth debug at 500/1000/2000 and both render paths.
- P1 climb/descent between 2–8km: intentional altitude radius transition changes apparent horizon; effective curvature is combined with bend ramp and may not be monotonic. Check continuous video and A/B noLowRadiusRestore.
- P1 long distance/teleport: larger far plane protects outer tiles but may slightly affect depth precision; stale live tiles or actual missing data may still leave holes. Check extreme pitch, diagonal view, high speed, fast teleport, thin coastlines. Existing legacy depth threshold can reject geometry near clear depth; don't reduce global protection blindly.
- P1 saturated GPU: fences avoid intentional wait but extra fresh allocations/driver upload may still stall or raise VRAM; inspect reused/busy/failed counters, VRAM and P99. A/B noFencedReuse. Resize/pack reload/world exit test.
- P1 BSL sky probe: no valid samples -> fallback, lag from temporal averaging, scene-only if no DH texture, cloud/solar contamination remains possible. Check rain, sunrise, looking down, rolling camera and pack reload. NoLowWaterHaze isolates R3.
- P2 low FPS cap/slow hardware: adaptive read pacing can reduce correction throughput even on intentional 30 FPS cap. Test static capped vs uncapped, check L1 offered/limited/backlog. noAdaptiveDhRead isolates R3. Macro opt-in remains disabled baseline.
- P2 water cull benefits land, not open ocean; compare dry skip count, don't expect same speedup everywhere.
- P0 build: compile full Forge sources and GLSL first; if errors, do not deploy. Compare baseline JAR and one R1–R4 candidate under same conditions, then targeted individual A/B only on failure.
