# 新步行核心进游戏：船包围盒当船体、步幅为 0、原地不走

- 状态：离线复现并修复，容器真客户端已验（新核心场景 K 3 轮 24/24），见 [LIMB-7b](../../docs/ai/tasks/2026-11-18-limb7b-core-in-game.md) §3
- 适用范围：新核心（`limb/core`）在游戏里的规划器输入（船体碰撞盒、腿的几何）；任何“把船的 AABB 当成船体形状”的代码
- 检索词：新核心、LimbCoreWalker、CorePlanner、hullBoxes、vMax 0、strideMax 0、原地踏步、能转不能走、船包围盒、localBounds、shipAABB、腿在船体旁边
- 来源：[LIMB-7b](../../docs/ai/tasks/2026-11-18-limb7b-core-in-game.md)

## 事实与根因
- 真客户端场景 K 换新核心：W 能站起（4.5 m，倾斜 0°），A/D 原地转向也会迈腿，但按 W / 疾跑 W 一直 0 m/s；规划器日志 `cmd 18.0` 而 `v 0.00`。
- 规划器的速度上限 `vMax = strideMax / TS_MIN`，`strideMax` 由每条腿“沿走向能前后伸多远且不碰船体”求出。
- **根因**：游戏里把整条船的包围盒（`VsPhysics.localBounds`）当成唯一的船体盒。四足的腿底座在船体两侧，包围盒把底座那一列整列（x = −1 和 x = W）都算成船体；腿往后摆就“穿进船体”，每条腿的冲程都是 0，`strideMax` = 0，所以只能转不能走。离线台用“船体盒 + 每个底座一个格子盒”，所以复现不了。
- 离线对照（同一四足）：台架盒 vMax 20.2；单个包围盒 vMax 0；按方块合并的盒 vMax 20.2（5 个盒，与台架相同）。

## 修复
- `LimbCoreWalker.hullBoxes`：规划器建立时扫一遍船包围盒内有碰撞形状的方块（只读已加载区块），贪心合并成盒（沿 x 成行 → 同行沿 z 成片 → 同片沿 y 成块）。腿的活动部件是实体，不在里面。超过 64³ 格的船不规划；区块没加载时下 tick 再建。
- 只在腿的集合变化时重建，不是每 tick。

## 下次如何验证
- 离线：把游戏里的腿与盒（场景 K 的 `K core geometry` 日志行）喂给 `CorePlanner`，看 `vMax` 是否与台架同级。
- 实机：`LIMB_SCENES=K LIMB_CORE=new`；规划器每秒一行 `K core t …`（躺 / 跳 / 速度 / 各脚模式）。
- 方法：新核心“能转不能走”或“走得很慢”，先看 `vMax` / `strideMax`，再看步态参数。
