# NB-1 诺顿投弹瞄准器：真实逐 tick 弹道 + 稳定瞄准镜 + 同步自动投放

> 给执行者：这张卡就是提示词。第 3 段架构已定；第 4 段验收由审查者逐条核对，不许删改。

- 状态：待审（R1 纯求解器+离线测试、R2 游戏内接入、R3–R10 模型/画面、R11 惯性落点视线/地形落点/退出 已推；编译未跑、游戏未验）
- 来源：用户 11-02"做一下诺顿投弹器，这个稍微有点点难，主要是要计算弹道之类的"
- 执行：Claude Opus 5.5 / 高（本会话 `session_01AcTM7PMXnR1Xj1fqyzkUuH`）；允许替代：无
- 准入：推送 GitHub；本机 compileJava / 进游戏由整合线构建负责人做（本容器无 libs）
- 审查：整合会话 `session_01SwoeVDMmcxhb1tnsJRg9fP`（审查与合并）；专责验收：GPT 6 Astra（弹道/气动部分，按 ROSTER 第 4 条）
- 构建负责人：合并整合线后 Grok 4.6（本卡不跑 reobfJar、不部署）
- 基线：`integrate-20261014@e8cd7993`｜分支名：`feat/norden-bombsight`｜源码提交：见第 5 段
- 部署：本卡不部署 ｜ 合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无命中（TK-001 是爆心坐标，不涉投弹弹道）；经验：[BA-01 炸弹气动](2026-10-23-bomb-aero.md)、[重弹](2026-10-25-heavy-bombs-ingame.md)
- 不许碰：主通道 `RadarAddonNetwork`（374，不加包不升号）、`LaserPodRackScan`（共享文件，只调用不改）、BombAero 飞行律、旧 Registry ID / NBT 键 / SavedData、制导律

## 1 目标与玩家可见结果
飞机（VS 船）上放"诺顿投弹瞄准器"方块（`radaraddon:norden_bombsight`，正面朝机头）。投弹手右键进入：画面换成从瞄准器镜头**向下看的稳定瞄准镜**（视线锁在世界系，机身俯仰/横滚/抖动不带动画面），十字线 + 刻度、高度/空速/地速/偏流、下落时间、投弹角/视线角、到点倒计时、左右偏航针（PDI）。
十字线压住地面目标按左键"同步"：瞄准镜按测得的地速自动转动跟住目标（Norden 速率跟踪），再动鼠标是微调。瞄准器按**游戏里炸弹实体真实逐 tick 积分**算投弹点，**ARM** 后到点自动投放本机挂架上的炸弹（空格手动投）。炸弹落在十字线上。

## 2 已证事实（integrate-20261014@e8cd7993）
- 现有 CCRP `firecontrol/BombReleaseSolver.java:9-11`："高度带与篮门限是玩法门限，不是精确弹道"；落时 `sqrt(2h/20)`、投距 `vg*t*1.15`（`:85-86`），无阻力、无出生偏移。不能用来投准。
- 挂架投弹全部经 `RackVsLaunch.resolveBombDrop`（`BOMB_ALONG=0.15`、`BOMB_DROP_Y=-0.55`，`:37-46`；x/z +0.5，船坞→世界）+ `RackVsLaunch.tagBombDrop` → `BombDropSafe.finishDrop`（普通/中型/高阻/集束/燃烧/毒气/核/钻地/JDAM/小炸弹/布雷）。重弹 `HeavyBombDrop.execute:27-28`：沿朝向 `rackMid`、离块底 `9/16-rackHeight`，其余同。
- 初速 `BombDropSafe.finishDrop`：`cap25(船点速度/20) + 船下轴×0.32 + 挂向×0.12`；点速度 = `getPointWorldVelocity`（v + ω×r，`VS2ReflectionHelper:1925`），取样点 = 实体出生点（>400 格才退到质心）；`NBT_INERTIA=true`，之后 `applyLaunchInertia` 不再叠。
- 每 tick（`BombtansheEntity.tick` 等 13 种）：`BombAero.before` 记下本 tick 起始速度 S → `AbstractArrow.tick`（位置 += 速度、clip 方块；noPhysics 时不加原版重力）→ `BombAero.after`：若是纯空中更新，速度 = `BombBallistics.step(S, 移动后 y)`（二次阻力分三类 + 9.81 + 密度随高度）。
- 出膛 noclip：`MissileGuidanceSystem.onLevelTick` END → `BreadMissileVsSafety.tickLaunchNoclip`：`tickCount < 8`（`EJECT_NOCLIP_TICKS`）时 **额外** `delta.y -= 0.05`（`applyNoclipGravity:804`），叠在 BombAero 的重力之上。方块实体 tick 里投出的弹在 age 0 的 END 就吃到一次（共 8 次），包/计划刻里投出的弹从 age 1 起（7 次）——这是 0.05 格/tick 的差，30 s 下落约差 30 格高度，必须算。
- 高阻弹 `HighresistancebombtrailProcedure` 已空（10-23 起只走 BombAero HIGH）；集束 30 tick 后空中开舱（`ClusterSubOps.AIRBURST_TICKS`）；JDAM/钻地/GBU-57 有导引；UMPK 滑翔、PBK、滑翔弹不走 BombAero。
- 游戏里**没有风**（全仓无影响弹体的风场）；偏流只来自侧滑（机头 ≠ 航迹）。
- 远处地形：服务端只模拟视距内区块，客户端只有渲染距离内区块；超出的地面看不到也测不了高 → 同步必须在已加载区内（第 7 段风险）。
- 现有可复用：`PeriscopeCameraEntity`（客户端独立镜头）、`EoMouseInput.capture`（鼠标接管）、`CameraOwnership`、`LaserPodRackScan.scan/fire/kindOf/isDumbBombKind`（只读已加载块的挂架扫描与开火，路径与红石投放相同）。

