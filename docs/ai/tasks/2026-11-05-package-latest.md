# 11-05 最新整合发行构建与海猴替换

- Owner本会话GPT；工作树D:/5-package-20261021；分支release/0.1.5.4-20261105。用户要求构建，之后在已告知游戏运行的情况下明确要求“直接覆盖就行”。另一玩家异步粒子日志仅分析，不据此改代码。
- 从原发行b57645746合入GitHub整合fbfdaad1b，合并2e5d2c3ea。解决3处冲突：build.gradle采用当前上游0.1.5.4（海猴也已是此版），deploy-log合并保留两边历史，经验索引取最新结构并保留本会话CBC修复链接；保留此前Flak修补。不覆盖D:/5或其他工作树的未提交修改。
- 首轮完整构建失败1m11s：CampaignCityBuild.java:199在prepare中重复声明变量r，1个真实Java错误，D:/5-package-20261105-build.log。只将airportBanks遍历变量改名bank，不改逻辑，源码c473821f720bc29ebebd4ec93edd70e61f8bcc31。
- 修正后reobfJar --offline+sealCores完整通过3m28s、31蓝图，D:/5-package-20261105-fixed-build.log。这是旧代码编译失败/新代码编译通过证据，不是新增城市行为验证。108编译警告未掩盖。
- 本轮4专项通过：test_ai_fox2_launch、test_ir_vehicle_capture、test_special_bombs、test_cluster_sub_ops；D:/5-package-20261105-tests.json及对应日志。Flak编译字段链接守卫通过，D:/5-package-20261105-flak-linkage.log。覆盖最新红外/特殊弹增量，不声称整合全量验收。源任务卡旧结果不计本轮新证据；真实游戏、完整资源审计和旧测试缺口仍待验。
- 产物build/release-candidates/0.1.5.4-c473821f7/early-warning-0.1.5.4.jar，83,773,558 bytes；SHA256 745A697ACE7694B08699592F12AF346091971125B974A657704AACA4ADF6AC80。版本0.1.5.4、commitc473821f720b、dirty=false；全ZIP CRC、三封存/无原文Work、mods.toml/Manifest版本一致均通过；同目录manifest.json/SHA256SUMS.txt/deployment.json。
- 当前协议main376、radionet4、track6、ext13（其余见manifest）；联机所有端应同包重启。最新包包含整合至fbfdaad1b的特殊弹、红外和电台/城市等更新；没有声称各新玩法已游戏通过。
- 海猴原包F993B753121C8556F51737D894AB5ABDCEA569C0F4BFE0691F802490F5857F2D，来源647e346c9ed4。已备份海猴radaraddon-backups/20261105-191519/early-warning-0.1.5.4.jar；同目录atomic-old.jar也是原包且hash一致。
- 使用同卷暂存文件核对hash后File.Replace原子替换，2026-11-05 19:15:49+08:00完成；安装hash一致、mods仅一份本模组。首个File.Replace以PowerShell空参数传backup被.NET拒绝，原包未变；改显式备份路径后成功。最初检测游戏PID21420，实际成功替换前再次查询已无游戏进程；未结束/启动任何游戏进程。
- 配置、存档、训练及录像未动。专服未同步；用户重启加载新包后运行待验。回退全退后恢复上述F993备份，保持mods单一版本。


## 同日第二轮：a1c99984d 最新整合（21:12）

