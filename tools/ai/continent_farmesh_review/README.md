# TERR2 / FarMesh regression evidence (2026-12-09)

## Regional-original update

The current `run_maker.py` exercises the production regional composer with a deliberately non-vanilla original
fixture. Outside equivalence means equivalence to that original generator, not to vanilla. The final selected version
passes **11,555 checks**, including complete production Maker tiles, packet round trips and the corrected transition.
It uses lazy exact 4×4 native-height batches in bounded per-thread buffers. Full 16×16 eager prefetch was tested and
rejected because its sparse-access cost was too high.

The transition comparison is **80 of 81 exact**, with one diagnosed two-block underwater aquifer difference and zero
changed shore classifications. The selected cold transition tile takes about **1.824 seconds** in the focused run;
an immediate identical revisit takes **2.77 ms**. These are not an FPS benchmark or a claim that the cold cost has been
eliminated. Results, tradeoffs, retained failed diagnostics and reproduction details are in
[`farmesh-regional-maker.md`](../../../docs/ai/evidence/continent-islands-20261209/farmesh-regional-maker.md).

This fixture does not represent or claim validation of the user's unavailable islands pack. The figures below are
historical evidence from the preceding continent/water integration, before the regional-original correction.

These runners execute production Java classes. They do not substitute a second implementation of the height scan,
river shaping, water clipping, packet codec, or adaptive ground geometry. The source baseline was
`f2c5e683aeba49a0005c8bf4c8e6d51cd4535ea8` on `fix/airborne-near-contact-display-20261209`.

## Historical focused gates before the regional-original correction

| Gate | Result | What is exercised |
| --- | --- | --- |
| `run_maker.py` / `FarMeshMakerReview` | **7,639 checks passed** | Complete production `DhGroundMaker.make`, official Minecraft 1.20.1 generator/seeded `RandomState`, actual Minecraft/Netty packet buffers |
| `run_render.py` / `FarMeshRenderReview` | **3,403 checks passed** | Production CPU `DhGroundMeshBuild`, adaptive ground templates, water vertices, and colour pixels; vertex output is captured without GPU execution |
| Existing `test_dh_ground.py` functional probe | **43 groups passed, 0 failed** | Existing lane/budget/coverage, geometry, colour, truth, adaptive-data, and disk-cache assertions; its mutation suite was not run |

Raw output is retained in
[`docs/ai/evidence/continent-default-farmesh-20261209`](../../../docs/ai/evidence/continent-default-farmesh-20261209):
`farmesh-maker-output.txt`, `farmesh-maker-compile.txt`, `farmesh-render-output.txt`,
`farmesh-render-compile.txt`, and `farmesh-existing-pure-probe.txt`.
Separate independent review results in that directory cover the bridge/native-generator comparison, startup APIs,
narrow river seams, truth retention, disk epoch races, and the extracted adaptive templates. Do not add the counts of
overlapping suites and describe the total as independent terrain samples.

### Whole Maker and packet evidence

The real-runtime runner uses seed `12345` and its unmodified version-2 guide. It samples complete tier-0 tiles around
`(-19650,12105)` (raised river/drop), `(-25598,7123)` (plain river), `(-23137,13654)` (raised mountain), `(0,0)` (open sea),
and `(-40000,-40000)` (negative coordinates outside the continent), as well as their eastern neighbours. It compares
rough/coast settings against final-density sampling in the continent, checks outside-region equivalence to vanilla,
and verifies that an obsolete world's Maker is cancelled.

All **83 sampled channel columns** exactly matched the real generator's top solid block and retained their elevated
water level. The native and FarMesh maxima were both **294**, above vanilla's original top-slide range. Across these
selected corner/centre samples, the existing approximate LOD ground error had **p95 = 1 block, maximum = 9 blocks**;
this is not a promise of exact vanilla terrain at every column. The production cache/plain verifier checked
**9,500 columns with zero differences**.

Six complete tiles were encoded and decoded through genuine Minecraft `FriendlyByteBuf`: **12,149 bytes**, protocol
**11**. Equality checks include corners, centres, both water lattices, provenance, colour bytes, fine presence/flags,
sub-heights, and the new **`fine.waterX` / `fine.waterZ` arrays**. The same test confirms that retained L0 dry truth
beats a new prediction, while a fresh observation of the same source priority wins over an older observation.

### CPU renderer evidence

