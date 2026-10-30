# 武器气动游戏标尺重标定

- 执行/owner：本会话 GPT，用户直接指定；专项代码审查与数值验证：独立子代理。仓库正式专责/整合审查待执行，不冒充通过。
- 基线：`integrate-20261014@4a0eebe65b8a9a1002a74635d239ae3219c97bb9`。
- 分支：`balance/weapon-aero-100mps-20261030`；最终提交以GitHub HEAD为准。
- 状态：代码及所列离线检查完成；完整构建、实机、合线待验，未部署。
- 范围：根`MissileFlightProfiles`、`combat/CombatRangeConfig`、`fleet/FleetRound/S25OPhysics`、`flight/MunitionProfile`（仅普通炸弹）、`munition/BombDrag`、`munitions/big_cannon/CannonMissileProjectile`、`ordnance/OrdinanceBallisticFlight`、五份测试、TK-008及本卡/参数报告。未占共享网络/存档/破坏入口。

## 1 目标
音速100、战斗机约105、螺旋桨约60m/s。按弹种重标定本模组武器，保留默认世界倍率2.5/2及显式存档倍率；不改飞机AI。

## 2 技术卡与不变量
已读TK-008、TK-002、missile-aero-energy及AGENTS/WORKFLOW/REVIEW/分工表。保留/400换算、转向不增能、无动力不灌速、载机惯性不重复缩放；分频观察不关闭每tick控制、MISSED不复活、不调大近炸掩盖问题。积分器、Registry ID、存档格式、协议、弹头、诱饵规则不改。CBC/TAOV坐标边界保留，不pin/discard修坐标。编译、替身、实机分开记录。

## 3 实施
完整数值、覆盖与未改路径理由见[参数报告](../../balance/weapon-aero-20261030.md)。21个制导Fleet型号、通用导弹、模块模式、炸弹两条运行时及S25分别处理；速度/推力/二次阻力配对，部分慢弹延长动力段。低速AUTO/LOW与炮射导弹只在速度低于动力上限时补能，保留超额载机/炮口惯性供既有阻力消散。
PBK/滑翔、短燃火箭巢、托管kind1、按布局计算HE/AP、CBC炮弹/RAP/HeavyRocket、外部弹药/水中武器/hitscan审核后保留；不宣称这些都被改值。

## 4 验收
- [x] 隔离分支GitHub交付，参数上限和实测速率分列。
- [x] 新测试编译真实生产类/方法，60/105直线闭合；平台惯性、有限积分、无动力、S25短燃。
- [x] 默认/显式存档/重置幂等/单次倍率保护，新测试在旧基线失败。
- [x] 原命中半径、过靶、地形断言未放宽。
- [ ] 完整reobfJar --offline与sealCores：缺固定libs/Gradle缓存，未构建。
- [ ] 默认倍率完整制导、近距VLS、地形/VS/CBC/多人实机。

## 5 验证
新`test_game_scale_missiles`通过322708数值断言（33档长积分+14次直线闭合，不是独立场景数）；`bomb_rocket`10034（含10000步有限性）；`modular`10636；`cannon`900。四组在旧基线均按预期失败。已有`test_missile_tuning`94903通过，`test_missile_turn_radius`通过，`test_fleet_flight`全型号接近/离架通过。主代理重新执行了上述当前版本检查。
独立审查核对17处阻力配对、23个Fleet ID/射程/弹头和动态燃烧截止；未见新增阻断。过期“远距比SAM慢”注释已修正。

## 6 失败与限制
旧fleet测试固定600tick使新基础1/1慢档未飞到1000格便超时；仅改窗口为max(600,距离/(基础上限×.6)+200)，保留命中/地形断言。初版慢弹推力不足，按原离架断言修正后通过。
另试全fleet测试应用默认2.5/2，旧基线已有ONIKS近距200格扑空，调参期间也出现地形失败；未放宽容差掩盖。默认倍率完整制导场景继续待验；直线闭合不等于命中率。
原`test_munition_kernel/g2_core`基线缺FoxGuideLog/SeekerGLimit测试编译依赖，未进入断言；新测试实际运行同一刚体内核。独立6DOF IR未改且未完整追击验收。没有Forge、游戏、专服、封存或部署成功结论。

## 7 后续发布
整合负责人审查后，在既定构建机封存构建并补默认倍率实机回归，再部署。云环境没有固定依赖jar、Gradle离线缓存或Windows部署目录。部署后双端同jar完全重启；没有蓝图入库数据变化。旧手调倍率继续生效，需默认值时沿用`/radarmissile reset`。

## 8 审查结论
独立子代理专项检查和主代理差异复核完成；仓库正式专责验收/合线待执行。未删除未完成验收项。
