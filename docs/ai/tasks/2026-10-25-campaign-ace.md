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
- 2026-10-25 用户："原机的动态结构没有保存下来，发 vmod 蓝图看能不能加上去" + "还比较笨，给更高速度和加速度、机动更大胆，让 noxes-FOX2-2 和 noxes-2 能去攻击它"。
  - 动态结构：vschem（VModShipSchematicV2）里 7 个实体，其中 4 个 `vscontrolcraft:flap_contraption`（尾翼 2×13 块、机翼 2×28 块，均为 bearing 型），TAOV 蓝图只存方块故丢失。新工具 `tools/ai/vmod_contraptions.py`：VMod 网格→TAOV 用同名方块投票求平移（FV-80 为 0,+2,−5），实体帧→网格用"实体方块 + ControllerRelative 必须落在 compact_flap 上"求平移（1,0,1），导出 `data/radaraddon/ai_contraptions/default-FV-80.nbt`（4 行，测试校验每行控制器都落在 TAOV 蓝图的 compact_flap 上）。运行时 `ai/AiContraptions.ensure`（由 `AiFarKeep.keepFromManager` 调，200 tick 一查）：找船上 `taov_core:ai_schematic`（蓝图原点），缺哪个就按偏移 `EntityType.loadEntityRecursive` 生成，去掉 UUID、Anchor 改为新实体方块；靠 ControllerRelative 让襟翼实体像读档一样挂回控制器。未验证：ControlCraft 襟翼 BE 是否接受这种挂接（若不接受，实体会自行消失，日志无"put back"）。尾翼装配体与机身各有 2 格重叠（薄 copycat 共格），原机即如此。
  - 更聪明：`BvrAirGhost.shouldRun` 对 FV-80（无本模组挂架/雷达）也让本模组战斗机飞控接管（原先由 TAOV 原生 AI 飞）。
  - 更快更大胆：加力（机动间隙每 tick 沿机头 +12 m/s²，速度 <115 m/s 时）；GAP 60、冷却 220（桶滚 120）、追尾触发 650 格/ahead<−0.35；眼镜蛇 125°；各机动时长缩短（56/64/44/60/56 tick）；新增"目标在身后且超出追尾距离 → 殷麦曼/破 S 调头对头"。
  - 敌对：`DsNoxesSpar.rivals` 让 FV-80 与 "-2" 方（noxes2、noxes-FOX2-2、noxes-FOX3-2）互为敌，与其余 noxes 无关；`named()` 含 FV-80（接触分类为 AIR）。
  - test_campaign_ace 19 / campaign_capture 113 / jar_ai_blueprint 58 通过；test_ds_learning_ghost 补 DsNoxesSpar 桩（Windows JDK 测试，此处未跑）。编译待 Grok、运行待验。
