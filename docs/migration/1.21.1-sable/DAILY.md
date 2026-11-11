# 每日记录

## 2026-10-27 — D0 审计与计划

- 基线 integrate-20261014@1b30ba26e4fa826d6dfe56c902b44a606cc9692f；独立克隆radaraddon-port，分支port/1.21.1-sable。
- 已完成：远程main/integration/release核实；tip差异、全量Java规模和候选耦合统计；重点阅读物理/船坞/网络/测试代码；官方Sable/Companion接口核实；工期、矩阵、验收和下一步落盘。
- 统计脚本运行成功：4362文件、585517文本段、VS候选766；输出CSV/JSON，属于静态盘点验证。
- git状态初始干净；没有修改游戏源码、既有工作树、部署jar、存档、主线。
- 环境验证 FAIL：radaraddon-port/gradlew.bat --version 输出 JAVA_HOME is not set and no java command could be found in PATH。未进行compileJava/reobfJar/NeoForge编译。
- BLOCKED：当前执行环境没有找到可调用JDK/Python，工程libs本地jar未随源码提供；首轮Maven POM web读取失败，不能据此断言artifact不存在。
- Java只读复核：JAVA_HOME为空，项目gradle.properties未指定工具链路径；检查Program Files下Java/Eclipse Adoptium/Microsoft/Zulu、用户.jdks、.gradle/jdks、官方.minecraft/runtime、PrismLauncher/java、PollyMC/java及Local/Programs，未找到java.exe。这不是对整机任意自定义目录的穷尽证明。下一次需提供可用JDK21路径；若需新安装，另行确认，今天没有安装或修改全局环境。
- 辅助验证PASS：inventory总计与summary一致，迁移Markdown内部链接均存在，git diff --check通过。这不替代Python workspace.py或游戏构建。
- NOT_RUN：272个历史测试脚本、客户端、专用服、性能、真实Sable物理、存档/回放兼容、workspace.py check（Python不可调用）。
- 无权限/自动审批拒绝。沙箱网络不可直连GitHub，获工具升级执行后独立clone/fetch成功。第一次全量克隆已中止；没有不确定的远程写操作。
- 后续：解决隔离工具链和依赖解析；按NEXT执行。推送/读回结果将在最终交付记录提交SHA，不能预记PASS。
- 用户追加四个月问题：已在README记录为争取目标、非硬保证；两周技术试验用更小真实API切片验证吞吐，第5/10工作日重新估算，不删功能冒充全量。

### D0 后续：获授权隔离工具链与真实API试验

- 用户批准独立JDK21安装后，安装官方Adoptium Temurin21.0.12.1+1与官方Gradle9.2.1，均先核对SHA256；java/javac版本命令成功。只写任务toolchains目录及专属临时目录，未改全局Java/游戏配置。URL与hash见evidence/toolchain-check.json。
- 六份官方Maven POM读取HTTP200，JSON摘要与原文已保存；许可证与物理控制/加载票API映射补充到DEPENDENCIES。元数据检查不等于依赖解析。
- 新增probes/sable-api独立签名试验：MC/NeoForge真实映射，Sable/Companion真实compileOnly依赖；没有stub，不纳入生产源码，无可玩mod产物。
- compileJava尝试FAIL/BLOCKED：Gradle9.2.1启动连接出现Unable to establish loopback connection，根异常UnixDomainSockets.connect0 Invalid argument: connect。未到Java编译与依赖解析阶段。
- 已试常规--no-daemon、清空org.gradle.jvmargs、短java.io.tmpdir；查随JDK源码后再试精确jdk.net.unixdomain.tmpdir属性，仍同一失败。没有权限拒绝；根因未确认，不改防火墙或全局网络，不重复无证据试法。代表堆栈evidence/gradle-loopback-failure.txt。
- 下一步：单独复现JDK Selector/Pipe与Unix socket，定位Windows执行环境问题；若需另一执行环境，保持相同源码与校验后工具链。依赖解析、compileJava、客户端/专用服启动均未通过。

### D0 第二次后续：阻塞缩小与受限编译PASS

- JDK-only最小复现：普通Pipe PASS；默认及Windows两个Selector均FAIL；显式短ASCII地址AF_UNIX bind成功但connect报Invalid argument。故障独立于Gradle/NeoForge/Sable，底层具体原因仍待环境维护者核实，见BUILD-BLOCKER.md。
- 两个真实官方Sable/Companion jar已下载并按官方.sha256校验；IdentityApiProbe经javac编译、javap检视PASS。只覆盖UUID/name/runtimeID/isRemoved四个二进制签名，不覆盖MC坐标/施力、NeoForge构建或运行。
- 提供可重复的compile-identity.ps1；没有安装stub、修改系统网络或关闭安全控制。官方MDK当前9.2.1/插件2.0.148配对已核实；插件仓库8.14.5为后续候选，并非把版本变化当AF_UNIX修复。

