# PL004-W1 动作契约：精确制导投放 / 鱼雷投放 / 反辐射发射（预备件）

> 给执行者：这张卡只加"动作的定义、前提、资源、仲裁规则和测试"，**不接任何飞行脑、不发射任何武器**。第 3 段定死；第 4 段每条都要有"改坏即失败"的演示。
> 零返工一次通过 +10；报告与事实不符 −8。

- 状态：**已合整合线** `integrate-20261014@70621cc`（2026-10-16 Opus 代码审查通过 `a565144`）；纯定义，W6 接线前运行时无变化；W4 现在可开工
- 来源：[PL-004](../plans/PL-004-ai-strike-20261015.md) W1
- 执行：Grok 4.7 / xhigh（纯逻辑 + 测试）（用户 2026-10-16：无 Sonnet/Haiku，改由 Grok）；允许替代：无
- 准入：能用 JDK 17 的 `javac`（Linux 无 `.exe` 后缀）跑 `tools/ai/test_ds_blocks.py` 这类编译真实类的测试
- 审查：卡由 Fable 写、Opus 改；审卡复审 Claude Fable 5.1；代码审查 Claude Opus 5.5 / 高（不是执行会话）
- 基线：`integrate-20261014` 开工时的头（写进第 6 段；本卡事实按 `2702135` 核过，相关文件与 `b1008b4` 相同）｜分支名：`pl004-w1-action-contract`
- 部署：不部署
- 相关技术卡：已查，无
- 不许碰：现有 19 项动作的名字、顺序和它们在 `DsBrainRuntime` / `DsBlockEmit` 里的资源串；挂架 kind 编号；任何飞行脑 / 射击门 / 弹药运行时代码；网络包；存档键

## 1 目标与玩家可见结果
玩家看不到变化。做完后，工坊 V2 的动作清单里多三种动作，每种有明确的前提、占用的资源和仲裁次序，并有测试证明"自卫类同优先级先行、同一武器不能同拍两发、前提不满足不放行"。W6–W8 的任务逻辑只能通过这三种动作开火。

