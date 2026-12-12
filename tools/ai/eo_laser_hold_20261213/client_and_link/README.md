# EO laser hold — client, packet and physical-pod bridge evidence

This evidence belongs to the 2026-12-13 L/F fixed world point change. Historical
wing-view evidence is imported without editing its tests or saved results.

## Baseline and source identity

The negative client control uses local selected-source snapshot
`022e8e4dab68e4bb437829af0a09cdeba01f1b89`, representing remote
`shuixingyun806201590-collab/radaraddon` branch `integrate-20261014` at
`542704c8f2c2e371b9024c88a94515d6b89077cc`. The local snapshot hash is **not** a
remote Git commit or a build artifact. Every completed run records the SHA-256
of each complete production source file that it compiled.

The parent supplied production candidate commit
`74f9fdef9768253bfda287ae63a39346d25c092e` with a 17-file production manifest.
The saved current-run SHA receipts were compared with the frozen local production
sources and matched. This source identity does not constitute a packaged build
or a deployment result.

## Completed client coverage

`client_checks.py` compiles the complete production classes for the rack tile,
flight view and mouse/key routing, session acknowledgement and command state,
projection/math and related client helpers. It uses real JOML and the existing
recording Minecraft/Forge/VS boundaries. The full-screen pod controller is a
boundary fixture in this harness; no full-screen game camera claim is implied.

The saved current run has **61 checks, zero failures**, followed by the unchanged
historical **87 wing-view checks** and **64 compatibility checks**, also with zero
failures. It covers:

- Mode 2 authority for a wing flight subview; ordinary I remains mode 1.
- Short, held and rebound L input; pending input cannot leak between views or
  replay after an unconfirmed session becomes ready.
- Aircraft mouse ownership remains active and retains its sensitivity.
- F freezes the confirmed world point; aircraft translation changes the sight
  direction without changing that point or sending overriding `AIM_WORLD`.
- G and L-off override old point snapshots before acknowledgement. Delayed old
  snapshots cannot resurrect a point after acknowledged L-off.
- Rapid off/on and same-tick L/F use the intended current command state.
- The explicit requested `laserHold` remains distinct from ordinary aim and a
  temporarily absent visible laser return.
- T/I exit sends EXIT without fabricating L-off or G commands.

The saved baseline run compiled 18 complete production classes and executed six
checks. It failed the two expected observable behaviors: wing entry used the old
authority mode, and a sub-tick L did not send a LASER action. Its evidence is a
behavioral negative, not a compile failure or a text-pattern check.

## Completed binary packet coverage

`packet_checks.py` compiles the complete production `EoStatePacket`,
`EoIntentPacket`, `EoAction`, `OpticalTargetRef`, `OpticalTargetCodec` and
`OpticalTargetKind`. The saved run has **55 checks, zero failures** with the real
Minecraft 1.20.1 `FriendlyByteBuf`, NBT implementation and Netty buffers.

It covers all combinations needed by armed, held and currently illuminated
states, nullable source/target/GPS/point fields, bounded source lists, existing
weapon settings and release verdicts, all target kinds, modes 0/1/2, and existing
L/F/G/AIM intent fields. Nonfinite held coordinates are rejected by the actual
state decoder. Every successful roundtrip consumes exactly the encoded bytes.

Forge dispatch and the endpoint handlers are declarations. This verifies the
production binary codecs; it does not establish a live Forge channel handshake.

## Completed bridge coverage

`link_checks.py` compiles the complete production flight link, rack device,
rack routing, physical-pod directory, control-session and retired-session-history
classes, with their target/math dependencies. The saved main run has **62 checks,
zero failures**, compiling **10 complete production classes**. A focused final
tick-retirement run adds **three checks, zero failures** against the same frozen
source hashes, without rerunning the other unchanged suites.

The bridge checks cover:

- Mode 2 opens its session without a full-screen pod entry packet. The rack
  remains a nonemitter; ordinary I and legacy full view retain their authority.
- Selection requires a loaded, registered physical BE with matching object
  identity, aircraft, current seated player, permission and availability. A
  ground player, ship ID zero, another aircraft, occupied pod, removed/unloaded
  pod, inaccessible device or unregistered world block cannot qualify.
- L delegates to the exact physical source; F uses the server rack measurement
  instead of a forged packet coordinate. G releases the point; L-off clears it;
  L-off/on reclaims the physical reservation.
- T/I exit immediately removes rack release authority and preserves an existing
  physical fixed point. A new flight view resumes that same point. A free manual
  beam without a point stops when its view closes.
- An accepted flight-to-manual transition clears the rack mirror while the
  physical hold survives. Duplicate or retired BEGIN packets cannot change the
  opted-in mode, including after the adapter is destroyed and recreated.
- Invalid-viewer tick cleanup retires its nonce before closing the runtime. After
  reconnecting, the old BEGIN cannot recreate the adapter; a new nonce can.
