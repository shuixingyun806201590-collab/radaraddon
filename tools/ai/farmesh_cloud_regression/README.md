# FarMesh / volumetric fog verification

Runs production GLSL in a real headless OpenGL context. Python uses the standard
`ctypes` module plus NumPy; Mesa `libEGL.so.1` provides surfaceless rendering.
The GPU checks execute native GL rather than a graphics-library substitute.
Separate Java probes compile production classes or extracted production routing
with explicitly scoped Minecraft / Forge / GL API fixtures.

The final near-flight checks pass at the isolated Java and GPU boundaries:
156 state assertions, 159 coverage assertions, 165 texture/routing assertions,
53 Mesh wiring checks and 89 actual-GL checks. The old Mesh routing reproduces
exactly the expected 18 counterexamples. These results do not constitute full
game acceptance: the DH seabed / water-ownership defect remains a blocker at
this stage. The historical reports and final near reports are retained in the
[evidence directory](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/README.md),
with hashes identifying the production bytes exercised by each run.

The later cloud-time and temporal-recovery investigation has its own baseline
and evidence section below: 16,906 Java assertions, 21 temporal contracts and
the 13 existing fog checks pass on the final candidate. These additional results
do not close the water blocker or replace game and performance acceptance.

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

The historical candidate's **27/27** result establishes the shader's treatment
of the supplied mask. It does not establish that an opaque DH footprint proves
ownership of a water surface. An opaque seabed or side wall may exist without
replacement water. Those semantics were not tested by this mask fixture; the
later water diagnosis below keeps that issue open.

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

The final near-coverage integration expands this probe to **165 assertions**,
including the shared vanilla/DH atlas and finite near-lookup failure behavior.
Its report is
[near-texture-candidate.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/near-texture-candidate.json).
The earlier 117-assertion report remains historical evidence and is not
overwritten or presented as a run of the final integration.

## Near-flight state, actual coverage and Java-to-GL routing

From a normal repository checkout containing the pinned baseline commit:

```sh
python tools/ai/farmesh_cloud_regression/near_backfill_probe.py
python tools/ai/farmesh_cloud_regression/near_coverage_probe.py --report /tmp/farmesh-near-coverage.json
python tools/ai/farmesh_cloud_regression/texture_probe.py --report /tmp/farmesh-near-texture.json
python tools/ai/farmesh_cloud_regression/near_flight_wiring_probe.py --compare-baseline --gpu --report /tmp/farmesh-near-flight-comparison.json
```

`near_backfill_probe.py` prints its assertion count; it has no `--report`
argument. The retained state report records that output and the production
source hash. The other commands write structured reports.

| Final verification | Result | Retained report |
| --- | --- | --- |
| Production `DhGroundNearBackfill` state machine | 156 assertions pass | [near-backfill-state.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/near-backfill-state.json) |
| Production near sampler, atlas and renderer-access interfaces | 159 assertions pass | [near-coverage-candidate.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/near-coverage-candidate.json) |
| Production texture manager and extracted draw wrapper | 165 assertions pass | [near-texture-candidate.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/near-texture-candidate.json) |
| Actual motion class and extracted Mesh wiring | Candidate 53/53; old routing has exactly 18 expected failures | [near-flight-final-java-gpu-comparison.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/near-flight-final-java-gpu-comparison.json) |
| Java-emitted mode/uniforms into actual production GLSL | Candidate 89/89; old routing 71 pass / 18 expected failures | Same comparison report |

The motion probe covers three-dimensional speed, 12-block/s entry,
below-10-block/s exit after three seconds, server flight state, world/camera
changes, invalid samples and reset. The wiring probe extracts the actual tick
update, render-frame latch, shared exclusion predicate, ground-prime and
FarMesh-square uniform assignments, and reset statements from `DhGroundMesh`.
It checks that the two radius-based exclusions use the same frame decision.
The GL stage consumes these emitted values rather than manually selecting
flight uniforms.

The GL stage also runs `near_coverage_probe.py` and consumes rectangles emitted
by the production sampler. Its controlled world includes compiled columns at
chunk X -31, 0, +24 and +32, an uncompiled neighbor and an unloaded neighbor.
This checks real producer-to-shader integration for near and RD32 outer columns,
while the Minecraft world/renderer boundary remains a fixture. Ground and water
backfill is allowed at unknown near positions during fast flight; supplied
actual vanilla/DH ownership still rejects the old terrain. Sky, a near object
and an aircraft pixel must not create whole-column ownership.

Forty of the 89 GL checks cover finite near-lookup failure protection:
`FarNearOrigin.z < 0` holds only its camera-relative half-open rectangle.
They exercise ground/water, composite/legacy/pack paths, negative coordinates,
all four boundaries, visible positions outside the rectangle and valid DH
ownership outside it. All 40 pass for both routing versions. Four additional
legacy positive-`z` bitmap compatibility checks are reported separately.

