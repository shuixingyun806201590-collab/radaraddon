# 战役控制区占领与争夺细化（campaign-capture-refine）

- owner：Claude（本会话）；状态：**已实现（分支 `feat/campaign-wave-defense-20261023`），编译/封存通过，已部署海猴，运行待验**
- 基线：战役代码**不在 main**，在 `feat/s25o-integration-20261023`（最新整合线，含 e4be0a5b 据点占领）。实现须基于该分支开新分支。
- 已部署的 f6c8037f **不含**据点占领（e4be0a5b 不是其祖先）。
- 预计文件：`campaign/CampaignFront`、`CampaignSite`、`CampaignConfig`、`CampaignSavedData`、`CampaignSnapshotPacket`、`campaign/client/*` 据点 HUD/地图。

## 现状（e4be0a5b / CampaignFront）
- 起点：PAC/雷达/岸舰节点被毁 → 原址成为据点（CONTESTED），控制区挖洞（半径 CONTESTED_R，客户端 10 s 收缩动画）。打击节点、补给点、核污染点不开据点。
- 坚守：据点水平 `capture_radius`=300 内**任一玩家**在场，每秒 +1 s；满 `capture_hold`=7200 s（2 小时）占领。无阵营/人数/舰船区分，`holder`=第一个玩家。
- 衰减：无人时进度**不衰减**，只在无人满 `capture_abandon`=900 s 时整个放弃、控制区恢复。
- 反制：坚守期间每 `capture_wave`=900 s 派轰炸机（`capture_bombers`=2 + 护航），每颗炸在据点上的炸弹扣 `capture_penalty`=3% 进度。无地面反攻。
- 占领后：洞扩到 CAPTURED_R（2000）；敌方需本区工兵补给点（DEPOT，`depot_delay`=600 s，被毁过 ×2）→ 每 `retake_gap`=1800 s 出工兵直升机+轰炸机掩护，据点内**无玩家**时着陆 30 s 即夺回，原节点重建。
- **收益：占领本身无奖励**（只有摧毁节点时的击毁奖励）；占领后无持续收益、无防守加成。
- 同步：战役通道 v7 快照带 sites；地图据点旗/进度弧，近据点坚守面板。命令 `/campaign capture [start|fast]`。

## 已知粗糙点（细化候选）
1. 2 小时纯挂机坚守，一人站着就行，舰船/火力无关。
2. 无人不衰减，离开 14 分钟回来进度原样。
3. 敌方只有空袭，没有地面/舰艇反攻，有人在场就完全挡住工兵。
4. 占领没有回报，也没有据点功能（补给、雷达、复活点）。
5. 多个据点之间、与控制区总体（全区占完？）没有联动。

## 待用户定方向
- 判定：玩家人数加速？区内玩家舰船/载具算？敌方单位在区内时暂停（真正“争夺”）？
- 衰减：无人时按速率回退？还是保持现状只计时放弃？
- 时长：2 小时是否过长？
- 敌方反攻：加地面车辆/直升机突击，敌方在场即暂停或回退？
- 占领收益：一次性券/研发点、按时产出、或据点提供功能（友方防空/雷达覆盖/补给）？
- 全区联动：区内全部节点占领 → 该区解放？
- HUD：争夺状态（我方/敌方/僵持）、衰减提示。

## 用户方向 v1（2026-10-23，流程先逐条补充，定稿后再实现）
总体：据点争夺改为**波次防守**。
1. 触发：炸掉节点的 PAC 或岸舰导弹**本体及其雷达** → 开启节点争夺，控制区挖洞（保留）。
2. 全世界**同时只允许 1 个争夺**；其他满足条件的节点进入“暗 UI”排队，上一个结束后立即开始。
3. UI：控制区内玩家视角上方有提示条（已有，偏挡视线；动画等后续专做）。
4. 第一波：从别的节点真实刷出 1 架运输直升机（AI 蓝图 `default-ch53`）+ 2 架战斗机夺制空，飞向据点。
   - 运输机降落到节点并空投物资托盘（GPT 的“物资托盘（带货物）”，分支 `feat/supply-pallet-ingame-20261023` 7841ab8d，未进整合线）→ **防守失败**，节点武器 5 分钟后修复。
   - 运输机被击落 → 进入第二波。
5. 一、二波之间刷支线：控制区内合适位置刷 2–3 个轰炸战区（战役 strike 节点已能绑定 StrikeZone），其中 1 个带 Tor，其余带猎豹（Tor/Gepard 载具已有）。须在第二波开始前全部摧毁。
6. 支线未按时完成 → 下一波难度提高（更多敌人来抢）。

现成可复用：`CampaignRuntime.newUnit/room`、`CampaignKind.HELI/FIGHTER`、`StrikeZoneOps.beginCampaignZone`、`CampaignVehicles`（TOR/GEPARD）、`CampaignFront` 据点/洞/HUD 框架。
ch53 蓝图：`.minecraft/versions/大冒险海权论V2.3 海猴V1.0/ai_schematics/default-ch53.nbt`（15916 B）。

## 用户方向 v2（2026-10-23）
- **5 波**，难度逐波上升（类似“正当防卫”通缉等级）；每波约 20 分钟。
- **轮换派兵（栏位制）**：
  - 空中栏位 2 个（支线失败 3 个），固定翼与直升机共用；哪个机种 CD 先好刷哪个。机种独立 CD，死亡开始计时：战斗机 FOX2 4 分、FOX3 6 分；直升机纯机炮 3 分、AGM 6 分。
  - 轰炸机栏位 1 个，独立：炸弹 3 分、AGM 6 分、反辐射 6 分、精确制导炸弹 6 分。
  - 3 分钟内找不到合适目标 → 返回出发节点消失，换另一机种出动，原机 CD 减半。
- **第二波轰炸机编队**：开场 2 架（支线失败 3 架）编队，到节点投弹（**不破坏地形**），投完不返航，继续直飞 800 m 后消失；若投完消失都没被击落 → 不等 CD（约 8 分/架），立即刷下一编队，且第二波结束时间 +5 分（支线失败 +7 分）。一直刷到本波末的运输直升机出现为止。
- **支线**：限时 8 分钟；失败可叠加，首次全部栏位各 +1，之后每次随机一个栏位 +1。
- **运输直升机**：在节点中心 100 m 内悬停 30 s，期间播完托盘空投动画 → 失败。托盘落地后按特效计算摆成多方块结构，托盘无敌，节点修复后消失。
- **失败**：节点恢复，控制区洞收回；节点的 PAC/反舰导弹武器 10 分钟无敌（不受任何伤害）。
- 删除：旧“坚守 2 小时”、旧工兵/DEPOT 夺回（由运输直升机替代）。排队中节点不挖洞，也不自行修复。

## 用户方向 v3（2026-10-23）
- 每过一波，所有机型 CD −15 s，逐波叠加（第 n 波 −15×(n−1) s）。
- 第 5 波防守成功 = **占领**：洞扩大，节点永久移除，发奖励；之后敌方**不能反夺**。另加 OP 指令让敌方控制区向其他方向扩张（补回失去的面积）。
- 每波**中间和结尾**各来 1 架运输直升机。
- 争夺期间节点范围内**必须一直有至少一名玩家**。
- 轰炸机编队不占轰炸机栏位；每个成功投弹的编队都让本波 +5 分（支线失败 +7 分）。
- 运输机只要没把托盘放到地上就算防守成功（悬停中被击落 = 成功）。