- 用户再次授权拉最新、打包并覆盖海猴；Owner/工作树/分支不变。clean树从8fc92ade3快进合入origin/integrate-20261014@a1c99984df5dc16b0704e3b28f7b690e191d430a，无冲突、没有本轮生产代码另改。前轮城市变量修复已由上游eef10f0b3保留。
- 本轮增量含AI FOX-2发射后热源搜索/简化跟踪（仍保留反制）、CITY-26游戏内修正/规划v33、RW-3b僚机进场与背负电台，其他既有功能保留。不把之前需要预捕获的旧验收当本轮行为目标；以最新AI卡为准。
- 完整reobfJar --offline/sealCores成功3m5s、31蓝图；D:/5-package-20261105-r2-build.log，108警告，无编译错误。0.1.5.4、commit=a1c99984df5d、dirty=false；ZIP全CRC、三封存/无Work原文、mods.toml/Manifest版本一致通过。
- 六组本轮专项最终全部通过/补跑通过：AI FOX2、载具IR捕获、背负电台、radio_r1、r6_wingman、r6_sim。D:/5-package-20261105-r2-tests.json及r2-test_*.py.log。后三项初跑在变异阶段因Python强制UTF8读取Java系统GBK输出失败，保留初始失败；PYTHONUTF8=0按本机编码完整重跑通过，含行为变异，见r2-native-test_*.py.log。没有修改测试判据或生产代码来绕过。编译/离线行为不等于实机，未重跑所有城市与全部资源审计；既有运行/测试缺口保留。
- 产物build/release-candidates/0.1.5.4-a1c99984d/early-warning-0.1.5.4.jar，83,845,584 bytes；SHA256 4376033CD300E40BD895E3AE4A86EA905AAC1211C51BDA9CA0992523499883BF。目录内manifest.json/SHA256SUMS.txt/deployment.json。
- 原包745A697ACE7694B08699592F12AF346091971125B974A657704AACA4ADF6AC80已核验备份海猴radaraddon-backups/20261105-211208/early-warning-0.1.5.4.jar，同目录atomic-old.jar亦hash一致。
- 2026-11-05 21:12:09+08:00核对旧包未被并发修改、核对暂存hash后原子替换海猴mods包；安装hash一致、mods仅一份本模组；替换时无游戏进程，未杀/启动进程。
- 配置/存档/训练/录像未动。主376、radionet4、track6、ext13等以manifest为准；所有端同包重启。专服未同步，用户重启后实际效果待验；回退全退后恢复上述745A备份。


## 同日第三轮：7e73575d3 集束/燃烧显示和起重机修复（23:26）

- 用户再次授权拉最新并打包覆盖；Owner/工作树/分支不变。clean树快进合入origin/integrate-20261014@7e73575d32a2335faeeb408ec83e621d07585e97，无冲突、无本轮生产代码另改，版本0.1.5.4。保留前轮FOX2/电台/城市及城市编译修复。
- 增量：集束子弹改为逻辑飞行接触后起爆、燃烧弹原火焰球显示恢复；RIG-7起重机分部照明/法线/吊钩探测、变幅伸缩忽略悬挂货、塔机滑轮绳显示等修复。未改其他会话工作。
- 完整reobfJar --offline/sealCores通过2m34s、31蓝图；D:/5-package-20261105-r3-build.log。108警告，无编译错误；版本/commit7e73575d32a2/dirty=false、ZIP全CRC、三封存/无原文Work、mods.toml/Manifest一致通过。
- 五组专项均通过：test_cluster_sub_ops（68生产调度/接触断言及旧码高空提前炸反例）、test_crane_lift（90）、test_crane_rig_fixes（38）、test_crane_rig_lift（43）、test_napalm_fx（旧终端通用HE与缺失半球两项行为反例）。D:/5-package-20261105-r3-tests.json及r3-test_*.py.log。实机渲染/VS接触、起重机操作和联机仍待验，旧测试缺口未重新审计，不冒充全量通过。
- 产物build/release-candidates/0.1.5.4-7e73575d3/early-warning-0.1.5.4.jar，83,862,682 bytes；SHA256 B1F679B17D47F3C153683F8BC95C2B9148FFCACCA64834B1B5992AC2446A94B5；同目录manifest/SHA256SUMS/deployment.json。
- 2026-11-05 23:26:58+08:00核对旧包未被并发修改和暂存hash后，原子替换海猴mods包；安装hash一致、mods仅一份本模组，替换时无游戏进程。
- 旧4376033CD300E40BD895E3AE4A86EA905AAC1211C51BDA9CA0992523499883BF已核验备份海猴radaraddon-backups/20261105-232657/early-warning-0.1.5.4.jar，同目录atomic-old.jar亦一致。未强杀/启动进程，配置/存档/训练/录像未动。回退全退后恢复该旧包。
- 主376/radionet4/track6/ext13等不变，联机所有端同包重启；专服未同步，游戏效果运行待验。
