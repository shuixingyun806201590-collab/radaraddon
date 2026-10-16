# Grok 逐文件施工单与阶段交付

入口：[总任务卡](../../tasks/archive/2026-10-13-ds-ai-workbench-grok.md)。本页列出的新类/方法是建议接口，不是仓库已有符号。现有符号已按设计基线阅读；开工先对比实际HEAD，不照旧行号盲改。

源码前缀 `P = src/main/java/com/yourname/radaraddon/`。每阶段一个独立可审查commit系列，随任务卡更新结果；检查通过可顺序继续，无需每个小改动重新请求用户许可。若接口事实与方案不符，先记录具体证据和兼容调整，禁止用空实现满足接口。

## G0：基线、回归夹具与旧链路止损

先读 `P/deadlystrike/DsGraphProgram.java`、`P/ai/FighterAirPilot.java`、`P/client/screen/DsConsoleScreen.java`、`P/deadlystrike/DsLibraryOps.java`、`P/deadlystrike/DsTaovPoolInsert.java`、`P/block/entity/BvrAirBrainBlockEntity.java`。再按本阶段函数定向补依赖。

1. 记录源码SHA、工作树差异、旧独立通道协议，执行原有编译基线。保存真实旧 `prog/pol/custom`、.dsai/.dsgroup和所有内置图的读取夹具。原文件留存，不用新版自己生成的数据冒充旧版本夹具。
2. 新建 `docs/ai/reviews/ds-ai-workbench-v2/` 证据目录，记录阶段SHA、涉及符号、测试日志路径和未运行项。不要把长日志塞回总任务卡。
3. 在以下旧路径先做可独立回归的修复，后续V2服务不能继承它们：

| 文件/入口 | 修改要求 |
|---|---|
| `P/client/screen/DsLibraryScreen.java` 的 `mergeLocal`（114起） | 不按name把本地graph填进服务器元数据；legacy条目也保留来源，应用服务端项时服务器按其键解析 |
| `P/deadlystrike/DsLibrarySavedData.java` 的 `put/remove`，`DsLibraryOps.save/saveStay/rename/createNew` | 显式保存结果；满库不报成功；改名保留默认引用；NEW/SAVE不隐式调用applyLocal；旧调用方全部适配 |
| `P/client/DsProgramFiles.java`、`DsGroupFiles.java` | 公用安全写入/错误结果；旧ensurePreset不得在读列表时删除旧AGM群；旧源文件保留 |
| `P/deadlystrike/DsTaovPoolInsert.java` 的JSON读取/重写（154起） | 保留每个旧条目的vehicleType与未知字段，按namespace+key区分；重登记正确更新自己的记录 |
| `P/deadlystrike/DsEditGrant.java`、`DsConsoleOps.findRemote/stampAirHosts/allow` | 授权目标包含维度+船号+host世代；findRemote核实际船号；stamp逐host查同船，拿不到合法范围就失败，不写附近其他船 |

旧UI的“已保存”必须等对应服务端/本地真实结果；若需要给旧通道加回执或字段，提升 `DsPolicyChannel` 版本并验证编码往返，保持注册顺序，不动主通道。V1业务兼容不等于混用新旧jar网络兼容。

交付：旧问题的失败→通过回归证据；V1正常路径夹具仍通过。只修上述相关链路，不趁机重构其他系统。

## G1：类型模型、版本化编码与模块编译

新增 `P/deadlystrike/v2/model/`：`DsAssetRef`、`DsAirframeProfile`、`DsBrainSpec`、`DsModuleDefinition`、`DsModuleInstance`、`DsWeaponBinding`、`DsTargetRef`、顶层状态/动作/资源类型。字段以 [架构契约](01-architecture.md) 为准。

新增 `v2/graph/`：`DsModuleCompiler`、`DsCompiledBrain`、`DsGraphDiagnostic`、`DsModuleInstaller`；处理类型、参数、依赖闭包、stable IDs、预算、局部变量命名空间。编译器不依赖Minecraft Level/客户端/TAOV。安装器输出新不可变BrainSpec及诊断，不能直接写世界。

建议核心接口语义：

```text
compile(spec, pinnedDefinitions, capabilityDescriptor) -> CompileResult
planInstall(spec, moduleRef, suggestedBindings, params) -> InstallPlan
commitInstall(spec, plan, expectedRevision) -> NewSpec | Conflict
```

