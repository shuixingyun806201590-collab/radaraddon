# Independent campaign review of 98ed991

Reviewer: `/root/dh_native_independent_review/campaign_review`; no production edits.

Candidate: `98ed99108d3402e1f3ffddc8fe7269b9d18b811d`, based on `4f1098cbe0bb630d0b32b144108753b67ea4880d`.

## R1 — shipped templates rejected by the new incremental loader

`CampaignVillageTemplateLoad.step` accepted only six root properties and rejected every other property at candidate line 107. The actual tracked `src/main/resources/data/radaraddon/campaign_structures/clusters/command_l.json` (blob `326315dd90f857d0ff1c239a561fe547448e4fea`) additionally contains `type`, `role`, `tags`, `walkTargets`, `doorways`, `roofStyle`, and `verticalAccess`.

The independent `ActualVillageTemplateCheck` compiled against the actual production loader and real Minecraft types, then ran on this GitHub-fetched resource. Palette resolution was deliberately a constant vanilla state because the regression concerns root metadata acceptance. The process exited 1:

```text
java.io.IOException: unsupported template metadata: type
    at CampaignVillageTemplateLoad.step(CampaignVillageTemplateLoad.java:107)
    at ActualVillageTemplateCheck.main(ActualVillageTemplateCheck.java:15)
```

The original 184-assertion village suite passed independently, but its synthetic `json(piece)` fixture omits these shipped fields. Consequently the suite did not establish compatibility with the shipped assets. The far job catches the loader failure and backs off, so a real affected building never reaches a complete plan. Fix should preserve bounded parsing and add coverage of every shipped cluster resource, rather than replacing the failure with an unrestricted recursive JSON skip.

## R2 — several restored durable pond fills can exhaust the resident queue

The following candidate production paths can form a wait cycle:

- `CampaignCities.build`, lines 211–214, services multiple `BUILDING` cities. The single-city preparation guard only covers phases 1–4, not phase-5 builders or restored `BUILDING` cities.
- `CampaignCityBuild.build`, line 420, renews each city's construction chunk before calling the writer.
- `CampaignCityPonds.loadIntent`, lines 174–177, restores an unfinished durable fill. `beforeChunk` then advances that intent before building ordinary blocks, regardless of which construction chunk owns its next saved position.
- `CityPondDependencies` in sequential/durable mode requests only the next missing chunk, but its `refusal()` intentionally never times out or discards that durable intent.
- `DhGroundObjectPrepareQueue` has six resident active entries at the default native concurrency of two. Ready entries with renewed holders do not time out. Thus six construction chunks can occupy all entries while six additional fill dependencies wait.

`DurablePondContentionCheck` runs the actual queue plus the actual durable dependency state, using an immediate-completion generation boundary. It mirrors the existing caller order: renew base chunk, begin durable dependency, request missing fill position, then service the queue. After 1000 ticks:

```text
active=6 pending=6 dependencyAcquires=0 after1000Ticks=true
AssertionError: all durable pond cities hold base chunks while their required next chunks starve
```

This is a reproducible scheduler/caller interaction, not a live game run. The dependency/scheduler pattern also existed in the reused legacy pipeline; the newly introduced native service inherits it. A fix must yield construction/dependency leases or reserve sufficient progress capacity while retaining the durable intent. Dropping an intent, increasing the queue without a bound, or marking the pond finished is not a valid fix.

## Other inspected behavior

- The new static-node path does not invoke weapon placement or assign the node's `placed`/`placing` flags.
- New `CampaignVillagePlot`/`CampaignVillagePath` cursors preserve the nearby planner's height, clearance, path, expected-state and ownership decisions for inspected operations. Nearby plot/path source remains unchanged.
- City native/legacy lease backend and world are fixed for retirement. Shape/curve groups already have a separate global exclusion and 100-tick yield; those guards do not cover R2's ordinary construction/durable-fill leases.
- Template resource I/O runs on a fixed single-worker queue; the new parser only reads its private finished result on the tick thread. World unload, viewer withdrawal and campaign pause close or release the new transient village work.

Full Forge startup, actual DH storage/network/rendering, production seal/reobf and live save restart are not established by this review. R1/R2 require a corrected pushed candidate and focused re-review before source approval.
