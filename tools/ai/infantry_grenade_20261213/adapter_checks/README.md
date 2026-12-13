# Infantry grenade adapter behavior checks

Run from the repository root:

```sh
python tools/ai/infantry_grenade_20261213/adapter_checks/run_adapter_checks.py
```

The runner uses the existing local Minecraft 1.20.1/JDK 17 dependency inventory in
`tools/ai/motor_artillery_20261213/api-evidence/api-command.json`. It records the
exact compiler command, input hashes, test output and whether production inputs
changed while the check ran. `GRENADE_JAVAC` can select a different installed JDK 17.

## What executes

These are the **unchanged production sources**, compiled directly from
`src/main/java`: `SoldierGrenadeAttack`, `SoldierGrenadeThrow`,
`SoldierGrenadeWorld`, `SoldierGrenadeState`, `SoldierGrenadeGate`,
`SoldierGrenadeRules`, `SoldierGrenadePlan`, `SoldierGrenadeBallistics`,
`SoldierGrenadePose`, `SoldierBlend`, `SoldierPose`, `SoldierKind`, `SoldierSide`,
and `SoldierWhere`.

`Vec3`, `AABB`, `HitResult`, `Mth` and their dependencies come from the actual
Minecraft 1.20.1 mapped client jar. In particular, ray/box entry intersections and
the behavior of `AABB.clip()` when a segment starts inside a box are native code,
not a reimplementation in the test.

The runner explicitly supplies **controlled scene facades** for Level, living
entities, a loaded-chunk inventory, the world/ship ray service, campaign player
permissions, path budget, sounds and the final grenade spawn endpoint. The
production projectile is tested separately by the verification agent. The
facades are generated under `build/facades`; their complete source templates are
in the runner. Blocks and fluids in these scenes are specified as axis-aligned
boxes. `clipFluid()` returns `null` when no fluid is present, matching the actual
project helper's contract.

This is a control-flow and geometry-boundary test. It is **not a running Minecraft
or Forge server**, a VS voxel implementation test, a real explosion/packet test,
or evidence of rendered animations, multiplayer behavior or performance.

## Scenarios

- Ordinary stationary ground targets from 8 through 28 blocks, sampled every
  half block; the chosen hand origin and landing tolerance are checked.
- Default 35-degree arc and 55-degree fallback over a six-block wall, with an
  earlier tall wall refusing both arcs.
- Fluid crossing, unavailable path columns, unavailable blast boundary columns,
  non-live worlds and a blocked hand origin; ordinary finite coordinates pass,
  while VS shipyard coordinates at 2.8e7 are rejected by the production boundary.
- Actual target eligibility: enemy player/opposite-side soldier, creative mode,
  ship, campaign exemption, own side, fake player and noncombatants.
- Friendly blast protection and a moving friendly whose swept bounds cross the
  low arc while a ceiling rules out the high arc.
- No projectile before tick 18, one release/spend at tick 18, no duplicate release,
  and reservation held through the recovery ending at tick 32.
- Death, disappearance, creative mode, passenger status, exemption, world change,
  alliance, boarding a ship, new friend, new wall, new fluid, missing chunk and
  kit loss between windup and release.
- Spawn insertion failure preserves ammo and does not play a throw sound or
  start the squad cooldown.
- Exactly two grenades, personal cooldown, another squad carrier blocked by the
  shared cooldown, stale sightings, path budget denial and smoke/permission
  interruptions.

## Range edge

The 8–28-block range is a **candidate target-center range**. On the clear flat
scene, targets centered at 8 and 8.5 blocks are conservatively rejected because
their collision capsule can be contacted earlier and the thrower must retain an
eight-block safety margin. Every sampled distance from 9 through 28 blocks must
produce a plan. This conservative edge behavior was reported to and accepted by
the integration owner; the test prints the rejected candidate distances instead
of hiding them.

## Nearby entity prediction boundary

The planner gathers living entities from the hand-to-aim box expanded by 12
blocks, preserving the existing bounded nearby search. Prediction applies only
to that returned set. It is **not a guarantee about every entity's future position
throughout the fuse window**, including entities currently outside that box.
An entity farther away can enter later; the separately implemented blast filter
also protects same-side soldiers when the actual explosion occurs. This harness
does not execute that blast filter, and does not claim it protects every kind of
noncombatant outside the prediction query. The integration owner explicitly
retained this performance boundary rather than expanding to a world-wide future
position search.

## Regression found by this check

The recorded pre-fix production version allowed a moving friendly to cross the
arc if the newly expanded swept box already contained the segment's origin.
Minecraft's `AABB.clip()` reports an entry intersection, and returns empty in
that case. The fixture proves both `contains(origin) == true` and
`clip(origin,end).isEmpty() == true`, then requires the real planner to refuse
the throw. The failure is preserved in
`evidence/pre-swept-containment-fix-adapter-result.json` and its companion log,
with hashes of all production inputs. The integration owner's fix is verified
by rerunning the same fixture, not by changing its expected outcome.

The latest `evidence/adapter-result.json` and `evidence/adapter.log` are the
authoritative final run. Production BrainGoal wiring is reviewed separately:
own LOS sighting is required for observation, `sense.throwing` gates the existing
gun-fire branches and stops locomotion, smoke excludes grenade actions, and
goal stop cancels the action and restores HOLD. This harness does not claim to
execute the complete BrainGoal in Minecraft.
