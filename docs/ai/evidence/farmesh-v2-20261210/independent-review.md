# FarMesh V2 独立远端审查

正式审查者：GPT `/root/v2_independent_review`；日期：2026-12-10。只读子审查：`render_review`、`source_review`。主审及子审均未参与本轮实现，未修改生产代码、既有测试、远端分支或 PR。主审独立核对远端并亲自重新编译、运行下述两个生产行为反例。

## 首审结论：驳回当前候选，修复后复审

当前审核 head 为 **`f879b986dbb5692579b98d8c7d3ade99c6c452b7`（B）**，其生产/测试代码等于源码 A `1789d7a10607c261c877dc45dc1a914077273352`。**不能合并当前 B**：R1 违反已提交完整替代后才撤旧的不变量；R2 是本轮新增近端城市形状更新回归；R3 使交付列出的旧回归命令无法在最终源码上编译。执行者修复并推送准确新 SHA 后，主审再核远端差异、反例和相关回归。下面保留首审失败，不以之后的修复覆盖历史。

即使返修通过，允许源码集成也不等于用户目标全部达成。完整 Forge 构建/封存/部署、BSL 与真实整合包画面、多人压力、DH 同画质性能比较继续是独立未完成项。

## 1 远端交付、基线与试合并核对

主审使用 GitHub 只读 API 直接读取 PR、branch ref、Git commit/tree 与 compare；没有采用实现者给出的 SHA 清单替代远端核对。

| 对象 | 亲核结果 |
|---|---|
| 整合线 | `integrate-20261014@46068567dff2feaa89b531ae1cfbf71cabaa4a99`，审查时未推进 |
| 完整基线 tree | `a8f7b6c19dffdd4e166c4c840f19264910480866` |
| A 源码 | `1789d7a10607c261c877dc45dc1a914077273352`，唯一 parent 为上述基线，tree `0196cfe1ba7192b73cc308fcc2c3ed42e1b54091` |
| B 交付记录 | `f879b986dbb5692579b98d8c7d3ade99c6c452b7`，唯一 parent 为 A，tree `d2b44dc3d12a53d4909989bd975e66ced47f504a` |
| A/base compare | `ahead=1 / behind=0`，merge-base 等于卡头基线；166 个文件，无删除文件 |
| B/A compare | 16 个文档/日志/PNG 变化，无 `src/` 或 `tools/` 变化；两提交的整个 `src` 和 `tools` subtree SHA 也分别相同 |
| B 文件核验 | 按需逐目录 Git tree 读取，未递归巨大完整仓库；179 个交付文件全部找到，逐一计算本地 Git blob SHA，**179/179 相同**，其中生产 67、工具/测试 37 |
| 任务卡 | B 的 blob 为 `deef1351863db86958482dfad7ff998d8127284f`；A/B 的 §4 固定七项逐字相同，§5 明示完成程度和环境限制 |
| PR #30 | `open / draft / merged=false / mergeable=true / mergeable_state=clean` |

本地 `6fb51050` 是稀疏快照，不能诚实运行出完整仓库的 `git merge-tree`。本审查没有伪造该命令结果。替代验证是：精确 target 是 A 的唯一 parent，B 又以 A 为唯一 parent；GitHub 的真实测试合并对象 `9aad0bb487bb365c9af6421c917516e43ffe8181` 的两个 parent 是 **target 与 B**，其完整 tree 恰为 **B 的 `d2b44dc3...`**。因此在当时 target 未推进的条件下，合并结果与已核验的 B 树等价，专项运行的生产文件即该合并树文件。仍检查了改动入口的语义，而不把“无文本冲突”当成行为通过。若 target/head 后续变化，此等价关系须重核。

远端完整记录：[remote-evidence-B.json](independent/remote-evidence-B.json)；逐文件核验：[local-remote-identity-B.json](independent/local-remote-identity-B.json)；测试合并对象：[remote-merge-equivalence-B.json](independent/remote-merge-equivalence-B.json)。

41 个原有改动文件的真实基线 blob 也独立读取并与本地 HEAD 比对。例外与提交者说明一致：`CampaignCityFellLevel` 在真实基线存在而稀疏快照缺失；`DhGroundGlState` 稀疏快照空行不同。主审另取这两个真实基线原文核 diff：FellLevel 仅增加远程伐木标志和更新 flags 分支；GlState 实际语义变化为纹理单元 7→9。旧光照反例所用四个生产文件的 blob 均与真实基线相同。见 [基线核验](independent/base-identity-independent.json)。

## 2 已确认问题与返修要求

### R1 阻断：细 GPU 淘汰没有完整已提交替代证明

