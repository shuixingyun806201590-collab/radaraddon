# N90M main-cannon entry: focused behavior checks

`check.py` compiles and runs 15 complete production classes: `GroundGuardCannon`,
`GroundGuardGun`, `GroundGuardRules`, `GroundGunnery`, `GroundGunFrame`,
`GroundGunSpec`, `GroundGunHold`, `GroundTurretPort`, `GroundIfvTarget`, and all six
`firecontrol` classes. It does not copy, extract, or replace their decision logic.

## Result

**335 assertions PASS.** The recorded source hashes remained unchanged during the
run. See `evidence/result.json`, `evidence/behavior.log`, and the exact compilation
arguments in `evidence/command.json`.

| Scenario | Observed production behavior |
| --- | --- |
| Successful shot | Writes a 110-tick reload window to the core; ticks 1–109 cannot fire, and tick 110 can fire after actual gunnery stabilization and reloading. |
| Core save and controller reconstruction | Actual Minecraft compressed NBT preserves the in-flight reload window; replacing the controller cannot fire early. |
| Manual ownership | Actual `GroundGunHold` and the crew-ownership observation prevent aim, loading, idle/release writes, and firing until ownership returns to AI. |
| Clock rollback | Persisted reload restarts for a complete 110-tick interval and then recovers. |
| Failed external fire | Does not write a fabricated reload window; a subsequent successful external fire can retry immediately. |

## Boundaries

Minecraft `Vec3`, `BlockPos`, `ResourceLocation`, `CompoundTag`, and compressed
`NbtIo` serialization are native classes from the Minecraft 1.20.1 dependency.
The ballistic solver, reload state machine, persisted guard gate, and manual
lease are complete production implementations.

`cannon_boundaries.py` declares the external observations explicitly: world time
and block lookup, registered block identity, VS ship ownership, crew authority,
and the `GroundTurretMount` implementation of the production `GroundTurretPort`
interface. The controlled turret acknowledges commanded angles, reports bore
state, and records loading and firing calls. The core block entity is a facade
whose persistent tag is the actual native `CompoundTag`.

These checks establish the production cannon entry's timing and authority
behavior for those inputs. They do not execute Create Big Cannons firing,
Valkyrien Skies motion, native turret assembly, or a running Minecraft world.
Geometry validation is maintained separately; this fixture intentionally does
not assert the muzzle offset or substitute a ballistic solver.

## Reproduce

Run from the repository root. The reference JSON must be an existing successful
native API compilation argument list with a JDK 17 `javac` and `-cp` option.
Only existing dependency files are retained; previous declaration class
directories and signature overlays are excluded.

```sh
python tools/ai/guards_combat_20261213/cannon/check.py \
  --reference-command /workspace/scratch/c4c02b9f52ff/radaraddon-rpg-aps-20261213/tools/ai/rpg_aps_feedback_20261213/api/evidence/command.json
```

Generated classes and explicit boundary sources are in the ignored `build/`
directory. The checker fails on compilation errors, assertions, or production
source changes during the run.
