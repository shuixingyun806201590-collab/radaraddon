# SOLDIER-4E 友方步兵上下 VS 载具和船体（对接 PA-1 运兵座登机）

> 给执行者：这张卡就是你的提示词。第 3 段的接口已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（PL-022 审卡 M9 / M10 已改；协议与 CREW 会话已定 a）；等 SOLDIER-4D2 和 PA-1 都合线后开工
- 来源：策划卡 [PL-022](../plans/PL-022-infantry-drama-friendly-20261117.md)（用户 11-17 拍板：方案 B，4E 给 CREW 会话）
- 执行：CREW 会话（session_01AcTM7PVjPjDZbNL42FkLrE），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `test_ground_campaign` 和 crew 的离线检查
- 审查：Claude Opus 5.5 / 最高 子会话（涉及 crew 通道协议和 VS 机身，按 ROSTER 派单第 2 条），不是执行会话；soldier 会话另做接口对齐，不算审查
- 基线：开工时的 `origin/integrate-20261014`，并且必须同时包含 SOLDIER-4D2 和 PA-1（`feat/para-p1-board`）的合线提交（合线后由整合会话填）｜分支名：`feat/soldier-4e-boarding`
- 部署：本卡不部署；合线后由 Grok 4.6 部署
- 相关策划：[PL-021](../plans/PL-021-paratrooper-npc-20261117.md) D-A12（机身内一律走载体）；PA-1 [卡](2026-11-17-para-p1-board.md)
- 相关技术卡：[TK-018](../../../工作经验/tech/TK-018-crew-control.md)、[TK-019](../../../工作经验/tech/TK-019-npc-walk-on-vs-hull.md)、[TK-004](../../../工作经验/tech/TK-004-campaign-seated-player-position.md)
- 不许碰：
  - `campaign/soldier/*`：soldier 会话的，要改就提给它；
  - 主网络通道（377）；
  - `CrewMember` 的 NBT 键和 Registry ID；
  - `hullwalk/*` 的现有语义。

## 1 目标与玩家可见结果
玩家的友方步兵（SOLDIER-4D2 新增的实体 `radaraddon:friendly_soldier`）能和乘员一样被叫上车、下车：
- 走到停放的 VS 载具或船体旁，沿船体路线（走、跳、爬、开关门）上到座位；
- 下车时走到车旁的站点。

命令从同一个命令轮或同一套指令下达。

## 2 已证事实（基线 b76003c7 + PA-1 卡）
- `crew/CrewBoarding.java:85` 的 `board(ServerLevel, BlockPos, List<? extends PathfinderMob>, ServerPlayer)` 本来就接受任意 PathfinderMob；`CrewBoardGoal` 对任何带 `CrewOrder` 的 PathfinderMob 生效。CREW-P1b（船体路线）已合（`b430ec9d`）。
- PA-1（进行中，`feat/para-p1-board`）：
  - 运兵座 `troop_seat` = `new CrewSeatBlock(ROLE_OTHER)`；
  - 机身内一律骑隐形载体 `ParaCarrierEntity` 走路线（PL-021 D-A12）；
  - 登机模块 `ParaBoarding` 只认 `troop_seat` 分座，并用 `CrewSeatBlockEntity.reserve` 预约；
  - 登机单、载体表按船号存，删船、回池、停服时清掉（PA-1 卡 3.1）。
- TK-018 不变量：驾驶、炮手、车长座的单写者规则（不变量 0、5、6）；读档后按 UUID 和实体对账，不复制（#4）。
- 只认 `CrewMember` 的地方：
  - `CrewBoarding.allOff`（`:162`）；
  - `hasOwnSeated`（`:242`）；
  - `callable`（`:251`，只从 `CrewRoster` 取人）；
  - `CrewCommandOps.apply`（`:33`，只认"发送者自己的活乘员"）。
