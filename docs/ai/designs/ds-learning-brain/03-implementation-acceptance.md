# 施工位置与代码验收

入口：[任务卡](../../tasks/archive/2026-10-13-ds-learning-brain-grok.md)。路径前缀 `P=src/main/java/com/yourname/radaraddon/`。新类均是建议接口，不代表设计基线已有实现；根目录约束要求关键路径数据类型为顶层类。

必做补充：[雷达与导弹专项](04-radar-missile-learning.md)。实际传感器操作、无人扫描、发射后支持、导引信息来源及 RW01–RW24 一并验收；与本页 C01–C40 合计64项。B0–B3除机炮最小闭环，还必须打通一种实际导弹的传感→发射→结果链，不能只留接口。

## 1. 逐文件修改

### 现有生产接入点

| 文件/函数 | 要做的工作 | 防回归边界 |
|---|---|---|
| `P/ai/FighterAirPilot.java`：tick/refreshGraph/机炮及 envelope | 在已实现 V2 路由内部接 learned policy 提案；低层求解接受显式目标/参数；保持旧 V1 分支 | 禁止模型之后再跑旧战术覆盖；不改当前气动任务的方程 |
| `P/deadlystrike/DsWorldView.java` | V1 保留；新 observation adapter 不把此单目标类硬扩成全系统状态 | 区分未知/无目标/真实零值；schema 明确 |
| `P/ai/AiMissileTargeting.java`：pickBvrShip/stillLegalBvr | 复用合法性/IFF 能力，但新传感服务单独过滤合法发现；执行时再校验目标 | 不直接将全船枚举结果给 actor，不能只凭距离认定发现 |
| `P/deadlystrike/DsShipBrain.java`：tickLevel/tickShip | surface V2 policy 路由，共享单次控制租约；替换固定前32单位截断为有界公平调度或复用 V2 服务 | 不能持续饿死后部单位；不解除 xgetl 跳过就草率接管 |
| `P/deadlystrike/DsMissileShipAirframe.java` 及其真实控制调用链 | B0 搜索 `DsMissileShipAirframe`、`xgetl`、运动/武器调用与 Mixin，写出实际拥有者和接缝；按能力适配 | 未找到真实入口则导弹舰生产接入 BLOCKED；不写假成功桩 |
| `P/deadlystrike/DsAirPilotClaim.java`、`DsServerTick.java` | 沿用工坊世界/单位世代控制权，队伍计划无额外执行权 | 玩家接管、ghost/raid、多个 host 不得双重驱动 |
| `P/ai/AiNoseGun.java`、`AiTailGun.java`、`P/deadlystrike/DsFireGate.java` | 在真实成功发射及实际结果接缝附带 episode/decision/shot 归因；复用 V2 receipt | 部分生成失败不多记；不调整伤害、弹道/冷却/库存 |
| `P/deadlystrike/DsRtbRefresh.java` 与 V2 lifecycle | 新单位重置隐藏状态、撤销队伍旧租约；模型配置随完整资产恢复 | RTB 不算击杀；旧弹丸不得记入新出生单位 |
| `P/block/entity/DsConsoleBlockEntity.java`、`BvrAirBrainBlockEntity.java` | V2 envelope 含策略引用、状态版本；保持未知数据 | 不存模型大块权重/敌人记忆到每个 BE |
| 工坊 `DsBrainSpec/DsAssetCodec/DsAiBundleCodec/DsAssetRepository`（G1/G4新增） | 增加策略槽及锁定模型依赖、大小限制和迁移，沿用完整包事务 | 不能按文件名找模型；缺依赖显式降级/拒绝 |
| 工坊 `DsAiWorkbenchScreen` 及 controller（G5新增） | 策略选择/状态/版本、训练状态、回退原因、协作角色 | UI 只显示真实状态；训练未运行不显示“已学会” |

B0 输出 `docs/ai/reviews/ds-learning-brain/entrypoints.md`：每个类型的创建→控制权→观测→决策→运动→发射→结果→保存/销毁链路，准确文件/方法/HEAD。当前设计未读全弹药结果 hook 和 xgetl 私有控制实现，必须在这步解决，不能把未知写成已经具备。

### 新增纯逻辑与适配层

统一放 `P/deadlystrike/v2/learning/`，避免在 FighterAirPilot 增加新的几千行 switch。

