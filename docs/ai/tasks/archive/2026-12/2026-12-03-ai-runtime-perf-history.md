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

## 用户追加方向：出生小范围加载，飞行不扩区块；多个 AI 掉客户端 FPS
- 用户明确：多几个 AI 后本地 FPS 下降、转镜头也卡；先说单人，后补充感觉单人/多人都会。以两种环境都可能发生处理，不再只测服务器 TPS。
- 配置实读：terrainAhead=true、onSpeed=24、noNewChunksWhileFast=true、noNewChunksSpeed=100；enableShaders=false、shipFaceCulling=true。仅配置状态，尚无本次场景实测。
- 当前 VsTerrainAhead 扫描所有已加载动态 VS 船，包括 AI；AiFarKeep 在 carries=true 时仍允许加载已存盘区块。它不是“完全不加载”。出生后立即切换独立 AI 飞行区块策略的完整方案尚未完成，不能把改阈值当成完成。
- 又确认 CampaignBodies.schedule 每秒对非静态 LIVE 单位 lease，而 lease 无高速门；REPRESENTATION 的半径 3 请求可绕过 AiFarKeep 的限制。
- 已补最小漏口：仅 LIVE 的 FIGHTER/BOMBER/HELI 在 VsPhysics.tooFastForChunks 确认保护有效时 release(..., REPRESENTATION)，其余保持原样。MATERIALIZING 出生阶段、小范围准备、非飞机单位、失去高速保护时回退及武器碰撞租约保留。
- test_campaign_fast_flight_lease：旧源码反例失败；实际 lease 方法体 25 场景通过，移除 LIVE 判断的变异失败。初次变异误替换了源文件更早处的 if，已限定到真实 lease 方法后重验通过；未放松断言。
- 新租约改动是第一批编译结束后追加，**源码专项通过，尚未包含在下述 jar**；遵守用户不每次构建，下一批稳定后再合并打包。

### 第一批构建结果
- f539542e9 两处修复（静态壳假玩家、保护结构引用）：reobfJar --offline / sealCores 通过，9m47s；145 个既有警告。
- build/libs/early-warning-0.1.7.0.jar：SHA256 7ab4274123082c7318a1a5f635f6e4d86b32bf6138676190fd6f5f8296229fe4；build.properties commit=f539542e9db5，dirty=true。
- dirty 原因核对：在后来 lease 改动前，AGENTS_HANDOFF 工作副本因本会话恢复方式产生换行标记；文本 git diff 为空。已用 git restore 恢复。保留真实 dirty=true，不改写元数据、不冒充干净交付包。
- seal f/r/p 均在，CampaignBodiesWork/CampaignRuntimeWork/CampaignCombatWork 不在。日志 build/ai-runtime-perf-build.log。构建会话 12760 已正常退出 0。
- 未部署、未上传；此 jar 不包含新租约修复，仅作第一批编译证据，不作完整目标交付。

### 客户端 FPS 下一步
- 已确认旧 SHIPFPS-1 剔面代码存在且配置开启，不能把过去的修复重复算成新收益。
- 源码候选：AesaArrayGeoRenderer 同时 shouldRenderOffScreen=true、shouldRender=true；部分机载 BER 也不做离屏筛选。船体绘制、Flywheel/部件、客户端更新和 GC 都需实际采样，不能仅凭这些返回值判定主因，也不能直接改成 false 导致船坞坐标误剔。
- 现有安装版已有 /radar_farmesh trace start、trace start stacks、trace stop，输出逐帧 CSV、渲染阶段、GC、内置服务器耗时；可结合客户端 JFR 看渲染线程、服务端线程和等待。正常帧对照不用 stacks，另一次短采样取栈，避免采样影响帧数结论。
- 下一次现场：固定位置/视距/设置，1→4→8 个同型 AI，对照看向/背向 AI；分别记录正常帧时与线程栈。没有复现进程时不声称完成 FPS 优化，也不拿服务器吞吐代替客户端体验。

