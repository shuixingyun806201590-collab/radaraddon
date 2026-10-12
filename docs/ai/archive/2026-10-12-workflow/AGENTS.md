## Learned User Preferences

- When the user says 「按照你的思路来做」「按你的想法改」「那就都做」, implement the proposed plan directly without more confirmation rounds.
- Prefer concise Chinese replies: what changed, whether the jar was deployed, and whether dual-end restart or re-warehouse is required.
- After code changes, build with `reobfJar --offline` and overwrite the pack `mods\radar-standalone-1.5.5.jar` unless the user explicitly says not to deploy yet. Remove leftover `radar-standalone-1.5.0.jar` / `1.3.0.jar` / `1.2.0.jar` / `1.1.0.jar` / `1.0.0.jar` so Forge does not load two copies.
- Network packet changes must bump `RadarAddonNetwork.PROTOCOL_VERSION`; client and server must use the same jar, and both need restart.
- Shipyard ship size has no intentional upper limit — do not add size caps for large player ships.
- Recycle bin is intentionally usable by normal players; keep who/when/coords audit visible for about 7 days to players and operators.
- Trade Bridge / `route_board` economy should feel fun and engaging (stock-like loops OK), not punitive; early game must not mint runaway wealth.
- For blueprint UI, prefer immersive readable schematic aesthetics; when asked「还能改什么」, propose concrete next steps then ship if greenlit.

## Learned Workspace Facts

- `radaraddon` lives at `D:\5` (Forge 1.20.1); deploy artifact is `radar-standalone-1.5.5.jar` into the 海猴 pack `mods\`.
- Authoritative env doc is `D:\5\AGENTS_DEV_ENV.md` (libs compile-only, TAOV **0.7.2** compile+runtime on 海猴 pack, deploy commands, source map, parallel boundaries).
- Two Cursor sessions often work the same repo in parallel and cannot see each other. **Read/write `D:\5\AGENTS_HANDOFF.md` every start and after deploy**; follow `AGENTS_DEV_ENV.md` §6; preserve the other side’s symbols on overlap files.
- Blueprint schematic notes and true voxel section (protocol 108 era) live under shipyard/blueprint UI; preview tint/stats changes need re-warehouse to refresh in-game.
- Trade Bridge (`radaraddon:route_board`) economy hardened at protocol 109: `NetworkGuards` proximity, harbor owner/OP rename-unregister, delivery cargo consume before reward, rename-button leak fix.
- Current network protocol is `339` (`RadarAddonNetwork.PROTOCOL_VERSION`). Packet shape changes need another bump plus dual-end jar swap. Deploy `radar-standalone-1.5.5.jar` to 海猴, `TAOV2 Sea Power`, and `2.3c`; delete leftover `1.5.0` / `1.3.0` / `1.2.0` / `1.1.0` / `1.0.0` jars so Forge does not load two copies.
- Ray and sealed cores (2026-09-26, protocol unchanged): `WorldShipRayClip` skips empty 16-block sections; `ShipRayGrid` is the 64-block ship broadphase. Formula bodies stay readable in the workspace as `FlightKernelWork`, `RadarKernelWork`, `PropagationChannelWork`. `reobfJar` runs `sealCores`, which removes those three classes from the shipped jar. Do not move formulas back into `FlightKernel` / `RadarKernel` / `PropagationChannel`, do not delete the Work classes, and do not deploy a jar that skipped `sealCores`. See the top section of `AGENTS_HANDOFF.md`.
- Hardening-leaning work: recycle audit, `NetworkGuards`, sonar/indicator RTS, `VsShipCache` unload cleanup — avoid casually editing blueprint preview, `FullShipIO.deployKeepItems`, or `VS2ShipOps`.
- Shared files needing negotiation: `ShipYardOps`, `ShipYardSnapshot`, `RecycleBinScreen`, `RadarAddonNetwork`.
- Session experience notes live under `D:\5\工作经验\` (`远距加固会话.md`, `世界tick与飞行弹.md`). After compaction, read those plus HANDOFF before touching munitions or world-tick.
- **Do not pin/discard CBC or TAOV cannon shells/torpedoes** to “fix” shipyard coords. VS spawning them in the shipyard is normal; 2026-09-02 20:06 `MixinProjectileShipyardPin` + `WorldEntityHandler` + `rescueOrDiscard` made fired rounds vanish and was rolled back at 21:04. Only radaraddon chunkload weapons use `handlePinnedSetPos`.
- **Forge 崩端禁区（2026-08-29 连崩，用户点名禁止再犯）：** 不要在 EventBus / Screen / tick 类上写内部 record（`Outer$Inner` 会 CNF，jar 里有 class 也没用；先例 `ShipLodOccupancySnap`、`NavalFcCicPlot`）。FakeLevel 先 `isLiveMinecraftLevel()`。采样世界不要 `getBlockEntity`（会新建 BE）。世界渲染不要全局 Tesselator（用 `FAR_MESH`）。mixin 织进别的 mod 不要硬引用 radaraddon 类。

