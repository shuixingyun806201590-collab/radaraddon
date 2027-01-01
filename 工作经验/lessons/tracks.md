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
- GT-1 巨型履带（悬挂动画、台阶、预览框、纯硬底、真实地形树叶 / 残桩 / 车速棘轮）→ [巨型履带](track-giant.md)。

## 验证
`test_track_sim.py --verbose`（`kerb/step1d/pit/ramp30` 为 TR-3）、`test_track_assets.py`、`art/track/animcheck.py`；改求解器 / WheelGround 后跑全部车轮类仿真。游戏内按 TR-3 卡第 6 段。

## 定位
`TrackPose.shoe/endLift/suspMax`、`TrackLoop`、`WheelGround.contact(…forward…)`、`WheelVehicleSolver.trackDrive`、`TrackRenderer.layoutLoop`、`TrackEffects.mark/surface`、`art/track/geometry.py`。

## 2027-01-01 行进转向和车底碰撞

- 两侧目标若都远高于实测速度，纵向伺服会同向饱和。内侧对齐实速减差速且不越零。巨型档限推先按正向载荷减公共分量，不反转轻载轮。车组、座椅与车轮限推均有离线断言。
- 墙体候选队列在平地可能为空。活跃履带按船在主线程采样，每两刻查一次车底，并反变换脚点排除转角空区。命中冷却上限 4096 个，10 刻及停服回收。
- 独立混音器启动时读取传播倍率，运行增益另行淡入。追车镜头写入角度后再施加有界微震。

## 2027-01-01 本车乘员、网格与缓存

- integrate-cannon-1230@8a1bba202f39，基于已合城战的 bf66784ec。站立乘员不一定有挂载关系。先核本车甲板，再查本船已加载碰撞形状、舱壁和顶板。脚点离底超过 0.35 格才允许同速兜底，比较前把每刻位移换为每秒速度。前后与正下方保留原伤害门槛。
- 光影主画面只对原始不透明闭盒用透视剔除，镜像、特殊投影与阴影保留完整面。远景步进考虑近端、缩放和镜头倍率。普通轮件持续运动时直接提交，稳定四次才写顶点。80 机位六网格离线均值 35064 → 17469.8 个四边形。120 帧转镜、每帧两次绘制，顶点缓存写回 120 → 0。非实测帧耗。
- 退服、换世界和重载走 TrackEffects.clear。巨型主块凭清表代次重新登记，普通断带按原船号撤销，服务端按维度回收。退出时应标停声音实例，不能只移除映射。
- 巨型低速先查 TrackCrushScan.offer 和 offerHull 的入队门槛，再查判定端，两个入口和判定须一致。旧式等硬度扩展会提前吃掉上层，限制到连续树干。建筑留给[独立承重扫描](../../docs/ai/tasks/2027-01-01-track-collapse.md)，每次摘除前复查船体和保护，保守处理未知边界。
- 证据 D:/CodexBuilds/cannon-delivery/collapse-0101 下的 tests.txt、test_track_crush.txt、boxes.txt、compare.txt、cache.txt。Gradle 132 suites {'tests': 554, 'skipped': 0, 'failures': 0, 'errors': 0}。交包 3200FED9，未进游戏、未覆盖，需实车复测光影和帧耗。
