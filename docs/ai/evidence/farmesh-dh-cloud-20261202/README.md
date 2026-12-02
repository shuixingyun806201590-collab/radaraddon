# FM-DH-CLOUD verification evidence

Historical terrain/fog and near/water baseline:
`integrate-20261014@df5ab3729173cb34676942138a212cd703271ef0`.
Later cloud-temporal baseline: `effad2b5df2b8f35e99afb62cdcb63b95b95f25b`.
Reports preserve hashes of the production files actually exercised. Earlier
reports are historical evidence; the final near reports below cover the later
near-flight integration. A passing isolated suite does not imply that every
production file in the containing commit was exercised or that the game has
been accepted. **The DH seabed / water-ownership issue remains a blocker at
this stage.**

## Historical fog and DH-boundary evidence

| Verification | Original | Candidate |
| --- | --- | --- |
| Actual cloud GLSL, surfaceless EGL / llvmpipe | 8 pass, 3 known failures | 13 pass, 0 failures |
| Actual FarMesh GLSL with all-sky depth and a supplied ownership mask | 12 pass, all 15 expected-hidden points fail | 27 pass, 0 failures |
| Dependency-free production atlas, independent rectangle-union oracle | New code | 384,467 assertions pass |
| Initial production texture manager + draw wrapper, stateful GL/API fixtures | Review exposed upload and entering-draw cache failures | 117 assertions pass; final integration listed below |
| Production collector/footprint/Mixin-hook boundary fixtures + real DH position ABI | New code | 58 + 12 + 12 assertions pass |
| Production depth/geometry bridge, legacy/modern API fixtures | Old modern API lookup fails | 99 + 101 assertions pass |
| Production CloudProgram include loading | New code | 15 assertions pass |

Reproduction commands and environment details:
[test README](../../../../tools/ai/farmesh_cloud_regression/README.md).
The detailed DH entry points, official artifact versions, vertex format and
projection distinction are in [DH ABI notes](../../../../tools/ai/farmesh_cloud_regression/dh_ownership_abi.md).

The two GLSL baseline reports must remain failures in their named cases. The
runner's baseline mode explicitly expects only those failures; it cannot treat
a shader compile error or an arbitrary exception as a successful reproduction.

The original 27/27 atlas result validates mask consumption, including discard
for a supplied ground/water bit. It does **not** prove that an opaque DH seabed,
side wall or footprint owns a rendered water surface. Preserve that report as
historical shader-contract evidence, not as water-semantic acceptance.

The cloud test uses synthetic controlled textures and scene depths, but executes
the production integrator and all reconstruction stages. It proves a real
mechanism for losing foreground fog at a thin terrain edge; it does not establish
that every pixel in the user's attached screenshots has that single cause.

The Java fixture summary preserves the independent workers' completed run counts
and production hashes. Its external Minecraft/Forge/GL declarations are explicit
fixtures. The optional DH jar checks exercise real `DhSectionPos`, not a second
implementation of its coordinate encoding. No external jar is committed here.

## Final near-flight and near-coverage evidence

| Verification | Candidate result | Report |
| --- | --- | --- |
| Production near-backfill state machine | 156 assertions pass | [near-backfill-state.json](near-backfill-state.json) |
| Production near sampler, atlas and renderer-access interfaces | 159 assertions pass | [near-coverage-candidate.json](near-coverage-candidate.json) |
| Final production texture manager and extracted draw wrapper | 165 assertions pass | [near-texture-candidate.json](near-texture-candidate.json) |
| Actual motion class and extracted Mesh tick/latch/uniform/reset wiring | 53/53; old routing has exactly 18 expected failures | [near-flight-final-java-gpu-comparison.json](near-flight-final-java-gpu-comparison.json) |
| Java-emitted mode/uniforms into production GLSL on real software GL | 89/89; old routing 71 pass / 18 expected failures | Same comparison report |

The final comparison consumes rectangles emitted by the production near sampler,
including compiled near and RD32 outer columns. The Minecraft world, renderer
and external APIs are controlled fixtures. It verifies unknown-near backfill
during fast horizontal/vertical/server flight, a consistent frame latch for
both radius exclusions, and continued rejection at supplied actual vanilla/DH
coverage. Sky, an object or an aircraft pixel cannot become whole-column proof.

