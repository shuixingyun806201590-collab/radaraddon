# AI 运行性能：四项复核与修复

- 执行/构建：Codex；独立审查待安排，运行待验。
- 用户目标：仅聚焦截图的四项运行性能问题；减少重复检查，集中修改，不每次构建。
- 基线：fix/ai-runtime-perf-20261203，自 cf9c5b88b；当前安装包 commit=6419ada3469d、dirty=false，四项相关类均存在。
- 隔离目录：D:/CodexBuilds/radar-ai-perf-1203。旧 BVR 目录及未提交修改原样保留。
- 本轮文件范围：AiPilotTickets/AiFarKeep、CampaignTerrain/AirHeightAhead、TAOV avoided-structure mixin、CampaignBodies/PoolPurge，以及对应测试与本卡；按实际根因缩小修改范围。

## 必须覆盖
1. PERF-3：我方 TAOV 假玩家不挂视距票；真人/野生 AI 不受误伤，维度、释放、重新认领正确。
2. PERF-2b/PERF-4：飞机探地形不因未加载块同步等待；核对异步预取、缓存、失败回退与地形票成本。
3. TAOV 刷船：保护结构查询不等待区块；未知不能当作安全；刷船节奏不叠加尖峰。不能把单次造船本身的成本宣称已消除。
4. PERF-PHYS：正式名称空间中 keepCampaign 生效，不因 OUT_OF_RANGE 反复回收重刷；池中战役大船清理不误删玩家/野生 AI。

## 证据及完成标准
- 逐条跟踪真实生产入口和安装版字节码；旧任务卡的未编译状态仅作历史记录。
- 有新漏洞才改；针对实际根因的反例应在旧代码失败、新代码通过。合并做一次必要构建与封存检查。
- 最终仍需同场景运行证据：区块票、主线程耗时、刷船尖峰、回收记录和物理帧。离线通过不能代替实测。
- 无运行实例时先完成可独立完成的代码/验证工作，不声称已改善实际 FPS/TPS。

## 当前核对
- 实际安装 early-warning-0.1.7.0.jar 含 AiPilotTickets、AirHeightAhead、MixinTaovAvoidedStructureNoBlock、CampaignPoolPurge。
- 安装包 build.properties：commit=6419ada3469d，built=2026-12-02T11:38:18.114738200Z，dirty=false。
- 已修复下述两个遗漏分支；尚未打包或部署。未发现运行中的 Java 游戏进程。

## 原任务依据
- 2026-10-28-perf3-ai-pilot-tickets.md
- 2026-11-03-perf2-spark-hotspots.md
- 2026-11-08-perf4-sync-chunk-loads.md
- 2026-10-30-perf2-terrain-taov-spawn.md
- 2026-11-06-perf-ship-phys.md（第二轮证据修正：物理线程主要等待主线程，不可只归咎碰撞）

## 2026-12-03 首轮实证与修复

### 1 假玩家视距票
- 当前安装包含原 PERF-3，14 项原检查通过。已核对 C2ME notickvd 的玩家源由 DistanceManager 的玩家进入/离开路径维护。
- 新反例：CampaignShell.enter 释放 AiFarKeep 票；原 AiPilotTickets 必须 holdsChunksFor 为真才跳过，因此静态壳重新获得假玩家视距圈。仅开启 shell 模式时触发，不能称默认场景已复现。
- 修复：只对本维度 CampaignShell.isShell 确认的船补充跳过；实体飞机仍要求原所有权/跟随票条件；不改变 holdsChunksFor。
- test_ai_pilot_shell_tickets.py：旧源码在静态壳反例失败；新源码 12 场景通过（真人/野生/跨世界/失去租约/释放静态壳/假世界等）；去掉分支的变异失败。原 test_perf3_pilot_tickets 再验 14/0。

### 2 飞机探地形
- 现有 AirHeightAhead/Prefetch 已在安装包。仅运行 test_spark_1103b 的 air_checks/ship_compile_check：19/0。
- 受控航线 36000 次查询，飞机主线程生成列 2037→641，答案 hash 与每 tick 探针收费一致；故障后台被检测后回退。不是实机加速比例。
- 尚存按设计的同步生成器 fallback/self-check；它是计算噪声列，不等同于同步加载完整区块。未未经证据降低避障精度或删除回退。
- AiTerrainChunks 的运行票量与生成成本仍需实机普查；4500/min 是旧记录，不能当成本次运行测量。

### 3 TAOV 刷船
- 安装版 TAOV 0.7.21 的 isInAvoidedStructure 调用 StructureManager.getStructureWithPieceAt；MC 1.20.1 源码的 startsForStructure / fillStartsForStructure 除中心外还会 getChunk(STRUCTURE_STARTS) 读取起点。
- 原 55cb0e7da 补丁只检查中心 FULL，中心已就绪但带标签的结构起点未就绪时仍会同步等块。
- 修复：只遍历保护标签匹配的引用，逐个 getChunkNow；未就绪发短时票并维持 avoided=true。全部就绪才交回原版精确结构片段判定。
- 加载准入：每世界 2 新请求/tick、32 个待处理，200 tick 超时；重复不刷新寿命，已加载/回拨/超时回收容量。预算拒绝仍保持未知/不可刷。
- test_taov_spawn_nonblocking.py：旧代码反例失败，新版 115 条断言通过；未知当安全、去掉单 tick 上限两种变异均失败。
- 使用实际 Forge 47.2.0 mapped recomp jar、Mixin 0.8.5、fastutil 8.5.9 等真实依赖对修改后的 Mixin 做 javac --release 17 -proc:none：通过。不是整包构建，也不证明运行织入。
- 单次 AISchematic 造船本身的耗时尚未消除；旧 CampaignSpawnPace 的错峰不能拆开一次重工作。不得称所有刷船尖峰已解决。

### 4 回收重刷与物理帧
- test_perf_ship_phys：ALL PASS，含真实纯规则和接线契约/变异。
- 当前安装 jar 的 AiFarKeep.levelOf 字节码确认直接调用 BlockEntity.m_58904_，原反射字符串失配修复已进入生产包。
- CampaignBodies.bind 与每秒 keepFromTaov 心跳、每五 tick pulse 接线存在；原池清理仍限制战役大船、空闲池、无人持有/乘坐。
- 实机十分钟无 OUT_OF_RANGE 重刷、失败清理重试及主线程/物理线程归因尚未验证。不能凭源码把 PhysTPS 1～20 宣称解决。

## 本轮验证范围与后续
- 只运行对应检查；未重复完整 GPS/武器/飞行包络检查。整包合并构建只在本批代码稳定后进行一次。
- 当前交接原文件为 10239 bytes，保持所有他人条目不动；本卡登记本轮 owner 和范围。
- 仍需实际游戏中：2–4/8 架、相同航线/视距的票普查与线程采样；首次/重复刷船时间；xgetl 至少十分钟回收记录；静态壳进入/退出及真人/野生 AI 正常行为。
