# 滑翔重弹验证证据

基线 `integrate-20261014@698a09f9b48e6289a0c4898f91147442056d80f3`，美术 merge `abf7766f`，候选为本目录所在源码提交。JDK Temurin 17.0.21+9 / Python 3.12 / Linux。这里没有游戏运行结果。

## 生产逻辑与渲染

```bash
JAVA_HOME=/workspace/java-tools/jdk-17.0.21+9 python tools/ai/test_fab_umpk.py \
  --baseline 698a09f9 \
  --render-classpath /workspace/fab-umpk-build/full-classpath.txt \
  --report /workspace/fab-umpk-validation/umpk-final.json
```

退出 0；报告 [umpk-final.json](umpk-final.json)，原始输出 `umpk-final.log.gz`。

- 69843 次生产 Java 断言，含逐 tick 数值门；不是 69843 个独立场景。
- 编译真实 HeavyBombEntity / BombAero / BombBallistics / JdamGpsSteer / EarthpenetratorbombtrailProcedure 和新增三个类；Minecraft 世界、碰撞、注册及外部服务用测试替身。旧三型 × GPS 开关六条轨迹逐 tick 位置/速度 IEEE 位模式 SHA256 与基线相同。
- 88 个资产门：两型号每 0.05 秒采样，独立评价原 GLTF 层级与转换后 Sam 层级，核对姿态、铰点、坐标转换和纹理字节。11 个变异均被断言杀死；旧枚举运行新型号门失败，新枚举通过。
- `--render-classpath` 额外编译真实 SamNode/SamTrack，使用真实 Forge PoseStack、Axis、JOML 和记录顶点的 VertexConsumer；16 帧逐顶点对照通过。没有运行 Minecraft、GPU 或资源加载器，不能据此宣称实机渲染通过。
- 九条射程回放以真实实体 tick 接线、平地 y=63、无目标、无风、无地形碰撞替身测量；六条 GPS 到点回放用终点高度平面插值，理想误差 <0.000001 格，不是游戏命中精度。能量门允许显式 Euler 每拍 `0.5*G²` 的离散余量。

## 回归

[regressions.json](regressions.json) 保留 23 项退出码；每项原始输出见同名 `.log.gz`。16 通过；7 失败均重跑原基线，错误签名逐条相同（路径归一化）。

- `test_bomb_ballistics.py`：3 个断言仍要求旧终速/抛投射程，与基线已改的游戏尺度不符。
- `test_munition_client_fx.py`：替身/编译清单缺 ServerClock、ServerVel、deadlystrike。
- `test_munition_final_runtime.py`：替身缺 guidance.ir。
- `test_munition_g2_core.py`、`test_munition_g4_core.py`、`test_munition_kernel.py`：替身缺 deadlystrike/guidance。
- `test_munition_spatial_index.py`：替身缺 campaign。

初版重弹 tick 的条件写法还触发过旧 BombBallistics 的源码结构断言；最终改为明确的旧分支后，此新增失败消失，当前只剩基线相同的 3 个数值失败。未修改这些旧测试规避断言。

## 临时 ForgeGradle 类路径编译

临时工程 `/workspace/fab-umpk-build`，配置留作 `build.gradle.example` / `settings.gradle.example`：Gradle 8.1.1、ForgeGradle 6.0.54、official 1.20.1、Forge 47.2.0。`writeClasspath --no-daemon` 成功，仅表示空临时工程取得映射依赖。

另加 Modrinth 的 Create 0.5.1.j、CBC 5.8.2、VS 2.3.0-beta.10、GeckoLib 4.7.4，并展开内置 JarJar 依赖。132 个实际 jar 的文件名、大小及 SHA256 在 [classpath-manifest.json](classpath-manifest.json)。这不是仓库完整 libs：CBC 非 edited 版，TAOV/CBCMS 等仍缺失。

实际对照脚本 `compile_compare.py.txt` 保存本轮绝对路径与完整参数；将其中 root/base/cp/out/JDK 路径换成本机位置即可重放。命令核心为：

```text
javac --release 17 -encoding UTF-8 -proc:none -implicit:none -Xmaxerrs 10000
  -cp <真实 Forge + 第三方 jar 类路径> -sourcepath <各树>/src/main/java
  -d <各自临时输出> <compile-comparison.json 中 sources 的显式清单>
```

基线只跳过不存在的三个新类，候选显式编译全部 11 类。[compile-comparison.json](compile-comparison.json)：基线与候选退出均为 1，各 493 错，错误文件/消息/次数完全相同；全部错误落在 28 个未改依赖源文件，改动类 0 错，新增错误 0。两份完整日志以 `.gz` 留存。

`poison_compile.py.txt` 在临时副本给 11 类各插入未定义符号，真实类路径编译全部命中，见 [poison-compile.json](poison-compile.json) 及日志；探针未写回仓库，证明未因依赖失败漏检查改动类。

**本轮没有完整 reobfJar/sealCores 成功结论，没有构建可部署 jar，没有部署。** 实机 GPS 绑定、VS 离架碰撞、多人时钟与 GPU 外观按测试清单 G 节待验。
