# CA-1 控制区地面防空导弹打玩家飞机没伤害

- 状态：待审（根因已证；修复是已在整合线的 BLAST-3，本卡不改游戏代码；替身过，游戏待验）
- 来源：紧急 bug，用户 10-28："控制区内的地面防空的导弹都没有伤害 不知道为什么"
- 执行：Claude Opus 5.5（本会话）；审查：GPT 或 Fable（不是本会话）
- 基线：`integrate-20261014@bf51ea7c`（含 FF-1）｜分支：`fix/campaign-aa-damage`
- 部署：本卡不部署，不合整合线（用户等履带做完统一合线）
- 相关：[本卡经验](../../../工作经验/lessons/aadmg.md)、[MF-1 经验](../../../工作经验/lessons/ai-missile-fuze-hull.md)、[BLAST-3](2026-10-27-blast3-exact-destruction-scheduler.md)、[爆炸晚到](../../../工作经验/lessons/destruction-queue-latency.md)
- 交叉：FF-1（AI 打友军）已合进基线 `bf51ea7c`，只动了 AI 侧和性能文件，没碰这条伤害链。本卡没改敌我判断或任何游戏代码，无冲突

## 1 目标
道尔 / 节点 PAC 的导弹在玩家飞机上起爆后，飞机马上掉块。

## 2 已证事实
**伤害怎么落到玩家飞机上**（虚拟和实体两种状态的地面单位都走同一条路）
1. 发射：道尔 `CampaignVehicles.launch` 和 PAC `CampaignBases` 都生成 `FleetCruisemissileEntity`（9M96 / PAC-2 / PAC-3），`target_ship` 填玩家的船。`CampaignCombat.adopt` 把它变成逻辑弹 `CampaignShot`，弹壳实体不进世界。
2. 引信：`CampaignCombat.step` 的船体分支（MF-1）在船体上起爆，爆点在外壳外 0.5 格，然后 `impact → worldImpact → NavalWarhead.explode`。
3. 弹头：`NavalWarhead.findAir` 把飞机认作空中目标后用 VLS 威力 22。接着 `WeaponDestruction.withEntityDamage` 做两件事：机上乘员的伤害由 `WeaponEntityBlast` 当场结算；拆块交给 `WeaponDestructionService` 排队。
4. 两类目标走不同通道：
   - TAOV AI 目标另有 `AiCombatMass.onPercent`，当场扣血条百分比。
   - 玩家载具没有血条通道，**唯一的伤害就是排队拆块**。所以 AI 照样被打掉，只有玩家飞机“没伤害”。
5. 用户在跑的包是 0.1.4 @ `705981b7`（deploy-log 10-27 20:19）。`git merge-base --is-ancestor 41b672ac 705981b7` 返回假：包里**没有 BLAST-3**，调度还是旧的。
6. 用户 10-27 的 latest.log（证据在 BLAST-3 卡第 2 段）：
   - 新爆炸要等 2668–9351 tick 才结算；
   - 旧爆炸最多晚了 281 万 tick，积压跟着存档一起留下；
   - 全部按 128 射线地板执行。
7. 旧调度的两个毛病，都已由测试复现：
   - 新任务排在积压后面，要等很久；
   - 区块等租约时，租约每 40 tick 过期，等不到下一圈。积压超过 320 个后，等区块的任务永远做不完。

   喷气机每 tick 飞 5–10 格，爆点很快离开玩家的加载范围，于是这发导弹的拆块任务**永远不结算**。

**排除的方向**
- 引信几何：`probe_campaign_aa_fuze.py` 照搬 MF-1 原行，测了以下条件，都在船壳上起爆：
  - 喷气机 4/8/12 格每 tick，导弹 6.5 和 10；
  - 迎头、横穿、尾追、斜切、爬升；
  - 偏 0–4 格，10 个相位；
  - VS 位姿取本 tick 前或后。

  结果：3062 次 4 格内通过，其中 1096 次穿过船体，**漏炸 0 次**，爆点离船最多 0.5 格。“改成船体相对路径 + 全程取样”的改动做过一版，因为没有证据支持已撤回。
