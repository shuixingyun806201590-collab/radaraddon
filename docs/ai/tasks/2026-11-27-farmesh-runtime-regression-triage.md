# FarMesh runtime regression triage — 2026-11-27

Baseline: 7596724ed1c2168d1c5217bd94ed8056a069206e; separate diagnostic branch, no production code/config changes. User reports stable VS cruise and intermittent player visibility, visual effects and audio issues. Startup screenshots were taken before flight, not evidence of inactive VSPEED during cruise. Installed JAR hash still unverified.

## Evidence
- Frame trace: 10,865 samples, 204.2 s, 53.2 FPS mean, P99 72.22 ms, 1% low 8.1 FPS, worst 812.33 ms. 282 frames >50 ms, 46 >100 ms. At estimated 180–220 m/s: 3,631 samples. This is camera-speed estimate, not ship telemetry.
- >100 ms frames: median whole 123.26 ms, recorded world-stage offset 41.03 ms, residual 88.65 ms, FarMesh render stage 4.44 ms; 32/46 residual >half whole; 13/46 flip+poll >half whole, 8/46 GC event, 17/46 sampled server tick >50 ms. >50 ms: 187/282 residual >half whole. Offsets and overlapping timers are not exclusive CPU attribution; render-thread CPU timer is coarse. Frame readings of server tick are repeated samples, not a count of independent ticks.
- latest.log lines 7493–7531: 14 cruise samples report 200 m/s, Y187, physics 56–60 Hz; maximum reported server tick 2184.9 ms. Log reports 20 TPS but long server stalls are real. Lines 7512/7529 show RiderChunkGate leaving pending full-chunk reads to vanilla. These are evidence of waits, not proof of cause for visibility. Keep collision and block-entity safeguards.
- Lines 389–394: VS transform_particles LevelRenderer mixin cancelled; ControlCraft camera LevelRenderer modifyX injection failed after Embeddium world renderer merge. This is an explicit compatibility warning, not a confirmed runtime cause. Lines 5968/5974: multiple mods modify Embeddium rendering classes. Do not blindly disable all culling or replace renderer state.
- Spark link from user: https://spark.lucko.me/itTHkZgfAl ; call tree not yet independently retrieved. Do not infer stacks.

## Next acceptance (neutral entities and player)
1. Preserve current JAR/configs; no change to VS terrain/collision/speed, ticket or packet policy in this round. Verify installed JAR hash and mod versions first.
2. In a disposable world, use third-person player, ordinary passive mobs and normal environmental particles/sounds as visual controls. Compare standing still, moving normally and existing cruise; record visibility and whether debug hitboxes still appear. Compare existing candidate to prior working build with identical mod set and shader state.
3. Isolate FarMesh draw path using its documented existing toggle (verify command in source/tab-completion), then shader state. Do not change multiple switches per run. If player visibility still fails with FarMesh off, prioritize camera/renderer compatibility. If it disappears only with FarMesh on, review GL state ownership/restoration and scene depth interactions before changing code.
4. Use frame trace start/stop, record timestamps of flicker and ordinary environmental sound dropout, collect latest.log and frame CSV. Capture client/server Spark stacks for stalls separately, with identical settings; note whether pause/map/autosave occurred.
5. No performance regression accepted until matched real-game tests confirm player visibility and previous flight stability; no speculative physics changes. Do not claim missing sound assets, cancelled mixins, or slow frames prove a common root cause.

Raw user logs and screenshots not committed (contain local paths and account identifiers). This is a diagnostic handoff, not a fixed build.
