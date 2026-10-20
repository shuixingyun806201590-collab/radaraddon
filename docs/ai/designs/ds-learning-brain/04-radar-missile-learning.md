# 雷达与导弹：具体学习接口、训练闭环和验收

入口：[学习脑任务卡](../../tasks/archive/2026-10-13-ds-learning-brain-grok.md)。本页是该卡的必做补充，细化此前只定义到感知/武器适配层的部分。源码核对基线 `701b9a99d351756a7319eedb3c3b8c6b7ee7c8e3`，结论是静态代码事实，未做游戏验证。前缀 `P=src/main/java/com/yourname/radaraddon/`。

## 1. 学什么，以及现有接口为何不够

目标是让 AI 学会操作游戏实际雷达与武器：选择可用搜索方式、分配跟踪资源、选择目标/武器/发射时机、履行发射后的支持义务、根据观测反馈再决策。每一步都必须改变生产系统并获得实际回执。

目前不能直接把旧字段接上神经网络就认为完成：

| 已核对源码 | 当前行为 | 对学习的影响 |
|---|---|---|
| `ai/BvrRadarGate.of` | 依据 X 波段回波圈等计算距离/质量/发射间隔，不执行实体雷达的扫描模式操作 | 属于抽象 AI 传感器，不能称为已学会实体雷达 TWS/SCR |
| `block/entity/AirborneRadarBlockEntity` 的 `getMaxCandidates/applyLock/setMode` | TWS 可有3候选，`applyLock` 会解锁其他目标，当前有效锁定1个 | 候选数不等于同时照射/制导通道数 |
| 同类 `lock/updateTracking` | 存在有天线即按 ID 点名锁定；已有锁从船缓存等更新位置，未把持续射频可见作为完整锁定条件 | 必须区分合法新鲜航迹、点名锁状态与火控支持，不能将锁列表当传感真值 |
| `SearchRadarBlockEntity/TrackingRadarBlockEntity.setRadarBand` | setter 无实际作用，频段受实体馈源决定 | 切频段不能伪装成现成学习动作 |
| `radar/SensorScanOps`、`sensor/SensorDisplayField` | 显示结果会做约4秒保持/合并，并使用墙钟时间 | 画面上还显示的点不一定是本 tick 新观测 |
| `radar/SensorTickGate`、`SensorIdlePower` | 扫描关注/闲置判定依赖玩家、GUI/显示关注者；没有独立 AI 使用租约 | 无人 AI 场景可能不持续扫描或因闲置关机，需真实 AI 激活路径 |
| `DataLinkRegistry` | 共享目标/雷达 ID，跨船有 IFF 条件与有效期；不是完整坐标、速度、质量航迹包 | 收到目标 ID 不等于收到实时位置，也不等于获得导弹接力权 |
| `deadlystrike/DsFireGate.lockHeld` | 同目标停留计时 | 不是射频锁定证明 |
| `deadlystrike/DsAgmLock.tick` | 信号两项均零时有 `q=1` 兼容逻辑；锁住后主要以锥角维持 | V2 不能把无观测变成满质量锁定；旧计时与真实传感锁要拆开 |
| `ai/FighterAirPilot.refreshGraph` | AGM 超出部分距离条件时不调用锁更新 | V2 必须每 tick 处理资格/过期，不能冻结旧 held 状态 |
| `guidance/GuidanceContract` 与 `guidance/aam/AamProfile` | 有多个制导/照射描述来源；合同 `requiresIllumination` 的设置还包含 ARM/激光语义 | 不能按一个 bool 的名字决定“己方雷达必须照射” |
| `MissileGuidanceSystem`、`guidance/aam/AamSeekerLogic` | 有从真实船缓存刷新目标、宽泛照射查询、AI 特例等兼容路径 | 仅屏蔽 actor 真值不够，需审计动作执行及弹体消费路径，防止学习利用隐藏旁路 |

