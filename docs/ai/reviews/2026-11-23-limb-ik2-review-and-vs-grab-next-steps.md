# LIMB-IK2 代码复审与后续决策：稳定性回归 + VS 抓取耦合

- 日期：2026-11-23
- 范围：`feat/limb-ik2` 的 P0/P1/P2 改造，以及下一步 VS 船体抓取架构
- 审查性质：**静态源码/提交/开发记录审查**；没有在本次评审中独立编译、跑游戏或复现实验
- 状态：**有条件通过，建议暂缓无条件合入稳定分支**
- 审查基线：`feat/limb-ik2@f24cd5189f91879c8c9aedf48150d0ccfc5dd509`
- 相关提交：`4c29a82b80e51d51d451bd797806784eae83cc2a`、`f24cd5189f91879c8c9aedf48150d0ccfc5dd509`
- 关联：`docs/ai/plans/2026-11-23-limb-tentacle-ik2-motion-upgrade.md`、`docs/ai/tasks/2026-11-23-limb-ik2-p0.md`

> 结论摘要：此次 Claude 的工作有实质进展；IK 二级姿态、加速度跟随与铰链渲染性能方向正确。但爬行场景出现可观察回归，近似采样避障并非连续完整碰撞约束，VS 船体抓取路径也尚未完成双刚体实时耦合。建议先消除回归并确定性能预算，然后开展独立的 LIMB-PHYS 工程卡。不要把开发记录的容器成绩表述为本评审独立实测。

## 1. 已做好的部分——保留而非推翻

| 改造 | 审查 | 依据/限制 |
|---|---|---|
| 二级 IK 姿态目标 | 正向进展 | `LimbIkPosture`、`LimbTentacleIK2`：舒适姿态、邻关节、连贯性、候选解渐进切换 |
| 加减速伺服 | 正向进展 | `LimbJointProfile`：角速度、加速度、jerk 与制动距离；需继续验证与物理任务状态机耦合 |
| 自身/同船触手避让 | 有限覆盖 | `LimbTentacleSpace` 采样枢轴及段中点、短时缓存；不是扫掠体连续碰撞或全局路径规划 |
| BLOCKED/UNREACHABLE | 正向进展 | `LimbTentacleStuck` 为普通瞄准引入状态与提示；不应扩大解释到所有任务 |
| 待机/抓取接近 | 有改善 | 待机姿态求解、抓生物从上方接近；需要视觉和实机场景验证 |
| 负载处理 | 初步 | 主要为持有生物的速度调整；不是通用关节扭矩/质量/惯性仿真 |
| 性能 | 有证据但需复核 | 铰链渲染批量优化，开发记录有容器场景 P 对比；其他客户端/多人/真实 GPU 未验证 |
| VS 船体抓取延迟 | 未解决 | 更新说明明确 VS 耦合任务沿用旧 IK 求解/已有船体力路径，不能将 IK2 等同于物理抓取修复 |

## 2. 开发记录里的量化结果（非本评审复测）

- `docs/ai/tasks/2026-11-23-limb-ik2-p0.md` 记录：近目标 20 关节扫掠范围 18.6 → 13.3 格，24 关节 21.7 → 14.2 格；旧版部分近目标卡死，IK2 目标到达改善。
- 离线 `TentacleIk2Test` 更新后 26/26，`TentacleIkTest` 51/51，`JointSmoothTest` 10/10。
- 容器 T/U/V/S 场景被报告通过；不能推断所有真实多人服通过。
- 铰链渲染修复前后：同一容器 llvmpipe 场景 P，4×22 关节待机 184.0 → 115.0 ms/帧、追踪 182.6 → 117.8 ms/帧；仍需要真实 GPU 与高负载服务器对照。
- P0 记录有跟随器速度曲线及最大角加速度，但客户端可见关节在受 `LimbTentacleClearance` 阻拦时仍可能出现明显的单 tick 突变；“伺服有加速度限制”不等于“最终可见动作完全连续”。

## 3. 阻止稳定合入的三个问题

### B1 / 最高优先：爬行和抓地回归（11-23 复测更正：**既有规划器死锁，非 ik2 回归**）

> 复测（容器真游戏，同台 L 各 5 次）：legacy 3/5、ik2（爬行船走旧路径）3/5，失败形态相同（回程第六臂持村民、五臂爬，45 s 超时）。原“legacy 3/3”样本过少。根因分析与进展见 [LIMB-CRAWL-FIX](../tasks/2026-11-23-limb-crawl-deadlock.md)。以下原文保留。

开发记录明确表示：legacy 的爬行测试 3/3 通过，而 ik2 的五次测试中三次有一程达到 45 秒超时；另一次目标误差 0.77 格。原因未定，且 P0-only 也曾出现类似症状。**这是已报告的回归风险，不应仅当作视觉问题。**