## 3 设计（定死）
### 3.1 纯求解器（无 Minecraft 依赖，`tools/ai/test_norden_bombsight.py` 离线测）
- `munition/BombReleaseKinematics`：投弹初速与 noclip 常数（25 / 0.32 / 0.12 / 8 / 0.05）唯一来源；`BombDropSafe`、`BreadMissileVsSafety` 改为引用它（值不变）。
- `firecontrol/norden/NordenBallistics.release(spawn, platform, down, hang, k0, targetY, phase)`：按第 2 段的服务端顺序逐 tick 积分（直接调用生产 `BombBallistics.step`），落点为移动线段与目标顶面交点（亚 tick 插值）。`PHASE_BLOCK_ENTITY`（本瞄准器的投放）/`PHASE_BEFORE_ENTITIES`。
- `NordenReleaseClock.decide`：每 tick 比较"现在投"I0 与"下一 tick 投"I1（出生点按上 tick 实测位移外推、点速度按上 tick 实测变化外推），沿航迹误差 / 每 tick 落点移动量 = 到点 tick 数；`ttg ≤ 0.5` 投，晚 >1.5 tick 记 LATE 不投；连投 `lead=(N-1)/2×间隔` 让弹串中心落在十字线上。横向误差输出给 PDI。
- `NordenSync`：同步测速。视线 u（世界系）+ 镜头离目标面高度 h → 目标水平偏移 d = h·(u.x,u.z)/(−u.y)，目标不动 ⇒ 地速 = −dd/dt（即 V = h·θ̇/sin²θ 加方位角速度），30 tick 最小二乘；残差 = 十字线压得稳不稳；偏流 = 航迹角 − 机头角。

### 3.2 游戏内（新包 `bombsight/`、`client/bombsight/`，全部顶层类）
- 方块 `NordenSightBlock`（水平朝向，朝机头）+ BE `NordenSightBlockEntity`（服务端 tick）。新 ID：`radaraddon:norden_bombsight`（方块/物品/BE）。BE 不写存档（只有瞬态操作员/同步状态）。
- 进入：空手右键 → 服务端登记操作员（一人）→ 新通道 S2C `NordenOpenPacket` → 客户端 `NordenSightClient.enter`：`PeriscopeCameraEntity` 放在镜头（方块中心下 0.3，船渲染变换），玩家输入不动机身；右键/ESC/离开 8 格退出。
- 稳定：视线存世界系航向/俯角，只受鼠标/同步驱动，机身姿态不进视线；镜头位置跟船（渲染变换，逐帧）。
- 同步：左键 → 客户端在**已加载客户端区块**内沿视线 DDA 取地面点 G（不触发加载）；之后每帧视线 = 镜头→(镜头水平 + d(t), G.y)，d(t)=d₀−V·(t−t₀)，鼠标改 d（微调）；每 tick 把视线样本喂 `NordenSync`。
- 速度取样（第 3 条要求）：服务端 BE tick 读 `BombDropSafe.releasePlatformVelocity`（与 finishDrop 同一函数、同一 tick 的 VS 船快照：线速度 + ω×r，取样点 = 该挂架出生点，世界系），VS 物理子步与 MC tick 不同步 ⇒ 下一 tick 外推用**上 tick 实测**出生点位移与点速度变化，不用 v·dt。离线参考模型是 3 子步/tick 的刚体（含加速、拉起、转弯、横滚）。
- 解算模式（用户定，见第 7 段问题 1）：辅助 = 继承速度取 VS 实测，同步只做跟踪/显示与"已同步"门限；硬核 = 继承速度取 `NordenSync` 地速+爬升（不同步/跟不稳就投偏）。
- 投放：BE tick 内选第一个已装、认的挂架（`LaserPodRackScan.scan` 只读已加载块），出生点用 `RackVsLaunch.resolveBombDropQuiet`（同 resolve，去掉每 tick INFO 日志）/重弹偏移，`NordenBallistics` 解；RELEASE → `LaserPodRackScan.fire(sl, rackPos)`（与红石/吊舱同一投放路径）。手动空格也只置标志，由 BE tick 投（相位一致）。
- 网络：新通道 `radaraddon:bombsight` 协议 `1`：0 C2S `NordenAimPacket`（目标点、同步地速、标志，2 tick 一次）、1 C2S `NordenCommandPacket`（ARM/SAFE、手动投、退出、连投枚数/间隔、模式）、2 S2C `NordenOpenPacket`、3 S2C `NordenSolutionPacket`（状态、到点 tick、下落 tick、投弹角、沿/横误差、落点、VS 地速、剩余弹数、弹种）。主通道 374 不动。
- HUD（`RenderGuiOverlayEvent`，2D，不画世界）：中心稳定十字线 + 视线角刻度、投弹角指标（两者重合 = 到点）、左上 ALT/IAS/GS/DRIFT/TAS、右上 TOF/DROP°/SIGHT°/TTG、下方 PDI 偏航针、状态条（SAFE/ARMED/SYNC/NO SYNC/RELEASE/LATE/NO RACK/NO GROUND/弹种+剩余）。
- 键位（进入后）：鼠标 = 转视线/同步后微调；左键 同步/重同步；R 解除同步；G ARM/SAFE；空格 手动投；滚轮 变倍 ×2/×4/×8；`[` `]` 连投枚数 1–8；`;` `'` 间隔 2–20 tick；右键/ESC 退出。
- 认的弹（用户 11-02 定）：无制导 + 制导弹按自由落体。普通 23、中型 26（含混挂）、高阻 27、小炸弹 44、燃烧 25、毒气 45、核航弹 22、JDAM-1/2（3/4）、钻地 6、FAB-3000/9000、GBU-57（重弹挂架 LOW）。不认：集束 24、布雷/空雷、滑翔 30、UMPK、巡航、导弹。制导弹 HUD 常显警告"挂架设了目标会自行改道"。
- 解算模式（用户定）：可切换，默认辅助（M 键）。连投（用户定）：1–8 枚、间隔 2–20 tick。机型（用户定）：不限，HUD 显示量化误差 ±（落点每 tick 移动/2）。
- 和现有接法：不改 CCRP/HMD/FCR 的投放门限；FCR/吊舱自动投放照旧。同一挂架两边都能投，先到先投（挂架变空自然停）。
- 明确不做：制导炸弹的制导解、集束/布雷子弹散布、滑翔/UMPK、远距卸载区块续算、风、亚 tick 投放补偿（不改出生坐标/速度"修准"）。