这些事实不意味着全面重写玩家雷达或导弹。V1 保留原行为；新增版本化 V2 AI 感知/武器合同，明确每条生产路径采用的规则。涉及旧弹药模块的接缝与正在实施的 [AGM 总任务](../../tasks/archive/2026-10-13-agm-complete-grok.md) 协调，不能顺带改气动、伤害或旧玩家模式。

## 2. 每台设备提供能力描述，不按载具名称猜

新增建议顶层类型：`DsRadarCapability`、`DsRadarObservation`、`DsRadarCommand/Receipt`、`DsMissileCapability`、`DsGuidanceObligation`、`DsLaunchRequest/Receipt`。放在 `deadlystrike/v2/learning/` 的对应子目录，实际类名可调整但语义不可省略。

`DsRadarCapability` 至少声明：providerId/世代/设备局部锚点、实际设备类型、可用模式、能否供电/开关、可调搜索范围/方向、有效候选上限、有效锁/支持容量、刷新周期、功耗接口是否真实存在、是否具备 RWR/被动情报和数据链。缺功能明确 unsupported，不能无效果 setter 返回成功。

分开三个 provider 家族：

- **实体雷达**：调用既有 BE/内核入口，读取实际帧和运行状态；模式/容量来自该设备。
- **显式虚拟 AI 传感器**：保留游戏允许的抽象探测能力，但定义范围、更新、误差/缺失、支持能力与来源；没有模拟模式效果就不提供模式切换动作。
- **共享航迹接收器**：只能看到已经送达、仍有效的情报；不能自动提供本地锁/照射。

无人机/无玩家扫描通过 `DsSensorUseLease` 激活：键含 worldSession/dimension/unitGeneration/providerId，只有当前控制者申请，定期续期，卸载/拆除/换主/停用释放。只允许已加载设备与已有块，不用伪造玩家或无限区块票保持雷达。接入 `SensorTickGate` 和 `SensorIdlePower` 的使用判定后同时遵守真实供电/天线/冷却条件与扫描预算，不是强制所有雷达每 tick 全扫。

## 3. 网络具体看什么、能操作什么

### 观察

每雷达提供当前模式/供电/设备就绪、请求状态、实际扫描方向/范围、候选与已占资源、最新实际采样 gameTick。每航迹提供估计位置/速度、可用质量量、来源、年龄、误差/缺失标记。`quality` 是游戏中的量，不直接当成经过校准的命中概率或置信度。

新增纯数据出口 `DsSensorFrameSnapshot`，在生产扫描完成时复制原始结果并附 gameTick+frameSequence+providerGeneration。显示保持/幽灵目标/显示专用诊断与可供传感训练的回波分别带类型；实际干扰产生的假回波可以是合法观察，不允许训练代码按隐藏“真假”标签先过滤，只有 critic 可见标签用于诊断。

**原始帧也不等于已探测集合。** `RadarSpan` 包含 pd/pdPass/clutterMasked 等，`RadarTrackBank.update` 可加入全部 raw spans；必须经明确的测量资格/有界积分再向 actor提供可识别航迹/token。积分如需保留使用 gameTick 与有限状态，不能直接复制4秒显示余辉。传感器若有弱回波信息输出则可以提供不带真目标ID/真分类的观测，不能借弱回波提前获得未探测船的完整位置/身份。

锁状态明确分开：候选 CANDIDATE、捕获中 ACQUIRING、资格满足 TRACK_VALID、暂失 COASTING、过期 LOST；每个状态由实际 provider 数据推进。旧 `DsFireGate.lockHeld` 只能表示选择停留，不能造出 TRACK_VALID。支持资源还需独立的发射后义务状态，锁住不代表所有武器都能用。

原生 `registered/settling/quality/supportUsable` 需分别观察：机载 SETTLE_DURATION=100 在每5tick更新时递减，而舰载类似计数逐tick递减，两者都可能先登记锁再稳定；`ShipEchoProjector.progress` 是投影烘焙。不能统一写“100tick后雷达锁定”或直接把烘焙百分比变成火控资格；V2资格门槛明确版本化，并与实际武器支持消费者一致。

