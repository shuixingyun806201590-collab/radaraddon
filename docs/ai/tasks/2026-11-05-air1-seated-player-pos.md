# AIR-1 控制区空中 AI 打不到坐在 VS 载具里的玩家：目标距离用世界坐标

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（已推；离线测试过；**编译待验、游戏内待验**）
- 来源：TK-014 交接时发现的疑似 bug；用户 11-05 拍板"修，测试冲突按A处理"（整合会话转达）
- 执行：空中 AI 负责会话（Claude Opus 5.5 / 高）；允许替代：无
- 准入：推送 GitHub；本容器无 Gradle，只能离线台架
- 审查：非本会话的 Claude（Opus 5.5 / Fable 5.1）
- 基线：`integrate-20261014@580b2838` ｜ 分支：`fix/air1-seated-player-pos`
- 部署：本卡不部署；合入整合线后由 Grok 4.6 构建部署。无协议、存档键、注册 ID 变化
- 相关技术卡：[TK-014](../../../工作经验/tech/TK-014-campaign-air-ai.md)（第 4 段第 15 条：战役里玩家位置用 `CampaignIntel.playerPos`）、[TK-004](../../../工作经验/tech/TK-004-campaign-seated-player-position.md)（座椅玩家在船坞坐标）、[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)
- 不许碰：GaSense/HeliSense/ShipSense 的选敌规则本身、`legalHeliPlayer`（HA-2）、规划器、协议/存档

## 1 目标与玩家可见结果
1. 控制区里的 jh17 系对地机、攻击直升机（对空扫描）和战役舰船，会攻击**坐在自己 VS 车/船/飞机座椅上**的玩家的载具（以前只在玩家站在甲板上时才打）。
2. 据点补位：坐在座椅上驾驶 VS 飞机的玩家在据点 3 km 内时，战斗机优先补位；驾驶 VS 车/船时，对地机型优先补位（CZ-1 的规则，以前看不见座椅玩家）。
3. 测试冲突按 A：AI FOX2 简化在 `launchLegacy` 里的改动成为旧路径新基线；AGGR-1 的 `dumpDecoys` 计数钉改成按调用位置检查。

## 2 已证事实（基线 580b2838，文件:行）
- `CampaignAiPilots.legalShip` 找到乘坐目标船的玩家后，用 `CampaignFront.flat(p.position(),c)<=reach` 判断它离据点多远（`campaign/CampaignAiPilots.java:122`）；`legalPlayer` 同（`:130`）；`CampaignFront.roles` 同（`campaign/CampaignFront.java:290`）。
- 座椅玩家的 `Entity.position()` 在船坞里（约 2.87e7，TK-004；HA-2 卡第 2 段 `legalShip:119` 已指出）；`CampaignIntel.playerPos`（`campaign/CampaignIntel.java:24`）依次试模拟逆变换、正变换、船心，取第一个落在世界内的点。
- 调用点：`GaSense.scan` 对船（`ai/tac/GaSense.java:53`）、对人（`:61`）；`HeliSense` 对空中船（`ai/tac/HeliSense.java:63`）；`ShipCampaignPolicy.legalShip/legalPlayer`（`ai/ship/ShipCampaignPolicy.java:20-26`，战役舰船）。直升机打人已走 `legalHeliPlayer`（`playerPos`，HA-2），不改。
- 已核对的其他 `p.position()`（不改）：`GaSense.java:57`、`ShipSense.java:41` 只收没坐载具的玩家（`getVehicle()==null`，世界坐标）；`CampaignCiws.java:87,97` 只收 `playerShip==0` 的步行玩家；`AcePilot.java:333` 判断玩家是否站在王牌自己机体上；`CampaignPlayerShip.java:46` 是"玩家在哪艘船"本身的判断。
- 测试冲突：`test_ai_legacy_restore` 在基线上 2 条失败（TK-014 第 8 段）：①`launchLegacy` 尾部被 GPT AI FOX2 简化（`c1a658624`）改了两处；②`dumpDecoys(sl, ship, worldPosition);` 计数钉 5，AGGR-1 后为 7。

