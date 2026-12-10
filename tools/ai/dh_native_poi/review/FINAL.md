# DH native warzone: independent source review

Date: 2026-12-10. Reviewers: fresh independent review agent and fresh campaign sub-review agent. Neither reviewer implemented the production repairs. Review-only files and reproductions are under this directory.

## Verdict and exact revision

**No unresolved defect remains from this independent source and targeted executable review of `fb1928b763f10c7f307ee9a4ebf81040ea8b5528`. Complete-package delivery and the merge gate remain BLOCKED / NOT VERIFIED. Keep PR #31 in draft.**

This is a qualified source-review result, not the unconditional **通过 / 直接合** outcome defined in `docs/ai/REVIEW.md`. It does not approve an unbuilt jar or claim observed DH visibility, improved FPS, or better performance than plain DH.

| Identity | Verified value |
|---|---|
| Frozen baseline | `integrate-20261014@4f1098cbe0bb630d0b32b144108753b67ea4880d` |
| Reviewed branch | `feat/dh-native-warzone-20261210` |
| Reviewed production commit | `fb1928b763f10c7f307ee9a4ebf81040ea8b5528` |
| Reported candidate tree | `1b517e7c77fc6f0055870006fc91395378aad895` |
| Independent GitHub comparison | ahead 5 / behind 0; merge base exactly the frozen baseline |
| Compared files | 119: 86 added, 33 modified; no removed/renamed files; 63 production files |
| Final repair diff | Against `74ce4f62d87991ed03bf0c8c956a41ff770c622d`, exactly the six declared R2 production files |

The reviewers checked the initial production snapshot and independently fetched each later repair's production blobs from GitHub before exercising local bytes. R1 changes two production files; R3 changes two; R2 changes six. The final comparison is preserved in [FINAL-comparison.json](evidence/FINAL-comparison.json). A later documentation-only commit does not extend this approval to any further production change.

## Findings and repairs

| Finding | Original effect | Independent disposition |
|---|---|---|
| R1 — high: shipped cluster metadata rejected | Actual `command_l.json` contains normal metadata absent from the first synthetic test data. The original incremental loader rejected it, preventing static compound preparation. | Closed on `6084967554e81ce52bcb057e2d62107a90c27bcb`. The bounded token skipper accepts all 12 actual resource blobs and preserves all 8,803 blocks/palette entries. The original real-resource counterexample now passes. See [CAMPAIGN_R1.md](CAMPAIGN_R1.md). |
| R2 — high: durable pond fills exhaust preparation slots | Six cities could each retain an unrelated construction chunk and wait forever for a different fill chunk. The actual bounded queue showed zero dependent acquisitions after 1,000 ticks. | Closed on the reviewed `fb1928b…` commit. Actual `CampaignCityBuild` entry now releases the construction lease, retains only its next fill chunk, retires that lease before switching, and reserves the entire final fill turn before normal construction reclaims its chunk. See [CAMPAIGN_R2.md](CAMPAIGN_R2.md). |
| R3 — medium: normal reconnect retains a closed adapter | Reopening a server before a finite old foreign call returned cached the normally closed adapter forever, even after its worker terminated. | Closed on `74ce4f62d87991ed03bf0c8c956a41ff770c622d`. The service retries the optional provider for closed instances; normal terminated workers recover while poisoned workers remain quarantined. See [R3.md](R3.md). |

The main reviewer personally confirmed the R1 actual resource mismatch, executed the original R2 queue deadlock reproduction, and authored/executed R3. The campaign sub-reviewer independently checked the repaired R1 and R2 production blobs and executable results. The original failures remain in [R0.md](R0.md), [CAMPAIGN_FINDINGS.md](CAMPAIGN_FINDINGS.md), and the `evidence/` directory; they were not rewritten as passing results.

## Fixed acceptance items

The eight task-card criteria are retained. The following distinguishes what the source and executable boundary tests support from what has not run.