- 命令轮走独立通道 `radaraddon:crew`，协议 1，包 0 = `CrewOrderPacket`（`crew/CrewNetwork.java:14`）；操作码 `OP_FOLLOW..OP_DISMISS`（`CrewCommandRules.java:14`）。
- TK-019 / TK-004：原版寻路不在机身上走；不朝船坞坐标寻路；停放的船体会挡住直线，要用 `HullDetour` 绕行；NaN 力会崩 VS 物理线程。

## 3 设计（定死）
**CREW 会话给的接口要点（11-17，经整合会话转达，以此为准）**：
- **hullwalk**：`HullSnapshot.take` → `ShipEntries.find` / `boardingPoints` → `ShipRoute.search(..., ShipRouteOptions.CREW|PARA)`，配合 `HullLocks` / `HullDoorOps` / `HullDetour`。
- **上下车**：`CrewRoutes.plan(level, PathfinderMob, seat, exit, from)` 对任意 PathfinderMob 都成立。入口是 `CrewBoarding.board` / `allOff` / `leaveByRoute`。
- **谁算乘员**：由 `CrewKinds.isCrew` 判定，友方兵在这里加一类。
- **入座和预约**：入座 `CrewSeats.sit`，预约 `CrewSeatBlockEntity.reserve`。
- **大机舱**：用 PA-1 的 `ParaBoarding` 载体。
- **命令轮**：`CrewWheel` + `CrewWheelModel`；通道 `radaraddon:crew` 协议 "1"，`CrewOrderPacket` 的 op 1–5 由 `CrewCommandOps` 校验。

**已定（CREW 会话 11-17 回复）**：
1. **协议选 a**：`radaraddon:crew` 从 "1" 升到 "2"。包字段不变，只新增两个操作码：op 6 进攻指点（带 pos）、op 7 清房 / 清战壕（带 pos）。`CrewCommandOps` 按实体类型分派；乘员收到 6/7 时丢弃并记日志。`CrewNetwork` 注释和 TK-018 #14 由 CREW 会话在本卡里改。
2. **"友方兵只分 ROLE_OTHER"目前不成立，由本卡补上**：
   - 现状：`CrewSeatAssign.assign` 按驾驶 → 炮手 → 车长 → 其他的顺序给最近的人分座，不看这个人能坐哪种座。
   - 补法：`CrewAssignCrew` 加"允许的座位角色"掩码，旧构造等于全部允许；`assign` 跳过不允许的组合。
   - 掩码由 `CrewKinds.allowedRoles(entity)` 给：CrewMember 和 TAOV 乘员全部允许，友方兵只允许 ROLE_OTHER（运兵座 `troop_seat`）。
   - `CrewKinds.isCrew` 加一类友方兵；`CrewOwned` / `CrewCallables` 是否新增，以 CREW 会话的结构为准。
3. **已知，待用户定**：P1 乘员现在也会坐运兵座（ROLE_OTHER 对所有人开放）。是否限制等用户决定，不在本卡改。
4. 大机舱（运兵船、运输机机舱）走 `ParaBoarding` 载体，那条路径本来就只认 `troop_seat`。

文件范围：`crew/CrewOwned`（新增）、`crew/CrewCallables`（新增）、`crew/CrewBoarding`、`crew/CrewCommandOps`、`crew/CrewCommandRules`、`crew/CrewOrderPacket`、`crew/CrewNetwork`、`para/ParaBoarding`、`para/ParaEvents`。这些都归 CREW 会话。soldier 会话那一侧（实体实现接口、注册叫人来源、大脑让出）在 4D2 里做。

1. **新增顶层接口 `crew/CrewOwned`**：
   - 方法：`UUID owner()`、`boolean crewCallable()`（活着、没坐在 `CrewSeatEntity` 上、没骑 `ParaCarrierEntity`）。
   - `CrewMember` 和 `ParatrooperEntity` 实现它，行为不变；`FriendlySoldier` 在 4D2 里实现。