### 2026-10-27 D0 third verification: real NeoForge API compile PASS

- Both Selector providers passed with the bounded, process-only absent-path fallback described in BUILD-BLOCKER.md. No system configuration changed; explicit AF_UNIX remains failed.
- Real Gradle9.2.1 / ModDevGradle2.0.148 / JDK21.0.12.1 / MC1.21.1 / NeoForge21.1.228 completed artifact generation, mappings, patches and compilation. Sable2.0.6 and Companion1.6.0 common compileOnly artifacts resolved. BUILD SUCCESSFUL in 9m32s; two tasks executed. Full log: evidence/neoforge-api-compile-pass.txt.
- SableApiProbe compiled unchanged against actual APIs: containing sublevel/UUID, logical pose position transform, sublevel-aware distance, valid RigidBodyHandle and linear impulse call. No stub or production feature removal.
- This is a compile-only signature check, not a registered/playable mod or full runtime dependency resolution. Create/Aeronautics runtime, native physics, client/server startup, units/thread safety, nested coordinates, saves, radar-lock-missile and full production source remain NOT RUN.
- Next: resolve and lock the runtime graph, add an isolated registered NeoForge smoke-test mod and dedicated-server load check, then validate UUID/coordinate round trips before gameplay slices. Four months remains a target, not a completion guarantee.

- Reproducible compile.ps1 runner verification: BUILD SUCCESSFUL in 56s, two tasks UP-TO-DATE; this validates the runner, not a second fresh compilation. See evidence/runner-check-pass.txt.

## 2026-11-07 — 文档纠偏与执行环境复核

- 执行 owner：迁移任务 Codex；本次文件范围仅 ACCEPTANCE.md、NEXT.md、DAILY.md。基线 port/1.21.1-sable@32b72fa64ab4101d4e2dc38c7f36a8b5e6b73677，写入前核对未变化；既有工程任务仍 completed，无新并行执行。
- 已完成：读回历史真实 NeoForge compileJava 日志，确认 2026-10-27 BUILD SUCCESSFUL in 9m32s；修正验收表“Java缺失”的旧描述。M1 完整运行依赖锁定仍 BLOCKED，所有原验收场景保留。
- 环境检查：MILUKUT attach 返回 unavailable/offline；当前云工作区 java -version PASS，OpenJDK 21.0.13。没有仓库 checkout；git ls-remote 返回无法读取 GitHub Username，未建立私有仓库命令行访问。没有修改凭据、安全设置或重试绕过限制。
- 本次通过 GitHub connector 更新独立迁移分支文档；无游戏代码变更，不构建或部署游戏 jar。文档内容检查覆盖验收场景保留、状态区分和本次修改的相对链接；不冒充全仓库 workspace.py 检查。
- NOT_RUN：Gradle/依赖解析、客户端、专用服、真实物理、UUID/坐标往返、性能和存档测试。历史编译 PASS 不是今日复测。
- 下一步：恢复原执行器，或建立可用的云源码与依赖通道；锁定完整运行依赖，再注册隔离 smoke-test mod、运行专用服与 UUID/坐标往返。没有合并主线、强推、部署或打开真实存档。

## 2026-11-08 — 云端源码物化与真实依赖校验

- 执行 owner：迁移任务 Codex；基线 port/1.21.1-sable@28fe90e898394a71f4198d1d928a77f30209680b。既有工程任务仍 completed，无并行新执行。本次远程修改仅 DAILY.md、NEXT.md 和 evidence/cloud-source-check-2026-11-08.json。
- PASS：通过已授权 GitHub connector 将 probes/sable-api 的全部 9 个文件物化到隔离云目录，逐文件重算 Git blob SHA-1，与固定提交全部一致；未导出或配置凭据。这是有限源码快照，不是全仓库 checkout，不能再把该探针的源码获取称为阻塞。
- PASS：从官方 Maven 下载 Sable 2.0.6 与 Companion 1.6.0 的 common jar，SHA-256 与已有 compile-identity.ps1 固定值一致。此项证明字节身份和下载可用，不等于完整运行依赖解析或编译。
- 环境复核：MILUKUT 目录状态 offline；云端 java -version 为 21.0.13，但 javac 不在 PATH，/usr/lib/jvm 也未找到。诊断编译尝试在启动编译器前退出 127，不能把 Java runtime 可用写成完整 JDK 已就绪。
- BLOCKED：未安装 Gradle；官方 services.gradle.org 和 downloads.gradle.org 的 9.2.1 分发链接均转到 GitHub release 下载，返回 HTTP 503。未使用非官方镜像，未运行未经校验的工具二进制，未改变全局设置。
- NOT_RUN：NeoForge compileJava、完整运行依赖解析、注册模组、专用服/客户端、UUID/坐标往返、真实物理、玩法与存档测试。历史 2026-10-27 编译 PASS 保留，不代表本轮复测。
- 下一步：取得完整隔离 JDK 21 和校验后的 Gradle 9.2.1，继续已物化的真实 API 探针，再新增注册 smoke-test mod。原验收场景不变，无游戏代码、主线合并、强推、部署或真实存档操作。

