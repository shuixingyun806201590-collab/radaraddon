# B0 入口清单

原 B0 基线为本地 HEAD `7419db6`。2026-10-13 B1 更新：战斗机机炮已通过 `AiNoseGun.fireLearned` 接入固定规则门；其余控制链尚未接入学习策略。

| 类型 | 创建和控制 | 观测 | 发射 | 结果 | 保存 |
|---|---|---|---|---|---|
| 战斗机 | `FighterAirBrainBlockEntity.tick` 或 `BvrAirGhost.tickFromAiBase`，先过 `DsAirPilotClaim.tryOnce`，再 `FighterAirPilot.tick` | 飞行员自己的瞄准；开火使用未截断预测 | `AiNoseGun.fireLearned` → 学习门 → `fireCounted` | 按 `addFreshEntity` 布尔结果计数；实体自己的 tick 处理命中，尚无训练回传 | `pilot.save/load`；许可不存档，卸载/幽灵清理/世界结束均撤销 |
| 轰炸机 | 同一个飞行员。`BomberRaidOps.isMember` 时 `tick` 开头就 `steer` 并返回 | 袭击来向 | `AiTailGun.tick`，干扰弹 `dumpChaff` | `BomberRaidOps.wasHit` 只是袭击标记 | 同一份脑 NBT |
| 直升机 | 没有第二个飞行员。`DsHeliAirframe.around` 之后仍走 `FighterAirPilot` | 机体识别 | `AiHeliGun`，对地 `AiHeliAgm` | 弹体自己的命中 | 同一份脑 NBT |
| 导弹舰 | 名字、slug 或船坞蓝图里有 `xgetl` 时 `DsMissileShipAirframe.around` 为真。`DsServerTick` 调 `AiMissileShip.tickLevel`。`DsShipBrain` 见到它就返回，不会再开一炮 | `AiMissileTargeting.pickBvrShip`。没有单独的雷达方块 | `fireOne` 生成 `GroundmissiletansheEntity`，制导字符串是 `PROPORTIONAL`，再 `MissileGuidanceSystem.register` | `onHitEntity`、`onHitBlock`、落地后的 `tick` 都进 `GroundMissileexplodeProcedure.execute`。`addFreshEntity` 的返回值没有读，失败仍可能记成发射成功 | 齐射进度只在内存，读档不保留 |
| 其他水面船 | `DsShipBrain.tickLevel` 每 10 tick，最多 32 艘。有空战脑、幽灵脑或导弹舰时跳过 | `DsPolicyStore.program.tick` | `DsFireGate.fireSlot` 返回挂架或条例发射的布尔值 | 具体弹的命中不在这个类里汇总 | 程序在策略存档 |

`BvrAirGhost` 只补没有脑方块、有起落架的 `ai_air`。有方块脑时跳过。

船坞范围为空时，导弹舰仍可用名字和 slug 认船，只是扫不到蓝图方块。调试日志不会中断发射。

物理雷达方块没有接进这五条控制链。战斗机、直升机、导弹舰用的是瞄准和选船，不是雷达租约。

内置蓝图文件在 `DsBundledAiSchematics.FILES`。`xgetl` 由导弹舰机体认，`rseji` 由直升机机体认，`il-28` 由轰炸机机体认。`noxes` 和 `krwqm` 在这几个机体类里没有单独匹配，本阶段不把它们写成已有专用控制者。
