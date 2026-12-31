# 攻城抵达、登陆与步兵停步

Codex / cannon1230，integrate-cannon-1230，基线 0823f3d19dc9 已含 integrate-event-flow-1230 的 d2dc6aed1。功能提交 undefined。沿用原有独立行省扫描线程、存档格式、据点时钟和野外目标过滤。

## 攻城与登陆

- CampaignCitySiege 151、260、366、399 行。城镇可用时施行不再等待地形，已到场立即开始。保留计划归属、战役启用、目标锁定和占领校验。普通前线争夺不再妨碍施行。OperationBoard 第 199 行与 CampaignCitySiege 第 275 行按阶段变化通知发起者，避免重复刷提示。
- CampaignCitySiege 第 560、610 行。街道任务排队最多等 60 刻，没有可用快照、任务失败或施行时已抵达都可直接生成。晚到的任务只供建筑索引使用。SiegeCity 第 269 行与 SiegeSeeds 第 23 行按存档的据点数、指挥部方向恢复损坏或缺失的据点布局，再读取原战斗时钟和分数。原街道吸附点若已丢失，恢复只能按几何位置近似。有效存档沿用原坐标。
- CampaignCitySiege 第 171、1717 行，LandingRules 第 6、20 行，FriendGroup 第 49、461、506 行。创造模式参与抵达、登陆、据点与提示。友军抵达只需存活且在同一世界。既有据点高度、队伍计分、友军上限与航母投放配额不变。浅滩允许站立，前方 4–14 格、高差 ±2，回退到身边 1–2 格，仅用活动区块内的安全落点。

## 步兵姿态

- SoldierGait 第 69 行与 SoldierRigRenderer 第 206 行让停步目标回到骨盆朝向，沿用原有限速跟随。SoldierBlend、SoldierFlourish 和 SoldierInertialBlend 统一角差，SoldierRigRenderer 第 323、370 行处理头身与攀爬插值。
- SoldierRigRenderer 第 408 行在动作和惯性层之后做一次腿部补偿。SoldierRig 第 94、255 行将补偿与骨盆成对限幅，以四元数相乘并选取靠近原姿态的欧拉解，腰部限幅 ±75°。复用 SoldierRigState 的临时数组。

## 离线验证

- 旧版与新版各用相同高度快照、同一阻塞方式单独运行。旧版第 2300 刻仍无据点，读档返回未就绪。新版第 59 刻仍等待，第 60 刻同步写入 5 个据点，读档不等规划。SiegeStartTest 另覆盖施行即开始、重规划异常、有效街道优先、迟到不改点、缺失和异常存档、初始 1800 秒及第 5 秒开始计分。
- 停步腿向初值 40°、骨盆 10°，修复后目标从 40° 变为 10°。腰部输入 (-16°,60°,0°) 与腿部偏转 55°，旧解 (164°,65°,180°)，新解 (-16°,75°,0°)。SoldierTurnTest 覆盖正反两侧、重复渲染和 ±180° 过线。SoldierChecks 三个动画组 122/122，SoldierFieldCheck、LandingChecks 通过。
- 历史脚本用 0823f3d19dc9 对照。test_siege_glue.py 的 10 个既有文本匹配失败在新旧两版完全相同，涉及旧通道号、渲染和驻军等。SoldierMotionCheck 第 131 行屈膝差两版均为 20.5°，未超过旧阈值 35°。未放宽这些断言。
- 本轮未进游戏。待实机核查创造与生存玩家同时登陆、发起人提示、自动出兵和士兵移动后瞄准。未修改网络格式，未操作专用服务器。

## 交付

- 38 个套件 176 项通过，含新增 5 项攻城和 3 项动画回归，无失败、无跳过。离线 compileJava、test、reobfJar、sealCores 成功。功能已推登记并通知 flow1228。
- 2026-12-31 13:41:14 备份覆盖海猴客户端，前后 304/304。安装读回 SHA-256 `5A66472D9D6C052F442828CD19835855C7CC29619BFA3BDB85D5C28963957D85`。
- 本机 `D:/CodexBuilds/cannon-delivery/siege-1231/1e55d3130230` 下保存成品、差异、测试结果、旧新对照、阻塞复现用 GateProbe.java。上级目录 backup-356b81d13a16-BA578269 保留旧包。