| 子目录 | 建议顶层类型 | 职责 |
|---|---|---|
| `observation/` | `DsTacticalObservation`、`DsTrackSnapshot`、`DsObservationEncoder`、`DsSensorAccess` | 有限观测、mask、时间/单位/来源；encoder 纯 Java，世界访问在 adapter |
| `policy/` | `DsTacticalPolicy`、`DsLearnedPolicyModule`、`DsFallbackPolicy`、`DsSkillCatalog`、`DsActionMask`、`DsPolicyDecision` | 技能/目标/参数合同与 V2 module scheduler 接缝 |
| `inference/` | `DsPolicyModel`、`DsFixedGruActor`、`DsInferenceService`、`DsInferenceRequest/Result`、`DsPolicyMemory` | 固定架构 CPU 推理、有界调度、世代/时效检查 |
| `squad/` | `DsSquadCoordinator`、`DsSquadPlan`、`DsRoleAssignment`、`DsSquadMessage`、`DsEngagementReservation` | 能力分工、有限共享、租约、计划终止/重分配 |
| `experience/` | `DsExperienceRecorder`、`DsTransition`、`DsCombatOutcome`、`DsOutcomeAttribution`、`DsRewardFunction` | 真实回执/事件、去重归因、有界数据写入、奖励纯核 |
| `model/` | `DsModelManifest`、`DsModelRef`、`DsModelRepository`、`DsModelValidator`、`DsModelPromotion` | 模型固定版本、导入/晋升/回退、资产闭包 |
| `training/` | `DsTrainingEnvironment`、`DsTrainingSession`、`DsTrainingBridge`、`DsScenarioSpec` | reset/step/session/episode、批量协议、生命周期 |
| `adapter/` | `DsWorldObservationAdapter`、`DsFlightSkillAdapter`、`DsSurfaceSkillAdapter`、`DsShotSolutionAdapter`、`DsGameTrainingAdapter` | 唯一 MC 边界，连接实际世界/飞控/武器/游戏训练 |

`DsSquadCoordinator` 只能返回计划；`DsTacticalPolicy` 只能返回提案；`DsOutcomeAttribution` 只能读事件；只有现有 V2 世界执行 adapter 能改变世界。此分工用生产依赖方向测试/代码审查保证，而非类名自称无副作用。

### 训练工具

新增 `tools/ai/learning/`：

- `schemas/`：观察、动作、模型、transition、桥协议的唯一版本化规格/金样本。Java/Python 使用同一 schema manifest，不手填两份不同字段顺序。
- `env_bridge.py`：常驻 Java worker RPC、超时/关闭/批处理、reset 失败处理。
- `models.py`、`train_bc.py`、`train_recurrent_ppo.py`、`train_mappo.py`：真实 PyTorch autograd/optimizer、掩码、时序、checkpoint。
- `collect.py`、`datasets.py`：轨迹校验、数据分区、版本过滤、容量和来源索引。
- `league.py`、`evaluate.py`：冻结对手、种子清单、成对评估、消融和报告；阈值未配置拒绝晋升。
- `export_actor.py`、`verify_export.py`：固定网络权重+manifest、Java/Python 金样本；不 export critic。
- `configs/`、`scenarios/`、`README.md`、锁定训练依赖清单：命令、版本/算力说明、可复现实验。

训练库不打入模组；Forge 运行不导入 Python。依赖下载/版本来源须明确，GPU 不可用可以 CPU smoke，但不能因此声称完成大规模训练。

## 2. 阶段交付细则

**B0**：读实际 HEAD 与工坊进度，锁定入口/控制权和结果数据可用性。保存 V1 夹具、建立规则策略固定种子基线（代码夹具，不冒充游戏数据），定义 schema 和初始资源预算。

**B1**：规则 fallback 与同一 learned module 接口先贯通；新传感观测、技能候选、mask、目标映射、V2 receipt/抢占/过期路径。必须有战斗机生产入口测试，不能仅调用单独的 scheduler。

**B2**：体验链与训练桥可驱动生产纯逻辑；同时交付近似边界和游戏适配入口，准确标注未运行部分。记录/加载一局、正确 reset 后第二局不继承第一局状态。

