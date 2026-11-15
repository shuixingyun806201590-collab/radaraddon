# 履带：转向、环带、防穿模

- 状态：离线仿真 / 资源检查已过；游戏待验
- 适用范围：`vehicle/wheel/Track*`、`WheelGround`（接地外形）、`WheelVehicleSolver.trackDrive`、`client.Track*`；Create 0.5.1.j、GeckoLib 4.7；2026-10-28
- 检索词：履带 坦克 原地转向 环带 诱导轮 越障 急刹 履带印 穿模 爬坡 接地外形 雪层 扭杆 液气 硬接触
- 来源：[TR-1](../../docs/ai/tasks/2026-10-28-tracks.md)、[TR-2](../../docs/ai/tasks/2026-10-28-tracks-tr2.md)、[TR-3](../../docs/ai/tasks/2026-10-28-tracks-tr3.md)；TR-4 → [断履带](track-damage.md)；TR-5 → [环带几何](track-loop.md) / [断带链条](track-unwind.md)；TR-6 H → [硬接触](track-hard-contact.md) / [打飞 / 板平衡](track-wheel-kick.md)；M1 → [扭杆画面](track-torsion-render.md)

## 事实与根因
- 原驱动力 = 车重 × 加速度 × 速度差：原地转向 5 s 只转 0.29 rad。Create 沿排传动：覆盖 `addPropagationLocations` + `propagateRotationTo`。
- 每格各画一段履带，格界接不上；要改端轮形状必须整排一起算（TR-2 环带）。
- TR-3：一格只有格中心一个小圆 → 格界 0.4 m 高的方块角直接穿进履带；0.25 m 采样线性插值把方块竖边变斜边，平段在边上陷 0.1 m；
  画面减震封顶 0.75 行程又陷 7–10 cm。驱动合力按设定加速度封顶，默认 2 m/s² 上不了 1 格台阶（31° 虚拟坡要 5.2）。1 层雪碰撞为空，印画到雪底下。

## 修复与反例
- 有效：履带格按 μ × 载荷 × 速度差跟目标地速，合力再按加速度封顶 + 坡度阻力（重力沿车头 + 能爬的面上法向后推，墙面不算）。
- 有效（TR-2）：整排圆求凸包环带，排尾格把 `link` 骨骼在 `renderRecursively` 里重复画；Python / Java / JS 同式，用 `sqrt` 不用 `hypot`。
- 有效（TR-3）：`WheelGround.withShoe` 接地外形（每格 ±7.5 px 两圆 + 端轮，插值圆 = 凸包），画面环带同一组圆；只对可爬落差膨胀采样一个间距。
- 有效（TR-3 扭杆）：摆臂骨骼转到指向轮心 + 沿臂拉伸，轮心竖直走（同物理）；枢轴随液气平移、臂只随减震摆。
- 无效：接地点取最近一个圆（两端跳、停车抖）；不分面平均法线 / 全部落差都膨胀 / 墙面也补力（重型默认顶上 1.5 格墙）；
  船体固定的扭杆枢轴（液气 + 减震 11 px 里露出环带），臂长过半格（相邻格叠）。
- 放弃：3 格宽深沟当越障演示；重型端轮往里收（会碰）→ dz 下限 0。
- RB-1 R1（11-14，AI 坦克窄处原地转向卡死 / AI 汽车隧道里顶墙脱困不了）：反转刹车按**接地点**纵向速度判，原地转向时车头车尾的格被车身转动
  带出纵向速度，被当成"反着走"一直刹 → `test_ground_chain w_sector_c6` 原地转 162 次只走 32 m 放弃（撤掉 RB-1 就到）；改成**车身平动**速度在这只轮子
  朝向上的分量 → 28 次转到。汽车也吃反转刹车时顶墙后倒车被刹住、`car_w_tunnel` 放弃 → 只给履带（用户 11-10 说的就是履带）。
  证据：同一棵树上撤掉 / 恢复 RB-1 逐场对比（确定性，无墙钟预算的场景）。注意：GV-9 合成场景（`ledge` 等）寻路有 1 ms / tick 墙钟预算，机器忙时结果会变，
  只凭一次全量失败不能定成回归。
- GT-1 R2（11-14，巨型履带悬挂动画一卡一卡）：渲染器直接读同步来的 `visComp`（只在收到批量视觉包那一 tick 变）→ 用基类客户端平滑 + 帧间插值的
  `renderCompression(partial)`（普通车轮本来就这样）；新车轮类画面别再直接读 vis* 字段。
- GT-1 R3（11-15，巨型履带 1 格台阶上不去）：负重轮方块底贴地、端轮最下排底在 1 格高，VS 按整格碰撞（无半格），台阶顶在方块面上
  → 这些格在 VS 里当空气（`GiantKind.noShipCollision`），原版实体碰撞不变。运行待验。
- GT-1 R3（11-15，巨型部件预览框≠实际位置）：VS `MixinBlockItem` 放方块时把玩家临时换到船坐标，`getStateForPlacement` 是船坐标朝向，
  `place()` 外 / 客户端是世界朝向 → 多格方块在 `place()` 里自己按船坐标定朝向、覆盖上下文放；预览同一函数。
- GT-1 R3 补：外形 caps 全 0（纯硬底）不能当主要支撑（硬接触只兜底，一侧全靠它时 3 Hz 弹跳）→ caps = 静载压缩，弹簧照常出力。
  离线仿真的 VS 方块碰撞要按刚性墙（冲量）：罚函数太软，方块角插进台阶照样过，复现不出卡住。

## 验证
`test_track_sim.py --verbose`（`kerb/step1d/pit/ramp30` 为 TR-3）、`test_track_assets.py`、`art/track/animcheck.py`；改求解器 / WheelGround 后跑全部车轮类仿真。游戏内按 TR-3 卡第 6 段。

## 定位
`TrackPose.shoe/endLift/suspMax`、`TrackLoop`、`WheelGround.contact(…forward…)`、`WheelVehicleSolver.trackDrive`、`TrackRenderer.layoutLoop`、`TrackEffects.mark/surface`、`art/track/geometry.py`。