### 高速 AI 不再请求已存盘区块（12-03 追加）
- AiFarKeep.pulse 在 VsPhysics.tooFastForChunks 确认物理地形保护有效后只更新逻辑归属，立即返回；不再请求 follow / lead / terrain，也不再查 ChunkDemand.saved。现有票按 60/80 tick 到期，不在切换时删除可能被其他 AI 共用的 ChunkPos 票。
- 慢速/保护失效时走原有加载路径，出生准备仍保留。此改动是“高速期间无新增飞行票”，不是所有速度出生后永不加载，也不控制武器碰撞租约或真人视距票。
- test_ai_terrain_tickets 29/0：完整实际类跑受控世界；含已存盘/未存盘/边界、共同位置切换不续票也不撤票、逻辑归属、TTL 排空、减速恢复、船坞与预算。修改前 e7719392f 复现已存盘仍请求/切换仍续票。旧移动票对照 81/80 →46/45 保持。
- 台架修正：Windows 子进程文本编码明确；新增归属用例补齐 OURS 身份前提，反射兼容不含此 API 的旧 PERF-1 对照；局部变量重名已修。没有放松现行归属条件。
- 源码专项通过，未再整包构建，未部署。

### 本机客户端数量对照正在执行
- tools/ai/ai_perf_live 使用正式 6419 包、完整隔离整合包、RTX 5060 Laptop 原生 OpenGL、1280×720；0/1/4/8 个真实 NOXES 船体固定姿态，看向/背向各 22 秒。不同于实际飞行空战/物理验收。
- 第一次准备因 TAOV static final 开关不可反射赋值失败；改为启动前只改隔离配置。第二次只完成空场，因没有复制 ai_schematics 蓝图而中断；已保留 run-setup-failed / run-blueprint-failed，均不得算完整数量对照。
- 第三次补齐实际 default-noxes-FOX3.nbt、定义 JSON 与 ai_config，正在运行；完成数据另记。测试未读取用户存档、未替换生产 jar。

补正：实查 ArenaAiCatalog.splitKey 使用 namespace-name，不接受 namespace:name。此前“蓝图未加载”报错的直接原因是测试接口键写成 default:noxes-FOX3；补文件本身没有解决。已改为 default-noxes-FOX3，并在计时预热前验证 isSchematicLoaded。第三次同样只有空场记录，归档 run-key-failed；第四次使用正确键，结果待采样。不得把失败轮当成飞机数量证据。

### 原生实机数量对照结果（第四次已完成，正式包基线）
- END stages=8，客户端正常退出 0。固定姿态真实 NOXES，客户端与总船数逐段确为 0/1/4/8；已人工核对 n1/n4/n8 正面及背面截图。图形 1280×720、原设置含 120 FPS 上限、RTX 5060 Laptop。截图存在动态云、视野背景差别；只能同方向看趋势，不是独立重复统计。
- 看向飞机：1架 113.6 FPS / 1% low 41.9 / 渲染CPU 6.91ms；4架106.6 / 35.5 / 8.25ms；8架100.1 / 23.2 / 9.27ms。8架有4帧>50ms，最大205.0ms。初始0架正面82.8受仍在预热的影响，不拿它计算优化收益。
- 背向：1架110.5 FPS，4架105.3，8架110.6；相对平稳不等于零客户端开销。采样栈明确出现 ControlCraft JetRudderRenderer.renderSafe、CompactFlapRenderer.renderSafe -> Create SuperByteBuffer.renderInto。包含这些渲染器的22秒CPU样本：1架正/背喷口3/5、襟翼6/12；8架正/背喷口44/46、襟翼41/54。背向仍处理这些模型，列为首要客户端修复候选，尚未修改其渲染路径。
- 服务端每帧读取的最近tick耗时均值：1架正/背6.67/6.54ms，8架16.21/14.25ms；仅为重复采样，不换算TPS。静态机体不代表真实高速飞行/交战物理预算。
- 8次直接 TaovAiBridge.spawn 调用耗时(ms)：3054.5、371.5、448.9、1028.9、372.5、3473.4、4439.5、4504.8。此路径含缺池位时新建槽，不冒充完整 Campaign materialize 时长。
- JFR 在刷机中采到 AISchematic.repairFullChunk / repairAt、AIPool.repairAI；后段有 ServerChunkCache.getChunkBlocking 的等待、ShipAssemblyKt.createNewShipWithBlocks 和调度队列锁。已记录GC暂停最多约2ms，不能解释数秒尖峰。等待事件有采样阈值、CPU样本稀疏，尚不能完整分配这4.5秒或宣称已找到唯一根因。
- forceTeleportTo 有 destLevel=null 警告，现有 catch 回退；客户端船体最终显示。该警告另列调用路径问题，不凭它声称是FPS主因。
- 证据：[原生结果目录](../../../evidence/2026-12-03-ai-perf-native/probe-events.txt)、frame-summary.json、spawn-summary.json、jfr-summary.json、window-events.jsonl.gz 与哈希。原始JFR/逐帧CSV/截图保留 build/ai-perf-live；未把大型原始数据提交。
- JFR全量JSON输出曾膨胀，已停止本次分析进程并删除仅两份中间JSON；改为JDK RecordingFile流式读取、256MB堆、按测量窗口保留5841条，原始JFR保留。没有重跑游戏来弥补分析工具问题。
- 当前结论：高速额外区块请求修复专项通过；客户端和刷机确有可测成本，修复尚未完成。未替换用户正式jar、未宣称FPS改善，下一步针对离屏部件绘制和刷机主线程等待改动。

