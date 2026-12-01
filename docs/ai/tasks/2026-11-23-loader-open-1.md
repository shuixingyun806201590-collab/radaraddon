# LOADER-OPEN-1 装弹机开放：放在 CBC 炮座下方就能定角自动装填；两种方块各装一种弹

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 含原拆卡草稿里的 LOADER-SPLIT-1（两种弹分开）。

- 状态：已定，可开工（r2：3.3 俯仰接管按用户 11-23 改定，对所有占用者都接管）
- 来源：[PL-029](../plans/PL-029-open-autoloader-fixed-angle-20261123.md)，用户 11-23 已拍板
- 执行：新开 Opus 会话（云端）；允许替代：无
- 准入：能推送 GitHub；能跑离线测试和车组 / 炮塔的容器台。进不了整合包，实机项留给部署后本机验
- 审查：Fable（炮塔会话，写卡人，不是执行者），只审 **CBC / TAOV 交互**（3.2、3.3）和**弹药复制**（3.5、3.6）
- 基线：`integrate-20261014@45bad5b73`｜分支名：`feat/loader-open-1`
- 部署：本卡不部署；合线后由 Grok 构建部署并做第 4 段"本机实机"
- 相关技术卡：TK-013（CBC）、TK-018（车组，#6 让位）、TK-022（炮塔留位方块）
- 不许碰：主通道协议与包编号；已有注册名（本卡**不新增**注册名）；已有存档键（只追加）；`turret/*` 除只读调用外不改；TAOV 的类不写 Mixin；CBC 炮弹实体；VS 物理
- 要动的共享文件（开工前向整合会话登记）：`crew/backend/CrewAutoloader*.java`、`CrewQfBreech.java`、`GroundGunBackend.java`、`TurretGunBackend.java`、`crew/client/CrewAutoloaderRenderer.java`、`tools/ai/test_crew_rules.py`、两个语言文件（追加）

## 1 目标与玩家可见结果
- 把装弹机放在 CBC 炮座正下方 1–4 格，转盘里放弹：炮膛空了（打完一发，或刚搭好）就自动把炮压到装填角，装弹机的提升机那一组转到炮尾后方，推弹头、推药筒，再把炮放回原来的俯仰角。炮水平方向全程不用动。
- TAOV 的视线火控、车组、地面 AI、坐在炮座上的玩家正在控制这门炮时，装弹机不抢。
- 3×3 的装弹机只装标准弹（16 发），4×4 的只装大弹（8 发）。
- 放在我们炮塔结构上的老用法不变。

## 2 已证事实
- `crew/backend/CrewAutoloaderBlockEntity.tick()`（约 185 行起）：先找本块所在的激活座圈 `ring()`，没有就中止并返回——这就是"必须在我们的结构上"的那道门。之后从 `TurretGunPort.gun(ring)` 取耳轴，经 `TurretGroundPort` 读炮膛、经 `CrewQfBreech.of(gun)` 拿速射炮闩。
- `CrewQfBreech.of(TurretTrunnionBlockEntity)`（52 行）：只从我们的耳轴拿 CBC 的炮实体；它内部只需要"炮实体 + 是 `MountedBigCannonContraption` + 炮尾那格是 `QuickfiringBreechBlockEntity`"。
- 装填俯仰现在走车组对耳轴的租约（类注释："its elevation by the crew lease"），装填角 `CrewAutoloaderRules.LOAD_ANGLE = 0`，夹在炮的范围内。
- 两个方块 `crew_autoloader`（3×3）和 `crew_autoloader_large`（4×4，`CrewAutoloaderLargeBlock`）共用同一个方块实体类型，只差 `size()`。收弹规则在 `CrewAutoloaderRules.placeShot / big / BIG_MIN_PX`：弹头截面 ≥ 10 像素算大弹（2 单位），否则标准弹（1 单位）。
- L1 的复制事故与修法：开火后 CBC 接受新弹的同时递回上一发的空药筒；现在以"炮膛状态前进了"判定弹已入膛（`CrewAutoloaderRules.taken`，方块实体 `ram / ramOpen`，约 345–400 行）。
- 让位规则已有先例：`GroundGunBackend`（类注释 43–55 行、约 190–205 行）读炮座上有没有玩家炮镜、TAOV 控制器（玩家的、AI / 自动的、读不出的），其中 TAOV 自己的 AI / 自动控制器"永不接管"。`cannon/ScopeTaovBridge` 是读 TAOV 的桥。
- **没证的（开工第一步，查不清就停下回卡）**：CBC 5.8.2 的炮座方块实体怎样读写俯仰、它的俯仰是不是每刻被动力输入重算；TAOV 视线火控在"刚开完火"时会不会主动放开俯仰。用 `javap` 读实际 jar，把类名、方法签名和结论写进第 6 段。

