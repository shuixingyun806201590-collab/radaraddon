# AR-U3 evidence and reproduction

The fixed production baseline is
`integrate-20261014@14b1107c2d7bab465b9202f602215f97015b8dd8`.
The remote source commit, tree and independent raw-blob comparison are recorded
in the final delivery evidence. The working directory used here was a thin,
verified source cache, not a full Forge checkout.

## Scope

Each `regression/*_probe.json` records the exact executed command, exit code,
timestamp, probe hash, output hash and a link to its complete text output.
`test-results.json` collects their results and explicitly lists unexecuted gates.
No assertion count is a claim about gameplay quality, frame rate, hit probability
or a complete Forge/Netty/VS ABI check.

Tests compile actual production classes or extract named actual production
methods. External Minecraft/Forge/VS boundaries are fixtures where stated in
each probe. Pure kernel calculations are not mirrored in a replacement test
implementation. Parser checks cover the locally available source subset only.

## Run from a complete checkout

Java must provide `java -m jdk.compiler/com.sun.tools.javac.Main`. The probes use
`-source 17 -target 17`; class major version 61 does not prove Java 17 standard
library or full mod dependency compatibility.

```sh
python tools/ai/airborne_reliability_regression/kernel_probe.py
python tools/ai/airborne_reliability_regression/unified_kernel_probe.py --baseline-ref 14b1107c2d7bab465b9202f602215f97015b8dd8
python tools/ai/airborne_reliability_regression/source_pipeline_probe.py
python tools/ai/airborne_reliability_regression/track_probe.py
python tools/ai/airborne_reliability_regression/observation_probe.py
python tools/ai/airborne_reliability_regression/maneuver_probe.py --baseline-track-file tools/ai/airborne_reliability_regression/fixtures/pre-association/AirborneTrackFile.java
python tools/ai/airborne_reliability_regression/server_glue_probe.py
python tools/ai/airborne_reliability_regression/receiver_adapter_probe.py
python tools/ai/airborne_reliability_regression/guidance_probe.py
python tools/ai/airborne_reliability_regression/wingman_probe.py
python tools/ai/airborne_reliability_regression/wire_probe.py
python tools/ai/airborne_reliability_regression/packet_probe.py
python tools/ai/airborne_reliability_regression/ui_probe.py
python tools/ai/airborne_reliability_regression/contact_adapter_probe.py
```

The executed unified-kernel log uses local source-cache commit
`135caab6cca02e9718934a87e6c5e90535aebc57`. This is not an upstream commit and is not
pushed. Its old `RadarKernelWork.java` is byte-for-byte the upstream baseline:
Git blob `a9c003d6b27b26032875b687d7b9a53ca29a57ce`, SHA-256
`26c4f235ae646d4b2875d6c6d82b996d723de0fa0573ce8d81079de508081f8b`.
Use the public baseline commit in the command above when reproducing it.

## Negative controls and limitations

- The old Work source is actual baseline production code. It matches all 144
  legacy scenarios, including 72 actual in-beam interference cases, while
  reproducing the six intended missing unified behaviors.
- The old association file is the exact pre-fix AR-U3 production working file,
  independently hashed before the change; its provenance is in the fixture
  README. A separate low-process-noise ablation is deliberately modified and
  labelled accordingly.
- The track probe's older four-failure control is an explicitly labelled fixture,
  not historical production source.
- A `NOT_RUN` line describes that particular probe's scope. For example the
  wire-only probe does not run whole packets; the separate packet probe does
  compile and exercise their production codecs against a byte-buffer fixture.
  Neither one constitutes live Forge networking.
- Full Forge compilation, reobf, seal, GPU rendering, live flight, native missile
  spawn/collision/fuze behavior, dedicated-server/multiplayer performance, JAR
  deployment and final height/AAM envelope calibration remain `NOT_RUN`.
- The older altitude experiment supplies limited sampled offline contacts with
  ideal per-tick target data. Its omissions and the provisional radar height
  curve are described in `altitude_evidence.json` and the implementation report.
