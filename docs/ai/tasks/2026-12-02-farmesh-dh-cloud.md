# FM-DH-CLOUD：实际 DH 区块归属与体积雾边缘

- 状态：复查重开；高速近区补空源码与隔离验证已推送；用户新增云轮廓闪烁/移动不连续，正追查优化历史。旧包海面缺口有独立代码反例，候选水面覆盖仍有已知阻塞；整包与实机待验。
- 执行：GPT-6 Astra Pro；独立审查/验证：本会话 coverage、cloud、shader 子代理交叉审查，不冒称外部模型已审。
- 基线/源码提交：`integrate-20261014@df5ab3729173cb34676942138a212cd703271ef0`。
- 隔离分支：`fix/farmesh-dh-ownership-cloud-20261202`；本地为相关文件快照，不是完整可构建工作树。
- 首轮源码提交：`fix/farmesh-dh-ownership-cloud-20261202@bd7eb7a94acd9421e42b02f578870761ae81b0b1`；完整远端父提交为上述整合基线，46 个预期路径已逐项核对。本轮高速补空交付见 §10。
- 构建负责人：本会话负责源码/GPU/Java 生产模块台架；整包仍须 Windows 构建负责人执行 `reobfJar --offline` + sealCores。
- 部署：无 Windows 游戏/既定部署目录访问，不能声称编译或部署游戏包；不改当前整合线。
- Owner：`DhGroundDhCoverage*`、`DhGroundDhFootprint*`、`DhGroundNearCoverage`/`DhGroundNearBackfill`、对应 DH optional mixin、`mixin/client/*TerrainAccess`、`DhGroundMesh*` 覆盖绑定、`DhGroundGlState`、`cloud/` 深度/体积合成、对应 GLSL、回归工具。共享文件仅追加 mixin 注册/守卫与本条交接。
- 相关技术卡：TK-023；不改 DH 配置/数据库/网络/存档/注册 ID，不占用其他业务模块。

## 1 目标与玩家可见结果
DH 已实际绘制的地面区块内，粗网格即使高于被铲平的地形、背景深度为天空，也不得出现；没有 DH/已编译地面接管的区域仍保留远景。地面雾不因远山细轮廓丢掉有效雾，也不能把无有效样本当可靠黑色数据。

## 2 已证事实
- 基线 `far_mesh.fsh` 与 `DhGroundComposite` 只有 vanilla 半径/编译块和 DH 屏幕像素深度判定；同一世界列的空气不能由该像素深度证明归属。
- 生产云 GLSL 在 Mesa llvmpipe/EGL 上复现：细地形边缘丢雾；resolve 无支持结果的 metadata.w 仍为 1；composite 接纳无效黑样本。证据见本卡结果。
- build.gradle 引用 DH 3.2.0-b，而 `DhGroundMeshDh` 用旧 2.4.5 RenderUtil 方法。需按官方 jar 字节码核对实际参数。
- TK-023 不变量：DH 只反射访问、不阻塞渲染线程查数据库、不写其配置；区域覆盖只能来源于实际成功上传并在本帧绘制的数据。

## 3 设计
- 从 DH 完成的当前相机 opaque pass 采集所选 GPU 容器；以该容器对应的最终 opaque 顶点数据记录实际 16 格列覆盖，不把部分有数据的 section 当作完整区域。
- 本帧世界/相机/维度校验，换世界和帧开头失效；覆盖图只包含成功上传且选中绘制的数据，不沿用上一帧。
- 纯 Java atlas 将实际覆盖矩形压入分层整数纹理；生产 fragment 以真实相机整数块坐标 + 局部浮点偏移剔除，适用于地面/水面/光影路径。
- 云共用同一深度与体积积分实现；重建记录有效性，最终合成遇到无支持像素时按该像素真实深度补算，保留有效无雾数据。
- 获取 DH 深度用本帧实际投影矩阵反解 near、有效 pass far；raw near 字段可能没经过 DH 的 7.5 限制。单独的几何 reach 估计不宣告深度可用。

## 4 验收（固定）
1. 完整旧 GLSL 在 all-sky depth 下保留 DH 已接管区块的粗地形；新完整 GLSL 在同一输入剔除地面和水面。
2. DH 未覆盖的相邻区块、负坐标、半开边界、较远世界坐标保持正确；部分 section 不误吞空白列。
3. 上传未完成、空 VBO、上一帧、不同世界/相机、异常回调不得伪造覆盖；缺少必要覆盖时明确状态，不以估算半径替代。
4. 实际 production cloud march → resolve → composite 四个交错相位不出现原有雾轮廓空洞；无效样本不污染有效数据；近地表遮挡和有效晴空保持正确。
5. 相关 Java 生产类编译/执行台架和真实 GLSL 编译/渲染都记录精确结果；旧错误必须明确重现。
6. 实机待验：机场平地向山方向、地面雾开关、DH 开关/距离变化、瞬移/换世界、光影开关、高空俯视及 GPU CLOUD_COMPOSITE 开销。
7. GitHub 隔离分支可审查；不把台架结果写成整包/游戏验证，不改验收项以消除失败。