## 4 验收（不许删改；要改先在卡上申请）
1. 离线：`python tools/ai/test_norden_bombsight.py` → 当前树 PASS；A 预测落点 vs 逐 tick 真实实体 ≤ 0.05 格、下落时间 ≤ 0.01 tick（高度 40–450、速度 20–560 格/s、俯冲 −30°/拉起 +15°/拉起中/转弯中/加速中、三类阻力、目标高 64/140）；B 自动投放落点 ≤ 半 tick 落点移动量 + 0.25 格；C 连投 4×3 tick 弹串中心 ≤ 半 tick + 0.6；D 同步地速误差 ≤ 2%、偏流 ≤ 0.5°；E 硬核同步投放 ≤ 半 tick + 1.5 格。
2. 回归：同脚本 `--legacy`（旧预测 = 现有 `BombBallistics.impact` 只用载机速度）必须 FAIL；14 条变异全部 KILLED。
3. 编译：`compileJava` 通过（整合线构建）。
4. 游戏内：VS 飞机平飞 40–80 格/s、离地 80–200 格，同步后 ARM，普通炸弹落点距十字线目标 ≤ 3 格（录像/截图 + `/radar_bombsight diag` 日志行的预测落点与实际爆点）。
5. 游戏内：同条件高阻弹、FAB-3000 各一次 ≤ 3 格。
6. 游戏内：机身横滚/俯仰抖动时瞄准镜画面不跟着晃；同步后不动鼠标十字线跟住目标 10 s 漂移 ≤ 2 格（辅助模式）。
7. 游戏内：连投 4 枚间隔 4 tick，弹串中心 ≤ 4 格。
8. 游戏内：主通道协议仍为 374；双端同 jar 进服无通道不匹配；旧存档无缺块/缺键。
9. 游戏内：退出瞄准器后镜头/鼠标/移动恢复，VS 座椅镜头不被卡住。

> 变更（11-02 审查者 `session_01SwoeVDMmcxhb1tnsJRg9fP` 同意，R11 合入 integrate @ dceb9302 时）：第 4 条按 R11 的 4′ 执行，第 6 条按 6′ 执行；原文保留不删。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：R1 `799a110b`（求解器/测试/卡）、R2 `70e34e58`（游戏内接入）；分支 `feat/norden-bombsight`
- [ ] 编译通过 —— **编译未跑**：本容器无 Forge/MC libs。只做了 `javac -XDshould-stop.ifNoError=PARSE` 语法解析（新/改的 20 个 MC 侧文件，0 错误）；纯求解器类用 javac 真编译并运行
- [x] 相关测试：`python tools/ai/test_norden_bombsight.py` → 当前树 PASS 1180/1180；`--legacy` 旧预测 FAIL（只 34/1180 过）；变异 14/14 KILLED
- [x] 回归在旧代码上失败：旧预测 = 现有 `BombBallistics.impact`（只用载机速度）：A 落点误差 median 28.5 / p90 116.9 / max 317.3 格，B 自动投放 median 27.9 / max 200.1 格，C 连投中心 median 52.2 格
- [x] 无吞异常（fire 失败记 ERROR 并停连投）；静态状态：`NordenSightService.SEATS` 停服清空、登出/换维度移除；客户端退出/断线清理
- [x] 协议 / 存档键 / 注册 ID：主通道 374 未改；新通道 `radaraddon:bombsight` 协议 1（4 包）；新 ID `radaraddon:norden_bombsight`（方块/物品/BE）；BE 不存 NBT；无 SavedData；旧 NBT 键未动
- [x] 与整合线冲突文件：`origin/integrate-20261014` 仍是基线 `e8cd7993`，无冲突
- [x] 无相关技术卡不变量（TK 索引无命中）

## 6 结果（执行者填）
**编译通过：否（未跑）｜测试通过：是（离线 1180/1180、legacy 失败、变异 14/14）｜游戏已验：否**

离线数字（`test_norden_bombsight.py`，参考 = 本测试自写的"逐 tick 真实实体"：3 子步/tick 的 VS 刚体 + finishDrop 初速 + AbstractArrow/BombAero + tickLaunchNoclip）：
| 项 | 场景 | 结果 | 门限 |
|---|---|---|---|
| A 预测落点 | 460 个：高 40/100/220/450、速 20/45/80/140/220 + 560、航迹 0/−10/−30/+15°、侧滑 ±4°、横滚抖动、拉起中/转弯中/加速中、三类阻力、目标高 64/140 | max 0.0000 格；下落时间 max 0.0000 tick | ≤0.05 格 / ≤0.01 tick |
| B 自动投放 | 230 个（目标放在两 tick 投放落点之间随机小数处） | median 0.59 / p90 2.30 / max 6.89 格；误差/每 tick 落点移动 max 0.500 | ≤ 半 tick 移动 + 0.25 |
| C 连投 4×3t | 3 个 | 弹串中心 max 1.69 格 | ≤ 半 tick + 0.6 |
| D 同步测速 | 5 个（含 ±8° 侧滑、0.03° 手抖） | 地速误差 max 1.07%，偏流误差 max 0.26°；V=hθ̇/sin²θ 恒等式 | ≤2% / ≤0.5° |
| E 硬核投放 | 4 个 | max 3.0 格 | ≤ 半 tick + 1.5 |

改动文件：
- 纯：`munition/BombReleaseKinematics.java`（新）、`firecontrol/norden/{NordenBallistics,NordenImpact,NordenReleaseClock,NordenSync}.java`（新）
- 生产小改（值不变）：`BombDropSafe`（常数改引用 + `releasePlatformVelocity`）、`BreadMissileVsSafety`（两个常数改引用）、`RackVsLaunch`（`resolve(...,log)` 重载 + `resolveBombDropQuiet`，原 resolve 行为不变）
- 游戏内（新）：`bombsight/{NordenSightBlock,NordenSightBlockEntity,NordenSightRegistry,NordenSightService,NordenSeat,NordenSightState,NordenRackGeometry}.java`、`bombsight/net/{NordenNetwork,NordenAimPacket,NordenCommandPacket,NordenOpenPacket,NordenSolutionPacket}.java`、`client/bombsight/{NordenSightClient,NordenSightHud,NordenGroundRay}.java`
- 接线：`RadarAddonMod`（注册 + 通道 + 构建标识里加 `bombsight=1`）、`client/eo/EoMouseInput`（鼠标交给瞄准器）、`client/CameraOwnership`（独立镜头/让 VS 座椅镜头让路）
- 资源：blockstate/方块与物品模型（借潜望镜贴图）/掉落表/中英文名/镐挖标签；创造栏放在"重型航弹"页
- 测试：`tools/ai/test_norden_bombsight.py`、`tools/ai/norden-tests/NordenChecks.java`
- 诊断：投放时日志 `[NordenSight] release … predicted=(x,y,z) fall=…t target=…`，弹消失时 `[NordenSight] impact … last=… predicted=… miss=…`；`/radar_bombsight diag on|off`（OP，默认开）

