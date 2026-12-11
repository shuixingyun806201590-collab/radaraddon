# SEAD R4: blast submission and section-update overhead

Base: integrate-sead-dead-20261210@7cac2954b2e16dcd03d60c6b5505ac84f5a9369e
Branch: perf/sead-r4-destruction-stalls-20261211

The earlier SEAD logs showed 235ms combat ticks, multiple near-ground detonations with 1,536 rays and thousands of changed blocks; the Spark client 0f6OLcYwvj profile samples Render only and does **not** establish this R4 path as its principal stall. Existing DestructionJob already performs one real damage commit per `step()` and has 64-cell settle, 256-voxel-ray staging and a 2..15ms scheduler time budget. Do not bypass it.

Actual changes:
1. `WeaponDestructionService.filterEvents` keeps the complete upfront readiness checks and original Forge ExplosionEvent.Detonate once per domain. For a multi-domain/VS blast only, index *references* to uncommitted cells by dimension and ship ID, retaining original commit order, before the event loop. After event, the same cell instances are checked against the same retained BlockPos set; integrity hooks still run once per actually uncommitted/stable cell. Single-domain terrain blasts keep their exact direct-loop path, with no index allocation.
2. `WeaponDestructionService.settle` uses one local MutableBlockPos for six neighbour probes instead of allocating six immutable positions. Same six faces, same loaded-chunk validation, same old/now block notices.
3. `DestructionParticleBudget.exhausted` permits DestructionBreaker to skip levelEvent(2001) after the *existing* 32/tick budget has been reached. Old Mixin remains the authoritative increment and guard; skipping only avoids immediately cancelled events. Other events, BE drops, game events and setBlock notifications are unchanged.

Safety:
- Do **not** alter warhead power, damage, rays, block selection, drops, protected areas, block-change notifications, ticket retention, VS physical collision or the BLAST-6 stall watchdog.
- No batching of Level.setBlock or remote chunk broadcast; data would desync without full Forge/VS game proof. Client rebuild cost may still dominate later.
- TK-009 destruction wedge rules remain: every wait is bounded, expired jobs skip unreachable cells, F1 ordering and lease renewal unchanged.
- No new NBT, network fields, commands, or shaders.

Evidence:
- Locally compiled exact production DestructionFrameIndex and DestructionParticleBudget Git blobs under `javac --release 17`, then executed 6,000 randomized Forge multi-domain/ship/filter-order simulations plus 80 ticks × 1,700 particle-event checks; 142,242 assertions PASS.
- `python tools/ai/sead_optimization_20261211/r4/run_check.py` reproduces isolated helper tests and source boundary assertions.
- **NOT_RUN** full Forge reobf/seal, real CBC/VS Mixin behavior, packet batching, client chunk rebuild or Y200 PAC Spark/TPS A/B. No measured FPS/TPS gain claim. Independent reviewer must check all Forge event mutations before merging.
