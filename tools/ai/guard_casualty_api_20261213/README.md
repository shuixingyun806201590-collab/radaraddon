# Guard casualty API validation — 2026-12-13

**PASS:** Java 17 compilation of all eight frozen casualty production classes returned `0`; the production SHA-256 hashes were unchanged during validation. No production edits were made for this check.

```sh
python3 tools/ai/guard_casualty_api_20261213/compile_api.py
```

The command requires the existing validation runtime and the reference source paths recorded below. Its full compiler invocation, dependency hashes, and production hashes are saved in `evidence/api-command.json` and `evidence/api-result.json`. `build/` contains generated, non-executable declarations and class files; it is disposable.

## Production scope

| Production class | SHA-256 prefix |
| --- | --- |
| `GroundGuardCasualties` | `4a7ad634c8a1f148` |
| `GroundGuardLife` | `1d2aa455476e6c6e` |
| `GroundGuardNativeDeath` | `64f14ade179c6327` |
| `GroundCoreBlockEntity` | `81093ee25099c534` |
| `GroundShipReset` | `09c57435a2e66f42` |
| `MixinGuardCriticalBlocks` | `09eafee5fa832932` |
| `MixinAIManagerGuardCasualty` | `b51f55fd2ba4d2e3` |
| `MixinPartialBlockDamageManager` | `1b2a0baee5a4d856` |

This includes the final native-death warning with its `Throwable`, the pool-reset call, and the `discardOnCondition` injection after native `scheduleCrash()`.

## What the check establishes

Minecraft types are supplied by the genuine Mojmap 1.20.1 jar. Forge types come from the existing Forge 47.2 validation jars. An official-patch signature overlay adds Forge's `IForgeBlockEntity`/capability inheritance, persistent-data access, and related patched signatures to the actual Minecraft classes. The overlay was produced by `tools/ai/turret_blowoff_20261213/ForgeSignatures.java`; its relevant official patch evidence is `tools/ai/turret_weapons_20261213/api/evidence/forge-patches.json`. This overlay is for compilation only.

Unavailable project dependency methods are extracted from their current source or a fixed original source blob. The extraction preserves visibility, static modifiers, parameter types, overloads, and generic return types. It does not infer declarations from what a caller would like them to be. The 115 declaration records in `evidence/verified-declarations.json` include, among others:

- Public `CampaignBodies.isRetiring(long)` across the campaign/guards package boundary.
- Package-private `GroundCores.loaded/removed`, called from the actual same-package core class.
- All reset calls, including the boolean result from `GroundTacTest.forget` and the native `void` wheel-reset methods.
- TAOV's inherited public `Optional<AIBlockNetwork> aiNetwork()`, typed `LoadedServerShip` getter, public native settlement methods, and `List<ServerPlayer>` return type.
- The actual `RegistryEntry<MobEffect>` type of `TaovEffects.SHIP_PROTECTION_EFFECT`; it is not substituted with Forge `RegistryObject`.
- The real generic `Address<AIVehicleBlackboard>` key. The archived native `Address`, `Blackboard`, and `AIDestroyType` sources are compiled in full.

`javac -proc:none` does not apply Mixins. `evidence/mixin-targets.json` therefore records separate checks against the genuine Minecraft class descriptor or native source:

- `LevelChunk.setBlockState(BlockPos, BlockState, boolean)` and its `BlockState` result are read with `javap` from the actual Minecraft classpath.
- TAOV `initialMass`, `massDeadline`, `tickAI`, `scheduleDiscardEvaluation`, `scheduleCrash`, `discardOnCondition`, and `selfExplode` exist with the recorded access levels and signatures. The archived native NO_MASS branch contains the `scheduleCrash()` call used by the AFTER gate.
- Official CBC 5.8.3 contains both selected `int added` overloads of `damageBlock`; its optional float compatibility selector is not established by this source.
- The compiled casualty callbacks used through reflection are public static and have the exact recorded JVM descriptors. These include `hit`, `beforeBlockChange`, `managerTick`, `managerCrash`, `replacesExplosion`, and `forget`. Their `javap` output is preserved in `evidence/compiled-callback-descriptors.txt`.

## References and limits

`reference-sources.json` preserves paths, repository references, original Git blob hashes, and SHA-256 hashes for downloaded source. Every recorded blob is rechecked before compilation. Current project methods are read from the shared checkout; missing unchanged siblings are read from their original `9cb522697f991731edfbb631b792a9d679ee3e13` snapshots. Further native references are:

- TAOV 0.7.21 `AIManagerBlockEntity`: blob `20d3d4918261eeaa6844c5393b4884e60feb4ba7`, SHA-256 `8ddb00251ad5e7735fc7ac4bc5fb07e27e4c91ab40884b0e6014e7d28a90095a`.
- ControlCraft 2.25.6 archived `OnShipBlockEntity`: source path and SHA-256 are recorded by the emitted declarations and result.
- Official CBC 5.8.3 `PartialBlockDamageManager`: commit `ee4b636780aaf4d28478f9b6580c9d3eaa4dfaea`, blob `76495e6edc611a7d3186545a9f499eec321136b8`.
- Official Registrate 1.20 `RegistryEntry`: commit `075509f797fdb98b75a82f3f3590f870b91709a3`, blob `787e7412ef0486cd39c0edea2b1337908c847b11`.

Create/TAOV/ControlCraft/VS/Registrate and project dependency binaries are unavailable here, so these interfaces are explicit source-verified declaration boundaries. The inherited Create base is flattened to a genuine Forge `BlockEntity`. `LoadedServerShip` assignability to `ServerShip` is supported by the native manager's own call to `clearPlayerOn`, rather than an installed VS binary. Native effects, loot, protection, ship physics, and Mixin application have not been executed in a running game by this check.

The CBC reference is official 5.8.3 source. It cannot prove that the project's unavailable `createbigcannons-5.8.3edited.jar` is byte-for-byte compatible. This result is not a full ForgeGradle build, reobfuscation pass, or packaged-game test. The separate behavioral suites remain responsible for controller/casualty behavior under their documented world and physics boundaries.