## 2 已证事实（`2702135`；这些文件 `b1008b4` 起未变）
- 动作枚举 `deadlystrike/v2/DsActionKind.java:5-23` 共 19 项：`BOMB_RELEASE, NOSE_GUN_BURST, TAIL_GUN_BURST, AAM_CLOSE, AAM_FAR, AGM_FIRE, COUNTERMEASURE, HELI_GUN_BURST, FLIGHT_MANEUVER, GRAPH_*×10`；`parse()`（`:25-34`）trim 后按名字解析，null / 空白 / 未知返回 null。全仓没有按 `ordinal()` 存这个枚举的地方，也没有 `values().length` 的用法；`.blk` 文件存的是积木 id，由 `DsBlockCatalog.java:101-124` 映射到常量；`DsModuleCompiler.java:45` 按名字 `parse` 做白名单。
- 提案 `DsActionProposal`（final class，`:7-15`）：`proposalId, instanceId, kind, targetId, resources, priority, orderIndex, atomic, speedMps`。`instanceId` 是大脑方案里的**模块实例**（`DsModuleInstance.java:9`），不是飞机也不是积木块；运行时每个实例每拍最多出一条提案（`DsBrainRuntime.java:152-157`）。
- 仲裁 `DsActionArbiter.grant`（`:14-44`）：按 `-priority`、`orderIndex`、`instanceId`、`proposalId` 排序；遍历时**先**判"同一 instanceId 只放第一条"（`:23-27`，在资源检查之前），再判资源串冲突；返回 `DsActionFrame(granted, denied)`。
- **运行时资源串在 `DsBrainRuntime.java:336-346`**：一个**没有 `default` 的穷举 switch 表达式**（`FLIGHT_MANEUVER, BOMB_RELEASE, GRAPH_* → LOCOMOTION`；`NOSE_GUN_BURST` 视 `bombCommit` 为 `LOCOMOTION+WEAPON:NOSE_GUN` 或只 `WEAPON:NOSE_GUN`；其余各对应 `WEAPON:*` / `COUNTERMEASURE:CHAFF`）。枚举追加新项而 switch 不补，**编译失败**。
- `deadlystrike/v2/blocks/DsBlockEmit.resources(kind)`（`:39-50`，`default → LOCOMOTION` 在 `:48`）是另一份资源表，只给还没接进运行时的积木虚拟机（`DsBlockVm.java:95,132`）用，两份不完全一致（如机炮）。
- 武器：`DsWeaponBinding(weaponGroup, providerId, source)`、`DsWeaponStock(weaponGroup, source, present, aligned, ammo, cooldown)`，都是顶层 final class；**`ammo<0` 表示不限弹**（`DsWeaponStock.canFire:22` 写 `ammo<0 || ammo>0`，`DsBrainRuntime.java:187`、`DsLegacyGraph.java:128` 同约定）。
- 挂架种类（`LaserPodRackScan.java`）：JDAM `kind 3/4`（`:289`）、滑翔 `30`（`:294`）、航弹集合 `isBombKind`（`:299-303`）、巡航 `5/28`（`:306`）、AGM `7/8/9/18/19`（`:311`）、**反辐射 `kind 15`（`:338`）**、光学人在回路 `33`。没有鱼雷 kind；鱼雷由鱼雷管方块提供（`torpedo/TorpedoOps.java:84-90`，只有制导管带弹仓，无制导管发射后方块被删 `:150`）。
- 炸弹角色表 `guidance/BombRoleCatalog.role(kind)`（`:16-18`）：制导 `3,4,6,22,30`，其中 `6` 是钻地弹、`22` 是核弹（`LaserPodRackScan.java:192,208`）。
- 现有射击门定义：`deadlystrike/DsFireGate.java:166`（`tryLittleBomb`）、`:189`（`tryAgm`）、`:193`（`tryAgmMounted`）。本卡不新增射击门。
- 测试样板：`tools/ai/test_ds_blocks.py` 的 `tool()` 在 Linux 能直接跑（基线 PASS 162）；`test_ds_v2_model.py`（`:8,145`）和 `test_tactical.py`（`:9,161`）写死 Windows 的 `javac.exe`，Linux 上原样跑不起来（换成无后缀 javac 的副本：44 / 43）。

## 3 设计（定死）
**A. 枚举追加三项（只追加在 `GRAPH_SEPARATE` 之后，不改既有顺序）**：`PGM_RELEASE`（精确制导投放）、`TORPEDO_RELEASE`（鱼雷投放）、`ARM_FIRE`（反辐射发射）。

**B. 资源串（两处都加，值一致）**：
- `DsBrainRuntime.java:336-346` 的 switch 补三条 case；`DsBlockEmit.resources` 补三条 case。其余 case 一字不动。
- `PGM_RELEASE → ["WEAPON:PGM", "LOCOMOTION"]`：投放期间不许机动（直线段），与 `BOMB_RELEASE` 同一类约束。
- `TORPEDO_RELEASE → ["WEAPON:TORPEDO", "LOCOMOTION"]`。
- `ARM_FIRE → ["WEAPON:ARM"]`：发射不占机动。
- 运行时现在没有任何模块会提出这三种动作（W6 才接），所以这三条 case 现阶段只为编译和测试服务。