运行未验：第 4 段 3–9 全部。构建后先看 `[NordenSight] impact miss=`。

## 7 风险与未知 / 用户已定
- 用户 11-02 已定：①解算模式可切换、默认辅助（辅助=继承速度取 VS 实测；硬核=取同步测得的地速+爬升）；②认无制导 + 制导弹按自由落体（不含集束/布雷）；③连投 1–8 枚可调；④不限机型，HUD 提示量化误差（≈地速/40 格：45 格/s≈1.1、80≈2、220≈5.5）。不做亚 tick 补偿。
- 风险：目标超出加载区块（客户端渲染距离/服务端视距）就看不到也测不了高；80 格/s、离地 200 格时投弹点前方约 600 格，常见 12 区块视距不够 → 实测建议低慢或加大视距。
- 风险：挂架若嵌在机身体素里，`occupyingLaunchShip` 会延长 noclip（多吃 0.05/tick 并被推离），求解器假设挂架在机身外；实测若偏短先查挂架位置。
- 风险：弹药运行时原型（`/radar_munition prototype_on`）接管的弹不走 BombAero，解算无效（诊断日志会写 "adopted by the munition runtime prototype"）。
- 风险：VS 实体拖拽若作用到刚出膛的弹，初速会偏；离线模型不含，实测看 `[NordenSight] impact miss=`。
- 风险：制导弹（JDAM/钻地/GBU-57）若挂架设了 PGM 目标或开了激光，弹会自己改道；没目标时其制导代码是否仍写速度未在游戏验证（BombAero.before 只在制导写了不同速度时才转向）。
- 风险：瞄准器内按键 GLFW 直读（G/空格/R/M/[ ]/; '），别的模组同键也会触发；冲突时下一轮换 KeyMapping。
- 风险：硬核模式的地速是瞄准器点的，不含挂架处 ω×r；机动中投放会略偏（离线 E 项 ≤3 格）。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

## R3（11-02 用户："模型很简陋，投弹镜风格更拟真一点"）
- 模型按诺顿 M-9 结构重做（32 个零件：稳定器+两侧电机+离合器盒+陀螺罩；瞄准头；前置垂直望远镜，物镜在底面；后置 −22.5° 斜目镜；速率/位移/偏流/转向旋钮；盘速鼓、拖曳鼓、指标窗；水平泡、锁定钮、放弹电缆、铭牌），8 张新贴图 `norden_*.png`，不再借潜望镜贴图。由 `tools/ai/build_norden_bombsight_assets.py` 生成（固定种子，可复现）。
- 瞄准镜画面改成 M-9 风格：圆形目镜视场（光学暗角 + 黄铜镜框）、镜片里只有细十字丝；读数移到镜筒四周的机械仪表：左侧高度/地速/下落刻度鼓、偏流刻度、PDI 表；右侧"指标"（黄铜投弹角针 + 白视线角针，两针重合即投弹）、到点鼓、投弹灯+状态牌、存弹/连投鼓、辅助/硬核拨杆、量化误差。取消镜片里的"落点"标记和绿色 HUD 字。GUI 贴图 `textures/gui/norden/{eyepiece,index,pdi,drift,lamp}.png`。
- 预览页（样张，非游戏截图）：https://claude.ai/artifact/EJVbCg4Qkqd66ncPAzKjfF
- 编译未跑（同前）；求解器/协议/玩法逻辑未改，离线测试不受影响。游戏内看：模型在船上的样子、目镜贴图在不同 GUI 缩放下是否清晰、指针旋转是否正确。

## R4（11-02 用户："颜色太杂乱、不好看、视角不够史诗"；三方向效果图后选 A"战地实物"）
- 模型统一配色：黑皱纹漆 + 缎面铝 + 枪灰钢 + 象牙白刻度，去掉黄铜橙/钢蓝/玻璃蓝（a2b49b32）。
- 瞄准镜 A：新后处理 `shaders/post/norden_field.json` + `program/norden_field.{json,fsh}`（降饱和 0.82、暖色 0.28、对比 1.06、午后光 6%、细颗粒），`client/bombsight/NordenSightEffects`（自有 PostChain，AFTER_LEVEL，光影包时跳过，退出瞄准器销毁；同 ModernCannonScopeNvEffects 做法）。HUD 改为黑/铝/象牙白三色，唯一红色是投弹灯；GUI 贴图镜框改铝色滚花。
- 效果图（三方向对比页）：https://claude.ai/artifact/EJVbCg4Qkqd66ncPAzKjfF
- 编译未跑；求解器/协议/投放未改。游戏内看：着色器是否生效（日志无 `[NordenSight] post chain failed`）、光影包下是否正常退回原画面、HUD 配色。

## R5（11-02 用户："模型再精细一点，投弹镜子像素化一点"）
- 模型 119 个零件：旋钮/电机/镜筒/陀螺罩/锁定钮为正八边形截面（两根交叉条块 + 同一对转 45°，并集恰为正八边形，在 MC 单轴 ±45° 旋转规则内）；新增四角螺栓、稳定器阶梯边与后部散热肋、电机端盖、离合器拉杆、侧面板与螺钉、刻度窗铝框、水平泡框、提手、投放拨杆、物镜/目镜铝环。黑皱纹漆噪点降低。生成器自检：所有坐标在 −16..32、旋转角 ∈ {−22.5, 45}。
- 瞄准镜像素画：GUI 贴图改为低分辨率像素图（目镜 112×112、指标 96×56、PDI 40×40、偏流 72×13、灯框 11×11，3×5 像素数字），暗角用 4×4 有序抖动；`NordenSightHud` 只按整数倍放大（目镜 p = ⌊0.96·界面高/112⌋，仪表 q = ⌊侧栏宽/100⌋），指针/灯玻璃逐像素画（`drawManaged` 合批）；十字丝仍 1 界面像素。`norden_field.fsh` 加镜内画面像素化：格子 = ⌊屏高/270⌋ 屏幕像素（自动界面缩放下的一个界面像素），颗粒按格。
- 效果图：https://claude.ai/artifact/EJVbCg4Qkqd66ncPAzKjfF （480×270 界面像素上画好再最近邻放大，布局数字同代码）。
- 编译未跑；求解器/协议/投放未改。游戏内看：模型 119 零件在船上的渲染开销（单个方块，预计可忽略）、各界面缩放下目镜是否居中不越界、指针台阶是否清楚。

