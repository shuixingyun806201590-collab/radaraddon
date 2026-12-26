# 近卫坦克：接敌、胶边界、移动爆反、殉爆弹塔与 RPG 断履带

- 状态：源码已合线、文件占用释放；2026-12-13 18:02开始，19:00收尾（UTC+8）。完整整包/原机实测与部署待环境，未标为通过。
- 执行：GPT ba11ae7bb8f9 root（控制器/目标源），guard_combat_validation（主炮等待），targeting_independent_review（胶边界）。
- 独立审查：creative_target_regressions 审 root 控制器；root 审主炮与胶边界。各自不审自己的生产实现。
- 构建负责人：本会话尝试真实 Gradle；原机整包、seal 与游戏运行仍需具有 D:/5 和海猴环境的构建会话。
- 基线：integrate-sead-dead-20261210@9cb522697f991731edfbb631b792a9d679ee3e13。
- 分支：fix/guard-retarget-20261213；源码提交：[dbb8fde5d7f16c920feb76f6d62bedebaf95e2f5](https://github.com/shuixingyun806201590-collab/radaraddon/commit/dbb8fde5d7f16c920feb76f6d62bedebaf95e2f5)。本地为与远端生产 blob 一致的局部快照，不是完整克隆。

## 1. 用户问题与范围

目标击毁后炮塔先回正，再重新转向敌人；应保持当前朝向并直接接续最近有效目标。补充截图指出 N90M 炮塔带走车尾上方四块，需留在车体。

占用：GroundGuardCombat/State/Cannon、GroundGunnery、GroundIfvTargets、guards_blueprint.py、两份 N90M NBT、专项测试及本卡/交接/经验。保留前轮创造主人所属步兵和 VS 船体攻击资格、现有 IFF、装填和 APS 规则。参考 TK-010 与 T72 装配链；不移动/删减车体几何、武器或控制块。

## 2. 固定验收

1. 当前目标死亡、移除、归属变化或失去视线时，立即开始新的最近优先搜索；有可见合格替补时同 tick 直接 aim，不先调用 idle/home。
2. 近邻步兵不因八分桶漏掉；只查询已有实体与船体，保留 64 玩家/128 步兵/32 候选的上限。每 tick 最多检查 8 个候选视线，遮挡候选跨 tick 顺序继续，穷尽后恢复 4 tick 搜索间隔。
3. 暂无目标的 N90M 保持炮座实际偏航/俯仰，继续炮口与装填更新，清除旧射击解；T72 等现有 hold 的行军回正语义保留。手动操作不抢写。
4. 换目标保留同一主炮实例与原 5.5 秒装填，新目标重新进行原射击确认；保留实际开火前身份、视线、曲线弹道及友军保护。
5. N90M 移动外壳为 59 上层炮塔块与 2 必要锚点支撑，共 61 块；原坐标 (5,-1,z=-2,-1,0,1) 四块仍存在车体且不被炮塔捕获。两锚点胶桥、T72、Z90M、炮管、APS 弹药与管理块位置不回退。
6. 新回归须以当前旧基线运行并产生相应行为失败；不能用编译失败冒充反例。真实源码/API检查、独立审查与真实整包尝试分别记录，未实机不能记为通过。

## 3. 已确认调用链

`GroundGuardCombat` 在旧目标失效后未重置 nextScan，原 acquire 的循环游标跳过最近排序前端；原本地步兵每轮只查一桶。`GroundGuardCannon.idle -> GroundGunnery.hold -> tick` 将空目标转成车头水平指令。

前轮补胶使炮塔连上；原 VMod 胶盒 `[5,-1,-2 → 6,2,2)` 向下覆盖车尾甲板四格。精确匹配这一个盒并把 minY 从 -1 收到 0，可使捕获 65→61，差集恰好四块。原蓝图夹具与历史证据保留。

## 4. 验证、提交与审查

源码候选已推 `dbb8fde5`，父提交 `4c7e4adc` 为本卡范围登记，完整远端树 `cba6aa54f447c5fc2cdd0a3013db3c7a6f695d6d`。本地只是一份局部快照，候选以远端完整树增加精确文件创建，未发布局部根树；70份只读补齐源码与原blob相同，未列为生产更改。生产清单见 [source-manifest](../evidence/guard-retarget-rear-20261213/source-manifest.json)。

- [接敌](../../../tools/ai/guard_retarget_20261213/README.md)：30场景164断言；旧基线成功编译，16行为失败/14保留通过。跨tick候选压缩时整数游标跳过最近者的独审反例已修。
- [炮角](../../../tools/ai/guard_cannon_hold_20261213/README.md)：实际15类，既有335断言、新6场景703断言通过；旧版新场景5/6失败。
- [胶合图](../../../tools/ai/guard_turret_rear_20261213/README.md)：61壳、精确四格差集；222原方块及非胶NBT不变。root独立验证保留在本卡evidence。
- [移动ERA](../../../tools/ai/contraption_era_20261213/README.md)：60断言；两个固定旧入口分别成功编译、行为失败；既有结构武器桥16287断言/3240几何及sight18复验通过。
- [RPG履带](../../../tools/ai/rpg_track_damage_20261213/README.md)：42份完整生产类，23场景720断言；旧3文件编译成功后17行为失败/6通过；3改动+2依赖类真实MC/Forge接口编译通过。
- [死亡生命周期](../../../tools/ai/guard_casualty_20261213/README.md)：实际core/casualty/rules/life/reset，20场景154断言；旧core接线14失败/6通过；旧池reset接线1失败/19通过。原生callback和结算[另验](../../../tools/ai/guard_casualty_review_20261213/README.md)12场景32断言，删AFTER gate的显式mutation产生2行为失败（不冒充历史源码）。
- [物理弹塔](../../../tools/ai/turret_blowoff_20261213/README.md)：802断言，包括完整solver653、真实MC snapshot20、实际handover16场景129；API编译与TAOV/Create/CBC固定原文来源分开记录。
- 前轮创造主人资产：最终真实core→controller→targets复验24场景72断言；最终接敌复验30场景164断言，输出在本卡evidence，未覆盖历史结果。235条旧目标/步兵规则与8类API先前复验保留。
- 完整构建实际执行 `bash gradlew reobfJar --offline --console=plain`：缺Gradle8.1.1发行包且下载报 `Network is unreachable`，在wrapper/bootstrap前置阶段失败，未进入compileJava/reobf/seal，无新jar及部署。见 [构建结果摘要](../evidence/guard-retarget-rear-20261213/gradle-reobf.json)。
- `workspace.py check`仍受既有交接/索引超预算和局部快照缺少其他模块链接/ai-sense checker影响；新两条经验均小于5KiB，未重排其他会话任务。所有行为/API边界及实机待验明确写在各suite。

## 5. 原机验收与部署要求

更新整包后重新生成 N90M 检验胶边界；已装配存档实体不自动重写旧胶。先布置多个分散步兵和玩家 VS 载具，连续击毁核查直接转向最近可见目标；遮挡全部目标观察保角/装填；手动接管再释放。转炮塔观察车尾四块固定、炮塔完整旋转。另验创造主人资产、主炮 5.5 秒/机枪 8 秒与整车四发 APS。

## 6. 用户同轮追加范围（18:18–18:22 UTC+8）

前五节验收保留。用户继续要求炮塔结构上的爆反有效、复用面包弹药架殉爆、参考履带诱导轮实现炮塔炸飞；触发为血量归零、AI 核心直接受击、火炮底座破坏，血条也归零。随后要求 RPG 命中自有履带走断裂/物理脱落，不能直接删履带方块。

- 执行：targeting_independent_review 负责装配体 ERA（ContraptionPanels、既有结构生命周期/坐标入口、CBC 装甲代理、RPG Collision/Terminal）；creative_target_regressions 负责惰性炮塔碎骸与原结构退役；guard_combat_validation 负责 RPG BlockBreak 和 TrackArmor/GiantArmor 原生损伤入口；root 负责死亡触发、血条/AI 终止与原弹药架效果整合。注册与共享文件修改先协调。
- 追加固定验收：移动炮塔 ERA 对 CBC 和 RPG 单次触发、只消耗命中格、同步与拆回不恢复；最近实体/世界命中遮挡仍正确，非 ERA 装甲与已消耗格不无限挡弹。
- 三种致命入口只对已初始化 N90M/Z90M AI 生效，持久终止驾驶、主副武器与 APS；实际 HP 与网络血条清零。重复命中/回调仅一次殉爆/弹塔；出生装配、池回收、入库、世界卸载和正常换维度不得误触发。
- N90M 弹塔保留实际炮管/外壳当前姿态与外观，从同一套原件移出为重力、碰撞、旋转的惰性碎骸；原炮塔不能还原或继续射击，不复制功能/库存，碎骸有有界生命周期。Native mount removal 必须在 disassemble 还原块前截获。
- RPG HEAT 命中履带接原生带板损伤与断裂链；HE 直接命中也破坏带板，邻接爆风保持原免疫。断后再次命中不删支撑块或重复掉落；普通方块仍遵守原 4 格/24 抗爆预算，ERA/笼网门控不绕过。
- 各专项须编译真实生产实现、说明替身边界并保留旧行为反例；新增跨模块链由未实现该链的 agent 审查。完整 Forge/实机/性能/部署仍分别报告。

## 7. 自检与原机余项

- [x] 固定验收1–6保留，无删除/降低；当前旧码反例均先编译成功。
- [x] 核心受击尊重 canceled、STOP_AT_CURRENT_NO_DAMAGE、保护区域；换状态/装配/回收不误判致命。
- [x] 真实 pool RETURN 清死亡状态与延时清理，防同船号/同原生船对象换模板误删。
- [x] 移动结构ERA、RPG原生断带、弹塔单套移交及原生结算都有限额/单次状态，未改全局炮弹pin或地形加载政策。
- [x] 新碎骸实体为独立注册；未修改旧包字段、网络编号或旧轮实体，新增存档字段向旧活车兼容。
- [ ] 具有原CBC edited/TAOV/Copycats的完整Forge运行、Mixin实际织入、双端渲染/存读、弹塔实际运动及性能验收。
- [ ] 原机成功reobfJar+sealCores后，按既有目标安全部署并重启；本环境不能宣称完成。

## 8. 独立审查与合线

控制器由creative_target_regressions独审；ERA/原生断带/碎骸及NativeDeath新增由root逐项读代码；root死亡链由targeting_independent_review独审并由另一agent执行真实接口编译。主要真实发现与修复见 [死亡链复审](../../../tools/ai/guard_casualty_review_20261213/README.md)；与当前炮角及物理接管顺序见 [碎骸集成审查](../../../tools/ai/turret_blowoff_20261213/review.md)。远端固定候选核对、最终API及PR/合并信息在收尾后追加，不把未运行实机项目标成通过。

### 18:58 UTC+8 最终源码验收

- [PR56](https://github.com/shuixingyun806201590-collab/radaraddon/pull/56) 已创建。控制器固定远端三个blob由独审重新读取一致；死亡子审远端25项回读、23份源/资源一致，manifest的42项生产改动全部匹配且无删除。[最终子审](../../../tools/ai/guard_casualty_review_20261213/FINAL.md)。
- [生命周期接口](../../../tools/ai/guard_casualty_api_20261213/README.md)8份完整生产类 javac 通过，源码前后未变；115条依赖声明保留原生可见性/泛型，3个Mixin入口与反射公有描述符另核。Forge签名overlay与缺失外部二进制的源码声明边界明确，仍不等于完整游戏运行。
- root对其他实现及NativeDeath/AFTER gate的审查见[总审计](../evidence/guard-retarget-rear-20261213/review.md)。结论为源码可合，实际整包/实机保留待验，不降低前述固定验收。
- 合线前整合线推进到 `453ac7ae`，新增另一会话登陆战。完整比较仅交接文件重叠；新的 FriendGroup 生成路径继续使用原 FriendlySoldier.owner UUID，未改本次索敌接口、伤害或炮塔入口。以当前完整树保留全部登陆战blob，并只合入本任务的交接行；本次42项生产hash仍与已测候选相同。见[integration-forward](../evidence/guard-retarget-rear-20261213/integration-forward.json)。

### 19:00 UTC+8 合线收尾

PR56 已正常 merge：`d7fbb705df63dcc6de2199f60b2eb2d510a0a987`，head `8d6343789dc49b1ee1b60685c79ff99dd0cf70f1`。合并树与最终已审树完全一致：`f2183cc3c0752428e09e5a7c99cd8dd00ca8b49c`；未使用强推。源候选到最终head之间，本任务42项生产blob零变化，另一会话9项登陆战生产blob全部精确保留。[合并核验](../evidence/guard-retarget-rear-20261213/merge-verification.json)。

本轮源码/证据已经交付整合线，文件占用释放。尚缺原机Minecraft整包运行验收、成功reobf+seal和安全部署；无可交付新jar，不把其他会话已有83DAD336包描述成包含本次PR。重新生成N90M才能应用胶区变化，已有结构不自动重写。
