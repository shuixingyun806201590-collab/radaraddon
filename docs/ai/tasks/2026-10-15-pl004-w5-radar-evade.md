# PL004-W5 雷达方会躲：反辐射来袭时 AI 雷达关机再开，玩家 RWR 加来袭提示

> 给执行者：没有这张卡，SEAD 退化成 DEAD。它和 W7 野鼬逻辑是同一个主题里配对交付的，但代码独立，可以先做。
> 零返工一次通过 +10；把"关机"做成"永久关机"或"从不关机"都算驳回。

- 状态：修后开工（2026-10-15 Opus 审卡，见第 8 段；改后交 Fable 复审）
- 来源：[PL-004](../plans/PL-004-ai-strike-20261015.md) W5
- 执行：Grok 4.7 / xhigh（本机）；允许替代：无
- 准入：本机 `compileJava --offline`；能在单人世界让一架玩家飞机对一艘 AI 雷达船发一枚反辐射弹
- 审查：Claude Opus 5.5 / 高；与 C10 返修同文件处由 C10 的 owner 对齐
- 基线：`integrate-20261014` 合入 W4 与 C10 返修之后的提交（写卡时填：`______`）｜分支名：`pl004-w5-radar-evade`
- 部署：不部署
- 相关技术卡：已查，无
- 不许碰：雷达的预热/冷却时长、辐射源索引的语义、反辐射导引头（`ArmSeeker`/`EmitterWatch`）、玩家 RWR 的扇区编码（`EwRwrSampler.pack`）

## 1 目标与玩家可见结果
AI 雷达船被反辐射弹盯上时会关雷达躲一会儿再开（对方导弹失去目标，或进入"全舰关机记忆飞行"）；躲完复开又会被再打，于是 SEAD 变成"压制窗口"的博弈。玩家这边：RWR 在反辐射弹来袭时有一条明确提示（和普通导弹来袭区分开），让玩家也能选择关机躲。

## 2 已证事实（`b1008b4`）
- 雷达开关：`SearchRadarBlockEntity.setPowered(boolean)`（`:727-746`）：开机走预热 `WARM_UP_TOTAL`，关机走冷却 `COOL_DOWN_TOTAL` 并 `haltIfNeeded`；`TrackingRadarBlockEntity`、`AirborneRadarBlockEntity` 同款（`SensorIdlePower.wake` 里的分支可见 `isPowered/isWarmingUp/isUserPowerOff`）。
- 辐射源索引由雷达方块实体自己维护：`SearchRadarBlockEntity.java:269,272,295,298`、`TrackingRadarBlockEntity.java:325,329`、`AirborneRadarBlockEntity.java:386,408` 调 `RadiatingEmitterIndex.upsert(..., radiating)`。**执行者开工先核：关机（`powered=false`）后是否在同一拍或冷却结束时写 `radiating=false`**；若不是，本卡补这一处（只补标志，不改索引语义）。
- 10 分钟闲置关机：`radar/SensorIdlePower.IDLE_TICKS = 20*60*10`，`touch/wake` 由玩家 GUI/墙屏/机载 HUD 触发；`ai/`、`deadlystrike/`、`wingman/`、`carrier/` **没有任何** `touch/wake` 调用 → AI 雷达 10 分钟后自动关机不再开（C10 第 5 项）。
- 来袭导弹：`combat/RwrScan.nearestInbound(level, ownShipId, ownPos, range)`（`:109`）返回 `Contact(entity, sector8)`；`AntiRadiationHelper.isArm(Entity)`（`:47`）判断一枚导弹是否反辐射弹（`isArmCapable` `:39`）。玩家 RWR 采样把来袭导弹标成 `EwRwrOut.MSL`（`EwRwrSampler.java:116-119`），不分种类。
- 反辐射弹失锁规则（`guidance/EmitterWatch` 类注释）：同舰仍有搜索/火控辐射则换源；全舰关机才失锁，之后记忆飞行 `MEMORY_TICKS=100`；距源 ≤ `ArmSeeker.COMMIT_RANGE=50` 末端硬锁不脱离。所以"躲"要**全舰所有雷达一起关**，且要在导弹进入 50 格前关。

## 3 设计（定死）
**A. 来袭判定（新顶层类 `ai/AiArmThreat`，纯函数 + 一次扫描）**：`static ArmThreat scan(ServerLevel sl, long ownShipId, Vec3 ownPos, long now)`：调 `RwrScan.nearestInbound(..., CombatRangeConfig.ESM_MISSILE)`；若 `Contact.entity` 满足 `AntiRadiationHelper.isArm` 且朝向本船（`RwrScan.inboundToSelf`）→ 返回 `ArmThreat(entity id, distance, sector8, etaTicks)`；否则空。每船每 5 tick 最多扫一次（缓存）。**不读辐射源索引、不读导弹的目标 NBT**（公平：只凭"有一枚反辐射弹冲我来"）。

