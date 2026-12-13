# Captured vehicle APS checks

This suite runs 12 **complete, unmodified current production classes**: `BreadApsBlockEntity`, `BreadApsContraptionDevice`, `BreadApsFrame`, `BreadApsEngage`, `BreadApsShipPower`, `BreadApsPower`, `BreadApsRules`, `BreadApsKind`, `BreadApsColor`, `BreadApsEligibility`, `GroundTankAps`, and `GroundTankApsLease`.

The launcher and base block constructors involve model/state registration outside the target behaviour. Their 11 relevant production methods are extracted verbatim, with their declaration/body SHA256 recorded: launcher getters, `getTicker`, `use`, `reload`, `toggle`, `status`, and base `use`. No branch, return, or side effect in those methods is replaced. The surrounding state/registration construction is an explicit fixture.

## Executed result

26 scenarios / 203 assertions, zero failures. These cover captured ammo insertion and conservation; main-hand routing; colour/base authority; on/off and status; moved origin/direction/inverse bearing; actual scan/filter/alignment/kill/resource path; last-round shutdown; real BE NBT round trip; friendly and blocked threats; parent ship identity; existing scan/cooldown bounds; captured-neighbour and internal-battery FE transfers; parent ship supply; 8-provider / 4000-FE / remaining-room bounds; standby shutdown; initial/client NBT, interpolation and power-off head parking; and stationary behaviour.

AI-specific cases execute the actual lease and ticker together: empty stored inventory/FE still intercepts while currently controlled; service itself never fires; native 10-tick cooldown; no real ammo/FE/battery mutation; first player reload/toggle after expiry reads the restored state; age-two expiry before scan; original on/off restoration; same server but different world rejection; exact captured UUID/local and BE identity; unloaded mother-ship rejection; in-memory ForgeData persistence/reload; orphan marker without authority; native IFF/occlusion/32-scan budget; client lifecycle isolation; server unload; bases excluded; and all six green/sand capacity configurations (2/4/2). Registry bootstrap is outside this suite.

The final review found and fixed an additional state-replay defect: `syncRoundsAt` had captured a powered state before `displayedRounds` expired the AI lease. Its subsequent appearance update could write that old powered state back. The fixed method rechecks BE identity and reloads the current state/property after lease restoration. The formal regression invokes both age-two `syncRounds()` and `setChanged()` through `setEnergy`, requires the originally-off switch to stay off, and requires the next native tick to perform no interception. The pre-fix failure was reproduced against the actual compiled production BE with SHA256 `b503cb76ccbedede3bb3139ea90ebd037eed54d7300db3947ed0eca7e4b7e51f`; the captured failure is in `evidence/pre-fix-rounds-expiry.log`. This pre-fix version was an unpublished working revision, distinct from the immutable integration-frame baseline below.

## AI ownership and persistence contract

`GroundTankAps.service(level, shipId, be, mount, now)` is called by the live tank controller once per tick after its ownership scan. It accepts only the exact current BE in the same server world and the exact currently loaded mother ship. A weak map contains a weak controller reference and a value-only captured address; it does not retain its BE key or contraption entity. Age 0 and 1 are valid; age 2 expires. `release(be)` restores the prior switch immediately where that BE still owns the cell.

The native APS ticker remains the sole interception path. While a lease is active it bypasses standby/shot FE spending and native round removal; it never inserts free ammunition or FE. The visible tube count is only a ready/cooldown projection. The appended persistent-data boolean `radaraddon_ai_aps_before_power` records the switch to restore across saved-state reload; it never authorizes a lease. A missing live lease restores that boolean before interception. Player mode retains the existing FE and ammo rules, and portable APS is not registered in the vehicle adapter or AI support predicate.

`FrameRegression` is the same assertion against current and old `BreadApsFrame`:

- Current frame passes.
- The unchanged old frame fails because it returns the assembly position rather than the moved Create position.
- Old source must match the directly retrieved integration blob `87a9e3bebf118344e4f378afeaa713636e3ab790` at integration commit `863789e6b86a354ce432184222c224ae12f94d29`. The local `8c0e6ae` ref is only an exact sparse copy used in this container; in a full repository pass the real baseline commit.

```sh
python tools/ai/turret_weapons_20261213/aps/check.py \
  --jdk /path/to/jdk17 \
  --baseline 863789e6b86a354ce432184222c224ae12f94d29
```

The local command used `--baseline 8c0e6ae`. `evidence/result.json` records all production source hashes; it also checks that they did not change during the run. Logs preserve the expected old-source assertion failure rather than describing it as a passing test.

## Explicit boundaries

`facades.py` supplies deterministic Minecraft/Forge, registered item, engine entity/clip/sound, threat-table, VS and energy-capability boundaries. `bridge_facades.py` supplies the agreed common `ContraptionWeapons`/`WeaponMount` contract with one controlled rotation/translation and captured maps. `ai_facades.py` adds server-thread/loaded-ship observations and a deterministic persistent-data container. This suite therefore verifies the APS code's use of that contract, **not the real Create bridge implementation, real CBC/TAOV assembly, registry bootstrap, disk save files, electrical mods, or rendered pixels**. The common bridge has its own separate checks; native combined gameplay remains to be run.

NBT here is an in-memory container running the actual APS `load`/`saveAdditional`; this is not a real world-file restart test. The threat list and IFF filter are explicit observations at their existing service boundary. The actual scan/fire path is executed, but these results do not prove multiplayer or third-party projectiles in game.

No full ForgeGradle build, `reobfJar`, `sealCores`, deployment, or native game run is claimed by this suite. The 3D renderer change is source/API reviewed separately; it is not exercised by this headless behaviour suite.
