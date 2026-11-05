# CITY-4 城镇加密、港口与 Create/CBC 件

- 状态：待审（A 档经济复核 11-02：**有条件通过**，缓解见第 8 段）
- 来源：[PL-009](../plans/PL-009-campaign-cities-20261102.md) 第 6 段第 4 张；整合会话 CITY-1 方向意见："像一条街的镇子，离鹿特丹式原型差得远——街区围合、连排楼、港区"
- 执行：Claude Opus 5.5 / 高（本会话）；审查：Claude Opus 5.5 / 高（整合会话）
- 准入：推送 GitHub；离线 javac + 测试
- 基线：`integrate-20261014@97292e9a` ｜ 分支：`feat/city4-dense-harbour`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署
- 不许碰：存档、Registry、协议；游戏侧只改 `CampaignCityBuild.state` 的方块回退

## 1 目标
城更密：连排、围合街区；海边的城有港口（码头栈桥、起重机、海岸炮台、仓库）；用 Create/CBC 的方块，缺模组时用原版替身。

## 2 事实
- CITY-1 的地块逐个居中排、彼此留 1 格空：同街相邻地块宽度不同就互相压或留缝；斜街上按正方向摆的地块会切到街道，平原上 428 次尝试里 428 次失败于"不空"（诊断计数）。
- 支街彼此不连：街区不闭合。

## 3 设计（已做，纯核心 `campaign/city`）
- 连排：排屋/联排/商铺为"连排型"，同朝向相邻可共用侧墙（`fits` 只对连排同向放宽间距），山墙挑檐不伸到邻居头上（`CityPlan.lots`）；地块边对边排（按宽度算中心）。
- 斜街：地块切到街时后退至多 3 格，门前铺一段与人行道同高的小路接上（记作人行道格，连通检查照算）。
- 围合：同侧相邻两条支街的末端用一条横街连起来（同 grade、同街宽、同"只铺能接上的格"规则），横街两侧也排地块。
- 港口：城内有海（海底低于海平面 2 格以上，河不算）时，从主街向最近的海长一条港街（或直接用已经通到岸边的街），街端起栈桥（5 宽、伸出至多 22 格、每 4 格立桩到海底、两侧护栏、桥头灯）、桥头附近一台 Create 起重机（金属梁桅杆+臂、绳索滑轮、绳、磁铁）、桥根旁 7×7 海岸炮台平台（CBC 炮座 + 栓式炮尾 + 2 节药室 + 5 节炮管，朝海；弹药），港街两侧多为仓库。码头/桥面格记为街格类型 3（连通检查计入）。
- `CityBlocks`：用到的 Create/CBC 方块及其原版替身（梁→铁栏杆，滑轮→深色橡木板，绳→锁链，磁铁→铁活板门，炮座→平滑石，炮尾/药室→铁块，炮管→磨制玄武岩，炮弹/药筒→木桶）。游戏侧 `CampaignCityBuild.state`：先按原串解析，失败（缺模组或状态不认）用替身，再失败才石砖。
- 不做：海军基地完整场景（舰坞、船台）——如需另开卡。

## 4 验收
- `city_checks`：原 47 门照过；新门：平原"密：60 栋以上、四分之一连排"，海岸"有港：桥面在水上 40 格以上、有起重机、有炮管"，所有场景"每个 Create/CBC 方块都有原版替身"；"不往水里放东西"放宽为"港口构筑物以外"；"车行道上方 5 格无物"不查栈桥。变异 8/8（新增 sparse、no-harbour）。
- 回归：`test_campaign_city_build`（8 + 3/3）。
- 游戏内：海边的城出现栈桥、起重机、炮台；没装 Create/CBC 时是原版替身方块，日志无"unknown block"刷屏。

## 5 自检 / 6 结果
- [x] `city_checks` 生产 53/0、变异 8/8；`test_campaign_city_build` 8 + 3/3；离线 javac 改动文件只剩 Forge 缺包
- 数量：平原 19 条街 77 栋（原 41）、山丘 13 条 43 栋（原 25）、海岸 17 条 74 栋（原 33，带栈桥、起重机、炮台）、河谷 16 条 41 栋（原 17）；每城 10–15 万块
- 预览 `docs/ai/previews/city1/`（已重画）
- 运行待验