`InstallPlan` 清楚区分必须能力缺失与可选模块停用。主任务必需能力不满足则拒绝应用；可选机炮模块缺枪可保存为BLOCKED/disabled，但执行器永不发弹。UI、编译器与验收用例统一这一规则。

新增 `v2/asset/DsAssetCodec`、`v2/compat/DsLegacyProgramReader`、`DsLegacyGroupConverter`。V2使用名称式节点类型和schema2封套；保留V1 `DsGraphProgram.read/write/save/load` 和 `DsNodeKind` ordinal。known fixtures才自动迁移；任意旧群向导显式处理出入边、CFG和武器需求。

不要把旧 `DsGraphProgram` 增加一个巨型 switch 后同时充当资产、编译器、调度器。可提取/复用无副作用条件/表达式数学，但V2不得读静态 `DsVarStore`、`DsGraphCursor`。

交付：模块转换/安装/撤销纯逻辑测试、schema往返、未知节点/未来版本/畸形依赖错误定位。此阶段尚不声称已接管飞机。

## G2：运行时与轰炸机+机炮贯通

新增 `v2/runtime/`：`DsBrainRuntime`、`DsModuleState`、`DsRuntimeKey`、`DsSituationSnapshot`、`DsActionProposal`、`DsActionArbiter`、`DsActionFrame`、`DsExecutionReceipt`、有界 `DsRuntimeTrace`。采用 propose→arbitrate→execute→receipt，纯核可由标准Java运行。

动作类型必须明确，如 BOMB_RELEASE、NOSE_GUN_BURST、TAIL_GUN_BURST、AAM_CLOSE、AAM_FAR、AGM_FIRE、COUNTERMEASURE、FLIGHT_MANEUVER。不能继续让同一个 FIRE_CLOSE 根据全图猜测变成炸弹/AGM/红外弹。

| 现有文件/函数 | 必须接入或限制的地方 |
|---|---|
| `P/ai/FighterAirPilot.java:250` `tick` | 在旧refreshGraph/角色战术前路由 LEGACY_V1/COMPOSED_V2；两者同拍互斥。V2进入DsBrainRuntime及执行适配器；不再进入旧applyGraphFire或自动tailGun |
| `FighterAirPilot.refreshGraph/applyShipPass/applyFox2Envelope/applyBvrEnvelope` | 旧图保持旧路径；V2禁止靠looksLike*改机型/弹种、禁止仲裁后再按旧战术改写意图 |
| `FighterAirPilot` 机炮/投弹/机动求解辅助函数 | 只提取必要函数为显式action/target/profile输入；V1包装继续可用。不暂存改写全局targetShipId/tx/ty/tz复用函数 |
| `FighterAirPilot` 齐射（992起）、`save/load` | V2将轰炸任务状态放主任务实例；被机炮抢占不清bombSalvoLeft、恢复不补发；合法武器余量留provider拥有 |
| `P/deadlystrike/DsLoadoutScan.java`、`DsLoadout.java` | 保留物理挂架/药心扫描；增加能力适配层，补鼻炮/尾炮/直升机和明确旧AI虚拟提供器；缓存用于描述，实际开火重新核准备状态 |
| `P/ai/AiNoseGun.java`、`AiTailGun.java` | 新增准确结果接口/窄适配，保留旧wrapper；检查addFreshEntity真实返回和多弹部分成功，调用不等于成功。burst/rest/cooldown同拍只推进一次 |
| `P/deadlystrike/DsFireGate.java` | 适配既有实体/虚拟弹来源，不改弹道物理；不因模块添加自动调用fallback制造新武器。检查真实发射结果并带回执 |
| `P/deadlystrike/DsTaovTuneApply.java` | V1可保留；V2只在显式profile配置提交时按绑定对象应用，禁止每40tick扫模块CFG改全机 |
| `P/deadlystrike/DsShipBrain.java` | V2交给同一runtime的surface adapter；保留V1船脑；和飞机/ghost确保单一控制者 |
| `P/deadlystrike/DsAirPilotClaim.java`、`DsServerTick.java`、`P/block/entity/{FighterAirBrainBlockEntity,BvrAirBrainBlockEntity}.java` | 共用世界会话/维度/船/host世代的一次执行边界，不能每个方块或模块各跑一个pilot |

