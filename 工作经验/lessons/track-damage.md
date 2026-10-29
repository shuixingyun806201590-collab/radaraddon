# 履带 TR-4：自动档防跳档、宽度采样、只吃穿甲的断履带

- 状态：离线仿真 / 资源检查 / 全源码 javac 已过；游戏待验
- 适用范围：`TrackGearbox`、`WheelGround`（两侧剖面）、`TrackDamage / TrackArmor / ThrownTrackEntity`、CBC 命中钩子、`client.TrackDrive* / TrackRenderer`；2026-10-29
- 检索词：自动档 换档 跳档 降档 功率重量比 hp/t 宽度采样 半边悬空 断履带 甩带 穿甲 破甲 爆炸免疫 扳手修 断口 发动机声
- 来源：[TR-4](../../docs/ai/tasks/2026-10-29-tracks-tr4.md)；`test_track_sim.py`（gears_/hillgear_/revgear_/edge_/thrown_/sprocket_/dmg*）、`test_track_assets.py`

## 事实与根因
- 只看转速比升降档会在坡上来回跳：升一档后力不够 → 掉速 → 降档。必须比较"高一档的力"和行驶阻力（用掉的力 − m·a，0.3 s 平滑）。
- 倒档太少（R2 起步就慢）；起步瞬间满功率 → 1 g 冲击。
- 爆炸免疫不能靠提高方块爆炸抗性：CBC 护甲值由抗性推出，会连穿甲一起挡掉 → 改为 Detonate 列表剔除 + 自有爆炸跳过 + 部分伤害兜底。
- 客户端不同步排状态字段：`rowState()` 在客户端按各格耐久现算（OFF = 有格 beltOff，BROKEN = 有格 beltHp ≤ 0）。

## 修复与无效尝试
- 有效：升档 = e ≥ 0.95 + 在加速（或顶调速器 0.25 s）+ 高一档力 ≥ 阻力 × 1.1；降档 = e < 0.5 或吃满力仍掉速；动力换档 0.25 s 力 50%；功率 0.35 → 1 按 0.6 s 爬升；倒档 4 个。
- 有效：履带格三条剖面（中线 + 两侧收 1 px）取顶得最高的；两侧都顶时混合、法线去掉横向分量。
- 有效：吃着力降档后保持 2 s（不按调速器升、加速升要 ≥ 0.3）：过台阶 / 坑前后两头各顶一下，原来降了立刻按调速器升回去来回跳（`pingPong` 门）。
- 无效：kickdown（加速中误降档）；不平滑的阻力估计（坡上搜档）；把 TrackDamage 放进其他车轮仿真的 PURE 列表（缺 TrackPose 编译失败）。
- 测试坑：宽度采样对照场景地形必须用世界坐标（x0 = anchor.x − W/2）；甩带后升空统计要排除端轮（`midLift`）。
- 断口画面：断的那一刻记下环带第几块板，之后跟着履带走（TR-5 C 起改为边开边铺）。
- R1：CBCMS 自重写穿甲绕过基类钩子一发拆格 → 按"弹丸 tick 期间谁拆"拦 `Level.setBlock`（`TrackShellScope`）。断带仍 3.5 m/s：稳态阻力小、力封顶无效 → 好侧目标地速 × 0.35。

## 下次如何验证
`test_track_sim.py`、全部车轮类仿真、`test_track_assets.py`（含钩子 / 修理静态检查）、`test_emals_assets.py`（`WheelCommand` 构造串含 `trackFlags()`）、`test_weapon_destruction_commit.py`（`TrackArmor` 桩）；全源码 javac 与基线逐文件比。游戏内按卡第 6 段。

## 定位入口
`TrackGearbox.step`、`WheelVehicleSolver.trackDrive`、`WheelGround.contactWide`、`TrackDamage.part/flags`、`TrackArmor.hit`、`TrackBlockEntity.stepRow/throwTrack/repairTick`、`TrackRenderer.layoutLoop/sag/loose`、`TrackDriveFx`。
