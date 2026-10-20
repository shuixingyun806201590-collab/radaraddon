# PL004-W5 雷达方会躲：反辐射来袭时 AI 雷达关机再开，玩家 RWR 加来袭提示

> 给执行者：没有这张卡，SEAD 退化成 DEAD。它和 W7 野鼬逻辑是同一个主题里配对交付的，但代码独立，可以先做。
> 零返工一次通过 +10；把"关机"做成"永久关机"或"从不关机"都算驳回——**包括停服、区块卸载、船换 id 之后**。

- 状态：**已合整合线** `integrate-20261014@7440ef1`（2026-10-16；用户"你直接做完、不测试了"，由 Opus 执行并审查，`pl004-w5-radar-evade@d411ede`）；compileJava 随下次 Grok 4.6 部署构建；游戏验收 3 运行未验
- 来源：[PL-004](../plans/PL-004-ai-strike-20261015.md) W5
- 执行：Grok 4.7 / xhigh（本机）；允许替代：无
- 准入：本机 `compileJava --offline`；能在单人世界让一架玩家飞机对一艘 AI 雷达船发一枚反辐射弹
- 审查：卡由 Fable 写、Opus 改；审卡复审 Claude Fable 5.1；代码审查 Claude Opus 5.5 / 高
- 基线：W4 合入后的 `integrate-20261014` 头（开工时写进第 6 段；本卡事实按 `2702135` 核过）｜分支名：`pl004-w5-radar-evade`
- 部署：不部署
- 相关技术卡：已查，无
- 不许碰：雷达的预热/冷却时长；辐射源索引的语义；反辐射导引头（`ArmSeeker`/`EmitterWatch`）；玩家 RWR 的扇区编码（`EwRwrSampler.pack`）；`SensorAiLease`/`SensorIdlePower`（EW-09）的行为；雷达方块实体的存档键（本卡不新增）

## 1 目标与玩家可见结果
AI 雷达船被反辐射弹盯上时会关雷达躲一会儿再开（对方导弹失去目标或进入记忆飞行）；躲完复开又会被再打，SEAD 变成"压制窗口"的博弈。玩家这边：自己的船被反辐射弹盯上时，动作栏有一行"反辐射弹来袭 · 扇区 N"（和普通导弹来袭区分开），玩家也能选择关机躲。**任何情况下雷达都不会被本卡永久关掉。**

## 2 已证事实（`2702135`）
- 雷达开关：搜索 `SearchRadarBlockEntity.setPowered`（`:727-749`）、跟踪 `TrackingRadarBlockEntity.setPowered`（`:1186-1209`）：开机走 60 tick 预热，关机进 100 tick 冷却并 `haltIfNeeded`。**机载雷达不同款**：`setPowered(p)` → `setPowered(p, false)`（`:1934-1951`），没有预热和冷却，立即生效；`isUserPowerOff` 只有机载雷达和机载火控有，只在双参 `setPowered(x, true)` 时写入并**存档**（`:2049/2077`）——本卡只许用单参。
- `powered` 存档：搜索雷达 `saveAdditional` 写 `powered`（`:842`），跟踪雷达同（`:1243`）。**所以本卡关掉的雷达，停服重进后仍是关的**。
- 关机时在同一调用里把辐射源移出索引：`haltIfNeeded → SensorHalt.haltRadar → RadiatingEmitterIndex.remove`（`SensorHalt:21`；搜索 `:745→760`、跟踪 `:1205→1215`、机载 `:1945→1962`）。反辐射弹那边 `EmitterWatch` 有 10 tick 缓存（`:27/43`），`isEmitterRadiating` 的方块实体兜底不把冷却算辐射（`AntiRadiationHelper:78-86`）。→ 关机后最多约 10 tick 导弹就看不到这个源。
- EW-09 已合入：AI 船/机每拍续 `SensorAiLease`（`DsShipBrain:65-66`、`FighterAirPilot:272/281`）；租约只对**开着的**雷达起作用（没开机的雷达 tick 开头就 return，搜索 `:236-238`）；`SensorIdlePower.wakeAiShip` 只叫醒 `IDLE_SLEPT` 里闲置关机登记过的位置（`:140-151`），**不会把本卡主动关掉的雷达重新打开**。有人开着 GUI / 墙屏看画面时会 `wake`（机载 `:360-363/1860`、`WatchSensorFeedPacket:38`），可能提前复开——接受。
- 来袭导弹：`ActiveMissileIndex.query(level, center, radius)`（`:65`）；`combat/RwrScan.nearestInbound(level, ownShipId, ownPos, range)`（`:109`）**只返回最近的一枚**，内部用 `inboundToSelf(level, ownShipId, ownPos, ownVel, hullHalf, e)`（`:86`）判朝向本船；`AntiRadiationHelper.isArm(Entity)`（`:47`）、`hasLostLock(Entity)`（`:51`，NBT `radaraddon_arm_lost`）。`isArm` 读导弹持久 NBT，丢锁后不清。
- 反辐射弹失锁规则（`EmitterWatch` 类注释）：同舰仍有搜索/火控**或干扰站**辐射就换源（`RadiatingEmitterIndex:80`，`shipHasRadiating` 不分种类 `:63-68`）；全舰关机才失锁，之后记忆飞行 `MEMORY_TICKS=100`（`:29`）；距源 ≤ `ArmSeeker.COMMIT_RANGE=50`（`:26`）末端硬锁。
- 按船枚举方块实体：`ExistingBlockEntities` 只有 `forEach`（中心+半径）、`forEachBox`、`get`；现成做法是 `VS2ReflectionHelper.getShipyardAABB(ship)` + `resolveShipyardLevel` + `forEachBox`（`DsLoadoutScan:68-77`）。没有"每船全部雷达"的现成索引；本卡的类在 `ai/` 下，按 W4 的守卫**不能**读 `RadiatingEmitterIndex` 来找本船雷达。
- AI 船判据：`AiCombatMass.isTaovAi(id)`（`:322`）——TAOV AI 船与 AI 机。`DsPolicyStore.hasOverride(id)` 是**玩家用工坊编程的船**，`SensorAiLease` 也会给它续租，所以租约不能当"AI 船"判据。
- 提示通道：`ai/AiLockWarnServer.send` 第一行是 `if (true) return;`（`:58`），而且它发的是锁定光柱包，不是文字——不能复用。

