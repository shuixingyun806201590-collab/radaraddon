# 甲板双体接触与电磁弹射：张紧误脱、前轮被拖离甲板、弹射杆穿模、对准太苛刻

- 状态：两体 40 + 弹射 188 + 资源 73 项通过；改动文件 javac 0 错；游戏待验（EM-1 + R3 + R4）
- 适用范围：`vs2/Deck*`、`VsWheelInducer`、`vehicle/catapult/`、前起落架 `launch_bar`、`art/emals/`；VS 2.3.0-beta.10；2026-10-27
- 检索词：航母 甲板 反作用力 弹射 EMALS 牵制杆 弹射杆 梭车 推块 对正 穿模 峰均比 随动 脱钩 苛刻
- 来源：[EM-1 任务卡](../../docs/ai/tasks/2026-10-27-emals-deck.md)；`tools/ai/test_deck_wheel_sim.py`、`test_emals_sim.py`、`test_emals_assets.py`

## 事实与根因
- VS 2.3 物理线程没有射线：甲板在主线程按甲板船坞坐标采样，物理线程用快照变回世界；反力最迟晚一步。
- 张紧时拖曳斜升拉过额定是 RRHB 设计释放；只有 HOOKED 时才算误脱。
- 挂点低于重心：水平拉力抬头 → 力沿弹射杆斜向下，竖直分量 = 拖曳 × tanθ 压住前轮。纯比例闭环吃不掉发动机推力（末速偏 2%）。
- R2 穿模：真实啮合是挂头落在推块**前面**、梭车从后面顶，末端刹停挂头自己脱出。
- R3 往下扎：升力 > 机重时主轮先不吃力、杆还按着机头。判离地看承重，压缩量滞后。
- R4 苛刻：前轮锁中 + 主轮静摩擦 → 挂上后偏航改不了，6° 外永不放行；候选要本 tick 承重且 2 tick 没登记就脱、阶跃推力让阻尼弹簧瞬时力冲高 13%、前轮离地 0.15 s 就中止——有人驾驶一颠就掉。挂点与机体固连，前轮卸载后比真轮轴高约 0.4 m。

## 修复与无效尝试
- 有效：PI 闭环 + 牵制杆前推前馈（峰均比 1.03）；R1 梭车由轨道起点段 BE 画（VS 按方块所在船变换 BER）；R2 推块贴杆臂下沿靠高度避让、梭车画面锁到画面上的挂头、`build.py` 包络 × 落杆 OBB 扫描；R3 主轮承重 < 0.03 W 且 ≥ 70% 末速提前脱钩（FLYOFF）。
- R4：挂上后前轮**随动**（`WheelCommand.caster`：无侧向力、转角 = −偏航，杆顺着轨道，行程中飞机像挂车自己摆正）；包络 5 cm / 20°、挂钩区 1 m；没登记 1 s 才脱；打滑看伸长、3 W；中止看挂点比挂上时抬高 > 杆长。
- 无效：张紧阶段查额定；两臂间加横梁；不随动只放宽包络（固定推块 10° 穿 0.13 px，加间隙 / 余量不够）；中止按挂点绝对高度；打滑按瞬时力。

## 下次如何验证
`python tools/ai/test_emals_sim.py --verbose`、`test_deck_wheel_sim.py`、`test_emals_assets.py`、`python art/emals/build.py --check`、`python art/landing_gear/animcheck.py`；游戏内按任务卡第 6 / 10 段待验清单。

## 定位入口
`CatapultShot.step / measureAlign`、`CatapultLink.notePresence`、`EmalsTrackBlockEntity.lockedS`、`WheelBlockEntityBase.offerCatapult`、`WheelVehicleSolver`（caster）、`LandingGearPose.launchBarSeated`、`VsWheelInducer.catapult`。
