# TU-1 履带 / 汽车轮胎调校：抓地、刹车力、悬挂硬度、高度（履带整排下沉 0–50 px）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：进行中（10-31 用户改 A → A′：负重轮整组上下移、不封顶、扳手调）
- 来源：用户 10-31 转玩家反馈「像航空学本体的履带那样可以调抓地阻力 / 红石激活刹车时的制动力 / 没法调悬挂硬度跟高度 / 装 M1 上直接压成低趴了」；用户「履带扳手向下微调 2px 改成 50px」，问清目的「抬高车身，并且只让履带露出来」（方块埋进车体，只露行走机构）。用户选：机械动力数值框、履带 + 汽车轮胎。
- 执行：A = 子 agent（Claude Opus 5.5 / 高，接手 `feat/track-dy50` 那个）；B = 协调会话（Claude Opus 5.5 / 高）；允许替代：无
- 准入：能推送 GitHub；无 CBC jar → 全源码 javac 与基线逐文件比（配方同 [WP-1](2026-10-31-wheel-perf.md) 第 4 段末）；整包构建交 Grok
- 审查：Claude Opus 5.5 / 最高（协调会话审 A；B 由协调写、审时另开只读审查 agent）；碰存档键 / VS 物理
- 基线：`integrate-20261014@96d4da37` ｜ A 分支 `feat/track-drop`（从 `feat/track-dy50@8b0fc626` 拣缓存键修复），B 分支 `feat/wheel-tune`；审后 `--no-ff` 进 `integrate-20261014`
- 部署：本卡不部署；合入整合线后由 Grok 4.6 构建部署
- 相关：[车轮](../../../工作经验/lessons/vs-wheels.md)、[车轮性能](../../../工作经验/lessons/wheel-perf.md)、[车轮损伤](../../../工作经验/lessons/wheel-damage.md)；技术卡已查，无
- 不许碰：已有 Registry ID / NBT 键（只许新增）；主通道 `RadarAddonNetwork` 与履带通道协议号（本卡不加包：设置走机械动力自己的 `ValueSettingsPacket`，同步走方块实体 NBT）；默认设置下全部物理 / 画面逐位不变；端轮 dy 下限保持 −2

## 1 目标与玩家可见结果
- 履带格、汽车轮胎看着数值框（机械动力式，右键按住拖）调 4 项：**抓地**、**刹车力**（红石刹车满信号时的力）、**悬挂硬度**、**高度**。履带改一格 = 整排同改。
- 履带"高度" = 整排行走机构（负重轮、端轮、扭杆 / 平衡肘、液气、履带、侧裙）连同物理接地一起往下沉 0–50 px：车身抬高，方块可以埋进车体，只露履带。
- 汽车轮胎"高度" = 弹簧预载：车身在行程内抬高（最多到静载时轮子几乎伸满）。
- 默认值（抓地 100%、刹车 100%、硬度 ×1.0、高度 0）下一切和现在一样。

## 2 已证事实（`96d4da37`）
- 刚度按静载现算：`WheelVehicleSolver.java:204` `kk = springRate(w, k.sag * s.travel())`，`WheelTuning.java:137` = 静载 / 静下沉 → 任何车重静下沉都 = `sag · travel`；平衡肘另算 `:452`。M1 压到底只可能是质量读错（`VsWheelInducer.massOf` 读不到时退 `massHint` = `VsPhysics.mass`，VS 2.3 恒 100000，见 GV9 `07ba87c1`）或旧版本；本卡用硬度兜底，不改质量读法（第 7 段）。
- 抓地：`:347` `grip = WheelTuning.MU * load`；静摩擦 `:568` `MU * spring[i] * err`。刹车：`:368` `brake = kind.brakeable ? cmd.brake() : 0`，上限 `brake * gripLon`；驻车 `:306` `cmd.brake() >= HOLD_BRAKE`；履带滑刹 `:375` 要 `brake >= 1.0`。
- 履带刹车 = 内侧面红石 0–15（`TrackBlockEntity.java:187`、`TrackHydro.brake`）；液气升高 = 顶面红石 × 档位，`hydroMax` 6 / 8 px（`TrackPose.java:204`），经 `extensionNow()`（`TrackBlockEntity.java:1320`）进 `WheelCommand.extension`（`WheelBlockEntityBase.java:192`），地形探针深度 `kind.travel + extensionNow()`（`:209`、`:215`）。
- 车轮方块实体都继承 `KineticBlockEntity`（`WheelBlockEntityBase.java:46`）= 机械动力 `SmartBlockEntity`，可挂行为；仓库里还没有用过 `ScrollValueBehaviour`。
- 机械动力 0.5.1.j（`libs/create-1.20.1-0.5.1.j.jar`，javap 核过）：`ValueSettingsInputHandler` 遍历全部 `ValueSettingsBehaviour`、要求不潜行；服务端 `ValueSettingsPacket.applySettings` 把 (行, 值) 交给**第一个** `acceptsValueSettings()` 的行为（不带是哪个框）→ 一个方块实体只能放**一个**数值框；`ScrollValueRenderer` 只画 `ScrollValueBehaviour.TYPE`；`ScrollValueBehaviour.write` 固定写键 `ScrollValue`。面板 `ValueSettingsBoard(标题, maxValue, 里程碑间隔, 行列表, formatter)`：多行共用一个 maxValue。
- dy50 子 agent 实测（`feat/track-dy50@8b0fc626`）：只降端轮会让车站在端轮上、履带 Π 形、−14..−24 环带跳变、曲柄拉长穿模 → 用户目的改走整排下沉。该提交里 `TrackSlackEnd` 缓存键槽宽、`TrackLoopCache` 块数缓存 31 进制散列撞键是原有潜在 bug，可单独拣。

