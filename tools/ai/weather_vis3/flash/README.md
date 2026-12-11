# WX-VIS-3：远处闪电引起全景亮度跳变

冻结基线：`integrate-20261014@d9bae296ad9dbe427f21bc34760e2275e1f64f1d`。这是一条已在生产入口复现的亮度泄漏路径；没有用户录屏或游戏日志，不把它写成用户全部现象的唯一原因。

## 确认的路径与最小改动

旧 `StormWeatherVisual.prepare` 对距离不超过 6000m 的强闪直接执行 `ClientLevel.setSkyFlashTime(2)`，没有当前视点实际云下或对应雷暴覆盖的条件。已亲自用 JDK17 `javap` 读取本轮恢复的官方 MC1.20.1 字节码：`LightTexture.updateLightTexture` 在该值为正时把天空照明因子设为 1，`ClientLevel.getSkyColor` 也根据它混入闪光色。它会影响整幅场景的天空和 lightmap，不是只照亮闪电附近。

现在新增 `StormSkyFlashCoverage`，只允许**渲染相机处在实际雷暴云下、与闪源属于连续强雷暴覆盖、水平距离不超过 2000m、事件年龄在 0–0.9 秒**时注入原版短闪。使用当前相机而非玩家眼位，因为这一数值作用于渲染视图；音频仍沿上轮玩家位置规则，未修改。每个 game tick 和脉冲峰值的原门控保留，不根据渲染帧率续命，也不清除或缩短原版已存在的更强闪光。

`StormWeatherVisual` 的 bolt 剔除/绘制、前缀遮挡请求和 thunder offer 不变，`storm_light.glsl` 不变。它本来已按采样点到闪源的距离进行局部云内散射（约2.45km外为零），和全局 sky 值是不同路径。远处的闪电及其附近云体仍可发光，只是不再替几公里外的视点抬高整幅画面的照明。

原版 `LightningBolt.tick` 确实也写 sky 值，但官方 `LIGHTNING_BOLT` 的基础 trackingRange 为16，`ChunkMap` 乘16得到256格，再受服务器缩放和视距约束。它不是本轮自定义6km注入；没有证据支持修改其本来近程的落雷表现，因此没有新增 Mixin 或改伤害/火灾/声音。其他模组或服务器扩大原版跟踪距离不在此证明范围。字节码身份、摘录和复现命令见 [reference/artifact.json](reference/artifact.json) 与 `inspect_vanilla.py`。

## 实跑与旧源反例

[summary.json](evidence/summary.json) 汇总两个生产 blob、回归和不变量。

- 真实 MC1.20.1 / JDK17 API 编译通过；行为阶段仍明确控制世界、相机、Forge入口、音频设备和既有云柱服务边界，没有把这些边界称作真实游戏运行。
- 原 `WeatherAudioChecks.java` 的 **8条视觉断言**逐字不变并执行通过；通过上轮同样的有效覆盖夹具提供新增前置条件。
- 新增 **21个场景**通过；连原视觉入口共22次执行、85条观测断言。覆盖1500m/2000m正例、2000.25m/4km负例、无云/缺纹理、云内/云上、晴区/断开的雷暴、相机与玩家分离、每tick上限、已有强原版闪、停用、切世界、重载和非法输入。
- 精确 d9 旧生产源先在真实 API 和行为阶段编译成功，再在 **12个目标行为**失败；正例和原8断言仍通过。新 helper 作为两侧共同编译依赖供独立边界测试使用，但旧 `prepare` 没有调用它；旧源未被修改。[当前结果](evidence/current/results.json) / [旧源结果](evidence/baseline/results.json)。
- 另用真实 authored shape（SHA256 `af5cd13bf0408f6b8e69f2d849fd9c17ce9ca5be508e2af8c7b2f9de62cfb803`）和实际生产天气场、云柱、区域门控运行 `prepare`，**4条检查通过**：真实云下近场保留短闪，相同位置云上不闪，shape清除后不闪。tick1390的正例是源XZ `(-500119.62890625,-256774.658203125)`、相机高度64，仅搜索一个候选即找到。这避免只用人为允许的云柱夹具证明“没有把全部近闪静音”。[真实近场结果](evidence/real-column/results.json)。

远处先按2km拒绝，不触发新云柱或区域采样；合法近场含事件0.9秒内风移，最多6次区域采样，复用现有103次密度上限/同tick眼位缓存。没有新资源、逐帧IO、块加载或GPU回读；不能据此宣称用户硬件FPS不变。

## 复跑

从仓库根目录，提供实际JDK17和MC/LWJGL类路径：

```sh
python3 tools/ai/weather_vis3/flash/run.py --java <jdk17>/bin/java --client-classpath <classpath.txt> --output <current-output>
python3 tools/ai/weather_vis3/flash/run.py --java <jdk17>/bin/java --client-classpath <classpath.txt> --baseline <frozen-d9-source-root> --output <baseline-output>
python3 tools/ai/weather_vis3/flash/real_column.py --java <jdk17>/bin/java --client-classpath <classpath.txt> --shape <authored-shape128.rgba8> --output <real-column-output>
python3 tools/ai/weather_vis3/flash/inspect_vanilla.py --javap <jdk17>/bin/javap --client-jar <mapped-official-client.jar> --output <reference-output>
```

本组不启动 Minecraft、Forge事件总线或BSL，不验证实际观感/曝光。生产 `CumulusRenderer` 已有 shader pack 所有权门控，本轮未改。整包构建/封存/部署由根任务如实记录；本轮包装器在下载Gradle时已被Java网络访问阻塞，尚未进入Gradle/Forge/reobf/seal阶段，不能把本组编译记作发行构建成功。
