# TEST-01 无人值守游戏测试：专用服场景执行器 + 多实例并行

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：**暂停**（用户 2026-10-16："停掉自动测试"，改用 GT-01 一轮人工实测收口）；分支 `test01-testkit` 未推送的本机工作保留不合
- 来源：用户 2026-10-16："Grok 控制电脑进游戏测试，鼓励，但太笨、只能同时测一个、还抢鼠标"；追加："还能实时读 log，速度再快点；它不知道创造模式要先开飞行；召唤的抛射物全卡安全距离"。目标是游戏内验收不再靠键鼠注入，且快、可实时观察
- 执行：Grok 4.7 / xhigh（本机，要装服务端、开多实例）；允许替代：无
- 准入：本机 `D:/5` 能 `compileJava --offline`、`reobfJar --offline`（含 sealCores）；能装 Forge 1.20.1-47.3.32 服务端；有 Python 3；能推送 GitHub；做不到不许接
- 审查：审卡 Claude Fable 5.1 / 最高；代码审查 Claude Opus 5.5 / 高（不是执行会话，写卡人可审）；专责验收：无
- 基线：`integrate-20261014@03d7cca`｜分支名：`test01-testkit`
- 部署：本卡不部署到三包；测试服是独立目录。合整合线后，以后各卡的游戏内验收优先写成本卡的场景
- 相关技术卡：[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)（第一批场景就是它的回归）
- 不许碰：任何玩法逻辑与数值；Registry ID、NBT、SavedData、网络协议；三个整合包目录（测试服只从它们**复制** mods，不改原目录）；玩家正常游戏能用到的任何命令

## 1 目标与玩家可见结果
玩家看不到任何变化（测试功能默认关闭）。对开发流程的效果：
- Grok 跑 `python tools/ai/game_test.py run <场景…> --parallel 2`，脚本在后台起 2 个**无窗口的专用服**，各自加载一份存档副本，按场景文件生成船、发射抛射物、等若干拍、检查断言，结果写成 JSON 并汇总成一张表。
- 全程不开游戏窗口、不碰鼠标键盘，用户照常用电脑。
- 第一批场景覆盖 EW-03（船体方块破坏）的四步，以后新卡的游戏内验收直接写成场景。

## 2 已证事实（基线 `integrate-20261014@03d7cca`）
- Grok 之前进游戏靠键鼠注入，R6 卡第 6 段记录"进游戏后键鼠注入无效，无法开关创造栏/开容器/切语言"，6a/b/d/e/f 只能写"运行待验"。
- 本机离线 `runServer` 缺 `srgutils-0.4.11`（份一第 2 步在修）；本卡**不依赖 Gradle 运行任务**，测试服用真正的 Forge 服务端安装 + 整合线打出的 jar。
- 已有诊断命令可直接当观测点：`/radar_destruction status`（`jobs`、`applied`）、`/radar_diag shipdamage <id>`、`/radar_diag kernel`；`[weapon-destruction]` 每次事件一行日志（TK-001）。
- 已有命令都用 `Commands.literal(...)` 在各自的 `*Commands` 类里注册（例：`diag/RadarDiagCommands.java:32`、`arena/ArenaCommands.java:49`）。
- 本模组查船/施力唯一入口是 `vs2/VsPhysics`（`.cursor/rules/vs-physics.mdc`）：冻船 `setStatic`、施力 `applyDeltaV`/`applyForce`、查船 `shipAt`/`shipById`。
- 整合包里有大量纯客户端模组（Embeddium、Oculus、Distant Horizons 等，见 10-16 海猴崩溃报告的模组表），不能原样放进专用服。
- **抛射物保险**：`BreadMissileVsSafety.isArmed`（`BreadMissileVsSafety.java:803-825`）要求 `tickCount ≥ armingTicks`（常量 `ARMING_TICKS=25`）、离出生点 ≥ `MIN_ARM_DISTANCE=12` 格（无发射舰时），另有 `BombDropSafe.inFuse`、`AamDropSafe` 两道。在目标跟前生成的抛射物撞上时还没武装 → 不触发（用户 10-16 观察到"召唤的抛射物全卡安全距离"）。
- EW-11（AI 基准测试）有自己的 `bench/` 包和 `/radar_bench` 竞技场命令，专测 AI 对战；本卡是通用测试框架，两者不合并（第 7 段）。

