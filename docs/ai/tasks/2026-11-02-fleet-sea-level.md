# FSL-1 舰载反舰弹离目标 100+ 格入海

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：紧急 bug（服务端日志 11-02，部署 a9742c93：`[fleet-burst]` 70 次结束约 12 次 y=47–60、附近无船）
- 执行：Claude Opus 5.5（执行会话）；允许替代：无
- 准入：能推 GitHub；容器无游戏库，不跑 compileJava/reobfJar（编译由另一 AI 补）
- 审查：整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP；专责验收：无
- 基线：integrate-20261014@c26ca5f8 ｜分支名：fix/fleet-sea-level
- 部署：本卡不部署；不合整合线、不开 PR
- 相关技术卡：[TK-002](../../../工作经验/tech/TK-002-fleet-guidance-altitude.md)（地形不变量本卡修订）、[TK-008](../../../工作经验/tech/TK-008-game-scale-speeds.md)
- 不许碰：Registry ID、NBT 键（含 `FleetTerrainAt/Slope/Unknown` 缓存键）、网络协议、射程常数、防空/空空逻辑、制导律

## 1 目标与玩家可见结果
雷达锁船的 Oniks/Kh-32/鱼叉等舰载/挂架反舰弹在到达目标前不进水；不再爬到 y=200+ 再在目标头顶近乎垂直俯冲过靶。目标在高处（悬空船 y≈122–160）时仍能爬到目标高度命中。

## 2 已证事实（文件:行号）
- 日志：ONIKS age=176 结束于 (13769.4,54.6,10884.2)；同刻 `[MissileRadarAim]` pos y=232.58、aim (13679.87 81.29 10769.88)、center z=10750 → 弹沿 +z 已越过目标中心约 134 格、比中心低 25 格：是**高空过靶后入海**，不是到达前下沉。KH32 age=47/90 同型。
- `fleet/FleetTerrainCourse.scan`（基线 :21）：`if(unknown)slope=Math.max(slope,.25);` —— 前方 96–192 格只要有一列 `getChunkNow==null`（`FleetTerrainAvoidance:22`），就强制 0.25 爬升，且与当前高度无关、没有上限。
- 前瞻范围 `min(192,max(96,speed*50))`；2.5x 世界速度下 Oniks 14 b/t、Kh-32 22.5 b/t → 总是 192 格。区块只在玩家视距和跟飞票（`MissileChaseChunkSupport.RADIUS=4`，±64 格且需客户端心跳）内加载，所以远离玩家的航段几乎全程"未知"。
- `FleetTerrainAvoidance.course`：`remaining<=24` 才返回直线；之前一直被 0.25 下限顶着爬 → 到 24 格时高出目标 150+ 格。转弯半径 v²/g：Oniks 280²/120≈650 格、Kh-32 450²/145≈1400 格，根本拉不下来 → `SurfacePass` 判 MISSED → `FlightPublisher.hold` 沿下坠速度飞 → 目标后方 100+ 格入海。
- 旧回归 `test_fleet_flight.py` 不用 `MissileFlightScale.WORLD_DEFAULT`（1x 速度）、地形全已知，所以从未暴露。
- TK-002 不变量"未知不当空气"保持；本卡改的是"未知 = 无上限爬升"。

## 3 设计（定死）
- `fleet/FleetTerrainCourse`（顶层类，纯函数）：新增 `scan(...,double targetY,FleetTerrainSampler)`；旧 8 参重载委托 `targetY=NaN`。
  - 已知列：原公式不变（h+8 净空，斜率 ≤0.9）。
  - 未知列 = 有界隆起：高度 `max(已知最高列, 海面64)+UNKNOWN_RISE(24)`，同公式求爬升，斜率上限 `UNKNOWN_SLOPE=.25`（不超过旧值）。弹已高于该隆起就不再要求爬升。
  - 下滑让步：目标更低时，离目标水平距离 `< (y-targetY)/GLIDE_TAN(.14,8°) + PITCH_RUN(1.5)*speed²` 的未知列不再托高；已知地形始终生效。
