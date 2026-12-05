# TAOV 单次刷机尖峰：分阶段准备方案（供另一会话接手）

GitHub 接手入口：仓库 https://github.com/shuixingyun806201590-collab/radaraddon ，分支 `fix/ai-runtime-perf-20261203`。先读取该分支仓库根目录的 `AGENTS.md`、`AGENTS_HANDOFF.md` 及本任务卡；另建自己的工作分支。下文历史本地路径仅用于原台架定位，不是接手前提；已提交的证据使用仓库内 `docs/ai/evidence/`，未上传的原始 JFR/游戏环境由原会话保管，缺失时明确标注，不能假称已读取。

- 状态：planned；owner：由用户转交的会话认领；构建负责人：原 AI 性能会话，本阶段不打包；reviewer：非方案作者，待指派。
- 源码：fix/ai-runtime-perf-20261203 @ 1a8ecd4da；目录 D:/CodexBuilds/radar-ai-perf-1203；另建自己的隔离 worktree，禁止改原工作树。
- 主卡：2026-12-03-ai-runtime-perf-four.md；经验：工作经验/lessons/taov-spawn-structure-waits.md。
- 本阶段只交可实施方案与证据，避免与原会话正在验收的 TaovAiBridge/CampaignBodies 修改冲突。

## 问题与已有事实
八次原生直接 TaovAiBridge.spawn 调用耗时约 3054、372、449、1029、373、3473、4440、4505 ms。JFR出现 AISchematic.repairFullChunk/repairAt、AIPool.repairAI、ServerChunkCache.getChunkBlocking、VS createNewShipWithBlocks；尚未完整分摊各阶段耗时。证据 docs/ai/evidence/2026-12-03-ai-perf-native；原始数据 build/ai-perf-live/run-count-baseline。

保护结构查询不等块已有修复，不能重复算收益。旧 CampaignPoolWarm 只错峰建立备用槽，不能拆开一次重操作；单次刷机成本仍是独立未解决项。

## 本轮任务
1. 沿真实 TAOV 0.7.21 调用链确认池位获取、create1Block、蓝图覆盖区块、装配、修理、附件注册、传送与失败回滚各自的线程/就绪约束。
2. 给出最小可行的分阶段准备状态机：出生小范围的异步区块票、就绪判定、每tick工作预算、取消/超时/玩家进入/维度卸载和重试；指出哪些阶段不可拆、最终仍可能有尖峰。
3. 明确准备完成前单位不可对外 LIVE、不能攻击/运动，失败不得遗留半成品船、占用池位或无主附件。与当前 materialize 调度和池清理接口保持一致。
4. 列清实际需要修改的文件/接口和先后提交，不直接大改核心类。提出最小阶段计时点，后续由原会话串行实机取证。

## 已知陷阱，勿重复
- AIPool.spawn 先从 availableAI 移除、解除 static、onPreRepair，再 repairAI；不能简单把 repairAt 扔后台线程。
- create1Block 在世界 (0,96,0) 装配；真实生成位置/船坞区块就绪需核对。
- repairAt 会覆盖旧 bounds 扩展范围与新蓝图相对区块并集，中心可能不对齐；只加载中心不足。
- repairFullChunk 已使用 flags=34，不能以重复加 quiet flags 当优化。
- 不把未加载区块当空气、不跳过受保护结构、不删除玩家/野生 AI、不关闭物理精度换取成绩。
- 不启动游戏，不重新构建，不分析全量JFR JSON；优先读已有小型窗口证据。不得把8GB探索数据当用户15GB配置的收益证明。

## 验收/交付
在 docs/ai/plans/2026-12-03-taov-staged-spawn.md 给出代码依据、时序/状态、失败回滚、任务拆分、需要补采的唯一证据与风险。写明“方案完成，未实现/未实机”，给用户路径和提交号。实现另阶段由原会话整合安排，本阶段不要抢占实测或重复已通过的专项。
