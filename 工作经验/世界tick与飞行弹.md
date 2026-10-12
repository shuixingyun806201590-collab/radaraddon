# 世界 tick / CBC·TAOV 飞行弹：开发经验

写给结档后续 agent。崩端、HANDOFF、部署流程见同目录 [`远距加固会话.md`](远距加固会话.md)；LOS / 工业维见 [`机载FCR-世界图-性能与GUI.md`](机载FCR-世界图-性能与GUI.md)。本文只记 **2026-09-02 本会话** 踩过、证过、**已经回滚过一次** 的坑。

产物 `radar-standalone-1.2.0.jar`。写本文时钉世界已整段回滚。协议 **292**（未因这些修 bump）。海猴 + TAOV2 Sea Power 都要覆盖。

本会话职责仍是加固侧：尽量不改蓝图预览、`FullShipIO.deployKeepItems`、`VS2ShipOps`、`NukeSpectacleRenderer`/`FAR_MESH`。对方符号勿删：`KineticPropagatorGuard`、`scanLandVls`、`MissileFuelerItemHandler`、`FCR_MAX_SLOTS`、`WorldMapShips.paintPlanar`。

---

## 1. 用户怎么描述卡顿 vs 弹消失

| 玩家原话 | 先查 | 不要先改 |
|----------|------|----------|
| 「世界 tick 超长时间卡顿」+ Spark + `latest.log` | 看 **Can't keep up 秒数**（60s+）和炮弹坐标是不是千万级船坞；再看 Spark **max MSPT** vs 中位 | 不要一上来给 CBC/鱼雷关 `vs$shouldDrag` 或 `discard` |
| Spark TPS 13、中位 MSPT 50ms、max 3.7s | 中位是常态负载；max / 日志 68s 才是「超长卡」 | 不要用注油机 1.6ms 解释 68 秒 |
| 「大炮鱼雷开火后全部消失」 | **立刻怀疑刚部署的飞行弹钉世界 / WorldEntityHandler / 船坞 discard** | 不要再加一层「救援」；先回滚 |

回复仍要：改了玩家能感到的哪块、jar 拷了没有、要不要双端重启、要不要入库。这类修 **不用入库**，必须同 jar 重启。

「按照你的思路来做」= 直接做。不要默认 git commit。

---

## 2. 先分清三份剖面（同一次专用服）

2026-09-02 约 11:32–11:49 专用服（Windows，日志路径常是 `d:\latest.log` 或 `C:\Minecraft\The Adventure of Valkyriens v2.2`，**不是**海猴 mods）：

| 源 | 链 | 说明 |
|----|----|------|
| Spark | https://spark.lucko.me/6yqN6UKFfD | 采样期 TPS 13、中位 MSPT 54ms、**max 3710ms**。树经常要等下载完才能展开。 |
| Observable | https://observable.tas.sh/p/b0b56 | 实体/BE 分项。主世界约 **25600** 条。 |
| `latest.log` | `Can't keep up!` 67899ms / 79727ms | 炮弹 `FC/FLY` 在千万坐标；VS `Collision box is too big` 混船坞 X 和世界 Z；C2ME `Saving oversized chunk`；VS `Too many physics frames` |

**68 秒卡死 ≠ 45ms 常态 world tick。** 前者是弹药坐标触发区块生成；后者是船上 BE + 实体数量。

Observable 当时热点（不要记错锅）：

| 谁 | μs/t | 坐标性质 | 能不能动 |
|----|------|----------|----------|
| `taov_core:ai_big_cannon_controller` | ~8454 | 船坞（船 BE 正常） | TAOV，本模组 mixin 只做竞技场过滤，不要当卡死元凶去 discard 炮弹 |
| `radaraddon:search_radar` | ~5674 | **世界** (796, 68, 12224) | 地形采样；不是 68s 卡死 |
| 大量 `create:mechanical_arm` | ~600 各 | 船坞 | Create，别顺手砍 |
| `cbcmoreshells:normal_ap_shell` | 78 | **千万级混坐标** | 这是卡死线索，**不是**「弹不该存在」 |
| `radaraddon:missile_fueler` | 51（修完后） | 船坞 | 修前空清单每 tick 96 格扫 BE |