## 3 设计（定死）

### A 开关（新包 `com.yourname.radaraddon.testkit`，全部顶层类）
- `TestkitGate`：`static boolean enabled()` = JVM 参数 `-Dradaraddon.testkit=true`。**没有这个参数时，`/ew_test` 命令根本不注册**；有参数时命令需要权限等级 4。发行包默认没有参数，玩家用不到。

### B 场景文件（`.properties` 风格的纯文本，一行一步）
- 位置：仓库 `tools/ai/testkit/scenarios/*.scn`；脚本启动时把需要的场景复制到测试服的 `ew_test/scenarios/`。
- 头部键：`name=`、`seed=`、`timeout_ticks=`（整场上限，默认 6000）、`phases=`（默认 1；2 表示中间要重启服务器，见 E）。
- 步骤（`step.<序号>=<动词> <参数…>`，按序号顺序执行）：
  - `ship <别名> box <dx> <dy> <dz> <方块id> at <x> <y> <z>`：在世界坐标放一个实心方块盒并组成 VS 船，别名记下船 id。
  - `shell <别名> <方块id>`：把该船最外一层换成指定方块（用来测 Copycats 薄壳等）。
  - `freeze <别名>` / `unfreeze <别名>`：`VsPhysics.setStatic`。
  - `push <别名> <vx> <vy> <vz>`：`VsPhysics.applyDeltaV`，给船一个世界速度（格/秒），用来测"活船"。
  - `wait <拍数>`；`wait_ready <别名> <最多拍数>`：等船已加载、区块就绪、物理在跑（`shipById` 非空且连续 20 拍坐标有效），超时算该场景失败并写原因。
  - `fire <别名> <实体id> vel <速度> at <目标> [standoff <格>] [nbt <SNBT>]`：生成抛射物并给速度（**`vel` 以格/拍计**，即 `setDeltaMovement` 的单位；`push` 仍是格/秒），记成别名。`<目标>` 是 `world <x> <y> <z>` 或 `ship <船别名> <bx> <by> <bz>`（船体格当前世界位置）。**不绕过保险**：出生点放在目标沿来向往回 `standoff` 格处；不写 `standoff` 时自动取 `max(12, vel×(armingTicks(实体)+5)) + 4`，`armingTicks` 读 `BreadMissileVsSafety.armingTicks(entity)`，**不写死 25**；下落类抛射物再加上 `BombDropSafe` 引信时间内的下落距离（执行者查代码写进注释），保证飞到目标前自然武装。另有 `fire_from <别名> <实体id> from <x> <y> <z> vel <vx> <vy> <vz>` 给需要精确出生点的场景（这时保险由场景自己负责）。
  - `wait_until <指标> <运算> <值> <最多拍数>`：条件满足立即往下走，超时算失败。**场景里优先用它，少用固定 `wait`**（提速）。
  - `cmd <命令>`：以服务器身份执行一条命令（输出写进结果的 `log` 字段）。
  - `mark <名字>`：把当前观测值存成快照，供后面的断言算差值。
  - `assert <指标> <运算> <值> [since <快照名>]`：见 C。
- 解析失败（未知动词、参数个数不对、序号重复）在开跑前就报错，不进游戏逻辑。

### C 观测指标（`TestMetrics`，只读）
- `destruction.jobs`、`destruction.applied`：读 `WeaponDestructionService` 已有的计数（和 `/radar_destruction status` 同源）。
- `ship.<别名>.exists`（0/1）、`ship.<别名>.blocks`（船上非空气方块数，只数已加载区块）、`ship.<别名>.speed`（格/秒）。
- `air.<别名>.<bx>.<by>.<bz>`：船体格 (bx,by,bz)（相对盒子最小角）现在是否空气（0/1）；`air.world.<x>.<y>.<z>` 同理用于地面。
- `proj.<别名>.state`：`flying` / `triggered`（触发了破坏事件）/ `dud`（碰撞或消失时未武装）/ `gone`（消失但没触发）。`dud` 时结果里写原因（拍数不够 / 距离不够 / 引信 / 近炸保险），读 `BreadMissileVsSafety` 现有判定，不改它。
- `log.<键>`：本场景开始后日志里出现某个关键字的次数，关键字在场景头部用 `log.<键>=<子串>` 声明（例：`log.wd=[weapon-destruction]`）。
- 运算：`== != > >= < <=`；`since <快照>` 表示用"当前值 − 快照值"比较。

