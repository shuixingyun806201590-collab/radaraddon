# 依赖与 API 矩阵

核实日期2026-10-27。页面列出平台/版本只代表存在候选发布，尚不等于精确jar可解析或与本项目兼容。未来锁定文件必须记录版本、来源URL、SHA256、许可证、双端用途和实测结果。不要复制引擎或Aeronautics资源。

## D0 后续：官方POM已读回，构建仍阻塞

此前web读取Maven失败已由直接官方HTTPS文本请求补证：evidence/maven-pom-checks.json及六份原始POM均记录HTTP200。Sable/Companion metadata分别列release 2.0.6 / 1.6.0。这是元数据可获取证据，尚非jar下载校验、Gradle依赖解析或兼容性结论。

建议第一编译切片固定 NeoForge 21.1.228、Sable common 2.0.6、Companion common 1.6.0；与Sable源码所用版本一致。完整运行切片另核实NeoForge21.1.247（Aeronautics当前源码采用）、Create6.0.10-280、Flywheel1.0.6、Ponder1.0.82、Registrate MC1.21-1.3.0+67、Veil4.3.2。两个NeoForge版本的POM都已读取；不能未测就认定可互换。

Sable NeoForge2.0.6的POM包含Companion [1.6.0,)、Veil4.3.2、Create6.0.10-280、Ponder1.0.82+mc1.21.1、Flywheel1.0.6、Registrate与sable-sable_rapier-1.21.1:2.0.6。common编译包不等于完整NeoForge/原生物理运行包。

Create POM包含多项第三方依赖与版本区间，下一步须检查Gradle module metadata/variant、optional/scope及官方开发配置，不能把POM每项直接当整合包必装。Aeronautics gradle.properties源码核实为1.3.2、NeoForge21.1.247、sable_version=2.0.4-37、运行范围[2.0.0,3.0.0)；该构建坐标与Sable正式release不同，尚不锁定为可下载发行包。

许可证已读官方LICENSE：Sable PolyForm Shield1.0.0；Companion MIT；Create/Aeronautics代码MIT、各自指定assets目录ARR；NeoForge POM列LGPL2.1。仅外部引用，未复制引擎或资源。

### TAOV / ControlCraft能力映射补证

- 唯一持杆/交还/超时/队伍/蓝图池：现有业务契约保留，Sable没有已核实的等价TAOV高层AI接口，需自有控制器和身份账本。
- 物理tick：已读BlockEntitySubLevelActor.sable$physicsTick(ServerSubLevel,RigidBodyHandle,double)及SablePrePhysicsTickEvent，timeStep以秒计；事件注册与跨线程命令桥待验证。
- 冲量/后坐力：已读RigidBodyHandle.of、isValid、applyLinearImpulse、applyTorqueImpulse、applyLinearAndAngularImpulse；速度读取提供全局m/s与rad/s。源码注释中冲量/力单位表述存在歧义，必须沿实现和真实量测核对，不能直接搬VS比例。
- 加载生命周期：ServerSubLevelContainer提供getAllSubLevels、addForceLoadTicket/removeForceLoadTicket、带SubLevelRemovalReason的removeSubLevel；UUID加载票需要所有者和回收测试。
- 船坞/蓝图恢复、冻结/唤醒、TAOV舵面/发动机控制、ControlCraft连接图：尚未核实完整替代，保持BLOCKED，不用删除功能或假实现填空。

独立签名试验位于probes/sable-api，使用真实common依赖且不注册为mod。当前编译在Gradle daemon socket初始化失败，尚未进入依赖解析。最新工具链状态见DAILY，以下初审表保留历史状态。

