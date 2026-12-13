# N90M/Z90M guard combat implementation and focused verification

Production base: `integrate-sead-dead-20261210@ed9a201e6e3e0a3ff41f6fea7c6690ade97a9681`.
The local snapshot history is synthetic; integration must use the actual remote base tree.

## Runtime ownership and behavior

`GroundCoreBlockEntity.serverTick` keeps its existing driver callback and separately invokes
`GroundGuardCombat` only for the persisted `n90m` / `z90m` models. State belongs to the exact
loaded core instance, server level, ship id and model. The controller yields to native manual
weapon ownership, rejects failed builds, waits for the spawn queue and a 20-tick warmup,
and is forgotten on core load/removal/unload, missed heartbeat, world unload, server stop
and a TAOV pool return. The failed-build latch and explicit attack-off command survive saves.
`GroundGunRegistry` skips these models, preventing a duplicate T72 gun controller.

The N90M adapter uses the existing native CBC/TAOV `GroundTurretMount` and `GroundGunnery`.
First initialization follows `GroundTaovTurret.bringUp`; an already initialized veteran is
not rebaselined as a fresh healthy vehicle. Native HE/AP loading and shot APIs remain the
firing path. A persistent successful-shot cooldown enforces 110 ticks (5.5 seconds), including
core save/load and a clock rollback. The bundled west-facing barrel spans through x=-7,
and its x=2 trunnion uses a nine-block spawn offset. Independent review checked CBC's
`fireShot` traversal: after exiting one block beyond the barrel, it moves one farther and
backs up two, ending at the last barrel cell. This corrects the older shared spec comment's
unsupported claim that the native spawn is one block behind the last barrel.

The Z90M adapter owns the native heavy RCWS, either as an exact loaded block entity or
through its verified Create/TAOV `WeaponAddress`. It uses the actual `GunPodBallistics`
solver, station servo, ammunition and firing methods. Its automatic cannon retains its
native fire rate; an empty cannon box reloads in 110 ticks. Guard HMGs and green RCWS MGs
retain their native fire rate and reload an empty belt/box in 160 ticks (8 seconds).
The optional guard reload profile leaves other vehicle profiles unchanged. Accepted last
rounds start the timer immediately; a rejected shot cannot start a successful-shot timer.

Main and secondary guns receive the same current target. The reused production
`GroundIfvTargets` policy covers hostile survival players, owned hulls and native player
`FriendlySoldier` infantry, with the same owner/team/IFF protection. Acquisition requires
10 continuous visible ticks. Every shot rechecks identity, current sight and the actual
curved projectile path. Smoke/terrain or a friendly corridor veto stops fire. A target that
cannot yield a main-weapon solution for 20 ticks is skipped for 40 ticks so a nearer
unreachable target cannot indefinitely suppress all other valid targets.

`GroundGuardDevices` maintains APS before target acquisition, attack-off or manual aim.
Every device is resolved against its exact live block entity or contraption identity before
use. All verified launchers share the core's persistent `GuardApsRemaining` budget, clamped
to four and only decreasing. Replaced launchers cannot replenish it. Absent/unregistered
launchers do not falsely consume the remaining budget. The successful native spend callback
updates the aggregate immediately, and the final observed device total is reconciled with
`CampaignGuardAps` before the tick can virtualize the vehicle. Native sealed-magazine,
no-power activation, campaign identity persistence and blueprint changes have their own
implementation/evidence under `../nz90m_20261213` and `../nz90m_ai_20261213`.

## Focused verification

Run from the repository root in the prepared validation workspace:

```sh
python tools/ai/guards_combat_20261213/run.py
python tools/ai/guards_combat_20261213/run_controller.py
python tools/ai/ifv8_infantry_20261213/run.py --output tools/ai/guards_combat_20261213/evidence/target-iff-result.json
python tools/ai/guards_combat_20261213/compile_api.py
```

The auxiliary runner compiles 17 complete production classes. It executes the unchanged
secondary regression suite (11 scenarios, 69 assertions) and 33 new guard assertions:
160-tick HMG/green-station timing, accepted last-shot timing, save/load/clock rollback,
current friendly-path veto, physical-device replacement, immediate total APS consumption,
multiple launchers sharing four rounds, monotonic campaign caps and stale/late device
identity. Engine, native projectile spawn and target-feed boundaries are explicit facades.

The controller runner compiles the complete core callbacks, controller, state, interface,
rules, target record and acquisition gate. Nine scenarios / 38 assertions exercise
warmup, acquisition, same-tick deduplication, shared targets, LOS and final IFF veto,
manual ownership, attack-off persistence, persistent failed-build latch, duplicate cores,
heartbeat cleanup, pool id reuse, world/chunk unload, unsolvable-target rotation,
clock rollback and rejected nonlive/off-thread entry. Native gun factories, device delegate,
engine and policy feed are observable boundaries; their internals are not claimed as
exercised by this runner.

The inherited infantry-policy runner compiles the production target-policy classes with
actual Minecraft 1.20.1 geometry and entity type matching. It checks the unchanged 127
player/hull/provider policy assertions and 58 native infantry assertions, including
FriendlySoldier acquisition without registration, source/target ownership changes,
player-side inversion, allied paths, native crowds, eight-bucket scan coverage and
world isolation. Its current-source hashes and outputs are pinned in the local evidence.

The joint API runner compiles 35 production files, including all modified Java entry
points, the new guards, native APS changes and campaign bridge together. It uses actual
Minecraft 1.20.1 / Forge 47.2 / JDK 17 classpaths and explicitly listed signatures for
unavailable external mod APIs and unchanged sibling implementations. The real CBC
adapter, gunnery/frame/spec/port and fire-control solver source are compiled; the existing
native mount implementation is an external boundary. No changed guard/APS/campaign
bridge is declared away. `api_declarations.json` and `api_body_declarations.json` document
those boundaries, and `evidence/api-result.json` pins all production hashes.

Additional independent verification is recorded in `../nz90m_ai_20261213/review`:
23 complete production classes for native APS interception -> core aggregate -> campaign,
seven scenarios / 51 assertions, plus the upstream CBC spawn-position evidence. The
N90 cannon-specific native-port fixture is maintained independently under this directory's
`cannon` subdirectory when present; consult its own evidence for its final counts.

These are source/API and controlled behavior tests, not a complete ForgeGradle build or a
running VS/TAOV/CBC game session. The native gun/world/ship boundaries are named above.
They do not establish real-game assembly, recoil, packet sync or hit registration; those
remain the original-runtime gameplay acceptance boundary.
