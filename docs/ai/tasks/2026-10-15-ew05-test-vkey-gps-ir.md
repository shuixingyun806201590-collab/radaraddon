# EW-05 实测 C：V 键、GPS、掉落物与帧率、红外锁

> 给执行者：这张卡就是你的提示词。第 3 段步骤已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 本卡不改代码。每项写 通过 / 不通过 / 未运行，附截图、日志原文或数字；"感觉还行"不算结论。

- 状态：可开工（Fable 审卡要求的第 2 段更正与第 7 段补句已改，2026-10-15；准入 EW-02 已部署 `7f97e89`）
- 来源：[PL-001](../plans/PL-001-review-20261015.md) #5；对应[整合卡](2026-10-14-integrate-jar.md)实测第 1、4（后半）、5、6 项。整合卡以 `origin/integrate-20261014` 上的版本为准
- 执行：用户实测（进游戏操作、截图）+ Grok 4.6 / xhigh（读日志、整理、填第 6 段、推送）；允许替代：无
- 失败去向：C 档本机 Grok 4.7 / xhigh 返修卡；标了"导引头参数"的项另加专责验收 GPT 6 Astra
- 准入：[EW-02](2026-10-15-ew02-build-deploy.md) 部署完成；三包 jar 启动后 `latest.log` 都有 `Early Warning 1.0.0 build=` 身份行，且提交号与 [deploy-log](../deploy-log.md) 里 EW-02 记的提交一致。缺一项不许开测。Grok 能读本机日志、能推送 GitHub
- 审查：Claude Opus 5.5 / 高（不是写本卡的会话，也不是执行会话）；专责验收：GPT 6 Astra（只看第 4 段标"导引头参数"的项）
- 基线：EW-02 部署的整合线提交（开测时把身份行贴第 6 段）；第 2 段事实按 `integrate-20261014@b1008b4` 核对｜分支名：无（不改代码）
- 部署：不部署
- 相关技术卡：[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)（掉落物与破坏同一系统；本卡只看地面，打船归 [EW-03](2026-10-15-ew03-test-ship-blast.md)）
- 不许碰：任何源码、jar；测试存档以外的存档；文档只许改本卡第 6 段

## 1 目标与玩家可见结果
- V 键：一发炸弹/导弹炸完后在吊舱里按 V，提示没有可控弹，镜头不再飞回爆点。
- GPS：吊舱跟踪目标或对准地面按 M，状态区出现 `GPS SET`、画面有菱形；同机火控雷达座位的 GPS 武器能发射，朝这个点飞。
- 掉落物与帧率：炸弹炸地面，地上只有零星掉落物（每发最多 48 个），不再上万；投弹后帧率不再掉到 21。
- 红外锁：近距格斗弹对 TAOV AI 飞机，圈下原因从 `WARM …` 走到 `LOCK`，不再卡在 `COLD H0<…`。