**B3**：真实 BC/RPPO 更新、checkpoint 恢复、导出/Java 多步对照、非测试开关的生产推理路由。可在小型确定性环境证明参数确实更新且对奖励变化敏感；该 smoke 不证明真实空战表现。

**B4**：四种载具的协作协议接通，2单位/混编/缺员场景、MAPPO 的 actor/critic 观察隔离、可训练合同/单位策略、对手池。固定分工调度先作为规则基线；报告哪些协作决策已由网络承担。

**B5**：策略作为工坊完整资产保存/导入/应用；模型版本锁定、回退和神经状态生命周期；短期对手统计可解释、可关闭。没有模型也能稳定运行规则模式。

**B6**：固定架构运算上限/线程和内存预算、异步过期结果、停服/卸载；记录模型验证和登记/晋升操作。统计推理与观察成本，不把本机微基准换算成服务器无限并发承诺。

**B7**：执行以下代码测试、审阅实际生产调用链与 diff、编译/封存构建；提交未训练/未游戏验证清单。若工坊某接口仍未实现，相关生产案例 BLOCKED，不允许用临时 mock 接线标完成。

## 3. 代码验收用例（C01–C40）

所有测试调用实际生产 Java/Python 实现；fake 仅替换世界、时间、物理、武器、磁盘/线程等边界。regex/source assertions 只作补充。每项记录 PASS/FAIL/BLOCKED/NOT_RUN、测试入口及日志。P0/P1 未解决不放行代码。

| 编号 | 必须证明 |
|---|---|
| C01 | 四种载具真实入口及控制拥有者可追踪；xgetl 不是停在早退路径；缺支持如实 BLOCKED |
| C02 | V1 夹具保持；V2 同拍只有一个控制者，legacy envelope/自动尾炮不越过仲裁 |
| C03 | 隐藏敌方真实状态改变而合法观察不变时 actor 输入/决策分布不变；IFF 合法与传感发现分开 |
| C04 | 缺失数值、单位/坐标、归一化、mask、age/expiry 正确；未知距离非零距离 |
| C05 | 航迹槽重排/删除/重用拒绝旧目标绑定，过期队友信息按通信契约衰减 |
| C06 | 条件动作 mask、目标/参数范围和 fallback 均合法；无枪/无机动不会凭空具备能力 |
| C07 | 技能经过实际 V2 arbitration→adapter→receipt；保护抢占、有限承诺与齐射恢复满足工坊契约 |
| C08 | 武器物理状态唯一；网络动作/模型重载/队友指令不重置库存冷却或重复发射 |
| C09 | 提案、改写、实际执行分别记录；部分生成成功和拒绝都准确归因 |
| C10 | 数值异常、无模型、schema 错、过期推理均明确降级；不会盲射/永久失控 |
| C11 | 源码调用真实 autograd/optimizer；固定可学习 smoke 权重更新、损失/奖励响应有证据；随机权重不冒充成果 |
| C12 | 条件 logProb、masked entropy、连续参数变换 Jacobian 与独立数学参考吻合；全 mask 有合法 fallback |
| C13 | GRU padding/burn-in/hidden reset/sequence minibatch 正确；不同单位/episode 无内存串扰 |
| C14 | dt 折扣、GAE、terminal/truncation/bootstrap 由手算小序列验证；异常截断不被当正常终止 |
| C15 | PPO 旧策略日志与概率对应；旧版本/有缺口轨迹被拒，执行器改写不伪造采样 logProb |
| C16 | BC/训练/验证/评估数据分区可检查；critic 真值和归一化统计不泄露至 actor |
| C17 | checkpoint 恢复 optimizer/RNG/config/normalization；同版本固定种子重复的容差与不可确定性有说明 |
| C18 | Java/Python 对同一固定网络多步 logits/hidden/distribution 参数在约定容差内，含不同 mask 与缺失观察 |
| C19 | manifest 错 shape、维度乘积溢出、超大文件、错误 hash、NaN/Inf、未知架构全部拒绝且无大分配 |
| C20 | Java worker 协议 reset/step/sequence/超时/崩溃/取消/关闭可恢复；stdout 日志不污染 RPC |
| C21 | 游戏训练适配代码复用实际生产感知/动作边界；近似环境明确区别，不复制理想业务实现替代 |
| C22 | reset 清除本局任务/实体/预约，旧弹/迟到事件不串局；不能清理则 worker 失败而非脏启动 |
| C23 | shot/outcome 唯一 ID 去重；实际伤害/助攻/击杀与 UNKNOWN 分开；RTB/卸载不算击杀 |
| C24 | reward 手算夹具覆盖重复事件、永不接战、刷阶段、友伤互刷、无限等队友、重生补弹；无开火命中率 N/A |
| C25 | 记录队列/磁盘限额、丢失标记、半文件恢复成立；记录故障不阻塞游戏或静默污染 PPO |
| C26 | 队伍合同与本地能力一致，单位可拒绝/自保；死亡/失联/换阵营撤销租约并重分配 |
| C27 | 通信延迟/丢失/过期/跨维度隔离可测；队伍服务不读取 actor 无权获知的敌状态 |
| C28 | 目标预约、获准、发射、结果分开；超时/失败释放，无全队原子发射假设；自卫不被预约永久阻塞 |
| C29 | 混编/缺员/队伍重排、替补/重生、过期 epoch 不串计划；每阶段有 deadline 与退化动作 |
| C30 | MAPPO alive/active mask、团队奖励/个体成本、角色条件头正确；critic 不随 actor 导出 |
| C31 | league 固定对手 hash/种子、候选冻结；多对手/不追击者/通信消融入口可运行，结果未测明示 |
| C32 | blueprint 完整包可离线携带模型闭包；同名不同模型不混淆，缺依赖/未来 schema 有明确结果 |
| C33 | 热切换 policyGeneration、防旧结果与 hidden 污染；承诺段切换、host换权、重生/重载契约可测 |
| C34 | 世界/玩家接管/停服卸载终止推理任务与队伍控制；模型共享但神经状态不共享；无 Level 泄漏 |
| C35 | 有界任务队列、每单位单在途、最新快照合并、公平调度、禁止 tick 等待 future；超预算正确降级 |
| C36 | 微基准报告 CPU/线程/模型规模、观察与推理分项、单位数、p50/p95/p99、队列/超时；不得用平均值掩盖卡顿 |
| C37 | 晋升需明确评估/权限/门槛；缺结果或阈值 PENDING 拒绝自动晋升，rollback 不丢旧稳定引用 |
| C38 | 工坊规则/学习/降级与训练状态真实，保存/apply ACK不串草稿；解释来自回执而非生成故事 |
| C39 | 短期对手统计只用合法可观察事件、样本置信度/容量/衰减正确；不持久存玩家身份画像 |
| C40 | Java17完整compileJava/reobfJar含sealCores、旧回归、独立通道协议/编解码检查；未部署/未实机验标明 |

