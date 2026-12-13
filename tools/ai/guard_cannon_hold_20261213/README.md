# N90M cannon waits at its physical pose

## Change

`GroundGunnery.holdCurrent()` is an explicit waiting mode. It removes target, solved and
stable-fire eligibility; `tick()` still services the existing breech/reload cycle and
updates the real frame/muzzle. Waiting commands use current local yaw and pitch, so
neither a stale target command nor the stabilizer's hull prediction sends the turret home.

Entering waiting and returning to `aimAt` invalidate command resend state. A new aim uses
the existing fresh-target solve path and starts elevation slew from the actual mount.
Ammo, `lastShot`, `reloadDone`, persistent N90M cooldown and manual ownership rules remain
unchanged. Only N90M's `GroundGuardCannon.idle()` selects the new mode. Existing `hold()`
continues to send T72/other callers to the travel pose.

## Validation

```bash
python tools/ai/guard_cannon_hold_20261213/check.py
python tools/ai/guard_cannon_hold_20261213/check.py --baseline-ref 9cb522697f991731edfbb631b792a9d679ee3e13
```

- Current production: existing cannon regression **335 assertions passed**; new waiting
  regression **6 scenarios / 703 assertions passed**.
- Old production: the same existing **335 assertions passed**, while **5 of 6 new waiting
  scenarios failed** on actual observed native-port commands. Legacy T72 homing passed.
- The recorded old-source run uses local snapshot `a3f8d0dd0bd0a5e89c47ea0bc9c66727b361d3f3`,
  whose two selected production files match the remote integration commit above.
- [Current evidence](evidence/result.json) and [old-source counterexamples](evidence/baseline.json)
  contain exact production SHA-256 values and compiler/runtime output.

The new cases check nonzero physical yaw/pitch, hull rotation during waiting, cancellation
of a pending stale traverse, continued native reload with the full 110-tick cooldown,
unchanged persistent cooldown/ammo, new-target solving, same-tick/same-target command
resend, elevation restart from the actual pose, manual control, and legacy T72 homing.

## Scope

The test compiles complete production `GroundGuardCannon`, `GroundGunnery`, frame/spec/
hold/port classes and all six fire-control solver classes. It reuses the preceding native
cannon boundary with additional command observations. `Vec3`, `BlockPos` and NBT are
genuine Minecraft classes. World lookup, CBC actuation and VS pose/velocity are controlled
boundaries. It verifies authorization and actual arguments sent to the native port, not
running-game turret physics, shell damage, a full Forge build or deployment.

No existing regression assertion was changed or removed.
