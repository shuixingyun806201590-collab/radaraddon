# Native DH campaign preparation checks

Baseline: `integrate-20261014@4f1098cbe0bb630d0b32b144108753b67ea4880d`.

## Production behavior

- Existing, genuinely sited cities use `CampaignCityFarWork` with the native DH preparation service when the entire snapshot footprint is observed. A legacy viewer can still select the legacy service when the native viewer does not cover that footprint. Each lease fixes its backend and original `ServerLevel`; pond dependencies follow the same route.
- Native static node scenery is separate from weapon activation. It does not assign `CampaignNode.placed/placing` or call weapon placement. It uses the existing revision-3 compound seed, site identity, player protections, expected-state writes and ownership journal. Revision-1/2 villages, unsited cities and late external-road-link retries retain their existing nearby behavior.
- One optional static compound is active at a time. Plot columns, clearance blocks, road samples/cross-sections, template decoding, plan construction and journal validation are resumable. Each tick is limited to 128 planning steps and a 0.5 ms elapsed-time check between steps. Write slices keep the existing maximum of 64 attempted writes and the same elapsed-time check. These are cooperative budgets, not a hard real-time latency guarantee for an individual Minecraft method.
- Current preparation dependencies are limited to four chunks. Waits stop after 200 ticks and back off. Plan memory is capped at 65,536 cells, per-job planning at 2,000,000 steps, template totals/site writes at 262,144. Original near `plotFloor` and `path` methods remain text-identical to the frozen baseline; only the shared persistent identity and writer refresh hooks are reused.
- Optional far work reads only already prepared road masks/centerlines, so it cannot accidentally initiate the old whole-road lazy scans. Cold caches wait for the existing road lifecycle. No-road graphs need no such cache.
- Resource I/O uses one fixed daemon worker and a queue of one. Cancellation retires queued requests without making a replacement worker for a blocked reader. The worker captures the resource manager/name, not a world; main-thread code only polls its own finished future, then resolves palettes and decodes the in-memory string incrementally. Inputs are bounded at 4 MiB characters, 48,600 blocks and 256 palette entries. Non-construction metadata is skipped one JSON token per step, including the shipped role/tags/walkTargets/doorways/roofStyle/verticalAccess fields. The whole template permits at most 65,536 metadata tokens, 32 nested levels, 4,096 characters per metadata string, and 128 top-level fields. Construction size/palette must precede blocks. Malformed or oversized overrides pause this optional far path; the original near loader remains unchanged.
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

## R1: real shipped-template regression

The independent review found that the original loader rejected real shipped metadata after the block list. The original 184 village assertions used a minimal synthetic resource and did not establish compatibility with the shipped templates. R1 corrects only the template metadata path and its tests.

- The exact `98ed991` production loader blob `91563a4a6af0232890d45fc917b2927aacc42e5d` fails on the actual `command_l.json` blob `326315dd90f857d0ff1c239a561fe547448e4fea`, with `unsupported template metadata: type`. This failure was reproduced before compiling the fix.
- All 12 shipped cluster resource Git blobs are pinned in `shipped-clusters-manifest.json` and verified before testing; resource contents were not changed.
- The fixed production loader accepts all 12 resources and preserves all 8,803 block coordinates/indices, dimensions, entrances, column heights and actual vanilla palette states. The official MC `BlockStateParser` parses the palettes; a constant substitute state is not used.
- A 4,096-element unknown metadata array requires exactly 4,099 additional calls. Nested metadata cannot replace construction fields. Cumulative token, depth and string limits reject excessive metadata. Invalid schema, duplicate fields, out-of-range coordinates, non-vanilla palettes and block entities are still rejected.
- Result: 9,017 assertions passed. Unchanged protocol, DH service and city shape suites were not rerun for this localized fix. These checks still do not claim live Forge/DH behavior.

```bash
python tools/ai/dh_native_poi/campaign/run_shipped_template_checks.py --runtime "$RUNTIME" --output /tmp/native-template-checks
# To include the exact historical failure, first export CampaignVillageTemplateLoad.java from commit 98ed991, then add:
# --baseline-loader /tmp/native-template-before/CampaignVillageTemplateLoad.java
```

The before/after results and logs are recorded in `template-r1-results.json`.

## R2: durable pond progress under preparation contention

The independent review reproduced six restored large ponds each retaining an unrelated construction chunk while requesting another fill chunk. Those six held READY entries occupied the original queue bound indefinitely. R2 makes a pending durable fill an entire builder turn before construction claims: its independent owner holds only the chunk containing its current actual position, retires the old hold before offering another, and obtains its own READY ticket even when that chunk was already loaded. The final fill turn also returns; ordinary construction must claim its chunk on a later turn. The queue limits and complete persisted fill intent are unchanged.

Native remote work additionally uses the existing campaign enabled/paused flags in its budget boundary. The existing remote pause path releases construction and pond owners. Nearby and legacy pause policy remains as before.

`DurablePondProgressChecks` calls actual `CampaignCityBuild.tick`/`build`, actual pond resume/write logic, the unchanged production `DhGroundObjectPrepareQueue`, and the actual binary intent store against official MC 1.20.1 classes. Its explicit boundaries are the physical chunk/ticket backend, world-path identity, probe world/player, planner and unrelated services. These are controlled queue ticks, not measured live-server timings.

| Scenario | Result |
| --- | --- |
| Same regression against the saved six pre-R2 production files | FAIL as expected: pending durable fill retained unrelated construction lease |
| Six restored cities, initially unloaded fill chunks | All built in 195 ticks; resident peak 6 |
| Eight restored cities, fill chunks already loaded by others | All built in 236 ticks; resident peak 6 |
| Eight restored cities, capture unavailable for 300 ticks after acquisition | All built in 2,235 ticks; resident peak 6 |
| Fresh large-pond selection through normal construction | Complete intent saved first; fill and city complete |
| Pause, campaign disable, pressure, backend change, near continuation, intent reload, clear | Owners retired through their original backend/world; complete intent preserved and resumed |
| Focused production-entry assertions | PASS, 86,761 assertions, including repeated tick/intent/ownership checks |
| Existing affected city regression | PASS, 370 remote + 14 routing + 18 nearby completion + 214 shape edit assertions |

Every remote durable write asserts its own READY ownership; every new offer asserts the previous chunk was already released. All pending saves retain the original 66-cell component, including cells already filled. The tests assert that the final fill turn does not advance the ordinary construction cursor. The original independent 1,000-tick stall counterexample remains unchanged under `tools/ai/dh_native_poi/review/`.

```bash
python tools/ai/dh_native_poi/campaign/run_durable_pond_checks.py --runtime "$RUNTIME" --output /tmp/native-durable-pond-checks
# To reproduce the earlier failure, export the six pre-R2 campaign files with their campaign-relative paths, then add:
# --baseline-source /tmp/native-pond-before/campaign
```

R2 results and source digests are recorded in `pond-r2-results.json`. The R1 production loader/metadata sources remain frozen; unrelated protocol, client, DH service and shipped-template suites were not rerun. Full Forge/DH behavior and FPS/MSPT acceptance remain unestablished by these checks.
