# VSR-1 AI 船刷出后一块船坞区块看不见（方块在）：诊断 + 补发 + 渲染补丁

- 状态：待审
- 来源：紧急 bug（用户 10-29："瓦尔基里有时候会卡渲染……ai船刷出来的时候可能会有一个区块看不见（但是方块还在）……能打补丁吗"）。10-29 14:05 用户新证据（主会话转达）：**F3+A 没有用，只有重进游戏能恢复**；要求先做诊断指令，按 (a)/(b)/(c) 逐条证实或排除
- 执行：Claude 子会话（本卡）；审查：主会话 Claude
- 准入：能推送 GitHub；本环境无仓库 `libs/`，整包 `reobfJar` 不可用 → 编译证据用临时类路径 javac（第 6 段）
- 基线：`integrate-20261014@f793fb8e` ｜ 分支：`fix/vs-ship-render-heal`
- 部署：本卡不部署、不合整合线、不开 PR
- 相关技术卡：已查技术卡索引，无渲染/区块发送相关卡
- 不许碰：模组网络通道与协议号（ext 仍为 7）、Registry/NBT/SavedData、VS 物理

## 1 目标与玩家可见结果
AI 船刷出后整船可见；若仍缺块，`/radar_client ship_probe` 一次就能说出是哪一类，`/radar_client ship_redraw` 立即恢复（含服务端补发），不用重进。

## 2 已证事实（源码/字节码；版本以整合包为准）
包内版本（`docs/ai/evidence/2026-10-15-ew12/crash-…-client.txt`）：VS `2.3.0-beta.10`（vs-core `1.1.0+cf6990a85d`）、Embeddium `0.3.31`、Oculus、Flywheel 0.6.11、Distant Horizons 2.4.5。源码：VS tag `release/2.3.0-beta.10`；Embeddium 0.3.31 提交 87d1a75a；vs-core impl jar 用 Vineflower 反编译；对真实 jar `javap`。

**F3+A 无效能排除什么**：F3+A = `SodiumWorldRenderer.reload()`，按 Embeddium `ChunkTracker` 的 ready 集重建全部渲染段。所以"段建错/旧网格/排队"即使存在也会被 F3+A 修好 ⇒ 用户缺块的状态不在渲染段里，而在 F3+A 不碰的地方：①客户端根本没这块数据；②Embeddium 认为该块未就绪（ready 集外）；③VS 的船表不列这块。

- (a) **客户端缺数据——机制成立，待实机定位**：VS `ChunkManagement.tickChunkLoading`（beta.10）对每个船区块观察任务先 `server.executeIf(isTickingChunk){ updateChunkTracking(...) }` 延后发送，却**立即** `setExecutedChunkWatchTasks`；vanilla `updateChunkTracking` 在 `player.level() != this.level` 或 holder 为空时什么也不发。一旦这次发送没成，core 已当作"在看"，不会重发，直到重进（或离开再回来）。F3+A 对此无效、重进有效——与新证据一致。
- (b) **冻结 AABB——对地形可见性排除**：vs-core 客户端 delta 处理（`zS$f.invokeSuspend`）先存 `shipAABB`、套 delta、再 `setShipAABB(旧值)`：客户端船 AABB 永远是创建时的值（已证）。但 Embeddium 路径 VS 画船只遍历 `activeChunksSet`，不按 AABB 剔除；只有原版渲染器 `MixinLevelRendererVanilla:118` 按 `renderAABB` 整船剔除（整船，不是一块）。所以 (b) 不是本症状的原因；但**本卡上一版补丁用 `localBounds`（=冻结 AABB）圈区块，会漏掉后长出来的部分——已改为遍历 `activeChunksSet`**。
- (c) **认领/活动表——排除（静态）**：`ShipDataCommon.activeChunksSet` 未标 `@DeltaIgnore`、委托读取（`ShipObjectClient.getActiveChunksSet` → `$$delegate_0`），delta 全量替换，客户端跟随服务端；`isChunkInShipyard` 是纯坐标判断（`ChunkAllocator`，与船是否已到无关）。诊断仍查"有方块但不在活动表/超认领"以防运行时意外。
- Embeddium 未就绪：ready 需 BLOCK|LIGHT 两标志（LIGHT 在 `applyLightData` RETURN 才加）；VS `MixinChunkTracker` 对船坞块免去 3×3 邻居条件。若某块缺 LIGHT 标志就永不建段且 F3+A 无效。补发整块包会重跑 `applyLightData` 补上；`ship_redraw` 也会调 Embeddium 私有 `ChunkTracker.updateMerged` 重算就绪。
- 社区/官方（上一轮）：VS #976（Sodium 下船段优先级最低，官方修复只进 2.4.0+）——beta.10 字节码 `ArrayDeque.addAll` 接队尾已证；它导致"慢/暂时缺"，F3+A 能救，故不是本症状主因，但补丁保留（低成本）。VS #1112（大船部分不渲染，重进恢复，open）症状最接近，官方未给根因。DH #1300、面剔除（MC百科 3973）症状不同。

