# 返修：导弹机动与机载红外（046db71 不放行）

- Owner：Grok 返修，Claude 代 GPT 验收。原卡与细则：[任务卡](2026-10-14-missile-authority-ir-grok.md)、[V01–V18](../../designs/missile-authority-ir/2026-10-14-review.md)。
- 被审提交：本地 `046db71`（基于 `17de0c6`，未推送）。本结论依据 Grok 自述与现有源码核算；代码推上来后会逐行复核，结论可能更严。
- **用户决定（2026-10-14）：红外必须真实捕获。雷达锁只能作为提示（cue），不能顶替红外锁。F0–F5 全部做完才验收。**

## 对 046db71 的结论

| 项 | 结论 | 原因 |
|---|---|---|
| 机载红外发射：客户端无导引头目标时用服务端雷达/火控主锁 | **FAIL，须撤回** | 正是原卡禁止的“雷达锁=红外锁”。视场外、冷目标、遮挡都能打，等于给红外无限真值（V08/V09/V13） |
| kind3 profile v2，主升力上限 2.67→199.21 格/秒² | 方向可接受，**证据不足** | 只给横向速度 14→128，未给速度损失、诱导阻力、各力分项（V02/V07）。现模型诱导阻力 k·Cl²，Cl 若升到约 11，满舵阻力约 800 N（约 67 格/秒² 减速），必须报告转弯后剩余速度 |
| 旧 v1 读入、保存写 v2 | 待复核 | 飞行中的旧弹会换新物理：须在代码与卡里写明为显式迁移（V03） |
| “中距空空/舰空第二次接触要少”仍失败、未放宽 | 认可如实报告 | 但仍是 FAIL，F3 要解决或给出有证据的原因 |
| F0、F3、F4、F5、编译/封核 | 未做 | 全部为本轮必做 |

## 必做清单（全部完成才提交验收）

**F0 诊断**：按 logicalShotId 的单发有界 trace（默认关、管理员开、固定条数、世界卸载/停服清理）。覆盖细则第 3 节六个阶段。能区分：无目标 / 红外未捕获 / 未注册 / 命令过期 / 舵面或力学饱和 / 失锁或过靶 / 冷投哑弹。

**F1 真实红外捕获与发射绑定**
1. 撤回“雷达主锁顶替导引头目标”。
2. 新增顶层类（建议 `IrLaunchCueService` 等）：服务端从合法雷达/光学/自主来源取 cue，校验同船挂架、权限、维度、目标世代与年龄；再由服务端按 IR 视轴/视场、目标热条件、遮挡、预热/捕获计时判定是否捕获。客户端 seekerShipId 只是请求。
3. 界面分三态：雷达有目标 / 红外捕获中或已捕获 / 已发射交接。未捕获时按现有支持的模式等待或明确无锁发射，不能显示已锁定。若改包字段，升对应通道协议。
4. 发射事务：弹体创建即带 shot/cue 身份，addFreshEntity 成功后提交，失败释放、不重复扣弹。PendingPgBind/Join/MGS/Runtime 全程按此身份关联；删除相关入口“附近/全世界最近导弹”兜底绑定。
5. 捕获后释放载机雷达不应使红外失效；真实失锁（出视场、遮挡、诱饵）按规则处理。

**F2 kind3 力学**：用生产 FlightKernelWork 跑阶跃与持续转向：有动力/滑行、多速度高度、满油/末段、正负方向、低速冷投、不同 dt。每条报告升力、侧向气流力、推力、重力、诱导阻力分项，横向加速度、建立时间、**速度损失**、数值稳定性与饱和来源。v1→v2 迁移写明。不得靠力矩直接转鼻向冒充航迹转弯。

**F3 旧 AAM/SAM**：清点 `MissileDynamics.availableG`、`FlightKernelWork.availableG`、`SeekerGLimit` 及 AI 0.32 的实际调用图，给数值用例，证明不重复施加，改动要显式、玩家/AI 差异可解释。`integrateAero` 的 AoA 比例是否拖慢起转要用探针定量。首攻、发射转入与真实过靶分开；PURSUIT 与合法截获指令对比，不得出现提前点跳到弹后或无限回咬。解决“第二次接触”失败项，或用轨迹证据说明阈值为何不适用（由验收方决定，不得自行放宽）。

**F4 航弹**：列出所有被称为“炸弹”的实体（kind0/2、滑翔、制导），逐型标适用/不适用/待用户确认。有舵的按自身能量与舵面验证；无舵航弹不得加追踪。

