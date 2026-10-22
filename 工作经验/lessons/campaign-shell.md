# 战役静态壳与 VS 传送

2026-10-22，用户要求超视距内先刷"弱"的 VS 实体。代码在 d24da992（原型，`/campaign config shell 1` 开，默认关），游戏内验收见 [CS-01](../../docs/ai/tasks/2026-10-22-campaign-shell-verify.md)。契约测试 `test_campaign_shell.py`；编译待 Grok，实机未验。

## 依据（VS 2.3.0-beta.10 反编译）
- 同维 `teleportShip` 只写位姿、速度和传送计数；物理线程只换 `setPoseVel` 的来源，不重建刚体。
- VS 不按距离卸载船（所有质量>0 的船都在物理里）；船坞区块只在玩家观察距离内 forced。
- 每加载一个区块，VS 都做一次地形→体素转换；票撤 100 tick 后发删除。随飞机移动的区块票就是持续转换。

## 坑
- 传送 `newDimension` 必须是 VS id（`minecraft:dimension:minecraft:overworld`）。传原版 id 会走跨维分支：先写入位姿再抛异常，调用方拿到 false（1825caab 已修）。
- `u.rotation` 是飞行姿态（+Z 沿速度，与 mover 同一约定）。机身姿态 = 飞行姿态 × 蓝图机头偏差；偏差从固定翼物理飞行中学习，学到之前为单位旋转。
- 壳的速度走 `KinematicShipVelocity`，由 `VS2ReflectionHelper` 读船速的地方统一返回；发射惯性、多普勒、提前量因此都正确。
- 壳不挂世界区块票（`AiFarKeep.pulse` 对壳直接返回），只保留 TAOV 的 8000 回收距离。

- 壳的超视距开火是战役逻辑弹（R-37M 每架两枚、不同时发射，先锁定 3 秒，中段跟载机航迹，1200 格内自导），不靠 TAOV 挂架；节点雷达关机不影响空射弹。

## 待验
实机流程见 CS-01；TAOV 方块在远处静态壳上是否 tick 已不影响开火。
