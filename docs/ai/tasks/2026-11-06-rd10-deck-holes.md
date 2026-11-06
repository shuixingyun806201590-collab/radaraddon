# RD-10 桥面转弯外侧不铺：海峡桁架桥接东引桥的 45° 弯道

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审——离线已验（道路检查 + 地面台架）；游戏内未验
- 来源：GV-20 台架查出（[GV-20 卡](2026-11-05-gv20-road-city-driving.md) 第 5 段 ⑤，生成器缺陷按该卡"不许碰"另开本卡）；用户 11-06 "做"（接着做桁架接缝 / 接敌战术）
- 执行：Claude Opus 5.5 / 高（GV-20 会话）；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai/road_checks.py` 与 `tools/ai` 地面台架（javac）
- 审查：Claude Opus 5.5 / 高，另一会话（不是执行会话）；卡由 Fable 5.1 审
- 基线：`feat/gv8-turret-assemble@bd6426718` ｜分支：只推 `feat/gv8-turret-assemble`
- 部署：本卡不部署
- 相关技术卡：已查，无；经验 [campaign-roads-rd3](../../../工作经验/lessons/campaign-roads-rd3.md)、[ground-world-roads](../../../工作经验/lessons/ground-world-roads.md)、本卡 [road-deck-bend](../../../工作经验/lessons/road-deck-bend.md)
- 不许碰：路网 `PLAN_VERSION`；`CampaignRoadData` / `CampaignCityData` / `seams.bin` 格式；Registry ID；已冻结路段的规则（RD-4）；路面 / 路肩 / 路堑 / 隧道的横断面

## 1 目标与玩家可见结果
桥在弯道上桥面连续：海峡钢桁架桥接东引桥那个 45° 弯道（strait 场景 1 号线样本 575–580）外侧不再留两格空洞，T-72 和轮式步战车都能开过桁架桥到东岸。

## 2 已证事实（文件:行号）
- `RoadSection.columns` 逐样本横断面取列，再"弯道补缝"一遍：路面列（桥上到 hw + 2）的四邻至少按 lateral + 1 补上（`RoadSection.java:300`，RD-3 截图 10-30 的桥面外侧洞就是这一遍修的）。
- 海峡桁架桥东端 45° 弯道，5 个样本转完；外侧 (726,516)、(724,525) 两列离任何样本横断面的桥面列都有两格，补缝一遍只补出一格，两列从未进任何路段的列表（探针：逐段 `cachedColumns` 无此列，95–116 高度无 op）。四邻都是桥面——是封闭洞，不是边。
- 剩下的宽度两车都不够：GV-20 台架 `w_truss` 只开到桥东端前，`car_w_truss` 半截、`wenc_truss_ifv` 0-0-4 不开火。
- 同法量全部场景：封闭洞（四邻全是桥面）生产只有这 2 个（strait）；三邻是桥面的"外排缺口"（桁架侧墙 / 栏杆那一排在斜线上台阶处缺一格，车开不到）strait 17、island 2，是另一回事，本卡不修、只报数。

## 3 设计（定死）
- `RoadSection.columns` 的弯道补缝：桥面（`RoadKind.elevated`）再补第二遍，第二遍只从桥面列出发（地面路不变，路肩 / 边坡已有自己的两遍）。第一遍补出的列在第二遍再向外补一格。
- 突变 `RoadParams.MUT_DECK_ONE_PASS = 43`：只补一遍（旧行为）；`columnSig` 加位（列缓存按参数分）。
- `RoadChecks`：建造回放时记桥面列；统计"封闭洞"（没有任何路铺、四邻都是桥面的列）并设门 `RD-10 no hole in a bridge deck`；三邻的外排缺口只打印（`deck <scene> columns … holes … outer-row notches …`）。突变表加 `deck-one-pass`。
- 地面台架：世界重导出（源码哈希变了自动重导），`w_truss` 场景终点延到桥东端过弯之后；步战车桁架过了就移出"未过清单"。
- 明确不做：已建好的桥不回头补（施工幂等，玩家重建路段或弹坑修复时按新列表铺）；外排缺口；改样本步长或横断面几何。

## 4 验收（不许删改；要改先在卡上申请）
1. 生产：`python tools/ai/road_checks.py --no-preview` 全过，含每个场景 `RD-10 no hole in a bridge deck`；回归：`--mutation 43`（旧行为）在 strait 报 2 个洞（726,516 起）。
2. 其他道路门不退：生产其余检查全过；全部突变体仍各被抓到。
3. 地面台架：`test_ground_nav`、`test_ground_chain`、`test_ground_tac` 全过；`w_truss` 延到东端过弯后 T-72 到达；步战车桁架行军 / 遭遇结果写进第 6 段（过不过照实写）。
4. `test_campaign_road_runtime.py` 过。
5. 游戏内检查项（交整合卡清单）：新世界里海峡桁架桥东端弯道桥面无洞；旧世界已建的桥不变。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`dc285316d`（feat/gv8-turret-assemble）
- [x] 编译通过（纯 Java 道路核心 javac：`road_checks.py` 编译 campaign/road + road-tests；`RoadChecks` 跑完）
- [x] 相关测试全跑，各自通过数；失败照实写（第 6 段）
- [x] 回归测试在旧代码上失败（`--mutation 43`：`FAIL strait: RD-10 no hole in a bridge deck (2, first at 726,516)`，checks=636 failed=1）
- [x] 无吞异常；无新增静态状态
- [x] 协议 / 存档键 / 注册 ID：未改（`PLAN_VERSION`、存档格式、`seams.bin` 未动；`columnSig` 只加突变位，生产参数的签名不变）
- [ ] 与整合线冲突文件：未查（本卡只推 feat/gv8，不合线）
- [x] 没有违反相关技术卡的不变量（无专卡）

## 6 结果（执行者填）
- 做了：`RoadSection.columns` 桥面弯道补缝第二遍；`RoadParams.MUT_DECK_ONE_PASS = 43` + `columnSig` 位；`RoadChecks` 桥面封闭洞门 + 外排缺口打印 + 突变表 `deck-one-pass`。
- 离线已验（11-06）：`road_checks.py --no-preview` 生产 733/733、突变 42/42 被抓；各场景 `deck … holes 0`，外排缺口 strait 17、island 2（只报）。旧行为（`--mutation 43`）strait 封闭洞 2 个（726,516 / 724,525）、外排缺口 45。
- 地面台架：世界重导出（`/tmp/radar-gw-36ebc1d53a4dc12d`，与旧导出比只改 strait 桥面 83 格，726,516 / 724,525 由落空 1.0 变桥面 31.5 / 31.0）。`w_truss` 延到东引桥样本 620：T-72 到达 181.8 s（还要 GV-20 C 四轮的陡坡弯道限速，见 GV-20 卡）。步战车桁架仍不过（起点西引桥坡起段桥面边被导航当悬崖整格堵、东引桥坡上 S 弯，见 GV-20 卡），仍在 `W_CAR_OPEN` / `W_ENC_OPEN`。
- 套件：`test_ground_chain` 358/358、`test_ground_tac` 978/978、`test_ground_nav` 113/113、`test_ground_campaign` 126/126、`test_ground_ai` 288/288。
- `test_campaign_road_runtime.py`：本卡前就编译不过（N-1 / CITY-15 给 `CampaignRoadGround` 加了 `BlockState.getDestroySpeed`，测试桩没补；CITY-15 把别的 mod 的方块改成当地面清，断言没改）。补桩方法、断言按 CITY-15 语义改（加一条"打不坏的方块仍保留"），现 22 项 + 3/3 变异体过。
- 没做：已建世界的桥不回头补；外排缺口不修。游戏内未验；未部署（本卡不部署）。

## 7 风险与未知
- 第二遍让弯道桥面外侧多铺一圈列（直桥不变）：桥墩、栏杆、桁架构件按 lateral 出，外排位置跟着外移的地方由 RD-3 的桥面 / 栏杆门看着（全过）；外排缺口从 45 降到 17（strait）。
- 已建世界不修：同一座桥新旧段混铺时，旧段的洞还在。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
