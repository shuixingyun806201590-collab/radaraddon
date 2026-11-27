# 11-06 最新整合发行与海猴覆盖

- Owner本会话GPT；用户授权拉最新、打包并覆盖海猴。工作树D:/5-package-20261021，release/0.1.5.4-20261105；clean树合入origin/integrate-20261014@73f5d1ed5，生成源码b3a5c3e2879b16a66a249df3898c233ec0b68e00，无冲突。版本0.1.5.4，不改生产代码/依赖、不动其他会话工作。
- 本轮含攻城S0–S4a/S8、SOLDIER-1、光束近防/光矛、反装甲集束弹与飞机投放、起重机/绳索/城市/投弹瞄准等已合更新，不代表每张卡整层已实机验收。
- 完整reobfJar --offline+sealCores通过2m28s，32蓝图；D:/5-package-20261106-build.log。无编译错误、108警告；干净源码b3a5c3e2879b、0.1.5.4、全ZIP CRC、三内核封存/无原文Work、mods.toml/Manifest版本一致通过。
- 14组相关专项初跑11通过，GA-CBU因其Java子进程主动移除JAVA_TOOL_OPTIONS而输出GBK、脚本固定UTF8解码失败。原失败及native重跑失败保留；以JDK_JAVA_OPTIONS显式UTF8重跑完整行为/变异后55通过0失败（D:/5-package-20261106-utf8jdk-test_ga_cbu.py.log），未改测试判据。因此12组最终通过/补跑通过。
- 两组未通过：test_light_lance.py为153检查过/1资源逐字节检查失败，test_light_lance_anim.py为169过/同一资源复现失败。生成器plan产生51文件，原始47字节不一致；补充逐项规范化换行文本/精确解码PNG模式尺寸像素比较，51文件内容均一致（D:/5-package-20261106-lance-portability.log）。没有重生成/覆盖资源，不把两组原测试记PASS，完整渲染/视觉待验。
- 其余通过覆盖旧AI恢复、座椅玩家、光束近防/ECS、城市炮位、反装甲集束、攻城规则/接线、步兵、Norden与绳索攀爬。D:/5-package-20261106-tests.json及test_*.py.log；攻城/步兵含离线模拟，Norden含27个变异，不能以断言总数当游戏场景。旧测试缺口未全量重审。
- 攻城测试生成10份已跟踪预览和2份新预览。初始树clean，核对仅这些预览改动后逐文件核hash保留build/test-generated-previews/20261106-b3a5c3e28（含manifest），只恢复这批测试生成的已跟踪文档，将两份新图移出源码目录；未覆盖其他会话。Jar在生成预览之前已写入dirty=false，生产源码未变，后续树也clean。
- 产物build/release-candidates/0.1.5.4-b3a5c3e28/early-warning-0.1.5.4.jar，85,985,110 bytes；SHA256 093399F8F6BA1D0491D17C4CB440BCEC8E8C9D42A7999842E2C6395EEB982EA6。同目录manifest.json/SHA256SUMS.txt/deployment.json。
- 原包B1F679B17D47F3C153683F8BC95C2B9148FFCACCA64834B1B5992AC2446A94B5已核验备份海猴radaraddon-backups/20261106-155421/early-warning-0.1.5.4.jar，同目录atomic-old.jar亦一致。核对旧包无并发变化及暂存hash后，2026-11-06 15:54:22+08:00原子替换海猴mods包；安装hash一致、mods仅一份本模组；当时无游戏进程，未杀/启动进程。
- 配置/存档/训练/录像未动。主376/radionet4/track6/ext13等见manifest。专服未同步；所有端同jar重启，真实游戏玩法/渲染/性能/网络同步运行待验。回退全退后恢复上述B1F备份。


## 同日第二轮：d16fda598 光矛供能/闪面/伤害与S4b（16:18）

- 用户再次授权拉最新、打包并覆盖海猴；Owner/工作树/分支不变。clean树合入origin/integrate-20261014@d16fda598，生成源码4b42ceba988582e0ee43bd227f91c6ae3625a33d，无冲突、无本轮源码另改，版本0.1.5.4。保留此前全部交付，不动其他会话工作。
- 增量：光矛撤掉CBC炮座FE能力改为自身运行态缓存并从邻块拉电，模型共面修正，按上游用户要求伤害×5；城市S4b防空开火接线。未称实机已验。
- 完整reobfJar --offline/sealCores通过3m1s、32蓝图；D:/5-package-20261106-r2-build.log。108警告，无编译错误；版本/commit4b42ceba9885/dirty=false、全ZIP CRC、三封存/无原文Work、mods.toml/Manifest一致通过。
- 本轮3项专项中test_siege_glue通过；test_light_lance为153过/1失败、test_light_lance_anim为169过/1失败，失败均为生成资源逐字节复现。51文件中47字节有差异，补充逐项规范化CRLF文本、精确PNG模式/尺寸/解码像素比较后内容差异0；D:/5-package-20261106-r2-lance-portability.log。原两组仍记FAIL，未重新生成/覆盖美术源文件；其余通过不能替代运行/完整美术审计。汇总r2-tests.json、r2-test_*.py.log。
- 产物build/release-candidates/0.1.5.4-4b42ceba9/early-warning-0.1.5.4.jar，85,994,745 bytes；SHA256 ED5B0A6388D460B1F1416ACD0B8A2896F7A6BA3C5DC39247C01506B262EF2EEB；同目录manifest/SHA256SUMS/deployment.json。
- 原包093399F8F6BA1D0491D17C4CB440BCEC8E8C9D42A7999842E2C6395EEB982EA6已核验备份海猴radaraddon-backups/20261106-161834/early-warning-0.1.5.4.jar，同目录atomic-old.jar亦一致。核对旧包未被并发改动及暂存hash后，2026-11-06 16:18:35+08:00原子替换；安装hash一致，mods仅一份本模组。
- 最初检测游戏PID9720，按用户此前明确直接覆盖授权准备原子替换，不强杀进程；实际替换时再次检测已无游戏进程。配置/存档/训练/录像未动。
- 主376/radionet4/track6/ext13不变；联机所有端同包重启，专服未同步。游戏玩法/光矛供能/闪面/防空实际行为运行待验；旧测试缺口未全量重审。回退全退后恢复上述093399备份。


## 同日第三轮：39177ad10 光矛方块伤害再调整（16:34）

- 用户再次授权拉最新构建覆盖；Owner/工作树/分支不变。clean树合入origin/integrate-20261014@39177ad10，生成源码41429845d001cbe6e6ee2c6139699f7f5640d56e，无冲突，版本0.1.5.4，未另改源码。
- 本轮仅LanceTuning与对应现有测试变动：在原×5方块剂量上再乘7/1.5，各阶段同比例；实体伤害、天气与资源不变。上游依据用户测得7s提出目标1.5s，离线参数测试不等于已证明实机烧穿时间达标。
- reobfJar --offline/sealCores完整通过2m17s、32蓝图，D:/5-package-20261106-r3-build.log；108警告，无编译错误。0.1.5.4/commit41429845d001/dirty=false、全ZIP CRC、三封存/无原文Work、mods.toml/Manifest一致通过。
- 本轮运行更新后的test_light_lance.py：153检查通过、1资源逐字节复现失败，D:/5-package-20261106-r3-test_light_lance.py.log；原测试仍记FAIL。原始51文件47字节差异与前轮一致，git diff确认资源及生成器均未变，前轮51文件文本/解码像素一致仅引用旧证据，未重复检查或计为本轮新通过。未重跑无关专项或完整实机。
- 产物build/release-candidates/0.1.5.4-41429845d/early-warning-0.1.5.4.jar，85,994,756 bytes；SHA256 AC76C58097343E4E7DA21CEE6511489D1EBD78158C59BE8BA91307A135F5FA41。manifest/SHA256SUMS/deployment.json同目录。
- 原包ED5B0A6388D460B1F1416ACD0B8A2896F7A6BA3C5DC39247C01506B262EF2EEB已核验备份海猴radaraddon-backups/20261106-163403/early-warning-0.1.5.4.jar，同目录atomic-old.jar亦一致。检查旧包无并发改动、暂存hash后2026-11-06 16:34:04+08:00原子替换；安装hash一致、mods仅一份本模组，当时无游戏进程。
- 配置/存档/训练/录像未动，未杀/启动进程。协议不变；联机各端同包重启，专服未同步，游戏真实效果待验。回退全退后恢复上述ED5B备份。


## 同日第四轮：2c3f3c58f 舰船物理/地面行军/攻城坦克（19:36）

- 用户再次授权拉最新构建覆盖；Owner/工作树/分支不变。clean树快进合入origin/integrate-20261014@2c3f3c58f；含PERF-PHYS区块票据/舰船身份清理、GV-20 C5行军、GA-8b实际tick投放窗口、S5攻城坦克等已合内容，版本0.1.5.4。
- 首轮完整构建53s失败：CampaignCitySiege.java:660、670两处SiegeZone t与director外层long t重名，D:/5-package-20261106-r4-build.log。只将外层日志计时变量改为elapsedSeconds（两行），不改逻辑；修复源码5928a60f0e917ae6545caaced8d5186fbe99d9ad。
- 修正后reobfJar --offline/sealCores完整通过2m37s、32蓝图；D:/5-package-20261106-r4-fixed-build.log，108警告、无编译错误；这是旧编译失败/新编译通过证据，不冒充攻城行为回归。0.1.5.4/commit5928a60f0e91/dirty=false，ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致通过。
- 八项本轮专项最终4通过：test_perf_ship_phys、test_ga_cbu、test_siege_glue、test_ground_chain（357 gates）。D:/5-package-20261106-r4-tests.json和r4-test_*.py.log。源码接线/纯规则与离线行为不等同真实游戏性能。
- 一项FAIL：test_ground_nav行为/变异/确定性通过，114过/1失败；全场景墙钟p99最差4.111ms，超过3.5ms×1.00门槛，包含GC/JIT。该轮与构建有时间重叠，原因未确定，不把负载假设当已证结论，未降低门槛、未反复跑到通过。原报告核hash另存build/test-generated-results/20261106-r4-ground-nav/metrics.md，仅恢复测试生成的已跟踪metrics文档；初始树clean、生产源码未被测试改写，包的dirty=false在此文档生成前已写入。
- 三项TIMEOUT150：test_siege_tanks（主场景1339通过，完整变异阶段未完成）、test_ground_tac、test_ground_campaign。主场景通过不替代整套，均不记PASS，结束后未发现SiegeTankChecks/GroundTacBench/GroundCampBench残留进程。旧资源字节检查等未重跑，原缺口仍保留。
- 产物build/release-candidates/0.1.5.4-5928a60f0/early-warning-0.1.5.4.jar，86,044,610 bytes；SHA256 27105ED3B459CA916F2D0A354F041BE9FAE8E34B18685EC31543DCE57CA9EB53；manifest/SHA256SUMS/deployment.json同目录。
- 原包AC76C58097343E4E7DA21CEE6511489D1EBD78158C59BE8BA91307A135F5FA41已核验备份海猴radaraddon-backups/20261106-193629/early-warning-0.1.5.4.jar，同目录atomic-old.jar亦一致。旧包无并发变动、暂存hash核对后2026-11-06 19:36:30+08:00原子替换海猴；安装hash一致、mods仅一份本模组，当时无游戏进程。
- 配置/存档/训练/录像未动，未杀/启动游戏。主376/radionet4/track6/ext13不变；所有端同包重启，专服未同步；真实游戏效果/性能待验。需回退时全退后恢复上述AC76备份。