### D 执行器（`TestScenarioRunner`，服务端 tick 驱动）
- `/ew_test run <场景名> [phase]`：加载场景，在服务器 tick 事件里逐步执行（一拍最多推进一个非等待步骤），同一时刻一个服务器只跑一个场景。
- `/ew_test status`、`/ew_test abort`。
- 结束（全部步骤完成、断言失败、超时、或抛异常）时写结果文件 `ew_test/results/<场景名>-p<阶段>-<时间戳>.json`：`scenario`、`phase`、`result`（PASS/FAIL/TIMEOUT/ERROR）、`assertions[]`（名字、指标、运算、期望、实际、是否通过）、`ticks`、`build`（`Early Warning … build=` 那一行）、`mspt_avg`、`error`（异常堆栈前 20 行）、`log`（`cmd` 输出）。然后在控制台打一行 `EW_TEST_DONE <结果文件路径>`，供脚本识别。
- 场景里生成的船和实体，结束时一律清理（`discard` / VS 删船），除非场景头部写 `keep=true`。

### G 实时观察（不用等跑完）
- 执行器每发生一件事就往 `ew_test/events.jsonl` 追加一行并立即刷盘：`{t, tick, slot, scenario, phase, kind, …}`，`kind` 至少有 `step_start` / `step_done` / `assert` / `proj` / `destruction`（同一事件的 `[weapon-destruction]` 摘要）/ `warn` / `error` / `done`。
- `game_test.py watch [--slot N]`：实时跟踪所有槽的 `events.jsonl` 和 `logs/latest.log`（只转出 `ERROR`、`Exception`、`[weapon-destruction]`、`EW_TEST_` 开头的行），每行加槽号前缀打印到控制台。`run` 默认就边跑边打印同样的内容；`--fail-fast` 遇到第一条 `error` 或失败断言就停掉该槽当前场景。
- Grok 跑测试时**边跑边读**这个输出，不等最后的汇总。

### H 提速
- **常驻实例**：`game_test.py serve --slots N` 起 N 个测试服后常驻；`run` 把场景排进队列，空闲槽直接接着跑，不再每个场景重启一次服务器（模组服务端启动是最大的开销）。`stop` 关掉全部。
- **场景地块**：每个场景在自己的地块里跑（槽内第 k 个场景的原点 = 模板原点 + k×512 格，沿 x 排开），互不干扰，也不用重置世界；场景结束照 D 清理船和实体。测试世界用平地世界、**区块按需生成，不预生成**；区块就绪靠 `wait_ready` 保证。
- **加速时钟（试验，默认关）**：场景头部 `sprint=true` 时，执行器只在 `wait` / `wait_until` 期间让服务器不休眠地连续跑拍（测试开关打开时才有的 Mixin，只改 `MinecraftServer` 的等待）。VS 物理线程是否跟得上没核实：验收 13 必须证明同一场景开不开加速结果一致，否则这一项保持关闭，写第 7 段。
- 结果里记每个场景的真实耗时和游戏拍数，汇总表给出总耗时。