观察还包含“已确认发射、尚未收到可观察结束通知”的在途估计、已确认的支持义务、支持剩余有效期、可见故障原因。**弹体内部真实距离、导引头锁定/主动接管状态、精确在途数量、命中结果，只有已有遥测/可观察事件时才进入 actor**；没有遥测时是 UNKNOWN/预测，不得因为服务器能查就直接给 AI。训练 critic 与事后奖励可访问授权真值，数据通道隔离。

精确逻辑弹计数可供内部权威调度器使用，但不能因隐藏弹丸结束就让actor计数/可见lease/mask立刻变化，间接告知未知结果。策略可见租约根据已声明的遥测、可观察回执或期限结束；内部资源释放消息不附未经允许的结束原因。若新增明确的游戏遥测功能，必须声明它的覆盖/时延/失联规则并同样进入训练，而非暗中把全局事件变成遥测。

### 动作

只对支持设备开放：保持当前设置、请求开关、请求模式、调整允许搜索中心/范围、自动扫描开关、选择/取消候选、请求锁定/释放锁定、请求允许的共享航迹。机载已见 `TWS/SCR/STT/HMS`，但 HMS 现有 `lockHms` 要求真实玩家视线；AI 没有对应视线传感/机头瞄准适配时屏蔽，禁止创建 FakePlayer 冒充能力。

搜索雷达的 SCAN/TWS 与机载 TWS/SCR/STT 不是同一个枚举；跟踪雷达 STT/TWS 的队列容量和有效锁数也不同。代码以 provider 适配映射，不用统一字符串直接写入所有设备。现有无效 `setRadarBand` 不进入 action mask；以后实现有效调频应作为独立游戏功能另验收。

这些动作的训练价值取决于实际后果：搜索方式是否改变观测、转向是否改变覆盖、选错目标是否占用真实资源、停机是否中断当前支持。若切模式在某 provider 上没有差异，就收缩动作空间，不通过伪造奖励使模型看起来在学习。

### 控制权与回执

政策提出命令→V2 仲裁占用设备→服务器 setter/service 请求→实际帧/设备状态确认，区分 ACCEPTED/PENDING/APPLIED/REJECTED/EXPIRED。`setMode` 被调用不等于新模式已产生一次扫描，`lock` 被调用不等于获得发射资格。参数记录请求值与实际 clamp 后的值。

一台雷达的控制者唯一。锁定/照射/发射支持占用有时限资源，容量按实际设备而非 UI 候选列表计算。开关/扫角/换目标与已承诺的支持可能冲突，仲裁给明确结果；紧急自保可按合同放弃支持并承担结果，不允许为了等待模型而冻结保护控制。

多个控制台可能共用一面天线，资源键要解析到真实 aperture/馈源，不得每个控制台独占一份虚构资源。`RadarAntennaBlockEntity` 有命令优先级与盯视保留，void command可能被拒；V2既管理自身租约，也尊重玩家/其他控制者的已有占用，回执必须确认实际天线响应。

## 4. 导弹以“实体类型 × 发射途径 × 实际模式”建模

`DsMissileCapability` 不只有近距/远距标签；记录 registryId、provider、实际弹种解析、可用导引模式/目标类别、发射条件、支持义务、冷却/数量、发射结果接口、在途逻辑身份、失败/终止语义和版本 hash。

