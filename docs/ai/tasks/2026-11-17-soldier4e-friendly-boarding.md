# SOLDIER-4E 友方步兵上下 VS 载具和船体（对接 CREW 上车接口）

> 给执行者：这张卡就是你的提示词。第 3 段的接口已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：草稿（等 SOLDIER-4D 的实体落地后开工）
- 来源：策划卡 [PL-022](../plans/PL-022-infantry-drama-friendly-20261117.md)（用户 11-17 拍板：方案 B，4E 给 CREW-0）
- 执行：CREW-0 会话（session_01AcTM7PVjPjDZbNL42FkLrE），Claude Opus 5.5 / 高；允许替代：无
- 准入：能推送 GitHub；能跑 `test_ground_campaign` 和 crew 的离线检查
- 审查：Claude Opus 5.5 / 高 子会话（不是执行会话）；soldier 会话复核接口签名
- 基线：开工时的 `origin/integrate-20261014`，并且必须包含 SOLDIER-4D 的合线提交（合线后由整合会话填）｜分支名：`feat/soldier-4e-boarding`
- 部署：本卡不部署；合线后由 Grok 4.6 部署
- 相关技术卡：[TK-018](../../../工作经验/tech/TK-018-crew-control.md)、[TK-019](../../../工作经验/tech/TK-019-npc-walk-on-vs-hull.md)、[TK-004](../../../工作经验/tech/TK-004-campaign-seated-player-position.md)
- 不许碰：
  - `campaign/soldier/*`：soldier 会话的，要改就提给它；
  - 主网络通道（377）；
  - `CrewMember` 的 NBT 键和 Registry ID；
  - `hullwalk/*` 的现有语义。

## 1 目标与玩家可见结果
玩家的友方步兵（SOLDIER-4D 新增的实体 `radaraddon:friendly_soldier`）能和乘员一样被叫上车、下车：
- 走到停放的 VS 载具或船体旁，沿船体路线（走、跳、爬、开关门）上到座位；
- 下车时走到车旁的站点。

命令从同一个命令轮或同一套指令下达。

## 2 已证事实（基线 b76003c7）
- `crew/CrewBoarding.java:85` 的 `board(ServerLevel, BlockPos, List<? extends PathfinderMob>, ServerPlayer)` 本来就接受任意 PathfinderMob（TAOV 乘员也走这里）。
- `crew/CrewBoardGoal.java:20` 对任何带 `CrewOrder` 的 PathfinderMob 生效（`canUse` 只看 `CrewOrders.has(uuid)`）。
- `crew/CrewRoutes`、`CrewRouteRun` 按 UUID 记录，只存内存；船上移动在服务端 tick 末尾、按船的当前变换执行（TK-019 不变量 2）。
- 只认 `CrewMember` 的地方：
  - `CrewBoarding.allOff`（`:162`，`instanceof CrewMember m && owner...`）；
  - `hasOwnSeated`（`:242` 附近）；
  - `callable`（`:251`，只从 `CrewRoster` 取人）；
  - `CrewCommandOps.apply` 的目标解析。
- 命令轮走独立通道 `radaraddon:crew`，协议 1，包 0 = `CrewOrderPacket`（`crew/CrewNetwork.java`）；操作码 `OP_FOLLOW..OP_DISMISS`（`CrewCommandRules.java:14`）。
- TK-019 / TK-004 不变量：原版寻路不在机身上走；不朝船坞坐标寻路；停放船体挡直线时要用 `HullDetour` 绕行；NaN 力会崩 VS 物理线程。

## 3 设计（定死）
1. **新增顶层接口 `crew/CrewOwned`**：
   - 方法：`UUID owner()`、`boolean crewCallable()`（活着、没坐在 `CrewSeatEntity` 上）。
   - `CrewMember` 实现它，行为不变。
   - SOLDIER-4D 的 `FriendlySoldier` 也实现它，由 soldier 会话在 4D 里加 `implements`。本卡先合也可以：接口本身不依赖 soldier。
2. **把只认 `CrewMember` 的地方改成认 `CrewOwned`**：`allOff`、`hasOwnSeated`、`CrewCommandOps` 的目标解析。乘员原有路径的行为一字不变。
3. **叫人范围**：
   - 新增 `crew/CrewCallables`：静态注册表，内容是 `List<BiFunction<ServerLevel, UUID owner, List<PathfinderMob>>>`。
   - `callable` 在 `CrewRoster` 之外再合并注册方提供的人，仍按 `CALL_RADIUS`、同维度、已加载过滤。
   - soldier 会话在 4D 的 `FMLCommonSetupEvent` 里注册 `FriendlySoldiers::of`。依赖方向：soldier → crew，crew 不引用 soldier 的类。
4. **命令轮**：
   - 友方步兵同步 owner 字段，由 4D 用实体自己的 SynchedEntityData 完成，客户端据此对自己的步兵打开同一个命令轮。
   - 本卡只开放已有操作码：跟随、驻守、指点、下车、解散。"进攻此点""清这栋房"这类新操作码不在本卡；以后要加，就把 crew 通道协议从 1 升到 2，并写进 TK-018。
5. **上车期间不打架**：
   - 友方步兵带 `CrewOrder` 或坐在 `CrewSeatEntity` 上时，士兵大脑整个让出。这一条由 soldier 会话在 4D 里做：`SoldierBrainGoal.canUse` 判 `CrewOrders.has(uuid)` 和座位。
   - `CrewBoardGoal` 在友方步兵的 goal 表里优先级高于士兵大脑，也由 4D 注册。
6. **乘员独有的东西不给步兵**：驾驶、炮手这些 TAOV 席位操作仍只给乘员；步兵上车只占普通座位（`ROLE` 为其他），`rank` 排序保持。
7. 明确不做：新网络包、协议升级、船上作战（坐在车上开火）、伞兵 / 绳降（PA 卡）。

## 4 验收（不许删改）
- 回归测试：一个非 `CrewMember` 的 `CrewOwned` 测试替身，在旧代码上 `allOff` 不会让它下车（失败），新代码上会。测试调用真实的 `CrewBoarding` 规则类，不靠 grep。
- 正例：乘员原有的离线检查全过，通过数与基线相同或更多。
- 反例：
  - 别人的友方步兵不响应我的命令；
  - 坐在船坞坐标上的玩家（TK-004）叫人时，不朝船坞坐标寻路。
- 依赖方向：`crew/` 下没有 `import ...campaign.soldier`（离线检查断言）。
- 游戏内检查项（交整合卡清单，TK-017 容器实跑一次）：
  - 3 个友方步兵加 1 个乘员，对停放的 VS 坦克下"全员上车"：都沿船体路线上车，最后一人关门；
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
- 友方步兵碰撞箱 0.6×1.95，和乘员相同，船体路线的净空判定应该通用；如果 4D 改了尺寸，这里要重测。
- 友方步兵在未加载区块里时，叫人会漏掉它，和乘员现状一致，不另处理。

## 8 审查结论（审查者填）