## 2026-11-09 — 云端真实身份探针通过，Gradle 进入依赖解析

- 执行 owner：迁移任务 Codex；基线 port/1.21.1-sable@83b5ac60。既有任务仍 completed，无并行新执行；MILUKUT offline。
- PASS：重新核验隔离探针原有 9 个文件 Git blob hash，与固定源码全部一致；两个官方 common jar 的 SHA-256 与历史固定值一致。
- 更正：缺少 javac 启动文件不等于没有编译器。云端 Java 21.0.13 包含 jdk.compiler / jdk.jdeps，可通过模块入口运行 javac / javap。新增 diagnostics/compile-identity.sh；真实 UUID、名称、runtime ID、removed 四项签名编译与字节码检查 PASS，无 stub。见 [实际输出](evidence/cloud-identity-pass-2026-11-09.txt)。此环境 --release 21 不可用，脚本明确使用当前 Java 21 的 source/target，不冒充完整 JDK 验收。
- PASS：bash 语法检查、正常执行 exit 0、错误参数 exit 2；损坏 jar hash 检查 exit 1，且在创建输出目录前拒绝。独立审查未安排，不自行标记审查通过。
- PASS：官方 Gradle 9.2.1 下载恢复，按官方 .sha256 校验为 72f44c9f8ebcb1af43838f45ee5c4aa9c5444898b3468ab3f4af7b6076c5bc3f，启动成功。昨日 HTTP 503 不再是当前阻塞。
- BLOCKED：实际 compileJava 在 ModDevGradle 2.0.148 插件解析阶段退出 1；--info 显示 JVM 到配置代理的 Network is unreachable。获准网络执行重试同样失败；curl 可读取官方插件 marker POM，故不能断言插件版本不存在。未改变网络安全配置。
- NOT_RUN：NeoForge Java 编译、完整运行依赖、注册模组、客户端/专用服、UUID/坐标运行测试、物理/玩法/存档。受限身份探针 PASS 不能代替完整探针或运行验收。
- 本次仅辅助脚本、README 与迁移文档/证据，无游戏代码、主线合并、强推、部署或真实存档操作。全仓库 workspace.py 未运行，因为只有有限源码快照。
- 下一步：解决 Gradle JVM 的获准依赖访问通道并核实完整 JDK 工具链能力，再推进真实 NeoForge compileJava 与隔离注册模组。

## 2026-11-10 — 云端完整 API 编译恢复与 Linux runner

- 执行 owner：迁移任务 Codex；本轮基线 port/1.21.1-sable@c7b6ebb96ce5eda1891e3d85e7b9c9fd7cd115b2。既有工程任务 completed，无并行新执行；MILUKUT offline。范围限 probes/sable-api 辅助 runner/测试/README 及迁移文档证据，不动生产源码。
- PASS：固定基线探针 10 文件全部 Git blob SHA-1 匹配；Gradle 实际解析的两个 Sable/Companion jar 与历史固定 SHA-256 一致。
- 已定位并解除昨日网络阻塞：旧 GRADLE_OPTS 代理地址失效；仅向 Gradle 传平台当前 HTTPS_PROXY 后插件解析成功。真实 daemon 属性断言确认 CLI 覆盖旧属性。使用已有授权 trust store，未绕过 TLS 或改变系统网络/权限。
- PASS：按已有授权在任务目录安装官方 Temurin21.0.13+9，SHA-256 校验后执行；完整 javac/jar/ct.sym 与 javac --release 21 身份编译通过。之前精简系统 JDK 的 toolchain 缺口已补齐，不改系统默认 Java。
- PASS：真实 MC1.21.1 / NeoForge21.1.228 / ModDevGradle2.0.148 / Sable2.0.6 / Companion1.6.0 compileJava，BUILD SUCCESSFUL in 2m46s，2 tasks executed。包含 Minecraft artifact 生成、映射、补丁、重编译和实际 API 编译，无 stub；这是今日运行，不是历史日志。
- 新增 compile.py：显式固定 Gradle JVM 和编译 JDK，可选当前环境代理/已有 trust store，独立缓存；只执行 compileJava，不启动游戏。11 项离线单元测试 PASS，缺完整 JDK 时 exit 2 且未创建缓存；独立代码审查的两个问题已修复，最终 11 项由审查者复跑 PASS。审查范围仅 runner/测试，不代表整阶段验收。
- Runner 初验 4s、两任务 UP-TO-DATE，单独记录不冒充 fresh build；最终版离线验证 5s，主动移除本次生成的 probe class 后 compileJava 实际执行、Minecraft artifacts UP-TO-DATE。最终源码未改变探针 Java 逻辑。
- 证据：[构建摘要与校验](evidence/cloud-build-2026-11-10.json)、[完整编译日志](evidence/cloud-neoforge-compile-2026-11-10.txt)、[runner/负例测试](evidence/cloud-runner-check-2026-11-10.txt)。仅隐藏工作区路径和临时代理端口；保留原始日志 hash。
- NOT_RUN：完整运行依赖图、注册模组、专用服/客户端、UUID/坐标往返、物理/玩法/性能/存档和生产源码编译。全仓库 workspace.py 未运行，只有有限源码快照。没有主线合并、强推、部署或真实存档操作。
- 下一步：锁定运行依赖，再创建独立注册 smoke-test 项目与专用服测试，不能把 compileOnly 项目当作已可玩。原验收场景全部保留；发布后另读回远程 refs 和文件，未预记推送通过。