### E 启动脚本 `tools/ai/game_test.py`（Python 3，只用标准库）
- `prepare --base <目录> --from-pack <整合包目录> --jar <early-warning jar>`：一次性建"基础服务端"：
  - Forge 1.20.1-47.3.32 服务端（`installer --installServer`）；
  - 从整合包 `mods/` **复制**（不改原目录）服务端能用的模组，排除名单放 `tools/ai/testkit/server_mods_exclude.txt`（执行者先启动一次，按崩溃报错逐个补名单；名单和每条的排除理由写第 6 段）；
  - 放入指定的本模组 jar；`server.properties`：`online-mode=false`、`level-type=flat` 或指定存档、`spawn-protection=0`；`eula.txt` 只有用户显式传 `prepare --accept-eula` 时才写 `eula=true`，不传就停下并提示用户自己决定；
  - 生成一张固定的测试存档模板（平地世界，区块按需生成），存在 `<base>/world_template/`。
  - 启动时检查 `--base`：用真实路径（`Path.resolve()`，解开 Windows 联接/符号链接）判断，**落在三个整合包目录或 `D:/5` 之内就拒绝运行**。
- `run <场景…> [--parallel N] [--keep]`：
  - 每个并行槽复制一份实例目录：`mods/` 和服务端库用**硬链接**，`world/` 从模板完整复制，`server.properties` 端口各不相同；
  - JVM 参数：`-Xmx6G -Dradaraddon.testkit=true`（`--xmx` 可改）；无窗口启动（`nogui`），通过标准输入发命令；
  - 等日志里出现服务器启动完成，再发 `/ew_test run <场景>`；等 `EW_TEST_DONE`；`phases=2` 的场景先 `stop`、重新启动同一实例、再发 `run <场景> 2`；
  - 进程异常退出：收集 `crash-reports/` 最新一份，结果记 CRASH；
  - 默认 `--parallel 2`，上限 3（32 GB 内存）；每个槽跑完一个场景就换下一个，全部完成后打印汇总表（场景、阶段、结果、耗时、失败断言），并写 `ew_test_summary.json`；
  - 不加 `--keep` 时删掉实例目录（只删脚本自己建的目录；删除前先 `resolve()` 真实路径，再确认它在 `<base>/instances/` 之下，不满足就不删并报错）。
- 脚本不碰三个整合包目录，不碰用户的 `.minecraft` 存档。

### F 第一批场景（`tools/ai/testkit/scenarios/`）
对应 EW-03 第 2–5 步（只是把人工步骤换成脚本，EW-03 卡本身不改）：
- `ew03_ground.scn`：地面投放一个 `Bombtanshe` 实体 → `destruction.applied` 增加、`destruction.jobs` 最终 = 0、`air.world.*` 抽查落点格变成空气。
- `ew03_frozen_ship.scn`：铁块盒船 9×5×15，`freeze`，侧面和甲板各 `fire` 一发 → 被击格变空气、`ship.<别名>.blocks` 减少、`log.wd` ≥ 2。
- `ew03_moving_ship.scn`：同样的船 `push` 到 10 格/秒，`fire … at ship <别名> <bx> <by> <bz>` 打侧面 → 同上（TK-001 回归：活船也开洞）。
- `ew03_reload.scn`（`phases=2`）：第 1 阶段命中后马上结束；重启后第 2 阶段 `wait 100` → `destruction.jobs == 0`。

### 明确不做
- 不做客户端画面检查（截图、界面、HUD）：那是 TEST-02。
- 不改 EW-11 的 `bench/` 和 `/radar_bench`。
- 不改任何玩法代码；场景里发现的玩法问题写第 6 段，交对应卡。
- 不提交测试服二进制、模组 jar、存档到仓库（只提交脚本、排除名单、场景文件）。

