# WX-VIS-3: softer rain and local sky flashes

Task: [fixed acceptance and results](../../../docs/ai/tasks/2026-12-11-weather-rain-lighting.md).
Frozen production baseline: `integrate-20261014@d9bae296ad9dbe427f21bc34760e2275e1f64f1d`.

## Change and evidence

- [Rain](rain/README.md): only precipitation.frag alpha .62→.50 and night-light floor .40→.38. Actual shader contrast falls roughly 19% by day and 24% at night, retaining the larger streak geometry/density and tier order. 273 new checks pass; the exact previous shader compiles and fails 18 softness targets. The original 258 checks remain unchanged: 256 pass, two prior 100-pixel minimums conflict with the user's explicit softer-rain direction and are reported as failures. New visibility minimums were fixed before tuning. Original 1724/27/1300 regressions pass. Comparison PNGs are synthetic shader fixtures, not Minecraft screenshots.
- [Sky flashes](flash/README.md): the original renderer wrote vanilla skyFlashTime for strong flashes within 6km, affecting the global sky/lightmap. Only this global response is now limited to a nearby (2km horizontal), connected storm and actual cloud overhead at the rendering camera. Visible distant bolts and spatial cloud scattering remain. Real MC bytecode distinguishes this path from native lightning's default 256m tracking range; no new native lightning interception is added. Other mods/server settings can change that separate behavior.
- [Cloud-shadow diagnosis](shadow/REPORT.md): actual production Java scheduling across 69,930 frames and 11 GLSL checks did not reproduce normal cache-generation/bounds movement as an extra brightening source. Cloud-shadow production remains unchanged. Explicit expiry/teleport/night invalidation can restore brightness; live causes are not exhaustively excluded.
- [Combined compile](compile/evidence/results.json): 37 cooperating production classes compile against actual MC1.20.1/LWJGL/JDK17 with the existing, explicit Forge/external-service boundaries. This is not a full Forge build or a running game.
- [Full build attempt](compile/full-build.txt): this turn's wrapper cannot download Gradle through its Java network route. It fails before Gradle/Forge project configuration; no reobf/seal/JAR/deployment completes. Prior missing full-project dependencies are not claimed restored.

The 52 relevant frozen production files were independently read from the remote directories and matched locally in [baseline-identity.json](baseline-identity.json). The three changed production files are listed in [source-identity.json](source-identity.json). No packet fields, deterministic weather rules, sound gates, shadow algorithm or cloud geometry change in this task.

## Independent review

The independent reviewer and two independent sub-reviewers approved the published source after rerunning the targeted suites, exact-old-source counterexamples, unchanged original assertions, source identity and server-side merge preview. See [review/FINAL.md](review/FINAL.md). The two superseded brightness-proxy failures remain explicit; no full-build or live-game pass is implied. Final merge/readback and ownership release are separate publisher steps.

## Reproduction boundaries

Use component READMEs for exact commands and inputs. [runtime/restore_runtime.py](runtime/restore_runtime.py) restores the prior recorded upstream artifact hashes and an official Temurin JDK17; it writes only the supplied output directory. [runtime/restore-results.json](runtime/restore-results.json) records this turn's verified artifacts and actual Mojmap remap. [runtime/input-assets.json](runtime/input-assets.json) binds the exactly reproduced shape/noise inputs to their formal hashes. Dependencies and generated binary assets are not committed here.

Actual Forge event dispatch, game/BSL exposure, audio, multiplayer and the user's GPU remain untested. The user has not supplied the running build or a clip. The code proves a reproducible global-flash cause and the bounded repair; it does not identify every real-game brightening report as that same cause.
