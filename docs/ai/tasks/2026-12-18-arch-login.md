# 海猴进档断连

guard-50，fix-arch-login-20261218，基于实装 ca28c4d724dc。日志 05:49:20 和 05:49:52 两次在 integrated server PlayerLoggedInEvent 触发 Architectury 9.2.14 NetworkManagerImpl.sendSyncPacket:193。FriendlyByteBuf 写入空 ResourceLocation，随后 Couldn't place player in world 和无效玩家数据。latest.log 5871–5972、11789–11890。无存档损坏证据，不清空玩家数据。

注册日志 107 个 C2S 均有合法 ID。字节码为普通 HashMap，四路 put 未同步，发送前按 keySet 转数组。空 key、size 偏大都能使编码器写到 null，未能由事后日志判定来源。限定目标 class SHA-256，写入与发送取快照使用同一张表的锁，按实际遍历保留全部非空 ID 与顺序，数量异常记录警告。格式/协议不变，不替换 Architectury 文件。

回放用 tools/ai/ArchitecturyLoginChecks.java 与同目录 arch-login-check.json。JDK 17，启用断言与 --add-opens java.base/java.util=ALL-UNNAMED，类路径包含成品、隔离测试目录、LaunchWrapper、实装 Architectury 与 Mojmap 编译依赖，参数为日志提取的每行一个 C2S ID。用真实 Mixin 插件与转换器，隔离原编码方法和注入点，去掉 Forge 初始化并把写入方法名映射回 Mojmap。两种故障均可复现，修复保留 107 个频道和顺序，8 线程写入 4000 个频道并发编码通过。隔离启动会有 LaunchWrapper 引导警告，未实机加载世界。

06:01 海猴本机 0089549c0429 / 9A72ADA1。reobfJar、sealCores、成品回放与覆盖前后 74/74 均通过，备份后缀 .ca28c4d724dc.previous。未动玩家数据及原依赖。
