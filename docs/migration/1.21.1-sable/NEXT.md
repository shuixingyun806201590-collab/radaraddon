# 下一步任务

执行owner：本迁移任务 Codex。独立审查owner：待安排，未自行标记通过。构建负责人：本任务（当前原执行器离线；历史 API 编译已通过）。范围只限独立port分支。

1. 准备隔离JDK21/Python工具；不修改机器全局JAVA_HOME，不触碰现有游戏。锁定NeoForge/Create/Aeronautics/Sable/Companion artifact、SHA256和许可证；用真实Maven解析验证，不以网页可访问等同可构建。
2. 对基线差异做最小修复：复核release a7cda180 两处newBlockEntity及ce544479测试夹具；列出main 6独有提交与integration行为等价证据。不要直接merge整个release/main。保留本次固定基线，未来更新逐提交评估。
3. 增设独立最小NeoForge验证项目/源集，与生产迁移构建明确区分，连接真实Sable。先完成查询、UUID、pose往返、专用服，再选择生产适配边界。验证项目通过仍不代表Early Warning可运行。
4. 设计PhysicsBackend/BodyRef/空间类型契约：维度+UUID+加载代次、逻辑pose与渲染pose、不可用/未加载显式返回。名称为设计建议，未实现。不要把VsPhysics反射Object偷偷换壳为“完成”。
5. 逐一验证Sable物理事件注册、力/冲量单位、冻结/唤醒、创建/删除/序列化/拆分/嵌套；没有证据就标BLOCKED。
6. 按功能入口建立全量通道/存档schema清单，再迁移主通道与observer；补生产代码契约测试、真实双端场景。
7. 每日追加DAILY：基线/提交、实际完成、实际命令结果、未运行/原因、风险变更、次日最小任务。更新工程量而不作每日必有代码承诺。push后读回refs和计划文件。每日调度已由父任务配置，不重复建立。

下一次优先交付：恢复可用源码与构建通道，锁定完整运行依赖，新增注册的隔离 smoke-test mod 并验证专用服启动；历史真实 API 编译已通过，不重复安装 JDK 或把签名编译当作运行通过。

以下 D0 分段保留为历史记录，按时间以末尾成功记录为准；不作为当前阻塞描述。

D0后续状态：JDK21/Gradle已获授权隔离安装，校验与版本检查通过；六份POM已读。当前首要阻塞改为Gradle本地Unix socket初始化失败，见DAILY与evidence/gradle-loopback-failure.txt。probes/sable-api已提供真实签名试验，但未编译通过。先定位这一环境错误，再执行上面的依赖解析与运行切片；不要重复安装JDK或误报“仍缺Java”。

D0第二次后续：见[构建阻塞与受限验证](BUILD-BLOCKER.md)。JDK-only已复现AF_UNIX连接错误；独立IdentityApiProbe（真实artifact、四个身份/生命周期签名）javac通过。完整SableApiProbe/NeoForge构建仍未通过，两者不可混称。先由环境侧解决Selector支持或取得另一个已授权构建环境，再继续完整构建。

### 2026-10-27 D0 third verification: real NeoForge API compile PASS

- Both Selector providers passed with the bounded, process-only absent-path fallback described in BUILD-BLOCKER.md. No system configuration changed; explicit AF_UNIX remains failed.
- Real Gradle9.2.1 / ModDevGradle2.0.148 / JDK21.0.12.1 / MC1.21.1 / NeoForge21.1.228 completed artifact generation, mappings, patches and compilation. Sable2.0.6 and Companion1.6.0 common compileOnly artifacts resolved. BUILD SUCCESSFUL in 9m32s; two tasks executed. Full log: evidence/neoforge-api-compile-pass.txt.
- SableApiProbe compiled unchanged against actual APIs: containing sublevel/UUID, logical pose position transform, sublevel-aware distance, valid RigidBodyHandle and linear impulse call. No stub or production feature removal.
- This is a compile-only signature check, not a registered/playable mod or full runtime dependency resolution. Create/Aeronautics runtime, native physics, client/server startup, units/thread safety, nested coordinates, saves, radar-lock-missile and full production source remain NOT RUN.
- Next: resolve and lock the runtime graph, add an isolated registered NeoForge smoke-test mod and dedicated-server load check, then validate UUID/coordinate round trips before gameplay slices. Four months remains a target, not a completion guarantee.

### 2026-11-07 当前执行条件

- 原 MILUKUT 执行器经 environment attach 确认为 offline；既有任务仍为 2026-10-27 completed，没有并行新任务。
- 当前云工作区有 OpenJDK 21.0.13，但没有仓库 checkout；git ls-remote 无法取得私有仓库凭据。GitHub connector 可读写迁移分支文档，不等于命令行构建通道已可用。
- 本次仅校正验收/下一步并记录状态，未运行 Gradle、客户端、专用服、物理或存档测试。恢复原执行器，或建立可用的云源码与依赖通道后再推进运行切片。

