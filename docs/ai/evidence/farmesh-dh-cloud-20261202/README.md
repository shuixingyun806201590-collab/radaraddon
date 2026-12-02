# FM-DH-CLOUD verification evidence

Baseline: `integrate-20261014@df5ab3729173cb34676942138a212cd703271ef0`.
Candidate source is the commit containing these reports. Reports preserve hashes
of the production files actually exercised; the task card distinguishes code,
isolated verification and unperformed game integration gates.

| Verification | Original | Candidate |
| --- | --- | --- |
| Actual cloud GLSL, surfaceless EGL / llvmpipe | 8 pass, 3 known failures | 13 pass, 0 failures |
| Actual FarMesh GLSL with all-sky depth | 12 pass, all 15 expected-hidden points fail | 27 pass, 0 failures |
| Dependency-free production atlas, independent rectangle-union oracle | New code | 384,467 assertions pass |
| Production texture manager + production draw wrapper, stateful GL/API fixtures | Review exposed upload and entering-draw cache failures | 117 assertions pass |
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

The cloud test uses synthetic controlled textures and scene depths, but executes
the production integrator and all reconstruction stages. It proves a real
mechanism for losing foreground fog at a thin terrain edge; it does not establish
that every pixel in the user's attached screenshots has that single cause.

The Java fixture summary preserves the independent workers' completed run counts
and production hashes. Its external Minecraft/Forge/GL declarations are explicit
fixtures. The optional DH jar checks exercise real `DhSectionPos`, not a second
implementation of its coordinate encoding. No external jar is committed here.

## Not run

- Complete Forge compilation, `reobfJar --offline` and `sealCores`: this workspace
  is a relevant-file snapshot, without the Windows build tree, local compileOnly
  jar set or offline Gradle cache.
- Minecraft Mixin transformation and actual DH/Forge/Oculus pass timing.
- The user's world and visual acceptance at the original airfield.
- Hardware GPU performance or deployment to the Windows game installations.

No FPS improvement or complete in-game visual fix is claimed from software GL.
Exact cloud-ray repair may add cost where many display pixels lack valid support.
Use the existing GPU timing diagnostics on the same flight and settings for that
measurement. Unsupported DH binary layouts hold approximate terrain explicitly
instead of inventing spatial ownership.
