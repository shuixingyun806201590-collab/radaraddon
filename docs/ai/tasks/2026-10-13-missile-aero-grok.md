# Grok：导弹能量与 AGM 过靶回追修复

> 总交接：[AGM完整任务](2026-10-13-agm-complete-grok.md)。

- 状态：changes requested；owner：Grok / missile-aero-20261013；reviewer：GPT（本聊天）。Grok 不填写通过。
- 基线：开工 `dc8adca67eeff4467c8eaf22b3519a072f8062a9`。本机工作区无 `D:\5`。
- 用户目标：AGM/对地对海弹首次扑空高速空中目标后，几乎不能极限回转命中；空空/地空只在剩余能量与几何允许时少量成功。
- 范围：旧气动、弹种差异、过靶与回归。不迁移全弹种，不改伤害/引信/配方/外部弹。

## 可直接发送给 Grok 的提示词

先读 AGENTS.md、最新交接、本卡及旧气动审查，核对实际目录/HEAD。按A→D实施，先修物理，再调参和过靶状态；禁止只加阻力或随机降命中率。交付源码、测试、证据索引并标review，交GPT独立验收，不自行填写GPT通过。构建/部署遵守AGENTS_DEV_ENV.md与现场条件。

## 必读与修改定位

源码前缀 `src/main/java/com/yourname/radaraddon/`；行号仅定位。
1. `flight/FlightKernelWork.java`：integrateAero（428–572）、availableG（575）、turnDegCap（616）；旧 integrate 与新 step 共存。
2. `flight/FlightPublisher.java`：capture / steer / applyPending / apply，查样本单位、同 tick 应用与实体重力。
3. `MissileFlightProfiles.java`、`MissileFlightProfile.java`：resolve、参数构造与 structG；AGM/攻顶、ARM、对地垂发、巡航分别核对。
4. `MissileDynamics.java`、`MissileSteering.java`、`munition/MissileBurnout.java`：关闭 flightCore 的回退、发动机、最低速、滑行限速。
5. `MissileGuidanceSystem.java`：690–786 的 AAM 寻的分支，guideMissile（1197）、applyAngularSteer（1411）；`guidance/BreadPnSteer.java` 是另一舵令入口。
6. `guidance/SeekerGLimit.java`、`guidance/AgmSeaSkim.java`；按调用链补读 SeekerBrain、AamKind、AGM trail。旧证据：[气动审查](2026-10-12-missile-aero-review.md)。

## A. 先修共同物理错误，后调平衡

- 事实：旧 integrateAero:528 用 availableG /20 直接累加格/tick 速度；结构加速度定义是格/s²，应转换为每 tick 速度增量 /400，再除子步数。检查重复转换；局部单位差不等于实际转向强20倍。
- 535–538 直接叠加垂直速度导致数值增能。纯转向改为有界速度方向旋转，保持模长；限角由实际横向加速度、当前速度、子步时长计算。推力、气阻、重力分别积分；有推力/下降可增速，不能一律禁增速。处理零速与反向方向，不得NaN或瞬间翻转。
- 483–485 的0.5°阈值从1切4子步造成不连续。固定4子步；其他方案须证实收敛/连续性。
- 清点实体 super.tick、trail、MGS、hold、applyPending、Burnout 所有写速/重力/阻力入口。证明每实体每tick只推进一次；过期异步结果不可覆盖较新同步结果。不要未经运行取证全局关闭 AbstractArrow 重力/阻力。
- 查明545的固定重力与 sample.gravity/原版重力分工，统一唯一所有者；保留无舵令、失锁、熄火后的物理推进。能量测试计入重力势能。
- 原型 step 已有速度平方与诱导阻力，AGM尚未迁移；不得把改 step 当作修好旧 AGM，也不得破坏现有 kind0–5。

## B. 阻力与弹种差异

- 旧poweredDrag/coastDrag为固定保留率；改为随空速连续变化的基础/机动阻力，统一单位与参考速度。参数层存系数，Work存公式；保留率不能直接当Cd。子步损失不能随步数任意改变。
- 移除持续飞行中的最低速补能；离架初速/一次性载机惯性保留在明确边界。发动机只能按推力和燃烧阶段补能，熄火禁止补能；最高速钳位不得掩盖积分错误。
- availableG/turnDegCap 的10%舵效、12加速度、0.12°等保底须分辨数值保护与实际控制，低动压时控制连续趋弱，不能越慢越能原地掉头。回退路径保持相同语义，不能关 flightCore 就恢复问题。
- 当前 AGM 参数为结构160/200、turnLoss .018；中距空空170/215、.050，定位差异不足。先修A，记录前后参数：最大横向加速度、舵面响应/迎角、诱导损失、低速舵效、推力/燃时。
- AGM/巡航降低持续机动，提高急转代价，保留舰船拦截/贴海/攻顶；空空/地空保留优势。不得按“雷达锁定”一刀切，也不得只凭目标高度判定飞机。不照搬现实武器数值，用固定游戏场景标定。