## 4 验收（不许删改；要改先在卡上申请）
1. **开关**：不带 `-Dradaraddon.testkit=true` 启动测试服，`/ew_test` 返回"未知命令"（贴控制台原文）；带参数时权限等级 < 4 的执行者被拒。
2. **解析**（纯测试）：`tools/ai/test_testkit_scenario.py` 编译真实的场景解析类：合法场景逐步解析正确；未知动词、参数个数错、序号重复各报一条明确错误；**演示**：把"序号重复"检查删掉后对应断言失败。
3. **单场景**：`game_test.py run ew03_frozen_ship` 跑出 PASS 的结果 JSON（贴全文）。
4. **会失败**：复制一份 `ew03_frozen_ship.scn`，把某条断言改成不可能成立的值，跑出 FAIL，JSON 里能看到期望值和实际值（贴出来）。
5. **并行**：`run ew03_ground ew03_frozen_ship ew03_moving_ship ew03_reload --parallel 2` 跑完，贴汇总表和总耗时；两个实例同时运行期间截一张任务管理器（两个 java 进程）。期间**不打开任何游戏窗口**。
6. **重启阶段**：`ew03_reload` 两个阶段都有结果文件，第 2 阶段 `destruction.jobs == 0`。
7. **崩溃识别**：用一个故意抛异常的场景（例如 `cmd` 一个会让测试命令抛出的参数，或单独加一个仅测试用的 `crash` 动词，只在开关打开时可用）验证脚本把它记成 ERROR 或 CRASH，并附上堆栈或崩溃报告路径。
8. **不碰原目录**：跑完后三个整合包的 `mods/` 和存档目录修改时间不变（贴 `dir` 前后对比），实例目录已清理。
9. **文档**：`AGENTS_DEV_ENV.md` 新增一节"无人值守游戏测试"（怎么 prepare、怎么 run、场景怎么写、结果在哪），不超过 30 行；`workspace.py check` 通过。
10. 编译：`compileJava --offline` 与 `reobfJar --offline`（含 sealCores）末几行；`merge-tree` 对整合线无冲突。
11. **保险不被绕过、自动 standoff 有效**：`ew03_frozen_ship` 的抛射物 `proj.*.state == triggered`；另做一个对照场景用 `fire_from` 把出生点放在目标前 3 格，结果 `dud`，原因写"距离不够"或"拍数不够"（贴两份 JSON）。
12. **实时观察**：`run … --parallel 2` 期间控制台持续打印两个槽的事件（贴一段带槽号的输出，含 `step_start`、`proj`、`destruction`、`done`）；`--fail-fast` 在验收 4 的失败场景里提前结束。
13. **提速**：`serve --slots 2` 后连续 `run` 第一批 4 个场景两遍，贴第一遍（含启动）和第二遍（常驻）的总耗时；加速判定：先用默认模式把 `ew03_moving_ship` 跑两次，记下两次之间的差异（被击格集合、`ship.*.blocks`）作底线；然后 `sprint=true` 跑 `ew03_frozen_ship`（冻船，结果确定），被击格必须与默认**完全一致**；`sprint=true` 跑 `ew03_moving_ship`，断言结果必须一致、差异不大于默认两次之间的差异。两项都满足才允许保留加速，否则第 6 段写"加速关闭"及原因。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；执行器状态在停服时清理
- [ ] 协议 / 存档键 / 注册 ID：未改
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-* HEAD`）
- [ ] 测试命令在没有开关时不注册
- [ ] 仓库里没有二进制、jar、存档

## 6 结果（执行者填）

## 7 风险与未知
- **组船方式**：VS 2.3.0-beta.10 里用代码把方块组成船的接口未核（候选：本模组蓝图出库用的组船路径，或 VS 的 `ShipAssemblyKt`）。执行者用 `javap` 核签名，选一种，写第 6 段；两种都不行就停下写第 7 段，不要用模拟键鼠去点 VS 的组装器。
- **抛射物武装条件**：bread 抛射物要满足 `BreadMissileVsSafety.isArmed` 等条件才在碰撞时触发，具体 NBT 需执行者查代码确认。
- **服务端模组清单**：TAOV、VS、CBC 等是否全部能在专用服加载，要实测；有模组只能客户端用而本模组依赖它的，写第 7 段。
- **和 EW-11 的关系**：EW-11 的竞技场基准测试以后可以改成用本卡的脚本批量跑，本卡不做。
- 加速时钟和 VS 物理线程的同步关系未知，见 H 与验收 13。
- 后续第二批场景：EW-06（保险，需要假玩家当船主和攻击者）、FX-02 的入射方向用例、OP-01 背面效果、K2 游戏内检查 d/e。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

**审卡 2026-10-16 Fable 5.1 / 最高：修后开工。** 事实核对（`03d7cca`）：`BreadMissileVsSafety.isArmed :803-825` 顺序是 AAM 近炸保险 → `AamDropSafe.isDud` → `BombDropSafe.inFuse`（`BombDropSafe.java:93`）→ `tickCount < armingTicks(entity)` → 嵌在发射舰 → 火箭巢例外 → 无发射舰时离出生点 ≥ `MIN_ARM_DISTANCE=12`（`:55`）；`ARMING_TICKS=25`（`:52`）是默认，实际按 `armingTicks(entity)` 取。`/radar_destruction status`（`DestructionDiagnostics.java:15`）、`/radar_diag shipdamage|kernel`（`RadarDiagCommands.java:33-38`，卡写 :32 差一行）都在。`VsPhysics` 有 `shipAt :21`、`shipById :60`、`setStatic :127`、`applyForce :187/198`、`applyDeltaV :236`。R6 卡第 6 段 `:154` 确有"键鼠注入无效"。与 EW-11：`bench/`、`/radar_bench` 不碰，不重复；与 VS-01/K3 无文件交集；与 FX-02 都要改 `mixins.radaraddon.json`（各自追加一行，谁后合谁解），OP-01 不碰 testkit。设计方向对：开关不注册、权限 4、不绕保险、事件流、常驻实例、删除范围限死，都写到了。六处改：
1. 第 3 段 B `fire` → **速度单位和 standoff 公式没写单位**：`push` 用格/秒，`fire vel` 没说。定为 `vel` 以格/拍计（抛射物 `setDeltaMovement` 的单位），standoff = `max(12, vel×(armingTicks(实体)+5)) + 4`，`armingTicks` 读 `BreadMissileVsSafety.armingTicks(entity)` 而不是写死 25；下落类再加 `BombDropSafe` 引信对应的下落距离。
2. 第 3 段 F `ew03_moving_ship` → 用了未定义的动词 `aim` → 改成 `fire … at ship <别名> <bx> <by> <bz>`。
3. 第 3 段 H "模板存档预先生成好这些地块的区块" → 没写谁生成、怎么生成 → 二选一写死：平地世界按需生成（去掉预生成要求，`wait_ready` 已覆盖区块就绪），或 `prepare` 时用 `/forceload add` 逐地块预生成后再 `remove`；推荐前者。
4. 验收 13 "`sprint=true` 与默认各跑一次 `ew03_moving_ship`，被击格完全一致" → 活船物理本身跨次不可复现，默认模式自己跑两次也未必一致，这条会把加速冤枉掉或放过 → 改成：先默认跑两次取"跑间差异"作底线；加速用 `ew03_frozen_ship`（冻船，确定性）要求被击格完全一致，`ew03_moving_ship` 只要求断言结果一致且差异不大于默认的跑间差异。
5. 第 3 段 E `eula.txt` → 脚本替用户写 `eula=true` 不合适 → 改成 `prepare --accept-eula` 由用户显式传，不传就停下提示；第 6 段不用再"注明用途"。
6. 第 3 段 E 删除范围 → "检查路径在 `<base>/instances/` 下"要先 `resolve()` 真实路径（Windows 联接/符号链接）再比前缀，且 `--base` 不得落在三个整合包目录或 `D:/5` 之内（启动时检查并拒绝）。
非阻塞：`events.jsonl` 每事件刷盘在服务端线程，测试用可接受；`cmd` 动词以服务器身份执行任意命令，只在开关+权限 4 下可用，合规；EW-11 的 `/radar_bench` 要求执行者本人在场景维度，以后要让它跑在本框架上得先改它的拒绝条件（第 7 段已记"本卡不做"，保留）。

**复看 2026-10-16 Fable 5.1：通过，可开工。** 六处都落实：`vel` 定为格/拍、standoff 按 `armingTicks(entity)` 取并加下落距离；`aim` 改成 `fire … at ship`；平地按需生成、`wait_ready` 兜区块；验收 13 改成"默认两次取跑间差异作底线，冻船要求完全一致，活船不超底线"；EULA 由用户显式 `--accept-eula`；删除前解真实路径并拒绝落在整合包目录或 `D:/5` 内的 `--base`。开工后我只看第 6 段的服务端模组排除名单理由、组船接口选型（第 7 段第 1 条）与验收 11/13 的两份 JSON。

