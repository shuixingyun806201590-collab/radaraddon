# 起落架：着陆不弹、收起无力、动画与物理同一几何

- 状态：离线仿真 164 项 + 资源/动画一致性 58 项通过；游戏待验（VW-1）
- 适用范围：`vehicle/wheel/`（WheelKind、GearSequencer、LandingGearPose、WheelBlockEntityBase）、`client/LandingGearRenderer`、`art/landing_gear/`；VS 2.3.0-beta.10、Create 0.5.1.j、GeckoLib 4.x；2026-10-26
- 检索词：起落架 收放 舱门 弹起 下沉率 侧风 偏航 地面防收锁 扭力臂 Create 应力 updateStressFor 起落架动画 骨骼
- 来源：[VW-1 任务卡](../../docs/ai/tasks/2026-10-26-landing-gear.md)；`tools/ai/test_landing_gear_sim.py`、`test_landing_gear_assets.py`

## 事实与根因
- 4.5 m/s 下沉、升力 0.85 W 时，回弹阻尼比 1.4 的支柱把飞机以 0.71 m/s 往上推（不离地但"飘"）；回弹阻尼比 2.8 + 回弹封顶 1.1 倍静载 → 0.39 m/s，主轮不离地。压缩阻尼比 0.55 时 4.5 m/s 峰值 2.76 g、压缩 46% 行程。
- 前三点式主轮在质心后：偏航 8° 接地会被轮胎侧力顺机头方向带偏约 11 m/8 s（无人修正），但航向自己对准运动方向，不打转；侧力从不超过 μ×法向。
- 收起（放下 <2%）不算接地；收放途中按画面同一几何（折叠角 + 缩短）接地，斜支柱只算轴向分量，中途触地被平稳顶起。
- Create `SmartBlockEntity.setRemoved` 是 final：解绑放 `invalidate()`；动态应力用 `KineticNetwork.updateStressFor(be, impact)` 并同步 `lastStressApplied`（javap 0.5.1.j 核对）。

## 修复与无效尝试
- 有效：按静载自动标定（2/20/120 t 指标完全一致）；地面防收锁（任一轮承重时收起指令不执行，收到一半又触地自动放下）；舱门先开后关的时序共用 `GearSequencer`（服务端物理 + 客户端动画）。
- 无效：enum switch 会生成 `$1` 合成类（违背顶层类约束，改 if / String switch）。
- 生成脚本遍历骨骼用列表（set 随哈希种子变）。

## 返修 R1（动画穿模/没连上/瞬移）
- 目测与单点 FK 都漏了：用 `art/landing_gear/animcheck.py` 逐帧 OBB 穿模 + 关节接触 + 单帧位移；舱体白名单只放真实接触件。
- 常识约束：放下后机轮压缩会顶进舱，舱门不能关；转向轮扫过的范围不能挂门；收起占位只给一格就要缩短支柱；两节作动筒伸缩比 <2；客户端同步只纠偏不硬跳；显示减震限速。
- 收放途中物理与画面必须同一几何（折叠角 + 缩短量），否则中途触地画面轮子悬空或陷地。

## 下次如何验证
`python tools/ai/test_landing_gear_sim.py --verbose`、`python tools/ai/test_landing_gear_assets.py`、`python art/landing_gear/build.py --check`；游戏内按任务卡第 4 段游戏检查项（双端同 jar、专用服）。

## 定位入口
`WheelVehicleSolver.step`（收起/途中接地、刹车/驱动）、`GearSequencer.step`、`WheelBlockEntityBase.serverWheelTick/refreshStress`、`LandingGearPose.of`、`art/landing_gear/geometry.py`。
