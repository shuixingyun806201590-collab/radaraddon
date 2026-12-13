# Guard catastrophic damage and lifecycle

The suite compiles and executes the real `GroundCoreBlockEntity`, `GroundGuardCasualties`, `GroundGuardLife`, `GroundGuardRules` and `GroundShipReset`. Minecraft geometry is real. World/block entity storage, VS identity/mass, TAOV manager/network, campaign persistence, weapon/driver teardown and the existing ammo-rack effect are explicit boundaries. Native death settlement and the physical turret handover have their own production-class suites.

## Results

- Current source: **20 scenarios / 154 assertions / 0 failures**.
- Only the core wiring replaced with the pinned pre-feature source: compilation succeeds; **14 behavioral failures / 6 preserving passes**.
- Only the pool-reset wiring replaced with the old source: compilation succeeds; **1 behavioral failure / 19 passes**. The failure is precisely old dead guard → same native ship object/id → non-guard template with no ground core → delayed recycle deleting the replacement.
- Every report records the compiled production SHA-256 values. `baseline-core.json` and `baseline-reset.json` are intentional negative controls, not failed acceptance of the current implementation.

## Coverage

N90M and Z90M HP zero, direct ground/manager/schematic core hits, zero native and network HP, one cookoff, blocked driving and combat, effect capture before native settlement, persistent death after save/load, no replay, campaign HP zero and re-entry, real pool reset and same-identity reuse, unloaded worlds, construction/capture/administrative teardown, manual cannon-mount replacement versus property-only changes, non-guard isolation, canceled/no-damage projectile events, protected surfaces, canceled/denied mining, and a failed debris spawn.

The new read-only `CampaignBodies.isRetiring` includes both native pool settlement and administrative teardown. Existing `discarding` retains its old package-local meaning. `CampaignGroundTanks.deleteHull` holds the teardown guard across both native disassembly and hull deletion.

## Reproduce

```sh
python tools/ai/guard_casualty_20261213/check.py
python tools/ai/guard_casualty_20261213/check.py --baseline-ref 9cb522697f991731edfbb631b792a9d679ee3e13
python tools/ai/guard_casualty_20261213/check.py --baseline-reset-ref 9cb522697f991731edfbb631b792a9d679ee3e13
```

The partial local checkout uses `a3f8d0d` for those negative runs; its two baseline production blobs match the remote integration baseline. Boundary declarations match the required calls but do not replace a separate real MC/Forge signature review. The tests do not execute Mixin bytecode transformation, a full Forge server, network rendering or an actual explosion. Full `reobfJar --offline` was attempted separately and stopped at the missing Gradle 8.1.1 distribution/network bootstrap; no jar, seal or deployment is claimed.