### 客户端离屏部件修复（12-03，实机对照待执行）
- 本轮追加 owner 范围：client/embeddium/PartClipBounds、ShipPartCull；MixinBlockEntityRenderDispatcherPartCull；ShipRenderHealConfig 新 shipPartCulling 开关与 mixins.radaraddon.json 注册。保留其他会话条目。
- 只处理实测命中的 CC JetRudderBlockEntity / CompactFlapBlockEntity。当前 projection × global model-view × 已带 VS 变换的 BE pose 进行齐次裁剪，不使用船坞坐标作世界剔除。
- 喷口半径10覆盖当前 CC2.25.6最长6.8格尾焰；襟翼界限按4+abs(width)+abs(offset)包住旋转/倾斜/偏置。未知类、异常尺寸、虚拟世界、阴影通道原样绘制。完全离开同一个裁剪平面才剔除，边界相交保留。
- 实际 JOML1.10.5 与真实 helper 20018 检查通过，包括2万种变换对独立 FrustumIntersection 的保守性、正/背/近距、当前全局矩阵、动态宽度/偏置、开关与阴影回退。还不是运行接线或视觉验收。
- 接下来只集中构建本批一次，隔离环境同8架机体用开关 ABBA 对照；不先部署。

### 第二批构建与对照准备
- eb43c35eb56f（含 Campaign 高速租约、AiFarKeep 零新增高速票、离屏部件裁剪）reobfJar / sealCores 成功，3m24s；build.properties dirty=false，built=2026-12-03T01:28:30.812636400Z。只复制到隔离游戏，正式目标未部署。
- 第一次启动 Gradle 因 PowerShell 未引用 -D 参数而将其拆成任务名，9秒配置阶段失败，未编译；加引号后完成上述集中构建。没有反复整包构建。
- 八机读档对照无效：VS客户端船数据计数8，但截图正面无机体，VSR报告 missingChunks / sections=0；开启裁剪阶段 considered=0。关闭裁剪同样缺失，不能把空场帧率当收益。已正常 CloseMainWindow，Java退出0，台架完成校验正确报失败；存档/记录仅在隔离目录内归档为 run-cull-reload-invalid 与 ai-perf-disposable-count-archive。
- 该归档 vs_ship_data.dat 中维度仍为 minecraft:dimension:minecraft:overworld，不能把 forceTeleport 的 destLevel 警告直接推断成存档维度损坏。机体块未恢复原因另待查。
- 改为新一次性种子世界现场生成8架，再同进程关闭/开启/开启/关闭，保留每段正/背视角；不再用读档后的船数作为可绘制证明。开启段 considered=0 立即判失败。当前新对照运行中，结果未出。