## R6（11-02 用户："投弹镜没问题了，但是方块有问题：又有贴图闪烁又不好看"）
- 根因（已验证，离线）：z-fighting。八边形零件（两根交叉条块 + 同一对转 45°）四根条块的端面落在同一平面、各贴各的 uv；另有物镜底面与底板底面同平面。`tools/ai/test_norden_model.py --rev 07cad38f` 查出 **84 对**露在外面的同平面重叠面（FAIL），当前树 0 对（PASS 6/6）。
- 修：八边形露在外面的一端四根逐根错开 0.1 px（`STAGGER`），贴着别的零件的一端伸进去 0.2–0.4 px 由剔除去掉；物镜改为从底板下方伸出；陀螺罩/枢轴环、偏流钮/面板等同平面处错开。生成器剔除被包住的面（197 个，714→517 面），并在 `norden_model_kit.zfight` 查出任何一对时直接失败。
- 不好看：原 8 张 32×32 噪点贴图按元素范围截取子块，花且边缘不对齐。改为一张 256×256 逐面贴图集 `norden_atlas.png`：每个可见面一块，按面实际尺寸 4 texel/px 单独画（上沿亮下沿暗倒角、铝/钢拉丝、旋钮沿轴向滚花、玻璃铝框+高光、黑底白字刻度鼓 "25"/"61"、刻度、M-9 铭牌）；旧 8 张贴图删除。模型 `ambientocclusion: false`（45° 零件的原版 AO 黑斑）。
- 工具：`tools/ai/norden_model_kit.py`（几何、剔除、闪烁判定，生成器与测试共用）。
- 编译未跑；求解器/协议/投放/瞄准镜未改。游戏内看：远近（含 100 格外）转动视角无闪烁；光影包下；破坏粒子用整张贴图集（可能是杂色碎片，若难看再给单独粒子贴图）。

## R7（11-02 用户附俯视截图："还是有问题，换几个视角就能看出问题一大堆"）
- 问题（对照截图 + 自己 12 角度复查）：亮铝小件（水平泡框、提手、拨杆、鼓框、螺钉、电机端盖）散成白色碎片；刻度条/离合拉杆过细像悬空；目镜玻璃白框黑心像窟窿；刻度鼓夹在目镜座两侧被挡；滚花反差过大成噪点团；八边形旋钮端面错层露出十字台阶。
- 改：重画为 44 零件，少而大。黑机身承担外形；铝色只留旋钮、镜鼓、锁定钮、物镜环；钢灰给底板、枢轴、电机、镜筒。去掉全部细杆/白框/碎件；刻度鼓移到目镜下方；目镜玻璃改深灰框；滚花与倒角减淡；旋钮/镜鼓八边形筒身加平整端盖（错层只露外圈）；锁定钮改实心块；破坏粒子用单独的黑漆贴图 `norden_particle.png`。STAGGER 0.25 px（深度精度：约 115 格内不闪，再远零件已不足 1 屏幕像素）。
- 验证：`test_norden_model.py` PASS 6/6（0 对同平面重叠可见面，209 面）；预览用 Minecraft 面亮度（Forge diffuseLight：顶 1.0/南北 0.8/东西 0.6/底 0.5）出 12 个固定角度逐张检查，页面上同样附 12 角度。
- 编译未跑；游戏内待验同 R6。

## R8（11-02 用户附右侧近景："顶层有条缝，而且少了点层次感，但不要加太多"）
- 根因（已验证，离线）：`norden_model_kit.cull_hidden` 只在面上取 6×6 采样点，瞄准头顶面（head.up）四周 0.5 px 的露边一个采样点都没落到，整面被判为被顶盖挡住而删掉，透出背景成"缝"。zfight 检查不查漏面，所以没拦住。
- 修：剔除改为按所有遮挡零件投在该面上的边界切格、逐格中心判定（轴对齐遮挡精确；采样距面边 ≥0.06 px，排除八边形斜条块顶点处的零宽假阳性），新增 `kit.holes`（露在外面却没有面）进生成器失败条件与 `test_norden_model.py`。`--rev d4b8fe50` 报 3 处漏面：head.up（即那条缝）与两个端盖内侧 0.2 px 小凹槽 → FAIL；当前树 PASS 7/7（48 零件、234 面、0 闪烁、0 漏面）。
- 层次只加三处：稳定器顶沿钢灰腰线 `stab_belt`、顶盖下沿细边 `head_trim`、瞄准头两侧略浅的侧盖板 `side_plate_l/r`（新材质 panel）；接缝处倒角高光减弱（硬亮线像裂缝）；旋钮端盖放大到内切八边形，错层只剩外圈。
- 编译未跑；游戏内待验同 R6/R7。

## R9（11-02 用户："旋钮部分还需要改一下，不要那么多方块，而是成多边形"）
- 旋钮（速率/位移/偏流/转向、锁定钮、镜鼓及其端盖）改为正十六边形棱柱 `poly()`：8 根细条块，半长 a、半宽 a·tan11.25°，沿 0、±22.5、±45（沿第一横轴）和 0、±22.5（沿第二横轴）；每根恰好覆盖两个相对的 22.5° 扇区，并集即正十六边形（MC 单轴 22.5° 档）。
- 端面不再错层（错层露十字台阶）：8 根条块的端面同平面，全部引用贴图集同一块 4×4 纯色色块（`alu_flat` / `knurl_flat`），深度测试取哪个像素都一样，不会闪。`kit.zfight` 只在两面同一 flat 键（生成器侧）时放行；`test_norden_model.py` 对 JSON 独立判定：同一贴图、同一 uv 矩形、且 PNG 上该矩形是单一颜色才放行，其余同平面重叠照常 FAIL。
- 剔除加包围盒预筛（只看贴近该面的零件），生成 8 s、测试 3 s。102 零件，369 面，0 闪烁、0 漏面；`--rev d4b8fe50` 仍 FAIL（漏面），`--rev 39017dad` PASS。
- 观感：外圈深色滚花环 + 亮铝端盖；侧面 16 个小面由光照形成明暗。特写下多面交汇处偶有单像素光栅化接缝（T 形接点，非闪烁），正常距离不可见。
- 编译未跑；游戏内待验同 R6–R8。

