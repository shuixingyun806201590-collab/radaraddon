# Airborne HUD offline validation checkpoint

Status: offline validation complete; merged through PR #23 as `9941bfdbefcbbbe569804aea465a1c2180ef055c`. No full Forge build or game deployment in this session. The user's clarified priority is ordinary gameplay latency with specialized HUDs disabled; this checkpoint does not establish a performance improvement on that path.

## Inputs

- Repository: `shuixingyun806201590-collab/radaraddon`
- Baseline: `integrate-20261014@e8bb60ac0e7cd770bd9ce2492b473f6e6201b8c1`
- Modified tree: `/workspace/scratch/76929706c1a5/radaraddon-airborne-hud`
- Unmodified baseline: `/workspace/scratch/76929706c1a5/radaraddon-airborne-hud-baseline`
- Probe: `tools/ai/airborne_reliability_regression/hud_render_probe.py`

The probe compiles production HMD/scope render and click methods, actual contact classification and display helpers, actual layout/value classes and the complete localization helper. The same Java harness is compiled separately against both trees. Real method bodies are preserved except for explicit entry counters, recording layer wrappers and replacement of clock calls with a fixed boundary. Source and extracted method SHA-256 hashes are in the decompressed `hud-render-results.json.gz`.

| Tested source | SHA-256 |
|---|---|
| AirborneHmdHud.java | `f18823ca507ea91a4ea8e95fc7ddabe415c65ae131b78b42104a26b90211b474` |
| HudRadarScope.java | `6986af5e2aeabdbc02627e2a99939acfc302d1055bf478e2e5ade5082ef59abb` |
| AirborneHudText.java | `b6ef6dc30a3f5c05f88e989ba3126a4504e3b0f16989a0a8d6743dc50159a94e` |
| hud_render_probe.py | `b6bf9e7216ff2ab28e9cd9d5535cccef3f4b7fe2e7de1b69bc549863a250834c` |

## Results

Both builds executed the same **179 Java scenarios**. The modified build passed **554/554 contract assertions** and **112/112 before/after compatibility assertions**. Six specifically required old-code negative controls were reproduced: duplicated current-target readouts, missing selected candidate in REJ1, missing selected offscreen caret in REJ2, missing missile warning in REJ2, unused closing-speed work in an unfiltered B scope, and a null-scan failure. The baseline fails 229 assertions of the new contract; that includes intentional new presentation requirements, so 229 is not a count of independent defects.

Existing tests were not modified or weakened. The modified tree also passed **1170 contact display assertions**, **268 contact adapter/window assertions**, and a **15-file Java syntax parse**. Their pinned-baseline runs had passed the same checks. Logs and unchanged probe hashes are included.

The runtime checks cover the three REJ levels, current/primary selection, selected-ID fallback, Alt/editor details, default R/VC deduplication, source-derived capture/degradation labels, RWR threat preservation and empty-ring omission, B/C/V filtering and numeric work, legacy scope entry compatibility, Alt hit coordinates and actual click dispatch, null-scan handling, English/Chinese localization including combined and future labels, and changed text placement at 120×100 scope size. The final added layout case checks that a near primary target's state and range-reference labels occupy separate rows inside the plot.

## Logical work observed

These are method or drawing-boundary counts in one synthetic render, not frame timings or GPU draw counts.

| Scenario and measured operation | Baseline | Modified |
|---|---:|---:|
| One selected/primary target, default HMD: closing-speed calls | 4 | 0 |
| Same render: text boundary calls | 28 | 15 |
| Same render: ownship lookup calls | 6 | 3 |
| Same render: pylon index lookups | 2 | 0 |
| One target, Alt HMD: closing-speed calls | 4 | 1 |
| Same Alt render: pylon index lookups | 2 | 1 |
| 32 requested targets, default HMD: closing-speed calls | 66 | 0 |
| Same 32-target render: heading resolutions | 32 | 1 |
| Same 32-target render: text boundary calls | 152 | 15 |
| Unfiltered B scope, 128 contacts: closing-speed calls | 129 | 0 |
| Unfiltered V scope, 128 contacts: closing-speed calls | 129 | 128 |

