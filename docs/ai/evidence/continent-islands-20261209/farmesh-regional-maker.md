# Regional FarMesh: final selected implementation and evidence

Date: 2026-12-09. Source baseline: `0d2afa2a`; this report covers the regional-original correction after the preceding
continent/default/water integration. The final selection is **lazy exact 4×4 native-height batches in per-thread
16×16 noise buffers**. The complete production Maker regression passes **11,555 checks**. The narrow transition still
has a measurable first-query cost; this report does **not** claim that all performance cost has been removed.

## Behaviour and implementation

FarMesh consumes the actual seeded regional router. Outside the affected region, its inputs remain the world's
original router, including a non-vanilla original. Inside the full continent region, the existing TERR2 terrain and
river rules remain in use. `DhGroundContinent` now applies the same region weight as generation: full weight through
signed distance 64 from the polygon, transition from 64 to 240, and no continent influence at or beyond 240. Final
density refinement and raised-mountain bounds are restricted to affected columns. River-bed overrides, bank bounds
and elevated river water apply only at full continent weight. These changes do not load or generate real chunks.

`DhGroundColumnCache` explicitly recognises `ContinentRegionDensity` as potentially Y-dependent. A wrapped regional
function cannot become a whole-column constant just because the previous flatness probes all happened to lie outside
the region. Branch-local native cache markers remain intact.

Predicted disk identity now includes the stable original terrain fingerprint, region constants, persisted guide and
polygon state, and all relevant helper class bytes. The bytecode CRC includes nested classes, covering changes limited
to marker visitors, branch gates or native buffer internals. Both prediction and observed-terrain stamps retain the
original generator-settings holder key through `ContinentWorldOverlay.originalSettings`; an anonymous runtime overlay
does not erase that identity. If the original terrain cannot be fingerprinted, an enabled continent skips persistent
prediction caching. In-memory work and the observed-terrain cache remain available. Observed L0/L1 truth is not
invalidated merely by enabling or changing the continent.

The native transition sampler uses independent original and continent `RandomState` graphs, with the immutable world
snapshot bound throughout sampling. The global height-pair result cache is bounded to 2,048 entries. Each thread has
at most 64 native buffers per branch, at most 128 for a sampler across both branches. A buffer covers 16×16 blocks for
the supported overworld noise settings, but computes the exact heights of a horizontal 4×4 cell only when that cell
is requested. A completed 4×4 batch retains all 16 results; it uses the actual native aquifer, descending Y traversal,
`OCEAN_FLOOR_WG` predicate, null-to-default-block rule and clamped vertical range. There is no interpolation or
approximation of these native branch heights.

Each mutable `NoiseChunk` stays on its creating thread. It is initialized once; an arbitrary X-cell jump rebuilds both
required slices without resetting `CacheOnce` counters. A failed density evaluation removes the entire affected
buffer, including any partial heights. Static buffer classes do not retain the outer sampler or its `ThreadLocal`
key. Epoch checks before and after work continue to reject results from an obsolete world. Vanilla's protected
`BeardifierMarker` is represented by the public empty-structure `Beardifier`, whose contribution is zero; the real
native-generator oracle checks this equivalent implementation without access transformers or reflection into
Minecraft internals.

`DhGroundMaker` itself has no new production changes in this regional correction. A trial change to its rough
transition-height source did not solve the diagnosed aquifer difference and was removed. The existing adaptive
selection and mesh sampling budget remain unchanged. The native transition calculation does additional exact
neighbouring-column work internally; the water adaptation's earlier “no additional density samples” statement does
not describe this new native-height transition cost.

## Final production Maker and packet result

The runner invokes the complete production `DhGroundMaker.make`, using official mapped Minecraft 1.20.1 density
functions, `RandomState`, generator, registries and actual Minecraft/Netty packet buffers. It calls the production
regional settings composer and native sampler; it does not copy their algorithms.

The original fixture is deliberately non-vanilla: its rough and final densities and climate fields differ from the
vanilla fixture. It is **not the user's unavailable broken-islands datapack**. Outside equality means equality to this
actual original fixture, rather than equality to vanilla. The test also proves that its outside tile differs from
vanilla, preventing an accidental vanilla replacement from passing as preservation.

