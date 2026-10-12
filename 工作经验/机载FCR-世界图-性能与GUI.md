# 机载 FCR / 世界图 / 性能 — 本会话开发经验

写给后续 agent。环境权威仍是 `AGENTS_DEV_ENV.md`，并行看板仍是 `AGENTS_HANDOFF.md`。本文只记**踩过、证过、容易再犯**的东西，不重复整份规范。

覆盖时段：约 2026-08-30 本会话（加固 + 机载雷达 tick + 工业维误删船 + GPS 再进 FCR 花屏）。产物 `radar-standalone-1.1.0.jar`，协议以源码为准（当时 **282**，未因这些修 bump）。

---

## 1. 先分清「谁的锅」

玩家截图里左上角 `SRV PhysTPS`、Observable、Spark、专用服 `latest.log` 经常混在一起。先分类再改代码：

| 现象 | 先查 | 不要先改 |
|------|------|----------|
| TPS/MSPT 高，Spark 里某 BE `tick` inclusive 很大 | 看 **self-time vs inclusive**。inclusive 高、self 低 = 它调了别人（地形生成、getBaseHeight、getBlockEntity） | 不要一上来砍功能或加「每秒只扫一次」却忘了热路径仍在 |
| 「所有物理体没了」+ 日志 `Received physics frame update for ship … does not exist` | VS **ShipWorld 是整服一份**。任何 `getAllShips(level)` + `deleteShip` 都可能删主世界的船 | 不要只看当前 dimension 的 `ServerLevel` 就以为船表是分维的 |
| GUI 只剩一块图、关界面重开还在、**挖方块重放才好** | 客户端状态跟 **BE / 任务航点** 绑定，不是一次性 GL 脏状态 | 不要先怀疑「全屏地图没关」而忽略 scissor 泄漏 |
| 专用服 mixin 配置「缺一项」 | Canary 等配置文件经常是 **overrides only**，缺 key = 默认开 | 键名要精确：`mixin.ai.replace_streams`（有 **s**），不是 `replace_stream` |
| 游戏缺刚做的功能 | 先确认 mods 里的 jar 时间戳/大小是不是刚 `reobfJar` 那份；删掉残留 `radar-standalone-1.0.0.jar` | 不要先怀疑源码没写上 |

本机 `C:\Minecraft\The Adventure of Valkyriens v2.2` 这类路径往往只有启动脚本，**不是**玩家正在跑的专用服 mods。拷 jar 前确认真实 mods 目录。主测试包是海猴 `大冒险海权论V2.3 海猴V1.0`，另外还要覆盖 `TAOV2 Sea Power\mods`。PowerShell 列中文目录名会乱码，用 `Get-ChildItem versions -Directory` 再拼 `\mods`。

---

## 2. 机载搜索雷达吃 tick（Spark / Observable）

Spark 实例：专用服约 15 分钟、7 人。radaraddon **self-time ~2%**，不是第一名；但 `AirborneRadarBlockEntity.tick` **inclusive** 可以占服务端线程一大块。几乎全在 `RadarTerrainLos.probe` → `NoiseBasedChunkGenerator.getBaseHeight(WORLD_SURFACE_WG)`。

已证过的具体坑：

1. **IFF 刷新**（约每 20 tick）曾对 8000m 内**所有船先做 LOS 再判友军**。注释写「不依赖碟」不等于可以全图 `rfDetect`。正确顺序：**先 IFF，友军直接跳过地形**。`SearchRadarBlockEntity.refreshIffFriends` 同一逻辑。
2. **已加载柱**不要再走 `getBaseHeight`。用 heightmap。未加载柱才走世界生成器。
3. **船坞坐标**（`|x|` 或 `|z|` > 1e6）LOS 无意义且极贵。`RadarTerrainLos` / `ScanContext.rfDetect` 对船坞原点直接当通视，不要去采样。
4. Observable 上两台 `radaraddon:airborne_radar` 可以同时 80ms/t + 11ms/t——玩家站在船坞里对着火控截图时，左上角 PhysTPS 掉到 28 很常见，**不一定是 GUI 花屏的原因**。

