# EW-12 类加载崩溃复测

> 给执行者：这是**读日志 + 游戏复测**卡，不改代码、不换 jar。第 3 段步骤照做，每步留原文证据；第 4 段验收由卡头审查者逐条核对，不许删改。
> **根因没有证据就不许写"已修"。** 报告与事实不符扣分比返工重。

- 状态：通过（2026-10-15 Opus 审查；本轮无类加载崩溃，转常设流程）
- 来源：[PL-001](../plans/PL-001-review-20261015.md) #12；接替旧卡 [类加载复测](archive/2026-10-14-stability-classload.md)
- 执行：Grok 4.6 / xhigh（读日志、整理、给用户复测清单）；允许替代：无。能复现时根因交 A 档 Claude Fable 5.1 / 最高，另开根因卡
- 准入：**EW-02 已部署**——三包跑的 jar 带 EW-01 身份行，`docs/ai/deploy-log.md` 有该提交的记账行且不是"推断"；本机能读三包的 `crash-reports/`、`logs/`、`mods/`；能推送 GitHub（只推本卡第 6 段）。做不到不许接
- 审查：Claude Opus 5.5 / 高；不是执行会话（写卡人可审）；专责验收：无
- 基线：以 deploy-log 里 EW-02 那一行的提交为准，开工时抄到这里：`d79d78d`；查源码一律 `git show <该提交>:<路径>`｜分支名：无（不改代码）
- 部署：本卡不部署、不换 jar
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，类加载在"待迁移"一栏，尚无正式技术卡；读 [运行边界](../../../工作经验/lessons/runtime-boundaries.md)。TK-001 的无效试法"用 jar 里有没有某类判断版本"在本卡同样无效
- 不许碰：任何源码、Mixin 配置、jar；不许删、改、挪 `mods/` 里的文件（发现重复 jar 只记录并报给部署者）；不许改日志级别或屏蔽日志；不许加 try/catch"试试看"；不许写"已修"

## 1 目标与玩家可见结果
每一份新的类加载崩溃都能说清楚是哪一种：**运行中 jar 被覆盖**（不是代码问题）、**身份不明**（不算证据）、还是**真正的代码崩溃**；真正的崩溃能复现就交 A 档查根因。
看得见：第 6 段有一张表，一份崩溃一行，每一格都有日志原文为证；没有"可能已修好"这种话。

