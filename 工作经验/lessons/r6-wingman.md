# R6 队友机：一发没打的一轮被算成"呼叫完成"

- 状态：源码 + 离线闭环模拟已验；编译与实机待验
- 适用范围：`ai/tac/GaSupport`、`SupportOrbit`、`radionet/AirSupportOps`；2026-11-05 @feat/radio-r6-wingman
- 检索词：队友机 呼叫完成却没开火、自检 FAIL 缺开火、jh17 正下方 飞越脱离、弹药无限 连发、轮盘里找不到队友机、队友机红名、钟盘方向 飞太远 很久才打
- 来源：[R6 卡](../../docs/ai/tasks/2026-11-05-r6-ai-wingman-support.md) 第 6 段 R6-4/5

## 事实、根因与修复
- 现象（闭环模拟 `tools/ai/test_r6_sim.py` 抓到，离线单元替身看不出）：jh17 自检里目标在召唤点正下方，`GaPlanner` 俯冲 0.5 s 就"飞越脱离"并 `passes++`，按"passes 增加即完成呼叫"把这轮算完成，一发没打就回盘旋。
- 根因：规划器自己结束的一轮（太近、错过投放窗口）也会加 `passes`；"一轮"不等于"打过一轮"。
- 修复：`GaSupport.after` 先算累计开火，再看 passes；呼叫后打出过弹的一轮才完成，否则留住固定目标再进一轮，120 s 兜底作废。
- 无效试法：只在单元替身里手动 `passes++` 验"呼叫=一轮"——替身不飞，永远看不到这种轮次。要用真实规划器闭环飞一遍。


## 入口只接了一半（11-05，用户截图）
- 现象：玩家在对讲机轮盘"呼叫支援 → 场外支援种类"里找不到队友机。
- 根因：只看了战术电台地图菜单就交付；场外支援还有对讲机长按右键轮盘这条链（`client/RadioWheelOverlay`，米露同链：轮盘 → 挂起 → 地图/激光开火）。
- 做法：新玩法先把同类功能的**所有入口**列全（轮盘、地图右键、激光、命令）再接；交付前对每个入口写源码契约。

## 召唤出来红名（11-05，用户截图）
- 根因：TAOV 名牌颜色只看黑板 `allies` 是否含观看者的 TAOV 键（`IslandWorker.tickBlackboardSync`），不看 `team`/`isFriendly`。修法照 TAOV `createAllyVehicle`：team = allies[0] = 玩家键、`hired=true`（`radionet/AirSupportIdentity`）。
- 查 TAOV 行为先读研究分支的反编译源码（`docs/ai/reference/decompiled/taov-0.7.21`），不要凭字段名猜。

## 钟盘指定方向后飞出 GPS 地图（11-05，RW-3b）
- 根因：就位要求机头朝目标，只能绕 2.5 km 外就位点盘旋去凑：飞到 3.2 km 外、80~95 s。模拟台 GA 替身 `p.last` 没填速度，该判据从未成立，旧数字全是 150 s 兜底。
- 修复：就位圆 1.7 km（放出 ≥1530 m＞俯冲起点 1500）、方位差 ≤25°、不看机头；替身补速度并加时间 / 距离门。
- 教训：替身喂的字段要与生产同源；新判据先打印确认真被满足过。

## 下次如何验证
`python tools/ai/test_r6_wingman.py`、`python tools/ai/test_r6_sim.py`（四机型整架次 + 自检，含变异体）；游戏内 `/radar_support selftest <0-3> <iff>` 看聊天 PASS，`/radar_support probe` 看里程碑。