## 5 首轮自检（历史结果，整体已按 §8 重开）
- [x] 已推送隔离分支，远端源码 HEAD / 父提交 / 46 个变更路径核对。
- [x] 生产模块台架结果与旧版失败证据写入仓库。
- [x] 首轮交叉审查及当时发现的问题已处理；后续水面阻塞仍见 §8–9。
- [x] 无协议/存档/注册变化，帧/世界状态清理完成。
- [ ] 整包 `reobfJar --offline` + sealCores（本环境尚不可执行）。
- [ ] 原场景游戏验证/部署（无目标环境，待实机）。

## 6 首轮结果（不代表后续水面问题已验收）
实现：实际 opaque 顶点覆盖采集、同代上传关联、本帧当前相机验证、整数 atlas 与各路径 fragment 剔除、旧路径自动延后到 composite；修正 DH 深度版本与实际投影、保持高空几何 reach；统一云深度/积分器并修复无效样本与细轮廓补算。

验证：[报告](../evidence/farmesh-dh-cloud-20261202/README.md)。真实 OpenGL cloud 13/13（旧 3 项失败），coverage 27/27（旧 15 个应剔除点均未剔除）；生产 Atlas 384467 断言、Texture/实际 draw 包装 117、coverage/上传/真实 DH position ABI 82、depth/geometry 99+101、CloudProgram include 15。Java 外部游戏 API 使用明确 fixture，不能写成整包编译通过。

没有本地 Windows 构建树、完整 compileOnly 依赖与离线 Gradle 缓存，`reobfJar --offline` + sealCores 未运行，游戏未部署/未验。代码未改协议/存档，不要求重新入库；集成后仍须按原构建规程全退游戏、换包并验原机场和高空。

支持核对过的官方 DH 1.20.1 2.4.5-b / 3.2.0-b 标准 OpenGL 结构；Mixins 由实际 class SHA 守卫，未知结构明确等待覆盖。最小空间归属为完全填满的 16 格区块，局部 subchunk 与纯透明表面保留原像素深度路径；不将它们扩张为已知实地面。

## 7 风险与未知
- 实机 Forge/DH/Oculus 回调时序与显卡性能必须补测；软件 GL 不能证明这些事项。
- 精确云补算的像素数量无固定上限，密集轮廓可能增加合成成本。
- 运行截图未给 jar 提交标识；本次基线是 GitHub 最新整合线，不能推断截图运行的代码版本。

## 8 审查结论
首轮审查：独立 shader 验证者确认修复 GL 原生上传失败未抛异常、进入 draw 前 active-unit 真实值/缓存不同步；当时 117 项通过。独立 cloud 审查者确认 raw near 与实际投影不同，coverage 实现者修正 raw128→actual7.5；当时 depth/geometry 99+101 通过。root 核对了 Mixins、官方 jar 指令、注册与报告哈希。后续海面反例推翻了“没有剩余已知代码阻塞项”的结论：这些首轮结果保留为历史隔离证据，不能视作整体修复通过。尤其验收 1 的水面预期缺少独立水体证据，必须补充海床与干地反例，不能用既有 27/27 抹去新失败。完整实机仍为 NOT_RUN。

## 9 用户追加与本轮固定交付

- 用户确认海面截图仍使用旧包，未换首轮候选；“单人正常”指另一个世界，非服务器同一存档。旧包确切源码标识未知。仅关闭 DH 渲染的同镜头对比尚未做，用户说明不急；不催用户，不据图断定存档坏了。
- 高速飞行时，未到达或未编译的近区允许 FarMesh 补空；已证实可替代的 vanilla/DH 世界列仍让位。低速保持用户原有严格近区策略。
- 本阶段实现每 tick 相机三维速度与服务端飞行/恢复肯定信号的客户端状态机，含滞回及世界/镜头/跳变复位；不耦合默认关闭的性能 flightGuard，不改服务器物理/网络协议。
- 同一帧锁存补空模式，同时控制 `FarVanillaSquare.w` 和 composite 的 `loadedHalf`；保持普通深度测试及实际世界列覆盖。
- 补足原 `DhGroundNearCoverage` 32 格圆形窗口外的实际近区覆盖，避免关闭半径方框后在大视距已编译地面重新露旧山；完整表面高度所需 section 必须已编译。采样需有界、可诊断，不查询 DH 数据库。
- 原版 `isChunkCompiled` 会按 ViewArea 槽位取模，必须核对实际 RenderChunk.origin，不能把另一位置的槽当成当前列。用两个只读 vanilla accessor/invoker 完成核对；已验证 Embeddium 0.3.31 的覆写按绝对 section key 查询，按已有 renderer marker 分流，不提前加载 optional Mixin target。
- 固定验证：旧输入近区未知格被拒、新高速未知格保留；真实 vanilla/DH 列快慢均拒绝旧山；近物体深度只遮后方像素；状态切换、垂直高速、慢速滞回、世界/镜头切换、传送、非法时间；G/W 同帧一致；宽视距、负坐标、孔洞和失效重映射。生产 GLSL/native GL 与生产 Java 台架分别保留源码哈希。
- 独立阻塞不混报修复：旧 `FarDhYield` 写零深度遮水；候选 opaque atlas 未区分水面即 discard、DOWN 面声明覆盖、DH shader 额外近距裁剪，以及未知 ownership 全局暂停。禁止用“只放开所有水面”掩盖问题，因为会给低于海平面的干地灌假海水。
- 服务器 `NONE → NaN → 不生成三角形` 是另一条可成立路径；缺本世界样本，仍为待区分假设。`holes=0` 只证明 tile key 有 live 代替，不证明 tile 内每格都有几何。不改世界、生成算法或缓存文件。