| 类别 | 可确认的代码差异 | 应学习与必须验证的内容 |
|---|---|---|
| `IR_FOX2` | `AamKind/AamProfile/AamSeekerLogic` 有红外型与热源/诱饵处理；AI 发射存在专用路径 | 用合法捕获/发射条件选择时机；发射后不强加雷达照射义务；AI 的 LOST 特例不得绕过 V2 合同 |
| `SARH_FOX1` | `AamProfile.requiresIllumination` 是实际 SARH 分支依据；某中距实体/NBT旧映射回 SARH | 学会分配并维持被合同认可的照射，必要时放弃支持；不可按名称当“主动弹发完就走” |
| `ARH_FOX3_FAR` | 存在中段/末段和数据链退化处理，但部分路径仍取真值 | 支持/停止更新动作应依实际合同改变信息；没有遥测不能直接知道内部接管时刻 |
| `ARH_FOX3_MED` | 枚举/档案存在不等于有独立可发射实体；`fromEntity` 有重映射 | 先验证实际可达组合；不可只看 enum 增加一个虚假可选武器 |
| `AA_IR_RADAR`、`VLS_SAM` | 有独立类型/档案与实体识别优先级 | 按各自真实分支适配，不把所有防空弹当同一个 FAR动作 |
| AGM/坐标/激光/ARM | 合同、发射器、旧 trail 及 MGS 多入口并存；AI 直升机名为激光的发射路径可实际写 GPS 字段 | 逐途径登记真实坐标/目标/指定器/辐射源依赖；不从显示名推定支持义务 |
| 模块化药心 | `OrdinanceGuidance` 有导引块，但 `SeekerBrain.evalOrdinance` 对 SAM/HIGH/LOW/ALBM/AUTO 等 profile 跳过通用 seeker；部分新Runtime adapter为NONE | 按装配+飞行profile+真实runtime owner解析，不因装了SARH块就承诺持续照射能力 |

`DsWeaponSlot.rackKind` 可帮助找到载荷，不能代替真实 `AamKind.fromEntity`/弹药 provider 描述。`FighterAirPilot.launch` 与 `DsFireGate.tryAirRack` 还存在虚拟弹/跨类 fallback；V2 的显式武器选择必须返回实际发射类型。请求 SARH 而路径改发 ARH 时应拒绝或执行用户配置中显式允许的替代并报告，不能训练记录仍写成原武器。

发射前资格分两层：

1. 硬条件：实际弹药/冷却、provider合法、目标权限/可供该武器使用的航迹、必要锁定/指定器、有效发射几何等已实现规则。主线程提交时再查，网络输出不能放宽。
2. 战术选择：在硬条件内是否值得发射、是否等待更好的局面、换武器、保留资源或撤回。由策略根据真实结果学习；软判断不能被固定阈值完全替代。

若增加“预估发射成功率/收益”辅助头，训练标签来自实际结果，输入只含发射时合法观测与武器配置；它是需校准的预测，不是发动机真值或强制开火条件。先用纯策略完成闭环，辅助头非第一版必需。

## 5. 发射后支持必须是可执行合同

建议 `DsGuidanceObligation` 支持不同种类：`FRIENDLY_RADAR_ILLUMINATION`、`PERMITTED_TRACK_UPDATE`、`LASER_DESIGNATION`、`TARGET_EMITTER_OBSERVATION`、`NONE`。种类必须由真实弹体消费路径确定；既有 `GuidanceContract.requiresIllumination` 的 bool 不能直接一一映射，特别不能把反辐射弹理解成己方必须照它。

每条义务绑定：逻辑 shotId/munitionId、unitGeneration、targetTrackRef/世代、具体 sensor/provider、所属阵营与权限、合同版本、起止条件、允许中断/失锁规则、反馈可见性。采用 V2 resource lease，不能放在策略 GRU 里靠模型记住。

```text
LAUNCH_REQUEST → VERIFIED → 实际成功生成/库存提交 → IN_FLIGHT
                                   ↓
                  SUPPORT_REQUIRED / AUTONOMOUS / UNKNOWN
                                   ↓
            真实结束 / 丢失联系 / 超期（结果与可见性分开）
```

图中“自主/支持”是适配器按合同处理的系统状态；只有确有遥测才显示给 actor。不能把距离阈值推测成无误 ACK，也不能把实体虚拟化/卸载当弹丸消失。

SARH 当前 `isStillIlluminated` 可按目标全局照射脉冲/任意登记照射者判断。V2 AI 合同要增加来源限定；来自敌方或无权限来源的同目标照射不能自动替本弹续租。接力支持不是发一条消息即可生效：提供方能力/目标/阵营/容量验证→发起交接→新支持实际确认→原支持释放；任何一步失败按原支持/失锁策略退化。未实现精确来源消费的弹种不开放“协同接力制导”动作。