- 威力：飞机低于 y=81 或飞得慢时，`DsContactKind` 判成 SHIP，弹头只有本身的 5–8 威力。替身里威力 5 也能在同一机身上拆掉 22/89 块，所以不会造成“完全没伤害”。
- 敌我和 owner：战役弹没有 owner。`isOwnShipBlast` 只认发射舰，launch=0。爆炸开始事件只有本模组的自舰保护在监听，不会否决这发。
- 破坏服务对战役弹壳没有特殊过滤：`level.getEntity` 返回 null 的情况和普通导弹销毁后一样。

## 3 设计
- 不改游戏代码。修复就是整合线上已有的 BLAST-3（`41b672ac`/`63f014a6`），加上 BLAST-5/6。用户下次用整合线出的包，这个问题就解决。
- 新增 `tools/ai/test_campaign_aa_damage.py`，在生产 `WeaponDestructionService`/`DestructionJob` 上复现。夹具复用 BLAST-3 的队列和租约替身，另加一架船体域里的喷气机；船体索引按世界包围盒返回这架飞机。
- 新增 `tools/ai/probe_campaign_aa_fuze.py`，记录已排除的引信假设，以后没有新证据不重试。
- 明确不做：
  - 不改引信、威力、敌我判断；
  - 不给玩家船加 AiCombatMass 式的血条百分比（那是平衡改动，要用户定）；
  - 不加破坏预算。

## 4 验收
- `python tools/ai/test_campaign_aa_damage.py`，威力 22 在外壳外 0.5 格起爆，2 ms 预算：
  - quiet（无积压，正常预算）：当前码 ≤60 tick 掉块；部署包也要通过，用来证明机身和弹头本身没问题；
  - backlog（存档积压 2000 个）：当前码 ≤120 tick 掉块；部署包 `705981b7` 必须失败；
  - flown（积压 400 个，飞机飞走，爆点区块 20 tick 后卸载）：当前码能结算；部署包必须失败（永远不结算）。
- `python tools/ai/probe_campaign_aa_fuze.py`：MF-1 引信 0 漏炸。
- 回归：`test_ai_missile_fuze`、`test_campaign_threat_hud`、`test_campaign_vehicles`、`test_weapon_destruction_commit`、`test_weapon_destruction_backlog`。
- 游戏内（整合线出包后）：
  - 在控制区被道尔或 PAC 打中，飞机几秒内掉块；
  - 日志 `[weapon-destruction] blast … ships=[玩家船] shipBroken>0 ticks=` 几十到几百；
  - 不该再出现上万 tick 的结算。

## 5 自检
- [x] 已推送 `fix/campaign-aa-damage`（分支头即本卡提交）
- [x] 游戏代码未改 → 不跑 Forge 编译和 reobfJar（AGENTS：仅文档/工具改动不构建游戏 jar）
- [x] 回归测试在部署包代码上失败（第 6 段）
- [x] 协议、存档键、注册 ID、SavedData：未改

## 6 结果
- 测试通过（当前整合线 `bf51ea7c`，连跑 3 次）：
  - quiet 6–9 tick 掉块；
  - backlog 16–24 tick；
  - flown 8–11 tick。
- 部署包 `705981b7`（同一夹具）：
  - quiet 8–9 tick；
  - backlog 272–280 tick，超过 120，失败；
  - flown 永远不结算，失败。
- 2 ms 预算是按墙钟算的，所以 quiet 改用正常预算，否则部署包会在 51–65 tick 间抖。
- 同一夹具跑 BLAST-3 原测试：部署包上 11 发齐射要 2768 tick。
- probe：3062/1096/0 漏炸。
- 回归：`ai_missile_fuze` 11、`campaign_vehicles` 77、`campaign_threat_hud`、`weapon_destruction_commit` 42、`weapon_destruction_backlog` 全部通过。
- 编译：游戏代码未改，不涉及。运行：待验，要等整合线出包。

## 7 风险与未知
- 替身方块比真实飞机材料软，掉块数量不代表游戏里的数值；这里只比较结算时间。
- 用户的存档积压有多大，要看新日志才知道。BLAST-3 会让旧任务在后台做完，第一次进存档时可能还会慢一阵。
- 乘员伤害照原版爆炸规则算，要看暴露程度：封闭座舱里的人只受很少伤害。这是原设计，没改。
- 用户这句话也可以理解成“玩家的导弹打地面防空没伤害”。按派单理解为前者；如果用户指的是后者，要另查 `CampaignProtection.explosion` / `CampaignCollision`。

## 8 审查结论
（审查者填）
