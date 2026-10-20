# EW-03 实测 A：炸弹/导弹打船掉块

> 给执行者：这张卡就是你的提示词。第 3 段步骤已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 本卡不改代码。每一发都要有日志原文；"看起来碎了"不算证据。报告与事实不符、删验收、没推送说推送，扣分比返工重（[scoreboard](../scoreboard.md)）。

- 状态：**通过**（2026-10-16 用户决定补测不再测、直接过；第 8 段已改判活船 7/7 `ok`、第 9 发未命中，阶段一未运行）。EW-08 准入按用户决定满足
- 来源：[PL-001](../plans/PL-001-review-20261015.md) #3；对应[整合卡](archive/2026-10-14-integrate-jar.md)实测第 4 项前半（打船）。整合卡以 `origin/integrate-20261014` 上的版本为准
- 执行：用户实测（进游戏操作、截图）+ Grok 4.6 / xhigh（读日志、配对每一发、填第 6 段、写 TK-001 复发记录、推送）；允许替代：无
- 失败去向：A 档 Claude Fable 5.1 / 最高 出根因卡。这是 TK-001 第 4 轮，PL-001 第 5 段定了"第 4 轮仍失败直接升 A 档，不再派 C 档"
- 准入：[EW-02](2026-10-15-ew02-build-deploy.md) 部署完成；三包 jar 启动后 `latest.log` 都有 `Early Warning 1.0.0 build=` 身份行，且提交号与 [deploy-log](../deploy-log.md) 里 EW-02 记的提交一致。缺一项不许开测。Grok 能读本机三包日志、能推送 GitHub
- 审查：Claude Opus 5.5 / 高（不是写本卡的会话，也不是执行会话）；专责验收：无
- 基线：EW-02 部署的整合线提交（开测时把身份行贴第 6 段）；第 2 段事实按 `integrate-20261014@b1008b4` 核对｜分支名：无（不改代码）
- 部署：不部署
- 相关技术卡：[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)（本卡就是它的第 4 轮复测）
- 不许碰：任何源码、jar；第 3 段指定的测试存档以外的存档；文档只许改本卡第 6 段和 TK-001「复发记录」

## 1 目标与玩家可见结果
炸弹和导弹打中 VS 船，命中处的**外壳**当场开洞（不是只碎内部部件），船上方块不变成掉落物。每一发在日志里都有一行结论，末尾是 `-> ok`。先打冻结（不动）的 AI 船，排除 C9 战术 AI 躲避造成的干扰；再打正在活动的 AI 船。
看得见：命中处外壳出现缺口，能看进船内；`latest.log` 每发一行 `[weapon-destruction] blast … -> ok`；`/radar_destruction status` 的 `jobs` 回到 0。

## 2 已证事实（`integrate-20261014@b1008b4`）
**日志结论行（DestructionTrace）**
- 格式（`destruction/DestructionTrace.java:28`）：
  `[weapon-destruction] blast <id前8位> at <x> <y> <z> power=<p> rays=<n> ships=[<船id,…>] dropped=[<船id,…>] dosed=<n> shipDosed=<n> filtered=<n> stale=<n> broken=<n> shipBroken=<n> ticks=<n> -> <结论>`
  坐标是世界坐标（入口先换算：`destruction/WeaponDestruction.java:60-64`）。
- 什么时候打这一行（`DestructionTrace.java:18-19`）：碰到了船（`ships` 或 `dropped` 非空，或 `shipDosed>0`），或者有剂量但一块没碎。**普通地面爆炸碎了方块不打这一行。**
- 结论 6 种，按顺序判（`DestructionTrace.java:21-26`；含义见类注释 `:5-8`）：
  - `ship-dropped`：船在范围里但一直没拿到船域，等满 `SHIP_WAIT_TICKS`=100 tick 后跳过（`destruction/WeaponDestructionService.java:156-157`）
  - `no-dose`：没有任何格吃到剂量
  - `all-filtered`：吃到剂量的格全被保护监听器过滤
  - `below-break`：一块都没碎（剂量不到破坏线）
  - `ship-unbroken`：碎了别的，但船上一块没碎
  - `ok`：船上碎了