共享发现、协同分配目标、持续数据更新、照射接力是四种不同能力。可以先实现前两种，后两种标 BLOCKED/unsupported；这仍可实现联合任务，但不能写已完成跨平台制导。

协调齐射不能复用全局累计数当计划：现有 `AamSalvoCoordinator.assign` 按维度+目标累加，`onMissileDone` 为空，`MissileGuidanceSystem.register` 还存在通过 `WeaponAssignment.assign` 再次分配的路径。V2使用有界 volleyId+shotId，重复注册幂等、每弹只分配一次序号、明确释放。`AiMissileShip` 发射失败仍推进旧 salvoLeft 的行为不能继承为成功进度；失败重试有上限，损失/消耗以真实回执为准。

## 6. 必须关闭的隐藏真值与旧旁路

V2 采用显式 `DsGuidanceSourcePolicy`（建议名），与已有 `GuidanceContract` 有版本化桥接。不要把一套 bool 塞回旧 NBT 意义不明。未携带 V2 合同的 V1/玩家弹保持旧模式；严格模式在新 AI 蓝图中明示。未知未来合同不可静默降回旧全知分支。

V2AI_OBSERVED 模式中：

- actor 的观察/掩码/拒绝原因都只依赖合法信息。不可用“全局隐藏干扰器存在”改变 mask 泄露位置；执行器依权威世界规则可拒绝，返回设备实际能知道的泛化原因。
- lock 命令必须携带来自允许本地/共享传感的 track token，并在提交时核验来源、年龄和目标世代；不能任意猜 shipId 上锁。
- 机载旧锁列表不得用“每5tick又读到真实船位置”将 lastObservedTick刷新。V2 provider 从合法帧更新新观测，允许明确的短期估计与过期；玩家 UI 的原生显示语义不在本任务顺带修改。
- 还要封住执行侧隐蔽转向：`AirborneRadarBlockEntity.driveAntenna/driveAesa/tickScanCue` 会通过 `getTargetWorldPos` 指向真实船坐标。V2自动盯视/扫描cue必须解析自己的合法航迹估计，过期后不得偷偷朝隐藏真位置转动，再用新raw帧“证明”合法发现。该resolver只对V2控制租约生效；暂不能接入的设备标LEGACY_ABSTRACT，不能通过严格观察门槛。
- 查询构造也要一致：`radar/ScanContext.forAirborneAesa/forAirborneMechanical` 的STT分支用目标真坐标重定波束。V2 query必须按实际硬件状态及合法估计cue构建，不在ScanContext中绕过机械朝向或观测限制；旧玩家路径保留。新扫描确实发现目标后当然可以更新观察，禁止的是扫描之前偷用真值选择波束。
- MGS/TrackFile 的数据链接收只从合同允许的采样源刷新；失去数据时用最后样本的预测和不确定性，不继续借 `VsShipCache` 更新真实目标速度。服务器真值仍可用于最终物理碰撞与许可检查，不自动成为制导观察。
- `TrackFile` 原表按维度+目标船合并，不能在同一个全局条目里标一下来源就隔离观测。V2另用 observer/team/provider/trackGeneration 作用域的航迹存储/解析器；`WeaponAssignment.assign`、`SeekerBrain.pushTrack`、`ShipAimSelector` 等目标补全消费者也必须审计，防止一个有真值的旧源覆盖V2目标。
- 导弹自带 seeker 是独立传感器，可以按其真实探测规则获取新信息；“载机失锁”不等于所有导引头都立刻失效，也不等于弹体有无限真值。完整审查 `AamSeekerLogic` 与新虚拟 `MunitionRuntime`，不能只封旧实体路径。
- IR LOST 的 AI 专用续追、旧 NBT 目标回填、GPS/PN fallback 均受新合同终止/失锁状态约束；攻击结束后不能由另一个写入者复活。