The 89 GPU checks include 40 finite near-lookup failure cases for the negative
`FarNearOrigin.z` rectangle: ground/water, composite/legacy/pack, negative
coordinates, half-open boundaries, continued far rendering outside the hold,
and valid DH coverage outside it. Those 40 pass under both routing versions.
Four legacy positive-`z` bitmap checks pass separately. Both baseline comparison
stages enforce their exact named sets of 18 failures.

The old-routing comparison replaces only the old Mesh routing, while retaining
the current motion class, near producer and shaders. It is an isolation test
for the missing flight wiring, not a run of the whole original mod jar.

Reproduce from the repository root:

```sh
python tools/ai/farmesh_cloud_regression/near_backfill_probe.py
python tools/ai/farmesh_cloud_regression/near_coverage_probe.py --report /tmp/farmesh-near-coverage.json
python tools/ai/farmesh_cloud_regression/texture_probe.py --report /tmp/farmesh-near-texture.json
python tools/ai/farmesh_cloud_regression/near_flight_wiring_probe.py --compare-baseline --gpu --report /tmp/farmesh-near-flight-comparison.json
```

The state probe prints its 156-assertion result; its retained JSON records that
output and the production hash. The other commands emit structured reports.

At RD32 a cold, complete stationary fixture contains 65 × 65 = 4,225 chunk
columns and establishes proof in **34 frames**, with at most **128 new/changed
chunk-column heightmap decodes per frame**. Each decode checks 256 block-surface
columns. Cached comparisons and renderer-readiness checks are additional work;
this cap is not a total render-thread work bound or an FPS measurement. Missing
or changing world data is not guaranteed to converge on that fixture schedule.

The final producer hash is recorded in both the coverage and integrated GPU
reports. [near-vanilla-abi.json](near-vanilla-abi.json) and
[near-renderer-abi.json](near-renderer-abi.json) preserve official Minecraft
1.20.1 and Embeddium 0.3.31 declaration/bytecode inspection. Those artifact
checks do not certify actual Mixin transformation or game render order.

## Pinned baseline and local snapshot provenance

The near wiring comparison and water diagnosis default to
`--baseline-ref df5ab3729173cb34676942138a212cd703271ef0`. They use `git show`
without changing the worktree, record the requested ref and resolved commit,
and reject missing refs instead of silently falling back to HEAD. See
[baseline-ref-final-check.json](baseline-ref-final-check.json).

These retained runs were made in a partial local snapshot whose HEAD was
`31212c16da85e7d28b8cf23a0ebfbd655d03b592`, so they explicitly used
`--baseline-ref HEAD`. That is a local synthetic commit, not an upstream ref;
the exception must not be copied to a normal checkout after the candidate is
committed. For that original partial workspace only:

```sh
python tools/ai/farmesh_cloud_regression/near_flight_wiring_probe.py --compare-baseline --baseline-ref HEAD --gpu --report /tmp/farmesh-near-flight-comparison.json
python tools/ai/farmesh_cloud_regression/water_prime_probe.py --baseline --baseline-ref HEAD --report /tmp/farmesh-water-prime-diagnosis.json
```

[near-baseline-snapshot.json](near-baseline-snapshot.json) records a comparison
against the four fixed upstream files used by the baseline probes. Each local
file has one extra final LF; there are no other code differences after trimming
final newlines. Reports retain hashes of the actual tested bytes rather than
claiming byte-for-byte identity with upstream.

## Final cloud-time, temporal and recovery evidence

Start with
[cloud-temporal-verification-index.json](cloud-temporal-verification-index.json)
for exact production hashes, archived report hashes, comparisons and remaining
limits. This round's baseline is the pre-temporal-fix
`effad2b5df2b8f35e99afb62cdcb63b95b95f25b` source, which already includes the
earlier fog/depth and near-flight changes. It is not the original `df5...` jar
and does not represent running an entire old game installation.

[cloud-temporal-baseline-snapshot.json](cloud-temporal-baseline-snapshot.json)
records seven cloud files matching that upstream commit byte-for-byte. Three
unchanged support files (`CloudGlState.java`, `CloudReload.java`, `cumulus.vert`)
have one extra final LF in the local snapshot; there are no code differences.
The same newline qualification applies to the candidate support files. Every
report preserves the hashes of its actual tested bytes.

