# 起落架：着陆不弹、收起无力、动画与物理同一几何

- 状态：仿真 302 项 + 资源/动画检查通过；游戏待验（VW-1 R1–R6、VW-2）
- 适用范围：`vehicle/wheel/`、`client/LandingGearRenderer`、`art/landing_gear/`；VS 2.3.0-beta.10、Create 0.5.1.j、GeckoLib 4.x；2026-10-27
- 检索词：起落架 半砖 平收 支柱加长 大轮 摇臂 半埋 轮距 侧翻 舱门 弹起 侧风 地面防收锁 扭力臂 Create 应力 起落架动画 骨骼
- 来源：[VW-1](../../docs/ai/tasks/2026-10-26-landing-gear.md)、[VW-2](../../docs/ai/tasks/2026-10-27-big-wheel-gear.md) 任务卡；`test_landing_gear_sim.py`、`test_landing_gear_assets.py`

## 事实与根因
- 4.5 m/s 下沉：回弹阻尼比 1.4 上抛 0.71 m/s（飘）；2.8 + 回弹封顶 1.1 倍静载 → 0.39 m/s。压缩阻尼比 0.55：峰值 2.76 g、压缩 46%。
- Create `setRemoved` 是 final：解绑放 `invalidate()`；动态应力 `KineticNetwork.updateStressFor` 并同步 `lastStressApplied`。

## 修复与无效尝试
- 有效：按静载自动标定（2/20/120 t 一致）；地面防收锁（承重时不收，收到一半触地自动放下）；舱门时序共用 `GearSequencer`（服务端 + 客户端）。
- 无效：enum switch 生成 `$1` 合成类（改 if）；生成脚本遍历骨骼用列表不用 set。

## 返修 R1（动画穿模/没连上/瞬移）
- 目测与单点 FK 都漏了：`animcheck.py` 逐帧 OBB 穿模 + 关节接触 + 单帧位移。
- 常识：放下后舱门不能关；转向轮扫过处不挂门；收起只占一格要缩短支柱；同步只纠偏不硬跳。
- 收放途中物理与画面同一几何（折叠角 + 缩短量）。

## R2/R3 半砖平收、支柱加长
- 半砖行程 0.8 m：4.5 m/s 峰值 3.86 g（主轮 2.76 g），短行程必然更硬。
- 支柱加长只平移油气柱，着陆指标不变；但**半轮距 < 重心离地高会侧风接地侧翻抬轮**（4 m 轮距 +2 格 9.4°；8 m 1.5°）。
- 撑杆用骨骼 Y 缩放：FK/animcheck/网页都要支持 scale；缩到 1e-4 的骨骼按"不存在"查穿模。
- 收起占位靠时序（先缩回再折叠，`StrutExtender`）；前轮舱门内翻会扫到耳轴下 >2.3 px 粗的件。

- 重型：转向架反转保持水平，收起时与支柱平行，居中串列轮必压支柱→支柱放轮子一侧（别改轮数）。轮子只许碰轴。
- VW-2 大轮：1.4 格轮一格装不下 → 半埋；挂点降到 3.5 px，任意滚转角轮顶 ≤16（八角外接 1.083 r）。摇臂角要反给机轮（否则瞬移）；轴走圆弧，瞬移上限 ÷ cos θ。站高 0.5 m → 轮距 ≥5 m、满刹点头 3.03°。

## 下次如何验证
`test_landing_gear_sim.py --verbose`、`test_landing_gear_assets.py`、`art/landing_gear/build.py --check`、`art/emals/build.py --check`；游戏内按任务卡第 4 段（双端同 jar、专用服）。

## 定位入口
`WheelVehicleSolver.step`、`GearSequencer.step`、`WheelBlockEntityBase.serverWheelTick`、`LandingGearPose.of / armAngle`、`geometry.py build_big`。
