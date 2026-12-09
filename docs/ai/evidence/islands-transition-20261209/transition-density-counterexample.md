# Independent transition-density counterexample

Status: **candidate design rejected by actual Minecraft noise-column evidence**. This is not final acceptance of the repair.

## Scope and source

Development base: `0d2afa2a68483f0a8768df924c93a751f4087068`.

This experiment uses Minecraft 1.20.1's actual `NoiseBasedChunkGenerator.getBaseColumn` / `getBaseHeight`, `RandomState`, interpolation and aquifers, together with the repository's production `ContinentField`, `ContinentShaping`, distance table and TERR2 guide v2. Each outer registry is created independently from the registry used by the existing `ContinentBench` TERR2 branch; no original holders are rebound while constructing an outer reference.

The candidate wrapper in `tools/ai/islands_transition_review/TransitionExperiment.java` is explicitly an experiment for the proposed architecture: inner for distance <= 64, outer for distance >= 240, smoothstep interpolation of the two final-density outputs between these distances. It combines the corresponding initial-density and climate outputs as proposed. It does not claim to exercise a production overlay, mixin, Forge launch, complete mod build, surface-decoration or saved-world lifecycle.

**The user's original archipelago pack was not available.** Outer references are the official vanilla overworld and official amplified preset, clearly identified below. They are useful counterexamples for a generic compatibility claim; they are not a reconstruction of the user's pack.

## Findings

Seed `12345`, actual `CampaignSingleZone.shape(12345)` polygon, existing matching `guide.bin`:

| Outer reference | x | z | Signed outside distance | Inner weight | Outer top | TERR2 sea-band top | Mixed top | New exposed air under the top cap |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | --- |
| Official overworld | -33175 | 3825 | 159.25 | 0.438350 | 110 | 49 | 96 | y64..95; only y96 remains solid at the top |
| Official overworld | -32781 | 2761 | 160.625 | 0.426727 | 80 | 47 | 72 | y64..71; only y72 remains solid at the top |
| Official amplified | -32213 | 11177 | 192.125 | 0.181725 | 117 | 56 | 82 | y69..78, under a y79..82 cap |
| Official amplified | -31519 | 2545 | 143.765625 | 0.569975 | 268 | 52 | 256 | y64..255; only y256 remains solid at the top |

Neither input has an exposed top cap at the witness location under the same predicate. The predicate requires an air gap above sea level, below the column's top solid run, and a neighboring terrain top lower than the air gap. It does not label every underground cave or underwater air gap as floating terrain. This establishes a newly exposed suspended cross-section/overhang; it does not assert that the entire 3D connected component is detached from every neighboring block.

The first overworld witness also produces a large added step: at `(-33174,3825)` mixed terrain is y59, whereas the outer terrain changes only 110 -> 111 and inner terrain stays y49. The blend adds **36 blocks beyond the larger natural adjacent-height difference**.

The last amplified witness changes from y256 to y58 at `(-31519,2546)`. The outer reference stays y268 and inner changes y52 -> y53. The blend adds **197 blocks beyond the larger natural adjacent-height difference**.

The bounded search stopped after two new caps plus an added step > 8 in each outer reference. It inspected 666 candidate points / 70 qualifying land-to-sea columns for overworld, and 715 / 133 for amplified. These are counterexample discovery counts, not global prevalence estimates or performance measurements.

## Why the outer sea-band placement is insufficient

The existing inner branch is deep sea on the inner side of this band, but the actual outer branch can still be land. Final density is not a height: its vertical magnitude can rise and fall even within a solid terrain column, and the vanilla graph also contains nonlinear squeezing, cave minima and range choices. A convex combination can become negative below the surface and positive again above that void. Making the spatial weight smooth does not make each vertical profile monotone.

This is the same failure mechanism recorded in the original TERR0 review, now demonstrated at the proposed outer-band coordinates. The historical fix switched from mixing final profiles to controlling terrain inputs and changing branches in deep sea. That guarantee does not transfer to a new arbitrary outer branch solely because the inner branch has a sea band.

## Repair boundary

The production repair must resolve this counterexample before acceptance. A minimal robust surface alternative is to use a single monotone surface profile only in the transition band, with smoothly interpolated independently sampled branch surface heights; the exact original and exact inner branches still apply outside that band. Such a variant needs bounded per-world sampling/cache ownership and must not scan arbitrary y through `NoiseChunk`-wrapped interpolator functions, because those runtime markers can depend on current interpolation state rather than the supplied context.

For a known original terrain schema, controlling its continentalness/terrain inputs before final-density construction is a smaller alternative. The original archipelago schema is not available, so no compatibility with it is asserted here. Removing `squeeze`, widening the band, or adding a smooth spatial weight alone is not a proof that these vertical-profile artifacts are excluded.

## Minimal surface-profile experiment

The same test tool also has an explicitly experimental `--mode height`. It replaces only the final-density calculation for `64 < d < 240` with a monotone signed-height profile. The target height is the smoothstep interpolation of `outer.getBaseHeight(OCEAN_FLOOR_WG) - 1` and the corresponding native inner height. Each of these calls uses its own unchanged generator/RandomState, avoiding a recursive query through the combined generator. The original final-density functions remain exact at both endpoints and outside the band.

The experiment uses a per-pair bounded 2,048-entry LRU cache, and maps the resulting height to positive density below the surface and negative density above it. It is a design demonstration, **not production cache/lifecycle/performance validation**. It replaces the cave/noise profile within the band; it is not a promise to preserve caves inside the explicitly modified transition area. It does not run later surface features or carvers.

The four original witnesses and a 17x17 window around each were tested with the actual native column generator:

| Outer reference | Checked columns | Exposed top caps after height prototype | Maximum added adjacent step |
| --- | ---: | ---: | ---: |
| Official overworld | 578 | 0 | 1 block |
| Official amplified | 578 | 0 | 3 blocks |

The four witness ground heights become 83, 66, 106 and 145 respectively. Thus a narrow, explicitly monotone surface treatment removes the demonstrated failures without a new continent algorithm or any change to the original outer branch. A production implementation still needs review of world ownership, bounded cache admission, concurrency, initial-height sampling and startup ordering.

Native results are in `height-prototype-experiment.txt`; compilation is in `height-prototype-compile.txt`.

## Reproduction

Use the actual runtime prepared by the preceding continent review (official Mojang 1.20.1 server, official mappings, its original bundled libraries, and TinyRemapper). The mapped runtime root must contain `classpath.txt` and the previously built matching `out12345/guide.bin`.

```bash
python3 tools/ai/islands_transition_review/run_transition.py \
  --runtime /workspace/scratch/9486b68cb995/continent-real-runtime \
  --output /workspace/scratch/9486b68cb995/continent-transition-runtime \
  --source-target
```

The session JDK lacks `ct.sym`, so `--source-target` selects Java 17 source/bytecode compilation on the actual Java 21 runtime. It is not a Java 17 platform-API compatibility check.

For the bounded height-profile comparison, use the same command with a different `--output` directory and add `--mode height`.

Evidence: `initial-compile.txt`, `initial-experiment.txt`, and the four `initial-*-cap-*.tsv` files. Each TSV contains actual block classifications from native columns across a 25-column cross-section; no rendered terrain is synthesized to manufacture the witness.
