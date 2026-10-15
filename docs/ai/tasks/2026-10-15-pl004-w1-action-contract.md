# PL004-W1 动作契约：精确制导投放 / 鱼雷投放 / 反辐射发射（预备件）

> 给执行者：这张卡只加"动作的定义、前提、资源、仲裁规则和测试"，**不接任何飞行脑、不发射任何武器**。第 3 段定死；第 4 段每条都要有"改坏即失败"的演示。
> 零返工一次通过 +10；报告与事实不符 −8。

- 状态：修后开工（2026-10-15 Opus 审卡，见第 8 段；改后交 Fable 复审）
- 来源：[PL-004](../plans/PL-004-ai-strike-20261015.md) W1
- 执行：Claude Sonnet 5.5 / 中（云，纯逻辑 + 测试）；允许替代：Grok 4.7
- 准入：能在检出根目录用 javac 跑 `tools/ai/test_ds_*.py` 这类编译真实类的测试
- 审查：Claude Opus 5.5 / 高（不是执行会话）
- 基线：`integrate-20261014@b1008b4`｜分支名：`pl004-w1-action-contract`
- 部署：不部署
- 相关技术卡：已查，无
- 不许碰：现有动作的行为与资源串（`BOMB_RELEASE` 等 19 项的名字、顺序、`resources()` 返回值）；挂架 kind 编号；任何飞行脑/射击门/弹药运行时代码；网络包；存档键

## 1 目标与玩家可见结果
玩家看不到变化。做完后，工坊 V2 的动作清单里多了三种动作，每种有明确的前提、占用的资源和被仲裁器拒绝的规则，并有测试证明"自卫优先、同一武器不能同拍两发、前提不满足不放行"。W6–W8 的任务逻辑只能通过这三种动作开火。

## 2 已证事实（`b1008b4`）
- 动作枚举 `deadlystrike/v2/DsActionKind.java` 共 19 项：`BOMB_RELEASE, NOSE_GUN_BURST, TAIL_GUN_BURST, AAM_CLOSE, AAM_FAR, AGM_FIRE, COUNTERMEASURE, HELI_GUN_BURST, FLIGHT_MANEUVER, GRAPH_*×10`；`parse()` 按名字解析，未知返回 null。
- 提案 `DsActionProposal`（29 行）：`proposalId, instanceId, kind, targetId, resources, priority, orderIndex, atomic, speedMps`。
- 仲裁 `DsActionArbiter.grant`（`:14-44`）：按 `priority` 降序、`orderIndex`、`instanceId`、`proposalId` 排序；同一 `instanceId` 只放行第一条；资源串冲突即拒；返回 `DsActionFrame(granted, denied)`。
- 资源串来源 `deadlystrike/v2/blocks/DsBlockEmit.resources(kind)`（`:39-51`）：机炮 `WEAPON:NOSE_GUN`、尾炮 `WEAPON:TAIL_GUN`、直升机枪 `WEAPON:HELI_GUN`、近/远距弹 `WEAPON:AAM_CLOSE/AAM_FAR`、AGM `WEAPON:AGM`、对抗 `COUNTERMEASURE:CHAFF`，**其余（含 `BOMB_RELEASE`）全部落到 `LOCOMOTION`**——投弹和机动互斥，这是现状，不改。
- 武器事实：`DsWeaponBinding(weaponGroup, providerId, source)`、`DsWeaponStock(weaponGroup, source, present, aligned, ammo, cooldown)`；工坊规则"安装模块不创造武器"。
- 挂架种类（`LaserPodRackScan.java`）：JDAM `kind 3/4`（`:289`）、滑翔 `30`（`:294`，默认 GPS、开激光走双模）、航弹集合 `isBombKind`（`:299-303`）、巡航 `5/28`、AGM `7/8/9/18/19`（`:311`）、**反辐射 `kind 15`（`:338`）**、光学人在回路 `33`。**没有鱼雷 kind**；鱼雷由鱼雷管方块（带弹仓）和手持物品提供（`torpedo/TorpedoOps.java:84-92,123-152`）。
- 炸弹角色表 `guidance/BombRoleCatalog.role(kind)`：无舵 `23–27,36–38,44,45`，制导 `3,4,6,22,30`。
- 现有射击门：`DsFireGate.tryAgm(level,pos,targetShip)`、`tryLittleBomb(level,pos,targetShip)`（`ai/FighterAirPilot.java:2908,3114`）。本卡不新增射击门，只定义动作。
- 测试样板：`tools/ai/test_tactical.py`（编译真实 `ai/Tactical*` 与 `combat/*`，`JAVA_HOME` 优先，否则 Windows 路径）；`tools/ai/test_ds_v2_model.py`、`test_ds_blocks.py` 编译真实 v2 类。