## 3 设计（定死）
### 3.1 炮的接口收成一层
- 新顶层接口 `crew/backend/CrewLoadGun`，装弹机只跟它说话：
  ```java
  boolean alive();                 // 炮还在、已组装、身份没变
  Object identity();               // 炮实体本身；换了就算新炮
  int bore();                      // CrewAutoloaderRules.BORE_*
  CrewQfBreech.Breech breech();    // 速射炮闩；null = 不是速射炮闩
  double yawDeg(); double pitchDeg(); double pitchLo(); double pitchHi();
  int shots();                     // 开火计数（没有就用炮膛由满变空来数）
  int owner();                     // 3.3 的占用者
  boolean holdPitch(double deg);   // 请求把俯仰压到 deg；false = 现在不许接管
  void releasePitch();             // 交还
  double[] breechFace(double deg); // 炮尾面中心（与装弹机同一坐标系），给几何用
  ```
- 两份实现：`CrewLoadGunTrunnion`（把现有耳轴逻辑原样搬进来，行为不许变）、`CrewLoadGunMount`（CBC 炮座，新）。`CrewQfBreech` 加一个从炮实体直接取的入口，原入口转调它。

### 3.2 绑定
- 顺序：本块在激活座圈上 → 走老路径（`CrewLoadGunTrunnion`，`BY_RING` 不变）。否则进入独立模式：空闲时每 20 刻看正上方一列 **1–4 格**（控制格那一列；4×4 的控制格照 `CrewAutoloaderLargeBlock` 的定义）有没有 CBC 炮座方块实体或我们的耳轴，且炮已组装。只读已加载的方块实体；先过 `isLiveMinecraftLevel`；装弹机与炮座必须同在地面或同在一条 VS 船上（`VsPhysics.shipAt` 两边相同）。
- 一门炮一台装弹机：服务端 `WeakHashMap<炮实体, 装弹机>`，先到先得；已被占的炮不绑，给放置者一条提示。`BY_RING` 里已有装弹机的炮，独立模式不绑。
- 炮尾够不到（水平离转盘中心 > 3 格，或高于装弹机顶面 > 5 格）不绑，提示"炮尾太远"。不是速射炮闩不绑，提示"这种炮闩装不了"。提示每台每种原因只发一次，状态变了才再发。

### 3.3 俯仰接管窗口（r2，用户 11-23 改定）
- 用户原话（否决 r1 的"玩家与 TAOV 永不接管、只等不抢"）："不对 装弹机本来就是辅助火炮装弹的 你不去抢俯仰装弹 你装填什么"。此前那句"主要是要避免和 TAOV 的视线火控冲突"的意思是**协调**，不是让步。
- **规则：不论谁在控制这门炮，炮膛空了装弹机都接管俯仰到装填角，装完把原俯仰角交还。**
- **装填窗口** = 从进入 `TO_ANGLE` 到药筒入膛、炮闩关上（中止时到弹匣降回）。窗口外装弹机一次俯仰都不写。
- 窗口内对各占用者（读法复用 `GroundGunBackend` 的 `present / owner`，每 2 刻读一次）：
  - 车组炮手、我方地面 AI：照现有做法拿租约 / 让出口，窗口结束归还，对方接着瞄。
  - **TAOV 控制器**（视线火控、AI / 自动、读不出的）：窗口内让它**不写俯仰**，窗口后放开，它自己重新瞄准。按下面的梯子找办法，用第一个可行的，并把选了哪一级、依据写进第 6 段：
    1. TAOV 自己有暂停 / 停用 / 解除链接再恢复之类的入口（`javap` 读实际 jar；只调公开方法或经现有的 `ScopeTaovBridge`，**不写 Mixin**）→ 窗口开始暂停，结束恢复；恢复必须放在 `finally` 式的收尾里，任何中止路径都要恢复。
    2. 没有入口 → "后写为准"：窗口内每刻在服务端刻末（晚于 TAOV 的写入）把俯仰写回装填角，TAOV 照常算但结果被盖住。每刻开头回读一次实际俯仰做监测。
    3. 第 2 级监测到互抢（窗口内实际俯仰偏离装填角 > 0.5° 累计超过 5 刻）→ 本次窗口中止（弹匣降回、弹数不变），这门炮改为"等炮停在装填角 ±0.5° 且静止 10 刻再装"，并给附近玩家一条提示"火控占着俯仰，请把炮放平"。这是最后的退路，不是默认。
  - **玩家**（坐在炮座上、用炮镜、或手持 TAOV 控制器在瞄）：窗口内他对俯仰的输入不起作用（办法同上面的梯子：能停就停，不能停就后写为准），并每 20 刻给他一条快捷栏提示"装填中"；车组炮手沿用现有 HUD 的"自动装填中"。
  - 没人控制：直接接管，记下原俯仰角，装完放回。