## 3 设计（定死）
### A′ 用户 10-31 改：负重轮整组上下移、量程不封顶（取代下面 A 的"整排平移"；A 里没被改到的照旧）
- 前诱导轮（车头端格）、主动轮（车尾端格）**不动**（还是端轮扳手 dy / dz，dy 下限 −2）；其余全部负重轮（含端格的负重轮）连同扭杆 / 平衡肘 / 液气整组上下移 D px；侧裙 / 挡泥板随方块不动。
- D 有符号（正 = 向下）：下移上限只做防出错夹 +512 px（32 格）；上移下限按几何算到"负重轮不高过两端轮底"（再往上就是 Π / 踩高跷），算不清就 0。
- 调法：扳手左键点**中间格底面** = 整排负重轮下移 1 px，潜行 = 上移 1 px，按住连续；动作栏回显；到夹限提示。数值框不放这一项（履带面板只有 抓地 / 刹车力 / 硬度 3 行）。
- 物理：负重轮格 extension += D/16；端格的端轮部分仍在方块高度（相对下移的挂点 +D，只这里绕开 `clampDy`）；环带按各轮实际位置求（端轮高、负重轮低，履带从车体里斜着下来）。
- 验收申请（第 4 段 A 两条的数值口径随之改）：静置门按"负重轮下移 D = 50、200 px 时车身比 0 高 D/16 m ± 1 cm"；坐标一致门按"负重轮及其部件低 D、端轮不动"；另加 D = 0..512 每 1 px 环带连续（不跳变、负重轮不穿出履带），两种履带 × 2 / 3 / 4 / 8 格 × 交替减震。

### A 履带整排下沉（子 agent）
- 存档：每格新 NBT `TrackDropPx`（int 0..50，默认 0，`clampDrop`）；整排同值。`TrackAdjust.setRowDrop(Level, BlockPos, int px)`：整排每格设、`setChanged` + `sendData`、唤醒船（同 `toggleBogie` 的写法）——B 的数值框调它。
- 物理：`extensionNow()` = `hydroNow + drop/16`（全部格，含端格）。探针深度、`WheelCommand.extension` 自然跟着走；查清所有用"方块中心 → 行走机构"相对坐标的地方（`TrackPose.*`、`TrackLoop`、`TrackSlackEnd`、`TrackChain*`、`TrackUnwind`、`TrackWheelKick`、`ThrownWheelEntity` / `ThrownTrackEntity`、`TrackCrush*` / `TrackHull*`、痕迹 / 扬尘、`WheelVisualBatch`），凡是把行走机构点换到方块 / 船坐标的，一律多减 drop；纯行走机构系里的几何（环带求解、扭杆、端轮外形）不改。
- 画面：`TrackRenderer` 把整套行走机构（除方块模型本体）往下平移 drop px；剔除框往下扩到 drop + 1 格。方块和行走机构之间不画吊架（用户要埋进车体）。
- 美术 / 预览：`art/track` 预览加"下沉"滑条；`animcheck` 不需要新姿态（纯平移），但下沉 50 px 时与方块模型本体不相交要有一条检查。
- 拣 `8b0fc626` 的两处缓存键修复；端轮 dy 下限回 −2；`groundDepthExtra` 等只为端轮 −50 加的东西不要。

