# C8 船体损伤权威事件（ShipDamageEvent）

- 类型：**代码**｜优先：高（C9、G6 的前置）｜状态：占用中｜owner：Grok（进行中，2026-10-14）｜reviewer：非作者
- 来源：[D2](2026-10-14-cr-d2-learning-brain.md) 方案 1；基线 main `79e640c`

## 为什么
AI 的主要目标是 VS 船，但目前“打到船、打坏多少、谁打的、船沉没/被丢弃”没有统一信号：
- 学习脑归因只挂 `LivingDamageEvent/LivingDeathEvent`，船不触发；导弹爆炸 `GroundMissileexplodeProcedure.damageNearbyLiving` 只遍历 LivingEntity。
- 船体损伤分散在多条路径：`munitions/AiCombatMass.onPercent/sinkNow/discardAi`（TAOV AI 船按质量扣减）、`destruction/WeaponDestructionService` 结算破坏方块、`AgmVsBlastHelper.sphereBlast`、CIWS/火焰 `damageCell`。
没有这个事件，对战基准（G6）和战术 AI（C9）都无法判断“打得好不好”。

## 设计
- 新增顶层 `ShipDamageEvent`（Forge EVENT_BUS，服务端，只读通知，不可取消）与 `ShipLostEvent`：
  - `ShipDamageEvent`：`level`、`targetShipId`、`attackerShipId`（可 0）、`attackerPlayer`（可空）、`sourceEntityType`、`kind`（`BLOCKS`/`MASS_FRACTION`/`SINK`）、`amount`（破坏方块数或质量比例）、`gameTime`。
  - `ShipLostEvent`：`targetShipId`、`reason`（`SUNK`/`DISCARDED`/`DELETED_BY_SHIPYARD`/`UNKNOWN`）、最后一次有效攻击者（30 s 内）。
- 归因：攻击者取弹体 owner 实体 → 其所在船（`VS2ReflectionHelper.getShipManagingPos`）；弹体没有 owner 时用发射记录（`radaraddon_host_ship` 等已有 NBT），都没有记 0，不猜。
- 发出点（只在这些汇聚点发，不在每个武器里发）：
  1. `WeaponDestructionService` 每次提交一批方块后，按船汇总一次；
  2. `AiCombatMass.applyFraction`（质量扣减与 sink）；
  3. `AgmVsBlastHelper.sphereBlast` 对船的伤害；
  4. 船被删除/丢弃：`AiCombatMass.discardAi`、`VS2ShipOps.deleteShip` 包装处（区分船坞回收与战损）。
- 合并：同一 tick 同一 (target, attacker, kind) 合并为一条，防刷屏。
- 统计：`ShipDamageLedger`（内存，按世界清理）提供“某船最近 N 秒受到的伤害/来源”和“某攻击者造成的伤害”，供 C9 与 G6 读取。

## 约束
- 只通知，不改变现有伤害数值、爆炸与破坏逻辑。
- 不扫描世界，不在热路径分配大对象；每 tick 事件数有上限（超出合并计数）。
- 事件类型与 ledger 均为顶层类；ServerStopped/维度卸载清理。

## 验收
- 代码：四个发出点各有单元/桩测试；同 tick 合并；无 owner 时 attacker=0 不猜测；ledger 清理。
- 游戏实测（并入 [G6](2026-10-14-cr-g6-ai-benchmark.md)）：机炮、导弹、舰炮、航弹各打 AI 船一次，`/radar_diag shipdamage <id>` 能看到正确攻击者与数量；船沉没时有一条 `ShipLostEvent`。
