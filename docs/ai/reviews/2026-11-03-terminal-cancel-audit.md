# 终端闸门审计 TC-1（2026-11-03）

- 执行：Claude（审计+修复会话）；审查：按卡头/整合会话指定
- 分支：`fix/terminal-cancel-audit`，基线 `integrate-20261014@05f2ca79`
- 状态：离线测试通过；**编译未跑（容器无游戏库，由 Grok 4.6 补）**；实机待验；未部署
- 未改 Registry ID / NBT 键 / SavedData / 网络协议

## 1 总流程与全部出口

```
弹体实体 (bread AbstractArrow / fleet / Spike / 模块化 runtime / 自有 CBC)
 │ ①碰撞层  shouldIgnoreImpact·skipLaunchHit → 跳过命中            [E1-E3]
 │          dudOnForeignHull / stopDud / 落地未武装 discard           [E4-E7]
 │ ②引信层  MGS guideMissile: canDetonate=armed&&!ownHull            [M1-M3]
 │          HullContactFuze(需 isArmed) / IR fuze / PlayerAirFuze      [M4]
 │          MunitionRuntime: interceptImpact / 寿命 / 等待超时          [R1-R5]
 │          CBC: 引信物品 onImpact / 自有接触引信 / 软哑弹               [C1-C6]
 ▼
 detonateGuidedMissile ─ SAM→fleet NavalWarhead / Spike / runtime / 核 / bread 过程(反射) [M5-M10]
 ▼
 bread *explodeProcedure 早退：isArmed / isOwnShipBlast / dud·freefall / 引信 / 已领取    [P1-P7]
 ▼
 WeaponDestruction.beginTerminal：foreign / 无世界点 / 已终端 / 非服务端 / 无世界中心
                                 / allowStart(ExplosionEvent.Start，任一监听者取消=全取消，每弹缓存一次) [W1-W6]
 │   └─ 监听者：MGS.onExplosionStart → isOwnShipBlast (launch_voxel / spawn_ship_voxel / launch_window) [W7]
 ▼
 ┌ 方块：submitChecked → Service.submit (重复 / 非 live / Start 取消 / CBC 限制 / no-grief→不 captureShips)
 │       → 任务：船消失 / 等待超时 / mayBreakAt / 不可破 / 剂量<1 → DestructionTrace(空爆不打印)  [D1-D10]
 ├ 实体：withEntityDamage (power≤0 / foreign / 核弹 / 无中心 / Start 取消 / living 只一次) → WeaponEntityBlast [L1-L6]
 └ AI 船：AiCombatMass.onBurst/onPercent (无近处 TAOV AI 船 / 同 tick 去重) → 扣血（原不记日志）       [A1-A3]
```

## 2 闸门清单

判定：**正确**=设计如此；**错误**=逻辑错，已修；**静默**=逻辑对但原来无日志，已补节流日志；**待实机**=需日志/实机确认或属玩法，未改。
"原静默"列指修复前是否无任何日志。

