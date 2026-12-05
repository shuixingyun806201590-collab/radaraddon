# AI 运行性能：四项修复与实机验收

GitHub： https://github.com/shuixingyun806201590-collab/radaraddon ，分支 `fix/ai-runtime-perf-20261203`。接手先读仓库根 AGENTS.md、AGENTS_HANDOFF.md 和本卡，另建分支；历史本地路径非前提。证据见 docs/ai/evidence/；未上传原始JFR由原会话保管。

- 状态：runtime-pending。owner/构建负责人：本 AI 性能会话；独立 reviewer 由用户转交的其他会话认领，尚未签审。
- 分支 fix/ai-runtime-perf-20261203；原始基线 cf9c5b88b。
- 当前生产修复提交 a9a5d912b；测试探针另含 f0493b231（只修测试 Mixin 可见性）。工具/文档后续提交不要求重构建游戏。
- 当前封存候选 a9a5d912be7e，dirty=false；SHA256 5f643b93dc9c623f71e452f5b1f7c128a5641f1fd8fec5f11cd1aa9e352f8d62；reobfJar/sealCores通过3m40s。仅安装至隔离台架，正式游戏未部署；源码/任务卡本轮按用户要求推送GitHub。
- 完整历史、检查详情、失败试法：[历史证据](archive/2026-12/2026-12-03-ai-runtime-perf-history.md)。继续工作只读本卡与相关新增证据，不重读整段历史。

## 用户要求与验收边界
- 聚焦运行性能：多个AI后本地FPS下降、转镜头卡，单人/多人都有可能。不是以“AI更聪明”代替性能优化。
- 出生小范围加载；高速期间不新增飞机飞行区块。现实现以既有速度100m/s/VS地形保护生效为门，尚非所有速度出生后永久不加载。
- 常态2–4架、极端8架；主速度200–400m/s。用户追加硬目标：VS载具/AI可在玩家/对局中心20km内对抗；需实体/物理/决策/武器/同步贯通，不自动改雷达10km基础规则。尽快推进，不重复通过项、不每次构建。
- 天气测试优先；退出后自动接续AI，不再问确认。不并行开两个MC、不关闭其他会话游戏。
- 15GB是实读用户启动堆；低堆原生测试不得当15GB FPS成绩。仅编译/离线通过不能当实机通过。

## 四项与已完成代码
1. PERF-3：AiPilotTickets补本维度CampaignShell静态壳判定。真人/野生AI不扩大拦截；实体仍要求原逻辑归属。f539542e9。
2. PERF2b/PERF4：现有AirHeightAhead不重写；e7719392f阻止LIVE飞机REPRESENTATION租约绕过高速门，ad93f398b使AiFarKeep高速期不续follow/lead/terrain、不查saved。逻辑归属保留，共用票按60/80tick自然过期；出生、减速/保护失效回退保持。
3. TAOV刷船：保护结构中心FULL仍可能等引用起点；逐个getChunkNow，未知仍avoided=true，短票每世界2新请求/tick、32待处理、TTL200。单次AISchematic/VS装配成本尚未消除，已有0.3–4.5秒记录，不把错峰当拆分完成。
4. PERF-PHYS：原getLevel SRG修复已在旧正式包。c486b387b统一VsPhysics.teleportPose；dc05c1ede使删除失败保留池身份和队列，uncached ABSENT确认后清记录，UNKNOWN不清；下一次重试重新核对玩家/新持有者，保留1200tick超时。

附加实测修复：
- eb43c35eb离屏喷口/襟翼裁剪：当前projection×model-view×VS部件pose，包围体覆盖尾焰/动态襟翼，边界保留、未知/虚拟世界/阴影回退。
- a9a5d912b：JFR发现VS Addition船体tickChunk生物群系世界坐标查询同步等块。AiShipBiomeReads限定我方已认领AI船体tickChunk，未FULL的BIOMES/create=false返回null交原版生成器；required/普通块/结构不受影响，scope以finally恢复。新增两处Mixin已实机接入；受控飞行轮记录7513次回退，完整自主空战仍待验。

## 已通过检查：无新改动不再重复
- 假玩家12+原14；地形19及36000查询一致；结构115及预算/未知变异；高速租约25、AiFarKeep29；旧反例均已复现。
- 真实JOML裁剪20018检查；8GB实机正面不剔、背面消除218944次提交，FPS比较无效。
- 传送18、池清理66及原PERF-PHYS通过，已入a9候选；新biome17含线程/维度/异常、原版回退与两个反例通过。
- a9整包reobf/seal及两处新Mixin实际接入通过。细节只按需看历史，不重跑。

