# RPG collision boundary regression

This suite compiles the production Java RPG classes and executes their real firing, tick, collision and terminal entry points against deterministic API boundary doubles. It does **not** launch Minecraft, Forge or Valkyrien Skies. It does not produce a deployable mod jar.

## Run

From a complete checkout with Java 17 or newer, Python 3 and the `jdk.compiler` module:

```bash
python3 tools/ai/rpg_collision_regression/run.py \
  --baseline-ref 1397a4d95042e4c653f4c27c3319fa9c0c0ae82f
```

The cloud repair session uses a verified scoped snapshot of that commit, whose local commit is `6eb0085`; unchanged reference sources live outside that snapshot. Its exact command was:

```bash
python3 tools/ai/rpg_collision_regression/run.py \
  --support-root /workspace/scratch/80f47b56ff89/reference \
  --baseline-ref 6eb0085
```

`--support-root` is only a fallback for unchanged `BreadRpgLoad`, `BreadRpgCell` and `OwnShipGuard` files absent from the scoped snapshot. It is unnecessary in a normal repository checkout. The output JSON contains the SHA-256 of every production source and every extracted production method. The run fails if compilation, a candidate assertion or an expected baseline reproduction fails. Temporary sources/classes are automatically removed.

Outputs default to `docs/ai/evidence/rpg-collision-20261203/candidate.json` and `baseline.json`.

## What actually runs

| Layer | Source used | Evidence boundary |
| --- | --- | --- |
| Two RPG entities | Complete, unedited production classes | Real `tick`, `onHitBlock`, `onHitEntity` dispatch |
| Fire and flight | Complete production `BreadRpgFire`, `BreadRpgFlight`, `BreadRpgCollision`, `BreadRpgRocketOps` | Real selection, ray ordering, identity rules, event-result handling and muzzle checks |
| Terminal and damage | Complete production terminal, both HE/HEAT procedures, `BreadRpgBlockBreak`, rules, enums and `OwnShipGuard` | Real terminal-once gate, local-direction conversion, resistance budget, ERA/cage and protected-component checks |
| Shared safety | Nine methods extracted byte-for-byte, named and hashed in evidence | Actual RPG early routes, generic 12-block rejection and generic launch-noclip mutation; surrounding world, identity and classification queries are doubles |
| Ship contact wrappers | Five production methods extracted byte-for-byte | Actual world/local transform wiring, segment bounds clipping and local face/block preservation |
| Precise mounted-ship facade | Production `VsPhysics.mountedShip` extracted byte-for-byte | Actual live-level, valid-id and dimension guards; VS riding association query itself is a boundary double |
| Minecraft world/VS | `stubs.py` | Deterministic blocks, collision shapes and affine ships; no real chunks, physics tick, VS mixins or DDA implementation |
| Forge event bus | API-shaped double with the four 1.20.1 impact results and cancellation | Runs actual production event handling; invokes the extracted safety method as the global impact listener boundary |
| Parent arrow | Transport/collision-suppression double | Tests the `noPhysics` contract and detects accidental parent re-embedding; this is not the real Minecraft class |

The unchanged loaded-voxel DDA is replaced at `clipBlocks` with a deterministic shape-intersection adapter. The **new** wrapper methods and frame transforms are executed; chunk readiness, actual Minecraft shape traversal, and VS integration are still runtime checks. The complete 1,000-plus-line shared safety class is not compiled as a whole; unrelated guards are explicit boundary doubles, not claimed coverage.

The baseline run compiles the old production RPG classes from the requested Git ref. Its three expected failures execute the actual old entity ticks under the actual extracted `markLaunchNoclip`, and the actual old `shouldIgnoreImpact`: both rocket variants cross a nearby wall, and the 12-block grace rule rejects an otherwise valid contact. It does not use an always-false safety substitute.

## Covered behaviors

- Both rocket variants hit ordinary thin walls and foreign ship voxels on their first tick, even with legacy `noPhysics=true`.
- World blocks, real ship voxels and living entities compete by world-space contact distance; exact ties favor blocks; ship proxy boxes cannot substitute for hull contact.
- Own ship/group and owner/shared mount filtering do not hide later targets. A foreign contact outside the own-hull blast backstop detonates normally; one within the existing two-block backstop terminates at the contact without damage.
- Rotated ship hits keep world-space points and ship-local block positions/faces. The parent arrow does not overwrite the incoming velocity before HEAT direction is read.
- Forge `DEFAULT`, `STOP_AT_CURRENT`, `STOP_AT_CURRENT_NO_DAMAGE`, cancellation and `SKIP_ENTITY` follow their separate semantics without duplicate parent events.
- Eye-clear/low-muzzle-obstructed shots and exact muzzle-end surfaces refuse firing. A wall at 2.3 blocks is hit by the first flight segment, with no hidden 0.55-block spawn nudge. Spawn failure preserves the loaded tube and cooldown.
- Platform velocity is inherited once, while empty world AABBs and known foreign-dimension ships cannot confer own-ship immunity.
- Actual damage logic retains four cells/24 resistance, ERA/cage stopping, hard material resistance, protected fleet/campaign parts and living-only damage.
- Client behavior remains animation-only. Generic non-RPG launch protection remains active.
- The parent-arrow double reproduces the actual 1.20.1 no-physics reverse-yaw branch. Production RPG flight restores horizontal/steep/vertical orientation and the shortest interpolation arc without repositioning. `parent-arrow-orientation.json` records the real client-jar/mappings hashes and the relevant disassembly excerpt; no game jar is included.
- Exact world-coordinate seat associations remain valid when the rider is not on the ground, inherit velocity once, and reject known foreign-dimension ships.

## Validation limitations

The session has Java 21's compiler module but no `javac` launcher or `ct.sym`. Compilation therefore uses `java --module jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17`. This checks Java 17 language/bytecode compatibility against the available Java 21 standard library; it does **not** check the Java 17 standard-library ABI.

Still required in the normal build/runtime environment: complete Forge/VS compilation, `reobfJar --offline` plus `sealCores`, dedicated server/client testing, moving/rotating physical ships, APS integration, and the deployed pack. These must remain `NOT_RUN`/`BLOCKED`, not be inferred from this suite.

## 2026-12-13 transplant onto the current integration source

The original 123 candidate assertions and three baseline assertions are unchanged.
The rerun uses PR52's current `BreadRpgTerminal` and both current HE/HEAT procedures,
from `integrate-sead-dead-20261210@ed9a201e6e3e0a3ff41f6fea7c6690ade97a9681`.
Three boundary API additions let that current terminal compile: `ParticleTypes.FLASH`,
`BreadCombatEffects` forwarding to the existing recording world, and `SingleUsePanel`.
The last returns false because these fixture voxels are tagged resistance samples,
not native panel blocks. Native panel consumption and actual particle/sound network
delivery are outside this collision suite; neither is claimed as a new runtime PASS.

Exact scoped-snapshot command:

```bash
python tools/ai/rpg_collision_regression/run.py --baseline-ref 1222aca \
  --output docs/ai/evidence/rpg-collision-transplant-20261213/candidate.json
```

Local `1222aca` contains verified current integration blob bytes before the transplant.
In a complete checkout, use the full integration SHA above instead. The candidate
passes 123/123; the current pre-transplant entities and safety methods still reproduce
all three original collision defects. `docs/ai/evidence/rpg-collision-transplant-20261213/`
contains the actual rerun, source hashes, and checks that current DDA/loaded-chunk and
PR52 terminal source bytes were preserved. The evidence limitations above still apply.