- 窗口内不开火：速射炮闩在推弹时是开着的，CBC 本来就打不响；窗口内若读到炮膛意外变化（被别人装了弹或开了火），按不变量 3 中止。
- 交还：窗口结束把俯仰写回记下的原角度**一次**，然后停手。TAOV / 玩家 / 车组在场时不写这一次，直接放开让对方自己瞄（避免先回原角再被对方拉走的两段动作）。
- CBC 炮座一侧怎么写俯仰仍取决于第 2 段"没证的"那一步；CBC 没有可用的写入口时，独立模式对 CBC 炮座直接落到梯子第 3 级，并在第 6 段写明。

### 3.4 机头旋转与几何
- 新同步量 `headYaw`（度）：提升机 + 推弹机 + 接壳器这一组绕转盘中心的角度。目标 = 炮当前水平朝向的正后方。最短方向转，每度 1 刻（`TICKS_PER_DEG`），并入 `SELECT` 之后、`TO_ANGLE` 之前的新阶段 `ALIGN`（阶段常量只追加，旧值不变）。
- 弹匣升起后炮的水平角变化 > 2°：先按中止流程降弹匣，再重新 `ALIGN`。
- `CrewAutoloaderGeom` 不改公式：独立模式下 `fx, fz` 取炮的实时水平朝向，轴心取装弹机中心，锚点取 `breechFace` 反推。`CrewAutoloaderCheck` 照跑，只记日志。
- 渲染 `CrewAutoloaderRenderer`：独立模式在方块自己的坐标系里画，机头组整体绕中心转 `headYaw`，客户端从 `phaseAt` 计时插值（照现有做法，不每刻发包）。老路径画法不变。

### 3.5 两种弹分开
- `CrewAutoloaderBlock.size()` 决定收哪种：3×3 只收标准弹，4×4 只收大弹。在物品处理器的 `isItemValid` 和手放入口各拦一次，提示"这台只装标准弹 / 大弹"。药筒按与它配对的弹头归类（照现有配对规则）。
- 旧存档：读档不做任何迁移、不删不改格子。已在格里的"另一种弹"照常能被选中装填、能被取出、漏斗能抽走，只是不再收新的。
- 容量与节奏：3×3 标准弹 16 格、每格 22.5°；4×4 大弹 8 格、每格 45°，提升与推弹各比标准弹慢 25%（常量进 `CrewAutoloaderRules`，带离线测试）。

### 3.6 不变量（审查逐条核）
1. 弹离开弹匣的唯一条件是炮膛状态前进了。
2. CBC 递回的空药筒留下 / 落地，不当成被拒。
3. 任何中止（炮没了、换了身份、区块卸载、占用者升级、炮水平转走、装弹机被拆）先降弹匣，弹留在弹匣里；存档时在装填，读档第一刻干净结束。
4. 弹匣离开转盘期间，它占的格不收东西。
5. 一门炮同一时刻一个装填来源：装弹机绑定期间，`GroundGunBackend` / `TurretGunBackend` 的计时装填对这门炮关闭。
6. 一门炮一台装弹机（3.2 的表）。
7. CBC / TAOV 一侧读不到、写不进：WARN 一次，停在"无法装填"，不重试到复制，不吞异常。
- 存档键只追加（`headYaw`、绑定模式、原俯仰角）；方块实体自带同步，不加包。事件 / tick / 渲染用到的类型全部顶层类。

### 明确不做
滑动 / 螺旋炮闩、机炮、多药包分装弹；新方块；选弹界面（独立模式无车组时取转动最少的那一格）；美术重做（机头衔接另卡）。

## 4 验收（不许删改；要改先在卡上申请）
**离线**（扩 `tools/ai/test_crew_rules.py`，带变异）
1. `ALIGN`：机头走最短方向；目标变化 ≤ 2° 不重对，> 2° 且弹匣已升 → 先降再对。
2. 接管窗口（r2）：五种占用者各一例，窗口内都把俯仰压到装填角、窗口外写入次数为 0；TAOV 走梯子第 1 级时"暂停 → 恢复"成对出现（含中止路径）；第 2 级监测到偏离累计 > 5 刻 → 中止且弹数不变并降到第 3 级；交还时有占用者在场不回写原角。
3. 分弹：3×3 拒大弹、4×4 拒标准弹；旧数据里混装的格子照常可选、可取，读档前后各格内容逐格相同。
4. 绑定表先到先得；炮换身份 → 旧周期中止；读档在周期中 → 第一刻结束，弹数不变。
5. 变异 ≥ 8 全杀：窗口外仍写俯仰、中止路径不恢复 TAOV、互抢不中止、炮转走不降弹匣、以"递回了东西"判被拒、绑定表允许两台、3×3 收大弹、读档删掉另一种弹、列高 1–4 写成 1–3。
6. `python3 tools/ai/workspace.py check` 无本卡引入的失败。

