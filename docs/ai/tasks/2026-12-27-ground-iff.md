# 地面载具敌我识别

构建负责人 Codex，D:/CodexBuilds/groundiff1227。源码提交 integrate-ground-iff-1227，起点 0661235d7，已合日报 aac7dbd8b，基线 b386dbb2a。海猴统一安装前与组包会话核对。

## 范围与验证

- GroundIfvTargets 和 GroundGuardCombat 从已加载活体和 VS 船体获取目标，重锁、还击、辅助武器及弹道保护共用敌友关系。保留 32 候选、8 视线、128 实体、64 玩家、4 扩展、距离、支援和部署身份校验。不改已有注册 ID、存档键、协议或武器参数。
- 同一实例验证坦克相互锁定和交火、友军与挡线停火、S50 及其他有阵营标记的活体、步兵、敌方玩家载具、无归属中立、创造与旁观。验证阵营/归属变化与冷却。游戏联动只走 TK-017。编译、离线用例、实机证据分别登记。

## 追加战壕战术与殉爆回收

- 同会话同一工作树接管 Guard 驾驶仲裁、装填倒退/换位、蹭坡和排级交替掩护，调整 GroundTacRules、Planner 与驾驶安全限速。手控、停攻、不可机动和卸载让权。
- GuardCasualties 在回池及重试前核对原车与核心，补管理器标记，快照超限无拷贝回退。验证 HP、拆核心、残骸失败、延迟和存活邻车。
- TK-017 独立测试副本内验收。不得覆盖其他会话组件或用户世界。

## 城市公路巡逻

- CampaignSavedData 保存所属城市和两车两班，按道路图虚拟移动。700 m 分批实体化、880 m 滞回回收，编制损耗和身份验证贯穿读档及城市易主。单独验证出入、战损与重载。

## 合线 23:32

- 分支 integrate-ground-iff-1227 叠加 318242469。70b308a851c2 包含统一敌我、战壕机动与殉爆回收，fe72fbae50db 追加巡逻，均已推送登记，两个 reobfJar 都通过，含 sealCores。当前正式包仍为 555b3f45e56e。groundiff1227 接手统一候选，与性能110 共用同一成品，保留真机 630 秒标记，等正式录制退出。
- GroundChecks 93 项、TankS50Checks 80 项、ArmorQueueCheck 及 FireGateChecks 665 项通过。groundiff02 验证友军停火、IFF 覆盖、玩家模式切换、敌方驾驶、坦克实弹互射，S50 已锁定，未在被击毁前发射。普通活体首次出现炮口低于地面，已补观察位视线。groundbattle01 HP 归零触发后，测试探针 getBlockPos 映射失败，已改为原生 BlockEntity 调用。两者均须复测。
- TK-017 测试只用隔离副本。tools/ai/ground_iff/pack.py 接收本次干净候选包，依赖同一工作树 build/director.cp、编译类和 mappings.tsrg。进入 WSL 工作树根，bash tools/ai/ground_iff/run.sh 唯一任务号。检查三个 Probe 的 END、FAIL、CBC_JOIN、TRENCH、BODY、GuardCasualty 以及实机截图。退出码和标记文件仅表示流程结束。
- 每城最多两个 N54 槽、两班各 5 名，虚拟移动每 20 tick 6 m，沿已建成公路折返，每路最多 512 个粗路点。全局 6 队、半径 1200 m 最多 2 队，每次调度最多启动一辆或一班，同队间隔 20 tick。沿用城市攻占标记、FrontTank 部署身份、FrontService 损伤与 FrontPlatoon 临时成员，整队覆灭走战役 reinforcement_cooldown 及 frontInterval。停用或易主时安全撤回，乘坐中或未自然加载的船体保留绑定，不强制加载。

## 候选 953bcb618b8c 首次同实例联验

- 含性能110 360acbbf60fb，SHA256 346F79FFE4A4DC8C14B8AAAAB6F40C9C870A51CAA78FC401747F96CF29F2DE8B。已完成 reobfJar 和 sealCores，未直接实装。证据在 build/ground-suite/groundall01/groundall01.log 与同名截图。
- 2903–3005 行验证友车挡线停火、创造玩家所驾驶敌车、普通活体、步兵、双方主炮实射。3042–3114 行 S50 已识别并锁定 244 tick，之前对射的 N54 没有发射。下一轮单独用一辆新车对 S50，记录实际瞄点、炮口状态。
- 3203–3275 行验证驾驶和主炮让权、HP 归零、核心破坏、无快照回退，延迟 120 tick 后故障注入首轮拒收。管理器补标、重试入池、同型邻车存活全部通过，无 turret snapshot size。
- 3291–3484 行 2 对 2 实弹验证蹭坡、倒车、突击状态，双方前出车辆先后被毁。最远 20.14 m，未完成交替或错位返程。下一轮用 --drill 仅在 2 对 2 阶段于发射后清除飞行弹，专看机动并保留实弹独立证据。
- 3543–3589 行 920 m 虚拟移动、分批出两车两班、同阵营验证通过。临时探针直接调 CampaignSavedData.save 出现 NoSuchMethodError，改经原版 SavedData 调用以应用 SRG 映射。
- dd6f4d82d011 纳入无票距离保护、按铺好路段往返、退役快照、装甲掩护与换组。离线 GroundChecks 99 项通过。原 GroundBench 11 场无卡死、翻车。GuardMotionBench 在 0/8/14 度地面验证 50 tick 倒车 5.78/6.17/6.07 m，最终横向错位 5.04/4.95/4.96 m，实测直线最高 14.50 m/s、24 度下坡最高 7.61 m/s。台架单测驾驶，不代替实战。

