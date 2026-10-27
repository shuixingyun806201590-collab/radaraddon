# 甲板双体接触与电磁弹射：张紧误脱、前轮被拖离甲板、末速偏差

- 状态：离线两体仿真 40 项 + 弹射仿真 91 项 + 资源契约 62 项通过；改动文件全源码 javac 0 错；游戏待验（EM-1）
- 适用范围：`vs2/Deck*`、`VsDeckInducer`、`VsWheelInducer`、`vehicle/catapult/`、`art/emals/`；VS 2.3.0-beta.10、Create 0.5.1.j；2026-10-27
- 检索词：航母 甲板 船上的船 相对速度 反作用力 弹射 EMALS 牵制杆 弹射杆 梭车 储能飞轮 冷弹射 峰均比
- 来源：[EM-1 任务卡](../../docs/ai/tasks/2026-10-27-emals-deck.md)；`tools/ai/test_deck_wheel_sim.py`、`test_emals_sim.py`、`test_emals_assets.py`

## 事实与根因
- VS 2.3 物理线程没有射线：甲板在主线程按**甲板船坞坐标**采样（条带跟着甲板走），物理线程用甲板船本步快照把接触变回世界；反力最迟晚一步给甲板船，动量误差 1e-16。
- 张紧时拖曳斜升会把牵制杆拉过额定（1.5 W）：那是 RRHB 的**设计释放**，不是"提前脱开"。只有 HOOKED（还没发令）时单靠推力超额定才算误脱。
- 拖曳点（前轮轮轴）低于重心 1.4 m：纯水平拉力产生抬头力矩，前轮离甲板 → 中止。真实弹射杆从轮轴斜向下连到槽里的梭车，力沿杆方向，竖直分量 = 拖曳 × tanθ 把前轮压住；θ 约 36°（杆长 0.6 m）与模型一致。
- 纯比例闭环吃不掉恒定扰动（发动机 0.4 W 推力）：末速偏 2%、峰均比 1.11。

## 修复与无效尝试
- 有效：额定检查只在 HOOKED；张紧到额定即释放并按剩余行程重算加速度；PI 闭环 + 牵制杆测得的前推作前馈（峰均比 1.03，末速误差 0.2%）；脱钩取离末端最近的一步（s + v·dt/2）。
- 无效：张紧阶段也做额定检查（全部弹射 0.1 s 内被取消）；只加积分（峰均比仍 1.11）。
- R1：控制台可绑定别处（另一艘船）的轨道后，**梭车不能再由控制台的 BER 画**（VS 按方块所在船的变换画 BER，画到别的船坐标系会错位）→ 弹射器本体放在轨道起点段方块实体，梭车在轨道自己的船里画；只给起点段建 BE：`newBlockEntity` 按状态返回 null，`onRemove` 在起点段变中段时撤掉。

## 下次如何验证
`python tools/ai/test_emals_sim.py --verbose`、`test_deck_wheel_sim.py`、`test_emals_assets.py`、`python art/emals/build.py --check`、`python art/landing_gear/animcheck.py`；游戏内按任务卡第 6 段待验清单（双端同 jar）。

## 定位入口
`CatapultShot.step`、`CatapultLink`、`EmalsControllerBlockEntity.tick`、`VsWheelInducer.catapult`、`WheelVehicleSolver.step(…, decks, …)`、`DeckGroundSampler.sample`、`ShipQosManager.markFrozen`。