## 提案（Claude，待用户确认）
- 奖励（用户定 2026-10-23）：每守住一波 5000 券；第 5 波完成 15000 券（取代上面 320 券提案）。分配待定：默认为该波参与玩家按在节点内时长分成，不乘天数加成。
- 无人在节点：给 60 s 宽限倒计时（HUD 红闪），超时 = 防守失败（同运输机落地）。
- 各波机种开放：
  | 波 | 空中栏位可出 | 轰炸机栏位可出 | 其他 |
  |---|---|---|---|
  | 1 | FOX2、机炮直升机 | — | 开场 ch53 + 2 战斗机 |
  | 2 | + FOX3 | 炸弹型 | 轰炸机编队循环 |
  | 3 | + AGM 直升机 | + AGM 型 | 编队循环 |
  | 4 | 全部 | + 反辐射 | 编队循环 |
  | 5 | 全部 | 全部（+精确制导） | 编队循环，运输机带 2 护航 |
- 支线：每两波之间都有（共 4 次），8 分钟。
- 波次推进：本波**结尾**运输机被击落 → 进入支线 → 下一波；中间运输机被击落只是继续本波。

### 待补充（v2 后剩余，已由 v3 回答大部分）
- 第 5 波打完（最后一架运输机被击落）的结果：占领（洞扩大、节点永久失去）？奖励？占领后敌方是否还能反夺？
- 每一波是否都以运输直升机收尾、都有支线？各波 1–5 具体配置（哪波开放哪些机种、运输机护航数）。
- 第二波编队的轰炸机是否占用轰炸机栏位；“+5 分”是每个成功编队都加还是只加一次。
- 运输机悬停期间被击落 → 托盘动画中断，算成功防守？

### 待补充（v1，部分已由 v2 回答）
- 共几波？第二波起内容（几架运输机/护航，是否地面）？全部打退后的结果：占领（洞扩大）还是只是保住据点？
- 第二波开始时间/支线时限；支线失败加多少难度，是否叠加；支线完成是否有奖励。
- “节点武器 5 分钟后修复”：争夺结束、洞收回、节点在原址恢复？玩家这次失败后多久可以再打？
- 降落判定：需在据点多大范围降落多久；托盘是真放方块还是只是特效；直升机落地后能否再被摧毁挽回。
- 防守成功条件是否还要求玩家在据点范围内（旧版坚守 2 小时是否取消）？
- 排队中的“暗 UI”节点：是否已挖洞，排队期间节点能否修复。
- 占领后工兵夺回流程（DEPOT/工兵直升机）保留还是改成同样的波次？

## HUD/动画清单（定稿 v3，2026-10-23）
### 屏幕 HUD（控制区内玩家）
| # | 名称 | 何时出现 | 位置 | 内容与动画 |
|---|---|---|---|---|
| H1 | 争夺开启横幅 | 节点本体+雷达被毁 | 中上 | 横幅滑入停 3 s 滑出：“据点 #n 争夺开始 · 第 1 波” |
| H2 | 波次条 | 争夺全程 | 顶部居中，半透明可缩小（替代现有挡视线提示条） | 5 格等级+本波剩余时间；升波时新格点亮闪 3 下；本波被延长时时间数字弹跳并显示“+5:00” |
| H3 | 栏位面板 | 争夺全程 | 右上，可折叠 | 空中栏位×N、轰炸机栏位×1：在场显示机种图标，空位显示 CD 环倒计时；栏位 +1 时新格从右侧弹出 |
| H4 | 来袭告警 | 刷出敌机/编队/运输机 | 屏幕边缘 | 方向箭头+机种+距离；战斗机/直升机白，轰炸机编队红闪，运输机黄色专用图标并伴提示音 |
| H5 | 投弹提示 | 编队投弹成功 | 中上小条 | “编队投弹成功 · 本波 +5:00”，红色 2 s |
| H6 | 运输机悬停进度 | 运输机进入节点 100 m | 屏幕中央 | 30 s 环形进度+“物资投放中”；被击落时环碎裂、显示“投放阻止” |
| H7 | 节点无人警告 | 节点内无玩家 | 中央 | 红框闪烁+60 s 倒计时“返回据点”；回到据点立即消失 |
| H8 | 支线任务卡 | 波间支线开始 | 右侧 | 8:00 倒计时+2–3 个轰炸战区勾选项（Tor 区标“道尔”），完成一项打勾动画 |
| H9 | 支线结算 | 支线结束 | 中上 | 成功绿色；失败红色“空中栏位 +1”/“轰炸机栏位 +1” |
| H10 | 波次结算 | 本波结尾运输机被击落 | 中央 | “第 n 波守住”+本人分得券数滚动计数 |
| H11 | 结果画面 | 第 5 波完成 / 失败 | 全屏中央 | 成功：“据点占领”+15000 券分成；失败：“据点失守”+“节点武器无敌 10:00” |
### 世界/地图动画
| # | 名称 | 何时 | 内容 |
|---|---|---|---|
| W1 | 控制区挖洞 | 争夺开始 | 地图洞从 0 收缩展开 10 s（已有，沿用） |
| W2 | 洞扩大 | 占领 | 洞扩到占领半径 10 s，边界由黄转蓝 |
| W3 | 洞收回 | 失败 | 洞收拢到 0，10 s |
| W4 | 托盘空投 | 运输机悬停期间 | 托盘挂索下降 30 s 同步 H6；落地扬尘，生成多方块托盘结构（无敌，节点修好后消失） |
| W5 | 节点无敌护盾 | 失败后 10 分钟 | 节点上方护盾图标+倒计时（世界与地图） |
| W6 | 排队暗图标 | 有节点排队 | 地图节点灰色暗图标+“排队 #k”，不弹 HUD |
| W7 | 支线战区圈 | 支线期间 | 地图/世界画战区圈，Tor 区单独标记 |
| W8 | 据点范围圈 | 争夺全程 | 世界地面 100 m 投放圈+节点范围边界，玩家出界时变红 |

## 约束
- 战役通道改字段需升通道版本（当前 v7）；SavedData 只加新键。
- 交付：`reobfJar --offline`（含 sealCores）+ 按 `AGENTS_DEV_ENV.md` 部署；worktree 缺 `libs/`、`tools/seal`，需从 D:/5 链接/复制，曾遇 seal 密钥不一致。D:/5 主目录勿构建。

## 实现（2026-10-23）
- 分支基于 `feat/s25o-integration-20261023`，cherry-pick 物资托盘 7841ab8d（未合入其音爆提交）。
- 新：`CampaignSiege`（数值表）、`SiegeSlot`（栏位存档行）、`CampaignSiegeView`（快照行）；重写 `CampaignFront`（状态机）、`CampaignSite`（新存档键，旧档 wave=0 → 从第 1 波重开）、`client/CampaignFrontHud`。
- 挂钩：`CampaignRuntime`（触发=发射架+雷达都毁；SUPPLY/EGRESS 移动；栏位机失去目标不立刻返航）、`CampaignBodies`（运输机悬停 tickHoverYaw、实体名额优先）、`CampaignRaids`（编队投弹 NONE、投完 EGRESS 800 格消失）、`CampaignCombat`（节点无敌）、`CampaignProtection`（托盘无敌）、`CampaignBases`（支线防空车按自身位置布置）、`CampaignNuke`、`CampaignCommands`（`/campaign capture next|expand <据点> [格]`）、`CampaignClient` 地图（排队灰标、支线战区圈、无敌倒计时）。
- 战役通道 8→9（快照 sites 字段语义变化）；主通道未动。ch53 打进 jar 蓝图池（index/bundled.json/FILES）。
- 删除：坚守 2 小时、工兵补给点/工兵夺回（旧 RETAKE 单位自动返航；已有 DEPOT 节点保留不再新建）。

