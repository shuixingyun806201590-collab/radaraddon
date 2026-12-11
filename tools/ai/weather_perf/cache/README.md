# Cache-only cloud-shadow candidate

**Final status: withdrawn from production.** The fixed numerical gates passed,
but complete cache-plus-composite measurements, including the final ABBA/BAAB
drift check, did not establish a stable overall improvement. Production is
restored to the frozen baseline. The candidate remains an explicit experiment
in `../variants/cache-only.patch`; see [GPU evidence and decision](../gpu/README.md).

Task: [WX-PERF-1](../../../../docs/ai/tasks/2026-12-10-weather-shadow-performance.md).
Frozen comparison: `integrate-20261014@013489afba8ce2a3cdba4e2b4b80539472e3eecc`,
full tree `a980a847ca423f424f4b46da928482759353bd71`.

This candidate changes only `ground_shadow.frag`. It preserves the existing
64 × 64 × 8 field, two R16F textures (128 KiB), 16-sample upper bound, one layer
per frame, four-tick regular generation interval and complete-generation swap.
The existing `volume.glsl` density, authored cloud shapes, impulses, receiver
positions and Sun direction remain the inputs to the same integrator.

## Exact top-layer shortcut

For the final layer, `ShadowLayer / (ShadowLayout.y - 1)` is exactly one for the
production layout. The original start height is therefore the upper authored
height bound and `stepY` is zero. Every original sample is on that upper bound,
where the actual density function returns zero. The original output is
`exp(0) = 1`; the candidate writes one and returns before weather noise sampling.

This removes up to `64 * 64 * 16 * 2 = 131072` source-level weather-noise lookup
requests per complete generation. It is not a measurement of GPU instructions:
the compiler might already move or eliminate some unused calculations. The
complete generation still takes the same eight layer publications; this is not
a refresh-frequency change.

## Bounded opaque-ray shortcut

After each original accumulation, the candidate tests `optical >= 512` and, if
true, writes zero transmission immediately. Each actual density value is
clamped to `[0,1]`, the integration stride is nonnegative and the Sun denominator
is at least 0.08. Later samples cannot reduce the accumulated optical depth.
The untruncated result is consequently bounded by

```text
T_full <= exp(-0.025 * 512) = 2.7607725720371986e-6.
```

This shortcut is an approximation, not a bitwise-equivalent evaluation. With
round-to-nearest R16F storage the relevant half-step guard is `2^-25`, giving
`2.790574894424894e-6` maximum cached-transmission deviation. The subsequent
bilinear filtering and altitude interpolation are convex combinations, so they
cannot amplify the maximum cache deviation. The current lighting attenuation
coefficient is 0.30 and its edge/Sun/fade factors lie in `[0,1]`; the resulting
surface-light bound is therefore

```text
0.30 * (exp(-12.8) + 2^-25) = 8.371724683274682e-7.
```

For cloud alpha in `[0,1]`, the existing background-transmission composite adds
the factor `(1 - cloudAlpha)`, which also cannot amplify that error. Cloud RGB
is not altered by this change. These are arithmetic bounds, not a claim about
the accuracy of every driver's exponential or interpolation implementation.
The fixed task gates require actual R16F cache difference at most `3e-6` and
actual RGBA32 composite alpha difference at most `2e-6`, allowing measured
floating-point rounding while still testing the real backend. Even a full
R16F subnormal step (`2^-24`) instead of the nearest-rounding half-step remains
below those fixed bounds; the GPU test remains authoritative.

Clear rays gain no shortcut from this second branch. Dense, low-Sun rays may
skip a substantial suffix, but SIMD divergence and the new comparisons can
offset that saving. Only paired complete cache-plus-composite measurements can
establish whether this candidate should remain in production.

## Frozen variant and evidence

The complete 15-file cloud shader directory was copied before the 3D-layout
owner was allowed to edit the shared fragment shader:

```text
/workspace/scratch/723b5641ed0e/weather-perf-cache-only/src/main/resources/assets/radaraddon/shaders/cloud
```

[identity.json](identity.json) records every before/cache-only shader hash,
unchanged limits and the numerical bounds. Only `ground_shadow.frag` differs
from the frozen baseline. Its cache-only Git blob is
`360cb0024937938e9f9671d3886340bc35c47661`.

The snapshot is an intermediate experiment, not an installed shader pack or
release artifact. No GL quality execution or timing was performed by this
implementation owner. The composite owner runs baseline, cache-only and full
candidates serially under the shared GPU lock, with identical inputs and actual
front/back-cache feedback. Its reports determine retention. Existing quality
checks and thresholds must not be relaxed to make an optimization pass.
