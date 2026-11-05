# GV-20 地面载具驾驶特化：按 mod 道路 / 城镇 / 首都生成训练驾驶寻路

> 给执行者：这张卡就是你的提示词。第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：进行中——台架（A）、基线（B）、导航 / 地类修复（C 一轮）已推送；步战车城镇 / 桁架、城镇战术、GV-12 合成城门待做；游戏内未验
- 来源：用户 11-05："ai地面载具的驾驶特化项目 是关于我们mod里面的那个道路生成来根据训练 所以你要先看完这个 然后强化他们的驾驶寻路 分别是野外道路遭遇 一个是城镇遭遇 一个是首都遭遇"
- 执行：Claude（GV-15 会话，11-05）；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai` 离线台架（javac）
- 审查：主会话 Claude / 高
- 基线：`feat/gv8-turret-assemble@b3eec051`（已同步 integrate-20261014：含 CITY-1…26、RD-7/8）｜分支：只推 `feat/gv8-turret-assemble`
- 部署：本卡不部署
- 相关技术卡：已查，无专卡；经验 [campaign-roads](../../../工作经验/lessons/campaign-roads.md)、[campaign-roads-rd3](../../../工作经验/lessons/campaign-roads-rd3.md)、[ground-nav](../../../工作经验/lessons/ground-nav.md)、[ground-urban](../../../工作经验/lessons/ground-urban.md)、[ground-overhead](../../../工作经验/lessons/ground-overhead.md)、[ground-crush-nav](../../../工作经验/lessons/ground-crush-nav.md)；前序 [GV-18](2026-11-04-gv18-aggression.md)
- 不许碰：道路生成（`campaign/road/*`）与城镇生成（`campaign/city/*`）的产出（本卡只读它们、按它们训练 AI；要改生成另开 RD / CITY 卡）；炮控、步战车武器站

## 1 目标与玩家可见结果
T-72 与轮式步战车在 mod 自己生成的地形上开得顺：沿野外道路行军过桥、隧道、路堑、路堤不卡、不掉下路堤；进城镇沿 11 格街道开到交战位置、过路口不撞街角陈设、不开进码头水里；在首都的环形广场、放射大道里能绕行与交战。三类遭遇（野外道路 / 城镇 / 首都）各用真实生成器造的场景训练并设门。

## 2 已证事实（阅读代码，11-05；括号内为待台架证实的推测）
- 野外道路（`RoadSection` / `RoadParams` 默认）：硬宽 9 列（路面 5 + 路肩各 2，同高）；坡度 ≤ 0.25、1 格台阶在路面 / 桥面低侧放下半砖，路肩是整格台阶；路堑台面 lat 5–6；**路堤只在 lat ≤ 4 下填方，lat 4/5 处最高 5 格竖直落差**；桥面 lat 0..4（净宽 9），lat 5 为 1.5 高墙；桁架桥每 8 格一道满宽整格横梁；隧道净宽 9、净高 7/6/5；路灯 / 路牌 / 检查站沙袋在 lat ≥ 5（检查站把路收成 9 格门）。
- 地面 AI 读路：施工器 `mark` 的"已建"掩膜半径 2.5（只覆盖路面），桥掩膜 4.5；`RoadDeck` 只存路面高。（隧道里 lat 3–4 不在掩膜内、读成山顶 → 可走带约 3 格 < T-72 的 3.75 m 净距 → 可能无路；桁架横梁读成墙；路堤对 12×7 m 的轮式车不可通行；行军图含渡口边与未建的节点中心。）
- 城镇 / 首都（`CityPlanner` VERSION 32，`CityParams`）：所有街道墙到墙 11 格（车道 9 + 人行道各 1，同高，无路缘台阶），楼面在中线 ±6；坡度 ≤ 1:4、半砖 0.5 格台阶；路口拐角第一排约 8/9 有陈设（长椅 / 桩 / 邮筒 / 电话亭 / 广告柱 / 自行车架 / 花箱 / 树）；路灯每 12 格立在人行道外沿；主街电车轨 ±2、接触网 +7、杆在人行道；码头边无护栏；首都：圆广场半径 28–32、9 格环路绕半径 22 的岛（8 根灯柱），每 45° 一条大道，环线 68/108/148/188/228，第三环起加辐射街；地标凯旋门主洞 11 宽、侧洞 5 宽，勃兰登堡门侧洞 4 宽；高炮坑紧贴人行道（沙袋 1.5–2.5 高，开口 3–4）。城市在路网里只是中心一个顶点，主街从最近的路端起。
- 离线可跑：道路 `RoadChecks.plan` + `RoadCenterline.build` + `RoadSection.ops`（`road-tests/RoadScene` 14 种合成地形）；城镇 `CityPlanner.plan(CityTerrain, CityParams, cx, cz, entry, seed)`（`city-tests` 真实地形样本 mc-river-hills 等、合成 capital 场景）。两者都没有现成的"地面 AI 地形栅格"导出。
- 游戏地类判定在 `GroundTerrainLevel.classify`（MC 依赖，离线不编译）：高度图顶 → 电车线下地面（`GroundColumnFloor.surface`）→ 已建路掩膜 ROAD / 隧道路面 → 水 / 原木 / 可碾栅栏 / 车高内的悬挂物 / 墙栏标签 → 方块名 ROAD / SOFT / OPEN。

## 3 做法（分阶段，逐段推送）
- A 台架地形：`tools/ai/ground_world/`：离线体素叠加（基底地形 + 生成器方块）→ 按 `GroundTerrainLevel.classify` 同一规则的离线分类器（方块名规则，逐条对照）→ `SynthTerrain` 栅格 + 路点 / 城市入口元数据。道路：路网 + 施工 op（op → `CampaignRoadStyle` 同类方块）；城镇 / 首都：规划方块与整平地面。
- B 场景与基线：野外道路行军（过桥 / 隧道 / 路堤 / 路堑，T-72 与轮式车）与道路遭遇；城镇入口 → 街道交战；首都广场 / 大道交战（AI 对 AI 与脚本靶车）。指标：到达、卡住、离路、掉落、到达时间、胜负、空档。
- C 修复与训练：按台架查出的根因改导航 / 地类 / 战术（候选：路掩膜覆盖路肩、桁架横梁、路堤边、渡口边与节点路点、街角陈设与净距、码头水边），参数用台架训练选；门 + 变异体；经验与卡。

## 4 验收（审查者逐条核对，不许删改）
- [x] 台架能用真实道路生成器与城镇生成器造出野外道路、城镇、首都场景，地类与游戏 `GroundTerrainLevel.classify` 同一规则（逐条对照检查在测试里）
- [ ] 三类遭遇各有 T-72 与轮式步战车的行军到达 / 交战门；修复后第 5 段表中到达率不降、卡住与到达时间不比基线差，查出问题的场景改善
- [ ] `test_ground_tac`、`test_ground_nav`、`test_ground_chain`、`test_ground_campaign` 全过（含新门与变异体）
- [ ] 实机：T-72 与轮式步战车沿野外道路过桥、隧道不卡；在城镇和首都街道里开到交战位置并开火

## 5 结果
- 台架（A）：`tools/ai/ground_world`（`WorldBlocks / WorldVoxels / WorldClassify / RoadWorld / CityWorld / WorldExport`），`tools/ai/ground_worlds.py` 按源码哈希缓存导出；`RoadChecks.plan` + `RoadSection.ops` 按施工器顺序回放（后写覆盖、伐木不清已铺块、受阻节不铺、RD-9 接缝、`mark` 掩膜），`CampaignRoadStyle` DIRT 调色板；`CityPlanner.plan`（同 `CityChecks.run` 的半径 / 省 / 种子）。`WorldClassify` 与游戏读法同序（`[rule …]` / `[kind …]` 标签，`test_ground_nav` 比对 + `ClassifyCheck` 20 例 + 5 个变异体）。世界：river（桥）、ridge（隧道）、strait（钢桁架海桥）、hills（路堤 / 路堑）、mc-river-hills 城、capital。
- 查出（导出报告 DECK/CLASS + 探针）：① 隧道 9 宽洞只读出 5 列（掩膜半径 2.5），路肩读成山顶 369/668；地图把墙脚那格也当悬崖 → T-72 只剩断续一格带。② 桁架桥满宽横梁（桥面 +12）每 8 格读成墙 263/2150；台阶半砖上 boreOpen 失败。③ 城镇立面 20 格高的栅栏 + 锁链把人行道读成 SOLID（悬挂层只认细块、只扫 16 格）。④ 步战车（12×7 m）照 T-72 余量 0.75，9 宽桥面中心只剩一格；路线按 T-72 净距规划，自家跟线判"堵了"无限重规划。⑤ **生成器缺陷（另开 RD 卡）**：strait 钢桁架桥接东引桥的弯道（样本 575 附近，如 726,516）外侧桥面不铺（该列 95–116 无 op），剩下宽度两车都不够。
- 修复（C）：游戏 `GroundTerrainLevel` 路面规则在硬宽内（`CampaignRoadQuery.hardRadius()` 4.5）、桥面也用、`boreFloor` 容一步台阶；`GroundColumnRead.layerKind` 悬挂的栅栏 / 墙 / 栅栏门算细，`GroundColumnFloor.SCAN` 32；`GroundNavMap` 悬崖只堵落差上沿；汽车 `GroundNavRules.carMargin` 0.1（扫 0 / 0.1 / 0.15 / 0.2 / 0.3 / 0.5）、`GroundNavSearch(map, hull)` 精搜与平滑按自家净距、`routeNeed8` 少半格、`GroundLocal.centreClear8` 插值。台架：世界行军只用计数预算（1 ms 墙钟在负载下不可复现）、`solidHits`（能碾的长椅不算）。
- 行军（`test_ground_chain` 同场景；基线 = 阶段 B 导航 + 旧读法；状态 用时 / 路程 / 撞墙）：

| 场景 | T-72 基线 | T-72 修后 | 步战车 基线 | 步战车 修后 |
|---|---|---|---|---|
| 过河桥 | 到达 44 s / 161 m / 0 | 到达 42 s / 161 m / 0 | 超时 180 s / 67 m | 到达 42 s / 161 m / 0 |
| 山脊隧道 | 半截 81 m | 到达 59 s / 275 m / 0 | 超时 95 m | 放弃 227 m |
| 钢桁架桥（到桥东端） | 半截 124 m | 到达 170 s / 557 m / 0 | 半截 124 m / 撞 22 | 放弃 34 m |
| 路堤 | 到达 30 s / 110 m / 0 | 到达 31 s / 110 m / 0 | 到达 30 s / 113 m | 到达 31 s / 110 m / 0 |
| 长路堑 | 放弃 303 m | 到达 70 s / 291 m / 0 | 放弃 0 m | 到达 63 s / 282 m / 0 |
| 城镇主街进城 | 放弃 235 m / 撞 103 | 到达 53 s / 182 m / 0 | 超时 13 m | 放弃 41 m |
| 首都进城到圆广场 | 到达 49 s / 220 m | 到达 46 s / 220 m / 0 | 放弃 0 m | 到达 45 s / 219 m / 0 |
| 首都绕广场 | 到达 63 s / 299 m | 到达 61 s / 296 m / 0 | 放弃 0 m | 到达 57 s / 294 m / 0 |

  T-72 到达 4/8 → 8/8（路堤慢 1 s，余者不慢），步战车 1/8 → 5/8。
- 遭遇（`test_ground_tac` wenc_*，GV-13 正常敌坦克，种子 1–4；胜-负-平 / 开火场数）：桥 T-72 4-0-0 → 4-0-0，步战车 4-0-0 → 2-2-0；隧道 T-72 0-0-4（0 开火）→ 4-0-0，步战车 0-0-4 → 4-0-0；桁架 T-72 0-0-4 → 4-0-0，步战车 0-0-4 → 0-0-4；城镇 T-72 0-0-4（进不去）→ 0-4-0（进城开火但都输），步战车 0-0-4（0 开火）→ 1-0-3（4 场开火）；首都 T-72 4-0-0 → 2-2-0，步战车 0-0-4（0 开火）→ 4-0-0。到达 / 开火 / 半截路全不差；能开到敌人跟前后，城镇、首都、步战车过桥的输赢变差——沿敌炮看着的大街直冲（城镇 4 发挨在 13 s 内、只回 1 发），属接敌战术，另开卡。
- 验证：`test_ground_nav`、`test_ground_chain`（含世界门、悬崖 / 汽车净距 / 汽车寻路变异体）、`test_ground_campaign` 见提交说明；`test_ground_tac`：GV-12 合成城（12 m 街）在悬崖单边规则下等效宽 2 格，原 5 项变动——4 项改到仍能显出该行为的场景（`tac_hard_urban10_s*` 10 m 街、`tac_urban_narrow/foot`、`tac_hard_urban_s3` 装填掩蔽、`tac_urban_crush` 碾压格数门），**`mir_urban_s3` 最长不开炮 57 s > 25 s 仍不过**（两车挨打换位后丢失、SEARCH / 射击点每 4–8 s 来回，GV-18 城镇换位来回找点；`lostAfter` 100 / 160 无效）。退回双边悬崖则隧道、路堑、城镇（T-72）与步战车首都 / 绕广场 / 路堑 / 隧道全部失败——不退。
- 未做 / 待做：步战车城镇主街（爬 1:4 半砖坡中途停车再起不来、偏离路线擦人行道陈设）、隧道（口部侧面擦墙）、桁架；城镇接敌战术；`mir_urban_s3`；游戏内实测（第 4 段第 4 条）。游戏代码改动只编译了纯 Java 部分（`GroundTerrainLevel / GroundColumnRead / CampaignRoadQuery` 未在本环境编译），未部署。