## 同日第五轮：当前源码重编、明确授权运行中直接替换（20:07）

- 用户明确要求“再编一次吧，直接覆盖就行，不管关没关”。使用当前release/0.1.5.4-20261105@668eefd292a0498dcf0cf0278e290663980a3ece重建，无拉新/源码改动。git diff核实src/main及build.gradle相对5928a60f0完全相同，版本0.1.5.4；不动其他会话。
- reobfJar --offline/sealCores完整通过3m41s、32蓝图，D:/5-package-20261106-rebuild-build.log。109警告、无编译错误；包commit668eefd292a0、dirty=false；ZIP全CRC、三封存/无原文Work、mods.toml/Manifest版本一致通过。
- 仅重做发行构建和包校验，不重复跑未变的行为测试；上一轮寻路性能FAIL、3项TIMEOUT150与其他既有待验项保留，不声称被这次重编解决。游戏效果未实测、专服未同步。
- 产物build/release-candidates/0.1.5.4-668eefd29/early-warning-0.1.5.4.jar，86,044,611 bytes；SHA256 BE21974CD1916CF5179C642B1D8599CF76C508BE3133A30C6CD2A08A17D55483。同目录manifest/SHA256SUMS/deployment.json。
- 旧27105ED3B459CA916F2D0A354F041BE9FAE8E34B18685EC31543DCE57CA9EB53已核验备份海猴radaraddon-backups/20261106-200702/early-warning-0.1.5.4.jar，同目录atomic-old.jar亦一致。核对旧包无并发改动与暂存hash后2026-11-06 20:07:02+08:00File.Replace原子替换，安装hash一致、mods仅一份本模组。
- 替换时游戏PID47300仍运行；这是用户本轮明确授权的直接替换。未结束/重启任何游戏进程，运行中的游戏不作为新包实测，新包需重启加载。配置/存档/训练/录像未动，协议与上轮不变；联机双方同包重启。回退完全退出后恢复上述27105备份。


## 同日第六轮：最新整合1d5b4f48c、OBS-07与守军/集束/龙门吊（20:56）

- 用户授权拉最新、打包并直接覆盖，不等游戏退出。clean树从6e33007e4快进到origin/integrate-20261014@1d5b4f48c80aec294752439dfbab26ebe48264a3，无冲突、无本轮另改生产源码，版本仍0.1.5.4；保留其他会话工作。
- 增量含OBS-07管理员服务端战场录像start/stop/status、observer_v1协议4，守军规模/城市防空判定、集束自身载具处理及龙门吊美术v2；既有编译/启动修复保留，不重复实现。
- reobfJar --offline含sealCores完整通过3m2s、32蓝图、109警告，无编译错误；D:/5-package-20261106-r6-build.log。包commit1d5b4f48c80a、dirty=false；全ZIP CRC、三内核封存/无原文Work、mods.toml/Manifest版本一致通过。
- 七组专项全部PASS：test_cbu_anti_armor、test_cluster_sub_ops、test_city_flak_verdict、test_observer_network、test_replay_record、test_replay_record_glue、test_siege_glue。证据D:/5-package-20261106-r6-tests.json及r6-test_*.py.log；显式JDK_JAVA_OPTIONS UTF8避免Java子进程GBK解码问题。含实际内核IO/编解码及世界替身，不等于真实游戏验证。
- 上轮寻路性能FAIL、三组TIMEOUT150及旧资源字节复现缺口保留，本轮未重新审计，不因七组通过宣称全部问题解决。新龙门吊未做完整游戏视觉审计；录像/玩法/性能/联机运行待验，专服未同步。
- 产物build/release-candidates/0.1.5.4-1d5b4f48c/early-warning-0.1.5.4.jar，86,138,317 bytes；SHA256 0A3552CE18A47075A7D3E3CC817D9D81248D7A8A08E14293C47ED3D782589F23；同目录manifest.json/SHA256SUMS.txt/deployment.json。
- 旧BE21974CD1916CF5179C642B1D8599CF76C508BE3133A30C6CD2A08A17D55483核验备份至海猴radaraddon-backups/20261106-205649/early-warning-0.1.5.4.jar，同目录atomic-old.jar亦一致。旧包并发变化与暂存hash检查后，2026-11-06 20:56:49+08:00 File.Replace原子替换，安装hash一致、mods仅一份本模组；实际替换时未检出游戏进程。
- 按明确授权直接替换，未结束/启动游戏，配置/存档/训练/录像未动。主376等见manifest，observer升级4；所有联机端须同包重启，新包运行待验。回退完全退出后恢复上述BE21974C备份。


## 同日第七轮：7152821bb 龙门吊轮座与小车轮v3（21:21）

- 用户再授权拉最新并直接覆盖。clean树快进合入origin/integrate-20261014@7152821bbd28d265a763c797b73f867c1e8a66ca，无冲突/另改源码，版本0.1.5.4。新增crane_gantry_bogie行走轮座、注册/物品/配方/掉落与小车圆轮v3，保留其他会话修改。
- reobfJar --offline含sealCores通过2m17s、32蓝图、109警告、无编译错误；D:/5-package-20261106-r7-build.log。test_gantry_art 55过0失败（资源解析/模型几何与源码接线检查），D:/5-package-20261106-r7-test_gantry_art.log；不是游戏放置/碰撞/渲染行为验证。前轮未变专项不重复跑，旧寻路性能FAIL、三组TIMEOUT150及资源逐字节复现缺口保留。
- 包内0.1.5.4/commit7152821bbd28/dirty=false、全ZIP CRC、三封存/无原文Work、mods.toml/Manifest版本一致通过。产物build/release-candidates/0.1.5.4-7152821bb/early-warning-0.1.5.4.jar，86,145,569 bytes；SHA256 B519D00A8513B4AC1BAF34E36A20BE773CE073259C104C429595348AD887D278；manifest.json/SHA256SUMS.txt/deployment.json同目录。
- 旧0A3552CE18A47075A7D3E3CC817D9D81248D7A8A08E14293C47ED3D782589F23核验备份海猴radaraddon-backups/20261106-212146/early-warning-0.1.5.4.jar，atomic-old.jar亦一致。检查暂存及旧包无并发变化后2026-11-06 21:21:47+08:00 File.Replace原子覆盖；安装hash一致、mods仅一份本模组，当时无游戏进程。未结束/启动游戏，存档/配置/训练/录像未动。
- 主376、observer4等协议不变；联机所有端同包重启，专服未同步。轮座朝向/随门架移动/碰撞/视觉及新包实际游戏运行待验。回退完全退出后恢复上述0A3552CE备份。


## 同日第八轮：0a5ab8344 防空/坦克/步兵/光矛/船坞（22:15）

- 用户授权拉最新直接覆盖；clean树快进origin/integrate-20261014@0a5ab83447ecb60216916441babf900b3af49ff4，无冲突/本轮另改源码，版本0.1.5.4。含城市防空弹道/定时引信/只读已加载区块、坦克订单生产接线、步兵生成和姿态显示、光矛拆装冷却债、付费船坞复制保留copycat材质；保留其他会话工作。
- 完整reobfJar --offline含sealCores通过2m40s、32蓝图、109警告，无编译错误；D:/5-package-20261106-r8-build.log。包版本/commit0a5ab83447ec/dirty=false、ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致通过。
- 六项专项五项PASS：test_city_flak_aim、test_city_flak_verdict、test_siege_glue、test_soldier_rules、test_ew07_magazine。D:/5-package-20261106-r8-tests.json和r8-test_*.py.log。含实际防空入口带世界替身、变异、离线规则/模拟及源码接线；不是实机性能或玩法证明。
- test_light_lance初跑Java编译GBK输出导致Python UTF8解码失败，保留原日志；额外JAVA_TOOL_OPTIONS显式Java UTF8后完整重跑，161 PASS/1 FAIL，失败仍为原资源逐字节复现（51文件47字节不一致），D:/5-package-20261106-r8-lance-utf8.log。不把整套记通过、不覆盖生成资源。旧寻路性能FAIL、3项TIMEOUT150与其他待验缺口保留，未全量重审。
- 产物build/release-candidates/0.1.5.4-0a5ab8344/early-warning-0.1.5.4.jar，86,156,398 bytes；SHA256 C09D1BB9A010D0A2ABFD732550C8110F71D2B2DD3B214D2DE93A51C49EAD0AEE，同目录manifest/SHA256SUMS/deployment.json。
- 旧B519D00A8513B4AC1BAF34E36A20BE773CE073259C104C429595348AD887D278核验备份海猴radaraddon-backups/20261106-221553/early-warning-0.1.5.4.jar及atomic-old.jar；核对暂存/旧包无并发变化后2026-11-06T22:15:54.9709852+08:00 File.Replace原子覆盖，安装hash一致、mods仅一份本模组；当时未检出游戏进程。
- 未结束/启动游戏，配置/存档/训练/录像未动。主376/observer4等不变；所有端同包重启，专服未同步；新防空引信/弹道、出兵、冷却、复制外观及实际游戏运行待验。回退全退后恢复上述B519D00A备份。


## 同日第九轮：a885c8b29 攻城生成与渲染优化（23:34）

