# DH-NATIVE-1：DH 原生远景与战区城市、据点提前准备

- 状态：用户于2026-12-10明确要求“直接合线”，PR31已合入integrate-20261014@20d9b76576a382522ce604ada09b846adfba97e3；R1/R2/R3独立复验关闭，源码无已知遗留；完整发行/部署/实机状态未因此改变。
- 用户：2026-12-10 明确将远景路线收回 DH 扩展；要求提前显示战区据点、城市，并回复“按你的思路来吧”。本次直接指派 GPT 执行，覆盖一般模型分工；沿用独立分支开发授权。
- 执行/构建负责人：GPT /root；并行实现 dh_native_client（客户端）、dh_current_path_audit（城市/据点）、dh_extension_research（DH 适配）。
- 独立审查：/root/dh_native_independent_review（全新会话，绑定已推源码候选）；实现者不填审查通过。
- 基线：integrate-20261014@4f1098cbe0bb630d0b32b144108753b67ea4880d；完整 tree 4cd99f9c4129411db75d6319382b104bf6b6452f。
- 分支：feat/dh-native-warzone-20261210；本地隔离目录 /workspace/scratch/723b5641ed0e/radaraddon-dh-native-20261210。
- 本地为按 GitHub blob 验证的稀疏工作副本，不得推送本地根提交或用稀疏 tree 覆盖完整仓库。
- 范围：dh/、dhground 的客户端模式/轻量订阅、必要 campaign 城市/静态据点施工接点及专项工具。
- 部署：须完整 reobfJar --offline / sealCores 和整合线验收；本环境无用户 Windows 游戏目录，不声称已部署。
- 已读：AGENTS、交接、WORKFLOW、REVIEW、DEV_ENV、TK-023；保留 PR30 固定验收和未实机状态，不修改旧卡结论。

## 1 玩家可见结果

DH 负责地形、建筑和树林的 LOD、网格与绘制。扩展独立提出有界的远方建筑准备需求，提前建设已选址城市和既有战区节点的静态建筑群，交给 DH 原生数据更新。保留独立体积云。原 FarMesh 可显式切回作对照，默认不再同时运行自有地形生产/绘制。

## 2 已证事实与约束

- 当前 FarMesh 仍会读取 DH 后自己建网格/上传/绘制；只关 draw 不能停止后台工作。旧 /radar_farmesh off 会回退高速 DH 自定义粗方块。
- CampaignCityFarWork 绑定 DhGroundObjectServer 的对象订阅；关闭 FarMesh 后这条提前施工需求需解耦。
- 城市施工后的 changed 目前只通知自有对象存储。CampaignBases 混合真实武器放置，据点周边 CampaignVillages 原先要求 n.placed 且玩家距离 <=320。
- DH 3.2.0-b（API 7.0.1）的 overwriteChunkDataAsync(levelWrapper, Object[]{ChunkAccess, ServerLevel}) 返回 DhApiResult；success 不证明实际入队/保存/同步/绘制。2.4.5-b 同名接口存在。实际世界 wrapper 必须匹配对象，不能凭维度名伪造。
- 所有 DH 调用按公开接口反射且可诊断停用，无 DH 不崩；不直接写配置/数据库。阻塞外部调用只在有界独立 worker，超时熔断且不能增生线程。
- FULL 非 ticking 准备仅用于真实施工/采集；不扩大实体或 VS 模拟范围。Minecraft 世界读写与票据操作回服务器线程。
- 保留真实规划种子、玩家方块保护、expected/journal、撤销及形状/铁路跨块依赖。换世界经取得时的 world 与后端释放票据。
- TK-023 旧“把粗略区块塞 DH 追高速”的失败路径不重试；本次只提交已经真实施工的有限区块，不接管 DH 世界生成器。
- 暂不提前决定尚未选址的整战区城市布局，不新造城市预览模型，不声称 5000km 曲率/BSL 已迁移完成。

## 3 实施接口

