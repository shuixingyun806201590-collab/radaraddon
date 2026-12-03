# R4 FarMesh allocation audit

## Scope and provenance

Repository: `shuixingyun806201590-collab/radaraddon`.

Source baseline: `e52c57610489900b770c9147ffafee49d3c2769d`.

The 18 originals under this directory were fetched at that exact commit. `source-manifest.json` records their Git blob SHA-1, SHA-256 and byte length; all Git blobs were recomputed from the local bytes and matched GitHub. Line numbers below refer to these baseline originals, not the edited candidate.

The parent agent reports that the new trace contains simultaneous ZGC allocation stalls across several mods/threads and a nearly full heap, but no object-allocation sample or thread-allocation byte statistics. This audit does not identify the global heap retainer or attribute the 55.6/52.4 ms stalls or 177 ms frame to FarMesh. Source allocation amounts are not a live allocation rate or a measured FPS result.

## Confirmed narrow opportunity: colour worker arrays

`DhGroundTile.N = 8`, and `DhGroundColours.SUB = 4`, so `DhGroundColours.SIDE = 32`. Each invocation of `DhGroundMeshColours.pixels()` processes 1,024 texels and returns 2,048 ground/water colour integers.

| Baseline source | Allocation | Array payload per invocation | Lifetime |
| --- | --- | ---: | --- |
| `DhGroundMeshColours.java:277` | `int[2048] out` | 8,192 B | Published to worker-to-render queues; must remain task-owned |
| `DhGroundMeshColours.java:284` | `double[1024] depth` | 8,192 B | Temporary within `pixels()` |
| `DhGroundMeshColours.java:293` | `double[1024] bedDepth` | 8,192 B | Temporary within `pixels()` |
| `DhGroundMeshColours.java:295` | `boolean[1024] isWater` | 1,024 B | Temporary within `pixels()` |
| `DhGroundMeshColours.java:225` | `double[1024] near` in `depthKnown()` | 8,192 B | Temporary while filling unknown depths |

Five arrays have 33,792 bytes of payload. Four purely temporary arrays have **25,600 bytes** of payload. Array headers, alignment and other work performed inside `pixels()` are excluded. This is a source-level amount per completed normal invocation, not a complete allocation profile.

### Frequency and threading

- `DhGroundMesh.accept0()` enqueues the initial colour calculation on `colourer` at lines 542–555; the production `pixels()` call is at line 549.
- Corrected tiles enter through `DhGroundMesh.recolour()` at lines 2586–2601; its `pixels()` call is at line 2594. It uses the same executor returned by `colourPool()`.
- `COLOUR_THREADS` at line 497 is `max(1, min(3, availableProcessors / 8))`; the pool therefore has 1–3 workers in the current production path.
- No `colourer.shutdown()` or assignment back to null appears in `DhGroundMesh`; the daemon pool survives world resets. Thread-local primitive scratch therefore survives with the worker, while retaining no tile, world, registry or biome.
- Initial colour tasks can be cancelled before `pixels()` for stale generation/demand/identity. A cancellation has no temporary arrays to save.
- There is no established hard `pixels()` calls/second limit. The fixed pool bounds concurrency, not throughput. The historical comment saying up to 200 tiles/second is not a measurement of the present test.
- `COLOURED_IN` and `comeRate` at lines 1972–1979 track initial results arriving, including failed non-cancelled results, and exclude the separate recolour result queue. They do not supply an exact combined invocation count.

If the real call rate is `R`, eliminating those four arrays removes `25,600 × R` bytes/second of array payload after worker warmup. No value of `R` was established by this audit.

### Ownership and overwrite proof

- The complete `depth` range is written by the nested 32×32 loop before it is read.
- The complete `bedDepth` and `isWater` ranges are written by the next loop before the depth fill and pixel loop consume them.
- Every search in `depthKnown()` starts `n = 0`, writes `near[0..n)`, sorts only that prefix and reads it only if `n > 0`. The unused tail is never consumed. Clearing all scratch arrays is unnecessary.
- The algorithm temporarily marks synthesized depths negative so later texels use only the tile's originally known positive values; the final pass reverses those signs. This ordering is unchanged.
- `DhGroundLook.of()` only obtains biome properties/holders, builds a look and logs its classification; it has no `pixels()` re-entry. The actual production callers are asynchronous executor tasks, not recursive calls. Per-thread scratch is appropriate for those current call paths. A future caller introducing recursive `pixels()` execution on the same thread would require separate ownership.
- Initial `out` crosses `COLOURED` and `TO_PUT`; corrected `out` crosses `RECOLOURED` and can remain in a colour blend. These output arrays must never alias a reusable worker scratch array.

### Implemented candidate, frozen for independent tests

Only these two production files were modified in `radaraddon-memory-r4`:

1. `DhGroundMeshColours.java`: use fixed thread-local arrays in `pixels()`, and pass `near` to a private five-argument depth helper.
2. New top-level `DhGroundColourScratch.java`: hold three `double[1024]` arrays and one `boolean[1024]` array per calling thread.