## 2 已证事实（`integrate-20261014@b1008b4`）
**V 键（吊舱里）**
- 吊舱里 `V` = 弹头视图（`client/eo/EoKeys.java:19`；处理 `client/LaserPodClientController.java:1527-1531`）。没有可控弹时提示 `附近无可控弹药`（`:388-391`）；上一发已爆炸、本机看不到它时不再复活它（`:374-382`，提交 `9483b6e`）。
- `[` / `]` 没有在途弹时提示 `没有在途弹药`（`:405-409`）。提示显示在吊舱 HUD 上（`client/eo/EoTgpHud.java:80`）。
- 已在弹头视角里时按 `V` 是退出（`client/MissileChaseCamController.java:384-387`）。
- 座舱里（不在吊舱）`V` 默认是"机载 HUD 电子战模式"（`client/KeyBindings.java:109-113`，`client/screen/HeadTrackRenderer.java:343,393`），不是本项要测的功能。
**GPS**
- 吊舱里 `M` 装定 GPS（`EoKeys.java:24`；服务端入口 `eo/EoStationRuntime.java:89`）。有人在吊舱时，准星点由 `LaserTargetingPodBlockEntity.updateAim`（`:619-627`）取 `WorldShipRayClip.hitOrEnd(tip, tip+look·MAX_LASE_RANGE)`，`MAX_LASE_RANGE=5000`（`:71`）；射线**没打中时返回终点**（`WorldShipRayClip.java:122-123`），`aimRange` 就是 5000。`designateGps`（`EoStationRuntime.java:265-276`）只检查 `getAimRange()>8` 和坐标有限——所以**对天按 M 会把 GPS 装定在 5000 格外的天上**，动作栏照样显示 `GPS 已装定 <x> <y> <z>`，状态区照样 `GPS SET R 5000`。`准星无地面交点，无法装定GPS`（`:270`）只在坐标非有限时出现，实际几乎不可达。（Fable 审卡 2026-10-15 更正）
- 退出吊舱会清掉吊舱自己的 GPS 点（`EoStationRuntime.java:51` `close()` 里 `designatedGps=null`）。
- 装定后推给同机的机载火控雷达（`EoStationRuntime.java:273` → `airborne/AirborneCrewBus.java:96-100` → `AirborneFcrBlockEntity.designateFromEo`，`block/entity/AirborneFcrBlockEntity.java:359`）。"机载火控雷达"是双座武器官座（语言文件 `block.radaraddon.airborne_fcr.tooltip`）。
- 火控雷达绑定挂架时只认已装载的 GPS 挂架，否则提示 `请选择已装载的 GPS 挂架（炸弹/巡航/AGM/ARM/弹道）`（`airborne/AirbornePgBoard.java:419-421`）。
- 状态区显示 `GPS SET R <距离>`（`EoTgpHud.java:239-244`）。
**掉落物与帧率**
- 爆炸掉落：概率 1/威力，船上方块不掉，**每发最多 48 个**（`destruction/DestructionDrops.java:9,13-20`）。
- `/radar_destruction status`（权限 2）输出 `jobs … applied … serverAverageMSPT=…`，并写进 latest.log（`destruction/DestructionDiagnostics.java:15-19`，`WeaponDestructionService.java:410`）。
- 普通地面爆炸碎了方块**不打** `[weapon-destruction] blast … -> …` 行（`destruction/DestructionTrace.java:18-19`）；出现 `breaks no blocks` 或 `start cancelled` 说明被配置/保护挡了（`WeaponDestructionService.java:108-110,381-385`；`WeaponDestruction.java:97-99`）。
- 墙上显示屏的弹头画面只在玩家离屏 12 格内才拍（`client/display/MissileChaseFeedCapture.java:133`；提交 `032bbbe`：所有弹头画面按上次耗时退避，原来投弹后掉到约一半帧率）。
- `/vsphys ops items`（权限 3）把掉落物扫进回收站并报数量，刚掉约 5 秒内的跳过（`vs2/PhysicsDiagCommands.java:141,633-640`）。
**红外锁**
- 座舱：`,`/`N` 选空空挂架；`X` 或空格开预热圈；锁定后空格发射；未锁时空格关圈（`HeadTrackRenderer.java:250,279-299`；`client/hmd/AamFireGate.java:56-60`）。
- 圈上方文字：`LOCK` / `捕获中` / `CUE` / `IR RDY` / `SLV`；锁定后圈下 `SPC FIRE`；未锁时圈下是服务端原因（`client/hmd/AamWarmupClient.java:338-351`）。
- 原因文字（`guidance/aam/IrCaptureDetail.java:14-46`；`AamFireGate.java:66-74`）：判定码 `CAPT NONE MISM DENY OWN FRND STALE LOST FOV COLD OCCL WARM`，带测量值，例如 `FOV 23.4>18.0`、`COLD H0<15000`、`WARM <角>/<锥> R<距> H<热>`、`DENY <原因>`；没收到回执 `NO ACK`，收到但被丢弃 `ACK REJ`。冷目标门限 `IrHeatIndex.COLD_GATE`（`guidance/aam/IrHeatIndex.java:31`）。
- `/radardiag irtrace on|off`（权限 2）开关单发追踪，`/radardiag irtrace` 列出最近 32 条，每条 `<shotId> <阶段> <详情>`；默认关，关掉或退出世界就清空（`diag/RadarDiagCommands.java:24-31,73-83`；`guidance/aam/IrShotTrace.java:16,28-31,38-39,58`）。**必须发射前打开**。
- 近距离空空格斗导弹 = 红外弹（`block.radaraddon.countermeasurelauncher.description_0` 写明"红外弹（防空、近距空空）"）。
**协议**：主通道 356（`network/RadarAddonNetwork.java:21`）；EO 通道 4（`eo/net/EoNetwork.java:10`）。

