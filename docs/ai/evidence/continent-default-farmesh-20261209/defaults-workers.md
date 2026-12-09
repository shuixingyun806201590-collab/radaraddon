# 默认大陆、生命周期与异步地形采样验证

日期：2026-12-09。源码基线：`fix/airborne-near-contact-display-20261209@f2c5e683aeba49a0005c8bf4c8e6d51cd4535ea8`。本文件记录默认启用/生命周期/Ammo/ShipDepth 范围；FarMesh 的网格、缓存与网络验证另见主任务卡。执行范围已冻结，独立审查发现的必修项除外。

## 实际改动

- 在 Minecraft 1.20.1 `MinecraftServer.configurePackRepository` / `m_246048_` 的入参处应用默认选择，早于数据包资源和世界生成注册表加载。两套内置包保持可发现、非强制；未选择且未禁用时默认加入 TERR-2。保存的 TERR-1、明确 disabled、安全模式均保留。`-Dradaraddon.zoneTerrainPack=false` 只抑制默认加入，不移除旧存档已经启用的地形包；`terr1` 保留旧启动器的缺省偏好。两种地形包同时选中明确报错。
- `ZoneTerrainEvents`/`ContinentTerrainEvents` 在启动阶段准备输入；超平坦/非噪声主世界明确发布无地形输入。噪声预设也必须在真实 `finalDensity` 树中含 `ContinentField.Role.FINAL`，才能启用 TERR-2 guide 和河水/填缝 feature，避免仅安装数据包就往第三方预设填河。
- 未改变大陆算法、guide 文件格式或旧区块。未知 guide 版本、与 zone 的种子/多边形不匹配、构建失败，停止本次世界生成；损坏文件沿既有规则在内存确定性重建并保留原文件。写盘失败保持已构建输入并 WARN，不退回另一种地形。
- 新增不可变 `TerrainWorldSnapshot` 和按线程嵌套的 `TerrainWorldScope`。两个全局地形 getter 优先读当前线程绑定，明确的 null 输入不回退到别的世界；作业前后检查当前身份。owner 为弱引用，不通过 detached sampler 保留整个服务器/Level。旧 `capture(owner, seed)` / `isCurrent(owner, seed)` API 保留，新增无参 `isCurrent()`。guide 稳定 CRC 在启动发布时流式计算一次，不在请求 tick 重读 24 MB guide。
- Ammo router 额外只接受 `ZoneFieldFunction` 和 `ContinentField` 两个精确生产类；需要匹配主世界的当前 snapshot，TERR-2 还需 guide。其全部子节点仍检查，未知第三方函数保持拒绝。列工作线程连同首次 `RandomState` 构造绑定同一 snapshot，过期前后均返回原来的 `Integer.MIN_VALUE`/UNKNOWN。
- ShipDepth 从通过审查的 `AmmoVanillaHeightColumn.terrainSnapshot()` 取同一输入；worker 的生成器构造和整列计算均绑定，过期或 capture 已被 forget 则返回 NaN。保持旧构造 overload，没有改导弹制导或 base-height 服务调度策略。
- 验收追加的 `DhGroundFine` 窄河水位载荷：在已有 adaptive 边中点上携带可选 `waterX`/`waterZ`（各 72 short），保留原构造入口。编解码只写已有采样边，最多 288 字节水位及 1 字节存在标志；未采边恢复为 NO_WATER。没有新增密度采样、subWater 或修改细分规则。网络/磁盘仍通过现有 Fine codec 入口调用，统一纳入本次协议/缓存升级。

主要源码：`worldgen/zone/TerrainPackPolicy.java`、`TerrainPackSelection.java`、`TerrainWorldSnapshot.java`、`TerrainWorldScope.java`，`mixin/MixinMinecraftServerTerrainPacks.java`，两套 `*TerrainSetup`/`*TerrainEvents`/getter，`worldgen/continent/ContinentRouterReview.java`，`munition/terrain/AmmoVanillaHeightCapture.java`、`AmmoDensityReview.java`、`AmmoVanillaHeightColumn.java`，`ai/ship/ShipDepthCapture.java`、`ShipDepthWorker.java`。

## 已执行验证

工作目录：`/workspace/scratch/9486b68cb995/radaraddon-continent`。

