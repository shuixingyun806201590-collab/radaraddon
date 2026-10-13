# AI 资产：保存、版本、导入导出与部署闭环

设计基线同 [01-architecture](01-architecture.md)。本页规定实际数据和失败行为；不是只加一层蓝图库界面。

## 1. 四种对象及唯一身份

| 对象 | 保存内容 | 不得混入 |
|---|---|---|
| 能力模块 | 可复用图、输入/参数/能力/资源契约、固定版本子依赖 | 场上目标、全机机体配置、其他模块游标 |
| AI 方案 | 机体配置、主任务、模块实例、武器角色绑定、策略 | 船体字节、场上船号 |
| 完整 AI 蓝图 | HullRef/船体快照 + AI方案 + 全部固定版本依赖 | 临时运行游标、远程编辑凭据、原船所有者/船ID的强制继承 |
| 场上实例 | 来源 assetId/revision、instance generation、实际 shipId/dimension/host、运行状态 | 反向改写所有同来源蓝图 |

保存方案允许没有船体，卡片明确「仅方案」；保存完整蓝图必须真的有可解析的船体及全部依赖。不能把 `DsLibraryEntry.name + program` 改个显示名就叫完整 AI 蓝图。

新资产标识为 UUID（内置模块可用固定 namespaced ID），不按 displayName 去重。内容身份为 `assetId + revision + contentHash`；库定位单独使用 repositoryId（本地/某服务器/内置），provenance只记录来源。移动/镜像同一内容不因换库自动换身份；跨权限导入为副本时才fork。相同名字可以存在；复制资产生成新 assetId，改名保留原 assetId。

内容 revision 是不可变配置快照；库记录另外保有 displayName、tags及 `recordVersion`，收藏/最近使用属于用户个人偏好。改名只更新元数据并递增 recordVersion，不使默认引用失效。保存内容须比较 expectedRevision；改名/删除/元数据编辑须比较 expectedRecordVersion。实际请求同时携带已见版本，服务端判断冲突；不是客户端最后到者覆盖。

模块/蓝图内容散列针对规范化的 revision payload（固定字段顺序、有限数字、无序映射键排序、UTF-8），展示名和修改时间不参与行为内容散列。有语义的控制流顺序和显式arbitrationOrder必须保留并参与hash；仅JSON键序变化不改hash，改变仲裁顺序会改hash。传输另用 package SHA256 校验完整字节；散列用于完整性与冲突识别，不代替权限。

## 2. 服务端权威存储与本地库

建议新增 `DsAssetRepository` 接口和 `DsWorldAssetStore`、`DsLocalAssetStore` 两种实现；业务操作调用同一 repository 契约，Screen 不直接改 Map 或写文件。

接口必须返回带状态的结果，例如 `saveRevision(request)`、`rename(request)`、`fork(request)`、`listPage(query)`、`getRevision(ref)`、`softDelete(request)`。返回 `OK / CONFLICT / CAPACITY / INVALID / IO_ERROR / FORBIDDEN / MISSING_DEPENDENCY`，附请求ID和权威版本。静默 return 不算失败处理。

建议世界路径：`<world>/radaraddon/ai_assets/v2/`，本地路径：`<game>/radaraddon/ai_assets/v2/`。内容文件按稳定ID/hash生成，不使用用户名字作文件路径。每条资产元数据、不可变 revisions、模块内容和 hull blobs 有独立目录。存量 `radaraddon_ds_library` SavedData 保留原名和读取；迁移索引可使用新增 SavedData `radaraddon_ds_assets_v2`，不能原地重解释旧字段。

文件仓库写入顺序：校验→写同文件系统临时文件→flush→原子移动不可变 blobs/revision→最后提交带 expectedVersion 的元数据指针。只有元数据 commit 完成才 ACK；崩溃留下的无引用 blob 下次扫描忽略，不被列为可用蓝图。使用可恢复提交日志/原子指针，不能依赖多个 Files.write 恰好同时成功。文件系统不支持原子替换时明确错误/采用有测试的恢复日志路径，不静默降级为非原子覆盖。