武器provider状态按世界会话+维度+船+unitGeneration+weaponGroup唯一，host仅持有控制租约；换权威host不换库存/冷却身份。两个模块用同一鼻炮共享射速/热量/冷却，provider自己的合法存档保存余量/剩余冷却以供世界重载恢复。AiNoseGun/AiTailGun旧模式为 `UNLIMITED_LEGACY`，不伪造有限ammo。新增模块只绑定已有/明确启用的provider，不因开火节点创建武器。机炮APPROACH先获飞控，姿态满足才进入FIRE；资源原子仲裁不等于世界副作用可回滚，回执按子动作实际数量记PARTIAL。

已有 BomberRaidOps、carrier/ghost 等控制者必须先查claim；外部任务已占用时给 `EXTERNAL_CONTROLLER`，不静默失效或抢飞控。验收要求实际路由能报告，暂不扩展轰炸袭击活动本身。

投弹承诺段定义进入条件、成功/中止退出、最大tick和安全抢占；不能无限占有飞控。任务目标G与机炮目标A分离，自卫结束恢复航段前重新验证。首条贯通通过之后再扩展模块，禁止先把所有旧飞控重写。

交付：同一生产路由入口驱动 fake世界/执行器的bombergun测试；确保真实适配器确实被连接，纯scheduler演示不足以通过。

## G3：场上配置持久化和热更新

| 文件 | 修改要求 |
|---|---|
| `P/deadlystrike/DsConsoleHost.java` | 新增版本化brain envelope访问/应用方法或新的可选V2 host接口；旧program接口留作兼容 |
| `P/block/entity/DsConsoleBlockEntity.java`、`BvrAirBrainBlockEntity.java` | `saveAdditional/load/applyLocal/defaultProgram`保存完整V2；有效V2不调用remember*/looksLike*重判；未知schema不starter覆盖 |
| `P/deadlystrike/DsConsoleOps.java` | 原apply/push/stamp增加V2路由，传整个配置快照而非graph.copyNodes；权限/同船校验先于提交；等价push不重置运行态 |
| `P/deadlystrike/DsPolicyStore.java`、`DsHooks.java` | V2独立运行表/门面；完整world-aware键；按revision/generation而非Java对象引用判更新；clear/detach不误清另一权威host |
| `P/deadlystrike/DsRtbRefresh.java`、`DsRtbJob.java` | 显式lifecycle任务载荷支持V2资产引用/配置；重生精确绑定与失败恢复，不只保存DsGraphProgram；别通过名字找最近新船 |

热替换先编译新计划再在tick边界替换；未变实例状态按instanceId映射，新brainGeneration防旧回执串入。模块更新不复活旧提案，不重装provider补弹。RTB/创建新单位是独立玩法补给事件，不与热应用混淆。

G3还必须实现：旧apply/push/心跳拒绝覆盖V2；损坏/未知V2封套保存原始NBT；WAIT绝对时间与获准动作时长分离；RTB持久操作日志+隔离生成后唯一活动身份交换。每项都需要生产接线和故障恢复测试，不能只新增载荷字段。

交付：host NBT、复制、热更、主机拆除/切换、维度卸载、服务器关闭、返航重生的代码场景。任何一条丢组合身份则不能进入完整蓝图放行。

## G4：资产仓库、完整包与部署服务

实现 [02-assets](02-assets.md) 的repository/codec/transfer/deployment，不在旧UI行模型上继续堆可空字段。

新增建议：`DsAssetRepository`、`DsWorldAssetStore`、`DsLocalAssetStore`、`DsAssetService`、`DsAiBundleCodec`、`DsAssetTransferService`、`DsDeploymentService`、`DsTaovDeploymentAdapter`、`DsAssetResult`。本地与世界仓库共享行为契约，运行环境读写在adapter中隔离。

`DsLibraryEntry/SavedData/Ops` 保留legacy读取与迁移入口；V2 CRUD、resolve、spawn委托新service。`DsProgramFiles/DsGroupFiles`负责旧格式桥；新仓库稳定ID+revision、锁定依赖、原子文件提交、可恢复日志。`DsTaovPoolInsert` 通过新服务登记精准revision，修JSON类型保持、namespace碰撞和外部部分失败。