## 12-28 联编 fae87310d7f9

- 含日报 3c2e705ad917、性能110 8e9ca3da17b6、仿生军团 T6 a0afe2f451f0。普通城市两台 N54 与 5+5 步兵。另会话指定的仿生军团城市保留 S50、N54 与 5+6 步兵。成品 early-warning-0.1.7.0-fae87310d7f9.jar 为 126149484 字节，SHA256 3096648FFE71D7CA0CC5564EE3885672A6C2386AAD28282968DC20F1F54465A3。封装通过、dirty=false，成品无三个临时 Probe。
- 使用 build/classes/java/main 优先的路径复验 GroundChecks 99 项和 GuardMotionBench。工具入口位于 tools/ai/ground_iff 与 tools/ai/ground。pack.py 默认实弹全流程，--drill 仅对战壕机动段执行无弹着演练，--city 独立检查普通城市。
- build/ground-suite/groundall02/groundall02.log 第 2883–3067 行 22/22。非专用类活体和士兵均实射，N54 对射锁定 106/89 tick，CBC 1/1 发。单独新车对 S50，t782 识别、t809 CBC_JOIN，未以锁定代替射击。3159–3231 行复验手操、三种殉爆、延时回收、失败重试和存活邻车。
- 同日志 3233–3527 行已明确仅 2 对 2 机动期间发射后移除弹体。最大水平位移 39.95 m，两次换组，实测后撤 5.05/5.67/5.78 m，两个横移 4.54/4.57 m，最大横滚 0.197 rad，17/17（含回收检查）。实弹交战证据仍保留 groundall01。
- 同日志 3590–3745 行完成虚拟移动、分批实体化、保存活动身份和 760 m 保留。战场未清空，巡逻保持 ENGAGED，步兵继续减员，触发移动与回收两项失败。用仅启动 CityRoadProbe 的新世界另测，不以测试进程退出码推断成功。

## 12-28 普通城市复测与封装

- build/ground-suite/groundcity03/groundcity03.log 第 2852–2985 行，首车 t426、次车 t556 和第一班同时出现。第 3098–3241 行，760 m 保留相同两车两班，沿路前进。击毁首车、损失一人、向幸存车注入 22% 磨损后退到 920 m，t1306 回收。t1446 再次进入时只有一辆损伤车与 4+5 人，易主后阵营正确。合计 15/16，未过项是冷池错峰。
- 987fb6c5ef49 将错峰延时同时绑定到 TAOV 完成组装的时刻，含 T6 c0c17a2a1548 的友军信标回调。海猴候选 build/candidates/early-warning-0.1.7.0-987fb6c5ef49.jar，126149569 字节，SHA256 DF134844DE5BEFD9238A419FEECFF638250D3AB2DF948E9DF64FF4BEA7E6EF39。reobfJar --offline 与 sealCores 成功，复核 GroundChecks 99 项与 GuardMotionBench。只在独立副本中加入临时探针，正式包不含探针。
- 车辆识别与战壕数据取自 fae87310d7f9。此后生产变动仅在城市调度和友军步兵接触回调。演练范围为 N54/N90M，没有对 N1000、Z90M 分别跑多车战壕长测。保存与重读使用隔离场景中的 SavedData，不操作玩家存档。

## 12-28 路肩与集结

- groundcity04 在 TK-017 互操作检查退出，未进游戏。groundcity05 第 2878–3043 行，920 m 无实体，精确 700 m 进入，t426、576、596 依次到位两车及一班。第 3060–3121 行，领车稳定在 z=-31.5，下一点 z=-23.5，第二班未到，检查超时。截图已查看。987fb6c5ef49 未覆盖。
- 车辆完成后短暂保留原始集结点，待步兵到齐或最多 60 tick，接战仍立即让给战斗。每名步兵最多三个同侧落点，避开在场车体与树木。直路临近采样点向前多看一段，不跳过转弯和折返。保留仿生班 5+6 及足爪间距。用 --city 复查在场数量、移动、冷却和带损读档。
- 本轮交付范围截止地面、仿生 T6、日报、性能110。后续 1228 新项目另轮交接，保留登记。武直 RTS 1bef7e8190c4 和 866be725286a 基于 987fb6c5ef49，新任务卡和其 AGENTS_HANDOFF 标明本轮不部署。
