# BLAST-6（卡死）武器破坏队列卡死：等待无上限 + F1 让行链，重启才恢复

- 状态：待审（替身编译与替身测试通过；Forge 全量编译待 Grok；运行待验）
- 来源：用户 2026-10-30 "我们服务器昨天晚上是有过武器的破坏和造成伤害的线程又卡死一直卡死的情况的（但是还好重启能解决）"。0.1.4C 专用服，build `08663662deec`（`origin/release/0.1.4C-20261028`）。
- 执行：Claude（本会话）；审查：主会话 Claude。不合整合线、不开 PR、不部署。
- 基线：`integrate-20261014`｜分支：`fix/blast6-destruction-wedge`。`destruction/` 在 0.1.4C 与整合线之间 **无差异**（`git diff origin/release/0.1.4C-20261028 origin/integrate-20261014 -- …/destruction` 为空），审计结论直接适用于服务器上的 jar。
- 编号说明：`BLAST-6` 已被 [批量破坏](2026-10-28-blast6-batched-breaks.md) 用过；本卡按派单名，文中称 "BLAST-6 卡死"。
- 协议、注册 ID、NBT、SavedData 格式都不变；新字段全是瞬态；只改服务端。
- 前序与经验：[BLAST-3](2026-10-27-blast3-exact-destruction-scheduler.md)、[BLAST-5](2026-10-28-blast5-fast-rays.md)、[批量破坏](2026-10-28-blast6-batched-breaks.md)、[调度晚到](../../../工作经验/lessons/destruction-queue-latency.md)、[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)（不变量 3：船域等待有上限）。新技术卡 [TK-009](../../../工作经验/tech/TK-009-destruction-wedge.md)。

## 1 已知事实（主会话看过 8 份日志）
- 无崩服、无本模组 ERROR、无 Watchdog；`[weapon-destruction] blast … -> ok|…` 正常时持续出现；`sub` 最大 104。
- 用户说的那段时间可能不在给的日志里；**没有任何一行能指认卡死** → 卡死时本模组完全不出声，这本身是缺陷（本卡第 3 条补上）。
- 偶发 `blast start cancelled by an ExplosionEvent.Start listener: source=AntiairmissiletansheEntity`：这是本模组自己的 `MissileGuidanceSystem.onExplosionStart`（`BreadMissileVsSafety.isOwnShipBlast`，打到自己发射船）取消，按弹计算一次，不是全局状态，不会卡死。

## 2 卡死审计（0.1.4C 代码；行号为旧文件，即本分支父提交）
证据级别：**替身复现** = `tools/ai/test_weapon_destruction_wedge.py` 用 0.1.4C 原代码跑出"永远不结束"；**代码可达** = 读代码得出触发序列，未单独复现；**推测** = 与"重启恢复"的对应关系，无日志证实。

### 放大器 A：F1 让行链（`DestructionJob.holds` 166-171，`WeaponDestructionService.refill` 389-390）
- 任何"已开始"（`started()`：射线游标动过或采样过）或"更早创建"的重叠任务都挡住后来的重叠任务；被挡的任务又挡住比它晚、与它重叠的任务。
- 所以只要一个任务永远不结束，整片交战区后来的爆炸会一个挡一个地全部停住（方块不破、船不掉块、CBC 不加伤害），面积随新爆炸扩大。挡住它们的若是本局任务，不触发优先级继承（`promote` 只对存档任务）。
- 被挡的本局任务算进 `blastBacklog`（189-191），新爆炸的射线数降到 128（日志可见 `rays=128`）。