**场景：** 粗层一次真实 `VertexBuffer.upload` 故障注入使 coarse lane 按生产逻辑进入 quarantine；细层继续正常上传，达到 192 组上限后又有更近组进入。

**错误结果：** `DhGroundObjectClient.makeRoom:494–505` 直接移除 victim 并 `retire`，不核已提交粗父或外部实际覆盖。主审重新编译生产状态机后实跑：chunk `(80,-28)` 从细层已有覆盖变为 `ownership=0`，`fineCpu=true / coarseCpu=true`，原预测地形可能重新露出。不是仅丢失缓存、编译错误或人为更改容量常量。

同组细候选提交处 `DhGroundObjectClient:473–478` 同样未检查替换时丢掉的旧成员，需要共用同一保护。已有 `prepareFine` 只等待现存且步长大于 16 的粗页；粗父完全不存在时允许细层先出现可以合理，但随后不能未经确认就撤下该细层。

**要求执行者修复：** 任意细组撤销或部分成员替换前，逐 chunk 核实同世界、实际已提交、覆盖范围有效的替代；无替代则保留旧组并推迟新候选。内部粗父应带提交时的不可变来源权威和修订证明，不可拿当前 CPU 缓存冒充 GPU 内容；相同来源新修订可替旧修订，服务端来源可替 DH，反向不允许。粗父提交后应唤醒等待候选，保留 CPU/GPU 总预算。补缺父、父延迟/失败、同组丢成员、来源/修订陈旧与容量压力的行为回归。

证据：[主审编译 exit 0](independent/R1-main-compile.log)、[主审行为 exit 1](independent/R1-main-failure.log)、[原反例源码](independent/R1-EvictionCoverageCheck.java.txt)。所运行的是生产 fine/coarse/geometry/atlas，GL、网络、模型为显式故障注入边界；不宣称真实显卡驱动故障测试。

### R2 中：近端城市跳过的窗墙连接形状不会重试

**场景：** 普通近端城市的玻璃窗在区块边缘，西侧玻璃已加载，东侧无计划的邻块尚未加载。新 `CampaignCityWork.reshape:154` 为避免同步取块直接跳过全部形状更新。

**错误结果：** `CampaignCityBuild:423 / 435` 的近端分支仍直接将城市判为 shaped，`tick:93` 对 BUILT 提前返回。主审实际运行 `BUILDING → Build.tick → Work.write/reshape → doneChunks → BUILT`，没有手设完成状态；东侧块随后加载，继续 tick 10 次，西连接仍为 false，而官方 `Block.updateFromNeighbourShapes` 得到 true。输出 `calls=1 / completedChunks=1 / planCursor=1 / observedWest=false / expectedWest=true`。

已从 B 远端读取 `CampaignCities`、`CampaignCityRepair`、`CampaignCityWireFix`、`CampaignCityRoofFix`，核实常规完成城后台仅做损坏记录修复、链条清理或屋顶朝向，并无通用窗形补扫。

**要求执行者修复：** 为被跳过的近端形状保留有限待办，邻块可读时在预算内补做，再允许完成或在完成城入口继续处理；不得恢复同步加载邻块。覆盖缺邻→稍后加载、完成状态、远端与近端路径，不破坏保护/撤销。

证据：[主审编译 exit 0](independent/R2-main-compile.log)、[主审行为 exit 1](independent/R2-main-failure.log)、[加强反例源码](independent/R2-NearShapeBuildCheck.java.txt)。Minecraft 形状算法是真实官方类，ServerLevel/规划器/存档仍是明确夹具。

### R3 中：交付旧回归运行器漏掉最终生产依赖

文档中的 `tools/ai/farmesh_objects_capture/run_capture_checks.py` 编译清单缺新增 `DhGroundObjectEdit`，最终 Store 引用它导致六个 `cannot find symbol`。主审按原命令实跑退出 1，不能把这一轮写成 195 项通过。

**要求执行者修复：** 只补依赖清单，保留全部旧行为断言，重跑并更新最终候选的原始证据。先前 195 项日志不能替代收尾后 Store 的可复跑验证。见 [真实编译失败](independent/R3-legacy-runner-compile-failure.log)。

## 3 固定七项逐条状态

以下状态针对当前 B，不删改任务卡 §4，且不把模块台架或源码审查等同整合包实机验收。