## 实机状态与不能重复的失败试法
- [0/1/4/8旧包探索](../evidence/2026-12-03-ai-perf-native/manifest.json)、[8GB裁剪](../evidence/2026-12-03-ai-cull-8g/manifest.json)已保存。不要重复该已通过裁剪接线；15GB性能对照未通过。
- 复用旧存档只剩船数据、没有可绘制船体的轮次无效；所有新验收用seed-only一次性世界现场生成，不能只凭船数判可绘制。
- 首轮flight第三架同tick查询船快照为null，下一刻VSR已见船。探针改为池接口先固定、后续tick等待可查（10秒超时）；删除后总船表延后采样，逐船uncached ABSENT断言保留。
- 第二轮15GB预热原生malloc失败，尚无AI。物理余575MiB/系统提交余923MiB，峰值游戏驻留18567MiB。launcher现同时要求物理heap+5120、提交heap+8192MiB；不降门、不改用户设置。
- 10547MiB诊断生成8架，真实假驾驶员8、视距登记0；高速未稳定达标，直接purge未到达。Server落后59658ms、PhysTPS15.0，且三线程存在ZAllocationStall；混有测试巡航与TAOV气动力双控制，不能认定全部卡顿根因。
- [运动诊断证据](../evidence/2026-12-03-ai-flight-diagnostic/manifest.json)含热点、部分原生日志和VS Addition字节码；23.8MB原始JFR在隔离run-flight-mixed-control-diagnostic。
- 新测试jar ControlledAirForce仅对8个显式fixture船号隔离TAOV气动力，保留VS物理/网络/假玩家；Z轴受控巡航不是自主空战。先因非private static方法被Mixin拒绝，f0493b231已改私有反射访问；轻量探针编译过，游戏包未重构建。失败记录run-flight-test-mixin-failed保留。
- 默认VS范围轮4次有效高速样本：8机约200m/s、三类飞行票0、8假驾驶员视距登记0、biomeNoWait=936；随后物理回调/速度归零，位移2703.86m，仍FAIL。正式与隔离配置均1500m载入/1600m卸载。证据见ai-flight-default-range目录。
- 隔离8000/8500载入配置下功能验收完整通过：23个高速样本约200m/s，8物理对象loaded且非static、三类票/驾驶员视距登记0；18减速样本恢复加载，位移4507.63m，8船确认删除无残体，biomeNoWait7513，END及进程exit0。10547MiB、受控气动力隔离；不是15GB性能或20km空战。证据ai-flight-8k-range。隔离配置已恢复1500/1600，正式未动。

## 下一步与尚未完成项
1. 上述受控功能已过，不重复。20km保活卡接续：正式VS1500/1600与AiFarKeep.EXPIRE=8000两道门槛尚未解决，按阶段修复/验收。
2. 15GB帧率对照仍缺资源：退出后物理19064/所需20480MiB、提交余20784/所需23552MiB；未再启动注定不满足条件的轮次，不能宣称FPS提升。
3. Campaign完整调度/静态壳进出、玩家/野生AI实机回归、xgetl十分钟无OUT_OF_RANGE反复回池及物理归因仍未验。受控巡航/直接purge不替代它们。
4. 独立审查、整合/部署尚未完成；不能把本卡局部通过当四项总体完成。

## 可交给其他会话
- [独立审查](2026-12-03-ai-runtime-perf-review.md)：原有修复及a9新增生物群系门；审过旧基线的只补增量，独立worktree，不启动MC。
- [单次刷机分阶段方案](2026-12-03-taov-staged-spawn-plan.md)：本阶段只给真实调用链/就绪预算/失败回滚方案，不能直接后台repairAt；不改当前验收树，不抢实测。
- **优先：[20km对抗与物理保活](2026-12-03-ai-distant-physics-retention.md)**：更新至20km完整参与链，已有范围对照支持；实体/地形分离、预算/释放和跨模块硬门。
- 原会话继续打包/实机串行验收；三项由用户转交，不自动发消息或开新会话。

## 经验入口
[性能索引](../../../工作经验/lessons/perf.md)、[生物群系等块](../../../工作经验/lessons/ai-biome-sync-load.md)、[结构引用](../../../工作经验/lessons/taov-spawn-structure-waits.md)、[池清理](../../../工作经验/lessons/perf-ship-phys-pool.md)。
