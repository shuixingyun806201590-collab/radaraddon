# Rejected R3 compositor early-clear experiment

**Status: rejected, not production.** The production `composite.frag` was restored
byte for byte to commit `c088a4948d2b110c7bb6b8157166c9f70d392167` (SHA-256
`1930d2ffad639824a51cf89eaf906c17619fb1a85d513ce9703b735b0b701369`). These text
snapshots are isolated fixtures and are never loaded by the game renderer.

## Candidate and correctness evidence

Candidate A postpones six spatial Gaussian exponent components until after the
same nine metadata reads. It returns exact zero before computing the filter only
when all nine taps have exactly the same scene depth, all nine are certified clear
(`metadata.w == 2`), normalized depth difference is at most one, and both
components of the centre offset have absolute value at most 0.5. The centre
spatial weight is at least `exp(-0.6)` and its depth weight is at least `exp(-1)`.
Their product is at least `exp(-1.6) = 0.20189651799465538`, over twenty thousand
times the unchanged `1e-5` support cutoff. No assumption about another tap is
needed. NaN/nonfinite depth, nonmatching depths, uncertified samples and thin
foreground silhouettes retain the original filtering and exact ray rescue.

Candidate B restricts the extra depth calculation to the clear-only branch, then
keeps the original ordinary-cloud math order. It was the one permitted scheduling
alternative; it did not resolve the ordinary-cloud cost regression.

`candidate-a-results.json` preserves 178/178 passing checks from the first timed
run. `candidate-b-three-way.json` preserves 182/182 passing checks from the second
run, where `candidate` is B and `alternative` is A. Image comparison errors were
zero in those runs. Checks include independently computed Gaussian references,
67,081 centre-offset pairs, odd/downsampled/clamped dimensions, float neighbours
of the new conservative bound and the original cutoff, legacy faint clouds,
invalid and NaN metadata, and scene/far/DH single-pixel foreground silhouettes.

The operation witness follows the real shader branches and records scalar
exponent components, colour calls, metadata calls and exact ray entries. For
certified supported clear rays, A and B change the exponent count from seven to
zero without changing the other counts. These are source-level counts, not
physical instructions, texture transactions, elapsed time or player FPS.

## Why neither candidate was kept

Both timed runs execute the complete uninstrumented compositor. Values below are
median paired candidate/baseline completed-draw wall-time ratios; less than one
is faster in this controlled software test.

| Fixture | First run A | Same-round A | Same-round B |
| --- | ---: | ---: | ---: |
| Certified clear | 0.888195 | 0.943654 | 0.948161 |
| Ordinary cloud | 1.043223 | 1.022793 | 1.045712 |
| Mixed depth/colour | 0.995350 | 1.056648 | 1.048900 |
| One-pixel silhouette | 0.975576 | 1.021579 | 0.945558 |

There are outliers in the raw samples, especially the second silhouette run;
they remain in the reports. Clear regions perform less work, but ordinary cloud
was slower in both runs, and the second mixed-region comparison was slower too.
No measured production scene mix or target-GPU result establishes a net benefit.
The clear-only saving therefore does not justify enabling the change by default.

Conditions: llvmpipe LLVM 19.1.7, 256 bits; `LP_NUM_THREADS=2`; 512x288 display;
256x144 cloud and metadata. Cloud uses production RGBA16F LINEAR, metadata
RGBA32F NEAREST, and scene/far/DH depths R32F NEAREST. Controlled noise and shape
textures use RGBA32F 3D LINEAR. Output is an RGBA32F test attachment, not the game
backbuffer. Allocation, upload, shader compilation, uniform setup and readback
are outside timing. Each shader is warmed, then six rounds contain twelve draws
per shader with matching `glFinish` boundaries. The first run alternates pair
order; the three-way run uses all six order permutations. This is a software
regression screen, not Forge/game execution or a prediction of user GPU/FPS.

## Reproduce without editing production

Use Linux Mesa/EGL, Python and NumPy. Extract an unchanged checkout of the pinned
commit above to `/path/to/c088-checkout`; the vertex shader, quoted includes and
baseline compositor must match the hashes in `manifest.json`. Run the diagnostic
entry point from the repository containing this archive. It requires an explicit
`--candidate a` or `--candidate b`, verifies the fixed baseline and archived file
hashes, copies only those shader dependencies to a temporary source tree, and
executes the exact archived probe against the selected candidate in that tree.
It never edits a production shader. There is no default candidate and it is not
part of the ordinary regression runner, so restoring production does not turn a
rejected optimization's expected work-saving assertions into a normal acceptance
failure.

```bash
LP_NUM_THREADS=2 python tools/ai/farmesh_cloud_regression/cloud_composite_work_probe.py \
  --candidate a \
  --baseline /path/to/c088-checkout \
  --timing --report /tmp/composite-r3-a.json
```

To compare the original compositor, B and A in the same timing round:

```bash
LP_NUM_THREADS=2 python tools/ai/farmesh_cloud_regression/cloud_composite_work_probe.py \
  --candidate b \
  --baseline /path/to/c088-checkout \
  --timing --compare-other --report /tmp/composite-r3-three-way.json
```

Omit `--timing` and `--compare-other` for the 174-check image/work corpus. Run cost comparisons alone;
concurrent GL/CPU work invalidates their purpose. Reports include the actual input
and entry-point hashes. Timing samples naturally vary between reruns.

`three-way-probe.py.txt` is the exact probe source used for the archived 182-check
run, before production was restored. The active entry point only verifies inputs,
prepares the temporary tree, invokes that saved probe and labels its results
`rejected_not_production`; it does not reimplement the GL checks or timing fixture.
The first 178-check report
records its earlier probe hash, but that earlier source revision was not separately
checkpointed. Its full raw report and exact A shader are retained; the archived
three-way source reproduces its A-only experiment without claiming to be that
earlier byte-identical probe. `manifest.json` distinguishes these historical
hashes from the current reproduction entry point and records all archived files.