## R10（11-02 用户："多边形边太多了，顶多12边"）
- 正 12 边形拼不出：MC 元素只能单轴 22.5° 一档旋转，正 n 边形需要 180°/n 步长（8 边 45°、16 边 22.5° 可以，12 边 30° 不行，只能做不等边）。改为正八边形：`poly(..., sides=8)` 4 根条块（0、45 沿第一横轴，0、45 沿第二横轴），端面同色平整（同 R9 的纯色色块规则）；`poly` 只接受 8 或 16。
- 66 零件、261 面；test_norden_model PASS 7/7（0 闪烁、0 漏面）。编译未跑；游戏内待验同前。

## R11（11-02 用户游戏内截图："视角怎么在模型里面…投弹镜不是控制不了镜头上下左右移动吗，顶多控制缩放…我怎么知道飞机当前的惯性投弹落点在哪？"；"右键退出太抽象了，按两三下才能退出，一直拉回拉出，esc 还不能直接退出"）
- 原因：①镜头放在方块中心下 0.3，落在模型/机身体素里。②第 3.2 段按真诺顿设计成"玩家压目标 + 同步跟踪"，视线归鼠标；用户要的是视线不归玩家、直接看惯性落点。③（代码推断，未在游戏复现）右键退出后键仍按着，原版 use 每 4 tick 重复，又点到方块重进；ESC 在原版 keyPress 里先开了暂停菜单，瞄准器的 GLFW 轮询见 `mc.screen != null` 直接返回，所以只开菜单不退出。
- 视线：十字线 = "现在投弹的落点"。服务端每 2 tick 用 `NordenBallistics.onGround` 按当前挂架、当前 VS 点速度解真实地形上的落点；客户端两包之间按实测落点移动率外推，视线锁在这个世界点上，机身俯仰/横滚/抖动不带动画面。玩家只能滚轮变倍（×1/×2/×4/×8）。镜头沿视线放到机身世界包围盒外 0.6 格（slab 求出口，最多 64 格）。
- 操作：左键投弹（连投仍按 `[ ]` `; '`）；ESC 退出（拦下暂停菜单的打开，GLFW 轮询兜底）；右键在瞄准器里不做任何事。退出后 15 tick（0.75 s）客户端吞掉 use、服务端拒绝同一玩家重进；保护期内若收到打开包，客户端回发 EXIT 释放瞄准器。鼠标与移动键不再被接管：坐在驾驶座上（passenger）可以边看边飞；站着时不走动。`EoMouseInput` 的瞄准器钩子已删。
- 删除（视线不归玩家，就没有可压的目标）：同步测速/鼠标微调、ARM 到点自动投放、硬核模式、PDI 偏航针、客户端地面 DDA（`NordenGroundRay`）、`pdi.png`。纯类 `NordenSync`/`NordenReleaseClock` 保留，离线 D/E 项照跑，HUD 不再用。
- 地形落点：新增 `NordenGround` 接口与 `NordenBallistics.onGround`。每 tick 的移动线段每 0.5 格取一次地面列，首个入地点再二分 12 次（与箭 clip 落在线段首次入地处一致）。地面取世界 heightmap `MOTION_BLOCKING`（船不算地面），只读已加载区块（`hasChunk`）；未加载的列按海平面 63 算，HUD 标"估高"。先试过"落到平面 → 重读高度"的迭代，在顺航迹 0.35 的坡上不收敛（最大偏 92 格），已弃用。只在发包 tick 和投弹 tick 解。
- HUD：左 高度（镜头−落点）/地速/下落时间/偏流（刻度）/存弹·连投·弹种；右 投弹角指针、斜距鼓、灯（暗 / 象牙"就绪" / 红"投放"）、状态牌、量化误差、估高、制导警告。状态新增 `READY=9`。
- 协议：`radaraddon:bombsight` 从 1 升到 2。包格式不变；Aim 包不再发送；ARM/SAFE/MODE 命令被忽略；Solution 新增标志 `ESTIMATED_GROUND=16`。主通道 374 未动；无新 ID、NBT 或 SavedData。
- 验证：
  - **测试通过**：`test_norden_bombsight.py` 当前树 PASS 1215/1215。新增 G 项地形 7 种×5（平地、坡 0.15、顺航迹坡 0.35、丘陵、薄墙、崖壁、方块丘陵），max 0.0001 格（门限 0.25；方块地形 1.0），参考是逐 tick 实体移动线段对地形精细求交。`--legacy` FAIL。变异 17/17 KILLED，新增 3 条（只查线段末端 / 只读出生点下方地面 / 不二分）。`test_norden_model.py` PASS 7/7。
  - **编译通过**：未跑。MC 侧只做了 javac 解析。
  - **游戏已验**：否。
- 验收变更申请（第 4 段原文不动，由审查者定）：第 4、6 条依赖已删的同步/ARM/鼠标微调。申请改为：
  - 4′：平飞 40–80 格/s、离地 80–200 格时左键投，普通炸弹实际爆点与投放时刻显示的落点相距 ≤ 3 格（diag 日志 `predicted` 对 `impact`）。
  - 6′：机身横滚/俯仰抖动时画面不晃；平飞时十字线下的地面平稳后移、不跳。
  - 第 1 条 E 项（硬核）离线仍跑，但游戏内已无此模式。
- 游戏内待验：镜头不在模型/机身里；ESC 一次即退且不弹暂停菜单；右键不退出、不反复进出；坐驾驶座看瞄准镜时能飞；"估高"提示；第 4 段 5、7、8、9 条。
- R11 补（用户重发了同一张截图：画面里仍有 PDI、"辅助"、"视线角"，说明是 R11 之前的构建）。补两处：
  - 没装可投挂架时也给落点：按普通弹（NORMAL 阻力）从瞄准器自身下方 0.55 格投出来算，弹种栏显示"无挂架·按普通弹估"，状态仍是"无可投挂架"。
  - 镜头不进世界方块：船体方块在船坞里，包围盒管不到地面方块，所以停在地面的飞机、或不在船上的瞄准器会把镜头放进地里。现在沿视线往前走（最多 16 格、每 0.25 格），停在第一个没有碰撞形状的格子。
  - 求解器未改，离线测试不受影响；MC 侧只做了 javac 解析。

