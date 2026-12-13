# HMG and legacy green RCWS verification

This suite executes 20 complete production Java files with deterministic, explicitly declared Minecraft, Create/TAOV bridge, registry, RCWS admission, and CBC spawn boundaries. Current result: **147 assertions passed**, with **three old-source behavioral counterexamples**. The original green model partition test passes **64 assertions** using the shipped JSON and real Gson. These results do not claim a native game launch, an OpenGL model bake, real CBC construction/spawning, or actual Create lifecycle/network timing.

## Exact baseline and reproducibility

Immutable repository: `shuixingyun806201590-collab/radaraddon`, commit `863789e6b86a354ce432184222c224ae12f94d29`.

The exact baseline-root used in the final recorded run was:

`/workspace/scratch/b77c4cd2036e/turret-hmg-audit`

Its expected paths are `bread/block/BreadHmgFire.java`, `bread/block/BreadHmgAim.java`, and `bread/block/entity/HeavymachinegunBlockEntity.java`, with **no leading `src/main/java/com/yourname/radaraddon`**. They are original GitHub blob contents, not the synthetic local checkout's HEAD. The sparse local history is never a source of truth for baseline comparison.

`baseline-reference.json` embeds those exact original files, their full repository paths, commit, and Git blob SHA. To materialize a portable baseline directory from the verified records:

```bash
python tools/ai/turret_weapons_20261213/hmg/prepare_baseline.py --output /tmp/radaraddon-hmg-863
```

To independently obtain them from a real GitHub-backed clone with that immutable commit fetched:

```bash
git -C /path/to/real/radaraddon fetch origin 863789e6b86a354ce432184222c224ae12f94d29
python tools/ai/turret_weapons_20261213/hmg/prepare_baseline.py --git-root /path/to/real/radaraddon --output /tmp/radaraddon-hmg-863
```

The helper uses `git show REF:full/path` and verifies the exact Git blob hash before writing. It does not alter the clone or depend on a remote branch tip.

## Commands

Run from the project root; any compatible JDK 17 can replace the recorded path:

```bash
python tools/ai/turret_weapons_20261213/hmg/run_behavior.py --jdk /workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2 --baseline-root /workspace/scratch/b77c4cd2036e/turret-hmg-audit
python tools/ai/turret_weapons_20261213/hmg/run_model.py --jdk /workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2 --gson /workspace/scratch/6437c2debb1a/weather-vis3-runtime/libraries/com/google/code/gson/gson/2.10/gson-2.10.jar
```

For another machine, replace `--baseline-root` with `/tmp/radaraddon-hmg-863`, `--jdk` with its JDK directory and `--gson` with a Gson 2.10 JAR. No production source is changed by either runner. Generated `build/` classes and facade sources are disposable and must not be published as production or evidence.

## Old-source controls

Each old whole production file replaces only its current counterpart. It must compile successfully before the same behavioral assertion fails; a compile error does not count as a counterexample.

| Old production file | Git blob SHA | Expected failing behavior |
| --- | --- | --- |
| `bread/block/BreadHmgFire.java` | `1f21c3e73b276ba7aab842714cfacf7ac26ad2ea` | A same-tick second shot is rejected. |
| `bread/block/BreadHmgAim.java` | `5b5b17aca83cad3f1ea96e66c1dcf899f9234ce5` | A captured HMG reads its own model and frame. |
| `bread/block/entity/HeavymachinegunBlockEntity.java` | `45ab0906e92b81fff9bc361a74259d609c2bf5e3` | Save/load preserves an in-progress reload timer. |

## Coverage and evidence

The actual production methods cover server shot admission and receipt, 3-tick rate limit including `Long.MIN_VALUE` and time rollback, cosmetic failure after successful admission, real manual ammo/reload consumption, scoped original/local/world coordinates, exact host identity, player/seat/menu authorization, no item creation from an empty old green block, and worn/exhausted/non-ammo box handling in world and captured interactions.

The model test extracts the exact production partition functions, uses the shipped legacy JSON's 57 elements, and verifies geometry/UV/rotation preservation, unique coverage, texture alias normalization, and the native pivots. It does not emulate rendering.

`evidence/behavior-result.json` lists SHA-256 for every executed production source, old Git blob controls, exit codes, and explicit test boundaries. `evidence/model-result.json` records model-test hashes and status. `*.log` are raw compiler/test outputs. The final behavior and model runs were repeated after the shared `WeaponDevice.interactionRoot` API and the final EOF normalization; the current recorded production hashes match the frozen tree. `MianbaosModernwarfareMod.java` is a protocol-registration source outside the 20 behavior files; its final EOF-only normalization does not change a tested file. Native MC/Forge API compilation is recorded separately under `../api/`.