|依赖|当前代码事实|1.21.1目标/证据|状态|
|---|---|---|---|
|MC/Forge/Java|1.20.1/47.2.0/17|MC1.21.1 + NeoForge + Java21|未搭建；JDK阻塞|
|Create/Flywheel|0.5.1.j / 0.6.11-13|Sable源码列Create6.0.10-280、Flywheel1.0.6、Ponder1.0.82|候选；Mixin/渲染接口重审|
|Sable|无|官方源码2.0.6，NeoForge21.1.228，Java21|源码已核实；精确POM web读取失败，下载/Gradle解析未证实|
|Sable Companion|无|1.6.0，common-1.21.1，官方Maven|源码已核实；精确POM web读取失败|
|Create Aeronautics|无|官方Modrinth明确1.21.1 NeoForge，依赖Sable/Create|目标确认；父任务提供1.3.2源码候选，尚未本地解析|
|VS/core/ship-stub|2.3beta10，vs-core-api，本地stub|彻底替换物理实现|不得用stub使编译“成功”|
|TAOV|0.7.2 compileOnly；大量反射/飞控/蓝图|未核实可用1.21.1 Sable版本|关键阻塞：按行为重新实现控制桥与生命周期|
|ControlCraft|2.24.13，PhysShipWrapper|官方页面当前只列1.20.1 Forge|替代控制桥；不假定可直接升级|
|CBC|5.8.3edited本地jar|官方项目列1.21.1及NeoForge|需选定具体发布并核实改版接口/本地edited差异|
|CBCMS/CBC_AT/RPL|0.2.23及可选mod元数据|本次未确认目标组合|待查官方发布/替代策略；全功能里程碑风险|
|GeckoLib|4.7编译，运行mandatory|官方页面列1.21–1.21.1及NeoForge|需锁版与模型API验证|
|CC:Tweaked/LuaJ|1.115.0 / 3.0.2|官方页面列1.21–1.21.1及NeoForge|候选，外围API需验证|
|VoiceChat|1.20.1-2.6.11|官方项目列1.21.x及NeoForge|候选，电台位置语义需测|
|Polymorph|0.49.3旧NPE Mixin|官方项目列1.21.1及NeoForge|旧修复不能无条件搬|
|Embeddium|0.3.31船坞剔除Mixin|官方项目列1.21.1及NeoForge|与Sable渲染组合待测，先基准渲染|
|LDLib/Beyond Oxygen/IA/WW/Copycats等|mod元数据、反射、蓝图中存在|本次未完成精确版本矩阵|按功能入口逐个跟踪，不把软依赖视为零工作|

## 真实 API 证据及适配策略

2026-11-11 按官方 Git refs/commits API 纠正对象类型：Sable commit 为 227077f7f528c9beab1336a9fad2e27b754e4e70，对应 tree 为 33fd6242c6700f8d2cf6bee6e890ee07850954fb；Companion commit 为 652ecf0e051846f3a433dd20126dd4d64ec3793a，对应 tree 为 eece51ff76ed9301d891550006c80a1fc3ab1f27。此前把两个 commit 标成 tree 是记录错误。源码快照与正式发布 jar 的对应关系仍未证明。

|旧能力|已核实目标|边界/待证|
|---|---|---|
|船坞点查船|SableCompanion.getContaining(Level,Vec3i/Position)|查plot内点；不能假设世界点与plot点通用|
|坐标变换|SubLevelAccess.logicalPose/lastPose，Pose3dc；projectOutOfSubLevel|客户端插值另走ClientSubLevelAccess；避免重复变换|
|距离与乘客|distanceSquaredWithSubLevels，getTrackingOrVehicleSubLevel|不同于原始Vec3距离；已读真实接口|
|身份|SubLevelAccess.getUniqueId UUID|维度和加载代次独立保留；存档/网络需schema|
|空间查询|getAllIntersecting(Level,BoundingBox3dc)|边界不可在遍历时修改；需要真实射线/旋转测试|
|施力/力矩|ServerSubLevel.prePhysicsTick与applyQueuedForces、RigidBodyHandle、QueuedForceGroup|已看到引擎真实路径；尚未确定业务注册hook/线程与冻结API，不编造方法名|
|存船/创建/删除/拆分/嵌套|Sable核心管理接口待进一步审计|Companion仅只读信息，不能当FullShipIO替代|
|网络|NeoForge RegisterPayloadHandlersEvent / PayloadRegistrar / CustomPacketPayload / StreamCodec|重做长度/权限/方向/线程检查与回放版本|
|MC数据|ResourceLocation工厂；ItemStack组件；registry-aware NBT、SavedData；资源目录变更|按官方primer和实际编译错误逐类迁移|

