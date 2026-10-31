# 车轮爆胎 / 打飞 / 扳手修理（WD-1）

- 状态：离线已验（编译 / 仿真 / 契约）；游戏待验
- 适用范围：`WheelDamage` / `WheelRepair` / `WheelArmor` / `WheelDamageFx` / `client.WheelHitFx`、`WheelVehicleSolver` 爆胎分支、九处炮弹 / 爆炸钩子；2026-10-31
- 检索词：车轮 轮胎 起落架 爆胎 打飞 修理 扳手 穿甲 钩子 协议6 goneAtTick
- 来源：[WD-1](../../docs/ai/tasks/2026-10-31-wheel-damage.md)；`test_wheel_damage.py`；调校 / 下移见 [TU-1](wheel-tune.md)

## 事实
- 原来 13 种车轮方块没有任何防护：CBC 穿甲 / 局部伤害 / 爆炸 / RCWS 当普通方块拆；全部防护只认 `TrackBlock` 或 `track_*` 注册名。
- 滚阻只在"不驱动不刹车"分支：爆胎拖拽要叠在三个分支之外，否则四驱车爆胎不跑偏。
- 四轮车超静定：爆胎那角只降约 0.75 × 理论值，门按"爆胎轮轮心离地 = FLAT_RADIUS · r"量。
- 打飞即时翻转（履带要等排尾格下一 tick）：记 `goneAtTick`，当 tick 仍保护，不然同一发把支柱也拆。
- `MPBD` 只按注册名放名单会让打飞后的支柱永远打不掉 → 名单命中后反射 `wheelProtected`，失败按保护。
- GeckoLib 骨骼变换是 平移 → 旋转 → 缩放，轮骨骼每帧滚转：压扁要在 `renderRecursively` 进入前绕 pivot 在父系缩放（起落架现用）。

## 教训
- 整只轮子压扁连轮毂也扁（用户否决）→ 汽车胎改钢圈 / 胶皮两套骨骼：钢圈不变形跟转、胶皮不转平底（B2）。
- 非正多边形外形用"每条边一块、外面贴边、往里伸"拼：相邻块只在顶点重叠（内角 > 90° 不缺口），过轮心长块截短会出锯齿底。
- 摩擦椭圆快路径照卡改成 `gripLat == gripLon` 会红履带字面契约：没爆胎保留原式、只在爆胎分支用新判断（数值同）。
- 物理新门的台架用字面位（32）置爆胎，旧码忽略该位 → 门在旧码上真红，不只编译失败。

## 验证
`test_wheel_damage.py`；`test_vs_wheel_sim` / `test_car_tire_sim` / `test_landing_gear_sim` 爆胎场景；全部车轮类仿真与基线逐行同；游戏内按 WD-1 卡第 4 段末。