专用服 mods 里出现过 `radar-standalone-1.2.0 (1).jar` 这类带空格副本。只留一份正式 `radar-standalone-1.2.0.jar`。拷之前确认真实 mods 目录；PowerShell 列中文目录会乱码。

海猴 `mods` 里若同时有 `1.1.0` 和 `1.2.0`，Forge **双加载**。只留一份 `radar-standalone-1.2.0.jar`，把 `1.0.0` / `1.1.0` / `1.2.0 (1).jar` 全删。

---

## 3. 禁止再做：把 CBC / TAOV 炮弹鱼雷「钉出船坞」

**2026-09-02 20:06 部署后，船上 CBC 大炮和 TAOV 鱼雷开火即消失。21:04 已整段回滚。禁止加回。**

### 3.1 为什么看起来像 bug、其实是 VS 正常路径

船上开炮时实体经常**先出现在船坞坐标**（千万级），VS 默认 `vs$shouldDrag=true` 把它们挂在船体 section 里飞。这是 CBC + VS 能打中船的方式。

日志里 `FC/SPAWN` 在世界海面、随后 `FC/FLY` / `LEAVE` 跑到 `(1.2e7, …, -2.3e7)`，说明弹被拖进船坞——对 CBC 炮弹这是预期，不是「丢了要杀掉」。

### 3.2 20:06 具体做了什么（不要恢复）

已删除 / 已撤回，**勿加回**：

- `MixinProjectileShipyardPin`（`Projectile` 上 `vs$shouldDrag=false` + `setPos` 钉世界 + tick `rescueOrDiscard`）
- `BreadMissileVsSafety.shouldPinWorldPos` / `looksLikeShipyardPos` / `rescueOrDiscardShipyardMunition`
- `handlePinnedSetPos` 扩大到所有 CBC `AbstractCannonProjectile` 和名字含 torpedo/shell 的弹
- `pairMunitionWorldHandlers` 给 **CBC / CBCMS / TAOV** 实体类型 `WorldEntityHandler`

这些组合的效果：

1. 出膛 `setPos` 进船坞被拒 → 弹停在错误坐标或 0
2. tick 3 后 `|x|/|z|>1e6` 或官方船坞 chunk → **`entity.discard()`** → 玩家看到「开火消失」
3. `WorldEntityHandler` 让 CBC 不再走船体碰撞空间 → 打船/出膛表现全坏

### 3.3 回滚后还允许钉谁

只钉 **radaraddon 自己的 chunkload 武器**（标签 + `WeaponFlightChunkSupport.isChunkloadWeapon`）：面包导弹、航弹、本模组鱼雷/火箭、`cbcmoreshells.munitions.dual_cannon`（旧例外，为挂票）。

`isChunkloadWeapon` **明确排除** 名里带 `shell` / `cannon` / `autocannon` 的类型（dual_cannon 类名除外）。**不要**为了卡顿把 CBC 大炮弹加进钉世界。

权威现状：

- `MixinAbstractArrowMunitionLife.vs$shouldDrag` = `!isChunkloadWeapon`
- `handlePinnedSetPos` 开头同样 `isChunkloadWeapon`，且 `tickCount>0` 才拒船坞 `setPos`
- `pairMunitionWorldHandlers` **只 pair `radaraddon:` 命名空间**
- `OrdinanceMissileEntity` 自己 `vs$shouldDrag(){return false}` + `setPos` 变换——那是本模组弹道弹，不要套到 CBC

### 3.4 真要治 68s 卡死，不能走 discard

卡死链是：弹在船坞坐标 → RPL/`getChunk` / C2ME 在千万格生成或存超大区块 → `getEntities` AABB 跨船坞和世界 → 物理队列堆积。

可考虑的方向（**本会话没做成，且用户已因消失否决钉弹**）：

