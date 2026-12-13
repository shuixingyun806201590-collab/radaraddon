# Independent retarget source review

Reviewer: `/root/creative_target_regressions` (test author, not production author).
Scope: target handoff, bounded nearest acquisition, state resets and unchanged
shot authorization. Native CBC holding, turret blueprint, ERA and destruction
physics are outside this review.

## Reviewed final production

| File | Git blob |
| --- | --- |
| `GroundGuardCombat.java` | `83d3493652793b4fc1c82fe771a98b81671c00f4` |
| `GroundGuardState.java` | `d7284c37ba2659cc555004ecec6a0e67ccbf24bc` |
| `GroundIfvTargets.java` | `edc507645d1e9eb3ca894b930ece53f79229e81b` |

All production SHA-256 values in the 30-scenario result were compared with the
frozen source; no file differed. The baseline is integration
`9cb522697f991731edfbb631b792a9d679ee3e13` (local exact-source snapshot `a3f8d0d`).

**Conclusion: no remaining concrete blocking defect found in this scope.**
Remote source identity is independently confirmed below. Push and merge actions
remain the root agent's responsibility.

## Verified behavior and constraints

1. Failed identity refresh and lost sight call `searchNow` before the same-tick
   acquisition block. A usable successor reaches `aim` directly. A normal wait
   uses `waitForTarget`, so an unfinished search pass is retained without
   returning the controller to an initial target selection state.
2. `gatherNearest` adds a bounded all-bucket infantry feed for guards; the older
   IFV `gather` keeps its bucketed policy. Candidate ordering is consistently by
   distance from the hull center. The existing real-owner/IFF/world/lifetime
   checks, loaded-only access, maximum reach, 32 candidates, 64 player checks,
   provider limits and 128 infantry examinations remain enforced.
3. Each continuation gathers current valid identities. At most eight fresh
   identities are attempted per tick and 32 per failed pass. Already checked
   identities are retained by key, not positional index, so removal or insertion
   cannot compact a nearest unchecked target behind a stale cursor. Success and
   exhaustion clear the set; exhausted searches retry after four ticks.
4. `searchNow` clears the partial pass for target loss, explicit stop/manual
   control, attack toggles, body initialization/build transitions, weapon
   replacement and unsolved-target rejection. Core/model/clock replacement
   already creates a new state. Ordinary search waiting preserves only the
   bounded current pass.
5. The ten-tick acquisition gate is cleared on every handoff. Existing weapon
   readiness and same-tick identity/path revalidation remain before `fire`.
   Retargeting does not reconstruct the current valid gun or reset its reload
   deadline. Secondary/APS paths were not changed by the controller patch.

## Defect caught during review and closed

The first patch carried a numeric index into a newly gathered list. With eight
blocked candidates followed by one visible target, removing a checked contact
and adding a farther contact shifted the nearer target from index 8 to index 7.
The retained index 8 then aimed at the farther newcomer. The new regression
failed on both N90M and Z90M (`cursor-drift-before.json`). Retaining at most 32
attempted identities closes the defect; the final regression passes. A changing
32-identity cohort also passes the per-tick/per-pass budget assertions.

## Evidence boundary

Final behavior: 30 scenarios, 164 assertions, no failures; original-source
negative control compiles and produces 16 behavioral failures in 30 scenarios.
The source and actual
controller paths are exercised, with real Minecraft geometry and explicitly
controlled engine/weapon boundaries. This review does not assert physical
turret animation, actual projectile damage, complete mod packaging or gameplay.

## Fixed remote candidate verification

On 2026-12-13 I independently fetched all three complete production files from
`shuixingyun806201590-collab/radaraddon` at immutable candidate commit
`dbb8fde5d7f16c920feb76f6d62bedebaf95e2f5`. Every remote Git blob exactly matches
the table above and the frozen 30-scenario reviewed source. The existing
30-scenario / 164-assertion result therefore applies to these unchanged files;
no duplicate behavior run was needed. Fetch paths, returned blob IDs and URLs
are recorded in `evidence/remote-candidate.json`.

This confirms only the reviewed retarget production identity at that commit.
It is not an assertion that the branch has merged, that the separate turret
debris changes are included, or that the complete packaged mod ran in game.
