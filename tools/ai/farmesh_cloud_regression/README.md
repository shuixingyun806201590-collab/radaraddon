# FarMesh / volumetric fog GPU regression

Runs production GLSL in a real headless OpenGL context. Python uses the standard
`ctypes` module plus NumPy; Mesa `libEGL.so.1` provides surfaceless rendering.
No game classes or graphics-library substitutes are involved.

From the repository root:

```sh
python tools/ai/farmesh_cloud_regression/run.py --report /tmp/farmesh-cloud-candidate.json
```

To demonstrate the original failure, point the same runner at a checkout of
`integrate-20261014@df5ab3729173cb34676942138a212cd703271ef0`:

```sh
python tools/ai/farmesh_cloud_regression/run.py --root /path/to/baseline --expect-baseline-failure --report /tmp/farmesh-cloud-baseline.json
```

The baseline mode succeeds only when the three known fog regressions fail and
the other available checks pass. It does not reinterpret an arbitrary failure
or a shader compile error as the expected bug.

## What is exercised

- Compile and link the complete production FarMesh shader and all three cloud programs.
- A one-display-pixel near silhouette that has no low-resolution depth match.
  Existing foreground fog must not disappear along this line.
- Unsupported temporal reconstruction must not mark fabricated transparent
  pixels as valid measurements. The final compositor must disregard them.
- The actual volume integrator independently establishes that the test's low
  fog lies in front of its occluder: camera Y=64, sea level=63, constant humid
  weather, terrain 400 blocks away. The textures are controlled fixtures.
- The candidate's exact-ray fallback equals a direct entry into the same
  production volume integral for the same ray and jitter.
- All four real interleaved march/resolve/composite phases, with history carried
  between them, retain the fog along a two-display-pixel silhouette.
- A near opaque surface still stops background fog; valid empty samples remain
  empty; terrain beyond the 14 km cloud integration reach is equivalent to sky.

Reports include the GL renderer/version, per-check measurements and SHA-256 of
every tested production shader. The original baseline has 8 passing checks and
3 reproducible failures; the initial candidate has 13 passing checks.

These are isolated shader regressions. They do not validate Forge event order,
actual DH renderer callbacks, the user's world, hardware-driver performance,
or complete mod compilation/deployment. Those outcomes need their own evidence.

## DH ownership atlas

```sh
python tools/ai/farmesh_cloud_regression/coverage_gpu.py --report /tmp/farmesh-coverage-candidate.json
python tools/ai/farmesh_cloud_regression/coverage_gpu.py --root /path/to/baseline --expect-baseline-failure --report /tmp/farmesh-coverage-baseline.json
```

The 27 checks execute the full production fragment shader with all-sky scene
and DH depth. Its existing ground/water diagnostic output makes alpha directly
indicate whether the preceding ownership test discarded the fragment.

The controlled RGBA32I atlas covers owned and missing cells, 16-block and outer
boundaries, negative coordinates, camera integer/fraction decomposition near
30 million blocks, overlapping LOD levels, ground/water and legacy/pack paths,
and the zero-level/no-DH versus negative-level/active-DH-without-proof cases.
The original shader leaves all these spatial ownership fragments visible:
12 intended-visible cases pass and all 15 intended-hidden cases fail.

### Production Java atlas and upload manager

```sh
python tools/ai/farmesh_cloud_regression/atlas_probe.py --report /tmp/farmesh-atlas-candidate.json
python tools/ai/farmesh_cloud_regression/texture_probe.py --report /tmp/farmesh-texture-candidate.json
```

The atlas check compiles the actual dependency-free production class. An
independent world-rectangle union oracle checks 380,442 queried positions over
172 datasets, including negative and extreme coordinates, half-open boundaries,
all 27 LOD widths and randomized overlaps. It also checks order/duplicate cache
stability, invalidation, removing stale cells and 14 input/capacity rejections
that preserve the previously published texture. The initial candidate passes
384,467 assertions.

The texture check compiles and executes the actual production atlas and texture
manager, plus the extracted production terrain draw wrapper, with stateful
Minecraft/GL fixtures. It checks missing current frames,
depth frames without ownership proof, explicitly disabled DH, camera coordinate
decomposition, integer sampler setup on the first background draw, native GL
upload errors and retry, unchanged-set upload reuse, and caller state restoration.
Driver texture bindings and Minecraft's cached bindings are deliberately modeled
separately, including an initially stale cache. GL errors are returned as native
error state rather than Java exceptions. An initially mismatched active-unit
cache must be synchronized before the first shader sampler is bound; that check
failed before the wrapper fix. The initial candidate passes 117 assertions.
This is a control-flow and Java language check; native GL shader behavior is
covered separately by the GPU suite.

## Production Java include loader

```sh
python tools/ai/farmesh_cloud_regression/cloud_include_probe.py
```

Compiles the complete production `CloudProgram.java` with narrowly scoped
resource/GL API fixtures and executes its real private include loader. Fifteen
assertions cover the three shader expansions, version directive, shared depth
and volume code, cycles, invalid paths and missing resources. The packaged JDK
retains `jdk.compiler` but lacks `ct.sym`; the command uses Java 17 language and
class-file targets on its JDK 21 runtime. This does not certify all Minecraft /
Forge / LWJGL binary compatibility or build the mod jar.
