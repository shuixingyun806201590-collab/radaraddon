# IFV8 native infantry target integration

Baseline: `integrate-sead-dead-20261210` at `7538770714f70d4805bfa36c6f086daab3b8bb56`.
The local sparse snapshot `8569149` used for the old-code counterexample has the same original target-policy blob; its synthetic Git history must not be pushed.

## Production behavior

- `GroundIfvTargets` automatically obtains loaded native `SoldierMob` entities through Minecraft's spatial entity index. Native infantry does not occupy an external provider slot and needs no explicit registration after world loading.
- An unowned hostile IFV targets `FriendlySoldier` using its actual public `owner()` UUID. The owner must remain a real, alive, online survival player in this world and hostile under existing owner/team/IFF rules. A null owner, ownership replacement, removal, death, logout, mode change, or dimension change cancels the old contact. The exemption rules remain conservative for owned AI.
- Native campaign `SoldierSide.ENEMY` infantry is protected in an unowned IFV's firing corridor. A valid player-owned IFV may target campaign infantry; the source owner's invalid state or an explicit allied scoreboard team prevents that attack. No player owner is invented for campaign infantry.
- `infantry:<entity UUID>` identities are distinct from players, ships and optional providers. Extensions cannot relabel a native soldier's real owner, and duplicate descriptions of one entity coalesce.
- Candidate sensing rotates eight stable UUID buckets every four ticks, with at most 128 matching results per spatial query and 32 final candidates. Current target refresh directly resolves its UUID every tick and does not wait for a bucket. This avoids always favoring the first returned cohort, with up to about 1.6 seconds of extra first-acquisition delay across the normal eight windows.
- Per-shot protection queries all buckets inside the curved projectile path's padded bounding box. Up to 128 returned live native bodies are checked; a 129th result conservatively withholds that shot. Ordinary 32-player-soldier populations do not overflow the old 32-entry external-provider buffer. Crowds outside the corridor do not cause a global veto.
- The Minecraft query limit bounds matching results, not every predicate visit. Extremely dense loaded entity sections can still cost more. No world-wide entity scan, chunk request, ticket, ownership mutation, registry/NBT/network change, or soldier-module edit is introduced.

## Evidence

`python tools/ai/ifv8_infantry_20261213/run.py` compiles and runs the actual production target policy and new native feed with real Minecraft 1.20.1 `Vec3`, `AABB`, and `EntityTypeTest`. Controlled server/entity/VS/IFF boundaries provide states that a running game normally owns.

- Existing target-policy suite: **127 assertions**, unchanged, passed.
- New native infantry suite: **58 assertions**, passed. It exercises automatic acquisition without registration, owner mode/life/world/replacement changes, inherited motion, source ownership/team/IFF, native campaign ally protection and player-side inversion, curved paths, external-provider duplication/false ownership, native result limits, eight-bucket coverage, and new-world isolation.
- Same suites with only old `GroundIfvTargets` substituted via `--baseline-ref 8569149`: compile succeeded, original 127 passed, and the new suite failed on its first behavioral assertion, `native FriendlySoldier is acquired with no external registration`, as required.
- `evidence/result.json` pins production source hashes. `evidence/baseline.json` records the old-code failure. `evidence/initial-processor-failure.json` records the first test-runner setup failure: an unrelated Mixin annotation processor was discovered on the inherited dependency classpath without ASM. These production policy classes require no annotation processing; the focused runner now uses `-proc:none`, matching the existing API harness.
- The joint real-Minecraft/Forge API compilation is maintained by the separate suppression verification task in `../ifv8_suppression_20261213/`.

These are policy and geometry tests, not a full Forge mod build, real VS/TAOV game session, or deployment. The known unavailable native dependencies/Gradle distribution were not retried by this subtask. New game behavior still requires the normal original-environment release build, replacement, restart and gameplay checks.