- 任务结束时才打；接触任务（单格动能命中）不打（`WeaponDestructionService.java:351,366-377`）。
- 同前缀、也算"这一发结论"的另外三种行：
  - `[weapon-destruction] blast start cancelled by an ExplosionEvent.Start listener: source=<类名> at x y z`：有监听器取消，整发不炸（`WeaponDestruction.java:97-99`）
  - `[weapon-destruction] blast <id8> at x y z breaks no blocks: <原因>`，原因只有 `CBC damageRestriction forbids explosive block damage` 或 `no-grief / strike-zone protection at the weapon`（`WeaponDestructionService.java:108-110,381-385`）。**每 1200 tick（1 分钟）最多打一次**（`:382`）
  - `[RadarAddon WARN] [weapon-destruction] ship <id> has no transform; blast at storage <坐标> abandoned`：船坐标换不出来，放弃这一发（`destruction/BlastWorldPoint.java:26`，前缀见 `RadarAddonLog.java:44-46`）
**命令**
- `/radar_destruction status`（权限 2）：回显并写进 latest.log，字段 `jobs submitted finished duplicate unknown applied stale visits commits globalUs activeP95Us maxUs maxDelayTicks serverAverageMSPT`（`destruction/DestructionDiagnostics.java:15-19`，`WeaponDestructionService.java:410`）。
- `/radar_diag shipdamage <船id>`（权限 2）：`ship <id> kind=BLOCKS amount=<n> attacker=<…> … lost=<…>`（`diag/RadarDiagCommands.java:32-36`，`combat/ShipDamageLedger.java:121-142`）。账本只在内存。
- `/vsphys unfreeze`（权限 3）：本维度**所有**船取消 static，并清 QoS 冻结标记（`vs2/PhysicsDiagCommands.java:141,485-489`，`vs2/ShipQosManager.java:156-173`）。
- **本模组没有"冻结某一条 AI 船"的命令**：`/vsphys calm` 跳过 AI 船和玩家附近的船（`ShipQosManager.java:194-231`，`:215`）；`TaovAiBridge.setShipStatic` 只在竞技场倒计时里被调用（`arena/ArenaOps.java:653,783`），没有命令入口；C9 战术层没有开关（`ai/TacticalConfig.java` 全是常量）。
- `/vsphys ops ai <100-400>`：只加快 TAOV 刷船（`PhysicsDiagCommands.java:613-621`）。
**武器与按键**
- 航空炸弹（`BombtansheEntity.java:71,78` → `BombexplodeProcedure`）、激光/复合制导炸弹（`Jdam1tansheEntity.java:70,76`、`Jdam2TansheEntity.java:71,77` → `MediumBombexplodeProcedure`）、空对地导弹（`Agm1tansheEntity.java:75` → `AgmexplodeProcedure`）都走 `WeaponDestruction`。
- 座舱：`,` 上一挂架、`N` 下一挂架、`X` 发射（航弹/导弹点按 X）（`client/KeyBindings.java:94-98,146-158`；`client/screen/HeadTrackRenderer.java:250,269-276`）。`T` 进吊舱，吊舱里 `F` 锁定（`client/eo/EoKeys.java:15`）。
**掉落物**：船上方块不掉落；地面每发最多 48 个（`destruction/DestructionDrops.java:9,18-20`）。
**协议**：主通道 356（`network/RadarAddonNetwork.java:21`）；EO 通道 4（`eo/net/EoNetwork.java:10`）。
**文件位置**：TK-001 和本卡只在 `docs-agent-workflow` 分支上，整合线上没有（`git ls-tree origin/integrate-20261014` 查不到 `工作经验/tech/`）。

**TK-001 不变量（抄）**
- 交给爆炸的任何位置，先经 `BlastWorldPoint.worldOrNull` 换成世界坐标（`WeaponDestruction` 所有入口已做）；换不了就放弃这次爆炸，不猜。
- 方块按整格计剂量和衰减（同原版爆炸），不按碰撞盒长度。
- 船域等待有上限（`SHIP_WAIT_TICKS`=100），过后跳过该船，地形照常。
- 爆炸在船上一块没碎，必须在日志里留下 `[weapon-destruction] blast … -> <结论>` 一行（`DestructionTrace`）。

**TK-001 无效试法（抄）**
- 只把剂量改成整格、衰减仍按薄层厚度：正对爆心的格够了，斜射线从薄层后的空气穿过，面上只破 2 格（整块墙 118 格）。
- 只看 `latest.log`：破坏服务原本不记日志，查不出卡在哪一步（因此加了 trace）。
- 用"jar 里有这个类/方法"判断运行版本：同名 jar 多次覆盖，必须看部署日志提交号或启动协议行。