**容器台**（真 CBC；TAOV 进不了台就用占用者替身并写明；日志存 `docs/ai/tasks/evidence/loader-open-1/`）
7. 地面 CBC 炮座 + 速射炮闩，装弹机在正下方第 1 格和第 4 格各一次：连打 3 发，每发后自动装填；**转盘 + 炮膛 + 地上的弹头、药筒总数全程守恒**（每刻记账，打印最大偏差 0）。第 5 格不绑。
8. 炮座水平转 90° 后开火：机头转过去对准炮尾，炮的水平角没被改动；截图两张。
9. 装填途中各做一次：拆炮、拆装弹机、存档重进、占用者替身中途出现——弹数守恒，无异常，日志各一行说明原因；替身被暂停的都已恢复。
10. 占用者替身模拟 TAOV 每刻往别的角度写俯仰：装填窗口内炮的实际俯仰停在装填角（逐刻记录，偏离 > 0.5° 的刻数 ≤ 5，即无互抢抖动）；**窗口外装弹机对俯仰的写入次数 = 0**；窗口结束后替身的写入重新生效（炮回到它要的角度）。另跑一次"替身抢得过"的情形：触发第 3 级，中止、弹数不变、提示发出。
11. 我们炮塔结构上的老用法：现有车组 / 炮塔容器全套不退化（贴基线与结果）。
12. 3×3 里预置大弹的旧存档：读进来逐格相同，能装进炮，放新的大弹被拒。

**本机实机**（合线部署后 Grok 做；执行者报告里一律写"运行待验"）
13. 地面炮位、VS 船上炮座各一遍：自动装填、机头旋转、装完回原俯仰角；10 秒视频。
14. TAOV 视线火控开着瞄目标时开火：炮自动压到装填角装弹，过程中炮不抖、不被来回拉；装完火控自己把炮转回去继续瞄。坐在炮上的玩家在装填时看到"装填中"，此时拉俯仰无效，装完恢复。
15. 车组炮手在场：装填中提示照旧，装完炮回到炮手的瞄准角。
16. 专用服双人：旁观者看到机头旋转和推弹动画。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 第 2 段"没证的"两项已用 `javap` 查清并写进第 6 段（类名、方法、结论）
- [ ] 离线 1–6 输出贴在第 6 段；容器 7–12 的日志和截图已入库
- [ ] 没新增注册名、没改已有存档键、没加包（贴 `git diff --stat` 对基线）
- [ ] 不变量 1–7 各指到代码位置（文件:行）
- [ ] 报告分三栏：编译通过 / 运行已验（容器）/ 运行待验（13–16）
- [ ] `git merge-tree --write-tree origin/integrate-20261014 HEAD` 无冲突

## 6 结果（执行者填）

> r1（`188ac9f5`，"只等不抢"）已被用户否决；以下为 r2 实现。

### 6.1 第一步：javap / 反编译结论
- **CBC 5.8.2**（Modrinth `createbigcannons-5.8.2-mc.1.20.1-forge.jar`，sha1 `9e5418f7…`；用户包 5.8.3edited 差异未核）`CannonMountBlockEntity`：`public void tick()` 每刻 `cannonPitch += getAngularSpeed(pitchInterface.getSpeed(), …)` 再夹到 `-getMaxDepress()..getMaxElevate()`（两者 private）；`public void setPitch(float)` 只赋 `cannonPitch`；`getPitchOffset(float)`、`getPitchInterface()` 公开。→ 俯仰按接口转速**累加**；接口转速为 0 时 `setPitch` 写入就留住。
- **TAOV 0.7.21**（research 分支反编译）`CannonControllerBlockEntity.tickServer`：`running` 时每刻 `tickRotation()` → `taov$getPitchInterface().setSpeed(...)` 往 `targetPitch` 拉；开火（`triggerFire` / AI `scheduleFire→scheduleReload`）后不清 `running`、不改目标 → **开火后不放手**。TAOV 自身没有公开的暂停 / 解除链接入口。
- **梯子第 1 级可用，不写新 Mixin**：本模组已有的 `mixin/taov/MixinCannonControllerScopeHold`（炮镜认领用）在 `tickRotation` HEAD 处，若 `ScopeTaovBridge.isControllerClaimed(level, 控制器)` 为真就取消本刻转动，并把链接炮座（`claimedMountFor` 返回的那座除外）的俯仰 / 方位接口转速清零。r2 在 `ScopeTaovBridge` 里加装填占用表：`pauseForLoad(yard, mount, holder)`（扫描链接该炮座的所有 TAOV 控制器，范围同 `taovHold`）、`resumeLoad(holder)`、`loadHeld(level, mount)`；`isControllerClaimed` 也认装填占用；装填占用期间 `claimedMountFor` 返回 null（所有链接炮座都清零，包括玩家认领的那座）；`applySteer` 在装填窗口内直接拒绝（玩家拉俯仰无效）。副作用：同一控制器链着的其它炮在窗口内（约 3–5 秒）也停转。

