# C10 雷达/导弹技术债（来自学习脑设计 04 §1，按普通 bug 修）

- 类型：**代码**（部分项需游戏核对，已标注）｜优先：中｜状态：审查通过（仅 3/4/6）｜owner：Grok｜reviewer：Claude｜运行待验
- 协调：与 [导弹返修](2026-10-14-missile-authority-ir-rework.md)、[AGM 总卡](2026-10-13-agm-complete-grok.md) 改的是相邻文件。**开工前和这两张卡的 owner 对齐文件范围**，有冲突的项让给他们。
- 来源：`docs/ai/designs/ds-learning-brain/04-radar-missile-learning.md` §1（GPT 的事实表，已抽查属实）；学习脑已暂停，这些不再为学习服务，只按 bug 处理。

## 清单（main `79e640c` 已核实）

| # | 位置 | 问题 | 处理 |
|---|---|---|---|
| 1 | `deadlystrike/DsAgmLock.java:31` | 两项信号都为零时 `q = 1.0`，无观测被当满质量锁 | 无信号时 q=0（或按“保持上次、逐渐衰减”），给出原因码 |
| 2 | `ai/FighterAirPilot.refreshGraph` | AGM 超出部分距离条件时不调用锁更新，旧 held 状态冻结 | 每 tick 处理资格/过期；超距显式释放 |
| 3 | `block/entity/SearchRadarBlockEntity.java:182`、`TrackingRadarBlockEntity.setRadarBand` | setter 空实现，界面按钮无效 | 界面隐藏/禁用该按钮并提示“由馈源决定”；不做假功能 |
| 4 | `radar/SensorScanOps.java:51,89` | 显示合并用墙钟 `currentTimeMillis` | 改游戏时间；暂停/卡顿不再伪造新观测 |
| 5 | `radar/SensorTickGate`、`SensorIdlePower` | 只有玩家/GUI 关注才扫描，无人 AI 船的雷达可能闲置关机 | 加 AI 使用租约（有 TTL、随船卸载释放），供电/天线规则不变 |
| 6 | `guidance/aam/AamSalvoCoordinator.java:55` | `onMissileDone` 空实现，齐射计数只增不减 | 按 shot 释放计数；维度卸载清理 |
| 7 | `deadlystrike/DsShipBrain`（约第 38 行） | `n++ >= 32` 即 break，第 33 艘以后永不 tick | 若 C9 未先做，这里先改轮转游标（与 C9 第 4 点同一处，谁先做谁改） |
| 8 | `TrackingRadarBlockEntity.java:74,616` | `SETTLE_DURATION=100` tick（5 s）锁定沉降，质量上限 0.45 | **游戏核对**：玩家体感是否过慢；只在有数据后调参，单独提交 |

## 约束
- 不改玩家现有操作方式与 V1 行为，除非该项本身就是 bug（如 1、2、6）。
- 每项一个提交，附改前/改后行为说明；能写纯 Java 测试的写测试（1、4、6、7）。

## 验收
- 代码：上述测试通过；本机编译通过。
- 游戏实测：5 与 8 需进游戏确认（无人 AI 船雷达持续扫描、锁定沉降体感）；其余随 G6 基准回归。

## 审查结论（2026-10-14 Claude，静态审查，未运行）
**结论：驳回（3/4/6 可在修好编译后单独重交）。**
- 提交 `338a202`（分支 `cr-half-g5-c7-c3-c10`，基线 `78bab59`）**编译不过**：`AiMissileDbg` 已删但 `ai/AiMissileShip.java:94-96,109,177,196,232`、`deadlystrike/DsMissileShipAirframe.java:66-72` 仍调用；`MunitionEvents.java:58` 引用分支内不存在的 `MunitionSalvoOps`。“compileJava 过/已部署”来自本机未提交工作区，不能作验收依据。
- 返修前先合 main（与 main 在 `MissileGuidanceSystem`/`DsFireGate`/`MunitionRuntime`/`CloseMissileCommand`/`GlideBombGuidance` 有代码冲突），每张卡单独提交，用提交本身构建再取证。
- 第7项被改写成“C9 已改成轮转游标，不必再改”，但分支 `DsShipBrain` 里 `if (n++ >= 32) break;` 仍在。须恢复原文或真正改掉。
- “每项一个提交”未遵守。
- 制导/齐射行为部分（`MissileGuidanceSystem`、`AamSalvoCoordinator` 等）本审查只核对编译，未审行为。

## 返修（2026-10-14，未验收）
合入 `origin/main` `5d68e7c` 后在 `cr-rework-half` 单独提交 3/4/6。1/2/5/8 仍不动。不改 C9 战术代码。

- 3：搜索/跟踪雷达界面 RF 只读「由馈源决定」，无假波段按钮（`SearchRadarScreen`/`TrackingRadarScreen`）。
- 4：`SensorScanOps` 显示合并用 `getGameTime()`；`SensorDisplayField` 按游戏 tick 保持。
- 6：`AamSalvoCoordinator.onMissileDone` 按 shot 减计数；`ActiveMissileIndex.clearDimension` 顺带清齐射计数。
- 7：`DsShipBrain` 仍有 `n++ >= 32`。清单保持原文（C9 未改轮转，本卡不改战术）。
- `test_c10_sensor_salvo.py` PASS 9；空间索引替身补 `AamSalvoCoordinator`。
- 产物 **58021285** SHA256 `4CA7711CB0F5863A4B201F0B83B9BDF58AD31FDAD6C6E0E632F555FC27B3DBB9`；协议 **353**。运行待验。不写已验收。

## 二次审查（2026-10-14 Claude，分支仍停 `dba501c`）
**通过（仅 3/4/6）**，可合 main。1/2/5/7/8 未做。运行仍待验。本卡提交 `b5f7778`。
