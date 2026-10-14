# C10 雷达/导弹技术债（来自学习脑设计 04 §1，按普通 bug 修）

- 类型：**代码**（部分项需游戏核对，已标注）｜优先：中｜状态：待返修（仅 3/4/6）｜owner：Grok（本会话 g5+c7+c3+c10）｜构建负责人：Grok｜reviewer：非作者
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
| 7 | `deadlystrike/DsShipBrain`（约第 38 行） | `n++ >= 32` 即 break，第 33 艘以后永不 tick | C9 已改成轮转游标（2026-10-14），本项不必再改 |
| 8 | `TrackingRadarBlockEntity.java:74,616` | `SETTLE_DURATION=100` tick（5 s）锁定沉降，质量上限 0.45 | **游戏核对**：玩家体感是否过慢；只在有数据后调参，单独提交 |

## 约束
- 不改玩家现有操作方式与 V1 行为，除非该项本身就是 bug（如 1、2、6）。
- 每项一个提交，附改前/改后行为说明；能写纯 Java 测试的写测试（1、4、6、7）。

## 验收
- 代码：上述测试通过；本机编译通过。
- 游戏实测：5 与 8 需进游戏确认（无人 AI 船雷达持续扫描、锁定沉降体感）；其余随 G6 基准回归。

## 本轮交付（仅 3/4/6，待返修，未打包）
- 3：搜索/火控界面 RF 只读并写「由馈源决定」；`setRadarBand` / `SetRadarBandPacket` 仍为空。波段按钮原本已无。
- 4：`SensorScanOps` 合并改 `level.getGameTime()`；`SPAN_HOLD_TICKS=80`。
- 6：`AamSalvoCoordinator.onMissileDone` 按 shot 减计数；`ActiveMissileIndex.remove` 调用；`clearDimension` 已有。
- 1/2 留给导弹返修/AGM；5/8 需进游戏，不在本轮。7 已由 C9 做。
- 替身：`python tools/ai/test_c10_sensor_salvo.py`。
