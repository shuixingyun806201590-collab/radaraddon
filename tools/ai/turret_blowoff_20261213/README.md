# N90M physical turret blowoff

Implementation is in `src/main/java/com/yourname/radaraddon/ai/ground/debris`, with client rendering in its `client` package. The public integration point is:

```java
GroundTurretBlowoff.detach(ServerLevel level, long shipId, BlockPos mount) // boolean
```

The death owner must latch terminal death and stop control first, then call this on the server thread **before** native cannon-mount removal/disassembly. Root's `GroundGuardCasualties` owns HP/core/mount triggers, the zero health bar, ammo-rack effect and hull retirement. This helper returns `false` when it cannot safely capture/spawn the actual assembly; it never fabricates a block tower or reports a failed snapshot as a detached turret.

## Transfer and rendering

The helper finds the real CBC gun through the exact mount and the TAOV companion whose `leftDirection()` points to that same mount. It captures all current cells, their current states, the gun's independent elevation and the shell's current yaw. `TaovCompanionPose.prepare` supplies the same authoritative server frame used by the existing moving-weapon bridge. The VS transform is applied only to positions still in that hull's shipyard frame.

The current positions of every cell are retained as two frozen local frames inside one thrown object. Copycats `Material`/`material_data`, CBC connections/welds/breech appearance and HMG/APS angles are retained. Inventories, capabilities, firing flags and Copycats `consumedItem` are omitted. The server never constructs block entities inside the wreck. The client builds isolated virtual render worlds for model data and frozen fitting renderers, with `supportsFlywheel() == false`; their block entities have no tickers and are never added to a live world.

A successful spawn is followed by a second native-identity check, clearing the native controller links, and discarding both original entities. `disassemble()` is never called. The existing moving-weapon index is released and the old contraptions are marked disassembled. Even an actor cleanup exception forces the old entity's removal. Spawn failure, a join callback removing the new entity, unknown pose, changed controller, ambiguous companion, or an oversized snapshot retains the original assembly. A reentrant callback is guarded by the native gun UUID; a subsequent trigger has no live gun to capture.

## Physical and persistence limits

`TurretDebrisBody` uses the same loaded-world terrain probe as thrown wheels (`WheelDebrisGround`/`WheelHeightProbe`). Snapshot voxel corners supply the support geometry and the inertia tensor. The body has gravity, angular momentum, impacts, friction, settling and sleeping; the initial velocity includes hull point velocity, upward launch and a bounded sideways launch. The entire barrel remains part of the physical support and render geometry.

- Eight fixed substeps and at most 64 contact constraints per tick.
- Up to four native parts, 512 captured cells, a 32-block radius, and 256 KiB of serialized or native-accounted snapshot NBT.
- Up to 64 loaded wreck entities per level. Unload/removal releases the budget slot.
- Five game minutes of lifetime, stored as absolute world game time. Reloading cannot reset it to a fresh five minutes; expired or malformed state is discarded.
- Validated save version, geometry, transform, quaternion and velocities. Position/quaternion synchronization follows the existing thrown-wheel pattern.
- Terrain probes use loaded chunks. A missing chunk in the wreck footprint pauses physics rather than loading terrain.

The collision geometry is a conservative voxel approximation. As with the existing thrown wheels, it supports world terrain and does not push players or collide with moving VS hulls. It is an inert debris entity with no weapon, inventory, seat or native contraption tick path.

## Pinned native API evidence

`evidence/native-api-reference.json` records the exact revisions and Git blob IDs. The existing read-only archive was cross-checked against fresh reads of those revisions. The official Create/CBC archive copies differ only by an extra terminal newline; the TAOV copies are byte-identical.

