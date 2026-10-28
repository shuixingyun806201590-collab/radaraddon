# 履带：滑移转向按抓地力驱动；整圈履带由排尾格画凸包环带

- 状态：离线仿真 / 资源检查已过；游戏待验
- 适用范围：`vehicle/wheel/Track*`、`WheelVehicleSolver.trackDrive`、`client.Track*`；Create 0.5.1.j、GeckoLib 4.7；2026-10-28
- 检索词：履带 坦克 原地转向 滑移转向 履带板 整圈 环带 诱导轮 马克 越障 急刹 抱死 履带印 扬尘
- 来源：[TR-1](../../docs/ai/tasks/2026-10-28-tracks.md)、[TR-2](../../docs/ai/tasks/2026-10-28-tracks-tr2.md)；`test_track_sim.py`、`test_track_assets.py`、`art/track/animcheck.py`

## 事实与根因
- 原驱动力 = 车重 × 加速度 × 速度差，两侧反向时偏航力矩只有 m·a·W/2：原地转向 5 s 只转 0.29 rad。
- Create 沿排传动：覆盖 `addPropagationLocations` + `propagateRotationTo`（比 1）。
- 每格各画一段履带：减震不同 / 端轮挪动时格界接不上（R1 只能把端格上段藏 4 px）；要改端轮形状必须整排一起算。
- 台阶辅助全局 1 格，探针只看挂点上方 1 格；离线台架车体碰地一律竖直顶起，撞墙会被弹飞。

## 修复与无效尝试
- 有效：履带格按 μ × 载荷 × 速度差跟目标地速，合力再按玩家加速度封顶 → 原地转向达运动学 87%；侧向抓地 0.6 + 摩擦椭圆。其他种类原式不变。
- 有效（TR-2）：整排圆（端轮 / 接地圆 / 负重轮）求凸包环带，包裹法并列取最远，块数按静载环长取整、相位从排中线下段量；排尾格把唯一 `link` 骨骼
  在 `renderRecursively` 里重复画 N 次，渲染框盖整排。Python / Java / JS 同式，距离用 `sqrt` 不用 `hypot` 才能逐值核对。
- 有效（TR-2）：越障 = 端轮中心离地 × 0.9（1–2 格），`WheelGround.sample` 加 stepMax 重载、原方法转调默认；满刹停不住 → 动摩擦 0.85、画面履带停转。
- 有效：离线台架车体按方块碰地（离墙面比竖直穿深近就水平推开）后，墙 / 沟场景才可信。
- 放弃：3 格宽 1.75 格深沟当越障演示——车身部分搭在沟上，结果取决于车长（轻型马克被车体前沿卡住、重型默认靠车长搭过去）；改成比车长宽的沟。
- 放弃：重型端轮往里收（两格时诱导轮碰主动轮 2 px）→ dz 下限 0。R2：转 45° 的多边形上画像素圈出星形纹 → 圆件纯色叠层。

## 下次如何验证
`test_track_sim.py --verbose`（261 门）、`test_track_assets.py`（151 项）、`art/track/animcheck.py`（约 100 s）；改求解器 / WheelGround 后跑全部车轮类仿真。游戏内按 TR-2 卡第 6 段。

## 定位入口
`TrackLoop`、`TrackPose`、`TrackRenderer.layoutLoop/renderRecursively`、`TrackAdjust`、`TrackEffects`、`WheelVehicleSolver`（`trackDrive`、`TRACK_KINETIC`）、`art/track/geometry.py`。