## 3 测试步骤（定死）
单机测（不用专用服）。用海猴包（`大冒险海权论V2.3 海猴V1.0`）。创造模式、开作弊、开 F3。截图存本机 `D:/5-tests/EW-05/`，文件名 `EW05-<项号>-<说明>`。每项开始前在聊天发 `EW05 C<项号>`。

**第 0 步 准入（Grok）**：同 [EW-03](2026-10-15-ew03-test-ship-blast.md) 第 3 段第 0 步——海猴包身份行与 deploy-log 一致；另两包启动到主菜单各核对一次。不一致就停。

**第 1 步 准备**
- 存档：新建"EW05"，创造、允许作弊、默认地形，靠海；找一块平坦空地（下面叫"靶地"）。
- 载机：带座舱的 VS 飞机，同机装光电吊舱 + **机载火控雷达**（第二个座位）。挂架：航空炸弹 ≥2、中型航空炸弹 ≥1、复合制导炸弹（或别的 GPS 挂架：炸弹/巡航/AGM）≥1、近距离空空格斗导弹 ≥2。
- 视频设置：最大帧率"无限制"，垂直同步关，记下设置截图。

**C1 V 键**（整合卡 5）
1. `T` 进吊舱，锁定靶地上一点，投一发航空炸弹（从座舱 `X`，或吊舱选挂架发射）。
2. 等它炸完 3 秒，在吊舱里按 `V`。期望：HUD 提示 `附近无可控弹药`（或进的是别的、还在飞的弹）；镜头**不**飞回爆点。
3. 按 `[`、`]` 各一次。期望：`没有在途弹药`。
4. 重复 1–3 一次（共两发）。
- 证据：每次按 V 后一张截图（能看到提示和镜头位置）。

**C2 GPS**（整合卡 6）
1. 退出再进吊舱（清掉旧点），不锁任何东西，对准天空按 `M`。期望：状态区**不**出现 `GPS SET`（提示文字可能看不到，见第 2 段）。截图。
2. 锁住一条船（`PT`）按 `M`。期望：屏幕下方动作栏 `GPS 已装定 x y z`；状态区 `GPS SET R <距离>`；画面上有菱形。截图（要拍到动作栏，它几秒后消失）。
3. 解锁（`G`），对准靶地一点按 `M`。期望同上，`R` 距离随之变化。记下动作栏里的坐标。截图。
4. 退出吊舱，坐到同机**机载火控雷达**座位，选 GPS 挂架，发射。期望：能发射，弹朝第 3 步的点飞。记落点坐标（F3 看坑中心），算与 GPS 点的水平距离。
- 证据：四张截图 + 第 3 步坐标 + 落点坐标 + 距离。

**C3 掉落物**（整合卡 4 后半）
1. 站靶地旁，`/kill @e[type=minecraft:item]` 清场；`/radar_destruction status` 记一行。
2. 在靶地投一发航空炸弹。等 10 秒。
3. `/execute if entity @e[type=minecraft:item]`，记回显里的数量；`/radar_destruction status` 再记一行。截图地面。
4. 清场后换中型航空炸弹重复 2–3。
- 期望：每发数量 ≤48；`applied` 增长、`jobs` 回 0；日志没有 `breaks no blocks` / `start cancelled`。

**C4 帧率**（整合卡 4 后半 + 整合包"投弹后掉到 21 帧"一条）
1. 站在离靶地约 30 格、能看到靶地的地方，不动 10 秒，记 F3 左上帧数（基线）和 F3 左侧 `Integrated server @ … ms ticks` 的数（基线 MSPT）。
2. 投一发航空炸弹（另一个人投，或自己从座舱投完马上回到同一位置朝向），爆炸后 30 秒内每 5 秒记一次帧数和 MSPT，取最低帧数、最高 MSPT。
3. 爆炸后 30 秒执行 `/radar_destruction status`，记 `serverAverageMSPT`。
4. 墙屏：船上有传感器显示屏的话，站在**离屏 12 格外**看着它，发射一枚导弹，记飞行中帧数；再站到 12 格内重复。
- 证据：每次读数一张 F3 截图，第 6 段列成表。

