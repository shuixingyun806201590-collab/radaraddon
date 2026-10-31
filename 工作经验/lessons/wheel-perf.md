# 车轮 / 履带性能：先在真实接地状态下量，再改

- 状态：P1–P4 已合整合线（离线已验）、游戏待验
- 适用范围：`WheelBlockEntityBase` 地形采样、`TrackRenderer` 环带、车轮视觉同步、`WheelGround` 接触求解；VS 2.3；2026-10-31
- 检索词：性能 卡顿 物理帧 MSPT 帧时间 同步 带宽 列缓存 环带缓存 批量同步 二分
- 来源：[WP-1](../../docs/ai/tasks/2026-10-31-wheel-perf.md)

## 事实
- 物理线程 `WheelVehicleSolver.step` 必须在车压着地时量（先竖直积分到落稳再计时）：没接地 47–74 µs 是假象；2 × 10 格履带静止平地 1.6–1.8 ms / 步，约 95% 在 `contactLine` 二分 × `shoeGap` × `closest`。
- 主线程：每格各采一条条带，同 tick 同一方块列被扫多遍；`WheelLevelProbe` 只看方块列 + 整数 y 范围 → 整船每 tick 一份列缓存，结果逐位相同，履带少扫约 5 倍。
- 客户端：`TrackLoop.of` 每帧每排约 100–200 µs → 按 tick 求 A / B 两条再插值；减震一 tick 变 > 0.05 px 回退本帧精确求（环带峰点切换处线性插值最大差 1.36 px / 16°）。
- 同步：逐格 `sendData` 整份 NBT（履带格约 500 B）→ 每船每 tick 一个批包（每格 17–24 B），收件人 = 该船各区块追踪者并集；按区块分组时车跨区块包数降不到 5 倍。

## 教训 / 无效
- P2 首版渲染器分配了 `usA` / `usB` 却没填（字符串替换缩进不对、静默没换），离线 harness 直接调缓存类没覆盖接线 → 接线要有源码契约检查，并在出错版本上演示失败。
- P4：二分只要符号（碰到第一个压进去的圆就停）+ 最近线段精确剪枝（平局按原扫描序）→ 静止履带车每物理步 3–5 倍快、分配 1 MB → 80 KB，结果逐位相同。
- 只改结果逐位相同的提速时，用随机输入 + 散列（`doubleToRawLongBits`）对照基线类，不只看门是否过。

## 验证
`test_wheel_column_cache.py`、`test_track_loop_cache.py`、`test_wheel_visuals_batch.py`、`test_wheel_ground_exact.py`（对照冻结的基线类逐位比）；全部车轮类仿真与基线逐条同值。游戏内按 WP-1 卡第 4 段末。