## 3 设计（定死）
**A. 枚举追加三项（只追加在 `GRAPH_SEPARATE` 之后，不改既有顺序）**：
- `PGM_RELEASE`：精确制导投放。
- `TORPEDO_RELEASE`：鱼雷投放。
- `ARM_FIRE`：反辐射发射。

**B. 资源串（`DsBlockEmit.resources` 追加三条 case，其余不动）**：
- `PGM_RELEASE → ["WEAPON:PGM", "LOCOMOTION"]`：投放期间不许机动（CCRP 直线段），与 `BOMB_RELEASE` 同一类约束。
- `TORPEDO_RELEASE → ["WEAPON:TORPEDO", "LOCOMOTION"]`。
- `ARM_FIRE → ["WEAPON:ARM"]`：发射不占机动。

**C. 前提（新顶层类 `deadlystrike/v2/DsActionPrereq`，纯函数，只读输入 record，不读世界）**。输入 `DsActionPrereqInput`（顶层 record）：`kind`、`DsWeaponStock stock`（可 null）、`guidanceHint`（枚举 `GPS/LASER/TV/NONE`）、`hasFixPoint`、`hasLaserSource`、`hasOpticalLock`、`emitterCueInCone`（告警里有在辐射的源且在锥内）、`envelopeOk`（飞行包线由调用方算好传入，本卡不算包线）、`selfDefenseActive`。输出 `DsActionVerdict`（顶层枚举）：`OK / NO_WEAPON / NO_AMMO / COOLDOWN / NEED_FIX_POINT / NEED_LASER / NEED_LOCK / NEED_EMITTER / OUT_OF_ENVELOPE / SELF_DEFENSE`。规则按顺序命中即返回：
1. `stock==null || !present` → `NO_WEAPON`；`ammo<=0` → `NO_AMMO`；`cooldown>0` → `COOLDOWN`。
2. `selfDefenseActive` 且 kind ∈ {PGM_RELEASE, TORPEDO_RELEASE} → `SELF_DEFENSE`（自卫期间不投放；`ARM_FIRE` 不受此限）。
3. `PGM_RELEASE`：`GPS` 需 `hasFixPoint`；`LASER` 需 `hasLaserSource`；`TV` 需 `hasOpticalLock`；`NONE` → `NEED_FIX_POINT`。
4. `TORPEDO_RELEASE`：`!envelopeOk` → `OUT_OF_ENVELOPE`。
5. `ARM_FIRE`：`!emitterCueInCone` → `NEED_EMITTER`。
6. 其余 → `OK`。
**前提只在"提交提案之前"由调用方检查；仲裁器不读前提**（仲裁只管资源）。

**D. 仲裁规则补一条（`DsActionArbiter`，只加不改）**：`COUNTERMEASURE` 与 `FLIGHT_MANEUVER`（自卫类）在排序时若 `priority` 相同，排在 `PGM_RELEASE/TORPEDO_RELEASE/ARM_FIRE` 之前；实现方式是追加一个"同优先级的种类次序"比较器，放在 `orderIndex` 之前。既有 19 项之间的相对次序不变（它们的种类次序值相同）。

**E. 武器组名约定（文档 + 常量）**：`PGM`、`TORPEDO`、`ARM` 三个 `weaponGroup` 字符串常量放进 `DsWeaponBinding`（`public static final`），供 W2/W4/W6 绑定提供器时统一引用。`PGM` 的提供器是挂架上 `BombRoleCatalog.role==GUIDED` 的槽；`ARM` 是 `kind 15` 的槽；`TORPEDO` 是机体上的鱼雷管方块（W2 定）。本卡只定义名字，不做绑定扫描。

