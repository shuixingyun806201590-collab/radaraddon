# 城镇、道路记录读取

Owner Codex，2026-12-14。海猴 4f09c029c188，2026-12-13-1.log.gz 第 7862–8082 行，16.595 s tick 前 6 次采样在 CampaignRoadJournal.load；全日志 20/29 次采样位于此方法。23:19:41 起出现物理积压，不能据此推断整个停顿都花在同一方法。残骸计数为零。独立的 DH ownership upload GL 1282 三次未处理。

f417dede4 在校验上限后预分配双索引，分 4096 条大端读取，保留老格式与单次加载。加入 [JournalLoad]，耗时含等待写入、注册表和解压，超过 50 ms 或至少一万条时输出。无存档迁移。独立 reobfJar 和 sealCores、ZIP、类检查通过；urban a0554bfee 已纳入，不并发覆盖另一会话部署。

运行 python tools/ai/check_journal_load.py fastutil-8.5.9.jar 指定的zone文件列表。JOURNAL_JAVA 可指定游戏 JRE。以 4f09c029c188 和工作树解码段交替运行五轮，比较两个索引每条数据，注册表查找替换为同一确定性映射。合成 v1/v2 各六组覆盖 0、4095、4096、4097、重复键、负坐标等。存档只读。

|文件|记录|原中位 ms|新中位 ms|
|---|---:|---:|---:|
|108|370623|762.38|20.60|
|112|195231|22.69|10.50|
|116|189377|87.22|9.46|
|120|141920|700.43|6.80|

合计 897151 条，四项中位数之和 1572.72 → 47.36 ms。非整服 TPS。test_campaign_city_rerun.py 旧测试替身缺 CampaignCityFarWork、CampaignCityPonds 等，未能编译，未删除断言。需要实机确认 [JournalLoad] 和 [TickStall]。
