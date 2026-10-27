# 甲板双体接触与电磁弹射：张紧误脱、前轮被拖离甲板、末速偏差、弹射杆穿模与对准

- 状态：两体 40 + 弹射 134 + 资源 69 项通过；改动文件 javac 0 错；游戏待验（EM-1 + R3）
- 适用范围：`vs2/Deck*`、`VsWheelInducer`、`vehicle/catapult/`、前起落架 `launch_bar`、`art/emals/`；VS 2.3.0-beta.10；2026-10-27
- 检索词：航母 甲板 反作用力 弹射 EMALS 牵制杆 弹射杆 梭车 推块 对正 穿模 冷弹射 峰均比
- 来源：[EM-1 任务卡](../../docs/ai/tasks/2026-10-27-emals-deck.md)；`tools/ai/test_deck_wheel_sim.py`、`test_emals_sim.py`、`test_emals_assets.py`

## 事实与根因
- VS 2.3 物理线程没有射线：甲板在主线程按甲板船坞坐标采样，物理线程用甲板船快照变回世界；反力最迟晚一步，动量误差 1e-16。
- 张紧时拖曳斜升把牵制杆拉过额定（1.5 W）是 RRHB 的设计释放；只有 HOOKED 时推力超额定才算误脱。
- 挂点低于重心：纯水平拉力抬头 → 前轮离甲板。力沿弹射杆斜向下，竖直分量 = 拖曳 × tanθ 压住前轮。
- 纯比例闭环吃不掉发动机推力这类恒定扰动：末速偏 2%、峰均比 1.11。
- R2 穿模：挂头塞进梭车夹爪且切进甲板 0.49 px。真实啮合是挂头落在推块**前面**、梭车从后面顶，末端刹停挂头自己脱出。
- R2 对准：导向量轮轴时，偏中线挂上后挂头始终偏（飞机绕主轮转）；梭车托的是挂头。
- R3 末端往下扎：行程内升力 > 机重时主轮先不吃力、弹射杆还按着机头 → 绕前轮低头（−15~−18°/s）。判离地看承重，压缩量滞后。

## 修复与无效尝试
- 有效：额定检查只在 HOOKED；PI 闭环 + 牵制杆测得前推作前馈（峰均比 1.03、末速误差 0.2%）；脱钩取离末端最近一步。
- R1：梭车不能由控制台 BER 画（VS 按方块所在船变换画 BER）→ 弹射器本体放轨道起点段，只给起点段建 BE。
- R2：导向量挂头（ω 8）；对正 ≤ 3 cm / 6° 才落杆，坐稳 0.6 s 才放行（`ALIGN`）；前轮转向锁中；推块贴杆臂下沿、靠高度避让；梭车画面锁到画面上的挂头。`build.py` 在对正包络 × 落杆全程做 OBB 检查。
- R3：主轮承重 < 0.03 W 满 0.05 s 且速度 ≥ 70% 末速 → 提前脱钩（FLYOFF）。
- 无效：张紧阶段也查额定；只加积分；两臂间加横梁挂头（转向套 / 扭力臂扫过）；推块全宽 + 偏航 8°；R3 杆角定死在张紧开始（下压 4.5 W 压到底）。

## 下次如何验证
`python tools/ai/test_emals_sim.py --verbose`、`test_deck_wheel_sim.py`、`test_emals_assets.py`、`python art/emals/build.py --check`、`python art/landing_gear/animcheck.py`；游戏内按任务卡第 6 段待验清单。

## 定位入口
`CatapultShot.step / measureAlign`、`CatapultLink`、`EmalsTrackBlockEntity.lockedS`、`WheelBlockEntityBase.offerCatapult`、`LandingGearPose.launchBarSeated`、`VsWheelInducer.catapult`、`DeckGroundSampler.sample`。