| Source | Revision | Inspected native contract |
|---|---|---|
| User TAOV 0.7.21 decompilation, `CannonCompanionBlockEntity` | radaraddon research commit `36b8bfeab652ae9c6427ce4d2d2d989962125d71`, blob `eb842effdeb8906c2f596d392b159738c095361b` | Protected `cannonCompanion`; exact `leftDirection()` relation; native `remove()` calls block-restoring `disassemble()` |
| TAOV `MixinCannonMountBlockEntity` | same research commit, blob `be6b0894e9af633b07e6800df1676e16be095cc6` | `taov$getContraption()` returns CBC's actual gun; `taov$isAssembled()` tests its liveness |
| Official CBC 5.8.3 `CannonMountBlockEntity` | `ee4b636780aaf4d28478f9b6580c9d3eaa4dfaea`, blob `918c338cf6d38892ce35a2748f7b69213f150870` | Protected `mountedContraption`, private `running`; removal calls disassembly, which resets the gun and restores its blocks |
| Official Create 0.5.1.j `AbstractContraptionEntity` | `d39f89983a6c36dcacda6635c2094c826703ed49`, blob `e9ffc950eb5a21b2ddceffefaa124897ca87fa81` | `discard/remove` stops actors and removes the entity; only `disassemble()` places the captured blocks back |
| Create `ContraptionRenderDispatcher` | same Create revision, blob `eb41e43f58da1bf7bc14e5f21d3611d09c9e9360` | Native `VirtualRenderWorld` constructor, block-entity population, light preparation and `supportsFlywheel` override |

CBC's official reference is not the user's `createbigcannons-5.8.3edited.jar`. Field/type checks happen before spawning, but the edited binary, native mixin application and visual result still require the original game pack. No such runtime claim is made by these tests.

## Reproducible verification

```bash
python3 tools/ai/turret_blowoff_20261213/check.py \
  --reference-command tools/ai/ifv8_combat_20261213/evidence/api-command.json

python3 tools/ai/turret_blowoff_20261213/compile_api.py \
  --reference-command tools/ai/ifv8_combat_20261213/evidence/api-command.json \
  --asm-runtime /workspace/scratch/20230d39fc63/surface-mixin-deps
```

Current behavior result: **802 assertions passed**.

| Check | Result | Actual code and boundary |
|---|---:|---|
| Body | 653 assertions | Complete production solver; analytical terrain probe. Launch/gravity/tumble, landing penetration, sleeping, floor removal, slope, continuous save/reload and corrupt state limits. |
| Snapshot | 20 assertions | Complete snapshot/cell/frame classes against real MC 1.20.1 block states, NBT and registries. Material preservation, inventory stripping, transform roundtrip and payload/geometry limits. |
| Handover | 16 scenarios / 129 assertions | Complete helper, native binding, snapshot and budget. Real MC entities, block entities, vectors and NBT; explicit controlled world, VS, Create/native-controller and spawn-sink boundaries. |

Handover scenarios include exact posed cell centers, successful single transfer, duplicate and reentrant triggers, rejected spawn, immediate removal by the world after acceptance, recovery after a failed attempt, controller replacement during join, missing/invalid pose, oversized geometry, ambiguous/missing native links, unloaded hull, actor cleanup failure, unrelated adjacent companion and budget cleanup.

The bundled current N90M fixture contains **11 CBC cells and 61 moving shell cells**. Their actual palette and allowlisted visual NBT occupy **97,179 bytes in MC's native NBT accounting**, within the payload bound. This is resource/NBT evidence, not a modded renderer screenshot.

The separate API check compiles all complete production debris sources and the three real wheel terrain classes against the available MC 1.20.1 / Forge 47.2 API. Forge's added declarations are signature-only overlays based on official patches. Create/Flywheel/VS and sibling declarations are explicitly listed boundaries. These compile signatures cannot run as an engine replacement. Source hashes before/after verification are stored in `evidence/result.json` and `evidence/api-result.json`.

No full ForgeGradle/reobfuscation/release build, native client rendering, native world reload or multiplayer test was performed in this environment.

## Ownership

This task adds only the debris production directory and this verification directory. No registry monolith, mixin JSON, existing wheel physics, ERA code or root death triggers were edited. Seven missing wheel files were materialized from exact baseline `9cb522697f991731edfbb631b792a9d679ee3e13` for reading/compilation; their unchanged blobs are listed in `evidence/downloaded-baseline.json`.
