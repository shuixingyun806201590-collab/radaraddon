# Focused Minecraft / Forge API compilation

The final `api-result.json` records the actual exit code, the exact production SHA-256 values, every signature facade, dependency hashes, and the scope boundaries. `api-javac.log` is the raw compiler output; an empty file means javac produced no diagnostics. `api-command.json` is the reproducible command from this environment.

## Coverage

17 complete production classes compile together, including all four new `MotorArtillery*` classes, `SoldierSquad`, `SiegeGroup`, `MiluStrikeOps`, `MiluStrikeCannon`, and the unmodified production catalog, job, ammo, sound, configuration, and chunk traversal classes. The complete `SiegeInfantry` class is not claimed: its exact `spawn`, `motorTest`, and `clear` method bodies are compiled with declaration boundaries for surrounding project services. Their hashes are recorded separately.

The Java compiler and Minecraft / Forge / JOML APIs are genuine locally available dependencies. The edited CBC 5.8.3 implementation is absent; `FuzedBigCannonProjectile` is an explicitly listed declaration boundary. Sibling project services are also declaration boundaries, not tested implementations. An annotation-only `Nullable` declaration supplies metadata.

## Vanilla-to-Forge signature overlay

The local Mojmap Minecraft jar is vanilla, not a ForgeGradle patched jar. A temporary validation-only overlay makes the following verified signature changes:

1. `Entity` implements the genuine Forge `IForgeEntity` interface. This resolves `getPersistentData` from the real interface; no method is generated.
2. The `Projectile` constructor is protected, following the exact entry in the actual Forge jar's `META-INF/accesstransformer.cfg`. The script verifies that rule before editing visibility.
3. `Explosion.getPosition` and `getExploder` are native declarations with no bodies. Their signatures come from the official Forge 1.20.1 patch, stored with its Git blob hash in `forge-explosion-source.json`. The script verifies the hash and signatures before generating the overlay.

This overlay is only used by javac. It is not a runnable Forge jar, a replacement dependency, or a deployable artifact. No Minecraft or Forge implementation behavior is simulated by this compilation. The bytecode augmentation tool and every input are recorded or hashed.

## Reproduce

Run from the repository root:

```bash
python tools/ai/motor_artillery_20261213/compile_api.py \
  --reference-command /path/to/prior/actual-api-command.json \
  --asm-runtime /path/to/actual/asm-runtime
```

The reference command supplies an existing real JDK 17 compiler and the actual Minecraft 1.20.1 / Forge 47.2 dependency classpath. The ASM directory must contain `asm.jar` and `asm-tree.jar`.

This result does not replace `reobfJar --offline`, `sealCores`, native CBC behavior, persisted-world testing, performance measurements, or client/server gameplay validation. Those remain separate checks.

### Exact command used for this delivery

```bash
python tools/ai/motor_artillery_20261213/compile_api.py \
  --reference-command /workspace/scratch/d9965c3b6f9a/radaraddon-ifv8-suppression-20261213/tools/ai/ifv8_combat_20261213/evidence/api-command.json \
  --asm-runtime /workspace/scratch/20230d39fc63/surface-mixin-deps
```

The final run also includes the coordinator's genuine `IForgeEntity.isAddedToWorld`, `ServerLevel.isPositionEntityTicking(BlockPos)`, and the declared project's `SiegeSoldier.stamp()` long source identifier. The recorded complete-source hashes distinguish this run from earlier iterations.
