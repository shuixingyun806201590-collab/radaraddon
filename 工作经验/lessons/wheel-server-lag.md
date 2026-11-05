# 车轮 / 履带服务器一卡就弹：过期按墙钟判 + 条带窗口出界

- 状态：离线复现 + 修复已过；游戏待验
- 适用：`WheelTuning.fresh/lagging`、`TrackBogie.newestRefresh/mates`、`WheelVehicleSolver.step`、`WheelGround.closest`；VS 2.3.0-beta.10；2026-10-30
- 检索词：蹦蹦跳跳 原地弹 服务器卡 Can't keep up TPS 低 履带断开 不会开 STALE_NANOS 过期 条带 外延 窗口
- 来源：[GV-9](../../docs/ai/tasks/2026-10-30-gv9-taov-tank-chain.md) §8、[TK-010](../tech/TK-010-taov-tank-turret.md)；`test_track_sim.py` 的 `lag_*`

## 事实与根因
- 轮子规格由方块实体在主线程刷新，物理线程 60 Hz 用最后一份；原来 `nowNanos − refreshNanos > 0.5 s` 就不施力。主线程一卡 > 0.5 s，全船轮子同时"断开"，车身掉到方块碰撞上，恢复刷新时压缩的弹簧把车弹起。
- 离线（18.9 t、5 宽、每侧 7 格重型履带）：20 / 6.7 / 3.3 TPS 不卡静止；3.3 TPS + 每 10 刻卡 1 s → 上下 2.2 m、6 m/s；卡 2 s → 2.9 m。用户日志同窗口落后 6–22 s。
- 只改过期后，开着车遇卡顿仍掉：车开出采样条带后 `closest` 窗口被夹成只剩外延点，没有线段 → 没接地。

## 修复与无效尝试
- 有效：过期只和同船最新刷新比（单格断开 0.5 s 后仍不出力），整船停刷 60 s 才放手；卡顿期间悬挂照撑、Create 驱动置 NaN 滑行（不按旧转速盲开）；窗口出界时保留最后一个真采样点。
- 无效：调悬挂刚度 / 阻尼——18.9 / 30 / 51 t 不卡时都静止，跳只跟主线程卡顿有关。

## 下次如何验证
`python tools/ai/test_track_sim.py`（`lag_rest_*` / `lag_drive` / `lag_unplugged`，其余既有 40 门失败与基线逐条相同）；改求解器照旧跑全部 7 个车轮类仿真。

## 定位入口
`WheelTuning.fresh`、`WheelVehicleSolver.step` 开头的卡顿处理、`TrackBogie.usable`、`WheelGround.closest(s, y, reach)`。