The V-scope case deliberately retains the velocity work needed to position contacts. Target symbols and target hit coordinates remained equal between builds in the mode/filter comparisons. Actual mode, range, scan and lock click dispatch was compared using the production click method, with packet delivery recorded at its boundary.

## Exact commands

Run from `/workspace/scratch/76929706c1a5/radaraddon-airborne-hud`:

```bash
python tools/ai/airborne_reliability_regression/hud_render_probe.py --root /workspace/scratch/76929706c1a5/radaraddon-airborne-hud --baseline /workspace/scratch/76929706c1a5/radaraddon-airborne-hud-baseline --report /workspace/scratch/76929706c1a5/airborne-hud-offline-review/hud-render-results.json > /workspace/scratch/76929706c1a5/airborne-hud-offline-review/hud-render.log 2>&1
python tools/ai/airborne_reliability_regression/ui_probe.py --root /workspace/scratch/76929706c1a5/radaraddon-airborne-hud > /workspace/scratch/76929706c1a5/airborne-hud-offline-review/ui-probe.log 2>&1
python tools/ai/airborne_reliability_regression/contact_adapter_probe.py --root /workspace/scratch/76929706c1a5/radaraddon-airborne-hud > /workspace/scratch/76929706c1a5/airborne-hud-offline-review/contact-adapter-probe.log 2>&1
```

All three final commands exited with code 0. The compiler is the Java `jdk.compiler` module invoked by the existing `track_probe.compile_probe` helper; no full Forge distribution is required by these isolated checks.

## Files

- `hud-render-results.json.gz`: lossless gzip of the complete new/baseline recorded scenarios, logical work, commands, hashes, checks and limitations.
- `hud-render.log`: final contract/comparison summary and required negative-control results.
- `ui-probe.log`, `contact-adapter-probe.log`: current-tree original-probe output.
- `baseline-ui-probe.log`, `baseline-contact-adapter-probe.log`: earlier pinned-baseline original-probe output.
- `validation-summary.json`: compact machine-readable result and artifact hashes.

## Limits and pending verification

This is offline execution with explicit fixtures for Minecraft/font/world/VS services, drawing, packets and unrelated HUD components. The fixed time is 1760000000000 milliseconds, the game tick is 1000, projection is synthetic, and font metrics are 6 pixels for ASCII and 9 for other code points. Pose transforms are no-ops and the tested layout scale is 1.0. HmdSymbology and ScopeMarks painters are recorded at their public boundary; their internal tessellation is not measured. The result is not a real Minecraft screenshot or a whole-client build.

Full Forge compilation, game startup, actual fonts/projection/scaling, GPU/CPU frame time, FPS, frame pacing and ordinary gameplay with these HUDs disabled remain unverified here. The probe does not measure cue-update, ownship tape, store, warmup, EO paint or other substituted services. Legacy Alt controls can extend past the edge of a 120-pixel scope; this existing layout issue was intentionally left outside the frozen changes, and only the changed status/reference text is claimed to fit the tested rectangles.

No further optional HUD expansion is required for this checkpoint. Further performance investigation should follow the user's clarified normal-gameplay path.

## Publication

Source commit `a539e5159e1d098085e6d5e1e81fa31cbfc3af17`; [PR #23](https://github.com/shuixingyun806201590-collab/radaraddon/pull/23); merged commit `9941bfdbefcbbbe569804aea465a1c2180ef055c`. The complete source-checkpoint and merged Git trees are both `0d2ab54dded361807296d3808d204e6712778131`. Fourteen text files were read back byte-for-byte; the archive Git blob equals the local binary hash. There were no GitHub CI runs/statuses for the PR. Documentation records the user’s clarified priority and makes no normal-gameplay performance claim.
