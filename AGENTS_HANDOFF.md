# 当前交接（短索引，禁止追加长流水）

更新时间：2026-10-12；维护本页前先重读，只修改自己的条目。
旧会话已加载的长指令可能仍在上下文：请重新读根 AGENTS；新规则不要求全文读取历史。

## 当前任务与范围
- `munition-final-audit` / GPT：[全批验收与修复](docs/ai/tasks/2026-10-12-munition-final-audit.md)，实施中；占用Runtime/同步显示、模块弹入口、MGS受管寻的边界与相关测试，不扩新弹种。
- `munition-g34-core` / GPT：[G3修复/G4接口已交付](docs/ai/tasks/2026-10-12-munition-g34-core.md)，占用结束。失锁/哑弹已修，计算器与穿透接口已补。G4首批见下方，整批未实机验收。
- `munition-g2-core` / GPT：[控制/预测前置](docs/ai/tasks/2026-10-12-munition-g2-core.md)已交付，无占用。最新发行见下方 G4。
- `munition-g1-registry` / GPT：[注册接口已交付](docs/ai/tasks/2026-10-12-munition-g1-registry.md)，源码占用结束。schema2兼容旧1，后续中弹/近距弹进度见Grok条目；旧包部署记录已被下方最新基线取代。
- **阶段结论：用户明确确认G0验收通过，G1注册前置已补齐，可按新接口接入。** 最新15发复测：引爆15、切换65、近似续飞483、地形等待0、数值失败0、结束弹/租约0；此前“不放行G1”均为历史阶段结论。专项未测项仍保留后续待办，不冒充已测。
- `munition-farflight-20261012` / GPT：[远距续飞修复](docs/ai/tasks/2026-10-12-munition-terrain-followup.md)已交付，无占用。15发远距是上一基线。最新发行见下方 G4。
- `munition-runtime-20261012` / GPT：[原型记录](docs/ai/tasks/2026-10-12-munition-runtime.md)。4子步6DOF/存档/独立同步/索引/烟优化已交付，源码占用结束；后续远飞与G0用户结论见上方，不能再按本卡旧停点阻塞接入。
- `munition-acceptance-20261012` / GPT：[原型修复证据](docs/ai/tasks/2026-10-12-munition-acceptance-fixes.md)，无占用；旧远飞失败已被G0通过取代，存档/多人/压力专项待测。[旧交接](docs/ai/archive/2026-10-12-g34-handoff-before.md)。
- `aero-review-20261012` / GPT：[气动审查完成](docs/ai/tasks/2026-10-12-missile-aero-review.md)，单位/子步/增能问题已留复现，尚未修复；本轮未部署。
- 本会话：10 份 CAI 蓝图打进 jar；xgetl 认船/打点仍在。
- `munition-g1-g3` / Grok：[批次](docs/ai/tasks/2026-10-12-munition-grok-batches.md)。kind 2/4 在更旧的包里；kind 3 替身 lifecycle 30。实机未验。
- `workflow-20261012` / GPT：[工作模式整理已完成](docs/ai/tasks/2026-10-12-workspace-workflow.md)，没有占用游戏源码。
- `munition-g4-heap` / Grok：[G4 HE/AP](docs/ai/tasks/2026-10-12-munition-grok-batches.md)。kind 5。通道 5，主353/schema3。CORE/导引/特殊弹头仍走旧路径。三包已覆盖，实机未验。
- `munition-terrain-baseheight` / Grok：[基础高度](docs/ai/tasks/2026-10-12-munition-terrain-followup.md)。第1–2项完成，服务默认关。第3–7项未做。
- [稳定性待验](docs/ai/tasks/2026-10-12-stability-followup.md)：尚未开始修复；owner 待分配，不能写成“已解决”。
- 原有其他会话是否仍在运行未知；不要把旧流水的职责表当实时锁。动共享文件前核对文件变化和用户当前任务。

## 运行/发布基线（有日期的快照，不替代现场核对）
- 2026-10-12 Grok G4：海猴/TAOV2/2.3c 同 SHA256 `7E4163263629ACC14B3316B369F9F20AD3268F27C910033EF4E1E50B8C65DA51`，57442065字节。主353/弹药5/schema3。覆盖前无 java。专用服未部署。上一包 `8D9E83C3…`。
- 日常动态信息：`python tools/ai/workspace.py context`；部署前加 `--hash`，核对所有目标与源码范围。
- 构建/部署及双端要求：[环境说明](AGENTS_DEV_ENV.md)。**必须双端同jar全退再进**，不用重新入库。schema3存档降级旧jar需配套旧存档。
- `D:/5-hot352` 为旧玩家测试样品，不能把主线升协议包放进去；细则见 [边界约定](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。
使用任务卡写明 owner/基线/文件范围/下一步；文件交接不是互斥锁，不能两边同时覆盖同一文件。

## 最近结果（最多 3 条）
- 2026-10-12 Grok G4：kind 5 普通 HE/AP 已部署三包。替身 assembly16、resolve12、registry61、runtime70、g4runtime19、g4core9408、lifecycle30、kernel73841、client134、terrain169。实机未验。
- 2026-10-12：G3 低空哑弹替身仍有效。地形高度第3–7项未做。
- 2026-10-12 GPT：G34 计算器/穿透接口是本批依据。远距 15 发属于上一包，不是本包实测。

## 去哪里查
- 重要修复经验：[索引](工作经验/INDEX.md)；过程/失败试法在本任务卡，原始日志保留原路径。
- 完整旧交接与原始规则：[归档目录说明](docs/ai/ARCHIVE.md)。不要从头读取 852 KB 旧文件。
- 活跃交接不放历史符号长名单、完整堆栈、聊天、重复协议史；按关键词搜索归档或对应模块。
