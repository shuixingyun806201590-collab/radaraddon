# Creative-owned units: guard controller regression

Runs the actual `GroundCoreBlockEntity.serverTick` → `GroundGuardCombat` →
`GroundIfvTargets.gather/refresh/friendlyInPath` → `GroundIfvFireGate` flow.
Neither the controller nor the target policy is replaced with a test implementation.

## Results

- Revised production: **24 scenarios / 72 assertions / 0 failures**.
- Old target-policy production: **24 scenarios / 12 behavioral failures**; compilation succeeds.
  Both models retain survival behavior, on-foot creative immunity and IFF protection,
  while creative infantry/hulls, mode-switch continuity and creative source owners fail.
- Focused genuine Minecraft 1.20.1 / Forge API compilation: **8 production classes**, passed;
  source hashes unchanged during the check and matching the behavior run.

Both N90M and Z90M exercise player-owned infantry, occupied player VS hulls,
survival → creative transitions, creative players on foot, unrelated creative bystanders,
ship/infantry IFF, a creative owner of the firing vehicle, immediate scoreboard alliance
changes, spectator mode and owner disconnect. Infantry owners stand outside the gun's
range so an independently targetable survival player cannot mask infantry acquisition.

## Commands

```bash
python tools/ai/creative_guard_fire_20261213/check.py
python tools/ai/creative_guard_fire_20261213/check.py --baseline-ref 9ee8e095d48d2686871438862ca7cf81002f5832
python tools/ai/creative_guard_fire_20261213/compile_api.py
```

The recorded baseline run uses local snapshot `2d375f9`, whose target-policy source is
identical to integration commit `9ee8e095d48d2686871438862ca7cf81002f5832`.
The scripts accept any locally available baseline ref and substitute **only** that
production file while preserving the same regression scenarios.

## Evidence and limits

- [Current behavior](evidence/result.json), [old-source counterexample](evidence/baseline.json),
  [real API compilation](evidence/api-result.json) include production SHA-256 manifests.
- Behavior checks use real Minecraft `Vec3`, `AABB`, `BlockPos` and `EntityTypeTest`.
  World/entity state, ownership registries, VS transforms, visibility and native gun actions
  are explicit observable test boundaries. The gun count proves the production controller
  authorized native firing; it does not prove projectile damage or a running game scene.
- Secondary-device authorization is observed at its existing boundary. This harness does
  not replace the separately tested installed HMG/RCWS/APS implementations or test turret motion.
- API compilation generates **no Minecraft/Forge types**. Eight named project siblings are
  signature facades, plus optional `Nullable` annotation metadata; evidence lists each one.
- JDK and genuine dependency locations come from the preceding checked-in API command.
  Their presence and hashes are verified. This is not a full Gradle/reobf/seal build.