### B 数值框与调校物理（协调）
- 新顶层类 `vehicle.wheel.WheelTune`（纯数据 + 映射，无 MC 依赖）：四个档位 int 0..50 → 实际值；`DEFAULT`；`grip()`、`brake()`、`stiff()`、`preload(kind)`。档位 → 值：抓地 = 5%·i（下限 5%，默认 20 = 100%）；刹车力 = 2%·i（默认 50 = 100%）；硬度 = ×0.1·i（下限 ×0.2，默认 10 = ×1.0，最大 ×5）；高度：履带 = i px 下沉（交 A 的 `setRowDrop`），汽车胎 = 预载 i/50 × 0.9 × 静下沉（m）。
- 新顶层类 `vehicle.wheel.WheelTuneBehaviour extends ScrollValueBehaviour`（保留 `TYPE`，所以机械动力自己画框、开面板、发包）：面板（A′ 后：履带 3 行，没有高度）4 行（抓地 / 刹车力 / 硬度 / 高度，行名带当前值），maxValue 50、里程碑 10；`setValueSettings(行, 值)` 改那一项（履带整排同改，`TrackAdjust` 风格）；`getValueSettings` = 上次改的那行；`formatValue` 显示四项摘要；`write` / `read` 覆盖成自己的键 `TuneGrip` / `TuneBrake` / `TuneStiff` / `TuneHeight`（新增，不写 `ScrollValue`）；框位置：`CenteredSideValueBoxTransform`，履带 = 外侧面 + 顶面，汽车胎 = 顶面 + 前后面。`TrackBlockEntity`、`CarTireBlockEntity` 的 `addBehaviours` 挂上；其他车轮不挂。
- 物理（只乘系数，默认 ×1 / +0 逐位同）：`WheelSpec` 加 `WheelTune tune`（旧构造补 `DEFAULT`）；求解器 `:347` grip × `tune.grip()`、`:568` 同乘；`:368` brake = `cmd.brake() × tune.brake()`，驻车 / 滑刹判断用乘后的值；`:204` 与 `:452` 刚度 × `tune.stiff()`（阻尼随 kk 走，`kMax` 封顶不变）；汽车胎预载：弹簧力 `kk·(x + pre)`，只在接地时、`pre ≤ 0.9 · 静下沉`。
- 明确不做：起落架 / 标准车轮调校；GUI 界面；履带端轮 dy 放宽；改质量读法（第 7 段另记）；方块与下沉行走机构之间的吊架。

## 4 验收（不许删改；要改先在卡上申请）
- [ ] 默认设置逐位不变：`test_track_sim --jobs 3` 输出与基线逐行同（FAILED 47 那一组不变）；`test_vs_wheel_sim` / `test_car_tire_sim` / `test_landing_gear_sim` 及 WP-1 / WD-1 各台架与基线逐字节同。
- [ ] A 回归：重型履带车下沉 50 px 静置 → 车身（质心）比 0 px 高 50/16 m ± 1 cm、无 NaN、不抖（末 2 s 竖直速度 < 1 cm/s）；直驶 / 原地转向与 0 px 同量级（各给数）；该台架在基线代码上红。
- [ ] A 画面 / 坐标一致：下沉 d 时环带、端轮、痕迹 / 扬尘、甩出的链节 / 端轮出生点都比 0 px 低 d（单测或源码契约 + 一条数值测）；剔除框够大。
- [ ] B 回归：硬度 ×2 时静下沉 = 默认的一半 ± 2%；抓地 50% 时最大加速度约为一半；刹车力 0% 时满红石也不减速、50% 时制动距离约为 2 倍；汽车胎高度满档时静下沉 ≈ 0.1 × 默认；都在基线代码上红。
- [ ] B 存档 / 同步：新键四个只增不改；旧档（没有键）= 默认；`ScrollValue` 键不出现；改一格履带整排同值；面板 4 行、值映射与 `WheelTune` 单测一致。
- [ ] 全源码 javac 无新增错（逐文件比基线）；新类都是顶层类、无空 catch；`workspace.py check` 过。
- [ ] 游戏内检查项（交整合卡）：看着履带 / 汽车胎外侧或顶面出数值框，按住右键出 4 行面板；履带改高度整排沉下去、车身抬高；M1 调硬度不再压到底；抓地 / 刹车力手感变化；旧存档车不变；双端同 jar。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）

