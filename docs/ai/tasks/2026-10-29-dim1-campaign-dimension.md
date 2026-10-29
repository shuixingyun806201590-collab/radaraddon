# DIM-1 战役/打包 AI（CH-53）不得出现在非主世界

- 状态：待审（编译仅替身/语法；运行待验）
- 来源：紧急 bug。用户 10-29 09:36 截图："我们的ch53ai直升机刷在了不该出现的工业区维度"（`radaraddon:industry` 白地黑缝、头顶 "CH-53 运输直升机 / 海盗"，TPS 20）
- 执行：Claude（本会话）；审查：按 [REVIEW](../REVIEW.md) 另派，不是本会话
- 基线：`origin/integrate-20261014@7edba87d` ｜分支名：`fix/campaign-dim`
- 部署：本卡不部署、不构建发布 jar
- 相关技术卡：TK-006（池船体）；经验 [跨维度删船](../../../工作经验/lessons/ship-dimension.md)、[船主](../../../工作经验/lessons/campaign-hull-owner.md)、[互不删怪](../../../工作经验/lessons/taov-campaign-separation.md)
- 不许碰：Registry ID、NBT 键、SavedData 格式（本卡未加键）、TAOV 刷怪器/玩家自放 AI、IndustryOps 清理语义

## 1 目标与玩家可见结果
战役/控制区单位（含 ch53、ch53-2 运输机）只在主世界生成、被认领、被我们驾驶。别的维度里出现的战役船体：我们放手（撤程序/驾驶员/slug）并交还 TAOV 池（TAOV 自己的回收，不删 VS 船），单位回虚拟层稍后在主世界重刷。每次发生写一条有节流的 `[DIM-1]` 日志。

## 2 已证事实（文件:行号，均为基线行号）
**确认（源码可证的缺陷）**
1. VS 船号全局：`VsPhysics.shipById(level,id)`（VsPhysics.java:85-87）→ `VS2ReflectionHelper.getShipById`（:2121-2128）不按维度过滤；`allShips(level)` 同理（[ship-dimension](../../../工作经验/lessons/ship-dimension.md)、[campaign-ace 卡](2026-10-25-campaign-ace.md):74 "VsPhysics.shipById 跨维度都能找到船"）。
2. 战役全程对维度失明：CampaignBodies 的 schedule（:224 起，含 MATERIALIZING 时 `allShips`+`matches` 认船）、`bind`（:489，写 AI_INFO/slug/程序）、`update`（:414，飞控/CampaignAiPilots/直升机悬停）、`reconcile`（:398，会 `deleteShipById`）、CampaignShell.tick（:132-144 每 tick `teleportKinematic`）都只用 `server.overworld()` 查船，无一处核对维度。对照：TacDriver:48、GaDriver:61、HeliDriver（adopt 与每 tick）、AcePilot:156 都已核 `isShipInDimension`。⇒ 只要一条战役船体处在别的维度，战役就会认领、改名、驾驶它——与截图"战役 CH-53 在工业维飞"一致。
3. 战役刷出不控制 TAOV 用哪条池船：`materialize`（:444-475）调 `TaovAISpawningUtils.spawnVehicleFromUnit(template,pos,overworld,bb)`；`TaovAiBridge.ensurePoolSlot`（:256-272）只保证主世界"有"一条空池船，不保证 TAOV 选它。我们自己的竞技场刷出（TaovAiBridge.spawn :206-218、:391 注释"修复池船 claim 仍在主世界的问题"）证明 TAOV 池刷出保持池船原维度，需按 `dimensionOf` 挑池船再强制传送；战役路径没有这一步。
4. `VS2ShipOps.teleportKinematic`（:394-427）把**调用方 level** 的 VS 维度 id 写进传送数据（注释却写"in the ship's own dimension"）：level 与船维度不同就走 VS 跨维分支。
5. 工业维：VS 组船被拦（MixinShipAssemblyKtIndustry / ShipCreatorItem / ShipAssemblerItem），有玩家时 `IndustryOps.dropShips`（:345）每秒删本维 VS 船。

