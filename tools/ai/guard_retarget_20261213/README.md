# N90M/Z90M retarget behavior regression

Runs the actual `GroundCoreBlockEntity.serverTick`, `GroundGuardCombat`,
`GroundGuardState`, `GroundIfvFireGate`, `GroundIfvTargets` and native infantry
feed. Minecraft geometry is real. Server/entity state, VS identity/transforms,
visibility and native weapon actions are explicit controlled boundaries.

## Results

- Final production: **30 scenarios / 164 assertions / 0 failures**.
- Original integration baseline: **30 scenarios / 16 behavioral failures** after
  successful compilation; 14 preserving scenarios pass. See
  `evidence/baseline.json` for exact outcomes.
- The first retarget patch passed the initial 26 scenarios. Independent review
  found a real positional-cursor bug when the live candidate list compacted.
  `evidence/cursor-drift-before.json` records both model failures: the nearer
  `ship:108` was skipped in favor of farther `ship:109`. The final identity-based
  continuation passes this counterexample.

## Scenarios, for both tank models

- Loss just after acquisition, before the normal scan deadline: aim directly at
  the next available nearest valid target in the same core tick, without an
  intervening `idle` or `release` command.
- A 24-target crowd exposes the old rotating eight-slot window selecting a
  farther successor. A native infantry case exposes the old sensing-bucket
  exclusion of the closest soldier.
- Death, removal, IFF changes, unloaded hulls and occlusion do not leave the
  controller on an invalid target. A still-valid current target is not replaced
  merely because a nearer newcomer arrives.
- Eight failed candidate visibility checks resume on the next tick. A fully
  failed 32-candidate pass backs off for four ticks. Replacing all 32 target
  identities every tick cannot grow that per-pass budget indefinitely.
- Candidate list compaction does not move the nearest survivor behind a stale
  numeric cursor.
- A changed target must earn ten new confirming ticks. The same weapon instance
  retains its original 110-tick reload deadline across the switch.
- Invalidation at the readiness callback cannot reach native `fire` before the
  production controller revalidates the identity.
- Empty search sends no dummy aim direction, releases/recreates no gun, performs
  bounded acquisition retries and keeps APS maintenance active.

The eight-check budget covers candidate acquisition. Normal tracking, per-shot
visibility and projectile-path checks have their own existing calls; the suite's
measured maximum of eight rays in its fixtures is not a claim that the whole
controller can never make more than eight visibility calls in a tick.

## Reproduce

```sh
python tools/ai/guard_retarget_20261213/check.py
python tools/ai/guard_retarget_20261213/check.py --baseline-ref 9cb522697f991731edfbb631b792a9d679ee3e13
```

The partial local checkout uses snapshot `a3f8d0d` for the negative run; its listed
production sources match the remote integration baseline above. `--baseline-ref`
substitutes all listed production classes, not the test expectations. Reports
include production, boundary and harness SHA-256 manifests.

## Limits

Gun counters and actions prove controller authorization and handoff order, not
Minecraft projectile damage or a running game. The `idle` boundary preserves its
last angle as the new adapter contract; actual CBC hold-current behavior is
verified separately under `tools/ai/guard_cannon_hold_20261213`. The controller
suite therefore does not independently prove physical turret motion. No full
Forge/reobf/seal build, deployment or in-game performance result is claimed.
