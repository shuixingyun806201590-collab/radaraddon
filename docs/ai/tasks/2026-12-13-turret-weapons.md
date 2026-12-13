# TURRET-WEAPONS 机械动力炮塔重机枪 / APS 与坦克 AI 接入

- 状态：源码已合线、施工范围释放；2026-12-13 13:16 UTC+8 登记，14:21 由 GPT 3e5a295bcf60 接续触顶会话，14:25 完成五项返修复审，14:28:43 合并 PR50。构建/部署/实机边界仍保留。
- 来源：用户直接要求本会话接手 cannon_companion + cannon_mount + 强力胶结构上的重机枪/APS失效，并追加坦克AI使用 heavymachinegunstandlow、weapon_station_type_1_green；13:42 UTC+8 本轮更新登记：再接 ur77_launcher，明确这些 AI 武器均为虚空 CD 装填；随后追加 AI 坦克 APS 始终开启、不需红石。
- 执行：GPT 本会话 b77c4cd2036e 与三个隔离文件范围子会话；用户直接指派优先于旧模型分工。最终审查另由未实现相关源码的会话执行。
- 准入：真实源码/依赖链取证、隔离基线、GitHub交付、生产源专项及可用真实API验证；本容器缺原Windows整合包/edited CBC和Gradle缓存，不能冒充原机编译/游戏验收。
- 基线：integrate-sead-dead-20261210@863789e6b86a354ce432184222c224ae12f94d29；分支 fix/turret-weapons-20261213；本地稀疏快照只供开发，禁止推合成历史。
- 构建负责人：本会话完成可用验证并记录完整构建结果；发行/部署按 AGENTS_DEV_ENV 原机执行。源码提交待§5。
- 范围：contraption/weapon公共设备桥、TAOV companion姿态/交互/生命周期；bread HMG和hardkill APS；旧green武器站功能升级；UR77原生发射适配；ai/ground副武器接线和AI专用CD自动补弹；必要客户端/网络/注册/资源和定向测试。
- 分工：chain会话公共桥及Mixin；hmg会话HMG/绿色武器站；aps会话hardkill；root坦克AI、文档、源一致性与发布。共享修改先协调。
- 相关：TK-005、TK-010、TK-016、TK-022；已查技术/经验索引。
- 保留：Registry ID、其余武器/玩家电台/摩托化炮援、他会话机械化部队和IFV任务；不改物理参数或CBC/TAOV原生弹生死。

## 1 目标
玩家把重机枪与车载APS胶在TAOV companion带动的CBC炮塔上，装配后仍能交互、使用真实库存/供电并按当前姿态工作，拆回/重载保持状态。坦克AI识别并使用真实安装的 heavymachinegunstandlow、weapon_station_type_1_green 和 ur77_launcher，按用户追加要求以 CD 自动补充原武器弹仓，再调用原生发射；遵守射速、朝向、玩家优先和友军保护。用户最新装填规则覆盖早期“AI也必须携带弹药箱”的实现假设。AI 坦克 APS 由活动控制器逐 tick 维持开启，以原生冷却拦截；AI 接管期间不耗真实弹药/FE，退出后恢复原开关及真实资源路径，存档不得自行授予 AI 权限。

## 2 已证事实与不变量
- TAOV0.7.21 companion按左侧CBC mount装拆，自己创建BearingContraption；不是CBC炮身的同一结构。原服务端不推进angle，客户端另加单炮left平移和yawOffset。Create点选/碰撞使用toLocal/toGlobal与bbox，需同源；不能改变anchor后又让makeStructureTransform重复left平移。
- Create0.5.1.j普通结构不运行任意BE，TAOV companion也不tickActors；仅注册MovementBehaviour不足。服务端readBlocksCompound不自动恢复全部BE，已有ContraptionSnapshots可复用。
- HMG依赖世界scheduled tick(3tick)、实际世界BE/座位/GUI寻址，且空碰撞块未进movement check。Fire本身不能代替射速门。
- hardkill APS依赖真实BE ticker、原位置setBlock、周边/船上供电及TurretFrames→VS帧。不能把结构local坐标拿去读写真实世界。
- weapon_station_type_1_green在该基线是BreadStaticBlock纯模型；要执行用户要求必须升级功能块，保留ID/外观/朝向并为旧无NBT状态创建空库存，不能造弹药。
- Create保存的是StructureBlockInfo.nbt，setBlock网络仅state；需明确当前物品真相源、脏NBT回写和客户端同步，不能形成mountedStorage/BE两份库存。
- TK-005：父∘子旋转唯一、交互在Create未处理时回退；TK-010：不改变装炮→companion→真实质量重置顺序；TK-016：存取守恒、只读已加载、同一设备单一持有者；TK-022：已有自制座圈留位与TAOV捕获BE是不同模型，不照搬标签。
- FakeLevel守卫、客户端类隔离、顶层运行数据类、不强制加载、不pin/discard原生弹；旧NBT/协议语义变化需写清兼容和版本。

