# Targeted integration review

The physical implementation was authored by the regression agent and independently read by root. This note records my separate review of **root's death-to-helper call order**, plus the explicit verification boundary of my own implementation.

I read `GroundGuardCasualties.die`, `park`, the cannon release path, `GroundPilots.coreBroken`, `AiCombatMass.sinkNow/applyFraction` and `ShipDamageEvents.sink/lost`.

- The death latch and attack block are set before stopping control and before calling the helper; reentrant block changes or damage cannot run a second transfer.
- `park` releases the guard's gun through `GroundTurretMount.idle`: it clears servo commands and zeroes the native interfaces without resetting current yaw/pitch. Thus the helper still captures the actual firing pose.
- `AiCombatMass.sinkNow` updates the damage ledger. Its `ShipDamageEvents.sink/lost` notification is queued for the level heartbeat; it does not synchronously disassemble the turret before the helper runs.
- The helper call uses the correct new `ai.ground.debris` package and exact mount coordinate. It precedes the ammo-rack effect. Root separately owns persistent terminal death, zero HP, pool identity and cleanup.
- The physical helper's native-controller checks, accepted-spawn/removed-entity checks and same-call field retirement are exercised by the handover suite. Unknown native fields or poses fail before original retirement.

No blocker was found in this reviewed integration order. Other death-event/mixin coverage is independently reviewed by the ERA/API agents; this note does not claim their complete scope.

The ERA review agent separately read the four client files plus snapshot filtering/spawn reading. It found no concrete blocker: frame axes are matrix columns, quaternion plus per-axis scale matches capture, virtual blocks and block entities are prepared before model data, Flywheel instancing is explicitly disabled, and visual materials survive without consumed-item inventory. That was independent source review only, with no claim about an actual modded client image.

The body and snapshot have executable behavior tests; the handover has explicit controlled native/world boundaries. The renderer is API-checked, carries the real material NBT, uses the frozen two-part transform and owns an isolated client virtual world with Flywheel instancing disabled. Actual edited CBC/TAOV/Copycats rendering, Mixin application and a full modded world save/reload remain original-pack validation, not results of these offline checks.
