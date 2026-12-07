# 召唤AI触发天气发包崩溃

- owner/构建负责人：AI性能会话；独立分支fix/weather-fake-player-20261206，基线为实际海猴9f57f4326278。只改RegionalWeatherServer及专项/文档，不混入未验20km代码，不覆盖其他会话树。
- 用户日志16:31:27：RegionalWeatherServer.send:35 → SimpleChannel.isRemotePresent → NetworkHooks.getConnectionData → Connection.channel为null；tick:47导致集成服务器崩溃。崩溃报告crash-2026-12-06_16.31.28-server.txt。
- 根因已确认：天气广播只判断ServerPlayer，未排除无网络连接对象。TAOV的AiBoundFakePlayer继承Forge FakePlayer，参与世界玩家/VS观察者机制；具体崩溃接收者身份未由堆栈单独打印，不能把推断写成已记录实例。
- 修复：在isRemotePresent之前排除FakePlayer、空listener/connection/channel、已断开的连接；登录/换维/重生也通过同一门。无吞异常、无删除AI驾驶员、无禁用天气。
- 专项：tools/ai/test_weather_recipients.py，9项实际生产方法检查通过；去掉guard重现channel.attr空指针。覆盖假玩家、空/断开连接、正常真人及未安装频道的真人。
- 封存构建与部署：待完成。实机召唤/重进含AI世界、多人及天气正常同步待验。部署前核对正式包未被其他会话替换并确保游戏退出；保留原包，不操作存档。

- 首包62cbf135ea6e封存构建通过2m55s，SHA3D6319A3；替换前比对发现正式包更新为f88e45f80271/F1593815，已拒绝覆盖，首包不部署。已合入f88e45f80（Seat2修复及记录）再构建；天气生产方法不变，不重复专项。

- 最终源码eaa915bc4c7e，dirty=false，reobfJar/sealCores通过2m；SHA256 1ff0a3a674aa8c59bbc5c234be8d8a2cb028667af9d2942ef58ccffdfa673f4a。确认无MC进程且正式包仍F1593815后，已备份并部署海猴，替换后哈希一致；没有修改存档或其他整合包。实机召唤仍待验。
- 原包备份build/deployment-backups/20261206-weather-fake-player/early-warning-0.1.7.0-before.jar，清单manifest.json。deploy-log工具被未更新的TAOV2包缺少build.properties中断，故仅手动登记此次已核实的海猴部署，不标记其他目标。
- 假人后续性能依据：TAOV0.7.21 AiBoundFakePlayer.m_8119_没有super玩家tick；每拍寿命/归属查询、List.contains、位置更新及ServerChunkCache.move。不可将其直接描述为执行完整真人tick；优先取证外部玩家循环和区块移动开销。
