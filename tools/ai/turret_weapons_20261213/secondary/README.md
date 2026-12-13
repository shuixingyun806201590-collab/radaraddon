# Tank secondary controller checks

Run from a checkout containing the immutable integration baseline:

```sh
python tools/ai/turret_weapons_20261213/secondary/check.py \
  --jdk /path/to/jdk17 \
  --baseline 863789e6b86a354ce432184222c224ae12f94d29
```

The container used the exact sparse copy `36eb1c6` as its baseline argument. The script verifies that the old `GroundTacUnit.java` has Git blob `4dfeb90edf258204a09aa7856d37bfc80285363b`, obtained directly at the real baseline. It copies each production file byte-for-byte, records SHA256 values, and rejects source changes during execution.

## Executed scopes

- **Math: 107 assertions.** Seven complete pure production classes: the new ballistic solution/rules, existing track/rules, native RCWS motion and native AP-autocannon motion model. Covers moving targets, mother-ship velocity, the HMG's actual 8 blocks/tick rather than the pod's 10, native 100-tick lifetime, closed-form versus 70 native integration steps, MG 80m range, fresh own visual contacts, shared/heard/stale contacts, invalid data and cooldown overflow boundaries.
- **Actual tank entry: 9 assertions.** The complete `GroundTacUnit` executes against explicit surrounding navigation/tactician/weapon facades. Checks CBC tank and no-main-gun entry, IFV isolation, duplicate tick, driver-state failure and status reporting. The unchanged old entry compiles against the same facades and fails the same required secondary-dispatch assertion. That failure is preserved in `entry-baseline.log`.
- **Controller/native call boundaries: 11 scenarios / 69 assertions.** Nine complete `GroundSecondary*` classes execute with real pure ballistic/contact/rules helpers. Covers actual adapter call results, magazine/cooldown handling, AI-only timed replenishment, no manual-control replenishment, current target death/exemption, same instance/ship/UUID including replacement at the same captured cell, built-coordinate use inside the structure scope, unloaded or obstructed firing paths, friendly infantry, limited fair offensive service, every-tick APS dispatch, UR77 adapter dispatch, scan caching, and release on tank death/unload.

The user's later instruction explicitly authorizes unlimited **AI cooldown replenishment**. HMG uses 60 ticks for 150 rounds; the green MG station uses the existing ground-RCWS box-change interval of 100 ticks for 250 rounds. The native weapon still owns its real magazine and accepted-shot result. AI timers live in the BE's Forge persistent data; a scan does not reset them. A manual player's native reload remains authoritative.

## Boundaries

`behavior_facades.py` supplies Minecraft types, level/entity/chunk observations, VS ownership, native ray outcomes, the common moving-structure contract, and configurable native HMG/RCWS admission results. It does **not** reimplement production controller branches. The HMG/RCWS native fire, Create frame, APS engagement and UR77 line-charge implementations have their own source/API or behavior suites. Here `GroundTankAps` and `GroundUr77Guns` are dispatch-boundary observers, so the controller result does not independently prove those adapters' behavior.

The persistent-data test copies the facade NBT map into another BE and runs the actual reload helper. It is an in-memory boundary check, not a disk-world restart. The real Forge API compile is recorded separately. No real Create/TAOV/VS runtime, edited CBC jar, rendered pixels, multiplayer, full ForgeGradle/reobfuscation, deployment or game save is claimed by this suite.
