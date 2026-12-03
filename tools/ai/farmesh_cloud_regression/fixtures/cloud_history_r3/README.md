# Rejected R3 history experiments

Both candidates are experimental and rejected pending evidence of a net target-GPU benefit. Neither is production code. `resolve.frag` was restored byte-for-byte to integration commit `c088a4948d2b110c7bb6b8157166c9f70d392167` (SHA256 `f596b7773cf27135b6d6e431e8979337025ef98bc9aa325f49d9c147e900d461`).

## Recorded results

| Archived candidate | Passed checks | Full-pass candidate / baseline median, static | Camera delta 40 | Decision |
| --- | ---: | ---: | ---: | --- |
| A: raw 2×2 texel cache | 362 / 362 | 1.6821 | 1.3748 | Withdrawn after substantial software cost regression |
| B: strict same-UV aggregate reuse | 415 / 415 | 1.0127728595 | 0.9664944677 | Withdrawn because net benefit was not established |

All numerical comparisons passed. B's complete 64×32 resolve witness reduced logical metadata and colour reads from 3,532 each to 2,451 each in the static fixture; at camera delta 40, both versions made 6,876 reads of each kind. Static logical-read savings did not produce measured net cost savings. The moving case, where no reads were reused, measured slightly faster, further limiting any interpretation of the small timing differences.

The probes used actual RGBA16F colour storage and output, RGBA32F history metadata, RG32F fresh metadata, and production colour filtering. These are synthetic software-GL results on llvmpipe, not captured gameplay, target-GPU timings, or an FPS improvement. Counters measure logical GLSL texel-fetch calls, not hardware memory transactions or cache misses. B's recorded run used `LP_NUM_THREADS=2`.

## Archive integrity

Each candidate has its exact shader, exact probe as executed, and unmodified original JSON report. `manifest.json` records file byte lengths and SHA256 hashes, baseline source hashes, the two harnesses actually used, the checks actually executed, and the withdrawal decisions. The saved probes retain their historical wording about a production candidate; those files are frozen records of the experiment, and the candidates are no longer installed in production.

## Reproduction

Use a separate checkout of the pinned baseline. The current entry point requires an explicit archived candidate, verifies its recorded files and the baseline bytes, then creates a temporary source tree with the selected archived shader. Before importing an archived probe, it also checks the byte lengths and SHA256 hashes of this repository's `gl_harness.py` and `cloud_temporal_probe.py` against the recorded versions used in these experiments. A changed harness is rejected before GL initialization. It never replaces or tests the restored production `resolve.frag` as an optimization candidate.

```bash
LP_NUM_THREADS=2 python tools/ai/farmesh_cloud_regression/cloud_history_reuse_probe.py \
  --candidate array-cache \
  --baseline /path/to/c088-baseline \
  --report /tmp/history-array-reproduction.json \
  --timing

LP_NUM_THREADS=2 python tools/ai/farmesh_cloud_regression/cloud_history_reuse_probe.py \
  --candidate aggregate \
  --baseline /path/to/c088-baseline \
  --report /tmp/history-aggregate-reproduction.json \
  --timing
```

Omit `--timing` for numerical and logical-read checks only. Avoid concurrent GL workloads when timing. Repeated timing need not reproduce identical wall-clock numbers. The archive dispatch/staging path was checked without launching GL after production restoration; the stored 362- and 415-check reports are the original experimental runs, not a new execution of the dispatcher.
