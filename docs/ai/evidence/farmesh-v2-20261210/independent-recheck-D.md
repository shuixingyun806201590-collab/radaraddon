# FarMesh V2：C / D 正式独立复审

正式主审：GPT `/root/v2_independent_review`；只读专项子审：`r1_recheck`、`r4_recheck`；日期：2026-12-10。主审和子审未参与生产实现，未修改生产代码或项目测试，未推送、合并或部署。主审亲核远端身份、旧断言差异，并重新编译、亲跑 R1b、R1c、R2/R2b 的真实生产行为。

## 结论：驳回 D，局部修复后复审

本结论绑定 **D `5642f0eb0d6e724a75f12bb395092e30c7967289`**，生产和工具与 **C `fa0549cab509dc408d68bada485d5ffe4295d9a7`** 完全相同。**当前 D 不得源码合线。** 原 R1 的主要退场路径已修，但仍有高优先级的 R1b 来源权威范围绕过，以及中优先级的 R1c 等待项丢失。两个新增反例均编译成功后行为失败，主审已经独立重编生产文件确认。

R2 近端城市完成、R2b 分片间新增形状依赖、R3 旧运行器依赖清单和 R4 专服气候色恢复，在本轮限定的源码/专项范围内可以关闭。该结论不把完整 Forge 构建、封存、部署、实际 BSL / Create / VS / 多人场景或 DH 同画质性能标为通过。B 首审驳回历史保持不变，见 [首审记录](independent-review.md)。

## 1 远端身份、基线与合并树

主审直接读 GitHub ref、Git commit/tree、PR、compare 和任务卡；按需读取目录树，未递归完整大仓库。实现者的 manifest 只作辅助，未代替远端核对。

| 项目 | 独立核验结果 |
|---|---|
| 整合目标 | `integrate-20261014@46068567dff2feaa89b531ae1cfbf71cabaa4a99`；本轮开始及收尾读取都未推进 |
| C | `fa0549cab509dc408d68bada485d5ffe4295d9a7`；唯一 parent 为 B `f879b986dbb5692579b98d8c7d3ade99c6c452b7`；tree `d32ccb9e4a75f1e855928264889777bc662ce98e` |
| D | `5642f0eb0d6e724a75f12bb395092e30c7967289`；唯一 parent 为 C；tree `f0f66ff8bf460be25d5097696c89419f1696901a` |
| B→C compare | ahead 1 / behind 0；156 文件，21 生产、26 工具/测试，无删除文件 |
| C→D compare | ahead 1 / behind 0；只有任务卡、交付 README、AGENTS_HANDOFF 三项文档变化，零生产/工具变化 |
| C / D 的源码子树 | `src=90f000e9c150cd12b0fead9eea301a62cbfd6828`、`tools=24b65662adb0763e2168cb8da29120bf006cd3c3`，两提交分别完全相同 |
| target→D compare | ahead 4 / behind 0；merge-base 等于准确 target；297 个文件，无删除文件 |
| 本地运行输入 | 在后续返修开始前逐一计算交付文件 Git blob：297 / 297 匹配 D，其中生产 69、工具/测试 50；没有以稀疏 HEAD 代替远端身份 |
| 固定验收与任务卡 | D 任务卡 blob `c23c7342e2fbf25fa74e75f57fadc95f621ddafb`；与 B blob `deef1351863db86958482dfad7ff998d8127284f` 的 §4 七项逐字相同 |
| PR #30 | 收尾仍为 D / target，open、draft、未 merged、`mergeable=true / mergeable_state=clean` |

本地稀疏快照不能诚实生成完整 `git merge-tree`，本轮没有声称运行过该命令。真实 GitHub 测试合并对象 **`04484969289d9edb859558c02757c4187e5b26f6`** 的两个 parent 是 **target 与 D**，其完整 tree **等于 D 的 `f0f66ff8…`**。结合 target 是该链准确祖先、compare behind=0，在 target 未推进时合并树与被审 D 等价。该关系只证明基线和文件内容，不能代替下述行为审查。