## 3 设计（已实现）
- **诊断**：`/radar_client ship_probe [半径]`（`client/vsr/ShipRenderProbeClient`，只读）：最近 3 艘船，每个活动区块：客户端有无数据、非空段与方块数、每段 Embeddium 状态（正常/排队/空网格/缺段/未就绪）、是否超出客户端冻结 AABB；外圈 2 块内"有方块但不在活动表"；超认领；给出结论行。`/radar_vsr probe [半径]`（OP，`server/vsr/ShipChunkResendCommands`）：服务端每个活动区块的非空段/方块数与 VS 观察者，是否含你。两边对照即可分 (a)/(c)/未就绪/渲染段。
- **(a) 修复**：`server/vsr/ShipChunkResendServer`（服务端 tick，顶层）：新船（服务端启动时已有的船记为已处理）在 1/3/10 s 把**已加载且非空**的活动区块用原版 `ClientboundLevelChunkWithLightPacket` 发给 VS 记为观察该块的玩家（跳过不同维度的玩家），每船每步 ≤64 块、每 tick ≤2 艘。`/radar_vsr resend [半径≤512]`：任何玩家可用，只发给自己，3 秒冷却、每次 ≤256 块；`/radar_vsr auto on|off`（OP，运行期开关）。客户端 `/radar_client ship_redraw` 在本地重绘后，若服务端命令树里有 `radar_vsr`，用原版命令包发 `radar_vsr resend <半径>`。**不加模组通道，不升协议**。
- **客户端补丁**（修正版）：`ShipRenderHealClient` 改为遍历 `VsPhysics.activeChunks`（新 `vs2/ShipActiveChunksReader`：反射 `forEach(IntBinaryConsumer)` 代理，不假设 VS 键编码）；读不到才退回冻结 AABB。1/3/10 s 标脏、20/40 s 核查；缺段/未就绪走 Embeddium 自身装载/`updateMerged`；日志多了 `missingChunks=`。
- **重建顺序回移**（上一轮，保留）：`MixinEmbeddiumShipRebuildOrder`，VS≥2.4 自动不启用。
- 共用纯 Java 调度 `vsr/ShipRenderHealPlan`（由 client 包移到公共包，新增 `markKnown`）。
- 明确不做：改 VS 客户端 AABB（已证不影响 Embeddium 地形）、全局 allChanged、模组通道/协议、升级 VS。

## 4 验收（不许删改）
- 离线：`python tools/ai/test_vs_render_heal.py` 退出 0（调度、服务端基线、上限、半径、探针四态与降级、活动区块读取、重建顺序模型、源码契约：客户端类只在客户端、服务端/公共类不碰客户端、补发只用原版包且只发观察者/同维度、resend 无 OP 但只发自己+冷却、probe/auto 需 OP、heal 先用活动区块；变异全部被抓）。
- `python tools/ai/workspace.py check` 退出 0。
- 编译：临时类路径 javac 对比基线新增 0 错；注入错误能报出。
- 游戏内（交整合卡）：① 刷 8 艘 AI 船；缺块时先 `/radar_client ship_probe`，把结论行和 `latest.log` 的 `[VSR]` 行贴回卡；OP 再跑 `/radar_vsr probe` 对照；② `/radar_client ship_redraw` 后立即恢复（看 `[VSR] resend ship … chunks=`）；③ 刷船后日志有 `[VSR] resend ship <id> … pass=1..3`；④ 帧率与网络无明显影响；⑤ `/radar_vsr auto off` 对照能否复现。

## 5 自检
- [x] 已推送：`fix/vs-ship-render-heal@2032233b`
- [x] 编译通过（替代法，非整包）：第 6 段
- [x] `test_vs_render_heal.py` 通过；变异 42/42 被抓
- [x] 回归：变异"heal 退回冻结 AABB"、"补发给所有玩家/跨维度/启动时全补"、"重建顺序留队尾"均被抓
- [x] 无吞异常（tick、探针、读取器、前移各 warn 一次带堆栈）；静态状态：客户端换世界 `reset`，服务端 `ServerStoppedEvent` 清理
- [x] 协议 / 存档键 / 注册 ID：未改（新客户端配置文件、语言键 3 个、服务端命令 `/radar_vsr`）
- [x] 共享文件：`RadarAddonMod`（客户端分支 4 行）、`RadarMixinPlugin`（门控 7 行）、`mixins.radaraddon.json`（1 行）、`VsPhysics`（+3 个方法）

## 6 结果
- **编译通过（替代法）**：临时 ForgeGradle 6 工程取 Forge 1.20.1-47.2.0 official、VS `valkyrienskies-120-forge:2.3.0-beta.10`、core api、Embeddium 0.3.31 共 104 个 jar；JDK 17.0.21 `javac --release 17 -sourcepath src/main/java -XDshould-stop.ifError=FLOW` 编全部新/改文件：基线 `f793fb8e` 5728 条 = 本分支 5728 条，按"文件+消息"diff 为空（均为缺本地 `libs/`）；新/改文件 0 错。向客户端/公共/服务端新文件注入 7 处错误全部报出。
- **替身通过**：`test_vs_render_heal.py` 全过（Java 探针 6 组 + 契约 + 变异 42/42）。
- **运行待验**：是否真是 (a)（看 probe 结论）、补发后是否恢复、mixin 应用顺序、帧率/带宽。整包 `reobfJar` 交 Grok。
- 提交：第一轮 `7af1f8a8`/`099190f8`；本轮代码 `2032233b`，本行为随后的文档补记。

## 7 风险与未知（推测，未实机证实）
- 根因仍未实机定位：(a) 的触发机制（延后发送失败而 core 已标记）是源码推断；用户场景是否满足 `player.level() != level` 或 holder 为空，要 probe 结果确认。若 probe 显示客户端数据、就绪、活动表都正常而仍不可见，需再查（Oculus 阴影/DH 叠加等），带证据回卡。
- 补发会让客户端重建该块的方块实体（CBC/Create 渲染状态复位一次），只对新船 3 次和手动触发。
- 重建顺序前移让远处船段先于近处地形；段数有上限。
- 无效试法：只定时 `setSectionDirty`（排队段不提升；且 F3+A 已证无效，说明渲染段不是主因）；用客户端 `localBounds` 圈区块（冻结 AABB，漏后长部分）；关面剔除（治某些面透明）。

## 8 审查结论
（审查者填）