### 6.2 r2 实现
- **窗口**：`CrewAutoloaderRules.inWindow(phase, aborted)` = `TO_ANGLE`、弹匣升起的各阶段、中止时的 `LOWER_CASSETTE`；窗口外不写俯仰。`CrewAutoloaderBlockEntity.window()` 管开 / 关：开时记原角、`gun.pause()`（第 1 级），关时 `closeWindow()`——`resume()`、按 `handBack(owner)` 决定写不写原角（**只有无人控制时写一次**），60 刻后归还租约。`end()`、`unbind()`、`setRemoved()` 都会走 `closeWindow` / `resume`。
- **写入**：`CrewLoadPitchTick`（顶层、FORGE 总线 `ServerTickEvent` END）在刻末执行排队的写入，保证最后写的是装填机（第 2 级"后写为准"）。写什么由 `windowWrite` 决定：第 1 级或无人控制时每刻走 1.5°，否则直接写装填角；每刻开头回读做监测。
- **第 3 级**：已写到装填角后，偏离超过 0.5° 的刻数累计 > `FIGHT_TICKS`=5 → 本次中止（弹匣降回、弹数不变），窗口立刻关闭，这台装弹机对这门炮改为"放平且静止 10 刻才装"（`waitOnly`，存档键 `AlWaitOnly`），并发提示 `autoloader_open_wait`（"火控占着俯仰，请把炮放平"）。`TO_ANGLE` 超时（一直没压到装填角，例如耳轴被玩家租约 HAND 占着）同样落到第 3 级。
- **玩家**：在窗口内每 20 刻给附近玩家发一次快捷栏提示 `autoloader_open_loading`（"装填中"）。**车组（CBC 炮座上的车组火控）**：`GroundGunBackend.aim` 在窗口内不瞄准（`windowOn`），窗口后照常。**我方地面 AI 在 CBC 炮座上**：没有给外部的让出口，走第 2 / 3 级（写在卡 7）。耳轴：租约 `command(CREW)`。
- 占用者读法：`GroundGunBackend.loadOwner`，每 2 刻读一次；只用于提示和"交还时是否写原角"。
- 其余（`ALIGN`、机头组旋转、分弹、绑定、4×4 慢 25%、存档键只追加）同 r1；r1 的存档键 `AlOwnerStart/AlTake/AlRestore` 未出过包，已改成 `AlWin/AlWaitOnly`（`AlOrigPitch` 保留）。
- **偏离（请审查者定）**：环形（炮塔）路径没有搬进 `CrewLoadGunTrunnion`，原代码未动，为的是保证老用法不变；4×4 慢 25% 对环形路径同样生效。
- 改到的共享文件：`cannon/ScopeTaovBridge.java`、`ScopeTaovBridgeInner.java`（只追加；SCOPE 的文件，需在交接登记）。

### 6.3 不变量位置
1. 只在炮膛前进时出弹：`ramOpen` 中的 `!in || !CrewAutoloaderRules.taken(...)`；有离线源码守卫和变异。
2. 递回的空药筒：`CrewQfBreech.ejectSpent` → `caseHeld` → `keepOpen` 落地。
3. 中止先降：`tickOpen` 中 `ok=false` 走 `step` 的 `abort`；炮没了 / 换身份 → `unbind`（会 `resume`）后照样降；读档时在周期中 → 首刻 `end`，原角在重新绑定后交还；拆方块 / 区块卸载 → `setRemoved`。
4. 弹匣不在转盘上时它的格子不收东西：未改。
5. 计时装填关闭：`GroundGunBackend` 的 `CrewAmmoPort(..., servesGun)`，`TurretGunBackend` 的 `servesGun(t.gun())`；车组在窗口内不瞄准（`loading()`）。
6. 一炮一台：`BY_GUN` + `mayBind`。
7. 读不到：`pauseForLoad` 失败时 WARN 一次并返回 -1 → 落到第 2 级；炮读不到 → 中止并解绑。