The baseline comparison replaces **only the Mesh routing** with the old source;
the current motion class, coverage producer and shaders remain present. This
isolates the missing flight wiring and does not execute an entire old jar.
Both Java and GPU comparisons require their exact named sets of 18 failures;
an arbitrary exception, shader compilation failure or different failure set
does not count as a successful reproduction.

### Coverage budget and remaining runtime work

At RD32 the cold window has 65 × 65 = 4,225 chunk columns. The producer permits
at most 128 new/changed chunk-column heightmap decodes per render frame, each
checking all 256 block-surface columns. The complete, stationary fixture reaches
full proof in **34 frames**. Cached-heightmap comparisons and compiled-section
readiness checks still run separately; 128 is a full-scan budget, not a bound on
all work in a frame. This establishes bounded cold decoding and convergence in
the fixture, not a hardware timing measurement or a guarantee for continuously
changing / unloaded game data.

Real Forge compilation, Mixin transformation, vanilla/Embeddium/DH pass timing,
the user's game and server world, and frame-time / FPS measurements have not
been run. Official ABI inspection and API fixtures do not replace those gates.

## Near/water baseline source selection

`near_flight_wiring_probe.py --compare-baseline` and
`water_prime_probe.py --baseline` default to the fixed revision
`df5ab3729173cb34676942138a212cd703271ef0`. They read files with `git show`
without checking out or modifying the worktree. Use `--baseline-ref` only to
select an explicit alternative. Reports record both the supplied ref and its
resolved commit; an absent ref fails explicitly, with no fallback to HEAD.
[baseline-ref-final-check.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/baseline-ref-final-check.json)
records the default and the invalid-ref rejection checks.

The evidence in this directory was gathered from a partial repository snapshot
whose local HEAD was `31212c16da85e7d28b8cf23a0ebfbd655d03b592`; that synthetic
commit is not an upstream commit. Only in that snapshot, the explicit commands
were:

```sh
python tools/ai/farmesh_cloud_regression/near_flight_wiring_probe.py --compare-baseline --baseline-ref HEAD --gpu --report /tmp/farmesh-near-flight-comparison.json
python tools/ai/farmesh_cloud_regression/water_prime_probe.py --baseline --baseline-ref HEAD --report /tmp/farmesh-water-prime-diagnosis.json
```

Do not substitute HEAD in a normal checkout after the candidate is committed.
[near-baseline-snapshot.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/near-baseline-snapshot.json)
records the comparison against the four original upstream files: local Mesh,
Composite, FarMesh fragment and `far_cover.glsl` each have one additional final
LF and no other code differences after trimming final newlines. The reports
retain hashes of the exact bytes that were actually tested.
The later cloud-temporal comparison uses a separate `effad2b5...` checkout via
`--root`, as documented below; the near/water `--baseline-ref` default does not
select that cloud baseline.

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

## Cloud time, temporal reconstruction and recovery

The final evidence entry point is
[cloud-temporal-verification-index.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/cloud-temporal-verification-index.json).
It records exact tested source hashes, report hashes, comparisons and limits.
The cloud baseline is **`effad2b5df2b8f35e99afb62cdcb63b95b95f25b`**, after the
earlier terrain/fog and near-flight work. This is not the original `df5...` jar
or a run of an entire historical game installation.
[cloud-temporal-baseline-snapshot.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/cloud-temporal-baseline-snapshot.json)
records seven byte-identical cloud files and three unchanged support files
(`CloudGlState.java`, `CloudReload.java`, `cumulus.vert`) with one extra final LF
in the local snapshot. Reports retain the actual tested hashes; the same support
file newline qualification applies to the candidate snapshots.

### Commands and evidence layers

From the current repository root:

```sh
python tools/ai/farmesh_cloud_regression/cloud_motion_probe.py --report /tmp/cloud-motion-final.json --summary
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --layer final --phase-fixture /tmp/cloud-motion-final.json --routing-fixture /tmp/cloud-motion-final.json --report /tmp/cloud-temporal-release-final.json
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --layer recovery --phase-fixture /tmp/cloud-motion-final.json --routing-fixture /tmp/cloud-motion-final.json --report /tmp/cloud-temporal-release-recovery.json
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --layer clock --phase-fixture /tmp/cloud-motion-final.json --report /tmp/cloud-temporal-clock.json
python tools/ai/farmesh_cloud_regression/run.py --report /tmp/cloud-fog-regression-release-final.json
```

The Java probe compiles the production `CloudMotion` class and verbatim extracted
`volumeInputs`, `windPhase` and `AFTER_LEVEL` draw body. Its GL/API boundaries
record real uniform and draw-routing decisions. Those records drive the final
GPU sequences' phase, march dimensions, `FullResolution`, `Frame` and resolve
bypass. Fixed-jitter controls explicitly override only the normal march jitter;
the advancing-`Frame` and actual time-flow sequences are separate.