| Final check | Result |
| --- | --- |
| Full production Maker suite | **11,555 checks passed** |
| Sampled continent channel columns | **83**, all exact native solid tops with their elevated water |
| Native and mesh maximum sampled height | **294 / 294** |
| Outside original preservation | Complete tile arrays equal original Maker; sampled native heights, density bits and climate also equal original |
| Full continent preservation | Complete selected tiles equal the existing TERR2 branch, including colours, biome identities and adaptive data |
| Neighbouring tiles | Shared ground and water corners agree, including negative coordinates |
| Cached/plain Maker density verification | **12,966 columns, zero differences** |
| Actual packet round trip | **6 tiles, 12,087 bytes, protocol 11** |
| Packet data checked | Ground, both water lattices, provenance, colours, fine flags/sub-heights, `fine.waterX` and `fine.waterZ` |
| Old observed terrain | L0 dry truth retained over a new prediction; same-priority fresh observation wins; stale fine geometry removed |
| Obsolete world | Maker cancelled after snapshot change |

Across the selected general LOD samples the existing approximate ground error has p95 = 1 block and maximum = 20
blocks. This is not a global native-terrain exactness claim. The outside preservation assertions compare the complete
regional tile against the original Maker and therefore preserve its existing approximation too.

Final raw output: [farmesh-final-selected-maker-output.txt](farmesh-final-selected-maker-output.txt).
Compiler output: [farmesh-final-selected-maker-compile.txt](farmesh-final-selected-maker-compile.txt).
Source manifest: [farmesh-final-source-sha256.txt](farmesh-final-source-sha256.txt).

## Transition: 80 exact columns and one diagnosed underwater difference

The transition fixture uses tier-0 tile `(-519,59)` around `(-33175,3825)`, where an earlier direct density blend had
produced a suspended one-block cap. The actual final Maker and native generator now give:

| Check | Final result |
| --- | --- |
| Transition corners compared | 81 |
| Exact ground heights | 80 |
| Ground differences at or above sea level | 0 |
| Changed legacy shore/water classification | 0 |
| Air under an exposed cap in the tested native columns | 0 |
| Remaining difference | `(-33152,3800)`: mesh top 59, native top 61, sea level 63 |

At the remaining point, the final density at native top 61 is `-0.23364436653303322`, while the native column still
contains stone. A test-only control using the same combined settings with aquifers disabled gives native top 59.
This identifies aquifer-added underwater stone as the cause; it is not an overlooked positive-density surface.
Production aquifers remain enabled. The accepted gate requires exact exposed heights, at most two blocks of
difference when both heights are below sea level, and unchanged legacy sea classification. The earlier one-block
gate's failure remains in the evidence; it has not been renamed into a pass.

The complete 81-column diagnostic also finds a separate 62/62 ground column at `(-33160,3792)` whose native column has
no fluid, while the existing fixed-sea FarMesh rule marks water. That is an existing water approximation, separate
from the two-block aquifer ground difference. These tests do not establish equality of all native fluid placement.

Evidence: [81-column table](farmesh-final-only-81-columns-output.txt),
[aquifer control](farmesh-final-only-aquifer-control-output.txt),
[original failed gate](farmesh-final-only-gate-failed-output.txt).
Those diagnostics predate the exact native-buffer optimization. Their result is preserved by the native-height
oracle, and the final selected full Maker suite independently repeats the 80/81 result and the exact exceptional
point. The earlier 81-exact result before FINAL-only routing is historical, not the final result.

## Independent native-buffer correctness

The selected three production classes were restored byte-for-byte from the frozen 4×4 version and matched its
recorded SHA-256 values. Independent real-Minecraft tests cover five graphs: official overworld, amplified, the private
TERR2 graph, and two deliberately difficult `cache_once`/interpolated graphs. They cover shuffled and repeated queries,
negative and 16-block boundaries, per-thread LRU eviction, shared-sampler concurrency, empty columns and top-world
heights, partial-result failure recovery, and snapshot invalidation.

The selected version has **23,654 helper checks** and **10,770 production-sampler integration checks**. The integration
also compares complete endpoint block-state columns and confirms that INITIAL density performs no native-height
sampling. The independent report and frozen source manifests are in
[native-cache-review.md](../islands-transition-20261209/native-cache-review.md).
These assertion counts overlap in subject matter and must not be added together as independent terrain samples.

The final local probe additionally passes **1,673 checks**, including both native branches, all block phases within a
16×16 region, negative boundaries, high mountains, reverse-order repetitions and 16 sparse points per branch:
[native-columns-final-cell-output.txt](native-columns-final-cell-output.txt).

## Measured cost and why full 16×16 prefetch was rejected