## R12（11-02 用户："radaraddon:littilebombblock 好像没有适配这个"）
- 原因（读代码确认）：瞄准器只从 `LaserPodRackScan.scan` 选弹。kind 44 是小炸弹挂架 `littilebombrack`；单独放置的小炸弹方块 `littilebombblock` 本身就是弹，没有挂架也没有 BE，`classify` 不认，所以瞄准器看不到它。
- 改：新增顶层类 `bombsight/NordenLooseBombs`，共享文件 `LaserPodRackScan` 未改。
  - 扫描：只读已加载区块（`getChunkNow`），按调色板预筛 section。在船上时扫瞄准器所在船的船坞范围（离瞄准器最多 12 区块），只取同一条船上的方块；不在船上时取瞄准器 16 格内的世界方块。近的优先。BE 里缓存，每 50 tick 重扫一次，投掉的从缓存中移除。
  - 选弹：先挂架，再散装方块。存弹数含方块。弹种栏显示"小型炸弹(方块)·普通"。
  - 投放：走小炸弹挂架同一条投放路径（`LittleBombRackBlock.drop` 的做法），投完把方块置空气。具体是 `RackVsLaunch.resolveBombDrop` 世界出生点 → `tagBombDrop`/`finishDrop` → `LittlebombEntity`，BombAero 按 NORMAL 阻力。所以 `NordenRackGeometry.spawn`（`resolveBombDropQuiet`）与求解器的逐 tick 流程对得上。
- 未改、但需留意：方块自己的红石投放（`LittilebombblockBlock.drop`）出生点是船坞坐标、方块下 2 格，没换算到世界，初速却按世界舰速给（`finishDrop`）。在船上用红石投可能飞偏，求解器不模拟这条路径。瞄准器不走它；要不要修由用户/整合线定。
- 验证：求解器未改，离线测试结果同 R11。MC 侧只做 javac 解析；编译未跑；游戏未验。游戏内看：船上放几个 `littilebombblock`，进瞄准器后存弹数是否包含它们、左键能否逐个投出、炸点是否落在十字线 3 格内（看 diag 日志）。

## R13（11-05 用户："GPT又做了几个挂架和炸弹 你找一下然后主动适配一下诺顿瞄准器"）
- 找到的新挂架和炸弹（GPT ART-INT-1/2 与特殊弹，`munitions/kg`）：
  - 单挂架 `KgLoadedRackBlock`、大型六发弹舱 `KgBayBlock`（4×5×6 多方块）。
  - 10 个弹种：KG110/240/540/870 普通（kind 23），燃烧 250/500/1000（kind 25），集束 250/500/1000（kind 24）。
- 已由 GPT 接好、核对无误：
  - `LaserPodRackScan.classify` 按 `type.rackKind` 给出 kind。
  - `LaserPodRackScan.fire` 走 `KgDrop.fire`。
  - `NordenRackGeometry.spawn` 走 `KgDrop.nextSpawn`：单挂架等同 `resolveBombDropQuiet`，弹舱取下一发的槽位中心。
  - 弹体 `KgBombtansheEntity`、`KgFireBombtansheEntity`、`KgClusterBombtansheEntity` 继承面包普通/燃烧/集束弹，BombAero NORMAL 阻力；集束同样第 30 tick 开舱。
  - 投放仍是 `tagBombDrop` → `finishDrop`。
- 还没适配、本轮补上的：
  1. **集束**：诺顿瞄准器原先不认 kind 24，所以 KG 集束和面包集束都会被跳过。现在和 CCIP 一样用 `ccipDrag` / `ccipBurstAge`。集束罐还没落地就开舱时，十字线压在空中开舱点，量化误差也按开舱点算。HUD 写"集束：十字线 = 空中开舱点"。子弹在开舱点那个高度引爆，不落地（`ClusterSubOps.scatter`）。
  2. **六发弹舱换位**：`KgDrop.dropBay` 在一发投出后 20 tick 内拒绝再投（nextFireTick）。原先连投间隔小于 20 时，第二发会失败，整串连投就结束了。
     - 现在先投别的挂架；只剩在换位的弹舱时就等它就绪，不结束连投。
     - 手动投弹的按键留到弹舱就绪后才执行。
     - HUD 写"弹舱换位中，稍候再投"；CCIP 准星旁显示琥珀色 WAIT。
     - 新增 `KgDrop.cycling`，只读已有 BE。
  3. **弹种名**：显示 KG 型号，例如"240KG 航弹·普通""500KG 集束航弹 ×6·普通"，原先是通用的"航空炸弹"。
- 核对过、不需要改：弹舱上层的弹出生在弹舱结构里，按 `SLOT_Y` 3.94 和出膛速度算，第 8 tick 已落到弹舱底下约 0.7 格，出膛 noclip 不会被 `occupyingLaunchShip` 延长。前提是弹舱下面没有机身方块；有的话和其它装在机身里的挂架同一个风险（第 7 段）。
- 协议：bombsight 3→4。包格式不变；新增标志 `NordenSolutionPacket.BURST=32` / `BAY_CYCLING=64`、`NordenCcipPacket.CYCLING=16`。主通道未动。
- 验证：
  - `test_norden_bombsight.py` 当前树 PASS 1260/1260（求解器未改，集束开舱点已在 H 项）。
  - GPT 的 `test_kg_bombs` 18/18、`test_kg_heavy_bombs` 14/14、`test_kg_bay_runtime` 1244、`test_special_bombs` 都通过。
  - `test_cluster_sub_ops` 要 `git show 4722ce01`，本容器是浅克隆、没有这个提交，没能跑；本轮没改 `ClusterSubOps`。
  - MC 侧只做 javac 解析；编译未跑；游戏未验。
- 游戏内看：
  - KG 单挂架和弹舱各投一次普通、燃烧、集束：普通和燃烧看炸点离十字线是否 ≤3 格；集束看开舱点是否在十字线上。
  - 只装一个六发弹舱时连投 4 发：应每 20 tick 投一发，投满 4 发不中断。