The temporal probe keeps two kinds of evidence distinct. Analytic resolve
contracts deliberately inject known alpha, depth and stale/invalid history.
The physical sequences obtain every fresh color, opacity and mean distance from
the production volume integrator, using controlled normalized 3D
weather/shape textures. The full-ray reference enters the same integrator and
uses the same display upsampler. These are not captured world images or the
game's packaged shape-volume bytes.

To reproduce the old cloud behavior with the current test runner, point `--root`
at a separate checkout of the pinned `effad2b5...` commit:

```sh
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --root /path/to/effad-checkout --layer both --expect-baseline-guards --phase-fixture /tmp/cloud-motion-final.json --report /tmp/cloud-temporal-baseline.json
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --root /path/to/effad-checkout --layer advection --phase-fixture /tmp/cloud-motion-final.json --report /tmp/cloud-temporal-baseline-advection.json
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --root /path/to/effad-checkout --layer clock --phase-fixture /tmp/cloud-motion-final.json --report /tmp/cloud-temporal-baseline-clock-volume.json
```

That baseline retains compact trace plus resolve, including after history loss;
the probe does not apply the new dense-recovery route to a shader without its
`FullResolution` ABI. `--expect-baseline-guards` requires exactly the six named
original contract failures; compile errors, exceptions or other failures are
not accepted as their reproduction. A successful process gate means the named
contracts, finite outputs and requested routing checks passed. Quantitative
motion measurements still need interpretation; exit status is not visual
acceptance of every scene.

An archived GPU recovery run can be checked against the actual Java draw body
without repeating its GL work:

```sh
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --verify-routing-report /tmp/cloud-temporal-recovery-gpu.json --routing-fixture /tmp/cloud-motion-final.json --report /tmp/cloud-temporal-recovery-with-Java-routing.json
```

This is how the retained recovery report received its final Java routing check;
the original GPU report is preserved and hashed as
[cloud-temporal-candidate06-recovery.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/cloud-temporal-candidate06-recovery.json).
The derived release report keeps that execution's original probe hash. The
later harness added Java route verification; it did not repeat or relabel the
earlier GPU execution.

| Final evidence | Result | Report |
| --- | --- | --- |
| Production clock/phase methods and actual extracted draw body | 16,906 / 16,906 Java assertions | [cloud-motion-final.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/cloud-motion-final.json) |
| Temporal repair contracts | Candidate 21 / 21; baseline 15 pass / 6 named failures | [cloud-temporal-release-final.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/cloud-temporal-release-final.json), [cloud-temporal-final-baseline.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/cloud-temporal-final-baseline.json) |
| Three normal motion sequences, actual Java to native GL | 672 routing-field comparisons match | [cloud-temporal-release-final.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/cloud-temporal-release-final.json) |
| Five history-loss/recovery sequences | 1,120 routing-field comparisons match | [cloud-temporal-release-recovery.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/cloud-temporal-release-recovery.json) |
| Existing terrain-silhouette/fog protections on final cloud source | 13 / 13 pass | [cloud-fog-regression-release-final.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/cloud-fog-regression-release-final.json) |

The 21 contracts include selected measured-clear behavior, history loss, valid
unselected cloud carry, invalid/expired/nonfinite history, foreground occlusion,
reprojection bounds, opacity-weighted depth, short old clear ranges and
sub-quantization false cloud values. The original fog runner now advances
`Frame` as 0, 1, 2, 3 independently of phase order 0, 3, 1, 2; its direct reference
also supports both the original `vec2` and final `vec4` march metadata outputs.
Historical reports are not rewritten to pretend those earlier runs used the
updated harness.

### Normal motion measurements

These are alpha values in the range 0–1, measured over a reference-edge region
including two pixels of adjacent clear space, after 12 warmup frames. The
history target is 64×32 and the display target 128×64. The reference itself is
a finite-step numerical volume integration, not an analytic ground truth.

| Sequence | Maximum display alpha step: baseline → final | Mean alpha error against reference: baseline → final | P95 error-step magnitude: baseline → final |
| --- | --- | --- | --- |
| Fixed camera, advancing production `Frame` jitter | 0.23002 → 0.02279 | 0.04982 → 0.001853 | 0.06345 → 0.01059 |
| Actual Java time flow and advancing `Frame` | 0.18322 → 0.10116 | 0.05055 → 0.003496 | 0.06282 → 0.01138 |
| Camera moves 2 blocks/frame, fixed-jitter isolation control | 0.28164 → 0.23417 | 0.05281 → 0.016692 | 0.06268 → 0.02288 |