这是一组有版本边界的 AI 感知/制导资格修正；不更改弹道方程。需要修改公共消费者时增加明确 source policy 分支和旧路径回归，不能全局收紧玩家雷达、让其他会话功能失效。确实不能兼容的项目先登记原因，不用宣传语言掩盖。

## 7. 网络结构与学习时间尺度

前版 actor 的“技能→目标→参数”扩为可组合决策：**机动/任务选项 + 传感器管理选项 + 武器请求选项**。共享 GRU，各头条件化，合并为同一 V2 提案集合，各资源分别仲裁，防止选“雷达跟踪”就停止驾驶。

一份学习 transition 记录所有本次有效 head、mask、条件 logProb 与干预结果；未到该子系统决策时刻输出 HOLD，并 mask 对应损失。传感慢速选择和持续支持 lease 不要求网络每 tick 重发；低层真实扫描/制导继续按原频率推进。保持/切换规则、最短驻留与上限在训练/游戏一致，不能靠快速开关绕过扫描或冷却。

同次提出锁定和发射不意味着瞬间完成捕获；发射资格只根据已确认状态。等待锁定是可学习的阶段，失败可选择改目标/继续搜索/改变自身位置。训练中的动作 dt 仍按原规格做实际持续时间折扣。

新增 radar/missile 输入头后更新 observation/action/model schema hashes，旧小模型不得按新 tensor 顺序继续运行；工坊完整模型包携带能力目录版本。同种载具可装不同雷达/弹种，网络须看到实际能力而非根据“战斗机”标签背答案。

## 8. 具体怎么训练

按实际生产接口逐级建立课程，先单设备和单弹种，后混合能力；每级都包含成功路径和会失败的对照。不能只在 Python 理想环境里“雷达=是否看见”的 bool 上训练，然后宣称会操作游戏雷达。

| 课程 | 变化条件 | 策略学习点 | 反馈 |
|---|---|---|---|
| R0 设备与信息获取 | 有/无设备、供电、扫描方向/方式、目标进出可见区 | 有效开启/搜索/维持观察；不选无效动作 | 实际帧、命令回执、任务结果；辅助信息收益有界 |
| R1 捕获与资源竞争 | 多候选、1个实际锁、切目标、暂失/恢复 | 把有限跟踪资源用于当前任务，避免无意义来回切换 | 获得/失去实际资格、延迟、机会成本 |
| R2 单弹种使用 | 固定真实弹种，观测年龄/几何/弹药不同 | 等待、选择目标、发射与不发射 | 真实发射、任务收益、弹药/时间成本、有效损伤 |
| R3 支持义务 | 保持/中断支持、失数据、失锁、反馈未知 | 在任务与自保之间决定支持或放弃，承受后果 | 弹体真实行为与结果；不为“照射了几秒”无限加分 |
| R4 武器选择 | 相同局势搭载不同实际能力；近/中/远类别不固定等价 | 选择当前可用且合适的手段 | 分弹种效率、己方损失、任务完成 |
| R5 多平台情报协同 | 通信延迟/过期、不同设备/弹药、队友消失 | 共享合法信息、分配任务、减少重复消耗 | 团队任务收益与真实资源消耗 |
| R6 支持接力 | 仅对已实现精确合同的组合，支持方失败/切换 | 使用有效的跨平台支持协议 | 合同及真实消费 ACK、失锁与结果 |

模仿样本先覆盖合法操作序列；PPO 学选择与时机，GRU 学短期信号变化；MAPPO 学共同任务下的不同职责。R0–R3 未贯通不能进入大规模合作训练。第二个生产闭环必须是“真实雷达/显式传感 provider→一种实际导弹→实际结果”，不能永远只交机炮 smoke。

训练回报优先任务、有效贡献、队伍损失与实际弹药成本。短期可用信息获取/有效锁获得辅助引导，但有界、按首次事件/势能差计算；同一锁反复开关不能刷分。只有游戏实际建模电量消耗/暴露事件，才使用这些真实代价；没有建模的代价若用于课程必须明示为训练塑形，并在最终评价剥离，不能宣称来自游戏结果。