文件仓库是V2资产唯一权威，世界SavedData只做可重建索引，不能先setDirty就报持久化成功。异步IO仅暂存未可达blobs；最终授权/版本CAS/权威指针提交必须由同一个受序列化事务协议完成。服务端线程授权后锁定该操作的授权与版本令牌，IO提交回调核对令牌后发布；期间撤销/并发修改须按同一事务顺序处理，不能磁盘先出现可见记录再补权限检查。导入依赖闭包由一个根commit记录决定整体可见性。故障注入必须证明旧或新完整revision可读，未成功提交的资产在重启后仍不可见。

分页列出元数据和缩略预览引用；选中时按ID读取细节。禁止列表包携带全库船体/全图；禁止每帧扫磁盘。当前 `DsLibrarySavedData.MAX=64` 是旧库限制，不再用静默截断实现 V2；新库容量/磁盘配额有配置和明确错误，也不能因此限制玩家船体大小。

保存不会自动部署或生成；部署也不会替换资产。场上修改生成新草稿，用户选择「存为新蓝图/保存新版本」后才持久化。默认方案指向稳定资产ID及固定revision，改名不会丢失，删除被引用资产用软删除并保留已有引用；永久回收必须另有显式操作和引用检查。

## 3. 自包含 AI 包

建议便携格式 `.dsai2`（ZIP，仅容器）：

```text
manifest.json               schema=2, packageKind, assetId, revision, payloadHash
brain.json                  显式机体/任务/实例/绑定/策略
modules/<hash>.json          固定版本定义及子依赖，去重
hull/<hash>.nbt              可选；完整AI蓝图必须具备
preview.png                 可选；缺失不影响执行
```

manifest 明确 hullFormat（现有 radarship/TAOV schematic），及每个文件的 hash/字节长度。一个包不能只留下制作者机器上的路径。引用内置模块也锁定定义版本或携带允许分发的定义快照，导入时无法解析精确版本就 BLOCKED，不能偷偷用最新。

HullRef 包含 format、blobHash、尺寸/摘要、机脑锚点（船体局部坐标）及与 AI 配置的绑定描述。不得将世界/船坞绝对坐标或旧 shipId 当复用锚点。捕获时移除瞬时目标、游标、会话、旧船身份等运行数据；保留合法实体/方块数据的范围复用 `FullShipIO.snapshotKeepItems`、`BlueprintImportScan` 等既有审查流程，不能为一键生成绕开所有权、进口审查或费用。

武器绑定分 `WeaponBindingSpec`（provider类型、角色、船体局部挂点锚点或稳定逻辑槽）和 `ResolvedWeaponBinding`（当前shipId及运行句柄）。生成每台单位重新解析后者；同蓝图生成两船不能把第一船武器句柄复制给第二船。原武器被拆除/变化时失效并重新校验，不自动换绑另一种武器。

旧路径 `.dsai`、`.dsgroup`、`.radarship`、同名 sidecar 继续可读；只有旧配对校验成功才生成新完整资产。缺船体只作为方案导入；同名多候选、类型矛盾或 hash 不符需要显示冲突，不猜配对。

导入原则：

1. 限制压缩包总量、解压总量、文件数量、单文件/字符串/图节点/依赖深度、压缩膨胀比；拒绝目录穿越/绝对路径/重复条目/非法类型/非有限数字。
2. 不执行包内代码，不支持任意类名反射、命令字符串或脚本注入。builtin executor 只能是服务端注册的白名单ID。
3. 全部依赖与 hull 先验证，之后一次提交。缺依赖/未来 schema 显示不可用并保留原包，不用 starter 兜底覆盖用户内容。
4. 同内容身份重导幂等；同id+revision不同hash为冲突。跨权限来源不能以同ID覆盖服务端资产，默认fork新ID并保留provenance。导入先构建整包sourceRef→destRef闭包映射，统一重写引用并自底向上重算hash，再一次提交。持久记录actor+目标repository+源包身份→已导入根ref映射，重启后重导同包复用同一次fork；显式「再复制一份」才生成新ID。
5. 参数 schema 不兼容的升级必须明确迁移映射；无法映射时维持旧版本。模块删除/改名不会使固定依赖随机切换。

