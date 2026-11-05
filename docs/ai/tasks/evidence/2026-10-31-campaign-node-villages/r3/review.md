# R3 独立只读复核（已完成）

## P1：已落地分散阵位仅进入 local branch 避障，主进场道路仍切穿阵位

证据：`CampaignRoads.java:205–214` 把 actual installed root 写入 `RoadArea.nodeObstacles`；`RoadTerrain.nodeObstacles` 仅由 `RoadNodeLinks` 消费。`RoadArea.blocked` 不读该集合，主 A* / RoadProfile 仍把节点中心附近 20 格以外视为可施工。`CampaignBases.siteProblem` 的道路门只能解决“道路已规划→新武器落位”，不能解决“武器已放→道路晚到/旧档 v6→v7 重规划”。

真实生产 RoadPlanner + RoadCenterline 小复现（不是替身）：复用 `RoadNodeBranchChecks.vertices()` 平地 scene，并在 terrain.nodeObstacles 设置实际合同 root `(-23,-17),(27,-14),(4,29),(-35,14)`、radius20。主道路最近中心线仍为：
- radar root (-23,-17)：(-25,-11)，距 6.325，落在 radius8 pad 内；
- PAC2 root (27,-14)：(29,-9)，距 5.385，落在 radius6 pad 内/结构extent7；
- PAC3 root (4,29)：(11,32)，距7.616，加半宽2/肩后冲突。
复现目录 `/tmp/r3-approach-witness-6wc8ry5l`（含源码与 javac 真实类）；全量 production 导出 `/tmp/review-r3-roads.json`。

结果通常不是武器被直接覆盖（CampaignProtection 仍挡），而是 RoadSection KEEP 后整段 skipped/永久断路；`CampaignRoads.obstacle:69` 又忽略节点60格内障碍，不会自动绕。加工事后可进一步堵路。因此不能只以保护门未写武器认定已接通。

建议：主进场在接近节点时也绕实际固定位，目标点在 legacy 中心武器处的情况仅豁免最终 apron/不可施工范围，或把主路接点移到能避真实阵位的入口；不要搬旧武器。并补“无图先落位后规划”“v6旧武器+旧圆路升级”的真实规划+施工连通断言。若两种时序刻意延后施工，也应有确定能推进的门，不可仅让 Bases 永久等未创建的图。

## 后续检查

工事持久化/预算代码尚未落地，待查。不修改仓库文件；此记录不是最终验收。

## P2：ownership 目前只防 Scars，不防后续院区/新工事覆写历史施工位置

`CampaignVillages.replaceable:229–231` 没有 `owns` 门；`CampaignFortifications.plan:51–57/place:65` 复用此门。已建工事 coarse_dirt 属 DIRT/naturalGround，玩家拆过的 concrete 位置变为 soft AIR，这两种都能重新成为施工目标。位置墓碑key只保护“同一 node+anchor+rootXZ”，不能保护维修改座/新址新院区碰到旧 owned 坐标。新工事root偏移一格后与旧U共线、或院区延迟支路经过已拆旧工事，是合法可达路径；新journal当前读取 air/粗泥为 expected，故 CAS 不阻止覆盖。全局 owned 已保存了这些具体坐标，直接在 replaceable 或具体施工入口拒绝非本journal owned 可解决；既有 path复用先检data.paths且不写的分支应保留。补 oldfort→拆除→新root相邻/新连接路径，断言 owned 被拆格仍空。

## 已确认的边界（当前代码）

- 64：`CampaignVillages.tick:24` 在 Fortifications 声明占用后直接 return；fort plan只存journal，place最多消耗64条，院区与工事总放置数<=64成立。
- Scars：工事写入data.owned，原有 noteBreak/apply 的 CampaignVillages.owns 两门覆盖工事，不必重复另建Scars注册。
- 一次性key不含unit UUID，同址维修换UUID不会补刷已完成工事；rootY/类型变化终止旧journal；新XZ另留key，旧owned仍保存。
- 清理复杂度：每200tick循环所有history，但只有 !complete 才内层扫units，所以实际 O(history + pending*units)，不是所有历史×units。活动固定节点最多12，通常pending几十；历史墓碑长期线性增长目前不是本轮有证据阻断。可在卡记长期存档成本，避免泛化重写。
- 主预检/每列safeColumn只有开头CampaignBudget.take，没有中途deadline；读数/实测ms仍需runtime测试报告，不把64写上限声称为硬CPU时限。

## 修复复查1（最新 RoadNodeAccess / owned 门）

P2源码门已修：replaceable最前拒绝data.owned，owned path复用先验证旧state并不写，未发现因此重放旧journal；等待runtime相邻新root回归结果。sensor/launcher均读componentFacing实际FACING，旧无batteryHeadings单位回SOUTH，不再向几何函数传车辆role。

P1静态“先完整落位→再开始规划”和v6旧图升级，RoadNodeAccess扩大非施工apron+本地连接的做法有针对性；RoadNodeBranchChecks新增实际RoadSection的KEEP/连通断言合理。

### P1仍漏异步快照竞态（需要补）
`CampaignRoads.start:225–239` 捕获固定RoadArea一次后异步运行（正常可80–235秒）；area:212仅收 `u.id.equals(n.blocks.get(root))` 的已落地武器。期间 CampaignBases.place:319+ 可以把尚未入快照的单位落位；其道路门只查询旧/空rd.graphs。`finishJob:252–255` 直接接纳旧快照结果，下一轮仅比较vertex签名，武器位置/落位状态变化不会改变该签名。故“节点已存在→road job开始（未放武器）→玩家靠近武器先落位→job完成”仍用无obstacle的生产路径，原复现穿阵位成立；维修搜索改root发生在重规划过程中也同理。现有installedBattery测试只测worker开始前已存在障碍，抓不到此时序。