## 2 已证事实
- 旧卡：10/05–10/11 留了 11 份崩溃报告，9 份是类加载失败，涉及 7 个类：`FlammableCriticalMine`、`YardAuditEntry`、`AiWreckLoot`、`TorpedoNetOps`、`RadarDiagWorker`（3 次）、`DsFigurineCrew`、`FlameLauncherOps`；这些类当时都在 jar 里（[旧卡](archive/2026-10-14-stability-classload.md)）。旧报告原件不在仓库，本卡不重新统计它们。
- 7 个类在 `integrate-20261014@b1008b4` 上都还在：`compat/taov/FlammableCriticalMine.java`、`shipyard/YardAuditEntry.java`、`wreck/AiWreckLoot.java`、`combat/TorpedoNetOps.java`、`diag/RadarDiagWorker.java`、`client/DsFigurineCrew.java`、`bread/cannon/FlameLauncherOps.java`。
- 其中两个类被**外部类上的 Mixin 直接引用**：`mixin/cbc/MixinCannonMountRackAssembly.java:17,44`（`@Mixin(CannonMountBlockEntity)`，调 `FlameLauncherOps.isLauncher`）、`mixin/cbc/MixinFixedCannonMountRackAssembly.java:40`、`mixin/MixinEntityFlameOverheat.java:4,25`；`mixin/MixinFlammableCriticalMine.java:16,21-22`（`@Mixin(BlockBehaviour.BlockStateBase)`，调 `FlammableCriticalMine`）。项目约束是"外部 Mixin 不硬引本模组实现"（AGENTS.md）。这是排查点，**不是已证根因**。
- 其余类的调用入口：`RadarDiagWorker` ← `diag/RadarDiagGate.java:17,19`、`diag/RadarDiagPack.java:50,54`（`/radardiag pack|profile`，`diag/RadarDiagCommands.java:26-27`）；`YardAuditEntry` ← `shipyard/PlayerYardProfile.java:23,143,148,179`；`AiWreckLoot` ← `wreck/AiWreckEvents.java:46`、`deadlystrike/DsFigurineLuckyAura.java:62,69`；`TorpedoNetOps` ← `block/TorpedoNetBlock.java:44,149`、`combat/MunitionAirburst.java:131`；`DsFigurineCrew`（客户端）← `client/DsFigurineMeshes.java:119,138,199,258`。
- 身份行（EW-01 交付后才有，整合线 `b1008b4` 上还没有）：启动时打一行 `Early Warning 1.0.0 build=<12位提交> dirty=<true|false> protocols main=… eo=… munition=… …`，同一行写进 `<游戏目录>/radaraddon/debug/agent.jsonl`，并注册崩溃报告段 `Early Warning build`（[EW-01](2026-10-15-ew01-identity-formal.md) 第 3 段 B）。这行在启动时算好存在内存里，所以**崩溃报告里的身份是进程启动时加载的那个 jar**，不是崩溃时磁盘上的 jar。jar 内还有 `radaraddon/build.properties`（`commit`、`dirty`、`built`）。
- 现有崩溃段：`debug/WorldTelemetry.java:77` 已注册 `radaraddon telemetry` 段。`agent.jsonl` 位置见 `debug/AgentDebugLog.java:28`。
- 部署日志列：时间｜目标｜字节｜SHA256｜协议｜提交｜注（`docs/ai/deploy-log.md`）；10-14 的行全是"推断"，专用服"未同步 / 未知"。
- 日志分组工具：`python tools/ai/workspace.py log <路径> [--groups N] [--frames N] [--match 文本]`（`tools/ai/workspace.py:250-255`）。
- 环境说明：运行中替换 jar，旧进程仍可能用旧类；只清理确认是本模组旧版本的重复 jar（`AGENTS_DEV_ENV.md` "部署与验证"）。EW-01 第 7 段：旧名 `radar-standalone-*.jar` 与 `early-warning-*.jar` 同在会重复 modid。
- 经验（运行边界）：CNF 先取缺失类、最早的初始化异常和 Caused by，核对运行 jar/hash/重启时机、类是否存在、调用者 ClassLoader、客户端类是否跑进专用服；**jar 里有这个 class 不能证明调用者能加载它**；不能只凭 CNF 就认定是内部类或"重启就好"。

## 3 设计（步骤定死）
**第 0 步 准入核对**（每个包：海猴、TAOV2 Sea Power、2.3c；专用服有路径就加上）
- 列 `mods/` 里文件名含 `radar-standalone` 或 `early-warning` 的全部文件；算 SHA256；读 jar 内 `radaraddon/build.properties`。
- 对 deploy-log 最后一行该包的记录：SHA、提交一致才算准入通过。任何一包不一致、或本模组 jar 不止一个 → 写第 6 段，通知 Grok 4.6 部署者，该包的崩溃一律归"身份不明"。

**第 1 步 收集**：各包 `crash-reports/` 里时间晚于部署时间的报告；对应的 `logs/latest.log`、`logs/debug.log`、按时间找回已滚动的 `logs/*.log.gz`；`radaraddon/debug/agent.jsonl`。原件拷到本机一个新目录留证，不改原件。没有新崩溃 → 跳到第 5 步。

**第 2 步 先判是不是 jar 被换过**（每份崩溃填一行，按顺序判，命中即停）：
| # | 条件 | 归类 |
|---|---|---|
| ① | 崩溃报告里没有 `Early Warning build` 段，日志里也找不到身份行 | 身份不明——不算代码证据 |
| ② | 本次进程启动时间早于该包最后一次部署时间，崩溃时间晚于部署时间 | 运行中 jar 被覆盖——不是代码问题 |
| ③ | 崩溃段里的 `build=` ≠ 当前 `mods/` 里 jar 的 `commit` | 运行中 jar 被覆盖 |
| ④ | `mods/` 里本模组 jar 不止一个 | 重复 jar——报部署者，不进根因 |
| ⑤ | 以上都不是 | 有效崩溃 → 第 3 步 |
- 启动时间取日志里身份行的时间（日期从崩溃报告 `Time:` 或滚动日志文件名补）；部署时间取 deploy-log。

