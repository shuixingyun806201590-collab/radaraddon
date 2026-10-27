# 阻拦索：闭环超停、推力冲断、峰值测错点、前轮压到底、钩跳不出现

- 状态：拦阻仿真 114 项 + 资源契约 80 项通过；改动文件全源码 javac 0 错；游戏待验（AG-1 + R1）
- 适用范围：`vehicle/arrest/`、`VsWheelInducer.arrest`、`vs2/ArrestRegistry`、`art/arrest/`；VS 2.3.0-beta.10；2026-10-27
- 检索词：阻拦索 尾钩 阻拦机 AAG 钩跳 BOLTER 菲涅尔透镜 肉丸 V 字 扰动观测器
- 来源：[AG-1 任务卡](../../docs/ai/tasks/2026-10-27-arresting-gear.md)；`tools/ai/test_arrest_sim.py`、`test_arrest_assets.py`

## 事实与根因
- 制导律 a = v²/2(L−s) 末端 L−s→0 发散，离散后超停 6%。
- 着舰后满推力：纯制导律吃不掉恒定推力，拉到底崩断。
- 峰值 g 量在钩尖会把钩臂摆动算进去，偏大；按质心测才是飞机感受的减速度。
- 钩臂铰接 = 二力杆：受力时力线必过铰点。按"臂角自由 + 力加钩尖"算，力线偏下，前起落架被压到底、机头擦甲板。
- 判钩容差 12 cm 时钩头回弹还在钩喉内，永远钩跳不出来。
- 偏中线钩住：跨距 30 m、拉出 60 m 时 V 字横向分量很弱，停住仍偏 3.4 m（真实也一样，靠飞行员对中线）。

## 修复与无效尝试
- 有效：剩余距离下限 0.05 m、目标 0.98 L、指令 3.85 g（留 4 g 余量）；扰动观测器 other = m·a实测 − 钢索拉力（同 0.1 s 滤波），T = (m·a要 − other)/沿甲板分量；载荷 > 0.05 W 时臂角钉在钢索方向上；判钩容差 3 cm、钩头回弹系数 0.4；判钩用本步与上步钩尖连线扫过索面（70 m/s 每步 1.2 m 不漏）。
- 画面：钢索 V 顶点锁到画面上的钩尖（VS 渲染变换）；回放 / 载荷计算要用物理步里的顶点，采样的钩尖晚一步，会算出假 4.3 g 尖峰。
- 透镜按世界水平算下滑道（惯性稳定），不跟甲板纵摇。
- R1 自动脱钩：固定计时不行（顶着油门会被松开）；按"回拉走完 + 不再往前走 + 钢索拉力 < 0.15 W"检测。"静止"不能用 |v|：回拉后飞机往后溜，钢索推不动它，要用带符号速度。
- R1 尾钩做成只有铰座：无碰撞、无遮挡（否则上方机身底面被剔掉）；细杆贴图不要画纹样。
- 无效：积分项（饱和后超调）、带抗饱和的积分（仍冲断）；偏中线门限 ≤ 1 m（物理上做不到，卡上申请改为 ≤ 偏中线 + 0.5 m 且横向力始终指向中线）。

## 下次如何验证
`python tools/ai/test_arrest_sim.py --verbose`、`test_arrest_assets.py`、`python art/arrest/build.py --check`；EM-1 / P1 仿真不变；游戏内按任务卡第 6 段待验清单。

## 定位入口
`ArrestShot.tryCatch / step`、`TailhookRuntime.step`、`TailhookArm.step`、`VsWheelInducer.arrest`、`ArrestSheaveRenderer.lockedVertex`、`LensBall.cell`。