| ID | 位置（本分支行号） | 条件 | 谁会触发 | 原静默 | 判定 |
|---|---|---|---|---|---|
| E1 | BreadMissileVsSafety.java:1023 `shouldIgnoreImpact` | 本舰/挂架/火箭巢引信/noPhysics 在发射舰/诱饵/自由落体/哑弹/炸弹引信/未武装近出生点 | 出膛、诱饵 | 是（fleet 仅 age>40 记） | 正确 |
| E2 | BreadMissileVsSafety.java:1139 `dudOnForeignHull` | 哑弹撞他船块 → discard | 挂架引信未到、被诱饵 | 是 | 静默→已补 `dud_on_foreign_hull` |
| E3 | FleetCruisemissileEntity.java:56 `stopDud` | 拒爆后停弹 | fleet 未武装 | 否 | 正确 |
| E4 | Agm1-4tansheEntity tick inGround | 未武装落地 discard | 近距发射 AGM | 是 | 静默→已补 `in_ground_unarmed:<guard>` |
| E5 | Groundmissile*tansheEntity tick inGround | 过程拒绝后 discard | 同上 | 是 | 由 P1/P2 日志覆盖 |
| E6 | Closemissile*/Farmissile* onHit | dud/freefall → 只走箭矢 | 挂架冷发射 | 是 | 正确（P3 覆盖过程内） |
| E7 | MunitionRuntime.java:248 等 | blocksDetonation / coldContact 不起爆 | 逻辑弹冷发射 | 是 | 正确（等待，不是出口） |
| M1 | MissileGuidanceSystem.java:1255 `canDetonate=armed&&!ownHull` | ownHull 含 `stillInsideLaunchShip`（发射舰 AABB+8，全程） | 大船（航母）近旁目标 | 是 | **待实机/玩法 G1** |
| M2 | MissileGuidanceSystem.java:1316 锚点近炸 | 判距用整段，起爆用当前位置 | 所有 HE/AAM 锚点近炸，10-14 b/t | — | **错误→已修**（setPos 最近点） |
| M3 | MissileGuidanceSystem.java:732 `aam_airburst` | 不经 canDetonate | 近距 AAM 空爆 | — | 待实机 G6（W7 仍保本舰） |
| M4 | HullContactFuze.java:69 | 未武装不扫 | 近距 | — | 正确（非出口） |
| M5 | MissileGuidanceSystem.java:869 SAM→NavalWarhead | 未武装 return 不 discard，MGS 已停追 → 无制导幽灵弹 | 燃尽/NaN 路径的 SAM | 否（navalRefused） | 待实机 G4 |
| M6 | MissileGuidanceSystem.java:876 runtime dud/freefall | return | 冷发射逻辑弹 | 是 | 静默→已补 |
| M7 | MissileGuidanceSystem.java:885 非本模组 | discard | 外模弹误入表 | 是 | 静默→已补 |
| M8 | MissileGuidanceSystem.java:~895 NaN 坐标 | discard | 面包 NaN | 是 | 静默→已补 |
| M9 | MissileGuidanceSystem.java:~918 bread 过程早退 | 反射 ok=true、过程未 beginTerminal → discard | 燃尽/NaN/空爆/坐标系差异 | **是** | **错误(静默)→已修**：`bread_procedure_declined:<原因>`；行为保留 |
| M10 | MissileGuidanceSystem.java:522 燃尽 | 不论武装直接起爆 | 燃尽 | 是 | 正确（M9 覆盖） |
| P1 | Agm/Agm2/Missile/GroundMissile explode | `!isArmed` return | 未武装 | 是 | 静默→已补 `unarmed:<guard>` |
| P2 | GroundMissileexplodeProcedure | isOwnShipBlast / SAM 已领取 | 本舰 | 是 | 静默→已补 |
| P3 | Close/Far/Missile2 explode | dud/freefall / `MissileDetonateGate.claim` 失败 | 冷发射、重复点火 | 是 | 静默→已补 |
| P4 | Medium/Glide/Fire/GasBomb explode | `BombDropSafe.blockDetonation` | 投弹引信内 | 是 | 静默→已补 `drop_fuse` |
| P5 | MediumBomb `cluster_done` | 集束母弹二次 | 集束 | 是 | 正确（M9 覆盖） |
| P6 | BombexplodeProcedure.java:31-38 | runtime/foreign/引信/本舰 → `FleetBurstDiag.gate` | 炸弹、巡航、fleet | **非 fleet 弹是**（gate 遇 FleetRound=null 直接 return） | 静默→已修（gate 回落 `bomb_gate:`） |
| P7 | CloseMissile `BvrBioBurst` | 不走 beginTerminal 直接 TaovHeBlast | AI 生化 | 否 | 正确 |
| W1-W6 | WeaponDestruction.java:143-152 `beginTerminal` | foreign / no_world_point / already_terminal / not_server / no_world_center / start_cancelled | — | 否（`refused()`，11-02 已加） | 正确 |
| W7 | MissileGuidanceSystem.java:452 `onExplosionStart` | isOwnShipBlast → 取消整个事件 | 发射舰体素 / 出生船体素 / 5 s 窗口 | 部分（allowStart 一行无原因） | 正确（11-01 残留核查见 §4）→ 已补原因 `own_ship_blast:<rule>` |
| W8 | WeaponDestruction.java:165 `allowStart` | 每弹缓存一次结果 | 二次提交 | 否 | 正确；日志加节流+launchShip |
| L1-L6 | WeaponDestruction.java:37-46 `withEntityDamage` | power≤0 / foreign / 核弹 / 无中心 / Start 取消 / living 已用 | 子事件、二次调用 | **是** | 静默→已补 `living:*` |
| D1 | WeaponDestruction.java:69-98 `submitChecked` | foreign / 核弹 / 非有限 / 船变换缺失 / Start 取消 | — | **是** | 静默→已补 `submit:*` |
| D2 | WeaponDestruction.java:71 `MiluStrikeOps.mayBreak` | blocksAllowed=false → **不 captureShips** | no-grief / 打击区 | 部分（全局 1 行/分钟） | 正确；日志改按原因 1 s 节流并带弹种 |
| D3 | WeaponDestructionService.java:138 | 重复 id | 同弹二次主爆 | 是 | 静默→已补 |
| D4 | WeaponDestructionService.java:146/148 | 非 live / Start 取消 | — | 是 | 静默→已补 |
| D5 | WeaponDestructionService.java:151 | CBC damageRestriction | 服配置 | 部分 | 正确（同 D2 日志） |
| D6 | WeaponDestructionService.java:537 | mayBreakAt / 打击区 / 不可破 / 流体 / 剂量<1 | 领地、基岩、深水 | 否（trace all-filtered/below-break） | 正确 |
| D7 | WeaponDestructionService.java shipGone/shipWaitOver | 船已删 → 格子 stale/空 | TAOV 池回收、沉没 | 判 no-dose（误导） | 误标→已修 `ship-gone gone=[id]` |
| D8 | DestructionTrace.java:70 | 没碰船且无剂量 → null | 空爆 | 是 | 正确（A2 补 AI 船侧日志） |
| D9 | WeaponDestructionService.java:658 任务异常 | WARN+堆栈 | — | 否 | 正确 |
| D10 | 任务超时 expire（BLAST-6） | 不可达格跳过 | 卸载区块 | 否 | 正确 |
| A1 | AiCombatMass.java onBurst/onPercent | 附近无 TAOV AI 船 / 外模弹 | 打非 AI 船 | 是 | 正确（非出口，不记，避免刷屏） |
| A2 | AiCombatMass.java:342 `applyFraction` | 扣血成功 | 打 TAOV AI 船 | **是** | 静默→已补 `ai-combat-mass` 节流行 |
| A3 | DEBITED_THIS_TICK | 同弹同船同 tick 去重 | 多入口重复 | 是 | 正确 |
| R1 | MunitionRuntime.java:364 `interceptImpact` r==null | 吞掉撞击 | 标签残留无记录 | **是** | 静默→已补；是否改 discard 见 G5 |
| R2 | MunitionRuntime.java:365 committing | 放行回调 | 正常 | — | 正确 |
| R3 | MunitionRuntime.java:150 寿命/掉出世界 | terminate 无事件 | 远距耗尽 | 是 | 正确（自毁）→已补 |
| R4 | MunitionRuntime.java:304 `isolateWait` | 等待超时 → 哑/terminate | 区块不就绪 | 是 | 静默→已补 |
| R5 | MunitionRuntime onLeave 非卸载移除 | terminate | 被删 | 是 | 正确 |
| C1 | CannonMissileProjectile.java:390 | 接触未武装 | 近距 | 否 | 正确（11-02 已补内置接触） |
| C2 | NavalHe/Ap/Nuke ShellProjectile | 只认引信物品（HE 已强制不碎裂） | 未装引信 | — | 正确（CBC 设计） |
| C3 | Guided/RAP/Cluster Projectile tick | 卡住/接触自起爆 | — | — | 正确（已同 C1） |
| C4 | Gas/EMP Projectile detonate | 未武装软哑弹 | 近距 | 是 | 静默→已补 |
| C5 | MixinOwnCannonDestruction.java:28 contactDenied | 受保护块 → STOP（不碎、不吞引信） | 领地 | — | 正确 |
| C6 | big_cannon/NavalWarhead.java:46-49 | beginTerminal 拒 / 无世界点 | — | 部分 | 已补无世界点行 |
| S1 | SpikeWarhead.java:19 | 未武装 | 近距 | 是 | 静默→已补 |
| F1 | fleet/NavalWarhead.java:22-39 | unarmed / terminal / entity_damage | — | 否（11-02） | 正确 |
| F2 | fleet/NavalWarhead.java:56-61 | SAM 空中命中 TAOV AI → onPercent+sinkNow+discardAi 同 tick | 防空击落 | — | 正确（目标即刻毁；方块任务判 ship-gone） |