- 客户端 terrainMode=native/legacy/off，native 默认；无 DH 时停用本扩展地形/POI，保留原版与独立云。legacy 显式使用旧模式。
- DhPoiDemandPacket(boolean enabled,int radius) 走独立 dh_ground 通道；协议 14→15。客户端默认4096 blocks，允许512..16384，40tick续订，关闭/断开清理。
- DhPoiServer：demand(ServerPlayer,boolean,int)、observes(ServerLevel,double,double,double)、available(ServerLevel)、hasBudget(ServerLevel)、prepareChunk(ServerLevel,int,int,UUID)、releasePrepared(...)、changed(ServerLevel,int,int)。
- 服务端范围默认上限8192 blocks，另验证玩家真实世界坐标/订阅租期/世界边界/VS船坞；不信任客户端位置。准备队列限制总数、并发、负载、租期和单刻工作量。
- 新 DH 适配只提供有界异步世界匹配/提交。PublishHandle 的 SUBMITTED_UNCONFIRMED 明确不等同 LOD 或画面完成；主服务使用有限保留/重试并报告未确认状态。
- 城市借票后端固定，不在切模式时将旧 FarMesh 票退给 DH。静态据点使用分片规划/校验，不直接扩大 place 距离，不更改 n.placed。
- 施工/最终形状/曲线/撤销的 dirty 区块合并刷新，失败或过载有界重试；不会每放一块就重建整个 DH。

## 4 固定验收（不得删改）

1. 默认 native 下，FarMesh 地形、对象导入/建网格及粗方块回退均停止；模式切换沿原生命周期退订/释放；独立体积云所需帧重置仍运行。legacy 可用，无 DH 不崩。
2. 原生 DH 的建筑需求不依赖 FarMesh 对象订阅；包协议/注册双方一致，异常半径、过期/跨世界/断连订阅不能引发越界准备。
3. 已选址城市在远方需求下沿真实规划分片施工，保护/日志/最终跨块形状和撤销保持；关闭需求释放取得时的票据。
4. 既有战区节点静态建筑可在原320格外准备，不调用武器place、不伪改n.placed、不更改AI战斗规则；布局、保护与后续近端流程一致。
5. 真实DH官方jar API签名及世界匹配验证；提交/超时/取消/过载行为可验证；不得把API success或抽样数据当作城市已显示的证明。
6. 全部队列、任务、lease、CPU工作有上限；取消/换世界/停服释放自己资源；卡死外部调用不增长线程。无同步整城加载/阻塞future等待。
7. 运行真实生产类的针对性行为回归，至少一条在旧生产路径失败；官方MC API编译与完整reobf/seal尝试分别记录。Forge/BSL/多人/实机帧时间与可见性没有运行则写未验。
8. 推送以冻结完整tree为基底，比较无无关删除；独立审查绑定准确SHA。没有同场景同画质数据不声明FPS提升或快于纯DH。

## 5 当前状态