必须做的事：
- 重复固定 seed/固定船体质量/相同输入的 `legacy`、`ik2 P0-only`、`ik2 P1` 三组 A/B，至少记录每次通过、超时、失败模式。
- 将触手/爬行状态机的 `task`、`stage`、待抓地臂、已抓地臂、`release` 触发、`grip` 残差与实际关节角速度加入逐 tick 事件日志。
- 验证 `LimbJointProfile` 的加速/制动是否使动作阶段阈值提前/超时；确认 `LimbTentacleClearance` 硬停是否引发抓地臂不能释放的死锁。
- 失败自动导出最小复现场景/状态，避免依靠人工重复观察。
- 通过门槛：同一固定测试矩阵中不低于 legacy，且不再出现 45s 死锁；稳定前保留 `tentacleMotion=legacy` 可回退。

### B2 / 最高优先：关节/碰撞链路的硬停不连续

- `LimbJointProfile` 对它直接控制的速度/加速度有限制，但其他环节（如 clearance revert/pin、网络恢复或状态机换目标）可能瞬时改角度。
- 审查 `LimbTentacleClearance`、`coreTargets`、`LimbJointProfile.pin/resume` 和客户端包到位的完整顺序。
- 禁止通过直接把角度改回上个姿态解决碰撞；优先为阻挡关节施加有界制动、选择其他可行解、提供 STALLED/RECOVERING 状态。
- 在整体最终执行/渲染姿态上测 max |Δθ|、|Δω|、|Δα|，不能只测 profile 内部输出。

### B3 / 中优先：避障覆盖率/扩展性能

- `LimbTentacleSpace` 仅提供抽样点；可漏掉长节段、宽臂段、快速扫过障碍以及采样点之外的接触。
- 应加入胶囊/盒形段近似、非相邻节段最近距离，必要时做连续扫掠；静态方块和 VS 动态船体要使用正确坐标系。
- 同船触手 1/4/8 条、每条 20–24 关节，记录数据缓存滞后、碰撞次数、IK CPU P95/P99、GC、TPS，验证 3 tick 缓存不会在高速移动时引发穿透。
- 先采用宽相过滤和自适应计算，不要无界枚举每一对体素/关节。

## 4. VS 抓取：独立 LIMB-PHYS，不把它算成 IK2 完成项

### 旧路径源码事实（需要在最终集成分支再次核对）

- `LimbTentacle.publishShipHold()` 将被抓船的 `shipLocal` 和机械爪主线程计算出的 `grip` 世界坐标发布为 `LimbTentacleAnchor.HANG`。
- `VsFootInducer.stepAnchors()` 在目标船物理线程按当前被抓船的抓取点位置/速度计算弹簧阻尼并施加力与力矩。
- `LimbTentacleAnchor.force()` 的 HANG 是**单向拉力**、松弛长度（该调用中 0.2 格），以被抓船抓取点速度作阻尼，未直接使用**抓取者爪锚点**当前的物理步速度。
- 在已审查的主要路径中没有看到以两船物理状态在同一物理时刻求解的、双向作用且带旋转约束的抓取关节；这不排除仓库其他模块存在辅助逻辑，实施前必须以本分支最终代码为准。

### 工程判断（待实验验证，不能宣称已经测得根因）

这种“主线程离散移动世界锚点 → 目标船物理线程追弹簧”的控制方式，可能产生：
1. 物理步内的过时锚点误差，尤其高速移动时；
2. 缺少相对速度反馈而导致落后或振荡；
3. 单向 HANG 没法抵抗双向位移/控制姿态；
4. 目标船受力但抓取者未显式获得成对反作用力，物理表现不守恒；
5. 多条触手抓同一船时各自的锚点竞争、频繁抖动。

**重要**：上述是源码推导出的风险机制；真实延迟大小、主要占比还需要 profile/telemetry 才能定量确定。不要未经验证直接把责任归结为 VS Physics FPS。

### LIMB-PHYS 优先方案及可验证分叉

**路径 A：验证 VS 原生双刚体约束 API**（优先做可运行 spike）：
- 确认仓库锁定的 VS 版本、joint API、动态移动局部锚点、位置+旋转约束、线程及创建/销毁时序。
- 同时读两船**物理步当前状态**而不是拿旧主线程世界点假设静止。
- 明确关节锚点在各自船的本地坐标；如果机械爪相对抓取者船持续移动，必须支持物理步内更新锚点或采用适合运动学目标的约束，不可将固定局部关节错认为能跟随任意机械臂姿态。
- 有界力/冲量、断裂阈值、抓取释放清理，抓取者/目标等大反向作用，兼容多触手。
- 如果原生约束不能安全更新移动锚点，再走 B；不要先假设原生 API 天然支持移动机械爪。

