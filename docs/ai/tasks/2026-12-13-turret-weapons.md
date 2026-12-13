# TURRET-WEAPONS 机械动力炮塔重机枪 / APS 与坦克 AI 接入

- 状态：进行中；2026-12-13 13:16 UTC+8 登记。
- 来源：用户直接要求本会话接手 cannon_companion + cannon_mount + 强力胶结构上的重机枪/APS失效，并追加坦克AI使用 heavymachinegunstandlow、weapon_station_type_1_green；13:42 UTC+8 本轮更新登记：再接 ur77_launcher，明确这些 AI 武器均为虚空 CD 装填。
- 执行：GPT 本会话 b77c4cd2036e 与三个隔离文件范围子会话；用户直接指派优先于旧模型分工。最终审查另由未实现相关源码的会话执行。
- 准入：真实源码/依赖链取证、隔离基线、GitHub交付、生产源专项及可用真实API验证；本容器缺原Windows整合包/edited CBC和Gradle缓存，不能冒充原机编译/游戏验收。
- 基线：integrate-sead-dead-20261210@863789e6b86a354ce432184222c224ae12f94d29；分支 fix/turret-weapons-20261213；本地稀疏快照只供开发，禁止推合成历史。
- 构建负责人：本会话完成可用验证并记录完整构建结果；发行/部署按 AGENTS_DEV_ENV 原机执行。源码提交待§5。
- 范围：contraption/weapon公共设备桥、TAOV companion姿态/交互/生命周期；bread HMG和hardkill APS；旧green武器站功能升级；UR77原生发射适配；ai/ground副武器接线和AI专用CD自动补弹；必要客户端/网络/注册/资源和定向测试。
- 分工：chain会话公共桥及Mixin；hmg会话HMG/绿色武器站；aps会话hardkill；root坦克AI、文档、源一致性与发布。共享修改先协调。
- 相关：TK-005、TK-010、TK-016、TK-022；已查技术/经验索引。
- 保留：Registry ID、其余武器/玩家电台/摩托化炮援、他会话机械化部队和IFV任务；不改物理参数或CBC/TAOV原生弹生死。

## 1 目标
玩家把重机枪与车载APS胶在TAOV companion带动的CBC炮塔上，装配后仍能交互、使用真实库存/供电并按当前姿态工作，拆回/重载保持状态。坦克AI识别并使用真实安装的 heavymachinegunstandlow、weapon_station_type_1_green 和 ur77_launcher，按用户追加要求以 CD 自动补充原武器弹仓，再调用原生发射；遵守射速、朝向、玩家优先和友军保护。用户最新装填规则覆盖早期“AI也必须携带弹药箱”的实现假设。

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
- 回退交互、唯一服务tick、结构state/NBT提交、存档拆回和客户端NBT同步贯通；玩家手动与APS保持原生库存/供电规则。三种坦克AI副武器允许用户明确授权的CD自动补弹，原武器实际发射仍扣自己的弹仓，失败发射不记成功。
- HMG保留射速、实际接受发射才扣弹、手动控制优先。APS保留车型、白名单、扫描预算、耗电和冷却。
- 坦克副武器扫描真实本车设备，复用现有目标/阵营和实际射击入口，不用装饰品位置伪造弹、不把HMG变成主炮。
- 具体公共API与包版本在实现后记入§6；不存在客户端信任任意坐标/实体的控制入口。

## 4 固定验收
1. 明确读完CBC mount→TAOV companion→胶块捕获→Create交互/tick/保存链；四朝向、单/双炮的姿态与点选/枪口一致，不破坏拆回位置。
2. HMG原三枪/支架可捕获；装配后装弹、操作座、GUI、换弹、瞄准和射击真实可用；地面/VS/自制座圈既有路径回归。
3. 两结构相同local不串枪；失效/已拆/远距/错误宿主请求被拒绝；手动玩家或车组优先于AI；服务端射速及单次扣弹成立。
4. APS型号1/2/3绿沙的装填/开关/状态、结构内及母船供电、瞄准拦截、空弹断电关机全通；不写错世界格，不改变白名单和预算。
5. 保存、卸载、重载、拆装的库存/弹链/弹数/FE/CD/姿态守恒；Create挂载存储与BE没有重复物品；客户端NBT/状态及时对应真实服务端。
6. 旧green ID升级保持原外观/朝向和空库存兼容；坦克AI发现并使用三个指定实物，CD到期自动补充真实弹仓、原生射速/射界/成功回执，不抢人工，不误伤同侧；扫描/重载/拆装不重置CD，UR77保留其原生发射与爆炸链。
7. 主炮、现有并列机枪/重型IFV武器站、普通Create/自制炮塔、便携APS相关路径不回归；不改他会话机械化/炮援代码。
8. 定向验证执行真实生产代码，至少一个相同旧源反例失败；明确真实依赖与facade边界。必要完整reobfJar/seal结果如实记PASS/BLOCKED/NOT_RUN。
9. 独立审查逐条结论、远端完整树/真实基线/生产blob一致，合线不覆盖其他会话；原机多人/专服/实际edited CBC和完整游戏验收单独列状态。

## 5 自检
- [ ] 已推源码与证据，提交：
- [ ] 行为回归及旧源反例：
- [ ] API/完整编译：
- [ ] 存取/网络/静态生命周期：
- [ ] 合线差异与独立审查：

## 6 结果
施工中；尚无完成或部署结论。

## 7 风险与未知
真实edited CBC/TAOV运行、库存捕获与客户端同源需要专项验证；上游源码和历史卡不能代替实机。原交接已超预算，本轮只维护自己的短条目。

## 8 独立审查
待审。