改 LOS 是服务器行为，双端同 jar，**不用入库**。

---

## 3. 工业维 `dropShips` 删光全服物理体

日志特征：先有 `[industry] cannot strip out-of-bounds tickets`（`distanceManager` 在 `ChunkMap` 上，不在 `ServerChunkCache`），随后大量 `Received physics frame update for ship … does not exist`，玩家说「所有物理体都没了」。

根因：`IndustryOps.dropShips` 有人在 `radaraddon:industry` 时约每秒跑一次；`VS2ShipOps`/`getAllShips(level)` 拿到的是 **整服 ShipWorld**；再 `deleteShip` 等于把主世界的船也干掉。`ArenaOps` 已经按 `getChunkClaimDimension` 过滤，工业维当时没有。

修复原则：**fail-closed**。认不出 claim 维、或维不是 `radaraddon:industry`，就不删。不要「删不掉再放宽」。

已经删掉的船 **不会** 因这次修复回来，只能备份恢复。1Hz 全表扫描本身不会把 TPS 打成卡死，但是浪费；没让改成进维才扫之前，不要顺手改间隔以免和「还有人在工业维」语义打架。

---

## 4. 机载火控：GPS 退出再进，GUI 只剩态势图

玩家路径：FCR 里用 GPS → 关全屏图 → 再开火控 → 窗口里只剩 `STRIKE EDIT` / `CTR WHEEL DRAG` / `TREL` / `UNSAFE` 那张琥珀态势图；PPI、SMS、底部 PWR 键都没了。**必须挖掉火控重放才恢复**。

这不是「全屏 `WorldMapScreen` 没关」（周围世界和热键栏都在，窗口仍是 `AirborneFcrScreen`）。也不是 `mapOpen` 卡死。

### 4.1 判定口诀

- **关 GUI 再开仍坏、挖方块才好** → 跟 BE 上还在的 **PG 航点** 有关，不是「开过一次全屏图留下的死 GL」。
- 无航点时 `WsoStrikePainter.drawPackage` 早退；有 GPS 落点（图上 J1 等）才走进泄漏路径。
- 1.20.1 `GuiGraphics` 每帧新建，**Java 侧 scissor 栈是空的**；但 `enableScissor` 少配对一次 `disableScissor`，**OpenGL scissor 会留到下一帧**。下一帧先画的标题/PPI/SMS 全被裁在上一帧的地图矩形里，只有随后画在同一矩形里的态势图看得见。看起来像「整窗只剩 GPS 图」。

### 4.2 具体泄漏

`WsoStrikePainter.drawPackage` 曾对 **每个 leg** `g.enableScissor(...)` 且循环内不关。外层 `paintMap` 只 `disable` 一次。有 N 个航点就净泄漏 N−1（N=1 也至少剩一层）。

`StoresVisuals.blitIcon` 会 `enableDepthTest()`；`WorldMapShips` 船体用全局 `Tesselator` + `g.flush()`。地图画完必须把 GUI 状态拉回来：depth off、blend、`setShaderColor(1,1,1,1)`、cull。入口：`WorldMapApi.restoreGuiAfterBlit()`（**不要**在这里 `disableScissor`，调用方可能已经 push 了裁剪，例如坐标指示器）。

FCR `render` 开头、`removed()`、全屏图 `render` 结束再 `RenderSystem.disableScissor()`，防止上一帧漏到这一帧。

### 4.3 改世界图 GUI 时

- scissor **try/finally 配对**。循环里 enable 必有 disable，或删掉内层（外层已经 clip 了就不要再 push）。
- Screen 上不要内部 `record`。GPS 芯片已抽 `WorldMapPylonChip`。`AirborneFcrScreen.MHit`、`WsoStrikePainter.Row` 仍是内部类型，**碰这些类时一并抽顶层**，不要再加新的。
- `WorldMapEngine.mapOpen`：全屏图 / FCR 态势图绘制时为 true，关界面必须 false，否则采样预算一直按「图开着」。

