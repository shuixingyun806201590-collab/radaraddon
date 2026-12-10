# Client verification record — native DH task, 2026-12-10

Frozen comparison source: `integrate-20261014` at
`4f1098cbe0bb630d0b32b144108753b67ea4880d`.

The task's `run_client_checks.py` completed with exit code 0:

| Check | Observed result |
| --- | --- |
| Production config/lease/packet checks | 227 assertions completed |
| Actual `DhGroundClient` routing, transition cleanup and DH bridge checks | 37 assertions completed |
| Official mapped Minecraft 1.20.1 API compilation for the tested sources | Compiler exit code 0 |
| Frozen old client entry point under the same downstream boundaries | Expected assertion failure: `native executed legacy terrain/object/fallback work` |
| Render guard source inspection | Native/off guard precedes FarMesh work; shared frame-depth reset retained |

The 37-assertion routing check includes a DH group created on a worker that
completes after the client switches to native. The group was removed through its
original world handle on a worker; it did not remain queued for a legacy loop
that no longer runs. Cleanup did not repeat on subsequent native ticks.

Direct calls to the production footprint/coverage entry points observed zero DH
position lookups, zero uploaded-buffer reads and zero section-list calls in
native/off. Current-camera near/far planes remained available for cloud depth.
Legacy continued entering the ownership paths.

The real-API compilation covers the production config, channel/version policy,
new packet, lease/client adapter, `DhGroundClient`, packet hooks, settings screen,
coverage/footprint classes and the selected pure data helpers. Packet roundtrips
use the actual 1.20.1 `FriendlyByteBuf` and matching Netty runtime.

Forge config/events/channel and unrelated server/render modules remain explicit
fixtures. Lifecycle routing uses a simulated Minecraft shell and external DH
boundary counters. The full `DhGroundMesh` renderer is checked here by source
guards, not a complete renderer compile or real GL execution. This record does
not establish a full Forge/reobfuscated build, actual cloud visuals, multiplayer
DH transfer, FPS improvement, or in-game acceptance. It is an implementation
verification record, not an independent review approval.

See `README.md` for the reproducible command and the required world re-entry
after switching from native/off to legacy for an effective visual comparison.
