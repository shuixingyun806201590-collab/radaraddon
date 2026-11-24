# CREW-DES-1 车长给炮手指示目标（GHPC 式车长指示 / 超越）

> 给执行者：这张卡就是你的提示词。省 token 版：不审卡；第 4 段验收不许删改，要改先在卡上申请。

- 状态：已定，可开工（整合会话 11-24 认可）
- 来源：用户 11-24（对 CREW 的提问“车长给炮手指示目标”勾选；坦克操作往 GHPC /《战争附言》靠）
- 执行：CAM-R 会话（session_01AcTM7PWoeDf9NSX9Viaqtx）；允许替代：CREW 会话
- 准入：能推送 GitHub；能在 TK-017 容器真客户端跑（车组测试台）
- 审查：无（整合会话 11-24 定，省 token）；CREW 会话交付后看一眼 crew/* 改动
- 基线：开工时取 `fix/crew-cam-reticle` 合进整合线后的 `integrate-20261014`，写死提交号｜分支：`feat/crew-cmd-designate`
- 部署：本卡不部署
- 相关技术卡：TK-018（车组）、TK-022（炮塔租约）；相关任务卡：[LOADER-OPEN-1](2026-11-23-loader-open-1.md)（装填窗口接管俯仰）、[CREW-CAM-R](2026-11-24-crew-cam-reticle.md)（座位镜头、车长视线读取口）
- 不许碰：TAOV 火控与 `GroundGunHold` 语义；装弹机装填窗口规则；Registry ID / 存档键（只许追加）；已有 crew 包的编号

## 1 目标与玩家可见结果
- 车长在车长座上（第一人称或轨道镜头），对着目标按“指示”键，默认 G，可改键。
- 炮塔自动转向车长看着的那个点。炮手画面上（炮镜和第三人称都算）出现指示标记，状态行显示“车长指示”。
- 炮手动鼠标（超过死区）或按任何手动转炮键，立刻收回控制，指示取消。
- 炮塔对准后（误差 ≤ 0.3°），指示自动结束，炮停在那里由炮手接着瞄。
- 开火仍然只有炮手能开；车长只负责指示。

## 2 已证事实
- crew 通道协议现为 "5"（`crew/CrewNetwork.java:26`），最后一个包 id 5 = `CrewLaseResultPacket`（`:46`）。
- 炮手的瞄准经 `CrewGunBackend.aim(...)`，服务端按会话（`CrewGunSession`，一船一个）每刻写；接管 tick 由 `CrewGunRules.mayWrite` 守。
- 炮的归属：`OWNER_FREE / OWNER_CREW / OWNER_HAND / OWNER_TAOV`（`GroundGunBackend`、`TurretGunBackend`）。TAOV 持有时车组不写。
- LOADER-OPEN-1 §3.3：装填窗口内装弹机接管俯仰（对所有占用者），窗口结束归还。
- CAM-R 会在镜头代码里留“车长视线方向”的读取口。

## 3 设计（定死）
- **新包** `crew/CrewDesignatePacket`（顶层类，C2S，crew 通道 id 6，追加在最后）：`seq`、世界坐标目标点（客户端从车长镜头沿视线做射线，忽略本车和本炮塔；打不到时取 `maxRange` 处的点）、`cancel` 位。
- crew 协议 "5" → "6"，并在注释里写明本次变更；双端必须是同一个 jar。
- **服务端** `CrewGun.onDesignate(player, pkt)`，在 enqueueWork 里执行：
  - 校验：发送者坐在本船车长座（`seatRole()==commander`）；本船有车组 GUN 会话或可接管的炮；炮的归属不是 TAOV / HAND（否则拒绝，并在车长动作栏提示原因）。限速：每人每 tick 最多 2 次。目标点距离夹在 `maxRange` 内。
  - 写入 `CrewGunSession`（只追加字段）：`designate`（点）、`designatedAt`、`designatedBy`。
- **生效**：会话有 designate 时，后端 `aim` 的目标换成 designate；炮手输入只更新“想要方向”，不写炮。下列情况清掉 designate：
  - 炮手输入相对指示开始时的方向变化 > 1.5°，或炮手按了手动转炮键（取消）；
  - 炮已对准且误差 ≤ 0.3° 并保持 10 tick（完成）；
  - 超过 200 tick（超时）；
  - 车长离座、炮手离座、会话结束、炮被 TAOV / HAND 占走。
- **与装弹机（LOADER-OPEN-1）**：装填窗口内俯仰归装弹机，指示只转方位（座圈）；窗口结束后再补俯仰。不改装弹机的规则。
- **与 TAOV**：TAOV 持有（AI 或玩家 TAOV 控制器）时拒绝指示，`GroundGunHold` 不动。
- **炮手显示**：`CrewGunStatusPacket` 末尾追加 designate 点和“有 / 无”标志；不加新的 S2C 包。炮镜和第三人称都画一个单线条小三角，指向 designate 点；不在视场内时画在屏幕边缘并指向那个方向。状态行显示“车长指示”。
- **纯规则** 放在 `crew/CrewDesignateRules`（顶层类）：校验、取消判据、完成判据、装填窗口内只转方位，用真类测试。
- **按键**：`CrewGunKeys.DESIGNATE`，默认 G；只在车长座生效。
- 明确不做：车长自己开火；车长超越射击（GHPC 的 override fire）；观察窗方块；AI 车长自动指示。

## 4 验收（不许删改；要改先在卡上申请）
1. 纯测试：`CrewDesignateRules` 覆盖校验（非车长座、TAOV、HAND 都拒绝）、取消（炮手偏 >1.5°）、完成（≤0.3° 保持 10 tick）、超时、装填窗口内只转方位。带变异测试，变异全部被杀。
2. 回归：协议从 "5" 升到 "6"。在旧代码上，双端版本混用时连接被拒。
3. 容器，车组测试台（炮塔 + 车长座 + 炮手座）：
   - 车长对 100 格外的目标按 G，炮塔转过去，炮在 ≤ 6 秒内对准（误差 ≤ 0.3°），日志里有“designate done”。
   - 指示过程中炮手动鼠标，指示立即取消，日志里有“designate cancelled by gunner”。
   - TAOV 持有时按 G 被拒，车长看到提示。
   - 装填窗口里按 G，方位立刻转，俯仰等窗口结束后才补。
4. 截图两张：炮手炮镜里的指示三角一张，第三人称一张（指示三角在屏幕边缘）。
5. 游戏内检查清单（交整合）：多人模式下，车长和炮手是两个不同玩家，指示正常生效；一船多炮塔时，指示只作用于炮手当前持有的那座。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过
- [ ] test_crew_rules 全过（数目）；变异
- [ ] 回归在旧代码上失败
- [ ] 无吞异常；新静态状态在离座、停服时清理
- [ ] 协议 crew 5→6；存档键 / 注册 ID：只追加（写明）
- [ ] 与整合线冲突检查（merge-tree）

## 6 结果（执行者填）
- 基线 integrate-20261014@2012bf01；分支 feat/crew-cmd-designate。
- 新增：`CrewDesignateRules`（纯规则）、`CrewDesignatePacket`（id 6 C2S）、`client/CrewDesignateClient`（G 键，车长座；轨道镜头时用 `CrewGunnerCam.commanderLook()`，否则眼睛视线；射线忽略本车）；`CrewGunKeys.DESIGNATE`；后端只读钩子 `aimErrorDeg`/`pitchHeld`（Ground/Turret 实现）。
- 服务端 `CrewGun.onDesignate`：校验座位/炮/归属/限速，点夹在 `maxRange`；会话追加 designate 字段。GUN 时炮手视线变 >1.5° 取消（"designate cancelled by gunner"）；IDLE（无人在镜）由车组后端直接转塔；≤0.3° 连续 10 刻完成（"designate done"）；超时 200 刻；车长离座/炮手离镜/炮非车组/TAOV/HAND 即丢。装填窗口内后端照旧只让方位跟随、俯仰归装弹机，完成计数清零，窗口后补俯仰（未改装弹机规则）。
- 显示：状态包末尾追加 designate 点；炮镜与第三人称画 1 px 三角（屏外贴边指向），底行"车长指示"。
- 协议 crew 5→6（双端同 jar）；存档键/注册 ID 未改；新增 lang 键 9 条（中英）。
- 测试：test_crew_rules 527/0；designate 变异 9/9 杀；协议契约在旧码（2012bf01）上 4 项失败、新码通过。
- 容器（`tools/ai/crew/realvs/des1/`）：车长 G → 58 刻（2.9 s）对准、"designate done"；TAOV 时拒绝并提示；炮手第三人称屏边三角、炮镜内三角截图（指示点为客户端注入，见 README）。
- 未在容器验：炮手动鼠标取消（单人台）、装填窗口（台上无装弹机）、100 格实体目标（台上取远点 493 格）——纯测试覆盖；实机待验，含多人两玩家、一船多炮塔。
- 键位（CREW 11-24）：车长座上按住右键一律走超控/指示；车组指令轮盘（CREW-UI1，对车组成员长按右键）只在不坐车长座时生效（`CrewWheel.onInteract` 车长座直接让出）。
- 风险 7 的决定（已被 6.1 取代）：炮手座有 NPC（IDLE）时允许车长代转；~~炮手座空（NO_GUNNER）时拒绝~~（原因 7“炮手座没有炮手”）；G 和长按右键超控同样适用。原因：会话和租约都在（车长在座即有会话），但 NO_GUNNER 时 `holdsMount` 为假——step 不调 `take`（AI 写炮的不会静默）、每刻走 release、`designateDrop` 立即判“炮非车组”。放开要引入“因指示而接管”的状态，改 decide / holdsMount / release / take 与 AI 交还语义，不是小改。请用户定。
- 车长取消键：包有 cancel 位，客户端暂未绑键（再按 G 即重指示）。
- **车长超控（用户 11-24 直接要求“车长可以长按右键呼出瞄准圈，让炮塔指向瞄准圈处”）**：车长座按住右键（原版“使用”键，车长座上不再触发原版使用/放置）→ 屏幕中心出现 1 px 细圆，每 2 刻把圆心所指点发给服务端，炮塔持续跟随；同一车长 5 刻内的后续包只移动点（不重新开始、不刷日志/提示，超时从最后一包算，`CrewDesignateRules.refresh`）。松开后照常收尾（对准 10 刻完成）。复用 DES-1 的包与协议 6，未加包。测试 528/0，新变异 2/2。容器：按住 18 刻扫 30°，日志“commander override held/released”，截图 `tools/ai/crew/realvs/des1/des3-override.jpg`（左松开、右按住：中心细圆、炮塔跟随）。


## 6.1 车长接管（用户 11-24 拍板，经 CREW：“炮手座空着时，车长可以直接接管”）
- 设计：`CrewDesignateRules.state(...)`：有指示时车长算作“玩家在炮”（AI 持有的炮按玩家炮手接管的规则让位）；炮手座空（原 NO_GUNNER）+ 指示 → 新状态 `CMD_HELD`(8)，`holds()` 为真，走同一条 `b.take()` 路径（首 tick 不写由后端 `mayWrite` 照旧守）。原因 7 不再出现。
- 退出：指示完成 / 取消 / 超时 / 车长松开超控（客户端松开右键即发 cancel 位）/ 车长离座 → 下一刻状态回到 decide 原值，走现有 release + letGo，炮交还原控制者（AI 接着瞄）。有炮手坐下 → `gunnerTookOver`：指示结束，状态成 IDLE/GUN 仍 holds，不经 release 直接归炮手。
- 不变：TAOV / HAND / 战役车辆照旧拒绝；车长不开火；装填窗口只转方位。
- 改动：超控松开改为取消（原为“松开后照常收尾”），按用户退出条件。
- 测试：531/0；新变异 5 个全杀（含 `des-empty-seat-refused` = 旧代码“空座拒绝”，在新测试下失败）。
- 容器（`des1/des5-takeover-log.txt`）：炮手座空、炮为 AI 持有 → 按 G：“commander takes the gun”、state 8 → 58 刻“designate done” → state 2 “released (taken over: nothing written)” + “let go (the AI writes again)”；长按右键再次接管，松开“cancelled by commander” → 同样交还；TAOV 时拒绝。台上无真 AI（后端记 let go 即 AI 恢复写炮）；“接管中炮手坐下”只在纯测试覆盖。

## 7 风险
- 炮手是 NPC 或空座时：指示由车组后端执行，炮手位空着也能转塔（等于车长代操方位）。是否允许由用户定，先按“允许”做，并写进结果。
- 一船多炮塔：指示只作用于炮手持有的那座；没有炮手时，作用于离车长最近的那座。