**第 3 步 分组与定位**（只对有效崩溃）：
- `python tools/ai/workspace.py log <latest.log> --groups 12 --frames 8`，再分别 `--match ClassNotFoundException`、`--match NoClassDefFoundError`、`--match ExceptionInInitializerError`、`--match "invalid dist"`、`--match Mixin`。输出贴第 6 段。
- 每份记：缺失的类；**最早**的异常和 Caused by（`Could not initialize class X` 要往前找 X 第一次初始化失败的堆栈）；直接调用它的那一帧在哪个类、是不是本模组写进外部类的 Mixin；线程（Server thread / Render thread / 工作线程）；客户端还是专用服；`unzip -l <jar>` 里有没有这个 class（有也不代表能加载）。
- 子类：缺类（jar 里没有）｜初始化失败｜加载器不同（经外部类 Mixin 调进来）｜客户端类进了专用服｜其他。只写日志能证明的那一项，证明不了写"其他"。

**第 4 步 复现**：有效崩溃——游戏和服务器全部退出，冷启动同一个包、同一个存档，重复崩溃前日志里最后的操作，最多试 2 次（游戏内操作由用户做，Grok 4.6 给步骤并读日志）。复现 ≥1 次 → "可复现"：把崩溃报告、日志片段、jar SHA 与身份行、复现步骤打成证据包，按 [任务卡模板](../templates/task.md) 开根因卡交 Claude Fable 5.1，本卡停在这里。没复现 → "未复现"，留在表里。

**第 5 步 没有新崩溃时主动复测**（用户操作，Grok 4.6 读日志）：冷启动海猴客户端，进一个旧存档，每条首次触发一次，各记"通过 / 崩溃 / 未运行"：
1. `/radardiag pack`（`RadarDiagWorker`）
2. 装一座带火焰发射器的 CBC 炮架并组装（`FlameLauncherOps`，经 `MixinCannonMountRackAssembly`）
3. 船坞存入再取出一条小船（`YardAuditEntry`）
4. 放一格鱼雷网（`TorpedoNetOps`）
5. 打沉一艘 TAOV AI 船并捡残骸掉落（`AiWreckLoot`）
6. 看一眼 DS 手办方块（`DsFigurineCrew`，客户端）
7. 挖一个 TAOV 可燃临界雷方块（`FlammableCriticalMine`，经 `MixinFlammableCriticalMine`）
专用服若有路径：冷启动一次，客户端连上后做 1、3。没有就写"专用服未运行"。

**第 6 步 结论用语（定死）**：每份崩溃只能落在三种之一——"运行中覆盖 / 身份不明 / 重复 jar（非代码证据）"、"有效崩溃·未复现"、"有效崩溃·可复现·已交 A 档（根因卡链接）"。**不许写"已修""应该好了""大概是覆盖"**。另外：
- 在旧卡 `2026-10-14-stability-classload.md` 末尾加一行指向本卡（只加这一行）。
- 只有证实了新的模式（例如第 2 步②确实发生），才在 `工作经验/lessons/runtime-boundaries.md` 的"下次先查"加一条"先比身份行与部署时间"；没有新证据不动经验文件。

**明确不做**：改代码、改 Mixin、换 jar、删重复 jar、调日志级别、猜根因。

## 4 验收（不许删改；要改先在卡上申请）
1. 准入表：每个包（含专用服或"未运行"）一行——本模组 jar 文件名列表、SHA256、`build.properties` 的 commit/dirty、deploy-log 对应行的时间与提交、是否一致。不一致的明确标出。
2. 崩溃表：每份新崩溃一行——文件名｜崩溃时间｜进程启动时间｜崩溃段 `build=`｜当前 mods jar commit｜最近部署时间｜第 2 步归类（写命中第几条）｜缺失类｜最早异常 + Caused by｜调用帧｜线程｜端（客户端/专用服）｜jar 内有无该类｜复现次数与结果。每格能在附的原文里找到（贴行或写原文件名:行号）。
3. 每份有效崩溃附 `workspace.py log` 的分组输出（含 `--match` 那几次）。
4. 没有新崩溃时，第 5 步 7 项逐条有结果；"未运行"写原因。
5. 第 6 段没有"已修"一类字样；"可复现"的每一份都附根因卡路径和证据包位置。
6. 第 6 段已提交并推送，写提交号。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`a056ea982de2b0ca486647a8b327c3f78e8ebad2`（`docs-agent-workflow`；本行补记于后续提交）
- [x] 第 0 步三包 SHA 与 deploy-log 对比结果
- [x] 每份崩溃都过了第 2 步，写明命中第几条
- [x] 有效崩溃都有 `workspace.py log` 输出（无类加载有效崩溃；仍附 latest.log 分组）
- [x] 没有改动任何源码、jar、mods 文件、日志设置
- [x] 结论用语只用第 6 步那三种（类加载表为空；F3+C 不按类加载有效崩溃）
- [x] 旧卡末尾已加指向本卡的一行