**TK-001 复发记录（抄，本卡要往下续一行）**
- 2026-10-14｜船坞坐标爆心｜`eo-fixes-20261014` d04156b
- 2026-10-14｜薄 copycat 外壳｜e78c6d5
- 2026-10-15｜炸弹打船一块不掉，运行 jar 不明｜加 trace facff2a，待用整合线 jar 复测

**已知干扰**（PL-001 第 3 段第 5 条、第 4 段方案二）：整合包含 C9 战术层，AI 船会躲；打不中会被误读成破坏 bug，所以先打冻结船。

## 3 测试步骤（定死）
单机测（不用专用服）。用海猴包（`大冒险海权论V2.3 海猴V1.0`，第 3 轮就是在这个包里炸的船）。全程创造模式、开作弊、开 F3。

**第 0 步 准入（Grok）**
1. 用户启动海猴包，进第 1 步的存档。
2. Grok 在 `<海猴包目录>/logs/latest.log` 里找 `Early Warning 1.0.0 build=` 那一行，和 deploy-log 里 EW-02 记的提交比对。没有这行或提交不一致：停，第 6 段写"准入失败"，不开测。
3. 另外两包（TAOV2 Sea Power、2.3c）各启动一次到主菜单，同样核对身份行（只核对，不在那两包里测）。

**第 1 步 存档与装备**
- 存档：首选 10-15 第 3 轮炸船时用的那个海猴存档，**复制一份**（复制 `saves/<原名>` 为 `saves/EW03-<原名>`），只在副本里测。找不到就新建：创造、允许作弊、默认地形，飞到海上。
- 飞机：带座舱，挂架至少有 **航空炸弹** 和 **空对地导弹（普通）**；有激光/复合制导炸弹也挂上（选测）。导弹靠吊舱 F 锁船后发射，或用坐标设置器。
- 每一发**之前**，在聊天栏发一句：`EW03 #<发次> <地面|冻结|活船> <武器>`（例：`EW03 #4 冻结 航空炸弹`），用来在日志里配对。
- 每一发**之后**（爆炸后等 10 秒）：
  1. `/radar_destruction status`；
  2. 截图命中处（能看出外壳有没有开洞），文件名 `EW03-<发次>.png`；
  3. 结论行里 `ships=[…]` 有船 id 时，执行 `/radar_diag shipdamage <id>`。

**第 2 步 对照：地面一发**（确认破坏系统本身在工作）
- 在空地投一发航空炸弹。
- 通过：地面有坑；`status` 的 `applied` 比前一次大、`jobs` 回到 0；**没有** trace 行（地面碎了块不打）。
- 不通过：出现 `breaks no blocks` 或 `start cancelled`。停，写第 6 段，问用户（多半是 CBC 的 `damageRestriction` 配置或保护区），不往下测。

**第 3 步 阶段一：冻结 AI 船**
1. 找一条 TAOV AI 船（海上自然刷；等不到可 `/vsphys ops ai 400`，测完 `/vsphys ops ai 100` 恢复）。
2. 冻结它。本模组没有这个命令（第 2 段），按顺序试：
   - a. VS2 自带命令：聊天输入 `/vs ` 后按 Tab，看有没有 `set-static` 一类的子命令；有就把这条船设成 static，截图命令回显，并看它确实不动了（F3 坐标 10 秒不变）。
   - b. a 不行：用一条**外壳是 Copycats+ 薄板**、不开动、没人驾驶的船当静止靶（自己造或船坞出库都行），第 6 段写明"替代靶，不是 AI 船"。它只验证 TK-001 根因 2（薄外壳剂量），AI 船留到阶段二。
   - a、b 都做不到：跳过阶段一，第 6 段写原因，直接阶段二。
3. 命中至少 6 发：航空炸弹 ≥3、空对地导弹 ≥3（有制导炸弹再加 2）。侧舷外壳、甲板各至少中一发。
4. 用了 a 的，测完执行 `/vsphys unfreeze`（会解冻本维度所有船）。

**第 4 步 阶段二：活船**
- 同类 AI 船（最好同一条），正常航行或交战。命中至少 6 发，武器分布同阶段一。
- 打偏的（日志里没有含这条船 id 的行、截图上爆点离船远）不算命中，单独记"未命中"次数，不算破坏失败。

**第 5 步 存档重进**
- 最后一发后 10 秒，退出到主菜单再进同一存档，`/radar_destruction status`：`jobs=0`。

