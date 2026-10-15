# Early Warning 1.0.0

Early Warning（模组 id 仍为 `radaraddon`）是“瓦尔基里大冒险”整合包使用的 Forge 1.20.1 扩展模组。许可证为 All Rights Reserved。`bread/` 移植自 jhf13 的「面包军火库」，经许可使用，版权归 jhf13。

它同时承载 VS2 舰船传感器、火控与电子战、舰载机、弹药和船坞等系统，并保留了大量整合包兼容层。

## 运行与兼容基线

- Java 17、Minecraft 1.20.1、Forge 47.2.0、official mappings。
- 主生产栈为 VS2 2.3.0-beta.10、Create 0.5.1.j、CBC 5.8.3edited 和 TAOV 0.7.2。
- 当前网络协议从 `RadarAddonNetwork.PROTOCOL_VERSION` 读取；独立通道各自维护版本。
- 网络包字段、编码、注册顺序或双端状态发生变化时必须提升协议号。客户端和服务端必须使用同一 jar，并在替换后完全重启。
- Registry ID、NBT key、SavedData 格式和资源路径均视为存档兼容接口，不可随意改名或迁移。

## 源码边界

- `radar/`、`sensor/`、`firecontrol/`、`ew/`：搜索、跟踪、火控、传播与电子战。
- `guidance/`、`munition/`、`munitions/`、`cannon/`：导引、弹药飞行、爆炸与舰炮集成。
- `carrier/`、`wingman/`：航母会话、舰载机和僚机系统。
- `shipyard/`、`blueprint/`、`recycle/`：船坞出入库、蓝图和回收审计。
- `client/`：Screen、HUD、地图、显示器和渲染路径；不得加载到专用服务端。
- `network/`：双端协议与数据包注册，是高冲突兼容边界。
- `compat/`、`mixin/`：VS2、Create、CBC、TAOV 等兼容入口。
- `bread/`：MCreator/反编译遗留层，仍包含生产玩法和注册入口，不能按“旧代码”整体删除。

## 离线构建

构建依赖本机 `D:\5\libs\` 和已缓存的 ForgeGradle 依赖，不会自动补齐整合包专用 jar。具体文件版本以 `build.gradle` 和 `AGENTS_DEV_ENV.md` 为准；其中 VS2/Create/CBC 参与编译，TAOV、ControlCraft、Voice Chat、GeckoLib 等多为 `compileOnly`，运行时由整合包提供。

```powershell
$env:GRADLE_USER_HOME = 'C:\Users\3k9s\.gradle'
$env:JAVA_TOOL_OPTIONS = '-Xmx1024m'
Set-Location D:\5
.\gradlew.bat compileJava --offline
.\gradlew.bat reobfJar --offline
```

可部署产物为 `build\libs\early-warning-1.0.0.jar`。包内 `radaraddon/build.properties` 与 manifest `Implementation-Commit` 写出构建提交。生产 Forge 需要 reobf 后的 SRG jar，不要只部署未经 reobf 的 Mojmap 产物。

## 生产禁区

- `@Mod.EventBusSubscriber`、Screen、tick/帧热路径所需的数据类型必须是独立顶层类；不要新增内部 record/class/enum。
- 对 VMod/Create FakeLevel 查询船、游戏时间或动能前，先用 `VS2ReflectionHelper.isLiveMinecraftLevel()` 排除假世界。
- 世界扫描不得用 `Level#getBlockEntity` 探测方块；它可能创建新的 BlockEntity。只读已存在实例或使用安全的类型/方块判定。
- 世界渲染不得使用全局 `Tesselator.getInstance()`；使用模块自有缓冲。
- 织入其他模组的 Mixin 不得硬引用 radaraddon 类；使用目标 ClassLoader 的反射桥。
- 不扫描未加载的大范围船坞区块，也不要 pin/discard CBC 或 TAOV 自有炮弹和鱼雷。

## 协作与验证

本目录可能被多个 Cursor 会话同时修改。开工、共享文件修改和部署前查看短 `AGENTS_HANDOFF.md`；任务详情和失败试法写任务卡，重要修复写经验索引，不再向交接追加长流水。

项目目前没有自动化测试。最低验证是离线 `compileJava` 和 `reobfJar`；涉及渲染、FakeLevel、船坞、网络或存档的改动还需要对应的客户端/专用服运行验证。

## 后续拆分缝隙（仅记录）

- `CarrierSession`：把命令入口、飞机生命周期/状态转换、战斗调度和持久化适配分开。
- `ShipYardScreen`：把布局绘制、用户操作/网络请求和快照视图模型分开。
- `RadarAddonMod`：把注册表声明、Forge 事件接线和客户端初始化分开。
- `VS2ReflectionHelper`：按 LiveLevel 防护、船查询、坐标变换和反射缓存分面。
- `RadarAddonNetwork`：保留现有注册顺序，在未来分别维护协议注册表、包编解码和发送辅助层。

这些仅是后续边界，不应通过一次大重构实施；每条都需要独立兼容验证。

## AI 协作入口

GPT/Grok 共用 [AGENTS.md](AGENTS.md)；[工作流程](docs/ai/WORKFLOW.md)、[修复经验索引](工作经验/INDEX.md) 按需读取。任务卡就是实施提示词，使用 [任务模板](docs/ai/templates/task.md)。
