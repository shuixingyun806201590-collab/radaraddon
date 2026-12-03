# Cloud neighbourhood classification: rejected R2 experiment

Base commit: `94f750f27b5191a3020efe2dfa7c7beefad350cd`.

This directory is an isolated test fixture. The production renderer does **not**
load this classifier, allocate its target, bind texture unit 7, or run another pass.
The experimental Java files are text snapshots, not build inputs.

## What was tested

At internal cloud resolution, `classify.frag` inspected the existing nine metadata
texels and wrote a conservative RG32F summary (exact common depth, validity/clear
flag). The experimental compositor reused that summary at display resolution;
complex pixels retained the original nine taps and unsupported rays retained
their exact volume fallback. The prototype rendered classification every frame,
after normal resolve or full history recovery, with both stages inside the same
composite timer. All actual inputs are fingerprinted in `manifest.json`.

The first native-GL run passed 62 correctness checks with zero image difference
against the previous compositor. It exercised real RG32F FBO creation, drawing,
deletion, clamped borders, odd dimensions, missing samples, support cutoffs,
faint clouds, clear metadata, and fog in front of thin foreground silhouettes.

## Why it was rejected

The total-cost test reused existing programs, textures and FBOs; the timed region
contained no allocation, CPU readback or shader compilation. Both sides used the
same finish boundaries, warmed runs and old/new/old bracketing. The candidate's
extra framebuffer switch and draw were included.

At 640x360 output and 320x180 cloud resolution, the first 17-pair llvmpipe run
measured candidate/previous median paired ratios of about 1.45 for uniform cloud,
1.24 for certified clear, 2.01 for mixed depth and 2.03 for silhouette stripes.
These are synthetic **software** timing observations, not user-GPU predictions.
They are sufficient to reject making this candidate the default without stronger
evidence; fewer logical texture calls alone did not establish a cheaper frame.

`initial-total-cost.json` preserves every bracketed sample and correctness result.
`archived-reproduction.json` repeats the experiment from these immutable fixture
inputs, again passes 62/62 checks with zero image error, and records total-cost
ratios of about 1.33, 1.24, 2.01 and 2.02 in the same four scenes. Its complete
candidate, baseline and probe fingerprints identify the executed inputs.
`software-query-diagnostic.json` records a follow-up isolation attempt: GL elapsed
queries were inconsistent with the unified-finish wall times on this software
driver. Those query values are **not** accepted as GPU performance evidence. The
isolation also compiled the old/new compositor with the other volume version;
this did not provide evidence supporting default activation.

The separately retained production fix makes texture/target allocation failure
transactional. It does not depend on this classifier.

## Reproduce

Supply a shader directory extracted from the pinned baseline commit. From the
repository root, using Linux Mesa/EGL, Python and NumPy:

```bash
LP_NUM_THREADS=2 python tools/ai/farmesh_cloud_regression/cloud_classification_probe.py \
  --baseline-shaders /path/to/pinned-94f750-cloud-shaders \
  --timings --report /path/to/classification-reproduction.json
```

The probe uses this archived candidate by default; `--candidate-shaders` can select
an explicit copy. It does not edit production shaders. Any future attempt needs
fresh whole-pipeline measurements on the target GPU, including the extra pass,
and the existing correctness checks must still pass.