**F5 交付**：V01–V18 逐项 PASS/FAIL/BLOCKED/NOT_RUN，并附证据。

## 红线（违反即退回）

- 保留 `/20`、`/400` 等单位换算；无最低速补能、无双推进、无动力转向不得增速。
- 不扩大近炸、伤害、目标体积，不无条件穿透干扰来凑命中。
- 不统一给全部弹种乘过载；不普遍降低 G 让“过靶后追不回”的测试变好看。
- 不放宽、不删除现有失败断言。
- 正确性修复与平衡参数分开提交。

## 提交要求

- 推到远端分支 `grok/missile-authority-ir`，**不直接合 main**。写明 base/head SHA。
- 附：文件与方法清单、完整测试命令和输出、`compileJava --offline` + `reobfJar --offline`（含 sealCores）结果。依赖缺失写 BLOCKED，不得写通过。
- 代码结论与游戏实测结论分开写；未在游戏内复现的不能写“已修好”。

## e6f0ac4 审查三项返修（2026-10-14）

施工：worktree `D:/5-ir-rework`，基线 `e6f0ac4`，不合 main，不改 `g4-pr1-regression`。F2–F5 未重做。

| 项 | 结论 | 说明 |
|---|---|---|
| P1 雷达弹被红外 ACK 空锁 | 代码 **PASS**，游戏 **运行待验** | `AamFireGate`：kind 13/16 要 CAPTURED 且 rack+seq 匹配；14/17/20 走雷达馈源锁，不发 `irObserve`。`AirborneRackFirePacket.evaluate` 仍只对 13/16。 |
| P1 近距红石无事务删弹 | 代码 **PASS**，游戏 **运行待验** | `IrLaunchCueService.evaluateAutonomous` 光轴评估；已捕获 `PendingPgBind.begin`；未捕获走 LOAL，spawn 后不 `discard`。 |
| P2 旧 ACK 污染新架 | 代码 **PASS**，游戏 **运行待验** | `SetHudCuesPacket`/`HandoffAckPacket` 带回 `requestSeq`；客户端同时校当前挂架和最新序号；换架/换种清 ACK。协议 **354→355**。 |

文件：`AamFireGate`、`IrRackLaunchPolicy`、`AamWarmupClient`、`CloseMissile1rackgoProcedure`、`IrLaunchCueService.evaluateAutonomous`、`PendingPgBind.active`、`HandoffAckPacket`、`SetHudCuesPacket`、`ClientPacketHooks.handoffAck`、`RadarAddonNetwork`（仅协议字符串，无新主通道 id）。

测试（未放宽旧断言）：
- `python tools/ai/probe_ir_rules.py --jdk "C:\Program Files\BellSoft\LibericaJDK-17"` → ALL PASSED
- `python tools/ai/test_aam_fire_gate.py --jdk "C:\Program Files\BellSoft\LibericaJDK-17"` → ALL PASSED

构建：`compileJava --offline` 过；`reobfJar --offline` 含 `sealCores` 过。产物 `D:/5-ir-rework/build/libs/radar-standalone-1.5.5.jar`，SHA256 `51E76643B189FCE89607317F7F245B992E54B443A1E1851DB816A7EDA85C671D`，有 `f.dat`/`r.dat`/`p.dat`，无三个 Work.class。

部署：**未覆盖三包**（交接现包是 G4，禁止占用 live jar）。中距空格、近距红石、换架 HUD 标运行待验。进游戏须双端同 355 jar 全退再进。未推远端（未收到 commit/push 指令）。

## 延迟 ACK / 会话 / 红石预热（2026-10-14）

355 精确序号匹配在 2 tick 往返下无法锁定。本轮在同一 worktree 上补时序，协议 **355→356**。不合 main，不覆盖三包。

| 项 | 结论 | 说明 |
|---|---|---|
| P1 延迟回包锁不上 | 代码 **PASS**，游戏 **运行待验** | `issuedSeq`/`acceptedSeq` 分离。同会话、同挂架、`0 < ackSeq <= issued` 且不比已接受更旧即可收下。LOCK 看已接受 CAPTURED，不要求等于最新发出序号。 |
| P2 重开/换架旧包冒充 | 代码 **PASS**，游戏 **运行待验** | `sessionEpoch` 关圈、重开、换架、换种 +1；观察/回执带回代次。旧会话 seq=1 不能锁新会话。 |
| P2 红石跳过预热 | 代码 **PASS**，游戏 **运行待验** | `evaluateAutonomous` 走 `IrCaptureSession.get(0, rack)`。单脉冲 WARMUP + LOAL；连续两拍几何合格才 CAPTURED。 |

