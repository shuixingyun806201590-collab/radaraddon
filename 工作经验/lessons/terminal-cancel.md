# 弹到了却不炸 / 炸了不伤（终端闸门审计 TC-1）

- 日期：2026-11-03；分支 `fix/terminal-cancel-audit`（基线 integrate-20261014@05f2ca79）；清单：[审计](../../docs/ai/reviews/2026-11-03-terminal-cancel-audit.md)
- 状态：离线测试过；**未编译、实机待验**（容器无游戏库）

## 现象
到达无事件、事件被取消、事件有但破坏/受伤 0。11-01：65/504 次本舰保护误取消（已修）；11-02：fleet 70 次 DETONATE 约 58 次无 `[weapon-destruction]` 行；`he_anchor_proximity` 离船 6–15 格 no-dose。

## 根因（代码证据）
1. MGS 锚点近炸按整段 prev→next 判距，却在弹**当前位置**起爆，最多差一 tick 航程（10–14 格）→ 6–15 格 no-dose。IR 引信与 `PlayerAirFuze.hullPass` 早已 `setPos` 到最近点，只有它漏了。已修：`ShipAimContact.proximityPoint` + setPos。
2. `detonateGuidedMissile` 反射调 bread 过程，过程内 isArmed / isOwnShipBlast / 哑弹 / 引信 / 已领取 提前 return 时反射仍返回 true，随后 discard → 静默无事件。行为保留（不加兜底爆炸绕过保险），加 `bread_procedure_declined:<原因>`。
3. `DestructionTrace` 对没碰船、没剂量的空爆返回 null；TAOV AI 船的伤害只走 `AiCombatMass`，从不记日志 → "DETONATE 无结果行" 不等于被拒。已加 `ai-combat-mass` 节流行。
4. 目标船在提交与任务首步之间被 TAOV 池回收：格子变空 → 原判 `no-dose`。现判 `ship-gone` 并列 `gone=[id]`。
5. `refusal()`（领地/no-grief 不破块）全局 1 分钟一行，同一分钟内其余全被吞；改为按原因 1 秒节流并带弹种。

## 不变量
- 本舰保护 / 武装时间 / canDetonate 逐字未动（测试比对基线方法体）。放宽属玩法改动，进审查单列。
- 所有拒绝出口用 `TerminalDiag.declined`（顶层类，按原因 1 s 节流），**只记录不改返回**。

## 无效试法 / 别再做
- 把"无 blast 行"当"被取消"：空爆本就不打印。先看 `[terminal] declined`、`ai-combat-mass`、`[fleet-burst]`。
- 给 bread 过程失败加 TaovHeBlast 兜底：会绕过过程自己的保险。

## 验证
`python tools/ai/test_terminal_cancel_audit.py`（契约 + DestructionTrace/closestOnSegment 实类仿真 + 13 变异）；`--rev 05f2ca79` 必 FAIL。

## AH-1 AI 飞机不扣血（11-03，`fix/ai-aircraft-hp`，离线过、实机待验）
- AI 飞机 = 主船（TAOV 管理器）+ 襟翼/舵面/旋翼附属船。TAOV 血条只读 `effectiveMass(getShipOrGroundID())`，扣账却记在被打中的船 id → 打附属船的伤害进了没人读的账。
- 改：`AiCombatMass.canonical` 在 OwnAirframe 组里找报过 `noteHpSpan` 的成员（即管理器所在船）记账；没报过就不猜。日志 `ai-combat-mass sub-ship A booked to ... B`。
- 验证：`python tools/ai/test_ai_aircraft_hp.py`。
- WP-1（探针 11-03）：防空弹空爆点在目标世界盒内时，`shipAt` 的世界盒兜底会给出船，`BlastWorldPoint` 再做一次船坞→世界换算，爆心被甩到 |p|≈2.68e7 → 白炸（30 发中 5 发）。现在只有落在该船船坞盒/坐标带内的点才换算。`test_blast_world_point.py`。
