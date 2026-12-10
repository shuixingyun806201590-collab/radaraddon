# Cloud ground lighting — 2026-12-10

This change adds spatial ground illumination beneath the existing independent
volume clouds. It reuses the production cloud density and Sun direction, with a
bounded, world-aligned light cache. It does not change the authored cloud shape,
horizontal scale, cloud march, history filtering or silhouette rescue settings.

Frozen comparison source: commit
`8644982798f18b74bed14a4f5e202c7a0d0b6e86`, tree
`bf65db71a433dd07ef69d19f3dd523e0039daf6f`. The original compositor, state guard
and stage entry were executed as negative controls; their failures are retained
alongside the passing candidate evidence.

## Production path and ownership

`CumulusRenderer.drawClouds` advances at most one cache layer through
`CloudGroundShadow.prepare/drawLayer`. The first layer freezes the generation's
camera, weather phases, event/impulse uniforms, sea level and Sun direction. Later
layers reuse those program uniforms. A second atlas is published only after all
eight layers complete, while the previous complete atlas remains available.

`ground_shadow.frag` evaluates the existing `volume.glsl` density along the Sun
direction. It uses the same detail-disabled density variant already intended for
sunlight queries. The unchanged `weatherHeightBounds` bounds all authored cloud
bands. The compositor reconstructs the actual receiver position from the
combined scene/FarMesh/DH radial depth and `InverseView`, then samples the field
at that position and height. This produces different brightness at cloudy and
sunny ground positions instead of applying one factor to the whole screen.

Horizontal coordinates remain relative to the camera. Java reduces the world
anchor offset in double precision before uploading floats, consistent with the
existing cloud phases. The cache stays attached to the world during camera
translation/rotation. The Sun sign, ordinary depth and differing DH/FarMesh
near/far planes are exercised by the actual GLSL tests.

The composite preserves the cloud scattering RGB. With its existing
`ONE / ONE_MINUS_SRC_ALPHA` blend, it changes background transmission to
`1 - (1 - cloudAlpha) * surfaceLight`. All three existing reconstruction/rescue
branches use that same final operation. Ground attenuation is at most 30%, has
a soft cache-edge fade, and fades in on the first complete generation.
Sky/no-surface pixels, nighttime, positions above the entire authored cloud
height range, and positions outside the cached footprint transmit fully.

### Limits and compatibility

The native framebuffer has no separate direct-light, ambient-light or emissive
channels. This is a conservative diffuse approximation with a 70% illumination
floor; it cannot isolate only sunlight or perfectly preserve emissive blocks,
indoor ambient lighting and every material. The eight altitude layers and
256-block horizontal cells approximate the continuous volume, especially near
local cloud edges or individual altitude bands. “Above all authored cloud
layers returns 1” is exact; this is not a claim of exact lighting immediately
above every local cloud surface.

The pre-existing `!ShaderPipelineCompat.packInUse()` ownership gate is retained.
When a shader pack such as BSL is active, this independent cloud and ground-light
path yields to that pack. The change does not overlay a second cloud shadow onto
BSL's own direct-light calculation. Native terrain and DH terrain both use the
new path when the independent volume renderer is active.

The official BSL v8.4 reference zip had SHA1
`ee9a262f6f284e581dd946644704d299d1f735d5`. We inspected the world-to-Sun projection
and altitude fading principles in `shaders/lib/lighting/shadows.glsl`'s
`GetCloudShadow` routine. No BSL implementation is copied or distributed. That
download does not establish which shader version is running in the user's game.

## Caps, lifecycle and independent A/B switch

