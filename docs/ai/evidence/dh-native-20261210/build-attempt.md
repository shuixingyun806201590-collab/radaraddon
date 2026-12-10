# 2026-12-10 完整构建尝试

工作副本：`radaraddon-dh-native-20261210`，隔离稀疏源码；基线 `integrate-20261014@4f1098cbe0bb630d0b32b144108753b67ea4880d`。

## 实际命令与结果

```text
bash gradlew reobfJar --offline
exit=1
```

首次尝试发现当前稀疏副本缺 Gradle wrapper jar，报 `ClassNotFoundException: org.gradle.wrapper.GradleWrapperMain`。随后从既有工作区复制 wrapper 与脚本，并逐个与冻结 GitHub blob 校验一致。

补齐 wrapper 后再次执行同一命令：

```text
Downloading https://services.gradle.org/distributions/gradle-8.1.1-bin.zip
Exception in thread "main" java.net.SocketException: Network is unreachable
  at org.gradle.wrapper.Install.forceFetch(...)
  at org.gradle.wrapper.GradleWrapperMain.main(...)
```

宿主没有项目所需 Gradle 8.1.1 离线分发；wrapper 的 bootstrap 下载不受 Gradle 后续 `--offline` 依赖解析开关替代。因此构建止于启动阶段，没有进入项目 Java 编译、reobf 或 sealCores。

另外，隔离副本没有 `build.gradle` 声明的完整本地 libs/ 和既有封存配置，只有专项使用的真实 MC/DH jar 位于独立测试环境。源码稀疏副本也不是可发行整仓。不能把专项 javac 结果代替完整构建。

## 状态

- 完整 `reobfJar --offline`：**尝试失败，环境阻塞**。
- `sealCores`：**未执行**。
- 可部署发行 jar：**未产生**。
- Windows 海猴/TAOV2/2.3c 目录：当前环境不可达，**未覆盖、未启动游戏、未部署**。
- 专项真实 MC/DH API 编译与生产行为测试：分开记录于 `tools/ai/dh_native_poi/`。

后续应在完整项目及既有密钥环境完成规定构建，核对协议 15 和封存产物，再按任务卡做真实城市/据点、多人和帧时间验收；不要使用本工作区稀疏 Git 根提交作为发布祖先。
