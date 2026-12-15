# 交接
- **跨会话合线** 先读 [共享清单用法](docs/ai/MERGE-QUEUE.md)。各分支交接不同步，开工、构建和覆盖前查共享清单。推送后登记并主动提醒。未合项保留负责人、分支、提交、原因和下一步。
- 舰载/SAM / GPT：D:/5-build-repair@b5511fc8，integrate-sam-batteries-20261018 已推；S400/PAC2/PAC3五弹九架已接入，F504B9A0封存包已覆盖海猴，旧4A0DE721已备份；fleet=13，实机待验。

仅改自己条目。

## 当前任务与范围
- Codex [光矛触手](docs/ai/tasks/2026-12-15-limb-lance.md) integrate-sead-dead-20261210@a8241bd26dcb，含 d20b39184，候选 5AFB557C 已安排退出后覆盖，核查 D:/CodexBuilds/releases/limbtip-a8241bd26dcb/after-exit.txt，待实测。
- Codex [座椅直升机](docs/ai/tasks/2026-12-15-seat-heli.md) integrate-urban-20261213@be2516fdb 本机免应力与超载提示，合线 e5286eed7e8d 海猴 35385B0B 已安排退出后覆盖，查卡内 after-exit.txt。
- Codex [玩家接送与机降](docs/ai/tasks/2026-12-15-lift.md) integrate-coordination-20261215，海猴自由进舱与 RTS 指定降落，AirTaxi、AirLift、DeckSeat、CrewEvents、电台、步兵和回归。
- Codex [上传分流与近景优先](docs/ai/tasks/2026-12-15-stream-recovery.md) d3aefb9448fd 海猴 594911EE，实机待验。
- Codex [铁路与渲染调度](docs/ai/tasks/2026-12-15-rail-pacing.md) 5de0e4a6d1a4 已覆盖海猴 590C9B12，实机待验。
- Codex [机械肢存档与蓝图重绑定](docs/ai/tasks/2026-12-15-limb-save.md) 27cdca5be46d 已覆盖海猴 1D649093，待实机。
- Codex [机械腿跑跳和触手自动攻击](docs/ai/tasks/2026-12-15-bound.md) 3e306a6f2d50 海猴 CAEA60B9，实机待测。
- Codex [直升机六阶段](docs/ai/tasks/2026-12-15-heli.md) 3dce94caa 已安装海猴 3A207896，含 fe4ebcaca，radionet=9，编队与运输实机待验。
- Codex 极简头盔 HUD C，client/hmd、CraftFlightHud，仅客户端显示。
- Codex [海猴 DH 航向加载](docs/ai/tasks/2026-12-15-dh-column.md) integrate-vs-idle-20261215@a9d64c4f6ef6，a06cc9760977 已覆盖海猴 D3FF1C75，待实飞。
- Codex [远景调速](docs/ai/tasks/2026-12-15-dh-pressure.md) 0809e4d5963e 已覆盖海猴 E2624C58，含 9e821d78c，待实测。
- Codex [触手举升与悬吊](docs/ai/tasks/2026-12-15-claw-lift.md) 6313cc65bdc2 / 98b82c91，limb_drive=15，已含在海猴 E2624C58。
- Codex [客户端更新](docs/ai/tasks/2026-12-15-client-tick.md) 9a789a52f314 已覆盖海猴 B2727C43，含 1dde1a595 和 VS 诊断，待同路线实测。
- Codex [触手直控第二阶段](docs/ai/tasks/2026-12-15-claw-guide.md) 海猴 9a789a52f314 / B2727C43 已含触手直控，limb_drive=14，实机待验。
- Codex [天空与上传](docs/ai/tasks/2026-12-15-sky-stream.md) 279516032bb6 海猴 12FD8594，小批次实机命中，同路线帧率待验。
- Codex [街区步行与触手](docs/ai/tasks/2026-12-15-walker-urban.md) 海猴 279516032bb6 / 12FD8594 已过 VS 初始化，limb_drive=13，中键拖动与滚轮调距待体验。勿回滚 3852D212 或 BB7583B5。
- Codex [弹射座椅动画](docs/ai/tasks/2026-12-15-ejection.md) urban，舱盖兼容 773be4fcebf2 含弃机清理，已封装 565CC480。海猴运行中未覆盖，实飞待验。
- Codex [铁路交汇及关节](docs/ai/tasks/2026-12-15-rail-junction.md) b04b2d194a5f 已覆盖海猴 A4018385，含 6261bdb0ad53，实机待验。
- Codex [全向步行机](docs/ai/tasks/2026-12-15-omni-walker.md) 6261bdb0ad53 含步行机、VS 休眠和新版战术电台，limb_drive=12、radionet=7、craft_input=5，已覆盖海猴 6C5E3D19，实机待验。
- Codex [结构耗时与来源](docs/ai/tasks/2026-12-15-vs-idle.md) 方块热点 9e821d78cfce / 68153A39，含 773be4fce、bfb978624 和 6313cc65b。island_profile=3，海猴运行中待覆盖。
- Codex [座椅弹射](docs/ai/tasks/2026-12-15-ejection.md) 490a6c0aee77 含 54d8bb103，已覆盖海猴 1D5B933A。craft_input=5，实飞待验。
- Codex [关节实例绘制](工作经验/lessons/hinge-instances.md) 54d8bb103cb7 覆盖海猴 1A0D0103，含 0c7d7d9226e1，双 GPU 验证，实机待验。
- Codex [机械肢制动和跨关节伸缩](docs/ai/tasks/2026-12-15-limb-brake.md) 0c7d7d922 含 f92738071，limb_drive=11，a2a52038 已覆盖，实机待验。
- Codex [区域协同](docs/ai/tasks/2026-12-15-coordination.md) 2314128ff 含 0809e4d5963e。海猴已装 82C1B034，修复测试车登记与城市转向，实机待验。
- Codex [机械肢侧坡与伸缩](docs/ai/tasks/2026-12-15-limb-slide.md) 3af7864af0ec9a1578199d144f712f7e6c14e711 含固定翼，limb_drive=10，34771c8f 已覆盖，实机待验。
- Codex [中型顶点流和关节](工作经验/lessons/medium-stream.md) 05defd96bfa1 覆盖海猴 FF4FE3B3，含 3af7864af0ec，双 GPU 离线通过，实机待验。
- Codex [固定翼飞控](docs/ai/tasks/2026-12-15-flight.md) fb5ee240db69 含 881e0629f，craft_input=4。C1C82D14 已封装，海猴运行中未覆盖，实飞待验。
- Codex [步行机与触手](docs/ai/tasks/2026-12-15-claw-route.md) fd3bc361e 已部署海猴 D9AAA473，含 ce861937b 与工业暂隐。limb_drive=9，实机待验。
- Codex [大厅、施工与关节](工作经验/lessons/hall-road.md) ce861937b8dc 覆盖海猴 075768D4，含 4898e36e6f50，实机待验。
- Codex [工业暂隐](docs/ai/tasks/2026-12-15-hide-industry.md) 7eb565474a68 已封装 19740418，海猴运行中未覆盖，后续打包合入。
- Codex 步行机 P1–P6 a4247094f，已随 4898e36e6f50 部署海猴，126 个类比对一致。四足 10 格墙沿停滞，详见 docs/ai/tasks/2026-12-14-limb-drive.md。
- Codex [工业二期](docs/ai/tasks/2026-12-14-park.md) 4898e36e6f50 已覆盖海猴 9017D803，含 10993023ab10 与 678a4bb69，campaign=22，limb_drive=8，实机待验。
- Codex [工业一期](docs/ai/tasks/2026-12-14-industry.md) fd60b15cd902 覆盖海猴 E9B11B49，含 f9e71312768f。main=387 campaign=21，实机待验。
- Codex f401fe4e3 驾驶座统一机械肢、坡面接触。海猴 2E2DCBFA，备份 DA463516，main=387。坡道离线 10 组通过，实机待验。
- Codex [城市收尾与上传](工作经验/lessons/city-tail.md) f9e71312768f 已覆盖海猴 752C458F，保留 f401fe4e3c8f。城0完工和帧率待验。
- Codex [首都优先和地形续读](工作经验/lessons/city-dispatch.md) 10993023ab10 覆盖海猴 21247E2C，含 6ada72eeef94，城 8 实际进度待验。
- Codex [机头雷达动画](docs/ai/tasks/2026-12-14-radar-motion.md) 六款客户端模型与 HUD 扫描。
- Codex [顶点上传启动崩溃](工作经验/lessons/city-tail.md) 2148065b19ee 已覆盖海猴 5F5EB68F，含工业 fd60b15cd902。恢复绑定查询，两个类与 f401fe4e3c8f 逐字节一致，实机待验。
- Codex [v53 街区与首都选址](工作经验/lessons/city53.md) c744e61bd2b3 已覆盖海猴 928E609B，保留 1cc953a29c2c，实机待验。
- Codex [机械肢控制](工作经验/lessons/limb-drive.md) bc1ed1b2a91d 海猴 AB640C72，备份 9B9FCE0B，四腿起自动驾驶核心，VS 同步抓取与爬行待实机。
- Codex 839aaa7ffeb2 合入大厅 b5dd8cab3，海猴已覆盖 3E9CDF31，旧包 2A71EB1E 已备份。反推伞 2km 远显（parachute=2 双端），IL76 重载进场/投放 100/75 m/s，伞具 127 项与运输机测试通过，待实机。
- Codex [地形与 VS 网格分帧](工作经验/lessons/mesh52.md) 92ff80215 已随 17ba12ac314e 覆盖海猴，实机待验。[街区多样性计划](docs/ai/city-districts-52.md)。
- Codex [首都千米跑道与规划分配](工作经验/lessons/city52.md) 8a0c57952237 已覆盖海猴 488C78CD，旧包 8AAF3800 已备份，实机帧率待验。
- Codex IL-76 171223b278ac 已覆盖海猴 8AAF3800。空车起飞先校正航向，未知山地按建造上限留余量；[ArmorDrop] 记录距离/飞控/拒放原因。旧日志 7411、7432、7471、7619 不足以断定撞山，d 是最近玩家距离（含假玩家）。PA4/PA5、7 航向模拟通过，待实机。
- Codex [单 JAR 自适应](工作经验/lessons/upload-tuning.md) 7c3658fcf4d8 海猴 F78E58FB，旧包 A90A97F2 已备份，跨显卡实机待验。
- Codex [四页轮转](工作经验/lessons/stream-pages.md) e701c4753084 已覆盖海猴 A90A97F2，旧包 323377EC 已备份，PCL 已重启，GC 和帧率待验。
- Codex IL-76 支援 60208edd7999 含 385f5e9e4 已覆盖海猴 323377EC。电台队友机 N90M 使用 OP_AIRDROP mission=0，开伞扣 120 券，落地自动护送。查 [ArmorDrop]；反推伞 124 项、落区边界通过，实机待验。
- Codex 伞兵 2a3ee0546 含 00809e131、681054870，候选 parasquad-20261214-014716 SHA 8BAF3D77，游戏中未覆盖。/radar_para airdrop 12，落地集结转友军，FsPara 分开计数，12/人 32/服；步兵 16407、NPC 跳伞 78、两骨架服装校验通过，待实测。
- Codex [自动低帧与动画预算](工作经验/lessons/pace8.md) 385f5e9e40b9 已覆盖海猴 BEFFA669，旧包 3BCFB28A 已备份，70/30 实机待验。
- Codex [峰值帧稳](工作经验/lessons/pace8.md) cace25b03306 海猴 3BCFB28A，实例 GC 设为 Java21 分代 ZGC，重启核对与 70/30 实机待验。
- Codex [帧稳](工作经验/lessons/render-pacing.md) 326e89f9acf1 已覆盖海猴 4BE23BD0，旧包 4ED2F976 已备份，实机待验。
- Codex integrate-track-20261213 [混合材质缓存](工作经验/lessons/mixed-frozen.md) c21a39eb2d60 含扩城与快照修复，已覆盖海猴 4ED2F976，实机待验。
- Codex 00809e131 已推，Xaero 复用战略分区，摩托化 IFV8 改双槽独立补员，旧 ifvIssued 阻断重下单。/campaign siege status 看虚实。4495 回归及 MotorRosterChecks 通过。候选 ifvcity-20261214-011339 SHA 66340BDC，游戏运行中未覆盖，部署以 deploy-log 为准。
- Codex 队包 948dddd45 已和城区 428974c35 一起安装至海猴 5AC3C548。主世界扳手 30 秒、直属阵亡每 30 秒补 1、绑定临时复活点。补齐离线依赖，16403 项通过；需实机确认交互和重生。[队包](docs/ai/tasks/2026-12-14-squad-camp.md)
- Codex urban [步坦/合同](docs/ai/tasks/2026-12-13-urban.md) integrate-urban-20261213@d66d382df1c8 主386。战役奖励改合同页自领，含 59a804476、0f9eef189。用户只留候选 4ADA1F17，海猴仍 bff6ad86d601，实机待验。
- Codex 9577cdb45 已覆盖海猴 0320B7DD，含 4ac0291c3 GPU、随机残骸、摩托化攻城每计划一辆 IFV8、支援事件提示；旧日志 8605 仅证明已呼叫，载具实体化与效果待验。
- Codex 残骸伪装材质 e38a7f616 已部署 FC8E1E1C。回放材质适配与 [debris-skin] 两端探针，旧版 latest.log 16543/16544 只证明复制与分离成功。实机待验。
- Codex 残骸外观与车体交接 b0d95cd7c 已覆盖海猴 2A84263E，物理 653 项通过。实机待验：新生成残骸材质/亮度、30 秒烟雾、原 VS 回收，见 virtual-render-dirty.md。
- Codex 客户端虚拟世界 d33bdc8ab 已部署海猴 4F9B57AC，Copycats 读材质触发 VirtualChunk 强转，实机待验。
- Codex 登陆战 8ce380078：战略图、攻城与班组已整合，已合 PR56，补齐 LevelChunk 双环境映射，海猴已部署 4d474623b (F26C27BA)，实机待验。见 [登陆试玩](docs/ai/tasks/2026-12-13-coastal-plan.md)。
- 【源码已合线/占用释放 GUARD-RETARGET-REAR】GPT ba11ae7bb8f9：12-13 18:02开工、19:00收尾（UTC+8）；[PR56](https://github.com/shuixingyun806201590-collab/radaraddon/pull/56) → integrate-sead-dead-20261210，merge d7fbb705df63 / 源 dbb8fde5d7f1。接敌保角/车尾四格、结构ERA、RPG原生断带、HP/核心/炮座判毁与单次弹药架殉爆、N90M物理残骸已实现。42生产blob冻结，20场景154死亡/23场景720履带/802弹塔及API、旧源反例和独审通过；合并完整树等于已审树，登陆战453ac7ae完整保留。本轮reobf阻塞在Gradle下载，无新jar/部署/实机结论；原机需构建seal并安全换包重启，旧N90M重生应用胶区。[任务卡](docs/ai/tasks/2026-12-13-guard-retarget-rear.md)。
- 【源码已合线/占用释放 CREATIVE-TURRET】GPT ba11ae7bb8f9：12-13 17:27登记、17:41收尾（UTC+8）；[PR55](https://github.com/shuixingyun806201590-collab/radaraddon/pull/55) → integrate-sead-dead-20261210，merge6c66ea9c6d33 / 源码197b9b52671c。创造主人所属步兵/VS船体索敌、所选敌船乘员阻线及N90M按T72锚点补2胶桥；235目标/24场景72开火/8类MC-Forge API及旧源反例、NBT独立图过，合并完整树等于已审树。整包Gradle下载阻塞，无新jar/部署/实机结论；旧N90M需更新后重生。[任务卡](docs/ai/tasks/2026-12-13-ground-creative-turret.md)。
- 【源码已合线/占用释放 NZ90M-COMBAT】GPT c18f53f938e7：2026-12-13 16:15（UTC+8）开始；[PR53](https://github.com/shuixingyun806201590-collab/radaraddon/pull/53) → integrate-sead-dead-20261210，merge02020faa9f05 / 源码057477884f80。两个管理块入车体、原生主副火控/玩家友军步兵索敌、MG8秒/炮5.5秒、每车持久四发免电APS；29生产blob和合并完整树一致，独立复审/原生NBT/关键炮335/APS239及全链51等通过，35类MC/Forge API通过。完整Gradle构建阻塞，无新jar/部署/实机结论。[任务卡](docs/ai/tasks/2026-12-13-nz90m-combat.md)。
- 【源码已补合/占用释放 RPG-COLLISION】GPT c18f53f938e7：12-13 用户要求补合早前会话，旧[PR17](https://github.com/shuixingyun806201590-collab/radaraddon/pull/17)经[PR54](https://github.com/shuixingyun806201590-collab/radaraddon/pull/54)合入 integrate-sead-dead-20261210，mergecd6b549b6870 / 源码1ee84ea7d041，原PR17头在祖先链。11生产增量保留PR52效果与当前VS/loadedChunk；原123断言及旧源3反例独立复验通过，45远端blob和合并整树一致。已关闭遗留PR17/36/37。完整包/游戏待验，无新jar/部署；[补合卡](docs/ai/tasks/2026-12-13-rpg-collision-integration.md)。
- 【源码已合线/占用释放 RPG-APS-FEEDBACK】GPT c4c02b9f52ff：12-13 15:06:35登记、15:24:20合线收尾（UTC+8）；[PR52](https://github.com/shuixingyun806201590-collab/radaraddon/pull/52) → integrate-sead-dead-20261210，merge70a3ddefa270 / 源码25f5f03e5234。RPG/ERA/APS声光与APS蓝图弹药外观，6生产类独立复审、198+80专项/10原生包/API通过；66路径与合并完整树一致，保留最新履带/近卫坦克师/炮塔dirty命名。整包Gradle下载阻塞，无本轮jar/部署/实机结论。[任务卡](docs/ai/tasks/2026-12-13-rpg-aps-feedback.md)。
- 【已合线/占用释放 TURRET-WEAPONS】GPT b77c4cd2036e 12-13 13:16起，3e5a295bcf60 14:21接续、14:28:43合线（UTC+8）。[PR50](https://github.com/shuixingyun806201590-collab/radaraddon/pull/50) → integrate-sead-dead-20261210，merge52969e985bfc / 生产99244a52c0e0；五项返修独立复审、325路径/93生产blob及合并完整树一致。Create/TAOV桥、HMG/APS、green、UR77、坦克AI三武器/CD补弹/APS常开见[卡](docs/ai/tasks/2026-12-13-turret-weapons.md)。保留机械化/IFV/炮援/步兵，施工范围释放。整包reobf/seal受环境阻塞，无新jar/部署/实机结论，待原机发行验收。
- 【源码已合入 INF-GRENADE；发行/实机待验】GPT 94e4cc9cb643：2026-12-13 13:45:37 开始，2026-12-13 14:09:15 源码收尾（UTC+8）；步兵手榴弹含完整动画，PR #51 → 8723007515d3。独立源码审查、规则与真实API检查通过；完整打包卡在Gradle下载，无新jar/部署。原机游戏验收待办，施工占用已释放。[任务卡](docs/ai/tasks/2026-12-13-infantry-grenades.md)。
- Codex 通用步兵班 e11d1f493 与 PR55 一同构建，海猴已覆盖 3802bd977 (D61A0441)，旧包已备份；/campaign siege infantry、aa、at，子命令 status/clear。SquadTemplateChecks、步兵 16383 项通过，实机待验。
- Codex 近卫坦克师移动版 84c326dfd，海猴 6A55E16B，N90M_/Z90M_ TAOV 驾驶与驻防；实机待验。[卡](docs/ai/tasks/2026-12-13-mechanized.md)
- Codex 机械化六人班 393c8a969，campaign 18，E2A92197 已封存待退出换包。[卡](docs/ai/tasks/2026-12-13-mechanized.md)
- Codex 机械化首版 4d5da70cdac9，campaign 17，BECE1D59 已被六人班版替代，含 542704c8f。[卡](docs/ai/tasks/2026-12-13-mechanized.md)
- Codex 枪榴弹兵 542704c8f，0080C491 已被合线版替代，campaign 16 [卡](docs/ai/tasks/2026-12-13-grenadier.md)
- 【已合线/占用释放 MOTOR-ARTY】GPT b77c4cd2036e：12-13 12:40起、13:02:37完成（UTC+8），[PR49](https://github.com/shuixingyun806201590-collab/radaraddon/pull/49) → integrate-sead-dead-20261210，merge b82a573fbbe8 / 源码3dc824b11cb7。仅摩托化可叫原电台小口径HE一轮5发/80m，全服等待与在飞共用名额；14场景8186断言+生成227/API局部编译/独立审查过，9生产blob及合并树一致。[卡](docs/ai/tasks/2026-12-13-motor-artillery.md)。本轮无新jar/部署/实机结论；待原机reobf/seal及游戏验收。
- 【已合线/占用释放 IFV8-COMBAT2】GPT d9965c3b6f9a：12-13 03:30起、03:49:29完成（UTC+8），[PR47](https://github.com/shuixingyun806201590-collab/radaraddon/pull/47) → integrate-sead-dead-20261210，merge 0be22ebf0721 / 源码 97bcb4ab967b。玩家FriendlySoldier实际索敌、同侧步兵阻线、4秒目视/2秒声音记忆、24m冲刺/64m内响声及原生掩体压制。385断言/22真MC+Forge局部API/独立审查过，66远端blob一致且合并树等于已测树。[卡](docs/ai/tasks/2026-12-13-ifv8.md)。本轮无新jar/部署/实机结论；待原机发行。ifv与专项范围释放。
- Codex 摩托化独立测试指令 54115a855，海猴 E25EA060，实机待验 [卡](docs/ai/tasks/2026-12-13-motor-squad.md)
- Codex 八轮车 TAOV 调色板 e4f9342d8 已部署 CBB4677E，移动测试待验 [任务卡](docs/ai/tasks/2026-12-13-ifv8.md)
- 【已合线/占用释放 IFV8-COMBAT】GPT d9965c3b6f9a：12-13 02:19:41登记、02:39:55完成（UTC+8），已合 [PR45](https://github.com/shuixingyun806201590-collab/radaraddon/pull/45) → integrate-sead-dead-20261210，merge f92dcad85008 / 源码 a631dacd1ea8；原机炮220m索敌/生存开火、创旁豁免、显式玩家AI归属、曲线友军保护、失败核心持久停火。[卡](docs/ai/tasks/2026-12-13-ifv8.md)。127/665/3/22/30专项、17真MC/Forge局部API编译与独立源码审查过；完整reobf/seal受环境阻塞，无jar/部署/实机结论。原八轮蓝图、TAOV与goto保留；待本机发行。
- Codex 电台攻城 f7a3d8b24，campaign 15，已随 580D8677 部署 [任务卡](docs/ai/tasks/2026-12-13-operation-siege.md)
- 【源码审查通过，占用释放】L/F吊舱固定激光点 / GPT 230481cf11d2：12-13 03:34–04:03 UTC+8，feat/eo-laser-hold-20261213自542704c8；17生产文件74f9fdef已推，[PR48](https://github.com/shuixingyun806201590-collab/radaraddon/pull/48)，[卡](docs/ai/tasks/2026-12-13-eo-flight-overlay.md)第10段。真实同机吊舱、F世界定点、逐tick机械角/5km撤源、退出T/I续照与跨adapter旧nonce拒绝。客户端350、运行时51+93、几何336通过；laser_path_review独立重跑及25类联合23项通过，17远端blob一致。整包环境原阻塞，无新jar/部署；保留PR46运镜。仅本卡光电范围占用释放。
- Codex 大陆城镇 d5d569362 已部署 ED94F7A1，待实机 [任务卡](docs/ai/tasks/2026-12-12-town-fill.md)
- Codex 战略计划 P1/P2 1cde989d2 已部署 CAD1A513，campaign 14，待实机 [任务卡](docs/ai/tasks/2026-12-12-operations.md)
- Codex / integrate-track-20261213 [扩城、道路避让、铁路](docs/ai/tasks/2026-12-14-city-scale.md)，已随 c21a39eb2d60 覆盖海猴。
- Codex / integrate-track-20261213 [履带与上传](docs/ai/tasks/2026-12-13-track-mesh.md) [残骸显存缓存](docs/ai/tasks/2026-12-13-frozen-mesh.md) 4ac0291c3 已覆盖。[施工记录读取](docs/ai/tasks/2026-12-14-journal-load.md) 实机 17 次中位 20 ms。[布局快照](工作经验/lessons/layout-snapshot.md) b31095d74 并发回归通过，原档待验。
- 【源码审查通过，占用释放】大陆地表/水系v3 / GPT 20230d39fc63：12-12 19:59 UTC+8开始，源码f2ee1da5dabf已推，[PR43](https://github.com/shuixingyun806201590-collab/radaraddon/pull/43)；[卡](docs/ai/tasks/2026-12-12-continent-hydrology-v3.md)。土墙/露天洞、大江/雪山湖/巨湖、树木村庄避水；23生产blob远端复核一致，49真源编译、原生专项/Mixin过。本机 bc22010b5 已覆盖海猴，隔离实机湖心及河道采样通过，旧v2不迁移。仅本任务continent、对应Mixin和DhGroundContinent占用释放。
- Codex 单大陆公路分段开放 865fd4075 已部署 8396275F，待实机 [任务卡](docs/ai/tasks/2026-12-12-road-first.md)
- Codex 客户端掉落物和远景上传 e915aad2f 已部署 25056DDD，待实机 [任务卡](docs/ai/tasks/2026-12-12-client-stalls.md)
- Codex 远景切档 fa12d51bd 已部署 798BCB3A，待双存档实机 [任务卡](docs/ai/tasks/2026-12-12-mesh-rejoin.md)
- Codex 飞行帧耗时与道路清障 289a03d0a 已合线部署 77DDC0D5，待实机 [任务卡](docs/ai/tasks/2026-12-12-flight-pressure.md)
- Codex 树枝、车距、低速驱动 36a8bdd24 已合线，海猴 1A5D0AF5，旧 3F201E82 已备份。实机待验。[卡](docs/ai/tasks/2026-12-12-truck-clearance.md)
- Codex 局部铺路与绘制 dc3295718 已合线，海猴 3F201E82，旧 D53357A6 已备份，实机待验。[卡](docs/ai/tasks/2026-12-12-local-roads.md)
- Codex 交战慢帧 de460ff2d 已合线，海猴 D53357A6，旧包 C5B09510 已备份。帧率待实测。[卡](docs/ai/tasks/2026-12-12-combat-frames.md)
- Codex 车队施工、HUD绘制、诱饵提示，f10bf9b73 已合线，65项检查通过，海猴已换 C5B09510，旧包 44AC4483 已备份。实机待验。[卡](docs/ai/tasks/2026-12-12-convoy-render.md)。
- 公路车队完整测试 / 本会话 Codex：源码0dc15c8f8已合线；3辆TAOV卡车、地图、公路机动、毁伤奖励及长期脱离回存。29项离线检查、reobf/seal通过；海猴已换44AC4483，旧D254C08A备份。实机驾驶/毁伤往返/性能待验；campaign协议13。命令 `/campaign convoy spawn|status`。[卡](docs/ai/tasks/2026-12-12-road-convoy.md)。
- 公路/城市提前建造 / 本会话 Codex：8cb01caba已合线；单物理FULL/64块施工片，城市无视野需求、池塘同组分租、卡车前方施工优先、24MSPT暂停。22项+城市/池塘回归、reobf/seal过；海猴已换D254C08A，旧01A88898备份。实机性能待验，未落位节点道路仍等待位置确认。[卡](docs/ai/tasks/2026-12-12-infrastructure-prebuild.md)。
- 卡车 TAOV 与云影 / 本会话 Codex：源码ac959d091已合线；TAOV池船/管理器/满血质量/回池清理、云影小幅时间回退修复。蓝图往返、3888帧51回退、云影255项及reobf/seal过；海猴已换01A88898，旧2C817备份。实机待验；旧普通VS卡车不自动转换，需重新spawn；道路未改。[卡](docs/ai/tasks/2026-12-12-truck-movement.md)。
- 战区随机 VS 停刷 / 本会话 Codex：仅改 CampaignRuntime 随机巡逻生成、MixinTaovAiSpawnBoost 战区自然生成拦截；保留固定防空、遇袭增援、显式战斗及存量单位；af15792cc封存通过，海猴已换B1DFB107/旧C730备份，实机待验。[卡](docs/ai/tasks/2026-12-12-warzone-ambient-stop.md)。
- HUD/吊舱/PAC复查 / 本会话 Codex：[卡](docs/ai/tasks/2026-12-11-eo-camera-decoys.md)。源码72fc2faa87c3已快进合入integrate-20261014，保留R1–R4；PAC同节点4秒CD、吊舱相机、干扰弹船坞误判、四联合并/续发、ARM自动与HMS单次锁定。77+18+13+40、光电2429、R3两模式各11805过，reobf/seal完成。海猴已换C730B05D，退出后复制/回读一致；旧27CE2B18备份D:/CodexBuilds/releases/hud-pac-20261212-003358。主385/ext16需双端同版；PAC掉帧未闭环，trace start stacks/stop采样；实机/专服待验。
- 战区低空/PAC及R1–R4组包 / 本会话 Codex：[交付卡](docs/ai/tasks/2026-12-11-flight-stalls.md)。已纠正R1命名误认：R1=PR39 HUD虚线，R2=PR40视觉生成，R3=PR41武器栏，R4=PR42爆炸处理；四分支/14生产blob全部核对，清单docs/ai/evidence/sead-r1-r4-integration-20261211.json。源码b238b4e73e54/clean已推GitHub，27CE2B18完整编译/reobf/seal并部署海猴；旧3781备份D:/CodexBuilds/flight-stalls-1211/integrated-r1-r4-20261211-222622。R1 24072、R3两模式各11805、R4 142242本机通过；R2保持255+5已验原码。真实画面/爆炸/性能A/B待验，专服未同步；原PAC/Tor/HUD筛选/天气等保留。
- SEAD规划减负 / GPT（用户直接指定）：[卡](docs/ai/tasks/2026-12-11-sead-work-elimination.md)，`perf/sead-work-elimination-20261211`，源码`02bd37053ed270d169d5edf6669cc8476aa37b31`已推。占用CitySiting、CampaignRoadNoise、ContinentNativeColumns；城市64704项、原生1252项、道路1151+41项、最终分流537项通过，独立复核无确定阻断。局部CPU/分配改善，过渡带反例已退回旧路径；[完整证据](tools/ai/sead_optimization_20261211/README.md)。原生类编译已验，整包reobf/seal、部署与真实SEAD帧数待原本机会话，不宣称FPS修复。
- 机载HUD筛选 / 本会话 Codex：基线 e0fd1ef61，独立 integrate-sead-dead-20261210；占用机载目标分类随观测传递、HUD绘制/选择、配置与网络协议；[卡](docs/ai/tasks/2026-12-10-airborne-hud-filter.md)。地空与大小交集、默认全显；源码529ca4787d33 / clean，协议384；199+30+39119+554+51检查、独立审查及reobf/seal过。海猴旧9F8A4295已备份并换C6405611，回读一致；真实字体/缩放/联网待验，专服未同步。
- 大陆采样崩溃 / 本会话 Codex：[卡](docs/ai/tasks/2026-12-10-continent-beardifier-crash.md)；integrate-sead-dead-20261210 源码 e33c6b499208 已提交并推送GitHub。空 Beardifier 改零结构密度；合入现装 PR31 DH/PR32天气，保留PAC。40+46专项、旧版反例、独立源码审查、reobf/seal过；海猴已备份 E153149D 并换 9F8A4295。整合包实机/矿物并发另待验，专服未同步。
- PAC SEAD/DEAD / 本会话 Codex：integrate-sead-dead-20261210@4f1098cbe起，独立工作树；占用campaign PAC生命周期/地图/局部防空接线，[卡](docs/ai/tasks/2026-12-10-pac-sead-dead.md)。源码0f126c65824e已推；46项状态/NBT与reobf/seal通过，独立源码阻断已修。原海猴416042EC已被后续组包替换，本轮合线9F8A4295恢复完整PAC流程，旧C26017A3/D7F7FA44保留；新增/campaign test pac|off，协议12，实机待用户体验、专服未同步。
- 【已合线 WX-VIS-3，施工占用已释放】雨珠淡化/全局闪光范围 / GPT（workspace 6437c2debb1a）：开始2026-12-11 18:57:41，结束2026-12-11 19:30:26（UTC+8），实际32分45秒；初估30–60分钟。按既有授权合入integrate-20261014，PR #38，merge 710126944a5576991588c4ee628d25ca7b0df37d。3生产文件经独立复核及合后blob读回一致，122预期路径无删除，其他交接保留。雨alpha .62→.50、夜间底限.40→.38，保留大小/层数；全局天空短闪限2km且当前相机在对应实际雷暴云下，远处bolt/局部云闪保留，阴影生产未改。新专项/37类MC-JDK17编译通过，旧258两项亮度代理按用户更淡要求如实单列。整包wrapper下载Gradle网络阻塞，无reobf/seal/JAR/部署；实机/BSL未验。任务docs/ai/tasks/2026-12-11-weather-rain-lighting.md。本轮3生产文件及相关文档占用全部释放。
- 【已合线 WX-RAIN-2，施工占用已释放】天气雨量/云下雷声/雷暴减频 / GPT 本会话（workspace 6437c2debb1a）：开始 2026-12-11 17:15:42，结束 2026-12-11 17:51:17（均 UTC+8，北京/新加坡），实际 35分35秒；最初45–90分钟仅为估时。按用户授权正常合入 integrate-20261014，PR #34，merge 426f210a1e6473e7c9a21f32d94a3878cff5bd46；已推生产候选3780a4af通过独立审查，合后9份生产blob逐项一致，115个预期路径无删除，保留其他会话交接。三档雨增强、雷声云下门控含原版旁路、雷暴形成减频；独立天气协议3需双端同版重启。36类真实MC/JDK17联合编译与专项/旧源反例通过；整包ForgeGradle离线缺缓存，reobf/seal未完成，无发行JAR/部署，实机/BSL/多人/FPS未验。完整任务与回执见 docs/ai/tasks/2026-12-11-weather-rain-thunder.md。上述天气生产文件及本任务文档占用全部释放，不占用其他会话模块。
- 云影性能 / GPT：[WX-PERF-1](docs/ai/tasks/2026-12-10-weather-shadow-performance.md)，[PR33](https://github.com/shuixingyun806201590-collab/radaraddon/pull/33) 已合ee0e22b3；3D更慢、cache-only整段收益不稳，全部生产/旧夹具改动撤回。独立复核18项GL、补丁复原及96批重算过，仅资料/工具入线；正式src同013489af，无新jar/部署/FPS结论。
- 天气沉浸 / GPT：[WX-IMMERSION-1](docs/ai/tasks/2026-12-10-weather-immersion.md)，[已合 PR32](https://github.com/shuixingyun806201590-collab/radaraddon/pull/32)，feat/weather-immersion-20261210 自 DH分支8644982（PR31上接续），源码40041578；owner weather雨雷、cloud雨/闪电/合成及新增云影，三个并行文件范围见卡。修雨滴方向/随机落点/地水反馈、原版雨雷声音、可见闪电与云下亮度；保留云形状和BSL门控。RAIN-1楼梯落点错高经独立复验关闭，源码无已知遗留；真实MC/JDK17组合34类及专项过；云影软件阶段新增成本8.6–17.2%，有独立开关。reobf实际尝试被离线ForgeGradle缺缓存阻塞，用户明确要求直接合线，已合入integrate-20261014@1e31611b；无发行jar/部署，实机未验。
- 大陆/城市/DH / GPT：用户改为 DH 扩展，[DH原生战区](docs/ai/tasks/2026-12-10-dh-native-warzone.md) 已合 [PR31](https://github.com/shuixingyun806201590-collab/radaraddon/pull/31)，feat/dh-native-warzone-20261210，自 integrate-20261014@4f1098cb；最终源码fb1928b7。owner dh/DhPoi*、DhConfig、dhground 模式/独立订阅、campaign 城市/静态据点；native默认、独立云保留、协议15双端同换。R1/R2/R3独立复验关闭，源码专项无已知遗留；整包reobf/seal受环境阻塞，用户明确要求直接合线，已合入integrate-20261014@20d9b765；无发行jar/部署，实机/FPS未验。[最终审查](tools/ai/dh_native_poi/review/FINAL.md)；PR30基线/未验项保留于[V2任务](docs/ai/tasks/2026-12-10-farmesh-v2-world-data-lighting.md)。
- 飞行/雷达/碰撞 / Codex：41aebaf4e/A9A63703已reobf+seal，集中含雷达/三维速度/HUD、KH31高度优先补判、起落架向量复用、飞控卡顿恢复宽限。上批KH31陆地原生爆炸过，完全卸载VS船坞仍漏判；F15对照未完整，不能报FPS提升。本批未实机/未部署；海猴仍B13CBAA8。用户要求集中修改再统一测试，当前无MC。[完整任务](docs/ai/tasks/2026-12-07-flight-radar-collision.md)。
- 低空卡顿 / Codex：独立 integrate/f15-cloud-fixes-20261206；占用 vs2/VsAhead*、VsTerrainAhead，[任务](docs/ai/tasks/2026-12-06-rain-flight-stall.md)。Seat2眼部缺块已部署F159；本轮碰撞体素后台组装候选，真实VS输出/并发专项过，8df75a83c整包封存过并保留eaa915天气修复。12-07用户要求替换鼠标飞控候选，先合入正式29c315 AI/雷达更新再构建；低空实飞待验。
- AI+低空合线 / Codex：integrate/ai-lowflight-20261206，当前AI acc684569 合低空远端9b6208a13；源码无冲突，部署记录合并保留。游戏运行中不覆盖，候选构建/部署状态见[卡](docs/ai/tasks/2026-12-06-ai-lowflight-integration.md)。
- AI假驾驶员性能 / Codex：D:/CodexBuilds/radar-weather-fakeplayer-1206，perf/ai-fake-player-client-work-20261206；b04ef09496e3，海猴7CFC382C已部署，旧1FF0备份。六雷达改名；21/2005专项、封存和8架原生可见/正常退出过，FPS前后对照与20km未过。见[任务卡](docs/ai/tasks/2026-12-06-ai-fake-player-client-work.md)。
- F15 双模式飞控 / Codex：R9 e3f9d7ae8165/B13CBAA8已备份替换海猴；实际60Hz舵面阻尼过纠正已改耦合隐式积分+转向前馈。两轮原F15 END4440/exit0，500+各98秒，转向末误差<0.5°。专服未换、正式未启动；[证据/限制](docs/ai/evidence/f15-highspeed-20261207/aero-fix.md)。
- 普通渲染 / GPT：[R4](docs/ai/tasks/2026-12-03-render-memory-pressure-r4.md) PR25@a78898c9已合；颜色复用实省25,664B/次，像素/并发/恢复及远端复验过；附分配JFR。整包/实机待验，分配来源/177ms待查。
- 区域天气/R10 / Codex：8ce9a4fd0；结构密度数组复用已封存/6轮实飞，low三对升、中位31.26→37.24；加速B3仍28.82；12-06用户授权海猴已部署81D2F749，PCL开启复用，旧包/启动配置已备份；未启动/专服未同步。[报告](docs/ai/tasks/2026-12-05-ap2-scratch-r10.md)。
- 雷暴云：水平面积×16（1d95895b1），离屏验证通过；本轮与玻璃遮云一起构建部署，原机画面待验。
- 区块恢复 / Codex：独占 D:/CodexBuilds/radar-claude-1202；world/FlightChunkRadius、FlightChunkSendingBridge、FlightRadiusState、FlightChunkPlayer。修未来圈队列互等及繁忙服永久不扩圈；44项专项与reobf/seal通过；海猴已备份替换B7FC9A18（5d7116dfcbc9）；[记录](docs/ai/tasks/2026-12-03-player-chunk-recovery-investigation.md)，专服实机待验。
- 渲染/GPT：[玻璃遮云](docs/ai/tasks/cloud-glass.md)已修，离屏过，整包/座舱待验。[凝结云](docs/ai/tasks/2026-12-02-vapor-continuous-cloud.md) 源码已推；未构建/部署；海面阻塞。
- [AR-U1-3](docs/ai/tasks/ar-u3.md)；待构建/实机。
- [S23](art/sapfir23/v1.2/)[N001](art/n001/v1.0/)[ME](art/zhukme/v1.0/)
- [HSE 三卡整合](docs/ai/tasks/2026-11-27-hse-integration.md)；海猴已装 7D270F25，13/256，spark 手动。27 轮实飞仍有慢帧。
- PBL / Claude：[物理基准](docs/ai/tasks/2026-11-20-pbl-physics-benchmark.md) `feat/pbl`，独立 `pbl/`，不进 radaraddon 构建、不部署。
- [GPT/BSL](docs/ai/tasks/bsl84.md)
- 回放 / GPT：[OBS-09](docs/ai/tasks/2026-11-07-replay-battle-view.md) 战地录像库补绘/种子采样，20km粗图，实机待验。
- ACM / GPT：[红方不开火/配对选拔](docs/ai/tasks/2026-10-19-acm-training-fairness.md)，aba1e49e已推；31/83/159项等回归通过；只推GitHub，未部署，实机待验。
- 整合包 / 本会话：三包 SHA `6BA05597…` 59645231 @`9867662c`。合入 Claude ACM `9e499e21`（`/radar_acm` 默认关）、GPT 尾烟 `860fe238`、GPT Oniks VLS `c6478765`；保留 FOX/地形/转弯掉速。seal 过。须双端全退再进。运行待验。专用服未同步。
- 整合 / Claude：待修[CITY-4](docs/ai/tasks/2026-11-02-city4-dense-harbour.md)M1/M2；[归档](docs/ai/archive/2026-11-02-handoff-archive.md)。
- 地面 AI / Claude（session_01AcTM7NdPzJfnZQHKZMHdDT）：GV-21、[CZ-G](docs/ai/tasks/2026-11-15-czg-contest-ground.md) 已合，实机待验。[GV-RG](docs/ai/tasks/2026-11-17-gvrg-real-game-tanks.md) 容器真游戏测 AI 坦克 `feat/gvrg-real-game`：S0 已验；等用户 libs / TAOV 链 jar 与建城会话测试图。
- 伞降 / 吊机会话（session_01AcTM7PBK7ujiyuffYrC6zX，owner：parachute/*、rappel/*、client/Parachute*·StaticLine*·T5Pack*）：PC-1–7（[PC-5](docs/ai/tasks/2026-11-12-pc5-drag-chute.md) 减速伞 r7、PC-6 T-5、[PC-7 NPC 伞降](docs/ai/tasks/2026-11-17-pc7-npc-parachute.md)）、RP-1 绳降 r3、[BOOM-LEN](docs/ai/tasks/2026-11-12-boom-len.md) 已合；PC-7 VS 机身上待验。
- CVBG / Opus（session_01AcTM7N5CF8tNpLYrLo5bzp）：[RAIL-1](docs/ai/tasks/2026-11-12-cvbg-rail1-slide-rail.md)已合，实机验收11–16待验；[RAIL-2](docs/ai/tasks/2026-11-15-cvbg-rail2-slope.md)（`feat/cvbg-p1-rail2`）过审待合，容器真游戏20/20，实机11–15余项见卡§6.3。P3-1待排期。
- 光影 / Fable（SHD-2）：[BSL 精进](docs/ai/tasks/2026-11-14-shd2-bsl-polish.md) `feat/shd2-bsl-polish`：第一批已合 integrate；第二批（标记与屏幕 BSL 下自发光）、第三批（全亮烟吃环境光）、第四批（墙屏嵌套渲染诊断日志 `[SHD2-NESTED]`，修复方案在卡 5.6）已推待审。离线替身+变异过，未编译，实机待验。
- 物理气室 / Fable（AIRC，session_01AcTM7RwTmU4xiUJQxVQZV1）：`feat/airc-p1`，用户 11-16 免复审、本会话自己合线。状态与运行待验见 [AIRC-3 卡](docs/ai/tasks/2026-11-16-airc3a-dry-cabins.md)；容器真 VS 见 [TK-017](工作经验/tech/TK-017-real-game-test-in-container.md)。
- VS 高速 / Fable：[2](docs/ai/tasks/2026-11-18-vspeed2-physics-terrain-ahead.md)、[2b](docs/ai/tasks/2026-11-18-vspeed2b-many-fast-ships.md) 容器已验，待实测；DH：[A](docs/ai/tasks/2026-11-18-dh-a-server-companion.md)、[B](docs/ai/tasks/2026-11-18-dh-b-rough-ground.md)（新通道，两端同换；服务端放 DH）已并，待实测。

- LIMB-IK2/Claude(session_01AcTM7SGcCL7iRyVM2SJnE9)：[卡](docs/ai/tasks/2026-11-23-limb-ik2-p0.md)掉帧+P0+P1/P2已推；L爬行偶卡；owner limb/*
- ZONE-1/Claude（session_01AcTM7Q1pPZt42TiAFSQSZb）：[卡](docs/ai/tasks/2026-11-23-zone1-single-zone.md) v3 已推，未编译，运行待验；owner `campaign/CampaignSingleZone`·`CampaignZone*`；共享：区数判断、RadarAddonMod 注册配置
- SHIPFPS-1/Claude(session_01AcTM7PRsURAnr8n1xqoDeA)：[卡](docs/ai/tasks/2026-11-23-shipfps1-many-ships.md) 船区块剔面，容器20船87.5→71.9ms，运行待验；owner client/embeddium/ShipFaceCull
- TKG-1/Claude(session_01AcTM7Q6MFsMCnkZaELm8Ec)：[PL-032](docs/ai/plans/PL-032-tank-cannon-unitary-20261124.md) 坦克炮首发已合，未编译；owner tankgun/*
- TERR-2：[卡](docs/ai/tasks/2026-11-24-terr2-continent-guide.md)§6 已验待审
- TERR-1/Claude(session_01AcTM7QrBjxURtU7gYipebz)：`feat/terr1-zone-terrain` 离线过，未合；owner worldgen/zone/*、radaraddon_packs/zone_terrain；共享新 AT+build.gradle 1 行
- 机械肢 / Claude 履带会话（session_01VW7xkLwPrwWmSVYrcC7vs3）：LIMB-1–14（含新核心 PL-026、触手、控制站/头盔、爬行、14b/14c）已合 integrate，未审，实机待验；limb_drive 协议 7；owner limb/* 与 `vs2/VsFootInducer`；共享只加 `CranePartRenderer`（改时顺手给炮塔测试台补替身）、`CraneRigServo.revert`、`vsr/ShipChunkGrowthResend`。
- CREW/Opus（session_01AcTM7PVjPjDZbNL42FkLrE）：P1–P3、P3S、P3T A+B、座椅/下车/攀爬修复、炮塔视点、[PL-027](docs/ai/plans/PL-027-crew-autoloader-loader-20261118.md) L1 自动装弹机已合（实机待验）；L2 装填手取消（用户 11-19）；改 crew/* 须 CREW 同意；端口与殉爆统计归 TURRET，转盘归 CREW。
- PA-3 交接（session_01AcTM7NZdmi9ipR4GN4CqEQ，owner para/*）：[PA-3](docs/ai/tasks/2026-11-18-para-p3-flow.md) 已合 integrate@87248eb8（实机待验：专用服、玩家自驾、多人、光影、偶发卡死）。
- SFX-HIT/Opus：[SFX-HIT-1](docs/ai/tasks/2026-11-17-sfx-hit1-impact-audio.md)+[VFX-HIT-1](docs/ai/tasks/2026-11-18-vfx-hit1-impact-visuals.md)+[VFX-HIT-2](docs/ai/tasks/2026-11-18-vfx-hit2-decals-spall-shaders.md)已合；hitsfx=3；部署前按 SFX 卡§7 javap+`[HITSFX] active`。
- soldier/Opus：[PL-022](docs/ai/plans/PL-022-infantry-drama-friendly-20261117.md) 4A/4A-S/4D1/FIX1/4D2a(friendly_soldier) 已合（未编译、实机待验）；owner campaign/soldier/*；共享 CbcExplosionHooks 1 行、lang。
- GRP-1 钩锁炮 / Claude（session_01AcTM7PBK7ujiyuffYrC6zX）：[卡](docs/ai/tasks/2026-11-17-grp1-grapple-cannon.md) A、B-a 已合（Opus r2 过；整包编译待验）；共享 RadarAddonMod、NavalCbcBridge、VsPhysics、WeaponFlightChunkSupport、MixinBigCannonNavalMunition、chunkload_weapons.json、lang；遗留 A_MAX 待 B 期真船体。
- TURRET/Fable（session_01AcTM7NnnYVpQoXMGdj6qam）：[PL-023](docs/ai/plans/PL-023-turret-loader-20261118.md) P1–P5、P3T A、支撑臂+弹药架已合（实机待验；MagazineBlock 未经编译）；owner turret/*；共享 rcws 4 文件、Blueprint*、DestructionBreaker、CranePartEntity、MagazineBlock、ammo_magazine 状态/模型、tags turret_live/turret_scope_rest；vs2 代管 VsPhysics.turretLoad、VsTurretLoadInducer。
- SCOPE-M1/Opus（session_01AcTM7QjqkGdeo5E2wEzNoT）：现代炮镜 GHPC M1 主瞄 M1a/b/c 已合（卡在 `card/scope-m1` §8.10；crew 协议 4、主通道未动；单独使用键位 E/T/Ctrl+T，去微光档；实机待验：TAOV 命中/提前量/弹种、BSL、吊舱热像帧时；整包编译待 Grok，GroundGunBackend 未上台）；owner cannon/ModernCannonScope*；共享 flir.fsh、LaserPodFlirEffects、4 个主通道炮镜包 handler 各 1 行。
- CTAB/BREAD/Opus（session_01AcTM7SJaWMzLVzCG6nTwts）：[CTAB-1](docs/ai/tasks/2026-11-18-ctab1-creative-subtabs.md)已合（编译待 Grok，libs 需 JEI；`/radar_ctab dump` 后重跑验收1/6，实机13/14）；[BREAD-B1](docs/ai/tasks/2026-11-18-bread-full-b1-static-blocks.md)完成待合（`feat/bread-full-b1`），B2+暂停。

- ROT-1/2b 转管炮 / Claude（session_01AcTM7RjSDSZTMqMEwsj7fz）：[ROT-2b](docs/ai/tasks/2026-11-17-rot2b-giant-rotary-impl.md) 巨型转管炮与 ROT-1 模型 11-19 已合（用户“现在就合线”，未审、未 Gradle；音效取自他游戏，用户自担风险）；共享只追加 RadarAddonMod 一行、lang、pickaxe、mixins 一项、MountReload 4 行、TAOV 名单一项、sounds.json。
- PA-5/Claude：[卡](docs/ai/tasks/2026-11-23-pa5-transport-para-cas.md)已推待合
- VAPOR/Claude：[卡](docs/ai/tasks/2026-11-23-vapor2-sheet-vortex-look.md) `feat/vapor-1` 实机待验；owner client/vapor/*
- B2A/Opus：[卡](docs/ai/tasks/2026-11-24-bread-b2a-rpg-aps.md) `feat/bread-b2a-aps`含RPG,待合;bread_mw升3
- CREW-CAM-R/DES-1/Claude(session_01AcTM7PWoeDf9NSX9Viaqtx)：[CAM-R](docs/ai/tasks/2026-11-24-crew-cam-reticle.md) 已合 integrate@2012bf01；[DES-1](docs/ai/tasks/2026-11-24-crew-cmd-designate.md) `feat/crew-cmd-designate` 待合，crew 协议 6（双端同 jar），容器已验，实机待验
- LOADER-OPEN-1/Opus(session_01AcTM7PqN6yE5H3AJw9p3Lq)：[卡](docs/ai/tasks/2026-11-23-loader-open-1.md) `feat/loader-open-1`；文件见卡头+CrewAmmoPort、ScopeTaovBridge(+Inner,只追加)、ai/ground GroundTurretMount 1 处、新 CrewLoad*
- FARMESH-CLIENT/Claude(session_01AcTM7NcPTthpqXCgiyGoEq)：[卡](docs/ai/tasks/2026-11-25-farmesh-client-adaptive.md) `feat/farmesh-client-adaptive`@e19963fc1，两键默认关，模块台架已测；owner client/DhGroundMeshTruth*·MeshSplit/Morph/Blend/Wait/Laid

## 发布
- 0.1.6.9：`release/0.1.6.9-20261125` 自 integrate（farmesh-unified-composite@f9a9cdb30 + farmesh-0169-adaptive@66265aa22 + atmosphere-v4@e57698384 + v4e1-opt@f96395261，默认全开；dh_ground 8 双端同换），待本地 Windows 构建部署。
- 三包/协议：[记录](docs/ai/deploy-log.md)，核对[G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md)。
- [构建](AGENTS_DEV_ENV.md)；必须双端同 jar 全退再进。
- `D:/5-hot352` 禁放主线升协议包；[边界](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`SearchRadarBlockEntity`/`AntennaBindOps`/`AntennaIndex`(PL-008)、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。

## 最近结果（最多 3 条）
- 城市 CITY-33–46 已合，实机待验：见[交接归档](docs/ai/archive/2026-11-02-handoff-archive.md)。

## 索引
- [经验](工作经验/INDEX.md) · [旧交接](docs/ai/ARCHIVE.md)。


