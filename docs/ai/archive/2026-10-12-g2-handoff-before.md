# 当前交接（短索引，禁止追加长流水）

更新时间：2026-10-12；维护本页前先重读，只修改自己的条目。
旧会话已加载的长指令可能仍在上下文：请重新读根 AGENTS；新规则不要求全文读取历史。

## 当前任务与范围
- `munition-g2-core` / GPT：[控制/预测前置实施中](docs/ai/tasks/2026-10-12-munition-g2-core.md)。占用 flight、runtime 的定义/观测入口/Codec、新增 prediction 与相关测试；保留现场 G3 近距弹改动，不迁移滑翔弹。其他批次暂勿修改这几处核心文件。
- `munition-g1-registry` / GPT：[正式接口已交付](docs/ai/tasks/2026-10-12-munition-g1-registry.md)，解除G1注册阻塞，源码占用结束。统一目录/schema2兼容旧1/独立munition2；40注册+66存档+12Runtime+134客户端回归过。G1新弹尚未迁移；TAOV2/2.3c已部署，海猴运行中待退出后覆盖。
- **阶段结论：用户明确确认G0验收通过，G1注册前置已补齐，可按新接口接入。** 最新15发复测：引爆15、切换65、近似续飞483、地形等待0、数值失败0、结束弹/租约0；此前“不放行G1”均为历史阶段结论。专项未测项仍保留后续待办，不冒充已测。
- `munition-farflight-20261012` / GPT：[远距续飞修复](docs/ai/tasks/2026-10-12-munition-terrain-followup.md)已封存部署三包；源码占用结束。近似授权续飞/两秒预取/独立生成器/严格船体缺块/分原因诊断；169地形+12实际Runtime替身回归。15发远距实机已过；完整爆炸区域/入水规则与专项测试转后续。备份`backups/munition-farflight-20261012-193821`。
- `munition-runtime-20261012` / GPT：[原型交付/后续门槛](docs/ai/tasks/2026-10-12-munition-runtime.md)。4子步6DOF+两类弹+存档/独立同步/索引/烟优化已构建封存，游戏待验，默认不接管新弹；全弹种/未知地形持续飞行未完成。源文件范围见卡，修改已结束。
- `munition-acceptance-20261012` / GPT：[修复及实机验收](docs/ai/tasks/2026-10-12-munition-acceptance-fixes.md)。修复/替身回归已过；19:30用户15发→引爆15、切换17、数值失败0、结束弹/租约0，但累计地形等待1937（含近似1835），远距续飞未过。此前普通火箭/炸弹基本运行有截图证据；最新G0用户验收结论见首条，存档/多人/压力转后续。无新源码占用。
- 本任务18:54发行：57,165,111字节，SHA256 `B45ECD0AA16AAF1A709A75B8A8C7F3F8128199BBB20B0763F1FF66AF7D2BF555`；海猴/TAOV2/2.3c均已覆盖，取代下述G0历史包。封存/2942份Java源码构建前后一致；`build/releases/20261012-munition-fixes`留证。主353+munition1；专用服未部署。
- `aero-review-20261012` / GPT：[气动审查完成](docs/ai/tasks/2026-10-12-missile-aero-review.md)，单位/子步/增能问题已留复现，尚未修复；本轮未部署。
- 本会话：10 份 CAI 蓝图打进 jar；xgetl 认船/打点仍在。
- `munition-g1-ordinary` / Grok：[G1 中弹](docs/ai/tasks/2026-10-12-munition-grok-batches.md)。kind 2 已部署三包，SHA256 `6DF5E0D9…`。协议 353/munition2。
- `munition-g2-glide` / Grok：[G2](docs/ai/tasks/2026-10-12-munition-grok-batches.md)。滑翔弹发射口和 `setDeltaMovement` 已登记。自动驾驶→FlightCommand、舵面权限、预测服务仍缺。未改源码、未打包。
- `munition-g3-fox2` / Grok：[G3 近距红外](docs/ai/tasks/2026-10-12-munition-grok-batches.md)。kind 3 `closemissile_1tanshe` 已接目录和制导观测。默认仍关。registry 50、runtime 70、farflight 12、client 134、kernel 73841。未打包。中距及以后未接。
- `workflow-20261012` / GPT：[工作模式整理已完成](docs/ai/tasks/2026-10-12-workspace-workflow.md)，没有占用游戏源码。
- `munition-terrain-baseheight` / Grok：[阶段3基础高度](docs/ai/tasks/2026-10-12-munition-terrain-followup.md) 第 1–2 项只留 `AmmoBaseHeightService`，默认关闭。删掉重复 `BaseHeight*` 后替身测试 114 项通过。未改 Runtime 续飞，未跑 Gradle，未部署。第 3–7 项仍待做。
- [稳定性待验](docs/ai/tasks/2026-10-12-stability-followup.md)：尚未开始修复；owner 待分配，不能写成“已解决”。
- 原有其他会话是否仍在运行未知；不要把旧流水的职责表当实时锁。动共享文件前核对文件变化和用户当前任务。

## 运行/发布基线（有日期的快照，不替代现场核对）
- 2026-10-12：中弹 kind 2 已覆盖海猴/TAOV2/2.3c，57,386,642 字节，SHA256 `6DF5E0D949D2E938B910677E00CCFE07E7ED856F22301702DFB49BEA4DB277AE`。覆盖前无 javaw。主 353、弹药通道 2 未改包格式。专用服未部署。
- 日常动态信息：`python tools/ai/workspace.py context`；部署前加 `--hash`，核对所有目标与源码范围。
- 构建/部署及双端要求：[环境说明](AGENTS_DEV_ENV.md)。**必须双端同jar全退再进**，不用重新入库。schema2存档降级旧jar需配套旧存档。
- `D:/5-hot352` 为旧玩家测试样品，不能把主线升协议包放进去；细则见 [边界约定](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。
使用任务卡写明 owner/基线/文件范围/下一步；文件交接不是互斥锁，不能两边同时覆盖同一文件。

## 最近结果（最多 3 条）
- 2026-10-12 20:28：G1注册前置封存通过，13,015份源码/资源构建前后一致；40注册迁移/网络、66存档/表示、12Runtime、134客户端回归。生产仍两类G0弹；G1新弹游戏证据由接入批次补。
- 2026-10-12：G3 近距红外 kind 3 进源码，默认关闭。寻的只写 FlightGuidance。替身 registry 50、runtime 70、farflight 12、client 134、kernel 73841。未打包。游戏点火/近炸未测。
- 2026-10-12：G1 中弹 kind 2 已部署三包。registry 45、runtime 66、farflight 12、client 134。游戏近远命中未测。

## 去哪里查
- 重要修复经验：[索引](工作经验/INDEX.md)；过程/失败试法在本任务卡，原始日志保留原路径。
- 完整旧交接与原始规则：[归档目录说明](docs/ai/ARCHIVE.md)。不要从头读取 852 KB 旧文件。
- 活跃交接不放历史符号长名单、完整堆栈、聊天、重复协议史；按关键词搜索归档或对应模块。