The renderer runner captures the actual vertices sent by the production mesh builder. A raised river with top water
block 100 produces the existing face convention at **y = 101.05**, while a dry observed basin below sea level produces
no water vertices. Uniform full water retains **six vertices per cell** (384 for a complete tile).

A synthetic eight-block river through negative/positive adjacent tiles remains continuous at the shared edge's
existing adaptive midpoint. The test checks both emitted triangles and `DhGroundWater.surface` at the exact tile
boundary. For 576 points, server colour-height queries agree with interpolation of the actual emitted adaptive ground
triangles. A water-only L0 correction removes stale predicted fine data even when the solid ground height is unchanged.

## Reproduction

Use Java 17 with its compiler where possible. `--source-target` is only a fallback for the execution environment used
here, whose newer JDK lacked `ct.sym`; it compiles Java-17 language/bytecode but **does not check the Java-17 platform
API boundary**. The original functional probe uses the available host compiler without a Java-17 API restriction.

The real-runtime runner requires a separately supplied official Mojang Minecraft 1.20.1 server mapped to Mojang
names, its original runtime libraries, and `classpath.txt` containing their classpath. It also requires the matching
version-2 `guide.bin` generated by the existing `tools/ai/terr2/ContinentBench.java`. Minecraft jars and the 24-MB guide
are intentionally not committed to this repository. The runner compiles that existing benchmark to bind real seeded
Minecraft density functions; it does not test the Forge JSON datapack loader.

```sh
python tools/ai/continent_farmesh_review/run_maker.py \
  --runtime /absolute/path/to/continent-real-runtime \
  --guide /absolute/path/to/out12345/guide.bin \
  --output /absolute/path/to/continent-maker-runtime

python tools/ai/continent_farmesh_review/run_render.py \
  --output /absolute/path/to/continent-render-runtime
```

Append `--source-target` only when the above compiler limitation applies. The runners write `compile.log` and
`review.log` to the requested output directory. `run_maker.py --compile-only` also emits `classpath.txt` and the
compiled production classes for independent review.

To run only the existing functional probe without its expensive source-string mutation suite:

```sh
python - <<'PY'
from pathlib import Path
p = Path('tools/ai/test_dh_ground.py').resolve()
ns = {'__file__': str(p), '__name__': 'functional_probe'}
exec(compile(p.read_text().split('\nsources = ')[0], str(p), 'exec'), ns)
sources = {n: (ns['DIR'] / (n + '.java')).read_text() for n in ns['NAMES']}
out = ns['run'](sources)
print(out)
assert out is not None and not out.startswith('COMPILE') and '\nRUN ' not in out
verdicts = ns['verdicts'](out)
assert len(verdicts) == 43 and all(verdicts.values()), verdicts
PY
```

## Boundaries and remaining game validation

The Maker runner uses real Minecraft density functions, biome source, generator, registries, and packet buffers.
Forge configuration, tags, server adaptive budget, logger wiring, and network/client dispatch are explicit boundary
fixtures. The render runner uses the repository's capture-only `BufferBuilder` and deterministic biome fixtures.
Neither runner proves a full Forge/reobfuscated build, actual placed features/structures, JSON pack loading, a live
dedicated/integrated-server session, OpenGL rendering, screenshots, or flight FPS. Those results must not be inferred
from these passes.

The preceding water adaptation preserves the current TERR2 version-2 terrain algorithm and the existing adaptive sample budget. River
water is looked up at the already sampled corners, centres, and adaptive edge midpoints; it does not add density
samples or force chunk loads. The later regional transition separately adds exact native column work; its measured
cold and sparse-query costs are in the current report above. Water payload costs up to **442 bytes** for the corner/centre lattices and up to
**288 bytes** for existing fine edges, **730 bytes per affected tile** plus presence flags. Provenance, when present,
adds at most 221 bytes separately. Uniform ocean geometry keeps its fast path; a mixed wet/dry fine cell has a bounded
maximum of 48 water vertices.

Predicted tile cache format is **2**, network layout is **11**, and the predicted cache stamp includes the immutable
terrain snapshot's stable guide/polygon state and the relevant production helper bytecode. Epoch checks reject
obsolete work and writes. The separate observed-terrain cache remains valid across enabling the continent so that
already generated islands and explicit dry ground continue to win. This feature does not retroactively regenerate
old chunks.