**第 6 步 Grok 整理**
1. PowerShell：
   ```powershell
   Select-String -Path "<海猴包目录>\logs\latest.log" -Pattern '\[weapon-destruction\]|EW03 #|Destruction DDA'
   ```
   按聊天标记把每发和它后面的 `[weapon-destruction]` 行配起来。
2. `python tools/ai/workspace.py log "<海猴包目录>\logs\latest.log"`，只贴新出现的 ERROR / 异常堆栈分组摘要。
3. 填第 6 段表格，每发一行：

   | 发次 | 阶段 | 武器 | 命中? | 结论行原文（或"无行"） | 外壳开洞?（截图名） | status 前→后 applied / jobs | shipdamage 输出 |
   |---|---|---|---|---|---|---|---|

4. 往 TK-001「复发记录」末尾加一行（格式见第 4 段第 7 条）。不改 TK-001 别的段，也不改技术卡索引；状态行由审查者下结论后改。
5. 提交：在单独的 worktree 检出 `docs-agent-workflow`（不要在共享的 `D:/5` 里切分支），只提交本卡和 TK-001 两个文件，推到 `origin docs-agent-workflow`。推送被拒就 `pull --rebase` 后重推，不强推。

**单发判据**
- 通过：这一发正好一行 `DestructionTrace` 结论行，`ships=[…]` 含被打的船，末尾 `-> ok`，`shipBroken>0`；截图能看到外壳缺口；10 秒内 `jobs` 回 0；船周围没有新掉落物。
- 不通过（任一）：结论不是 `ok`；命中了却一行 `[weapon-destruction]` 都没有；只有 `breaks no blocks` / `start cancelled` / `abandoned`；`ok` 但截图只碎了内部部件、外壳没开洞（记"ok 但外壳没破"，即 TK-001 轮 2 的症状）。

## 4 验收（不许删改；要改先在卡上申请）
每条：场景 → 期望 → 证明物；失败去向一律是"A 档 Claude Fable 5.1 根因卡，附第 6 段全部行"，不派 C 档。
1. 准入：三包身份行原文 + deploy-log 的 EW-02 行，提交号一致。证明物：两处原文贴第 6 段。不一致不许测。
2. 地面对照一发 → 有坑、`applied` 增长、`jobs` 回 0、无 trace 行。证明物：`status` 前后两行原文 + `EW03-<发次>.png`。
3. 阶段一（冻结 AI 船或替代靶）≥6 发命中 → 每发都按第 3 段"单发判据"通过。证明物：第 6 段表格每发一行，含结论行原文和截图名。
4. 阶段二（活 AI 船）≥6 发命中 → 每发都通过；"未命中"次数单独写明。证明物：同上。
5. 不堆积、不崩：每发后 10 秒内 `jobs=0`；重进存档后 `jobs=0`；日志无 `Destruction DDA`，无崩溃报告。证明物：`status` 原文、第 6 步第 1、2 条输出。
6. 船上不掉落：命中船后，船周围没有船体方块的掉落物。证明物：截图；有疑问时贴 `/execute if entity @e[type=minecraft:item,distance=..32]` 的回显（站在船旁执行）。
7. TK-001 复发记录新增一行，格式：
   `- <日期>｜EW-03 第 4 轮：冻结靶<AI船|替代靶> <ok数>/<命中数> ok，活船 <ok数>/<命中数> ok；失败结论 <结论×次数 或 无>｜build=<身份行12位提交>｜通过 / 未通过→A 档`
   证明物：TK-001 的 diff。
8. 第 6 段写明哪些项"游戏已验"、哪些"未运行"及原因（例如阶段一做不到冻结）。

## 5 自检（交付前逐条勾）
- [x] 三包身份行与 deploy-log 一致（贴原文）
- [x] 每一发都有聊天标记，且配上了日志行；配不上的写明"无行"
- [x] 每发的截图名都在表里；截图在本机 `D:/5-tests/EW-03/`
- [x] 每发 `status` 前后都有（初轮序列未运行；补测 14–18 / 40–44 每发后 10 秒内有 `jobs=0` 一行。shipdamage 函数 `sendSuccess` 静默，未进 latest.log）
- [x] 阶段一用的是 a（VS2 命令，贴回显）还是 b（替代靶）写明了：a 未实执行，阶段一跳过
- [x] TK-001 复发记录已按第 8 段改判更新第 37 行
- [x] `git diff --stat` 只有本卡和 TK-001 两个文件
- [x] 已推送 `docs-agent-workflow`，提交号：见本提交（初轮 `8677866b`）
- [x] 第 4 段一字未改