原始证据：[远端 commit/tree/compare/PR](independent-recheck-D/remote-D.json)、[297 文件逐 blob](independent-recheck-D/local-remote-D.json)、[固定七项逐字核验](independent-recheck-D/task-fixed-acceptance.json)、[收尾 ref/PR](independent-recheck-D/end-remote-D.json)。

## 2 R1b：驻留粗页的权威检查被当前绘制范围绕过（高，阻断）

位置为 D 的 `DhGroundObjectCoarse.allowsFine:60–65`，尤其 `live != null && near(...meshObjectsRadius())`；`DhGroundObjectClient.canRetire:502–506` 在新增细成员提交前调用它。实际已驻留粗 LIVE 的来源/修订约束只在父页当前可画时执行，却允许在半径外的接收/驻留宽限内提交较弱来源的细页。

主审重新编译 D 的 7 个 R1 生产文件，运行以下状态机：

1. server revision 20 的 fine 与 coarse 都成功提交；fine 先在完整 coarse 证明下合法退场。
2. 两层 CPU 记录被驱逐，但 server20 coarse GPU LIVE 仍驻留。该 CPU 压力边界与交付专项采用相同的显式夹具，未修改生产容量常量。
3. 相机在父页左边界外默认半径加一格，即 `x=-2049`；DH revision 9000 新 fine 实际通过生产 accept/build/upload。
4. 相机移动两格到 `x=-2047`；生产 coverage atlas 得到 `owners=12`、fineCount=1，但 fine 的 proof 不能替代 server20 的 proof。

亲跑输出：

```text
just outside draw radius: fine DH9000 admitted=true, server20 parent retained=true
camera moves 2 blocks inside: owners=12, fineCount=1, fine supersedes retained server parent=false
AssertionError: range-gated admission lets DH fine mask stronger retained server LIVE after camera movement
```

这不是仅有两位覆盖计数：既有 `far_mesh.fsh:503` 在 fine ownership 存在时 discard coarse，因此回到范围后实际显示来源优先级更低的细数据，违背“服务端真实结果优先”和新的逐块提交身份契约。相同来源旧 revision 也应受同一规则保护。

**最小返修：** `allowsFine` 对仍驻留的对应 coarse LIVE 成员无条件检查来源/修订，不以当前 draw radius 豁免。`committedReplacement` 仍须保留范围检查，因为撤下可见旧 fine 必须有当前可绘制替代。这两个判断的用途不同，不能一并删除范围约束。新增准入与末次上传提交都必须继续经过该门闩。

证据：[主审重新编译 exit 0](independent-recheck-D/R1-main-compile.log)、[主审行为 exit 1](independent-recheck-D/R1-main-range-failure.log)、[原探针](independent-recheck-D/R1-RangeAuthorityCheck.java.txt)。另归档可以在正确拒绝新 fine 时正常通过的同条件回归版本：[RangeAuthorityRegression](independent-recheck-D/R1-RangeAuthorityRegression.java.txt)，它在冻结 D 上仍 [编译成功](independent-recheck-D/R1-range-regression-compile.log)、[行为失败](independent-recheck-D/R1-range-regression-D-failure.log)，避免把“修后不再接受候选”误报为夹具失败。没有改动交付测试来掩盖此问题。

## 3 R1c：其他唤醒入口会清丢仅有 GPU 的等待组（中，须修）

位置为 D 的 `DhGroundObjectClient:204–205`（移动相机组）、`:297–298`（外部 coverage 变化）、`:492–493`（其他组提交后释放容量）。三处分支仍以 `hasMembers(key)` 筛选，之后无条件 `WAITING_ROOM.clear()`；而新 `parentCommitted:519–521` 已使用 `hasMembers || LIVE.containsKey`。

当一个细组的 CPU 成员全部退掉、GPU 尚需保留等待真实粗父时，它属于合法的 LIVE-only 等待项。一次与该组无关的外部覆盖变化就会清掉它，之后真实父页提交也无法再次发现该组。

主审在同一套新编译 D 生产 classes 上亲跑，编译 exit 0、行为 exit 1：

