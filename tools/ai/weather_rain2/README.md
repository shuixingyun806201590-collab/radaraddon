# WX-RAIN-2 verification

Task: [rain, thunder and storm frequency](../../../docs/ai/tasks/2026-12-11-weather-rain-thunder.md).

This is a source change for Minecraft 1.20.1. It increases visible rain, restricts owned thunder to a listener beneath a connected storm with actual cloud shape overhead, and reduces the shared storm-field occurrence. The independent regional-weather protocol changes from 2 to 3 because old and new clients must not disagree with the server's deterministic storm rules. Packet fields/order, the main channel and DH channel do not change.

## Suites and evidence

- [Rain](rain/README.md): actual production vertex/fragment shaders with the production blend mode, equal input scenes, and the exact old shader counterexample. Snow, impacts, roofs and bounded layout are retained. The comparison PNG is a synthetic shader fixture, not a Minecraft/BSL screenshot.
- [Thunder](thunder/README.md): actual production scheduler and eligibility helper, the retained old assertions, old-source behavior counterexamples, real Minecraft sound APIs and the official Forge 1.20.1 PlaySoundEvent/SoundEvent sources. The device, worlds and selected outside services are explicit boundaries.
- [Actual cloud footprint](footprint/README.md): real bundled shape bytes and actual production GLSL against bounded CPU density intervals, lifecycle and cost. Precision margins may conservatively mute very thin edges; no GPU readback or chunk access is added.
- [Shared field](../../../docs/ai/evidence/weather-rain-thunder-20261211/frequency-current.json): 131,072 actual production samples over a full storm repeat and eight weather-evolution times. Thunder-eligible sample count goes from 13,373 to 4,656 (34.816%); full-strength storms remain. This is sampled occupancy, not a stochastic per-spawn probability or measured play-session interval.
- [Old field counterexample](../../../docs/ai/evidence/weather-rain-thunder-20261211/frequency-old-counterexample.json): the exact old field compiles and fails the new reduction requirement.
- [CPU/GPU field agreement](../../../docs/ai/evidence/weather-rain-thunder-20261211/cpu-gpu-field.json): 882 samples including negative/extreme coordinates and old world ages; maximum error 4.94e-6, tolerance 5e-5.
- [Combined client compile](../../../docs/ai/evidence/weather-rain-thunder-20261211/combined-client/results.json): all 36 cooperating production classes against real MC1.20.1/LWJGL and Java 17, with official Forge sound events and explicitly listed unchanged service boundaries.
- [Full build attempt](../../../docs/ai/evidence/weather-rain-thunder-20261211/full-build-attempt.txt): Gradle 8.1.1 `reobfJar --offline` fails in configuration because the ForgeGradle plugin is absent from the offline cache. Neither reobfuscation nor sealing completes; no release JAR or deployment is claimed.

## Independent review

The independent reviewer reran the production behavior suites and exact-old-source counterexamples, checked published source identity and retained assertions, and added bounded thunder/cloud edge scenarios. See [the independent source-merge review](review/FINAL.md). This review does not convert the recorded release-build or live-game limitations into passes.

## Reproduction

The commands below take locally supplied JDK17 and Minecraft1.20.1/LWJGL classpath locations. Existing weather tool setup supplies the software GL harness and authored shape resource. Run from the repository root.

```bash
python3 tools/ai/weather_rain2/run_frequency.py --baseline <frozen-source-root> --jdk <jdk17-bin> --output build/weather-rain2/frequency
python3 tools/ai/farmesh_cloud_regression/weather_field_probe.py
python3 tools/ai/weather_rain2/compile_client.py --root . --javac <jdk17-bin>/javac --classpath <classpath.txt> --output build/weather-rain2/combined-client
```

Component READMEs contain the actual shader/sound/cloud commands and all fixture limitations. Compilation and synthetic behavior checks do not establish live Forge event dispatch, actual audio-device behavior, BSL compatibility or user-GPU frame time. More visible rain entails more fragment work even though the original instance/CPU budgets remain unchanged.