- 2026-10-25 用户 `c871843d-latest.log`："他好像更笨了"。证据：整段日志无一条 `Ace ship …` 机动、无 `AI contraptions` 记录（`/cai spawn` 两次，`[ship-remove] id=330` 为用户自删）；日志 build=3d9d6a0c036d 不在远端历史中，无法确认是否含 91d0dc7d。
  - 判断一（代码可证）：上轮让 `FighterAirPilot` 接管 FV-80，但其选靶 `pickNearestGun` 只遍历 VS 船——玩家步行/非 VS 载具时它无目标只巡逻，而 TAOV 原生 AI 会打玩家 → "更笨"。撤回接管：`BvrAirGhost.shouldRun` 恢复 `scan.brain || !scan.gear` 跳过。
  - 判断二（推测，待新日志）：`AcePilot.note` / `AiContraptions.ensure` 只挂在 `hasPlayersAround` 上，调用频率不明（`NATIVE` 200 tick 未登记即移除）。改为在每 tick 的 ai_air 钩子 `BvrAirGhost.tickFromAiBase` 中按 `DsNoxesSpar.label` 识别 FV-80 后登记（AiFarKeep 保留）。
  - 目标：`AcePilot.nearestFoe` 玩家在 VS 载具则取载具，否则取玩家实体（步行/实体载具）；战役王牌无焦点船时同样回退。加力只在目标位于机头 37° 内且 >250 格时开（全程加力会把转弯半径撑大、冲过头）。冲过头（目标在后、远离、>120 格）也用殷麦曼/破 S 调头。
  - 诊断：新增 `campaign/AceTrace` → `logs/radaraddon/ace_<时间>.log`，每 0.5 s 一行（谁在飞 taov/机动名+进度、位置、速度矢量与速率、机头、离地高、目标位置/距离/机头夹角余弦/接近率、是否加力），机动开始/结束/拉起各一行；主日志首次飞行记 `Ace ship N flown by AcePilot (foe …)`；`AiContraptions` 每船每种原因记一次未恢复原因（无船坞框/无 ai_schematic/已在/被拒）。
  - test_campaign_ace 20 / campaign_capture 113 / jar_ai_blueprint 58 通过；test_ds_learning_ghost 补 AcePilot、AiContraptions 桩（Windows JDK，此处未跑）。编译待 Grok、运行待验。
- 2026-10-25 用户要一个可视化的 3D 机动探测/回放系统（Artifact），参考图为带"机腹帘"缎带与速度/高度/过载标签的空战轨迹。
  - 探针：`AceTrace` 改为 NDJSON `logs/radaraddon/ace_<时间>.ndjson`；机动外每 5 tick、机动中每 2 tick 一行，含位置、速度、机头、机翼（船体 +X，显示滚转）、机动进度 ft、离地、对手位置/速度/类型（player|vs）、加力；事件行 start/end/pull out。
  - 查看器：`tools/ai/ace_viewer.html`（已发布为 Artifact）。"模拟"逐行移植 `AcePilot.pose` 与 `AceManeuver.LENGTH`，按 `AcePilot.fly` 逐 tick 积分（含离地 12 格拉起、眼镜蛇/库尔比特开火、桶滚热焰弹），对手为简单纯追踪模型（非游戏 AI，界面已注明）；"回放"读 NDJSON 与上一版文本 `ace_*.log`。过载由相邻采样速度差求得。test_campaign_ace 第 21 项校验查看器常数与公式和 Java 一致。
  - 模拟发现（待实机印证）：默认眼镜蛇场景（追击者在后 230 格、快 18 m/s、转率 30°/s）机头压下时追击者不在 0.9 机炮锥内，0 次开火；库尔比特 4 次。
- 2026-10-25 用户："眼镜蛇两个飞机穿模到一起"。原因在查看器的示意对手：纯追踪直接瞄王牌本体，眼镜蛇减速时从机身穿过。改为瞄准王牌上方 35 m、侧方 25 m 的点，1 s 内预计擦过 30 m 内则沿原方向侧开并保持 1.5 s；事件列出两机最近距离（全部机动 43 m 以上）。新增"对手距离"滑块。
  - 由此量出的游戏问题与改动（编译/运行待验）：① 原来只在眼镜蛇 t>55%、库尔比特 t>75% 开火，但冲过头的对手在机头上方 41–120°，眼镜蛇 0 发 → `GUN_FROM=.2` 起只要入锥就开火（库尔比特 100 m/s 时 2–4 次）。② 对手接近率 18 m/s 时，眼镜蛇只有对手在约 100–190 m 内（航速 80–130）才会被冲过头，原来 650 m 内都触发、远时只是掉速 → `cobraReach = .75×(接近率+.4×航速)×LENGTH/20`，之外 450 m 内（`KULBIT_RANGE`）改库尔比特，再远交给 TAOV。查看器在事件里显示"游戏在此距离会选"。test_campaign_ace 22 通过。
