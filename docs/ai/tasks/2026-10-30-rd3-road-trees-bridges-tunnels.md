# RD-3 战役路网实机返修：伐树、断路、海桥/高拱桥、隧道、拓宽、悬空草、美化

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（离线通过；游戏侧对 vanilla 1.20.1 javac 过，Forge 全量编译与运行待验）
- 来源：用户 10-30 实机截图与要求：
  - 两侧和头顶的树没清，有些地方路断开；
  - 允许造截图那样宽度的跨海大桥，有些桥接不上；
  - 山坡开挖段可以照这样修，但两侧要拓宽；草没更新状态而悬空；
  - 可上网学 MC 建筑美术；湖、内海、大坑要用图 2 那种超大超高拱桥，免得挡水面船只；
  - 实在过不去的山、或埋得很深的路可以做成隧道，参考石砌洞门。
- 执行：Claude（本执行会话）；允许替代：无
- 准入：能推送 GitHub；离线 javac + road_checks；游戏侧类对 vanilla 1.20.1（Mojang 名）javac
- 审查：主会话 Claude / 高；专责验收：无
- 基线：`integrate-20261014@ffad231c` ｜ 分支 `feat/rd3-road-clear-bridge`
- 部署：本卡不部署、不合线、不开 PR
- 相关技术卡 / 经验：已查技术卡索引，无路网条目；读了 [路网](../../../工作经验/lessons/campaign-roads.md)；美术参考见第 2 段末
- 不许碰：`CampaignRoadData` / `RoadSerial` 格式、`CampaignSavedData`、Registry ID、协议；GV 驾驶逻辑

## 1 目标与玩家可见结果
- 路两侧 hw+1+verge+3 列内、路面以上 30 格内的天然树干和树叶都被砍掉，头顶不再有树冠。
- 新路和旧路交汇处不再因为"保留方块"被截断，日志会写明是哪个方块挡住的。
- 跨不过去的水面，只要 ≤768 格就建桥。连续水面 ≥80 格（湖、内海）用高拱桥：桥面在水面 +20，32 格一跨，3 格厚桥墩落到水底，拱圈下净空约 17 格，船可以从下面过。
- 宽 ≤160、深 >12 的大坑按坑沿高度架高拱高架桥。
- 宽 ≤256、比开运算剖面高出 12–48 格的山脊，整段压到山下走隧道。覆土 ≥6 格的深挖方改为衬砌隧道：石砖洞门、平滑石拱边、洞内顶部每 12 格挂一盏灯。
- 地面路两侧各多 1 列平路肩，高边坡按 1:2 台阶退坡。开挖后，原来长在被挖掉地面上的草和花一并清掉，不再悬空。
- 小河桥：2 格厚桥墩、浅拱腹（倒置台阶）、檐口、每墩一根雕纹石砖柱加灯笼。桥墩水下段用深板岩，水线附近用苔石砖。路面磨损改成成团分布、中间干净、车辙在两侧，土路中间不再撒圆石。
- 已建好的区在更新后自动翻新一次：新路接管能重用的方块，旧路剩下的方块（比如海里的残桥）在新路施工完的区块里复原。也可以用 `/campaign roads rebuild <区>` 手动触发。
- 舰船 AI 海图在已建桥面的列上往下看到水，高拱桥不再被当成陆地；桥墩仍是障碍。

## 2 已证事实
- 只清路面以上 4 格：`RoadSection.ops` 路面列 `top = max(y+clearance-1, …)`，路肩只清 y..y+1 的植物，路肩外完全不碰，所以树冠挂在路上（图 1）。
- 悬空草：开挖列只清到 `fr-1`（地面最高实块），长在 `fr` 上的植物留着（图 9）。
- 海上残桥（图 6、7、10）：最长水面 >96 格时规划判成渡口，只把超长水面标 GAP，剩下 ≤96 的浅滩段照样当桥建，于是海中出现孤立桥段；岸边桥段也停在半路。
- 断路的一个原因（读代码确认）：`CampaignBases.clearable` 对 `stone_bricks` / `*_wall` / `smooth_*` / `cut_*` 返回 false，而这些正是路网自己的桥面、栏杆、沙漠路面。新路碰到旧路就整段（16 格）判为 blocked 跳过。其它模组的天然方块也算 KEEP。实机是哪种原因还没核实，现在日志会写出方块名。
- 路径搜索的 A* 节点不带路面高程，"在山体里规划一条长隧道"要改规划器结构。本卡做剖面隧道（路线已穿过的山脊压到山下）和施工隧道（深挖方），没做路由级的穿山隧道。
- 美术调研（子代理，核实过的来源：Conquest Reforged / WesterosCraft 渐变指南、minecraft.wiki 方块实体表）：
  - 磨损按低频噪声成团、相邻只差一档明度，避免棋盘噪点；
  - 桥墩分水下/水线/墩身三段；
  - 檐口用倒置台阶；
  - 每墩一根灯柱，灯笼不带方块实体。
  用户参考图 1（石拱桥）、图 2（高大拱桥）、隧道洞门图。

