# Actual pre-fix association negative control

`AirborneTrackFile.java` is the exact AR-U3 working production file captured before
the association prediction correction. It is not a reconstruction or a version
with an injected defect. It had not yet been published as a Git commit.

The independent UI reviewer recorded the same bytes before the kernel reviewer
changed the file. SHA-256:

`659b06c087e468717de802a5efe00b9deb503b45d4bbd946aa6d32219c79f764`

From the repository root, run:

```sh
python tools/ai/airborne_reliability_regression/maneuver_probe.py --baseline-track-file tools/ai/airborne_reliability_regression/fixtures/pre-association/AirborneTrackFile.java
```

The probe compiles the actual current Kernel, Span and track classes, then this
old TrackFile in an isolated output directory. The old-source control must
reproduce loss of reliable association; its checks passing mean that the
expected old defect was observed. A separate, explicitly modified low-process-
noise ablation is labelled as such and is not presented as historical source.

The fixed 10 km geometry and ideal standard target isolate measurement
association. These checks do not constitute a Forge/VS flight test or validate
90 m/s² as real aircraft performance.
