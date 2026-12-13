# Unified Minecraft / Forge API compilation

Final result: **117 complete current production source files plus 10 exact methods from `RcwsStationScreen` compile successfully** with Java 17, the actual Mojang-mapped Minecraft 1.20.1 client jar, Forge 47.2.0 universal jar, and their available actual libraries. `evidence/result.json` records every production SHA256, the 10 raw method SHA256 values, all dependency hashes, boundaries, exact javac command, and the successful exit code. Sources were unchanged during compilation and the final shared-source freeze check.

## Actual scope

The complete-source set includes every current `bread/hardkill`, `contraption/weapon`, and `ai/ground/secondary` class; `GroundTacUnit` and supporting ground data; all six changed bridge mixins (including the separate client-state mixin); the changed HMG block/control/fire/ammo/BE/seat/menu/network/client classes; the complete RCWS BE/menu/opener/MG blocks/adapter/frame/pose/network and model renderers; both HMG and APS renderers; and UR77 launcher/BE/line/NBT/server/adapter/pose/network/SavedData/geometry/native state-machine classes plus the launcher renderer. The final independent-review changes also include complete `RcwsStationKey`, `RcwsRound`, `RcwsRoundSim`, and `RcwsRoundService` sources. The authoritative list is `completeProductionSources` in the result file.

The RCWS screen is not counted as a complete source file. `ExactMethods.java` uses JDK source positions to copy the raw original method spans for `containerTick`, `trackLock`, `holdStab`, `captureStab`, `probeRange`, `toggleStab`, `drawLead`, `station`, `worldLook`, and `sendWorldAim`. These exact methods compile against the real Minecraft GUI APIs and complete changed RCWS classes. Unchanged surrounding screen fields/helpers are explicit declarations only. No method body in this set is edited by the check.

The large module registration entry points (`RadarAddonMod`, `MianbaosModernwarfareMod`, and `BreadStaticBlocks`) are declaration boundaries, not complete-source compilation. Their changed registrations require independent source review. The unchanged UR77 world-destruction implementation, model loader, launcher/ammo items, and other unchanged sibling services are also declaration boundaries.

## How the Forge signature augmentation works

The available Minecraft jar is vanilla mapped bytecode. Forge normally patches that bytecode during its toolchain. `ForgeSignatures.java` produces a **compile-only, non-runnable signature jar** with only the needed declarations from the real Forge APIs and official Forge 1.20.1 patches:

- `Entity` and `BlockEntity` capability-provider superclass/interface declarations; `BlockEntity.getPersistentData()`.
- `IForgeBlock`, `IForgeBlockState`, `IForgeBakedModel`, and `IForgeKeyMapping` interfaces.
- Forge `ModelBlockRenderer.renderModel`, `ModelManager.getModel(ResourceLocation)`, and the key-conflict-context constructor declaration.
- Access changes for the `Projectile` constructor and `BlockEntityType.BlockEntitySupplier`, verified against the actual Forge jar's `META-INF/accesstransformer.cfg`.

Each official patch snapshot in `evidence/forge-*.json` is checked against its Git blob hash before augmentation. The augmentation adds native method declarations, **zero implementations**. Original constructors are not transformed to the augmented superclass; the added constructor signature is also compile-only. This jar must never be run, deployed, or substituted for a real Forge engine. The check establishes Java type/API compatibility for the actual source paths, not a working Forge artifact.

## Explicit external boundaries

Real Create/CBC/TAOV/VS binary dependencies are unavailable in this environment. `api_facades.py` supplies Create 0.5.1.j / CBC 5.8.3 declarations derived from official fixed sources, including contraption storage/state/frame and ray APIs. These declarations establish only the reviewed source contract. Their superclass shapes are intentionally minimal where only the used inherited API is needed (for example the contraption-world `BlockGetter` boundary). They do not validate Mixin injection targets, remapping, TAOV reflection, native mount transforms, or actual runtime linkage.

Project service boundaries are predominantly extracted from fixed integration-source JSON snapshots in `reference/`, whose Git blob hashes are checked. `SignatureSources.java` preserves declarations, generics and relevant inheritance, removes ordinary class method implementations, and uses the original source spans for enums and records. The small manual declarations for unrelated registries/services are listed separately in `declarationSources`. Behavior-test facades from the APS/HMG/bridge suites are never used as Minecraft/Forge API evidence.

For the final RCWS source-grouping expansion, 15 additional dependency snapshots were fetched from integration commit `863789e6b86a354ce432184222c224ae12f94d29`. They cover `VsShipCache`, `RcwsRoundBook`, shot receipts, gun/flight/effect services, hit-sound types/services, `ShipAnchor`, and the actual `RcwsShotPacket`/`RcwsImpactPacket` constructor/constants. The latter packets now use their fixed-source declarations instead of the earlier minimal registration boundary. The unused `DsShotReceipts` implementation-only `learn.*` import is explicitly removed from its generated declaration; its method signatures are unchanged. The initial 46 missing-declaration diagnostics and the subsequent unused-import diagnostic are retained as `evidence/review-expansion-first-failure.*` and `evidence/review-declarations-import-failure.log`. These were validation-context omissions; no production source was changed to satisfy this final compile.

## Reproduce the actual command

The invocation in this environment was:

```sh
python tools/ai/turret_weapons_20261213/api/compile_api.py \
  --reference-command /workspace/scratch/b77c4cd2036e/radaraddon-motor-artillery-20261213/tools/ai/motor_artillery_20261213/api-evidence/api-command.json \
  --asm-runtime /workspace/scratch/20230d39fc63/surface-mixin-deps
```

That prior command file supplies the installed JDK and actual jar paths; its old source list is not used. The exact expanded javac argument list for this task is retained in `evidence/command.json`. `evidence/javac.log` retains javac output, including its existing deprecation/unchecked notes. `evidence/result.json` has exit code 0 and the full source/dependency coverage. The final freeze check is retained separately in `evidence/frozen-sources.json`.

This is **not** ForgeGradle, `reobfJar`, `sealCores`, native gameplay, disk world/save reload, multiplayer synchronization, client rendered-pixel testing, or a performance measurement. Those boundaries remain explicit even though these API checks pass. The root task records the actual attempted offline ForgeGradle build and its unavailable wrapper/cache/network environment separately.