## R14（11-05：GPT `fix/cluster-impact-napalm-fx` 合入后，子弹落地才炸）
- 起因：GPT 的 `9cda7a5e` 把集束子弹改成服务端逻辑落体（`ClusterSubOps.advance`）。子弹从开舱点出发，带母弹速度，每 tick `vy = max(-4, vy-0.05)`，移动后水平 ×0.99，接触地面、船或水才引爆。R13 的十字线和 CCIP 准星还压在空中开舱点，跟实际炸点对不上了。
- 改：
  - 新增纯类 `munition/ClusterBombletKinematics`，子弹常数唯一来源；`ClusterSubOps` 改为引用它，值不变。
  - `NordenCcip.effect` / `bombletCentre`：开舱后接着算中间那枚子弹（偏移取均值 +0.7 格）落地，得到散布中心。
  - 瞄准器和 CCIP 都瞄这个散布中心，量化误差同样按它算。
  - HUD 文字：瞄准器写"集束：十字线 = 子弹落地散布中心"；CCIP 标签改为 CBU，散布圈按 GPT 的 `halfSpreadForRack`。
- 协议：bombsight 4→5。字段不变，`BURST` 的含义从"开舱点"改为"子弹落地散布中心"。
- 测试：
  - `test_norden_bombsight` 1260/1260。H 项集束改为对照逐 tick 子弹参考（照 `ClusterSubOps.advance` 原文另写一份，不调求解器），max 0.0001 格。
  - 变异 22/22 KILLED，新增 3 条：瞄准开舱点（R13 旧行为）、子弹无水平阻尼、子弹从开舱点起算而非平均高度。
  - GPT 回归：`test_cluster_sub_ops` 68 断言 PASS（只在它的源文件表里加了新常数类）、`test_napalm_fx`、`test_special_bombs`、`test_kg_bombs` 18/18、`test_kg_heavy_bombs` 14/14、`test_kg_bay_runtime` 1244 都通过。
  - MC 侧只做 javac 解析；编译未跑；游戏未验。
- 演示页已同步：集束现在显示子弹落地和散布中心。

## CLU-1（11-05 用户："GPT做的集束炸弹 他没法调散落高度导致子炸弹散落范围有限"；"玩家能在投弹镜里面调就行"）
- 原因：集束罐只认一条定时规则，投出后 30 个实体 tick 开舱（`ClusterSubOps.tickAirburst`），与离地高度无关。子弹散布是固定的正方形（`spreadFor(count)`），所以散落范围调不了。
- 设计（纯规则 `munition/ClusterHobFuze`，游戏和求解器共用一份）：
  - **档位**：瞄准器里按 **H** 循环，依次为定时（默认，原行为）、离地 50、100、200、400 格。HUD 左栏显示"集束开舱 离地 N 格 [H]"；当前挂架是集束时加显"散布半宽 约 N 格"。设置不存档，和连投设置一样。
  - **开舱规则**：设了高度的集束罐在 20 tick 后解除保险，之后第一个离地不超过设定值的 tick 开舱。离地高度用世界高度图 MOTION_BLOCKING，只读已加载区块；读不到地面时回退为 30 tick 定时。没设高度（所有非瞄准器投放、旧存档）保持 30 tick 定时，行为不变。
  - **散布随高度放大**：按高度开舱的罐，子弹沿各自偏移方向多出最多 0.35 格/tick 的外抛速度，中间那枚不抛。散布随下落时间增大，也就是随开舱高度增大。水平阻尼 0.99 把外抛距离封顶在 35 格，所以 500kg 罐的散布半宽最多约 45 格；子弹数不变，仍然落地才炸。
  - **写到弹上**：瞄准器投弹时，`NordenHobStamp` 在本次投放的窗口里，给刚生成的集束罐写可选键 `cl_hob`（新键；没有这个键 = 定时）。只有瞄准器投的弹会带，CCIP、红石等其它投放路径都不写。
  - **瞄准**：`NordenBallistics.onGround(..., burstAge, hob)` 按同一条规则求开舱点，再接 R14 的子弹散布中心，十字线压在那里；`NordenImpact.burst` 标记"是空中开舱"。散布半宽 = 基础半宽（`halfSpreadForRack`）+ `ClusterHobFuze.ejectReach`。
- 协议：bombsight 5→6。命令新增 `HOB_NEXT=7`；`NordenSolutionPacket` 末尾加 hob、spread 两个字段。主通道未动；无新 ID 或 SavedData。实体持久数据只新增一个可选键 `cl_hob`。
- GPT 文件改动（整合会话派给我的）：
  - `ClusterSubOps`：开舱改调 `ClusterHobFuze.opens`；`scatter` 加外抛参数，随机数调用顺序不变；默认分支与原来逐字等价。
  - 新增 `munitions/ClusterHobGround`，负责读高度图。
  - `test_cluster_sub_ops`：源文件表加 `ClusterHobFuze`，补 `ClusterHobGround` 桩，新增 2 条断言（按高度开舱会外抛子弹、子弹数不变）。
- 测试：
  - `test_norden_bombsight` 当前树 PASS 1372/1372。
  - 新增 H2 项（平地、丘陵 × 3 种投弹高度和速度 × 4 档 HOB）：
    - 开舱发生在第一次不高于设定值的 tick，前一 tick 高于设定值；
    - 预测开舱 tick 与实体一致；
    - 准星对散布中心 max 0.0001 格；
    - 预测散布半宽与边缘子弹实测相差 max 0.17 格；
    - 散布随 HOB 单调增大且不超过上限；
    - 低于设定高度投放时在第 20 tick 开舱；
    - 读不到地形时回退为 30 tick 开舱；
    - 不设高度时保持 30 tick 定时。
  - 变异共 27/27 KILLED，新增 5 条：去掉保险延时、用绝对高度代替离地、读不到地形不回退、求解器忽略 HOB、外抛无阻尼。`--legacy` 仍 FAIL。
  - `test_cluster_sub_ops` 70 断言 PASS（含旧代码对照）；napalm_fx、special_bombs、kg 18/18、kg heavy 14/14、kg bay 1244 都通过。
  - MC 侧只做 javac 解析；编译未跑；游戏未验。
- 游戏内看：
  - 瞄准器选集束挂架，按 H 切到"离地 200"，HUD 应显示散布半宽。
  - 在约 400 格高度投弹：集束罐应在离地约 200 格开舱，子弹落地范围明显大于定时开舱，十字线在散布中心附近。
  - 切回"定时"投弹，应与原来一样。
  - 用 CCIP 或红石投的集束不受影响。