## 6 结果（执行者填）

**未改代码、未换 jar、未部署。** 查源码用 `git show d79d78d:<路径>`。证据：`docs/ai/evidence/2026-10-15-ew12/`。

### 第 0 步准入
EW-02 deploy-log（工作区 `docs/ai/deploy-log.md` 2026-10-15 20:10:00 行，非「推断」）：三包 `early-warning-1.0.0.jar` 58218601 字节 SHA256 `347A9C385678E682FAF78197631F86269C5ED237B5731D5FD23736CFB6BF6E05` 提交 `d79d78d`。

| 包 | 本模组文件 | SHA256 | build.properties | 与 deploy-log | 说明 |
|---|---|---|---|---|---|
| 海猴 | `early-warning-1.0.0.jar` | `347A9C38…B6BF6E05` | commit=`d79d78ddb019` dirty=false built=2026-10-15T09:10:13Z | 一致 | 另有 `radar-standalone-1.5.5.jar.integrate.bak` SHA `68A455A8…`，Forge 不加载 `.bak` |
| TAOV2 Sea Power | 同上 jar | 同上 | 同上 | 一致 | 同上 `.bak`；无 `crash-reports/` |
| 2.3c | 同上 jar | 同上 | 同上 | 一致 | 同上 `.bak` |
| 专用服 | — | — | — | 未运行 | deploy-log「未同步 / 未知」 |

活 jar 各包只有一个 `early-warning-1.0.0.jar`，准入通过。`.bak` 记给部署者，不当第 2 步④。

### 崩溃表（部署 20:10 之后）
| 文件 | 崩溃时间 | 进程启动 | `build=` | 当前 jar commit | 最近部署 | 第 2 步 | 缺失类 | 最早异常 | 调用帧 | 线程 | 端 | jar 内有该类 | 复现 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 海猴 `crash-2026-10-15_20.25.25-client.txt` | 2026-10-15 20:25:25 | 身份行 20:21:35（`2026-10-15-1.log.gz:1073`） | `d79d78ddb019`（报告末 `Early Warning build:` 段） | `d79d78ddb019` | 20:10:00 | ①–④都不命中覆盖/身份不明/重复 jar。**不是类加载崩溃**（`Description: Manually triggered debug crash`，F3+C） | 无 | `java.lang.Throwable: Manually triggered debug crash` | `KeyboardHandler.m_90931_` | Render thread | 客户端 | n/a | EW-02 第 7 步已记录，本卡不交 A 档 |

TAOV2 / 2.3c：部署后无新 crash-report。2.3c `latest.log` 无 EW-02 后身份行（该包本次未冷启动）。

**无新的类加载崩溃。** 不写「已修」。没有「运行中 jar 被覆盖」的证据：`build=` 与磁盘 jar commit 相同，启动 20:21 晚于部署 20:10。

### `workspace.py log`（海猴 `latest.log`，20:50 这次进档）
身份：`latest.log:1027` `Early Warning 1.0.0 build=d79d78ddb019 dirty=false protocols main=356 eo=4 munition=6 ext=1 rcws=1 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1`  
`--groups 12 --frames 8`：135 events / 109 groups；最多的是 TAOV `shipObjectWorld is null`（25x），不是本模组缺类。  
`--match ClassNotFoundException`：2 组，是 EventBus 找 `kotlin.jvm.internal.Lambda` / `AbstractTexture`，不是 `com.yourname.radaraddon.*`。  
`--match NoClassDefFoundError`：0。`--match ExceptionInInitializerError`：0。`--match "invalid dist"`：0。  
`--match Mixin`：他模组 mixin 缺 `minVersion`，不是本模组 CNF。