**C. 前提（新顶层类 `deadlystrike/v2/DsActionPrereq`，纯函数，只读输入，不读世界）**。输入 `DsActionPrereqInput`（顶层 record）：`kind`、`DsWeaponStock stock`（可 null）、`DsGuidanceHint guidanceHint`（新顶层枚举 `GPS / LASER / TV / NONE`）、`hasFixPoint`、`hasLaserSource`、`hasOpticalLock`、`emitterCueInCone`（告警里有在辐射、且在锥内的源——由 W4 的 `AiRwrSense` 提供）、`envelopeOk`（包线由调用方算好传入）、`selfDefenseActive`。输出 `DsActionVerdict`（顶层枚举）：`OK / NO_WEAPON / NO_AMMO / COOLDOWN / NEED_FIX_POINT / NEED_LASER / NEED_LOCK / NEED_EMITTER / OUT_OF_ENVELOPE / SELF_DEFENSE`。规则按顺序，命中即返回：
1. `stock==null || !present` → `NO_WEAPON`；`ammo==0` → `NO_AMMO`（**`ammo<0` 是不限弹，放行**）；`cooldown>0` → `COOLDOWN`。
2. `selfDefenseActive` 且 kind ∈ {`PGM_RELEASE`, `TORPEDO_RELEASE`} → `SELF_DEFENSE`（自卫期间不投放；`ARM_FIRE` 不受此限）。
3. `PGM_RELEASE`：`GPS` 需 `hasFixPoint`（否则 `NEED_FIX_POINT`）；`LASER` 需 `hasLaserSource`（否则 `NEED_LASER`）；`TV` 需 `hasOpticalLock`（否则 `NEED_LOCK`）；`NONE` → `NEED_FIX_POINT`。
4. `TORPEDO_RELEASE`：`!envelopeOk` → `OUT_OF_ENVELOPE`。
5. `ARM_FIRE`：`!emitterCueInCone` → `NEED_EMITTER`。
6. 其余 → `OK`。
前提只在"提交提案之前"由调用方检查；仲裁器不读前提（仲裁只管资源与次序）。`DsWeaponStock.aligned` **不进前提**（新三种动作的"对准"由 `envelopeOk` / `emitterCueInCone` / 制导前提表达；真正发射前仍以 `canFire` 为准，归 W6 的射击门）。（Fable 复审改字 10-16）

**D. 仲裁次序补一条（`DsActionArbiter`，只加不改）**：排序键在 `-priority` 之后、`orderIndex` 之前插一个"种类次序"：`FLIGHT_MANEUVER` 与 `COUNTERMEASURE` 记 0，`PGM_RELEASE / TORPEDO_RELEASE / ARM_FIRE` 记 1，其余 19 项都记 0（所以既有 19 项之间的相对次序不变）。作用场景：**不同实例**、同优先级、争同一资源时（例如机动和投放都要 `LOCOMOTION`），自卫类先拿到资源。同一实例内的多条提案仍由"同 instance 只放第一条"处理（运行时每实例每拍本来只出一条）。

**E. 武器组名约定（常量）**：`PGM`、`TORPEDO`、`ARM` 三个 `public static final String` 放进 `DsWeaponBinding`，供 W2/W4/W6 统一引用。提供器约定：`PGM` = 挂架上 `BombRoleCatalog.role==GUIDED` 的槽，**排除 `kind 22`（核弹）**，保留 `6`（钻地弹）；`ARM` = `kind 15` 的槽；`TORPEDO` = 机体上的鱼雷管方块（W2 定）。本卡只定义名字，不做绑定扫描。

**明确不做**：不接飞行脑、不加射击门、不算包线、不扫挂架、不改积木语言（`.blk` 和编译器不动；新动作暂时只能由 Java 侧提案，积木侧接入归 W6）。

## 4 验收（不许删改）
`tools/ai/test_pl004_action_contract.py`（新，用 `test_ds_blocks.py` 的 `tool()` 写法找 javac；编译真实 `DsActionKind`、`DsActionProposal`、`DsActionArbiter`、`DsActionFrame`、`DsBlockEmit`、`DsBrainRuntime` 及其依赖、`DsActionPrereq`、`DsActionPrereqInput`、`DsActionVerdict`、`DsGuidanceHint`、`DsWeaponStock`、`DsWeaponBinding`）：
1. `DsActionKind.values()` 前 19 项名字与顺序和基线完全一致（逐项断言），后 3 项为 `PGM_RELEASE, TORPEDO_RELEASE, ARM_FIRE`；`parse("PGM_RELEASE")` 非 null。
2. 资源串：`DsBlockEmit.resources` 既有 19 项返回值逐项与基线相同、三项新值如 B 段；`DsBrainRuntime` 的 switch 对三项新值返回同样的串（通过它的公开路径或抽出的包内静态方法测，不许另写替身）。
3. 仲裁（每条写死 instanceId）：
   - 3.1 **不同实例** `i1/i2`，同优先级，`PGM_RELEASE`（`orderIndex=0`）与 `FLIGHT_MANEUVER`（`orderIndex=1`）→ 机动放行、投放被拒（资源 `LOCOMOTION`，且是种类次序让机动先拿到）。
   - 3.2 不同实例，`ARM_FIRE` 与 `FLIGHT_MANEUVER` 同拍 → 两者都放行。
   - 3.3 不同实例，两条 `ARM_FIRE` → 只放行一条（`WEAPON:ARM`）。
   - 3.4 不同实例，`COUNTERMEASURE` 与 `TORPEDO_RELEASE` 同优先级 → 两者都放行（资源不相交）。
   - 3.5 **同一实例** 的 `FLIGHT_MANEUVER` 与 `PGM_RELEASE`（PGM `orderIndex` 更小）→ 只放行机动（种类次序决定同实例里谁排第一）。