| Item | Bound / behavior |
|---|---|
| Light field | 64 × 64 cells × 8 altitude layers |
| Storage | Two 64 × 512 R16F textures, 128 KiB combined |
| Horizontal coverage | 16,384 × 16,384 blocks; center snapped to 256-block cells |
| Per-cell sunlight integration | 16 midpoint density samples |
| Refresh work per rendered frame | At most one 64 × 64 layer; 65,536 density candidates |
| Regular generation starts | At least 4 game ticks apart; at most 5 Hz, frame rate permitting |
| Full-resolution light lookup | At most two bilinear atlas reads per eligible surface pixel |
| Publication | All 8 layers complete before front/back exchange |
| First result | 4-tick fade-in |
| Extra sampler | Texture unit 8; the state guard now captures/restores units 0–8 |
| CPU world sampling | None in this light-field path |
| Production GPU synchronization | No added readback, `glFinish`, or synchronous query |

Large movement, dimension/world change, sea-level changes, time discontinuities,
large Sun jumps and stale generation age invalidate/restart the field. Signed
long clock-limit jumps cannot overflow into a fresh-looking small elapsed time.
Allocation/compile failure cleans partial resources and disables this field
until resource reload, while the existing cloud path remains available.
Foreign unpack/PBO state is restored even on failed texture allocation.

`WeatherConfig.cloudGroundShadows()` is backed by the existing weather config's
`volumeCloudGroundShadows = true` option. Set it to `false` for an independent
cloud-shadow comparison. It stops cache work and composite attenuation while
clouds, rain and thunder retain their own settings. Both complete and partial
generations are invalidated. Re-enabling waits for a fresh complete generation;
the two allocated textures remain reusable, avoiding toggle allocation churn.

The shared stage entry also fixes two integration issues: AFTER_WEATHER captures
depth for `prefix || rain.needsDraw() || lightning.needsDraw()`, so rain/lightning
can run without the GL4.3 prefix; inactive clouds/world/pack transitions call
both effect owners' `suspend()` and clear the stored world reference.

## Executed evidence and its scope

| Evidence file | Observed result | What it establishes |
|---|---|---|
| `evidence/weather-shadow-gpu-cost.json` | 18 checks passed | Actual production cache/compositor GLSL, density/Sun/world/depth/sky/cloud/water ownership |
| `evidence/weather-shadow-old-composite.json` | Actual old compositor compiled, then 4 behavioral failures | The old path cannot provide the required spatial ground contrast; this is not a source-text assertion |
| `evidence/weather-shadow-java17.json` | Compile 0, run 0; 255 assertions | Four complete production owner/scheduler/GL guard classes, actual MC 1.20.1 `Vec3`, JDK17 `--release 17`; GL/program/config boundaries recorded |
| `evidence/weather-shadow-old-state.json` | Compile 0, run 1 at the nine-slot restoration assertion | The old eight-slot guard fails after the new owned slot is disturbed |
| `evidence/weather-effect-routes.json` | Compile 0, run 0; 32 assertions | Verbatim Cumulus begin/stage/cache-update methods with explicit Forge/client/GL boundaries; all eight prefix/rain/lightning combinations and suspension |
| `evidence/weather-effects-old-entry.json` | Compile 0, run 1 for rain without prefix | The old actual stage entry skips required effect capture |
| `evidence/weather-cloud-resources.json` | 1,168 assertions passed | Existing resource allocation/failure/deferred reload/state checks; external sampler sentinel moves from newly-owned slot 8 to slot 9 |
| `evidence/weather-cloud-motion.json` | 24,311 assertions passed | Existing actual CloudMotion/WeatherMotion arithmetic and verbatim cloud draw/uniform recovery tests |

The software driver was Mesa 25.0.7, OpenGL 4.5 core, llvmpipe LLVM 19.1.7.
GLSL execution uses controlled depth and textures, not a Minecraft scene. The
Java owner and extracted-entry tests use explicit boundary recorders and are
not a complete Forge runtime. The root integration evidence separately records
the complete combined production renderer/API compile; none of the extracted
entry tests is presented as that compilation. Resource and motion probes retain
their existing Java 17 source/target compilation; the new owner/routes checks
use the actual JDK17 `--release 17` toolchain.

The old-compositor evidence contains 17 checks because the later candidate run
adds a 16-versus-128-sample cloud-footprint check. The unchanged original four
spatial failures remain the negative control. Source hashes and the exact old
directory are recorded in the reports; the final ownership manifest records the
frozen production/test inputs.

