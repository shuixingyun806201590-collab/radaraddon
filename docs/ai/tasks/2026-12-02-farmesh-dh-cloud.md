# FM-DH-CLOUD：实际 DH 区块归属与体积雾边缘

- 状态：代码/隔离验证完成，已推送隔离分支；整包与实机待验。用户直接要求 GPT 接手反复修复失败的问题。
- 执行：GPT-6 Astra Pro；独立审查/验证：本会话 coverage、cloud、shader 子代理交叉审查，不冒称外部模型已审。
- 基线/源码提交：`integrate-20261014@df5ab3729173cb34676942138a212cd703271ef0`。
- 隔离分支：`fix/farmesh-dh-ownership-cloud-20261202`；本地为相关文件快照，不是完整可构建工作树。
- 源码修复提交：`fix/farmesh-dh-ownership-cloud-20261202@bd7eb7a94acd9421e42b02f578870761ae81b0b1`；完整远端父提交为上述整合基线，46 个预期路径已逐项核对。
- 构建负责人：本会话负责源码/GPU/Java 生产模块台架；整包仍须 Windows 构建负责人执行 `reobfJar --offline` + sealCores。
- 部署：无 Windows 游戏/既定部署目录访问，不能声称编译或部署游戏包；不改当前整合线。
- Owner：`DhGroundDhCoverage*`、`DhGroundDhFootprint*`、对应 DH optional mixin、`DhGroundMesh*` 覆盖绑定、`DhGroundGlState`、`cloud/` 深度/体积合成、对应 GLSL、回归工具。共享文件仅追加 mixin 注册/守卫与本条交接。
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

## 5 自检
- [x] 已推送隔离分支，远端源码 HEAD / 父提交 / 46 个变更路径核对。
- [x] 生产模块台架结果与旧版失败证据写入仓库。
- [x] 交叉代码审查完成并修复阻塞项。
- [x] 无协议/存档/注册变化，帧/世界状态清理完成。
- [x] 整包 `reobfJar --offline` + sealCores：Windows 构建负责人完成，见下方本地部署记录。
- [ ] 原场景游戏验证/部署（无目标环境，待实机）。

## 6 结果
实现：实际 opaque 顶点覆盖采集、同代上传关联、本帧当前相机验证、整数 atlas 与各路径 fragment 剔除、旧路径自动延后到 composite；修正 DH 深度版本与实际投影、保持高空几何 reach；统一云深度/积分器并修复无效样本与细轮廓补算。

验证：[报告](../evidence/farmesh-dh-cloud-20261202/README.md)。真实 OpenGL cloud 13/13（旧 3 项失败），coverage 27/27（旧 15 个应剔除点均未剔除）；生产 Atlas 384467 断言、Texture/实际 draw 包装 117、coverage/上传/真实 DH position ABI 82、depth/geometry 99+101、CloudProgram include 15。Java 外部游戏 API 使用明确 fixture，不能写成整包编译通过。

没有本地 Windows 构建树、完整 compileOnly 依赖与离线 Gradle 缓存，`reobfJar --offline` + sealCores 未运行，游戏未部署/未验。代码未改协议/存档，不要求重新入库；集成后仍须按原构建规程全退游戏、换包并验原机场和高空。

支持核对过的官方 DH 1.20.1 2.4.5-b / 3.2.0-b 标准 OpenGL 结构；Mixins 由实际 class SHA 守卫，未知结构明确等待覆盖。最小空间归属为完全填满的 16 格区块，局部 subchunk 与纯透明表面保留原像素深度路径；不将它们扩张为已知实地面。

## 7 风险与未知
- 实机 Forge/DH/Oculus 回调时序与显卡性能必须补测；软件 GL 不能证明这些事项。
- 精确云补算的像素数量无固定上限，密集轮廓可能增加合成成本。
- 运行截图未给 jar 提交标识；本次基线是 GitHub 最新整合线，不能推断截图运行的代码版本。

## 8 审查结论
独立 shader 验证者确认修复 GL 原生上传失败未抛异常、进入 draw 前 active-unit 真实值/缓存不同步；最终 117 项通过。独立 cloud 审查者确认 raw near 与实际投影不同这一阻塞，coverage 实现者已修并验证 raw128→actual7.5；depth/geometry 99+101 通过。root 复核实际 Mixins 与官方 jar 指令顺序、JSON 注册、GL 状态保护及报告源码哈希。没有剩余已知代码阻塞项；验收 1–5 的隔离证据及 7 的远端交付已完成，验收 6 的完整实机仍为 NOT_RUN，不记 PASS。

## 9 Windows 构建与海猴部署（2026-12-02）

- 用户明确要求构建替换。上游 bd7eb7a94 + 文档34247b2e1；实际源码 `96ce83fadd8ac5723a8158277d34443942ae4409`，仅额外附加沿用的 DhGroundHeapReport final变量捕获编译修复。
- 完整reobfJar/sealCores成功；封存资源/无明文核心、CRC、clean身份、cloud/depth.glsl与volume.glsl打包核对通过。
- 0.1.7.0包 108848239 字节，SHA-256 `21F5B1A4A8EFB4F364C9993CA8931804DBF0206D6F690631133D4D1FCBB66AE3`，已替换海猴。
- 旧107B7FA8备份D:/CodexBuilds/releases/0.1.7.0-20261202-bd7eb7a9/previous；父目录保存新包、build.log/build.json/deployment.json。复制哈希一致，画质/启动配置未改。
- 未启动游戏、未重复隔离测试；实机场景、DH/Oculus回调、显卡性能仍为NOT_RUN。只完成构建和部署，不能改判验收6通过；其他包/专服未部署。