## 7 风险
- 方块量增加约 50%（每城 10–15 万），施工时间相应变长（每 tick 128 块，限玩家附近）。
- Create/CBC 方块的状态属性按常见写法给（炮件 facing），模组不认时自动用替身，外观会差一些。

## 8 A 档经济复核（Claude Fable 5.1，11-02，基线 `integrate-20261014@fb1c42f8`；只审不改游戏代码，工具只加 `tools/ai/`）
结论：**有条件通过**——必须做 8.4 的 M1；M2 建议同做。

### 8.1 放出的模组方块（`python tools/ai/city_mod_blocks.py 12`，规划器真实输出）
| 场景 | 房 | 方块 | 可挖回的模组方块 |
|---|---|---|---|
| 平原 | 77 | 155334 | 无 |
| 山丘 | 43 | 115736 | 无 |
| 河谷 | 41 | 100230 | 无 |
| 海岸 | 74 | 142678 | `create:metal_girder` 12、`rope_pulley` 1、`rope` 3、`pulley_magnet` 1；`createbigcannons:cannon_mount` 1、`steel_screw_breech` 1、`built_up_steel_cannon_chamber` 2、`built_up_steel_cannon_barrel` 5（共 26） |
- 每城一座炮台、一台起重机：`harbour()` 每城调一次，`battery()` 放一套即 return（`CityPlanner.java:89,588-590`）；海岸 12 个种子全有，上限同表；CITY-3 快照+路端路径同为 26。
- 每世界 ≤4 座：`CampaignRoadData.ZONES=4`，每区选址一次（`CampaignCities.java:54,109-113`）。UNDONE 是终态：`sited()` 把 state≥SITED 都算已选址（`CampaignCityData.java:78-80`），`tick` 只处理 SITED/BUILDING（`CampaignCityBuild.java:76-77`）→ 拆后不重选、不重建。最坏 4 座海岸城 = 104 件（32 CBC + 48 梁 + 4 滑轮 + 20 件无掉落）。
- 掉落（源码核对：Create `mc1.20.1/dev` AllBlocks.java；CBC `1.20/dev` CBCBlocks.java + forge `CBCBuilderTransformersImpl.java`）：`metal_girder`、`rope_pulley`、`cannon_mount` 有 `.item()` 无自定义 loot → 掉自身；`rope`、`pulley_magnet` 无物品 → 不掉；炮尾/药室/炮管 `steelScrapLoot(10)` = `createSingleItemTableWithSilkTouch(block, STEEL_SCRAP, 10)` → **精准采集掉方块本身，否则每块 10 钢碎屑**。即每座海岸城白送一套完整 built-up 钢炮（栓式炮尾+2 药室+5 炮管）+炮座，一把精准镐整套搬走；不拆也能就地用——炮座接 Create 动力即可组装、右键装填，这些格不在 `CampaignProtection.locked`（`CampaignProtection.java:14` 只认战役部件/托盘/编队船）。