## 3 实现约定
- 公共桥以实体UUID+local位置识别设备，复用当前真实BE/库存；只服务白名单设备，不运行任意BE。
- 统一正逆位姿涵盖普通Create与TAOV companion/VS；交互距离、枪口、扫描、座位、瞄准和客户端画面同源。
- 回退交互、唯一服务tick、结构state/NBT提交、存档拆回和客户端NBT同步贯通；玩家手动与非 AI APS 保持原生库存/供电规则。三种坦克AI副武器允许用户明确授权的CD自动补弹，原武器实际发射仍扣自己的弹仓，失败发射不记成功。
- HMG保留射速、实际接受发射才扣弹、手动控制优先。APS保留车型、白名单、扫描预算和冷却；活动 AI 坦克 APS 使用两 tick 到期的逐 tick 控制租约，虚拟资源仅用于当下拦截，不改写真实库存/FE，也不在拆装后留下永久免费权限。
- 坦克副武器扫描真实本车设备，复用现有目标/阵营和实际射击入口，不用装饰品位置伪造弹、不把HMG变成主炮。
- 具体公共API与包版本在实现后记入§6；不存在客户端信任任意坐标/实体的控制入口。

## 4 固定验收
1. 明确读完CBC mount→TAOV companion→胶块捕获→Create交互/tick/保存链；四朝向、单/双炮的姿态与点选/枪口一致，不破坏拆回位置。
2. HMG原三枪/支架可捕获；装配后装弹、操作座、GUI、换弹、瞄准和射击真实可用；地面/VS/自制座圈既有路径回归。
3. 两结构相同local不串枪；失效/已拆/远距/错误宿主请求被拒绝；手动玩家或车组优先于AI；服务端射速及单次扣弹成立。
4. APS型号1/2/3绿沙的装填/开关/状态、结构内及母船供电、瞄准拦截、空弹断电关机全通；AI 坦克例外：不需红石并维持原生冷却拦截，原库存/FE不变；死亡、退出控制、宿主变更、卸载重载/拆装后的租约与原开关恢复正确。不写错世界格，不改变白名单和预算。
5. 保存、卸载、重载、拆装的库存/弹链/弹数/FE/CD/姿态守恒；Create挂载存储与BE没有重复物品；客户端NBT/状态及时对应真实服务端。
6. 旧green ID升级保持原外观/朝向和空库存兼容；坦克AI发现并使用三个指定实物，CD到期自动补充真实弹仓、原生射速/射界/成功回执，不抢人工，不误伤同侧；扫描/重载/拆装不重置CD，UR77保留其原生发射与爆炸链。
7. 主炮、现有并列机枪/重型IFV武器站、普通Create/自制炮塔、便携APS相关路径不回归；不改他会话机械化/炮援代码。
8. 定向验证执行真实生产代码，至少一个相同旧源反例失败；明确真实依赖与facade边界。必要完整reobfJar/seal结果如实记PASS/BLOCKED/NOT_RUN。
9. 独立审查逐条结论、远端完整树/真实基线/生产blob一致，合线不覆盖其他会话；原机多人/专服/实际edited CBC和完整游戏验收单独列状态。

