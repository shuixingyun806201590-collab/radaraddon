# 完整构建前提复核（2026-12-10）

结论：当前仍不能产出真实、可部署的 reobf/seal 包。旧 full-build.txt 的两次失败保留，不改写为通过。此次没有重跑 Gradle 构建、下载分发包、修改依赖/密钥/生产文件或部署。

## 网络状态更新

使用 Python urllib.request 经现有环境代理做 HEAD，官方 Gradle 8.1.1 分发地址经公开重定向返回 HTTP 200、Content-Length 124643981；官方 LWJGL STB 地址也返回 200。两者均未读取响应体。详细脱敏元数据见 head-results.json。旧 Java wrapper 的 Network unreachable 不能据此扩大为所有下载路径永久不可达；网络并非此刻唯一或不可解决的阻塞。

## 独立硬缺失

1. 当前目录是稀疏快照，缺少主入口 RadarAddonMod.java、META-INF/mods.toml、AI 蓝图 index.txt 和 tools/seal/SealJar.java；它不能作为完整模组项目直接构建。完整源码可按准确 GitHub 提交另行恢复，但仍不能解除下面依赖和封存前提。
2. build.gradle 明确引用的 17 个本地依赖均不在项目 libs/。整个本会话工作区只找到 DH 3.2.0-b 的同名 jar。尤其 createbigcannons-5.8.3edited.jar、TAOV 0.7.2-all、VS 本地接口 jar 不能无证据换成其他发布版或临时 stub。
3. 项目/标准用户 gradle.properties 未配置 ewSealKeyFile；常见 Gradle 项目环境变量和 JVM 选项中也未发现该属性。没有读取或输出密钥内容。build.gradle 的 sealCores 明确在缺少该属性/文件时拒绝出可部署包；不能生成替代密钥、跳过 seal 或改 PRESENT 来伪造通过。
4. 构建指定 Java 17 toolchain；当前标准 JVM 目录只见 Java 21。此项通常可补齐，但不能解决前述缺失。

## 缺少的项目 libs 输入

```text
DistantHorizons-3.2.0-b-1.20.1-fabric-forge.jar
The Adventure of Valkyrien-Skies Forge-1.20.1-0.7.2-all.jar
_backup_vs23_valkyrienskies-120-2.3.0-beta.10.jar
cbcmoreshells-0.2.23.jar
cc-tweaked-1.20.1-forge-1.115.0.jar
controlcraft-2.24.13.jar
create-1.20.1-0.5.1.j.jar
createbigcannons-5.8.3edited.jar
embeddium-0.3.31+mc1.20.1.jar
flywheel-forge-1.20.1-0.6.11-13.jar
geckolib-forge-1.20.1-4.7.jar
jei-1.20.1-forge-15.3.0.4.jar
luaj-3.0.2.jar
polymorph-forge-0.49.3+1.20.1.jar
voicechat-forge-1.20.1-2.6.11.jar
vs-api-ship-stub.jar
vs-core-api-2.3.jar
```

实际文件存在性、来源文件 SHA256 见 prerequisites.json。公共库下载、Gradle 代理配置与源码恢复有正规可行路径；当前没有 pinned patched 依赖与配置好的既有封存输入，继续下载约119MiB Gradle 包不会使完整发布构建可完成。

本记录只反映当前环境可见前提，不宣称远端仓库不存在所需源码，也不宣称用户本机缺少这些文件。完整构建/封存/部署及实机画面仍待拥有正确依赖和封存配置的环境。