| Final verification | Result | Evidence |
| --- | --- | --- |
| Actual production clock/phase methods and extracted `AFTER_LEVEL` draw body | 16,906 / 16,906 Java assertions | [cloud-motion-final.json](cloud-motion-final.json) |
| Native-GL temporal contracts | Candidate 21 / 21; baseline 15 pass / 6 named failures | [cloud-temporal-release-final.json](cloud-temporal-release-final.json), [cloud-temporal-final-baseline.json](cloud-temporal-final-baseline.json) |
| Normal `Frame`, actual time flow and camera motion | 3 sequences; all 672 actual-Java-to-GL routing fields match | [cloud-temporal-release-final.json](cloud-temporal-release-final.json) |
| History-loss and recovery | 5 sequences; all 1,120 routing fields match | [cloud-temporal-release-recovery.json](cloud-temporal-release-recovery.json) |
| Existing terrain/fog protections on final cloud source | 13 / 13 pass | [cloud-fog-regression-release-final.json](cloud-fog-regression-release-final.json) |

The Java probe compiles production `CloudMotion` and verbatim extracted
`volumeInputs`, `windPhase` and the complete `AFTER_LEVEL` try-body drawing code.
The final motion GL runs consume its actual phase/uniform and route records.
The five earlier recovery GPU sequences were matched to the same final Java
source afterward, without rerunning unchanged GL work. Fixed-jitter controls
explicitly override normal march jitter; advancing `Frame` is tested separately.
The original GPU source report is
[cloud-temporal-candidate06-recovery.json](cloud-temporal-candidate06-recovery.json).
The derived release report retains its original probe hash; the later harness
only added Java route verification, so that hash is not replaced by the newer
verifier's source hash.

The analytic contracts can deliberately inject invalid or stale history. The
physical sequences instead obtain all fresh color, opacity and mean distance
from the production volume integrator with controlled normalized 3D textures.
Their reference enters the same integrator and display upsampler. Neither kind
of fixture is a captured user-world image or the game's packaged shape bytes.

### Commands

From the repository root:

```sh
python tools/ai/farmesh_cloud_regression/cloud_motion_probe.py --report /tmp/cloud-motion-final.json --summary
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --layer final --phase-fixture /tmp/cloud-motion-final.json --routing-fixture /tmp/cloud-motion-final.json --report /tmp/cloud-temporal-release-final.json
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --layer recovery --phase-fixture /tmp/cloud-motion-final.json --routing-fixture /tmp/cloud-motion-final.json --report /tmp/cloud-temporal-release-recovery.json
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --layer clock --phase-fixture /tmp/cloud-motion-final.json --report /tmp/cloud-temporal-clock.json
python tools/ai/farmesh_cloud_regression/run.py --report /tmp/cloud-fog-regression-release-final.json
```

The [test README](../../../../tools/ai/farmesh_cloud_regression/README.md) also
gives baseline and saved-report routing-verification commands. The temporal
baseline is selected by `--root /path/to/effad-checkout`; it retains its original
compact-trace-plus-resolve route, not the candidate's new `FullResolution`
recovery path. `--expect-baseline-guards` requires the exact six named failures,
not an arbitrary compile error or exception. Process success verifies contracts,
finite outputs and requested routing checks; it does not automatically accept
all quantitative motion or game visuals.

### Three normal motion comparisons

The table reports alpha on a 64×32 history / 128×64 display fixture, after
12 warmup frames, over the reference-edge region and adjacent clear pixels.
Alpha is in the range 0–1. The same numerical integrator supplies the reference;
it can have sampling-threshold changes of its own.

| Sequence | Maximum display alpha step: baseline → final | Mean alpha error: baseline → final | P95 error-step magnitude: baseline → final |
| --- | --- | --- | --- |
| Fixed camera, advancing production `Frame` | 0.23002 → 0.02279 | 0.04982 → 0.001853 | 0.06345 → 0.01059 |
| Actual Java time flow and advancing `Frame` | 0.18322 → 0.10116 | 0.05055 → 0.003496 | 0.06282 → 0.01138 |
| Camera moves 2 blocks/frame, fixed-jitter control | 0.28164 → 0.23417 | 0.05281 → 0.016692 | 0.06268 → 0.02288 |

The index retains phase-error statistics and the original comparison reports,
including [cloud-temporal-baseline.json](cloud-temporal-baseline.json) and
[cloud-temporal-baseline-advection.json](cloud-temporal-baseline-advection.json).
Worst-pixel coordinates are chosen independently in each run; those curves
must not be represented as measurements of one identical ray.

### Five recovery sequences

Each sequence contains 32 frames. Full-history trace frames are:

