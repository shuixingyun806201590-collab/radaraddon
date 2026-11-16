# 巨型履带：放置、爬坡、真实地形里开不动

- 状态：离线仿真 / 编译已过；游戏待验
- 适用范围：`vehicle/wheel/Giant*`、`TrackFoliage`、`TrackCrushPlan.fell`、`TrackCrush.restore`、VS2 2.3.0-beta.10；2026-11-16
- 检索词：巨型履带 树叶 树冠 推土 原木 残桩 碾压 恢复车速 棘轮 真实地形 硬度 float 预览框 台阶 悬挂动画
- 来源：[GT-1](../../docs/ai/tasks/2026-11-12-track-giant.md) §7–§8；普通履带 → [履带](tracks.md)

## 事实与根因
- R2 悬挂动画卡：渲染器直接读同步来的 `visComp`（只在收到批量视觉包那 tick 变）→ 用 `renderCompression(partial)`；新车轮类画面别直接读 vis* 字段。
- R3 1 格台阶上不去：负重轮方块底贴地、端轮最下排底在 1 格高，VS 按整格碰撞，台阶顶在方块面上 → 这些格在 VS 里当空气（`GiantKind.noShipCollision`）。
- R3 预览框 ≠ 实际：VS `MixinBlockItem` 放方块时把玩家临时换到船坐标，`getStateForPlacement` 是船坐标朝向 → 多格方块在 `place()` 里按船坐标定朝向；预览同一函数。
- 真实地形（11-16，原版 1.20.1 server.jar 生成世界，6 个群系条带，碰撞 / 硬度 / 方块实体从原版类读，生产求解器开 728 t 车）：
  - 树叶卡死：树冠连片，沿车头层数远超碾压厚度上限整段不拆；车停时车体正面不采样（要 > `SPEED_MIN`），贴着树叶起步推不动；甲板从下面顶进树冠没有正面；车轮把低处树叶当地面爬上去翻车。
  - 硬度是 float：树叶 0.2f 转 double = 0.2000000030，阈值写 0.2 一格都不拆（离线全线 0 格）。比较 float 硬度要留余量。
  - 原木碾断一截后上面悬空 / 甲板下两履带间的残桩顶死车。
  - 碾压恢复车速是棘轮：按接触点速度算 Δv、加到质心，车身转动时接触点慢于质心 → 次次补，森林里 5 → 13 m/s 后翻车。

## 修复与无效尝试
- `TrackFoliage`（只给巨型履带车）：硬度 ≤ 0.25、非地形、无方块实体的实心软方块，落在车身盒（各边 0.4）或运动方向前方 4.5 + 0.3 v（≤ 8 m）里直接拆，不看速度 / 厚度；船形没方块 / 世界外框 > 131072 格不扫（防主线程扫一大片）。
- 巨型碾压 `fell`：拆一列后同硬度上下连续格一并拆（各 ≤ 32，仍过 `eligible`）。
- 4 参 `TrackCrush.restore`：用质心沿车头速度把 Δv 封顶到目标（3 参保留）。
- 结果：6 条带合计改前 18 m → 改后 743 m；棘轮变体复现超速（超 2.5 m/s、最高 11.3）。
- 无效：外形 caps 全 0（纯硬底）当主支撑 → 一侧全靠硬接触时 3 Hz 弹跳；离线 VS 碰撞用罚函数太软（方块角插进台阶照样过）→ 刚性冲量 + 偏置 ≤ 0.5 m/s；起步点在坡上直接翻 → 平面拟合 + 坡度 ≤ 25°。
- 未解决：两履带间甲板高的原木仍顶住；陡坡（崖 11–13 m、50°）翻车；草甸一处车轮硬接触碾压后弹射（0.1 s 5 → 11 m/s）；平原条带无起步点。离线 VS 碰撞是近似。

## 下次如何验证
`test_track_giant_terrain.py`（真实地形，资产在 `tools/ai/giant-terrain/`，重生成步骤见 `extract.py`）、`test_track_giant.py`、`test_track_giant_sim.py`、`test_track_crush.py`；游戏内开进森林看树叶 / 原木 / 车速。

## 定位入口
`TrackFoliage.cells`、`TrackHullSampler.tick`（推土钩子）、`TrackCrushPlan.fell`、`TrackCrushService.restore`、`GiantShoe`、`GiantSnap`、`GiantPlacement`。
