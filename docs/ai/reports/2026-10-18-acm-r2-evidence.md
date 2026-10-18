# ACM R2/R3 实现、验证与封存证据

对应 [R2任务卡](../tasks/2026-10-18-acm-r2-weapon-outcomes.md)。这不是完整R2验收，也不是独立审查。

### 自动化与证据
- test_acm_r2_fire_gate.py：64条生产 gate/context/adapter 断言；空挂载、扣弹边界、生成拒绝/重试、生成后异常、冷却、政策拒绝、准备阶段、光电失锁、ARM/GPS绑定及排雷动画仅ACCEPTED。原样移植 e970a3b9 的 tryLittleBomb/spawnLittleBomb，空挂载不得生成弹的反例失败；不是完整旧类或实际MC。
- test_acm_r2_loadout.py：13条真实 scanner 断言；完整 e970a3b9 scanner 在同船号跨世界反例失败；新码通过。palette 数据由边界替身注入，不能视为游戏读块已验。
- test_acm_r2_decision_audit.py：22条真实 adapter→gate→episode→JSON→复盘断言，含生成故障不进入奖惩、UNKNOWN、多因、幸运违规、去重、跨局/迟到拒绝、容量、保存/重载、旧格式、转义及actor/裁判隔离；撤销奖惩隔离后反例失败。违规/断链的直接注入合同测试不代表任务级观察器已经接通。
- 既有 ACM 接线通过；strike 14条行为断言及旧守卫/破坏检查通过（守卫仅补充）；学习B2 44条、review 41条通过。B2-link首次因缺少既有AiNoseGun三项边界依赖而编译失败，补测试替身后39条与Python桥通过，未改该机炮源码。
- compileJava 已通过一次；最终源码完整封存另记，游戏与独立审查未运行。
- 已 fetch 核实远端 integrate-20261014 仍为32c638e3；deploy九文件逐一hash-object与e970a3b9快照一致。本会话没有改动/回滚/提交它们。


## 源码与封存

- 实现源码：`feat/acm-r2-joint-20261018@ce02f96346ee`，已推。
- 可复现封存源码：`build/acm-r2-current-20261018@4ec2a3d2e304`，已推；合并保留磁盘现装 `86d8114bac1c` 的冲击波改动，未改其源码/贴图。仅经验索引尾部冲突，保留R1/原生生命周期/冲击波三条入口并压缩本会话关键词以守预算。
- `34fa74a1` 与 `86d8114b` 均为构建提交祖先；前者在先前磁盘CEBE包的源码中不是祖先。运行进程当时实际加载版本未确认，不根据磁盘jar冒称运行版本。
- 两次 `reobfJar --offline` + `sealCores` 均通过。特性包DD00F83B…仅封存，最终联合候选以本段为准。
- 最终包 `60702547` 字节，SHA256 `08E6B1E21AF9AD5365847CD87060EBF584AA066D0A2C9AC5B92EFC00EC1F02B3`；内置build `4ec2a3d2e304`、dirty=false、aes-gcm、指纹c1cd4be4。r/p/f三个dat存在，三个Work.class均不在包内；保留现装冲击波纹理。
- 封存：`D:/5-acm-joint/build/releases/acm-r2-current-4ec2a3d2.jar`。
- 先检测到游戏运行，未覆盖；之后自然退出，经复制前两次复查无游戏/服务器进程，按授权部署海猴 `mods/early-warning-1.0.0.jar`，复制后hash一致。没有结束任何游戏进程。
- 原CEBE包完整备份：`early-warning-1.0.0.jar.bak-20261018-acm-r2-CEBE33A0`。旧F419/0EDC等备份不动。
- 已通过原workspace.deploy_log的全部身份/封存/双身份校验，packs参数仅限本机现有海猴，记录在 [部署记录](../deploy-log.md)。TAOV2 Sea Power、2.3c未同步；专用服位置未确认，未同步。
- 不改协议、注册ID、原训练记录或正式冠军策略。existing九个源码blob在deploy目录和最终构建树均与原快照一致。
- 编译/封存/部署已完成；客户端、专用服、逐种武器实际发射/效果、长训内存与性能仍运行待验。首阶段生产边界回归不能证明整个R2或联合AI升级完成。


