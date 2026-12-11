# Cloud-shadow performance experiments

## Decision

All production candidates were withdrawn. Production remains byte-for-byte at
`013489afba8ce2a3cdba4e2b4b80539472e3eecc` for every file touched by this experiment.
The 3D layout, cache shortcuts and Java binding cleanup are preserved as patches
under `../variants/`; none is enabled in the delivered production source.

This is a performance rejection, not a quality failure. The tested candidates
met the fixed numerical gates, but the complete cache-plus-composite stage did
not show a sufficiently stable improvement. The final controlled drift check
was the last timing run; no favourable subset was selected and no thresholds
were changed.

## What was measured

`shadow_compare.py` compiles the actual repository GLSL and compares three
frozen shader variants in one Mesa EGL process: baseline, cache-only, and the
cache-only changes combined with 3D R16F storage. Each has two real textures;
the compositor consumes the published front while one layer of the back is
written per scheduled frame. Publication occurs only after all eight layers.
Quality checks read the real fields, including partial-generation isolation.

The complete stage measures cache production and actual composite consumption
at 1280 × 720, with 640 × 360 cloud history. The logical scheduling input is
60 FPS / 5 Hz: eight layer frames followed by four idle frames. This describes
the input cadence, not a claim that the software renderer sustains 60 FPS.
The cache remains 64 × 64 × 8, two R16F fields / 128 KiB, and at most 16 density
samples per texel. Neither cache resolution nor update cadence was reduced.

`cache`, `composite`, and `total` are measured separately. CPU wall time includes
Python/driver submission and llvmpipe work. `glFinish` occurs at batch boundaries,
not inside the frame loop. Test-only readbacks are outside the timed frame loop;
no production readback was added. These measurements do not include the cloud
march/resolve passes, the whole Minecraft frame, Forge startup, BSL ownership,
audio, or player-hardware FPS. Java binding cleanup was separately checked as a
call-contract change; its runtime benefit was not measured by this GL harness.

All actual GL runs used `LP_NUM_THREADS=4` and the shared file lock
`/workspace/scratch/723b5641ed0e/weather-perf-gpu.lock`. Other agents did not run
GL or heavy compilation during timed batches. The renderer was llvmpipe
LLVM 19.1.7 / Mesa 25.0.7-2+deb13u1. This prevents our own parallel GL tests from
competing; it does not remove scheduling noise or nonlinear host-time drift.

## Evidence and exact script identity

| Evidence | Role | Script identity |
| --- | --- | --- |
| `quality-3d.json` | Initial controlled-fixture quality, 282 checks | Historical diagnostic; exact script snapshot was not frozen and no harness SHA was recorded |
| `timing-3d.json` | Initial clear/ordinary/storm diagnostics, three orders | Historical diagnostic; three orders are not a fully balanced six-permutation design |
| `real-resources-3d.json` | Real-resource quality at high/slanted/low Sun and high-Sun six-permutation timing | Exact script snapshot: `../variants/shadow_compare_high_sun.py`; SHA matches the report |
| `real-resources-low-sun-3d.json` | Real-resource low-Sun six-permutation timing | `shadow_compare.py`; SHA matches the report; passing real-resource quality is reused only with identical shader/input hashes |
| `real-resources-atlas-abba.json` | Final drift check, baseline versus cache-only atlas | `drift_compare.py` plus its recorded `shadow_compare.py` dependency hash |

All evidence files are in `../evidence/`. The first two diagnostic reports retain
all raw results and the identities of all 15 production shaders. Their exact
old harness was not retroactively reconstructed. The retention decision uses
the later real-resource reports with traceable exact scripts.

The actual weather input is the 32³ RGBA float buffer exported by the production
`WeatherNoise.upload`. It is uploaded as RGBA16F with LINEAR/REPEAT sampling.
The shape is the exact formal 128³ RGBA8 asset, uploaded with its production
LINEAR_MIPMAP_LINEAR/LINEAR filters, REPEAT wrap and a generated mip chain.
The cache shader's shape lookups still specify LOD 0. Resource provenance,
byte counts, hashes and recovery instructions are in `../reference/README.md`.
No constant weather field is substituted in these real-resource reports.

### Quality