- Replacement of the physical BE at the same block coordinates, replacement of
  its source UUID, or a later native pod operator invalidates the old lease.
  The old rack cannot silently switch to another same-code source or close the
  new operator's session, including a native session owned by the same player.
- Logout immediately removes the departing owner's physical task, including an
  autonomous held point without a current viewer. It leaves another owner's task
  and a device now operated by someone else intact.
- Release requires the exact source, code, group, operator, station/aircraft
  identity, current valid range and physical gimbal approval. Exactly 5 km is
  included; greater distances fail. The physical runtime is ticked before release
  so its current invalidation overrides a cached launch context. Ordinary optical
  seeker readiness remains available without a pod link.

The first bridge run found an actual cross-adapter nonce-history defect: after
EXIT and a new ordinary session, an old flight BEGIN could be accepted by the new
adapter and reinstate the laser lease. `pre_nonce_fix/` preserves the **23-check,
one-failure** log and exact source hashes. The production fix added
`EoRackSessionHistory`; both the cross-adapter regression and a same-adapter mode
transition now pass.

`link_fixtures.py` explicitly records the external world, physical pod/runtime,
munition release and transport calls. Minecraft vector, position, direction and
math classes are real. The actual `EoStationRuntime` fixed-point, gimbal, distance,
visibility and revocation behavior is covered separately under `../server/`.

## Completed native-pod method coverage

`native_method_checks.py` runs **18 checks, zero failures** against six exact,
unmodified production method declarations from `LaserPodClientController`:
`laserEnabled`, `fixedLaserPoint`, `releaseLaserOrTrack`, `handleLaserKey`,
`stealMouseLook` and `solveRenderPose`. It also executes the exact contiguous
production L/F/G key-routing block, including its original ordering. The runner
extracts these directly from the current source and records the controller's full
SHA-256 and each extracted segment's SHA-256.

The supporting session, command state, keys, latch, input buffer and client math
are real production classes. Surrounding controller fields, camera/pose helpers
and GUI are recording declarations. **The complete native controller is not
compiled in this harness.**

This checks short/held/remapped native L, L-before-F when an old ordinary track is
present, ordinary F compatibility, L-off/G acknowledgement barriers, and fixed
point mouse handling. While held, the exact mouse method drains input and clears
slew/retarget intent. The exact render method cannot emit automatic TRACK against
the held point even with a stale retarget flag. G restores mouse slew immediately,
and ordinary automatic reacquisition remains available after release.

## Results and limits

| Saved evidence | Executable checks | Result |
| --- | ---: | --- |
| `baseline_client/` | 6 | Two expected baseline behavior failures |
| `client/` new laser checks | 61 | All passed |
| `client/` unchanged wing checks | 87 | All passed |
| `client/` unchanged compatibility checks | 64 | All passed |
| `packets/` | 55 | All passed |
| `pre_nonce_fix/` | 23 | One observed defect, retained before the production fix |
| `link/` | 62 | All passed after the fix |
| `link_tick_retirement/` | 3 | Focused invalid-viewer/reconnect nonce checks passed |
| `native_methods/` | 18 | All exact-method/block checks passed |

The current runs total **350 executable assertions**. Baseline and pre-fix
negative runs are separate evidence and are not counted as current passes.

No test here establishes an in-game screenshot, GPU rendering result, complete
Forge build/reobfuscation, packaged artifact, deployment or multiplayer playtest.

## Reproduction

Run from the repository root with a Java 17 compiler and the already available
Minecraft 1.20.1 Mojmap runtime/dependencies:

```bash
export RADAR_JAVAC=/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2/bin/javac
python tools/ai/eo_laser_hold_20261213/client_and_link/client_checks.py --baseline-ref 022e8e4dab68e4bb437829af0a09cdeba01f1b89 --keep tools/ai/eo_laser_hold_20261213/client_and_link/baseline_client
python tools/ai/eo_laser_hold_20261213/client_and_link/client_checks.py --keep tools/ai/eo_laser_hold_20261213/client_and_link/client
python tools/ai/eo_laser_hold_20261213/client_and_link/packet_checks.py --keep tools/ai/eo_laser_hold_20261213/client_and_link/packets
python tools/ai/eo_laser_hold_20261213/client_and_link/link_checks.py --keep tools/ai/eo_laser_hold_20261213/client_and_link/link
python tools/ai/eo_laser_hold_20261213/client_and_link/link_checks.py --case tick_retirement --keep tools/ai/eo_laser_hold_20261213/client_and_link/link_tick_retirement
python tools/ai/eo_laser_hold_20261213/client_and_link/native_method_checks.py --keep tools/ai/eo_laser_hold_20261213/client_and_link/native_methods
```

Use `--joml` for the client runner or `--runtime` for packet/link runners to select
equivalent local dependency locations. These dependency paths are execution
environment locations, not shipped project requirements.

The current default bridge runner includes the final tick-retirement case and
therefore runs 65 checks. The historical saved main bridge run has 62; its final
three checks are retained separately so the original completed result was not
rewritten solely to consolidate evidence.
