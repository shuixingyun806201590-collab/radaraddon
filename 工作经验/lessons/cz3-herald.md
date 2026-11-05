# 据点来袭提示必须等真实船体：虚拟单位≠敌机

- 状态：静态追踪 + 桩台架验证；编译与游戏内待验（CZ-3）
- 适用范围：`campaign/` 据点争夺（CampaignFront/CampaignAce/CampaignSiegeView/CampaignBodies）；2026-11-05
- 检索词：来袭方位、赶过去没有、运输直升机方向、实体上限 6/6、栏位虚拟、ContestIncoming 箭头
- 来源：[CZ-3 任务卡](../../docs/ai/tasks/2026-11-05-cz3-incoming-spawn.md)

## 事实与根因
- `CampaignRuntime.newUnit` 只造**虚拟**单位；真实 TAOV 船体要等 `CampaignBodies.schedule`（离玩家 ≤1800、≥500、预算 `live_limit`=6、失败退避）。
- 旧代码在 newUnit 后立即用计划入场点广播方位（运输机/编队/王牌），HUD `inbound` 也收虚拟单位，所以箭头/语音指向"什么都没有"的点。
- 栏位机/护航/王牌不享有 `mustBeReal` 超额，预算满就一直虚拟，在离玩家 1260 m 的轴上随玩家后退；它在据点 1500 m 内即算"到达"，占栏位约 3 分钟。
- 未知：实机各原因占比（无服主日志）。

## 修复与无效尝试
- 修：派出只发"集结"（无方位）；`CampaignHerald` 在 `u.live()` 后按真实位置报方位/ETA；卡住的换入场方位/放弃（栏位 30 s 重派）+ 更正；HUD inbound 只收实体；预算满时据点单位可让位一个非据点、未投入战斗的安静实体。
- 不要：单纯调大 live_limit/OVER_LIMIT 掩盖（用户明确不要）；在派出处用 `entry()` 的点报方位。

## 下次如何验证
1. `python tools/ai/test_cz3_incoming_herald.py`（桩台架 + 变异体）。
2. 游戏内开快速测试据点，看聊天"集结"→"出现在 X 方向"，飞去应能看到船体。
3. 服主日志搜 `CZ-3 herald`：每条 announced 有"real after N s"，abandoned 有 spawn gate 原因。

## 定位入口
`campaign/CampaignHerald.java`、`campaign/HeraldRules.java`、`CampaignSiegeView.site` 的 inbound 循环、`CampaignBodies.schedule` 的 `siegeWaits`。