| # | Source and targeted executable result | Remaining runtime / delivery boundary |
|---|---|---|
| 1 | Native is the default route. Review traced the real render entry, legacy production/import/footprint/coverage gates, mode cleanup, late group cleanup through the original world, and the cloud frame-reset/observed-projection path. Independent client checks passed 227 config/lease/packet assertions and 37 production routing assertions. The frozen old client entry compiled and failed the native-routing regression as expected. | Whole `DhGroundMesh`/Forge/GL execution, shader packs and actual clouds/depth were not run. The client harness models rendering/project boundaries. No-DH and legacy source/fixture behavior does not certify every in-game combination. |
| 2 | The native demand packet is independent of FarMesh object subscriptions. Protocol 15, registration ID 7, six-byte format and lease/radius validation were examined. Actual service checks cover trusted player/world identity, expiry, logout/unload, borders and cancellation; client FriendlyByteBuf behavior uses the actual MC type. | No connected multiplayer server/client handshake or live dimension transition was exercised. |
| 3 | Native/legacy preparation leases retain their acquisition backend and world. Review traced true city construction, dirty notifications, final shapes/curves, repair/undo hooks and protection/journal behavior. The independent R2 group executes actual Build → Work → Ponds/Safety → actual bounded queue and actual binary intent store. Six/eight cities complete, full durable intents survive waits/transitions, and every remote fill write owns READY. | Controlled physical world/ticket/file-location boundaries remain. This is not a full live campaign, Forge world or multiplayer undo test. Existing intent/journal persistence behavior is retained; the review does not claim that every pre-existing city file operation is asynchronous. |
| 4 | Remote preparation targets static structures at existing campaign nodes without calling weapon placement, changing `n.placed`, or altering combat/AI rules. Template reading/parsing and planning have explicit bounds. The actual 12 bundled cluster blobs pass R1; shared floor/path layout methods were compared with the frozen baseline. Protection and nearby continuation were reviewed. | No live distant compound or AI activation boundary was observed in game. All-resource validation proves parser/data fidelity for those assets, not rendered visibility. |
| 5 | Optional DH linkage and exact wrapped server-world identity were reviewed against the public API and official implementation. API success remains `SUBMITTED_UNCONFIRMED`; it does not mean stored, delivered or displayed. The implementation's recorded 151-assertion suite covers official DH 2.4.5-b/API 5.1 and 3.2.0-b/API 7.0.1 signatures. Independent R3 checks use the actual official 3.2.0-b interfaces and the production reflective adapter. | DH implementations in those executable checks are controlled proxies. Actual DH database writes, internal processing, network delivery and rendering were not exercised. The 151-assertion broad suite is implementation evidence, not represented as a fresh independent rerun. |
| 6 | Finite queues, generation permits, leases, FULL radius-zero tickets, pressure cleanup, limited foreign workers and cancellation paths were reviewed. Actual service tests exercise nonblocking dispatch and retain physical generation accounting until completion. R2 keeps the original six-slot resident bound and progresses even under delayed capture; a separate independent never-captured case eventually drains through finite grace. R3 preserves poison quarantine and permits normal reconnect only after old worker termination. | Real generation cost and MSPT remain unmeasured. A foreign call that ignores interruption may retain its current world/chunk until it returns or the process exits; no additional replacement worker is created while it runs or after poison. Bounds are not a promise of an FPS/MSPT target. |
| 7 | Independent executable checks ran actual production classes, with actual Minecraft API compilation recorded separately. Old production fails the original native client check, real shipped-template check, R2 same-entry check and R3 normal-restart check; these are behavioral failures after successful compilation. The full build command was attempted; bootstrap failed before reobf/seal could run, and that failure is preserved. | Whole Forge/modpack build, `reobfJar`, `sealCores`, game boot, BSL, multiplayer, visual correctness and frame-time measurements are NOT VERIFIED. Host Java uses `-source 17 -target 17`; the absent Java 17 `ct.sym` means no successful `--release 17` toolchain gate is claimed. |
| 8 | The independent GitHub comparison binds the review to the exact pushed commit and frozen baseline, with no unrelated deletion. Later repair blobs were independently matched to exercised sources. | No same-scene/same-quality benchmark exists. The review makes no FPS improvement or “faster than plain DH” claim. Any subsequent production change requires its own review. |