- `fleet/FleetTerrainAvoidance`：调用改传 `target.y`；缓存键与 `getChunkNow` 只读不变，不加载区块。
- 存档/网络：无变化。明确不做：不改 SurfacePass/MISSED、不改 hold、不改结构 g/射程/速度、不改防空类（防空弹本来不走地形）。

## 4 验收（不许删改）
- 世界尺度（2.5x 速度/2x 加速）+ 目标 96 格外/弹 64 格外未加载：8 种反舰弹 × 射程 400/800/1500/2500 × 目标 y 75/80/122/160 × 加载/未加载 共 256 例 → 全部在 6 格（生产 he_anchor_proximity 半径）内命中，命中前最低 y≥63 → `tools/ai/test_fleet_sea_level.py`。
- 旧代码失败：变异"10-16 固定 .25 未知下限"→ 69/256 失败；"无下滑让步"13、"无速度拉起距离"10 → 同测试。
- 正例：`test_fleet_flight.py`（1x 全弹种、山坡、移动目标、未知地形 ≥0.25、末 24 格不扫描、MISSED 不复活）仍过。
- 游戏内检查（交整合）：海上锁 TAOV 船发射 Oniks/Kh-32，`[MissileRadarAim]` pos y 不再 >150；`[fleet-burst]` 不再出现 shipAt=0 且 y<63 的结束；悬空船（center y>110）仍能命中；山区（未加载远山）是否撞山见第 7 段。

## 5 自检
- [x] 已推送：fix/fleet-sea-level@8fff70de（本行补记在后续提交）
- [ ] 编译通过：**未跑**（容器无游戏库）；javac 桩编译 FleetTerrainCourse/Avoidance 通过（test_fleet_sea_level、test_fleet_flight 编译生产 FleetTerrainCourse）
- [x] 相关测试：test_fleet_sea_level 256/256+3 变异杀；test_fleet_flight PASS；test_game_scale_missiles PASS（322708）；test_named_aam_damage 0 failing；test_rack_launch_seat PASS；test_new_fleet_weapons 111/0；test_fleet_stages PASS（修了桩文件表缺 FleetRackKinds/S25OPhysics，基线即失败）
- [x] 回归测试在旧代码上失败（变异 1 = 基线代码，69/256）
- [x] 无吞异常；无新增静态状态
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 预先失败照实写：`test_fleet_guidance.py` 基线即编译失败（桩缺 S25OPhysics/FleetRackKinds/aam 包），本卡未修；`test_fleet_runtime.py` 依赖 Windows gradle 缓存，容器不能跑

## 6 结果
- 改动：`FleetTerrainCourse`（有界未知隆起+下滑让步）、`FleetTerrainAvoidance`（传 target.y）、新测试、`test_fleet_stages` 桩表。
- 编译未跑 ｜ 离线仿真通过 ｜ 游戏待验。

## 7 风险与未知
- 山区：未加载列现在按"已知最高列+24"估计，远处未加载的高山（>24 格高于视野内地形）可能撞山；旧代码靠无限爬升"碰巧"越过。舰载反舰弹主要海上用，待审查定是否接受或改为 `UNKNOWN_RISE` 更大值。
- 空中目标：日志中 1329 有时 center y≈122、aabb 8x13x90（疑似悬空/飞行状态）。仿真目标 y=160 仍能命中，本卡**不**建议禁止反舰弹锁悬空船；是否限制纯空中目标交审查决定（无依据删功能）。
- 过靶后 hold 仍会入海：本卡只修"不该过靶"。若审查要求 MISSED 后自毁/保高，另开卡。
- PITCH_RUN/GLIDE_TAN 为仿真调出值（.2126/.75 时仍有 10/2 例失败），依赖当前结构 g；改 FleetRound 加速度须重跑本测试。

## 8 审查结论（审查者填）
