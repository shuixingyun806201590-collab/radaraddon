# AI 坦克炮塔装不上：VS 建船会断开 CBC 炮链；失败要分清四条静默返回；装不上就熔断

- 状态：VS×CBC 断链已证（反编译 + 替身）并修；"did not assemble" 具体路径静态未定论，靠新日志；游戏待验
- 适用：`ai/ground/body/GroundTankBuild` `GroundTurretProbe` `GroundTurretWhy`、`CampaignGroundTanks` 熔断；VS 2.3.0-beta.10、Create 0.5.1.j、CBC 5.8.2（包里是 5.8.3edited）；2026-10-30
- 检索词：turret did not assemble 刷了又没 删船重建 relocateBlock onRemoveCannon Connections invalidCannon gv8 熔断
- 来源：[GV-8 卡](../../docs/ai/tasks/2026-10-30-gv8-turret-assemble.md)

## 事实与根因
- VS `relocateBlock` 存 BE 后把源格设成空气 → `onRemove` → CBC `onRemoveCannon` 清掉仍在世界里邻块朝它的 Connections；7 对全断。CBC 从耳轴组炮 `invalidCannon`（被 TK-005 吞掉），炮管留在车体上：转台能装，炮没有。
- 原 `turret did not assemble` 把四条静默返回吞成一句。原版三件套下逐条推演都走不到（卡第 2 段 b），剩改版 CBC / 其它附属模组 mixin。

## 修复与无效尝试
- 有效：`createShipWithBlocks` 后立刻按蓝图在船坞重写 BE 数据并核对 Connections（`restampData`）。
- 有效：`GroundTurretProbe` 第 1 次失败就打 `[GV-8]`（路径代码、Create 异常、TEL 状态 / 朝向、telYard 与实际 TEL、锚点、护栏、胶、炮链）；转台装上但无 CBC 炮 = `gun-missing`，不算成功。
- 有效：连续 3 次炮塔失败熔断，暂停地面 AI 10→20→40→60 min（同 `ground_ai 0` 路径，静态 T-72），建成一辆清零。
- 无效 / 不做：加大重试、改退避（失败确定性）；保留无炮车体（不会打的活靶）；改 `ordnance/*`。

## 下次如何验证
`test_ground_blueprint.py`（vs-relocate-*、turret-why）、`test_ground_campaign.py`（camp_turret）、`test_ground_gunnery.py`（gv8-gun-assembles-after-ship）。游戏内日志有 `[GV-8]` 时，代码字段就是那条路径。

## 定位入口
`GroundTankBuild.restampData/assemble`、`GroundTurretProbe.explain/gunMounted`、`GroundTurretWhy.classify`、`CampaignGroundTanks.turretFailed/enabled`、`GroundCampLedger.turretTrips/turretPause`。
