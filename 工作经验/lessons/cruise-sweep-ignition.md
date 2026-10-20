# 巡航弹转弯漏壳与提前点火漏接线

- 状态：生产类/入口替身反例已复现并修复；游戏待验。
- 范围：普通 `CruisemissiletansheEntity`；基线 `integrate-20261014@86b6f1de`。
- 关键词：cruisemissileblock 穿模 VS 空 AABB noPhysics 航迹弦 点火 16 40 重力。
- [任务与验证](../../docs/ai/tasks/2026-10-20-cruise-contact-turn.md)。

旧位置→当前位置→下一步是折线；不能用旧位置→下一步的弦替代。转弯时弦会漏掉真实穿过的薄壳，也可能检测到实际没经过的体素。`ShipAimContact` 的扫掠和近炸距离必须同时检查两段。

VS 空盒通行会暂时开启 noPhysics。接触应属于实体物理路径，不能只依靠仍有目标的制导器补查。普通巡航在 vanilla 移动后、下一次舵令前扫实际世界移动段，排除发射舰并保留武装门；舰射/逻辑弹仍由原 owner 管理。

提前点火需沿真实入口检查全部等待条件及 tick END 行为。只将 `BombDropSafe.beforeCruiseMotor` 从 40 改为 16，不能消除 trail 内的 40 拍门控；`inTip` 若继续开启原版重力，还会与已点火内核重复施加下落。完全对准也应提交动力，不能把角误差为零当作无需飞行积分。

测试：`test_cruise_contact.py --demo`（31）、`test_cruise_drop_window.py --demo`（19）、`test_cruise_flight.py`（211）。旧弦/删除接触入口/旧40拍门三个反例均须失败。查询与世界边界使用替身，不能称 VS 实机通过。

不要据无爆炸便判定“只是没瞄准”，也不要据上述反例宣称用户每一发都是同一个原因。关联具体弹的实际航迹、锁状态与体素接触后才下运行结论。
