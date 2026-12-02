# FM-DH-CLOUD verification evidence

Baseline: `integrate-20261014@df5ab3729173cb34676942138a212cd703271ef0`.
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
The historical 27/27 mask report and final near-flight checks cannot close this
water blocker.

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
Use the existing GPU timing diagnostics on the same flight and settings for that
measurement. Unsupported DH binary layouts hold approximate terrain explicitly
instead of inventing spatial ownership.