| 固定项 | 当前审查状态 | 证据与边界 |
|---|---|---|
| 1 未探索真实数据、已有存档/DH | 部分 | 官方 DedicatedServer 原始链路记录 5373 spans、321 树段、FULL 非 ticking 及退票；独立 source 3.4 192 项通过。实际 DH 服务响应为 fixture，未启动活 DH 数据库；完整 Forge 订阅原地补齐未验。 |
| 2 材质、群系 tint、阴影及多天气模式 | 部分 | 主审采集 72、复杂光地形 14、材质 29 项通过，旧 capture 光照行为反例确实失败；已查看受控四格整图和实际 GLSL 证据。材质为纹理面均色，AO/太阳投影为近似；专服无显式 override 的草/叶色在颜色表未初始化时退到固定值，不能说所有群系色已准确实现。BSL、用户实际城市/森林、资源包色调未验。 |
| 3 多层覆盖、失败、淘汰与交接 | 部分；R1 未通过 | 现有独立 lifecycle 26 项通过，但新的真实生产状态机容量/父失败反例失败。已有几何/像素/阴影窗口证据不覆盖这个组合；须返修。实机高速/落地和 DH 共存整图仍未验。 |
| 4 城市一致性、保护撤销、外部世界 | 部分；R2 未通过 | 独立现有城市 370 项通过；池依赖 566、原池 12112、持久化 190 的原始证据已核。发现新增近端缺邻形状回归。未改战区外生成器；真实 Forge/Create 整座城建造、保护与撤销未验。 |
| 5 格式损坏、世界/连接、取消/背压 | 部分 | 主审新 codec/disk/光照与来源生命周期专项通过；独立 source 192 项覆盖编辑/最终租约 27。实际原版长持有后重复改灯 23 tick 确认、取消物理 permit 归零及正常保存停服日志存在。多玩家、Forge 事件、VS 真船环境未验；2+20 tick 是有限复核而非任意拥塞完成屏障。 |
| 6 官方 API、反例、审查、完整构建 | 部分；R3 未通过 | 新模块官方类编译及旧 capture 行为反例有效；独立远端审查已做并发现 R1/R2。旧回归命令当前编译失败须修。完整 `reobfJar --offline` 尝试在取得 Gradle 分发时失败，未进入编译/sealCores；无完整 Windows libs、无新 jar、无部署/实飞。 |
| 7 DH 同画质实机性能 | 未做实机对照 | 有覆盖/预算/容量计数与对照步骤；默认细节半径 2048、最大配置 4096 不等于 4 km 满细节驻留。极密页退到 128 步是容量让步；64 km 粗地形不算建筑距离。不得声明比 DH 更快、比截图更远且同画质已达成。 |

## 4 测试反查与独立运行记录

- 主审核对所有已修改旧断言。旧 codec 变化是 OBJ2 header/span 和对应损坏字节偏移；旧材质溢出输入随新硬上限扩到超限一层，仍拒绝整块；网络改为接受 13、拒绝 12；旧客户端/几何断言文件未改。未发现通过删断言或放宽预期制造通过。
- 真旧生产光照反例使用四个与远端基线 blob 一致的生产文件。**编译成功后**，保持相同方块/空气，只改变光输入，旧实现 `sameContent` 错认相同并失败；V2 同探针通过。见 [旧编译](independent/capture-baseline-compile.txt)、[旧失败](independent/capture-baseline-counterexample.txt)、[V2 通过](independent/capture-current-counterexample.txt)。
- 主审重跑 V2 capture 72、lit terrain 14、material 29，全部通过；各自原始输出在 `independent/capture-current-*`。受控性能数字仅本次 JVM 观察，不作 FPS 推断。
- 主审重新编译原 lifecycle 并通过 26 项，随后对同套生产状态机运行 R1 强反例；城市 R2 也由主审重新编译 Work/Build 再执行，两个行为失败均已亲核。
- source 子审使用官方 MC + DH 3.4 重新编译/运行 192 项；现有 city 370 项重新通过。主审检查了其测试边界、失败场景与关键生产代码。没有重复全部无变化的百万像素/逐块压力或真实服务器长运行。
- 旧 capture/packet/disk/store/revision 回归首审为**编译失败**，未计通过；这是 R3 的明确待修项。

主要重跑命令（从仓库根目录，输出目录须为新目录）：

