# 据点争夺地面反攻：坦克 / 步兵从据点的公路上来（CZ-G）

- 状态：纯规则离线已验（`test_contest_ground` 29 项 + 16 变异体）；游戏内待验
- 适用范围：`campaign/contest/ContestGroundPlan` / `ContestGroundState`（纯）、`campaign/CampaignContestGround`（游戏侧）、`CampaignGroundTanks` 挂钩、`SiegeInfantry.spawnContest`；2026-11-15
- 检索词：据点 争夺 反攻 地面 坦克 步兵 公路 刷出 contest counterattack group -3000 排键 -20000 士兵键 1000 冷却 停火 走远消失

## 做法
- 坦克是战役 T-72 单位（虚拟、沿路网行军、玩家接近才建实体），组 `-(3000+据点号)`；排键在 `CampaignGroundTanks.plan` 里先判反攻组再取，不改 `SiegeTankPlan`。
  - `siege` 包被 `test_siege_*` / `test_soldier_rules` 按目录整体编译，在里面引用 `campaign` 包会把 Minecraft 类型拖进离线编译。
- 步兵复用 S8 士兵，"城镇"键 `1000+据点号`；`wanted()` 先判反攻键，所以 `city_siege` 默认关也照样出兵，`clearAll`（city_siege 关时每秒跑）跳过反攻键。
- 反攻步兵不进 `SQUADS` / `SECTORS`：没有分区目标、搜索记忆和听声，只朝据点中心走、见人开火。

## 写的时候抓到的坑（都在离线测试或审读里修掉）
- 跨波残留：上一波的"上秒在场坦克数"和已死的班在新一波第一秒被当成刚阵亡，白挂冷却 → `newWave` 清零，`lastTanks=-1` 表示本波还没数过。
- 每秒清理据点状态时把停火据点也删了，停火计时每秒从头算，车永远不走 → 只删"不在争夺且没有车在停火"的据点。
- 日志节流初值用 `Long.MIN_VALUE`，`clock - last` 溢出成负数，永远不打日志 → 初值 `-1e9`。
- 关 `ground_ai` 时 `revertAll` 会把反攻车也换回静态车 → 用 `kept(u)` 排除守城坦克与反攻车。
- 据点结束后要 `SiegeInfantry.clear(士兵键)`，否则 `BY_TOWN` 里留空壳。

## 无效 / 不做
- 不把反攻单位放进据点组 `-(1000+id)`：`clearSide` 和空中栏位计数会混用。
- 反攻单位不决定胜负（仍由运输机），不存档（重启后冷却从头算，最多早刷一次）。
