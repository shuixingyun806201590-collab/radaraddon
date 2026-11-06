# 战役游戏端代码离线类型检查

- 场景：云端会话没有 Forge 工具链，不构建游戏 jar；城/路/铁路的纯算法有离线检查，但游戏端（`campaign/*.java`）多张卡只写了"未构建"。
- 证据（CITY-31，11-05）：用 Mojang 映射的服务端 jar 做类型检查，查出两处已经入库、构建必失败的错误：
  - `CampaignCityBuild.prepare`：外层 `int r`，CITY-21 §11（68458d04）又写了 `for (int[] r : …)`（Java 不许同名）；
  - `CampaignRoadTest`：调 `CampaignCityWork.write` 少了 CITY-15 加的参数。
  两处在离线检查、替身测试里都看不出来，只有编译能发现。
- 做法：
  - 类路径：映射过的服务端 jar（`mapped.jar`，art 用官方映射重映射 `server.jar` 得到）加 `libs/*.jar`（fastutil、brigadier、datafixerupper、gson…）。
  - `javac -proc:none -implicit:none -Xmaxerrs 400000 -sourcepath src/main/java <改过的文件>`：依赖顺着 sourcepath 拉进来，Forge、VS、Create、CBC、TAOV 找不到会报几万条错。
  - 只看改过的文件里的报错，并滤掉缺 Forge 和别的模组造成的那些（`SubscribeEvent`、`TickEvent`、`LevelEvent`、`getPersistentData`、Forge 补丁方法 `Explosion.getPosition`、`javax.annotation`、`valkyrien`、`simibubi`、`rbasamoyai`、`taov`）。剩下的就是真错。
- 局限：
  - 缺失类型参与的表达式查不到（类型成了错误类型）；Forge 事件签名、Mixin 不查；
  - 不能代替真构建，报告里写"类型检查过（缺 Forge）"，不写"编译通过"。
- 替身测试（`test_campaign_*`）也会烂：签名改了、新类没加进文件表、规则改了断言没改。改 `campaign/` 游戏端时顺手跑 `test_campaign_city_*`、`test_campaign_road_runtime`（`VILLAGE_TEST_CLASSPATH` 指向 fastutil jar）。变异的替换文本过期时要断言"变异确实改了代码"，否则会悄悄变成没改。
