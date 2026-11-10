## 2026-10-27 update: process-only Selector compatibility verified

The original failure below is retained as historical evidence. The actual installed JDK src.zip confirms that PipeImpl.createListener catches an IOException from an AF_UNIX listener bind and falls back to TCP loopback; a later AF_UNIX connect failure does not take that fallback.

A bounded test set jdk.net.unixdomain.tmpdir to an ABSENT child of this authorized task directory, toolchains/absent-uds-fallback-probe. The directory was checked absent and never created. Both default WEPollSelectorProvider and WindowsSelectorProvider now pass Pipe.open and Selector.open (evidence/selector-fallback-*.txt). This is an implementation-dependent compatibility measure for this task, not an OS/AF_UNIX repair. The explicit AF_UNIX failure remains valid. No firewall, ACL, registry, global Java configuration or security policy changed.

probes/sable-api/compile.ps1 accepts explicit local tool/cache paths and the absent socket directory, applies JAVA_TOOL_OPTIONS only to its process/children, and restores previous environment values in finally. Do not persist this option globally. If the path starts existing or the JDK implementation changes, revalidate rather than deleting it automatically.

# D0 构建阻塞定位与受限验证

## 可复现结论

环境：Windows NT 10.0.26200.0（Java报Windows11），Temurin21.0.12.1+1-LTS，Gradle9.2.1，ModDevGradle2.0.148。JDK与Gradle均已官方SHA256校验。

Gradle尚未执行插件/依赖解析即失败。JDK-only diagnostics/SelectorProbe.java 不依赖Gradle/Minecraft/Sable：Pipe.open通过；默认WEPollSelectorProvider的Selector.open失败。改为JDK内置WindowsSelectorProvider仍同样失败。随JDK源码显示两个Selector都构造AF_UNIX Pipe；普通Pipe使用另一条路径。

diagnostics/UnixSocketProbe.java进一步证明：在专属短ASCII路径bind成功，返回地址与请求地址相同，connect在UnixDomainSockets.connect0抛Invalid argument。原生socket文件清理也报告“系统无法访问此文件”。因此故障层已定位到此执行环境的Windows/JDK AF_UNIX连接，而非Gradle配置、NeoForge插件或Sable API。具体是OS/JDK缺陷、文件系统行为还是执行环境约束，尚不能断言。没有修改防火墙、系统网络、ACL或安全权限。

证据：evidence/selector-default.txt、selector-windows.txt、socket-explicit.txt。最初socket诊断的finally清理异常遮住connect异常，已修正诊断代码并重测，保留了原始失败。

## Gradle版本依据

- 官方MC1.21.1 ModDevGradle MDK当前build.gradle用2.0.148，wrapper为9.2.1：本试验按这一配对选择，并非声称9.2.1是最低要求。
- ModDevGradle官方README列兼容Gradle8.8（示例版本较旧）；当前插件源码仓库wrapper为8.14.5。精确发布2.0.148的完整上下限尚未单独验证，不能把README一行变成所有版本保证。
- 9.2.1不是必需；后续可采用官方8.14.5配对复核。但本次已用零Gradle的JDK代码复现同一错误，因此没有再下载Gradle版本盲试。
- 来源：https://github.com/NeoForgeMDKs/MDK-1.21.1-ModDevGradle ，https://github.com/neoforged/ModDevGradle 。SelectorProvider切换机制见Java21官方API文档。

## 已通过的受限编译

官方Maven两个真实jar下载后与各自.sha256一致，锁定值见evidence/verified-api-artifacts.json。diagnostics/compile-identity.ps1重新核对hash，再javac编译IdentityApiProbe，javap检视真实接口调用：SubLevelAccess.getUniqueId/getName，PhysicsPipelineBody.getRuntimeId/isRemoved。

这仅确认四个方法的真实二进制签名。没有Minecraft替身；也没有编译含MC Level/Vec3的SableApiProbe，没有Gradle依赖解析、NeoForge变换/映射、游戏启动或物理实测。不能称完成骨架或迁移。

## 下一步与用户动作

不需要用户安装更多模组或修改安全设置。可继续只读检查JDK/Windows官方已知问题，或由执行环境维护者用本最小复现确认AF_UNIX支持。如果此主机仍无法提供正常Selector，需可运行JDK21/Gradle的另一构建环境；使用同一提交与校验后的工具链。未授权新环境/远程执行时不自行转移仓库或凭证。

现有数据/主线/部署不受影响。后续第一验收仍是完整compileJava成功，再做真实客户端/专用服切片。

### 2026-10-27 D0 third verification: real NeoForge API compile PASS

- Both Selector providers passed with the bounded, process-only absent-path fallback described in BUILD-BLOCKER.md. No system configuration changed; explicit AF_UNIX remains failed.
- Real Gradle9.2.1 / ModDevGradle2.0.148 / JDK21.0.12.1 / MC1.21.1 / NeoForge21.1.228 completed artifact generation, mappings, patches and compilation. Sable2.0.6 and Companion1.6.0 common compileOnly artifacts resolved. BUILD SUCCESSFUL in 9m32s; two tasks executed. Full log: evidence/neoforge-api-compile-pass.txt.
- SableApiProbe compiled unchanged against actual APIs: containing sublevel/UUID, logical pose position transform, sublevel-aware distance, valid RigidBodyHandle and linear impulse call. No stub or production feature removal.
- This is a compile-only signature check, not a registered/playable mod or full runtime dependency resolution. Create/Aeronautics runtime, native physics, client/server startup, units/thread safety, nested coordinates, saves, radar-lock-missile and full production source remain NOT RUN.
- Next: resolve and lock the runtime graph, add an isolated registered NeoForge smoke-test mod and dedicated-server load check, then validate UUID/coordinate round trips before gameplay slices. Four months remains a target, not a completion guarantee.

### 2026-11-10 云端代理与完整 JDK 阻塞已解除

- 原因分开验证：继承的 GRADLE_OPTS 指向失效代理，当前平台 HTTPS_PROXY 是另一地址。仅给 Gradle 传当前授权代理属性后插件解析成功，随后明确报找不到完整 Java 21 toolchain。不是插件版本不存在，也不是 Sable 源码编译错误。
- 按已有安装授权从官方 Adoptium 下载 Temurin21.0.13+9，校验官方 SHA-256 后解压到任务目录；javac/jar/ct.sym 均存在，`javac --release 21` 身份探针 PASS。未改系统默认 Java 或游戏配置。
- 用平台既有 Java trust store 保持正常证书校验。真实 NeoForge API compileJava：`BUILD SUCCESSFUL in 2m 46s`，两任务执行。完整流程包含 Minecraft 下载、映射、补丁、重编译以及实际 Sable/Companion 签名编译，没有 stub。
- 已用真实 Gradle daemon 的属性断言验证 CLI 代理设置覆盖陈旧 GRADLE_OPTS。Linux runner 同时绑定 Gradle JVM 与编译工具链，不会只检查一个 javac 却让 Gradle自动挑另一个 JDK。
- 证据见 [cloud-build-2026-11-10.json](evidence/cloud-build-2026-11-10.json)、[完整编译日志](evidence/cloud-neoforge-compile-2026-11-10.txt)、[runner 验证](evidence/cloud-runner-check-2026-11-10.txt)。日志仅将工作区路径和临时代理端口替换为占位符，原始日志 SHA-256 单独记录。
- 仍未运行：注册 smoke-test mod、完整 NeoForge Sable/Create/Aeronautics 运行依赖图、客户端/专用服、真实物理、UUID/坐标往返、性能、玩法和存档。Windows AF_UNIX 历史问题没有在本轮修复或复验。
