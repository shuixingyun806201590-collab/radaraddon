# Reproducible production inputs

The baseline is `013489afba8ce2a3cdba4e2b4b80539472e3eecc`. Input identities,
generation versions and GPU formats are in [input-assets.json](input-assets.json).
No production asset or generator was modified for this comparison.

## Shape volume

Use the existing `src/main/resources/assets/radaraddon/clouds/shape128.rgba8` in a
complete checkout. Its Git blob is `65346ab915cb2bb92a7b8d2be1afe328b1ba6a5d` and
SHA256 is `af5cd13bf0408f6b8e69f2d849fd9c17ce9ca5be508e2af8c7b2f9de62cfb803`.
The 8 MiB binary could not be transferred by this session's GitHub connector;
the frozen repository's deterministic NumPy generator was therefore run in a
separate scratch tree:

```sh
OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=1 python tools/ai/clouds/build_shape.py
```

The output Git blob exactly matched the formal asset. This was an exact
reproduction, not a similarly named upstream asset or an approximation. Its
existing MIT attribution remains at `clouds/TileableVolumeNoise-LICENSE.txt`.

## Weather field

Compile the actual production class together with the small exporter using
JDK 17. The output directory must exist. From the repository root:

```sh
mkdir -p /tmp/weather-perf-inputs/classes
javac --release 17 -d /tmp/weather-perf-inputs/classes \
  src/main/java/com/yourname/radaraddon/weather/WeatherNoise.java \
  tools/ai/weather_perf/reference/WeatherNoiseExport.java
java -cp /tmp/weather-perf-inputs/classes WeatherNoiseExport \
  /tmp/weather-perf-inputs/weather-noise32.rgba32f
```

The 524288-byte little-endian float buffer has SHA256
`c5717ef0cba3f171348d3a79659a610ebfd9013163f30815718203434579b32f`.
The GPU harness uses the production texture formats and filters; it does not
substitute this data with a constant weather field when real-input flags are set.

## Actual API runtime

[runtime-provenance.json](runtime-provenance.json) records official Mojang
client/mappings/library URLs, sizes and hashes, the verified Forge remapper and
the classpath. [remap-provenance.json](remap-provenance.json) records the exact
remap command. [api-probe-results.json](api-probe-results.json) records successful
real MC/JOML/LWJGL API and native-memory checks without a GL context.

The old temporary classpath had disappeared. The official client bytes match
the previous reference; the newly remapped jar is a separately identified
artifact, not a claimed byte-identical copy of the old remap. Missing remapper
hierarchy information is explicitly recorded. No `net.minecraft` or LWJGL
substitute was used for these checks. Forge event/service boundary fixtures in
the cooperating-source compile remain documented by that existing tool.

This runtime is for targeted source/API verification. It does not supply the
missing full ForgeGradle/local-mod build environment, start Minecraft, prove a
sealed distribution jar, or establish user-hardware FPS.
