# TC-2 本舰保护重做 + TC-1 玩法项 G2/G4/G5/G6

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：用户 11-03 定玩法（经整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 转达）；接 [TC-1](../reviews/2026-11-03-terminal-cancel-audit.md)
- 执行：Claude（审计+修复会话）；准入：推送 GitHub（容器无游戏库，编译由 Grok 4.6 补）
- 审查：整合会话（Claude）
- 基线：`integrate-20261014@df305fa5` ｜分支：`fix/own-ship-guard`
- 部署：本卡不部署
- 相关技术卡：[TK-012](../../../工作经验/tech/TK-012-own-ship-guard.md)（本卡新建）；TK-001 已查（爆心坐标，无冲突）
- 不许碰：Registry ID、旧 NBT 键、SavedData、网络协议；NB-1 炸弹固定出膛窗口

## 1 目标与玩家可见结果
出膛弹不撞本舰；本舰旁边（含本舰 AABB 内）的敌船、贴近本舰的目标、60 tick 后回头的弹，正常起爆。日志里每次取消/忽略写明规则。

## 2 已证事实
- 旧规则：MGS `canDetonate = armed && !ownHull`，ownHull 含 `stillInsideLaunchShip`（发射舰 AABB+8，全程）；`isOwnShipBlast` = 发射舰/出生船体素占位（任意时刻）+ 5 s 内 2 格窗口；挂架 noclip 固定 8 tick 起 + 净空；`AamDropSafe.PROX_SAFE_TICKS=40` 先于 8 tick 武装。
- 爆炸兜底 `LaunchClearance.blastSegments` 只扫物理领先 1–4 tick，没扫落后。
- TC-1 G4/G5/G6：SAM 未武装留幽灵弹；`interceptImpact` 无记录吞撞击；`aam_airburst` 不经 canDetonate。

## 3 设计（已实现）
- 新纯类 `OwnShipGuard`（无 MC 类型）：`ownHull` / `fuzeTarget` / `cancelBlast` / `blastWindow` / `holdNoclip` / `receding`；常量 BLAST_TICKS=60、BLAST_RADIUS=2、RECEDE_EPS=0.05、MAX_HOLD=100。
- 规则 1 碰撞透明：`isOwnShipHit` 加附属船组（`OwnAirframe.members`，40 tick 缓存）；`HullContactFuze.sweep` 跳过本组；CBC：`NavalCbcBridge.onProjectileShot` → `OwnShipCbcBridge.stampLaunch`（炮座所在船）；`MixinAbstractBigCannonProjectile` HEAD 反射 `OwnShipCbcBridge.transparent` → PENETRATE,false（同 TR-4 履带格做法，不拆块）。
- 规则 2：`BreadMissileVsSafety.fuzeTargetOk`；MGS `fuzeTargetsOk(target_ship, ai_target_ship)`；IR `fuzeShip` 入口检查。
- 规则 3：`isOwnShipBlast` 只剩 `ownShipBlastWindow`：发射船/出生船/本组任一体素 ≤2 格（`LaunchClearance.blastSegments` 领先 4 + **落后 3**），弹龄 <60，非迟到上下文，非僚机。MGS `canDetonate = armed && !(isOwnShipBlast || !fuzeTargetsOk)`，删 AABB+8。
- 规则 4：`wantsLaunchNoclip` 对挂架导弹（有发射船、非炸弹、非僚机）不再套固定 8 tick；`holdForHullClearance` 每 tick 探测净空 + 座位距离（挂架方块在发射船船坞 → 船体坐标）；`LaunchClearance.holdNoclip(tick, ship, clear, prev, seat)`；挂架不在发射船上时退回旧净空规则。新临时键 `radaraddon_seat_d`、`radaraddon_hold_v`。
- 规则 5：`noteIgnoredHit`（ignore_hit:own_hull / launch_guard）、`aam_airburst_gated:*`、`sam_refused_discard`、`runtime_no_record_fallthrough`、`cbc_own_hull_pass:*`、`own_ship_blast:launch_voxel_2m_60t`。
- G2：`suppressProximity` 用 `armingTicks(e)`（命名 AAM 8，其它按 MunitionArmingRule）。G3 不动。G4：SAM 拒爆即 discard。G5：无记录清 LOGICAL 标签、返回 false，MGS 落回普通起爆。G6：空爆经 `canDetonateNow`，被拦则继续制导。
- 明确不做：autocannon 自有弹（无本舰碰撞报告）；炸弹出膛窗口。

## 4 验收（不许删改）
- `test_own_ship_guard.py` S/A：56 场景（8 种船运动 × 物理帧 −3..+3）本舰/子船接触 → 0 事件。
- B：首 60 tick 内距真实船体 ≤1.5 格的爆点全部取消；本舰 AABB 内 5 格外敌船、贴近目标（真实船体在不同步区间内 >2.5 格）、60 tick 后回头、迟到上下文 → 全不取消；旧 AABB+8 会取消其中大部分（对照）。
- C：分离释放后 30 tick 内弹不碰本舰物理船体；旧固定 8 tick 有接触（对照）。
- 变异：每条规则至少一个变异被捕获。
- 旧树（integrate 头）FAIL。
- TC-1 回归全过：terminal_cancel_audit、launch_ctx_once、named_aam_damage、cannon_missile_contact、rack_launch_seat、fleet_sea_level、hull_contact_fuze、weapon_destruction。
- 游戏内检查：舰载挂架高速/转弯出膛不自爆；航母旁 5 格敌机被近炸；`[terminal] declined reason=own_ship_blast` / `ignore_hit:own_hull` 频率。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [ ] 编译通过：**未跑**（容器无游戏库；javac 语法检查无错）
- [x] 相关测试全跑（第 6 段）
- [x] 回归测试在旧代码上失败（`--rev origin/integrate-20261014` FAIL）
- [x] 无新吞异常（mixin 反射加载沿用同文件 radar$trackHit 写法：失败=旧行为）
- [x] 协议 / 存档键 / 注册 ID：未改（新增 2 个临时实体 NBT 键，读不到即重算）
- [x] 不违反 TK-012 不变量

## 6 结果
- 仿真：A 子船接触 102 次 → 0 事件；B 漏判 0、正当爆炸 763 次取消 0、旧规则会取消 749；C 56 次释放 0 接触、旧固定窗口 52 接触 tick；11 变异全捕获。
- 测试改动（随用户定的新规则更新，非放宽）：`test_rack_launch_seat` 2b 断言改为新 canDetonate；`RlvSim` 爆炸窗口 5 s→3 s、扫掠含落后；`test_terminal_cancel_audit` 中 isOwnShipBlast/ownShipBlastWindow/canDetonate 的"与基线逐字一致"改为比对 TC-1 提交 cca2c5cd（历史证明），两条相关变异移到本测试。
- 编译未跑；游戏待验。

## 7 风险与未知
- 转弯船旁 3 格的目标在前 60 tick 可能被兜底取消（2 格 + 扫掠代价）。
- CBC 盖章依赖炮座实体在船坞坐标（VS-Create 正常如此）；不在则无盖章、行为同旧。PENETRATE 返回在 CBC 侧的减速细节待实机。
- OwnAirframe 40 tick 刷新：刚组装的子船最多 2 s 内不算本组。

## 8 审查结论
（审查者填）