### 八机同进程开关结果：裁剪行为通过，FPS比较作废（8GB堆）
- 完成8阶段，客户端正常退出0。ON两次正面考虑115896 / 104280次，剔除均0；背面考虑107800 / 111144次，全部剔除。正面截图可见8架真实机体，无 helper 警告；说明新接线实际执行、背向重复部件绘制被消除。精确计数以证据 JSON 为准。
- 这一轮存在严重 ZGC allocation stall，非纯绘制负载；日志已出现渲染线程43/91.5/210.6/123.5ms分配等待。JFR提取增加 jdk.ZAllocationStall，不能把 GC MXBean 的并发回收总时间误读成停顿时间。
- 只抽取当前整合包 PCL/LatestLaunch.bat 的堆参数、核对文件内包含当前包名（未输出认证命令），证实用户实际 -Xmx15360m；台架原来硬写 -Xmx8192m。原生0/1/4/8热点探索与本轮均非用户15GB配置，不能将8GB压力归因到用户实际环境，不能把随时间恢复的FPS算裁剪收益。
- 本轮 manifest.fps_comparison_valid=false；保留 [裁剪计数与限制](../../../evidence/2026-12-03-ai-cull-8g/manifest.json)、逐阶段计数、JFR小型窗口记录。大JFR/CSV/截图/GC日志保存在 build/ai-perf-live/run-cull-8g（CSV在game/）；不隐瞒无效性能数据。
- 已把 launcher 默认改为核实的15360MiB，可用物理内存必须至少 heap+2048MiB；仅测试程序，不修改用户启动设置。当前机器31.2GiB，测试结束后一次采样可用17289MiB，略低于17408MiB安全门。15GB对照尚未运行；重新检查可用内存后从新一次性种子世界开始（不得复用缺块读档），不再编译整包。
- 候选 jar eb43c35eb56f 已构建封存并用于上述隔离运行，正式游戏未部署。源代码修复和绘制正确性有证据，FPS收益仍未证明；四项总体目标继续，不标完成。

### 刷机传送路径补正（12-03，本轮）
- owner 追加 arena/TaovAiBridge.forceTeleportTo：实测 destLevel=null 的直接调用传入 Minecraft 注册键，绕过既有 VS 维度编号处理。改用 VsPhysics.teleportPose；保留 TAOV 池查询、完整姿态与空输入保护，失败记录堆栈，不在异常后再次用不含姿态的路径传送。
- 这修正已观察到的错误/回退路径，不声称解决 AISchematic 或 create1Block 的同步等待，也不声称带来 FPS 收益。源码专项与运行状态后续记录；当前已封存候选 eb43 尚不含此改动。
- 15GB 复测准备：仅隔离 ai-perf-disposable 世界移到 ai-perf-disposable-cull-8g-archive，新建种子世界及 run/manifest；候选/probe 哈希一致。启动前可用内存18023MiB，二次门检时不足17408MiB，客户端未启动；再查为15822/15915MiB。未降低门槛或关闭用户进程，保留新准备目录待内存稳定。
- 定向检查：test_taov_teleport.py 提取真实 forceTeleportTo 方法，18项通过（目标维度/池船/位置/完整姿态透传、空值、不存在的池项、拒绝及异常不二次传送）；c34668f01 旧代码反例失败于绕过统一传送接口。为接口接线替身测试，不冒充真实 VS 跨维运行；没有再整包构建。
- 测试脚本第一次生成时 Python 外层三引号与内层冲突，未生成文件也未运行检查；改为 PowerShell 原文写文件后上述检查完成。正式源码不受失败写入影响。
- 新池船 create1Block 与 AISchematic.repairFullChunk 的同步等待还需分阶段准备方案；TAOV 同步返回值和池状态不能直接改为后台线程调用，也不能把未加载块当空气跳过。既有 CampaignPoolWarm 仅错峰建立3个空闲槽，未拆开单次重工作。