- 2026-10-25 用户 `89fcafd9-latest.log`（构建 e568a15c 含 b35c44be）："没找到 ace_*.ndjson"；"noxes 战斗机只能在控制区内工作，其他地方召唤出来会抽搐，过几秒就刷掉"。
  - 证据：全程无 `Ace ship`/`Ace flight trace`/`AI contraptions` → AcePilot 未运行，ndjson 未创建。06:00:21–26、06:00:41–46 TAOV "AI Air Force Inducer applying excessive force" 1e9–1e10 N（质量 53044 kg，即抽搐）；`DsRtbRefresh.retireOld` 依次删除 313、314、338、339、340（每次 10–20 s），337 被 VSMasslessShipProcessor 删除。
  - 代码：返航由 DS 程序 RTB 意图触发；默认空战程序首个判断 IF_AMMO（`roundsLeft>0`，来自已装填挂架槽位扫描），否则 RTB → `DsRtbRefresh` 删旧船、`cai spawn` 原地重生 → 新船再判 → 循环。战斗机代码不读战役控制区，"控制区内正常"的真实条件未知（未定，不写成定论）。
  - 诊断（仅日志）：`deadlystrike/DsRtbWhy` 每船每 600 tick 一行 "RTB why"：模式、rounds、挂架槽位数/已装填数/槽内弹数、自首次飞行起的 tick、坐标、所在控制区；`AcePilot.note` 首次识别记 "Ace hull N recognised"。
- 2026-10-25 用户 `478245d5-latest.log`（构建 86b18470）："有 ace 文件了，noxes 没法生成"。
  - 证据：`Ace hull 315/344/156 recognised (FV-80)` 且 344、345 正发射 farmissile（noxes）→ 被当王牌飞并装上 FV-80 翼面。`RTB why: ship 313 (ai_313) … rounds 0, rack slots 0, age -1 … zone none`、314 同；313/314 每局同 id、在出生点旁、非 ghost 驾驶（大脑方块），推断为 TAOV 池船体（未直接证实，新日志 "pooled" 标记可证）。
  - 根因：TAOV 池化复用船体 id，按 id 持久的 `DsPolicyStore` 名字（及 `DsNoxesSpar.label`）跟不上船体当前蓝图。
  - 修复（编译/运行待验）：新 `ai/AiInfoName` 读船上实时 AI_INFO 名；BvrAirGhost 以它识别 FV-80，非 FV-80 时 `AcePilot.drop` 释放、`AiContraptions.strip` 每 200 tick 摘掉本类放上去的 flap 实体；`DsNoxesSpar.readLabel` 对非战役 TAOV 船优先实时名。`TaovAiBridge.pooled` （1 s 刷新 listAvailableAI）：池中船体 FighterAirPilot 不运行、`DsRtbRefresh.begin` 拒绝。"RTB why" 增加 TAOV 蓝图名与 pooled 标记。test_campaign_ace 24 通过；acm a1a2/a3a4/integration/train/bench、rwr_sense 与基线一致（r2_decoys、rwr 调和需 Windows JDK）。
- 2026-10-25 用户 `ace_20261025_074941.ndjson` + `3c010812-latest.log`："FV80 蠢到爆，开始就直接撞地面，没攻击性；noxes 也不打机炮"。
  - 轨迹证据：ship 344 共 1760 行 / 293 个 tick → 每 tick 6 行（`onLevelTick` 对每个维度各跑一次，`VsPhysics.shipById` 跨维度都能找到船；其余 5 行 agl=1000、无对手）；对手距离 0 m、速度等于自身 → `CampaignPlayerShip` 把站在刚生成机体旁的玩家算作"在这艘船上"，王牌以自己为敌：0 次机动、0 次加力、0 次开炮；速度恒 47–48 m/s（TAOV 理想速度，noxes 程序默认 48）；生成后 0 速俯冲，243 m 高 12 s 落地（TAOV 飞控），22 s 后爬升恢复。
  - 修复（编译/运行待验）：`onLevelTick` 只在 `isShipInDimension` 的维度飞；`nearestFoe(..., self)` 排除自身；每 600 tick 经 `DsTaovTuneApply` 写速度 90 / 偏航 18 / 俯仰 10 旋钮；机动间隙"地形下限"：3 s 内将低于 35 m 且在下沉时加 (g+20) m/s² 上推并记事件。noxes 机炮：`AiNoseGun.ammoAvailable` 经新 `ai/AiGunStock`，TAOV AI 机体（有 AI_INFO 名）弹药箱为 0 时补到 16 发并记一行（推测原因，同直升机 fdaf6c45；日志可证）。test_campaign_ace 26 通过；ds_learning_b2_link 桩补 AiGunStock（Windows JDK，未跑）。
