# TURRET-WEAPONS final source review

Reviewed production commit: `99244a52c0e053709233e7a26aacaab5f2df0308`.
Reviewed complete tree: `d4d200044b6a806cef3d5314ec8502db7b5b7195`.
Integration parent: `8e4c3bb270fd8c4fe75fa5a67f4a92a24b314728`.

PR #50 merged at 2026-12-13 14:28:43 UTC+8 as `52969e985bfc41111e619d601ece0f1100a18c0f`. The actual merge tree exactly equals the verified review tree; see `merge-receipt.json`. Source ownership is released. Build/deployment/game-runtime limitations below remain unchanged.

This continuation changed review records only. The original implementation and all five review fixes were already present in the reviewed commit. Both independent reviewers used isolated copies, verified actual source bytes, and reran only affected checks.

## Evidence

- `hmg-rcws-review.md`, `hmg-rcws-source-manifest.json`, and `hmg/`: HMG 175 assertions including 28 seat-handoff assertions; 3 original-source controls and 1 exact first-review seat control; RCWS grouping 34 assertions and original full Sim control.
- `mixin-ur77-review.md`, `mixin-ur77-source-hashes.json`, `bridge/`, and `ur77/`: 17 dedicated-side target contracts and exact old-candidate control; 146 UR77 assertions and 4 original-source controls; source inspection of green-model error logging.
- `ur77-review-old-source.json`, `recheck_old_ur77_diagnostic.py`, and `review-old-diagnostic-*`: independently retrieved exact first-review `fire()` method, successfully compiled and rejected by the unchanged logging assertion. The relocated replay script was run again by the continuing root; the expected assertion failure is a successful regression control.
- `candidate-readback.json`: 325 expected delivery paths (93 `src` paths) all matched GitHub blobs. Overlaying exactly those entries on the complete integration tree reproduced the candidate tree hash. Both language dictionaries preserved every integration key; only the APS tooltip and AI APS status text differ.

Root also compared all 118 source hashes in the existing real MC/Forge API compilation evidence: 117 complete classes and the Screen containing 10 extracted methods are unchanged. The fixed task acceptance section was compared byte for byte and remains unchanged. Production hashes remained unchanged after review. Existing APS/AI checks were reused only after their source hashes matched.

## Replay the added precise control

From the repository root, with an available Java 17 JDK:

```sh
python tools/ai/turret_weapons_20261213/review-resume/recheck_old_ur77_diagnostic.py --jdk /path/to/jdk17
```

Expected result: script exit 0, compile exit 0, old behavior exit 1 at `accepted feedback failure retains a full exception log`.

## Boundaries

These are production-source checks with documented engine/API facade boundaries, not native Mixin startup or real Minecraft gameplay. The required full Gradle attempt remains BLOCKED before startup because Gradle 8.1.1 was not cached and its download failed. `sealCores`, release jar, deployment, actual edited CBC/TAOV/VS, dedicated server/client multiplayer, and in-game acceptance remain NOT_RUN. No test threshold or acceptance item was weakened.

`git diff --check` passed. The generic `tools/ai/workspace.py check` entry point was absent from this sparse development snapshot; changed review links and preservation of unrelated handoff lines were checked directly. The pre-existing oversized handoff was not broadly rewritten.
