# DH-B2-P0 粗糙地形送达修复 + 诊断日志

- 状态：待审（Fable 只看线程优先级与“歇”规则）
- 来源：策划卡 [PL-025](2026-11-23-pl025-speed-dh-four-issues.md) 第 5 段 P0（用户 11-23 拍板）
- 执行：Claude Opus 5.5（实现会话）｜审查：Fable（AIRC 会话 session_01AcTM7RwTmU4xiUJQxVQZV1）
- 基线：`integrate-20261014@950c02a1`｜分支：`feat/dh-b2-p0`｜不部署
- 相关技术卡：[TK-023](../../../工作经验/tech/TK-023-distant-horizons.md)（已读，不变量 4/6/8 相关）
- 不改包、不碰主通道、VS 只经 `VsPhysics`

## 1 改了什么
- 客户端 `DhGroundClient`：删掉“DH 近来多答‘有’就先等 DH 再要片”（H2a）；新片一律同时问 DH、同时向服务端要，DH 的“有”只用来撤。
- “歇”：新纯类 `dhground/DhGroundQuiet`。旧：连问 240 片没答就歇 60 s。新：有问在外、**10 s 内一个回答都没有**才歇，只歇 **10 s**；任何回答清零计时。连续 240 片“答了但没地面”（末地）同样歇 10 s。
- 日志：客户端每 10 s 一行 `[DhGround] … b/s; a second over 10 s: asked/answered/drawn/taken away/DH had terrain …; now drawn, owed; silent N times …`，只在高速或有活动时写；配置 `client.logSummary`（默认 true）。
- 服务端 `DhGroundServer`：算片线程 `NORM_PRIORITY`（原 `NORM-1`，H2b）；每人额度起始存量 = 一条航道片数（`DhGroundConfig.laneTiles()` = (ahead+2)×(2·half+1)，默认 208），用完后照旧最多攒 2 s；每人在算上限 160→240；`/radar_dhground` 加“最近 10 s 每秒算 / 发 / 拒”（新纯类 `DhGroundRate`）和“出范围里坐船的”计数。
- 座位路径（H2c）：读码确认 `VsPhysics.entityShip` 先按座椅方块找船、再 VS 挂载、再甲板，`worldPos` 是船的世界坐标；坐在船坞坐标里的飞行员按船的位置算范围，**不需要**补门面。若用户日志里 `out of range … of them riding` 非零，再查。

## 2 验收（照 PL-025 P0）
- 离线：`python3 tools/ai/test_dh_ground.py` → 38 过 0 失败（原 26；新增 LANEBUDGET / QUIET / RATE 三组 + 9 个变异，含“240 片就歇”“歇 60 s”两个旧规则变异，均被发现）。
- 编译：容器官方名 MC+Forge 类路径（`/root/mcdev/compile.sh`，TK-017 法）编 `dhground/` 全部 19 个文件 + `SafeClientDispatch` + 替身：javac 0 错。
- 容器专用服 + 镜头 250 m/s（DH 预生成区起飞）：**本轮未跑**（运行待验）。
- 用户实机（运行待验）：专用服高速 30 s 内前方有地面；发客户端日志里 `[DhGround]` 行和服务端 `/radar_dhground` 一行即可分辨。

## 3 风险
- 去掉“先等 DH”后，DH 认识的地方服务端会白算一些片（缓存 + 每人 60 片/秒兜住）；若 MSPT 可见上升，看 `/radar_dhground` 的“worked out a second”。
- 优先级升到 NORM：2 条线程只调生成器，`threads` 可配；Linux 上无差别。
