# RPG / APS feedback independent source review

Reviewer: `independent_review`, separate from both implementation agents.
Remote baseline: `integrate-sead-dead-20261210 @ ab8e07bf7db3ecbc24d4021ddbc3eb640ffa4494`.
Scope: six production files listed in `reviewed-source-sha256.json`.

## Conclusion

Source review passed after the fake-client audience blocker below was corrected: no confirmed blocking or high-severity defect remains in the final proposed changes. The exact published production blobs must match the reviewed hashes. Full release build and native gameplay are not certified by this source review.

## Independent checks actually performed

1. Read the original and changed RPG terminal, HE/HEAT procedures, APS terminal, inventory/display lifecycle, Create adapter, AI lease, renderer and real `RadarFeBuffer`.
2. Ran the APS regression: 8 scenarios, 198 assertions passed. The verified old source failed at the actual late-NBT wrong-display assertion. Covered normal load and VMOD-order late load, exact Items/FE/CD preservation, stale blockstate, off world and captured devices, clean idle/no network churn, replacement/fake-world refusal and AI prior-switch/virtual-round restoration.
3. Ran the final feedback regression: 80 assertions passed, including fake/null/disconnected audiences and real seated viewers. Exact old RPG/APS blobs failed independent delivery, ERA and duplicate-intercept counterexamples. A fourth counterexample removes only the new audience guard and reproduces the invalid-client failure. The tests execute complete production helper/terminals/procedures and exact APS kill/playWorld bodies with declared engine/network/VS/damage boundaries.
4. Compiled the final guarded packet helper against actual MC 1.20.1 APIs and Forge 47.2 FakePlayer with JDK 17. VsPhysics is a declared signature boundary; two official Forge networking API augmentations use a verified signature-only overlay (public listener.connection and native Connection.channel()). The official Forge AT and Connection patch bytes are recorded. Independently compiled and ran actual vanilla packet encode/decode tests: 10 assertions passed for direct sound holders, resource/range/source/position/volume/pitch/seed and particle override/type/count/position. These are real packet classes, not packet mocks.
5. Inspected the root's successful combined compile evidence for all six production classes against actual MC/Forge jars plus the documented Forge signature-only overlay and external sibling declarations. Production hashes matched the reviewed implementation; no full ForgeGradle/runtime claim is made.
6. Used actual MC bytecode to verify both the normal server particle delivery cutoff and the client particle override behavior. Used the official Forge 1.20.1 LevelChunk patch (`26fe14d78acd75f53eecbcad6d97180175530fcf`) to verify synchronous onLoad in addAndRegisterBlockEntity; ordinary chunk bulk registration uses the delayed fresh-entity path. This supports both lifecycle orders in the regression.

## Closed blocker: fake-player audience

The root's project-experience cross-check found a concrete missed risk in the initial candidate: TAOV fake pilots can appear in level.players without a usable client listener/transport/channel, so the new world-position audience path could dereference an invalid connection. My initial source approval was suspended for this issue.

The final helper checks FakePlayer, null listener, null Connection, null channel and disconnected transport before resolving viewer position or sending. This is the same contract used by the existing RegionalWeatherServer. I independently verified the official Forge access-transformer rule for ServerGamePacketListenerImpl.connection and official Connection.channel() patch, compiled the final guarded helper, and reran the guard-negative plus normal-audience regression. The blocker is closed; no blanket exception catch was added.

## Findings and invariants

- RPG and APS packets use an actual world viewer position, preserving VS seated-player delivery. Particle delivery is capped at 768 blocks, covering the unchanged nominal 600-block RPG flight; terrain/fog/client limits still apply.
- The ERA fast-return now retains cosmetic feedback and still blocks the damaging terminal. The one-shot projectile terminal flag remains before the ERA path. No new physical explosion, damage event or vehicle-HP path was introduced.
- APS commits projectile/index/chase cleanup before optional cosmetics. Repeated kill calls do not duplicate fragments/bursts. The existing harmless-fragment damage and original resource/cooldown/target selection rules remain.
- APS Items remain authoritative. Deferred display reconciliation after load does not derive real ammo from the visual property. Missing container NBT stays empty, including when a full-looking block palette is pasted.
- Off launchers reconcile only when dirty and do not scan threats, draw power or run cooldown for display maintenance. The existing server-derived AI virtual-round property remains intact; the renderer was not changed to invent a conflicting client inventory authority.
- World and captured-device identity checks are preserved; stale instances and fake worlds do not gain write authority. No NBT format, registry or custom network protocol was added.

## Evidence locations

- `aps-evidence/`: independently rerun current/baseline lifecycle evidence.
- `effects-evidence/`: independently rerun current/three-baseline feedback evidence.
- `api/`: real vanilla packet source and compile/run logs.
- `helper-api/`: native Minecraft helper API compile evidence.
- `reviewed-source-sha256.json`: exact final reviewed production hashes.

The final independent feedback run includes the corrected APS kill Javadoc and audience guard. The exact six current production hashes are recorded separately. Earlier unguarded source approval is superseded by this final review.

## Boundaries still unverified

Native VMOD .vschem save/place on the user's exact installed version; actual VS/Create/TAOV/Mixin execution; in-game audio/graphics with the user's shaders; multiplayer playback; ForgeGradle reobfJar/sealCores and deployed jar. The root reported its required full-build attempt blocked by the Gradle distribution network failure. Source approval is not a statement that a new game jar was built or deployed.

## Remote source attestation

Independently retrieved candidate `25f5f03e5234583f89cbf8548b304e3bf744558b` (tree `b0456b9888618e648feb0d6b3cea9f9e6c9b0174`) from GitHub after publication. All six remote production Git blobs exactly match the final independently reviewed local SHA256 manifest. The commit changes exactly those six files under `src/`; other changed files are task, evidence and test material. `remote-attestation.json` records all blob IDs and URLs. Source merge approved; release-build and native gameplay boundaries above remain unchanged.
