# R4 production source review

Reviewer: root, not the two-file production author (`r4_alloc_audit`).
Baseline: `e52c57610489900b770c9147ffafee49d3c2769d`.
Reviewed file hashes: `production-freeze.json` in this directory.

## Scope and ownership checks

- Reviewed the actual diff and `pixels()`/`depthKnown()` bodies, not only the implementer's summary. The production delta is exactly two Java files. No shader, HUD, heap/GC setting, network schema, saved state, queue, LOD coverage or upload operation changes.
- `DhGroundColours.SIDE` is 32 in this baseline. The new top-level class sizes all four arrays from that same constant. ThreadLocal initialization is lazy and only primitive arrays are retained.
- The first nested loop writes every depth element; the following loop writes every bedDepth and isWater element before use. Each neighbour search resets `n`, writes `near[0..n)`, sorts that range, and reads only within it. No previous-job tail is read.
- The original int[2048] output is still allocated by each pixels call. It is not stored in scratch or published before completion. Worker-to-render queue ownership remains unchanged.
- The four-argument helper delegates to the original numerical algorithm with a fresh array sized by its own side; only the private production overload receives the fixed scratch. Depth counters, iteration order, median/fallback, signs and arithmetic are unchanged.
- The reviewed initial-colour and recolour callers use the same 1–3 thread pool. That bounds the present production worker payload at 76,800 B, not every possible caller in the JVM. Thread-local scratch does not retain a world when the pool survives world reset. A future same-thread recursive pixels caller would require a new ownership review.
- TK-023 invariants remain satisfied by the source delta: task-owned texture data, common water classification, sea-bed geometry/colour height agreement, and existing LOD/coverage transitions are unchanged.

## Test review before final execution

The independent probe compiles entire production colour/math/palette/tile classes and actual dependencies. Boundary stubs provide deterministic biome/config inputs and fail if GPU calls execute; they do not replace the colour or depth algorithm. Functional comparison includes all output ints and depth raw bits, repeated different tiles, delayed consumers, worker isolation and recovery after partial failures. The allocation measurement encloses complete pixels calls with escaping outputs, excludes fixture construction/report formatting and is paired with an old-code budget failure. Final counts, hashes and command output are recorded separately after the probe freezes.

## Conclusion and limits

No blocking source issue was found in this narrow reuse change. This review does not identify the cause of the original 55.6/52.4 ms allocation stalls or the 177 ms frame. Real-game calls/second, allocation share, heap retainers, visual output and frame-time effects are not inferred from array sizes. Full Forge/reobfuscation/sealing/deployment and real-game acceptance remain separate, unexecuted checks in this environment. Formal remote snapshot and merge-tree verification follow the frozen runnable evidence.
