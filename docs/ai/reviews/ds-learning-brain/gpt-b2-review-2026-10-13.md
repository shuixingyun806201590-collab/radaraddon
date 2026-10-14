# 学习脑 B2 代码复审

2026-10-13，GPT 实际读代码、运行生产类回归并修复。结论：本次列出的记录/生命周期/存取缺陷已修；**B2 整阶段未通过，不能按任务卡进入 B3**。未训练、未进游戏、未部署；不评价实战收益。

## 验收依据与范围

本地 HEAD `7419db684e49d2ee3f417a64004e87b1e05201f4` 加共享未提交实现；不是可孤立的已提交 B2 diff。没有覆盖其他会话工坊/弹药改动。

GitHub 仓库没有 issue，正式卡在文件里。已读取远端 main `5f796a63daed05108e54ac5ebb52a1ed42069b53` 的 [学习脑任务卡](https://github.com/shuixingyun806201590-collab/radaraddon/blob/5f796a63daed05108e54ac5ebb52a1ed42069b53/docs/ai/tasks/2026-10-13-ds-learning-brain-grok.md)、[施工验收](https://github.com/shuixingyun806201590-collab/radaraddon/blob/5f796a63daed05108e54ac5ebb52a1ed42069b53/docs/ai/designs/ds-learning-brain/03-implementation-acceptance.md) 和雷达导弹专项相关条款。

本轮改动：`deadlystrike/learn` 的 Trace/Episode/Session/Budget/Pilot/Log/Json/Reward/ApproxEnv/TrainBridge/GameTrainAdapter；`FighterAirPilot` 仅把 RTB 归因改为精确许可；`DsServerTick` 增加每世界结算心跳；新增 `tools/ai/test_ds_learning_b2_review.py`。

## 已修复

1. 一次齐射共用一行 outcome，命中一发会把另一发也写成命中。现在每发独立，行摘要只表示第一发；同一事件包含不同弹时不互相屏蔽，同一弹只结算一次。
2. 拒绝早于发射、非有限或非正有效伤害；过期结果不得修改已冻结局。结算期结束前不可作为稳定训练样本。
3. 原先行数虽然限 32，`dropped`、逐弹索引、历史局和世代表仍会增长。现在单局最多追踪 128 发、单回执 8 发、进程保留 128 局；超预算显式缺口，淘汰冻结且撤索引，不伪装完整样本。
4. 世界关闭会清理退役局与索引；RTB 绑定世界许可而非全局船号；每世界心跳完成结算，最后一架飞机退役后也不会永远悬挂。
5. 日志原来丢失 threatened/closing/aligned/ammo 等字段、手工截字符串误收半文件，并输出非 JSON 的 NaN。改 schema 2 有界严格解析，保留观测、逐弹结果、奖励计数、critic、封口/结算状态；未知数为 null。旧 schema/坏数据标不可训练，不伪造缺失观测。
6. 读取上限 64 KiB，限制层级/节点/行/弹数量；保存为同目录临时文件、落盘后原子替换。失败标缺口，不用半文件覆盖旧档。加载的离线 ID 不再推进活跃局编号，不能借极大 ID 溢出运行分配器。
7. 桥拒绝非法船号、NaN/小数时钟、非整数或超界 dt、非法布尔、重复/倒退时间；失败不吞序号或重置原局。输入逐行读取有界。当前 `reset <shipId> 1` 的尾部标记固定为协议 1；未实现其他 reset 规格。
8. 非有限伤害和负经过时间不产生正奖励；无发射或非法计数的命中率为未知。

原始新增 17 个独立探针先得到 13 个失败；修复后扩至 41 个并全部通过。没有把原实现摘要当测试证据。

## 阻止 B3 的未实现项

这些是生产链缺口，不能通过再加单元测试或改完成文案消除：

- **真实结果归因（C09/C23）**：`AiNoseGun.fireCounted` 只返回成功生成数量；学习 shotId 在发射后分配，未绑定弹体 UUID/逻辑弹身份。`DsLearnTrace.report` 在游戏源码没有调用点，只由测试手工调用。须从真实有效伤害/终结入口关联原 episode/decision/shot，覆盖部分生成失败、迟到、重复、友伤和击杀。现接口无 victim ID，kill 仍保守上限一局一次，不能声称完整助攻/击杀归因。
- **生产记录落盘（C25）**：`DsLearnLog.save` 仅测试调用。单文件原子写和内存容量修好了，但没有生产记录队列、磁盘总配额和有界后台写入；不能在游戏 tick 直接套同步 save。
- **训练环境与游戏 reset（C20/C21/C22）**：`DsApproxEnv` 是外部输入观测→规则提案的夹具，没有动作驱动的状态演化/下一观测/奖励闭环。`DsGameTrainAdapter` 只是记录转发，没有真实 reset/实体、预约和旧弹清理代码。缺这些代码应写未实现，不只是未运行。Python worker 客户端、统一 schema manifest、超时/崩溃/重启恢复尚无交付。
- **导弹 B2 前置（RW10–17/23）**：正式卡明确 B2 要导引来源合同、真实发射/终结事件与逻辑 shot 身份。当前学习模块没有这条生产接线；B3 才是其后的训练/推理和一种实际导弹完整闭环，不能把 B2 前置一起推迟。

返修应继续在 B2，按正式卡补这些接缝并交生产入口测试；不是要求现在跑实战或证明变强。B3 的 BC、循环 PPO、受限导出、Java 推理此次未开始。

## 已运行验证

- 新增 B2 故障回归：41；原 B2：44（含真实 Java worker 行协议进程检查）。
- B0：15；B1：32；真实机炮边界：20；幽灵生命周期：8；规则：29；调度：56。共 245 个断言通过。
- 测试直接编译/调用生产 Java 逻辑；机炮/幽灵测试替换世界边界。搜索结果只是缺口定位，不冒充真实命中/游戏环境测试。
- C20/C23/C25 为部分通过；C21/C22 与 RW 生产链仍缺实现。未运行真实训练、客户端/专用服战斗或性能压测。
- `reobfJar --offline` 成功，含 `compileJava` 与 `sealCores`；封存 f/r/p 三文件存在，三个 Work 类不存在。候选位于 `build/releases/20261013-ds-learning-b2-review/`，日志为 `build/ds-learning-b2-review-build.log`；hash/源码指纹见该目录 verification.json 和任务卡。未部署。
