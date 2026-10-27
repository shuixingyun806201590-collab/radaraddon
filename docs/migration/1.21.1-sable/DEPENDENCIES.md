# 依赖与 API 矩阵

核实日期2026-10-27。页面列出平台/版本只代表存在候选发布，尚不等于精确jar可解析或与本项目兼容。未来锁定文件必须记录版本、来源URL、SHA256、许可证、双端用途和实测结果。不要复制引擎或Aeronautics资源。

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

Sable源码快照（Git tree）227077f7f528c9beab1336a9fad2e27b754e4e70；
Companion源码快照（Git tree）652ecf0e051846f3a433dd20126dd4d64ec3793a。
注意这两个值是tree SHA，不冒称commit SHA；完整锁版还要记录commit及发布artifact。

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