## 3 设计（定死）
**A. 来袭判定（新顶层类 `ai/AiArmThreat`）**：`static ArmThreat scan(ServerLevel sl, long ownShipId, Vec3 ownPos, Vec3 ownVel, long now)`：遍历 `ActiveMissileIndex.query(sl, ownPos, CombatRangeConfig.ESM_MISSILE)`，只要满足 `AntiRadiationHelper.isArm(e) && !hasLostLock(e) && RwrScan.inboundToSelf(...)` 的，取**最近的一枚**；返回 `ArmThreat`（顶层 record：`missileUuid, distance, sector8, etaTicks`）或空。每船每 5 tick 最多扫一次（缓存）。**不读辐射源索引、不读导弹的目标 NBT**（公平：只凭"有一枚没丢锁的反辐射弹冲我来"）。

**B. 躲避策略（新顶层类 `ai/AiRadarEvade`，状态随船号存内存）**：
- 只对 `AiCombatMass.isTaovAi(id)` 为真的船生效；玩家船（含工坊编程的船）永远不自动关机。
- 状态：`OPEN → SILENT(until) → REOPEN_PENDING → OPEN`。
- 枚举本船雷达：`getShipyardAABB` + `resolveShipyardLevel` + `ExistingBlockEntities.forEachBox`，只取搜索、跟踪、机载雷达三类方块实体。
- 触发：`ArmThreat` 存在且 `distance > COMMIT_RANGE + 安全余量（默认 +150）` → 进入 `SILENT`：**记下当时开着或在预热中的雷达位置**，对它们调单参 `setPowered(false)`；`until = now + 预计到达拍数 + EmitterWatch.MEMORY_TICKS + 40`，上限 600。
- 导弹已在 `COMMIT_RANGE + 余量` 内才发现 → 不关，记日志 `too late`。
- `SILENT` 期间又有新的反辐射弹 → 延长 `until`（同上限），**不算新的一次躲避**。
- `until` 到 → `REOPEN_PENDING`：5 tick 内无新威胁 → **只对 SILENT 时记下的位置**调单参 `setPowered(true)`（机载雷达若 `isUserPowerOff` 为真则跳过），回 `OPEN`；否则回 `SILENT`。
- 每船最多躲 `MAX_EVADES`（默认 6）次：每次从 `OPEN` 进入 `SILENT` 记一次，之后不再躲。
- **防永久关机（首见复开）**：`AiRadarEvade` 第一次看到某艘 AI 船、而内存里没有它的状态（服务器刚启动、区块刚加载、船刚换 id）时，对本船所有"关着、不在冷却中、且不是 `isUserPowerOff`"的雷达调单参 `setPowered(true)`，然后建状态为 `OPEN`。AI 船的雷达本来就应该开着（这是 C10/EW-09 的前提），所以这一步只会把被本卡关掉后丢了状态的雷达打开。不新增存档键。
- 清理：状态挂 `VsShipCache` 船消失处（与 `SensorAiLease.release` 同一处）和维度卸载 / 停服清空。
- **调用入口（Fable 复审改字 10-16）**：`AiRadarEvade.tickLevel(level)` 挂在 `deadlystrike/DsServerTick.onLevelTick` 的 `guard` 链里，`ship-brain`（`:90`）旁加一行 `guard(level, "radar-evade", …)`（END 阶段，每拍）。`tickLevel` 每 5 拍遍历一次 `VsShipCache.all(level)`：`isTaovAi` 的船走 A→B；D 段的玩家船提示也在这里每 10 拍做，不另开事件。**不要挂进 `DsShipBrain.tickShip`**——它每 10 拍才跑、每次最多 32 艘轮转（`DsShipBrain:27-41`），且 `brainShip` 含工坊编程的玩家船。

