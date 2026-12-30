# 守军出车、空投结算与甲板索敌

guard-50 · D:/CodexBuilds/flow1228 · fix-siege-lift-1230 · 基线 b24db78343c4。清单 290/290。仅离线验证，未覆盖。

- 守军从既定出生点走地面构建，开新局清三项槽位记录。旧清单只迁移仍在机上的装甲。实体化仍要求观察距离、加载、场地和预算就绪。
- 只过滤本架运输机，保留其他船体、真实玩家、地形净空与边界校验。水平 24 格，每件货物每 100 刻最多一次拒投信息。挂起上限取 3600 战役刻。见[回执与甲板识别](../../../工作经验/lessons/2026-12-30-siege-lift.md)。
- 地面敌车可识别无队伍玩家。创造开关联动听觉、刷新、载具及竞技场。对地飞机和直升机保留敌船优先，对无归属高甲板上的步行玩家走世界坐标。
- compileJava --offline 通过。build/siege30 下 compile-final.log、SiegeLiftChecks.txt（39）、LiftChecks.txt（2137）、ArmorDropChecks.txt（360 方位）、Guard.txt（模拟城市数据和外围场址，实际守军生成及交接）、ground.txt（58）、entry.txt（21）。
- build/dropzone30/fixture.py 的落区模拟 119 项，build/airdeck30/test_air_deck.py 的甲板模拟 66 项。旧入座测试缺稀疏签出的替身，临时从 HEAD 取回并补齐新接口，build/siege30/seated/result.txt 通过 6/6 变异。以上均非实机。
- 实机待验新旧两场状态、真实装配与拦截，非战役无队伍指令车，创造开关 0→1→0，以及高台步行和入座切换。没有改动存档格式或协议。
