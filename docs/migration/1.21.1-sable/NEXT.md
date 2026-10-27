# 下一步任务

执行owner：本迁移任务 Codex。独立审查owner：待安排，未自行标记通过。构建负责人：本任务（当前JDK阻塞）。范围只限独立port分支。

1. 准备隔离JDK21/Python工具；不修改机器全局JAVA_HOME，不触碰现有游戏。锁定NeoForge/Create/Aeronautics/Sable/Companion artifact、SHA256和许可证；用真实Maven解析验证，不以网页可访问等同可构建。
2. 对基线差异做最小修复：复核release a7cda180 两处newBlockEntity及ce544479测试夹具；列出main 6独有提交与integration行为等价证据。不要直接merge整个release/main。保留本次固定基线，未来更新逐提交评估。
3. 增设独立最小NeoForge验证项目/源集，与生产迁移构建明确区分，连接真实Sable。先完成查询、UUID、pose往返、专用服，再选择生产适配边界。验证项目通过仍不代表Early Warning可运行。
4. 设计PhysicsBackend/BodyRef/空间类型契约：维度+UUID+加载代次、逻辑pose与渲染pose、不可用/未加载显式返回。名称为设计建议，未实现。不要把VsPhysics反射Object偷偷换壳为“完成”。
5. 逐一验证Sable物理事件注册、力/冲量单位、冻结/唤醒、创建/删除/序列化/拆分/嵌套；没有证据就标BLOCKED。
6. 按功能入口建立全量通道/存档schema清单，再迁移主通道与observer；补生产代码契约测试、真实双端场景。
7. 每日追加DAILY：基线/提交、实际完成、实际命令结果、未运行/原因、风险变更、次日最小任务。更新工程量而不作每日必有代码承诺。push后读回refs和计划文件。每日调度已由父任务配置，不重复建立。

下一次优先交付：可解析依赖锁定文件 + JDK环境证据 + 真实API最小编译结果（若失败保存首个错误），而非批量改包名。

D0后续状态：JDK21/Gradle已获授权隔离安装，校验与版本检查通过；六份POM已读。当前首要阻塞改为Gradle本地Unix socket初始化失败，见DAILY与evidence/gradle-loopback-failure.txt。probes/sable-api已提供真实签名试验，但未编译通过。先定位这一环境错误，再执行上面的依赖解析与运行切片；不要重复安装JDK或误报“仍缺Java”。

D0第二次后续：见[构建阻塞与受限验证](BUILD-BLOCKER.md)。JDK-only已复现AF_UNIX连接错误；独立IdentityApiProbe（真实artifact、四个身份/生命周期签名）javac通过。完整SableApiProbe/NeoForge构建仍未通过，两者不可混称。先由环境侧解决Selector支持或取得另一个已授权构建环境，再继续完整构建。

### 2026-10-27 D0 third verification: real NeoForge API compile PASS

- Both Selector providers passed with the bounded, process-only absent-path fallback described in BUILD-BLOCKER.md. No system configuration changed; explicit AF_UNIX remains failed.
- Real Gradle9.2.1 / ModDevGradle2.0.148 / JDK21.0.12.1 / MC1.21.1 / NeoForge21.1.228 completed artifact generation, mappings, patches and compilation. Sable2.0.6 and Companion1.6.0 common compileOnly artifacts resolved. BUILD SUCCESSFUL in 9m32s; two tasks executed. Full log: evidence/neoforge-api-compile-pass.txt.
- SableApiProbe compiled unchanged against actual APIs: containing sublevel/UUID, logical pose position transform, sublevel-aware distance, valid RigidBodyHandle and linear impulse call. No stub or production feature removal.
- This is a compile-only signature check, not a registered/playable mod or full runtime dependency resolution. Create/Aeronautics runtime, native physics, client/server startup, units/thread safety, nested coordinates, saves, radar-lock-missile and full production source remain NOT RUN.
- Next: resolve and lock the runtime graph, add an isolated registered NeoForge smoke-test mod and dedicated-server load check, then validate UUID/coordinate round trips before gameplay slices. Four months remains a target, not a completion guarantee.
