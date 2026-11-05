# TR-4：换档、宽度采样与履带穿甲

- 状态：离线仿真 / 资源检查 / 全源码 javac 已过；游戏待验
- 适用范围：`TrackGearbox`、`WheelGround`（两侧剖面）、`TrackDamage / TrackArmor / ThrownTrackEntity`、CBC 命中钩子；2026-10-29
- 检索词：自动档 换档 跳档 降档 宽度采样 半边悬空 断履带 甩带 穿甲 破甲 爆炸免疫 扳手修 断口
- 来源：[TR-4](../../docs/ai/tasks/2026-10-29-tracks-tr4.md)；`test_track_sim.py`（gears_/hillgear_/revgear_/edge_/thrown_/sprocket_/dmg*）、`test_track_assets.py`

## 事实与根因
- 只看转速比升降档会在坡上来回跳：升一档后力不够 → 掉速 → 降档。必须比较"高一档的力"和行驶阻力（用掉的力 − m·a，0.3 s 平滑）。
- 倒档太少；起步瞬间满功率 → 1 g 冲击。
- 爆炸免疫不能靠提高爆炸抗性（CBC 护甲由抗性推出，连穿甲一起挡）→ Detonate 列表剔除 + 自有爆炸跳过 + 部分伤害兜底。
- 排状态不同步：客户端 `rowState()` 按各格耐久现算（有格 beltOff = OFF，有格 beltHp ≤ 0 = BROKEN）。

## 修复与无效尝试
- 有效：升档 = e ≥ 0.95 + 在加速（或顶调速器 0.25 s）+ 高一档力 ≥ 阻力 × 1.1；降档 = e < 0.5 或吃满力仍掉速；动力换档 0.25 s 力 50%；功率 0.35 → 1 按 0.6 s 爬升；倒档 4 个。
- 有效：履带格三条剖面（中线 + 两侧收 1 px）取最高；两侧都顶时混合、法线去横向分量。
- 有效：吃着力降档后保持 2 s（不按调速器升、加速升要 ≥ 0.3）：过台阶 / 坑不再来回跳（`pingPong` 门）。
- 无效：kickdown（加速中误降档）；阻力估计不平滑（坡上搜档）；TrackDamage 进其他车轮仿真 PURE（缺 TrackPose）。
- 测试坑：宽度采样对照地形用世界坐标；甩带后升空统计排除端轮（`midLift`）。断口跟着履带走（TR-5 C 起边开边铺）。
- R1：CBCMS 自重写穿甲绕过基类钩子一发拆格 → 按"弹丸 tick 期间谁拆"拦 `Level.setBlock`（`TrackShellScope`）。断带仍 3.5 m/s：力封顶无效 → 好侧目标地速 × 0.35。
- R1：停车还是开车声 = 没履带驱动时变速箱不步进，转速 / 负荷冻住 → `TrackGearbox.coast`（门 `gears_ idleAfter`）。
- S1 履带声没了：排尾格平地一直着地（仿真）；录音比发动机高转低 8 dB，旧音量 v/6 低速被盖 → 开方；
  带速改整排 `TrackBeltSpeed.row`（板相位同用）；丢掉的循环声按 `isActive` 换。

## 下次如何验证
`test_track_sim.py`、全部车轮类仿真、`test_track_assets.py`（含钩子 / 修理 / 带速）、`test_emals_assets.py`、`test_weapon_destruction_commit.py`；全源码 javac 与基线比。

## 定位入口
`TrackGearbox.step`、`WheelVehicleSolver.trackDrive`、`WheelGround.contactWide`、`TrackDamage.part/flags`、`TrackArmor.hit`、`TrackBlockEntity.stepRow/throwTrack/repairTick`、`TrackRenderer.layoutLoop/sag/loose`、`TrackDriveFx`。
车轮→[WD-1](wheel-damage.md)