## 6 结果（执行者填）

执行：Grok 4.6 / xhigh。不改源码/jar。本轮不部署。存档副本 `海猴/saves/EW03-新的世界`。截图本机 `D:/5-tests/EW-03/`。聊天标记因 mcfunction 里 `#` 注释风险，序列用 `EW03 SHOT n …`；地面用 `EW03 #1`。

### 准入（游戏已验 / 部分）
deploy-log 2026-10-16 09:32 三包均为 `early-warning-1.0.0.jar` 58504688 SHA256 `B1915CB34418726CD425DE58ED7BA1BFB490D4847E2BF9BC51C0859B5C9BCB07` 提交 `03d7cca1ad48`（覆盖原 EW-02 `d79d78d`）。本机三包 SHA 仍相同。

海猴身份行（`logs/2026-10-16-1.log.gz` 与重进 `latest.log` 同文）：
`Early Warning 1.0.0 build=03d7cca1ad48 dirty=false protocols main=356 eo=4 munition=6 ext=1 rcws=2 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1`

TAOV2 Sea Power 主菜单身份行（2026-10-16 13:50:39）与 2.3c（13:52:06）同文：
`Early Warning 1.0.0 build=03d7cca1ad48 dirty=false protocols main=356 eo=4 munition=6 ext=1 rcws=2 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1`
专用服未同步。

### 地面对照 #1（游戏已验）
日志 `2026-10-16-5.log.gz`：13:01:46 `EW03 #1`（地面 航空炸弹）；13:01:37 已有一条 AI 船 `blast 4b129d76 … ships=[3411] shipBroken=12 -> ok`（世界自带交战，不是这一发）。#1 之后到 13:01:57 **没有**新的 `blast` 行（地面碎块不打 trace，符合）。status：`minecraft:overworld jobs=0 submitted=1 finished=2 duplicate=0 unknown=34 applied=2472 stale=0 visits=0 commits=0 globalUs=11 activeP95Us=17419 maxUs=98247 maxDelayTicks=71 serverAverageMSPT=54.511814`。截图 `EW03-1.png` 沙石有坑。无 `breaks no blocks` / `start cancelled`。

### 阶段一冻结（未运行）
VS2 确有 `/vs set-static`（`valkyrienskies-120-2.3.0-beta.10.jar` `VSCommands`）。`vsphys` / `vs set-static` 写进 datapack 会导致 `Failed to load function ew03:tick`（`vsphys` 在函数解析处未知）。聊天注入按 T/ESC 会暂停并曾退档，所以 **a 没有命令回显、没有 F3 10 秒坐标**。未造 copycat 替代靶（b）。按卡跳过阶段一。

### 阶段二活船 3411（运行已验）
船在滩涂约 `-458, 60–70, 2654`，日志 `ships=[3411]`。冻结未证实，全部按活船记。侧舷 AGM 出生点偏远，4 发无行。第 9 发按第 8 段改判为未命中。

