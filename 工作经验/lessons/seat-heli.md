# 座椅直升机主桨有转速，尾桨静止

2026-12-15，玩家 seatblock 飞控，dd2911fac。已做数值验证，游戏内待验。[任务卡](../../docs/ai/tasks/2026-12-15-seat-heli.md)

## 已确认的路径
旧版尾桨靠自身 Create 轴速带动。仅下发偏航比例无法让无轴尾桨转动。玩家具体机体是否属于此情形仍待确认。

## 修复与复测
1. 对比独立轴与无独立轴，查看 RotorRig.sample、HeliRotorBlockEntity.tailSpeed 和 HUD 尾桨 RPM。驾驶时优先本轴，无转速时取同机有动力主桨。
2. 断开全部动力或让尾桨过载、损坏，确认不会凭空维持转速。离座后确认临时驱动交还。
3. 若 HUD 有转速但桨叶不动，分查 RotorSpinSync 和客户端角度更新。RotorLawCheck 只验证数值，不能证明渲染有效。