合计 **58 个闸门**（W1-W6、L1-L6 各按 6 计）：错误 **3**（M2 起爆点、M9 静默丢弃、D7 误标），静默 **27**，均已修/补日志；待实机/玩法 **5**（M1、M3、M5、R1、BombexplodeProcedure 顺序），其余为设计正确。

## 3 现实样本解释

- **11-01（65/504 本舰取消）**：已修（`rememberLaunchContext` 只在首次且非迟到时推断发射船）。残留核查：`rememberLaunchContextAt` 用挂架方块覆盖；`spawnShipId` 只在出生点非迟到时取；`ownShipBlastWindow` 要求非迟到且发射船已盖章；EMP/Gas 自记 `launch_ship` 在首 tick；未发现同类残留。W7 现在会打印命中的规则（launch_voxel / spawn_ship_voxel / launch_window）与 launchShip，下次可直接分辨。
- **11-02 fleet 70 次 DETONATE、约 58 次无结果行**：`[fleet-burst] DETONATE` 由 BombexplodeProcedure 在 beginTerminal 通过后打印，其后 `AiCombatMass.onBurst`（扣 TAOV 血，原不记日志）→ `highExplosive`。`DestructionTrace.line` 对"没捕获到船域、地形也无剂量"的空爆返回 null（D8），而 no-grief/打击区（D2）根本不 captureShips 且拒绝行全局一分钟一条——两条路径都会让一发命中 AI 船的弹只剩 DETONATE 一行。现在：A2 每次扣血打 `ai-combat-mass ship=.. fraction=..`；D2 拒绝行按原因 1 s 节流带弹种；任何 Service/submit 早退打 `[terminal]`。实机日志里若出现 `ai-combat-mass` 而无 blast 行 = 只走 AiCombatMass（设计如此）。
- **近距触发、同 tick 目标船被 TAOV 池回收 → no-dose**：任务在下一 tick 才首步采样（notBeforeTick+1），船已删 → `shipGone`，格子当空气，原判 no-dose。伤害其实已由 AiCombatMass 结算、目标已毁，结果正确；现判 `ship-gone gone=[id]`（D7）。
- **he_anchor_proximity 距船体 6–15 格（ships=[1329] bf=-:nostack）→ no-dose**：M2。`ShipAimContact.proximity` 用 prev→next（含目标一 tick 运动修正）与锚点体素最近距 ≤6 判定，而起爆点取 `missile.position()`；fleet 弹 10–14 b/t，最近点可在前方一整 tick → 起爆离锚点 6+|v|。离线仿真（真实 `closestOnSegment`）旧点最远约 19 格、新点 ≤6 格。`bf=-:nostack` 即空爆背面无叠层，与此一致。