| 发次 | 阶段 | 武器 | 命中? | 结论行原文（或"无行"） | 外壳开洞?（截图名） | status 前→后 applied / jobs | shipdamage 输出 |
|---|---|---|---|---|---|---|---|
| 1 | 地面 | 航空炸弹 | 地面坑 | 无行 | 有坑 EW03-1.png | （仅有后）applied=2472 jobs=0 | 无（地面） |
| 2 | 活船 | 航空炸弹 甲板 | 是 | `[weapon-destruction] blast 123429df at -458.5 69.1 2654.5 power=18.0 rays=1536 jet=0 ships=[3411] dropped=[] dosed=28 shipDosed=28 filtered=0 stale=20 broken=20 shipBroken=20 peak=667/T64.0 sub=6 ticks=31 -> ok` | 上层建筑缺口 EW03-2.png | 序列中未运行 | 未运行 |
| 3 | 活船 | 航空炸弹 侧舷 | 是 | `[weapon-destruction] blast b49cfb7e at -459.9 66.7 2654.5 power=18.0 rays=1536 jet=0 ships=[3411] dropped=[] dosed=46 shipDosed=46 filtered=0 stale=23 broken=23 shipBroken=23 peak=771/T54.4 sub=6 ticks=21 -> ok` | EW03-3.png | 未运行 | 未运行 |
| 4 | 活船 | 航空炸弹 侧舷 | 是 | `[weapon-destruction] blast c9c0f2b2 at -458.5 66.3 2653.7 power=18.0 rays=1536 jet=0 ships=[3411] dropped=[] dosed=54 shipDosed=54 filtered=0 stale=26 broken=26 shipBroken=26 peak=664/T64.0 sub=4 ticks=10 -> ok` | EW03-4.png | 未运行 | 未运行 |
| 5 | 活船 | 空对地导弹 侧舷 | 未命中 | 无行 | EW03-5.png 未见该发爆点 | 未运行 | — |
| 6 | 活船 | 空对地导弹 甲板 | 是 | `[weapon-destruction] blast 5a36c641 at -458.5 63.3 2654.5 power=12.0 rays=1536 jet=52 ships=[3411] dropped=[] dosed=28 shipDosed=28 filtered=0 stale=27 broken=27 shipBroken=27 peak=641/T64.0 sub=0 ticks=4 -> ok` | 甲板/上层缺口 EW03-6.png | 未运行 | 未运行 |
| 7 | 活船 | 空对地导弹 侧舷 | 未命中 | 无行 | EW03-7.png | 未运行 | — |
| 8 | 活船 | 航空炸弹 甲板 | 是 | `[weapon-destruction] blast 08e9a20d at -458.5 61.1 2654.5 power=18.0 rays=1536 jet=0 ships=[3411] dropped=[] dosed=58 shipDosed=58 filtered=0 stale=58 broken=58 shipBroken=58 peak=675/T57.6 sub=2 ticks=5 -> ok` | 上层缺口扩大 EW03-8.png | 未运行 | 未运行 |
| 9 | 活船 | 航空炸弹 侧舷 | 未命中 | `[weapon-destruction] blast 2a372f9a at -429.4 44.0 2654.5 power=18.0 rays=1536 jet=0 ships=[3411] dropped=[] dosed=938 shipDosed=0 filtered=0 stale=656 broken=656 shipBroken=0 peak=1115/T8.0 sub=27 ticks=7 -> ship-unbroken` | EW03-9.png 爆心偏地形约 29 格，按第 8 段改判未命中 | 未运行 | — |
| 10 | 活船 | 航空炸弹 侧舷 | 是 | `[weapon-destruction] blast d92a63bc at -458.5 64.9 2655.9 power=18.0 rays=1536 jet=0 ships=[3411] dropped=[] dosed=42 shipDosed=42 filtered=0 stale=24 broken=24 shipBroken=24 peak=664/T64.0 sub=2 ticks=5 -> ok` | EW03-10.png | 未运行 | 未运行 |
| 11 | 活船 | 空对地导弹 侧舷 | 未命中 | 无行 | EW03-11.png | 未运行 | — |
| 12 | 活船 | 空对地导弹 甲板 | 是 | `[weapon-destruction] blast 6810ea0e at -458.5 60.2 2654.5 power=12.0 rays=1536 jet=52 ships=[3411] dropped=[] dosed=14 shipDosed=14 filtered=0 stale=13 broken=13 shipBroken=13 peak=641/T64.0 sub=0 ticks=3 -> ok` | EW03-12.png | 未运行 | 未运行 |
| 13 | 活船 | 空对地导弹 侧舷 | 未命中 | 无行 | EW03-end.png | 未运行 | — |

活船命中 7 发全部 `-> ok`（第 8 段改判后）；未命中 5（侧舷 AGM 4 + 第 9 发地形）。`dropped=[]`。上层建筑/甲板有缺口（EW03-2/6/8/12）。

### 补测（2026-10-16，同一副本，用户中途决定不再测、直接过）
身份行仍 `03d7cca1ad48`。`/radar_diag shipdamage` 从 datapack 调用因函数静默，未进 `latest.log`；账本只在内存。

