# 已发现的稳定性待验事项（没有开始代码修复）

- 状态：runtime-pending；owner：待后续任务分配，不占用源码。
- 证据基线：2026-10-12 检查，海猴 jar / 本地 build jar SHA256 B3736B403474618B77E44A8A7C1A9C6919C1A1B8AF49EFBAEDB3C57F2EA0274F，57,051,205 字节；主协议当时 353。
- 本次仅整理记录；后续运行版本必须重新核对，不能沿用这个 hash 当成当前事实。

## VMod 预览（当前证据）
- 海猴 `logs/latest.log` 记录时间 2026-10-11 22:38–22:48；7945 行开始大量 `Failed to load block entity`。
- 当时共 10,341 次：10,340 次后接 AssertionError，其余一次维度 net handler 缺失。涉及 FakeLevel、Copycats、Create。
- 下一步：固定构建，以含 Copycats 的最小蓝图复测预览/取消/退世界，再确认兼容责任；未宣称性能损失比例或已修。

## 类加载（历史待复测）
- 10/05–10/11 保留 11 份 crash-report；9 份类加载失败，7 个类：FlammableCriticalMine、YardAuditEntry、AiWreckLoot、TorpedoNetOps、RadarDiagWorker、DsFigurineCrew、FlameLauncherOps。
- RadarDiagWorker 3 次；类都存在于上述 jar。缺类、初始化失败、加载器、运行中替换等原因仍须区分。
- `MixinCannonMountRackAssembly` 当前直接调用 FlameLauncherOps，是优先排查点，不是已证明唯一根因。
- 下一步：冷启动原场景复测，收集最早异常，不直接将旧报告算成当前未修数量。

## 手办数组越界（已有修复代码）
- 10/07、10/08 的 DsFigurineBake 越界：交接称 10/08 已修，当前写入前有数组边界保护。
- 下一步：拓印时改变船壳，验证不崩并检查结果完整性；运行未验。

## 本轮（2026-10-14，只读）

- 网络编号：本轮不改。这份 `origin/main` 快照里主协议仍是 `353`。不把“已经移走”写成这份源码上的新结论。
- 手办：`DsFigurineBake` 在写入前检查 `stored` 是否越过 `accX` / `accY` / `accZ` / `accShell` / `accMat`（约 297–298 行），越界就停。运行仍未验，不写成已修。


## 网络编号超限（更正前次统计，优先处理）
- 2026-10-12 工具核验：源码和上述 build jar 字节码均有 257 次顺序注册，编号 0–256。先前漏算完整包名 AamConeDebugPacket（编号 173），误报 256。
- 尾包 PeekCamRequestPacket 编号 256，低 8 位与编号 0 的 SetGuidanceModePacket 冲突；本地 Forge 编解码按低 8 位处理。
- 本轮未改游戏源码；下一步固定基线确认运行编解码与复现，把溢出包迁到独立通道或按兼容方案调整注册，并更新对应协议、双端回归。
- [经验与计数陷阱](../../../工作经验/lessons/network-capacity.md)。