### 2026-11-08 更新：有限源码通道已验证，工具链仍阻塞

- 已通过 GitHub connector 物化 probes/sable-api 全部 9 个文件，Git blob hash 全部匹配 28fe90e8；不需为这个有限快照配置新的 Git 凭据。全仓库 checkout 未建立。
- 两个真实 common jar 已从官方 Maven 下载并匹配历史固定 SHA-256，见 [本轮证据](evidence/cloud-source-check-2026-11-08.json)。运行时完整依赖仍待解析。
- 云端有 Java 21 runtime，但 javac 缺失；Gradle 9.2.1 官方下载返回 HTTP 503。下一步是完整隔离 JDK/Gradle 工具链，不重复把 Java runtime 检查当作 JDK 检查，不运行未校验二进制。
- 本轮没有 NeoForge 编译或运行通过；所有验收场景保留。

### 2026-11-09 更新：受限身份签名编译 PASS

- jdk.compiler 模块可用，新增 Bash runner 不依赖 javac 启动文件；四项真实身份/生命周期签名编译与 javap 检查通过。不能再以缺少 javac 文件断言编译器完全不存在；完整 JDK/toolchain 能力仍待验证。
- Gradle 9.2.1 官方下载及 SHA-256 校验通过；当前阻塞是 Gradle JVM 访问配置代理时 Network is unreachable，导致 ModDevGradle 插件解析失败，不是已发现代码编译错误或插件版本不存在。
- 下一步修通获准依赖访问与工具链后，执行完整 NeoForge 编译，再新增注册 smoke-test mod。所有原有验收场景保留，游戏运行和物理验收均未完成。

### 2026-11-10 更新：云端完整 API 编译 PASS，运行切片尚未开始

- 用当前平台提供的 HTTPS_PROXY 覆盖本次 Gradle 进程里过期的代理值后，ModDevGradle 2.0.148 解析恢复。没有关闭 TLS、修改网络安全设置或使用非官方镜像。
- 已在独立任务目录安装并校验官方 Temurin JDK 21.0.13+9，包含 javac/jar/ct.sym；真实身份探针 `javac --release 21` 通过。不再缺完整云端 JDK。
- 固定 c7b6ebb9 的探针 10 文件全部 Git blob hash 匹配。真实 MC1.21.1 / NeoForge21.1.228 / Sable2.0.6 / Companion1.6.0 完整 API 编译成功，2m46s、两项任务实际执行。它不等于生产源码迁移或游戏运行通过。
- 新增 Linux `probes/sable-api/compile.py`，显式指定 JDK、Gradle、缓存，可使用当前授权代理和已有 trust store，附离线参数/入口回归测试；不依赖写死的临时代理地址。
- 下一次优先：锁定 Sable/Companion NeoForge 运行包与 Create/Aeronautics 完整依赖图，在另一个隔离 smoke-test 项目注册 mod，再验证专用服启动、UUID 与坐标往返。不要把现有 compileOnly 项目直接称为已可运行。
- 原 MILUKUT 仍 offline；当前可继续在云端有限源码快照推进。全生产仓库构建、物理/玩法/存档验收均未完成。

### 2026-11-11 更新：独立 smoke 骨架已写，运行仍阻塞

- 新项目 [probes/sable-smoke](../../../probes/sable-smoke/README.md) 提供 @Mod、独立 mod ID、管理员只读 UUID/plot 坐标数值往返命令及 jar/JarJar 字节清点工具。未改生产源码；未配置 launch，不能称作已可启动。
- PASS：12 项清点工具测试、真实 Companion 1.6.0 清点、真实 Sable common 拒绝负例、Java 语法解析与 TOML 解析。语法检查不做符号分析，不是 API 编译。有限静态审查未发现当前骨架提交阻断，不是整阶段验收。
- FAILED/BLOCKED：真实 Gradle --offline compileJava 在 ModDevGradle 未缓存处失败，尚未进入 Java 编译。当前执行器缺失昨日完整 JDK/缓存，官方 Maven/Adoptium 又返回 HTTP 403。11/10 的 API 编译 PASS 保留为历史，不冒称今日或本项目通过。
- 下一步：恢复可用的已核验工具链/官方依赖通道；对 actual NeoForge/JarJar bytes 清点 SHA 与许可证并完成 Gradle 锁定，再编译 smoke 项目、增加全新隔离服务器运行目录。然后用已知 sublevel 做独立坐标 oracle 与 UUID 加载生命周期测试；Create/Aeronautics、客户端、物理与全部原验收项目仍保留。