## Executable evidence and ownership

| Check | Observed independent result | Evidence / scope |
|---|---|---|
| Client production route/config/lease/packet | 227 + 37 assertions pass; frozen old client compiles then fails | [R0-client-results.txt](evidence/R0-client-results.txt). MC API types and production entry points; Forge/GL/project boundaries explicit. |
| Server service/queue/backend/revision/lifecycle | 101 assertions pass; 18 production sources compile against the actual MC 1.20.1 server API | [R0-server-results.json](evidence/R0-server-results.json). The main reviewer independently executed this before repairs. Root reran the affected service group after R3; the independent reviewer reran only the new reconnect cases after that small change. |
| R1 actual shipped resources | 12 official repository blobs; 8,803 blocks; 9,017 assertions pass; original `command_l` reproduction passes after repair | [R1-shipped-template.txt](evidence/R1-shipped-template.txt). Fresh campaign sub-review execution bound to the pushed R1 blobs. |
| R2 actual CityBuild entry | 86,761 assertions pass. Six cities: 195 ticks; eight with preloaded chunks: 236; eight with 300-tick capture lag: 2,235. Peak resident/in-flight slots: 6. | [CAMPAIGN_R2.md](CAMPAIGN_R2.md), [before](evidence/R2-city-entry-before.txt), [after](evidence/R2-city-entry-after.txt). Assertions include repeated per-tick/per-position invariants, not 86,761 distinct scenarios. Same test with the exact preceding six production blobs compiles and fails on retaining the unrelated construction lease. |
| R2 independent queue/dependency slow-capture boundary | `captured` always false; six/eight cities complete two cross-chunk moves at ticks 433/635, peak slots 6, and later fully drain | [R2-never-captured.txt](evidence/R2-never-captured.txt). This smaller check is explicitly separate from the actual CityBuild group. |
| R3 normal restart and poison control | Both compile and exit 0 after repair. Normal: new world available, no stale closed service cache. Poison: old adapter retained and new world unavailable. | [Before](evidence/R3-fast-server-restart-before.txt), [after](evidence/R3-fast-server-restart-after.txt). Same independent production test, official DH API interfaces, finite controlled foreign return. |

The implementation also records static-village 184 and city 370 + 14 + 18 + 214 checks. The reviewers inspected the relevant production behavior and repair evidence; this report does not relabel every unchanged implementation suite as independently rerun. Broad unchanged suites were not repeatedly executed after each repair.

## Release limitations that remain

The actual complete-build attempt and exact environmental failure are recorded in [build-attempt.md](../../../../docs/ai/evidence/dh-native-20261210/build-attempt.md). The host lacks the required Gradle 8.1.1 offline distribution and could not obtain it; the working snapshot also lacks complete project libraries/sealing inputs. The targeted compilers do not substitute for the required complete Forge/reobf/seal build.

Before merge/package delivery, the full trusted checkout and project dependencies must pass those existing build gates. A representative game run must still verify far city/compound visibility, cancellation and world changes, DH absence, legacy switching, clouds/shader compatibility, and real resource cost. A performance conclusion additionally needs comparable camera/scene/quality/warm-up measurements.

Native preparation covers already-sited cities and static structures of existing nodes. It does not preselect an entire unsited warzone. FarMesh-specific high-altitude sky/curvature/disc/compositing behavior remains a legacy-mode concern; the independent cloud path is retained, but this change does not claim full migration of all previous visual effects. Initial genuine construction still consumes CPU and storage work.

**Final disposition: all three discovered source defects are closed on the reviewed chain; no additional concrete source defect remains in the reviewed scope. Complete-package and live-game acceptance remain open, so this is not authorization to merge or deploy an unverified build.**
