# Independent campaign re-review: R2 durable pond progress

Reviewer: `/root/dh_native_independent_review/campaign_review`; no production edits.

Reviewed pushed source: `fb1928b763f10c7f307ee9a4ebf81040ea8b5528`, tree `1b517e7c77fc6f0055870006fc91395378aad895`, parent `74ce4f62d87991ed03bf0c8c956a41ff770c622d`.

## Conclusion

**R2 is closed at the source and isolated behavior level for this exact candidate.** No remaining concrete campaign defect was found in the reviewed R2 diff. R1 remains closed under the separate `CAMPAIGN_R1.md` review; its production loader was unchanged by R2. The parent reviewer owns DH lifecycle R3 and the final eight-criterion assessment.

This is not a full Forge/modpack build, production jar/seal approval, live world restart acceptance, actual DH storage/network/rendering result, or FPS/MSPT measurement.

## Candidate identity and source review

GitHub compare independently confirmed one commit ahead of the stated parent, zero behind, with that parent as merge base. The only production changes are `CampaignCityBuild`, `CampaignCityPondLevel`, `CampaignCityPonds`, `CampaignCityWork`, `CampaignFarPreparation`, and `city/CityPondDependencies`.

Every one of these six files was fetched from the exact candidate and checked against its local Git blob before running tests. The six original files were separately fetched from the exact parent and checked against the preserved pre-fix source directory. Full identities are in `evidence/R2-source-blobs.json` and `evidence/R2-before-blobs.json`.

The revised actual call path removes the wait cycle:

1. `CampaignCityBuild.build` resumes a complete durable fill before claiming any ordinary construction chunk.
2. `CampaignCityPonds.resumePending` releases the construction lease and uses the existing backend/world route for a separate fill owner.
3. `CampaignCityPondLevel.loaded` requires that owner's READY status for the actual next fill position, even when another owner or player already loaded the chunk.
4. `CityPondDependencies.holdFill` retires the previous fill chunk before offering the next. It retains only one current dependency. The complete persisted intent is not truncated or timed out to force progress.
5. A fill invocation consumes the entire builder turn, including the final fill step. Ordinary construction must re-claim its own chunk on a subsequent turn.

The native budget boundary now honors the existing campaign enabled/paused state and uses the existing pause path to release transient owners. Nearby loaded-only and legacy policy remain at their existing boundary. The queue resident/concurrency limits, ordinary pond-inspection dependency cap, complete intent format, protected-cell logic and fill write budget are unchanged.

The existing terminal `try/finally` still clears the city's writing lock after the new early return. Backend switches and unload/clear continue retiring through the world/backend that acquired each lease.

## Independent actual-entry regression

The new targeted runner was executed once against the verified fixed production files. It calls actual `CampaignCityBuild.tick`/`build`, `CampaignCityWork`, `CampaignCityPonds`, `CityPondSafety`, `CityPondDependencies`, `CityPondIntentStore`, and `DhGroundObjectPrepareQueue`. Minecraft block/fluid/world API types are real. Physical chunk/ticket operations, probe world/player, world-path identity, and unrelated project services are explicit controlled boundaries.

**Result: 86,761 assertions passed.** These include repeated per-tick intent, current READY ownership, release-order and residency assertions; the count is not a count of independent scenarios.

| Scenario | Observed result |
| --- | --- |
| Six restored cities, fill chunks initially unavailable | All cities built in 195 controlled ticks; resident peak 6 |
| Eight restored cities, fill chunks already loaded by others | All cities built in 236 controlled ticks; resident peak 6 |
| Eight restored cities, capture unavailable for 300 ticks after each acquisition | All cities built in 2,235 controlled ticks; resident peak 6 |
| Fresh large-pond selection | Complete intent saved before first seal; fill and construction complete |
| Pause, pressure, campaign disable, backend switch, near continuation, transient intent reload, clear | Owners retired correctly; full saved component preserved and later resumed |

Each pending intent retains all original 66 positions, including already filled cells. Every remote fill write checks its own READY ownership; each new chunk offer checks that the former chunk was released. The final fill turn leaves the ordinary construction cursor untouched. Nearby continuation acquires no new remote ticket.

The **same actual-entry test** was separately compiled using the six exact parent files. Compilation succeeded, then behavior failed with exit 1:

```text
AssertionError: pending durable fill retained unrelated construction lease
```

That failing check is evidence of the pre-fix caller, not a compiler failure or a rewritten surrogate. Logs and exact reproduction commands are retained in `evidence/R2-city-entry-before.txt` and `evidence/R2-city-entry-after.txt`.

## Independent permanently unconfirmed capture boundary

The separate reviewer-written `DurablePondSlowCaptureCheck` uses the actual generic queue and actual dependency class with `captured()` permanently false. It emulates the reviewed caller's construction retirement and advances two successive fill chunks per city. This small boundary test supplements, and does not replace, the actual builder-entry test above.

| Cities | Fill positions completed | Completion tick | Peak active | Peak pending | After finite grace |
| --- | --- | --- | --- | --- | --- |
| 6 | 12 | 433 | 6 | 6 | All entries drained |
| 8 | 16 | 635 | 6 | 8 | All entries drained |

These ticks include the test's 20-tick initial construction-lease priming. The result confirms finite progress and bounded cleanup even without capture confirmation; it does not assert DH accepted or displayed a building. Log: `evidence/R2-never-captured.txt`. Source hashes and execution statuses: `evidence/R2-results.json`.

The original `DurablePondContentionCheck` remains historical evidence of the old caller order that continually renewed construction leases. It was not rerun against the fixed consumer or used to judge the new caller.

## Scope limits

Only the new R2 actual-entry, exact old-entry failure, and permanently unconfirmed capture boundary were executed in this re-review. Unchanged R1 templates, renderer, protocol, service, and broad city suites were not repeated. Their earlier results remain separately identified. No production code was altered by this reviewer, and no deployable artifact or in-game performance approval is implied.
