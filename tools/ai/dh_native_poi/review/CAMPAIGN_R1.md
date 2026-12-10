# Independent campaign re-review: R1 template metadata

Reviewer: `/root/dh_native_independent_review/campaign_review`; no production edits.

Reviewed pushed source: `6084967554e81ce52bcb057e2d62107a90c27bcb`. Original failing source: `98ed99108d3402e1f3ffddc8fe7269b9d18b811d`.

## Conclusion

**R1 is closed at the source and isolated behavior level for this candidate.** R2 remains open pending its separate pushed fix and review. This finding does not approve a full build, release artifact, live Forge/DH execution, or measured frame-rate improvement.

The independent reviewer fetched the two changed production files from the exact GitHub candidate and verified the local bytes' Git blob identities before compilation:

| Production file | Git blob |
| --- | --- |
| `CampaignVillageTemplateLoad.java` | `7d30fb218613892d0ab143a26eb114486a7482b9` |
| `CampaignVillageTemplateMetadata.java` | `a78b94858a4fcc570d0cef0270e18e7f089ce25a` |

GitHub compare from the initial candidate confirms that these are the only production changes in this revision. Other changes concern tests, evidence, and documentation.

## Review reasoning

Unknown root metadata now enters a separate resumable token cursor. Nested metadata keys cannot enter the construction-field switch. Each call consumes a single JSON token; containers, property names, strings/numbers, booleans and null are handled explicitly. Root scalar completion and nested container completion return control to the outer loader correctly. The 65,536-token allowance is cumulative across all ignored fields; the 32-level depth and 4,096-character string/name bounds remain finite. The outer loader still caps fields, input size, palette length, template dimensions and block count.

Construction fields retain the original validation: required fields and schema, duplicate root fields, size and coordinate limits, vanilla palette requirement, block-entity exclusion, and the required construction metadata ordering before blocks. The fix does not use a whole-value recursive `skipValue` operation. No newly introduced defect was found in this localized diff.

## Independently executed checks

The targeted runner was executed once with official Minecraft 1.20.1 classes and palette parsing. It first verified all 12 original resource Git blobs, then passed 9,017 assertions. All 8,803 resource block entries retain their coordinates and palette indices, dimensions, entrances, palette states and derived column heights. Large metadata arrays, nested names, cumulative limits and construction refusals are covered.

The independent R0 `ActualVillageTemplateCheck` was also recompiled against the verified fixed production loader and rerun on the same actual `command_l.json` blob. It now completes with 1,336 blocks in 1,406 nonterminal steps; the original candidate failed at `type`. This separate reproduction deliberately retains a constant vanilla palette state to isolate the original metadata failure. The broader targeted runner above separately validates actual palette parsing.

Commands and output: `review/evidence/R1-shipped-template.txt`. The initial failing log remains in `review/evidence/R0-shipped-template.txt`; the historical test was not overwritten. Unchanged city/protocol/renderer suites were not rerun for this localized change.

## Additional campaign inspection

The incremental plot/path algorithms were compared with the existing near planner, including porch exits, route headings, transverse slope, road elevation, protected/owned cells and expected-state writes. The original near plot/path bodies remain unchanged. The new far journal is published only when complete; individual entries remain pending when their chunk is unavailable. The shared writer advances the journal cursor even when a player edit changes the expected state, and rechecks protection before writing, so such edits do not trigger repeated placement. Completed site compaction retains successful path ownership and the existing no-respawn marker. No additional concrete defect was found in this inspected scope.

R2's multi-city durable pond contention still requires its own actual-caller re-review. The old queue/dependency counterexample is retained as evidence of the initial caller pattern, not represented as a test of a future revised caller.
