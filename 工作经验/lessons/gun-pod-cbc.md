# 机炮吊舱开炮卡顿 / 炮弹效果弱 → 改打 CBC 机炮弹

- 状态：替身过，游戏待验（根因未在游戏内证实，见下）
- 适用范围：`rcws` 机炮吊舱 + 重型 RCWS 机炮；CBC 5.8.x；客户端+服务端；2026-10-26
- 检索词：开一炮卡一下、机炮吊舱、cannonturret、RcwsRoundService、逻辑弹、GunPodCbc、[RcwsPerf]、ap_autocannon、flak_autocannon、近炸
- 来源：[GP-1 卡](../../docs/ai/tasks/2026-10-26-gun-pod-cbc.md)；`tools/ai/test_gun_pod_cbc.py`

## 事实与根因
- 旧机炮弹是逻辑弹：每发每 tick 世界 DDA + VS 射线船查询 + 附近每船体素 DDA（sweptShip）+ 实体框；命中时 `damageCell(immediate)` 同步发 `ExplosionEvent.Start/Detonate` 并立即提交破坏；每发两只 S2C 包。
- 已排除（有证据）：玩家开火 `DsShotReceipts.admitted` 无 lease 直接返回 0；学习日志写盘在后台线程；`SafeClientDispatch` 反射微秒级；纯 Java 部分每发约 16 µs（替身计时）。
- 未知：真正的帧卡/服卡数值没有游戏内采样。结论只到「每发同步重活都在逻辑弹路径」，不是定论。

## 修复与无效尝试
- 有效：机炮改由 `GunPodCbc` 生成 CBC `ap_autocannon`/`flak_autocannon` 实体（AP/HE 交替，近炸开 → 近炸引信，关 → 着发），叠本船炮口速度，飞行/穿甲/破块全归 CBC；HUD/AI 用 `GunPodBallistics`（CBC 同一 tick 模型）解提前量。
- 别做：CBC 弹不要 pin/discard 修坐标；不要靠关日志/吞异常「修」卡顿；准星不能再用旧 400 m/s 无下坠的 `RcwsBallistics.CANNON`（新弹 200 m/s，有阻力和下坠）。

## 下次如何验证
1. 双端同 jar 全退再进；吊舱连射 10 秒。
2. 日志 `[RcwsPerf] server.cannonShot` max < 1 ms；`client.frameAfterShot` 与 `client.frame` 接近。仍卡则按这两行定位服务端/客户端，再查 CBC 弹实体同步。
3. 锁定移动目标套 LEAD 圈能命中；`python tools/ai/test_gun_pod_cbc.py`。

## 定位入口
`rcws/GunPodCbc.java`、`rcws/GunPodBallistics.java`、`rcws/RcwsPerf.java`、`RcwsStationBlockEntity.fireGun`、`RcwsStationScreen.drawLead`、`DsMountedGuns.fire`。
