# 地面池船挨一发就 0 血、躲着不动；步战车走 TAOV 池船（GV-16）

- 状态：根因由日志证实，修复离线已验 / 编译通过，运行待验｜2026-11-03
- 检索词：血 0% 重伤 隐蔽待机 卡着不动 ai-combat-mass removed=30000 HP_SPAN 血条 100000 VsPhysics.mass 池船 船号复用 步战车 TAOV default:IFV IFVW
- 来源：[GV-16 卡](../../docs/ai/tasks/2026-11-03-gv16-ifv-taov-hp.md)

## 事实
- `AiCombatMass.onPercent/onBurst/...` 把 `VsPhysics.mass(ship)` 传进 `applyFraction`；VS 2.3 下它常是 **100 t 默认值**（`VSCompat.getShipMass` 反射链拿不到）。TAOV 血条总量（`HP_SPAN`，由 `MixinAIManagerCombatMass` 每 4 tick 报）缺席时，一发 30% = 扣 30 t。14 t 的 T-72 等效质量直接到 1 kg。
- 乘员 `GroundTacCrew` 血量 = (等效/满血 − 0.75)/0.25；`GroundPlanner` 低于 `reengageHp` 0.3 → "重伤，隐蔽待机" 不再出来 = 用户看到的"卡在一个地方不动"。
- TAOV 池船号会复用：上一辆车的扣账（`BY_SHIP`）/血条不该带到新车。
- 修法：地面车建成时 `AiCombatMass.clear` + 按满血质量 `noteHpSpan`；`GroundTacCrew` 每拍补报（`spanKnown` 为假时）。**没改** `VsPhysics.mass`（全模组共用，改了会动所有武器的平衡）。
- 步战车（履带 / 轮式）现在和 T-72 一样由 `ifv_blueprint.py gen` 导出 TAOV 蓝图 `default-IFV(W).nbt`，`GroundTaovSpawn.keyFor` 选键；刷点 = 质心高（`gv.comAll`）+ 0.6 m，TAOV 把船质心 teleport 到那。

## 无效 / 别做
- 别只看乘员状态行的"血"：先找 `ai-combat-mass … removed=` 一行，removed 远大于车重就是单位错了。
- 别按 `TaovAISpawningUtils` 生成池权重 0 当"不会被随机抽到"：`selectVehicleFromPool` 用 `max(1, weight)`。

## 下次如何验证
实机打一发 AP 炮塔命中：日志 `removed` ≈ 0.3 × 0.25 × 车重，状态行血约 70%。不动 / 不开火看 `[GV-16] routed … without moving`、`开火闸` 两种行。