### 卡死路径（永不推进、只有重启或外部条件变化才清）
| # | 位置（旧行号） | 触发序列 | 级别 |
|---|---|---|---|
| W1 | `commit` 469-472 | 打船 → 射线和 `filterEvents` 时船块已加载 → 提交中途船卸载（玩家离开/下线，VS 仍列出该船）→ `ready()` 假、`shipGone` 假 → 每 tick `return false` 等待，**没有** TK-001 的 100 tick 船域上限（`sample`/`filterEvents` 有） | 替身复现（ship） |
| W2 | `commit` 483 | 船还在但 `pointToWorld` 为空（变换缺失）→ 永远等 | 代码可达 |
| W3 | `prepareCookoff` 174-180 | 弹药库殉爆脉冲到期时船未加载但仍列出，或变换为空 → `unknown++` 永远等；未准备的脉冲按创建时间挡住重叠爆炸 | 替身复现（cookoff） |
| W4 | `sample` 248、`filterEvents` 443、`commit` 467、`prepareCookoff` 171 | 格子所在维度已不存在（`getLevel`=null）→ 永远等 | 替身（dimension，新码） |
| W5 | `ready` 302-314 + `plan` 358-373 | 地形格区块未加载 → 停车 + 申请 EVENT 租约。租约被拒（越界/触船坞/`MAX_PENDING`=2048 满且无可挤掉的低优先级）→ 每 20 tick 重试，永远停车；或租约收下但票加不上（`MAX_ACTIVE`=512 被 EVENT 占满，EVENT 优先级 0 挤不掉 EVENT，`AmmoChunkLeases.tick` 217-228）→ 区块永不加载 | 替身复现（lease/loads） |
| W6 | `renew` 325-331 | 上面任何一条卡住的任务每 20 tick 续租到"做完"为止 = 永远占着租约票；卡住的任务越多，W5 越容易发生（自我加强）；存档任务的 16 个租约名额（`MAX_LEASING_JOBS`）被卡住的占满后，其余存档任务永不回填 | 代码可达 |

- 已排除：步进活锁（每个分支要么推进、要么 `waits++` 并让出槽位，审过 `step` 全部分支）；槽位队头阻塞（等待的任务当 tick 就 `retire` 让位）；工作线程（服务全在服务器线程，无锁、无线程）；`completed` 去重表（8192 上限，只含已结束 id）；异常后忙标志（tick 里 `catch` 会清索引、释放租约、移出队列；`plan/refill` 无可抛点）。
- `CbcDamageUnloaded`：只在 CBC 自己的 tick 前后挪未加载格的伤害记录，不参与破坏队列，不会卡住提交。`ImpactSnapshotStore`/`RuntimeImpactFreeze`：纯数据，有 TTL，不卡。

### "实体不掉血"
- `WeaponDestruction.withEntityDamage`（29-46）在命中当下**同步**调 `WeaponEntityBlast.apply`，不经破坏队列；其它武器的旧爆炸循环（FX-03 `LegacyBlastShield`）也是同步。上面所有卡死路径都**不能**让实体不掉血。
- 只有"命中本身没发生"（`MunitionRuntime`/各武器实体）或 `ExplosionEvent.Start` 被取消（会打 INFO 行）才会两者同时没有。`MunitionRuntime.commitImpact` 的等待有 40 tick 上限，审过无全局卡点。**推测**：用户看到的"伤害"多半是打船掉块（船 HP 来自破坏队列的 `ShipDamageEvents.blocks`）或 CBC 方块伤害；也可能另有原因，本卡未证。已加计数（第 3 段 status 的 `living-damage blasts`/`startCancelled`），下次卡住能直接分辨。

### 与"重启能解决"的关系（推测）
- 重启清空 `AmmoChunkLeases` 的静态租约表（W5/W6 的满表消失）；VS 在玩家进服后重新加载船（W1/W2/W3 的等待条件消失）。存档里的卡住任务重启后变成"存档任务"，本局新爆炸被它挡住时会优先级继承它，条件消失后就能做完。所以重启能恢复，与症状一致；但无日志证实是哪一条。