The fixed gates were cache maximum difference ≤ `3e-6`, RGBA32 final alpha
maximum difference ≤ `2e-6`, and unchanged cloud RGB. Relative to the frozen
baseline, the controlled suite measured maximum cache error
`2.6226043701171875e-6`, alpha error `1.2516975402832031e-6`, and RGB error zero.
The real-resource quality run passed 18 checks, with maximum cache error
`2.7418136596679688e-6`, alpha error `2.9802322387695312e-7`, and RGB error zero.

The opaque-ray shortcut is bounded approximation, not bitwise equivalence.
Its mathematical bound is recorded in `../cache/README.md`. The original
quality was already acceptable; these experiments sought lower cost while
preserving that quality.

### Complete-stage decision

Real-resource three-variant tests used all six permutations, so every pair
ran A/B and B/A three times, and every variant occupied each order position
twice. The 3D cache stage was slower in all six high-Sun and all six low-Sun
paired batches. Its paired median cache/baseline ratio was `2.362509` at high Sun
and `1.697632` at low Sun. Its complete-stage advantage over cache-only was
inconsistent, including reverse regressions. The added 3D allocation/attachment
complexity was therefore withdrawn.

Cache-only reduced the isolated cache stage in 5/6 high-Sun and 6/6 low-Sun
paired batches, but the complete stage and unchanged-composite control drifted.
One final targeted check addressed that specific measurement risk:

- Two atlas variants, actual source textures, high and low Sun.
- Six rounds per Sun and stage, alternating ABBA and BAAB.
- Fixed 24-frame mini-batches: exactly two complete generations for `total`.
- `total` and unchanged-composite control stages interleaved by round.
- All 96 mini-batches and all 24 paired rounds retained, including outliers.

| Sun | Stage | Faster paired rounds | Paired median candidate/baseline |
| --- | --- | ---: | ---: |
| High | Total | 3/6 | 0.993571 |
| High | Unchanged-composite control | 2/6 | 1.007413 |
| Low | Total | 5/6 | 0.981754 |
| Low | Unchanged-composite control | 0/6 | 1.009776 |

The high-Sun total did not have a stable direction. The apparent changes were
comparable to control variation, with nonlinear drift still visible. Neither a
single favourable median nor isolated cache savings met the fixed complete-stage
gate. Cache-only was withdrawn as well. The unmeasured Java binding cleanup
was also withdrawn instead of being included in a performance change without
separate runtime evidence. This does not prove that every candidate is slower
on every GPU; it means this experiment did not establish the required stable
benefit.

## Reproduction

Use a complete checkout of the frozen baseline for each experimental tree.
Patches are against that baseline, not against one another. Keep the delivered
production tree unchanged. The following variables are example absolute paths;
the input preparation and hashes are documented in `../reference/README.md`.

```sh
weather_tools=/absolute/path/to/current/tools/ai/weather_perf
weather_before=/absolute/path/to/baseline-checkout
weather_atlas=/absolute/path/to/separate-atlas-experiment
weather_3d=/absolute/path/to/separate-3d-experiment
weather_noise=/absolute/path/to/weather-noise32.rgba32f
weather_shape=/absolute/path/to/shape128.rgba8
weather_lock=/absolute/path/to/shared-weather-perf.lock

git -C "$weather_atlas" apply "$weather_tools/variants/final-atlas-candidate.patch"
git -C "$weather_3d" apply "$weather_tools/variants/candidate-3d.patch"
```

`cache-only.patch` changes only `ground_shadow.frag`; use it in a separate
baseline tree when the Java binding variant is not needed. Its resulting
15 shader files are exactly the cache-only identity recorded in the reports.
`bind-dedup.patch` is the independent one-line Java candidate.

The exact historical high-Sun run uses the preserved script:

```sh
LP_NUM_THREADS=4 flock "$weather_lock" python "$weather_tools/variants/shadow_compare_high_sun.py" \
  --baseline "$weather_before/src/main/resources/assets/radaraddon/shaders/cloud" \
  --cache-only "$weather_atlas/src/main/resources/assets/radaraddon/shaders/cloud" \
  --candidate "$weather_3d/src/main/resources/assets/radaraddon/shaders/cloud" \
  --noise-rgba32f "$weather_noise" --shape-rgba8 "$weather_shape" \
  --real-only --timing --frames 48 --report /absolute/path/to/real-high.json
```