- 用户授权拉最新直接覆盖；clean树快进origin/integrate-20261014@a885c8b29f812b8fa1e23d536cf5fdd77ed8d84d，无冲突/本轮另改源码，版本0.1.5.4。增量含攻城固定翼远离城镇高空生成、坦克仅开放街道生成/越界回锚/最多3辆、步兵恢复与驻守/软依赖Musket发射和声音、步兵LOD与轨道二分查找、HUD圆环缓存。保留其他会话工作。
- reobfJar --offline含sealCores通过3m2s、32蓝图、109警告、无编译错误；D:/5-package-20261106-r9-build.log。0.1.5.4/commita885c8b29f81/dirty=false，全ZIP CRC、三封存/无原文Work、mods.toml/Manifest一致通过。
- 六专项3 PASS：test_siege_air_entry、test_siege_hud_cache、test_campaign_kill_hud；test_campaign_threat_hud FAIL原有launchers face the open side；test_soldier_rules主检查14926过0失败，但变异9的SoldierRoster锚点不再唯一匹配，测试夹具过期，整组FAIL；test_siege_tanks主检查4449过0失败，完整变异未在150s内完成，整组TIMEOUT150。证据D:/5-package-20261106-r9-tests.json及r9-test_*.py.log，不以主检查数代替整套通过、不反复跑到通过。
- 上述带桩生产方法/纯规则/离线模拟/源码契约不等于游戏运行或性能提升。旧寻路性能FAIL、ground tac/campaign超时、光矛资源字节失败等未重审，继续保留。游戏帧时间、声音/软依赖弹丸、实体生成/碰撞/攻城及联机均运行待验，专服未同步。
- 产物build/release-candidates/0.1.5.4-a885c8b29/early-warning-0.1.5.4.jar，86,246,391 bytes；SHA256 F2DA9FB9342437B29900C5024EFF67D2F8DD362B73005BB57B69344BB4C66B9B，同目录manifest/SHA256SUMS/deployment.json。
- 旧C09D1BB9A010D0A2ABFD732550C8110F71D2B2DD3B214D2DE93A51C49EAD0AEE核验备份海猴radaraddon-backups/20261106-233428/early-warning-0.1.5.4.jar及atomic-old.jar；暂存hash和旧包无并发变化检查后2026-11-06T23:34:29.8776009+08:00 File.Replace原子覆盖，安装hash一致、mods仅一份本模组；未检出游戏进程，未结束/启动进程，配置/存档/训练/录像未动。
- 主376/observer4等不变；各端同包重启。回退完全退出后恢复上述C09D1BB9备份。


## 版本升级0.1.6（23:40）

- 用户指定版本0.1.6。由clean基线33751e2eb新建release/0.1.6-20261106，仅build.gradle一行0.1.5.4→0.1.6，源码提交54cbfae96c4fb6d3f60f18b822455e94f4bc71bf；mods.toml/Manifest和产物名由Gradle统一生成，不改玩法/协议/其他会话工作。
- reobfJar --offline含sealCores通过2m、32蓝图；D:/5-package-20261106-v016-build.log。包内version0.1.6/commit54cbfae96c4f/dirty=false、全ZIP CRC、三封存/无原文Work、mods.toml/Manifest版本一致通过。未重复跑未变行为专项，上轮3PASS/2FAIL/1TIMEOUT及更早缺口保留；游戏运行待验、专服未同步。
- 产物build/release-candidates/0.1.6-54cbfae96/early-warning-0.1.6.jar，86,246,383 bytes，SHA256 FA0427E1AA5A89CD53AFC64A516005BDA7CE26E0B56A8DB10A23DF1728587730；manifest/SHA256SUMS/deployment.json同目录。
- 旧0.1.5.4/F2DA9FB9核验备份海猴radaraddon-backups/20261106-234016/early-warning-0.1.5.4.jar与atomic-old.jar。核验暂存hash/旧包无并发变化后2026-11-06T23:40:17.5718101+08:00 File.Replace旧精确路径再重命名early-warning-0.1.6.jar；安装hash一致、mods仅新版本一份，无重复模组。当时未检出游戏进程，未结束/启动游戏，配置/存档/训练/录像未动。
- 主376/observer4等不变；联机所有端同包重启。回退完全退出后将新包移出mods并恢复上述0.1.5.4备份，避免双版本。


## 11-07 拉新保持0.1.6（01:50）

- 用户要求最新代码、0.1.6、直接覆盖。clean树快进origin/integrate-20261014@d04b229f189b8795b41b7583daec4a172afb3466，无冲突/另改源码；release/0.1.6-20261106继续使用。含TK-015共享船锚点、光矛随船显示/异步射线租约、专服反射dist错误处理、机载雷达串台修复、路网tick超支偿还；吊臂头漂移本次仅调查卡，不能称修复。
- reobfJar --offline含sealCores通过2m39s、32蓝图、109警告，无编译错误；D:/5-package-20261107-build.log。包version0.1.6/commitd04b229f189b/dirty=false，ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致通过。
- 五专项3 PASS：test_light_lance_ship（31项，含旧路径滞后与变异）、test_campaign_road_runtime、test_airborne_ant_screen；test_light_lance为167过/1旧资源字节复现失败，test_light_lance_anim为173过/同一失败，51文件47字节差异；两组仍记FAIL，不生成覆盖美术。证据D:/5-package-20261107-tests.json及对应test_*.py.log，Java/Python显式UTF8。世界替身、纯规则和源码契约不等于游戏/真实专服验证。
- 旧寻路性能/HUD失败、步兵变异夹具过期、坦克/ground超时等未全量复审，缺口保留。专服踢人、雷达面板串台、快船光矛/射程及帧时运行待验；专服未同步。
- 产物build/release-candidates/0.1.6-d04b229f1/early-warning-0.1.6.jar，86,259,325 bytes，SHA256 DDC54E726B2A8E6D41AB88BC2A83E05FBACA60257974FF8EACC91120A1E94938；manifest/SHA256SUMS/deployment.json同目录。
- 旧FA0427E1AA5A89CD53AFC64A516005BDA7CE26E0B56A8DB10A23DF1728587730核验备份海猴radaraddon-backups/20261107-015044/early-warning-0.1.6.jar与atomic-old.jar；暂存hash及旧包无并发变化检查后2026-11-07T01:50:45.3493090+08:00原子File.Replace覆盖，安装hash一致、mods仅一份本模组。当时未检出游戏进程，未结束/启动进程，配置/存档/训练/录像未动。
- light_lance协议升v3，observer4/主376等见manifest；联机所有端必须同jar重启，版本号相同不能代替包一致。回退完全退出后恢复上述FA0427E1备份。


## 11-07 版本升级0.1.6.1（01:55）

- 用户指定0.1.6.1；clean树由c36c18791新建release/0.1.6.1-20261107，仅build.gradle一行版本修改，源码提交10d5eff86427474a2a85edfcc2c1927c405abf76；无拉新或玩法修改，不动其他会话。
- reobfJar --offline含sealCores完整通过2m6s、32蓝图，D:/5-package-20261107-v0161-build.log。version0.1.6.1/commit10d5eff86427/dirty=false，ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致通过。未重复未变行为专项，全部既有FAIL/TIMEOUT与运行待验保留，专服未同步。
- 产物build/release-candidates/0.1.6.1-10d5eff86/early-warning-0.1.6.1.jar，86,259,331 bytes，SHA256 2E46BF218609574BFCC4BDF5B7C6B46A72AD5CE44FA37C1162F5D975A7E8AFA1；manifest/SHA256SUMS/deployment.json同目录。
- 旧0.1.6/DDC54E72核验备份海猴radaraddon-backups/20261107-015528/early-warning-0.1.6.jar与atomic-old.jar；核对暂存与旧包无并发变化后2026-11-07T01:55:29.5147105+08:00 File.Replace旧精确路径再重命名新版本。安装hash一致、mods仅0.1.6.1一份；未检出游戏进程，未结束/启动游戏，配置/存档/训练/录像未动。
- 主376/observer4/light_lance3不变；各端同包重启。回退全退后移出新包、恢复上述DDC54E72备份，避免双版本。


## 11-07 第二轮拉新保持0.1.6.1（02:17）

- 用户要求最新代码、保持0.1.6.1并直接覆盖。clean树快进origin/integrate-20261014@3da088c57a6f711d99ccecb4fa0e50e8a7f365cd，无冲突/另改源码；release/0.1.6.1-20261107继续使用。含RIG-S1船载吊机未tick姿态快照/重连重新认领与VS挂载查询MethodHandles隔离；保留其他会话修改。
- reobfJar --offline含sealCores完整通过2m5s、32蓝图、109警告，无编译错误；D:/5-package-20261107-r2-build.log。包version0.1.6.1/commit3da088c57a6f/dirty=false，ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致通过。
- 四专项全部PASS：test_crane_rig_ship（20项，含旧/新冻结姿态数值模型）、test_crane_rig、test_crane_rope_climb、test_ir_vehicle_capture。证据D:/5-package-20261107-r2-tests.json及r2-test_*.py.log。纯数值模型、带桩行为/源码接线不等于实服验证；专服反射路径未进行真实服务器运行。
- 既有寻路/HUD/光矛资源FAIL、步兵旧变异锚点FAIL、坦克/ground超时等保留，未重审。RIG-S1卡说明的服务端空船坞区块部件不tick/不发送仍需实机日志，不称全部吊机问题已解决。船载伸缩臂/重连钢索攀爬/专服崩溃均运行待验，专服未同步。
- 产物build/release-candidates/0.1.6.1-3da088c57/early-warning-0.1.6.1.jar，86,261,915 bytes，SHA256 2E3E2ED5D521C6966254F1DCDD247B1D28007FDEB336130E459EA4B68F2F875F；manifest/SHA256SUMS/deployment.json同目录。
- 旧2E46BF218609574BFCC4BDF5B7C6B46A72AD5CE44FA37C1162F5D975A7E8AFA1核验备份海猴radaraddon-backups/20261107-021712/early-warning-0.1.6.1.jar与atomic-old.jar；暂存hash及旧包无并发变化检查后2026-11-07T02:17:13.5240681+08:00原子File.Replace覆盖，安装hash一致、mods仅一份本模组。当时未检出游戏进程，未结束/启动进程，配置/存档/训练/录像未动。
- 主376/observer4/light_lance3不变；所有端同包重启。回退完全退出后恢复上述2E46BF21备份。


## 11-07 第三轮拉新保持0.1.6.1（11:36）

- 用户要求最新代码、0.1.6.1、直接覆盖。clean树合入origin/integrate-20261014@e9e422cf8，保留本分支此前部署文档，合并源码9989d19ae191e82f62d9b02519868a76f2550804。首次merge因无提交身份未执行，补Codex单次身份后合并成功、无冲突，未更改全局配置/其他会话。版本0.1.6.1不变。
- 增量含OBS-08回放双层地图/初始飞机外观/双机关注/稀疏姿态采样/晴天黄昏夜景展示背景、原生terrain builder复用，以及船体外吊机钢索由根部件绘制。天空是展示背景，不宣称战时天气还原；旧录像缺失外观不能凭空恢复。
- 初次构建启动时合并尚未成功，期间源码已变；该轮2m31s产物不发布。源码稳定后重新reobfJar --offline含sealCores，1m53s通过，D:/5-package-20261107-r3-final-build.log；此前日志r3-build.log保留。32蓝图、109既有编译警告（首轮日志）；无编译错误。最终包version0.1.6.1/commit9989d19ae191/dirty=false，ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致及新增ReplaySky/Mesh/Style/PoseSampler/HullCapture类入包检查通过。
- 八组专项全PASS：test_crane_rig_ship、test_replay_sky、test_replay_pose_sampler、test_replay_models、test_observer_map_layer、test_replay_screen_input、test_replay_record、test_replay_record_glue。D:/5-package-20261107-r3-tests.json及r3-test_*.py.log；含IO、生产几何/编解码及边界替身，不能代替真实GL/光影/FPS/复杂飞机外观与服务器运行。
- 旧寻路/HUD/光矛资源FAIL、步兵变异夹具FAIL、坦克/ground超时等未重审，继续保留；新包游戏运行待验，专服未同步。
- 产物build/release-candidates/0.1.6.1-9989d19ae/early-warning-0.1.6.1.jar，86,296,658 bytes，SHA256 DFC936FAB194BC3F720B04AA6D7315DAD5DDE02C344EDB1117A2BBBDB0423E64；manifest/SHA256SUMS/deployment.json同目录。
- 旧2E3E2ED5D521C6966254F1DCDD247B1D28007FDEB336130E459EA4B68F2F875F核验备份海猴radaraddon-backups/20261107-113626/early-warning-0.1.6.1.jar及atomic-old.jar；暂存与旧包无并发变化检查后2026-11-07T11:36:27.5580582+08:00 File.Replace原子覆盖，安装hash一致、mods仅一份本模组。当时未检出游戏进程，未结束/启动游戏，配置/存档/训练/录像未动。
- 主376/observer4/light_lance3等不变；所有端同包重启。回退完全退出后恢复上述2E3E2ED5备份。