### 6.3b 第 2 轮审查修改（`feat/loader-open-1` 第 3 次推送）
- **必改 1：TAOV 暂停改成租约**。`ScopeTaovBridge.LOAD_HOLD / LOAD_MOUNTS` 改为"持有者 → 最后续租的游戏刻"。窗口内每刻 `gun.renew(now)` 续租；`isControllerClaimed / claimedMountFor / loadHeld` 只认 `CrewAutoloaderRules.holdLive`（距上次续租 ≤ `HOLD_LEASE`=5 刻），过期条目查询时顺手删掉。`CrewLoadPitchTick.onServerStopped`（`ServerStoppedEvent`）清空两张表和待写队列。
- **必改 2：不变量 6**。环形路径开始装填前要满足 `ringMayStart(!servesGun(gun.gun()))`；独立模式绑着耳轴时，若该耳轴的炮塔上出现了环形装弹机（`ringServes`）：空闲时每 20 刻查一次并解绑，周期中每刻查、发现即中止（弹匣先降）。
- **必改 3：`ramOpen` 前置**：调 `CrewQfBreech.load` 之前先过 `CrewAutoloaderRules.mayRam(before, charge)`——弹头只在 `BORE_EMPTY` 推，药筒只在 `BORE_SHOT` 推，否则这一刻不推。环形路径同样走这里。
- **建议 1：我方地面 AI 让出**。`ai/ground/gun/GroundTurretMount.layMount` 在窗口内（`CrewAutoloaderBlockEntity.windowOn(poce)`）把方位、俯仰接口转速都置 0（方位也停：转动超过 2° 会中止装填），窗口后照常；车组走 `GroundGunBackend.loading()`。
- **建议 2：交还改为平滑**。无人控制时 `closeWindow` 置 `restoring`，空闲时每刻 1.5° 走回原角，到位停手；期间有人接手就立即停。有占用者时不写。

### 6.4 离线（`python3 tools/ai/test_crew_rules.py`）
- 工作树（第 3 次推送）：`RESULT pass=512 fail=0`；新增租约过期、推弹前置（含"空膛推药筒不复制"）、环形 / 独立互斥用例，仿真改成平滑交还。原第 2 次推送为 `pass=504`、`GUARDS open pass`、STUBS PASS 7/7。r2 用例：窗口范围、开关成对、交还只在无人控制时；仿真"驱动方每刻往 25° 拉"四种情形：可暂停（第 1 级）装上；弱驱动 0.3°/刻（第 2 级）装上；强驱动 4°/刻且不可暂停 → 中止、不推弹、落到第 3 级；无人控制只回写一次原角。各情形都是暂停 / 恢复成对、窗口外写入 0、弹数守恒，窗口后驱动方把炮拉回目标角。
- `--mutate`：`MUTATIONS killed=180/180`（本卡 13 个：不续租仍停、任意炮膛都推、环形不避独立，以及窗口外写俯仰、中止不恢复 TAOV、互抢不中止、炮转走不降、递回判被拒、绑定两台、3×3 收大弹、读档删弹、列高 1–3、机头走长路）。`workspace.py check` PASS。

### 6.5 编译 / 容器 / 实机
- 编译：**未编译**（容器无 libs）。
- 容器 7–12：**未跑**。
- 运行待验：7–16 全部；TAOV 真时序只有实机 14 能验（替身验不出）。

## 7 风险与未知
- 窗口内同一台 TAOV 控制器链着的其它炮也会停转（借用炮镜那套暂停的副作用），时长约 3–15 秒。审查已接受；多炮挂在一台控制器上时能不能接受，由用户在实机第 14 项看后决定。
- 我方地面 AI 在窗口内连方位也停（转动超过 2° 会让装填中止）。
- CBC 炮座的俯仰如果每刻由动力重算，"接管"只能通过它自己提供的入口做；没有入口就退到只等不抢（3.3 末条），玩家体验会变成"要自己把炮放平"。这是可接受的退路，不是失败。
- TAOV 没有可调的暂停入口时只能"后写为准"，是否抖取决于两边在一刻里的先后；容器台用替身验不出真 TAOV 的时序，验收 14 是唯一的真验证。抖的话落到第 3 级，再由用户定要不要另卡动 TAOV 一侧。
- 炮身越长，炮尾离转盘越远，3 格的限制可能把常见的长炮挡在外面；限制值是常量，实机后可调。
- 船上倾斜时一律在船的坐标里算，不涉及物理；装弹机不给船加力。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

### 第 1 轮（Fable，2026-11-23，`feat/loader-open-1@188ac9f5`；只审 3.2 / 3.3 的 CBC、TAOV 交互与 3.5 / 3.6 的复制；读码 + 读 §6，没编译没实跑）
**结论：驳回 3.3，其余修后合。** 3.3 是照卡的 r1 做的（"玩家 / TAOV 永不接管、只等不抢"），而用户 11-23 已否决 r1，本卡 3.3 现为 r2（对所有占用者都接管）。实现分支合进来的卡还是 r1，这不是执行者的错；请先把 `plan/pl-029-open-autoloader` 最新提交合进分支再改。