**C. 保活**：不做。依赖 EW-09 的 `SensorAiLease`（已合入）。本卡关掉的雷达不在 `IDLE_SLEPT` 里，租约和 `wakeAiShip` 不会提前打开它。

**D. 玩家侧提示（最小）**：服务端每 10 tick 遍历在线玩家：玩家所在的 VS 船（脚下或乘坐）存在、且不是 AI 船时，对这艘船调 `AiArmThreat.scan`；有威胁且这枚弹（按 `missileUuid`）对这个玩家还没提示过 → 给该玩家发一条 **actionbar** 文字"反辐射弹来袭 · 扇区 N"。去重表按玩家存，弹消失或 60 秒后清，玩家下线清。不改 `EwRwrSampler` 编码，HUD 图形化提示交 UI 卡。

**E. 日志**：`[radar-evade] ship=<id> arm=<uuid> dist=<n> -> SILENT until <tick>` / `-> too late` / `-> REOPEN` / `-> evade budget spent` / `-> first-seen reopen <n> radars`，每船每 2 秒最多一行。

**明确不做**：不改雷达预热/冷却；不做诱饵/干扰联动；不关船上的干扰站（见第 7 段）；不做玩家自动关机；不碰反辐射导引头；不接 W7；不新增存档键。

## 4 验收（不许删改）
1. `tools/ai/test_ai_radar_evade.py`（新，编译真实 `AiArmThreat` 的纯函数部分与 `AiRadarEvade` 状态机，世界/实体/雷达用桩记录 `setPowered` 调用）：
   - 来袭距离 400 → 进入 SILENT，开着的两部雷达各收到一次 `setPowered(false)`，本来就关着的一部收不到；`until` 在 `[MEMORY+eta, 600]` 内。
   - 来袭距离 120（`COMMIT_RANGE+余量` 内）→ 不关机，有 `too late` 记录。
   - SILENT 期间第二枚 → `until` 延长且不超过 600，躲避次数不加。
   - `until` 到、5 tick 无新威胁 → 只有 SILENT 时记下的两部收到 `setPowered(true)`；`isUserPowerOff` 的机载雷达不收；回 OPEN。
   - 第 7 次（`OPEN→SILENT` 第 7 次）→ 不关机，`evade budget spent`。
   - 玩家船（`isTaovAi` 桩为 false，含工坊编程船）→ 任何来袭都不关机。
   - 非反辐射弹 → 不触发；已丢锁的反辐射弹 → 不触发；一枚更近的普通弹挡在前面时，后面的反辐射弹仍被选中。
   - **首见复开**：清空 `AiRadarEvade` 状态（模拟停服重进），桩里两部雷达 `powered=false`、不在冷却 → 第一次 tick 两部都收到 `setPowered(true)`；在冷却中的不收；`isUserPowerOff` 的不收。
   - **演示**：去掉"只关开着的"改成"全部关" → 第一条失败；去掉 `MAX_EVADES` → 第五条失败；去掉 `isArm` 判断 → 第七条失败；去掉首见复开 → 首见那条失败。