## 11-07 拉新升级0.1.6.2（13:05）

- 用户指定最新代码、0.1.6.2并直接覆盖。clean树快进origin/integrate-20261014@79cb69219，新建release/0.1.6.2-20261107，只另改build.gradle版本一行，源码d8177a84c88e24041b1ea4b12dcc7112b29a35fb；无冲突、不动其他会话。含战斗回放锁定/命中/击毁证据、高速F8观战恢复与订阅预算、GPS世界UUID/录像来源、ALT-1机载雷达高度增益。
- reobfJar --offline含sealCores完整通过2m36s、32蓝图、109警告，无编译错误；D:/5-package-20261107-v0162-build.log。version0.1.6.2/commitd8177a84c88e/dirty=false，ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致及新增战斗事件/GPS/雷达类入包检查通过。
- 14组专项全PASS：test_radar_alt_gain、test_replay_combat、test_replay_combat_hooks、test_replay_battle_overlay、test_replay_airframe、test_gps_world_hello、test_observer_network、test_observer_stream_recovery、test_observer_map_layer、test_replay_screen_input、test_replay_record、test_replay_record_glue、test_cbu_anti_armor、test_munition_farflight_runtime。证据D:/5-package-20261107-v0162-tests.json及对应日志；包括真实生产IO/编解码/服务端生命周期的API替身与变异，不等同实服/GL/FPS验证。
- 旧寻路/HUD/光矛资源FAIL、步兵旧变异夹具FAIL、坦克/ground超时等未重审，继续保留。游戏雷达发现距离、战斗事件真实性、F8高速掉线/区块吞吐、光影和帧时运行待验；专服未同步。旧录像缺战斗事件不能补造历史。
- 产物build/release-candidates/0.1.6.2-d8177a84c/early-warning-0.1.6.2.jar，86,370,586 bytes，SHA256 112D1123E9974A875ECAAB906CD18B73F5756FAB16A12332B91BC67308E40706；manifest/SHA256SUMS/deployment.json同目录。
- 旧0.1.6.1/DFC936FAB194BC3F720B04AA6D7315DAD5DDE02C344EDB1117A2BBBDB0423E64核验备份海猴radaraddon-backups/20261107-130534/early-warning-0.1.6.1.jar及atomic-old.jar；暂存/旧包无并发变化检查后2026-11-07T13:05:34.9764701+08:00 File.Replace旧精确路径再重命名0.1.6.2，安装hash一致、mods仅新版本一份。未检出游戏进程，未结束/启动游戏，配置/存档/训练/录像未动。
- observer升级v6、gps_map升级v3，主376/light_lance3等见manifest；各端必须同包重启。回退全退后移出新包、恢复上述DFC936FA的0.1.6.1备份，避免双版本。


## 11-07 0.1.6.2第二轮拉新（13:54）

- 用户要求最新代码、0.1.6.2、直接覆盖。clean树快进origin/integrate-20261014@8c2c4a056b6ae32c0cf40ead897a9721293c1896，无冲突/另改源码；release/0.1.6.2-20261107继续使用。增量为同世界录像战场补绘、20480格范围原生LOD7调度、专服种子表面判水/气候着色、空列完成与旧黑色预测修正；不凭空补建筑或战时毁伤。
- reobfJar --offline含sealCores完整通过2m21s、32蓝图、109警告，无编译错误；D:/5-package-20261107-v0162-r2-build.log。version0.1.6.2/commit8c2c4a056b6a/dirty=false，ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致和补绘新增类入包通过。
- 六专项全PASS：test_gps_engine、test_gps_seed_capture、test_gps_seed_preview、test_gps_storage、test_replay_record_glue、test_observer_map_layer。D:/5-package-20261107-v0162-r2-tests.json及对应日志；涉及真实生产IO/调度与世界生成边界替身。上游真实Forge地表样点证据仅引用原功能卡，本组包会话未重复运行；102s/25600样点为模拟调度结果，不承诺游戏耗时。
- 旧寻路/HUD/光矛资源FAIL、步兵变异夹具FAIL、坦克/ground超时等未重审，继续保留。游戏补绘画面/等待时间/服务器负载待验，专服未同步；未知原世界或不在线不能猜造同源地形。
- 产物build/release-candidates/0.1.6.2-8c2c4a056/early-warning-0.1.6.2.jar，86,379,662 bytes，SHA256 054589BCDB6EF3CC57398795F9A3561D364F59254EBE85EDA1208E0179F09676；manifest/SHA256SUMS/deployment.json同目录。
- 旧112D1123E9974A875ECAAB906CD18B73F5756FAB16A12332B91BC67308E40706核验备份海猴radaraddon-backups/20261107-135422/early-warning-0.1.6.2.jar及atomic-old.jar；暂存/旧包无并发变化检查后2026-11-07T13:54:23.1307088+08:00 File.Replace原子覆盖，安装hash一致、mods仅一份本模组。当时未检出游戏进程，未结束/启动游戏，配置/存档/训练/录像未动。
- 主376/observer6/gps3/light_lance3等不变；联机各端同包重启。回退完全退出后恢复上述112D1123备份。


## 11-08 拉新保持0.1.6.2（13:45）

- 用户要求最新代码、0.1.6.2、直接覆盖。clean树合入origin/integrate-20261014@a6f12a4c3，保留本分支部署文档，合并源码c817f4c0d2b4583f9ddf6bff91c3a1cd1acde2d6；无冲突/本轮另改源码，release/0.1.6.2-20261107继续使用。增量含BL-4登船梯部件局部索引与AI襟翼重复生成/冗余清理；PERF-4本轮只是任务卡，不称已清除全部同步区块加载。
- reobfJar --offline含sealCores完整通过2m4s、32蓝图、109警告，无编译错误；D:/5-package-20261108-build.log。version0.1.6.2/commitc817f4c0d2b4/dirty=false，ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致及索引/Mixin类入包检查通过；入包不等于实际Mixin注入通过。
- 原专项2 PASS：test_boarding_ladder、test_campaign_ace；test_ladder_part_index原跑FAIL，Java17报Level已实现LadderPartLevel导致instanceof模式类型冗余，发生在测试替身编译，不是发行源码编译。D:/5-package-20261108-tests.json及对应日志完整保留。
- 补充边界审计：仅在内存STUBS去掉Level声明的接口，改由ServerLevel/ClientLevel替身实现同一接口（字段/方法及生产类不改），模拟编译时基类与运行时注入类型关系，整套查询/ID/卸载和真实MCPConfig SRG名检查ALL PASS；D:/5-package-20261108-ladder-stub-audit.log。远查询旧854部件测试、新0部件+14梯整体盒；12000查询结果集合检查通过。无测试源码写入，也不把原FAIL改成PASS。实际Forge/Mixin启动、其他模组冲突和梯子站立/交互待游戏验证。
- 旧寻路/HUD/光矛资源FAIL、步兵旧变异夹具FAIL、坦克/ground超时继续保留；AI襟翼清理后数量稳定与性能改善待实服观测，专服未同步。
- 产物build/release-candidates/0.1.6.2-c817f4c0d/early-warning-0.1.6.2.jar，86,391,145 bytes，SHA256 DD9434EE1C898E3B440E4F2AE118E1D7C3027CF0CEC181862570C55AB7355119；manifest/SHA256SUMS/deployment.json同目录。
- 旧054589BCDB6EF3CC57398795F9A3561D364F59254EBE85EDA1208E0179F09676核验备份海猴radaraddon-backups/20261108-134553/early-warning-0.1.6.2.jar及atomic-old.jar；暂存/旧包无并发变化检查后2026-11-08T13:45:54.8529358+08:00 File.Replace原子覆盖，安装hash一致、mods仅一份本模组。游戏PID35920仍运行，按明确授权直接覆盖，未结束/重启进程；该进程不是新包实测。配置/存档/训练/录像未动。
- 主376/observer6/gps3/light_lance3等不变；各端同包重启。回退完全退出后恢复上述054589BC备份。


## 11-09 指定5cc07f4e、版本0.1.6.3（14:04）

- 用户指定5cc07f4e，不使用后续整合HEAD。clean树从完整基线5cc07f4e3818b1c2dbedb933b2f95f33485051e7创建release/0.1.6.3-5cc07f4e，仅build.gradle版本0.1.6.2→0.1.6.3，源码提交7cf432c494a0d4608f3a61051962a26aa831c630；git diff确认src/main相对指定基线完全一致。未覆盖其他会话。
- 该基线相对上次包含BSL/Oculus渲染兼容、城市修复/屋顶/道路、步兵与投弹/出兵、只读已加载区块等增量，本次不声称全部场景已验收。PERF4是本基线已合的具体修复，不代表已清除所有同步加载。
- 13组选定专项最终均通过：test_bsl_fixed_feeds、test_bsl_optics、test_bsl_vapour_material、test_bsl_world_colors、test_bsl_world_fx、test_perf4_sync_chunk_loads、test_city_repair、test_city_roof_stairs、test_road_rd12_glue、test_siege_air_trace、test_siege_tank_rebuild、test_strike1_bomb_contract、test_pool_static_hold。两项BSL初跑缺必填参数退出2，原日志保留，补入海猴实际oculus-mc1.20.1-1.8.0.jar和shaderpacks/BSL_v8.4.zip后通过。D:/5-package-20261109-v0163-tests.json、v0163-bsl-args.json及对应日志。真实MC BufferBuilder/实际光影程序契约与GPU边界替身不等于本轮游戏视觉验证。
- 投弹测试生成3张已跟踪预览。初始树clean，逐文件核hash保存build/test-generated-previews/20261109-v0163（含manifest），只恢复这3张自身测试输出。首轮reobf/seal通过2m25s但写入dirty=true，不发布；干净树重新完整reobfJar --offline含sealCores通过1m38s，D:/5-package-20261109-v0163-final-build.log，首轮日志亦保留。32蓝图；version0.1.6.3/commit7cf432c494a0/dirty=false、ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致通过。
- 产物build/release-candidates/0.1.6.3-7cf432c49/early-warning-0.1.6.3.jar，86,708,024 bytes，SHA256 BB143A0BE5B7CEC9C797568018BFC0D39C338541731A1CF4ABDA83B46376C72A；manifest/SHA256SUMS/deployment.json同目录。历史未完成测试缺口未全量复审；本轮游戏/光影画面/帧时/实服运行待验，专服未同步。
- 旧0.1.6.2/DD9434EE1C898E3B440E4F2AE118E1D7C3027CF0CEC181862570C55AB7355119核验备份海猴radaraddon-backups/20261109-140456/early-warning-0.1.6.2.jar及atomic-old.jar。暂存/旧包无并发变化检查后2026-11-09T14:04:57.4150951+08:00 File.Replace旧精确路径再重命名0.1.6.3，安装hash一致、mods仅一份本模组。当时未检出游戏进程，未结束/启动游戏，配置/存档/训练/录像未动。
- 主协议377，其他见manifest；联机各端同包重启。回退全退后移出0.1.6.3，恢复上述DD9434EE的0.1.6.2备份，避免双版本。


