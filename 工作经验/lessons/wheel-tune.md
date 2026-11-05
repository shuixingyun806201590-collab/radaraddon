# 车轮调校数值框 / 汽车胎下移（TU-1）

- 状态：B 离线已验（编译 / 仿真 / 契约），游戏待验；A′（履带负重轮整组上下移）进行中
- 适用范围：`WheelTune` / `WheelTuneBehaviour`、`WheelSpec.tune`、`WheelVehicleSolver` 抓地 / 刹车 / 刚度、`CarTireBlockEntity.extensionNow`、`CarTirePose.dropPx`；2026-10-31
- 检索词：调校 数值框 ScrollValueBehaviour 抓地 刹车力 硬度 下移 抬高车身 extension 3m 上限
- 来源：[TU-1](../../docs/ai/tasks/2026-10-31-wheel-tune.md)；`test_wheel_tune.py`

## 事实
- 机械动力 0.5.1.j 数值框：服务端 `ValueSettingsPacket` 把 (行, 值) 交给**第一个**接受的 `ValueSettingsBehaviour`、不带是哪个框 → 一个方块实体只能放一个框，多项用面板多行；`ScrollValueRenderer` 只画 `ScrollValueBehaviour.TYPE`；`write` 固定写 `ScrollValue`（覆盖掉、写自己的键）。
- `SmartBlockEntity` 构造里就调 `addBehaviours`：子类字段（种类）还是 null，框位置只能静态，种类用到时再读。
- 面板格数固定（maxValue），装不下"不封顶"的量 → 那一项走扳手点。
- `WheelCommand.extension` 原按起落架 `STRUT_EXT_MAX` 3 m 夹：别的"整体下伸"（汽车胎 50 px）会被静默截到 48 px → 物理上限另立 `EXTENSION_MAX`。

## 教训
- "刹车力"乘进刹车量后，履带滑刹判断（`brake >= 1`）跟着变 → 98% 反而比 100% 刹得快：开关类判断用原始红石量，力的大小才乘系数。
- 预载做"抬高"：接地时弹簧力从 0 跳到 k·预载，满档时重量转移就让轮子反复离地；抬车身用整体下伸（extension）不用预载。
- 框放顶面中心会拦掉往上放方块的右键 → `requiresWrench()`。

## 验证
`test_wheel_tune.py`；默认调校下各车轮仿真 `--verbose` 与基线逐字节比；`art/car_tire/animcheck.py`（下移 16 / 50 px）。
