# Native DH campaign preparation checks

Baseline: `integrate-20261014@4f1098cbe0bb630d0b32b144108753b67ea4880d`.

## Production behavior

- Existing, genuinely sited cities use `CampaignCityFarWork` with the native DH preparation service when the entire snapshot footprint is observed. A legacy viewer can still select the legacy service when the native viewer does not cover that footprint. Each lease fixes its backend and original `ServerLevel`; pond dependencies follow the same route.
- Native static node scenery is separate from weapon activation. It does not assign `CampaignNode.placed/placing` or call weapon placement. It uses the existing revision-3 compound seed, site identity, player protections, expected-state writes and ownership journal. Revision-1/2 villages, unsited cities and late external-road-link retries retain their existing nearby behavior.
- One optional static compound is active at a time. Plot columns, clearance blocks, road samples/cross-sections, template decoding, plan construction and journal validation are resumable. Each tick is limited to 128 planning steps and a 0.5 ms elapsed-time check between steps. Write slices keep the existing maximum of 64 attempted writes and the same elapsed-time check. These are cooperative budgets, not a hard real-time latency guarantee for an individual Minecraft method.
- Current preparation dependencies are limited to four chunks. Waits stop after 200 ticks and back off. Plan memory is capped at 65,536 cells, per-job planning at 2,000,000 steps, template totals/site writes at 262,144. Original near `plotFloor` and `path` methods remain text-identical to the frozen baseline; only the shared persistent identity and writer refresh hooks are reused.
- Optional far work reads only already prepared road masks/centerlines, so it cannot accidentally initiate the old whole-road lazy scans. Cold caches wait for the existing road lifecycle. No-road graphs need no such cache.
- Resource I/O uses one fixed daemon worker and a queue of one. Cancellation retires queued requests without making a replacement worker for a blocked reader. The worker captures the resource manager/name, not a world; main-thread code only polls its own finished future, then resolves palettes and decodes the in-memory string incrementally. Inputs are bounded at 4 MiB characters, 48,600 blocks and 256 palette entries. The shipped metadata order is supported. Unsupported resource-pack metadata/order pauses this optional far path; the original near loader remains unchanged.
- Construction, tree removal, repairs, shape/curve completion, roof/wire fixes, undo/restore/teardown and static placement notify native DH refresh through the campaign boundary. Player-edit protections and no-respawn journals remain in effect. Campaign pause/disable, viewer withdrawal, world unload/change and node relocation release transient preparation.

## Reproduce

Run from the repository root. `RUNTIME` must contain the official 1.20.1 mapped server jar and bundled libraries listed in its `classpath.txt`.

```bash
python tools/ai/dh_native_poi/campaign/run_village_checks.py --runtime "$RUNTIME" --output /tmp/native-village-checks
python tools/ai/dh_native_poi/campaign/run_city_checks.py --runtime "$RUNTIME" --output /tmp/native-city-checks
```

The runners use actual `net.minecraft` classes. Level I/O, resource content, ticket services, road queries, planner boundaries and unrelated campaign services are explicit fixtures. They do not replace Minecraft classes. Probe subclasses of the actual Minecraft world/chunk types are allocated without starting a game server. Fixture limits must not be mistaken for a Forge integration run.

## Results, 2026-12-10

| Check | Result |
| --- | --- |
| Production village/native preparation source compile against official MC 1.20.1 | PASS |
| `NativeVillageChecks` | PASS, 184 assertions |
| Production city build/work/far/pond/lease source compile against official MC 1.20.1 | PASS |
| Existing remote city regression | PASS, 370 assertions |
| Native/mixed-viewer/pond source-retirement cases | PASS, 14 assertions |
| Nearby city completion with short/long missing-neighbor intervals | PASS, 18 assertions |
| Block edit between bounded shape scan/application | PASS, 214 assertions, including 200 repeated-wait assertions |
| Original nearby village plot/path source comparison | PASS, identical methods |
| `git diff --check` for campaign sources/tests | PASS |

The village checks include complete candidate siting, complete expected-state journal publication before any writes, the final pending entry surviving a missing chunk, protection/player edits, no repeated placement, unchanged weapon flags, bounded dependencies, wait backoff, viewer/pause/relocation release and blocked resource I/O with a bounded physical worker/queue.

The city regression scripts are adapted from the existing `farmesh_v2_city` and pond test fixtures, preserving their checks while supplying the new explicit constructor world and native service boundary.

## Not established by these checks

This is not a complete Forge/modpack compile or `reobfJar` result, a live DH persistence/synchronization/render result, a restart acceptance test of the user's world, or a same-scene FPS/MSPT measurement. Official MC API compilation and isolated behavior checks do not establish DH visual success or a performance improvement. The root task owns full-build and integration evidence.