## 11-09 拉新保持0.1.6.3（19:45）

- 用户本轮改为最新代码，故从clean树合入origin/integrate-20261014@26ab51396，不再锁5cc07f4e；保留版本0.1.6.3与本分支部署文档，合并源码7a771935881afb0dc929a59c948fc89dfe82add7，无冲突/另改生产源码。含CALL-1个人合同/呼叫电台、结算与迁移、STRIKE-2轰炸期间氛围防空/取消轰炸日次数限制；保留其他会话工作。
- 四专项全PASS：test_call_radio_solo、test_strike1_bomb_contract（--no-preview避免测试改动已跟踪预览）、test_city_flak_aim、test_siege_glue。证据D:/5-package-20261109-v0163-r2-tests.json和对应日志；真实生产逻辑+API/世界替身，不等同游戏UI/存档迁移/联机验证。
- 首次完整构建编译通过，但reobfJar启动Java子进程失败，1m43s，D:/5-package-20261109-v0163-r2-build.log；未部署失败产物，根因未知。相同源码重新reobfJar --offline --stacktrace含sealCores，1m46s成功，v0163-r2-retry-build.log。32蓝图、109警告；version0.1.6.3/commit7a771935881a/dirty=false，全ZIP CRC、三封存/无原文Work、mods.toml/Manifest一致及CampaignStrikeFlak入包通过。
- 产物build/release-candidates/0.1.6.3-7a7719358/early-warning-0.1.6.3.jar，86,710,967 bytes，SHA256 9BD80E1BB1AAB76AD1A3C52D6EC4CD7C9CE3AAAED7716F00E2D90FCD053A9726；manifest/SHA256SUMS/deployment.json同目录。历史未完成回归缺口未全量复审；真实游戏/UI/旧公司向个人合同迁移、防空氛围与性能运行待验，专服未同步。
- 旧BB143A0BE5B7CEC9C797568018BFC0D39C338541731A1CF4ABDA83B46376C72A核验备份海猴radaraddon-backups/20261109-194506/early-warning-0.1.6.3.jar及atomic-old.jar；暂存/旧包无并发变化检查后2026-11-09T19:45:07.0153816+08:00 File.Replace原子覆盖，安装hash一致、mods仅一份本模组。未检出游戏进程，未结束/启动游戏，配置/存档/训练/录像未动。
- 主377等见manifest；联机各端同包重启。回退完全退出后恢复上述BB143A0B备份。


## 11-09 0.1.6.3第三轮拉新（20:12）

- 用户要求最新代码、保持0.1.6.3直接覆盖。clean树合入origin/integrate-20261014@096e7b9b1，合并源码b50e6d669b410f362bb15fd491b7a0fbd55bab11，无冲突/另改生产源码，保留部署文档及其他会话工作。增量含合同照片卡住/重拍/诊断、仅实建城目标及建造日志照片层、未知投弹人512格归属回退与动作栏计数提示；归属回退是估计规则，不宣称精确识别真实投弹者。
- 两专项全PASS：test_call_radio_solo、test_strike1_bomb_contract（--no-preview）。D:/5-package-20261109-v0163-r3-tests.json及对应日志；生产服务端逻辑/API替身通过，真实照片渲染、炸弹计数与旧合同作废处理待游戏验证。
- reobfJar --offline含sealCores完整通过1m39s、32蓝图、109警告，无编译错误；D:/5-package-20261109-v0163-r3-build.log。version0.1.6.3/commitb50e6d669b41/dirty=false，ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致及StrikePhotoInput入包通过。
- 产物build/release-candidates/0.1.6.3-b50e6d669/early-warning-0.1.6.3.jar，86,716,472 bytes，SHA256 9CAE9F03FBAD561687DB174A50A43612A53F7C8B5E9F070AF0B9D99B566B4DC2；manifest/SHA256SUMS/deployment.json同目录。既有回归缺口未全量复审，专服未同步，实际游戏运行待验。
- 旧9BD80E1BB1AAB76AD1A3C52D6EC4CD7C9CE3AAAED7716F00E2D90FCD053A9726核验备份海猴radaraddon-backups/20261109-201159/early-warning-0.1.6.3.jar及atomic-old.jar；暂存与旧包无并发变化检查后2026-11-09T20:12:00.7720152+08:00 File.Replace原子覆盖，安装hash一致、mods仅一份本模组。未检出游戏进程，未结束/启动游戏，配置/存档/训练/录像未动。
- 主377等见manifest；联机各端同包重启。回退全退后恢复上述9BD80E1B备份。


## 11-09 0.1.6.3第四轮重编（20:34）

- 按用户要求fetch，整合线仍096e7b9b1，无新已集成提交；不擅自合未集成fix/strike-fine-wallet。clean树源码d1dc51ec6e505000ecc2d94557a0ec334729201b，版本0.1.6.3。git diff确认src/main/build.gradle相对上轮b50e6d669完全相同，无另改源码，不动其他会话。
- reobfJar --offline含sealCores完整通过1m45s、32蓝图、109警告，无编译错误；D:/5-package-20261109-v0163-r4-build.log。version0.1.6.3/commitd1dc51ec6e50/dirty=false，ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致通过。未重复未变行为测试，沿用上轮两组通过结果及全部历史未完成缺口；实际游戏运行待验、专服未同步。
- 产物build/release-candidates/0.1.6.3-d1dc51ec6/early-warning-0.1.6.3.jar，86,716,471 bytes，SHA256 2A9E3274D55975E67BD7ED7F535BDDAD4F61E19A1976E49A71B79267D5179C36；manifest/SHA256SUMS/deployment.json同目录。
- 旧9CAE9F03FBAD561687DB174A50A43612A53F7C8B5E9F070AF0B9D99B566B4DC2核验备份海猴radaraddon-backups/20261109-203407/early-warning-0.1.6.3.jar及atomic-old.jar；暂存/旧包无并发变化检查后2026-11-09T20:34:08.3012437+08:00 File.Replace原子覆盖，安装hash一致、mods仅一份本模组。未检出游戏进程，未结束/启动游戏，配置/存档/训练/录像未动。
- 主377等不变；联机各端同包重启。回退全退后恢复上述9CAE9F03备份。


## 11-09 0.1.6.3第五轮拉新（20:58）

- 用户要求拉最新、保持0.1.6.3并直接覆盖；clean树合入origin/integrate-20261014@2f9f2724c，合并源码a9ab86176c9430496dde396725ed60c975c9567a，无冲突/另改生产源码，保留其他会话。含放弃轰炸合同一键结算并支付罚款，以及船坞余额优先/背包支票补足的罚款扣款修复。
- test_call_radio_solo原生产逻辑替身：solo regression PASS，54 checks过0失败；D:/5-package-20261109-v0163-r5-test_call_radio_solo.py.log。未变专项不重跑，不代替真实游戏钱包扣款、合同放弃、存档恢复与联机验证。
- reobfJar --offline含sealCores完整通过1m28s、32蓝图、109警告，无编译错误；D:/5-package-20261109-v0163-r5-build.log。version0.1.6.3/commita9ab86176c94/dirty=false，ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致通过。
- 产物build/release-candidates/0.1.6.3-a9ab86176/early-warning-0.1.6.3.jar，86,716,623 bytes，SHA256 52D602E8010E8B1AAECB68E5220E0160942F2334753AA389E64AA8EEE30B50DF；manifest/SHA256SUMS/deployment.json同目录。历史回归缺口保留，游戏运行待验、专服未同步。
- 旧2A9E3274D55975E67BD7ED7F535BDDAD4F61E19A1976E49A71B79267D5179C36核验备份海猴radaraddon-backups/20261109-205839/early-warning-0.1.6.3.jar及atomic-old.jar；暂存与旧包无并发变化检查后2026-11-09T20:58:40.2752856+08:00 File.Replace原子覆盖，安装hash一致、mods仅一份本模组。未检出游戏进程，未结束/启动游戏，配置/存档/训练/录像未动。
- 主377等不变；各端同包重启。回退全退后恢复上述2A9E3274备份。


## 11-14 整合 21c4e0fb9，海猴 0.1.6.3

- fetch 确认整合线与截图一致。首轮编译在 MixinHumanoidModelParachute.java:15 因 setupAnim 映射失败退出，见 D:/5-package-20261114-build.log。依据 Forge TSRG 添加开发名和 SRG m_6973_ 的同签名入口，修复提交 370d1f11e01a1dee894180cde863cfaaac7b8d8e。
- 修正后 reobfJar --offline 含 sealCores 通过，耗时 3m39s。见 D:/5-package-20261114-fixed-build.log。版本、提交、ZIP CRC、封存及 Mixin 入口入包检查通过。
- BSL 两项、城市维修、攻城接线、防空、空中加油规则及降落伞专项通过。city_nature、city_tram_wires、city_roof_stairs 达 180 秒上限。见 D:/5-package-20261114-tests.json 与 D:/5-package-20261114-parachute.log。游戏启动、Mixin 实际注入、视觉和专服运行待验。
- 产物 build/release-candidates/0.1.6.3-370d1f11e/early-warning-0.1.6.3.jar，87001521 字节，SHA256 A3F2F7ACABF1B922F42531972503A19E8719F700AD650A5011D7026B7D4CDB0F。2026-11-14T18:32:21.3405651+08:00 原子覆盖海猴，安装哈希一致。旧包 52D602E8010E8B1AAECB68E5220E0160942F2334753AA389E64AA8EEE30B50DF 已核验备份于 radaraddon-backups/20261114-183220。专服未同步，联机各端需使用同一个 jar 并重启。