不能仅按命中率选优：只等绝对安全的一枪可能丢任务，无限保持锁可能放弃自保。与固定基线比较任务完成、每次实际发射的有效贡献、用时、己方损失、支持资源占用及无效搜索/切锁。导弹未结束/结果不可知的样本标 censored/UNKNOWN，不按 miss 或 hit 任意填充。

训练记录携带雷达内核/参数、天线/馈源、传感模式、provider类型、弹种/模式、制导source policy、飞行物理版本。AGM/气动其他任务改变这些后必须重新评估，模型不能继续宣称兼容旧训练结果。

## 9. Grok 的具体修改顺序

1. **B0 补实际能力表**：逐个蓝图登记实体雷达/虚拟传感器、实际武器 provider、可达导引分支、控制拥有者及反馈可见性。以发射生成实际类型为终点，不止看 `rackKind` 或模板名。
2. **B1 补雷达生产接线**：`SensorTickGate/SensorIdlePower` 增 AI 使用租约；`SensorScanOps` 输出原始 gameTick帧，经探测资格生成可用观察；`AirborneRadarBlockEntity`、`SearchRadarBlockEntity`、`TrackingRadarBlockEntity` 包装只对支持操作生效的 server adapter，并绑定实际共享天线资源。`driveAntenna/driveAesa/tickScanCue` 与 `ScanContext.forAirborneAesa/forAirborneMechanical` 对V2改用合法航迹resolver和真实硬件状态，不以真值自动补指向/查询波束。保留已有 `RadarKernelWork`/封存边界，不复制公式。
3. **B1 补语义与资格**：新 track token/年龄/锁资源；`DsAgmLock`、`DsFireGate.lockHeld` 仅用于旧路径或明确兼容策略，V2不用它们冒充硬件锁。AI实体BE接口不得由网络请求直接指定任意船目标。
4. **B1–B2 补导弹合同**：`GuidanceContract/GuidanceContractSpec` 或独立V2封套桥、`MissileGuidanceSystem`、`AamSeekerLogic`、`TrackFile/WeaponAssignment/SeekerBrain` 加显式来源消费/支持回执；新 `MunitionRuntime/MunitionSavedData` 与 `CloseMissileCommand.observe` 重建接缝亦同，保留虚实转换/存档合同。`AamSalvoCoordinator` 以V2作用域幂等分配，不改无关旧射弹时序。
5. **B2 补发射与反馈**：`FighterAirPilot.launch`、`DsFireGate.fireSlot/tryAirRack/spawnAgm`、`AiHeliAgm`、`OrdinanceLaunch`/实际挂架入口返回确切类型与逻辑 shotId。核 `addFreshEntity` 实际返回，失败不成功、不记射弹；不要把外部 CBC/TAOV实体做专有导引。
6. **B2–B3 补训练**：扩实际观察/动作schema、子头mask/logProb、上述课程与同一生产逻辑的环境边界。至少完成 R0–R3 可运行代码和跨语言导出检查；未游戏训练仍标未验。
7. **B4 补协同**：新结构化 `DsTrackMessage` 携合法采样与来源/时间/权限，桥接既有 `DataLinkRegistry`；无坐标的旧ID消息只作cue。新增支持交接按具体能力启用，不重解释所有旧消息。新增字段使用已有独立V2通道并相应升协议。
8. **B5–B7 补工坊与证据**：雷达/武器/模型依赖随完整蓝图锁版本，显示真实可操作能力、支持义务、反馈未知及降级原因。按下表回填，旧路径回归与其他弹药任务在最新HEAD一起核验。

## 10. 专项代码验收 RW01–RW24

在原 C01–C40 之外追加，合计64项。测试调用生产入口和真实纯逻辑，fake只替换世界/硬件/IO等边界；源码搜索不是完整接线验证。实际游戏战斗收益仍暂不验收。