建议用实际固定阵位快照签名在finishJob重验/失效后fresh重规划（不能只增量重用旧冲突edge），或规划前把将落位的有限候选包络也预留。补真实CampaignRoads orchestration时序测试/提取生产入口测试，明确不让节点或公路互相永等。

### 历史工事与道路的保留门仍需说明/检查
RoadArea只捕获当前n.blocks，维修换座/节点迁址后旧battery root可能不再在道路avoid集合；RoadGround.classify当前未读CampaignVillages.owns，coarse_dirt仍是NATURAL，旧工事的泥基础/外坡可被未来road cut覆盖。若本轮约束是历史owned工事也不能互毁，应在RoadGround/最终写入门补owned保护（既有村落房屋亦受益），并验证施工期间快照后新owned也保留。否则必须在卡明确道路可回收旧废弃泥工事这一例外，不能声称全ownership保护。此项暂列P2待root确认约束，不要求泛化重写。

## 冻结版最终专项复查（2026-10-31）

**结论：本专项未发现尚未关闭的代码阻断；可进入主会话独立审查。不是游戏内最终验收。原发现保留在上文，关闭依据如下。**

### P1关闭：主进场/异步快照
- `RoadNodeAccess.apron` 按实际固定根的距离+26保护半径扩展非施工apron；`RoadProfile.design`消费左右端点半径；`RoadNodeLinks.prepare`跨过APRON寻找真实施工端点，保留接高检查/限步路由。旧中心雷达仍可作为图顶点，不把目标封进A*禁区。
- `CampaignRoads.start`记录`RoadPlanGuard`深拷贝顶点/根快照；`finishJob:257–273`在`rd.put`/builder.reset前重验。变化则返回，不发表旧结果；设置REPLAN_REQUIRED、FRESH_PLAN=false、至少100tick冷却。
- `CampaignRoads.tick:136`以rebuild(...fresh=true)重算，不重用冲突旧边；:155在待重规划期间暂停施工，:167的FRESH_PLAN门暂停旧路拆除。稳定后清REPLAN_REQUIRED再接纳，无武器搬动/节点永等依赖。
- `RoadNodeBranchChecks`包含先落位后道路、v6升级的实际RoadSection净空/物理路面连通；`snapshotRace`实际调用纯生产Guard测中途落位/改root/改节点、顺序无关和深拷贝。
- `/tmp/campaign-r3-road-runtime.log`：真实RoadGround+RoadSection+RoadBuilder 16检查PASS；ownership-before-AIR、队列施工时新ownership、async接纳3变异被杀。接纳前置/fresh接线为静态断言，未冒充完整Forge线程调度测试。

### P2关闭：历史ownership与后续写入
- `CampaignVillages.replaceable`最前拒绝全局owned（包括已拆为空气的坐标），Fortifications复用该门；路径只在验证已有path state后不写复用。相邻新root/新院区不能重刷历史工事。
- `CampaignRoadGround.classify`在AIR/NATURAL判断前KEEP owned，tree/falls也拒绝；`CampaignRoadBuilder`最终逐格写入前再查owns，命中后终止该section并反馈精确障碍坐标，覆盖预检后才取得ownership的竞态。
- `CampaignRoadJournal`undo、teardown两处恢复均拒绝owned；这是源码核对/接线断言，非本专项新增的实际NBT世界恢复运行测试。
- 近节点障碍现在进入节点避障/apron，不再直接忽略，因此保留历史工事也有重规划出口。

### 其它已核对
- `inheritBatteryHeading`维修时复制到fresh.contact并删old.contact；旧无marker部件和TOR/GEPARD/T72/SMERCH仍走South优先，不调用不支持的layout role。
- 工事读实际root FACING；几何4份JSON的前半区全空、后3格缺口、发射架最高2格/传感器最高1格与真实Java导出一致。施工周围其它固定单位/道路/玩家列保留；缺区块等待；64总写入门不变。
- Runtime最终记录（独立执行者结果，本审查未重复跑）：geometry762817+11变异；Fort/Village/Data+提取真实创建/维修/Base入口28299+8变异；R2院区358319+12；Scars生产恢复路径+2变异。边界世界仍为替身。
- 清理复杂度仍O(history + pending*units)，活动工事有限，历史墓碑线性遍历；本次无实机CPU证据，未扩大为代码阻断。替身262.66ms峰值不作实机性能结论。

### 预览核对
已实际看`preview/pac_context.png`、`fortification_close.png`。集中混凝土院区保留；雷达、发射架、CIWS分开；道路是开放不等半径连接，低护墙未包住发射架正面。
`layouts.json` PAC_0的6个rootXZ逐项等于roads.json的weaponRoots；实际选用生产候选attempt6=(-60,-60)，未为摆图另移武器。Road fixture明确为已装PAC再规划的gentle合成地形，资源/几何来自Java导出；viewer真实加载工事JSON和现有武器模型，工事会按真实样例高差/道路避让跳列。渲染非实机，外围景观可有示意起伏；不把截图当作存档/动态发射验证。

### 留给root收尾与游戏内
完整road回归正在执行的log含预期mutation FAIL，不能用其中单条FAIL认定生产失败，也不能提前声称全套结束；以root最终退出码为准。真实CP差分由root完成。本专项没有重跑其全套以避免CPU争用。
仍需实机：首次节点/旧v6升级、规划期间到场、卸载重载、维修改座、拆工事后重启/道路翻新，以及发射盖/弹道/CIWS射界和spark主线程耗时。当前专项无须继续修改后才提交的阻断；最终审查者仍为用户主会话Claude。
