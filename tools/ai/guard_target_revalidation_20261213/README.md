# Creative-target regressions after guard retargeting

This folder preserves fresh results from the final frozen retarget implementation.
Historical creative/IFV evidence was not overwritten, and no regression assertion or
production source was changed for these runs.

## Results

| Check | Result |
| --- | --- |
| Actual core → guard controller → target policy → per-shot authorization | 24 scenarios, 72 assertions passed |
| Actual shared target-policy regression | 157 assertions passed |
| Actual native infantry policy, geometry and query budget regression | 78 assertions passed |
| Genuine Minecraft 1.20.1 / Forge / JDK 17 API compile | 8 production classes passed |

The actual production `GroundIfvTargets` is compiled in every check. Its new
`gatherNearest` method is exercised by the guard controller; no target-feed replacement
or `gatherNearest` compatibility stub was needed. The infantry/target harness still
tests the existing `gather` behavior used by its other callers.

The provider-failure warning in the target-policy output is the deliberate failure
scenario; its protective behavior passes. The independent Java process emitted a
shared `hsperfdata` lock warning without affecting compilation or assertions; it is
retained in the evidence.

## Reproduce

```bash
python tools/ai/creative_guard_fire_20261213/check.py --output tools/ai/guard_target_revalidation_20261213/evidence/creative-guard-result.json
python tools/ai/ifv8_infantry_20261213/run.py --output tools/ai/guard_target_revalidation_20261213/evidence/infantry-result.json
python tools/ai/guard_target_revalidation_20261213/compile_api.py
```

The API adapter runs the unchanged preceding compiler check and redirects its evidence
to this sibling folder. The recorded initial run used the identical import-and-output
adapter inline. All five frozen targeting/controller/cannon source hashes are recorded
before and after validation in [the summary](evidence/summary.json).

## Limits

Behavior checks use genuine Minecraft geometry with explicit world/entity/VS/native-gun
boundaries. The API compilation generates no Minecraft/Forge replacements and uses
declared project sibling signatures. These results do not claim live Minecraft
projectile damage, a complete ForgeGradle build, deployment, ERA behavior or cookoff.