| 编号 | 必须证明 |
|---|---|
| RW01 | 四类型蓝图按实际设备/实际弹体/实际模式映射；物理雷达、虚拟传感和共享cue不混称 |
| RW02 | AI lease使无人但已加载设备可扫描且不会误判闲置关机；供电/天线/预算仍有效；销毁/换主/卸载/TTL释放，不伪造玩家 |
| RW03 | raw弱/未通过span不可变完整航迹；frame gameTick/sequence与显示保持分离；墙钟跳变不伪造新观测；实际干扰假回波不由真值预过滤 |
| RW04 | 空setter不成为可用动作；各设备模式/范围/夹角有效映射；AI HMS缺适配时屏蔽 |
| RW05 | TWS候选数与有效锁/照射容量独立；多控制台共享同一天线按实际资源仲裁，玩家占用受尊重；超容量拒绝/排队有期限 |
| RW06 | 命令ACK区分请求/生效/扫描/捕获；注册/settle不同频率/quality/投影烘焙不混淆；同拍锁+射不跳过必要阶段 |
| RW07 | lock必须有合法track token；ID猜测、跨世界/阵营、陈旧/复用目标无法变成合格发射目标 |
| RW08 | V2 无信号不是q=1；越距/失联/缺帧持续处理过期；旧选择计时不作为雷达硬锁 |
| RW09 | 固定合法观察、改变未被测量的隐藏真位置时，actor、自动天线指向及STT查询波束不变；mask/拒绝原因/辅助预测不泄密；玩家旧路径另回归 |
| RW10 | 合法发射/无弹/部分失败真实回执，返回实际弹种与shotId；跨类fallback不伪报原武器；失败不算成功齐射，注册幂等/有界volley序号 |
| RW11 | IR/SARH/ARH/SAM/AGM/激光/ARM/模块化药心按实际可达组合和runtime owner测试；ARH_MED重映射与名字误导有反例 |
| RW12 | 合同支持种类从真实消费确认；ARM和激光不被一个bool错误转换为己方雷达照射 |
| RW13 | SARH支持来源按shot/target/provider/team/generation绑定，敌方或无权限全局照射不续租 |
| RW14 | V2失数据不再用船缓存更新真实target运动；全局TrackFile/旧源不能覆盖V2作用域；seeker合法采样与最后样本预测分别验证 |
| RW15 | IR LOST/旧目标NBT/GPS fallback不复活已终止V2攻击；实体与虚拟Runtime行为一致 |
| RW16 | 在途支持义务资源独立于GRU/模块热换，控制权变更/抢占/模型失败都有明确后果 |
| RW17 | 无遥测不把内部接管/命中/位置真值喂actor；精确在途计数/资源释放/可见mask不间接泄露隐藏结束；UNKNOWN与critic标签隔离 |
| RW18 | 旧数据链ID只能cue；新消息时间/来源/IFF/容量/过期可靠；共享情报不自动授权照射接力 |
| RW19 | 接力握手成功才交接，失败/死亡/断链正确退化；不支持组合动作masked，不能假成功 |
| RW20 | 飞控/传感/武器多头联合logProb与子时钟/保持mask正确，雷达动作不阻止驾驶与保护 |
| RW21 | R0–R3训练桥实际调用同一生产命令/感知/发射边界，真实参数更新与Python/Java新schema对照 |
| RW22 | 锁定/切模式/同目标反复捕获不刷分；未知/未结束弹不伪标命中或失误；无谓等待不赢任务奖励 |
| RW23 | 逻辑shot身份跨虚实转换/重载可归因；模型包含设备/导引source policy/hash；配置变化拒不兼容旧模型 |
| RW24 | 最新HEAD下旧玩家/V1、气动任务、同世界混合来源共存回归；公共公式/封存不破坏，代码与实机结论分开 |

证据要能回答：神经动作到底调用了哪个雷达方法？哪个实际帧证明改变生效？发出的究竟是哪种弹？发射后哪些消息改变了它可用的信息？哪些结果是AI当时可知、哪些只是训练事后知道？任何一项只有命名没有生产调用链，都不能验收为“会用雷达和导弹”。