### 池船删除失败重试（12-03，本轮进行中）
- 已确认生产路径：CampaignRuntime 每20 tick调 schedule；purgePooled 在调用删除前移除队列，而 TaovAiBridge.purge 在 VS 删除前移除池记录。若 VS 删除失败，船仍存在但失去池记录且不会重试。
- owner 追加 VsPhysics 的删除/存在性查询转发；修改 CampaignBodies.purgePooled 与 TaovAiBridge.purge。先解析池记录访问，再确认 VS 船删除/真实不存在，最后移除池记录；删除失败保留原池身份和队列。下次按既有每秒调度重新核对停放、持有者及玩家上船，原1200 tick上限不延长。
- 不直接异步执行 TAOV repairAt：实际字节码先从 availableAI 取走船、解除静止、onPreRepair，再修蓝图。随意延后会暴露半成品船。此点为方案约束，未把蓝图组装开销宣称已修复。
- 新回收专项 test_campaign_purge_retry：实际 TaovAiBridge.purge、CampaignBodies.purgePooled 方法体和真实 CampaignPoolPurge 规则，66项通过；旧 c486b387b 复现失败即丢弃队列/池身份。新增的缺缓存但池记录尚在规则只允许进入确认/清记录，桥接以真实 VS 全表 ABSENT 为准，UNKNOWN 不清。
- test_perf_ship_phys：ALL PASS。首次旧变异定位字符串随规则变化失效，已更新为新守卫位置，仍删除持有者保护并要求被断言抓住；没有削弱持有者/玩家/野生AI保护。原“无缓存船但有池项就DROP”用例改为确认并清理，另加“船和池项均无才DROP”与“新持有者仍DROP”。
- 核对实际 TAOV0.7.21 unMarkAI 字节码：只清活船附件/改名；船已删除后只 logAbsentId。桥接不在确认删除后调用它，避免人为新增 absent-id 错误。池记录删除后 setDirty。
- 通过 Gradle 离线只导出 compileClasspath（11秒，无 compileJava/reobfJar），然后 javac --release17 -proc:none 编译修改的四类到 build/ai-perf-purge-classes，退出码0，四类均有新产物。包装脚本打印编译提示时 GBK 编码错误导致外层exit1；编译已成功，已核对产物，未重复编译。非发行包，不部署。
- 当前没有本任务遗留游戏/JFR进程。可用内存本轮先5205MiB，后17124MiB，仍低于15GB对照门槛17408；未启动不满足条件的测试，未关闭其他会话/用户进程。

### 实机验收工具补齐（12-03，本轮）
- 当前工作树从 dc05c1ede 继续，前轮属于实质进展。本轮发现PID18552为另一会话 weather-1203 的10547m游戏测试；其退出后PID7032又运行下一轮天气测试。未关闭/修改对方进程，未并行启动本任务游戏；可用内存3947/4918MiB。
- 新增 AiFlightProbe：真实八机受控200m/s目标巡航，读真实票表及机载假玩家视距登记，120tick连续保护后要求三类AI飞行票归零且8名假驾驶员无视距登记；减速验证原票恢复，再直接purge确认无VS残体。完整范围与门槛见 tools/ai/ai_perf_live/README.md；明确不冒充自主空战/完整战役调度/xgetl十分钟结果。
- 主探针按mode只注册一个驱动，帧率对照保留；launcher支持flight-check并同时核对END和成功摘要，禁止传复用hull IDs。此模式要求含 dc05 游戏代码的新候选，旧eb43候选尚不能执行此模式。尚未实机运行，不能报通过。
- 首次编译flight探针（不含随后追加的假驾驶员登记断言）通过；Python py_compile 首次因只读权限无法写__pycache__，改read-only ast.parse后两脚本语法通过。后续新增断言的完整探针编译结果另记。
- 完整探针（含实际网络fp/ownerId与DistanceManager玩家登记检查）已用真实SRG依赖编译通过，jar内两个驱动均在；launcher最新语法检查通过。只更新 build/ai-perf-live/probe.jar，未替换隔离 game/mods 中用于旧15GB待测对照的探针或正式模组。新增flight模式仍未运行，不写成实机PASS。

### 第三批合并打包与实机推进（12-03 12:09起）
- 用户明确授权天气结束后直接续做、不重复已通过检查；并要求可交其他会话的任务卡。已写独立审查卡及分阶段刷机方案卡，提交36e8f06d5；不自动派发、不让其他任务并发启动游戏。
- 天气降雨诊断 result=PERF_FINISHED、游戏退出后开始一次合并构建。36e8f06d5014 reobfJar/sealCores 成功3m5s，dirty=false，jar SHA256 dbd0160b52c628895d5cd60b92998495dab82749faf74499317c8196869ca970，包含传送和回收重试修复。仅隔离台架替换，正式未部署。
- 首轮15GB flight-check进入真实世界，第三架出生返回ID8，同刻查询为null，探针FAIL并正常退出。日志下一刻VSR已发送船8的区块；源码确认getAllShips使用gameTime快照，getShipById加载表未出现时回落快照。此轮未进入高速，不算通过。
- 只修测试探针：生成后通过TAOV池接口固定船体，后续tick等待可查询（10秒超时仍FAIL），不再同刻强断言；两个驱动共享此规则。删除后总船表检查延后到下一次采样，真实uncached ABSENT断言保留。轻量探针真实依赖编译成功，未重构建游戏包。

