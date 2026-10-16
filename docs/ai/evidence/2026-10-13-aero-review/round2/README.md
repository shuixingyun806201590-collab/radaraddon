# 第二轮：3e72ee4 / 7dcc2be

2026-10-13，GPT独立复查；[当前结论/修改指示](../../../tasks/archive/2026-10-13-missile-aero-gpt-review.md)。没有修改游戏源码，未提交、推送或部署。本轮开始/测试结束HEAD相同，源码无工作区修改。

## 环境与复现

工作目录：`C:/Users/ZhuanZ（无密码）/Projects/radaraddon`。Python为Codex bundled Python；JAVA_HOME指向 `%TEMP%/radar-review-jdk17/jdk-17.0.20.1+1`，PYTHONUTF8=1。

依次执行：

```text
python tools/ai/probe_flight_kernel.py
python tools/ai/probe_aero_acceptance.py --repo . --jdk <JAVA_HOME>
python docs/ai/evidence/2026-10-13-aero-review/round2/trace_pre_evade.py
gradlew.bat compileJava --offline
python tools/ai/workspace.py check
```

前两项exit 0，第三项exit 1（规避前发生接触），Gradle exit 1（启动loopback连接失败）；workspace前后均通过。[整理后的检查](workspace-check.txt)。

## 证据文件

- [原气动输出](probe.txt)、[Publisher/Gate替身](acceptance.txt)：原断言通过，不代表完整场景有效。
- [仅观测输出](probe-instrumented.txt)：未改原有断言，所以仍打印ALL PASSED；观测显示每一条轨迹都在规避前进入命中范围。
- [加入审查断言](pre-evade-assertion.txt)：相同轨迹和公式，新增前置接触断言失败。复现脚本保存在同目录。
- [API与轨迹摘要](api-and-probe-check.txt)、[高度方法字节码片段](height-bytecode.txt)。
- [构建输出](compileJava.txt)：尚未进入Java源码编译。
- [第一轮任务卡快照](round1-task.txt)：保存历史，最新结论看当前任务卡。

## Minecraft API证据来源

通过Mojang官方 `https://piston-meta.mojang.com/mc/game/version_manifest_v2.json` 找到1.20.1元数据，下载server_mappings和server；[原始下载URL及SHA1](api-source-metadata.json)。两文件校验通过；大体积jar/映射仅保留在 `%TEMP%/radar-review-3e72ee4`，不加入项目。

官方映射将Level映射为cmm、ChunkAccess为ddx、LevelChunkSection为dej、Heightmap.Types为dhk$a。LevelChunkSection映射中有getStates/getFluidState/maybeHas，无getFluids；[可读API索引](https://mappings.dev/1.20.1/net/minecraft/world/level/chunk/LevelChunkSection.html)作辅助核对。

从下载的server.jar解出 `META-INF/versions/` 内部服务端jar，使用JDK17 `javap -c -p -classpath server-inner.jar cmm` 和 `ddx`。保留getHeight对应方法：Level在区块高度后+1，ChunkAccess在Heightmap值后-1。该证据来自原版1.20.1字节码，未启动游戏。

尝试访问Forge 47.2.0 sources被HTTP 403拒绝，不作已读取证据。项目的完整Forge编译仍需恢复环境后执行；源码中不存在给LevelChunkSection增加getFluids的实现。

## 验收边界

本轮没有重新执行未变化的kernel/G2/G3/G4测试，不借用第一轮数字冒充新结果。替身通过不覆盖所有发射入口、VS变换、真实区块形状、专服或渲染。A11未交、A10无采样、实机未验，不能报告总体优化完成。
