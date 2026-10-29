# 地面 AI 坦克寻路（GV-2）：分层 A*、DWA 局部、编队与卡住反馈；真车（5 m）接入后的坑

- 状态：替身 + 真车闭环（GV-INT `test_ground_chain.py`）已验证；游戏内未验
- 适用范围：`ai/ground/nav/`（纯规则）、`tools/ai/ground_nav/` 替身、`ai/ground/GroundNavBridge`；2026-10-29
- 检索词：GroundNavPilot GroundLocal HPA 走廊 penalizeWall 卡住 让路 桥 编队 λ 预算 nanosPerTick 真车 桥宽 校准 CALIB 侧坡变体
- 来源：[GV-2](../../docs/ai/tasks/2026-10-29-gv2-ground-nav.md)、[GV-INT](../../docs/ai/tasks/2026-10-29-gv-int.md)；`test_ground_nav.py`、`test_ground_chain.py`

## 事实与根因
- 块内惩罚墙对抽象层不可见 → 走廊穿墙；让路车"靠边"后桥头横停回不去；鼻对鼻互判碰撞死锁；跟随者直奔站位 25° 抵岸。
- 变异不触发：改 `tanSide` 没 `refresh()`；替身判据引用 `rules` 而非模型。
- 换真表（5 m 宽、爬坡 26.6°、侧坡 49°）后 5 场景 `ref −1`：门 5 / 桥 6 格按 3.5 m 车定（净空 = 半宽 + 0.75 + 0.5，5 m 车要 7 格）；23° 坡带四分之一格取整后窗梯度 0.453 > 0.45；山脊 11/12 最大坡 0.556 > 0.5 整条封死。侧坡极限高于爬坡极限，`noside` 在真车上永远抓不到。
- 独道桥会车：低优先级车按匀速外推 → 有路权的车"停"都不可行 → 倒出桥；倒车候选追踪路线前方打弯 155°；cm/s 爬行清零等待计数，升级永不触发。
- 真车到了路线终点 3 m 侧方：`endAllowed` 只按剩余弧长 → cap 0 → hold 死锁。
- 本机比 GV-2 作者机慢 1.8×（同一旧代码对比），绝对墙钟门必挂；替身加 `nanosPerTick` 回放不再确定、还跳过局部决策擦墙。

## 修复与无效尝试
- `penaltyAlong` 沿入口连线采样惩罚；`wRejoin` 罚"回不去"；`touching` 只禁靠近；跟随者目标退到站位后方；拐角净空 3×3 精确距离。
- GV-INT：低优先级友车预测为"0.5 s 后全刹停"；倒车沿路线向后追踪；等待计数只被 ≥ 0.5 m/s 真运动清零，走廊里的让路另计满 60 tick 同样升级；`endAllowed` 取 max(剩余弧长, 到终点直线距)。
- GV-INT 场景：桥 = RD-1 真桥（净宽 9 + 护栏 SOLID）、门 7 / 6 格；hillside 坡 0.36 + 侧坡 15° 变体（`GroundModel.withSideSlope`）、山脊 8 / 8.5；large_map 时限 600、首规划 ≤ 240（真表路线 1540 m、台阶地形均速 ≈ 3 m/s）；墙钟门按 `CALIB` / 作者机参考值折算。
- 无效：惩罚圆盘；只在入口格记惩罚；让路靠边不限回归性；替身加墙钟上限。

## 下次如何验证
1. `python tools/ai/test_ground_nav.py`（41 场景、9 变异、回放确定）。2. 真车 `test_ground_chain.py`。3. `GroundNavHarness --only=… --trace=车:秒`。4. 游戏内 `GroundNavLink.feed/post`。

## 定位入口
`GroundNavPilot.tick`、`GroundLocal.decide/rollout/predictContact`、`GroundNavMap.penaltyAlong`、`GroundPlatoon.update`、`GroundRouteFollower.update`。