## 3 修法（根因 + 有界）
1. **W1/W2 根因**：`commit` 补上 TK-001 不变量 3（`sample`/`filterEvents` 早已对同一批格子用）：船格区块未加载、或船无变换，`shipWaitOver` 后记 stale（不破、不瞎拆），不再无限等。`WeaponDestructionService.java:510`。
2. **所有等待有界（停滞超时，默认开）**：每个任务记 `stallSince`（连续等待的起点，任一步有进展就清零）和 `waitReason`。连续等待超过超时（默认 60 s，`-Dradaraddon.destructionStallSeconds`，0=关；`/radar_destruction timeout <s>` 本次运行改）→ `expire`：之后够不着的格子（未加载区块/船、没了的维度、拒租）按空气/stale 跳过并计数，殉爆脉冲按"船没了"处理放弃；任务随即做完，**释放租约和 F1 让行**。够得着的格子照常、结果不变。
   - 停车的任务不步进，超时在 `plan` 里检查；存档任务排队等租约名额时不计时（那是排队不是卡住）。
   - 过期任务在 `ready()` 里不再停车、不再申请租约（否则会再次停车不被步进，即卡死本身）。
3. **可观测性**：
   - 过期一次一条 WARN（每分钟最多 8 条）：`[weapon-destruction] job <id> <kind> at x y z stalled: waited Ns on <reason> (<phase>, age Ns); unreachable cells are skipped from now on`。
   - 看门狗：每 60 s，若有待处理任务但 60 s 无任何进展，或这一分钟有任务过期，WARN 一行：队列长度、本局/存档、停车、等待、被挡（f1-hold）、原因分布、提交/完成/过期/踢除/跳过格数、超时设置、最近完成多久前、最老任务和等最久任务（kind/phase/age/reason）。
   - OP：`/radar_destruction status`（每维度一行同上 + 租约表 `AmmoChunkLeases.report`/rejected + 实体伤害爆炸次数/最后一次/`startCancelled`）；`/radar_destruction kick` 立即过期所有在等的任务（`kick all` 全部），不重启即可恢复；`/radar_destruction timeout [秒]`。`DestructionCommands`（顶层类）。
4. 不变：F1 顺序在超时前完全保留（替身确认超时前新齐射仍在等）；未过期任务的结果逐位不变（BLAST-3 exact、BLAST-5 rays 14 场景、settle 2111 项都过）；队列不转队尾；不丢未过期任务；射线降级规则不变。

## 4 无效试法 / 不要做
- 不要用"卡住 N 秒放行 F1"代替：BLAST-2 做过，用户否决（改顺序）；本卡是让卡住的任务自己做完。
- 不要把超时放在创建时间上：大坑在卡顿服上合法地要几分钟；本卡只数**连续无进展**的等待。
- 不要只在步进时检查超时：停车任务不步进（替身变异"过期后仍停车"会重新卡死）。
- 不要靠降日志/吞异常：本卡新增日志，不屏蔽任何已有行。
- 未改 `AmmoChunkLeases`（共享模块）：任务有界后租约自然有界；满表本身留作后续（第 7 段）。

## 5 验证
- **替身通过** `tools/ai/test_weapon_destruction_wedge.py`（26 项 + 4 变异 + 3 旧码反例）：
  - ship：船中途卸载，旁边 11 发齐射 6-8 tick 落地（超时设 3600 s，证明是船域规则修好的）；船格不被瞎拆。
  - lease/loads：拒租 / 租了不加载，齐射 200-208 tick（超时 10 s）落地，150 tick 前仍在等（F1 保留）；任务过期 1 次、跳过 510 格、租约已释放、WARN 写明原因。卡顿服 2 ms 地板下跑。
  - cookoff / dimension：超时后放弃，齐射 201-202 tick 落地。
  - kick：超时关时 400 tick 仍卡（证明是超时/踢除在治）；kick 后当 tick 恢复。
  - watchdog：超时关，120 s 后一条 WARN，含 queue、terrain-lease、f1-hold、oldest；每分钟最多一条。
  - slow：区块每次租后 150 tick 才加载，总等待 300 tick > 超时 200，**不过期**，世界（方块 + CBC 伤害）与全加载一致。
  - 变异全被抓：commit 去掉船域上限；过期后 sample 仍等；过期后仍停车；进展不清零计时。
  - 0.1.4C 原代码（`origin/release/0.1.4C-20261028`）：ship、lease、cookoff 三种都"永远不落地"。
