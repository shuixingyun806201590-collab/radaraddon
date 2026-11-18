# 步行机油门：只缩步幅与转向偏航，不缩整个 ramp

- 状态：离线已验（`tools/ai/test_limb_walk.py` 油门用例）；容器真客户端见 [LIMB-5](../../docs/ai/tasks/2026-11-18-limb5-walker-driver.md) 结果段
- 适用范围：步态中途改速度而不重新规划（驾驶员油门 `LimbGaitParams.throttle`）；同类“行走中把某量渐变到 0”的做法（停步 ramp 也有同样的溜行）
- 检索词：油门、throttle、ramp、步幅、溜行、对角两腿、原地踏步、停不住、松开 W、偏航、steer、LimbLegControl
- 来源：LIMB-5 驾驶（用户 11-18：“那现在能否让驾驶员去操作了？”）

## 事实与根因
- 卡上原设计：油门乘进整个行走 ramp（步幅、抬脚、偏航、前倾一起缩）。离线 1.5 m/s 小跑 1→0：油门到 0 后速度停在约 0.43 m/s，按约 2 s 时间常数慢慢衰减，1.55 s 后才低于 0.2（验收要 1 s）；拱腿 1.15 s，5 m/s 1.15 s。
- 逐脚追踪：ramp 0 时不再抬脚，小跑落到一对对角腿上承重，另一对脚力 0；身体绕对角线晃着往前溜。停步（`stop`）的 ramp 收尾段同样溜 0.45–0.5 m/s，只是 ramp 结束切到站立后才刹住。
- 只缩步幅（抬脚、节奏不变，油门 0 = 原地踏步）：站立腿相对车身不动，直接把身体刹住：0.2–0.35 s 内低于 0.2，之后 0.08–0.12 m/s。
- 只缩步幅、不缩转向偏航：边转边松 W，髋偏航还在拧，原地挪 0.3–0.95 m/s（拱腿最大）。偏航一起按油门缩后正常；行走中转向只在按住 W 时生效。

## 修复与无效 / 未采用
- 修复：`LimbLegControl#steer` 末尾 `g.stride = s[0] * thr; g.yaw = s[1] * thr;`（无速度的旧步态 `g.stride *= thr`），在落脚采样和目标之前，两者看到同一步幅；`LimbGait.ramp` 不动。油门 1 时乘 1.0，指令行走逐位不变（测试里有逐位比对）。
- 油门为 0 时收到停止：步行立即结束（没有步幅可收），否则停步 ramp 还要原地踏一个周期。
- 无效：油门 0 时把步态切成站立目标（同参数）——模拟器里结果与 ramp 0 完全相同，溜行照旧；停步后能刹住是因为换成了站立计划的参数，不是“站立”本身。

## 下次如何验证
1. `python tools/ai/test_limb_walk.py`：`throttle*` 五个用例（直走 / 拱腿 / 5 m/s / 转弯中松开 ×2）、`unit throttle_stride`、变异“油门不乘步幅”。
2. 诊断：`THR_TRACE=1` 跑模拟器打印每 2 tick 的油门与速度（`THR` 行）。

## 定位入口
`limb/LimbLegControl#steer`、`limb/LimbDriveMath`、`limb/LimbBaseBlockEntity#setThrottle` / `#gaitTargets`、`limb/LimbDriveLogic#decide`（WALKING 分支）。