建议起始传输预算沿用既有船体压缩8MiB级别做有界配置，并为 manifest/modules 留明确独立预算；超过时提示导出分离资源/调整受控配额，绝不能静默截断或借此新增船尺寸上限。最终常量集中在 `DsAssetLimits`，测试引用同一常量，设计文档数字不替代实现核对。

## 4. 请求、权限和结果

V2 使用独立命名通道 `radaraddon:ds_assets_v2`，协议从1开始严格双端一致；当前旧 `ds_policy` 为11，仅作为本基线事实。保持旧包顺序，主 `RadarAddonNetwork` 不追加包。旧包形状/语义若修改必须提升旧独立通道版本。

命令封套至少：`requestId, operation, assetRef, expectedRevision, expectedRecordVersion`；修改场上实例还带 `dimension, shipId, hostPos, hostGeneration, expectedBrainGeneration`。服务端从连接取得 actor，不信任客户端传入 owner。

编辑权限复用已有船所有权/管理员/可编辑授权规则，且校验目标对象。临时编辑授权绑定 session+player+dimension+shipId+hostGeneration+hostPos+operation+TTL；靠近坐标或拥有某个指挥台不能自动获得所有场上AI修改权限。`DsEditGrant` 当前只比位置、`findRemote` 找同坐标、`stampAirHosts` 无逐船核验的旧路径须修正；没有证据证明授权时返回明确不可编辑，不以全扫描找一个 host 代替身份匹配。

列表仅列可见元数据；编辑/导出/覆盖/生成在服务端分别校验。无权修改公共内置资产时允许创建自己的副本，不能把 UI 一键简化为服务器免权限执行。

成功提示只由ACK驱动，错误不会关闭编辑器或清除dirty状态。requestId+actor+操作的结果纳入持久提交记录/部署日志，缓存只是有界加速层；同requestId不同内容拒绝。ACK丢失、缓存过期或重启后重试返回既有结果；无法证明新请求的过期ID返回STALE_REQUEST，不重新保存/fork/生成/收费。旧结果可压缩为有保留期的墓碑，过期后必须拒绝重执行，不能只靠内存TTL去重。

完整包分片使用真实 transferId，绑定 actor/requestId/direction；BEGIN 声明 bytes/chunks/hash，CHUNK 校验index、长度、重复分片一致性，END 验证实际总长度/hash再提交。双传输交错、超时、断线必须各自隔离清理。不要复用 `BlueprintImportClient` 单全局 downloadParts 槽或 zero UUID 上传逻辑承载新 AI 包。

大包字节在IO线程处理，世界快照/权限/部署在服务器线程处理。禁止网络解码时加载世界或创建 BlockEntity；count/length 在分配数组前验证。

## 5. 部署、TAOV登记和生成

使用 `DsDeploymentService` 驱动，区分三种操作：

- **应用方案到已存在单位**：不改变船体；校验绑定能力→编译→单tick边界替换；检查同船所有 host，只有权威 host 执行。
- **从完整蓝图生成**：先确认全部包资源和生成权限，再通过既有受支持生成入口创建单位，确定新 shipId 后原子绑定指定 asset revision/brain。没有确认绑定前不能报告「已生成可用AI」。
- **登记到TAOV池**：生成稳定 namespace/key 到精确资产revision的映射，元数据类型来自显式机体，而不是本次按钮的 air 布尔值。登记不是立即生成；本期按钮可以在内部自动完成必要登记，不要求用户先走四个手工步骤。

新部署操作维护 `PREPARING → VALIDATED → CREATING → BINDING → READY`，失败为 `FAILED/PARTIAL/BLOCKED` 并持久记录requestId/新船身份/失败阶段。既有船绑定失败保留旧脑；新船加载前就受staging门控，READY前阻止V1、V2、ghost等全部AI执行器，不能因V2未激活而回落旧脑。创建成功绑定失败可重试绑定；不通过名字/距离猜船后清理。此门控必须有真实生产入口接线测试。

