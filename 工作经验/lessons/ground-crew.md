# 地面 AI 坦克乘员战术（GV-11）：打烟、抢修履带、脱离接触、危险区寻路

- 状态：离线对局台（真车闭环 + 真火控 + 会还击的敌车）已验证；游戏内未验
- 适用范围：`ai/ground/tac/GroundPlanner.crew/repair/breakContact`、`GroundSmokeField/Sight`、`GroundCrewPort`；游戏侧 `GroundTacCrew`、`GroundSmokeWorld`、`GroundCrewHits`；2026-11-02
- 检索词：打烟 烟幕 smoke 抢修 修履带 repair 脱离接触 break contact 掩蔽 cover 危险区 penalize 原地等 wait 炮线 打墙 血量 hp 挨打 ShipDamageEvent
- 来源：[GV-11 卡](../../docs/ai/tasks/2026-11-02-gv11-crew-tactics.md)、`tools/ai/test_ground_tac.py`

## 事实与根因
- 危险圆盘（`GroundNavMap.penalize`）压在车身下 → 局部采样每个候选都比"停"贵（`penaltyCap` 5 > `wStop` 4）→ 车在开阔地原地 `wait` 挨打（台架 tac_break_dry：撤离 12 s 没动）。挨打点要等车开出圆盘再登记；敌车近区只在车在区外时登记。
- 感知眼高 3 m 越过 3 m 墙、炮口 2.5 m 打墙：躲墙后打了 7 发进墙。开火另要炮口（炮耳 + 0.5 m）到目标的高度图线不擦地。
- 掩蔽点第一次搜常失败：后面的区块导航还没建，`drivable` 回假。先背向威胁开，每 `searchRetry` 刻重搜。
- 掩蔽只认地形（`terrainOnly()`）：烟会散，烟后面不是掩蔽。
- **MC 1 m 台阶**（用户 11-02；台架山脊原是浮点高度）：导航图坡度按 ±2 格算，21° 的台阶坡被局部读成 27°（0.5 > T-72 规划上限 0.45），格子被封、局部采样一直 wait，台阶山 79 s 才开火。改 ±3 格最小二乘（`gradSpan`）后 13.7 s；±4 抹平真坡边、"只在超限格替换"被 GV-2 运动学裁判（同用旧 ±2 公式）判失速，均无效。
- MC 整格地形 + 炮高 2.0 m / 行走部 1.2 m：坡顶只有 1 m（挡不住车体）或 2 m（挡炮），平地上几乎没有车体掩蔽位；蓝图炮耳在第 2 层（≈ 3 m），第二阶段按蓝图设 `gunHeight`。
- 血量 = TAOV 判死线余量 `(有效质量/满血 − 0.75)/0.25`，满血取见过的最大有效质量（单位在炮塔组装后才建）。

## 修复与无效尝试
- 有效：抢修中挨打即停工（`repairQuiet`）：敌炮看着时只有放烟才修得成。
- 有效：受伤（< `breakHp`）只从车体掩蔽位再战，< `reengageHp` 不再出战；否则脱离后马上出去又被打死（台架两次复现）。
- 无效：危险圆盘直接放在当前车位（见上）；烟的冷却也卡撤离烟（撤离不等冷却）。

## 下次如何验证
`python tools/ai/test_ground_tac.py --only=tac_break,... --replay=DIR`（事件 `HIT by`/`smoke`/`break contact`）；游戏内日志 `[GV-11]`、`/radar_ai ground status`。

## 定位入口
`GroundPlanner.crew`（放烟 / 危险区 / 分支）、`repair`、`breakContact/coverSpot`、`hide`；`GroundTacCrew.update/repaired`；`GroundSmokeWorld.screen`；台架 `GroundTacBench.Crew` 与武装目标循环。
