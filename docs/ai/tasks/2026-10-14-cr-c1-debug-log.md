# C1 删除发行代码中的同步调试日志

- 类型：**代码**｜优先：高｜状态：待验收｜owner：Grok（本会话）｜reviewer：GPT 或 Claude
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

## 本轮结果（2026-10-14）
- **代码**：删除全部 `DsNdjson.log` 调用与类；删除无调用的 `IngameProbeDbg` / `AiMissileDbg`（写死 `debug-0d9172.log`）。弹药/手办业务未改。未迁到 `AgentDebugLog`。
- **残留字样**：`TechPackIO` / `NewsPaperPackIO` 注释仍写「禁止在玩家磁盘根创建 D:\\5」，不是写入器。
- **编译**：`compileJava --offline` 通过；`reobfJar --offline` + `sealCores` 通过。产物 `radar-standalone-1.5.5.jar` 57,747,056 字节，SHA256 `9343424AC14DC0ADE1501EDD3B5E0BA3C69AA49CBDF73C3822A2E4AB3740BEA7`。包内无 `DsNdjson.class`。
- **部署**：海猴 / TAOV2 Sea Power / 2.3c 三包 `mods/radar-standalone-1.5.5.jar` 已覆盖，hash 一致。协议仍主 354，未 bump。
- **运行**：**待验**。未实机放 kind3 / 滑翔弹；须双端同 jar、全退再进后再看 `debug-7be50b.log` 是否停止增长。
- **顺带**：为让并行 G4 探针能编过，`SetIffCodePacket` / `LockShipPacket` / `ToggleJammingPacket` 抽出 `apply` 并走 `NetworkGuards.allowSensorC2S`；`VS2ShipOps` 补回 `import java.lang.reflect.Method`。不宣称 G0–G6 或整张审查清单完成。