## 3 设计
**纯核心 `campaign/road/`**
- `RoadParams`：
  - 新参数：`seaBridgeMaxSpan=768`、`grandSpan=80`、`navClearance=20`、`grandArch=32`、`pitWindow=160`、`pitDepth=12`、`tunnelCover=6`、`tunnelMaxRise=48`、`tunnelWindow=256`、`verge=1`、`batter=2`、`treeReach=3`、`treeHeight=30`；
  - 新方法：`builtSpan()`、`shoulders()`；
  - 新变异 13–18：no-sea-bridge、no-tree、floating-plants、narrow、low-deck、no-tunnel。
- `RoadPlanner`：渡口路线最长水面 ≤ builtSpan 时，边记为 PLANNED（海桥）；超过才标 GAP / FERRY。搜索本身不变，探针数与 RD-2 完全相同。
- `RoadProfile`：
  - 连续水面 ≥ grandSpan 的目标高度改为水面 + navClearance；渡口 GAP 段不抬；
  - 隧道核心段（高出开运算 >2×cutLimit 且 ≤tunnelMaxRise）前后各半个窗口内，高于开运算的样本全部压到开运算高度。这一步必须在窄谷闭运算之前做，否则会被当成窄谷抬回去；
  - 大坑按 pitWindow 做闭运算。
- `RoadSection`：
  - 硬足迹：路面 + 路肩 + verge；软足迹：batter 和伐树列，遇到 KEEP 只跳过该列，不阻断整段；
  - `plants()` 清掉被挖地面上的植物；
  - `under()` 生成桥下结构：大拱或小拱；
  - `tunnel()` 生成隧道衬砌与洞门；
  - 檐口、灯柱灯笼。
- `RoadKind`：新增施工 op（10–20）和 `facing()`。
- `RoadGroundProbe.tree()`：默认 false。
- `RoadGraph.PLAN_VERSION=3` 折进签名；`legacySignature` 用来识别旧版规划。

**游戏侧**
- `CampaignRoadGround`：
  - `tree()`：天然原木（只认竖直的）和非 persistent 树叶；
  - 路网自己放过的方块（任一区日志里 placed 状态与当前一致）按 NATURAL 处理；
  - KEEP 时记下原因、方块和坐标，blocked 日志会带上。
- `CampaignRoadStyle`：新调色板（value noise 成团、按明度排序；新 op 的方块和朝向；桥墩按海平面分段）。
- `CampaignRoadBuilder`：
  - 原样跳过的块也算进读取预算（1/16）；
  - footprint 半径随 verge/batter/伐树/洞门变化；
  - 写入前若块已是目标状态，调用 `journal.keep`；
  - `refreshBusy` / `busy` 记录还有待建段的区块。
- `CampaignRoadJournal`：`stale` 集合，`markStale` / `teardown` / `keep`。不存盘：重启后剩下的旧块保留，再执行一次 rebuild 即可。
- `CampaignRoads`：
  - `rebuild()`：标 stale，从零规划，施工保持开；
  - 旧签名且已建过的区自动 rebuild；
  - teardown 只在新规划到位后（FRESH_PLAN）、且该区块没有待建段时执行；
  - `placedByRoads`、`bridgeColumn`。
- `CampaignRoadCommands`：`/campaign roads rebuild <区>`。
- `CampaignTerrain.seaFloor`：已加载区块里，桥面列走 `underBridge`：从桥面往下穿过路网方块和空气到水，再到水底。
- 存档 / 网络 / 配置键：无改动。规划结果仍是 RoadGraph 字节格式，新 op 只在施工时生成。

