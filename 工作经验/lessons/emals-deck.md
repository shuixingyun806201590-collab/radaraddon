# 甲板双体接触与电磁弹射：误脱、穿模、对准苛刻、机头下掉

- 状态：两体 40 + 弹射 217 + 资源 73 项通过；javac 改动文件 0 错；游戏待验（EM-1 + R3–R6）
- 适用范围：`vs2/Deck*`、`VsWheelInducer`、`vehicle/catapult/`、前起落架 `launch_bar`、`art/emals/`；VS 2.3.0-beta.10；2026-10-27
- 检索词：航母 甲板 反作用力 弹射 EMALS 牵制杆 弹射杆 梭车 推块 对正 穿模 随动 脱钩 苛刻 机头下掉 陷地
- 来源：[EM-1 任务卡](../../docs/ai/tasks/2026-10-27-emals-deck.md)；`tools/ai/test_emals_sim.py` 等

## 事实与根因
- VS 2.3 物理线程没射线：主线程按甲板船坞坐标采样，物理线程用快照；反力晚一步。
- 张紧时拖曳斜升拉过额定是 RRHB 设计释放；只有 HOOKED 时才算误脱。
- 挂点低于重心：拉力抬头，杆斜向下分量 = 拖曳 × tanθ。纯比例闭环吃不掉推力（末速偏 2%）。
- R2 穿模：挂头落在推块**前面**、梭车从后面顶，末端刹停挂头自己脱出。
- R3 往下扎：升力 > 机重时主轮先不吃力、杆还按着机头。判离地看承重，压缩量滞后。
- R4 苛刻：前轮锁中 → 偏航改不了；要本 tick 承重、2 tick 没登记就脱、阻尼弹簧瞬时力冲高 13%、前轮离地 0.15 s 就中止。挂点与机体固连，前轮卸载后比真轮轴高约 0.4 m。
- R6 机头下掉 / 前轮埋地：挂点在非簧载前轮上，下压 tow·tanθ 却整份加机体；5 g 时是前轮静载一二十倍，要压到挂点贴甲板才平衡（低重心轻飞机前轮 67% 行程，画面只到 50%）。带杆的抬头力矩会顶回去。

## 修复与无效尝试
- 有效：PI 闭环 + 牵制杆前推前馈；R1 梭车由轨道起点段 BE 画；R2 推块靠高度避让、梭车锁到画面挂头、`build.py` 落杆 OBB 扫描；R3 主轮承重 < 0.03 W 且 ≥ 70% 末速提前脱钩（FLYOFF）。
- R4：挂上后前轮**随动**（`WheelCommand.caster`，飞机像挂车自己摆正）；包络 5 cm / 20°、挂钩区 1 m；没登记 1 s 才脱；打滑看伸长、3 W；中止看挂点抬高 > 杆长。
- R6：下压只防抬头——挂点不高于挂上时不传，抬高 0 → 0.2 m（+0.05 s × 竖直速度当阻尼）线性传满。
- 无效：张紧阶段查额定；加横梁；不随动只放宽包络；中止按挂点绝对高度；打滑按瞬时力；R6 按前轮压缩比反馈（无阻尼点头）、起落架限位提前到 50%（着陆回弹门槛挂）。

## 下次如何验证
`python tools/ai/test_emals_sim.py --verbose`、`test_deck_wheel_sim.py`、`test_emals_assets.py`、`python art/emals/build.py --check`、`python art/landing_gear/animcheck.py`；游戏内按卡第 6 / 10 / 12 段待验。

## 定位入口
`CatapultShot.step / measureAlign / pressScale`、`CatapultLink.notePresence`、`EmalsTrackBlockEntity.lockedS`、`WheelBlockEntityBase.offerCatapult`、`WheelVehicleSolver`（caster）、`LandingGearPose.launchBarSeated`、`VsWheelInducer.catapult`。
