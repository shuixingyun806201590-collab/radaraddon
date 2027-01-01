# 巨型履带破洞与分片垮塌

- 负责人 cannon1230，源码工作树 D:/CodexBuilds/cannon1230，基线 bf66784ec2b4，交付分支 integrate-cannon-1230。
- 288f6755ebe0 修站立随车乘员、履带绘制和缓存。8a1bba202f39 接巨型逐列清障、承重、切块、残片实体与客户端网格。交付提交 8a1bba202f39，只交离线演示和成品 3200FED9，未启动或替换游戏，未改服务端。
- 沿用既有通道。双端均须有新增实体 `radaraddon:falling_structure`。不改已有方块和存档键。残片保存 Origin、Impact、Rel、Index、Palette、Age、LandTick、LandTime。出生快照与首次接地时间同步，不逐帧发姿态。

## 验收范围

1. 站立在本车甲板或舱内的乘员受保护，车头、车尾和底部外侧仍碾压。对照 TrackCrushServiceTest、TrackRowWatchTest。光影闭合网格和普通轮件动静态分流见 boxes.txt、compare.txt。退出与资源清理见 cache.txt。
2. 物理线程只入队。巨型履带法向速度至少 0.08 m/s，推进时易碎件放宽至 0.05 m/s。普通档仍为大于 0.5 m/s。巨型受阻列不补速，邻列可拆，超过厚度限制的建筑先取一层。原整根延伸只留连续树干。真实方块标签核对见 breach-tags.txt。旧基线 0.10 m/s 无候选，新版击碎目标（before-after.txt）。
3. 主线程在实际拆掉人工建筑后入队，首波 2–4 tick，后续 4–6 tick，最多追踪 4 级。半径 8，沿实心墙柱向下延伸探基。只读已加载格，碰到未知边界或搜索封顶保守放弃。拆前重新校验保护和船体，按格记 CampaignScars，内部静默置空，再通知外表面。保护格、方块实体、自然地形不进入残片。
4. 全服共用 4096 个待检种子，每 tick 最多 48 个作业、4096 次扫描读取、3 片、256 格。达到 24 个活跃残片时暂停新切块。少于 6 格只碎裂，每片最多 144 格、32 个接地样本。残片不接船体物理，不掉战利品，落地停留 8 tick 后清理。只留短时碎屑，不在战区铺永久方块。
5. 客户端至多缓存 32 份残片网格，实体离开、切世界、退服与资源重载释放。每 tick 至多 160 颗粒子和 6 次音效。网格、双端确定性轨迹及预算见 StructureCacheTest、StructureFallSimTest、StructureScheduleTest、StructureScanTest。离线 144 种状态的同步往返和存档写出见 wire.txt。

## 交付证据和待验

- D:/CodexBuilds/cannon-delivery/collapse-0101 内的 gradle.log、tests.txt、jar-check.txt、changed-files.txt、diff-stat.txt。compileJava、test、reobfJar --offline 含 sealCores。132 suites {'tests': 554, 'skipped': 0, 'failures': 0, 'errors': 0}。履带离线检查普通 157/157、巨型 163/163。
- 演示运行 TrackCrushScan、TrackCrushPlan、StructureSchedule、StructureScan 与 StructureFallSim。生产类重放 production.json 与 demo.json 相同。0.10 m/s 压碎半砖，49 格墙倾倒，有支撑的 24 格保留。第二组 4 格碎裂，26 格与 135 格分批下落。collapse.mp4 为静音 1/3 速可视化，车辆、场景、粉尘与碎屑仅用于演示。
- 用户要求保持现有游戏运行。尚需隔离实车检验车舱、舱外、转弯、斜擦和山坡，观察保护区、重进存档、光影与实际音画，记录 Spark 线程与帧耗。离线提交量不能代替实机帧率。
