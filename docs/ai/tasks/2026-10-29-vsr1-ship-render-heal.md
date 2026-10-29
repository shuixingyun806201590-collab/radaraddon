# VSR-1 AI 船刷出后船坞区块不显示（方块在、看不见）：客户端补丁

- 状态：待审
- 来源：紧急 bug（用户 10-29："瓦尔基里有时候会卡渲染……ai船刷出来的时候可能会有一个区块看不见（但是方块还在）……能打补丁吗"；F3+A 可临时恢复；用户追加"再查查社区讨论和官方是怎么说的"）
- 执行：Claude 子会话（本卡）；审查：主会话 Claude
- 准入：能推送 GitHub；本环境无仓库 `libs/`，整包 `reobfJar` 不可用 → 编译证据用临时类路径 javac（第 6 段）
- 基线：`integrate-20261014@f793fb8e` ｜ 分支：`fix/vs-ship-render-heal`
- 部署：本卡不部署、不合整合线、不开 PR
- 相关技术卡：已查技术卡索引，无渲染相关卡（TK-001/004 只涉船坞坐标的服务端换算）
- 不许碰：服务端、任何网络通道协议、Registry/NBT/SavedData、VS 物理

## 1 目标与玩家可见结果
AI 船刷出后整船都能看见；若仍缺块，日志里有 `[VSR] heal ship …`，随后恢复；`/radar_client ship_redraw` 立刻重建附近船；F3+A 照常可用。

## 2 已证事实（源码/字节码，版本以整合包为准）
包内版本（`docs/ai/evidence/2026-10-15-ew12/crash-…-client.txt`）：VS `2.3.0-beta.10`、Embeddium `0.3.31`、Embeddium++ 1.2.13、Oculus、Flywheel 0.6.11、Distant Horizons 2.4.5。源码：VS tag `release/2.3.0-beta.10`（a661b633）；Embeddium 0.3.31 提交 87d1a75a；并对真实 jar 做 `javap`。

1. **官方承认的缺陷**：VS issue #976（StewStrong，2024-09，open）"In sodium ships take a long time to render because their chunks have the lowest priority"。官方修复提交 Bunting_chj 2025-10：2d3296d1 / 3e7b4bcf（"Instead of adding ship chunks to the last of rebuild task, adds them to the first"）/ c238b7fb（船段与世界段一起按距离排序），并补 `MixinRenderSection` 船段距离换算。**只进 VS 2.4.0（2025-12-24）及以后；2.3.0-beta.10/11/12 都没有**（`git merge-base --is-ancestor` 核过）。
2. beta.10 jar 字节码：`mod_compat/sodium/MixinRenderSectionManager.afterIterateChunks` 用 `ArrayDeque.addAll` 把每艘船的重建列表**接到队尾**；类里无 `getSquaredDistance`；sodium 段 mixin 只有 ChunkTracker/DefaultChunkRenderer/RenderSectionManager/SodiumWorldRenderer 四个。
3. Embeddium 0.3.31 `RenderSectionManager.updateChunks`：IMPORTANT_REBUILD/IMPORTANT_SORT 阻塞全量；REBUILD 再 INITIAL_BUILD 共用 `builder.getSchedulingBudget()`（线程数×每线程上限−已排队）。世界段一直有活时，队尾的船段每帧都排不到。
4. `ChunkUpdateType.getPromotionUpdateType(INITIAL_BUILD, REBUILD)` 返回 null：对"已排队未构建"的段调用普通 `setSectionDirty`（非 important）**什么也不改**。所以单纯定时标脏救不了排队饿死的段；必须改队列顺序（或 important 阻塞重建）。
5. F3+A = `SodiumWorldRenderer.reload()`：销毁并新建 RenderSectionManager，按 ChunkTracker 的 ready 集重建全部段（全部 INITIAL_BUILD）。能恢复 ⇒ 方块数据与 ready 状态都在，缺的是渲染段状态（未建/旧网格/队列），与"方块在、看不见"一致。
6. 相关但不同的官方/社区条目：VS #1112（大船部分不渲染，重进恢复，open；成员 2025-12 指向 #976）；VS 4e253440"跨维度传送后船有时不渲染"（beta.11 修，DIM-1 战役维度相关）；VS #1300（DH LOD 渐隐盖住船，距离相关，F3+A 不治，open）；VS wiki / MC百科 3973：面剔除导致**某些面**透明、方块实体距离剔除（症状不同；本模组已有 `MixinEmbeddiumShipFaceCulling`）。