### 15GB 实测的环境失败与后续边界
- 修正探针后的第二轮在预热阶段退出1，尚无飞机生成；hs_err_pid25464.log 直接记录 native malloc 1286976 bytes失败（C2编译线程），物理空闲575MiB，系统提交/页面后备空闲923MiB。游戏峰值物理驻留18567MiB。不得归为已证明的AI业务回归，也不能把这轮视为验收。
- 原启动门仅看 heap+2048MiB，未覆盖本包原生开销与系统提交额度。现检查物理余量 heap+5120MiB 和提交余量 heap+8192MiB，失败不启动；无更改系统分页文件/用户启动配置。
- 记录保存在 build/ai-perf-live/run-flight-15g-native-memory-failed；失败世界也只在隔离目录归档。第三轮明确用10547MiB仅验票/运动/直接purge，不测FPS收益；启动时物理18961、提交空闲21463MiB，两项门通过。15GB真实配置性能对照仍待资源足够，不能混算。

### 八机运动的新实机问题与本轮追加范围
- 10547MiB轮生成8架并得到8个真实假驾驶员，全部采样pilotViewEntries=0；八机未稳定满足高速资格，后续速度失稳，未完成回收阶段，不得判flight-check通过。记录Server线程一次落后59658ms，PhysTPS15.0；JFR含Server/Render/Physics的ZAllocationStall，最长约285ms，低堆配置仍不能代表15GB性能。
- 已正常关闭本任务窗口，保存23.8MB client-partial.jfr及256MB流式热点摘要。物理/巡航与原AI施力可能竞争，尚未证明唯一根因；不把表观低TPS只归咎物理。
- JFR确认另一条同步入口：ServerLevel.tickChunk -> VS Addition getBiomeInWorldSpace -> LevelReader.getNoiseBiome -> ServerChunkCache.getChunkBlocking。实查vs_addition_continue 0.0.10.4字节码会把船坞坐标变换到世界坐标；原版getNoiseBiome明确BIOMES/create=false，null会走getUncachedNoiseBiome生成器。
- 本会话新增范围：world/AiShipBiomeReads、mixin/perf/MixinAiShipBiomeScope、MixinAiShipBiomeNoWait及注册。只在我方AI船体的tickChunk作用域，未FULL的可空BIOMES读取不等待，走原生成器回退；create=true/普通块/真人及野生船维持原样，scope用finally恢复。当前实现待新专项与实机，不宣称解决整段59秒。

- 新 helper 17项定向检查通过：未就绪BIOMES走生成器、已FULL/编辑后生物群系保持、required/结构/普通块不受影响、维度与线程隔离、嵌套异常恢复。旧无门控行为及错误拦截required两种回归均被捕获。仍需实际Mixin接入验证。
- 诊断小证据落盘 docs/ai/evidence/2026-12-03-ai-flight-diagnostic；23.8MB原始JFR留隔离run。TAOV气动力与测试巡航同时施力是试验混杂因素，新增测试jar专用Mixin只对明确标记的8艘fixture取消AIAirForceInducer.consume，AI网络/假玩家/VS真实物理仍运行；正式jar不含此Mixin。巡航改用模型前向Z轴，反向仍是受控运动而非真实战术转弯。新测试记录取消次数与实际biomeNoWait计数；未运行不能报通过。

- 第四批a9a5d912be7e reobfJar/sealCores成功3m40s，dirty=false；jar SHA256 5f643b93dc9c623f71e452f5b1f7c128a5641f1fd8fec5f11cd1aa9e352f8d62，测试探针298c9e9640c4a1f0509272a30d5335222f7880310ed578b7bf1e938c17c0ce80。已准备全新一次性世界，仅隔离mods替换。天气R5 PID24408占用期间不并发启动AI。未部署正式包。

- 第四批首轮进入世界时测试模块ControlledAirForce因“non-private static method radar$benchSuppressedCount”被Mixin拒绝，探针初始化FAIL、未生成飞机。已仅改为private方法并用getDeclaredMethod/setAccessible读取；轻量探针重新编译通过，游戏a9a5候选不重构建。失败证据保留run-flight-test-mixin-failed。