```text
all CPU members evicted: WAITING=true, DIRTY=false
unrelated external coverage change: WAITING=false, DIRTY=false
actual parent commit: WAITING=false, DIRTY=false, fine still retained=true
AssertionError: external coverage wake discarded LIVE-only blocked group before real parent commit
```

这一路径会保留旧画面，因此该探针不证明立即出现空洞；它证明父提交的恢复契约失效，CPU 已退的旧 GPU 组不能按预期释放容量。**最小返修：** 所有唤醒入口共用 `hasMembers(key) || LIVE.containsKey(key)`，或者保留未被唤醒的有效 LIVE 等待项；分别覆盖外部 coverage、相机变化、其他组缩小三个入口。不要通过清空旧 LIVE 或放宽退场证明解决。

证据：[主审编译](independent-recheck-D/R1-main-wake-compile.log)、[主审失败](independent-recheck-D/R1-main-wake-failure.log)、[探针源码](independent-recheck-D/R1-WaitingWakeCheck.java.txt)。主审在执行者继续编辑前已保存 D 的 7 个 R1 源文件、Git blob/SHA256 和重新编译的 classes；身份见 [D 源码记录](independent-recheck-D/R1-D-source-identity.json)、[主审编译输入](independent-recheck-D/R1-main-source-identity.json)。

## 4 已通过的局部返修与测试反查

### R1 已修部分

子审从 D 重新编译原 lifecycle 与新增 retirement，**26 + 1047 次断言通过**。主审读取完整门闩代码、不可变 proof、粗页提交、最终上传复核和 shader 使用。容量压力时旧 fine 保留、同组遗漏成员保护、服务端优于 DH、同源修订、父页实际提交后唤醒、末上传前父页撤回等原专项覆盖路径成立，但不能抵消 R1b/R1c 的新增失败。

1047 中包含 192 次逐块覆盖以及重复的接收/夹具状态断言，不是 1047 个独立游戏场景。GL upload/close、网络、模型是明确的可控边界，不是实际显卡/Forge 故障注入。见 [26 项](independent-recheck-D/R1-lifecycle.log)、[1047 次](independent-recheck-D/R1-retirement.log)、[子审明细](independent-recheck-D/R1-focused-review.md)。

### R2 / R2b：关闭源码缺陷

主审重新运行当前 city 套件，**370 + 18 + 214 次断言全部通过**。近端最终形状使用 loaded-only 有界游标，缺邻块保持 BUILDING；8 tick 与 240 tick 等待后，邻块出现可恢复原版窗连接并最终 BUILT，无准备票据调用。reset、clear、转远程路径释放/丢弃 localShapes；远程路径保留有限租约。分片扫描后发生 stone→pane 编辑时，每次 apply 重新登记并检查当前依赖，缺邻不推进形状游标；远程下一步准备新依赖，近端继续只读已加载块。214 中 200 次是等待断言。

主审也以远端 B 原 Build/Work/FarWork 源码，配**同一份新行为断言**重新编译，编译成功后分别失败于“缺邻必须保持 BUILDING”和“同步读取缺失块 16,8”，不是编译错误。三个旧源的 Git blob 与前次远端归档一致。实际 Minecraft 形状算法与生产 builder/write/shapes 均参与；Level、规划器、票据、玩家是公开说明的台架边界，未扩大为整座 Forge/Create 城市验收。

证据：[370](independent-recheck-D/city-370.txt)、[18](independent-recheck-D/city-near-18.txt)、[214](independent-recheck-D/city-edits-214.txt)、[B 编译](independent-recheck-D/city-B-compile.log)、[B 近端失败](independent-recheck-D/city-B-near-failure.log)、[B 分片失败](independent-recheck-D/city-B-edits-failure.log)。

### R3：关闭运行器缺陷

旧 capture runner 只增加实际生产依赖 `Edit` 与 R4 的 `BiomeTint`，原 ObservedCaptureChecks 行为断言未改。主审对 D 重新编译并通过 **195 次断言**，含真实磁盘失败处理边界。见 [编译](independent-recheck-D/legacy-capture-compile.log)、[195 项](independent-recheck-D/legacy-capture-195.log)。该运行器中的网络版本是显式编译边界，不用它宣称验证了真实 channel 14 注册；交付的另一路 actual Network/Netty 专项负责该证据。