### 实现取舍（需实机确认）
- 开波后有 3 分钟“回到节点”窗口，之后无人超过 60 秒宽限才失守（支线在外面打，回程需要时间）。
- 支线全部摧毁后 60 秒开始下一波；超时则结算失败并立即开下一波。
- 第 5 波奖励为 15000（不叠加 5000）。
- 运输机只在实体化（玩家看得见、能打）时累计悬停；离开投放圈进度保留。
- 托盘下落用 block_display 展示实体逐 tick 下降；落地铺 2×2 `supply_pallet`。
- 支线防空车挂在最近的已布置、雷达完好的节点上（开火需该节点雷达）；没有合适节点则只刷战区不刷车。
- 地面 100 m 投放圈（W8）、世界内护盾图标（W5 世界部分）未做，地图/HUD 有对应提示。

## 验证记录
- 2026-10-23：`compileJava`/`reobfJar --offline`（sealCores key c1cd4be4）通过；`tools/ai/test_campaign_*.py` 16 个全过（capture 46 项含真 CampaignSite/SiegeSlot/CampaignSiege 存取与冷却）。未进游戏。
- 2026-10-23 18:09：本地分支 `deploy/wave-defense-20261023`（release/0.1.2 + 本分支，构建提交 23904704，未推送）封存包部署到海猴 `mods/early-warning-0.1.2.jar`，SHA256 131EBA21…EB852；旧包 FB0676D0 备份在 `radaraddon-backups/20261023-180900`。部署前无游戏进程；TAOV2/2.3c 目录已不存在；专用服未同步；实机未验。主通道 364、战役通道 9：双端同 jar 全退再进。
- 2026-10-23 18:2x 实机（用户截图 + latest.log）：ch53 一直没有 VS 实体。日志里 SchematicKey@2ce33c23（质量 46210）反复 spawn 后被 `CampaignBodies.virtualize` 删除。根因两个：① 运输机（HELI，task SUPPLY）算进 fighter_cap=2，又不算“committed”，开场两架战斗机一进候选，它就被当成闲置单位拆掉；② 拆掉后的虚拟运输机没有 hostile，不走 standoff 等待圈，直接飞到玩家头顶 64 格处；而 500 格内（SPAWN_MIN_AIR）不实体化，于是永远刷不出来。修复：据点飞机（栏位机/运输机/编队，`CampaignFront.capExempt`）不计入 fighter_cap/bomber_cap、不会被当闲置单位拆；运输机等实体名额时，可以顶掉任何安静的实体单位，自己永不被顶；虚拟运输机和编队在玩家 800 格圈外等待，直到实体化。编译与测试通过，运行待验。
- 2026-10-23 18:42 实机第二轮：ch53 已能实体化（18:32 刷出，18:35 被玩家击毁，ship 187）。新问题：`/campaign debug` 显示实体上限 6/6，6 架实体机都在约 3300 格外（多为返航中的栏位机），玩家附近不再刷实体；日志 18:35 之后再无 spawn。根因：出发节点离据点约 3300 格，在开壳时的 dropRange（shell_far+600=4100）之内，返航的实体机不会按距离变回虚拟，一直占着物理名额；腾名额时只试最远的一架，它拆不掉时（贴着别的船）就整轮放弃。修复：返航中、离所有玩家超过 materialize（1800）且安静的实体机立刻变回虚拟；腾名额时最远的三架依次试。另：玩家当时不在 VS 载具里（debug：“目标不在 VS 载具里”），战斗机不会把这样的玩家当目标，直升机也不打飞行中的玩家，所以栏位机到场 3 分钟没有目标就返航，这是按设计。编译与测试通过，运行待验。
- 2026-10-23 更正：读存档 `radaraddon_campaign.dat`（18:42）核实，ch53 在该局**从未实体化**；18:35 被击毁的 ship 187 是重启时被 TAOV 收回池子的一架战斗机，18:19–18:21 反复 spawn/virtualize 的 2ce33c23 是 rseji 武装直升机。之前“ch53 被当闲置单位拆掉”的判断没有直接证据，cap 豁免改动保留，但它不是已证实的根因。存档实况：4 架返航栏位机（3 rseji、2 FOX2）在 3 区节点停着占实体名额，且互相贴在一起，`virtualize` 因 nearby_ship_contact 拆不掉；栏位机虚拟飞行瞄的是据点地面高度（72）+30/45，在丘陵上卡 terrain_wait（y≈112–125）；ch53（SUPPLY）停在出发节点附近，同样瞄低空。修复：据点飞机瞄点抬高（运输机离地 60+40、直升机 70+30、固定翼 180+45；飞行中的单位每秒刷新瞄点）；`virtualize` 不再因为挨着别的战役船拒绝；每次实体化写一行日志（单位号、机种、蓝图、任务、ship、坐标），便于下次直接确认 ch53。玩家当时不在载具里、处于飞行状态，快速测试里用 `next` 跳过了第 1 波和支线（日志：已跳过第 1 波 / 支线即将结算）。
- 2026-10-23 19:04 实机第三轮（新增的实体化日志）：轰炸机、战斗机、rseji 都有 `is real`，ch53 一次都没有。根因：`schedule` 只让“作战中”（committed）的战斗机/直升机类单位进候选，SUPPLY 不算，所以运输机一直停在 950 格的等待圈上（用户看到“直升机一直在 0.9km”）。修复：SUPPLY 也进候选。
  其他反馈与修复：① 接管中的飞机直接对准一个点飞，到目标上空时几乎只剩竖直分量，在战区上空反复拉起、俯冲 → 新增 `CampaignSteer`：近处水平盘旋（固定翼 600 格、直升机 250 格），爬升/下降率有上限；空袭轰炸机穿越目标，飞出 900 格再掉头；编队僚机跟长机，占侧后方槽位并按前后误差加减速。② 被击落立即消失 → 新增 `CampaignWreck`：判毁后不立即删船，接管飞控打旋下坠、拖烟带火，触地或 30 秒后爆炸删除（不存档）；被 BvrAirGhost 驾驶的战斗机，坠落时会不会和 ghost 抢飞控，运行待验。③ 掉帧：hitch 报告里客户端 `CampaignFrontHud.render` 占 4.9%；服务端主要是 CBC、VS 区块体素化（多架飞机实体化引起区块加载）和 `materialize`，本轮没做专门优化。另：19:02 据点因“节点内无人坚守”失守，符合规则。