## 5 自检
- [x] 已推源码与证据，提交：[0282fd5bd1ec061c9ad9e91ddc23b8ed670e5e31](https://github.com/shuixingyun806201590-collab/radaraddon/commit/0282fd5bd1ec061c9ad9e91ddc23b8ed670e5e31)；本轮候选再合入 0becd7f4687aaaa5a8e1953c3172afc05503582a 的最新机械化/步兵改动，保留双方语言条目和交接。首轮生产86个、280交付文件已全部远端blob核对；独立审查返修后生产91个，再并入8e4c3bb270fd8c4fe75fa5a67f4a92a24b314728的已合线步兵投掷任务，最终候选复核见§8。
- [x] 行为回归及旧源反例：桥 16287 + 18，另17条真实上游/Forge运行侧契约；HMG 175、模型 64、原生RCWS分组34；APS 26 场景 203；secondary 107 + 9 + 69；UR77 146、原状态机 69/0。HMG 3个原始源及1个旧候选seat、RCWS原始Sim、APS原始Frame、坦克原始入口、UR77的4个旧源控制均编译后按预期行为失败；桥3240组姿态中旧TAOV在2700组复现偏差，原候选common注入被相同17项契约准确拒绝。APS另存发布前syncRounds旧状态重开缺口的真实复现。各 evidence 与 README 记录真实执行源、hash和边界。
- [x] API/完整编译：最终117个完整生产类 + Screen的10个原文修改方法使用真实MC 1.20.1/Forge/JDK通过，包含完整RcwsRoundService/Sim/Round、StationKey及6个Mixin；Create/CBC/TAOV/部分同项目依赖只验来源固定的声明。真实 `reobfJar --offline --no-daemon` 在 Gradle 8.1.1 wrapper 下载失败（无缓存、Network is unreachable），BLOCKED；sealCores/运行 jar/部署/游戏 NOT_RUN，见 build-evidence。
- [x] 存取/网络/静态生命周期：同 BE 唯一库存、MountedStorage 旧存迁移/失败回滚、脏 NBT、UUID/Level/船号/实例、scope恢复、卸载清理；协议 contraption_weapons=2、bread_mw=5、rcws=4；UR77 存档版本2向后兼容1，增加可选 entity UUID/local；AI 补弹CD在设备持久数据，APS保存仅恢复标记，不保存虚拟资源权限。
- [x] 合线差异初查：当前整合线 0becd7f4687a 比基线前进5提交，生产交叠仅中英文语言资源，另有 HANDOFF 文本；机械化/步兵代码没有本轮改动。后续8e4c3bb270fd的步兵投掷链与本轮无生产文件交集，交接仅保留双方条目。最终合并候选、远端blob与独立审查见§8，未经审查不合线。

## 6 结果
实现及定向自检完成，源码已交付；返修候选 `99244a52c0e053709233e7a26aacaab5f2df0308` 经五项独立复审通过，已于 **2026-12-13 14:28:43 UTC+8** 合并 [PR50](https://github.com/shuixingyun806201590-collab/radaraddon/pull/50) 到 `integrate-sead-dead-20261210`，merge `52969e985bfc41111e619d601ece0f1100a18c0f`。合并后的完整树与已核验候选完全一致，[回执](../../../tools/ai/turret_weapons_20261213/review-resume/merge-receipt.json)。本次接续只完成复审与交付记录，不追加生产修改；施工范围释放，无新 jar / 部署结论。

- 公共桥贯通捕获、唯一 tick、实体 UUID/local 点击、真实当前 Create→VS 位姿、设备 NBT/客户端同步、保存与拆回。TAOV 数学帧补单炮 left/yawOffset，并从 CBC 链刷新服务端角度；拆回保留原零旋转和单次 left。
- HMG 继续使用原生 CBC AP 弹和实际接受发射回执，保留3 tick射速、操作座/GUI/瞄准、手动优先及真实弹链。绿色旧武器站 ID 从纯模型升级为真实 MG RCWS，原模型57件精确分底座/支架/枪身，保留UV和朝向；旧空NBT设备初始为空仓。
- 坦克接入低座 HMG、绿色 MG RCWS 和 UR77 实物。AI 空弹后分别等60 tick补150发、100 tick补250发、61 tick补一发爆破索；按原生弹仓/发射成功扣弹，扫描/拆装不重置装填计时。使用现有自身目视目标、实际射界/弹道和友军阻线；进攻每tick最多服务4件，逐20 tick重扫本车已加载设备。
- UR77 保持原生 SavedData 接纳、52 tick释放、260 tick铺设、360 tick起爆链；发射前只读预演原生地形走廊，当前及延时预测目标都须落在有效爆破带，友军步兵/其他船体占带拒绝发射。前格归同结构后格交互，UUID/local 与原挂点拆离/移除状态贯通；声光反馈失败不回滚已接纳的真实发射。
- AI 坦克 APS 每tick独立维持，无需红石，不受进攻服务预算限制；保留原型号、原生10 tick冷却、扫描/转头/来袭白名单。AI有效控制期间用虚拟资源拦截，真实弹药/FE原值保留。两tick租约到期先恢复原开关，存档/重载、死亡、换宿主、实例替换和第一下手动交互有回归保护。玩家 APS 保留同色基座、真实弹药和FE路径。

证据根目录：`tools/ai/turret_weapons_20261213/`；技术经验已更新 TK-010。实机验收仍须覆盖实际 edited CBC/TAOV/VS、多朝向单/双炮、胶捕获/右键/操作座、移动拦截/射击、存档拆装、专服客户同步。

独立审查返修已实现五项：客户端独有`handleBlockChange`移出common Mixin；旧HMG座位按当前真实占用关系清理，保护同tick新座位；原生RCWS按UUID/local完整键分组，保留旧long调用兼容，两远距短轨迹不再并成巨型查询盒；UR77可选反馈异常按设备限频记录完整堆栈且保持真实发射成功；绿色模型新路径只捕获RuntimeException并保留堆栈。对应真实旧源/旧候选反例与修后结果在上述目录，最终远端复审见§8。

## 7 风险与未知
真实edited CBC/TAOV运行、库存捕获与客户端同源需要专项验证；上游源码和历史卡不能代替实机。原交接已超预算，本轮只维护自己的短条目。

## 8 独立审查
首轮候选 `9cbde1855dd2cdbb6f7dd955442f375d5f6edfae` 经独立审查为“修后合”，记录保留在[完整独立报告](../reviews/2026-12-13-turret-weapons-review.md)。返修提交 `99244a52c0e053709233e7a26aacaab5f2df0308` 已由接续会话及两名新的独立子审复核，**五项返修通过，源码允许合线**。HMG 175（换座28）/ RCWS 34 / server-side契约17 / UR77 146及精确旧候选反例均过；117完整类API既有证据的源hash仍一致。325个交付路径（93个src路径）远端blob全部一致，且以最新整合线完整树仅叠加预期文件可精确重建候选完整树。固定验收未删改，原机reobf/seal、真实Mixin/专服/多人/存档及实机均仍待验。[本轮完整核验](../../../tools/ai/turret_weapons_20261213/review-resume/candidate-readback.json)。