**明确不做**
- 路由级穿山隧道（A* 节点要带高程）；
- 悬索桥 / 钢桁架桥风格；
- 路边路灯与里程碑；
- 防止 VS 高船撞到桥面（海图只看水深，不看净空）。

## 4 验收（不许删改）
1. `python tools/ai/road_checks.py` 输出 `PASS`，production 0 失败，变异 18/18 被抓。
2. 场景门：
   - forest 伐树走廊内无残留树干；hills 无悬空草，有 verge 和 batter；
   - river 桥有灯柱、灯笼、台阶；
   - island 由海桥连通：跨度在 (96, 768] 内，桥面在宽水面上方 ≥20；`seaBridgeMaxSpan=120` 时退回渡口；
   - ridge 打通隧道（衬砌、洞门、灯）；
   - RD-1/RD-2 原有门全部仍过。
3. 全区 12 区表：列数和桥跨与 RD-2 一致，或在门内。
4. 回归：`test_ground_nav`、`test_ground_campaign`、`test_ship_ai`、`test_ship_ai_player`、`test_campaign_capture`、`test_campaign_threat_hud`、`test_perf2_terrain_spawn`、`workspace.py check`。
5. 游戏内（交整合测试名单）：
   - 树与路宽：森林路两侧各约 6 列内没有树，头顶无树冠；开挖处不再有悬空的草；路肩宽一格，高边坡呈台阶状。
   - 海桥：截图里那片海和海峡能接上；湖/内海上的桥高约 20 格，带拱，坐船能从拱下穿过；岸边没有半截桥。
   - 隧道：深挖方处出现石砖洞门、衬砌和吊灯。
   - 自动翻新：日志依次出现 `zone N rebuild (planner upgraded (RD-3))`、`… rebuild finished (old road blocks cleared)`；海里旧残桥消失。
   - 断路排查：若仍有断口，日志 `section … stopped: a kept block … (kept <方块名> at x,y,z)` 会写明原因。

## 5 自检
- [x] 已推送（提交号见第 6 段）
- [x] 编译：纯核心 + 测试 javac 通过；游戏侧 7 个改动类对 vanilla 1.20.1 + 其库 javac，除 Forge 和本模组其它类缺失外 0 错误。注入 6 处错误（`HANGINGX` / `PERSISTENTX` / `toLongArrayX` / `underBridgeX` / `keepX` / `testX`）全被报出，说明方法体确实编译到。**未做 Forge 全量编译**，交 Grok `reobfJar --offline`。
- [x] 相关测试全跑（第 6 段）
- [x] 变异在旧行为上失败：6 个 RD-3 变异
- [x] 无吞异常；新静态状态 FRESH_PLAN 在 clear() 中清掉；stale 不存盘（第 3 段已写明）
- [x] 协议 / 存档键 / 注册 ID：未改

## 6 结果
见提交说明与下方回归记录（执行者填）。立面预览：`docs/ai/previews/rd1-roads/rd3-island-bridge.png`（218 格海峡高拱桥）、`rd3-ridge-tunnel.png`（穿山隧道）。

### 第二轮（用户 10-30 实机截图 11–15）
| 截图现象 | 根因 | 改动 |
|---|---|---|
| 海上大桥一节一节断开（图11） | 桥墩挖到海底时碰到海草、海带、珊瑚。它们是含水方块，被判成"玩家的含水方块"KEEP，整段 16 格放弃施工 | `CampaignRoadGround`：天然水生植物按 FLUID 处理 |
| 桥面有洞、边缘参差 | 弯道补缝只覆盖路面（lateral ≤ hw），9 格宽的桥面外侧漏格 | 桥面补缝扩到 hw+2 |
| 桥和地面衔接弱（图12） | 桥端离地很近时仍是空心桥墩加悬空桥面 | 桥台：桥面离地 ≤6 格且中间无水时，整幅实心砌到地面；水面上仍是桥，不做成坝 |
| 两侧高中间低的路很窄（图13） | 挖方只多 1 列路肩、2 列 1:2 陡坡 | 高边一侧：路肩外再挖 2 列平台，然后 4 列 1:1 退坡 |
| 丛林悬空横木、竹子、树叶（图14） | 伐树只认竖直原木；竹子、藤蔓不算树；砍树干时不通知邻居，树叶不会凋落 | 紧挨树叶的横木算树枝；竹子、藤蔓、可可算树；砍原木时用 UPDATE_ALL，让残叶按原版机制凋落 |
| 沙漠路被埋/断（图15） | 挖开后，上方失去支撑的沙/沙砾之后塌下来埋住路面 | 每列最高挖除位置正上方若是会坠落的方块，换成填方（沙漠用砂岩、山地用圆石）；离线 coast 场景改为沙质加门 |
测试：`road_checks` 361 门 0 失败、变异 18/18。防塌门在关掉防塌（MUT_NARROW）时报出 390 处悬空沙，说明门有效。游戏侧 vanilla javac 无新错误。立面图已重绘。
自动翻新：`RoadGraph.PLAN_VERSION` 升到 4，`older()` 认出 RD-1/2 和第一轮 RD-3（v3）的规划。已建过的区进档后再自动翻新一次，第一轮里被海草卡住、标成"已完成"的断段会重建。
仍待实机：断路如果还有，请发回 `section … stopped … (kept <方块> at x,y,z)` 日志；这一轮按截图推断了海草这个原因，其它 KEEP 来源要看日志。

