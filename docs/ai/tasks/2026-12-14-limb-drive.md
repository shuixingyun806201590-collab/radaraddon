# 机械肢首轮整合 · Codex

bc1ed1b2a91d，驾驶输入触发四足以上规划，保留 /radar_limb core old 与 new。普通和承重任务共享 IK2 入口和关节跟随，承重优先接触精度。VS 回调与修复见经验库 limb-drive。

Java 离线 StationRulesTest、TentacleIkTest、TentacleIk2Test、CrawlSimTest、JointSmoothTest 共 152 项通过。CoreSim 平地 four、hexside、oct speed=3 secs=8；hexside lose=2@3 与 oct lose=3@3 另以 -DrepairAt=5 secs=10 验证修复。reobfJar 和封存通过，海猴 AB640C72。待实机验证移动双船同时转动、断开卸载、触手连续爬行、崎岖地形与多人帧时。模拟不覆盖整合包。

## 驾驶座和坡面 f401fe4e3

驾驶座用 CrewSeatEntity.seatCell 和驾驶员角色，服务器复核 AI 驾驶权。机械腿优先，只有臂的车辆保留原驾驶。待实机检查多人换座、头盔切换、轮盘和坡面抬脚。
原触地取当前 XZ 配预测列高度，跨阶后可能落错层。改为接地复查、失足重试、坡向倾斜与垂速补偿。单改倾角仍会在 5 m/s 陡坡卡住，已越界的后脚也不能持续压低机体。python tools/ai/limb/check_slopes.py 完整 10 组通过。四足 speed=6 secs=12 的 hill/steep 速度统计由 1.083/1.620 到 5.266/4.941，仍有非零地面重叠。整合包实机待验。
