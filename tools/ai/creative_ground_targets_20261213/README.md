# Creative-owner ground-combat regression

This follow-up changes the owner-mode contract from the earlier IFV target suites:
an alive, connected creative player's occupied VS hull, native `FriendlySoldier`
and explicitly owned AI remain combat assets. An on-foot creative player remains
protected. Spectator/adventure, death, removal, disconnection, another dimension,
fake-player ownership and actual owner/team/IFF friendship keep their prior
restrictions.

The corrected behavior applies to the shared production `GroundIfvTargets` used
by IFV and N90M/Z90M combat. The suites run that class, its real identity records
and native infantry feed, with real Minecraft `Vec3`, `AABB` and
`EntityTypeTest`. The server, entity, ownership, VS and IFF boundaries are
controlled state fakes. These are production-policy behavior checks, not a
running Minecraft/VS/TAOV scene or a full mod build.

## Why earlier expectations changed

- `tools/ai/ifv8_targets/run.py` previously expected creative mode to revoke an
  occupied hull and provider AI, and expected any creative passenger to block a
  shot at the hostile hull. Those assertions directly encoded the reported bug.
- `tools/ai/ifv8_infantry_20261213/InfantryChecks.java` previously expected the
  same owner-mode exemption for native infantry and for a player-owned firing
  vehicle. Those creative-specific assertions now require continued hostility.
- Curved-path friendly-NPC coverage remains: it now establishes an explicit TAOV
  friendly relationship instead of using creative mode as a substitute for one.
  A complementary hostile creative-owned NPC case checks that mode alone does
  not make the NPC friendly.
- The provider cannot relabel a native soldier's real owner. With a creative
  native owner, the native target retains that owner; an inconsistent provider
  description still blocks the firing corridor conservatively.

## Regression coverage

Both existing suites retain survival-player, real-friend, mode/lifetime/world,
ownership replacement, unloaded terrain/hulls, namespace, source hull, provider
failure/budget, curved path and world cleanup checks. Additional cases cover:

- Cold-start acquisition with only creative players and continuous contacts
  through repeated survival/creative transitions.
- A creative occupant of the selected hostile hull does not shield that hull;
  a null/different selected target, an unrelated creative pedestrian, and a real
  allied passenger still protect the path.
- Creative source ownership does not suppress combat; same-owner, scoreboard
  and explicit IFF allies remain protected for both hulls and infantry.
- Fake-player owners, offline/dead/different-world creative owners and
  dismounting do not retain valid contacts.

## Reproduce

With the project's validation classpath available:

```sh
python tools/ai/ifv8_infantry_20261213/run.py \
  --output tools/ai/creative_ground_targets_20261213/result.json
python tools/ai/ifv8_infantry_20261213/run.py \
  --baseline-ref 9ee8e095d48d2686871438862ca7cf81002f5832 \
  --output tools/ai/creative_ground_targets_20261213/baseline-result.json
```

The second command must fail on the old production class. In this partial
checkout, the captured local baseline is
`2d375f97323bc82cd6f41dda6c06dd04d3d2a9fc`; its `GroundIfvTargets` content is
identical to the remote `9ee8e095d48d2686871438862ca7cf81002f5832` file, Git blob
`a900f32ea60792fd869bb30eae2c28fa1adbb179`. Its SHA-256 is
`4e8774baa009da559a94c6975b42130b84cb3f823da3288522f555219e039a1a`.

The captured negative control compiles successfully and fails behaviorally in
both suites at the creative hull and creative-owned infantry expectations.
Current-source results in `result.json` pass **157 target-policy assertions and
78 native infantry assertions**. The logged provider exception is intentional:
it checks that a failing ownership provider withholds fire and needs an explicit
reset. No gameplay, full Forge build or frame-rate claim follows from these
policy checks.