## 续作：实物挂载、伤害提交与联合任务（2026-10-18）

工作树D:/5-acm-r2-mounted，feat/acm-r2-mounted-20261018，基线e7dd2a0e。旧D:/5-acm-joint保留；D:/5-deploy九文件不回滚、不代提交。R1不重复实现。

### 实际验证
- 实物发射门64、scanner15、执行审计24、RCWS机炮13、TAOV实物弹药箱11、冷却编解码10、原挂架事务6、shot/跨局27、实扣伤害10、实物诱饵3条断言通过。边界替身代表世界/实体接纳等，不代表Minecraft实测。
- 原样旧代码反例：e7dd AiNoseGun在无实物库存时仍生成炮弹；旧dumpChaff在无发射器时生成诱饵；旧JDAM procedure在加入拒绝时仍拆挂架；旧Forge伤害回调在尚无扣血时记HIT。各原码反例失败，新码通过。此前e970空挂架备用炸弹、跨世界scanner反例保留。
- 真实生产DsHurtReceipts对嵌套未知伤害、取消/免疫、过杀、同调用重复结束、异常残留、换世界租约等保守结算；撤掉嵌套扣除时反例失败。新Mixin本身实际游戏变换尚未验证。
- TAOV0.7.2编译依赖与海猴0.7.21的GunBlockEntity.fire/tossVelocity关键字节码核对一致；GunAmmoInventory.firstNonEmpty/poll确认只抽首个有效实物弹并保存原弹种/曳光/引信。此核对不能代替实际弹道/射界游戏试射。可选Shaojectile转换不宣称已覆盖，当前为真实CBC弹体。
- 联合生命周期35条生产任务服务断言通过：五角色同一RadioCall、readback、护航放行、投放窗口、自卫打断、留弹、补位、侦察交接、断链不续报、过期、跨世界、恢复、清场非击杀、容量/schema。撤掉通信鲜度检查失败。物理和执行器为边界替身，未冒称真实护航飞控已验。
- 20组联合回归首轮19通过，唯一失败为旧ACM守卫强制OFF模式保留虚拟诱饵。根据本次授权改为所有模式都用实物；新增实际方法执行反例证明无挂载旧代码失败；ACM行为核心40断言及整组接线复跑通过。学习B2 44、review41、link39+Python桥，PL004 76，原strike14及破坏演示、RCWS瞄准/弹道、破坏回归均通过。
- 原PL004将ammo=-1当无限已改为UNKNOWN_STOCK；新增撤掉未知拒绝的反例失败。GPS源码守卫跟随新增真实guidance参数，实际gate测试仍是主证据。
- R2检查点reobfJar --offline + sealCores通过（c1cd4be4，4分8秒）；随后R3已多次compileJava通过，最终合包构建结果另记。构建日志含现有Mixin目标诊断/83条警告，以最终Gradle成功与封存校验判定编译结果。

### 运行、版本和策略边界
- 客户端/专用服、真实发射及伤害效果、完整联合任务、实际hurt Mixin、异常重载/跨局、连续训练内存/性能全部运行待验。上述数字没有被当作游戏有效战果。
- 默认xgetl、il28部分模板没有实物任务武备；rseji-AGM原枪弹箱为空。本轮没有运行时补弹/改写玩家蓝图或自然刷新权重。无武备如实不可用；原生组装CBC所有控制器、MK62库存适配不一概宣称支持。
- 新任务/审计属于既有RadioNet和DsLearnEpisode；无新增并行学习日志或自动策略发布。已有正式参数/晋级门与旧训练记录保留；所有复盘候选待验证，R4/R5没有提前宣称完成。
- 当前游戏磁盘包在本轮期间由另一会话更新为3D6CC53E（冲击波V3+旧R2，metadata e7dd+dirty）。最终新包必须合入V3已提交源码3fb61e5c，保留该会话改动。覆盖前再次检查游戏进程和磁盘哈希，不能将本报告初始状态当作最终部署状态。

- 追加失败归因：真实飞控拒绝独立于武器拒绝；原样旧causes方法在同一飞控断言失败，新码通过。原九文件本轮最终逐文件Git blob复核保持9/9。