The index retains the full comparisons and phase-error statistics. Each run's
worst-pixel coordinates are selected independently: those individual curves
must not be presented as a comparison of one fixed ray.

### Recovery and clock evidence

Each recovery sequence has 32 frames. The complete-history march happens on
the following frames, then normal frames return to compact trace plus resolve:

| Sequence | Complete-history frames |
| --- | --- |
| First frame, then normal history | 0 |
| History invalid every frame | 0 through 31 |
| History invalid every fourth frame | 0, 4, 8, 12, 16, 20, 24, 28 |
| One reset, then resume | 0, 12 |
| Consecutive invalid frames, then resume | 0, 12, 13, 14 |

Every complete-history frame matches the independent same-volume direct trace
in RGBA with maximum component error **0**, and publishes age **0** / validity
**1**. For these fixed-scene, fixed-jitter recovery controls, display alpha error
and temporal change are also **0**. The actual Java fixture verifies the target,
viewport, phase, frame input, resolve bypass and successful history/write-state
updates at its declared boundary.

The independent direct-volume clock diagnosis bypasses resolve entirely. At
`2^24` world ticks, the old absolute float-time path produces **26 identical
whole-alpha-image intervals out of 31**; CPU periodic phases produce **0**. The
young-world control has **0** stopped intervals under either version. See
[cloud-temporal-baseline-clock-volume.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/cloud-temporal-baseline-clock-volume.json)
and
[cloud-temporal-candidate02-clock-volume.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/cloud-temporal-candidate02-clock-volume.json).
The `candidate02` filename identifies a retained **clock-component** run, not
acceptance of that rejected temporal resolver. The final index confirms exact
unchanged hashes for `volume.glsl`, `depth.glsl`, `CloudMotion.java` and the
extracted `volumeInputs` / `windPhase` methods, so that component evidence was
reused without another GPU run.

Rejected temporal iterations, including 02 and 04b, remain documented in
[task card §12](../../../docs/ai/tasks/2026-12-02-farmesh-dh-cloud.md).
They exposed real-volume failures despite narrower contracts passing and are
not counted as accepted final candidates.

### Temporal acceptance limits

Global history-loss recovery does not make every locally disoccluded pixel a
new full trace. Local rejected history still has a sparse current neighborhood
until its measured phase; temporary reconstruction error, smoothing or grain
in such moving regions is not ruled out. The direct integrator can itself jump
at sampling thresholds. The measured improvements do not establish perfectly
continuous clouds for every camera path, terrain silhouette or weather field.

History age is a footprint-weighted observation age, not the maximum age of
every surviving color contribution. Expired input taps are rejected; unselected
carry increments age and an actual measured phase resets it. The Java fixture
executes the extracted draw body, not outer Forge event gating, target resize /
depth capture, real matrix math, Mixin application or catch/finally behavior.

A complete recovery frame traces four times as many rays as the normal compact
trace at the existing capped history resolution. This is not a claim of four
times total frame cost; persistent invalidation may raise rendering cost and
has not been timed on hardware. Full Forge/build, live game/server visuals and
performance acceptance remain outstanding. The separate opaque-DH-seabed /
water-surface ownership issue remains blocked.

## Read-only diagnosis of sparse DH water holes

```sh
python tools/ai/farmesh_cloud_regression/water_prime_probe.py --baseline --report /tmp/farmesh-water-prime-diagnosis.json
```

`--baseline` reads `df5ab3729173cb34676942138a212cd703271ef0`; it does not
switch branches or change production files. The probe
extracts the actual Java `PRIME_MAIN`, combines it with the actual `far_cover.glsl`,
writes a real depth attachment, and then executes the actual FarMesh fragment
shader for a nearer water face. The new spatial ownership mask is disabled to
isolate the pre-existing pixel-yield path.

This is a diagnosis, **not a passing fix regression**: success means the stated
predictions about the old failure were observed. On the df5ab3729 source snapshot,
eight controlled cases show that sparse wall edges and horizontal DH seabeds can
write zero depth and reject nearer water. Disabling pixel yield in both passes
restores the probe water; disabling it only in the water pass leaves the ground
pass's zero depth intact. Sky and a continuous vertical wall have visible-water
control points. These synthetic depth patterns establish a possible mechanism,
not the version, data or exact cause of a user's screenshot.

The retained
[water-prime-explicit-ref-diagnosis.json](../../../docs/ai/evidence/farmesh-dh-cloud-20261202/water-prime-explicit-ref-diagnosis.json)
records all eight mechanism predictions observed on the explicit local baseline.
Neither those observations nor the earlier 27/27 atlas checks demonstrate a
water fix. The distinction between opaque terrain/seabed coverage and actual
water-surface ownership remains unresolved and blocks acceptance of the water
issue in this stage.