- 限频 / 默认关 `FireControlDiagLog`（已做，见 §5）
- 不要对船坞坐标 `getChunk` / 挂世界票（`WeaponFlightChunkSupport.holdAt` 已跳过 `|xz|>3e7` 和船坞 claim）
- 搜索雷达地形网格、TAOV AI 炮（不是炮弹实体）

**禁止**：对 CBC/TAOV 飞行弹 `discard`、全面 `vs$shouldDrag=false`、给它们 `WorldEntityHandler`。

---

## 4. 注油机（保留）

Spark 上一版 `radaraddon:missile_fueler` 曾 1591 μs/t（陆地）/ 447 μs/t（船坞）。根因：`cells.isEmpty()` 时**每 tick** 96 格 `LaserPodRackScan.classify` 全部 BE + 组装件。

已修（`MissileFuelerBlockEntity`，**保留 `scanLandVls` 名字**）：有目标 40 tick、空 80 tick 扫一次；陆地只认垂发 1/2/3 和油箱；邻居 FE/流体缓存；不 `getBlockEntity`。

不要为了再挤 tick 改回全 BE `classify`。不要改 `LaserPodRackScan.scan`（共享文件）。

---

## 5. 火控诊断日志（保留默认关）

`FireControlDiagLog.enabled` **默认 false**。交火时 `FC/FLY` 每 10 tick 打 `latest.log` + 每 8 行 flush，本身就能拖主线程。

需要时 `/fclog on`。FLY/PROBE **不要**镜像进 latest.log（即使打开也只写 `logs/radaraddon/firecontrol_*.log`）。`D:\5\debug\shelltrace.jsonl` 是开发机路径，专用服上会失败，不要当功能依赖。

这与炮弹消失无关，回滚飞行弹时**不要**把默认重新改回 `true`。

---

## 6. 本会话其它已落地、不要回退

| 项 | 现状 | 备注 |
|----|------|------|
| 模块化弹装药 | `OrdinanceLaunch.HE_PER_FILLER=6`，`TaovHeBlast.MAX_SHELL_POWER=40` | 公式 `14 + 油箱×8 + 装药×6`，clamp 4–40；毒气/集束/凝固走 `yieldOf`/`NBT_AI_HE` |
| Create 传动 | `KineticPropagatorGuard` 只拦 A→…→A 真环 | **对方符号**，18:21 那版误伤「同一块再进」导致整服轴不传力 |
| 协议 | **292** | 包形状没变就不要 bump |

---

## 7. 构建与双包（漏一步玩家测到旧包）

```
GRADLE_USER_HOME=C:\Users\3k9s\.gradle
JAVA_TOOL_OPTIONS=-Xmx1024m
cd /d D:\5
gradlew.bat reobfJar --offline
```

覆盖：

- `...\大冒险海权论V2.3 海猴V1.0\mods\radar-standalone-1.2.0.jar`
- `...\TAOV2 Sea Power\mods\radar-standalone-1.2.0.jar`

专用服若在别的盘（`C:\Minecraft\...`），**海猴覆盖救不了那台服**。回复里写明。

改完立刻写 `AGENTS_HANDOFF.md` 快照 + 追加流水。发现对方符号不要删。

---

## 8. 新会话开工检查（飞行弹 / 卡顿）

1. 用户说炮弹/鱼雷消失 → 先 `git`/读 `handlePinnedSetPos` 和 `pairMunitionWorldHandlers`，有没有又 pair 了 CBC/TAOV、有没有 `discard` 船坞坐标弹。有 → 回滚，不要「修救援」。
2. 用户丢 Spark + latest.log → 先分 60s 卡死 vs 50ms 常态；炮弹坐标是不是千万级。
3. mods 里是否两份 radar jar（1.1.0 + 1.2.0）。只留 `1.2.0`。
4. 专用服 jar 时间戳是不是刚打的 `1.2.0`。
5. 想优化雷达 tick：LOS 跳过船坞坐标、已加载柱用 heightmap（见机载 FCR 文），不要动 CBC 实体处理器。
)