The current harness adds an explicit timing-Sun argument. For the low-Sun
experiment use the same three variant/input directories with
`gpu/shadow_compare.py`, `--timing-sun 0.994987 0.1 0`, and a separate output
report. `--quality-report /absolute/path/to/real-high.json` can reuse quality
only if every shader and input hash matches; otherwise run quality again.

The final drift check is:

```sh
LP_NUM_THREADS=4 flock "$weather_lock" python "$weather_tools/gpu/drift_compare.py" \
  --baseline "$weather_before/src/main/resources/assets/radaraddon/shaders/cloud" \
  --candidate "$weather_atlas/src/main/resources/assets/radaraddon/shaders/cloud" \
  --quality-evidence /absolute/path/to/real-high.json \
  --noise-rgba32f "$weather_noise" --shape-rgba8 "$weather_shape" \
  --report /absolute/path/to/atlas-abba.json
```

`drift_compare.py` fixes 24 frames and six rounds. It asserts that both layouts
are atlas and that every shader file except the cache fragment is identical.
It checks each mini-batch's complete publication count and retains each batch's
front indices, measured time, order, paired means and ratio.

## Java experimental checks and rollback

The old 255 owner/scheduler/state/unpack assertions were preserved, with 42
new assertions for the uniform/draw binding split. The 3D experiment passed
297 assertions using actual JDK 17 and the verified official MC Vec3 class.
The actual Cumulus begin/render/updateGroundShadow entry fixture passed 32.
Four complete production owner/guard classes plus the verbatim composite and
far-water repair methods passed 26 draw-boundary checks. GL/program/client/timer
boundaries are explicit recorders, not a full Forge launch.

The first new draw-boundary fixture mistakenly counted the guard's state-restore
bindings as draw bindings. Its failure JSON is retained as
`java-draw-bindings-fixture-counter-error.json`. The fixture was corrected to
capture the binding count at `glDrawArrays`; production was not changed for
that correction. `../variants/draw_bindings_3d.py` is the exact script for the
passing 3D report. The current `../java/draw_bindings.py` resolves the recorder
from the supplied experimental tree, so an external `--root` is supported.
The exact historical Java wrapper must live inside the patched experimental
tree when replayed, because that version resolved the recorder relative to its
own location. The current wrapper avoids that path restriction. Its post-rollback
path adjustment was syntax-checked; no new Java run is attributed to it.

For an atlas binding experiment, apply both `final-atlas-candidate.patch` and
`final-atlas-fixtures.patch` to a separate baseline tree. For 3D, apply
`candidate-3d.patch` and `3d-fixtures.patch`. The fixture patches are layout and
call-contract adapters for those experiments; they are not installed in the
delivered production source. Run the owner fixture from that experimental tree
and supply it as `--root` to the new draw check:

```sh
git -C "$weather_atlas" apply "$weather_tools/variants/final-atlas-fixtures.patch"
weather_jdk=/absolute/path/to/jdk-17.0.21.1+2
weather_classpath=/absolute/path/to/verified-classpath.txt

python "$weather_atlas/tools/ai/weather_immersion/lighting/run_cloud_ground_java.py" \
  --root "$weather_atlas" --jdk "$weather_jdk" --classpath-file "$weather_classpath" \
  --report /absolute/path/to/experimental-owner.json
python "$weather_tools/java/draw_bindings.py" \
  --root "$weather_atlas" --jdk "$weather_jdk" --classpath-file "$weather_classpath" \
  --report /absolute/path/to/experimental-draw-bindings.json
```

Do not run the new draw-binding check against unchanged production as if it were
a production regression gate: it intentionally expects the rejected binding
candidate and matching fixture patch. It reports that setup requirement before
compiling if the fixture patch is absent.

`../evidence/rollback-identity.json` records SHA256 and Git blob identities for
the three restored production files and three restored existing fixtures.
`../evidence/variant-identities.json` verifies applying each saved production
and matching fixture patch in disposable trees reproduces the measured shader
hashes, and checks the preserved real-resource/ABBA/Java script identities.
After rollback no additional Java, GL, or full-project compile was run: the
production and original fixtures are the already-validated baseline bytes.
Old lighting quality/timing records were not edited or reinterpreted. No rainy
weather/audio regression suite or known-blocked Forge build was repeated.