## 11-14 晚间整合 4b841ce80，海猴 0.1.6.3

- 合入远程整合线 4b841ce80，构建提交 a725d22fb4ee407794413bb2b97e5f3e75ec0f77，版本 0.1.6.3。增量包括滑翔伞、索降、BSL 和 GV-21/S5 地面 AI。
- reobfJar --offline 含 sealCores 通过，耗时 4m35s。版本、提交、ZIP CRC、封存和安装哈希核对通过。日志 D:/5-package-20261114-r2-build.log。
- 滑翔伞绳索与烟效、索降锚点模型、绳顶攀爬三项通过。ground_chain 达 150 秒上限。证据 D:/5-package-20261114-r2-tests.json。实机待验，专服未同步。
- 产物 build/release-candidates/0.1.6.3-a725d22fb/early-warning-0.1.6.3.jar，87045172 字节，SHA256 666B6FAFA793FDE08C01D325E9FEC98823CD7D7D8EDD8070B37E14EBD9B461F8。2026-11-14T21:00:56.9833518+08:00 原子覆盖海猴。旧包 A3F2F7ACABF1B922F42531972503A19E8719F700AD650A5011D7026B7D4CDB0F 核验备份于 radaraddon-backups/20261114-210055。联机各端同包重启。


## 11-15 整合 21e2c3e21，海猴 0.1.6.3

- 首轮因 VsBlockMass 引用的 Kotlin Triple 未进入编译类路径失败。复用固定 Gradle 8.1.1 自带的 Kotlin 1.8.10，仅加入编译类路径。修复提交 0b6b037930254aa982131a7d8cb2a6078bd4712a，包内无 Kotlin 类。
- 重建含 sealCores 通过，2m19s，包版本、提交、CRC 和安装哈希核对通过。滑轨、T-5 和模块化履带三项专项通过。日志 D:/5-package-20261115-build.log、D:/5-package-20261115-fixed-build.log 和 D:/5-package-20261115-tests.json。
- 产物 build/release-candidates/0.1.6.3-0b6b03793/early-warning-0.1.6.3.jar，SHA256 A2710579A90C2BB7E556682126AC58F72D7217ADB1E12A04DB394AD966B2A6AC。已原子覆盖海猴，旧包备份 radaraddon-backups/20261115-015020。履带协议 7，联机各端同包重启。实机待验，专服未同步。


## 11-15 整合 fe87d7b0d，海猴 0.1.6.3

- 快进到 fe87d7b0de0060c2eec8ae83844fc992fb9abb2f。离线 reobfJar 和 sealCores 通过，耗时 3m13s。包版本、提交、CRC 和安装哈希一致。
- 滑轨、静态绳、跳伞灯及巨型履带专项通过。碾压原测试夹具漏列 TrackCrushTier，临时补齐编译清单后 156/156 通过。保留原失败。证据 D:/5-package-20261115-r2-build.log、D:/5-package-20261115-r2-tests.json、D:/5-package-20261115-r2-track_crush-audit.log。
- 产物 build/release-candidates/0.1.6.3-fe87d7b0d/early-warning-0.1.6.3.jar，SHA256 BD9130110C812026BC66B773B29261C7A4E1558A922F7C4917C95259B03FDA4D。原子覆盖海猴，旧包备份 radaraddon-backups/20261115-175424。游戏待验，专服未同步。


## 11-16 整合 1acd7cd62，海猴 0.1.6.4

- 合入截图对应的最新整合线 1acd7cd62，版本提交 df78046badb5714254462d906169a4c95fcefa66。离线 reobfJar 和 sealCores 通过，3m10s。包版本、提交、CRC 和安装哈希均通过。
- 地面争夺、巨型履带与履带地形三组通过，airc_core 达 150 秒上限。日志 D:/5-package-20261116-build.log 和 D:/5-package-20261116-tests.json。游戏待验，专服未同步。
- 产物 build/release-candidates/0.1.6.4-df78046ba/early-warning-0.1.6.4.jar，SHA256 0FEAE6372FC963324151C192C40FBEF392AC9947F753C6BC2E875DC35154F106。海猴旧 0.1.6.3 核验备份于 radaraddon-backups/20261116-162857，原子替换后以新版文件名安装。联机各端同包重启。


## 11-16 整合 fe003024f，海猴 0.1.6.4

- 合入 fe003024f，构建提交 ebf2d8cb4da6a7fad66f123b84c393f9082c8372。离线 reobfJar 和 sealCores 通过，2m26s。版本、CRC 与安装哈希核对通过。
- 气舱核心以 --no-mutations 运行并通过，核心 Java 201 项通过。变异和游戏实测待验。日志 D:/5-package-20261116-r2-build.log 与 D:/5-package-20261116-r2-airc.log。
- 产物 build/release-candidates/0.1.6.4-ebf2d8cb4/early-warning-0.1.6.4.jar，SHA256 1794816192DC62C39A7706399BBD72985221F32F63A18C0B7975931DBAE4C2F9。原子覆盖海猴，旧包备份 radaraddon-backups/20261116-171452。专服未同步。


## 11-16 整合 86cc3d632，海猴 0.1.6.4

- 构建提交 6d643e50fd16679c2cecdce5f8e7d75a54ab1da0。离线 reobfJar 和 sealCores 通过，5m17s。版本、提交、CRC、封存及安装哈希核对通过。
- 气舱核心 --no-mutations 通过，Java 核心 201 项通过。边界表现、舱门水面和性能待游戏验证。日志 D:/5-package-20261116-r3-build.log 与 D:/5-package-20261116-r3-airc.log。
- 产物 build/release-candidates/0.1.6.4-6d643e50/early-warning-0.1.6.4.jar，SHA256 F3B01974572608FBD2AB45A62332F8C73DBCB970B5F1977748E58ED029B30FC2。原子覆盖海猴，旧包备份 radaraddon-backups/20261116-183214。专服未同步。


## 11-16 重建 0.1.6.4

- 拉取确认整合线仍为 86cc3d632。构建提交 2c4a108c0a0ebffc5659a18e82ed46e8d96201f4，与前轮发行源码一致，沿用气舱核心检查。离线 reobfJar 和 sealCores 通过，2m22s。见 D:/5-package-20261116-r4-build.log。
- 产物 build/release-candidates/0.1.6.4-2c4a108c0/early-warning-0.1.6.4.jar，SHA256 CB3332C58D536A8DD3E9C61624CE91A0BDB62C924F6A3FD4E407BC356177F73A。版本、提交、CRC、封存和安装哈希通过。已原子覆盖海猴，备份 radaraddon-backups/20261116-204124。游戏待验，专服未同步。


## 11-16 整合 bec0f75f2，海猴 0.1.6.4

- 远程整合线与截图一致，构建提交 22a795a7f75c791d8e2134ef0553cae4082d9e4a。离线 reobfJar 和 sealCores 通过，2m26s，日志 D:/5-package-20261116-r5-build.log。版本、提交、CRC、封存和安装哈希通过。
- 楼梯井水幕截断、门口换向平滑需游戏场景验证。本轮验证部署包，专服未同步。
- 产物 build/release-candidates/0.1.6.4-22a795a7f/early-warning-0.1.6.4.jar，SHA256 8292C4C546154061C098FE08FC0B5AC023FCC6981570A6383E6E863116AC38CA。已原子覆盖海猴，旧包备份 radaraddon-backups/20261116-214621。


## 11-16 整合 284fa8514，海猴 0.1.6.4

- 构建提交 33df12c41acc500d49dc1f55de7e68c673fa952a。离线 reobfJar 和 sealCores 通过，2m26s，日志 D:/5-package-20261116-r6-build.log。版本、提交、CRC、封存和安装哈希通过。
- 增量为底舱盖排水和船外水流绘制。气舱纯核心与测试脚本无变动，本轮验证构建和安装，游戏接线和画面待实测，专服未同步。
- 产物 build/release-candidates/0.1.6.4-33df12c41/early-warning-0.1.6.4.jar，SHA256 78D706F3EBE2F834DE7DFC2E26338771A01ED3018484C1F261CFA59903A4BA34。已原子覆盖海猴，旧包备份 radaraddon-backups/20261116-220735。


## 11-17 整合 b76003c7d，海猴 0.1.6.4

- 构建提交 f1277f9a01910bfa69bbf9e4bb79c693d3731a3b。离线 reobfJar 和 sealCores 通过，2m57s。包版本、提交、CRC、封存及安装哈希通过。
- 乘员规则和机械腿基础专项通过，limb_walk 达 150 秒上限。日志 D:/5-package-20261117-build.log 和 D:/5-package-20261117-tests.json。游戏待验，专服未同步。
- 产物 build/release-candidates/0.1.6.4-f1277f9a0/early-warning-0.1.6.4.jar，SHA256 10E31C8B44CDF0AD75AA0755710FDE1A4B5ACE62B032B67E166B21071592D2A0。已原子覆盖海猴，旧包备份 radaraddon-backups/20261117-230005。


## 11-18 整合 a27233256，海猴 0.1.6.5

- 版本升为 0.1.6.5。首轮缺 JOML AABBdc，第二轮缺 Create 内嵌 Registrate 和 VS 编译接口船速方法。复用 VS 边界盒和船速接口，并引入仅编译的内嵌 Registrate。日志 D:/5-package-20261118-build.log 与 D:/5-package-20261118-fixed-build.log。
- 构建提交 6fc67c9ba0696c38682da8824837850718c5f795。离线 reobfJar 与 sealCores 通过，2m40s。版本、CRC、封存、Registrate 未随包打入及安装哈希验证通过。日志 D:/5-package-20261118-final-build.log。
- crew_rules、grapple、vspeed2_ahead 通过。pc7_npc_parachute 达 150 秒上限。VS 接线、NPC 降落伞等游戏待验，专服未同步。
- 产物 build/release-candidates/0.1.6.5-6fc67c9ba/early-warning-0.1.6.5.jar，SHA256 B911D8ECD774C8428BADA2B3FF1D58553F55B0870DACFB4CBAF850983BAC9BCF。海猴仅保留新版，旧 0.1.6.4 备份 radaraddon-backups/20261118-193523。


## 11-18 整合 081c296e1，海猴 0.1.6.5

- 构建提交 a183b5eeb7e8154b463d23bfed5b02287843418c。打包工作树缺 JEI 15.3.0.4，首轮编译失败。按 CTAB-1 卡校验 SHA-256 后，从海猴复制同版依赖到被 Git 忽略的 libs。只用于编译，检查确认 JEI 类未入包。
- 重试离线 reobfJar 与 sealCores 通过，2m33s。包版本、提交、CRC、封存和安装哈希通过。瞄具火控、瞄具显示、乘员动作与远景地形四专项通过。证据 D:/5-package-20261118-r2-build.log、D:/5-package-20261118-r2-final-build.log、D:/5-package-20261118-r2-tests.json。
- 产物 build/release-candidates/0.1.6.5-a183b5eeb/early-warning-0.1.6.5.jar，SHA256 2CC66496912A6587285295D2376DAAB00AB0A45BA4C7D8C7F53C95C94A7E86F0。已覆盖海猴，旧包备份 radaraddon-backups/20261118-231538。乘员协议升至 4，各端同包重启。游戏待验，专服未同步。


