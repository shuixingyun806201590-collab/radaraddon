# 远景生成调速与近景覆盖

Codex combat-client。修改 GenerationPressure、AllocationWindow、FrameCostLog、DH 队列 Mixin 和插件、DhGroundNearCoverage。诊断边界见[经验](../../../工作经验/lessons/dh-pressure.md)。

- near_coverage_probe.py 259/259。视距 13 满载窗口 8 帧查询 2472 → 1048，覆盖所有 729 列，含卸载、替换、同对象高度变更、编译进度及漏事件复核。
- GenerationPressureTest.java 与生产 GenerationPressure 一起编译，主类 com.yourname.radaraddon.client.perf.GenerationPressureTest。传 15360 并从标准输入读取本轮 CSV，10 项断言通过。按整秒近似回放得到 792 个窗口，首次触发在 778 秒，30 个窗口上限 2 组，65 个窗口上限 1 组。回放无法还原窗口焦点、游戏界面和真实队列长度，不能当成实测收益。
- 临时测试用仓库 ProbeService 对海猴安装的 DH 2.4.5b WorldGenerationQueue 离线执行真实 Mixin 转换，确认注入成功。九线程各分配 2 MiB，连续两次生产分组器均准确统计九组。
- 实机待验。比较相似航线后段长帧、gc_n、heap_used_mb 和日志 AllocationWindow 分组、dhDeferrals，观察远景恢复及边缘交接。
- 8b219ab33 合入 8744be5e4 后以 0809e4d5963e 完成 reobfJar --offline 和 sealCores。海猴 06:31:47 正常退出，latest.log 第 17406 行确认所有维度已保存。旧包 ~/.codex/releases/0809e4d5963e/previous-9a789a52f314.jar.bak。新包 E2624C58 校验通过，另两包和专服未部署。联机使用相同整合版本，含 island_profile=3、limb_drive=15、craft_input=7。
