# FAR-MESH colour scratch regression

This probe compiles **complete actual production sources**, including the colour
class, palette, biome look, height/noise math, tile, fine geometry helpers, and
atlas slot helper. It does not extract methods or substitute a numerical algorithm.
The baseline is pinned to `e52c57610489900b770c9147ffafee49d3c2769d`.
Unchanged helpers must match byte for byte between the two source roots, and the
report records every complete production source SHA-256.

Minecraft registry/biome/config inputs, logging, and texture APIs are isolated in
`boundary_stubs.py`. The GPU methods throw if entered. Synthetic biome properties
and tags still run through the actual `DhGroundLook.of` implementation.

## Run

Use a JDK with the compiler module and `com.sun.management.ThreadMXBean`:

```bash
python3 tools/ai/farmesh_colour_regression/run.py \
  --baseline-root /path/to/e52c5761-checkout \
  --work-dir /tmp/colour-probe-results \
  --output /tmp/colour-probe-results.json
```

The default is `--release 17`. The provided executor has JDK 21.0.13.1 but no
historical API `ct.sym`; its compiler rejects every `--release` value. For that
specific environment, explicitly add `--source-target-17`. The report then marks
Java 17 **API** verification as **NOT_RUN**, while source language and emitted
class major version 61 are checked. This fallback does not stand in for a full
Java 17/Forge build.

## Gates and coverage

- 352 serial tile/configuration combinations: nine tiers, all eight colour kinds,
  land/water/mixed/unknown depth, missing colours, missing terrain, truth overrides,
  extreme tile coordinates, deterministic random inputs, art on/off, curved
  corners on/off. Every returned 2,048-int array is serialized and compared exactly
  between separate baseline/candidate JVMs.
- Three simultaneously active workers use barrier-coordinated calls. All 288
  worker outputs are compared in full to serial results. Primitive scratch is
  poisoned with NaNs/true before use, its identities must remain stable within a
  worker and distinct between workers, and retained outputs must remain unchanged.
- 640 delayed output checks, reverse-order repeated tiles, and 12 exception
  recoveries. Deliberately malformed height/colour arrays interrupt early scratch
  filling; a failing map interrupts output generation. The next valid tile must
  match its full saved output.
- 82 original four-argument `depthKnown` cases include side 0/1/2/3/7/16/31/32/33/64,
  known/unknown/mixed/NaN/infinite input, unchanged tails/masks, and independent
  small golden examples. Raw double bits and production counters also match.

## Allocation and timing

Four complete `pixels` profiles (land, known water, unknown water, coarse art) use
prebuilt inputs and cached real look objects. Each profile has 256 fixed warm-up
calls, then three batches of 256 calls. Two independent JVMs per version run in
counterbalanced order. Fixed compiler flags are recorded in the report.

`ThreadMXBean.getThreadAllocatedBytes` surrounds the complete batch. Returned
arrays escape into a static ring and a volatile checksum, preventing output
allocation elimination. Printing, fixture creation, and result objects are outside
the measured interval. The predeclared **32,768 B/call** budget must reject every
old batch and accept every new batch; measured median reduction must be at least
**25,600 B/call**. This payload reduction excludes the four eliminated array
headers, so the measured delta can be larger. Other allocations inside `pixels`
remain in both measurements; the new method is not claimed to allocate only its
8,192-byte output payload.

Reports contain raw allocation and full-method time samples, medians/ranges,
source hashes, and explicit limits. Failed gates preserve completed measurements
and their error in the structured report as well as the raw process logs.

This probe does **not** verify texture upload, driver behavior, full Forge/reobf
builds, game frame rates, long-frame causality, or the whole application's retained
heap. Scratch retains 25,600 bytes of primitive payload **per calling thread**;
the current production colour pool has at most three workers, which is not a
global guarantee that no other caller can acquire scratch.