The selected production-config timing disables column-cache verification, uses final-density mode and adaptive
level 2, requests colours, and constructs a fresh detached sampler and Maker for each regional case. No other agent's
Java test ran during this timing. The immediate revisit uses the same Maker and is checked for complete tile equality,
zero new height-pair misses and zero new native buffers. These are single-run measurements in this execution
environment, not FPS or a benchmark distribution.

| Area | Direct original/reference Maker | Selected regional first make | Immediate revisit | Native work on first make |
| --- | ---: | ---: | ---: | --- |
| Transition `(-519,59)` | Existing TERR2: 98.55 ms | **1,824.35 ms** | **2.77 ms** | 609 requested height-pair misses; 72 native buffers, 36 per branch |
| Outside `(-625,-625)` | Alternate original: 17.45 ms | **19.40 ms** | **0.94 ms** | Zero height-pair misses and zero native buffers |

The transition's remaining cold cost is material. The optimization reduces repeated native graph construction and
reuses exact cell heights, but does not restore the roughly 100-ms direct-reference cost. A fast immediate revisit
does not guarantee that a distant return after LRU eviction is equally fast.

The deliberately sparse helper probe requests one column in each of 16 different native buffers. Selected 4×4 batching
takes 72.98 ms versus 48.51 ms for fresh native single-column calls on the alternate original, and 67.30 ms versus
33.47 ms on TERR2: approximately **1.50× and 2.01×**. This isolates sparse access cost; it is not a measurement of an
entire high-LOD FarMesh job or the user's datapack.

JFR on the selected 4×4 design found 149 native-helper samples among 154 samples in the Maker timing path. Of those,
84 occurred while filling X interpolation slices, 41 in native block/aquifer queries, 7 in cell-density filling and 2
in graph construction. These are sampled stacks, not exact time accounting. The retained profile summary is
[farmesh-native-cell-profile-summary.txt](farmesh-native-cell-profile-summary.txt).

One final exact experiment prefetched all 256 columns of each 16×16 buffer in X order, then discarded its `NoiseChunk`.
It passed the oracle and reduced the cold transition tile to 1,499.79 ms, about 18% below the selected version. However,
its sparse single-column probe cost about **8.05–8.08×** fresh native calls. That tradeoff was rejected because high-LOD
FarMesh can make sparse requests. **The full 16×16 eager implementation is not in the final production source.**

Selected timings: [farmesh-native-cell-timing-output.txt](farmesh-native-cell-timing-output.txt).
Rejected experiment: [farmesh-native-full-timing-output.txt](farmesh-native-full-timing-output.txt) and
[native-columns-full-output.txt](native-columns-full-output.txt).
Earlier phases remain under their explicit names: FINAL-only without buffer reuse still cost about 2.75 seconds;
single-column buffer reuse cost about 2.03 seconds in a potentially contended run. They must not be described as
having fixed the cold transition cost. The old pre-FINAL-only report is
[farmesh-regional-pre-final-only.md](farmesh-regional-pre-final-only.md).

## Reproduction and limits

```sh
python tools/ai/continent_farmesh_review/run_maker.py \
  --runtime /absolute/path/to/continent-real-runtime \
  --guide /absolute/path/to/out12345/guide.bin \
  --output /absolute/path/to/maker-review
```

Use `--timing` for cold/revisit measurements, `--native-columns` for native-buffer and sparse comparisons,
`--transition-table` for all 81 transition columns, or `--point` for the fixed aquifer diagnostic. These are separate
modes. Supply the official mapped Minecraft 1.20.1 runtime, its dependencies and the unmodified seed-12345 version-2
guide. They are not committed to the repository. `--source-target` was used in this environment because its newer JDK
lacked `ct.sym`; it checks Java-17 language/bytecode, **not** the Java-17 platform API boundary.

Minecraft generation and packet primitives are real. Forge configuration/tags, the adaptive server-budget provider,
logger wiring and client dispatch are explicit fixture boundaries. This is not a full Forge/reobfuscated build,
Mixin boot, live integrated/dedicated-server session, placed-feature simulation, GPU draw or flight-FPS test. The real
Maker runner binds the private branch through the existing benchmark; separate private-pack/runtime tests cover the
actual resources and overlay setup. The user's complete original broken-islands pack was not supplied for this test.

The region correction does not change the water/network schema (protocol 11, disk payload format 2), client mesh
triangulation or existing truth-priority rules. Existing generated chunks are not rewritten. Cache identity changes
discard predictions that no longer describe the active inputs while retaining observed terrain.