**C5 红外锁**（整合卡 1）
1. `/radardiag irtrace on`。
2. 找一架 TAOV AI 飞机（自然刷；等不到可 `/vsphys ops ai 400`，测完 `/vsphys ops ai 100`）。确认它在开车飞行（不是停着的冷机）。
3. 座舱选近距格斗弹挂架，按 `X` 或空格开预热圈，把小圈压在 AI 机上不动。每 2 秒截一张圈下文字，直到出现 `LOCK` 或满 20 秒。
4. 出现 `LOCK`（圈下 `SPC FIRE`）后按空格发射。
5. 立即 `/radardiag irtrace`，截图回显（Grok 在 latest.log 里能找到原文就一并贴，找不到以截图为准）。
6. 再锁一次、发一次（共两发）。
- 期望：圈下原因走 `WARM …` → `LOCK`；20 秒内不出现持续的 `COLD H0<…`、`NO ACK`、`ACK REJ`；irtrace 有这次发射的行。

**第 2 步 Grok 整理**
1. `Select-String -Path "<海猴包目录>\logs\latest.log" -Pattern 'EW05 C|\[weapon-destruction\]'`，按聊天标记分项贴原文（`status` 输出也会被这条匹配到）。
2. `python tools/ai/workspace.py log "<海猴包目录>\logs\latest.log"`，贴新出现的 ERROR / 异常堆栈分组摘要，标出在哪一项。
3. 填第 6 段表格：

   | 项 | 结果 | 数字（数量 / 帧数 / MSPT / 距离） | 截图名 | 日志原文 |
   |---|---|---|---|---|

4. 提交：在单独的 worktree 检出 `docs-agent-workflow`（不在共享 `D:/5` 里切分支），只提交本卡，推到 `origin docs-agent-workflow`；被拒就 `pull --rebase` 重推，不强推。

## 4 验收（不许删改；要改先在卡上申请）
每条：场景 → 期望 → 证明物 → 失败去向。"返修"= C 档本机 Grok 4.7 / xhigh 返修卡；"导引头参数"= 返修卡另加专责验收 GPT 6 Astra。
1. 准入：三包身份行与 deploy-log 一致。证明物：原文。不一致不许测。
2. C1：两发都在爆炸后按 V 得到 `附近无可控弹药`（或进入另一枚仍在飞的弹），镜头不飞回爆点；`[`/`]` 得到 `没有在途弹药`。证明物：截图。失败 → 返修。
3. C2 装定：锁船、对地两种都出动作栏 `GPS 已装定` + 状态区 `GPS SET R` + 菱形；对天按 M 不出现 `GPS SET`。证明物：三张截图（动作栏不进日志，只能截图）。失败 → 返修。
4. C2 发射：火控雷达座位能发射 GPS 武器，弹朝装定点飞；落点与装定点的水平距离写进第 6 段。证明物：截图 + 坐标 + 距离。发不出去 → 返修；能发但偏差大 → 返修 + **导引头参数**（偏差数字交 GPT 6 Astra 判断，本卡不定门槛）。
5. C3：每发地面掉落物 ≤48；`applied` 增长、`jobs` 回 0；无 `breaks no blocks` / `start cancelled`。证明物：两发各自的数量回显 + `status` 前后原文。失败 → 返修（若是破坏任务不结束、`jobs` 不回 0，同时在 TK-001 复发记录里提一句，由审查者决定是否转 A 档）。
6. C4：投弹后 30 秒内最低帧数 ≥ 基线的 70%，且不出现 ≤25 帧；12 格外看墙屏时导弹飞行中帧数 ≥ 基线的 70%。证明物：读数表 + F3 截图 + `serverAverageMSPT`。失败 → 返修。
7. C5：两发都在 20 秒内从 `WARM …` 到 `LOCK` 并发射；irtrace 有记录。证明物：圈下文字截图序列 + irtrace 回显截图（日志里有原文就一并贴）。卡在 `COLD H…`、`OCCL`、`FOV` → 返修 + **导引头参数**；`NO ACK` / `ACK REJ` → 返修（网络/会话问题）。
8. 整个测试期间日志没有新的异常堆栈；有就贴分组摘要并标在哪一项。证明物：第 2 步第 2 条输出。
9. 第 6 段写明每项"游戏已验 / 未运行（原因）"，未运行不记通过。

## 5 自检（交付前逐条勾）
- [ ] 三包身份行与 deploy-log 一致（贴原文）
- [ ] C1–C5 每项都有 结果 / 数字 / 截图名；未运行写了原因
- [ ] C2 写了落点坐标和距离；C3 两发数量；C4 读数表；C5 原因文字序列
- [ ] irtrace 在发射前已打开（截图里能看到"红外追踪开"）
- [ ] 不通过项按"返修"和"导引头参数"分好组
- [ ] 日志异常分组摘要已贴（没有就写"无"）
- [ ] `git diff --stat` 只有本卡（贴输出）
- [ ] 已推送 `docs-agent-workflow`，提交号：
- [ ] 第 4 段一字未改

