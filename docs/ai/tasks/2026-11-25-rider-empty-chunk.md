# 0.1.6.8 实机崩溃：RiderChunkGate 替身空区块（CC 显示器 BE 为 null）

执行：Claude（session_01AcTM7PXtsogitpcZEVbi7R） · 审查：AIRC 规划会话（已通过 ca21c0287） · 合并：集成会话（已并入 integrate，修补分支 release/0.1.6.8a-20261125）

## 证据等级
- 根因：读码推断，加 CC 1.115.0 字节码核对 → 见 [经验条目](../../../工作经验/lessons/rider-gate-empty-chunk-be.md)。
- 修复 ca21c0287 + 185cc094a：编译通过（MC 1.20.1 + Forge 47.2.0 编译检查），**运行待验**。
- 容器台架只有远景模块替身 mod，没有整机依赖，无法在容器里复现或验证。

## 实机验证（交付说明须逐条列出；全部未做）
- A：复现。CC 显示器接电脑持续刷新，y≈700、相距约 10 个区块，速度高于 riderSpeed，沿视距边缘来回飞 2–5 分钟。修前崩，修后不崩。日志里出现 `[RiderChunkGate] a chunk on its way` 属于正常。
- C：同一场景换成 Create 运转设备和漏斗链。物品数、转速与静止对照组一致，日志里不出现 BE 为 null。
- D：VSPEED-2 原有的高速骑乘场景。用 `/radar_vsahead` 记录修前修后的停顿次数与时长，以及 "chunks on their way left to vanilla"。预期部分停顿会回来，须报数字。
- 对照组：riders 关。

## 遗留
- 完全无票的区块，在高速实体自身 tick 内仍会得到替身。非本模组调用方的清单由 who-asks 计数给出，AIRC 另开任务卡。
- 待清理（读码推断）：185cc094a 之后，RiderChunkGate 中 NEAR、NEAR_SHIP、HOT、fastNow 的放行用途，以及 offThread / offThreadShut 的"按位置不答"用途，可能已经没有读者（fastPlayers 状态、MixinEntityRiderNoSyncChunk 仍在读部分字段）。清理前先 grep 每个字段的全部读者，并跑 VSPEED-2 场景对照。

## 部署后性能风险（11-25 整合会话登记）
- 0.1.6.8a 已于 11-25 03:29 部署海猴（单人包）。整机台架冒烟（y700、60 m/s 往返、10.5 min）：不崩，但 5 条 Can't keep up（2.3/2.1/13.3/2.1/6.8 s），TPS 最低 10.3、平均 tick 最高 97 ms；同路线原 0.1.6.8 为 0 条、TPS 20。门控放行 37175 → 112。推断：收紧到"高速实体自身 tick"后大部分读取回到原版阻塞（未证实，两次不是同一世界副本）。
- 原 0.1.6.8 飞 20.5 min 未复现 CC 崩溃：修补有效性仍为运行待验。
- 进行中：同快照三方对比 A 原 0.1.6.8 / B1 仅 ca21c0287 语义 / B2 0.1.6.8a，正反序、已生成与未生成分开；若 B1 保住防卡且覆盖 CC 路径，建议改回 B1。
- 结果出来前不基于 0.1.6.8a 出任何包；是否单独出修正或换回备份 0.1.6.8 由用户定。