## 3 设计（已实现）
- `CampaignAiPilots.legalShip` / `legalPlayer`、`CampaignFront.roles`：`p.position()` → `CampaignIntel.playerPos(p)`，其余判断（豁免、`playerShip`、reach、ROLE_RANGE）不变。
- `tools/ai/test_ai_legacy_restore.py`：
  - `launchLegacy` 钉 = `8eb16ce7^` 尾部 + 恰好两处 11-05 改动（`addFreshEntity` 前的 `if (close) { AiIrGuidance.arm…; IrLaunchCueService… }`、`if (guided && !close && targetShipId != 0L)`），其他字节照旧逐字。注释写明来源与"用户拍板 A"。
  - 诱饵：按调用位置检查——`dumpChaff`/`dumpChaffLegacy` 只在 `dumpDecoys` 里调用，`dumpRackDecoys` 只在 `dumpChaff` 与 ACM（`tickAcm`）里，`dumpDecoys` 自己有 `legacyWeapons` 分流；不再写死次数。
- TK-006 / TK-014 的"旧路径文本不改写"不变量加上这唯一例外。
- 明确不做：不改选敌规则、不改 HA-2 的 `legalHeliPlayer`、不改其他模块的 `p.position()`（已逐个核对，见第 2 段）。

## 4 验收（不许删改）
1. `python tools/ai/test_air1_seated_player.py`：从当前源码切出真实 `legalShip`/`legalPlayer`/`roles` 方法体，在桩上判座椅/甲板/远处/豁免/步行/空中六类玩家——全过；接线契约（GaSense、HeliSense、ShipCampaignPolicy 仍经 legalShip；三处方法体无 `p.position()`；legalHeliPlayer 不变）全过；6 个变异体全部捕获。
2. `python tools/ai/test_air1_seated_player.py --rev 580b2838` 必须失败（座椅驾驶的飞机/车被判出界、roles 漏看座椅玩家）。
3. `python tools/ai/test_ai_legacy_restore.py` 全过；临时把 `tickPress` 的一处 `dumpDecoys` 换成 `dumpChaff`、或把 `launchLegacy` 的 `!close` 去掉，都必须失败。
4. 空中 AI 全套回归（TK-014 第 8 段名单 + 本卡新测）与 TK-014 基线相比零新增失败。
5. 游戏内（交整合卡）：a 控制区快速据点，玩家坐进自己的 VS 车停在据点 1 km 内：jh17 会俯冲打这辆车（`/radar_ai strike show <船号>` 目标为该船）；b 坐进 VS 船：战役舰船会打；c 驾驶 VS 飞机在据点上空：攻击直升机 rseji-aa 对空、战斗机优先补位；d 站在甲板上的老行为不变；e 豁免玩家照旧不被打。

## 5 自检
- [x] 已推送：见第 6 段
- [ ] 编译通过：**待验**（本容器无 Gradle；改动是同包公开静态方法调用的一词替换）
- [x] 相关测试全跑（第 6 段）
- [x] 回归测试在旧代码上失败（第 4 段第 2、3 条）
- [x] 无吞异常；无新静态状态
- [x] 协议 / 存档键 / 注册 ID：未改

## 6 结果
- 提交：`ab9f4a537`（修复+测试+文档）、`b1be91b58`（TK-014 参数表记旋翼推力），基于 integrate@6009b9bf。
- `test_air1_seated_player`：当前树全过，6/6 变异体捕获；`--rev 580b2838` 场景 4 条失败（座椅驾驶的飞机、roles 三条）。
- `test_ai_legacy_restore` 37/37；两种临时破坏各 1 条失败（已还原）。
- 全套 56 个：45 过、11 不过，失败点与 TK-014 基线逐条相同，零新增。
- 编译待验、游戏内待验。

## 7 风险与未知
- `playerPos` 换算失败时退回原始坐标（与以前相同的行为），所以最坏情况不比修前差。
- 玩家坐在 VS 载具里会被更多 AI 攻击，控制区难度上升，属预期效果；豁免玩家不受影响。
- 实机里 `p.position()` 对座椅玩家是否总是船坞坐标随 VS 版本而定（TK-004 记过两种情况），本修复两种情况都对。

## 8 审查结论
（审查者填）