## 3 设计（已实现）
- `mixin/embeddium/MixinEmbeddiumShipRebuildOrder`（client，priority 2000 > VS 默认 1000，`createTerrainRenderList` TAIL）→ `client/embeddium/ShipRebuildOrder.apply`：VS 合并后，把船坞段稳定前移到每个重建队列队首（官方 2.4.0 修复的回移；我们用"前移"而非按距离排序，避免每帧做船体变换）。`RadarMixinPlugin`：Embeddium 在、VS 的 sodium mixin 在、且该类**不含** `getSquaredDistance`（即 VS < 2.4）才启用。
- `client/vsr/ShipRenderHealClient`（顶层、`Dist.CLIENT`，ClientTickEvent END）：每 10 tick 用 `VsPhysics.allShips` 对比船表（先 `VsPhysics.isLiveLevel`），新船在 1 s/3 s/10 s 对船坞 AABB 内**已加载且非空**段调 `LevelRenderer.setSectionDirty`；20 s/40 s 只核查（Embeddium 时）：缺段（ready 但无段 / 未 ready）→ Embeddium 自身装载路径补段；空网格（已建、flags=0、无待办、方块非空）→ 标脏；排队无任务 → 只计 `pending=`。上限：每 tick ≤2 艘、每艘每步 ≤512 段、核查补救最多 2 次、船表 ≤256。
- `client/vsr/EmbeddiumSectionProbe`：纯反射（签名对 0.3.31 jar 核过），缺 Embeddium → info 一次并只用 setSectionDirty；签名不符 → warn 一次带堆栈后降级。
- `ShipRenderHealCommands`：`/radar_client ship_redraw [半径=128，1..2048]`，客户端指令、无 OP、不发包。
- `ShipRenderHealConfig`（`radaraddon-vsr-client.toml`）：`autoHeal`/`repairMissing`/`rebuildOrder`/`logHeals` 默认全开；`RadarAddonMod` 客户端分支注册。日志 `[VSR] heal ship <id> sections=<n> pass=<k>`（k=1..5，0=手动），每分钟 ≤40 行。
- 明确不做：全局 allChanged、important 阻塞重建、服务端/网络/存档改动、升级 VS（VS wiki：用 Create 0.5.1j 时推荐 beta.10，包内正是 0.5.1j；2.4 分支已并入 Create 6 兼容）。

## 4 验收（不许删改）
- 离线：`python tools/ai/test_vs_render_heal.py` 退出 0：调度三次+两次核查、只对新船、每 tick 上限、手动半径、段盒夹取、核查只标异常段、探针四态与缺 Embeddium/签名不符降级、队列前移与"无补丁饿死/有补丁建出"模型、源码契约（顶层类、仅客户端、无网络/服务端/注册、VS 走 VsPhysics、不吞异常、插件门控、mixin 优先级）；变异必须全部被抓。
- `python tools/ai/workspace.py check` 退出 0。
- 编译：临时类路径 javac 对比基线新增 0 错，新文件 0 错；注入错误能报出。
- 游戏内（交整合卡）：① 刷 8 艘 AI 船，边开船边看，不再缺块；② 若缺块，`latest.log` 有 `[VSR] Embeddium section probe ready` 和 `[VSR] heal ship`，随后恢复；记下是否有 `pending=`/`recreatedChunks=`；③ `/radar_client ship_redraw` 后立刻恢复；④ F3+A 仍可用；⑤ F3 帧率无明显下降；⑥ `rebuildOrder=false` 对照能否复现缺块。

## 5 自检
- [x] 已推送：`fix/vs-ship-render-heal@7af1f8a8`
- [x] 编译通过（替代法，非整包）：第 6 段
- [x] `test_vs_render_heal.py` 通过；变异 28/28 被抓
- [x] 回归：OrderProbe 在"无补丁"模型上复现饿死（`starvation reproduced without backport`），变异"船段留队尾"被抓
- [x] 无吞异常（tick/探针/前移各 warn 一次带堆栈）；静态状态换世界/退出时 `PLAN.reset()`
- [x] 协议 / 存档键 / 注册 ID：未改（只加客户端配置文件与语言键 `commands.radaraddon.ship_redraw`）
- [x] 共享文件：`RadarAddonMod`（客户端分支 4 行）、`RadarMixinPlugin`（门控 7 行）、`mixins.radaraddon.json`（1 行）

## 6 结果
- **编译通过（替代法）**：临时 ForgeGradle 6 工程取 Forge 1.20.1-47.2.0 official、VS `valkyrienskies-120-forge:2.3.0-beta.10`、core api、Embeddium 0.3.31（modrinth maven）共 104 个 jar；JDK 17.0.21 `javac --release 17 -sourcepath src/main/java -XDshould-stop.ifError=FLOW`：基线 `f793fb8e` 5728 条 = 本分支 5728 条，按"文件+消息"diff 为空（均为缺本地 `libs/`：Create/CBC 等）；新/改文件 0 错。向 `ShipRenderHealClient`、`EmbeddiumSectionProbe`、`MixinEmbeddiumShipRebuildOrder` 各注入一错均报出。
- **替身通过**：`test_vs_render_heal.py` 全过（Java 探针 4 组 + 契约 + 变异 28/28）。
- **运行待验**：mixin 实际应用顺序（需在 latest.log 看到无 mixin 报错、补丁命中日志）、真实缺块是否消失、帧率。整包 `reobfJar` 交 Grok。
- 提交：代码 `7af1f8a8`（`fix/vs-ship-render-heal`），本行为随后的文档补记。

## 7 风险与未知（推测，未实机证实）
- 根因判断：**已证**的是 beta.10 船段排队尾 + 预算共享 + 非 important 标脏不提升；**推测**的是用户场景里世界段一直有活（开船/加载地形/海战方块更新）导致"长期"饿死。若前移后仍缺块且日志无 `pending=`，说明另有原因（看 `recreatedChunks=` 与 EMPTY_MESH 补救是否命中）。
- 前移会让远处 AI 船段先于近处地形建；段数有上限且建完即出队，预期影响小。
- 未 ready 补救调用 Embeddium 私有 `ChunkTracker.updateMerged`（幂等，VS 的 MixinChunkTracker 在其中处理船坞块）。
- 无效试法：只定时 `setSectionDirty`（对 INITIAL_BUILD 排队段无效，见第 2 段 4）；关面剔除（治的是"面透明"，不是整块缺）。

## 8 审查结论
（审查者填）