## 6 结果（执行者填）
### B（Claude Opus 5.5，`feat/wheel-tune`）
**改了什么**
- `WheelTune`（纯数据，0..50 档）：抓地 = i/20（下限 5%）、刹车力 = i/50、硬度 = i/10（下限 ×0.2）、高度 = 汽车胎下移 px；默认档正好 ×1 / 0。
- `WheelTuneBehaviour extends ScrollValueBehaviour`（保留 TYPE；一个方块实体一个框）：面板汽车胎 4 行、履带 3 行（A′：履带高度走扳手）；自有 NBT 键 `TuneGrip/TuneBrake/TuneStiff/TuneHeight`（不是默认才写，没键 = 默认，不写 `ScrollValue`）；剪贴板一次抄四项；只拿扳手时出框；客户端记面板行；加载后刷悬停提示。
- 履带格（外侧面 + 顶面）/ 汽车胎（顶面 + 前后面）挂框；履带改一格 = 整排只改那一行，新补格照邻格抄（`inheritBogie`）；改完唤醒船、先判活。
- 物理：`WheelSpec.tune`；抓地上限与履带牵引 × 抓地；刹车量 × 刹车力（驻车判断用乘后值，履带滑刹按红石满不满判）；刚度（含平衡肘）× 硬度。
- 汽车胎高度（用户 10-31「轮胎也要可以向下 50px」「不要竖臂，悬挂和轮子的模型在下面即可」）：`extensionNow` += px/16；画面托架 + 上下弹簧整体 posY −px（`CarTirePose.dropPx`），机壳不动、无连接件；`WheelTuning.EXTENSION_MAX` = 33 m（`WheelCommand` 原按起落架 3 m 夹，50 px 只抬 48 px），起落架界面 / 画面仍 `STRUT_EXT_MAX` 3 m。
- 和卡写法不一样：汽车胎高度原设计"预载"——审查实测满档接地反复离地（加速 / 刹车 / 转弯离地 4–76 次），按用户新要求改成下移，预载删掉。
**数**
- `test_wheel_tune` 57 / 57：硬度 ×2 静下沉 0.500×；抓地 25% / 50% 加速 0.49×、侧向 0.49×；刹车力 50% 制动距离 2.00×、0% 满红石 3 s 后 9.56 m/s；汽车胎下移 50 px 车身抬高 3.125 m（误差 < 1 cm）；履带刹车力 100 / 98 / 90 / 86 / 50% 制动 5.93 / 6.05 / 6.60 / 6.90 / 11.91 m（单调）；默认调校与老构造逐位同。旧树上台架编不过（没有 `WheelTune`）= 红。
- 默认逐位不变（基线 `4149a076`，`--verbose` 输出逐字节比）：vs_wheel 126、car_tire 380、landing_gear 311、deck 40、wheel_damage 69、ground_exact、track_wheel_debris 233、crush 154、chain 84、column_cache 24、visuals_batch 44 全 SAME；`test_track_sim --verbose` 与基线逐行同（FAILED 47 / 9985，基线同一组）。
- `test_car_tire_assets` 96 / 96（新增下移 1 / 16 / 50 px 画面轮心 = 物理轮心 − 下移、渲染器 posY 契约）；`art/car_tire/animcheck.py` OK（加下移 16 / 50 px 姿态、满舵；1–15 px 托架穿机壳底板——埋在车体里，不查）。
- 全源码 javac：3683 = 基线，改动文件 0 错。
**编译通过 / 仿真已跑 / 运行待验**：游戏内看框（拿扳手）、面板、存档、整排同改、汽车胎下移画面与车身高度。

## 7 风险与未知
- M1 压到底的根因没在本卡查：质量读不到时退 100000（GV9 同源问题），车超过 100 t 就会软。建议另开：轮子质量改读 `ServerShip.getInertiaData().getMass()`（同 GV9 修法），右键状态显示求解器用的质量。
- 方块埋进车体后数值框够不着：要在盖车体前调，或拆一块车体板。
- 下沉 50 px 后行走机构离方块 3 格，不盖车体时看着是悬空的（用户要埋进车体，接受）。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
- B：独立只读审查（Claude Opus 5.5，`7d290eca`）7 条——2 红门（契约跟新式）、履带刹车力不单调、预载满档离地、整排整份覆盖 / 新格默认、履带高度行空转、客户端 lastRow、顶面框拦右键——全部在 `b9c83d69` 修（预载随用户新要求改成下移）；协调复核数字见第 6 段。**B 修后可合**（用户 10-31：不用协调合线，只推 `feat/wheel-tune`）；A′ 待子 agent。
