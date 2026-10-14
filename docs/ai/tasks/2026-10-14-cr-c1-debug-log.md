# C1 删除发行代码中的同步调试日志

- 类型：**代码**｜优先：高｜状态：planned｜owner：待指定（建议 Grok）｜reviewer：GPT 或 Claude
- 基线：main `b69fbb0`｜索引：[审查总索引](2026-10-14-cr-index.md)

## 问题（已核实）
- `deadlystrike/DsNdjson.java:11` 写死 `Path.of("D:/5/debug-7be50b.log")`，`:24` 每次调用在**调用线程**（服务端主线程）`Files.writeString(... CREATE, APPEND)`，`:26` `catch (Throwable ignored)`。
- 调用方（main）：`MissileGuidanceSystem`、`munition/runtime/CloseMissileCommand`（在飞 kind3 约每秒一次）、`munition/runtime/GlideBombGuidance`、`MunitionRuntime`（拒绝接入/接管/表示切换/每次穿透/引爆）、`deadlystrike/DsFigurine*` 6 个类。
- 来源：10-13 提交 5f796a6 带入，已部署三包，任何卡未登记。日志无限增长；其他机器上路径不存在（每次抛异常再被吞）；污染一切性能数据。

## 本轮只做
1. 删除全部发行路径调用；确有长期价值的点改用 `RadarAddonMod.LOGGER.debug`，或接入已有的可关闭诊断（如 `AgentDebugLog` 的分类开关），默认关闭、不写死路径、不在主线程同步开关文件。
2. `DsNdjson` 若仍需保留供开发：默认关闭，路径取游戏目录下 `logs/`，异步队列写入，有大小上限。
3. 全仓搜 `"D:/` 和 `debug-` 等写死路径，一并清理并在交付里列出。

## 验收
- `grep -rn "DsNdjson\.log\|D:/5" src/main/java` 只剩开发开关后的调用或为 0。
- 本机 `compileJava --offline` + `reobfJar --offline` 通过。
- 游戏内放一发 kind3 和一次滑翔弹，`D:/5/debug-7be50b.log` 不再增长。

## 审查结论（2026-10-14 Claude，静态审查，未运行）
**结论：驳回。**
- 提交 `338a202`（分支 `cr-half-g5-c7-c3-c10`，基线 `78bab59`）**编译不过**：`AiMissileDbg` 已删但 `ai/AiMissileShip.java:94-96,109,177,196,232`、`deadlystrike/DsMissileShipAirframe.java:66-72` 仍调用；`MunitionEvents.java:58` 引用分支内不存在的 `MunitionSalvoOps`。“compileJava 过/已部署”来自本机未提交工作区，不能作验收依据。
- 返修前先合 main（与 main 在 `MissileGuidanceSystem`/`DsFireGate`/`MunitionRuntime`/`CloseMissileCommand`/`GlideBombGuidance` 有代码冲突），每张卡单独提交，用提交本身构建再取证。
- 删除 `AiMissileDbg` 直接导致编译失败；`RadarAddonMod.java:1902` 预加载列表仍有该类名字符串。要么先删全部调用，要么暂不删类。
- `DsServerTick.java:87` 改成 `catch (Throwable ignored) {}`，吞掉 AiMissileShip/DsShipBrain/DsRtbRefresh 每拍异常，违反 AGENTS。参考 `fix/ds-review-20261014` 的分子系统隔离 + 限频 LOGGER 写法。`DsFigurineMeshes.java:120` 空 catch 同样处理。
- DsNdjson 调用已清零，这部分可保留。