## 4. 性能和报告要求

初始目标预算建议：全 AI 观测/派发主线程额外耗时 p95 不超过 2ms/tick；全部神经系统主线程最坏工作有数量预算，超限轮转；这是待测目标，不是已承诺的保证。小模型推理在独立有界线程批量处理。测试至少配置 1/8/32/64 个单位、四种载具比例，报告硬件、真实参与数量/推理频率及退化率。大量目标存在时也要测 observation 构建，而非只测矩阵乘法。

主线程阶段必须有结构性界限（实体读取上限、缓存、候选配额），不能靠另一个线程事后计时挽救已经阻塞的扫描；不加载未加载区块收集神经输入。保护逻辑及现有物理所需预算单独列出。

建议测试入口：`tools/ai/test_ds_learning_contracts.py`、`test_ds_learning_runtime.py`、`test_ds_learning_assets.py`、训练目录下算法/导出/桥测试。可用仓库既有 javac/subprocess 方式执行生产纯 Java 核；完整 Forge 编译确认适配器类型和生产入口。不要求为每行写镜像测试，优先故障边界和跨层接线。

审查报告同时列出：

1. **代码状态**：哪些 C 编号实际运行，哪些只静态检查、哪些 BLOCKED。
2. **模型状态**：是否有真实训练产物、训练环境种类/版本、训练 seed、是否通过独立评估；没有则清楚写没有。
3. **游戏状态**：当前用户范围为未验；不输出推测命中率或提升百分比。

GPT 必须检查实际 diff/生产路径/测试实现，Grok 的成功摘要或日志只能作为提交证据，不能写成 GPT 已亲自运行。完成代码验收不替用户批准正式游戏中的模型晋升或部署。
