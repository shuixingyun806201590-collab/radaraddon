# R5 low-flight performance guard and risk preparation

User observed repeated pauses/apparent deceleration during high-speed flight at Y=160 on the previous build. The exact installed SHA and a matched flight trace are not yet available. This change targets a plausible load amplification chain, not a proven sole cause.

## Implemented
- Low cruise entry height above sea <512 and estimated horizontal speed >=80 m/s; exit >=640 or speed <55. Frame pressure uses last >=25ms, median >=22ms, or pending colours >=128. No vehicle/physics speed modification.
- Bound request allowance in cruise, count pending colour jobs plus outstanding requests. Per request max128 normal cruise /32 pressured; stop adding requests at pending+owed 512/128 respectively. Non-cruise request behavior unchanged. Duplicate concurrent colour jobs rejected.
- Use limited DH feed during cruise, existing hard-pressure and cancellation guard retained.
- One new tier rebuild in flight during cruise, count existing BUILDING and READY, round-robin dirty tiers. No discard of live mesh. Use rotating upload lanes under cruise. Existing in-flight work not cancelled simply because speed changes.
- Bound truth retry queue with existing source-priority policy and tier mask, cap stale recolour scans to 64 per invocation, volatile truth generation.
- Status counters: held requests/builds, duplicate replies, peak colour backlog, slow texture flush >=4ms and max duration. Append 9 CSV columns without changing prior column order: low_cruise, cruise_pressure, colour_pending, ready_parts, truth_pending, requests_held_total, build_held_total, slow_flush_total, fence_busy_total. No extra GL readbacks.
- A/B: -Dradar.farmesh.opt.noFlightGuard=true isolates most cruise guard changes; truth queue safety remains. Existing noAdaptiveDhRead/noLandingPacer/noFencedReuse flags remain.

## Verification
Fetched current source: 22 source assertions and 41,472 modeled combinations of height, speed, hysteresis state, last/median frame time and pending workload; 43,798 total assertions passed (includes source assertions). JS model of policy, not a Java/Forge build or real multithreaded test. No measured FPS gain.

## Prepared failure matrix
1. At Y=160, fixed speed route, warm vs fresh chunks, compare same JAR settings and noFlightGuard toggle. Use existing /radar_farmesh trace start and stop; capture status at end. Repeat no-pack and BSL. Keep stacks off for baseline; separate stacks trace on reproduction. Check whether low_cruise actually engages (height is above sea, speed is camera estimate updated at ring cadence).
2. If visual pause but integrated server tick stays <50ms, examine whole_ms, solid/transl/level timing, CPU, flip/poll, GC, pending, slow flush and fence counters. If server ticks >50ms, investigate vanilla/DH generation, FarMesh server workers, physics, and synchronous chunk-unload truth reads; multiplayer requires server-side TPS/MSPT and profiler, CSV server_tick_ms blank there. Neither case conclusively proves causation; capture Spark independently.
3. If colour_pending/ready_parts remain high and actual visible detail falls behind, measure latency and compare guard A/B. Request limits intentionally trade throughput for stability; never claim zero latency or change physics to hide stutter.
4. If backlog stays low but slow frames recur, don't tighten guard further blindly. Inspect driver stall/GC/DH own rendering. Existing R4 risks remain: matched 1000-height color screenshots, 2–8km climb/descent video, 30/50km sky, thin coastlines, diagonal views, teleport, resize and pack reload, VRAM saturation. Run R4/R5 matched tests, do not combine experimental HDR/MacroLOD changes.
5. Validate Forge + GLSL before deploying. No merge, no JAR installation, no live benchmark performed in this session.
