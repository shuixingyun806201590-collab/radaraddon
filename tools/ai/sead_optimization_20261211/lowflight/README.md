# SEAD low-flight background resource priority (candidate)

Base: PR #35 `17d67b55b91c62f74867079328619d0c984f85c5` (unmerged). Actual 2026-12-11 18:45 launch used Early Warning 0.1.7.0 build `5f43fbec0210` (not verified as this GitHub tree).

## Actual trigger

- Only a connected, nonspectator real player on a registered `create:seat` / `radaraddon:seat_2` flight seat, moving according to existing `RiderChunkGate` carrier-speed record.
- Uses existing VS world-position transformation; gates at 512 blocks above the dimension's sea level. This is **not** a precise 320m above-ground computation. Does not query a heightmap or request a chunk.
- Expiry 1.5 seconds after last observation, reset on server stop. JVM A/B override: `-Dradaraddon.lowFlightWorkPriority=false`.
- Unrelated riders, static seats, high-altitude flight, the server main thread and all nonplanning workers remain on the old path.

## Workload change

1. `CampaignPlanningBudget`: existing detached road/town planner 10ms work checkpoint: old rest=work; active low flight rest≈4×work (max additional rest to 80ms, never less than original overrun). No cancellation, no change to planning steps or outputs. A single long terrain operation still runs to completion; this is cooperative, not preemptive.
2. `DhGroundServer.prioritizePhysics`: hold back all but two visual terrain generation permits during low flight (auto 8 threads => 2 active). Worker pool and finished tiles unchanged. Restore normal adaptive governor and prior legacy behavior when flight ends; collision-terrain ahead and VS physics are separate and untouched.
3. No chunk ticket (far_objects, logical_ammo, AI, player), view distance, weather, cloud, rendering, explosion, seat movement or 20km combat logic changed.

## Why targeted here

`latest(3).log` from 2026-12-11: road zone 0 48,684 probes and 364s CPU, 59% plan at 18:53:24; 11,512 overworld holders / 6,538 ticking at 18:52:38. The ticket numbers **do not** identify a leak and are not used to delete any tickets. PAC damage and long tick events have separate causes. Historical hold/run paired test suggests planner activity contributes to FPS loss but does not prove this smaller throttle will recover it. DH combined-thread A/B was not an independent attribution. Real low-flight frame P95/P99 is still needed.

## Tests and sign-off

Run `python tools/ai/sead_optimization_20261211/lowflight/run_check.py` (stdlib + JDK17+, compiles real source budget with test-only pressure stub). This checks budget math, overflow, scope/isolation, interrupts, reset guards, unchanged visuals/tickets source boundaries. Does not test an actual Minecraft Forge environment.

**NOT RUN in this environment:** full Forge `reobfJar` + `sealCores`, Mixin launch, gameplay FPS and actual low-altitude performance comparisons. Do not deploy or merge until a Work/local environment builds and runs it.

Test identical worlds / altitude~Y200 / F15/SEAD same settings, loaded jar SHA recorded. Record mean/P95/P99/>100ms frames, MSPT/TPS, real road/town progress, DH pending/made, VS ship position/velocity and number of targetable projectiles; A/B disable property should reproduce old pacing. Check entering/leaving seat and switching dimensions, singleplayer + dedicated-server. If flight causes DH near-terrain gaps or route starvation, revert separately.
