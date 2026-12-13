# UR77 native launcher and tank AI verification

Current production adapter result: **146 assertions passed**, **four old-source behavioral counterexamples**, followed by **69 native state-machine assertions passed / 0 failed**. The adapter build includes 36 complete production files (20 inherited HMG/RCWS dependencies, 13 line-charge classes, and three AI classes) and **six exact extracted `LineChargeServer` methods**: `exitOf`, `launchPose`, `finite`, `fire`, `tether`, and `launcherRemoved`. The server's Forge tick/event/network shell is not executed by this suite.

Independent review added diagnostic assertions: an accepted line keeps its committed ammunition/cooldown and success result when both optional effects fail; their original exceptions are logged together with a full primary stack and suppressed secondary exception. A nonpersistent per-BE 200-tick warning throttle bounds repeats and recovers after clock rollback. No static world map or resource authority is introduced by diagnostics.

## Baseline and reproduction

All old sources come from `shuixingyun806201590-collab/radaraddon` at immutable commit `863789e6b86a354ce432184222c224ae12f94d29`, never the synthetic sparse checkout's HEAD.

`baseline-reference.json` contains the three complete old source files used by the four controls. `native-reference.json` contains the original `tools/ai/test_ur77_line_charge.py`, Git blob `a755aa24d1ee4d59695bee4c5b34ae171c7dccd4`. The original native test's `HARNESS` and `NBT_STUB` are extracted without editing via Python AST, and its Git blob hash is checked before execution.

To verify/materialize old source records locally:

```bash
python tools/ai/turret_weapons_20261213/ur77/prepare_baseline.py --output /tmp/radaraddon-ur77-863.json
```

To retrieve and verify the old content independently from a real GitHub-backed clone:

```bash
git -C /path/to/real/radaraddon fetch origin 863789e6b86a354ce432184222c224ae12f94d29
python tools/ai/turret_weapons_20261213/ur77/prepare_baseline.py --git-root /path/to/real/radaraddon --output /tmp/radaraddon-ur77-863.json
```

The helper calls `git show REF:full/path` and checks each immutable Git blob hash. It does not change the clone or rely on a mutable branch.

The original development baseline manifest was `/workspace/scratch/b77c4cd2036e/ur77-baseline-extra.json`, containing all 32 native line-charge sources. Only the three files embedded in `baseline-reference.json` are required by this suite.

## Commands

Run from the project root:

```bash
python tools/ai/turret_weapons_20261213/ur77/run_behavior.py --jdk /workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2 --baseline-manifest tools/ai/turret_weapons_20261213/ur77/baseline-reference.json
python tools/ai/turret_weapons_20261213/ur77/run_native_model.py --jdk /workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2
```

Any compatible JDK 17 directory can replace `--jdk`. A verified independently retrieved manifest can replace `--baseline-manifest`. Generated `build/` is disposable and is not production or evidence.

## Four old-source controls

Every old substitution must compile successfully, then fail the same current behavior assertion. Only the NBT case replaces the whole class; the other cases replace one **verbatim old method** in the current class so that new adapter APIs remain available. The runner records complete old-source and exact-method SHA-256 hashes alongside these Git blob identities.

| Control | Original source and Git blob | Verbatim substitution | Expected failure |
| --- | --- | --- | --- |
| NBT | `LineChargeLineNbt.java` — `320486ec4699605e5fea72a3caa253de5166298b` | Complete class | UUID/local tether identity is lost through save/load. |
| Captured launch frame | `LineChargeServer.java` — `b758deebe455a9fafcf44cd9a32114929b911c24` | `fire` | Native line starts at assembly coordinates instead of the captured world exit. |
| Assembly | `LineChargeLauncherBlock.java` — `1189524004db8a057c981261cfa34750ed4d540e` | `onRemove` | Create's moving removal incorrectly orphans the original line. |
| Accepted feedback fault | `LineChargeLauncherBlock.java` — `1189524004db8a057c981261cfa34750ed4d540e` | `fire` | A feedback exception after native admission prevents a valid success receipt and charge commit. |

## Behavior covered

Manual use goes through the real production block path and consumes one real native charge item. Both cells share one stored round; FRONT has no block entity and resolves to its exact BACK. Loading requires a present matching partner and the native first legal reload tick (61). Firing calls the actual production `LineChargeSavedData.add`, respects its 64-live-task cap without evicting a live charge, and reports success only for an accepted native line. After admission, state and fire time are committed before optional crew/sound feedback; injected exceptions cannot preserve a charge or permit a repeated native task.

Captured launch tests transform the exact original-coordinate exit and native tilted axis through the common mount boundary. Two hosts with the same assembly coordinates remain separate by UUID/local. NBT version 2 preserves this identity and reads version 1 without inventing a host. World removal cannot orphan a different captured host. A destroyed bay in a loaded host is disarmed through the native state machine; an unloaded/disassembled host releases the tether at its last world position without guessing another bay. The native fire clock survives BE save/load.

The AI service uses the real shared cooldown helper and native reload admission. Empty weapons wait 61 ticks, persistent Forge data survives save/load, and a null target can complete resupply without firing. The actual native `LineChargeRun` is used for a bounded, read-only terrain preview at fire time. Tests reject the uncharged lead segment, a target behind the fixed bay, delayed target motion leaving the corridor, unknown terrain, the native terrain-rise cutoff, friendly soldiers farther down the full charged corridor, and other ships. Preview damage/destruction callbacks must remain zero. Successful AI admission creates the real SavedData task, retaining native release/flight/360-tick blast behavior.

The original Java harness independently exercises the unchanged native deployment, terrain cuts, unknown-region handling, delayed sweep and damage budgets, ship/mine paths, detach/orphan behavior, and save/reload deduplication against the seven actual production model files. This is the original test's Java model portion; its separate Python source-contract/resource checks are not claimed as executed.

## Evidence and limits

`evidence/behavior-result.json` gives source SHA-256 values, all six exact server-method hashes, boundary/harness hashes, exit codes, and old-source controls. `evidence/native-result.json` identifies the immutable original test and all seven model source hashes. Raw compiler/test outputs are in `evidence/*.log`. All recorded production hashes match the frozen final tree.

Minecraft entities/world access, registered identities, common Create/TAOV bridge, RCWS/HMG dependency boundaries, terrain/VS world reads and optional effects are deterministic facades. This test does not claim a native Minecraft/Forge launch, rendering, real world destruction, actual common bridge lifecycle, native network transport, or save-directory I/O. Complete real MC/Forge API compilation is tracked separately under `../api/`.