- 2026-10-25 用户 `ace_20261025_081605.ndjson` + 截图："没看出来王牌在哪里，noxes2 也没使用机炮"。
  - 轨迹证据：每 tick 1 行（维度修复生效）；速度 80–90 m/s（旋钮生效）；"对手 player" 全程 1–2 m 且随机体升降 → 玩家被 `/cai spawn` 生成的机体兜在机身上一路带飞（截图一即站在机上）；唯一一次眼镜蛇是对背上的玩家做的。生成后 0 速俯冲，第 6.4 s 地形下限（施力）被 TAOV 抵消，第 12 s 落地。日志无 "AI fighter nose gun" → noxes2 未走本模组机头炮（推测由 TAOV 驾驶）。
  - 修复（编译/运行待验）：`nearestFoe` 跳过站在自身船体 AABB(+4) 内的玩家；首次以 <20 m/s 飞行时水平弹射到 60 m/s；地形下限改为直接设速度（水平 ≥60 m/s、+12 m/s 爬升、机头抬 10°，每 10 tick 至多一次）。新 `ai/AiGunWhy`：每个 TAOV AI 航空器每 200 tick 经 AiGunStock 补空弹箱（不论谁驾驶），每 600 tick 记 "AI fighter guns: … flown by … gun stations … rounds … last miss"。test_campaign_ace 27 通过。
- 2026-10-25 用户："本来就是让 FV80 打 noxes2"；"敌机也抓的是 noxes2"（机动台回放里红色对手是背上的玩家）。我误把王牌对手做成了玩家。
  - 改动（编译/运行待验）：`AcePilot.rival` 每 20 tick 在 1500 格内找最近的 `DsNoxesSpar.rivals`（noxes2 / FOX2-2 / FOX3-2），有则以它为对手（机动、机炮、加力都对它），机动间隙由 `dogfight` 经 `TaovAirFlightBridge.tickTakeover` 自己驾驶：机头指向对手 + 速度×飞行时间（≤1.5 s）的提前点；90 m 内瞄其上方 40 m 交错不相撞；离地 <80 m 不下压；远时 110 m/s、近时对手速度 +20（60–110）。无对手时释放回 TAOV、找玩家。BvrAirGhost：无挂架的 "-2" 方在 2000 格内有王牌时由本模组战斗机 AI 驾驶（TAOV 不打同队 AI）。轨迹新增 "fl" 对手名，机动台红标与面板显示（模拟对手标 "noxes2（示意）"）。test_campaign_ace 28 通过。
