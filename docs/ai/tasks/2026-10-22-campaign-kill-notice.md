# KH-01 战役击杀提示实测（进游戏验收）

> 给执行者：这张卡就是你的提示词。代码已写完，本卡只做编译、进游戏验证和截图；发现问题记录现象和日志，不要改设计。第 4 段验收不许删改。

- 状态：草稿
- 来源：用户 10-22（"击杀提示……动画和警示差不多，总体和战雷'摧毁敌方单位'差不多"，预览第 8、9 版定稿，后加战列舰）
- 执行：Grok 4.7 / xhigh；允许替代：无
- 准入：执行者必须能本机 `reobfJar --offline` 并进游戏（隔离/复制实例，不碰三个整合包）
- 审查：Claude Opus 5.5 / 高；专责验收：无
- 基线：`feat/arm-seeker`（本卡提交）｜分支名：`feat/arm-seeker`
- 部署：本卡不部署 ｜ 合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查，无
- 不许碰：Registry ID、存档键；战役通道已从 7 升到 8（新增消息 2），双端必须同 jar

## 1 目标与玩家可见结果
战役单位被击毁时，每个造成过伤害的在线玩家在屏幕上方（有据点面板时排在它下方）看到一条白色提示（用户 10-22 改：上方、白色）：左边是该单位剪影的毁伤动画，右边"摧毁敌方单位"（伤害份额最高者）或"协助摧毁"（其他人），下一行单位名和本人实得奖励计数。8 秒内连续摧毁出现"双杀/三杀"角标。非战役的 TAOV 敌方 AI 被击毁（NO_MASS）同样提示，按载具类型显示单位名、无奖励行（用户 10-22："击杀提示还是没有"）。预览：`docs/ai/previews/campaign-kill-notice.html`（浏览器直接打开）。

## 2 已证事实
- 结算唯一入口 `CampaignCombat.damage` → `CampaignRewards.destroyed(l,d,u)`；`u.settled` 保证只结算一次，提示随结算发出，奖励份额与 `d.rewards` 写入的数字相同。
- 动画由 `client/KillFx` 用 `ThreatCanvas` 画；`ThreatCanvas` 新增 `clipRect`（屏幕空间凸多边形裁剪，随 push/pop 嵌套）和 `fillA`，威胁警示不使用二者，行为不变。
- 战列舰动画只在 SHIP 单位蓝图名含 `battleship` 或 `战列` 时使用，其余舰船用普通舰船动画（`CampaignKillPacket.visual`）。
- 桩编译测试 `python tools/ai/test_campaign_kill_hud.py` 全过（六种动画 × 击杀/协助，0–4.4 s 每 25 ms 一帧，无 NaN、pose/scissor 平衡）。

## 3 设计
服务端 `CampaignKillPacket`（kind, visual, assist, money, rp）→ 客户端 `CampaignKillHud.accept`；覆盖层 `campaign_kill`（`registerAboveAll`），F1 隐藏、退出世界清空。最多 4 条，新的在上，旧的缩小下移。

## 4 验收（不许删改）
1. 编译：`reobfJar --offline` 通过（含 sealCores）；日志无 `CampaignKill`/`KillFx` 相关异常。
2. 单人击落一架战役战斗机：出现"摧毁敌方单位 / 敌方战斗机 / +180 券 +10 研发点"（按当前配置），战斗机先撒红外弹、导弹 1.15 秒命中、断翼滚转下坠；截图或录像。
3. 分别击毁轰炸机、武装直升机、舰船、地面部件（任一 PAC/雷达/T-72）：各自动画与预览一致，动画到淡出前一直在动。
4. 两人打同一目标：伤害多者"摧毁"，另一人"协助摧毁"，两人奖励数字之和等于该单位奖励。
5. 8 秒内连续击毁两架：第二条带"双杀"；超过 8 秒不带。
6. 一次击毁 5 个以上（如核弹/殉爆）：屏幕最多 4 条，无报错，帧率无明显下降（记录 F3 帧数前后）。
7. F1 时不显示；退出重进世界后无残留提示。
8. 威胁警示（右侧三角）外观与之前一致。
9. 回归：`test_campaign_kill_hud.py`、`test_campaign_threat_hud.py`、`test_campaign_cookoff.py`、`test_campaign_capture.py` 全过。

## 5 自检
- [ ] 已推送（若有日志/截图提交），提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 第 4 段逐条结果（通过/失败/现象），附截图

## 7 风险与猜测
- Minecraft 字体中文字宽与预览不同，标题与奖励行的间距可能需要微调（只记录，不改）。

## 8 未定根因：新刷战斗机约 5 秒被删（10-22 日志 fc271a06，构建 3da837f6）
- 现象：战役机体 119/120 和 TAOV 自刷 123/124 在 `spawn … mass 53044` 后约 4.6–5.5 s 出现 VS "physics frame update … does not exist"，无任何本模组日志（无 `TAOV pooled`）；战役 10 s 后报 `lost ship … while LIVE`。
- 已排除：上一份日志（bd5496b9）同型战斗机未消失；两构建间源码差只有击杀提示/KillFeed（只读）、视角（客户端）、虚拟船探针（不碰实体船），均无删船路径。
- 新证据手段：`MixinQueryableShipDataRemoveSafe` 在服务端每次删船打印 `[ship-remove] id=… by <调用栈前 8 帧>`（每会话最多 96 行）。下一份日志按 id 搜它即可定位删除方。
- 不要据此猜 TAOV 低质量自毁（NO_MASS 要 120 tick 后才 discard，时间对不上）。

## 9 坦克击杀动画（10-22 用户追加）
- 视觉 6 = 坦克：攻顶导弹命中炮塔 → 舱口窜火 → 弹药殉爆掀飞炮塔（翻转后炮管朝天落在车旁）→ 座圈喷火柱 → 车体燃烧冒烟、零星殉爆。预览按钮“坦克”。
- 战役 T-72 / 道尔 / 猎豹（履带炮塔车）都用它；TAOV AI 类型或名字含 tank / t-72 / 坦克 也用它。旧客户端收到 6 会画成地面单位，不崩。
- 验收追加：击毁一辆战役 T-72，动画与预览一致；名称“敌方坦克”。

## 10 玩家挂架弹击落无提示（10-22 用户复报）
- b5ce6438 只按 `attackerShipId` 找船员，无效：玩家挂架弹只带 `launch_ship`（无 `radaraddon_host_ship`、无玩家 owner），该值恒为 0。
- 改为旁路：`ShipDamageEvents.noteLaunch` 记"最近 2 s 打中该船的发射船"，破坏任务提交时记下发射船；`CampaignCombat.crew(l,攻击船,目标,tick)` 先按攻击船再按发射船找船员。`attackerShipId` 语义不变（保险依赖）。
- 状态：编译/脚本测试通过，运行待验；需部署后击落战斗机并给 latest.log。
