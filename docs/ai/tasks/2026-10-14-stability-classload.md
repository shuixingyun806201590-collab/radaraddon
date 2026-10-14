# 稳定性：类加载崩溃复测

- 状态：未复测原场景｜本轮不改游戏、不改 Mixin
- 基线：从 [stability-followup](2026-10-12-stability-followup.md) 拆出。10/05–10/11 的 11 份旧报告不计入当前未修数量。

## 2026-10-14 只读记录

海猴实例 `大冒险海权论V2.3 海猴V1.0` 的 `crash-reports`。当时加载的模组行是 `radar-standalone-1.5.5.jar`。查看时 mods 里同名 jar 为 58,194,394 字节，SHA256 `d69309bbfa1eef0d2cbae0bd864ecdf865d4dce8c3d0a1dbc1a6b34aa0b5d4a8`。下面点名的类都在这份 jar 里，所以这些 `ClassNotFoundException` 不能当成“源码缺类”。运行中替换 jar 造成的找不到类，不在这里修。

| 时间 | 最早异常 |
|---|---|
| 2026-10-14 20:10:44 客户端，加载世界 | `ClassNotFoundException: com.yourname.radaraddon.client.JdamFallLoopSound` |
| 2026-10-14 18:40:43 客户端 | `ClassNotFoundException: com.yourname.radaraddon.bread.BombFallAudio` |
| 2026-10-14 18:40:39 服务端 | `ClassNotFoundException: com.yourname.radaraddon.diag.RadarDiagWorker` |
| 2026-10-12 18:01:02 服务端 | `ClassNotFoundException: com.yourname.radaraddon.block.AirborneRadarBlock$1` |
| 2026-10-11 16:44:28 服务端 | `ClassNotFoundException: com.yourname.radaraddon.bread.cannon.FlameLauncherOps` |
| 2026-10-11 03:01:47 客户端 | `ClassNotFoundException: com.yourname.radaraddon.client.DsFigurineCrew` |

2026-10-13 21:38:30 的服务端崩溃不是类加载，堆栈停在 `DestructionJob.step`。没有做冷启动原场景复测。`MixinCannonMountRackAssembly` 仍只是排查点，不是已证明根因。未改代码。