| 命令/入口 | 实际结果 | 能证明的范围 |
|---|---|---|
| `python tools/ai/test_terrain_defaults.py` | `TerrainDefaultsCheck PASS 45 checks` | 实际纯 Java 策略、实际 ZoneDistanceTable/ContinentGuide/snapshot/scope/getter；默认、禁用、旧包、安全模式、同种子换世界、并发固定输入、scope 清理与防御复制。弱引用及 CRC 增量后已复跑。 |
| `python tools/ai/test_terrain_pack_hook.py` | `TerrainPackHookCheck PASS 8 API-fixture checks (not game weaving)` | 实际 adapter/mixin handler 的编译与反射参数转交；Minecraft/注解边界为最小 fixture，不能作为真实注入证据。 |
| 独立审查 `TerrainPackApiReview` | `REAL_MC_API_RESULT checks=9 failed=0` | 真实 Mojang 1.20.1 映射类 + Sponge Mixin 0.8.5 API 编译/handler 调用；实际描述符、DataPackConfig API、默认/禁用/旧包/异常透传。不是 Forge ModLauncher 启动。 |
| `python tools/ai/test_terrain_workers.py /workspace/scratch/9486b68cb995/continent-real-runtime` | `TerrainWorkerCheck PASS 65 real-Minecraft router/ship-worker checks; columns=22` | 实际 Ammo router visitor、startup FINAL 判定、实际 ShipDepth 队列/worker、真实噪声生成器与 RandomState。清空 raw globals 后，22 个河/山 SEA_FLOOR/AIR 列仍逐列等于官方 getBaseHeight；过期/forget 为 NaN。 |
| 独立审查 `ContinentProductionReview` | `REAL_PRODUCTION_RESULT checks=2526 failed=0`；`detached_columns=48` | 在该轮源码上的 FarMesh bridge/指纹与实际 Ammo 列核对：272 河列、264 高水位河列、80 岸列、42 个高于 y255 的山列（最高 y294），48 detached Ammo 列与真实生成器相同。独立报告覆盖范围不冒充完整游戏运行。 |
| `python tools/ai/test_fine_water_codec.py` | `DhGroundFineCodecCheck PASS 26 production-codec checks; max_edge_water_bytes=288` | 实际生产 Fine/Tile 等纯类；空载荷、稀疏/邻接环/全边、高水位/负水位/已知干、只传已采边、构造长度边界、精确记录长度、非法标志和截断。无 Minecraft/网络 fixture；包与磁盘集成验证另由 FarMesh 审查覆盖。 |

本环境为 OpenJDK 21 runtime image，缺少 `ct.sym`，`--release 17` 不可用。以上编译使用 `-source 17 -target 17`；没有据此声称已检查完整 Java 17 平台 API。实际 Minecraft API 使用校验后的 Mojang 1.20.1 server 与官方 mappings 映射 jar，以及其 29 个原装依赖。

`test_terrain_workers.py` 唯一外部边界 fixture 是 `VS2ReflectionHelper.isLiveMinecraftLevel`，在此测试恒为 false：测试没有实例化 live `ServerLevel`，也没有伪造 live capture 成功。实际 `AmmoVanillaHeightCapture` 的 router 门禁、实际 ShipDepth 生产 worker、全部 Minecraft 生成器/密度计算均参与运行；未知测试密度只用于验证拒绝，不用作地形真值。

## 输出证据

- [defaults-workers-output.txt](defaults-workers-output.txt)：本会话工具实际返回的成功输出保留副本，含命令；为保留记录没有重复运行不变测试。
- [defaults-real-api.txt](defaults-real-api.txt)：独立实际 API 日志，复制自运行目录 `continent-real-runtime/api-review.log`。
- [defaults-production-columns.txt](defaults-production-columns.txt)：独立实际生成器日志，复制自 `continent-real-runtime/production-review.log`。
- [fine-water-codec.txt](fine-water-codec.txt)：追加细分边水位 codec 的实际运行输出，命令见上表。
- 测试源码：`tools/ai/terrain-defaults/TerrainDefaultsCheck.java`、`TerrainWorkerCheck.java`；独立源码在 `tools/ai/continent_farmesh_review/`。

## 尚未运行 / 实际限制

Windows 整包 Gradle `reobfJar --offline`、sealCores、真实 Forge ModLauncher 注入、用户存档、服务器/客户端实机飞行均未运行，本会话没有部署到游戏或修改用户存档。Mojang 原装类上的 API/计算验证不能替代这些验收。

默认启用不会重写已经生成的岛屿区块；旧区块与新生成地形的处理仍由 Minecraft 原有存档/区块行为决定。本次给 FarMesh、Ammo detached 列、ShipDepth 等指定异步消费者增加了显式绑定，未宣称已将所有第三方 DH 后台任务改造成世界快照任务。数据包/地形变更需要重新启动世界，`/campaign enable` 仍只控制战役。