- 2026-10-25 用户："noxes 用 cai spawn 刷出后几秒就消失"（未附日志）。上一份 77222b2c 中 08:16–08:18 三次 `/cai spawn` 后无 `[ship-remove]`、无 "RTB why" → 非本模组删除/返航，推测为 TAOV 回收进池（`AIPool.discard`，船体不删）。诊断（仅日志）：`CampaignBodies.noteTaovDestroy` 记录所有船的 TAOV 销毁类型；`blocksPoolDiscard` 对非战役船记 "TAOV takes ship N (蓝图) back into its pool: 原因 (via 调用栈)"，不改返回值。根因待新日志。
- 2026-10-25 用户 `3f74a002-latest.log`（构建 02585e87）："noxes 用 cai spawn 刷出几秒就消失"。
  - 证据：noxes2 344/345/156、noxes-FOX2-2 346/315 各在生成后约 9 s 出现 "RTB why … rounds 0, rack slots 0 (0 loaded) … age -1"（大脑方块驾驶），约 5 s 后 `DsRtbRefresh.retireOld` 删除并原地重生，循环；全程 0 次导弹发射；"AI fighter guns … gun stations 0"。FV-80 310 已 `engages ship 344/345/346 (noxes…)`，机炮 64→54 发，未中原因 "target 26 deg off the gun line (allowed 26)"。
  - 根因（代码可证）：8eb16ce7（10-18，ACM R2 物理武器）① `FighterAirPilot.refreshPhysicalStock` 改为每 tick 以挂架扫描覆盖 roundsLeft（以前初始满弹、发射后才更新），扫描为 0 的 noxes 首个 IF_AMMO 即 RTB → 删除循环；② `AiNoseGun` 只经 `DsMountedGuns`（RCWS / TAOV 炮站）开火，noxes 蓝图的机炮是 CBC `fixed_cannon_mount`+速射炮闩，炮站 0 → 弹药恒"无"，从此不开炮。noxes 挂架为何扫不到已装弹（蓝图里有 4 个 far_missile_1rack，07:29 曾发射）未查明——可能是世界内同名蓝图不同（skipExisting=17），留待查。
  - 修复（编译/运行待验，需 ACM R2 负责方复核）：`everArmed`——扫描从未见过装弹挂架时 roundsLeft 保持 ROUNDS（8eb16ce7 前行为），见过一次后按实数；`AiNoseGun` 对无炮站的 TAOV AI 蓝图船体（有 AI_INFO 名）恢复 8eb16ce7 前的弹丸机头炮（AP+flak 自动炮弹沿机头），玩家自建船仍守"无炮站不出弹"。test_campaign_ace 29、acm a1a2/integration/train 通过；test_acm_r2_mounted_guns 的"无炮站不出弹"断言对新 AiNoseGun 仍成立（未调 ammoAvailable 时 stationless=false；Windows JDK，未跑）。
- 2026-10-25 用户："那 4 个挂架是装饰，其发射导弹并不看挂架，是 AI 的虚空挂架"。即 noxes 设计为虚拟弹仓。8eb16ce7 删除了 FighterAirPilot 的虚拟导弹发射（BvrAirShot FAR/CLOSE 实体直接生成、BVR 6+2 / FOX2 6 预设、spendRound），改为只经 `DsFireGate.tryAirRackExact` 从实体挂架发射并每 tick 以扫描覆盖弹数。
  - 修复（编译/运行待验，需 ACM R2 负责方复核）：新 `ai/AiVirtualAam`（8eb16ce7 前 launch 原文搬出，删调试探针；锁定模式键保留原拼写 `弍`）；`flies()` = 船上实时 AI_INFO 名含 "noxes" 且非战役单位。FighterAirPilot：每 32 tick 判定 `virtualMag`；虚拟时按旧预设初始化/夹紧弹数、`refreshPhysicalStock` 直接返回、`launch` 先走 `AiVirtualAam.launch` + `spendRound`；其余船体仍为实体挂架。打光虚拟弹后照旧 RTB 刷新（原设计）。ACM 接管（tickAcm/tickJoint）路径未改。test_campaign_ace 30、acm integration/a1a2/a3a4/train 通过。
- Opus 10-25（用户："FV80 不要台词"）：删去 `AcePilot.radio` 与五组嘲讽台词（机动开始时的 "[无线电]" 聊天），机动/日志不变；战役王牌警报与"被击落"系统通告（`CampaignAce`，验收 1/4）保留。`test_campaign_ace` 41/41。编译待 Grok。
