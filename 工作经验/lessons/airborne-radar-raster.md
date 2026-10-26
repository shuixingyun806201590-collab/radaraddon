# 机载雷达光栅扫描 / 锁定跟踪 / 光电头瞄

- 状态：纯逻辑+真实内核替身已验；**编译与游戏待验**（2026-10-26，AR-1）
- 适用：`AirborneRadarBlockEntity`、`radar/AirborneScan*`、`EoHeadAimRules`、HUD `HudRadarScope`/`AirborneHmdHud`/`EoHeadAimClient`；协议 367 起
- 检索词：没有俯仰 上下扫描 一瞬间扫完 2秒 光栅 bar 记忆点 外推 锁定跟踪 脱锁回扫 500m 强制点亮 光电头瞄 四角框 EO LCK RWR
- 来源：[任务卡](../../docs/ai/tasks/2026-10-26-airborne-radar-scan.md)

## 事实与根因
- 旧 TWS/SCR 每 10/20 tick 一次查整个扇区，`searchResults.clear()` 后只留本次结果 → 全空域瞬间完成；俯仰只对 AESA 有效（绑普通雷达天线块的机载控制台 SCR 俯仰=天线面；注意这不是舰船/地面旋转雷达）。
- 旧“锁定跟踪”只在 AUTO（默认关）改 `scrScanAngle`，点名锁不因无回波拆。
- 旧 `addEoContacts` 把吊舱 500 格内所有非友方直接塞进搜索结果（不论是否被照到）。

## 做法
- 光栅表放纯类 `AirborneScanRaster`（服务端查询和客户端画波束用同一份），每 10 tick 一次查询（用户定），查这 10 tick 波束扫过的整条 bar，客户端扫描线按帧插值；`ScanContext.withBeam` 生成驻留上下文，射频/本机 id 不变。
- 内核 `raw` 帧刷新航迹档，画面 = 航迹档（外推+记忆龄）；`shown`（显示场合并）只给包里的扫描场。
- 锁定跟踪独立于玩家中心（`scrScanAngle` 永远是玩家的），4.5 s 没照到才拆锁；被动虚拟辐射源锁豁免。
- 半主动弹用 EO 锁：`EoGuidanceSupport`（本机→目标光电跟踪，TTL 20 tick）作制导源，`AamSeekerLogic.isStillIlluminated(…, missile)` 认它；不发射频。
- IFF（AR-2）：船码是权威，`ownIff` 在船上只读船码；面板 IFF 显示走画面包尾 `ownIff`（船坞方块收不到方块更新）；机载 C2S 包查 BE 要走 `ExistingBlockEntities.radarAction`，不能裸 `getBlockEntity`；服务端锁定拒友军。
- 不要改机载控制台给所绑天线块的指令（天线块是共享方块）。
- EO 锁 = 火控目标但不进“照射集合”：`EoHeadAimRules.radiated()` 给雷达登记/RWR/数据链/STT 聚焦，`fireControl()` 给导弹/火控。EO 锁只由服务端复核得到，不存档。

## 不要重复的试法 / 坑
- 不要拿真实位置填记忆点（失锁外推只用最后测量）；不要给天线 BE 加俯仰 NBT（逻辑层模拟即可）。
- 内核铅笔波束有软边（约 2–3°），断言“只在格内发现”要留余量。
- 模式按钮会重发当前扫描中心：只有真变化才算玩家动过中心，否则机头相对中心会被冻成世界方位。

## 验证
1. `python tools/ai/test_airborne_radar_scan.py`（392 项 Java 断言 + 26 项源码契约）。
2. 游戏：见任务卡第 4 段游戏内检查项（双端同 jar，协议 367）。