## C. AGM 过靶状态与恢复边界

- 事实：旧内核460的 overshoot 仅 sample.aam；MGS710的寻的评估也限AAM。不能简单把所有非AAM标为AAM，或把内核 desiredDir 当真实目标视线。
- 在可取得真实世界目标位置/速度的制导层，给对地/对海弹实现明确状态：离架/爬升/中段 → 末段承诺 → 已错过/不可再追。状态类型顶层，按现有存档约定恢复，不改旧key语义。
- 末段进入须基于真实目标距离、有效锁定与飞行阶段。过靶结合最近接近记录、连续远离、目标后向角、剩余转弯半径/能量及短迟滞，避免单tick误判。集中说明阈值；排除初始离架偏角、垂发爬升、AGM2攻顶、AGM1贴海整形。
- 已错过后不再对同一目标输出回头舵令；同步清理合同/跟踪/异步指令，防trail/注册/读档接回。继续正常惯性飞行、推力/阻力/重力与原有碰撞/寿命，不能瞬删或扩大近炸“解决”。
- 同 tick 多调用不累计多次过靶计时。空空/地空按自身视场、能量、过载与记忆限制，允许有条件二次拦截；不要新增每发随机成功概率或所有弹一过90°立即报废。

## D. 回归与游戏验收

预先固定seed/初态/目标轨迹/版本，对比基线，不挑样本。
- 扩展 `tools/ai/probe_flight_kernel.py`：直接编译生产公式，失败非零退出，不复制测试算法；核对参数与当前依赖。
- 无推力/无耗散/排除重力的纯转向不增能；有阻力时能量减少；横向加速度单位上限正确。0.49°/0.51°、正反向、零/低/高速、动力/熄火、高度、AI/玩家均覆盖。说明容差；推力/重力另测。
- 真实入口/世界替身验证：每tick一次推进、pending过期、hold、flightCore开/关；AGM过靶状态、同tick幂等、存档恢复、不重获旧目标；离架/贴海/攻顶不误判。
- 改 Work 必跑现有 kernel 与 g2/g3/g4 相关回归；涉及 Runtime/同步才扩大相应范围。执行 workspace.py check；按环境说明 compileJava、reobfJar --offline 且sealCores成功，核验封存产物。源码/封存jar分别验证。
- 固定原bug场景：高速空中目标首次规避后继续飞离；记录弹速、转弯率/半径、目标方位、最近距离、阶段/动力、错过及二次命中。区分物理回转命中与近炸。
- 首轮建议门槛（尚未实测）：至少12条预先固定的扑空后轨迹，AGM二次命中0/12；AAM/SAM在同类规避矩阵最多2/12，另设能量足、几何可达的正例证明未全部禁用。12例不代表真实服概率；不可达样本无效。
- 正常攻击对照：静止/匀速/转弯舰船，AGM1贴海、AGM2攻顶、近远发射、舰上/机上发射。正常可达用例仍须命中，不能全面削废。
- 客户端/专服分别记录，未运行写未验，无采样不报性能提升。

## Grok 交付 / GPT 静态审查

- 原实现 `fbddbbb`、返修 `7dcc2be` 的历史问题，经 `228f83e` 继续修复。GPT第三轮对 S1 流体调色板 API、S2 高度加1静态审查通过。
- GPT已按用户指令补齐S3探针剩余T1/T2：生产角度契约、拒绝锁存、全程回转统计及二次接触总数门槛。见[当前返修卡](2026-10-13-missile-aero-gpt-review.md)。
- 本轮只静态检查，未执行新探针、构建或游戏；旧输出不能作为新探针通过证据。没有新jar或部署。AGM总卡A11仍未迁移。
- [原交付历史](../evidence/2026-10-13-aero-review/grok-delivery-607773a.txt)；[旧探针报告](../evidence/2026-10-13-aero-review/a01-a12.md)。