**推测（船如何进入工业维，未能离线区分）**
- S1：TAOV 池里有工业维的池船，被战役刷出复用（事实 3）。疑点：工业维禁组船，池船如何建在那里需 TAOV 0.7.21 反编译确认（本机无 TAOV jar，libs/ 不在仓库）。
- S2：某个按 level 每 tick 摆位的调用方用工业维 level 传送了战役船（事实 4）。现有调用方均已有维度核对（宽松：未知=同维），战役用主世界 level；未找到具体调用点。
- S3：并非真在工业维——VS 把主世界船同步给了工业维玩家（客户端幽灵）。无证据，未找到相关 mixin。
- 矛盾点：若是真实 VS 船，dropShips 应在 1 秒内删掉；若截图里它持续存在，要么删除失败/战役反复重刷（S1 循环），要么是 S3。下次日志可区分（见第 6 段）。

## 3 设计（已实现）
- 新顶层纯类 `vs2/ShipDimGuard`：`norm`（VS id `minecraft:dimension:x`、注册键、`ResourceKey[...]` 文本统一）、`foreign(shipDim,levelDim)`（**两边都已知且不同才算异维**；未知不算，反射失败不会把所有战役船赶走）、`note(id,source,now)`（每船每来源 60 s 一条日志）。
- `VsPhysics.shipDimension(ship)` / `levelDimension(level)` / `knownElsewhere(level,ship)`（VS 业务走 VsPhysics）。
- CampaignBodies：
  - `schedule` 首先 `exiles`：活着且非虚拟的单位，其船体已知在别的维度 → `exile`；死亡/虚拟单位只忘记船号（CZ-2：不删别人可能在用的船）。
  - `exile`：`[DIM-1]` 日志 → `CampaignAiPilots.release` + `release`（DeadlyStrike 程序、远距票、slug 改回 `ai_<id>`）→ 船带我们的 team/slug 才 `giveBack` → `revert` 回虚拟，`diagnostic=hull_other_dimension`，按刷出失败退避。
  - `giveBack`：有玩家在船上或船所在 level 未知就原地不动（写日志）；否则 `TEARDOWN` 下 `AiCombatMass.discardAi`（TAOV 池回收，与 virtualize 同路径），**不 deleteShip**。
  - `bind` 开头：船已知在别的维度 → `exile(...,"bind")` 返回 false（不写 AI_INFO/slug/程序）。
  - `update`、`CampaignShell.tick`：船已知在别的维度当 tick 不驾驶、不摆位（下一次 schedule 放手）。
  - MATERIALIZING 认船、`reconcile` 候选扫描跳过异维船；`reconcile` 遇异维船走 `exile`，不删。
  - `sweepForeign`（每 600 战役 tick）：slug 为 `ai_campaign_*`、无单位持有、已知在别的维度的残留船 → `release` + `giveBack`。只认我们的 slug，玩家刷怪器放的 AI 不动。
- `VS2ShipOps.teleportKinematic`：船已知在别的维度则拒绝并写 `[DIM-1] kinematic pose refused`（附调用方帧）。所有调用方（CampaignShell、AcePilot、HeliPilot）都是同维摆位，堵住 S2。
- 存档/网络：无改动；无新命令。
- 明确不做：不改 TAOV 刷怪器/自然生成（ch53 在 bundled.json 是 weight 0，TAOV 不会自然刷）；不拦玩家自放 AI；不改 IndustryOps；不做"按维度挑池船"的刷出（需 TAOV 反编译确认 `spawnVehicleFromUnit` 内部，见第 7 段）。

