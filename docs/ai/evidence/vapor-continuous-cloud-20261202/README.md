# Continuous condensation cloud — source and isolated evidence

Selected source baseline: `fix/farmesh-dh-ownership-cloud-20261202@43292f226968c7e1a8085063f03af41c365a267d`.
The 39 original vapor Java/shader files were matched to GitHub Git blobs before editing; the previous workspace was left intact.

The selected default is the **20,000-triangle per-aircraft candidate**, with a separate global ceiling of 240,000 divided by the existing configured aircraft limit (default 12). The old isosurface budget remains 60,000. `mesh-final.json` is the selected geometry report. The 5,000-budget results are retained as a lower-detail comparison, not the selected default.

## Results and what they establish

| File | Result | Scope |
|---|---|---|
| `field-final.json` | 42/42 | Actual Java field, worker and transitions, including connected fuselage coverage, clear-air decay, identity safety and the floating-point grid-dimension counterexample |
| `mesh-final.json` | 112/112 | Complete production mesh/material classes, recorded vertices, real Mesa RGBA rendering/depth, pause/period, small camera rotations and optical-normalized scale checks |
| `glstate-final.json` | 162/162 + native 9/9 | Actual Java state helper with API recorders; its emitted operations replayed on real Mesa indexed state, including stale Minecraft caches; native GL errors zero |
| `animation-final.json` | 73/73 | Original animation precision, particle identity and lifecycle regression retained |
| `uv-final.json` | 7,722 numeric checks, no failures | Original sheet/ribbon UV and motion regression retained; not thousands of independent scenes |
| `syntax-final.json` | 41 files, zero syntax errors | Java parse phase only, not symbol resolution or a Forge build |
| `sky-unchanged.json` | 32 local protected files unchanged | SHA256 equality against the inherited snapshot; publication also restricts paths to the explicit delivery list |
| `verification-index.json` | All selected production-source hashes match | Evidence hashes, selected budget and baseline identity |

All new tests compile actual production algorithms. Minecraft vector/vertex and GL interfaces are replaced only where described by the corresponding fixture. They do not emulate the full game or BSL. The native GL capability scenarios all replay on the reported Mesa context; they are not three separate physical drivers.

`candidate-20000.png` and `baseline-puffs.png` are **isolated algorithm previews without an aircraft/world**, using a simple RGBA shader. They are not screenshots of the user's airplane or actual BSL lighting. Residual sampled edges, cockpit appearance and multi-aircraft hardware costs remain game acceptance items.

## Retained rejected/intermediate evidence

- `rejected-angle-grid.json` / `.png`: the first candidate's 0.25-degree camera step triggered a lattice rearrangement (maximum alpha step 0.2411). The final selected case is 0.02774 under the frozen rotation gate.
- `intermediate-fixed-grid-20k.json`: after removing view-angle-dependent topology, before later field, slab and state fixes. Do not use its lower timing numbers as final performance data.
- `low-detail-5000.json` / `.png`: numerically valid, but the lower-resolution edges were visibly coarser. It was not retained as the production default.
- `rejected-scale-fixture.json`: two checks wrongly required identical visible-vertex counts after changing physical path length. The corrected fixture normalizes opacity inversely to scale; the production algorithm was not changed to satisfy the mistaken count assumption.
- `baseline-puffs.json`: actual old worker/emission/particle geometry from the pinned commit. A fan preview is not an emulation of the BSL shader.

The inherited UV probe also had one infrastructure failure when a JVM shared performance-data lock warning preceded JSON on stdout. The final executions set `JAVA_TOOL_OPTIONS=-XX:+PerfDisableSharedMem` for the isolated processes; no game launch settings or inherited assertions were changed.

## Timing interpretation

The final 20k Java mesh plus checksum consumer measured single-aircraft median/P95 0.569/1.342 ms and four-aircraft 2.302/2.685 ms, after the recorded warmups. These exclude buffering, uploads, GL state queries, GPU and the game. The state transaction uses 61 queries for the tested eight-target indexed case; real driver cost is unmeasured. No FPS improvement or deployment-performance pass is claimed.

The RGBA fixture uses alpha source-over accumulation. Minecraft's actual `ShaderInstance.apply` may replace the alpha blend factors from its shader JSON, even when RGB factors match; framebuffer alpha equivalence and BSL MRT semantics are not established by the fixture.

## Reproduction and source boundaries

See [tool instructions](../../../../tools/ai/vapor_cloud_regression/README.md). The final mesh execution explicitly passed `--budget 20000`. `mesh_probe.executed.py` is the exact script used for that run, with SHA256 `d49d3977495056c3f8e9343d45f1e115a88beea32b3092decbd45fcb54f86842`; the current tool differs only in its default/help text after the selected explicit-budget run. Its test assertions and sampling logic were unchanged.

Full Forge compilation, `reobfJar --offline`, `sealCores`, Minecraft/VS/Oculus/BSL integration, actual cockpit and multi-aircraft CPU/GPU frame times, installation and deployment are **NOT_RUN**. This delivery contains source and evidence, with no new jar and no real-save changes.