| Sequence | Full-history frames |
| --- | --- |
| First frame, then normal history | 0 |
| History invalid every frame | 0 through 31 |
| History invalid every fourth frame | 0, 4, 8, 12, 16, 20, 24, 28 |
| One reset, then resume | 0, 12 |
| Consecutive invalid frames, then resume | 0, 12, 13, 14 |

Every full frame matches the same-volume direct trace with maximum RGBA error
**0**, writes age **0** / validity **1**, and skips resolve. The fixed-scene,
fixed-jitter recovery controls have display alpha error and temporal change
**0**. Normal frames return to compact tracing. The archived Java comparison
checks full/compact selection, viewport, phase, frame input and resolve bypass;
the Java fixture additionally checks target and successful history/write-state
updates. This is not a live Forge event-loop run.

### Clock component evidence and rejected iterations

[cloud-temporal-baseline-clock-volume.json](cloud-temporal-baseline-clock-volume.json)
and [cloud-temporal-candidate02-clock-volume.json](cloud-temporal-candidate02-clock-volume.json)
run direct production volume traces without temporal resolve. At `2^24` world
ticks, the old float-time path stops for **26 of 31** consecutive whole-alpha-image
intervals; periodic CPU phases stop for **0**. The young-world control stops for
**0** intervals under either version.

The older `candidate02` report is retained component evidence, not acceptance
of the rejected 02 temporal resolver. The final index verifies unchanged exact
hashes for `volume.glsl`, `depth.glsl`, `CloudMotion.java` and the extracted
`volumeInputs` / `windPhase` methods. That component result was reused without
a redundant run and is not relabeled as a new final-Renderer test. Rejected 02
and 04b temporal results and the reasons for further changes remain in
[task card §12](../../tasks/2026-12-02-farmesh-dh-cloud.md).

### Boundaries of this acceptance

Global history-loss recovery does not supply a new dense measurement for every
locally disoccluded pixel. Sparse local reconstruction can still produce
temporary smoothing, grain or error until the relevant measured phase. These
fixtures do not establish perfectly continuous clouds along every camera path,
silhouette and weather field, or acceptance of the user's screenshots.

The carried age is a footprint-weighted observation age, not a strict maximum
age for every surviving color contribution. Expired input taps are still
rejected; unselected carry increments age and an actual measured phase resets
it. The Java fixture does not execute outer event gating, resize/depth capture,
real matrix math, Mixin application or catch/finally behavior.

A global recovery frame traces four times the ray count of a compact frame at
the existing capped history resolution. Total frame cost and repeated-reset
cost have not been measured on hardware. No FPS improvement, full game
acceptance or resolution of the separate water blocker follows from this suite.

## Water mechanism diagnosis: still blocked

```sh
python tools/ai/farmesh_cloud_regression/water_prime_probe.py --baseline --report /tmp/farmesh-water-prime-diagnosis.json
```

[water-prime-explicit-ref-diagnosis.json](water-prime-explicit-ref-diagnosis.json)
observes all **eight diagnostic predictions** on the explicit old snapshot.
The probe extracts the production Java prime shader, writes a real depth
attachment and renders the actual FarMesh water fragment with spatial masks
disabled. Sparse wall/isolated-depth edges and a horizontal DH seabed can write
zero prime depth and reject nearer water. Disabling pixel yield only for water
does not undo depth written in the ground pass.

This is a successful reproduction of a mechanism, **not eight passing fix
regressions**. It does not identify every screenshot pixel's cause and does not
resolve the separate opaque-coverage-versus-water-surface ownership defect.
The historical 27/27 mask report, final near-flight checks and cloud-temporal
checks cannot close this water blocker.

## Not run

- Complete Forge compilation, `reobfJar --offline` and `sealCores`: this workspace
  is a relevant-file snapshot, without the Windows build tree, local compileOnly
  jar set or offline Gradle cache.
- Minecraft Mixin transformation and actual vanilla/Embeddium/DH/Forge/Oculus
  pass timing.
- The user's singleplayer/server worlds and visual acceptance at the airfield
  or the reported water holes.
- Hardware GPU performance or deployment to the Windows game installations.

No FPS improvement or complete in-game visual fix is claimed from software GL.
Exact cloud-ray repair may add cost where many display pixels lack valid support.
Complete-history recovery also increases ray count on globally invalid frames.
Use the existing GPU timing diagnostics on the same flight and settings for that
measurement. Unsupported DH binary layouts hold approximate terrain explicitly
instead of inventing spatial ownership.
