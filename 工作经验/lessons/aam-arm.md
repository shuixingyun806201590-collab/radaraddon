# 命名空空弹（R-37M/AIM-54C/AIM-260A）近距无伤害、日志无行

2026-11-02；离线替身验证，编译与实机待验。[任务卡](../../docs/ai/tasks/2026-11-02-named-aam-damage.md)。

## 已证
- 命名空空/防空弹（FleetRound.airDefense()）原用通用 25 tick 保险；R-37M 约 22 tick 到 120 格。此前未武装：MGS 不近炸（canDetonate=armed&&!ownHull），接触时 NavalWarhead.explode 无日志拒爆、stopDud 碎弹。改为 `MunitionArmingRule.AIR_DEFENSE_TICKS=8`（AI 空空弹本来是 8/12）；挂架/AI 写的引信仍优先。
- "没有 blast 行"不能证明被拦：DestructionTrace 对没碰到船、也没剂量的空爆不出行；NavalWarhead 成功时以前也不打日志。
- MGS 兜底（unloaded_target_fallback）路径上，isArmed 在同一 tick 先当了引信门，所以不是 isArmed 拦的。

## 未证（留卡）
- 11-01 21:31 那发：目标船未加载 / 战役情报点偏离真位置 → 空爆打不到东西。新日志 `NAVAL-DETONATE ... target=(loaded=,campaign=)` 可判定。

## 诊断行
- `[fleet-burst] <弹> naval-refused=<unarmed|terminal_refused|entity_damage_refused> armTicks= inLaunchShip= spawnDist= launchShip= target=`
- `[weapon-destruction] terminal refused reason=<foreign|no_world_point|already_terminal|not_server_level|no_world_center|start_cancelled>`：每个原因每秒最多一行，并带被压掉的条数。

## 不要
- 不要把保险整个去掉，也不要吞掉 isArmed：保留 occupyingLaunchShip、isOwnShipBlast（5 s 窗口）、地面发射 12 格和通用 ARMING_TICKS 25（鱼雷/炸弹）。
- 回归：`python tools/ai/test_named_aam_damage.py`（`--rev 024cb3e4` 旧码 16 项失败，`--mutants` 9/9）。

## 相关：空空弹打到地面单位
见 [AIR-GND-1 空中目标判定](aam-air-only.md)（11-04）。