## 2026-11-11 — 独立 smoke 骨架与运行包清点工具

- 执行 owner：本迁移任务 Codex；基线 port/1.21.1-sable@c78fee38a9a1915a597977932370e34340ad9adc。既有工程任务 01a17b04-7650-73e1-ad36-c398185b40c8 为 completed，无本地并行 Gradle。14 个基线文本文件通过 Git blob SHA-1 比对。范围限 probes/sable-smoke、迁移文档/证据与既有任务卡。
- 已实现：独立 mod 注册源码、精确版本元数据、权限等级 2 的只读 plot 查询命令；固定一次 UUID 和 detached Pose3d 做数值正逆变换。没找到加载的 sublevel 时输出 NOT_RUN。UUID lookup/lifecycle、坐标语义正确性和线程契约均不据此认定通过。无 launch 配置，不启动/部署或打开已有存档。
- 依赖审计：官方固定源码把 Companion/Veil/Rapier 标为 JarJar；Create/Flywheel 在 Sable 元数据中为 optional CLIENT。新增 runtime-candidates.json，状态 UNRESOLVED，正式平台包/嵌套 hash 保留未知。没有从完整迁移范围删去 Create/Aeronautics。官方 refs/commits API 补证并纠正历史 commit/tree 对象类型混淆。
- PASS：运行 jar/JarJar 清点工具 12 项离线 ZIP 夹具测试；真实 Companion 1.6.0 根 mod 元数据及 SHA-256 清点；实际 Sable common 2.0.6 拒作 sable runtime 的负例 exit 2。检查不执行 jar，结果为 INSPECTED_NOT_RESOLVED，不是依赖锁定或真实性证明。
- PASS：真实 JDK JavacTask.parse 语法检查、TOML 解析、已有 compile.py 11 项测试。语法检查没有 Java 符号分析。真实 Companion javap 核实查询、UUID、Pose3d 复制构造与正逆变换签名。有限独立静态审查已做，报告措辞问题已修正；不标整阶段审查或编译通过。
- FAILED：Gradle 9.2.1 的实际 --offline compileJava 尝试，4s/exit 1，ModDevGradle 2.0.148 不在当前缓存，未进入 Java 编译。当前任务工作区只有 11/9 Gradle/common jar，11/10 完整 JDK/依赖缓存不存在；不能凭旧任务路径当作现有环境。
- BLOCKED：本次官方 Maven/Adoptium 请求均 HTTP 403；获准网络执行仍相同，Maven 返回 Cloudflare 1010。没有换身份、关闭 TLS、改安全设置或走镜像绕过。既有 GitHub connector 可读回源码与提交，不等于 artifact 下载通道正常。
- 证据：[摘要](evidence/cloud-smoke-2026-11-11.json)、[工具/语法/负例](evidence/cloud-smoke-checks-2026-11-11.txt)、[Gradle 失败](evidence/cloud-smoke-gradle-2026-11-11.txt)。日志仅隐去任务工作区路径，原始 hash 单列。
- NOT_RUN：smoke Java API 编译、完整运行图、实际命令、专用服/客户端、真实 UUID 生命周期/坐标 oracle、native 物理、性能/玩法/存档和生产构建。完整仓库 workspace.py 未运行，当前仅有限快照；新文件/相对链接另做局部检查，不冒称全仓库检查。
- 下一步：恢复获准工具链和官方 artifact 访问，锁定真实运行闭包，再编译并在全新隔离测试世界启动。禁止主线合并、强推、部署和真实存档操作；远程提交后单独读回核对，不预记发布成功。
