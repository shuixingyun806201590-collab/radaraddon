# CZ-1 新机型接入战区争夺 + 第 4 波后「拦截敌方核弹机」支线（动画、UI、核警报）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（已推；纯规则 NukeMission / CampaignSite / CampaignSiege / pick 带桩编译运行过，其余 javac 语法检查；接线待 Grok 全量编译；运行待验）
- 来源：用户 10-25 "把这些都接进战区争夺……如果一个机型长时间没有合适目标……自行撤离 消失 替换成对地机型……核弹JH17是一个专门的支线任务 在第四波结束就会要求拦截地方核弹机……专门画动画和UI……核弹防空警报"；拍板：核弹打正在争夺的节点中心；核爆 = 本次争夺失败、PAC 晚一点重建（不留核污染）；第 4 波后打击区支线换成拦截；战役 rseji / rseji-AGM 也改新 AI。追加："据点300m附近有好几个音源的那种3D音效"、"核弹下落的22秒倒计时加上时钟的滴答滴答或者节拍器"、"剩下10秒就变成半秒一次"（沉闷版试过，用户要回第一版清脆音）
- 执行：Claude Opus 5.5 / 高（写卡人兼执行）；允许替代：无
- 准入：GA-1…GA-7、HA-1 已推
- 审查：Claude Fable 5.1 / 最高；专责验收：无
- 基线：`feat/arm-seeker@d4c35ae5` ｜分支名：`feat/arm-seeker` → `integrate-20261014`
- 部署：合并整合线后由 Grok 4.6 构建部署；**战役通道 9 → 10**，双端同 jar 全退再进
- 相关技术卡：[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)（持杆者租约：后写者接手，交还只认持杆者）；[GA-7](2026-10-25-ga1-ground-attack-ai.md)（过肩抛投、AiNukeTag.NODE）；[HA-1](2026-10-25-ha1-attack-helicopter-ai.md)
- 不许碰：机种下标 0–7 与其存档语义（只在末尾追加）、Registry ID、已有存档键（只加可选键）、`CampaignNuke`（玩家核弹仍走它）、`AiHeliGunLegacy` / `AiHeliAgmLegacy` / `DsFireGateLegacy`、主通道协议

## 1 目标与玩家可见结果
- 争夺波次里出现 jh17（火箭吊舱）、jh17-s25、rseji-rk、rseji-aa、低空高阻弹（jh17-bomb / noxes-bomb 交替）、JDAM 抛投（jh17-jdam / noxes-jdam），连同原 rseji / rseji-AGM 都由新 AI 驾驶，只打据点 3 km 内非豁免玩家（步行）和玩家载具。
- 补位按现有目标挑机种：天上有玩家载具 → 战斗机优先；只有地面/海面目标 → 对地机型；都没有 → 原规则（冷却先好）。撤离规则不变（到达后 3 分钟无目标返航，冷却减半）；新 AI 自己有目标也算"有目标"。
- 第 4 波守住：全区广播"敌方核弹机来袭"，开场过场 + 据点周围 5 座 3D 防空警报 + 顶部拦截面板 + 屏幕边缘标记。jh17-nuke 从 6 km 外进场（血量 ×1.5），新 AI 低空突防、过肩抛投据点中心。
  - 投弹前击落 → 击落过场、警报收尾、8000 券按坚守时长分、击落者赏金 ×3，60 s（快速 10 s）后第 5 波。
  - 投下后 22 s 倒计时：时钟滴答每秒一下，最后 10 s 每半秒一下；倒计时圆盘随每下脉冲。核弹 60 s 内没炸（被打掉 / 哑弹）也算成功。
  - 核爆 → 失败过场、本次争夺失败，PAC 15 分钟（快速 90 s）后重建，不走 CampaignNuke、不留核污染区。
  - 10 分钟没投弹 → 撤离，无奖励。
- 本机演示：`/nukehud demo|fail|win|stop`。

## 2 已证事实
- 【源码】撤离换机：`CampaignFront.slots()` + `SiegeSlot.arrivedAt/lastTarget`；补位 `pick()` 原只按冷却。
- 【源码】新 AI 原拒飞战役单位：`TacDriver.eligible`（`CampaignBodies.member`）；战役每 tick `holdsPilot` 用 CAMPAIGN 持杆；`CampaignEvents.joined` 开火检查对战役宿主船的弹按 `permits` 拦截并扣 ammo。
- 【源码】`FighterAirPilot.tick` 首行 `TacRoster.flies` 让位；`BvrAirPilot.tick` 首行 `CampaignBodies.holdsPilot` 让位。
- 【源码】`CampaignKillPacket` 等战役包在独立通道 `radaraddon:campaign`（VERSION 字符串），主通道不动。
- 【源码】GA-7 的 `AiNukeTag.NODE` 原走 `CampaignNuke.strike`（永久核毁）——与用户"晚一点重建"冲突。
- 【探查】快照来袭代码 8/9/10 = 运输/编队/护航，与新机种下标 8+ 冲突 → 特殊代码移到 100–103。
- 【资源】音源 Wikimedia Commons `Civil-defense-siren-waver.ogg`（Techtonic，公有领域），见 `sounds/ATTRIBUTION.txt`。