### 第 5 步 7 项
**未运行。** 海猴客户端 PID 10724 自 20:50:03 仍在（身份行 20:50:46）；本卡不许杀进程、不许换 jar，不能做冷启动。`latest.log` 无 `/radardiag pack`。专用服未运行。

用户冷启动海猴旧存档后请各做一次（Grok 读日志）：1 `/radardiag pack` 2 火焰发射器 CBC 炮架组装 3 船坞存入再取出 4 放鱼雷网 5 打沉 TAOV AI 船捡残骸 6 看 DS 手办 7 挖 TAOV 可燃临界雷。

### 结论
无「有效崩溃·未复现」、无「有效崩溃·可复现·已交 A 档」。唯一新 crash-report 是 EW-02 手动 F3+C，不是类加载，也不属于运行中覆盖。经验文件未改（没有证实第 2 步②）。

文档提交：`a056ea982de2b0ca486647a8b327c3f78e8ebad2`（`docs-agent-workflow`）。

**复核 2026-10-15 21:50（仍不改代码/不换三包 jar）**：海猴 `crash-reports/` 部署后仍只有 `crash-2026-10-15_20.25.25-client.txt`（F3+C）。复跑 `python tools/ai/workspace.py log <海猴 latest.log> --groups 8 --frames 4 --match ClassNotFoundException`：2 组，仍是 EventBus 找 `kotlin.jvm.internal.Lambda` / `AbstractTexture`，无 `com.yourname.radaraddon.*`。无新 crash-report。不是运行中覆盖。第 5 步七项仍未运行（本会话在隔离 `r6-rcws-test` 测 R6，未冷启动海猴做那七项）。不写「已修」。

## 7 风险与未知
- 依赖 EW-01：mod 构造阶段（身份行打印之前）就崩的，崩溃报告里不会有 `Early Warning build` 段，只能靠 jar SHA、文件修改时间和部署时间对，多半落到"身份不明"。
- `latest.log` 每行只有时分秒没有日期，跨天要靠崩溃报告 `Time:` 和滚动日志文件名补；补不出来就写"时间不确定"，不猜。
- Windows 上游戏运行中覆盖 jar 有时会被文件锁拦下、有时成功，所以②③可能出现也可能没有；以证据为准。
- 第 5 步的触发入口是从调用方推出来的（第 2 段），旧崩溃当时具体在做什么操作，旧报告不在仓库里，核不到。
- 专用服路径至今未知（deploy-log "未同步 / 未知"）；客户端类进专用服这一类只有专用服能复现。
- 两个类被外部 Mixin 直接引用（第 2 段）。如果有效崩溃的调用帧正好在这些 Mixin 里，这是交给 Fable 的首要线索，但本卡不下结论。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

**审卡 2026-10-15 Fable 5.1：通过，可开工**（[记录](../reviews/2026-10-15-cards-ew09-ew07-ew14-r6-ew12-fable.md)）。七个类、四处外部 Mixin 引用、崩溃段与 `agent.jsonl`、`workspace.py log` 参数全部核实；整合线现头 `RadarAddonMod.java:293` 已注册 `Early Warning build` 崩溃段，第 2 步①③可用。分类表把"覆盖/身份不明/重复 jar"排在根因之前，正是 TK-001 无效试法要防的。

**审查 2026-10-15 Opus 5.5：通过（本轮无类加载崩溃）**
- 准入核对：三包只有一个活的 `early-warning-1.0.0.jar`，SHA 与 deploy-log 一致，`build.properties` commit=`d79d78ddb019` dirty=false。
- 部署后唯一崩溃是 EW-02 第 7 步手动 F3+C（报告末 `Early Warning build` 段与磁盘 jar 一致），不是运行中覆盖，也不是 `ClassNotFoundException`；没写"已修"，不交 A 档——符合卡的规则。
- 本卡转为常设流程：以后出现新崩溃按第 3 段步骤对身份行与部署时间。三包里的 `radar-standalone-1.5.5.jar.integrate.bak` 不会被 Forge 加载，交部署者清理即可。