### 8.2 刷物品路径（`tools/ai/test_campaign_city_rerun.py`：真 `CampaignCityWork.write`+真日志+真地面探针）
1. 建→挖→`/campaign cities undo`→重建：**不成立**。undo 后 UNDONE 终态（8.1）；undo 对已挖格：`cur.getBlock()!=mine.getBlock()` 跳过、删记录、不恢复原块（`CampaignRoadJournal.java:126-130`；替身测试 2 过）。
2. 同一会话施工中途挖：**不补放**，区块游标已过（`CampaignCityWork.java:76-87`；替身测试 1 过）。含模组方块的区块只有 7–243 个操作，128 块/tick 下 ≤2 tick 建完，实际没有"中途"窗口。
3. **重启重放：成立（高）**。区块游标 `list[0]` 不存档，未进 `doneChunks` 的区块整块重跑（`CampaignCityBuild.java:213-217`）；被挖后是空气，`classify`=AIR 不是 KEEP（`CampaignRoadGround.java:72`）→ `write` 重新放下（替身测试 3：重跑写 1 块，被挖格重新出现）。触发条件：区块在卸载时单独写盘，`doneChunks`（SavedData）和撤销日志（`CampaignCities.save`）只随世界存档写；其间进程被杀/崩溃 → 读档后两者不一致。正常 `/stop`、退出存档一致，不触发；单机/局域网主机可随意复现（挖→走远卸载→杀进程→重进，每轮 26 件），专用服需要恰好崩溃。日志与 `doneChunks` 同一存档单元，补不上这个窗口。
4. 读档/区块卸载、不挖：同状态 keep，不放两次（CITY-3 桩测试已证）。注意 Create 梁放下后连接属性会变，重跑时 `cur!=want` 原地重写一次（不掉落、不增发，仅多一条日志，低）。
5. 快照损坏回退（低）：`load` 把无快照的 BUILDING 退回 SITED（`CampaignCityData.java:73`），重新准备时 `doneChunks.clear()`（`CampaignCityBuild.java:149`）在已建成的城上重规划：带方块实体的炮件/滑轮列被 KEEP 划掉，`battery()` 会换到桥根另一侧再放一套炮（计数替身"划掉炮座列"一例：炮台消失，重规划即可能另放）。只在存档损坏时发生。

### 8.3 与回收/贸易/封存（BOUNDARIES）
- 贸易桥只认 `taov_core:*_trade_stock`（`CommodityIds.isTradeStock`，:67-73），航线合同按该 id；岛屿贸易中心钩子只改"卖出"货单（`IslandTradeCenterHook.patchOffers`）；回收站/船市作用于蓝图，过期回收固定 64 点（`ShipYardOps.java:1624`，与蓝图内容无关）。→ 这些方块进不了本模组的回收/贸易换资源，只能装船后玩家间转手（不增发）。
- 速率：不是速率而是一次性整套（最多 4 套 built-up 钢炮+炮座，约等于数小时钢材产出）。用户决定保留真方块，一次性可接受；但 8.2-3 让它可重复，必须堵。

### 8.4 必须的缓解
- **M1（必须）港口构筑物登记为战役保护格**：`CampaignCityWork.unpack` 时把 `plan.palette` 非 `minecraft:` 的 (x,y,z) 写入 `CampaignCityData` 每区新键 `fixtures`（long[]，旧档读空）并 setDirty；`CampaignProtection.locked` 增加 `CampaignCityBuild.fixture(l,pos)`（每区 `LongOpenHashSet`，state 为 BUILDING/BUILT 且非 UNDO 时生效，undo/UNDONE 清空）；`explosion()` 的 `removeIf` 同样剔除 fixture。效果：挖不掉、右键不了（不能装填/组装成可用炮）、活塞推不动、炸不掉；重启重跑时方块仍在 → `cur==want` keep，8.2-3 无物可刷。无模组时替身同样锁，无害。不动 Registry/旧键。
- **M2（建议）`CampaignCityWork.write` 写一次规则**：`journal.placed.containsKey(pos)` 的位置不再写（重跑只补从未写过的格）。验收：`VILLAGE_TEST_CLASSPATH=<fastutil jar> python tools/ai/test_campaign_city_rerun.py` 由"HOLE"失败转为 PASS。只堵正常存档路径，杀进程窗口靠 M1。
- M3（替代，不做 M1 时）：炮件 8 格+炮座改原版替身（`CityBlocks.fallback`），梁/滑轮保留——与用户"保留真方块"相悖，仅备选。
- 不接受只靠"每世界一次"论证（8.2-3 可重复）。

### 8.5 复核工具与结果（本分支 `review/city4-economy`）
- `tools/ai/city_mod_blocks.py` + `city-tests/CityModBlocks.java`：计数、海岸多种子上限、CITY-3 快照路径、划掉炮座列后的再规划。
- `tools/ai/test_campaign_city_rerun.py`：3 项，`VILLAGE_TEST_CLASSPATH=/opt/gradle-8.14.3/lib/fastutil-8.5.2-min.jar` 下前 2 过、第 3 失败（即 8.2-3 证据；M2 做后应过）。
- `city_checks` 生产 53/0、变异 8/8 照过；`workspace check` 过。