### R4：关闭专服气候恢复的源码缺陷

主审读取 common helper、palette/capture 与客户端 Materials，核对公共 API、语义版本和 bounded cache。子审从 D 新编译，实际重跑 **客户端 67,397、palette 795、common 74、lit terrain 14、material 29、DH 3.4 source 195**，均通过。旧 A/B Chunk/Codec/Materials 配旧真实专服导出编译成功，在同一客户端颜色断言上失败：`7fb238 != 79c05a`。新旧 fixture 与原专服二进制逐字节一致，31 项当前输入匹配 D，10 项旧输入匹配 A。

普通气候以精确 colormap 索引传输，明确 override（含黑色）、swamp 世界坐标噪声、dark forest 修饰、固定桦/云杉叶和水色分别保留语义；同 BlockState 的多种 tintKind 独立计入 512 palette 上限，513 项完整拒绝。helper 的弱 key 气候缓存上限 512，不读取 PNG 或引用客户端类；客户端 Materials 在乘纹理色之前统一 resolve。网络 14、body/disk 3、source stamp +3 同步升级。

67,397 的主体是 32,896 合法索引 × 两张官方 PNG；测试真实执行 NativeImage/STB 解码和原版 reload listener 的 prepare/apply，**未渲染游戏场景**。本轮没有再次启动 DedicatedServer，也未重跑 DH 3.2；原始专服及 3.2 证据继续保留，独立新跑的是已记录二进制的消费链与 3.4 接口/响应 fixture。四乘四 biome 采样、模组 BlockColor、群系混色和完整 Forge 资源事件链仍有边界。

证据：[客户端](independent-recheck-D/R4-client-67397.txt)、[旧反例编译](independent-recheck-D/R4-before-client-compile.txt)、[旧行为失败](independent-recheck-D/R4-before-client-failure.txt)、[palette](independent-recheck-D/R4-palette-795.txt)、[common](independent-recheck-D/R4-common-74.txt)、[DH3.4](independent-recheck-D/R4-source34-195.log)、[输入身份](independent-recheck-D/R4-current-input-identity.txt)、[旧源身份](independent-recheck-D/R4-old-source-identity.txt)。

### 旧断言没有放宽

主审直接从 B 取回 C 修改的 13 个旧工具/测试文件，逐一对比已验证的 D blob。运行器只补真实依赖/新增测试；网络断言随协议 13→14，仍拒绝前版；codec/disk 新增旧版本拒绝，CRC 恢复当前版本后才破坏内容，避免把版本拒绝误记 CRC 通过；生命周期夹具增加来源身份，原 26 断言未减；CityFarChecks 只扩展 player 边界；DH 现有 override/缺列断言仍保留并另加 climate。没有删掉旧行为断言或降低预期。见 [完整 B→D 旧测试差异](independent-recheck-D/old-assertion-diff-B-to-D.txt)。

## 5 固定七项逐条结论（D）

