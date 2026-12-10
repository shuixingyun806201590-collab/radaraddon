# R1d focused independent recheck for E/F

Reviewer: `/root/v2_independent_review/r1d_review`, 2026-12-10. Read-only repository review; no production, project test, formal review or remote edits. Formal remote identity and integration decision belong to the main reviewer.

## Conclusion

No new blocker found in the R1d delta. The capacity-rejection repair is consistent with the source-authority and committed-replacement invariants. This child independently ran the exact new `AuthorityPressureRegression` against the main reviewer's frozen D production classes: compilation succeeded; both `server` and `dh` cases failed after actual stationary tick/upload progression, at the stale-fine masking assertion. Current E/F's four-case positive output was run by the main reviewer, not rerun by this child; I read and cross-checked that log against the test and implementation.

## Independent runs and identity

- `old-D-compile.log`: exit 0. Current test blob `f7722bc9af3a66a8f2c9941f5a4b499d5236572c` is compiled unchanged, with frozen D `recheck-r1/classes` and official JOML.
- `old-D-server.log`: Java exit 1 after eight seconds of automatic tick/upload. Initial and post-rejection actual CPU accounting both 67,100,968 B; server19 fine remains, server20 coarse commits, owners=12, fine proof cannot replace parent, DIRTY=false, WAITING=false.
- `old-D-dh.log`: same compiled test, Java exit 1; DH9000 fine remains over server20 parent with the same invalid ownership result. Failure is behavioral, not version/API/compiler rejection.
- Exact compile/run argv: `commands.json`. Frozen-class/test hashes: `input-identity.json`. Twelve current source/test manifest entries match SHA256, Git blob and bytes; seven saved D sources match their D identity. See `current-manifest-check.json` and `old-D-source-check.json`.

## Budget and fixture scrutiny

`DhGroundObjectChunk.estimatedBytes()` calculates 148,648 B for the 8,192-span sample, 5,800 B for the 256-span legacy flat sample, and 292,992 B for the 512-span/512-material filler. The original 451-sample case therefore totals 67,046,048 B; replacing old flat with the dense update exceeds 67,108,864 B. The new 229-filler case totals 67,100,968 B; dropping exactly old flat leaves 67,095,168 B. These are production accounting sums, not injected counters. Every 512-byte Java-character-sized material contribution is actually referenced by a span; the string itself is a legal 256-byte descriptor. The descriptors are explicit data/model fixtures, not measured game terrain or real registered block models.

The original 451-sample archived source files all match their recorded seven SHA256s, and the archived code predates R1d but already includes R1b/c. It must not be described as D. The new old-D pair above is the independent actual-D counterexample. See `original-pressure-source-check.json` and `budget-calculation.json`.

## Why the repair closes the path

- `Client.store` changes only the no-victim branch, and only when coarse accepted the newer input and the fine cache actually contains an old sample. That sample and its AUTHORITATIVE membership are removed; the exact `replacedBytes` is subtracted once. A failed coarse admission does not discard the last accepted fine CPU truth.
- `changed(group)` keeps a group that still has GPU LIVE, increments its version, removes obsolete waiting state and puts it on DIRTY. Completed/ready/staging work for the old version is rejected by the existing `current(...)` checks, so old CPU data cannot be rebuilt after this change.
- The published old fine VBO is not deleted in `store`. A new empty or partial fine candidate still traverses `makeRoom` / `canRetire`, and every omitted old member requires `committedReplacement` with immutable GPU proof and an in-range coarse LIVE.
- In the no-parent upload-failure scenarios, coarse never publishes replacement proof and is quarantined. Fine retries therefore cannot retire the old VBO. The test actually injects failure in the counted production VertexBuffer upload path and pumps 120 ticks afterward.
- Once the actual server20 coarse page commits, `parentCommitted → wakeWaiting` wakes both CPU members and LIVE-only groups. The positive test uses normal tick and four shared upload slots, without another packet, and ends with owners=8 for server19→20 and DH9000→server20. The no-new-packet completion assertion remains identical on D.
- R1b's unconditional resident authority guard and R1c's shared wake helper are consistent with this new path; source/revision proof rules, budgets, generation cleanup and format semantics remain unchanged.

Main review current log: `../recheck-F-lifecycle/authority-pressure.log`, 46 assertions over four source/upload cases. It reports 67,100,968→67,095,168 B, safe coarse completion for both sources, and old-fine retention under both upload failures. Reference hash is in `main-current-output-reference.json`.

The initial and pre-parent candidates are deliberately driven through actual build/upload functions using reflection to set ready jobs; budget admission, cache contents, geometry, final transaction, proof and coverage are production code. The automatic completion uses the actual worker scheduling path. GL, models, Minecraft world/network remain the existing explicit fixture boundary; this is not Forge/BSL/DH gameplay or performance verification.

## Existing build-failure boundary

The unchanged `takeCompleted` failure branch intentionally retains the last complete fine LIVE and stops immediate retry on an over-budget or failed mesh. It can therefore display an old complete fine version while a newer coarse parent exists, until a later content change or reset triggers a successful rebuild. I did not expand this focused review into a new stress run of that historical policy and do not label a hypothesis as another blocker.

This is distinguishable from R1d's ordinary admission dead-end: after a genuine new fine build failure, the new CPU/source identity is already retained, group version invalidated obsolete worker/ready inputs, and the failure is explicitly recorded. It is not accepting an older-source candidate as a new successful publication, and new DH reimports remain rejected by the newer authoritative CPU/commit gates. R1d previously kept the old CPU snapshot as normal current state despite successful newer coarse admission, with no dirty/waiting path to finish the handoff. The current patch closes the latter; it must not be described as automatically falling back to the latest parent after every possible fine mesh failure.