修完是纯客户端绘制，协议不必 bump，**不用入库**。已花屏的客户端：换 jar 重启即可，不必再挖火控。

---

## 5. Forge 崩端（本会话反复被用户点名）

2026-08-29 连崩两次，规则在 `.cursor/rules/forge-no-nested-cnf.mdc`。经验补充：

- `NoClassDefFoundError: Foo$Bar`：**jar 里有 `$Bar.class` 也会炸**。Forge `ModuleClassLoader` 加载 `@Mod.EventBusSubscriber` / Screen / 每 tick 类时解析内部类型会失败。对策只有 **独立顶层 `.java`**。先例：`ShipLodOccupancySnap`、`NavalFcCicPlot`、`PhysicsTelemetrySnap`、`WorldMapPylonChip`。不要「再编一次碰运气」。
- 内部 `record` 第一次被用到才加载。所以「GPS 之前 FCR 正常、标点后崩/花屏」既可能是 scissor，也可能是 `Painter$Row` 类加载。花屏优先查 scissor；崩端优先查 `$Inner`。
- `RenderLevelStageEvent` 禁止全局 `Tesselator.getInstance()`（Xaero `Already building!`）。用 `FAR_MESH` / `ImmediateMeshGuard`。世界图画船体目前仍在 GUI 里用全局 Tesselator，画完必须 `restoreGuiAfterBlit`；**不要把这套搬进 AFTER_LEVEL**。
- 采样禁止 `Level#getBlockEntity`（会 **新建** BE）。Farmers Delight 篮子 + Central Kitchen 已 NPE 退世界。只读已有 BE，或 `ExistingBlockEntities`。
- FakeLevel / 原理图：先 `VS2ReflectionHelper.isLiveMinecraftLevel()`。
- Mixin 织进 taov/vs 后禁止硬引用 radaraddon 类，改目标 mod 的 ClassLoader 反射。

---

## 6. 并行与交付（本侧习惯）

- 两个 Cursor 会话改同一棵 `D:\5`，**看不见对方聊天**。开工、改共享文件前、`reobfJar` 前都 Read `AGENTS_HANDOFF.md`。发现 `FCR_MAX_SLOTS`、`FAR_MESH`、`PhysicsTelemetrySnap`、`appendRecycleAudit` 等 **不要删**。
- 禁止单方面大改：`RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。
- 本侧尽量不碰：蓝图预览、`FullShipIO.deployKeepItems`、`VS2ShipOps`（除非 bug 就在这）。船坞尺寸不要加上限。
- 改完默认 `reobfJar --offline`，覆盖海猴 + TAOV2 Sea Power 的 `mods\radar-standalone-1.1.0.jar`，删 `1.0.0`。拷完 **只改 HANDOFF 快照那几行 + 追加一条流水**，禁止整文件覆盖。
- 改包形状才 bump `PROTOCOL_VERSION`。只改渲染/LOS/过滤删除：不 bump，但仍要双端同 jar，避免「一端新逻辑一端旧」。
- 用户说「按照你的思路来做」就直接做，少一轮确认。回复用中文：改了什么、jar 是否已部署、要不要重启/入库。
- 不要默认 git commit/push。

---

## 7. 以后再碰到类似问题怎么下手

1. **GUI 缺一块、挖方块才好**：搜该 Screen 绘制路径上所有 `enableScissor`，数 push/pop；有航点/列表才走的分支优先。开局 `RenderSystem.disableScissor()` + blit 后 `restoreGuiAfterBlit()`。
2. **某 BE 吃 tick**：Spark 看 inclusive 调用栈顶，通常是 `getBaseHeight` / `getBlockEntity` / 全表船。先加「已加载跳过生成器」「船坞坐标短路」「IFF 先于 LOS」，不要先降频率掩盖。
3. **船凭空消失**：搜 `deleteShip` / `dropShips` / `getAllShips`。过滤必须用 **船的 claim 维**，不能用「当前玩家所在 Level」。
4. **`$Something` CNF**：抽顶层类，不要加 keep / 再打 jar。
5. 改完按第 6 节部署，并在回复里写清重启范围。
