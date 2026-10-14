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