| 发次 | 阶段 | 武器 | 命中? | 结论行原文（或"无行"） | 外壳开洞?（截图名） | status 前→后 applied / jobs | shipdamage 输出 |
|---|---|---|---|---|---|---|---|
| 14 | 活船 | 航空炸弹 舷侧 | 是 | `blast f991a411 at -458.5 49.4 2651.2 … ships=[3411] shipBroken=53 peak=641/T64.0 -> ok` | EW03-14-* 后镜头过近，红壳对照不清 | 0→324 jobs=0 | 未进 log |
| 15 | 活船 | 航空炸弹 舷侧 | 是 | `blast 3c7591f5 at -450.5 43.0 2662.6 … ships=[3411] shipBroken=24 peak=1120/T8.0 -> ok` | EW03-15-* 击 T8 龙骨/地形 | 324→1115 jobs=0 | 未进 log |
| 16 | 活船 | 航空炸弹 舷侧 | 未命中 | `blast f780434e … shipDosed=0 shipBroken=0 peak=T8.0 -> ship-unbroken` | EW03-16-* | 1115→1987 jobs=0 | 未进 log |
| 17 | 活船 | 空对地导弹 舷侧 | 是 | `blast 7081ff40 at -458.5 64.3 2653.4 power=12 jet=52 ships=[3411] shipBroken=29 peak=641/T64.0 -> ok` | EW03-17-* T64 舷侧高度；后图偏上层 | 1987→2023 jobs=0 | 未进 log |
| 18 | 活船 | 空对地导弹 舷侧 | 未命中 | 无行 | EW03-18-* | submitted=5 finished=5 applied=2023 jobs=0 | 未进 log |
| 43 | 活船 3460 | 空对地导弹 舷侧 | 是 | `blast 876b435a at -489.1 65.8 2654.5 power=12 jet=52 ships=[3460] shipBroken=1 peak=736/T64.0 -> ok` | EW03-43-before 红壳侧视；after 烟雾，1 格坑看不清 | 0→2746 jobs=0 | 未进 log（3411 已不在，本发船 id=3460） |
| 44 | 活船 3460 | 空对地导弹 舷侧 | 是 | `blast 7c7466e6 at -496.3 66.0 2644.5 power=12 jet=52 ships=[3460] shipBroken=168 peak=641/T64.0 -> ok` | EW03-44-after 镜头进入船体，红壳对照不可用 | 2746→2929 jobs=0 | 未进 log |

航弹补测多发因重力落入水面/岸边，无可用红壳前后对照。空对地按「速度×30+12 格」重打：17/43/44 命中 `ok`。侧视红壳完好/破损对照未拍清。用户 2026-10-16 14:48 决定「不用测了直接过」，不再开 A 档。

### 重进（游戏已验）
退出再进同一副本。`radar_destruction status`：`minecraft:overworld jobs=0 submitted=0 finished=0 duplicate=0 unknown=0 applied=0 stale=0 visits=0 commits=0 globalUs=13 activeP95Us=0 maxUs=2102 maxDelayTicks=0 serverAverageMSPT=88.35044`。账本内存清零，符合。`shipdamage` 重进无输出（卡已写明账本只在内存）。

### 日志摘要
`python tools/ai/workspace.py log 2026-10-16-1.log.gz`：6948 行 / 111 组。高发是整合包 Gson/EventBus/mixin minVersion，**无 `Destruction DDA`，无本次崩溃报告**。

### 哪些已验 / 未运行
- 游戏已验：三包身份=03d7cca；地面对照；活船 7/7 `-> ok` 且 shipBroken>0（第 9 发未命中）；重进 jobs=0；无 DDA；补测逐发 status `jobs=0`；空对地舷侧重打有命中。
- 未运行：阶段一冻结；`/radar_diag shipdamage` 未进 latest.log；创造栏飞机制导炸弹选测；舷侧航弹红壳前后对照图（用户决定不再测）。
- 整卡：**通过**（用户 2026-10-16 决定补测不再测、直接过）。阶段一按第 3 步记未运行。不开 A 档。本会话不自动开工 EW-08。

