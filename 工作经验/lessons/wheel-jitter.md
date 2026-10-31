# 车轮原地蹦 / 自己溜：步长写死 + 有效质量没算转动 + 滚阻有死区

- 状态：离线仿真已过；游戏待验
- 适用范围：`WheelVehicleSolver`、`WheelBodyState`、`VsWheelInducer`；VS 2.3.0-beta.10；2026-10-28
- 检索词：车轮 轮胎 自己动 原地蹦 抖 溜车 物理步长 转动惯量 有效质量 谱半径 Gershgorin
- 来源：[VW-4](../../docs/ai/tasks/2026-10-28-vw4-wheel-jitter.md)；`test_car_tire_sim.py` 的 `plank_*`
- 另见：服务器卡顿时弹 / 不会开（轮子按墙钟过期）→ [wheel-server-lag](wheel-server-lag.md)

## 事实与根因
- 滚阻 |v| ≤ 0.05 不作用 → 碰一下以 0.045 m/s 一直溜。
- “这一步停住”按 m/n 分，没算转动：轻车外挂大轮的接地点有效质量远小于 m/n，显式一步谱半径 2.48（> 2 发散），每步左右互换。
- 求解器写死 1/60；VS 真实步长 = 物理速度 / (20 × 每刻物理步数)，调小步数后阻尼 / 弹簧都过冲。

## 修复与无效尝试
- 有效：反射读 VS 步长与惯量张量；按接地点耦合矩阵列和（切向列对全部行、法向列只对法向行）封顶；滚阻作用到停。
- 无效：法向按迹封顶（起落架 7 门失败）；法向按行和、切向按迹（大轮 2×2 侧倾来回）；法向 / 切向全列和（长支柱着陆上抛超门槛）。
- 不能泛化：飞机着陆一瞬原式 ρ 就有 1.75（过冲不发散），别把“ρ ≤ 1”当成整车硬约束。

## 下次如何验证
改求解器后跑全部 7 个车轮类仿真；`plank_*` 必须在改前代码上失败、改后通过。游戏内日志搜 `[RadarWheel] VS physics step`。

## 定位入口
`WheelVehicleSolver.couplingSums`、`WheelTuning.SPRING_DT_CAP`、`VsWheelInducer.physicsDt/invInertia`。
