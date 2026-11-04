# 玩家导弹打战役 AI 飞机命中低：箔条每 tick 重掷 + 锚点近炸

- 状态：BAL1 已改，基准/替身过；编译、游戏待验
- 适用：`AamSeekerLogic` 箔条、`IrSeekerFlight` 热焰、`MissileGuidanceSystem` 锚点近炸、`CampaignCombat` 虚拟单位近炸；2026-10-29
- 检索词：`pChaff` `level.random` 每tick `TYPE_BOTH` `TacWeapons.flares` `aam_anchor_proximity` `pm_chaff` `pm_flare`
- 来源：[BAL1 任务卡](../../docs/ai/tasks/2026-10-29-bal1-player-missile-feel.md)

## 事实（`tools/ai/test_bal1_player_missile.py --table`）
- 战役飞机离玩家 1800 格内实体化成 VS 船（TacPilot/Ace 飞），1800 外是虚拟单位。虚拟路径本来就高（雷达 98%、红外 100%）：问题不在这里。
- TacPilot 在 TTI<4 s 每秒撒 4 枚 `BOTH` 诱饵，同时算热焰和箔条。雷达弹的箔条骰在 `AamSeekerLogic` **每 tick** 掷一次（4 枚约 38%/tick，贴视线 55%），一轮下来必被骗：旧命中 **0%**。
- 热焰峰值 2.5 JET×(1−0.35) 压过 1 JET 的飞机：旧命中约 19%。
- 雷达弹近炸只量到发射时那一格锚点（`ShipAimContact.proximity`，5 格）：5 格内擦过机体只有 55% 起爆。虚拟单位近炸量到机体中心 3 格（机体 12×4×15），约 1.5% 擦过不炸。

## 修复（只对“玩家弹 → 战役飞机”，`PlayerAirFeel.applies`）
- 箔条：每枚诱饵只掷一次（弹 UUID×诱饵 UUID 确定性哈希），概率 ×`pm_chaff`=0.25；其他弹仍用 `level.random` 每 tick 掷，随机序列不变。
- 热焰：战役飞机放的热焰在玩家红外导引头里视在热 ×`pm_flare`=0.3（`IrHeatSource.launchShip`）。
- 锚点近炸后补真实船体扫掠（`PlayerAirFuze.hullPass`，≤`pm_fuze`=5 格）；虚拟单位改为扫掠相对线段量到机体盒（`CampaignAirFuze.bodyPass`）。
- 结果：红外 19%→51%，雷达 0%→42%（仍约一半被诱饵骗走）；无诱饵时不变。`pm_feel 0` 全回旧行为。

## 无效/不做
- 只把箔条概率乘 0.1 仍每 tick 掷：0%→3%，没用；根因是重掷次数，不是单次概率。
- 红外弹打虚拟单位加扫掠近炸：旧“掠过”规则已经 100%，基准无差，已撤回。
- 虚拟单位的诱饵/规避（`pm_decoy`/`pm_evade`）默认保持 1，只留可调。

## 验证
`python tools/ai/test_bal1_player_missile.py`（`--old` 应失败，`--mutate all` 应全杀）；游戏验收见任务卡第 4 段。

## BAL-2 防空小弹头打船过猛（11-04，[卡](../../docs/ai/tasks/2026-11-04-bal2-small-ad-damage.md)，实机待验）
- 单兵防空/近距格斗弹 power 16（远距空空 18）：打船 0.34/发、坑半径 25.6，同重航弹。
- 改：`AirDefenseTier` 按弹头分档，只对"船"（复用 isAircraftType/CIWS airborne，附近有飞机不降）压血条 0.02/0.04/0.07/0.12 与拆块当量 3/5/7；对飞机原值，接 `AiCombatMass.onBurst`。
- 别全局降 power：玩家飞机只有拆块通道。
- 验证：`python tools/ai/test_bal2_small_ad.py`（`--table`/`--mutants`）。