**明确不做**：不接飞行脑、不加射击门、不算包线、不扫挂架、不改积木语言（`.blk` 文件和编译器不动；新动作暂时只能由 Java 侧提案，积木侧的接入归 W6）。

## 4 验收（不许删改）
`tools/ai/test_pl004_action_contract.py`（新，照 `test_ds_v2_model.py` 的方式编译真实 `DsActionKind`、`DsActionProposal`、`DsActionArbiter`、`DsActionFrame`、`DsBlockEmit`、`DsActionPrereq`、`DsActionPrereqInput`、`DsActionVerdict`、`DsWeaponStock`、`DsWeaponBinding`）：
1. `DsActionKind.values()` 前 19 项名字与顺序和 `b1008b4` 完全一致（逐项断言），后 3 项为 `PGM_RELEASE, TORPEDO_RELEASE, ARM_FIRE`；`parse("PGM_RELEASE")` 非 null。
2. `resources()`：既有 19 项返回值逐项与基线相同；三项新值如 B 段。
3. 仲裁：同拍 `PGM_RELEASE` 与 `FLIGHT_MANEUVER` 同优先级 → 机动放行、投放被拒（资源 `LOCOMOTION`）；`ARM_FIRE` 与 `FLIGHT_MANEUVER` 同拍 → 两者都放行；两条 `ARM_FIRE` 不同 instance 同拍 → 只放行一条（`WEAPON:ARM`）；`COUNTERMEASURE` 与 `TORPEDO_RELEASE` 同优先级 → 对抗先、投放拒。
4. 前提：C 段 1–6 每条规则至少一个用例，断言具体 `Verdict`；`ARM_FIRE` 在 `selfDefenseActive=true` 时仍 `OK`。
5. **演示**：去掉 D 段比较器 → 用例 3 第 4 条失败；把 `PGM_RELEASE` 资源改成只有 `WEAPON:PGM` → 用例 3 第 1 条失败；把 C 段第 2 条删掉 → 用例 4 对应项失败。贴三段失败输出。
6. 既有 `tools/ai/test_ds_v2_model.py`、`test_ds_blocks.py`、`test_tactical.py` 通过数不低于基线（执行前先在基线跑一遍记数）。
7. `python tools/ai/workspace.py check` 无新增失败。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 验收 1–7 输出；验收 5 三段失败输出
- [ ] `git diff --stat`：只含 `deadlystrike/v2/DsActionKind.java`、`v2/blocks/DsBlockEmit.java`、`v2/DsActionArbiter.java`、`v2/DsWeaponBinding.java`、三个新顶层类、一个新测试；没有别的文件
- [ ] 新类全部顶层，无内部 record/enum（项目防回归约束）
- [ ] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014 HEAD`

## 6 结果（执行者填）

## 7 风险与未知
- 积木语言（`.blk`）的动作名表若是按枚举名硬匹配，追加枚举不会破坏旧图；若是按 ordinal，W6 接入时要查。本卡只追加在尾部，ordinal 不变。
- `BOMB_RELEASE` 现状落在 `LOCOMOTION`，意味着投弹和任何机动互斥；PGM 沿用同规则，若 W7 实测发现投放段需要微调航向，再在 W7 讨论拆资源，本卡不动。

## 8 审查结论（审查者填）
**审卡 2026-10-15 Opus 5.5：修后开工**（[审卡记录](../reviews/2026-10-15-pl004-w1-w5-card-review.md)）。阻断：追加枚举会让 `DsBrainRuntime.java:336` 的穷举 switch 编译失败（允许清单要加它，并补三条 case）。高：验收 3 写死 instanceId（同实例会被"同 instance 只放第一条"先拒）；`ammo<0` 是不限弹，C-1 改 `ammo==0`。中：新顶层类是 4 个；测试样板写死 Windows javac；PGM 提供器是否排除核弹 22。