**B. 躲避策略（新顶层类 `ai/AiRadarEvade`，状态随船 id 存内存，维度卸载清）**：
- 状态：`OPEN → SILENT(until) → REOPEN_PENDING → OPEN`。
- 触发：`ArmThreat` 存在且 `distance > COMMIT_RANGE + 安全余量（默认 +150）` → 进入 `SILENT`：对本船**全部**雷达方块（搜索/跟踪/机载，按船坞坐标枚举本船方块实体，用 `ExistingBlockEntities`，不 `getBlockEntity` 探测）调 `setPowered(false)`；`until = now + SILENT_TICKS`（默认 `EmitterWatch.MEMORY_TICKS + 导弹到达预计拍数 + 40`，上限 600）。
- 导弹已在 `COMMIT_RANGE + 余量` 内才发现 → 不关（关了也没用，白损失态势），记日志一行。
- `SILENT` 期间再有新的反辐射弹 → 延长 `until`（同样上限）。
- `until` 到 → `REOPEN_PENDING`：若 5 tick 内无新 `ArmThreat` → 全部雷达 `setPowered(true)`（走预热），回 `OPEN`；否则继续 `SILENT`。
- 每船每局最多躲 `MAX_EVADES`（默认 6）次，之后不再躲（避免被无限压制，也给 DEAD 窗口）；计数在船被删除时清。
- **只对 AI 船生效**：判定用现有 `TaovAiBridge` / DS 部署登记（执行者核实"这是 AI 船"的现成判据，写第 6 段）；玩家船永远不自动关机。

**C. 保活配合**：进入 `OPEN` 时对本船雷达调 `SensorIdlePower.touch`，并在 AI 船每 60 tick 的既有节奏里 `touch` 一次（这是 C10 第 5 项"AI 使用租约"的最小形式；若 C10 返修已提供租约接口则改用它，不重复实现）。

**D. 玩家侧提示（最小）**：`EwRwrSampler` 不改编码；在**服务端**给目标船附近玩家发一次性文字提示"反辐射弹来袭 · 扇区 N"（复用 `AiLockWarnServer.pulse` 那条通道的发送范围 `SEND_RANGE=384`，或聊天栏 actionbar），同一枚弹只提示一次。HUD 图形化提示交 UI 卡，本卡不画。

**E. 日志**：`[radar-evade] ship=<id> arm=<entity> dist=<n> -> SILENT until <tick>` / `-> too late` / `-> REOPEN` / `-> evade budget spent`，每船每 2 秒最多一行。

**明确不做**：不改雷达预热/冷却；不做诱饵/干扰联动；不做玩家自动关机；不碰反辐射导引头；不接 W7。

## 4 验收（不许删改）
1. `tools/ai/test_ai_radar_evade.py`（新，编译真实 `AiArmThreat` 的纯函数部分与 `AiRadarEvade` 状态机，世界/实体/雷达用桩记录 `setPowered` 调用）：
   - 来袭距离 400 → 进入 SILENT，所有桩雷达收到 `setPowered(false)` 恰一次；`until` 在 `[MEMORY+eta, 600]` 内。
   - 来袭距离 120（`COMMIT_RANGE+余量` 内）→ 不关机，有"too late"记录。
   - SILENT 期间第二枚 → `until` 延长且不超过 600。
   - `until` 到、5 tick 无新威胁 → 所有雷达 `setPowered(true)` 恰一次；回 OPEN。
   - 第 7 次来袭（超过 `MAX_EVADES`）→ 不关机。
   - 玩家船（AI 判据桩为 false）→ 任何来袭都不关机。
   - 非反辐射弹（`isArm` 桩 false）→ 不触发。
   - **演示**：去掉"全部雷达"改成"只关第一个" → 第一条失败；去掉 `MAX_EVADES` → 第五条失败；去掉 `isArm` 判断 → 第七条失败。
2. 索引标志核对（第 2 段第 2 条）：写第 6 段结论；若补了标志，加一条桩测试"`setPowered(false)` 后索引 `radiating=false`"。
3. 游戏内（Grok 本机，贴日志）：玩家飞机对开着搜索+跟踪雷达的 AI 船在 1500 格发一枚反辐射弹：日志出现 `SILENT`，玩家 RWR 上该船的 FCR/SEARCH 告警消失，导弹进入记忆飞行后脱靶或打空；约 `until` 后雷达复开，告警回来；同一船连发 7 枚后第 7 枚不再关机。玩家侧每枚弹收到一次"反辐射弹来袭"提示。
4. 既有 `test_tactical.py`、`test_ds_*.py` 通过数不低于基线；`compileJava --offline`；`python tools/ai/workspace.py check` 无新增失败。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 验收 1 通过数与三段演示失败；验收 2 结论；验收 3 日志
- [ ] AI 船判据来源（文件:行）
- [ ] 新类顶层、无内部类型；状态表随维度卸载清理
- [ ] 与 C10 返修的重叠文件列表与对齐结果
- [ ] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014 HEAD`

## 6 结果（执行者填）

## 7 风险与未知
- 关机后 `RadiatingEmitterIndex` 若延迟到冷却结束才标不辐射，反辐射弹会在冷却期内继续有源；这决定"余量"默认值，执行者实测后在第 6 段给出冷却时长与余量的关系，数值交 GPT 6 Astra 一并看。
- 机载雷达（AI 战斗机）关机会让它的 BVR 变瞎，这是真实代价，不要为它开后门。
- `MAX_EVADES=6` 是占位，由 G6 `sead_4v1` 的 `radar_silent_windows` 数据决定。

## 8 审查结论（审查者填）
**审卡 2026-10-15 Opus 5.5：修后开工**（[审卡记录](../reviews/2026-10-15-pl004-w1-w5-card-review.md)）。高：`powered=false` 存档、躲避状态只在内存，SILENT 中停服/卸载/换 id 后永久关机（卡自己的驳回条件）——加 `evade_until` 存档键或首见复开。中：复开只开原来开着的；`AiLockWarnServer.send` 首行 `if (true) return;`，改 actionbar；AI 判据用已合入的 `SensorAiLease.active`（`hasOverride` 含玩家 DS 船）；`nearestInbound` 只给最近一枚；船上干扰站会被换源。C 段保活改为依赖 EW-09 租约（已合入），卡头前置只剩 W4。