测试：`probe_ir_rules.py`、`test_aam_fire_gate.py` ALL PASSED（含 2/4 tick 延迟、重开、A→B→A、红石单脉冲）。旧捕获规则/航弹断言未放宽。

构建：`compileJava --offline` 过；`reobfJar --offline` 含 `sealCores` 过。产物 `D:/5-ir-rework/build/libs/radar-standalone-1.5.5.jar`，SHA256 `1ABA117245FACC0D9C17AB48136217B42B9911F668A1D65D3D77EEB639F4BBE7`，有 `f.dat`/`r.dat`/`p.dat`。协议 **356**，未覆盖三包。进游戏须双端同 356 jar 全退再进。未 commit/push。

## GPT 复核与游戏验收卡（2026-10-14）

**结论：本轮三项时序返修源码审查通过，可进入游戏验收；不代表整个 F0–F5 通过。** 审查对象为 `e6f0ac4` 基线之上的本地未提交返修，工作区 `D:/5-ir-rework`。本节提交只发布任务卡，不把本地源码或 jar 一并发布；远端基线源码不能当作协议 356 候选。

- 源码核对：ACK 按会话、挂架与已发/已收序号窗口接受；LOCK 不再绑定最新发出序号。关闭重开、换架和换种更新会话。红石使用真实 `IrCaptureSession`，单拍预热，未捕获允许 LOAL。
- GPT 实际重跑：上述 `probe_ir_rules.py` 和 `test_aam_fire_gate.py` 均 ALL PASSED，覆盖 2/4 tick 延迟、旧会话、A→B→A、红石单拍及第二拍。属于纯类测试，不是游戏网络或方块触发集成测试。
- GPT 实际核对：候选 jar SHA256 与上节一致，源码协议 356。构建/封存成功为实施方记录，本轮没有重新构建；没有合 main、覆盖 G4 或部署。

### 待执行游戏用例（全部 NOT_RUN）

前提：测试端和服务器使用同一候选 jar，核对 SHA256/协议 356，全退再进。记录游戏/服务器版本、单人或专用服、网络延迟及诊断日志时间。

- [ ] kind 14/17/20：雷达锁定后空格可发射，不依赖红外 ACK；无锁不能误显示可射。
- [ ] kind 13/16：0/100/200ms 往返延迟持续观察，能够获得并保持有效 LOCK；冷目标、遮挡、视场外不得误锁。
- [ ] 关闭重开、挂架 A→B→A、换弹种：在回包仍在途时操作，旧会话不能点亮新会话；重新有效观测后可正常锁定。
- [ ] 红石单脉冲：未完成预热时弹体正常出生，不因缺绑定被删除，不冒充已捕获；检查离架后的自主搜索/捕获与制导。
- [ ] 红石连续捕获：核对实际方块触发能否提供连续有效观测，再确认已捕获弹绑定正确目标。纯类“两拍”通过不等于持续供电自动完成预热。
- [ ] 同时发射、断锁重获：每发目标与弹体身份一致，无重复扣弹、串弹或重复绑定。

每项回填：弹种/挂架、操作步骤、延迟、预期与实际、PASS/FAIL、日志或录像定位。发现失败保留原日志，不以纯类测试替代实测。所有用例完成后单独给出游戏放行结论；合主线与部署另记。

## 源码交接（2026-10-14，接续 a9cc4f6）

本次将上述已审本地返修源码、两套测试一并提交到 `grok/missile-authority-ir`；取代前述“仅文档发布、源码未提交”的状态。未修改气动、制导律或性能参数，未合 main、未部署，未把 jar/日志/依赖入库。

GPT 在此次推送后停止修改该批文件，将发射链排错交给接手方：`AamFireGate`、`AamWarmupClient`、`IrLaunchCueService`、`SetHudCuesPacket`、`HandoffAckPacket`，以及关联的 `ClientPacketHooks`、`PendingPgBind`、`CloseMissile1rackgoProcedure`。协议 356 只是本候选分支状态，合主线时须核对主线通道与协议变化。

接手范围：HUD 锁定 → 客户端发射门槛 → 发包 → 服务端校验 → 红外捕获判定 → 弹体生成与离架。用户仍反馈无法发射，本轮源码审查通过不替代整链实测。继续保留三态区分与服务端真实捕获约束；不动气动、制导律、导引头性能参数或命中率。失败时记录具体拒绝环节及原因，游戏结果回填上节用例。
