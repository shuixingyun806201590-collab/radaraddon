# 机载雷达串到别船/地面天线（AR-ANT）

- 状态：替身已验（基线复现+变异）；游戏待验（2026-10-29）
- 检索词：串线 ANT 绑定 AESA 登记 AbUsers 复制飞机 绝对坐标 地面就近 船号0 客户端索引 BY_DIM activeDishOf
- 来源：[任务卡](../../docs/ai/tasks/2026-10-29-ar-ant.md)

## 根因
1. 机载 AESA 已绑分支只查 10 km + IFF，不查“阵面上登记了本台”（机械碟早有 `registered`）。绑定是绝对船坞坐标，复制/放出/蓝图带出的控制台会驱动原机或他舰阵面。
2. 机载控制台实时船号为 0（地面拼装、查询瞬时失败）时走地面 48 格就近，拿到地面雷达站的碟/阵面。
3. 客户端方块实体也 upsert 到同一份静态索引（单人/局域网同 JVM），以 shipId=0 覆盖服务端条目。

## 修法与不变量
- 自动选碟只认本机：索引船号初筛 + 按坐标实时复核；机载船号 0 不自动。
- 跨船/地面只认显式绑定：碟用 `SoftUsers/Excl`，AESA 用新可选键 `AbUsers`；释放走 `releaseConsole`（两种都处理）。同船 AESA 不需登记（旧档兼容）。
- 索引按 `isClientSide` 分两份。
- ANT 页三台共用 `AntennaBindPanel`；目录包带 `active`（协议 372）。

## 无效/不采用
- 加距离阈值、回退全知扫描：掩盖根因。
- 只在客户端过滤：服务端仍在驱动别人的碟。

## 验证
`python tools/ai/test_airborne_ant.py`（基线 R1/R2/R2b/R3 失败、修后全过、6 变异被抓）；`python tools/ai/test_airborne_ant_screen.py`（三台布局/样式/点击）。游戏步骤见任务卡第 6 段。