## 10 高速近区补空：本轮实现与验证

本轮源码提交：`fix/farmesh-dh-ownership-cloud-20261202@8bc79b80f4ed8dcc46316155979a6be3c85f1ccf`；父提交为 `34247b2e1e8feb92a6c1d2472464b060a0f2c096`，仅推进同一隔离分支。29 个预期文件路径与远端 blob SHA 已逐项匹配；整合线仍为原基线。

- `DhGroundNearBackfill` 每 tick 计算相机三维位移：达到 12 格/秒启用；低于 10 格/秒连续 3 秒退出。服务端飞行/恢复肯定信号也能立即启用。世界/相机身份变化、无效坐标、时间倒退/长暂停及大跳变重建基线，避免沿用旧速度。
- `DhGroundMesh` 在主绘制锁存一次状态，地面/水面复用；高速同时放开 `FarVanillaSquare.w` 与 composite `loadedHalf` 两道名义近距禁画，实际 vanilla/DH ownership 与像素深度仍生效。低速沿用现有配置策略。
- `DhGroundNearCoverage` 按实际客户端视距检查完整方形窗口，支持 RD 1–32，最多 65×65 列。完整 256 柱高度及需要的已编译 section 才能证明一列；不触发加载。原版核对 RenderChunk 的绝对 origin，Embeddium 0.3.31 使用已核实的绝对 section 查询。只读接口注册在客户端 Mixin 列表。
- 真实近区列压成矩形，与 DH 合并至原整数 atlas，不新增纹理单元。无可用近区后端时，仅保守留出有限近区方框；不因此暂停整个远景。原有 DH 全局未知暂停仍未解决。
- 每帧最多完整扫描 128 列，冷 RD32 的 4,225 列在台架 34 帧完成。pending 列不冒称已接管。缓存按绝对列坐标/区块身份/原始 heightmap 校验；移动、缩圈、不支持的 RD 均释放窗口外强引用。

| 实际验证 | 结果 | 边界 |
|---|---:|---|
| 生产运动状态机 | 156 通过 | Java 台架 |
| 生产近区采样、Atlas、实际访问接口 | 159/159 | 游戏外部类为明确 fixture |
| Texture/Atlas/真实 draw 包装 | 165/165 | 有状态 GL API fixture |
| 生产 Java 接线/锁存输出 | 53/53 | 旧 Mesh 接线精确复现 18 失败 |
| 上述 Java 输出驱动实际 GLSL | 89/89 | 旧接线 71 通过、18 失败；EGL/Mesa llvmpipe |

报告与源码哈希见 [证据目录](../evidence/farmesh-dh-cloud-20261202/README.md)。旧接线对照只替换 Mesh routing，不是运行完整旧 jar。固定上游 baseline 为 `df5ab3729173cb34676942138a212cd703271ef0`；此 partial 快照显式用本地 `HEAD@31212c16da85e7d28b8cf23a0ebfbd655d03b592`，四个已核对基线文件仅比远端多末尾一个 LF，见 `near-baseline-snapshot.json`。

独立审查与最终证据哈希核对已完成。整包 Forge 构建、实际 Mixin 应用、用户世界与飞行性能均 **NOT_RUN**。没有改网络协议、生成器或存档，不要求重新入库。此次近区策略不能宣称修复散落海面孔洞；§9 的水面阻塞继续保留。

## 11 新增云时间稳定性：历史追查阶段

用户报告云轮廓闪烁、移动略有顿跳，记得在性能优化之后出现；最新附件为静态局部云图，不能从单帧证明时间因果。仍需按其旧包语境区分历史运行代码与本分支候选。

本阶段固定追查：找到实际体积云优化提交与前后差异；核对每帧时间/风位移、四相位采样、history 重投影及有效性；用连续帧实际 GLSL 对照复现跳变，确定修法后验证运动连续性与已修的地形轮廓遮挡不回退。11-25 的平面云 OPT-5 记录不能直接当作当前体积云根因。真实 GPU 帧时与用户动态场景仍须实机，不能凭静态截图宣称修好。