## 4 玩法改变清单（未改，交审查决定）

> 11-03 用户已定：G1/G2/G4/G5/G6 由 [TC-2](../tasks/2026-11-03-own-ship-guard.md) 实现，G3 保持不动。

| # | 现状 | 建议 | 影响 |
|---|---|---|---|
| G1 | MGS `ownHull` 全程含 `stillInsideLaunchShip`（发射舰 AABB+8） | 只在前 60 tick 生效，之后只认 `isOwnShipBlast` 体素/窗口 | 放宽本舰保护：航母近旁防空/反舰近炸恢复 |
| G2 | 面包挂架 AAM `PROX_SAFE_TICKS=40`（2 s）先于 isArmed 的 8 tick | 降到 12 tick 或与 AIR_DEFENSE_TICKS 对齐 | 改武装时间：近距 AAM 近炸可用 |
| G3 | BombexplodeProcedure 先 `AiCombatMass.onBurst` 后 `highExplosive` | 先提交破坏（captureShips）再扣血 | 回收竞态下多数仍 ship-gone，收益小，需实机 |
| G4 | SAM 走 NavalWarhead 未武装时不 discard、MGS 已停追 | 燃尽/NaN 路径未武装即 discard | 去掉无制导幽灵弹 |
| G5 | `interceptImpact` 无记录时吞撞击 | 无记录则清标签、走普通爆炸或 discard | 先看 `runtime_no_record` 频率 |
| G6 | `aam_airburst` 不经 canDetonate | 加 armed 门 | 收紧近距 AAM（W7 仍保本舰） |

## 5 改动与验证

- 新：`destruction/TerminalDiag`（顶层类，按原因 1 s 节流，只记录不改返回）；`ShipAimContact.proximityPoint`；`BreadMissileVsSafety.ownShipBlastReason / unarmedReason`（诊断，原判定方法逐字未改）；`DestructionTrace` 新重载 `goneShips`（旧重载文本不变）。
- `python tools/ai/test_terminal_cancel_audit.py`：契约 20 + 基线比对 9（isArmed / isOwnShipBlast / ownShipBlastWindow / shouldIgnoreImpact / rememberLaunchContext / armingTicks / onExplosionStart / MunitionArmingRule / canDetonate）+ DestructionTrace 实类 4 + 近炸仿真 2 + 格式 1，PASS；13 变异全捕获；`--rev 05f2ca79` FAIL（23）。
- 回归 PASS：test_launch_ctx_once、test_named_aam_damage、test_cannon_missile_contact、test_rack_launch_seat、test_weapon_destruction、test_fleet_sea_level、test_hull_contact_fuze（断言位置随方法移到 proximityPoint，内容未放宽）、test_munition_farflight_runtime（补 TerminalDiag 桩）、test_munition_runtime、test_ai_missile_fuze、test_bal1_player_missile、test_ir_aam_hit。
- 基线即失败、与本次无关（失败数基线=现在）：test_weapon_destruction_commit / _parent_veto（桩缺 DiagThrottle 等，基线已编译失败）、test_munition_final_runtime、test_acm_a1a2、test_campaign_shell、test_far_lock_fixes、test_legacy_blast_shield、test_fleet_catalog、test_fleet_guidance、test_naval_gun_reset 等。
- 编译未跑（javac 仅语法检查无错）；游戏待验。实机看：`[terminal] declined`、`ai-combat-mass`、`-> ship-gone`、近炸 blast 行距离。