- 实现源码8eb16ce7，合入已部署V3的联合源码02e4a82e。发布复核发现TAOV/CBC均为可选依赖，追加不含外部类型的枪提供器边界：没有TAOV类的实际RCWS探针仍13条通过；完整TAOV弹药箱探针11条通过。提供器存在但无法链接时保持UNKNOWN，不能推断成无限弹药。最终源码/包见下段发布记录。

- 联合清洁检查点02d1d34b完整reobfJar+sealCores通过（3分15秒），20组最终回归全通过。发行复核补出转发观测过期边界：02d1d34b原样DsJointTasks在“有效通信不能刷新旧目标观测”失败；按接收端当前tick/维度验证后31条通过。补丁不改变通信权限或提供新坐标；最终包以后续记录为准。

- 648aec43清洁发行通过（reobfJar/sealCores，2分38秒）；包8497B76F7FC137E6C36F8EFCF35A9B4873C8CC94216F55AE3D4DA46264B816F2，60385846字节，dirty=false，三核心dat齐全且Work.class不在包里。游戏自然退出后部署海猴，旧3D6CC53E备份且hash一致；未结束进程，另两包不存在，专服未确认。第一次原子替换因PowerShell空备份路径被拒，未写目标；随后核对进程只剩Gradle构建器，两次确认无游戏后用明确备份路径原子替换。登记已写两处deploy-log。
- 任务耗弹回执最终复核发现重复FIRED可重复累计任务计数，底层shot/伤害不受影响。当前补同tick/action防重及运行世界、最新遥测对象、原任务实例与proposal一致性；退出/重载/换局迟到拒收。648aec43原样任务服务在重复计数反例失败，新码35条通过（另覆盖异世界、替换遥测、卸载迟到）。最终修订封存与部署记录在后段，以后段为准。


## 最终发行（以上中间版本不作为当前包）
- 代码与可复现发行：`build/acm-r2-r3-receipts-20261018@04a7ccad8ec479b4c3c99a3cb5e0e4d4c9ba4432`，已推；实现特性分支同代码。8eb16ce7为主体，02e4a82e保留已部署冲击波V3，02d1d34b/648aec43/04a7ccad分别补可选依赖、旧观测转发、任务级重复/迟到防护。
- `reobfJar --offline` + `sealCores`成功（2分3秒）；version1.0.0、commit04a7ccad8ec4、dirty=false、aes-gcm/c1cd4be4。ZIP CRC全部通过，f/r/p.dat齐全，三个Work.class缺席，任务/伤害Mixin/可选枪接口及V3类齐全。
- 60386393字节，SHA256 `9A2CB84D80EABC2EB53E0A701695E13034DEB6B59358FB1EF625014D71EF9EA8`。
- 封存包：`D:/5-acm-r2-mounted/build/release-candidates/acm-r2-r3-04a7ccad/early-warning-1.0.0.jar`，同目录release.json；SHA与部署包一致。
- 海猴实际已替换，原8497B76F备份为`mods/early-warning-1.0.0.jar.bak-20261018-r2-r3-8497B76F`；更早3D6CC53E备份也保留。两次确认无游戏/未知Java进程（仅排除已识别Gradle构建器），核对旧包SHA未变，先落非jar临时文件、校验、再原子替换。未强杀游戏/服务器。最终部署两处deploy-log登记成功。
- 另一会话V3已提交的客户端源码/贴图与3fb61e5c一致；本轮未修改其工作树。原D:/5-deploy九文件最终Git blob仍9/9原样，原D:/5-acm-joint工作保留。
- 未改网络协议：本轮保持主357/eo5/munition8/ext2/rcws3/dsAsset7/dsFigurine5/dsPolicy11/bread1。未改默认蓝图/自然刷新权重，无需为本次代码改动重建已有船；但缺真实挂载的原蓝图仍无相应武器，不会自动补弹。
- TAOV2 Sea Power、2.3c目录不存在；专用服位置未确认，未同步。下次正常启动生效。客户端/专服实际飞控、逐武器弹药/伤害、完整五角色任务、异常恢复/连续换局、内存/性能与独立审查仍待验。没有新正式策略晋级，R1门与回退保持。
- typed effect是有界代表样本，不是全战场伤害总账：同shot保守保留精确回执，单位不混加，采样/拒收不补零。团队训练和正式审计不得把这份样本或诊断条数当作全部伤害/胜率。
