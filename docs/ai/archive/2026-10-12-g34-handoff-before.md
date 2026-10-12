# 当前交接（短索引，禁止追加长流水）

更新时间：2026-10-12；维护本页前先重读，只修改自己的条目。
旧会话已加载的长指令可能仍在上下文：请重新读根 AGENTS；新规则不要求全文读取历史。

## 当前任务与范围
- `munition-g34-core` / GPT：[G3修复/G4前置实施中](docs/ai/tasks/2026-10-12-munition-g34-core.md)，占用flight/runtime、AamDropSafe、模块参数/碰撞适配及相关测试；其他批次暂勿改这些文件。不迁移G4实体。
- `munition-g2-core` / GPT：[控制/预测前置已交付](docs/ai/tasks/2026-10-12-munition-g2-core.md)，源码占用结束，G2可继续。固定子步舵面/舵角存档/共享5Hz预测；9186核心+18边界通过。覆盖下方Grok登记时“缺接口”旧结论；滑翔弹实体仍待迁移。三包已部署，保留G1/G3。
- `munition-g1-registry` / GPT：[注册接口已交付](docs/ai/tasks/2026-10-12-munition-g1-registry.md)，源码占用结束。schema2兼容旧1，后续中弹/近距弹进度见Grok条目；旧包部署记录已被下方最新基线取代。
- **阶段结论：用户明确确认G0验收通过，G1注册前置已补齐，可按新接口接入。** 最新15发复测：引爆15、切换65、近似续飞483、地形等待0、数值失败0、结束弹/租约0；此前“不放行G1”均为历史阶段结论。专项未测项仍保留后续待办，不冒充已测。
- `munition-farflight-20261012` / GPT：[远距续飞修复](docs/ai/tasks/2026-10-12-munition-terrain-followup.md)已封存部署三包；源码占用结束。近似授权续飞/两秒预取/独立生成器/严格船体缺块/分原因诊断；169地形+12实际Runtime替身回归。15发远距实机已过；完整爆炸区域/入水规则与专项测试转后续。备份`backups/munition-farflight-20261012-193821`。
- `munition-runtime-20261012` / GPT：[原型记录](docs/ai/tasks/2026-10-12-munition-runtime.md)。4子步6DOF/存档/独立同步/索引/烟优化已交付，源码占用结束；后续远飞与G0用户结论见上方，不能再按本卡旧停点阻塞接入。
- `munition-acceptance-20261012` / GPT：[修复证据](docs/ai/tasks/2026-10-12-munition-acceptance-fixes.md)，无源码占用。旧远飞失败已被后续修复/用户G0通过取代；存档/多人/压力仍待游戏测试。[旧交接/发行快照](docs/ai/archive/2026-10-12-g2-handoff-before.md)保留原文。
- `aero-review-20261012` / GPT：[气动审查完成](docs/ai/tasks/2026-10-12-missile-aero-review.md)，单位/子步/增能问题已留复现，尚未修复；本轮未部署。
- 本会话：10 份 CAI 蓝图打进 jar；xgetl 认船/打点仍在。
- `munition-g1-ordinary` / Grok：[G1 中弹](docs/ai/tasks/2026-10-12-munition-grok-batches.md)。kind 2 已部署三包，SHA256 `6DF5E0D9…`。协议 353/munition2。
- `munition-g2-glide` / Grok：[G2](docs/ai/tasks/2026-10-12-munition-grok-batches.md)。kind 4 已部署三包，SHA256 `0706F7EF…`。受管跳过旧 trail 定速。协议 353/弹药 3。游戏验收未做。
- `munition-g3-fox2` / Grok：[G3 近距红外](docs/ai/tasks/2026-10-12-munition-grok-batches.md)。kind 3 `closemissile_1tanshe` 已接目录和制导观测。默认仍关。registry 50、runtime 70、farflight 12、client 134、kernel 73841。未打包。中距及以后未接。
- `workflow-20261012` / GPT：[工作模式整理已完成](docs/ai/tasks/2026-10-12-workspace-workflow.md)，没有占用游戏源码。
- `munition-terrain-baseheight` / Grok：[阶段3基础高度](docs/ai/tasks/2026-10-12-munition-terrain-followup.md) 第 1–2 项只留 `AmmoBaseHeightService`，默认关闭。删掉重复 `BaseHeight*` 后替身测试 114 项通过。未改 Runtime 续飞，未跑 Gradle，未部署。第 3–7 项仍待做。
- [稳定性待验](docs/ai/tasks/2026-10-12-stability-followup.md)：尚未开始修复；owner 待分配，不能写成“已解决”。
- 原有其他会话是否仍在运行未知；不要把旧流水的职责表当实时锁。动共享文件前核对文件变化和用户当前任务。

## 运行/发布基线（有日期的快照，不替代现场核对）
- 2026-10-12 Grok G2滑翔弹：海猴/TAOV2/2.3c同包，57,414,297字节，SHA256 `0706F7EFFDB2DD3B158A7451C1E1D84378662E96D22204C6E9376FBE916BA7C0`。覆盖前无java/javaw。主353/弹药3。含已接 kind 2/3。游戏验收未做。专用服未部署。
- 日常动态信息：`python tools/ai/workspace.py context`；部署前加 `--hash`，核对所有目标与源码范围。
- 构建/部署及双端要求：[环境说明](AGENTS_DEV_ENV.md)。**必须双端同jar全退再进**，不用重新入库。schema2存档降级旧jar需配套旧存档。
- `D:/5-hot352` 为旧玩家测试样品，不能把主线升协议包放进去；细则见 [边界约定](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。
使用任务卡写明 owner/基线/文件范围/下一步；文件交接不是互斥锁，不能两边同时覆盖同一文件。

## 最近结果（最多 3 条）
- 2026-10-12 GPT G2核心：封存jar跑9186项通过；源9186+边界18+旧内核73841+注册50+存档70+Runtime12+客户端134过。13027份源码/资源构建一致；证据`build/releases/20261012-munition-g2-core`。
- 2026-10-12：G3 近距红外 kind 3 进源码，默认关闭。寻的只写 FlightGuidance。替身 registry 50、runtime 70、farflight 12、client 134、kernel 73841。未打包。游戏点火/近炸未测。
- 2026-10-12：G2 滑翔弹 kind 4 已部署三包。SHA256 `0706F7EF…`。registry 55、runtime 70、farflight 12、client 134、kernel 73841。游戏未验。

## 去哪里查
- 重要修复经验：[索引](工作经验/INDEX.md)；过程/失败试法在本任务卡，原始日志保留原路径。
- 完整旧交接与原始规则：[归档目录说明](docs/ai/ARCHIVE.md)。不要从头读取 852 KB 旧文件。
- 活跃交接不放历史符号长名单、完整堆栈、聊天、重复协议史；按关键词搜索归档或对应模块。