- 基线文件逐 blob 校验 259/259，追加只读编译依赖同样比对 GitHub blob；发布从完整远端 tree 构造补丁，不推稀疏本地祖先。
- 代码实现：客户端 native/legacy/off、独立协议15需求、服务端有界 FULL/更新队列、公共 DH 适配、城市固定后端与静态据点分片已完成；专项已完成。
- GitHub：[Draft PR #31](https://github.com/shuixingyun806201590-collab/radaraddon/pull/31)，分支 `feat/dh-native-warzone-20261210`。最终源码候选 **fb1928b763f10c7f307ee9a4ebf81040ea8b5528**，tree `1b517e7c77fc6f0055870006fc91395378aad895`；后续仅文档/审查证据提交不改变此源码身份。相对冻结基线 ahead5/behind0、merge-base 精确相同，119文件=86新增+33修改，无删除/重命名，其中63个生产源码文件；[最终源码身份清单](../evidence/dh-native-20261210/final-source-manifest.json)。首轮98ed9910及其失败证据保留于[初始清单](../evidence/dh-native-20261210/delivery-manifest.json)。
- 整包构建已尝试但止于 Gradle bootstrap；`sealCores` 未执行、发行 jar 未产生、未部署。见 [完整构建记录](../evidence/dh-native-20261210/build-attempt.md)。

## 6 结果与自检

- [x] native 默认停止旧地形/对象/truth/粗块；DH 顶点 footprint 与 section 扫描停止；独立云的帧重置与投影信息保留；旧 group 晚完成按创建世界释放。
- [x] 需求包独立于 FarMesh，协议15/ID7/六字节格式；40tick心跳、默认4096格与服务端8192上限；非法输入、过期、换世界、无DH均有限处理。
- [x] 服务端 FULL 票据 radius0，getChunkFuture 由有界 dispatcher 调用；取消不取消MC共享future、不提前释放物理并发；MSPT超标仍清理。
- [x] 城市租约固定后端/世界，最终形状/曲线/修复/undo均汇入changed；静态据点没有改n.placed或调用武器激活。
- [x] DH 适配严格真实世界身份，唯一受限worker、超时熔断；成功仅SUBMITTED_UNCONFIRMED。
- [x] 旧客户端生产入口在回归条件下按预期失败；服务端grace/实际世界边界两项先观察失败再修复。
- [x] 已把实际API编译、边界fixture、完整构建失败与实机未验分开记录；没有FPS提升声明。
- [x] 候选已推远端并核对完整tree基底/祖先/文件清单。
- [x] 全新会话已独立审查已推源码及三轮返修；源码/专项无剩余已知缺陷，完整构建/合并与实机门槛仍未满足，见第8节。

已完成专项：

| 专项 | 实际证据 | 验证边界 |
|---|---|---|
| DH API/异步适配 | 151断言；官方2.4.5-b/API5.1与3.2.0-b/API7.0.1接口；真实MC API编译 | DH实现代理与MC行为边界受控，未测真实数据库/网络/画面 |
| 客户端 | 227 config/lease/真实FriendlyByteBuf + 37实际客户端/footprint/coverage路由断言；旧入口失败反例 | 所列生产类真实MC API编译，Forge/GL/相关模块为明确边界；未编整个Mesh/整包 |
| 服务端 | 101实际service/queue/backend/revision/lifecycle断言；18生产源码真实MC API编译并记录SHA256 | MC行为future/ticket、Forge/VS边界受控；真实API编译无net.minecraft替身 |
| 城市/静态据点 | 静态据点184、城市370、混合/pond14、近城shape18、编辑跨slice214（含200次重复等待）断言通过 | 真实MC类型；项目道路/票据边界明确替身；非游戏建城实测 |
| R1真实随包模板 | 12模板、8803方块/palette逐项核对，9017断言；旧command_l入口失败；独立修后复验 | 实际随包资源与MC类型，未启动游戏 |
| R2多城市填塘 | 实际CityBuild入口86,761断言；6/8城、已加载块、延迟捕获；旧6文件同入口失败；独立极慢捕获边界也有进度且票据排空 | 大量重复tick/owner断言，非86,761个独立游戏场景；世界/票据边界受控，驻留上限未扩大 |
| R3快速重开 | 原normal反例修后通过，poison控制仍不替换；独立核对74ce生产blob并复跑，server101/真实API18重跑通过 | 真实服务/适配器与公开API、受控生命周期；非完整Forge重启 |
| 完整reobf/seal | 实际尝试失败，记录未删 | wrapper补齐且blob核对后，缺Gradle8.1.1离线分发、网络不可达；另外缺完整项目libs/封存与整仓 |

工具与复跑说明见 [dh_native_poi](../../../tools/ai/dh_native_poi/README.md)。当前宿主缺Java17 ct.sym；专项使用-source17/-target17，不声称通过--release17或正式工具链门禁。

## 7 风险与未知

- 初次真实建筑准备仍有CPU/存储成本，DH原生队列和同步范围有各自限制。
- SUBMITTED_UNCONFIRMED 不提供客户端已可见证明，需游戏内最终验收。
- 本环境缺完整项目依赖和既有封存配置的可能性已在PR30留档；不以替身冒称整包兼容。
- 独立体积云保持既有配置与光影兼容条件；FarMesh高空天空/曲率/海平面圆盘/合成仍属legacy。native不能据此声称完整迁移所有旧视觉效果。

## 8 独立审查

全新会话对源码 `98ed99108d3402e1f3ffddc8fe7269b9d18b811d` 首审退回，见 [R0](../../../tools/ai/dh_native_poi/review/R0.md)。失败记录保留，不用后续通过覆盖：

- R1：真实随包cluster存在type/tags等metadata，旧增量loader误拒绝；原184合成JSON断言未覆盖该资源。已改逐token有界跳过，全部12真实模板/8803方块/真实palette核对，9017定向断言通过；旧源码真实command_l反例失败。已推 `6084967554e81ce52bcb057e2d62107a90c27bcb`，独立真实资源复验通过，见 [CAMPAIGN_R1](../../../tools/ai/dh_native_poi/review/CAMPAIGN_R1.md)。
- R2：多城市恢复durable填塘同时续持施工chunk，可占满6个READY槽并等待下一chunk，1000tick无进展。修复先恢复完整持久填塘、释放无关施工票，每城只持当前填充chunk且换块先退旧票；未扩大队列。实际CityBuild/准备队列/二进制intent入口的修前反例失败，修后6城与8城、已加载chunk、300tick捕获延迟、暂停/禁用/压力/切模式/恢复/clear检查通过，86,761断言含重复tick与租约检查；受影响城市370+14+18+214回归通过。见 [R2结果与源码身份](../../../tools/ai/dh_native_poi/campaign/pond-r2-results.json)。已推 `fb1928b763f10c7f307ee9a4ebf81040ea8b5528`；独立复核6个远端blob、修后实际入口及精确74ce旧文件反例，并另测持续captured=false的6/8城跨块推进与最终排空，R2关闭；[CAMPAIGN_R2](../../../tools/ai/dh_native_poi/review/CAMPAIGN_R2.md)。

主审已独立复跑服务端101、客户端227+37及旧客户端反例，并核对61个生产blob与远端候选一致。完整Forge/reobf/seal/实机限制仍成立。

### R3 正常快速重开存档

主审另复现已关闭的正常DH adapter被服务永久缓存（poisoned=false、旧worker已退出，provider已可提供新实例，service仍不可用），见 [R3完整记录](../../../tools/ai/dh_native_poi/review/R3.md)。最小修复在本地闭合时重新询问原factory；卡死熔断的实例仍不替换。根会话复跑normal/poison均通过，server101与18生产源码真实MC API编译通过；[结果](../evidence/dh-native-20261210/restart-r3.json)。已推 `74ce4f62d87991ed03bf0c8c956a41ff770c622d`，主审核对远端两个生产blob并独立重编译、复跑normal与poison对照，R3关闭；[独立修后输出](../../../tools/ai/dh_native_poi/review/evidence/R3-fast-server-restart-after.txt)。R2也已在fb1928b独立复验关闭。

### 最终分层结论

[独立最终审查](../../../tools/ai/dh_native_poi/review/FINAL.md) 绑定 `fb1928b763f10c7f307ee9a4ebf81040ea8b5528`，固定8项分别保留证据及未验边界。源码及可执行专项复审无剩余已知缺陷；这不是 REVIEW.md 所指可直接合并的无条件“通过”。完整 reobf/seal、发行jar、实际Forge/DH/BSL/多人/帧时间与远方可见性仍未完成，PR保持Draft，不合线、不部署、不声称FPS提高。后续只需在具备完整依赖/封存配置的项目环境完成这些实际门槛；协议15要求双端同构建并完整重启。

## 用户确认合线（2026-12-10）

用户在获知完整发行构建与实机未验状态后明确回复“直接合线”。按依赖顺序通过正常PR合并操作将PR31合入integrate-20261014，合并提交 `20d9b76576a382522ce604ada09b846adfba97e3`，随后天气PR32合入 `1e31611bdcff52d48ae0aaf19944692954bbb07f`。两条PR均为merged/closed；合并后的完整tree与已归档天气候选0ca14c7一致，没有修改已审生产字节。

这是用户明确授权的代码整合，不代表reobf/seal、实机或FPS验收已补齐。既有审查报告、固定验收和构建失败记录保留；没有生成发行包、没有部署。
