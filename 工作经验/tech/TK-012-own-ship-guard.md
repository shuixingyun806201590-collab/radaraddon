# TK-012 本舰保护（出膛撞本舰 vs 误取消真命中）

- 状态：已缓解（TC-2 重做），编译/实机待验｜首次：2026-10 RLV 系列｜最近复发：2026-11-01（65/504 误取消）、11-03 G1｜耗时：约 4 轮
- 关键词：本舰保护 出膛自爆 撞本舰 own_ship_blast isOwnShipBlast canDetonate ownHull AABB+8 stillInsideLaunchShip launch_ship 物理帧 TPS 不同步 noclip holdForHullClearance
- 牵涉模块：BreadMissileVsSafety、OwnShipGuard、LaunchClearance、MissileGuidanceSystem、HullContactFuze、IrSeekerFlight、OwnShipCbcBridge/MixinAbstractBigCannonProjectile、AamDropSafe
- 相关：[TC-2 任务卡](../../docs/ai/tasks/2026-11-03-own-ship-guard.md)、[TC-1 审计](../../docs/ai/reviews/2026-11-03-terminal-cancel-audit.md)、[经验](../lessons/own-ship-guard.md)、[launch_ctx](../lessons/terminal-cancel.md)

## 症状
- 舰载/机载挂架、垂发、舰炮出膛后船体在物理帧里追上弹体 → 一出来就撞本舰起爆。
- 反向：大船 AABB+8 全程有效，把船旁边的真目标也罩住 → 正当爆炸被取消（G1）；迟到上下文把目标船记成发射船（11-01）。

## 根因
VS 物理线程与游戏 tick 不同步（领先或落后 1–3 tick），服务端看到的船体位姿不是碰撞真正发生的位姿；旧方案用"大范围 + 长时间"兜底，副作用是误取消。

## 不变量（违反算阻断）
1. 自有弹对发射舰、出生船、发射舰附属船组（OwnAirframe）透明：命中一律忽略（任意时刻），不产生终端事件。CBC 自有炮弹在炮口盖 `launch_ship`，命中本组船块走 PENETRATE 不拆块。
2. 引信（锚点/体素/近炸/IR 船体/空爆）目标永不为本组船：`fuzeTargetOk`。
3. 爆炸取消只有一条：发射船已盖章、非迟到上下文、弹龄 < 60 tick、爆点距本组**实际体素** ≤ 2 格（本 tick 位姿 + 物理领先 4/落后 3 tick 扫掠）。不得再用 AABB、不得再加"任意时刻在本舰体素内"。
4. 挂架导弹出膛 noclip 按分离判定（look-ahead 无体素 且 距挂架座位在船体坐标里增大），封顶 100 tick；炸弹保留固定 8 tick（NB-1 瞄准器依赖）。
5. 每次取消/忽略都有 `[terminal] declined` 节流行，写明规则。
6. 发射船只在首次、非迟到时推断；挂架/炮口盖章优先（11-01）。

## 无效试法
- 发射舰 AABB+8 全程 → 罩住旁边真目标（G1）。
- 固定 tick 结束 noclip → 物理帧领先时弹出生在船体里，8 tick 后仍在（仿真 52 次接触）。
- 只扫物理领先不扫落后 → 落后 1–3 tick 时贴船爆点漏判（仿真 126 次）。

## 回归保护
`tools/ai/test_own_ship_guard.py`（56 场景 × 规则 1–4，11 变异）；`test_rack_launch_seat`、`test_terminal_cancel_audit`、`test_launch_ctx_once`。

## 复发记录
- 11-01｜迟到上下文记错发射船｜launch_ctx_once
- 11-03｜AABB+8 误取消、40 tick 近炸保险、只扫领先｜TC-2
- 11-06｜集束罐 1.5 s 定时开罐炸载机（开罐点离体素十几米，规则 3 不管）｜[CL-OWN](../../docs/ai/tasks/2026-11-06-cl-own-cluster-carrier.md)：规则 3 不动；只对集束定时开罐另设"挨着发射船包围盒 30 m 只抛撒、子弹照旧"，不是命中取消