**必改 A：3.3 按 r2 重做**（§6.1 的 javap 结论很有用，据此把梯子写实）
1. CBC 炮座的俯仰是"每刻按俯仰接口转速累加"，`setPitch` 只赋值。所以接管 = **窗口内让接口转速为 0，再由装弹机走俯仰**。`CrewLoadGunMount.holdPitch` 现在遇到 `driven()` 就放弃，要改成按占用者处理。
2. 我方自己的写入方（车组火控、我方地面 AI、我方炮镜带动的瞄准）：这是我们自己的代码，给它们加真正的让出——装弹机对这门炮处于装填窗口时，它们这一刻不驱动俯仰接口（水平照常）。`granted()` 不许再恒为假。改到 `ai/ground` 下的文件先向整合会话登记。
3. TAOV 控制器（`CannonControllerBlockEntity`，`running` 时每刻 `setSpeed`）：
   - 第 1 级：查它有没有公开的停 / 启入口（`running` 的 setter、开关方法、红石停用之类）。有就窗口开始停、窗口结束启，**所有中止路径都要恢复**，并记下"是我停的"，只恢复自己停的。
   - 第 2 级（没有入口）：在服务端刻末（所有方块实体都跑完之后）把俯仰接口转速置 0、`setPitch` 到本刻应到的角度、`sendData`。监测量 = 刻末写之前读到的俯仰与上一刻写入值之差，即 TAOV 这一刻推了多少。
   - 第 3 级：监测量 > 0.5° 的刻累计超过 5 刻 → 中止本次、弹数不变，这门炮退为"放平静止 10 刻再装"并提示。现在已实现的"只等不抢"逻辑正好留作这一级，不要删。
4. 玩家（非我方代码路径带动时）同第 3 条；窗口内每 20 刻给他快捷栏提示"装填中"。
5. 交还：有占用者在场时不回写原角，直接放开；无人时才 `restoring` 回原角（现有逻辑保留给这一种）。
6. `upgraded()` 导致的中止在 r2 下不再适用于"占用者出现"（出现了也照样接管）；只保留"第 2 级抢不过"和炮没了、转走、离开装填角这些原因。离线测试与变异随之改（卡第 4 段 2、5 已是 r2 文字）。

**必改 B：一门炮两台装弹机的漏洞（不变量 6）**
- `bind()` 只在绑定那一刻查"这门耳轴炮的炮塔上有没有装弹机"。之后玩家再往炮塔结构上放一台并激活，环形路径不查 `BY_GUN`，两台会同时给同一门炮装弹。改法二选一并加离线用例：独立模式每刻（或每 20 刻）复查，发现环形路径出现就 `unbind`（弹匣先降）；或环形路径在服务前查 `servesGun` 并让独立那台先退。

**必改 C：`ramOpen` 的前置状态**
- `CrewQfBreech.load` 不看 `tryLoadingBlock` 的返回值就返回 true，所以用"炮膛前进了"把关是对的。但药筒被推进**空膛**时，炮膛读数是 `UNKNOWN`，`taken` 为假 → 药筒已在炮里、格里还留着一份。在 `ramOpen` 调 `load` 之前加前置判断：弹头只在 `BORE_EMPTY` 时推，药筒只在 `BORE_SHOT` 时推，否则这一刻不推（不计入拒绝次数以外的任何状态）。这段是 L1 旧代码，环形路径同样受益；加一条离线用例 + 变异。

**接受**
- 偏离"环形路径没搬进 `CrewLoadGunTrunnion`"：接受。老用法一行不动比结构整齐重要；代价是两条路径并存，不变量 1–4 靠共用的 `ramOpen / away / end` 守，B、C 两条修完即可。
- 4×4 在环形路径上也慢 25%：接受（卡 3.5 本来就按方块定）。
- 绑定、同船判断、够不到 / 炮闩不对的拒绝与提示、读档不迁移、`servesGun` 关掉车组计时装填：读码无问题。

**记录（不要求改）**
- `CrewLoadGunMount.pitchLo / pitchHi` 写死 ±90（CBC 的限位是私有的）。装填角 0° 一般在范围内；炮的俯角限位不含 0° 时会一直压不到，靠超时中止。实机若遇到再说。
- 水平角到方向的换算（`-sin, cos`）、机头目标角、炮尾位置反推，都只有离线自洽，没有对着真 CBC 验过；验收 7、8 是第一次真验证。
- CBC 版本：javap 用的是 5.8.2 官方包，用户包是 5.8.3edited，差异未核——合线后 Grok 本机第一件事是确认 `CannonMountBlockEntity.setPitch / getPitchInterface` 还在。
- 未审 / 运行待验：整包编译、容器 7–12、实机 13–16 全部未做。

### 第 2 轮（Fable，2026-11-23，`feat/loader-open-1@7fbdbde8`，按 r2 审；读码 + 读 §6，没编译没实跑）
**结论：修后合。** 3.3 已按 r2 重做，方向对：借现有的 `MixinCannonControllerScopeHold`（没有新写 TAOV Mixin）在窗口内停住 TAOV，停不了就刻末后写，被推开超过 5 刻退到"放平再装"；所有退出路径都走 `closeWindow`。第 1 轮的必改 A 视为已做；**必改 B、C 仍在**（第 1 轮的消息当时没送达，不是执行者漏看），另加一条。

