# 红外空空弹老打不中、射程太近

- 状态：已改（IR-1），源码契约 + sweptClosest 数值过；游戏内待验
- 适用范围：`guidance/ir/IrSeekerFlight|Spec|State|Store`、`flight/MissileTuning|FlightPublisher`、`MissileDynamics`、`munition/MissileBurnout`、`CombatRangeConfig`；玩家与 AI 同规则；2026-10-26
- 检索词：`WORLD_DEFAULT 2.5` `structG` `fuzeShip` `minAt` `MEMORY hold` `trackRateDegPerTick` `CLOSE_AAM_FLY` `hasAim` `ZOMBIE_COAST`
- 来源：用户 10-26 “有玩家反红外弹很弱”（老打不中、射程太近；选“按速度倍率补过载”“玩家和 AI 一起”）

## 事实
- 10-25 默认速度 ×2.5、加速 ×2（1f70ddd6）刻意不放大过载 → 转角速度 g/v 降为 1/2.5，转弯半径约 ×6.25，大攻角掉速、失速。
- MF-1（b497aa04）的船体近炸每 2 tick 采样一次：2.5× 速度下两次采样相隔 26–33 格，4–6 格的掠过可能一次都采不到 → 穿过不炸。MEMORY 时不评估引信、清掉最近距离，并 `FlightPublisher.hold` 直飞。
- 导引头 1.5°/tick、波门 2.5°：末段视线角速度一超过就进 MEMORY；速度越高越容易丢。
- `CLOSE_AAM_FLY=1500` 按离发射点算；`cue()` 删除 `target_ship` → `MissileBurnout.hasAim` 为 false → 滑翔 8 s 自毁、阻力更大。

## 修复
- 红外弹过载 ×max(1, speed)（`MissileTuning.irGScale`，作用于飞行内核采样和制导限幅）；通用 `MissileFlightScale.apply` 不动。
- 引信：上次采样到本次的相对线段在船体坐标系里求最近点（`sweptClosest`），再用 `ShipHullRange` 量到真实船体。≤5 格在该点起爆；≤8 格进掠过规则。MF-1“只贴船体才炸”的规则不变。
- MEMORY：保留引信状态，并继续按记录的船 id 评估；按最后一次 TRACK 的点加 aimVel×时间外推，继续导引，光轴也转过去以便重新捕获。
- 跟踪速率 ×速度倍率（`IrSeekerSpec.trackScaled`）；锁定距离、波门、热焰弹权重、弹头均不变。
- `CLOSE_AAM_FLY` 改为 2500（ACM 规格与 `wez.json` 已重生成）；锁定中的红外弹算有目标。

## 验证
`python tools/ai/test_ir_aam_hit.py`（`--old` 应失败）、`test_ai_missile_fuze`、`test_acm_a1a2`。游戏内：尾追约 900 格发射能追上；机动目标近失几格内会近炸；`/radarmissile speed 1` 时与调速前一致。