ServerSubLevel源码279–300显示队列应用和物理tick调用，385显示线性/角冲量应用；不能沿用VS固定20/60Hz假设。Sable许可为PolyForm Shield，Companion MIT；作为外部依赖使用。Aeronautics许可应按具体artifact/路径再次核实，父任务已识别代码与资源许可不同。

官方入口：
- https://github.com/ryanhcode/sable/wiki
- https://github.com/ryanhcode/sable
- https://github.com/ryanhcode/sable-companion
- https://maven.ryanhcode.dev/releases
- https://modrinth.com/mod/create-aeronautics
- https://modrinth.com/mod/sable
- https://modrinth.com/mod/create-big-cannons
- https://modrinth.com/mod/control-craft
- https://modrinth.com/mod/geckolib
- https://modrinth.com/mod/cc-tweaked
- https://modrinth.com/plugin/simple-voice-chat
- https://modrinth.com/mod/polymorph
- https://modrinth.com/mod/embeddium
- https://docs.neoforged.net/docs/1.21.1/networking/payload/
- https://docs.neoforged.net/primer/docs/1.21/

### 2026-10-27 D0 third verification: real NeoForge API compile PASS

- Both Selector providers passed with the bounded, process-only absent-path fallback described in BUILD-BLOCKER.md. No system configuration changed; explicit AF_UNIX remains failed.
- Real Gradle9.2.1 / ModDevGradle2.0.148 / JDK21.0.12.1 / MC1.21.1 / NeoForge21.1.228 completed artifact generation, mappings, patches and compilation. Sable2.0.6 and Companion1.6.0 common compileOnly artifacts resolved. BUILD SUCCESSFUL in 9m32s; two tasks executed. Full log: evidence/neoforge-api-compile-pass.txt.
- SableApiProbe compiled unchanged against actual APIs: containing sublevel/UUID, logical pose position transform, sublevel-aware distance, valid RigidBodyHandle and linear impulse call. No stub or production feature removal.
- This is a compile-only signature check, not a registered/playable mod or full runtime dependency resolution. Create/Aeronautics runtime, native physics, client/server startup, units/thread safety, nested coordinates, saves, radar-lock-missile and full production source remain NOT RUN.
- Next: resolve and lock the runtime graph, add an isolated registered NeoForge smoke-test mod and dedicated-server load check, then validate UUID/coordinate round trips before gameplay slices. Four months remains a target, not a completion guarantee.

## 2026-11-11：运行依赖边界已细化，锁定未完成

- 固定源码显示 Sable NeoForge 将 Companion、Veil 与 Rapier 通过 JarJar 打包；Create/Flywheel 在 Sable TOML 中是 optional / CLIENT，不能把 POM 的所有项目直接作为必装运行 mod。最小 Sable 验证与完整 Create/Aeronautics 集成分层验证，后者仍是全量迁移的必要范围，没有删减。
- 候选清单：[runtime-candidates.json](../../../probes/sable-smoke/runtime-candidates.json)。明确 UNRESOLVED，未知运行 jar hash 不填假值；禁止称作完整锁文件。单独的 Companion common jar 含 NeoForge TOML，本轮实际清点匹配 1.6.0 及既定 SHA-256，但嵌入版本和完整平台包仍待检查。
- 新增离线 jar/JarJar 清点工具，记录实际字节 SHA-256、根 mod 身份与嵌套依赖声明。不执行或解压 jar；工具只检查元数据/字节，不证明上游真实性、许可证或可运行性。12 项 ZIP 夹具测试通过，真实 Companion 清点通过，真实 Sable common 包因缺少 sable mod 声明被拒绝。
- 当前官方 Maven/Adoptium 下载 HTTP 403，Maven 为 Cloudflare 1010；未改 User-Agent 或使用镜像绕过。当前执行器没有昨日完整 JDK/Gradle 依赖缓存，只有 November 9 分发及 common jar。完整运行依赖/双端/native 测试未运行。
