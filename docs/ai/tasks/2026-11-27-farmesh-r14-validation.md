# R14.2 — validation and lifecycle follow-up
Base 65bc7a52d242ae64f5cf97e9d216195c5f401b9a. Branch fix/farmesh-r10-stalls.

## Changes
- 0fbaaec: close barrier for truth disk. Reject new cache loads/updates after closing begins; final snapshot is taken on the existing disk worker behind previously queued reads, evictions and writes. Repeated close is ignored. Existing five-second waiting bound retained; timeout is not a guarantee that disk persistence completed.
- add3bb1 / 25c1072: isolate bounded insertion-order sent history in DhGroundSentHistory; server-thread borrowed snapshot, cache invalidated on sent(), same eviction order, no change to scan count/cursors.
- b98df49: SentHistoryCheck compares 84,000 mutations and resulting snapshots against LinkedHashSet reference, including duplicate keys, min/max long and limits 1–4096. Actual local javac --release 17 and run PASS. Exact blobs verified: 5bb1e1096e67d95d790dfdaa7e5c414d501f7e55 and 7789f5ee9c5da616f4e1ab1d686d01cedb66da79.
- 4e4dc49 / c07084c: allocation sampler avoids duplicate start and early sampling from spurious wakeups, reports max wall-clock capture cost. Actual local Java smoke tests enabled and disabled PASS, exact blobs 1b2a0b694a7fb861616ed3f3c7ac15d5c2b12f82 and df40aeece7c9f0916ef0134a11cee5ebe4b3bca8. Three windows observed synthetic allocator 30.24/30.29/30.98 MB/s; four captures, max 21.30486ms including startup/report formatting, not measured render-thread stall. Real game overhead still needs A/B.
- 6662628: TruthDiskRecoveryCheck added: 260 regions (eviction), overwrite, negative coordinates, close, reopen and stale stamp. Test committed but not run this round.
- 15/15 structural checks passed on final files.

## Boundaries
Exact client runAllTasks and swap-only hooks remain open; existing mixin probes time flipFrame and pollEvents, not swap alone. No speculative mixin injection. No full Forge compile or GL/pixel test; no measured in-game gain. No changes to physical rules, chunk loading, LOD geometry, or upload scheduler. Next priority: execute disk test against exact game-independent source/dependencies, verify mixin targets in actual Forge workspace, and run matched game traces. DH lock owner, GC allocation attribution in actual game, seated player visibility and frame-tail root cause still unconfirmed.