## Measured cost and the rejected 2 Hz experiment

This is an added visual effect with a measured added cost. It is not evidence of
a net FPS improvement. Both experiments include **all cache-layer draws plus
the final composite**, at a 1280 × 720 output with 640 × 360 cloud history, with
the baseline executing the actual old compositor. They do not measure the full
game frame or BSL.

The first three paired batches in `weather-shadow-gpu-cost.json` measured an
additional **8.6–10.3%** for that measured stage. The dedicated frequency
experiment retained the identical 64 × 64 × 8 field, 16 samples and cloud
quality, changing only the regular generation interval from 4 to 10 ticks.
`weather-shadow-frequency.json` preserves every batch, including the less
favorable 5 Hz result:

| Median measured stage cost | Software EGL result |
|---|---:|
| Old compositor | 16.298 ms |
| Complete cache + composite, 5 Hz | 19.105 ms |
| Complete cache + composite, 2 Hz | 18.794 ms |

In that experiment 5 Hz added approximately **17.2%** over the old stage. The
2 Hz version cost approximately **1.63% less than 5 Hz**, but failed the
predeclared adjacent-generation alpha-change bound of 0.02: under the moving
wind/noon-Sun fixture, the maximum change was **0.040956** at 2 Hz versus
**0.018105** at 5 Hz. The additional 1.10-radian fixture is retained even though
its projected footprint barely reaches the receiver in that setup. The test
uses actual Java WeatherMotion exports with controlled Sun trajectories; the
0.02 bound is a numerical temporal-quality check, not human visual approval.
The report's `same_quality` field means unchanged spatial settings; its separate
`temporal_pass_2hz: false` is the acceptance result.

The default therefore remains 5 Hz. The new independent switch supports a fair
in-game on/off comparison without removing the accepted cloud appearance. A
hardware/game benchmark is still required before making any FPS claim.

## Reproduction

Run from the repository root. `--before` points to the cloud shader directory
materialized from the frozen commit above. The classpath file supplies the
official mapped MC 1.20.1 runtime; `--jdk` points to a complete JDK17 installation.
The example absolute paths below identify this run's exact environment.

```bash
python tools/ai/weather_immersion/lighting/cloud_ground_gpu.py \
  --before /workspace/scratch/723b5641ed0e/weather-shadow-baseline/src/main/resources/assets/radaraddon/shaders/cloud \
  --report /tmp/weather-shadow-gpu.json

python tools/ai/weather_immersion/lighting/cloud_ground_gpu.py \
  --before /workspace/scratch/723b5641ed0e/weather-shadow-baseline/src/main/resources/assets/radaraddon/shaders/cloud \
  --before-composite --no-timing --report /tmp/weather-shadow-old-composite.json

python tools/ai/weather_immersion/lighting/run_cloud_ground_java.py \
  --classpath-file /workspace/scratch/9486b68cb995/continent-real-runtime/classpath.txt \
  --jdk /workspace/scratch/723b5641ed0e/weather-build-runtime/jdk-17.0.21.1+2 \
  --report /tmp/weather-shadow-java17.json

python tools/ai/weather_immersion/lighting/cloud_effect_routes.py \
  --jdk /workspace/scratch/723b5641ed0e/weather-build-runtime/jdk-17.0.21.1+2 \
  --report /tmp/weather-effect-routes.json

python tools/ai/weather_immersion/lighting/cloud_shadow_frequency.py \
  --before /workspace/scratch/723b5641ed0e/weather-shadow-baseline/src/main/resources/assets/radaraddon/shaders/cloud \
  --jdk /workspace/scratch/723b5641ed0e/weather-build-runtime/jdk-17.0.21.1+2 \
  --report /tmp/weather-shadow-frequency.json
```

The old compositor run is expected to exit nonzero. Add `--before-state` with
the frozen `CloudGlState.java` to the owner test, or `--before` with the frozen
`CumulusRenderer.java` to the route test, to reproduce the other two expected
behavioral failures after successful compilation.
