# FAR-MESH regression mutation repair (2026-11-26)

Base: release/0.1.6.9-20261125 @ f5f6563ac58b9804a0849d825dac507fa2e6d6bc.
Independent test/farmesh-mutation-repair branch. No production Java, GLSL, island or atmosphere branch changes.
Source of report: user's screenshot of Opus island acceptance: 3 mutation anchors not found exactly once; 2 behaviour mutants survive, names not shown. No full failure log or suggested task card located in the accessible repository at review time.

## Changes
- e73cbed09e2743528db139b082a58de9b1f789a0: narrow two DhGroundColours mutation anchors to the two-argument biomes method (both old anchors also occur in biomesMajority). Retarget DhGroundSplit ring-offset mutant to the shared gx/gz declaration so cached and uncached paths are exercised. Keep the 104 original mutations, no disabled checks.
- Add independent FINE oracle for cached and uncached ring flags, using a single world-space raised edge midpoint and known positive/negative cells. Add deterministic corner-only shore: all edge middles lie on linear interpolation, all quarter centres dry, but one corner wet. Removing the explicit shore split rule must fail this assertion. This is an additional coverage improvement, not proof it was one of Opus's two surviving mutants.
- dc801594295a2aaaf7b993ad28745f90d2caac6e: optional --anchor-only, --baseline-only, --list-mutations and repeatable --mutation FILTER (case insensitive name/class/group substring). Existing no-argument invocation still selects all. Fail closed on missing JDK/baseline failure; compiler/runtime/timeout failure of mutant is separately reported as unverified rather than counted as behavioural kill; per-mutation KILLED lines; individual compile/run timeout 120s. This stricter classification may expose additional invalid historical mutants, not new runtime regressions.

## Evidence
Checked exact anchor counts across the 21 release source classes for all 104 mutation tuples. Found precisely the three failures above (two duplicate anchors, one stale). Rechecked all 19 anchors in the affected DhGroundColours and DhGroundSplit classes after changes; each now unique. Other source files and anchors unchanged.
Local JDK run: extracted/retyped release methods with minimal class wrappers (not full checkout); baseline passed (biome mismatch 0, cornerWet and ringOracle true). All four focused mutants compiled and their corresponding predicates failed: missing biome query (8 diagonal, 256 distinct-sample mismatches), incorrect homogeneous classification (8 diagonal mismatches), wrong ring coordinate (ringOracle false), omitted corner shore rule (cornerWet false). These are targeted behavioural checks, not execution of the entire repository suite.
No full baseline or 104-mutation run of the updated script performed here; private repository cannot be cloned in the current runtime. The two specific surviving mutants reported by Opus remain unidentified from the screenshot. Do not claim all five repaired. Get the five FAIL lines from existing Opus log if available; no extra game launch required.

## Next verification (plain Java, no Minecraft)
```sh
python tools/ai/test_dh_ground.py --anchor-only
python tools/ai/test_dh_ground.py --mutation 'a block with unlike corners' --mutation 'a block filled though' --mutation 'edge rule'
python tools/ai/test_dh_ground.py
```
Capture FAIL lines, separate invalid mutants from behavioural survivors. Add deterministic independent oracle for any remaining survivor, then rerun affected group and entire suite before merging. Do not merge into release/island/atmosphere until tests complete and branch-specific source-anchor differences reviewed (especially island TruthApply L0 priority changes).