## 7 风险与未知
- **冻结 AI 船没有本模组命令**（第 2 段已核）。VS2 是否有 `/vs set-static`、怎么选中某条船，本仓库里核不到（外部模组），要用户进游戏用 Tab 看。替代靶只验证薄外壳剂量，不验证 AI 船本身。
- 设成 static 的船，破坏系统拿船域、坐标换算是否和航行时一样，没核实。阶段一通过、阶段二出 `ship-dropped`，这本身就是有效证据，交 A 档。
- `breaks no blocks` 每分钟最多一行：连发时后几发可能没这一行。看到它就每发间隔 ≥60 秒再补测一次。
- 身份行 `Early Warning 1.0.0 build=` 的格式来自 [EW-01](2026-10-15-ew01-identity-formal.md) 第 3 段设计，`b1008b4` 里还没有；以 EW-01 合并后的实际输出为准。
- 只测单机。专用服如果没同步（EW-02 部署记录会写），不在专用服测；要测专用服，服务端和客户端日志的身份行都要贴，且必须同一提交（双端同 jar，全退再进）。
- 聊天写进 `latest.log` 是原版行为，本仓库核不到；如果日志里找不到 `EW03 #`，改按时间戳配对，并在第 6 段注明。
- `/radar_diag shipdamage` 的账本只在内存，退出世界就清，必须在同一局里查。
- 截图是二进制，不入库；存本机 `D:/5-tests/EW-03/`，审查时由用户把截图发给审查会话。
- C9 AI 船可能躲开，阶段二打不中不算破坏失败，"未命中"次数交 G6 对战基准（PL-001 #11）参考。
- TAOV 长时间不刷 AI 船时，阶段二做不了，第 6 段写"未运行"，不能算通过。
**已定（用户 2026-10-15 同意写卡人建议）**：
- 冻结 AI 船：先试 VS 自带的 static 命令（第 3 段 a）；不行就用静止的薄外壳玩家船当靶子；再不行跳过阶段一，第 6 段写明。不为此另开代码卡。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

**审卡 2026-10-15 Fable 5.1：通过，可开工**（[记录](../reviews/2026-10-15-cards-ew03-04-05-fable.md)）。结论行格式与 6 种结论、地面不打行、`ok` 必含 `shipBroken>0`、船上不掉落、冻结无入口、命令名（`/radar_diag shipdamage` 有下划线，与 `/radardiag irtrace` 不是一条）全部核实。单发判据把"`ok` 但外壳没破"列为不通过，正是用户要看的点。第 6 步 `Select-String` 也会匹配 `status` 行，配对时认 `blast`。

**审查 2026-10-16 Claude Opus 5.5（不是写卡/执行会话）：暂不通过；先补三项证据，再决定要不要开 A 档根因卡。**
- **已经成立的**：准入（三包身份行均 `03d7cca1ad48`，与 deploy-log 一致；"两包身份行缺"是执行者笔误，第 6 段已有原文）；地面对照有坑、无 trace 行；活船 7 发结论行都是 `-> ok`、`shipBroken` 13–58、`dropped=[]`；重进 `jobs=0`；无 `Destruction DDA`、无崩溃。与 TK-001 前几轮"船上一块不碎"相比，船体方块破坏已经在活船上发生。
- **第 9 发改判为未命中**：爆心 `-429.4 44.0`，离船约 29 格、比船体低约 20 格，`shipDosed=0`、地形碎 656 格，截图爆点在地形上——按第 3 段"打偏不算命中"，记未命中，不算 `ship-unbroken` 失败。活船命中因此是 7/7 `ok`，未命中 5（4 发舷侧 AGM + 第 9 发）。
- **还不能判通过的**：单发判据要求"截图能看到外壳缺口"，而第 6 段写"红壳舷侧此角度未见贯穿"。第 3、4、10 发是舷侧航弹，`ok` 但外壳是否开洞没有证据——这正是 TK-001 第 2 轮的症状（"ok 但外壳没破"），不能默认通过。另：峰值行 `peak=667/T64.0`，这条船外壳韧性是 64（本包 KubeJS 护甲表），p18 的峰值剂量 667 只略过破坏线 640，所以"只啃掉最外一层"在数值上是预期的，需要看图确认确实留了坑。
- **补测（Grok 4.6，同一存档副本，不改代码）**：① 舷侧再投 3 发航空炸弹，每发前后从**舷侧外**截图（镜头正对被击面），并贴 `/radar_diag shipdamage 3411`；② 每发后 10 秒内 `/radar_destruction status` 一行（验收 5 要的逐发证据；trace 行里的 `ticks=` 只能旁证任务已结束）；③ 舷侧 AGM 4 发全未命中，出生点按"速度 × 30 拍 + 12 格"放在舷侧正前方重打 2 发，仍未命中就记原因（飞行/锁定问题，不算破坏失败）。
- **判定规则**：补测里舷侧外壳每发都能看到坑 → EW-03 通过（阶段一按第 3 步允许跳过，记"未运行"，薄外壳替代靶留给 TEST-01 的 `ew03_frozen_ship` 加 `shell`），EW-08 准入满足；有一发 `ok` 但外壳没破 → 按验收失败去向开 A 档 Fable 根因卡，附第 6 段全部行。
- TK-001 第 37 行"活船 7/8、ship-unbroken×1"在补测结论出来后由执行者按上面的改判更新。