## 11-19 整合 72f79bf77，海猴 0.1.6.5

- 构建提交 ea5a43e0407217b82e7dda29d9fbafd842c0096b。离线 reobfJar 和 sealCores 通过，2m23s。包版本、提交、CRC、封存及安装哈希通过。
- 乘员规则、机械腿受损专项通过。limb_walk 达 180 秒上限。日志 D:/5-package-20261119-build.log 与 D:/5-package-20261119-tests.json。游戏待验，专服未同步。
- 产物 build/release-candidates/0.1.6.5-ea5a43e04/early-warning-0.1.6.5.jar，SHA256 7512113C9BAB226022FB9EBC14C77C02E358EB6AD335AF671893EA1F5AF6A77C。已覆盖海猴，旧包备份 radaraddon-backups/20261119-000602。


## 11-19 整合 f2e5ab3ad，海猴 0.1.6.6

- 快进合入 f2e5ab3ad，版本改为 0.1.6.6。构建提交 629a0f0ac6337eb32a7a187022dc0f85af7eebdf。首轮 Gradle 768MiB 堆触发 GC thrashing，单次命令覆盖堆为 2GiB 后 reobfJar 含 sealCores 通过，2m31s。项目内存配置保持原值。
- crew_rules、ctab1、limb 全部通过。日志 D:/5-package-20261119-v0166-build.log、D:/5-package-20261119-v0166-retry-build.log、D:/5-package-20261119-v0166-tests.json。实际游戏和专服运行待验。
- 产物 build/release-candidates/0.1.6.6-629a0f0ac/early-warning-0.1.6.6.jar，SHA256 B92B6708D315123DE8A7798D940CC24F29B0C89C551E5242E7BA23C1D14AC72D。版本、提交、CRC、封存及安装哈希通过。旧 0.1.6.5 备份 radaraddon-backups/20261119-170922，海猴仅保留新版。专服未同步，各端同包重启。


## 11-19 整合 2c05311b5，海猴 0.1.6.6

- 构建提交 e73bbdd0025761fe074acaea1697059bf98e3925。本轮用临时2GiB构建堆，离线 reobfJar 与 sealCores 通过，2m31s。版本、提交、CRC、封存及安装哈希通过。
- crew_rules、scope_m1_fc、limb 三项通过。证据 D:/5-package-20261119-v0166-r2-build.log 和 D:/5-package-20261119-v0166-r2-tests.json。实际游戏、渲染和专服运行待验。
- 产物 build/release-candidates/0.1.6.6-e73bbdd00/early-warning-0.1.6.6.jar，SHA256 2BD4750E3B49EA0C8E850C579D84D2053991DA4766F6243DB6F9FFB8C84CD2C9。已原子覆盖海猴，旧包备份 radaraddon-backups/20261119-222524。乘员协议5，联机各端同包重启，专服未同步。


## 11-21 整合 cd2132531，海猴 0.1.6.6

- 快进整合 cd2132531。离线 reobfJar 与 sealCores 通过，2m38s，版本、提交、CRC、封存及安装哈希通过。
- PA4航线、战役和蓝图检查，以及HMG纯规则/动画/模型检查通过。全局模型贴图扫描报1318个模型问题，未逐项核实，不计通过。证据 D:/5-package-20261121-build.log、D:/5-package-20261121-tests.json、D:/5-package-20261121-hmg.log、D:/5-package-20261121-check_model_textures.log。游戏待验，专服未同步。
- 产物 build/release-candidates/0.1.6.6-cd2132531/early-warning-0.1.6.6.jar，SHA256 6392C2906F5FA146452CF768E8E1BE2C689CA90730F57A75E8DD9EC69AEE3ADF。已原子覆盖海猴，覆盖前旧包独立核验备份 radaraddon-backups/20261121-005759。旧包哈希与上轮记录不同，按现场实物备份，未推断来源。


## 11-21 整合 0d6fd1299，海猴 0.1.6.6

- 构建提交 f7b82e21b097711cd62f3fb3a9ac0c6f49d29aad。离线 reobfJar 与 sealCores 通过，2m5s。版本、提交、CRC、封存、命令类入包及安装哈希通过。日志 D:/5-package-20261121-r2-build.log。
- 本轮新增 radar_cruise 命令的实际运行待验，专服未同步，既有全局模型扫描1318问题保留。未把编译计作飞行行为实测。
- 产物 build/release-candidates/0.1.6.6-f7b82e21b/early-warning-0.1.6.6.jar，SHA256 B8846D2F8C4F41CB0CBBC3C3D0F323D077FDB0E7F26BA4AFBE92766429B7E4BD。已原子覆盖海猴，旧包备份 radaraddon-backups/20261121-010416。


## 11-21 整合 45f10024a，海猴 0.1.6.6

- 构建提交 37bbb0c96b8483d6134146d42ecb32b0a4cd0f22。离线 reobfJar 与 sealCores 通过，2m35s。版本、提交、CRC、封存和安装哈希通过。日志 D:/5-package-20261121-r3-final-build.log。
- 前两次构建虽完成，包内 commit=unknown/dirty=true，均被交付检查拒绝，未部署。Gradle Git 探针复现 missing config value GIT_CONFIG_VALUE_0；仅清理构建进程 GIT_CONFIG_* 环境变量后，原源码重编产生正确提交与 dirty=false。证据 D:/5-package-20261121-git-probe.log，未改系统配置或源码。
- 新增 radar_cruise opt off/on 与 stats 的游戏行为、VS物理与性能仍待实测。既有全局模型贴图扫描1318问题未处理，专服未同步。
- 产物 build/release-candidates/0.1.6.6-37bbb0c96/early-warning-0.1.6.6.jar，SHA256 15909A54620B4294B7FBD51D63B708560C7B576D4DD2FD2DB53AD74B0433A06E。已按用户授权直接原子覆盖海猴，旧包备份 radaraddon-backups/20261121-013114，旧哈希 B8846D2F8C4F41CB0CBBC3C3D0F323D077FDB0E7F26BA4AFBE92766429B7E4BD。各端同包重启后生效。


## 11-25 整合 57fa5236f，海猴 0.1.6.8

- Owner 本会话 GPT；工作树 D:/5-package-20261021，release/0.1.6.8-20261125，快进 origin/integrate-20261014@57fa5236fa6428956989e84cb7d96d6e2bfaf826，源码已有版本0.1.6.8。目标仅海猴，备份旧包后直接覆盖，不杀进程、不改存档或配置。
- 首轮真实 compileJava 失败：CampaignRuntime.rebuild 的 Vec3 site 声明连在 // 注释后，467–469行四处 site 找不到符号。只补注释后的换行，保留原选址表达式与行为；旧码失败证据 D:/5-package-20261125-build.log。修后完整重编与部署结果待下文补记。
- 修后构建提交 810e3b9b09b91722b32686c2a276be7bc7469d08；完整离线 reobfJar 与 sealCores 通过，2m25s。旧码四处 site 符号错误，新码完整编译通过，证据 D:/5-package-20261125-retry-build.log。此修复在本发行分支，尚未回合整合线。
- 产物 build/release-candidates/0.1.6.8-810e3b9b0/early-warning-0.1.6.8.jar，96430671字节，SHA256 9A293EE29112C20C365500C2E573059D49D7257F59BC9D86DDA63B23BC4B550F。包内版本/提交/dirty=false、三核封存、CRC和安装哈希通过。2026-11-25 01:53:42+08:00直接原子替换海猴并将文件名改为0.1.6.8，mods仅一份本模组。旧包哈希 15909A54620B4294B7FBD51D63B708560C7B576D4DD2FD2DB53AD74B0433A06E，备份 radaraddon-backups/20261125-015341。
- 本轮仅构建与产物校验，没有运行游戏行为测试，不宣称所有合入功能实机通过；既有资源扫描缺口未重审。AIRC已合默认256/玩家距离优先，旧配置原样保留，不自动应用新默认值。存档、训练、配置、其他会话工作未动，未杀进程。专服未同步，各端使用同jar重启。


## 11-26 最新12ffd3798，0.1.6.9

- 本次同时核对版本发行分支与整合线：发行仍3f16d7d06，整合更新到12ffd37988c061cb4b1ba6d6cb102d3be3f0a76b，git merge-base --is-ancestor验证包含3f16d7d06。新增OPT-9～11/高空天空与斜程雾。精确提交新建 package/0.1.6.9-12ffd3798-20261126，生产源码无修改、dirty=false，版本0.1.6.9。
- 完整离线 reobfJar 与 sealCores 通过，4m25s，日志 D:/5-package-20261126-12ffd3798-build.log。包内版本/精确提交、CRC、三核封存与安装哈希通过。产物 build/release-candidates/0.1.6.9-12ffd3798/early-warning-0.1.6.9.jar，96656092字节，SHA256 DABA5D1187C7975D6E9B2B042503B450C6C2681FFEA1A67E827D6E134042B2BD。
- 首次向C盘radaraddon-backups/20261126-085522备份报磁盘空间不足，覆盖未开始；复查未生成残缺jar。随后旧550BB85D包完整复制到 D:/5-package-20261021/build/deployment-backups/ha猴/20261126-085558/early-warning-0.1.6.9.jar 并核验哈希，在08:55:59+08:00直接覆盖原包，再核验安装哈希通过。C盘无法容纳暂存副本，本轮没有使用原子替换；未删除历史备份或其他数据。
- 仅海猴，配置/存档/训练未动，未终止游戏，专服未同步。高空天空/雾、真显卡性能及发布卡既有问题仍运行待验，本轮不称游戏实测通过，各端同包重启。


## 11-26 最新dfbf7d648，0.1.6.9

- 同时核对发行分支与整合线：发行仍3f16d7d06，整合更新dfbf7d648f315b9bf43b43aaec9ca3b05506e960，验证包含上轮12ffd3798；新增高空解析天空、云海细化、恢复节奏/积压扫描限额等更新。精确提交创建 package/0.1.6.9-dfbf7d648-20261126，源码无修改、dirty=false，版本0.1.6.9。
- 完整离线 reobfJar 与 sealCores 通过，2m33s，日志 D:/5-package-20261126-dfbf7d648-build.log。包内版本/提交、CRC、三核封存和安装哈希通过。产物 build/release-candidates/0.1.6.9-dfbf7d648/early-warning-0.1.6.9.jar，96662134字节，SHA256 AAEF1E2E954D0EA27020DAAF67E3D13AEC81C7E79BCDA62D4E88F9D554D202C3。
- 09:45:44+08:00旧DABA5D11包已完整备份至 D:/5-package-20261021/build/deployment-backups/ha猴/20261126-094543/early-warning-0.1.6.9.jar 并核hash，再直接覆盖海猴（延续C盘低空间处置，不使用C盘暂存）。未改配置、存档、训练或其他会话工作，未终止/启动游戏，专服未同步。仅构建与产物校验，真显卡画面/性能等运行待验，双端同包重启。


