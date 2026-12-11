# WX-RAIN-2: actual storm-cloud footprint for thunder

This check compiles the actual `StormCloudFootprint` and weather classes with JDK 17,
then compares their bounded density against the unchanged storm-body/anvil functions
in the production GLSL. It uses the exact authored shape volume, not a substitute
cloud texture. No Minecraft client, audio device, BSL session or FPS measurement runs.

## Production behavior and budget

- `CumulusRenderer` passes the existing shape resource byte array to the helper after
  its normal upload. The helper retains **8,388,608 bytes (8 MiB)**; it does not load a
  second file or perform a GPU readback. Reload drops the array and cached result.
- `belowCloud(tick,x,y,z)` reuses one result for all voices at the identical tick/eye.
  A first request uses at most 96 vertical probes, six boundary refinements and one
  eye probe: **103 storm-only density evaluations**. Every shape fetch reads eight
  texels; only the existing storm body, detail and anvil expressions are sampled.
- A positive result needs a lower-bound density witness overhead. An upper density
  bound rejects listeners inside a cloud, and an upper-bound boundary gives the
  conservative lower altitude limit. Cloud-above listeners, missing textures and
  non-finite coordinates are silent. Thin edges that do not supply a strong witness
  may also stay silent; this is a deliberate conservative gate.
- The lower/upper density bounds account for normalized RGBA8 interpolation. Drivers
  may interpolate at full precision or round intermediate filtering stages. A
  three-byte-level margin around the ideal trilinear sample covers the observed
  rounding without assuming Mesa's implementation for other GPUs. Extra weather
  arithmetic guards are small and separately bounded in the helper.
- The helper has no per-query object allocation, world/chunk reads, new GL calls or
  resource reads. The production entry is client-main-thread-only, like its owning
  renderer and the thunder scheduler.

## Run

Use the exact assets described in `tools/ai/weather_perf/reference/README.md`:

```sh
python3 tools/ai/weather_rain2/footprint/run.py \
  --javac /absolute/jdk17/bin/javac \
  --shape /absolute/assets/radaraddon/clouds/shape128.rgba8 \
  --noise /absolute/weather-noise32.rgba32f \
  --output /absolute/footprint-checks
```

The output includes Java compilation/run logs, deterministic column inputs, all
Java density bounds, GPU case results, source fingerprints and resource hashes.

## Recorded result

The committed `evidence/results.json` records **144 columns and 13,968 height
samples** at six world ages, including both long limits and negative coordinates.
All production GLSL densities lay inside the CPU bounds (maximum violation zero).
No CPU-allowed column was empty in the GPU result. The GPU found 96 occupied
columns; two weak fringe columns stayed conservatively silent. All 72 strong-front
columns supplied a valid overhead witness. The Java behavior/lifecycle checks passed
397 assertions, including occupied/empty columns, inside/above cloud, invalid input
and same-tick resource replacement/release.

The 2,048-query warmed microbenchmark alternates those actual storm/front locations;
1,340 queries allow thunder. A new uncached query measured 15.600 microseconds median
and 22.225 microseconds p95 in this container. A repeated voice at the same tick/eye
measured 56 ns median and 72 ns p95. This is helper CPU cost only, not game frame time.
The fixed 8 MiB retention and the actual client costs still need user-hardware checks.

## Investigation preserved

The first fixture chose only strong fronts and wrongly assumed some complete vertical
columns would be empty. The actual shape's broad anvil occupied all 144 sampled strong
columns. The fixture now also includes weak front fringes and a deliberately empty
resource-reload case, while retaining the strong-front checks.

An ideal, unbounded CPU trilinear implementation then exposed a real portability
issue: a 0.0025 difference in one RGBA8 channel produced a density difference of about
0.31 at a low-coverage threshold. `evidence/filtering-diagnostic.json` preserves that
sample and the failed first numerical comparison. The production fix uses conservative
upper/lower bounds; the final test validates those bounds, including actual GPU-empty
columns, instead of weakening an equality tolerance. Complete Forge/reobf/seal and
renderer integration status are reported by the parent WX-RAIN-2 task.
