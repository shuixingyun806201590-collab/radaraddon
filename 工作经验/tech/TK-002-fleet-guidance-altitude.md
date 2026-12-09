# TK-002 新舰载弹雷达制导不转向、不抬升

- 状态：代码/数值已修，实机待验｜首次：2026-10-16｜最近复发：2026-12-09｜舰载约4轮，机载RF复发1轮
- 关键词：鱼叉 玛瑙 冥河 长钉 垂发 直射 坠地 负闭合 PN hold 地形 雷达弹擦过 分频 连续舵令
- 模块：MissileGuidanceSystem、FleetRadarGuidance、FleetAimCommand、FlightPublisher、FlightKernelWork
- [任务/证据](../../docs/ai/tasks/2026-10-16-fleet-runtime-fixes.md)；[模型接缝经验](../lessons/fleet-model-rendering.md)

## 症状与根因
海猴build ac3b57a日志35899–35915：目标ship3411已绑定。鱼叉朝目标水平转弯但下降，玛瑙x/z不变向上爬。ProportionalNav.compute在closing<0.5时返回当前速度方向，垂直起飞目标略低便永远没有倾转命令；FleetLaunchCourse只能混合收到的命令，不能凭空找到目标。直射命令未经内核重力/入射角补偿，MGS分频空档的FlightPublisher.hold又追随下坠速度，削弱连续升力。

## 不变量
- 目标观察分频不等于关闭每tick舵令；缓存必须绑定目标身份并有时效。
- 起飞负闭合与真正过靶分开。SurfacePass/MISSED和overshot先于fleet控制，不能借初始捕获复活。
- 仍只有FlightPublisher/FlightKernelWork推进速度，不能移除重力/增加第二套积分/调大近炸假装修复。
- 地形只读已加载世界高度；FakeLevel不查询、未知不当空气；最终接触与引爆仍走旧权威入口。
- 未知地形=有界隆起（已知最高/海面+24，斜率≤0.25），目标下滑线内让步；不得恢复无上限0.25爬升（FSL-1：2.5x下爬到y≥232后过靶入海）。速度相关仿真须套`WORLD_DEFAULT`。

## 无效试法
仅排除40tick抛投、添加无目标固定航向并测32组持续飞行 → 无锁不坠，但不能证明雷达命中。只加垂发过渡 → 输入仍是向上，过渡完成也不转向。不得重复把无锁飞行测试当有目标验收。

## 回归保护
`tools/ai/test_fleet_flight.py`：1296静态/144山坡与移动目标/32无锁；旧PN反例、未知地形、末段和MISSED。`test_fleet_guidance.py`：19项生产适配替身/分频接入。
以上不是Minecraft/VS/专服运行通过。真实游戏命中、山区局限和服务器耗时须按任务卡补证据。

## 复发记录
2026-10-16｜前轮遗漏雷达有目标和分频连续控制｜见第三轮任务卡。
2026-11-02｜未加载区块固定0.25爬升无上限，远航段爬到y=232+，末24格俯冲过靶入海｜[FSL-1](../../docs/ai/tasks/2026-11-02-fleet-sea-level.md)、`test_fleet_sea_level.py`。
2026-12-09｜机载SARH/ARH legacy弹复用MGS中段3 tick调度，空档hold仍按当前速度方向积分，取消转向后触发过靶清目标。RF观测正常不等于控制连续；原近炸补丁不能修复百米级脱靶。现先更新原runtime阶段，再对已有managed RF观测的纯雷达AAM逐tick控制，扫描/物理参数不改；fleet/刚体/IR及失测、冷落、哑弹、末段预算原门保留。`test_radar_motion_replay.py` 含真实PN/G/气动与10tick冷落，78项通过，旧调度同验收真实失败；附近参考点不是精确实飞还原。清目标前control_exit曾用于排错，用户反馈改善后已移除该临时探针，连续控制修复保留。见[任务证据](../../docs/ai/tasks/2026-12-09-vs-target-reacquisition.md)、[经验](../lessons/radar-player-vs-fuze-reacquire.md)。