## 3 做法（定死）
1. **机种表**（`CampaignSiege`，只追加）：TYPES 14；8 jh17、9 jh17-s25、10 rseji-rk、11 rseji-aa、12 bomb（`BLUEPRINT_ALT` noxes-bomb，按 contact 奇偶）、13 JDAM；`BOMBER_SLOT`、`ROLE`（AIR / GROUND）、`newAi(type)` = 2、3、≥8。
2. **按目标补位**：`CampaignFront.roles()`（3 km 内玩家：空中载具 → AIR，步行/地面/海面 → GROUND）；`fit(t,roles)`：专打该类 2、兼打 1（rseji-aa）、无关 0；`pick()` 先比 fit 再比冷却。
3. **新 AI 驾驶战役机体**（顶层 `campaign/CampaignAiPilots`）：`CampaignBodies.update` 每 tick 调 `tick()`：该据点新 AI 机种（或核弹机，状态 INBOUND–TOSS、或 AWAY 且 AI 还在飞）且活着、非壳、非坠落、非暂停、非 RETURN → `GaDriver.adopt(loadout)` / `HeliDriver.adopt(kind)`（跳过 `eligible` 的战役拒绝，其余规则照旧；`ADOPTED` 集合，名单扫描不碰）；核弹机再 `GaDriver.nukeAt(节点中心)`。否则 `release` → `disown`。
   - 让位：`holdsPilot` 对 flown 返回 true（旧脑停），`update` 不再持杆；虚化前、`CampaignWreck.start`（坠落前）先 release。
   - 目标：`GaSense.scan` / `HeliSense.air` 对 flown 船用 `legalShip` / `legalPlayer`（非豁免玩家及其载具、据点 3 km 内），不走 IFF。
   - 开火：`CampaignEvents.joined` 对 flown 宿主直接放行（不扣战役弹药）。
   - 无目标计时：`slots()` 认 `CampaignAiPilots.hasTarget`。
   - 采纳的核弹机投完后 `gone()`：交还 + `letGo`，不删船（战役自己 egress → vanish）。
4. **支线**（纯规则顶层 `NukeMission`，无 MC 类型）：状态 NONE/INBOUND/RUNIN/TOSS/AWAY/DONE/FAILED；`step()` 每秒；`waveCleared` wave==4 → `nukeStart`，其余波照旧 `spawnSide`；`side()` 交给 `nukeSide`；`fail()` 在 FAILED 时用 `NukeMission.repair`；`startWave` / `repaired` 清状态。`TaovNukeStrike` 的 aiNode 分支改调 `CampaignFront.nukeHit`。奖励 `pay(...,"nuke")` 用独立奖励 id；`CampaignRewards` 核弹机赏金 ×3；`mustBeReal` 含核弹机。
5. **存档**：`CampaignSite` 可选键 `nukeState/nukeUnit/nukeStart/nukeImpact/nukeVirtual/nukeWon`（NONE 时不写；未知值丢任务不丢据点）。
6. **网络**：战役通道 VERSION "10"；快照 site 加 `nk{s,won,t,up,p,d,agl,eta,impact}`，来袭代码 103 = 核弹机。
7. **客户端**（全部顶层类）：`NukeIntercept`（快照 → 状态、过场触发、时钟滴答、演示命令）、`NukeInterceptHud`（overlay `campaign_nuke`，contest 与 kill 之间）+ `NukeInterceptHudLate`、`NukeInterceptCut`（开场两镜一硬切 / 击落一镜到底 / 坠落特写 + 核爆 + 重建横幅）、`NukeSirenSound` + `NukeSirenTower`（5 塔 LINEAR、固定听距 1500、起转 → 循环 → 收尾，错开 0–1.15 s + 传播延迟、音高 0.985–1.015、塔位按据点 id 旋转）。`CampaignFrontHud` 喂数据、让出顶部中央、核爆失败不放通用失守过场；登出清理。ContestHud 若干绘制辅助改为包内可见。
8. **声音**：`nuke_siren_start/loop/end`（13.85 s / 49.75 s 切，−16 LUFS 单声道，stream）、`nuke_fall_tick/tock`（自合成机械钟擒纵声）；字幕 zh_cn / en_us。
- 明确不做：护航机；核弹实体的专门拦截判定（以 60 s 未爆为准）；新机种在非争夺战役中的行为。