- 2026-10-24 代码审查修复（Claude，用户："帮他检查 bug 并修了"；分支 `fix/wave-defense-review`）。已修：
  ① 旧档据点整条丢失：旧版 `"wave"` 存的是 long（下一波轰炸时刻，如 54000），新版同键 `getInt` 读成波次 > 5 校验失败、整行进 `unread`（已占领的据点消失、洞没了、原节点在别处重建）→ 只在 int 类型时读，否则 0；测试的旧档补上 `putLong("wave",54000)`。
  ② 支线防空车按 `task=="SIDE"` 认，宿主雷达一看到玩家 `engage` 就改成 ENGAGE/INVESTIGATE → 清不掉、被打掉后原地重建 → 改按 `!mobile && group<=-1000` 认。
  ③ 支线失败加的栏位多于本波开放机种时（第 2 波轰炸机只有炸弹型）永远空着 → 栏位数 ≥ 开放机种数时允许同机种再出一架。
  ④ 运输机实体化失败 3 次后不再在禁刷圈外等，虚拟飞到玩家头顶永远刷不出、也就不悬停，本波卡到燃油耗尽被当"撤离"白送 → 运输机始终在圈外等。
  ⑤ 编队投弹延长等全编队离场才结算，期间本波结尾运输机已出发就被吞 → 第一次投弹时立即延长（`CampaignFront.formationHit`）。
  ⑥ 运输机等名额时可拆任何安静实体机，包括玩家眼前的和正在投弹的编队 → 排除编队（RAID/EGRESS）和离玩家 500 格内的。
  ⑦ 占领时快照在写 `waves`/`pay` 前就 return，结果画面显示"1 波全部守住"且不显示分券 → 提到 return 之前。
  ⑧ 支线车跟宿主节点共享 10 分钟无敌、并让宿主部件全毁时不判毁 → 两处都排除支线车。
  ⑨ 被击落正在坠落的飞机仍被 `holdsPilot` 按任务航线接管，和 `CampaignWreck` 的打旋下坠抢飞控 → 坠落中直接交给 `CampaignWreck`。
  未改：失守提示"5 分钟后修复，控制区恢复"与代码一致（REPAIR 期间洞保留，修复完才收回），不算 bug。验证：严格 javac 无本模组错误，`test_campaign_*.py` 全过（capture 67 项）；未构建 jar、未进游戏，运行待验。