生成回调必须关联请求与准确shipId。优先使用TAOV可验证返回/回调，或在本次私有临时船体副本的主机NBT植入唯一deployment marker；不得修改权威资产/共享TAOV模板。持久pending记录绑定marker、资产hash、主机锚点、维度；认领用一次性CAS记录唯一shipId，同船重复加载幂等，第二船或伪造/过期marker拒绝。缺记录的marker保持隔离并报错，不回落V1。marker在导出/复制时剥离，创建后崩溃可从pending恢复。不以命令已发送/附近同名船当成功证据。

如当前 TAOV API 缺少可证明身份关联的路径，本阶段须实现有证据的桥接后再放行；否则生成测试标 BLOCKED，不能跳过绑定但称G4完成。外部 Mixin 只能走目标 ClassLoader 反射桥，禁止硬引用模组实现类。

TAOV注册文件和内存反射更新无法靠普通文件写实现跨系统原子事务。用可恢复操作日志、先备份/写临时/验证、更新内存、最后确认的状态机；部分失败返回 PARTIAL，可幂等恢复。保留原JSON未知字段及每条单位自己的 plane/ship类型。严禁沿用 `DsTaovPoolInsert` 用一个 `air` 变量重写整个旧列表类型的行为。

## 6. 返航重生与持久化

旧 `DsRtbRefresh` 是删船后按蓝图重生/补给，并非普通暂停。V2 将其作为显式 lifecycle 操作，单独请求权限/调用资格（不是每次弹出用户确认），携带精确资产revision、BrainSpec和合法任务恢复点。不能只拷贝 `instanceof DsGraphProgram`。

`DsRtbJob`扩展为持久版本化任务载荷，保留旧字段读取；不能继续只放内存JOBS列表。删除前持久记录operationId、旧/新单位身份、精确配置、补给策略及阶段。本期采用隔离生成后交换：旧单位冻结保留，新单位staging创建/绑定成功后，持久提交唯一活动身份的交换点，再移除旧单位。创建/绑定失败可恢复旧单位；交换前后崩溃恢复时至多一台单位激活，生成/移除/补给均幂等。配置继承，旧目标/游标/租约不继承；不把模块安装当补给。

`DsConsoleBlockEntity`、`BvrAirBrainBlockEntity` 和 `DsConsoleHost` 增加可完整读写的 `dsBrainV2` NBT compound，含schema/profile/spec/固定依赖快照或可解析引用。保留旧 `pol/custom/prog/dsBomber/...` 接口；V2字段存在但损坏时明确禁用并留错误，不能回落starter后覆盖。存在V2有效数据时禁止旧remember/looksLike路径重判。

未知/损坏dsBrainV2原始compound作为只读隔离数据保留，后续世界saveAdditional必须原样回写，不能因解析失败清掉。旧apply/push/心跳/保存包默认拒绝写V2目标；只有显式且通过验证的模式转换可切回V1，拒绝操作给诊断并保留原件。

世界重启、船复制、导出导入、TAOV生成、热更新、返航再生都要 round-trip；只验证 DsBrainSpec codec 不够，还要经过真实 host.save/load、复制/stamp和资产/生成适配入口。

## 7. 旧数据迁移

迁移只创建新记录，不删旧文件/NBT；记录源路径/格式/hash/旧键到新ID映射，再导入同一源保持幂等。已知内置图通过版本指纹/结构验证映射，不能只看文件名或中文标签。保留原始字节用于回退。

任意用户旧图默认 legacy 运行模式，可查看/导出；转换模块时逐项诊断外部连线、全机 CFG_*、共享变量、目标和特殊机动。可支持的子集生成显式契约，不支持的节点列出原因。新编译器未知节点/字段不能被默默忽略。

V2不承诺旧jar能读新格式。旧原件可供回退；一旦新版本写入额外schema，降级需要对应备份和明确路径，不能宣称无条件双向兼容。

具体验收用例在 [05-code-acceptance](05-code-acceptance.md)；旧路径修改位置在 [04-file-plan](04-file-plan.md)。
