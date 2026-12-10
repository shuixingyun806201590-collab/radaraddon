# Native DH client checks

The client now defaults to `client.terrainMode="native"` in
`radaraddon-dhground.toml`. `/radar_dhview native|legacy|off|status` and the
existing far-view/weather settings screen select the same persisted mode.

- `native`: DH renders its own terrain. This addon sends a six-byte POI demand
  packet every 40 client ticks, requesting real city/base preparation within
  `client.poiRadius` (default 4096 blocks, accepted client range 512–16384).
  Server limits and DH's actual rendering/synchronization distance still apply.
- `legacy`: explicit opt-in to the previous FarMesh terrain/object path and its
  coupled sky effects. It stops the independent native POI subscription.
- `off`: stops this addon's terrain and POI work. It does not turn off DH itself.

Independent volumetric clouds retain their separate switch in every mode.
Their existing shader-pack/dimension compatibility rules also remain in force.
The old high-altitude FarMesh sky/curvature is part of `legacy`; this change does
not claim that it is a standalone native-DH effect.

Without DH installed, `native` stops the extension's terrain and POI work while
vanilla and the independent cloud setting remain available. It does not silently
enable the old terrain renderer. No DH setting or database is written by the
client mode selector.

## Comparing modes

Native/off skips DH upload vertex parsing and per-frame section ownership scans.
It only observes the current camera's DH depth planes for cloud occlusion.
Consequently, buffers uploaded while native/off was selected do not have the old
FarMesh ownership metadata. **Re-enter the world after selecting legacy before
comparing it with native.** The old renderer conservatively waits for suitable
DH uploads instead of inventing coverage for already-uploaded buffers.

`/radar_farmesh on` now selects `legacy`; `/radar_farmesh off` selects `native`.
The independent channel's version/layout is 15 and the new serverbound packet
uses message ID 7. Both ends need the matching addon protocol.

## Reproducible checks

Run with a text file containing the official mapped Minecraft 1.20.1 client and
its matching runtime library classpath:

```bash
python tools/ai/dh_native_poi/client/run_client_checks.py \
  --classpath /absolute/runtime/classpath.txt \
  --output /absolute/check-output \
  --before-client /absolute/frozen/DhGroundClient.java
```

The optional `--before-client` must be the untouched client entry point from the
frozen baseline. The test substitutes only that production file and expects its
native routing assertion to fail. This is a localized behavioral counterexample,
not a full old-mod build.

The checks cover the default/config fallback, mode changes, unchanged cloud
switch, independent packet ID/direction, exact handshake, real
`FriendlyByteBuf` encoding/decoding, malformed lengths/versions/ranges, queued
server dispatch, 40-tick heartbeats, one-shot disables, world/connection changes,
native route exclusion, one-time cache cleanup, and a DH group that completes
after legacy was disabled. The late group must be retired through its original
world handle off the client thread.

They also execute the actual `DhGroundDhFootprint.capture` and
`DhGroundDhCoverage.capture` methods: native/off must perform zero DH position
lookups, zero uploaded-buffer reads, and zero section-list calls while keeping
valid current-camera depth planes. Legacy must still enter those paths.

The API pass compiles the actual client/config/channel/packet/settings/coverage
sources against the real mapped Minecraft APIs. Forge configuration/event/network
boundaries and unrelated renderer/server modules are explicit fixtures. The
routing pass substitutes Minecraft lifecycle and external DH calls to create
deterministic transitions. Render-guard source checks are recorded separately.
These results do **not** establish a complete Forge build, actual GL/cloud visual
correctness, multiplayer DH synchronization, FPS gains, or game acceptance.
