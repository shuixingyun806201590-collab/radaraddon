# /vsphys 常开路径：静态船被清、巡检只跑 1/10、跨维判定

2026-10-21，用户让查 `/vsphys` 的"优化"。四路审查加本人核实（VS 2.3 字节码已对照）。`test_vsphys_static_ownership.py` 33 项通过；编译待 Grok，实机待验。

## 已修（默认就会触发的）
- **全服静态船每次重启都被放掉**：
  - 原因：`ServerEvents.onWorldLoad` 和关服时的 `PhysScoreRunner.clear`，都对 `getAllShips`（跨所有维度）逐条清速度并 unset static。控制唤醒和 QoS 巡检也会在有人靠近、或 ControlCraft 有推力时清 static。
  - 为什么严重：VS 把 `isStatic` 存进存档（ServerShipDataV4），清掉就是永久的。
  - 修法：用 `OWN_STATIC` 只记 QoS 自己设的 static；冻结前已经是 static 的船不接管。关服时 `releaseOwnFreezes` 只把自己冻的船放回。一键解冻只处理"自己冻的船 + 静态锁锁住的船"。
- **QoS 巡检只在约 1/10 的开服里运行**：调用方用 `tickCount % 10` 门控，`serverTick` 内部又用 `gameTime % 20` 门控，两者之差是由存档决定的常数。修法：只保留一处门控。
- **跨维度判定**：`shipsOf(level)` 按 `getChunkClaimDimension` 与 `getDimensionId` 过滤，读不到维度时保持旧行为；`seen` 集合仍覆盖全部维度。
- **历史环形记录**：约 660 KB，原来每 5 分钟在主线程同步 pretty-print 一次。改为主线程只拷快照，后台写临时文件再 move。
- **力账本**：原先以 identityHashCode 为键，条目永不删除。改为 Guava weakKeys/weakValues（按 == 比较）。
- **扭矩保护**：扭矩（N·m）原来也按"质量×5000"的力上限判断，超限就清零。改为扭矩只检查有限值和 1e12 绝对上限。
- **遥测首次采样**：第一次采样被当成"移动过"，于是所有停泊船都被判为高危卡死，成了排障按钮的首选目标。改为第一次只看速度。

## 未修（需手动开启，已报告用户）
- 极致模式在过载时把推力削到约 2%~32%；`/vsphys safe` 和自动 SAFE 会自己把它打开。
- 软调档 CRITICAL 档：physicsSpeed ×0.75，并切换到 JACOBI 求解器。
- 体素 LOD 目标值 `min(16, …)`：VS 默认 512，一触发就压到 16。
- 负载值只有重诊断开着时才更新，关掉后数值停在旧值。
- 跑分推全服的船；`bench` 在重诊断关闭时卡住；归因冻结用 MANUAL 原因，永不自动解冻。
- `ops mobs` 会清掉玩家身边的怪。
- 物理线程提权 / 绑核相关的 6 个 mixin 没有注册（死代码）；如果启用，所有线程会被绑到同一个核。

## 不要做
- 不要在关服或进世界时对全服船 unset static 或清速度。
- 判断"有人 / 靠近玩家"时不要跨维度。
- `ArenaOps.isShipInLevel` 的第一分支在 VS 2.3 下恒为 true（维度 ID 是字符串），删船时不能依赖它。