- **回归（替身）**：`test_weapon_destruction`、`_commit`、`_queue`、`_backlog`、`_rays`、`_settle`、`_parent_veto`、`check_destruction_inventory`、`test_destruction_drops`、`test_vs_destruction_ship_index`、`test_munition_terrain`、`test_ship_damage`、`test_ai_ship_damage`、`test_chunk_index`、`test_perf2_saveddata`、`test_perf3_pilot_tickets`、`test_campaign_kill_hud`、`test_munition_same_launcher`、`test_campaign_scars`、`test_campaign_aa_damage`、`test_campaign_cbc_damage`、`test_cluster_sub_ops`、`test_hull_contact_fuze` 全过。
  - 基线就失败、本分支失败信息逐字相同：`test_legacy_blast_shield`（FarMissileexplodeProcedure has no hurt）、`test_perf2_iteration`（缺 fastutil jar）、`test_ur77_line_charge`（主通道检查）、`test_campaign_cookoff`（shrapnel/knockback）。`test_acm_r2_applied_damage` 写死 Windows JDK 路径，本环境不能跑。
- **编译（部分）**：真实 Forge 类路径 javac **未做**：临时 ForgeGradle 工程两次被 Maven Central 429（Too Many Requests）挡住，拿不到类路径。已做：替身夹具 javac 编译改动后的生产类 `WeaponDestructionService`/`DestructionJob`/`DestructionSchedule`（所有 destruction 测试都编它们）0 错。`DestructionCommands`（新，brigadier/Forge 命令 API）、`WeaponDestruction`/`WeaponEntityBlast`（各加一个计数）只经人工核对，**需 Grok 构建时确认**。
- **运行待验**：全部游戏行为。

## 6 游戏验收（部署后，运行待验）
1. 长时间多人交战（≥1 小时、含打船、殉爆、远处炮击）后，破坏和打船掉块持续生效；日志 `[weapon-destruction] blast … -> ok` 一直有。
2. 人为制造卡死：打船后立即让船卸载（全员飞离/下线）、在弹药库殉爆中途卸载船、在未加载区边缘大当量爆炸；60 s 内出现 `stalled … waited …s on ship-chunk|cookoff-ship|terrain-chunk|terrain-lease` 的 WARN，之后附近新爆炸恢复破坏。
3. `/radar_destruction status` 能显示队列、原因分布、最老任务、租约表、实体伤害计数；`/radar_destruction timeout 0` 后重复第 2 条，`status` 看到 waiting/held 增长；`/radar_destruction kick` 后几 tick 内恢复，`kicked` 计数增加。
4. 正常齐射（50 发 18 威力）落地时间与部署前相同，日志无 `stalled`/`watchdog` 行。

## 7 未做 / 风险
- 超时后跳过的格子（未加载的船/区块）这一发不再破坏：这是有界的代价，默认 60 s，可改可关。
- `AmmoChunkLeases` 的 `MAX_ACTIVE`/`MAX_PENDING` 满表仍可能因别的长期续租者（非破坏队列）发生；`status` 里能看到 `rejected` 与 EVENT 票数，若下次满表再开卡。
- 实体不掉血的原因未证（第 2 段）。
- 下次卡住请收集：`/radar_destruction status` 全部输出（卡住时和 `kick` 后各一次）、`/radar_munition` 状态、该时段 latest.log 中 `[weapon-destruction]`（含 `stalled`/`watchdog`）全部行、spark 一份、哪些武器打什么目标不掉血/不破坏、船是否刚离开视距/有人下线。

## 8 结果
- 提交：代码与文档 `c62a4943`；本行与编译说明为随后补记。