## 11-26 最新04e8b1f82，高空V2，0.1.6.9

- 同时核对版本发行分支和整合线：发行仍3f16d7d06，整合更新04e8b1f820324ab33957af7fed891f9b28fac1e1，已验证包含上轮dfbf7d648。新增高空V2天空/行星背景/云层及GL/资源包稳健性。精确提交创建 package/0.1.6.9-04e8b1f82-20261126，生产源码无修改、dirty=false，版本0.1.6.9。
- 完整离线 reobfJar 与 sealCores 通过，4m41s，日志 D:/5-package-20261126-04e8b1f82-build.log。包内版本/提交、CRC、三核封存及安装哈希通过。产物 build/release-candidates/0.1.6.9-04e8b1f82/early-warning-0.1.6.9.jar，96672382字节，SHA256 F9A44B0C2CC1CCC2D0D812419ADE6B7799DB385C90AFAE064E2D3D083265EBF3。
- 13:25:36+08:00旧AAEF1E2E包已完整备份至 D:/5-package-20261021/build/deployment-backups/ha猴/20261126-132536/early-warning-0.1.6.9.jar 并核hash，再直接覆盖海猴（沿用D盘备份，避免C盘暂存）。配置/存档/训练与其他会话工作未动，未终止游戏。高空V2视觉/真显卡性能等运行待验，专服未同步，各端同jar重启。


## 11-26 最新ede80c595，0.1.6.9

- 同时核对发行/整合：发行仍3f16d7d06，整合更新ede80c5958f75dc876891af4fec8ae9712257b81，验证包含04e8b1f82。新增高空V2后续修正/矩阵和DH深度保护/光学开销优化。精确提交创建 package/0.1.6.9-ede80c595-20261126，源码无修改、dirty=false，版本0.1.6.9。
- 完整离线 reobfJar 与 sealCores 通过，3m10s；日志 D:/5-package-20261126-ede80c595-build.log。包内版本/提交、CRC、三核封存及安装哈希通过。产物 build/release-candidates/0.1.6.9-ede80c595/early-warning-0.1.6.9.jar，96677540字节，SHA256 096B92FD2DE1996AFE6E83B54D830D2F6C1C703488F9AE948B00B2656C1C5133。
- 15:44:08+08:00旧F9A44B0C包完整备份至 D:/5-package-20261021/build/deployment-backups/ha猴/20261126-154408/early-warning-0.1.6.9.jar 并核hash后直接覆盖海猴；仅一份本模组。未动配置/存档/训练/其他会话工作，未终止游戏，专服未同步。用户反馈无BSL改善但太阳弱、日出日落硬边；BSL泛白/色调等仍需实机复验，本轮未声称解决。仅构建产物校验通过，双方同jar重启。


## 11-27 最新017295eca，0.1.6.9

- 核对版本发行分支与整合线：发行仍3f16d7d06，整合更新017295eca89ef652faab98147a3b394f16925fd6，验证包含ede80c595。新增高空V2兼容保护等，HDR/宏观LOD默认关。精确提交创建 package/0.1.6.9-017295eca-20261127，生产源码无修改、dirty=false，版本0.1.6.9。
- 完整离线 reobfJar 与 sealCores 通过，2m50s；日志 D:/5-package-20261127-017295eca-build.log。包内版本/提交、CRC、三核封存和安装哈希通过。产物 build/release-candidates/0.1.6.9-017295eca/early-warning-0.1.6.9.jar，96710141字节，SHA256 B98C1810B3CBDDB09E3175C0A74DC7977EA8B09465B59FFDDC68B75DD799AF2A。
- 01:34:11+08:00旧096B92FD包完整备份至 D:/5-package-20261021/build/deployment-backups/ha猴/20261127-013410/early-warning-0.1.6.9.jar 并核hash后直接覆盖海猴；mods一份本模组。配置/存档/训练和其他会话工作未动，未终止游戏。太阳/日出日落/BSL与真显卡性能仍运行待验，专服未同步，双端同包重启。


## 11-27 最新17f4b1af3，0.1.6.9

- 同时核对发行分支与整合线：发行仍3f16d7d06，整合更新17f4b1af3b48cceeb048a0f8118164b9a0333809，验证包含017295eca。新增默认HDR兼容探测/宏观LOD/采样保护。精确提交创建 package/0.1.6.9-17f4b1af3-20261127，生产源码无修改、dirty=false，版本0.1.6.9。
- 完整离线 reobfJar 与 sealCores 通过，2m39s；日志 D:/5-package-20261127-17f4b1af3-build.log。包内版本/提交、CRC、三核封存及安装哈希通过。产物 build/release-candidates/0.1.6.9-17f4b1af3/early-warning-0.1.6.9.jar，96717325字节，SHA256 E8B092F43A6EE5D2FC91558DF14EFBEAEFFF93FCBD6351F347FAA9C8F50A9CA7。
- 02:17:18+08:00旧B98C1810包完整备份至 D:/5-package-20261021/build/deployment-backups/ha猴/20261127-021718/early-warning-0.1.6.9.jar 并核hash后直接覆盖海猴，mods一份本模组。未改配置/存档/训练/其他会话工作，未终止游戏。HDR探测/宏观LOD及BSL和太阳的真显卡实测仍待验，专服未同步，各端同jar重启。


## 11-27 最新877cb6e46，0.1.6.9

- 核对发行分支与整合线：发行仍3f16d7d06，整合更新877cb6e46eb8795ea9c6eeca1a303704697f069e，验证包含17f4b1af3。新增HDR太阳圆形遮罩移除、光影云层恢复、前景保护与地平线渐隐修正。精确提交创建 package/0.1.6.9-877cb6e46-20261127，生产源码无修改、dirty=false，版本0.1.6.9。
- 完整离线 reobfJar 与 sealCores 通过，2m31s；日志 D:/5-package-20261127-877cb6e46-build.log。包内版本/提交、CRC、三核封存及安装哈希通过。产物 build/release-candidates/0.1.6.9-877cb6e46/early-warning-0.1.6.9.jar，96718915字节，SHA256 680CA972A52F82D75D000331D6701BF60E97DAACDA04AA68A0152F424BEF8FA1。
- 02:44:40+08:00旧E8B092F4包完整备份至 D:/5-package-20261021/build/deployment-backups/ha猴/20261127-024440/early-warning-0.1.6.9.jar 并核hash后直接覆盖海猴，mods一份本模组。未改配置/存档/训练/其他会话工作，未终止游戏。BSL/太阳/云层真显卡效果运行待验，专服未同步，双方同jar重启。


## 11-27 最新694ad3ce7，0.1.6.9

- 核对发行分支与整合线：发行仍3f16d7d06，整合更新694ad3ce7b3a8029382128b490ac4ff1fd2c3822，验证包含877cb6e46。新增深度精度/晨昏/海岸修正与VSPEED代理退休/延迟及HSE按需诊断等更新。精确提交创建 package/0.1.6.9-694ad3ce7-20261127，生产源码无修改、dirty=false，版本0.1.6.9。
- 完整离线 reobfJar 与 sealCores 通过，4m33s；日志 D:/5-package-20261127-694ad3ce7-build.log。包内版本/提交、CRC、三核封存及安装哈希通过。产物 build/release-candidates/0.1.6.9-694ad3ce7/early-warning-0.1.6.9.jar，96750699字节，SHA256 2E2B6D14491763012F7789021ECFCD6836BA6C22363F1B0D83DD81DC5BB88CB5。
- 05:39:44+08:00旧680CA972包完整备份至 D:/5-package-20261021/build/deployment-backups/ha猴/20261127-053944/early-warning-0.1.6.9.jar 并核hash后直接覆盖海猴，mods一份本模组。配置/存档/训练与其他会话工作未动，未终止游戏。画面/BSL/高速实体及性能运行待验，专服未同步，双方同jar重启。


## 11-27 最新3bc9351b0，0.1.6.9

- 核对发行与整合：发行仍3f16d7d06，整合更新3bc9351b01623b18299774f31389ef767d1fe2b8，验证包含694ad3ce7。新增远景合成/DH帧缓冲稳健性、缓存清理和水面部件缓存。精确提交创建 package/0.1.6.9-3bc9351b0-20261127，生产源码无修改、dirty=false，版本0.1.6.9。
- 完整离线 reobfJar 与 sealCores 通过，2m34s；日志 D:/5-package-20261127-3bc9351b0-build.log。包内版本/提交、CRC、三核封存及安装哈希通过。产物 build/release-candidates/0.1.6.9-3bc9351b0/early-warning-0.1.6.9.jar，96757907字节，SHA256 DC843C3C79C5780B7AAFFC80628A1E5D6188E964D65C7A4F275BF55A60BA47F4。
- 13:13:09+08:00旧2E2B6D14包完整备份至 D:/5-package-20261021/build/deployment-backups/ha猴/20261127-131308/early-warning-0.1.6.9.jar 并核hash后直接覆盖海猴，mods一份本模组。未改配置/存档/训练/其他会话工作，未终止游戏。BSL/画面/高速场景及性能运行待验，专服未同步，双方同jar重启。


## 11-27 交接b9e701f43，0.1.6.9

- 按用户截图继续组包，远端发行仍3f16d7d06，整合b9e701f43058837d79adbeb71e644c99e63ad259与截图一致，验证包含3bc9351b0。包含远景R10–R13和挂架展示模型等（模型未注册，不称游戏内可用）。精确提交创建 package/0.1.6.9-b9e701f43-20261127，生产源码无修改、dirty=false，版本0.1.6.9。
- 完整离线 reobfJar 与 sealCores 通过，2m54s；日志 D:/5-package-20261127-b9e701f43-build.log。包内版本/提交、CRC、三核封存及安装哈希通过。产物 build/release-candidates/0.1.6.9-b9e701f43/early-warning-0.1.6.9.jar，96817483字节，SHA256 77FB9AA481A2CC36650B6B44B9350C021F8E4A4F6E331B8CDAB067A97135BA1D。
- 16:12:00+08:00旧DC843C3C包完整备份至 D:/5-package-20261021/build/deployment-backups/ha猴/20261127-161200/early-warning-0.1.6.9.jar 并核hash后直接覆盖海猴，mods一份本模组。配置/存档/训练和其他会话工作未动，未终止游戏。R10–R13真实游戏/BSL/高速场景待验，专服未同步，双端同jar重启。