## 6 结果（执行者填）

## 7 风险与未知
- 身份行 `Early Warning 1.0.0 build=` 的格式来自 [EW-01](2026-10-15-ew01-identity-formal.md) 第 3 段设计，`b1008b4` 里还没有；以 EW-01 合并后的实际输出为准。
- 只测单机。专用服如果没同步，不在专用服测；要测专用服，服务端和客户端身份行都要贴，必须同一提交（双端同 jar，全退再进）。红外回执（`NO ACK`/`ACK REJ`）在单机几乎不受延迟影响，单机通过不代表专用服通过。
- `V` 在座舱是"电子战模式"，在吊舱是"弹头视图"，同一默认键；C1 必须在吊舱里按。
- 火控雷达座位怎么选 GPS 挂架、用哪个键发射，本卡只核到"绑定挂架只认 GPS 挂架"（`AirbornePgBoard.java:419-421`），没有核到完整操作；用户按平时用法做，第 6 段写清实际按了什么。吊舱关闭时会清掉自己的 GPS 点（`EoStationRuntime.java:51`），火控雷达那边是否保留没核实；C2 第 4 步发不出去时，先回吊舱重新 `M` 再换座位试一次。
- 单人只能坐一个座位，C2 第 4 步要换座位；有第二个玩家更好。
- C4 的 70% 和 25 帧是本卡定的判据（原问题是投弹后约 21 帧），不是代码里的常数；基线帧数本身很低（<40）时第 6 段注明，由审查者判断。
- F3 的 `Integrated server @ … ms ticks`、`/execute if entity`、`/kill @e[type=…]` 是原版功能，本仓库核不到。
- 动作栏消息（`GPS 已装定`、`附近无可控弹药` 一类 HUD 提示）按原版不进 `latest.log`，只能截图；`/radardiag irtrace` 的命令回显是否进日志也没核实，截图为准。
- **C2 第 1 步按现码预计不通过，根因已知**：`designateGps` 不区分射线未命中，对天按 M 会装定到 5000 格外并显示 `GPS SET R 5000`。看到这个就记"不通过 → 返修"，不用再查。返修修法：`updateAim` 记下是否命中（或 `aimRange ≥ MAX_LASE_RANGE−1` 视为未命中），`designateGps` 遇未命中拒绝、发动作栏提示，不推给火控。
- TAOV 刷不出 AI 飞机时 C5 记"未运行"，不能算通过；`/vsphys ops ai` 只加快刷新，不保证刷飞机。
- 截图不入库，存本机 `D:/5-tests/EW-05/`；审查时由用户发给审查会话。
- 聊天写进 `latest.log` 是原版行为，本仓库核不到；找不到 `EW05 C` 就按时间戳对。
**已定（用户 2026-10-15 同意写卡人建议）**：
- C4 帧率判据按本卡：投弹后 30 秒内最低帧 ≥ 基线的 70%，且不出现 ≤25 帧。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

**审卡 2026-10-15 Fable 5.1：修后开工，不复审**（[记录](../reviews/2026-10-15-cards-ew03-04-05-fable.md)）。V 键、掉落上限、墙屏 12 格、红外原因文字与 irtrace、GPS 推给火控（吊舱 `close()` 不清火控的点，C2 第 4 步单人换座可行）全部核实。**必改一处事实**：第 2 段"没有跟踪点就取准星与地面交点"写反了——有人在吊舱时 `updateAim`（`LaserTargetingPodBlockEntity.java:619-627`）用 `WorldShipRayClip.hitOrEnd` 取点，未命中返回 5000 格外的射线终点，`designateGps`（`EoStationRuntime.java:265-276`）只查 `aimRange>8`，所以**对天按 M 会装定到天上**并显示 `GPS 已装定` / `GPS SET R 5000`；"准星无地面交点"只在坐标非有限时出现。验收第 3 条是正确期望，不动；第 7 段加："C2 第 1 步按现码预计不通过，根因已知，返修修法：`updateAim` 记录未命中，`designateGps` 遇未命中拒绝并发动作栏提示、不推火控。"