| 固定项 | 审查状态 | 证据与未完成边界 |
|---|---|---|
| 1 未探索真实数据、已有存档/DH | 部分 | 真实官方 DedicatedServer 未探索 FULL 原链路的 5373 spans/321 树段及释放记录保留；R4 后真实专服再导出，独立 DH3.4 195 通过。DH 3.2/3.4 使用实际 API 加响应 fixture，未跑活 DH 数据库和完整 Forge 原地补齐。 |
| 2 材质、群系 tint、光照与天气模式 | 部分；R4 源码缺陷已关闭 | 专服普通草叶的气候恢复已有实际 PNG/重载与旧行为反例。受控非 Minecraft 整图、面均色、近似 AO/太阳遮挡证据不等于用户城镇/森林、晴雨昼夜、BSL 最终画面；完整资源包/模组染色及群系 blend 未验。 |
| 3 多层覆盖、失败、淘汰与交接 | 部分；R1b/R1c 未通过 | 26+1047 原专项通过，新增范围权威和等待恢复失败由主审亲验。实际高速/落地、DH 共存整图未验；当前 D 不能合线。 |
| 4 城市一致性、保护撤销与外部世界 | 部分；R2/R2b 已关闭 | 主审 370+18+214 通过、B 同断言行为失败。原池依赖/持久化证据和战区外规则保持；真实 Forge/Create 完整施工、保护与撤销未验。 |
| 5 格式、世界/连接、取消与预算 | 部分 | 当前 common/disk、source Edit 及旧 capture 新跑通过；协议 14 交付专项和真实服务器票据归零/停服记录存在。2+20 tick 光照复核不是任意堵塞屏障，多人、Forge 事件和 VS 真船环境未验。 |
| 6 官方 API、行为反例、审查和完整构建 | 部分 | C/D 远端身份、真实合并树、旧生产行为反例及本轮独立复审均完成；D 仍因 R1b/c 驳回。旧完整构建尝试未进 reobf/seal，当前仍缺完整本地源树、17 项 pinned 项目 libs 与既有封存配置；无新 jar、无部署。 |
| 7 DH 同画质实机性能 | 未完成实机对照 | 2048 默认细节、4096 可配置不保证 4 km 满细节驻留；极密 2 km 多页退到 128 step 是容量让步，64 km 粗地形不是建筑细节距离。不得宣称更快、更远同画质或用户目标已最终完成。 |

构建说明应采用更新后的 [前提复核](build-prerequisites/README.md)：正规代理的 Gradle/STB HEAD 已可达，历史 wrapper Network unreachable 不能被扩写为永远无法下载；但缺 pinned 依赖和既有 seal 输入仍使可部署整包没有成立。本轮未重复已知无法完成的整包构建。此前大陆冷路径约 1.824 秒、逐帧约 51468 条 ownership 排序、有限但可达 262144 条 coarse prune 的实际尾延迟仍未被这些模块专项消除。R4 的 copy 是协作式时间界限，日志最大 12.262 / 4.851 ms 不能称为 2 ms 硬上限。

## 6 可复现性与下一次准入

本轮原始输出按字节复制，未修改结果。45 个原始文件的来源和 SHA256 见 [证据清单](independent-recheck-D/evidence-manifest.json)；R4 的完整运行命令在 [R4-commands](independent-recheck-D/R4-commands.txt)。主审的常规入口为：

```sh
python tools/ai/farmesh_v2_city/run_city_checks.py --runtime /workspace/scratch/9486b68cb995/continent-real-runtime --reference /workspace/scratch/9486b68cb995/farmesh-v2-runtime/source-ref --output /workspace/scratch/9486b68cb995/farmesh-v2-independent/recheck-city
python tools/ai/farmesh_objects_capture/run_capture_checks.py --runtime /workspace/scratch/9486b68cb995/continent-real-runtime --output /workspace/scratch/9486b68cb995/farmesh-v2-independent/recheck-legacy
python tools/ai/farmesh_v2_render/run_lifecycle_checks.py --output /workspace/scratch/9486b68cb995/farmesh-v2-independent/recheck-r1
```

R1 新探针用本轮 `recheck-r1/classes` 的显式边界和官方 JOML 作依赖；主审另把冻结的 7 个 D 生产文件及探针用 `java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17 -proc:none` 编到 `main-r1-range/classes`，该目录放在 classpath 最前，随后 `java -ea` 运行 `RangeAuthorityCheck`、`RangeAuthorityRegression` 和 `WaitingWakeCheck`。准确路径和文件身份在归档日志及 manifest 中。R2 旧反例将远端 B 的三份真实生产文件和同一份新测试编至 `recheck-city-B/classes`，放在新 city 公共边界 classes 和 official MC classpath 之前运行。后续复跑须恢复指定远端 SHA，不能直接把共享工作树后来的修改当成 D。

执行者应局部修复 R1b/R1c，保留本次失败和 B 首审；重新推送准确源码与交付 SHA 后，再核实际远端差异、同场景反例、相关 lifecycle，以及目标是否推进。R2/R3/R4 在输入未变化时可沿用本轮独立证据，不必重复无变化的全圆/GL 压力。**当前结论只有“驳回 D、修后复审”，没有预先批准后续候选。**
