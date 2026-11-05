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