```sh
python tools/ai/farmesh_v2_capture/run_checks.py --runtime /workspace/scratch/9486b68cb995/continent-real-runtime --output /workspace/scratch/9486b68cb995/farmesh-v2-independent/capture-current
python tools/ai/farmesh_v2_capture/run_baseline_counterexample.py --baseline /workspace/scratch/9486b68cb995/radaraddon-far-objects --runtime /workspace/scratch/9486b68cb995/continent-real-runtime --output /workspace/scratch/9486b68cb995/farmesh-v2-independent/capture-baseline
python tools/ai/farmesh_objects_capture/run_capture_checks.py --runtime /workspace/scratch/9486b68cb995/continent-real-runtime --output /workspace/scratch/9486b68cb995/farmesh-v2-independent/capture-legacy
python tools/ai/farmesh_v2_render/run_lifecycle_checks.py --output /workspace/scratch/9486b68cb995/farmesh-v2-independent/main-lifecycle
python tools/ai/farmesh_v2_sources/run_sources_checks.py --runtime /workspace/scratch/9486b68cb995/continent-real-runtime --dh /workspace/scratch/9486b68cb995/farmesh-v2-runtime/DistantHorizons-3.4.0-1.20.1-fabric-forge.jar --output /workspace/scratch/9486b68cb995/farmesh-v2-independent/source-subreview/sources
python tools/ai/farmesh_v2_city/run_city_checks.py --runtime /workspace/scratch/9486b68cb995/continent-real-runtime --output /workspace/scratch/9486b68cb995/farmesh-v2-independent/source-subreview/city --reference /workspace/scratch/9486b68cb995/farmesh-v2-runtime/source-ref
```

R1 反例在上述 lifecycle 新编译 classes 上，再用 `java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17` 编译 `EvictionCoverageCheck.java`；classpath 为该 classes 加官方运行时 `org/joml/joml/1.10.5/joml-1.10.5.jar`；运行 `java -ea -Xmx768m ... com.yourname.radaraddon.dhground.client.EvictionCoverageCheck`。R2 的完整本地重跑入口是 `/workspace/scratch/9486b68cb995/farmesh-v2-independent/source-subreview/near-shape/run.py`，其编译实际 Work/Build，依赖 city 台架已声明的 Level/规划边界。返修应将这些行为加入持久的项目回归。

## 5 非阻断但必须保留的限制与风险

1. 专服普通群系的 tint 回退是当前实现限制，不只是“没拍截图”。按面材质、固定叶色与显式 biome override 的保留可成立，完整气候色与资源包自定义 tint 未由现有人工数组测试证明。
2. `DhGroundDhCoverageTexture.bind` 每次收集逐 chunk ownership；`DhGroundDhCoverageAtlas.update:51–64` 在相同帧判断前仍排序全部记录。2 km 约 51468 条的稳定视角每帧成本未被 ingress 微基准涵盖。`DhGroundObjectCoarse.prune` 每 20 tick 遍历有限但最高 262144 条 cache，须真实负载采样尾延迟。
3. 官方原版 server 没加载 Forge、战区 Mixin、Create 或 VS；此前大陆冷路径约 1.824 秒风险仍在，不能由原版 worldgen 运行消除。
4. 对象最大 body 为 263965 B，单玩家/全服 tick 发送额度覆盖合法单包；这些有限总量仍可能带来显著内存/网络负载。未测多人整合包，不给吞吐和零卡顿承诺。
5. DH 的两版实际接口/字段与响应 fixture 不等于活 DH 数据库。光影 after-pack 使用自有高度遮挡，没有接入 BSL shadow map。受控 PNG 明确标注非 Minecraft 截图，主审不把它提升为用户截图目标验收。

## 6 复审记录

待执行者修复 R1、R2、R3 并推送新候选。复审前继续保持 PR 草稿，不授权当前 B 合线。

### 2026-12-10：C / D 正式复审，仍驳回 D

上述为 B 首审当时的原记录，保留不改。本轮已对源码 C `fa0549cab509dc408d68bada485d5ffe4295d9a7`、交付 D `5642f0eb0d6e724a75f12bb395092e30c7967289` 完成正式独立复审。**D 仍不得合线**：R1b 在绘制半径外可绕过驻留 server coarse 的身份约束，移回范围后旧 DH fine 遮住它；R1c 的旧唤醒入口会清丢 CPU 全退但 GPU 仍驻留的等待项。主审重新编译 7 个 D 生产文件，两个反例均编译成功后行为失败。

R2/R2b 城市完成与分片依赖、R3 旧运行器、R4 专服普通草叶的气候色恢复，在所述源码专项范围内关闭；首审 §5.1 的专服固定回退限制已经由 R4 修复，但完整 Forge/自定义染色/BSL 等边界仍保留。297 个交付文件逐 blob 匹配远端 D，C/D 的整个 src/tools 子树分别相同，固定七项未改，target 未推进；真实 GitHub 测试合并 tree 等于 D。完整复审、固定七项状态、新旧行为反例和环境更新见 [C / D 复审报告](independent-recheck-D.md)。后续必须发布新准确 SHA 后再审，不能将当前失败追记为通过。
