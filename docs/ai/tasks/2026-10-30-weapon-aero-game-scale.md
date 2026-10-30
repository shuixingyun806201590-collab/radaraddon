# 武器气动游戏标尺重标定

- 执行/owner：本会话 GPT，用户直接指定；专项代码审查与数值验证：独立子代理。仓库正式专责/整合审查待执行，不冒充通过。
- 基线：`integrate-20261014@4a0eebe65b8a9a1002a74635d239ae3219c97bb9`。
- 分支：`balance/weapon-aero-100mps-20261030`；最终提交以GitHub HEAD为准。
- 状态：代码及所列离线检查完成；完整构建、实机、合线待验，未部署。
- 范围：根`MissileFlightProfiles`、`combat/CombatRangeConfig`、`fleet/FleetRound/S25OPhysics`、`flight/MunitionProfile`（仅普通炸弹）、`munition/BombDrag`、`munitions/big_cannon/CannonMissileProjectile`、`ordnance/OrdinanceBallisticFlight`、测试、TK-008及本卡/参数报告；第9节补齐`ai/tac/GaBallistics`与查看器同步。未占共享网络/存档/破坏入口。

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

## 9 合线回归修复（2026-10-30）

用户复现：本分支`7e68d79c`试合`integrate-20261014@a4a9ba19`后，GA规划器由198/0退为191/7。修复仍提交在原调参分支，由用户审查合线；不合并或部署。验证源码采用该整合快照及本分支气动改动，历史多轮负控使用真实`996b2d94`对象，逐个核验Git对象SHA。

### 根因与处理

- 查看器`BB`仍为旧阻力，`S25`仍为旧动力。现与`BombDrag`的LOW/NORMAL/HIGH（160/115/35 m/s标尺）和`S25OPhysics`保持一致；保留原常量同步断言，按生产常量数值核对。
- 规划器测试生成落点坐标的`HIGH_K0/LOW_K0`也写死旧值。80 m高度、93 m/s平飞的高阻弹水平射程由341.184变为188.963 m；旧夹具标注“短24 m”在新物理下实际短176.222 m。夹具现按生产阻力积分，原首弹短25 m门、每弹10 m间距、第四枚+6 m/末枚+26 m与JDAM抛投条件全部保留。`GaPlanner`本来已读取新`BombDrag`，没有修改其抛投/连投算法或放宽门限；原落点要求仍合理，无需用户改需求。
- `GaBallistics`的S-25瞄准积分另有旧副本，MAX/THRUST已同步为9.0/.13。查看器原来直接朝近似`heavyAim`发射，而生产`GaWeapons`已通过`GaBallistics.solve`从炮口解算；查看器补齐同样的S-25数值解算、炮口和发射惯性，保留原50×20 m落区要求。查看器目标只有点标记、没有VS实体碰撞，故其落点高度采用实际`ground(x,z)+4`，避免拿标记显示高度虚构碰撞面；这属于查看器场景适配，不声称完整VS接线等价。生产`GaWeapons`仍按真实输入的`strike.y+4`瞄准，未改。
- `test_ga_aim`的独立S-25重放读取实际弹体常量；移动目标按重放实际飞行时间推进，替代旧的固定120 m/s估时。代表场景实际2.700 s、旧估时4.041 s，对8 m/s移动目标虚增10.731 m位移。所有原误差门限保留。
- `test_ga_multipass`的旧JH-2隔离对照只在该项比较中统一两侧`BB`，控制合法气动更新这个变量；历史多轮故障复现仍用未经修改的旧查看器。2602局面只剩60个盘旋分支差异，1918个投弹/等待场景完全一致，8项变异检测仍通过。不增加差异白名单。
- 两个`test_game_scale_bomb_rocket/cannon`脚本的JDK按显式`--jdk`、`JAVA_HOME`、PATH中的`javac`依次选择，缺失时给出清楚错误；测试主体不变。

### 反例与验证边界

隔离负控精确复现191/7、802画面中96处决定不同；只修查看器而保留旧落点夹具，JDAM/首弹/第四枚/末枚原断言仍失败，证明这些断言未被删除或放宽。修正夹具后这四项通过。查看器同步动力后暴露出的两项S-25落区失败按上述真实瞄准路径修复，不改打击面。

### 最终回归

固定上述试合快照，JDK 21、Python与Node下执行，以下命令均退出0（`python tools/ai/`前缀）：

| 检查 | 结果 |
|---|---|
| `test_ga_planner.py` | 198过/0挂；802个Java/JS画面全一致；原JDAM与首/第四/末枚连投断言通过；两组S-25各16/16在原落区内 |
| `test_ga_flight.py` | 28过/0挂 |
| `test_ga_aim.py` | 29过/0挂；原28项保留，新增3000随机场景Java/JS数值解算方向对拍，最大逐轴误差0（门限1e-9）；独立重放S-25误差p90=4.6 m、最大6.1 m |
| `test_ga_multipass.py` | 41过/0挂；原历史故障复现和8项变异全部通过 |
| `test_ga_multipass_external.py` | 0失败；192008 tick Java/JS一致 |
| `test_game_scale_missiles.py` | 322708数值断言通过 |
| `test_game_scale_bomb_rocket.py` | 10034数值断言通过，不带`--jdk` |
| `test_game_scale_modular.py` | 10636数值断言通过 |
| `test_game_scale_cannon.py` | 900数值断言通过，不带`--jdk` |
| `test_missile_tuning.py` | 94903断言通过 |
| `test_missile_turn_radius.py`、`test_fleet_flight.py` | 通过 |
| `workspace.py check` | PASS，退出0；实际补齐文档/引用资源与617份AI源码，无占位文件；预算、链接和AI sense guard通过 |

JDK自动选择另验证显式参数、JAVA_HOME、PATH及无效JAVA_HOME回退；无效显式路径清楚报错（预期exit2，不静默忽略）。原`GaPlanner.java`逐字未变，规划器测试静态`check`调用点仍74处、执行仍198项。独立审查核对常量、夹具、JS数值移植与场景高度边界；无新增阻断。完整Forge构建与游戏实测仍以第4、6、7节的待验项为准。
