# 机械肢首轮整合 · Codex

bc1ed1b2a91d，驾驶输入触发四足以上规划，保留 /radar_limb core old 与 new。普通和承重任务共享 IK2 入口和关节跟随，承重优先接触精度。VS 回调与修复见经验库 limb-drive。

Java 离线 StationRulesTest、TentacleIkTest、TentacleIk2Test、CrawlSimTest、JointSmoothTest 共 152 项通过。CoreSim 平地 four、hexside、oct speed=3 secs=8；hexside lose=2@3 与 oct lose=3@3 另以 -DrepairAt=5 secs=10 验证修复。reobfJar 和封存通过，海猴 AB640C72。待实机验证移动双船同时转动、断开卸载、触手连续爬行、崎岖地形与多人帧时。模拟不覆盖整合包。
