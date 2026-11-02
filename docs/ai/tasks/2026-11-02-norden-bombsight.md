# NB-1 诺顿投弹瞄准器：真实逐 tick 弹道 + 稳定瞄准镜 + 同步自动投放

> 给执行者：这张卡就是提示词。第 3 段架构已定；第 4 段验收由审查者逐条核对，不许删改。

- 状态：进行中（R1：纯求解器 + 离线测试已推；游戏内接入代码已写，编译未跑）
- 来源：用户 11-02"做一下诺顿投弹器，这个稍微有点点难，主要是要计算弹道之类的"
- 执行：Claude Opus 5.5 / 高（本会话 `session_01AcTM7PMXnR1Xj1fqyzkUuH`）；允许替代：无
- 准入：推送 GitHub；本机 compileJava / 进游戏由整合线构建负责人做（本容器无 libs）
- 审查：整合会话 `session_01SwoeVDMmcxhb1tnsJRg9fP`（审查与合并）；专责验收：GPT 6 Astra（弹道/气动部分，按 ROSTER 第 4 条）
- 构建负责人：合并整合线后 Grok 4.6（本卡不跑 reobfJar、不部署）
- 基线：`integrate-20261014@e8cd7993`｜分支名：`feat/norden-bombsight`｜源码提交：见第 5 段
- 部署：本卡不部署 ｜ 合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查 [技术卡索引](../../工作经验/tech/INDEX.md)，无命中（TK-001 是爆心坐标，不涉投弹弹道）；经验：[BA-01 炸弹气动](2026-10-23-bomb-aero.md)、[重弹](2026-10-25-heavy-bombs-ingame.md)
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
- 认的弹（用户定，见第 7 段问题 2）：默认只认非制导自由落体：普通 23、中型 26/29、高阻 27、小炸弹 44、燃烧 25、毒气 45、核航弹 22、FAB-3000/9000（kind 23 重弹挂架，LOW 阻力）。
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

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增静态状态在停服/换存档时清理
- [ ] 协议 / 存档键 / 注册 ID：未改 ｜ 改了（写明）
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-* HEAD`）
- [ ] 没有违反相关技术卡的不变量

## 6 结果（执行者填）
（见下次更新）

## 7 风险与未知 / 待用户定
- 问题 1（解算模式）：辅助（准，靠 VS 真速度）/ 硬核（靠同步测速）/ 可切换默认辅助。
- 问题 2（弹种）：只认无制导；集束/布雷是否认（只能瞄开舱前母弹）；JDAM/钻地/GBU-57 是否按自由落体允许。
- 问题 3（连投）：是否要连投/间隔投。
- 问题 4（机型/速度）：是否限定螺旋桨/低速飞机。tick 量化误差 = 半个 tick 的落点移动 ≈ 地速/40：45 格/s ≈ 1.1 格，80 ≈ 2 格，220 ≈ 5.5 格。
- 风险：目标超出加载区块（客户端渲染距离/服务端视距）就看不到也测不了高；80 格/s、离地 200 格时投弹点前方约 600 格，常见 12 区块视距不够 → 实测建议低慢或加大视距。
- 风险：挂架若嵌在机身体素里，`occupyingLaunchShip` 会延长 noclip（多吃 0.05/tick 并被推离），求解器假设挂架在机身外；实测若偏短先查挂架位置。
- 风险：弹药运行时原型（`/radar_munition prototype_on`）接管的弹不走 BombAero，开原型时解算无效（HUD 显示"原型弹道"不允许自动投）。
- 风险：VS 实体拖拽（entity dragging）若作用到刚出膛的弹，初速会偏；离线模型不含，实测看第 4 条日志。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
