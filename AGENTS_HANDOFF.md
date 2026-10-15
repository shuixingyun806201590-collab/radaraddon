# 当前交接（短索引，禁止追加长流水）

更新时间：2026-10-15；维护本页前先重读，只修改自己的条目。

## 当前任务与范围
- 本会话 / Grok：C4 **代码审查通过**，分支 `cr-c4-destruction-perf`。[C4](docs/ai/tasks/2026-10-14-cr-c4-destruction-perf.md) / [复审](docs/ai/reviews/2026-10-15-c4-rework-review.md)。排队改为双任务 `heldBack` 实测。不合整合线，等 PL-001 #3 打船。不占共享文件。未覆盖三包。
- `eo-tgp-g1-g6` / Grok：[占用](docs/ai/tasks/2026-10-14-eo-tgp-feel-grok.md) G1–G6 已构建三包，运行待验。不占 `RadarAddonNetwork`/`ShipYardOps`。不抢 G4/C8/C9。
- GPT：[破坏候选版/待验](docs/ai/tasks/2026-10-13-weapon-destruction.md)：三包1BC157C8已备份部署；保留Cursor C3/H1/H2；3093回归/54入口源码过，游戏、压力及剩余架构缺口未过。D:/5其他工作不合并。
- Claude修破坏5项(未构建)；Grok实测:[卡](docs/ai/tasks/2026-10-13-weapon-destruction-grok-test.md)
- `ds-ai-workbench-v2` / Grok待实施、GPT代码验收：[工坊](docs/ai/tasks/2026-10-13-ds-ai-workbench-grok.md)；[学习脑/联合AI](docs/ai/tasks/2026-10-13-ds-learning-brain-grok.md)。设计就绪，64项检查；[机动/IR修复](docs/ai/tasks/2026-10-14-missile-authority-ir-grok.md)待Grok实施。未实现、训练或部署。
- `agm-complete-20261013` / 总范围未完：[AGM总交接](docs/ai/tasks/2026-10-13-agm-complete-grok.md)。A11未迁移，实机未验。
- `munition-terrain-perf-20261013` / P1已交：[区块卡](docs/ai/tasks/2026-10-13-munition-terrain-perf-grok.md)。无性能采样，不能标达成。
- `missile-aero-20261013` / GPT补齐T1/T2：[返修卡](docs/ai/tasks/2026-10-13-missile-aero-gpt-review.md)。仅静态检查，未运行新探针。
- `munition-final-audit` / GPT：[全批验收与修复](docs/ai/tasks/2026-10-12-munition-final-audit.md)，本轮代码修复/封存/三包部署完成，无占用。仍仅kind0–5首批，不能写全弹种G0–G4通过；实机/压力/弹间扫掠等缺口见卡。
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
- 2026-10-12 GPT验收修复：海猴/TAOV2/2.3c同 SHA256 `2923C5744B8EA5F34642BC843F0498076424FC609B31A98109BD92092A9F458C`，57443825字节。主353/弹药6/schema3。覆盖前无Java；专用服未部署。旧Grok G4包 `7E416326…`已备份。
- 日常动态信息：`python tools/ai/workspace.py context`；部署前加 `--hash`，核对所有目标与源码范围。
- 构建/部署及双端要求：[环境说明](AGENTS_DEV_ENV.md)。**必须双端同jar全退再进**，不用重新入库。schema3存档降级旧jar需配套旧存档。
- `D:/5-hot352` 为旧玩家测试样品，不能把主线升协议包放进去；细则见 [边界约定](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。

## 最近结果（最多 3 条）
- 2026-10-15 Grok：C4 代码审查通过。排队改为双任务队列测 `heldBack`。等 PL-001 #3 打船后再合整合。未覆盖三包。
- 2026-10-13 GPT：补齐探针角度、停追锁存及回转历史统计；S1/S2静态通过。未测试/构建/部署。
- 2026-10-12：G3 低空哑弹替身仍有效。地形高度第3–7项未做。见 [地形后续卡](docs/ai/tasks/2026-10-12-munition-terrain-followup.md)。

## 去哪里查
- 重要修复经验：[索引](工作经验/INDEX.md)；过程/失败试法在本任务卡，原始日志保留原路径。
- 完整旧交接与原始规则：[归档目录说明](docs/ai/ARCHIVE.md)。不要从头读取 852 KB 旧文件。