2. **只坐运兵座**：
   - 友方兵上车一律走 `ParaBoarding` 的运兵座流程：只分 `troop_seat`，机身内骑载体。
   - `ParaBoarding` 的入口从"只收 `ParatrooperEntity`"放宽到"收任意 `CrewOwned` 的 PathfinderMob"，伞兵自己的行为不变。
   - **绝不分驾驶、炮手、车长座**（TK-018 单写者）。车上没有空运兵座就报"没有座位"，不上车。
3. **认 `CrewOwned` 而不是 `CrewMember`**：`allOff`、`hasOwnSeated`、`CrewCommandOps` 的目标解析都改认 `CrewOwned`，乘员原有路径一字不变。
4. **叫人范围**：
   - 新增 `crew/CrewCallables`：静态注册表，`register(BiFunction<ServerLevel, UUID owner, List<PathfinderMob>>)`。
   - `callable` 在 `CrewRoster` 之外再合并注册方提供的人，仍按 `CALL_RADIUS`、同维度、已加载过滤。
   - 停服时清空。
   - 依赖方向：soldier → crew；crew 不引用 soldier 的类。
5. **命令轮**：
   - 友方兵出现在同一个命令轮里，用已有的操作码：跟随、驻守、指点、下车、解散。
   - 客户端对"主人是自己"的友方兵打开命令轮，主人字段由 4D2 的实体同步数据提供。
   - 新操作码 6（进攻指点）、7（清房 / 清战壕）加进 `CrewCommandRules`；crew 通道协议 1→2，写进 TK-018 #14 和 `CrewNetwork` 注释。服务端只对友方兵执行这两个操作码，其他实体收到一律丢弃并记日志。
6. **坐着不作战，读档对账**：
   - 坐运兵座或骑载体期间，士兵大脑整个让出（4D2：`canUse` 判 `CrewOrders.has(uuid)`、座位、载体）。
   - 读档后照 PA-1 的载体规则对账：找不到登机单就按 PA-1 3.2-6 回落到世界点，不复制。
   - 按船号存的状态在删船、回池时清掉。
7. 明确不做：坐在车上开火、伞降和绳降（PC/RP 卡）、驾驶和炮手席位。

## 4 验收（不许删改）
- 分座（离线测试 + 变异）：友方兵 + 空驾驶座 + 空运兵座 → 只进运兵座；只有驾驶座空 → 不分座、提示。
- 反例：车上只有驾驶、炮手、车长座时，友方兵不上车，提示"没有座位"；三职座的预约没被动过。
- 协议：crew 通道协议是 2；旧客户端（协议 1）连接时被握手拒绝，不会解析错包。
- 回归测试：一个非 `CrewMember` 的 `CrewOwned` 测试替身，在旧代码上 `allOff` 不会让它下车（失败），新代码上会。测试调用真实的 `CrewBoarding` 规则类，不靠 grep。
- 正例：乘员原有的离线检查全过，通过数与基线相同或更多。
- 反例：
  - 别人的友方步兵不响应我的命令；
  - 坐在船坞坐标上的玩家（TK-004）叫人时，不朝船坞坐标寻路。
- 依赖方向：`crew/` 下没有 `import ...campaign.soldier`（离线检查断言）。
- 游戏内检查项（交整合卡清单，TK-017 容器实跑一次）：
  - 3 个友方步兵加 1 个乘员，对一辆有 4 个运兵座的停放 VS 载具下"全员上车"：乘员坐三职座，友方兵坐运兵座，都沿船体路线上车，最后一人关门；
  - "全员下车"后，友方步兵恢复跟随，士兵大脑重新接管。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] crew 离线检查通过数：
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 协议 / 存档键 / 注册 ID：未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 没有违反 TK-018 / TK-019 的不变量

## 6 结果（执行者填）

## 7 风险与未知
- 友方步兵碰撞箱 0.6×1.95，和乘员、伞兵相同，船体路线的净空判定应该通用；如果 4D 改了尺寸，这里要重测。
- 友方步兵在未加载区块里时，叫人会漏掉它，和乘员现状一致，不另处理。

## 8 审查结论（审查者填）
