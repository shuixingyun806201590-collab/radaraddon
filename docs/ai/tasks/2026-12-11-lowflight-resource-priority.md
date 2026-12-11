# SEAD low-altitude resource priority (2026-12-11)

执行：GPT-6 / 独立分支 `perf/sead-lowflight-work-priority-20261211`。复核：待独立审查；不能由实施者自称审查通过。
基线：`perf/sead-work-elimination-20261211@17d67b55`（PR #35，未合）。本任务仅三处生产文件：新增 world/FlightWorkPressure.java；修改 campaign/CampaignPlanningBudget.java 和 dhground/DhGroundServer.java。

## 输入/目标
用户 12-11 SEAD 低空钻山（约 Y=200）持续卡顿。新日志 18:45-18:53；当次实际 jar EW0.1.7.0 build 5f43fbec0210，不能默认它等于 GitHub 基线。目标是保证玩家近景飞行优先于脱离实际战斗的后台规划和视觉地形预生成；不修改真实载具 physics/20km交战、AI、门票、存档、协议、画质、地形结果。

## 观察
- 18:53:24 Roads zone0 probes48684 CPU364s 59%, accounting for substantial background CPU.
- 18:52:38 Overworld holders11512/ticking6538, far_objects/exclusive644, logical_ammo/exclusive205; ticket reason not proved leak, this task不删除票。
- 18:50:20 Campaign combat 235ms, multiple later 1536ray blasts; not attributed to planner.
- 18:50:29 one RiderChunkGate on-its-way not FULL, returned to vanilla; must not convert to air.
- 18:51:21 one DhGround object-mesh fallback; not evidence of repeated loop.
- Previous run/hold comparison FPS roughly13.9/17.9 but TPS contrary and launch/save conditions imperfect; projected gain unproven.

## 执行
- 以已注册飞行座椅 + 已有 movingSeat/tooFast 状态 + 世界高度作为保守低空提示，只在 server tick 采样，线程只读 volatile expiry，服务器停止清零，无强制区块读取。
- Roads/town detached sampling work: preserve existing 10ms checkpoint, while active reduce duty share through weighted bounded rest; all sampling/results untouched. Server/main thread no waiting.
- DH self-ground visual generator: nonblocking semaphore holds at most threads-2, normal governor restored. 不动 VS terrain ahead, loaded chunks or actual 20km tickets.
- 用 `-Dradaraddon.lowFlightWorkPriority=false` 做 A/B。

## 验证
- 独立 Java helper+Python静态边界检查：`tools/ai/sead_optimization_20261211/lowflight/run_check.py`。
- 真正 Forge/ModLauncher+实机同世界同航线 P95/P99，CE、DH加载/延迟、Planner finished/progress等价：**NOT_RUN**。
- 不涉及网络字段/NBT/ModRegistryID。未合/未部署；不自动关闭正在运行的用户游戏。

- 本机会话统一构建回执：三会话源码5a7086508515已合线并同步GitHub；编译、PAC70项/低空11项和reobf/seal通过，3B0C21D5已部署海猴并备份55D8。实机/专服未验未同步，完整边界及失败入口记录见[交付卡](2026-12-11-flight-stalls.md)。
