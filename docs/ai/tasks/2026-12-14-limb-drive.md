# 机械肢首轮整合 · Codex

bc1ed1b2a91d，驾驶输入触发四足以上规划，保留 /radar_limb core old 与 new。普通和承重任务共享 IK2 入口和关节跟随，承重优先接触精度。VS 回调与修复见经验库 limb-drive。

Java 离线 StationRulesTest、TentacleIkTest、TentacleIk2Test、CrawlSimTest、JointSmoothTest 共 152 项通过。CoreSim 平地 four、hexside、oct speed=3 secs=8；hexside lose=2@3 与 oct lose=3@3 另以 -DrepairAt=5 secs=10 验证修复。reobfJar 和封存通过，海猴 AB640C72。待实机验证移动双船同时转动、断开卸载、触手连续爬行、崎岖地形与多人帧时。模拟不覆盖整合包。

## 驾驶座和坡面 f401fe4e3

驾驶座用 CrewSeatEntity.seatCell 和驾驶员角色，服务器复核 AI 驾驶权。机械腿优先，只有臂的车辆保留原驾驶。待实机检查多人换座、头盔切换、轮盘和坡面抬脚。
原触地取当前 XZ 配预测列高度，跨阶后可能落错层。改为接地复查、失足重试、坡向倾斜与垂速补偿。单改倾角仍会在 5 m/s 陡坡卡住，已越界的后脚也不能持续压低机体。python tools/ai/limb/check_slopes.py 完整 10 组通过。四足 speed=6 secs=12 的 hill/steep 速度统计由 1.083/1.620 到 5.266/4.941，仍有非零地面重叠。整合包实机待验。

## 2026-12-14 步行机 P1–P6

a4247094f。驾驶座 Ctrl+A/D 静止横移、冲刺换挡、F5、姿态与离线腿显示。举起 VS 质量比 25% 尝试双臂、75% 静止时尝试支撑。/walker inspect、goto x z（512 格）、follow、halt，已装配蓝图按几何变化重算，局部选路不加载区块。离线 check_slopes.py 10 组、WalkerPathTest 5 组、驾驶/IK/爬行/平滑 152 项通过；CoreSim 四六八足 2 m/s 横移和单格深沟通过。10 格垂直墙四足约 y9.8 停滞，六八足到顶后未稳定走远。reobfJar + sealCores 4211d8ae9 通过，海猴 4898e36e6f50 已包含此改动，126 个相关类逐字节一致。main=387 campaign=22 limb_drive=8。未测实机与专服。