- 2026-10-24 实机反馈（用户截图）：① 开启争夺/前线部队等切入没播——`ContestHud` 从未接服务端，已在 `CampaignFrontHud.onSnapshot` 按快照变化驱动（开启横幅+前线、升波烈度+第 2/3/5 波切入、支线开始/完成/失败、编队投弹=临空、失守、占领+分券），切入排队不叠。② ch53 侧着飞、低速大倾斜、投放后竖着滚一圈：战役按固定翼 `CampaignSteer`/直推方向飞它，且不给 `HeliAirHover` 脉冲（TAOV 按前向速度把偏航打成 0，机头转不过来只能斜着平移）→ 新增 `CampaignHeliSteer`，所有战役接管的直升机按 `FighterAirPilot.heliOrbit` 规矩飞：每 tick 脉冲、机头没对准先原地转、限速 28、小升降量；运输机进 80 格后飞到据点中心正上方、下降到离地 35 格（`CampaignFront.dropHeight`），在中心 15 格内且到高度才计悬停。③ 托盘下降卡顿：进度用 `hover + clock%20`，每秒结算点不在 clock%20==0 时会往回跳 → 从上次计秒时刻逐 tick 续推（`HOVER_AT`）。编译与测试通过，运行待验；ch53 的机头是否为船局部 +Z 未核实（若仍侧飞，请截 `/campaign debug` 与 F3 朝向）。
- 2026-10-24 实机第二轮（用户截图 `/campaign debug`）：运输机显示 0.9/0.6 km 却看不见——"实体上限 6/6"，5 架 1.6 万格外的实体机（无诊断标记）占满名额，运输机在禁刷圈外一直虚拟。修：腾不出名额时运输机超上限 1 架刷出（`transportOver`，诊断 over_live_limit）；远处实体机不变回虚拟时写原因（far_wait / far_recently_hit / far_round_nearby，或 virtualize 自己的诊断），根因待下次 debug 截图确认。支线：服务端狼烟 `sendParticles` 速度倍率传 0 → 粒子静止堆成一团，改 1.0（与客户端一致上飘）；支线卡与广播不再写道尔/猎豹（用户："没必要说是具体哪个型号什么战区"），卡上改"战区 1/2/3"。编译与测试通过，运行待验。
- 2026-10-24 日志（latest.log，build d33f2ee93d13）：据点 #3（-6613,-11884）的 5 架实体（FOX2 209/199、ch53 210、xgetl 211、rseji 156）在玩家去 1.5 万格外的据点 #4 后一直实体，占满 6/6，之后的运输机/编队只能虚拟（HUD 显示 0.2–0.9 km 却看不见）；日志无 teardown 失败行 → 卡在 lastHit/engagedNear 判断（待新诊断确认）。已加：2×dropRange 外 2 分钟强制变虚拟；运输机与编队都必须实体（`mustBeReal`），腾不出名额可超上限至多 4；编队也在禁刷圈外等。占领（用户："不是中间挖个洞，而是让这片区域直接脱离控制区"）：`CampaignFront.detach` 沿控制区中心→据点方向在据点 CAPTURED_R 前切掉多边形（12 顶点不变，越线顶点挪回线上），据点离中心太近时最多切 65% 并保留洞。运行待验。
- 2026-10-24 逻辑审查（用户："再检查代码和合理性"；自查 + 独立审查 agent）。已修：栏位面板/支线卡被注释吞掉从不绘制（3fb728b1 接线时引入）；切入/警报对全世界玩家都播 → 只对据点 8000 格内玩家；失守修复中的据点挡住紧接开启的排队据点 → 选据点时优先非修复；占领切区原为"越线顶点挪回线上"，会多切线内区域（模拟 53% 情况误切，最深 2.8 km）→ 改为精确半平面切割（越线串首尾放到边与切线交点、中间均分；单顶点越线或切后有已布置/在打/打击节点落区外则保留洞；scratchpad detach2.py 3000 例误差 0）；占领洞改回扩大（缩小像失守）；运输机 12 分钟（快速 4 分钟）未开始投放就撤换重派，不再飞到没油白送守住；投放中心等待离开中心即重置，三张临时表随存档卸载清空；直升机巡航按前方地形抬高（floorAhead）；`/campaign disable`、换维度、退出时清掉争夺 HUD；支线车不再由宿主节点的补放分支提前布置；支线失败的预算切入先于下一波的烈度大字（大字与警报也排队）。未改：`/campaign capture next` 跳过支线按失败结算（测试命令语义）；shell 模式（默认关）下运输机被挡在 shell_near 外的问题由撤换重派兜底。编译与测试通过，运行待验。
- 2026-10-24 ch53 仍侧着飞（用户截图）：解析蓝图 `default-ch53.nbt`：机身沿 X（长 31、宽 8，尾桨在 X 负端），ai_flight 朝东（+X）；其余蓝图（il-28/noxes/rseji/krwqm）ai_flight 都朝南（+Z）且机身沿 Z。代码一律把船局部 +Z 当机头，ch53 于是被侧面对准目标。修：`CampaignHeliSteer` 的机头改取该船 ai_flight 方块朝向（`TaovAirFlightBridge.flightFacing`，按船缓存，读不到时 +Z）。前提是 TAOV 以 ai_flight 朝向为机头（其余蓝图两者一致，无法区分）；若仍侧飞，说明 TAOV 用 +Z，需把 ch53 蓝图转 90°。运行待验。
- 2026-10-24 实机（用户截图）：① 一发导弹 TAOV 血条掉一半就被判击落——血条是 TAOV 自己的等效质量，战役另有血量（HELI 120，按质量比例/方块数折算），两套各算；运输机战役血量改为 2 倍（`CampaignSiege.TRANSPORT_HP`），一发约半血、两发击落；补 `ship.default.ch53` 翻译（原显示原始键名）。② 击落后计时卡 00:00：本波时间到后结尾运输机已出动，要等它被击落/投放才结束；计时改显示红色 "--:--"，下方原波次条写"结尾运输机已出动"。③ 到了据点上空不投放：加保底，在据点 100 格内满 45 秒即开始投放（悬停飘出中心 25 格或降不下来时）。运行待验。
- 2026-10-24 实机（用户截图：ch53 血条只掉一点就被击落；武装直升机飞得怪、不打人）：根因 `CampaignUnit.hullBlocks` 从未赋值、一直是默认 100，方块伤害按"打掉块数 × 血量 / 100"算——584 块的 ch53 被炸掉 100 块就算满伤，7753 块的导弹舰同样 100 块即死，il-28（461 块）约 4.6 倍。修：实体化绑定时数船坞框内实际方块（`CampaignBodies.countHull`），首次挨打仍为默认值时补数（加回本次打掉的块）。武装直升机不打人是 10-19 的规则（直升机只打船和步行玩家，不追飞机）；被战役接管、又不能打的直升机原来飞到玩家头顶 40 格悬停，改为在 350 格外沿自身方位保持距离。运行待验。
- 2026-10-24 实机（用户截图：来袭标签重叠成一团、一直显示；编队要"刷出来过一会儿就成编队"）：H4 改走 ContestHud 的边缘标记（折角箭头、剪影、锁定角框、代号×数量、距离、中文机种），按机种合并为一组（战斗机/护航、直升机、轰炸机/编队、运输机），速度由相邻快照估算；新出现一组时显示 6 s，此后有来袭则每 2 分钟亮 5 s；删掉旧的逐架标签 `arrows`。编队：槽位计算抽成 `CampaignSteer.slot`，虚拟移动也按槽位飞（僚机跟长机侧后、按前后误差加减速），起飞后不久即成队形，不再各自直飞目标、到节点附近才聚拢。运行待验。
- 2026-10-24 实机（用户：占领后蓝圈还在；游戏崩溃导致 hitch 报告没保存）：占领切区成功时洞半径直接归 0（不画圈），切不了才留 CAPTURED_R 洞。崩溃：latest.log 在暂停存档处中断、无 Java 堆栈（JVM 层崩溃，需 hs_err_pid*.log / crash-reports 定位）；日志里另有客户端异常 `ClusterBurstParticle` 贴图集为空（缺 `particles/cluster_burst.json`）→ 补 json（原版 explosion_0..15）、Provider 失败返回 null。`/hitch`：开始即定文件名，后台线程每 30 s 经临时文件原子替换写当前报告，关闭钩子再写一次，stop 写最终版（原来只在 stop 时写，崩溃全丢）。聊天时长提示统一 `span()`（快速模式"延长 0 分钟"）。运行待验。
- 2026-10-24 崩溃 hs_err_pid32608（运行 1281 s）：`EXCEPTION_UNCAUGHT_CXX_EXCEPTION`，崩在 VS 线程池 `KrunchVoxelChunk16.createEmptyVoxelChunk16Native()`（VS 2.3.0-beta.10 原生物理分配体素块），本模组无帧。内存段：系统提交上限耗尽 `TotalPageFile 48015M (AvailPageFile 12M)`、物理 31968M 剩 3942M；进程提交 22524M（`-Xmx11059m`，GC 后堆仍用 ~9.0 GB/11 GB；元空间 448 MB），即堆外约 11 GB（Krunch、DH、驱动等）；另有 ~25 GB 提交属其他进程。判断：原生 new 失败抛 bad_alloc → 未捕获 → JVM 崩，属整机内存/页面文件耗尽，不是 Java 代码异常。根因占比未知（无 NMT，分不出 Krunch 体素块与 DH 等）；战役造/删船是否让 Krunch 体素块增长未证实，留待：用户加 `-XX:NativeMemoryTracking=summary` 并在长局中段 `jcmd <pid> VM.native_memory summary`，配合 hitch 报告的船数。缓解：调大 Windows 页面文件（系统管理或 ≥64 GB）、关闭其他占内存程序；不建议降 Xmx（GC 后活堆 ~9 GB）。hitch 报告已改为每 30 s 自动落盘，原生崩溃最多丢 30 s。
- 2026-10-24 用户："轰炸机编队投下的炸弹是假的，改成真投本模组小炸弹"。`CampaignRaids.overTarget` 原来在机下地面直接 `l.explode`。改为：每 8 tick 在目标 700 格内用 `BombBallistics.impact`（小航弹同一阻力类、机速 m/s÷20 封顶 + 下抛 0.32）预测落点，落点进目标 140 格才投一枚真 `LittlebombEntity`（实体机从船世界包围盒底下 1.5 格出、虚拟机从航迹下 4 格出）；据点编队的弹打 `MiluStrikeOps.NBT_NOGRIEF`，`WeaponDestruction` 不破块（保留"不破坏地形"）；投放点或落点区块不跑实体时退回原地面爆炸（否则弹悬空）。`formationHit`/弹数/投完离场不变。test_campaign_capture 82 项通过；严格 javac 仅缺 MC 类路径。编译待 Grok、运行待验。
- 2026-10-24 实机（用户：O-25 火箭"停在半空不动"、TPS 1，随后 hs_err 内存崩溃）：火箭 16:41:05 才首发，TPS 自 16:39 已塌；火箭停住是按设计等前方区块（低 TPS 下区块票跟不上），非火箭缺陷。TPS 根因线索：`AI with type … has no schematic loaded` → ControlCraft "Failed to repair AI ship 225 … Abort spawn" → "spawn … mass -1" → 2 s 后 `AI Air Force Inducer applying excessive force 7e7 N on mass 100 kg` 刷屏（16:38:13 同序列已有一次）；hitch 服务端 89% 在 TAOV `AiBoundFakePlayer.tick` 同步等区块生成（MixinServerChunkCacheFarMove 已记该假玩家每 tick 传送到船位再 move）。推断：战役直升机 `HELI_BLUEPRINT=default:rseji-AGM` 有池行（bundled.json）但 jar 蓝图内部键是 `default:rsAGM`，`find()` 找到行 → TAOV 无蓝图生成失败，把池里一格的 blank 空壳当飞机全推力推走。修：`DsBundledAiSchematics.inject` 对内部键≠文件名的文件另按文件名登记；战役生成前 `TaovAiBridge.schematicMissing` 查蓝图，缺则走回退机型（`spawnable`）；非 SUCCESS 但返回船号的删掉（`dropOrphan`）。jar_ai_blueprint check 认文件名别名。test_campaign_capture 85 / test_jar_ai_blueprint 56 通过；严格 javac 无本文件语法错。100 kg 空壳就是该失败生成的推断未经运行证实；BomberRaidOps/StrikeInterceptOps 同模式未改。编译待 Grok、运行待验。
- 2026-10-24 实机（用户截图：运输机和其他载具一直没来，只见过一次武装直升机，通讯一直"派遣空中单位"）：面板显示实体 5/6 全是远处巡逻机（HELI 1128 PATROL 目标非你，玩家在收缩后的中立区，巡逻机按规则不追），据点栏位机/运输机去向从截图看不出，根因未定。已改：① 派遣语音按单位只报一次（快照 inbound 行加 `u`=单位编号，HUD `dispatch` 记已报集合）；原按机种计数比较，护航任务 ENGAGE/PATROL 来回翻时离开又回到 inbound，每 45 s 重报。② `/campaign capture` 列出每个争夺据点的节点内玩家数、实体生成阻塞原因，以及每个栏位机/运输机/编队的 LIVE/VIRTUAL、任务、距据点、距玩家、diagnostic、生成失败次数，供下次定位。test_contest_hud / test_campaign_capture 通过。编译待 Grok、运行待验；下次实测请发 `/campaign capture` 截图 + latest.log。
- 2026-10-24 实机（用户截图：天上只有一架伊尔-28，却有 3 道投弹痕迹）：编队只有长机成真，僚机虚拟。原因：虚拟僚机的编队位（CampaignSteer.slot）覆盖了"在 800 格禁刷圈外等待"的目标，跟着真长机飞到据点上空，那里离玩家太近永远刷不出，虚拟照样投弹；且每个 spawn_gap 只刷一架，编队从不一起成真。改：等待禁刷圈时不走编队位（`holding`）；编队成员成真后同一 tick 继续刷同组成员（`formationMate`，仍受 3 次尝试与超限规则约束）；虚拟轰炸机不投真弹，保留原地面爆炸。test_campaign_capture 88 通过。编译待 Grok、运行待验。
- 2026-10-24 实机（用户：节点半天没有单位来；时间到 0 不进下一波）：调试面板实体列表 FIGHTER 2642 / HELI 2942 与 HUD 来袭标记 2.9/2.8 km 对上，即栏位机已成真却不靠近。直升机：`holdsPilot` 在直升机看见步行玩家（视线 5 km）就交给 TAOV 自己的攻击 AI，后者在 2-3 km 外徘徊不进不打；改为距人 ≤600（`HELI_ATTACK`）才交 TAOV，之外由战役飞进来（stand off 350）。结尾运输机超时（快速 4 分/正常 12 分未悬停）不再无限重派，按守住本波进入下一阶段。运输机为何不到仍待 `/campaign capture` 与日志。test_campaign_capture 90 通过。编译待 Grok、运行待验。
- 2026-10-24 实机 latest.log 17:06-17:20（用户：节点半天没有单位来）：ch53 17:07:03 在 (-13065,8108) 成真（距玩家约 2.9 km），17:11:57 超时被替换仍未到；第二架 17:12:29 同样约 2.9 km 成真后不动；hitch 显示 `CampaignBodies.holdsPilot > CampaignHeliSteer.fly` 在跑。此前（HeliSteer 之前）ch53 能飞到据点，判断回归在 HeliSteer 的"先原地转向"：转向一直对不准（TAOV 不执行悬停偏航或机头读反，日志无法区分），直升机原地转圈不前进。改：原地转向超过 3 s（`TURN_LIMIT`）仍未对准就改为低速前飞 4 s（TAOV 边飞边转），再试原地转；每架首次触发记 WARN `hover turn stalled (nose …, … to goal, dot …)` 以区分原因。另：第 3-5 波十几秒内连过是用户 `/campaign capture next` 跳波（日志 `已跳过第 2 波`），非缺陷。test_campaign_capture 91 通过。编译待 Grok、运行待验。
- 2026-10-24 用户（地图截图："没有节点的话怎么飞"）：运输机/栏位机/编队从 `CampaignFront.source` 选的起飞点 = 全图最近的完好节点（不限本区，见日志"从 3 区节点起飞"），本区节点全毁照样有人来。但全图都没有完好节点时 source 为 null：原来开场/中段运输机永远不发、结尾运输机每 tick 重试，时钟停在 00:00。改：无源时跳过开场/中段运输机，波次结束时按守住处理并广播"敌方已无可出动的节点"。test_campaign_capture 92 通过。编译待 Grok、运行待验。
- 2026-10-24 用户："改成随机方向驶来，不用等太久，也有随机性"；新截图又"半天不来"，面板显示"你在空中"（站在树冠上）。改：① 运输机、栏位机、轰炸机编队（及最后一波护航）改在据点外 2600 格（`ENTRY_R`，大于 materialize 1800，看得到飞进来）的随机方位出现（`CampaignFront.entry`），归属节点取最近完好节点、没有就用据点自己的节点（`owner`），home=出现点；广播改为"从据点 #n 东北方向飞来"等。原来从最近完好节点起飞，常在 5 km 外甚至跨区，几分钟才到。② `CampaignIntel.airborne`：步行玩家站在方块上或在水里一律不算空中；原高度判定用 MOTION_BLOCKING_NO_LEAVES，站树冠（>14 格）被当成在空中，直升机不打。test_campaign_capture 94 通过。编译待 Grok、运行待验。
- 2026-10-24 实机 e5ef25a1-latest.log（17:38-17:45，已含转向看门狗的部署）：`Campaign heli default:ch53 ship 230: hover turn stalled (nose 0.53,-0.85, -0.29,0.96 to goal, dot -0.97)`——原地转向 3 s 机头几乎没动（仍背对目标），TAOV 不对该船执行悬停偏航。结合蓝图：ch53 机身沿 X，ai_flight/ai_air/ai_weapon 朝东；rseji/noxes/il-28 机身沿 Z、这些块朝南；ch53 在所有转向改动之前就侧飞，说明 TAOV 按船局部 Z 轴飞，不看 ai_flight 朝向。改：`CampaignHeliSteer.nose` 回到局部 +Z（与 TAOV 一致，不再互相拉扯）。视觉上 ch53 仍侧飞，根治需把蓝图转 90° 使机身沿 Z（机头朝南）——脚本改 NBT 风险高（480 个 BE：copycat 嵌套状态、jet saveloads 方向枚举、旋翼 KineticPos、发射架格位），未做，建议游戏内重存蓝图。本局 TPS 正常（tick 均 32 ms），无 excessive force。运输机"约 8 分钟后抵达"（从 1 区节点）为随机方向进场改动前的旧部署。test_campaign_capture 94 通过。编译待 Grok、运行待验。
- 2026-10-24 用户："你不能直接改 CH-53 蓝图文件吗"。核对其余机型约定：noxes/il-28/rseji 机身沿 Z、机头 +Z，ai_flight/ai_air/ai_weapon 与推进 jet 朝南，ai_manager/ai_schematic 朝北；ch53 机身沿 X（座舱玻璃 x=8..9、尾桨 x=-20，机头 +X），ai_* 朝东，但两台推进 jet 朝北＝横向推，侧飞的直接原因之一。新增 `tools/ai/rotate_ai_blueprint.py` 把 ch53 顺时针转 90° 并设 jet 朝南、ai_manager/ai_schematic 朝北，与其余机型完全同构（无论 TAOV 按局部 Z 还是按 ai_flight 朝向飞都一致）。转换内容：方块相对坐标 (x,z)->(-z,x)，方块实体 x/z = 中心 + 新相对坐标，KineticPos 随位置，facing 顺转、axis x<->z；copycat 半层/台阶在 axis z 时正负（bottom/top）侧互换并同步多态材质键——依据机体左右镜像对：axis z 的镜像对正负互换、axis x 不变、叠层半层南北镜像不变。校验：584 方块/479 BE 一一对应、BE 坐标=中心+相对、KineticPos=自身、镜像半层 12/12 一致、24 个多态材质互换核对、四次旋转逐字节还原。jar_ai_blueprint check / test_jar_ai_blueprint / test_rotate_ai_blueprint 通过。运行待验；实例 ai_schematics 若有旧 default-ch53.nbt 会覆盖 jar 版本。
- 2026-10-24 用户："直接复制粘贴一个新蓝图名字叫 ch53-2 到 jar，这样我直接下 jar 就行"。原 `default-ch53.nbt` 还原为未转版本；转好的版本经 `jar_ai_blueprint.py add --name ch53-2 --type aircraft --strength 80 --weight 0` 入 jar（键 default:ch53-2，ai_schematic 方块内名也改 ch53-2），bundled.json 加行、index.txt 加行、DsBundledAiSchematics.FILES 加项、语言 `ship.default.ch53-2`。`CampaignSiege.TRANSPORT=default:ch53-2`，materialize 缺 ch53-2 时退回 `TRANSPORT_OLD=default:ch53`。jar_ai_blueprint check 18 份 PASS；test_rotate_ai_blueprint / test_campaign_capture 95 / test_jar_ai_blueprint 57 通过。编译待 Grok、运行待验。
- 2026-10-24 实机 0a75c543-latest.log + hitch-181129（用户：第二架运输机导弹命中不掉血；TPS、帧数低；武装直升机从不用机炮打地面玩家——"明确要求会攻击地面玩家"）。① 不掉血：第一架 ch53-2（ship 229）每发 broken 90-100、peak 1472，两发被 TAOV 判沉；第二架（ship 246，18:09 曾被记"TAOV pooled hull 246"，18:13 在同一回收船号成真）五发 power 16 都 `ships=[246]` 但 broken=0、peak≤76，且无 TAOV 掉血/击沉——推断质量通道 `AiCombatMass.onBurst` 因 `isTaovAi(246)` 为假被跳过（日志无法直接证实）。改：`CampaignCollision.blast` 对实体战役船若 TAOV 不认作 AI，按 `fractionForPower(power)×kind.hp`（边缘衰减到一半）由战役扣血，事件回执去重，每船首次记 WARN `is not a TAOV AI hull`。② 武装直升机：原设计把对步行玩家的攻击交给 TAOV 自身 AI（nativeTargets 给玩家），实测从不开火；`DsTaovGuns.fire` 只在固定机炮对准 8° 内才打。改：直升机对步行玩家由战役飞"机炮攻击航线"（`CampaignHeliSteer.strafe`：机头对人、离人 35 格高进入，500 格内每 2 tick 开火，120 格内越过、拉开到 450 格再回转），开火走 `DsMountedGuns.fire(...,minDot=0.94)`，TAOV 机炮在 20° 锥内即开火并把弹道转向带提前量的瞄点（`DsTaovGuns.fire(…,minDot)`，其它调用仍 0.99）；`attacking()` 只剩舰船焦点交 TAOV。另修 HeliSteer 原地转向计时被复用船号继承（`LAST_FLOWN`，日志 rseji 一成真即 stalled）。③ TPS：hitch 服务端 TAOV `AiBoundFakePlayer` 同步等区块生成 21%、TAOV 生成修船 `repairFullChunk` 6%、Create Big Cannons `onServerWorldTick` 26%（18:13:22-45 单 tick 1.1-1.4 s），本模组 5%；客户端以显卡等待为主，本模组主要在背包里画导弹模型。未改。test_campaign_capture 98 通过；test_acm_r2_* 需 Windows JDK 未跑。编译待 Grok、运行待验。
- 2026-10-24 用户："TPS 低的问题你也帮我优化一下"（依据 hitch-181129）。① CBC `onServerWorldTick` 26%（单 tick 1.1-1.4 s，调用链 9 层后 `beforeAwaitChunk` + 流体后处理＝主线程同步加载/生成区块）：本模组 `WeaponFlightChunkSupport.holdAt` 每换一格就 `RitchiesProjectileLib.queueForceLoad` 当前格和前瞻格，RPL 在 CBC 世界 tick 里同步拉块。改：不再排 RPL，前瞻格改挂自己的 TicketType 票（半径 1，40 tick 超时自动摘），区块走异步加载。② TAOV `AiBoundFakePlayer.tick` 21%：假玩家每 tick 传到船位按玩家 tick，周围块没加载时在主线程生成。改：`FarCoordEntityGuard.interceptTick` 对类名 AiBoundFakePlayer 的假玩家，周围 3×3 区块未全加载就跳过本 tick（传送的玩家票在后台加载），计数每分钟记一次 `[FarCoord] skipped N TAOV AI pilot ticks`。未处理：TAOV 生成修船 `repairFullChunk` 6%（新船船坞块，不可免）、本模组 5%（VS 致密地形 2.7%、虚拟机地形噪声）。风险：极快的武器进入未加载格时会等票加载（实体冻结片刻而非丢失）；被跳 tick 的 TAOV 假玩家在该期间不做它自身的 tick。test_campaign_capture 100 / test_log_spam_guards / test_munition_runtime 通过。编译待 Grok、运行待验，需新 hitch 对比。
- 2026-10-24 用户："客户端帧数低也帮我优化一下"（hitch-181129 客户端：显卡/驱动等待 56%＝GPU 受限，Distant Horizons 5%，本模组 6.7%）。本模组热点：① 物品/方块里画导弹和发射架完整网格（FleetItemRenderer 占本模组 40%，FleetLauncherRenderer 另有）；② 单兵防空锁定瞄具每 tick 逐像素改全屏贴图并整张重传（liveSight 11% + texSubImage2D）。改：瞄具改为一次性生成"去掉锁定标记的瞄具"与"白色锁定标记"两张贴图，脉冲用绘制颜色（前后 flush 防 ImmediatelyFast 批处理串色）；发射架 48 格外、飞行中导弹 64 格外改画图标级网格（去掉小于模型 1/64 的面，按渲染矩阵算距离，含船上）。未改：MissileFarTrail、ContestHud（各约本模组 7%）。主要帧时间在 GPU（光影、DH），需调画质设置。test_client_perf / test_new_fleet_weapons 111 通过。编译待 Grok、运行待验。
- 2026-10-24 用户"这个直升机还是不会打我人"（截图：海蟹直升机AGM，海盗）。查到：内置 `default-rseji-AGM.nbt`（及 rseji）两个 `taov_core:gun_ammo` 的 `saved_be_tags` 里 `Items:[]`，扫射走 `DsTaovGuns.fire` 从链接弹药箱 `poll()`，空箱 `slot<0` 直接 `return 0`，无日志——机炮从未有弹。修：`CampaignHeliSteer.strafe` 每 100 tick 调 `DsMountedGuns.stock(l,ship,16)` → `DsTaovGuns.stockMagazine` 补到一组（物品取注册表里 `GunAmmoInventory.isAmmo` 为真者，机枪弹优先，首次记 INFO "Campaign gunship gun round: …"）；只对战役扫射生效，不改蓝图。诊断：扫射状态变化记一行（closing in / breaking away / firing / in range, guns not firing（附炮数、弹数））、悬停不扫射时记原因（玩家离线/创造豁免/在载具上/在空中/任务/航迹过期），同状态 30 秒内不重复。未定论：若日志显示 firing 仍打不到人，下一步看射击锥 0.94 与 80 tick 射程（tossVelocity×80）。test_campaign_capture 102 通过；编译待 Grok、运行待验。
- 2026-10-24 用户"轰炸机编队有时候会被TAOV刷掉"。已知：`AIPool.discard` → `CampaignBodies.blocksPoolDiscard` 把单位退回虚拟、按 100<<n tick 退避；空中单位在 `SPAWN_MIN_AIR` 内不实体化，所以编队机在玩家附近被回池后就一直隐身（只剩地面爆炸）。旧日志里的成批回池都在读档时（~第 5400 行，"Can't keep up" 之后），飞行中被回池的那次不在已上传日志里，TAOV 原因未知（OUT_OF_RANGE 已由 AiFarKeep 挡，NO_MASS/TIME_OUT 未查）。修：编队/运输机（mustBeReal）被回池后 20 tick 原地重建、可在禁刷圈内（每单位最多 2 次，防循环）；诊断：新 mixin `MixinAIManagerDestroyNote`（sendDestructionMessage HEAD，只记录）+ 回池日志带蓝图、任务、TAOV 销毁类型、TAOV 调用帧。未定论，等带新日志的复现。test_campaign_capture 104 / test_campaign_threat_hud 通过；编译待 Grok、运行待验。
- 2026-10-25 hitch-20261025-023927（784 s；服务端均 42.4 ms/tick，>100 ms 302 次，最长 2641 ms；本模组占服务端采样 19 %）。根因：`Level.hasChunkAt` 只看区块票等级（FULL 票即真），租约/玩家票刚挂上、还在加载的区块也通过，随后 getBlockState/getHeight 在主线程 `beforeAwaitChunk` 同步等加载——`CampaignBases.place/openFacing/ground` 占本模组 29 %、`CampaignBodies.countHull` 22 %。修：新 `CampaignChunks.loaded`（`getChunkNow!=null`，从不加载），campaign 包内 21 处 hasChunkAt 全部替换（测试守护：包内不得再出现 `.hasChunkAt(`）。另：`VsDenseTerrainFast` 逐格 4096 次读占本模组 33 %（单 tick 2.2 s）→ 调色板只有一种状态（纯空气/纯水，列中多数）的区段整段填该类型（仍走 VS 查表），其余用 `PalettedContainer.getAll` 按存储序批读（index=y<<8|z<<4|x 映射回 VS 的 x 外 z 内）；原有前 64 区段逐格自检仍在，不符即关。客户端：`MissileChaseFeedCapture.clearTrack` 空闲时每 tick `forceFullRestore`（glBindFramebuffer，占本模组客户端 6 %）→ 只在跟踪结束那一次。客户端其余大头不在本模组：交换缓冲/驱动等待 46 %、Distant Horizons 9 %、Xaero 世界地图打开时 250–650 ms 卡顿（PixelBuffers 上传）。编译待 Grok、运行待验。
- 2026-10-25 用户"有没有技术突破类型的优化 / 按你的思路做"（单人：内置服务端与客户端同进程）。三项：A `CampaignBudget`——战役 tick 拆段计时（combat/threats/units/…/schedule/intel/pool），重操作（`CampaignBases.place`、`CampaignBodies.materialize`、池预热）先 `take()`：本 tick 已过 6 ms 就推到下一轮，但每 tick 至少放行一个（不饿死），编队僚机仍同 tick 进；单 tick 超 50 ms 记一行各段耗时（30 s 至多一次）。注意：内部大量 `clock%20/200` 对齐，所以没有把子系统错相位，只限重操作。B `CampaignPoolWarm`——无交战（无 battleStart、600 tick 内无单位受击）、服务端均 tick ≤35 ms、本 tick 空闲时每 200 tick 往 TAOV 池补一个空机体，保持 3 个（`TaovAiBridge.availableInDimension/joinBlank`）；预造本身仍是一次卡顿，只是挪到安静时，首次记 INFO。C `CampaignSight`——视觉发现先沿线每 8 格查已加载区块的 OCEAN_FLOOR 高度图（与 COLLIDER/Fluid.NONE 射线同口径，不算水），离两端 12 格内不判，连续两个采样在地表下 2 格以上即判遮挡、不打射线；否则照旧 VS 射线，结果按玩家×单位保留 20 tick。行为差异：山后单位判定与原来一致；房后/树后的可见性最多晚 1 秒更新。test_campaign_capture 109 等战役测试通过；编译待 Grok、运行待验（看日志 "Campaign tick N ms: …" 与 "TAOV pool warmed"）。
- 2026-10-25 hitch-20261025-032211 + latest（部署 444ace7e 前后的包）：① `VsDenseTerrainFast` 首个区段即 `IllegalStateException: section read 7 voxels` 自关——`PalettedContainer.getAll` 只回调每种状态一次而非每格（数量校验当场拦下，地形未错，VS 原版接管）。改：调色板单一状态整段填；否则反射（按类型找 `PalettedContainer$Data` 及其 BitStorage/Palette 字段，成员名是 SRG）逐格读打包 id，index=y<<8|z<<4|x 映射到 VS 的 x 外 z 内（4096 全量 Python 校验映射），每个 id 查一次；自检不符只关存储读（`rawOk=false`）退回已验证的逐格读，不再整体退给 VS。② `CampaignSight` 的 VS 射线穿过未加载区块时 `getChunkBlocking` 同步加载（最长 2345 ms tick）→ 先按 4 格步长确认整条线的区块都已加载，否则判不可见、不打射线。③ 直升机诊断每 tick 刷一行（原因含递增 tick 数）→ 状态比较去数字。④ 据点武装直升机 "track 564060 ticks old"：到场后 lastKnown 是据点中心、`trackSeen` 从未刷新，玩家在 900 格外就永远看不见、不扫射 → 数据链：玩家在据点内且本机无新航迹时把 lastKnown 指向玩家（仅 HELI，仍须 `enemySees` 才开火）。⑤ 回池日志：读档时整批回池来自 `AIPool.reset`（TAOV 读档重置），不是飞行中。⑥ 池预热 588/851 ms 一次（如预期，挪到安静时）；`schedule 1103 ms` 主因是 `TaovAISpawningUtils.spawnVehicleFromUnit` 本身（放蓝图），预热不覆盖。⑦ 虚拟机噪声高度兜底探测也服从 CampaignBudget。客户端：`/gpuprobe ab all 60` 卡 CPU（GPU 只忙 18%）；发射架模型 GPU 1.09 ms + CPU 1.6 ms/帧（下一候选）；图标缓存开反而 +0.7 ms GPU/+1.0 ms CPU → 去掉每图标 `g.flush()`（打断 ImmediatelyFast HUD 批处理）；`FeedCaptureGlState` 空闲每 tick 重绑主 FBO → 只查尺寸。非本模组：CBC 世界 tick 16%（RPL 强制加载+新区块流体后处理）、getBiome 等区块 17% → 建议 Chunky 预生成。测试：vs_dense_terrain 13 / campaign_capture 112 / client_perf 通过；编译待 Grok、运行待验。
- 2026-10-25 用户："AGM 武装直升机会打我了，但不用机炮；有备弹时会朝我通场飞越一次但不开炮"（未附日志）。扫射航线已在飞，`DsTaovGuns.fire` 静默 return 0 的原因不可见 → 每个不开火分支记 `DsMountedGuns.lastMiss`（非 TAOV 自身在开/无链接弹匣/弹匣空/超出射程 speed×80/偏离炮线 N°/被自身船体或友舰挡住及距炮口格数），扫射日志 "in range, guns not firing: …" 带上原因（按原因种类去重）。同时射击锥 0.94→0.87（20°→30°）：炮沿机鼻固定，悬停转向只对准到 ALIGN 25°，俯冲角 4–16°，20° 锥大概率全程不满足。未定论：若日志为"被自身船体挡住"再看炮口位置。test_acm_r2_mounted_guns 的 WorldShipRayHit 桩补 location()。test_campaign_capture 113 通过；编译待 Grok、运行待验。