新增独立资产通道及顶层包：命令、结果、分页元数据、详情、分片传输。集中注册且显式方向；decode限界在分配前。不要复用 `BlueprintImportClient` 全局槽承载并发AI包，不为新功能修改主通道字段或编号。

复用 `P/shipyard/FullShipIO.java` 的快照入口（调用点见DsLibraryOps.exportShip）以及 `BlueprintImportScan/BlueprintImportOps` 的审查/权限/收费契约；若需要提取服务接缝，只做最小改动并记录共享文件占用。禁止复制一份“绕审核”的AI进口流程。部署失败不得回滚/删除无关船；生成精确绑定的证据必须来自生成返回/marker回调。

交付：空仓库便携包导入、并发传输、故障恢复、同名隔离、默认引用、旧数据迁移、权限、TAOV飞机/船类型保持、生成binding等全部自动用例。

G4强制补全边界：跨库fork的持久引用映射和重导幂等；有语义的arbitrationOrder参与hash；最终权限/CAS/文件指针同事务；保存/fork/生成/收费结果持久去重；武器局部锚点重新解析；marker只写本次私有副本，一次认领；staging门控阻止全部AI至READY。详细语义不可用内存TTL或“命令已发”替代。

## G5：工坊与可复用内容

实现 [03-editor](03-editor.md)。新增 `DsAiWorkbenchScreen`、独立文档/列表/组合model和controller；复用现有画布/预览/主题。`DsConsoleOps.open`/客户端接包钩子进入新工坊；不改变旧Registry ID。

- `DsLibraryScreen.mergeLocal/uploadLocal`由新source/ref和完整包服务替代；旧视图只读legacy来源或显式转换。
- `DsConsoleScreen.insertGroup/saveBoxedGroup/persistDocument/onClose/hotPush` 改为文档命令/模块导出/ACK驱动；普通安装不调用旧insertGroup。保留明确标名的「粘贴旧片段」。
- `DsBuiltinGroups`保留旧群；V2模块定义放 `src/main/resources/data/radaraddon/ai_v2/modules/`，机体/方案在 `.../presets/`；定义契约和本地化文案有自动校验。
- 迁移现有机炮、FOX2、BVR、轰炸/39机动、AGM、尾炮、直升机机枪/AGM、交战模板为可复用定义；同一gun能力在战斗机和轰炸机复用同一个moduleId，不能复制两份特例。
- `DsBundledAiSchematics`及`data/radaraddon/ai_schematics/index.txt` 仍识别旧10份蓝图。增加显式旧→新映射/依赖manifest，逐个验证是否可迁移；不要假定10份都是飞机，也不能按文件名完成识别。旧NBT原件保持不改。
- 旧群转换向导应支持实际用户子图，不能只支持预置按钮；参数外露、依赖检查、实例化/撤销、保存到能力库是完整闭环。

交付：四条核心用户流程的controller/model自动测试；逻辑预演调用生产runtime；保存失败、旧ACK、撤销重做、同名选择全部可复现。游戏屏幕效果仍写未实测。

## G6：整合与提交 GPT 代码验收

按 [05-code-acceptance](05-code-acceptance.md) 执行全套必要检查，检查真实diff、所有生产入口、旧数据夹具，不以截图/总结代替代码。无需部署运行包，不启动游戏采集战斗数据。

建议新建 `tools/ai/test_ds_v2_model.py`、`test_ds_v2_runtime.py`、`test_ds_v2_assets.py`、`test_ds_v2_integration.py` 和最小fixture支持。仓库已有 `test_munition_*.py` 的javac/subprocess模式可参考；应编译并执行实际新增生产Java类，fake仅替换世界/武器/IO边界，禁止测试里重写同一套业务算法。

纯Java核不引入Forge/MC类型，直接Java17运行；含Minecraft适配器的集成边界用既有工程编译+可注入adapter测试。Forge依赖缺失须报告BLOCKED并提供缺失列表，不下载不明版本替代生产libs。不要仅用正则扫描说接入成功。

命令与证据模板见验收页。交付HEAD及base、实际改动清单、测试结果/日志、协议变化、数据迁移说明、代码未覆盖项。完成状态只能是「代码待验收/代码验收通过，实机未验」。
