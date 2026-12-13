# HMG and legacy green RCWS verification

This suite executes 20 complete production Java files with deterministic, explicitly declared Minecraft, Create/TAOV bridge, registry, RCWS admission, and CBC spawn boundaries. Current result: **175 assertions passed**, with **three original-baseline behavioral counterexamples and one delivered-candidate seat regression control**. The original green model partition test passes **64 assertions** using the shipped JSON and real Gson. The independent RCWS station-grouping test passes **34 assertions** using four complete production classes and the exact `RcwsStationBlockEntity.roundSource` method, with an additional whole-source regression control. These results do not claim a native game launch, an OpenGL model bake, real CBC construction/spawning, or actual Create lifecycle/network timing.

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
python tools/ai/turret_weapons_20261213/hmg/run_round_grouping.py --jdk /workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2
```

For another machine, replace `--baseline-root` with `/tmp/radaraddon-hmg-863`, `--jdk` with its JDK directory and `--gson` with a Gson 2.10 JAR. No production source is changed by these runners. Generated `build/` classes and facade sources are disposable and must not be published as production or evidence.

## Old-source controls

Each old whole production file replaces only its current counterpart. It must compile successfully before the same behavioral assertion fails; a compile error does not count as a counterexample.

| Old production file | Git blob SHA | Expected failing behavior |
| --- | --- | --- |
| `bread/block/BreadHmgFire.java` | `1f21c3e73b276ba7aab842714cfacf7ac26ad2ea` | A same-tick second shot is rejected. |
| `bread/block/BreadHmgAim.java` | `5b5b17aca83cad3f1ea96e66c1dcf899f9234ce5` | A captured HMG reads its own model and frame. |
| `bread/block/entity/HeavymachinegunBlockEntity.java` | `45ab0906e92b81fff9bc361a74259d609c2bf5e3` | Save/load preserves an in-progress reload timer. |

Independent review also reproduced a stale-seat cleanup race: a retired empty seat could clear the operator and held trigger after another actual seat had already taken the same gun. `seatReplacement` covers world/captured guns and the same/different players, plus normal last-seat cleanup. The 28 added assertions execute the actual `BreadHmgControl` and `BreadHmgSeatEntity` methods. `seat-review-baseline.json` embeds the exact complete seat source from delivered candidate `9cbde1855dd2cdbb6f7dd955442f375d5f6edfae`, Git blob `0a9b3255b771a2e4863d12a3d5887182b6750ec3`. The runner verifies that blob, compiles it successfully, and proves it fails `old empty seat cannot clear a newly mounted seat's operator`; it does not substitute a compile failure for the regression result. The final seat fix preserves a later seat's active control while still discarding the empty predecessor.

## RCWS station grouping after independent review

`run_round_grouping.py` compiles the entire current `RcwsStationKey`, `RcwsRound`, `RcwsRoundSim`, and `RcwsBallistics` files unchanged. It also extracts `RcwsStationBlockEntity.roundSource` verbatim into a narrow adapter. Only packed block-position values and the external `ContraptionWeapons.byBE` lookup are fixtures; the identity selection, round construction, motion, grouping, and query iteration execute production code.

The 34 assertions cover two distant contraptions with the same local cell, multiple rounds from the same host and cell, different cells on one host, a world block versus a captured block with the same packed position, distinct UUID values that deliberately collide in `UUID.hashCode`, and compatibility of the existing long/default round constructors. Two 30m MG steps separated by 10km now produce two separate 32m by 2m padded query corridors. Rounds belonging to the same complete source still merge into one bounding box.

`grouping-baseline-reference.json` embeds exact original `RcwsRoundSim.java` from commit `863789e6b86a354ce432184222c224ae12f94d29`, Git blob `08989f19ef6abb0f0c44e6df6556bff2d3742771`. The regression run replaces only this whole file while retaining the current compatible round class and the same harness. It compiles successfully and then fails the distinct-host assertion, printing one 10032m by 10002m box. This is a direct grouping counterexample, not a measured server-tick benchmark. Complete `RcwsRoundService` execution and actual Minecraft entity traversal remain outside this pure test; its complete class is covered by the separate API compilation.

## Coverage and evidence

The actual production methods cover server shot admission and receipt, 3-tick rate limit including `Long.MIN_VALUE` and time rollback, cosmetic failure after successful admission, real manual ammo/reload consumption, scoped original/local/world coordinates, exact host identity, player/seat/menu authorization and seat handover, no item creation from an empty old green block, and worn/exhausted/non-ammo box handling in world and captured interactions. The `Level.getPlayerByUUID` declaration is an explicit engine-boundary signature; the existing `ServerLevel` fixture resolves actual test players from its registry.

The model test extracts the exact production partition functions, uses the shipped legacy JSON's 57 elements, and verifies geometry/UV/rotation preservation, unique coverage, texture alias normalization, and the native pivots. It does not emulate rendering.

`evidence/behavior-result.json` lists SHA-256 for every executed production source, old Git blob controls, exit codes, and explicit test boundaries. `evidence/model-result.json` records model-test hashes and status. `evidence/grouping-result.json` records all four complete pure classes, the full source and extracted-method hashes for `roundSource`, and its compiled old-source control. `*.log` are raw compiler/test outputs. The final behavior and model runs include the review seat fix and the narrowed legacy model exception handler; the recorded production hashes match the source tree. `MianbaosModernwarfareMod.java` is a protocol-registration source outside the 20 behavior files. Native MC/Forge API compilation is recorded separately under `../api/`.
