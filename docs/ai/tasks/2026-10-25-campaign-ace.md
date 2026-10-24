# ACE-01 据点 Boss 波王牌机：特技机动 + 机炮 + 干扰弹

- 状态：进行中（第一版已推送，待蓝图与实机）
- 来源：用户 10-25 "做一个王牌机，会做特别帅的机动和攻击，学习皇牌空战"；用户拍板：据点争夺 Boss 波出场、四组机动都做、血量×2 会规避
- 执行：Claude Opus 5.5 / 高（用户在本会话直接指定）；允许替代：无
- 准入：推送 GitHub
- 审查：Claude Fable 5.1 / 最高（VS 物理：静态保持 + 运动学传送）；专责验收：无（不碰制导律）
- 基线：feat/arm-seeker@c68cea7a ｜ 分支名：feat/arm-seeker
- 部署：合并 integrate-20261014 后由 Grok 4.6 部署
- 相关技术卡：已查，无
- 不许碰：Registry ID、导弹制导律、TAOV 蓝图格式

## 1 目标与玩家可见结果
据点最后一波开始时，聊天栏红字"敌方王牌「赤蝎」从 X 方向进入据点空域"；这架战斗机被咬尾时会眼镜蛇/库尔比特让追击者冲过头再压机头开炮，导弹逼近时桶滚撒热焰弹，被上方压制时破 S 逃脱，对头交错后殷麦曼回转；机动时翼尖拉出白色凝结；无线电字幕嘲讽；两倍血量，击落三倍奖励。

## 2 已证事实
- TAOV 飞控只接"方向+速度"（`TaovAirFlightBridge.tickTakeover`），过失速姿态会被拉回；`CampaignShell` 已用 `VsPhysics.setStatic` + `VS2ShipOps.teleportKinematic` 逐 tick 摆位飞行（运动学），`KinematicShipVelocity` 给速度。
- 据点栏位机种下标存档只能追加（`CampaignSiege` 注释）；编队机不占栏位（`CampaignFront.formation`），王牌照此做。
- 干扰弹：`DecoyCloudIndex.spawn(sl,pos,vel,TYPE_FLARE,ship)`，红外导引头已读此索引。
- 机炮：`DsMountedGuns.stock/fire`（同武装直升机，内置蓝图弹药箱为空需补弹）。

## 3 设计（定死）
- `campaign/CampaignAce`（顶层）：`site()` 由 `CampaignFront.siege` 每秒调用，`s.wave>=WAVES && s.aceWave!=s.wave` 时生成 FIGHTER（`BLUEPRINT` 常量，待用户蓝图替换；缺模板按战斗机回退），`u.ace=true`、`hp=FIGHTER.hp×2`、`skill=1`、`aim(...,"REINFORCE")`（group=据点，不占上限，波末随据点机撤回）。`tick()` 由 `CampaignBodies.update` 对实体王牌每 tick 调用：每 5 tick 判触发（来袭导弹 TTI<2.5 s → ROLL；目标在后 400 内且接近 → 上方+高度够 SPLIT_S / COBRA / KULBIT；迎头 600 内 → 机炮并武装，交错后 300 内 → IMMELMANN），全局间隔 100 tick、各机动冷却 360（ROLL 200）。
- `campaign/AceManeuver`（顶层数据）：类型、起始、水平航向帧（level=rotationY(航向)）、速度。`CampaignAce.pose(m,t)` 给姿态四元数与速度（JOML：rotateX(-θ) 抬头、rotateZ 滚转）；每 tick `teleportKinematic`，离地 <12 格立即拉起结束；结束 `setStatic(false)` 并按出口速度交还物理。
- 存档：`CampaignUnit` 新键 `ace`（仅为真时写）、`CampaignSite` 新键 `aceWave`；旧档读为 false/0。无网络协议变动。
- 奖励：`CampaignRewards.destroyed` 对王牌支票与研发点 ×3（经济改动，审查注意）。
- 明确不做：专属进场切入动画/语音（需界面卡与录音）；对地面步行玩家的攻击（战斗机规则只打 VS 载具）。

## 4 验收（不许删改）
1. 据点第 5 波开始 → 聊天栏出现王牌警报，日志 "Campaign ace … sent to site"；每据点每次第 5 波只来一架。
2. 玩家驾机咬住王牌尾巴（400 格内接近）→ 日志 "Campaign ace …: cobra|kulbit"，画面上机头抬起约 110°/后空翻，结束后继续正常飞行，不冻结、不穿地。
3. 对王牌发射导弹 → 日志 "defensive roll"，可见热焰弹与桶滚。
4. 王牌在机动中被击落 → 正常坠落（不悬停），全服"王牌「赤蝎」被击落"，奖励为普通战斗机 3 倍。
5. 存档时王牌正在机动 → 读档后王牌不悬停冻结。
6. `tools/ai/test_campaign_ace.py` 全过（钩子、存档键、四种机动几何模型）。

## 5 自检
- [x] 已推送（见提交）
- [ ] 编译通过（待 Grok）
- [x] test_campaign_ace 12 / test_campaign_capture 113 / threat_hud / shell / pool_guard 通过
- [ ] 回归测试：新功能，无旧行为可对照

## 7 未定与风险
- 运动学逐 tick 传送在客户端的平滑度、出口时 TAOV 接手瞬间的姿态跳变：待实机。
- 用户将提供王牌机蓝图（核对：机身 Z 向、机头 +Z、ai_flight/ai_air/ai_weapon/发动机朝南、ai_manager/ai_schematic 朝北、炮与弹药箱链接），届时替换 `BLUEPRINT` 并入 jar。
- 2026-10-25 用户发来 `default-FV-80.nbt` 核对摆放并要求 `/cai spawn` 也能直接召出：核对全部通过（见 JAR-AI-BLUEPRINTS）；`jar_ai_blueprint.py add --type aircraft --weight 0 --strength 120`，FILES 与中英文名同步。飞控拆为 `campaign/AcePilot`（按船 id、`l.getGameTime()` 计时；同 id 40 tick 未飞即重置并解除静态，防复用 id 与读档冻结），战役王牌经 `CampaignAce.tick` 调用；TAOV 原生 FV-80 由 `AiFarKeep.keepFromManager` 按 AI_INFO 名登记（`AcePilot.note`），世界 tick 中以最近的玩家 VS 载具（1500 格内）为目标飞同样的机动，战役单位跳过（不双飞）。注意：FV-80 只有一门机炮、无导弹挂架——王牌打法以机炮为主。test_campaign_ace 14 / test_jar_ai_blueprint 58 通过；编译待 Grok、运行待验。
