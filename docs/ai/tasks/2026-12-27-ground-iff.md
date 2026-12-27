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
