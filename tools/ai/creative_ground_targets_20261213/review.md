# Creative-owner targeting: independent production review

Reviewer: `/root/creative_target_regressions` (did not write the production
change; authored the behavior-regression updates). Scope is creative-owner
targeting and its single status-message correction, not the separate N90M
turret follow-up.

## Reviewed version and conclusion

- Baseline remote integration: `9ee8e095d48d2686871438862ca7cf81002f5832`.
- Old `GroundIfvTargets` blob: `a900f32ea60792fd869bb30eae2c28fa1adbb179`.
- Reviewed new blob: `8b186451614907237e352ece9f5f9aad6be1546a`.
- Reviewed new SHA-256: `d132d23827779bce31daccc3b3bf3e0a8872bfd947ba152708269bb543285d93`.
- **No concrete blocking defect found in the production targeting change.**
  This is a source/behavior review. Final remote candidate identity and merge
  verification remain the root agent's responsibility.

## Findings

1. `eligibleAssetOwner` accepts only a real, alive, nonremoved, connected player
   in the same `ServerLevel`, in survival or creative mode. `eligible` still
   requires survival for a player body. The acquisition split applies to
   occupied loaded VS hulls, explicit provider AI, native `FriendlySoldier`, and
   the firing vehicle's player-owner relation. It does not admit spectator,
   adventure, fake, disconnected or cross-world owners.
2. The per-shot creative-occupant exception first rejects genuine friendship,
   then requires creative mode, current valid owner eligibility, a positive
   selected hull ID and current occupied-hull equality. Thus an unrelated
   creative body, a passenger in another hull, and an actual allied passenger
   still veto a crossing path. Own-hull and current ship/team/IFF checks remain
   in `friendlyOwner`/`friendlyShip` and target refresh.
3. All actual production shot callers refresh the target immediately before
   applying the path check:

   | Caller | Current target validation | Per-shot use |
   | --- | --- | --- |
   | `GroundGuardCombat` | `refresh` at line 109, current sight required | `friendlyInPath` at line 113 before the fire gate |
   | `GroundIfvCombat` | `refresh` and stable-key rejection at lines 170–174 | `friendlyInPath` at line 184 before fire/suppression gate |
   | `GroundGuardDevices` | callback `refresh` at lines 111–112 | nonnull current target and `friendlyInPath` at line 113 |

   `friendlyInLine` is only a wrapper around the same policy in the reviewed
   production source; the actual weapons use the path form. Target snapshots
   still do not themselves authorize firing.
4. The maximum reach, 32 candidate limit, 64 player-check budget, four provider
   slots, bounded native infantry query, eight-segment/512 m path limits,
   overflow behavior and provider failure handling are unchanged. No new
   terrain loading, ticket, persistence or network behavior was introduced.
5. The new helper is applied at both acquisition and refresh, including the
   native infantry and provider revalidation performed by the firing corridor.
   There is no remaining creative-owner veto in those reviewed paths.

## Evidence and limits

- `result.json`: production policy compiled and passed 157 target-policy and
  78 native infantry assertions with real Minecraft geometry; world/entity/VS
  boundaries are controlled fakes.
- `baseline-result.json`: the same updated expectations compile against the old
  production source and fail behaviorally in both suites at creative hull and
  creative-owned infantry cases.
- The already-passed suites were not rerun solely for this review. Their tested
  production SHA-256 equals the reviewed one above.
- The low-priority status wording is resolved: the only `GroundIfvCombat` change
  replaces `搜索生存模式敌方目标；` with
  `搜索敌方玩家、载具与玩家友军步兵；`. The conditional, `hold`, block-reason suffix,
  return and all combat logic are unchanged. This text-only correction does not
  require another behavior run.
- No complete Forge build, actual Minecraft/VS/TAOV world, dedicated-server
  run or deployed JAR was validated by this review.

## Exact prior-test baseline check

The local HEAD versions of all three edited test files match the root agent's
fetched `9ee8e095d48d2686871438862ca7cf81002f5832` blobs exactly:

| Test file | Verified baseline Git blob |
| --- | --- |
| `tools/ai/ifv8_targets/run.py` | `5bfe64925427b0229f2cb530c60f7284722fba5c` |
| `tools/ai/ifv8_infantry_20261213/InfantryChecks.java` | `bc83d1c14bcafe53c5b2a9bdc1a28a95fa717deb` |
| `tools/ai/ifv8_infantry_20261213/run.py` | `a9c3a8e4bd5f0bb5cc32fe6c9921bcbb0d3ff210` |

Reviewed test differences contain only the creative-owner expectation changes,
their new regression scenarios, explicit friendly setup that preserves curved
path/ownership-failure tests, and the runner's explanatory docstring. No
unrelated assertion, boundary fake, compile command, production-source
selection or result-handling change was found. Baseline rejection cases were
retained; changes in expected creative behavior are documented in `README.md`.