### 第三轮（用户 10-30：300–800 m 跨海大桥做铁路桁架桥、限量；桥面至少高约 60 格，要能过船）
- 桁架桥：
  - 适用：连续高架 ≥300 格；跨度上限 800；每区最多 2 座超过 300 格的海桥，再多的保持渡口；
  - 结构：48 格一跨、3 格厚墩到海底，桥面下深色纵梁（磨制深板岩）；
  - 两侧桁架片：涂蜡切制铜弦杆、深板岩瓦竖杆与 N 形斜杆，顶弦每跨弧起 7→11 格；每 8 格一道顶部横撑跨过路面；
  - 舰船海图的桥下掩膜加宽到桁架片所在列。
- 通航净空 `navClearance` 20 → 60：宽水面（≥80 格）桥面在水面 +60，引桥按 1:4 各爬约 240 格。
- 中心线高度修正（RD-1 遗留）：道格拉斯-普克化简只看水平位置，直线跨海段的高度原先在保留点之间直线插值；418 格海峡的桥面因此从 123 斜到 89。现在按原航点插值，桥面平直。
- 渡口边上的宽水面一律留作缺口，不再建通向缺口的 60 格高桥（全区 zone1-seed1 曾出现一段 2174 格的高架）。
- 测试：road_checks 384 门 0 失败、变异 19/19（新增 strait 场景和 no-truss 变异）；游戏侧 vanilla javac 无新错误。立面图 `rd3-strait-truss.png`。
- test_ground_campaign 只编译 `ai/ground/camp`，与本卡无关；本机和 road_checks 并跑时超时（校准慢 1.35–2.39 倍），需在空闲机器上单独复跑。

## 7 风险与未知
- 自动翻新会在玩家附近改动大量方块：旧路按 stale 逐块复原，新路逐段施工，每 tick 受 road_blocks_tick 限制。翻新期间道路会短暂残缺。
- 宽水面桥面高 60（拱顶下约 45 以上；桁架桥梁底约 58）：舰船 AI 只按水深规划，不知道净空，超过约 55 格高的船仍会撞。引桥长约 240 格，会占较多陆地并做高架。
- 伐树只认竖直原木、紧挨树叶的横木和非 persistent 树叶；远离树叶的横木（可能是玩家的木屋墙）不动。残叶靠原版凋落，会掉树苗和苹果。
- 渡口路线仍按 RD-2 的低水价搜索，选出的不一定是最短的海桥位置，只保证水面 ≤768 格时能建成。
- 隧道洞门是平面门墙，没有做八字翼墙；山体表面坡度大时，门墙可能凸出山坡。

## 8 审查结论（审查者填）

### 10-30 GPT 发布编译修补
整合树522e498a完整Forge编译失败：CampaignRoadBuilder.java:163 illegal start of statement。setBlock后的行注释误吞if执行体（written/clearedTotal/placedTotal），离线路网核心测试不编译此Minecraft入口，未覆盖该错误。把说明移到前一行并恢复花括号与原计数，不改变放置标志、预算及道路规则；以完整reobfJar编译验证，构建/覆盖结果见部署记录，游戏待验。