4. 前提：C 段 1–6 每条规则至少一个用例，断言具体 `Verdict`；`ammo=-1` → `OK`；`ARM_FIRE` 在 `selfDefenseActive=true` 时仍 `OK`。
5. **演示**（贴失败输出）：去掉 D 段比较器 → 3.1 与 3.5 失败；把 `PGM_RELEASE` 资源改成只有 `WEAPON:PGM` → 3.1 失败；删掉 C 段第 2 条 → 4 的对应项失败；把 C-1 改回 `ammo<=0` → `ammo=-1` 用例失败。
6. 既有 `test_ds_blocks.py` 原样通过；`test_ds_v2_model.py`、`test_tactical.py` 用 `JAVA_HOME` + 无后缀 javac 的方式跑（可在测试副本里替换路径，不改原文件），通过数不低于基线（先在基线跑一遍记数）。
7. `python tools/ai/workspace.py check` 无新增失败。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 验收 1–7 输出；验收 5 四段失败输出
- [ ] `git diff --stat`：只含 `v2/DsActionKind.java`、`v2/DsBrainRuntime.java`（只加三条 case）、`v2/blocks/DsBlockEmit.java`、`v2/DsActionArbiter.java`、`v2/DsWeaponBinding.java`、四个新顶层类、一个新测试
- [ ] 新类全部顶层，无内部 record / enum（项目防回归约束）
- [ ] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014 HEAD`

## 6 结果（执行者填）

2026-10-16 Grok 4.7。基线开工时 `origin/integrate-20261014@b581de5`。分支 `pl004-w1-action-contract@a565144f` 已推。worktree `D:/5-w1`。不接飞行脑、不加射击门、不扫挂架。不部署。玩家无可见变化。

**编译通过。** `compileJava --offline` BUILD SUCCESSFUL 46s（穷举 switch 已补 PGM/TORPEDO/ARM）。

**验收 1–4。** `python tools/ai/test_pl004_action_contract.py` → `PASS 72 pl004 w1 contract`。前 19 项顺序不变；后 3 项 `PGM_RELEASE,TORPEDO_RELEASE,ARM_FIRE`；两处资源表一致；3.1/3.5 种类次序；`ammo=-1` → OK；ARM 自卫仍 OK。

**验收 5 演示（临时副本，生产已恢复）：**
- 去掉 kindOrder：`FAIL 3.1 granted=1 denied=1` + `FAIL 3.5 grantedKind=PGM_RELEASE` → `AssertionError: 3.1 self-defense first`
- PGM 资源只留 `WEAPON:PGM`：`FAIL 3.1 granted=2 denied=0` → `AssertionError: 3.1 self-defense first`
- 删 C-2：`AssertionError: C2 pgm self`
- `ammo<=0`：`AssertionError: C1 ammo-1`

**验收 6。** `test_ds_blocks.py` PASS 162；`test_ds_v2_model.py` PASS 44；`test_tactical.py` tactical checks 43。

**验收 7。** `python tools/ai/workspace.py check` → `check=PASS`。`git merge-tree --write-tree origin/integrate-20261014 HEAD` 树 `9f6add56…`，无冲突。

## 7 风险与未知
- `DsBrainRuntime` 在 switch 之前按 `BOMB_RELEASE || AGM_FIRE` 选地面目标，其余用空中目标；新三项现在不会被运行时提出，W6 接入时要把 `PGM_RELEASE / TORPEDO_RELEASE / ARM_FIRE` 加进"地面目标"判断，并让模块真的产出提案（`DsModuleCompiler` 的白名单现在只认名字，新动作模块能编译通过但运行时不会出提案）。
- `BOMB_RELEASE` 和 `PGM_RELEASE` 都占 `LOCOMOTION`，投放段不能微调航向；W7 实测若需要，再讨论拆资源，本卡不动。
- 两份资源表（运行时 switch 与 `DsBlockEmit`）并存是现状；W6 把积木虚拟机接进运行时时要合并成一份。

## 8 审查结论（审查者填）
**审卡 2026-10-15 Opus 5.5：修后开工**（[审卡记录](../reviews/2026-10-15-pl004-w1-w5-card-review.md)）。阻断：追加枚举会让 `DsBrainRuntime.java:336` 的穷举 switch 编译失败（允许清单要加它，并补三条 case）。高：验收 3 写死 instanceId（同实例会被"同 instance 只放第一条"先拒）；`ammo<0` 是不限弹，C-1 改 `ammo==0`。中：新顶层类是 4 个；测试样板写死 Windows javac；PGM 提供器是否排除核弹 22。

**改卡 2026-10-15（v2，Opus 5.5，用户指示）**：按审卡全部落实——第 2 段补运行时资源表与 instanceId 语义、`ammo<0` 约定、射击门定义行号、样板跑法；B 段两处资源表都加；C-1 改 `ammo==0`、加 `DsGuidanceHint`（新类共 4 个）；D 段写明种类次序在不同实例争资源时起作用，验收 3 每条写死实例并加 3.5；E 段排除核弹 22；测试改用 `tool()` 写法。请 Fable 复审第 2–4 段。

**复审 2026-10-16 Fable 5.1：通过，可开工（改字 1 处已直接改入 C 段）。** 第 2 段按 `2702135` 逐条核过：枚举 19 项与顺序、`parse` 行为、`DsBrainRuntime.java:336-346` 无 `default` 的穷举 switch（只 import `java.util`，测试能编译真实类）、`DsActionArbiter.grant :14-44` 先排序→先判同 instance→再判资源、`DsWeaponStock.canFire :22` 的 `ammo<0||ammo>0`、`DsBlockEmit.resources :39-50` `default→LOCOMOTION`，全部属实。设计自洽：D 段种类次序插在 `-priority` 与 `orderIndex` 之间，验收 3.1（不同实例）与 3.5（同实例、PGM `orderIndex` 更小）在有/无比较器时结论确实相反，演示有效；C-1 与 `canFire` 同约定。改字：C 段补"`aligned` 不进前提"的说明（原卡漏写，执行者否则会自行加 `NOT_ALIGNED`）。非阻塞给执行者：验收 2 测运行时 switch 时抽包内静态方法 `resourcesFor(kind, bombCommit)` 即可，`:336` 原地改成调用它，不算"替身"。

**代码审查 2026-10-16 Claude Opus 5.5 / 高：通过，已合 `integrate-20261014@70621cc`。** 三种动作只追加在 `GRAPH_SEPARATE` 之后；全仓库没有按 `DsActionKind` 序号存档或发包（`ordinal()` 只用于 `DsIfCond`/`DsIfCmp`/图节点种类），追加安全。`DsBrainRuntime` 抽出包内 `resourcesFor` 供测试编译真实 switch，旧 19 项一字未动；`DsBlockEmit.resources` 同值。仲裁比较器 `-priority → kindOrder → orderIndex → instanceId → proposalId`，与 D 段一致。前提 C-1…C-6 逐条对上（`ammo==0` 才 `NO_AMMO`，`aligned` 不进前提）。审查环境实跑 `test_pl004_action_contract.py` `PASS 72`，四个演示（去比较器 → 3.1/3.5 失败、PGM 去 LOCOMOTION → 3.1、删 C-2、`ammo<=0`）均按预期失败；`test_ds_blocks.py` 162。合并后整合线上两测照过。
