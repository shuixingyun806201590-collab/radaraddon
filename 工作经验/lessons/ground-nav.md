# 地面 AI 坦克寻路（GV-2）：分层 A*、DWA 局部、编队与卡住反馈的替身闭环

- 状态：替身（合成地形 + 运动学履带模型）已验证；游戏内未验
- 适用范围：`ai/ground/nav/`（纯规则，无 MC 类型）、`tools/ai/ground_nav/` 替身；2026-10-29
- 检索词：GroundNavPilot GroundLocal HPA 走廊 penalizeWall 卡住 让路 桥 编队 λ 预算 nanosPerTick
- 来源：[任务卡](../../docs/ai/tasks/2026-10-29-gv2-ground-nav.md)；`python tools/ai/test_ground_nav.py`

## 事实与根因
- 抽象层（16×16 块入口图）缓存的块内代价不含卡住惩罚，只在入口格记惩罚时，**块内部的惩罚墙对抽象路径不可见**：走廊不绕墙两端，细搜只能穿墙 → 隐藏陷阱反复撞（stuck_trap 第 3/4 次仍直穿）。
- 让路车被"优先车走廊"惩罚推到桥头岸边横着停，之后 6 m 桥只能对准进入，常曲率采样找不到多段机动 → 永久 wait/escape。
- 两车鼻对鼻停下后，每条候选在第 1 步就与对方的盒碰撞（含 1 m 余量）→ 双方 urgent stop 死锁。
- 编队跟随者直奔站位，站位在桥上时从侧面以 25° 航向抵达岸边，无法转向 → blocked limit、掉深水。
- 变异检查不触发：`rules.tanSide` 改了但 `refresh()` 未重算 `sideLim`；替身违规检测曾引用 `rules` 而非模型；2 格台阶被 5 格梯度窗（0.667）先按坡度挡掉，台阶规则并不承重。

## 修复与无效尝试
- 抽象层：`GroundNavMap.penaltyAlong` 沿两入口连线每米采样惩罚加到块内边；起点/终点块 Dijkstra 传 tick 计惩罚（缓存行仍传 −1）。
- 局部层：`wRejoin` 惩罚"离开路线且回不去"（终点到路线前方 3×侧偏处无净空直线）；追踪前瞻随侧偏增大（2×，≤12 m）；已接触的联系人只禁止靠近、允许拉开（`touching`）；联系人姿态按步预计算一次。
- 编队：站位侧偏 lat 时目标点退到站位后方 min(12, 2·lat) m，沿轴并入。
- 拐角净空（DWA 检查 `cornerClear` 与替身度量）改为 3×3 格内到阻塞格面的精确距离：双线性 chamfer 场在凸角（孤树）高估半格；`ledge` 1.5 格台阶只由台阶规则挡；变异后调 `rules.refresh()`。
- 无效：惩罚圆盘（车在盘内，梯度无用）→ 改墙；只在入口格记惩罚（本页根因）；让路车"靠边"不限制回归性（本页根因）。

## 下次如何验证
1. `python tools/ai/test_ground_nav.py`：41 场景门、9 个变异必须 FAIL、回放字节一致、`metrics.md` 重生成。
2. 单场景：`java -cp <classes> GroundNavHarness --only=stuck_trap,bridge_meeting,platoon_bridge --replay=DIR`。
3. 游戏内：GV-1 接 `GroundDriveIntent`，`GroundTerrainLevel.of(level)`（未编译）。

## 定位入口
`GroundNavPilot.tick`（状态机/卡住墙/逃逸）、`GroundLocal.decide/rollout`、`GroundNavSearch.abstractStep/buildCorridor`、`GroundNavMap.penaltyAlong`、`GroundPlatoon.update`。