## 4 验收（不许删改）
- `python tools/ai/test_campaign_nuke_mission.py`：状态机全分支（虚拟抵近自动投弹、击落、同秒投弹+击落、超时、真弹 60 s 未爆算成功、虚拟弹到时失败、终态不变）、存档往返与旧档、机种表只追加、按目标补位（只有地面 → 不出战斗机；空中 → 战斗机先于 rseji-aa；无目标 → 原规则）、接线、快照、客户端、音效时长 → 全过。
- 回归：test_campaign_capture / kill_hud / threat_hud / contest_hud / campaign_nuke / campaign_ace / campaign_air_defence / campaign_pool_guard / ga_planner / heli_planner / tac_planner / ai_legacy_restore → 全过（被本卡改动语义的旧断言已同步改写，见第 6 段）。
- 游戏内（交整合卡）：
  1. `/campaign capture start` + `fast`：空中无玩家时战斗机撤离后补上对地机型，由新 AI 飞（`/radar_ai` 状态可见），打步行玩家与地面载具，不打战役单位。
  2. 有玩家驾机升空 → 战斗机优先补位。
  3. 第 4 波 `next` → 开场过场、5 塔警报有方位感、顶部面板、边缘标记；核弹机由新 AI 低空突防。
  4. 击落 → 击落过场、警报收尾、奖励、第 5 波。
  5. 不拦 → 过肩抛投、22 s 滴答（最后 10 s 半秒）、核爆、失败过场、PAC 90 s（快速）后重建、地图上无核污染区。
  6. EO 吊舱全屏下仍见拦截 HUD；登出后无残留警报。

## 5 自检
- [x] 已推送，提交号：`d68d10c0`（feat/arm-seeker，已快进 integrate-20261014）
- [ ] 编译通过：本机无 MC 依赖，只做 javac 语法检查 + 纯规则带桩编译；**全量编译待 Grok**
- [x] 相关测试全跑，见第 6 段
- [x] 新增静态状态：`CampaignAiPilots.FLOWN` 停服清（ServerStoppedEvent）；`GaDriver/HeliDriver.ADOPTED` 停服清；客户端登出清
- [x] 协议 / 存档键：战役通道 9 → 10；CampaignSite 加可选键；Registry 新增 5 个 SoundEvent（不改旧 ID）
- [x] 顶层类：新类无嵌套类型（测试检查）

## 6 结果（执行者填）
- 编译：纯规则类带桩 javac 编译并运行通过；其余文件 javac 语法检查无语法错（缺 MC 符号）。**全量编译待验**。
- 测试：test_campaign_nuke_mission 76/76；capture 113/113；contest_hud、kill_hud、threat_hud、campaign_nuke 22、campaign_ace 41、air_defence 60、pool_guard、ga_planner 190、heli_planner 68、tac_planner 60、ai_legacy_restore 37、campaign_shell 62、campaign_vehicles 77 等全过。旧断言改写：capture（冷却/开放波次数组、pick、mustBeReal、通道 10）、kill_hud / threat_hud（通道 10）、contest_hud（波次条也让给核弹面板）、campaign_ace（赏金表达式）、ga_planner（NODE 改道 nukeHit）。
- 本机不能跑、与本卡无关：test_acm_r2_mounted_guns（Windows 路径）、test_naval_gun_fixes（需进游戏）、test_munition_client_fx / test_rcws_world_aim（在基线 `d4c35ae5` 上同样失败）。
- 运行待验：第 4 段游戏内 1–6 全部。
- 预览：`docs/ai/previews/campaign-nuke-intercept.html`（警报音以 `__SIREN_B64__` 占位，发布版注入）。
- 10-25 补修“据点周围听不到警报”：客户端可听距离 = max(音量,1) × sounds.json `attenuation_distance`（缺省 16 格），`registerFixed` 1500 只管服务端广播范围；塔在 270–335 m 外 → 三条警报加 `attenuation_distance: 1200`，音量源 WEATHER → AMBIENT。nuke_mission 测试 80/80（含塔距×2 断言）。运行待验：据点中心能听到 5 座塔，约 1 km 渐弱。
- 10-25 晚 [FIN-1](2026-10-25-fin1-nuke-clock-command-cleanup.md)：实测投弹到爆约 295 tick，`TOF` 22 s → 15 s，倒计时从真实投弹 tick 起算；第 4 段第 5 条的“22 s”按用户“差了7秒”改为 15 s 验；`/nukehud` 演示已删，改用真实第 4 波验证。

## 7 风险与未知
- 远处核弹机在未加载区块只能虚拟飞行；1.5 km 内仍虚拟按已投弹处理（玩家在节点时它会在 spawnRange 内成真船）。
- 采纳时机：成船后第一 tick 才 adopt；TAOV 原生 AI 在这一 tick 内可能动一下杆（租约后写者接手）。
- `CampaignShell` 壳状态（远距静态）不交新 AI，进入真船距离后才驾驶。
- 过场客户端依赖相机 API（`Camera.getLookVector/getUpVector/getLeftVector`）与 `GuiGraphics.enableScissor`，全量编译时核对。
- 流式 ogg 循环（`nuke_siren_loop`）在 MC 里接缝可能有极短停顿。

## 8 审查结论（审查者填）