The original package-visible four-argument `depthKnown()` still allocates `new double[side * side]` and delegates to the exact original algorithm. This preserves its arbitrary-side contract and original invalid-side/array failure behavior; production `pixels()` takes the private scratch path.

The current production pool retains at most 76,800 bytes of scratch array payload, plus headers and the small wrapper/ThreadLocal bookkeeping. This bound applies to the three current colour workers. It is not a process-wide bound if future code calls `pixels()` from additional long-lived threads.

The output allocation, arithmetic, iteration order, counters, error propagation, queue code, dimensions, configuration and shader code are unchanged. No heap-size or quality setting was altered. `production.diff` and `production-freeze.json` contain the frozen delta and file hashes. Functional/allocated-byte tests are owned by the independent test agent and were not run by the implementer at freeze time.

## Other audited allocations and existing reuse

| Location | Actual frequency/lifetime from source | Assessment |
| --- | --- | --- |
| `DhGroundMeshBuild.tile()` and `DhGroundMeshScratch` | Per tile, most vertex/height/normal work arrays already use thread-local scratch; optional `prior()` retained per worker for morphing | Already reused; not a new target |
| `DhGroundMesh.build()` around 1727–1786 | Group maps/lists, key sets, per-part metadata on a tier rebuild; not a full redraw each frame | Real allocations, but byte totals require actual key/part counts; preserve snapshot ownership |
| `BufferBuilder` pool at 1748–1749 | Reuses `FREE.poll()` and only creates a 64 KiB initial-capacity builder when no free builder exists | Underlying native capacity and actual pool peak were not measured; do not infer a Java-heap leak from the constructor argument |
| `FREE` lifecycle, including `forget()` at 2277–2280 | Completed/stale results release the rendered buffer and return the builder; pool entries can survive world reset | Peak retained capacity merits telemetry if implicated by a native-memory profile; not proven to be this heap-pressure cause |
| VBO retirement/reuse at 1800–1856 and 2250–2263 | `VB_FREE` is capped at 64; nonblocking fence polling before reuse | GPU/native-resource path, not an established source of the reported Java heap fullness |
| Coverage dispatch at 1439–1465 | `LIVE_KEYS.clone()` copies nine references; coverage worker limited by 100 ms redraw interval | Do not describe as full tile-array copy every frame |
| `DhGroundCover.drawn()` | New collections on coverage computation; immutable published snapshots cross threads | Could use primitive structures if separately justified, but cannot reuse a still-published mutable set |
| `DhGroundCover.byWay()` | Two `long[keys.length]` arrays when recomputing request order | Size and call rate depend on actual ring/order updates; not measured |
| `DhGroundNearCoverage` | Unchanged height-map/section summaries are cached; changed/full scans capped at 128 per frame | Clones are not made for every visible chunk on every frame; must preserve immediate coverage revocation |
| Tier swaps around `uploadOne()` 2114 onward | New staged/up/wet/group collections on completion of a tier replacement | Per-swap work, not per-frame work; `WATER_LIVE` already caches water-bearing parts |
| `colourOne()` at 595–606 | `TO_PUT.toArray()` only when the `wanted` set identity changes and the queue is nonempty | O(backlog) reference array per rerank, not per colour invocation; queue size/rerank rate unknown |
| `DhGroundMeshTruth.colourStep0()` at 294–330 and `DhGroundMeshBlend.at()` at 38–40 | Reading old pixels allocates `int[2048]`; each non-final blend step allocates another `int[2048]`; final step returns `to` | 8,192 B payload per intermediate step, up to 31 steps for a changed tile; actual feature enablement and rate must be established before changing this separate render path |
| Haze/band arrays around `render()` line 897; small matrix/vector temporaries | Small per-render allocations | Source facts only; no measured share of allocation pressure |

`DhGroundNearCoverage`'s broad source ceiling is 128 changed scans/frame, with each raw clone bounded by 256 longs and each section result by 256 ints: at most 393,216 bytes of array payload/frame for those two arrays at their worst permitted sizes. This is a conservative code bound, not an observed rate; normal cached frames do not perform that work.

Colour blending is deliberately outside the two-file scratch change. Its returned arrays are consumed synchronously by `putColours`, but a separate review would still need to preserve caller ownership, final-step aliasing and the public/package helper contract. The worker scratch introduced here is never shared with render-thread blending.

## Telemetry limits and remaining diagnosis

`DhGroundFrameClock.threadAllocated()` uses `ThreadMXBean.getCurrentThreadAllocatedBytes()` when supported. `workerAllocated()` records marked colour/mesh worker sections, while render scopes record their own deltas. Its status reports averages since reset. It is neither total JVM allocation nor retained-heap attribution, and not every possible mod worker is necessarily wrapped.

The selected change can be validated by full pixel equality, water counters, repeated alternating tiles, independent live outputs, exceptions followed by valid work, concurrent workers, the four-argument helper at multiple sizes and real per-thread allocation-byte deltas after warmup. It cannot by itself prove fewer gameplay stalls, a fixed 177 ms frame, improved 1% low, or identification of the near-full heap's dominant retainers. Those remain live-test/profiling questions.
