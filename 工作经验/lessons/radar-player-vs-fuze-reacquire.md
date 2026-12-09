# 玩家 VS 的雷达近炸与主动重捕

关键词：雷达弹擦过、红外命中玩家船、无anchor、同目标重捕、snap为空停扫、radar-flight。

## 证据与根因

12月9日用户反馈红外已击中固定玩家载具，雷达弹未中。日志红外shot3目标118，原生结果确认 `shipBroken=60`；三发雷达弹和PN记录缺逐弹目标，不能把附近地面爆炸认作指定导弹终点。运行包 `build=unknown dirty=true`，不能据新增日志确认完整提交已安装。

- managed RF 使用接收器观测制导，不选 `ShipAimAnchor`；旧通用近炸要求anchor，BAL1的 `PlayerAirFuze` 又不适用玩家目标。真实MGS分支回放：冻结玩家船旁4米、精确5米及运动船擦过均漏触发。
- `AirborneTrackFile` 过期会释放capture，runtime却仍保存同一目标ID；按“ID改变才申请capture”会让重新出现的回波一直停在候选。
- MGS的空预测早退位于弹上RF查询之前，主动弹没有机会重新扫描，旧20 tick节点还会删接管记录。

## 修改与不变量

通用近炸增加仅限managed雷达AAM的真实船壳检查，保留5米和既有观测距离gate；最多三条有限射线，空AABB/空船心不是接触。只给引信爆点，不向导引头写物理真值或补anchor。用 `VsPhysics.loadedShipById` 保证同维已加载目标，FakeLevel与 `fuzeTargetOk` 在读船前。原BAL1、IR、armed、ownship、诱饵和直接接触路径保留。参照 [本舰保护](../tech/TK-012-own-ship-guard.md)。

`requestCapture` 每次幂等调用，已经活跃不重置；过期后必须凭新回波重新捕获。仅已主动的ARH在空预测时继续现有3 tick RF查询，200 tick无观测清理，无观测仍hold并跳过引信。零速回退使用原世界发射光轴，不能用普通实体视线公式代替箭弹光轴；半主动不会因此变成主动。

诊断 `[radar-flight]` 仅机载玩家挂架雷达弹；32过程+各1引信/终止/成功提交，NBT保留硬额度。原生结果追加完整blastId/sourceUuid，弹体与owner身份分开。未知距离保持NaN，终止或入队不等于伤害，缺end也不等于未爆炸。

## 验证与边界

执行 `tools/ai/radar_seeker_reacquire/run.py`、`tools/ai/test_radar_player_vs_fuze.py`、`tools/ai/radar_flight_diagnostics/run.py`。生产Java方法/航迹类在Minecraft和VS边界替身下执行；同一近炸要求在旧代码确实失败。具体前后输出、审查结果见[任务卡](../../docs/ai/tasks/2026-12-09-vs-target-reacquisition.md)。

三条朝船心射线不覆盖所有不规则外翼；原观测中心gate、既有未加载fallback等仍在。不要据离线通过宣称实机必命中，也不要先扩大G/爆炸半径或用目标真值替代实际观测。当前环境无整包构建依赖，jar与真实VS损伤仍待原环境验证。