**路径 B：自研有界双体 servo constraint**（仅当 A 不满足动态抓取需求）：
- 在正确物理线程/步中同步获取抓取者与目标船的当前 transform、线/角速度、质量与转动惯量。
- 两端锚点速度按 `v_point = v_com + omega × r` 计算；控制误差与相对速度分别作用于同一约束。
- 使用有效质量（含旋转惯量）与稳定化/有限冲量的约束求解；**为两个刚体施加等大反向作用**。
- 软抓取=有限柔性位置约束；刚性抓取=双向位置约束；锁定姿态=再约束相对旋转。多锚点同时有效时需明确过约束和稳定化策略。
- 不能通过直接无限加大 `LimbTentacleAnchor.OMEGA`、质量比例力上限或直接瞬移船体来“消除延迟”；这样有引入数值爆炸/瞬移/穿模的风险。
- 主线程仅发布任务意图、关节状态与必要的只读快照；物理步内求解目标，严格约束线程交互与生命期清理。

### LIMB-PHYS 验收基准

- 轻/中/重目标船；静止/匀速/加速/急停/反向/旋转移动；1、4、8 触手。
- 对比旧 HANG 和新约束：抓取点相对距离 P50/P95/P99、最大滞后（格和物理步）、相对线/角速度误差、受力峰值、震荡、穿透、释放恢复时间。
- 记录服务器 TPS、VS Physics FPS/每物理步时长、主线程→物理线程快照年龄、网络负载、GC；既要看数值，也要有固定机位视频。
- 单人与两客户端不同 ping、低 TPS/负载与不同物理帧配置；不能将容器替身破坏服务通过视为物理稳定。
- 验收条件：抓取误差和可见滞后显著优于旧版本，且无严重稳定性、守恒、回归问题。具体数值阈值由基准测量后按服务器目标预算制定，不凭空承诺“零延迟”。

## 5. 建议实施顺序与合并门槛

1. **先 P0 回归封锁**：爬行死锁、clearance 硬停和最终呈现的角速度/加速度突变；修复前维持显式可回退选项，暂停稳定合入。
2. **保留并量化 IK2 收益**：近目标姿态、抓取可达性、伺服性能、真实 GPU/多人服务器 benchmark；不要用旧数据代表最新版本。
3. **单独开 LIMB-PHYS spike/PR**：先测延迟归因与 VS 原生 joint 能力，再实施双体动态抓取；不与 IK2 大改同 PR 混在一起。
4. **完成多触手动态场景回归**：尤其移动船、物理低帧、抓放释放、悬吊/撑地和抓取者/目标船质量差。
5. **功能开关 + 回退**：保持 `tentacleMotion=legacy|ik2`；物理抓取也要有独立实验性开关，避免因为抓取升级牵连腿和其他船舶物理。

## 6. 精确执行任务（可拆 issue / PR）

- [ ] REVIEW-B1：固定爬行场景、逐 tick 事件和状态转移记录、修复死锁、legacy vs P0 vs P1 回归。
- [ ] REVIEW-B2：审查 clearance/pin/resume 全链路、消除最终姿态硬停跳变。
- [ ] REVIEW-B3：从采样点避让升级为分段碰撞与扫掠检查；多触手扩展 benchmark。
- [ ] PHYS-0：为旧 HANG 抓船添加快照年龄、锚点速度、相对误差和力的性能遥测。
- [ ] PHYS-1：确认 VS 版本和原生约束 API；做可动态移动锚点的双船抓取 spike。
- [ ] PHYS-2：若 API 不适用，设计双向有效质量/冲量约束和安全线程桥接。
- [ ] PHYS-3：低 TPS、多人、高质量目标、多触手、抓放/重摔的回归测试。
- [ ] GATE：在真实可复现数据上评估是否能合并稳定分支。

## 7. 重点参考代码

- `src/main/java/com/yourname/radaraddon/limb/LimbTentacleIK2.java`
- `src/main/java/com/yourname/radaraddon/limb/LimbIkPosture.java`
- `src/main/java/com/yourname/radaraddon/limb/LimbJointProfile.java`
- `src/main/java/com/yourname/radaraddon/limb/LimbTentacleSpace.java`
- `src/main/java/com/yourname/radaraddon/limb/LimbTentacleStuck.java`
- `src/main/java/com/yourname/radaraddon/limb/LimbTentacleClearance.java`
- `src/main/java/com/yourname/radaraddon/limb/LimbTentacle.java`
- `src/main/java/com/yourname/radaraddon/limb/LimbTentacleOps.java`
- `src/main/java/com/yourname/radaraddon/limb/LimbTentacleAnchor.java`
- `src/main/java/com/yourname/radaraddon/vs2/VsFootInducer.java`
- `docs/ai/tasks/2026-11-23-limb-ik2-p0.md`

本评审仅提出建议，不代表已经修复、部署或验收上述问题。
