# Guard combat/damage final source review

## Decision and scope

Root approves the frozen source changes for integration. This is source/API/offline behavior acceptance; a complete Forge release build, native Mixin transformation, the edited CBC binary, actual network rendering and original-pack game acceptance remain unperformed. The attempted `reobfJar --offline` stopped at missing Gradle/network bootstrap, before compilation or sealing. No new jar or deployment is represented by this review.

Source candidate: `dbb8fde5d7f16c920feb76f6d62bedebaf95e2f5`. Its full remote tree was built from the existing complete repository, not the local partial snapshot. `source-manifest.json` lists all 42 changed production/resource blobs. Unchanged reference downloads were excluded.

## Independent review allocation

- `creative_target_regressions` reviewed root's retarget controller and reran the actual controller suite. It found positional-cursor drift when a candidate disappeared; the implementation now continues by checked target identity. The final 30/164 result and old-source/first-patch failures are preserved. It separately fetched the three frozen remote targeting blobs and found exact matches.
- `targeting_independent_review` reviewed root's casualty/core/campaign/mixin lifecycle. It identified the package-private CampaignBodies method, the no-damage Forge event result, pool reuse retaining an old timer, and TAOV's duplicate bare delayed discards. Root confirmed and corrected these; the native outer discard AFTER gate was implemented by that reviewer and separately reviewed by root.
- The death reviewer independently executed the real core/casualty/reset suite: 20 scenarios/154 assertions pass. A successful compilation with the original Reset produces the one expected same-ship/non-guard reuse failure. It independently fetched 25 frozen candidate items and matched 23 source/resource blobs; the manifest agrees with all 42 source changes and no deletions.
- Root independently read the cannon adapter, exact NBT glue diff, moving ERA index/shape/consume path, RPG/TrackArmor/GiantArmor integration, physical handover/solver/snapshot/renderer/registration, and the native-death helper. The cannon and NBT independent runs are retained in this directory. The other agents' production tests and their explicit boundaries were also examined.
- `guard_combat_validation` compiled the 8 final casualty/core/reset/mixin sources against actual MC/Forge types plus documented official Forge patch signatures and source-verified external declarations. It preserved 115 real member declarations, including access and generics, and checked native Mixin/bridge descriptors. Compilation succeeds with unchanged source hashes.

## Root's conclusions on non-root changes

1. Cannon waiting is an additive hold-current operation used only by the Guard adapter. It clears stale firing state while preserving reload deadlines and measured local mount angles; existing T72 travel hold remains unchanged. No target switch constructs a new gun to reset cooldown.
2. The sole original rear glue box changes its lower Y bound by one. The exclusion set is exactly four requested body cells, leaving 61 captured shell cells and the existing 11 CBC cells; no voxel or weapon was removed to hide the attachment problem.
3. Moving ERA uses current native contraption block states and collision shapes, stops at intervening solid cells, checks own-ship identity, and consumes through the native synchronized block mutation. Pure ERA contraptions are indexed. AIR/spent cells cannot remain in the older cached armor proxy.
4. RPG direct hits route into the existing native track belt damage. Ordinary block removal still has the same cell/resistance limits. Track support blocks are never deleted by that path, including after detachment; repeated hits cannot issue another track entity or item. HE splash remains distinct from direct HE contact. Root found the premature protected-core callback; it was moved after classification and the terminal core hook independently respects the existing protection gate.
5. Turret transfer resolves exact native controller links, captures current shell/barrel frames, confirms spawn and native identity again, and only then clears links and retires originals without disassembling. A rejected or immediately removed spawn keeps originals. Server snapshots have no inventories or live weapon BEs; client render worlds are isolated, unticked and opt out of Flywheel's external instancing assumption. Inert debris uses bounded wheel-style terrain probing, full shape support/inertia, persistence checks and absolute expiry. The declared collision approximation does not collide with moving VS hulls or push players.
6. Native settlement latches before any callback, preserves native NO_MASS reporting and the original loot/protection conditions, and records exceptions with their stack. It never schedules a raw discard or generic explosion. It runs after world effect capture and turret transfer so a native battle callback cannot remove the original assembly first. The outer AFTER gate also covers the native buff-adjusted NO_MASS threshold preceding HUD zero; its mutation test is clearly identified as a mutation, not a historical revision.
7. Critical replacement is observed at LevelChunk HEAD, before native onRemove can put the turret back into blocks. Actual pool RETURN clears both live and pending records, independently of the cached pooled lookup and of whether the next template has a ground core. Administrative campaign teardown now includes disassembly inside its guard.

No remaining specific source blocker was identified in these reviewed paths. Test counters and signature overlays are not described as actual Minecraft combat, visual or performance results.

## Current integration movement

While this task ran, the integration branch advanced from the scope claim to `453ac7aeb398647eecee9d46dc65f2a734b5e1c1` with another session's coastal operation. The only path overlap is AGENTS_HANDOFF.md; its new coastal row is retained. Coastal code updates spawn and roster paths while preserving the FriendlySoldier owner/type contract used by this targeting path; none edits the new damage or turret methods. The merge uses the newer full integration tree, preserves the other session's exact blobs, and keeps all 42 reviewed Guard production blobs unchanged. No arbitrary parent/tree replacement or force push is used.

Before final merge, compare the final full tree and source hashes again. Record the normal GitHub merge and the exact resulting tree in `merge-verification.json`; do not infer successful merge/deployment from this review alone.

## Merge verified

PR56 merged normally as `d7fbb705df63dcc6de2199f60b2eb2d510a0a987` at 2026-12-13 18:59:42 UTC+8. The observed merged tree is exactly `f2183cc3c0752428e09e5a7c99cd8dd00ca8b49c`, equal to the reviewed head tree. A final remote compare showed none of the 42 reviewed Guard production blobs changed after the frozen candidate; all nine concurrent coastal production blobs match their integration values. The final integration contained only that upstream work and this task's reviewed code/documentation. See `merge-verification.json`. Remaining build/game/deployment limits above still apply.