## 4 验收（不许删改）
- `python tools/ai/test_campaign_dimension.py` 全 PASS：真 ShipDimGuard 13 例 + 3 变异；真 VsPhysics 三个方法原文配替身 Level/船 10 例 + 1 变异；改动文件 javac 语法解析；22 条源码契约 + 4 个契约变异。
- 回归：该测试在基线上失败（基线无 ShipDimGuard / 无 exiles）。
- 旧测试不新增失败：`test_campaign_hull_claims`（契约改为允许 `exiles` 先于 `reclaimHulls`）、`test_campaign_pool_guard`、`test_campaign_shell`、`test_campaign_arrival`、`test_campaign_ace`；全量 tools/ai 196 个：本分支 132 过 / 64 失败，这 64 个在基线 worktree 上同样失败（多为本机缺 libs/gradle），无新增失败。
- 游戏内（待验，见第 6 段步骤）：工业维不再出现战役 CH-53；出现即有 `[DIM-1]` 日志且该船被交还 TAOV、单位回虚拟；主世界战役运输机照常刷出被击落；玩家在工业维/别的维度自放的 TAOV AI 不受影响。

## 5 自检
- [x] 已推送 `fix/campaign-dim`（提交号见交接/最终报告）
- [ ] gradle compileJava：本机无 libs/ 与 gradle 缓存，**未编译**；只做替身编译 + 语法解析
- [x] 相关测试全跑（第 4 段）；`test_taov_campaign_separation` 1 项失败在基线即存在（`touch(ours=false)`），非本卡引入
- [x] 回归测试在旧代码失败（基线 worktree：FAILED 26，切不出 VsPhysics 三方法、22 条契约全 FAIL）
- [x] 无吞异常（反射失败=未知=不处理，日志可见）；`ShipDimGuard.LAST` 仅日志节流，≤256 条自动清空
- [x] 协议/存档键/注册 ID 未改

## 6 结果与实机验收
- 编译通过：仅替身（ShipDimGuard 全编译；VsPhysics 新方法抽出编译）；其余改动文件 javac 语法通过。**gradle 未编译，运行待验。**
- 实机步骤（双端同 jar）：
  1. 开战役，靠近据点等运输机刷出；`/campaign debug` 看运输机 LIVE；日志 `Campaign unit … is real: ship N`。
  2. 进工业维停留 2 分钟，再回主世界；工业维不应见到战役机。
  3. 若出现：日志必有 `[DIM-1] campaign hull N (...) is in <维度> at x,y,z ... source <schedule|bind|orphan|forget|reconcile>`，随后该船消失（交还 TAOV 池）、单位 `hull_other_dimension` 回虚拟、稍后在主世界重刷。
  4. `[DIM-1] kinematic pose refused … (调用方)` 出现即坐实 S2，调用方帧就是来源。
  5. 在工业维用 TAOV 刷怪器放一架 AI：不应被交还/改名。
- 需要用户提供：10-29 09:36 前后 latest.log 中含 `Campaign unit`、`is real: ship`、`no longer holds ship`、`TAOV takes ship`、`[industry] dropped` 的行；新 jar 上线后所有 `[DIM-1]` 行；截图那架 CH-53 的 `/campaign debug` 输出（若还在）。

## 7 风险与未知
- 若 `[DIM-1] … source bind` 反复出现（TAOV 总先选异维池船），战役运输机会在退避中迟到；下一步做"按 `dimensionOf` 挑主世界池船"的刷出（参照 TaovAiBridge.spawn），需先反编译 TAOV 0.7.21 `TaovAISpawningUtils.spawnVehicleFromUnit` 确认它额外做了什么。
- `getChunkClaimDimension` 读不到时一律视作同维（与旧行为一致），此时本卡不生效，日志也不会出；VS 2.3 生产栈应可读（CS-01 已用同一 id）。
- 交还 TAOV 池后池船停在原维度地下；TAOV 下次复用它刷战役单位会再被 bind 拒绝（有退避，不会每 tick 循环）。
- **OP 一次性清理命令（仅提案，未实现）**：`/campaign dimcheck` 列出所有 slug `ai_campaign_*` 或被战役单位持有、且 claim 维度非主世界的船（id、维度、坐标、AI 名、持有单位）；`/campaign dimcheck fix` 对无人乘坐者执行与 `exile`/`sweepForeign` 相同的放手+交还 TAOV，不删 VS 船。自动 `sweepForeign` 已覆盖，大多数情况下无需命令。

## 8 审查结论
（待审）