**必改**
1. **TAOV 暂停会泄漏**（新）。`ScopeTaovBridge.LOAD_HOLD / LOAD_MOUNTS` 是静态表，只靠 `resumeLoad(holder)` 清。两种情况清不掉，结果是那台 TAOV 控制器一直被停着：
   - 存档时正在窗口里：读档后 `open` 为空，`closeWindow(null, …)` 在 `g == null` 处直接返回，没有恢复（同一次游戏进程里退出世界再进时，旧的持有者还留在表里）。
   - 服务端停止时方块实体不一定走 `setRemoved`。
   改法：暂停做成**租约**——窗口内每刻续一次并记游戏刻，判"被停住"时超过 5 刻没续就不算；`ServerStoppedEvent` 清空两张表。离线加用例和变异（不续约仍算停住）。
2. **一门炮两台装弹机**（第 1 轮 B，不变量 6）。`bind()` 只在绑定那一刻查"这门耳轴炮的炮塔上有没有装弹机"（方块实体第 440 行）。之后再往炮塔结构上放一台并激活，两台同时装同一门炮。独立模式每 20 刻复查并让位（先降弹匣再解绑），或环形路径服务前查 `servesGun`；加离线用例。
3. **`ramOpen` 的前置状态**（第 1 轮 C）。`CrewQfBreech.load` 不看 `tryLoadingBlock` 的结果就返回 true，靠"炮膛前进了"把关是对的；但药筒被推进空膛时炮膛读 `UNKNOWN`，`taken` 为假，药筒已在炮里而格里还留一份。调 `load` 前加判断：弹头只在 `BORE_EMPTY` 推，药筒只在 `BORE_SHOT` 推。环形路径同样受益；加用例 + 变异。

**建议改（不阻塞）**
- 我方地面 AI 的瞄准没有让出（只给车组加了 `loading()` 跳过）。AI 占着的炮会落到"后写"再被判抢不过，结果是 AI 的炮永远只等不装。给 AI 那条瞄准路径加同样的跳过，或在 §6 写明"AI 占用的炮不自动装"并让整合会话知道。
- 无人控制时交还原角是一次写到位，炮会瞬间跳回去（这是我卡里"写回一次"的措辞造成的）。改成每刻 1.5° 走回去，到位即停；有占用者时仍然不写。
- 同一台 TAOV 控制器链着的其它炮在窗口内也被停住（执行者已指出）。接受，但请写进 §7 并在实机验收 14 里看一眼：多炮连在一台控制器上时，一门装弹、其余几门停转 6–15 秒是否能接受，由用户定。

**接受**
- 环形路径不搬进 `CrewLoadGunTrunnion`：接受。4×4 在环形路径上也慢 25%：接受。
- 第 2 级直接写装填角（不走小步）：接受，那一级本来就是在和别人抢。

**未审 / 运行待验**：整包编译、容器 7–12、实机 13–16 全部未做；CBC 5.8.3edited 与 5.8.2 的差异未核。


### 第 3 轮（Fable，2026-11-23，`feat/loader-open-1@8984a183`；只读第 2 轮以来的差异，没编译没实跑）
**结论：通过，可合（就我审的 CBC / TAOV 交互与复制两块而言）。**
- 必改 1 已改：TAOV 暂停改成租约（窗口内每刻 `renew`，判定时过期的自动丢弃），服务端停止清表。读档后不恢复的那条路径因此自愈。
- 必改 2 已改：两头都拦——环形路径在独立那台服务这门炮时不开工（`ringMayStart`），独立那台发现炮塔上有环形装弹机就解绑让位（`openYields`），最终环形的赢。
- 必改 3 已改：`ramOpen` 推弹前先过 `mayRam(before, charge)`。
- 建议改两条也做了：我方地面 AI 在窗口内停转（`GroundTurretMount`，水平也停，避免转走触发中止）；无人控制时按每刻 1.5° 走回原角。
- 仍然成立的记录：同一台 TAOV 控制器链着的其它炮在窗口内一起停；CBC 5.8.3edited 与 5.8.2 的差异未核；水平角换算、机头目标角、炮尾位置反推没有对着真 CBC 验过。
- **未审 / 运行待验**：整包编译、容器 7–12、实机 13–16 全部未做。合线后 Grok 本机先确认能编过、`CannonMountBlockEntity.setPitch / getPitchInterface` 在用户的 CBC 版本里还在，再做实机。

### 12-02 用户反馈：3×3 不收 CBC 炮弹（回归）
- 3.5 按截面分“标准/大弹”，CBC 大炮炮弹截面恰为 10 px 全部算大弹，3×3 一发 CBC 炮弹都收不了。改为 3×3 收所有弹（大弹占 2 单位，同拆分前），4×4 仍只收大弹（`CrewAutoloaderRules.accepts`）；`test_crew_rules.py` 531/0。另：非弹物品不再提示“转盘放不下”，按原因提示（双联炮弹药/药筒未满/非炮弹）。
