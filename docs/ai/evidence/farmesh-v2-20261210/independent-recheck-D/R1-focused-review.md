# R1 focused independent re-review — C/D candidate

Reviewer: `/root/v2_independent_review/r1_recheck`. Read-only review; no production, repository tests, task §8, push, or merge changes.

Scope: the 7 R1 production files and 3 R1 test/runner files in the shared frozen candidate. Exact remote C/D/target identity is handled by the lead reviewer. Locally, every file matched the R1 SHA-256/byte manifest (7 production + 3 tools). Six pre-R1 sources fetched at immutable B `f879b986dbb5692579b98d8c7d3ade99c6c452b7` also matched the lead review's archived B Git blob identities. The old B behavioral test was not rerun in this focused review because the lead reviewer already retains the original B failure and requested no duplicate baseline work.

## Conclusion

**R1 remains blocked by the range-dependent authority bypass.** The waiting-set defect is an additional local progress defect to fix in the same round. Both are executable behavior failures against the current production implementation; neither is a compiler failure. The lead reviewer independently freshly compiled the R1 production sources and reproduced the range failure.

## Independent runs

Command:

```text
python tools/ai/farmesh_v2_render/run_lifecycle_checks.py --output /workspace/scratch/9486b68cb995/farmesh-v2-independent/recheck-r1
```

Working directory: `/workspace/scratch/9486b68cb995/radaraddon-farmesh-v2`.

- `compile.log`: compiler exit 0.
- `lifecycle.log`: original LifecycleV2Checks PASS 26.
- `retirement.log`: RetirementV2Checks PASS 1047. This count includes fixture/acceptance assertions and repeated 192-chunk coverage checks, not 1047 independent scenarios.
- `range-compile.log`: compiler exit 0; `range-authority.log`: process exit 1 at the behavioral assertion.
- `waiting-compile.log`: compiler exit 0; `waiting-wake.log`: process exit 1 at the behavioral assertion.

The two new probes compile against the independently rebuilt candidate classes and exercise the production accept/build/upload/tick/coverage methods. They use the existing lifecycle fixtures for Minecraft, network/material boundaries and counted/fault-injected GL. CPU eviction is injected via the same state boundary used by the author's R1 tests. These are controlled lifecycle checks, not a real Forge client, GPU performance or BSL result.

Re-run either probe using:

```text
java -ea -cp /workspace/scratch/9486b68cb995/farmesh-v2-independent/recheck-r1/classes:/workspace/scratch/9486b68cb995/continent-real-runtime/bundled/META-INF/libraries/org/joml/joml/1.10.5/joml-1.10.5.jar com.yourname.radaraddon.dhground.client.RangeAuthorityCheck
java -ea -cp /workspace/scratch/9486b68cb995/farmesh-v2-independent/recheck-r1/classes:/workspace/scratch/9486b68cb995/continent-real-runtime/bundled/META-INF/libraries/org/joml/joml/1.10.5/joml-1.10.5.jar com.yourname.radaraddon.dhground.client.WaitingWakeCheck
```

## Finding 1 — high / blocks R1 completion

Location: `DhGroundObjectCoarse.java:60–65`, especially the range condition at line 63; admission is called from `DhGroundObjectClient.java:502–506`. Later coverage is prepared independently at Client lines 549–558 and Coarse lines 363–367.

Scenario:

1. A server revision 20 fine page and its server revision 20 coarse parent have committed.
2. Fine geometry can legitimately retire because that parent is committed. CPU pressure subsequently evicts both fine and coarse sample records while the coarse GPU LIVE remains retained.
3. The camera is at x = -2049 relative to a page whose left edge is x = 0, with the default radius 2048. The parent is outside the current draw radius by one block but remains within coarse residency tolerance; a new fine chunk is also within the receive/residency tolerance.
4. A DH revision 9000 snapshot is accepted after CPU eviction. `allowsFine` skips its authority check solely because the retained parent is currently outside the draw radius. The new DH fine page actually uploads.
5. Move the camera two blocks to x = -2047. Both pages now appear in the coverage atlas. Fine ownership masks the server coarse page even though the fine proof cannot replace the server proof.

Observed output:

```text
just outside draw radius: fine DH9000 admitted=true, server20 parent retained=true
camera moves 2 blocks inside: owners=12, fineCount=1, fine supersedes retained server parent=false
AssertionError: range-gated admission lets DH fine mask stronger retained server LIVE after camera movement
```

This is not a speculative future race: both admissions and the subsequent visibility change execute in the probe. It defeats the new-member authority protection added for R1.

Minimum repair: a new fine member must compare against every still-retained matching coarse LIVE identity, independently of the current draw radius. Keep the range requirement in `committedReplacement`, because retiring visible fine still needs a presently applicable draw replacement. Add the radius-boundary probe to the regression set; recheck both source authority and same-source revision rollback cases.

## Finding 2 — medium / waiting progress defect

Locations: `DhGroundObjectClient.java:204–205`, `297–298`, `492–493`, contrasted with the new correct LIVE-only condition in `parentCommitted` at `519–521`.

R1 correctly puts a group with all CPU members evicted but old fine LIVE retained into WAITING_ROOM. However, the old wake paths for camera-group change, external coverage change, and another committed fine group's released capacity still add only groups satisfying `hasMembers` to DIRTY, then clear the entire WAITING_ROOM.

An unrelated external coverage change therefore loses a LIVE-only blocked group before the parent commits. The later `parentCommitted` callback cannot find or wake it. The fine GPU page remains retained indefinitely until some separate relevant event recreates work; this breaks the promised stationary/no-new-packet completion and can retain avoidable capacity pressure.

Observed output:

```text
all CPU members evicted: WAITING=true, DIRTY=false
unrelated external coverage change: WAITING=false, DIRTY=false
actual parent commit: WAITING=false, DIRTY=false, fine still retained=true
AssertionError: external coverage wake discarded LIVE-only blocked group before real parent commit
```

Minimum repair: use one wake helper with `hasMembers(key) || LIVE.containsKey(key)` in all four paths, or retain skipped LIVE-only waiting entries rather than clearing them. Cover all three pre-existing wake triggers, not only the parent-commit callback.

## Other R1 review observations

- Proof metadata is taken from the worker's actual immutable source snapshots, with copied key/revision/source arrays. Proof absence authorizes no retirement; server source wins over unrelated DH revision clocks; same-source replacement requires nondecreasing revision.
- Fine capacity victims, omitted members, retained member rollback and new-member admission pass through the same `canRetire` gate. The final upload-slot check correctly revalidates the current parent; the existing multi-part parent-withdrawal test passes.
- Coarse replacement checks retained membership and proof identities before replacing its own LIVE page.
- Source attribution is captured on the client thread before submitting work. Reset clears LIVE, waiting/source state and parents; generation fences reject old worker completion. The original world/connection/subscription regression checks pass.
- R1 keeps the existing finite cache/group limits, one worker per layer, bounded worker queue and shared upload scheduling. The byte-pressure test is accounting injection, not physical allocation measurement.
- Parent commit wakes LIVE-only groups correctly when they remain in WAITING_ROOM; Finding 2 concerns other paths deleting those entries first.
- These points do not override the two reproduced defects and do not imply full client integration, visual quality or performance acceptance.