2. 只用单参 `setPowered`：`git diff` 里本卡新代码没有 `setPowered(…, true)` 双参调用。
3. 游戏内（Grok 本机，贴日志）：
   - 玩家飞机对开着搜索+跟踪雷达的 AI 船在 1500 格发一枚反辐射弹：日志出现 `SILENT`；玩家 RWR 上该船的 FCR/SEARCH 告警消失；导弹进入记忆飞行后脱靶或打空；约 `until` 后雷达复开（`REOPEN`），告警回来。
   - 同一船分 7 次（每次等复开后再发）各打一枚：第 7 次不再关机。
   - SILENT 中途存档退出、重进：日志 `first-seen reopen`，雷达开着。
   - 玩家开着雷达的船被 AI 或另一玩家的反辐射弹盯上：动作栏出现一次"反辐射弹来袭 · 扇区 N"，同一枚弹不重复。
4. 既有 `test_tactical.py`、`test_ds_*.py`、`test_ew09_c10.py` 通过数不低于基线；`compileJava --offline`；`python tools/ai/workspace.py check` 无新增失败（含 W4 的感知守卫）。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 验收 1 通过数与四段演示失败；验收 3 日志
- [ ] AI 船判据来源（`AiCombatMass.isTaovAi`，文件:行）；雷达枚举方式（文件:行）
- [ ] 新类顶层、无内部类型；状态表随船消失 / 维度卸载 / 停服清理
- [ ] 没有读 `RadiatingEmitterIndex`（W4 守卫通过）；只用单参 `setPowered`
- [ ] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014 HEAD`（K3 也改三个雷达方块实体，本卡只调用它们的公开方法，不改它们）

## 6 结果（执行者填）
- 2026-10-16 Opus（用户授权代做，未进游戏、未部署）：基线 `6f2fb0c`，分支 `pl004-w5-radar-evade@d411ede`，合入 `7440ef1`。
- 新顶层类（`ai/`）：`ArmThreat`、`AiArmThreat`、`AiArmThreatMemo`、`AiRadarEvade`、`AiRadarEvadePhase`、`AiRadarEvadeState`、`AiArmWarn`。挂点：`DsServerTick.java:92` guard `radar-evade`（ship-brain 旁）、`:63` 下线清提示表；`VsShipCache.java:66/:80` `releaseShip`（与 `SensorAiLease.release` 同处）；`ServerEvents.java:162` 维度卸载、`:172` 停服清空。
- AI 判据 `munitions/AiCombatMass.java:322` `isTaovAi`（用在 `AiRadarEvade.java:79`、`AiArmWarn.java:39`）；雷达枚举 `AiRadarEvade.java:227-240`（船坞 AABB + `forEachBox`，不读辐射源索引）。
- 验收 1：`test_ai_radar_evade.py` PASS 49（c1–c8 对应八条，另加 c4b 复开等待期来新弹回 SILENT、c9 清理、c10 提示；断言无内部类）。四段演示：全关→c1 失败、去 `MAX_EVADES`→c5 失败、去 `isArm`→c7 失败、去首见复开→c8 失败。
- 验收 2：`src/main/java` 无双参 `setPowered` 新调用（grep 0）。
- 验收 4：`test_tactical` 43=43；18 个 `test_ds_*` 通过数不变；`test_ew09_c10` 在 W4 合入后就编不过（`VsShipCache` 调 `ai` 类缺桩），整合线 `2621759` 补桩后 PASS 13+21；`workspace.py check` PASS（含感知守卫）。
- 卡外补充：首见时仍在冷却的雷达（`cooling_down` 存档）每 20 拍补开，最长 300 拍；复开时方块未加载同样补扫——防永久关机。无雷达开着时不进 SILENT、不扣次数。提示里扇区显示 `RwrScan.sector8` 原值 0–7。
- 运行未验：验收 3 四项、`compileJava`。

## 7 风险与未知
- **船上的干扰站**：反辐射弹会把同船的地面干扰站当成换源对象，AI 船关了雷达仍可能被打中干扰站。本卡接受这个后果（真实代价），不关干扰站；若 W7 实测压制窗口因此失效，再开卡讨论。
- 机载雷达（AI 战斗机）关机会让它的 BVR 变瞎，这是真实代价，不开后门。
- 首见复开会打开"AI 船上本来就关着、又不在冷却"的雷达。按 C10/EW-09 的前提这类雷达应该开着；若发现某些 AI 船设计上就该关着某部雷达，停下写第 6 段。
- 有人开着 GUI / 墙屏看 AI 雷达画面时会提前复开，接受。
- `MAX_EVADES=6`、安全余量 150、`until` 上限 600 是占位，由 W3 `w3_sead_4v1` 的 `radar_silent_windows` 数据与 GPT 6 Astra 一并定。

## 8 审查结论（审查者填）
**审卡 2026-10-15 Opus 5.5：修后开工**（[审卡记录](../reviews/2026-10-15-pl004-w1-w5-card-review.md)）。高：`powered=false` 存档、躲避状态只在内存，SILENT 中停服/卸载/换 id 后永久关机（卡自己的驳回条件）——加 `evade_until` 存档键或首见复开。中：复开只开原来开着的；`AiLockWarnServer.send` 首行 `if (true) return;`，改 actionbar；AI 判据用已合入的 `SensorAiLease.active`（`hasOverride` 含玩家 DS 船）；`nearestInbound` 只给最近一枚；船上干扰站会被换源。C 段保活改为依赖 EW-09 租约（已合入），卡头前置只剩 W4。

**改卡 2026-10-15（v2，Opus 5.5，用户指示）**：按审卡全部落实——防永久关机选"首见复开"（不新增存档键）；复开只开 SILENT 时记下的雷达，机载 `isUserPowerOff` 跳过，只用单参 `setPowered`；AI 判据定为 `AiCombatMass.isTaovAi`（审卡建议的 `SensorAiLease.active` 也会覆盖玩家工坊编程船，所以不用它）；来袭判定自己遍历、挑最近的未丢锁反辐射弹；玩家提示改 actionbar 并写明扫描与去重；雷达枚举用船坞 AABB + `forEachBox`，不读辐射源索引；C 段保活删去、依赖 EW-09；干扰站被换源写进第 7 段接受。请 Fable 复审第 2–4 段。

**复审 2026-10-16 Fable 5.1：通过，可开工（改字 1 处已直接改入 B 段）。** 驳回条件逐条对照：首见复开覆盖停服/卸载/换 id 三种丢状态（`powered` 存档 `:842/:1243` 属实，状态只在内存，所以首见复开是必要且够用的）；复开只开 SILENT 记下的；`MAX_EVADES` 防"从不关机"的反面——不会永久关、也不会不关，通过。与 EW-09 的关系核过：`DsShipBrain.tickShip :65-66`、`FighterAirPilot :272/281` 每拍给 AI 船 `grant` + `wakeAiShip`，而 `wakeAiShip :140-151` 只开 `IDLE_SLEPT`（内存表）里的位置，本卡关掉的雷达不在表里，两者不打架；重启后 `IDLE_SLEPT` 为空，EW-09 闲置关掉的 AI 雷达也只有首见复开会打开，这是顺带修了 EW-09 的一个洞，不是副作用。第 2 段其余：机载 `setPowered(p)`→`setPowered(p,false)` `:1934-1951`、`isUserPowerOff :1953`、`ArmSeeker.COMMIT_RANGE=50 :26`、`EmitterWatch.MEMORY_TICKS=100 :29`、`AntiRadiationHelper.isArm :47`/`hasLostLock :51`、`RwrScan.inboundToSelf :86`/`nearestInbound :109`/`sector8 :131`、`AiCombatMass.isTaovAi`、`AiLockWarnServer:58` 的 `if (true) return;`，全部属实。改字：v2 没写 `AiArmThreat.scan`/`AiRadarEvade` 由谁每拍调——这是执行者最容易挂错的地方（挂进 `DsShipBrain.tickShip` 就只有每 10 拍、32 艘轮转），已在 B 段写死挂 `DsServerTick.onLevelTick` 的 `guard` 链。非阻塞：`AiArmThreat.scan` 用 `ActiveMissileIndex.query` + 自己遍历，不用 `nearestInbound`（它只给最近一枚，可能是普通弹），验收 1 第七条正是为此。

**代码审查 2026-10-16 Opus 5.5：通过，已合 `7440ef1`。** 核过：三类雷达 `setPowered(boolean)`/`isPowered`/`isWarmingUp`/`isCoolingDown`/`isUserPowerOff` 签名（搜索 `:743/779-781`、跟踪 `:1195/1226-1229`、机载 `:1945/1964/1989`）；`getLoadedShipById(Level,long)`、`getShipyardAABB`、`resolveShipyardLevel` 存在且公开；状态机用 if/else 避免合成内部类；只关开着/预热中的、只复开记下的、机载 `isUserPowerOff` 跳过；首见补扫是对卡的加强（冷却存档会让"首见跳过冷却"留下永久关机的洞），接受。剩余风险：玩家所在船按座椅→脚下→舰体盒判定，大船斜置时近似，随玩反馈。
