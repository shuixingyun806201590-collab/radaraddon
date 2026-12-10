# Native DH POI server behavior checks

This harness compiles and runs the actual `DhPoiServer`, native preparation backend,
physical generation gate, revision queue, optional DH adapter and shared preparation
scheduler. It does not reimplement their scheduling decisions in a test model.

Run from the repository root:

```sh
python tools/ai/dh_native_poi/server/run.py \
  --minecraft-classpath /workspace/scratch/9486b68cb995/continent-real-runtime/classpath.txt \
  --report tools/ai/dh_native_poi/server/results.json
```

The classpath file must name the real Minecraft 1.20.1 Mojmap server jar and its
dependencies. The behavior pass supplies explicit Minecraft world/future/ticket
fixtures, Forge event/config fixtures and project VS/logging boundaries. A second
compiler pass excludes **all** `net.minecraft` fixtures and compiles 18 actual
production sources against the real Minecraft API. Forge and project entry/VS
boundaries remain fixtures in that pass.

## Checked behavior

- Native demand starts asynchronous DH world discovery, rejects absent DH, validates
  server thread and live world before world work, enforces radius/world/viewer caps,
  and rejects expired, disconnected, invalid, shipyard and cross-world viewers.
- Actual coordinate border checks cover complete building footprints, including
  Minecraft border chunks which only partially intersect the allowed world.
- Real production preparation issues at most one new FULL request per tick through
  an off-main dispatcher; radius-zero tickets are added/removed on the server thread.
  Already-loaded chunks still need the service's own FULL lease.
- Cancellation, timeout, logout and mode-off retire private leases without cancelling
  Minecraft's shared future. Physical permits remain counted until that future
  finishes. Server-stop epoch changes prevent late completions from refunding permits
  belonging to a later server instance.
- High MSPT pauses new preparation and DH submissions while expiry/cleanup still run.
  Dirty unloaded chunks do not implicitly authorize additional world generation.
- Dirty edits merge by chunk/revision; in-flight changes are resent after finite grace;
  a later edit cannot shorten an existing acceptance grace. Failure retries are bounded
  to three attempts per current revision, and queue capacities/expiry are exercised.
- A successful DH API receipt is only `SUBMITTED_UNCONFIRMED`. An uncooperative foreign
  call may finish after unload, but its cancelled receipt cannot resurrect world state,
  tickets, publication work or a claim of visible completion.
- Ticket creation errors and exceptional Minecraft futures are reported and release
  the resources the service owns. The diagnostic command reports physical load and
  unconfirmed submission counts.

## Regression evidence

Two focused runs failed against the initial production implementation before its
small fixes. Their assertions now run in the full suite:

| Reproducer | Observed failure before fix | Production fix |
|---|---|---|
| `--regression grace` | `new edit after native acceptance must retain preceding 40-tick grace, not shorten it to ten ticks` | `DhPoiUpdate.changed` retains the prior accepted submission's finite grace while also applying the edit quiet interval. |
| `--regression border` | `whole building footprint must not cross border inside an intersecting chunk` | `DhPoiServer` validates actual viewer/footprint coordinates in addition to chunk intersection and shipyard checks. |

The border fixture follows the overload distinction confirmed in the actual
Minecraft 1.20.1 `WorldBorder` bytecode: `isWithinBounds(ChunkPos)` checks intersection,
whereas `isWithinBounds(double,double)` checks the point against the border edges.

## Limits

These checks are production-class behavior tests with controlled boundaries, plus
actual Minecraft API compilation. They are **not** a Forge server boot, full mod
`reobfJar`/seal build, DH database/network/rendering test, VS integration test,
multiplayer test or in-game visibility/FPS measurement. Actual DH public-interface
contracts are covered separately by `../access/` using the official jars.

The available JDK contains `jdk.compiler` but no Java 17 `ct.sym`; compilation uses
`-source 17 -target 17`. This validates Java syntax/class output and the supplied
Minecraft symbols, and does not constitute a `--release 17` JDK API-symbol gate.

## R3 normal server restart lifecycle

Independent review reproduced a normal close followed by a quick new server: optional() temporarily returned the closed adapter while its worker was still stopping, and the service cached it permanently. The service now rechecks the existing factory when the cached adapter is closed. The factory still waits for physical termination and permanently refuses replacement of a poisoned worker.

The independent normal/poison reproducer both pass after the fix; service regression remains 101 assertions and 18 production-source real MC API compilation pass. Source hashes are in `results-r3.json`, with root executable outputs in `docs/ai/evidence/dh-native-20261210/restart-r3.json`. Original failures remain under `review/`. This does not establish an in-game restart acceptance result.
