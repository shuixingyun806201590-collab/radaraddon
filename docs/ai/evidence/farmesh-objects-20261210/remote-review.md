# FarMesh 真实建筑与树林：远端正式审查

审查者：`/root/far_objects_review`。日期：2026-12-10（Asia/Shanghai）。

**结论：通过源码合线。** 审查对象为已推送的源码候选 `6f24df48d82d7afe78dec3e7ff755cca7901abca`，交付记录补齐后的分支 head 为 `88f872529530cf45644f88bf0ff587d26a7912a1`。没有剩余的本轮源码合线阻断。完整 Forge/reobf/seal、目标整合包实机与部署未通过或未执行，不能把本结论写成游戏版本已经构建、替换或实机验收完成。

这份记录接续 [独立预审](independent-review.md)。预审文件保留实施时的状态；本文件才是对远端已交付候选的正式结论。

## 1. 交付物与真实基线

审查者直接读取 GitHub 分支、commit、compare、各层 tree、manifest 和 PR 元数据，没有只采用执行者口述。

| 核验项 | 实际结果 |
| --- | --- |
| 分支 / PR | `fix/farmesh-objects-20261210` / [PR #29](https://github.com/shuixingyun806201590-collab/radaraddon/pull/29) |
| 真实基线 | `integrate-20261014@c57c2044605964261ce9250d631cb0f65562fa44` |
| 源码候选 | `6f24df48d82d7afe78dec3e7ff755cca7901abca`，唯一 parent 为上述基线 |
| 源码候选完整 tree | `485c13bc05499ab87598e0202099eafef134a33d` |
| compare | ahead 1 / behind 0，merge-base 为 `c57c2044`；87 个变更路径，没有删除或额外世界生成改动 |
| 补交付记录的 head | `88f872529530cf45644f88bf0ff587d26a7912a1`；相对候选只改任务卡一份文档 |
| head 完整 tree | `8d2413dff93447003e39f03941b7fc5be4526afa` |
| 生产文件身份 | manifest 中 **41/41** 个生产文件的本地 SHA-256 正确，逐文件 Git blob 与真实远端 tree 完全相同 |
| manifest 身份 | 本地与远端 blob 都是 `ceb641742bdcf6713fc9ded10e0105cda76225ad`；SHA-256 为 `922e3c952a585b25a6bf19a10543a9897379ea19aafc8047b2aef152bb695a77` |

最初候选任务卡第 5 段仍是待填写提交号，审查要求补齐后才收结论。`88f8725` 已把实际分支、候选 SHA、PR、parent、tree 写入该段；固定验收没有删改。远端逐文件比对和服务器试合并身份保存在 [remote-identity.json](remote-identity.json)。本地稀疏 `c002e5b` 没有被当作发布基线或整合树。

## 2. 固定验收逐条核对

以下“完成”指任务卡要求的代码、模块行为和明确边界的验证；实机边界另列，未混写为通过。

| 任务卡第 4 段 | 状态 | 审查者复跑和核对的证据 |
| --- | --- | --- |
| 1. 真 MC palette / BlockState 的建筑、树林、空气和材质 | 完成模块验证 | `ObservedMaterialReview` **29** 项有名断言；实际 Capture/MC palette 保存独立屋顶、木墙、奇数坐标一格树干、冠底空气、樱花色、含水楼梯、玻璃、水/岩浆、同高度改色、完整空快照。几何测试进一步检查桥底和外露竖墙 |
| 2. 完整复制、溢出保旧、存盘与旧世代 | 完成模块验证 | `ObservedCaptureChecks` **195** 断言重跑通过；实际 palette copy、codec、文件 CRC/损坏/版本、Store 完成转移、generation 拒绝、空替换、revision 稳定、关闭/重开以及真实写失败后拒绝旧盘回填。超限不发布半份快照 |
| 3. 生产几何、预算与真实 GLSL | 完成模块验证 | `ObjectGeometryReview` **80** 项通过；官方客户端真实 BufferBuilder 再执行同组 **80** 项通过。真实 EGL/Mesa 编译链接及 **20** 个像素断言通过。16-chunk 完整地层组分别 9,114 / 22,536 顶点，远低于 262,140 上限 |
| 4. 订阅、范围、限额与恢复 | 完成代码及边界状态验证 | `ObjectClientReview` **79** 项通过；服务端实际 FriendlyByteBuf、spiral/range/队列、10 tick 最新 token 合并、传送、8192 sent 热点保留、通道 12 检查通过。GPU 淘汰后无新包恢复、RD32 外环驻留、资源 reload 和全局覆盖收缩重播均有状态断言。多人 TPS、真实飞行帧时没有测量结论 |
| 5. 模块/API 编译、独立审查及完整构建分层 | 完成分层记录 | 本次重新编译生产 common/server 与新 client 模块；官方 MC 1.20.1 API 检查通过，Forge/网络传输/VS 等替身边界写明。整包尝试在 GradleWrapperMain 缺失处失败，见 `full-build.txt`；reobf/seal 和游戏部署不算通过 |

本次正式复跑使用已与远端逐文件核对相同的生产源码，重新输出类文件；没有把执行者旧的 class 目录当作本次通过。可复跑工具与既有原始证据继续保留。正式复跑合并小日志见 [remote-review-checks.txt](remote-review-checks.txt)，包含真实写失败注入的预期日志；该异常是被测试的路径，不是未解释的测试失败。

服务端输出的 1,329,639 assertions 主要是扫描坐标穷举，不将其表述为同样数量的独立测试案例。并发运行 JVM 的 perf-data 文件锁警告和 deprecated API 提示均未造成编译或测试失败。实际场景预算只排除普通地层整组必然溢出的具体风险，不代表游戏帧率。

## 3. 自己运行旧代码反例

正式审查另外从真实 `c57c2044` 读取旧版 `far_mesh.vsh/fsh/json`，三个 Git blob 分别是 `57cd6e7445fc0c8d31fdfdf5c148352ede676c96`、`0c9d6c8163bcd8b1604ae5b340e4cdbd0eea7c82`、`8c62862e347eab4d7e82eb773376dc4fd17c83a8`。它们与本地 `c002e5b` 中对应三文件逐字节身份一致，因此用该本地 ref 执行 `run_baseline_counterexample.py --ref c002e5b`。

旧生产 shader 在同一个红屋顶输入上真实编译、链接并输出 **`(47,140,47,255)`**，`observed roof uses actual red RGB` 断言失败。只允许旧 shader 没有新增的 `FarObject` uniform，没有改变颜色断言或旧 shader。新版严格工具随后独立运行：红屋顶 **`(218,36,12)`**、竖墙 **`(165,28,9)`**；B 遮旧地面/水但不自遮物体，R/G 仍能遮物体；海床深度和草地 atlas 不污染对象，20 项全部通过。

这是软件 OpenGL 驱动的实际像素结果，不是源代码字符串检查、生成图片或 Minecraft 实机截图。新增材质/geometry 状态测试并不假称能直接在缺少新增类型的旧版本编译；明确可运行的旧行为反例就是上述生产 shader 试验。

## 4. 语义、生命周期与失败处理

预审发现并修正的一格细结构遗漏、旧绿坡吞墙、GPU 淘汰后不恢复、RD32 近区挤占全部槽、软订阅锚点、旧磁盘 owner 竞争等问题已记录在原预审中。本次正式检查没有发现新的源码阻断，重点复核了后补的这些路径：

- `DhGroundObjectWatch` 保留 8192 项 access-order sent 元数据，10 tick 内保存最新续订请求，不丢掉客户端唯一一次新 token。
- `DhGroundObjectStore.restored/install` 保留磁盘 revision，只有真实新内容才递增；旧 generation 结果可以抬高序号 floor，但不能安装旧几何。`DhGroundObjectDisk` 写失败后，后续及已完成但尚未交付的读取均作为 miss，清 loading 而不复活更高 revision 的旧文件。实际目录占位造成的文件替换失败已验证。
- shader 注册 callback 只置 `RELOAD_PENDING`；下一 client tick 才清旧世界/连接/worker generation 和重订阅。覆盖缩小时的重播只由全局 DH/vanilla 政策收缩触发，普通 R/G 编译变化和 B 自身变化不持续重置服务端扫描。
- 新对象范围只读取已加载真实区块，后台只用 detached palette；不知道的建筑没有被随机补造。一格实体段保留屋内、桥下和冠底空气，完整对象覆盖发布与 GPU 事务绑定，失败/未知/超限保旧。
- 没有修改刷物品、经济、退款或船创建逻辑。新独立通道为 12，世界 epoch、连接、维度、订阅与 revision 分工保留；VS 世界坐标和船坞 guard 未绕过。磁盘操作留在 worker，全局采集与发送额度不按玩家无限相乘。

## 5. 试合并与环境限制

按规范实际调用了 `git merge-tree --write-tree c57c2044... 88f8725...`。本地稀疏副本没有真实 commit 对象，命令退出 1；不能把这条本地命令报告成成功。

为核实完整树，审查者直接读取 GitHub 对 PR #29 生成的真实试合并 commit **`38ca1222c78f70d3fc93794878b0e9c2ae5ea7fd`**：两个 parent 恰为 `c57c2044...` 和 `88f8725...`，tree 为 **`8d2413dff93447003e39f03941b7fc5be4526afa`**，与交付 head 完全相同；PR 状态 `mergeable=true`、`mergeable_state=clean`。这是服务器实际试合并结果，不只是根据分支名猜没有冲突。本轮重跑所核对的生产源码在该完整试合并树中没有改变，因此没有额外合并语义差异待测。

仍需后续真实整合包验证：首次加载/卸载返航、旧存档重新经过、拆建或烧树、F3+T、DH 开关、光影、高速飞行和多人专服。旧 DH 数据库未迁入新对象层；未重新加载过的区域仍使用原地形预测。2048 格是有预算的请求上限，不保证整圆一格 LOD 全部驻留。

既有近区 G 证明只证明最高 surface 所在 section 已编译，不证明高楼每个垂直 section 都已画；高楼/大树分 section 到达的交接属于明确保留的实机检查项。当前实现是 MapColor/群系色的方块体素 LOD，不是完整纹理、精细方块模型或 DH 全功能。

**允许将本次已核候选合入整合线。** 合并者应使用已核 head，若生产源码再变则复审变更部分；仅追加这份审查及合线状态文档无需重新扩大测试。保留完整构建、封存和部署未完成的状态，不改写为通过。
