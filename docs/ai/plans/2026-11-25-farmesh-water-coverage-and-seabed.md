# FM-WATER：原版 / DH / FAR-MESH 水体覆盖、海床补位及光学一致性

- 日期：2026-11-25（SGT）
- 状态：评审意见与实施计划，未实现、未独立运行验收。
- 文档提交前分支 HEAD：`feat/farmesh-client-stutter-water@050a5c846ecac5636f3e9a911ec8a77cfc0c0759`。
- 依据：用户提供的 v_water_noon v3v8_freeze / v3v8_head 对比截图及 Opus 修法截图；结合此前 FAR-MESH 源码评审。此次未逐行核对最新水面 shader，因此具体着色根因、已实现状态和 API 仍需开发者验证。
- 关联计划：`docs/ai/plans/2026-11-25-farmesh2-hybrid-terrain-streaming.md`（`feat/farmesh-after-freeze`，commit `defba22c0136e6318fc97bf0a0f63420f17170df`；本分支未必已含该文件）。
- 决策：**认可 Opus 的短期海床补位方向，不推翻现有修法；将区块数据存在判定升级为有效水面覆盖判定，防止重复着色、黑块与性能回归。**

## 1. 问题及原因假设

用户指出：斜视时部分区域没有可见海床，导致水面颜色偏浅；对比图中原版近水与 FAR-MESH 远水间有明显的块状蓝色边界。Opus 的方案指出：原版半透明水在 FAR-MESH 已着色水面上再次混合，造成颜色不一致；在原版水面下改画暗海床背景，让原版水自身完成透明合成。

这是合理的工作假设，但不应仅凭图像断定所有色差都来自重复混合。先对同一相机和水域记录 vanilla 水面、vanilla 海床、DH 水面、FAR-MESH 水面/海床各 pass 的覆盖与颜色；区分几何遮挡、透射、重复混合、光照、Fresnel、LOD 及错误深度数据。

重要区别：
- 海床不在屏幕内、被裁剪、被水遮挡，与世界空间中海床数据不存在，是不同状态。
- 无海床数据不等于浅水，不能把 missing depth 默认为 0。
- 同一水体沿不同视角可以有合理的反射和吸收变化；不应出现与区块网格形状一致的突然变色。
- Opus 的截图是设计说明，不证明已经实现或实机修复。

## 2. P0：保留 Opus 最小修法，先验证合成正确性

在原版半透明水实际覆盖的区域，将 FAR-MESH 的角色从完整水面着色改为仅提供缺失海床/水下背景；未有原版水面有效覆盖的区域继续使用完整 FAR-MESH 水面，已绘制的真实海床应优先。

注意：
- “画暗海床”是为原版透明混合提供适当背景，不是再画一个不透明水面遮住真实几何，也不是给整区块加黑色平面。
- 背景应随有效海床高度、光照、底材质和水深变化；深海可使用稳定的低亮度光学背景，不能默认纯黑，也不能对所有海床采用同一压暗常量。
- 确认正确的 render stage、depth test/write、混合方式及 FBO，避免补位层遮住原版真实海床、岛屿、舰船、玻璃、粒子、AIRC 舱室或其他透明几何。
- 不能在原版已经完成水面混合之后再简单覆盖暗色；必须验证底层绘制与透明合成的先后顺序。在 BSL/Iris/Oculus 中，光影透明合成不一定等于原版 alpha 混合，需要独立适配和验收。
- 同一个像素的水面应有唯一有效着色责任（边缘过渡可按受控权重组合），不能把两套完整水面着色直接叠加。
- 先做无需协议变更的最小验证，保留原有水面和用户认可的昼夜/日落效果，以独立开关进行 A/B。

可用原版简单 alpha 合成作为诊断近似：
```
C_out = alpha * C_vanilla_water + (1-alpha) * C_background
```
这是简化示意，不代表 BSL 或所有渲染路径精确遵循此公式。先测背景、混合前后颜色，避免凭肉眼反复调蓝色。

## 3. P0：Coverage 状态不能只看客户端有没有区块

Opus 提议按客户端拥有区块数据的掩码区分，以免加载中出现黑块。这比仅按距离判断好，但数据已到达不等于水面已绘制。

| 状态 | FAR-MESH 应采取的行为 |
|---|---|
| 无真实区块 / DH 有效水面覆盖 | 完整水面补位（前提：有有效预测或真实水域信息） |
| 数据到达，尚未构网或 GPU 上传 | 保留完整水面，不提前切暗海床 |
| mesh 已上传但当前视图未有效绘制对应水面 | 保留必要补位，不能只以 GPU 驻留为充分条件 |
| vanilla 水面有效覆盖，缺失底部背景 | 为透明水提供水下背景，不再叠完整水面颜色 |
| vanilla 水面及真实海床都有效 | 真实海床及水面优先，不覆写真值 |
| DH 水面有效覆盖 | 按 DH 的实际水体混合路径决定背景或交接，不假设 DH 与 vanilla 相同 |
| 新覆盖失效、区块卸载、转向或重新构网 | 保留可用旧层直到替代覆盖就绪，按 generation/revision 安全回退 |

工程建议：
- 把数据状态、GPU residency、当前帧实际水面覆盖区分开。以 render section / tile 的增量事件维护粗粒度 ready mask；必要时使用对应透明水面 pass 的更细覆盖掩码，而不是用整块 section 中有水来判定每个像素。
- 先查当前 Forge/Embeddium/DH 版本可提供的渲染就绪与水面覆盖信号，核对数据生命周期。若公开 API 不够，做带版本检查的适配 spike；不假定所有接口存在。
- 共享 FAR-MESH 2.0 TerrainCoverageManager 的状态与 revision 设计；短期可有独立 WaterCoverageManager，最终应共享覆盖信息，避免重复维护三份队列。
- 未收到可靠渲染状态时保留连续覆盖，并记录降级行为。不要采用“收到 chunk packet 就切暗色”的方式宣称已解决黑块。
- 不关闭 DH，不用浓雾或缩短视距隐藏问题。

## 4. P1：世界空间海床 / 水深数据与有效性

在当前 tile 色码和高度数据的基础上验证 WaterDepthAtlas（名称建议），优先复用已有数据布局，确定有收益后才引入新协议/纹理：
- waterSurfaceY、seabedY（必要时 min/avg/max 作为统计）、bottomMaterial、waterType、validMask、source、revision。
- 对已生成区域优先真实区块或可验证 DH 数据，未知区域使用精确基础地形或标记过的预测值；父层 fallback 只在水域类型和空间覆盖一致时使用。
- 不在海陆边界直接把无效样本、岛屿和海底平均；有效性过滤需随 LOD 共享，避免 atlas 邻槽污染、边缘插值生成假浅海。
- 数据缺失和底部不可见分开处理。有效深度为 waterSurfaceY - seabedY；无可靠数据则取消真实底色贡献，使用有界的默认深水光学背景。默认深水只作视觉兜底，不是对真实海床深度的宣称。
- 内陆湖泊、河流、浅滩、非标准海平面和不同维度不能统一按全球 seaLevel 分类。
- 现有 `DhGroundTruth` 的颜色真值不能代替几何/水深真值；如扩展 schema，走 FAR-MESH 2.0 数据层计划及明确的通道版本兼容，不在当前小修中强制扩展网络。

## 5. P1/P2：水面材质的光学分层

只对 FAR-MESH 自己拥有着色责任的完整水面实施；当 vanilla/DH/BSL 已负责水面着色时，不重复施加反射、体积散射或吸收。

可采用简化、能量权重一致的线性颜色模型（参考式，不要求立即实现）：
```
mu = clamp(dot(N,V), epsilon, 1)
L = depth / max(cos(theta_refracted), epsilon)
T = exp(-sigma * L)        // 可逐 RGB 通道；有效深度、折射方向
F = Fresnel(N,V)
C_transmitted = C_volume * (1-T) + T * C_bottom
C_surface = F * C_reflection + (1-F) * C_transmitted
```
- 底部无效时用深水极限（T=0 的视觉近似）或可靠父级深度；不把无效数据当浅水。斜视反射可合理增加亮度，不能承诺所有角度必然更暗；底部透射使用折射后的方向，不能无限延长路径。
- 上式为简化吸收/散射近似，真正复杂海洋光学无需在本次实现。
- 水深决定透射和底部贡献，Fresnel 决定反射比例，昼夜与天气决定入射光；避免任意加权导致重复能量。线性空间合成并与现有颜色编码、曝光和大气透射保持一致。
- 原版海床补位路径应输出合适的背景色，不输出完整 C_surface；不反向解出不受约束的负 RGB 或硬性纯黑。
- 优先解决覆盖、海床及水色连续性，之后才考虑波纹和反光升级，不能因美化重新引入每秒卡顿。

## 6. P0：性能门禁与调试

用户已反馈每秒卡顿、最低帧严重下降，本修复必须避免增加长帧：
- 不每帧扫描所有已加载区块、DH 数据库或重建整张 atlas；增量 dirty region、稳定资源池、限额上传、旧有效覆盖保留。
- 不在 render thread 强制加载区块、同步等待 worker、同步 GPU readback 或 glFinish；避免每帧大量对象分配。
- 使用已有 `DhGroundFrameClock` / status / resetstats（确认最终版本存在）；新增 coverage update、mask upload、seabed draw、water composite 独立时间及上传 bytes/队列积压。GPU timer query 延迟读取。
- 调试视图（默认关闭）：water owner (vanilla / DH / FAR-MESH / none)、render readiness、bottom valid/source、water depth、bottom contribution、Fresnel、最终混合前后色差。
- 在无光影的路径先完成最小补位。BSL 需遵循现有 ShaderPipelineCompat 和 GL 状态约束；不得绑定 FBO 0、破坏 deferred 或覆盖真实近景。
- 与旧版和 DH-only 固定航线 A/B：记录 1%/0.1% low、P99/P99.9 帧时间、>50 ms 长帧、GPU 时间与额外 CPU 开销。不得将每秒最低 FPS 误称 1% low；本修复不能产生新增周期性卡顿。

## 7. 验收矩阵（先固定同 seed、坐标、相机、jar、渲染设置）

| 场景 | 验收 |
|---|---|
| 用户红圈原机位（noon freeze/head 对比） | 去除与 chunk 边界一致的异常色块；近远海水自然衔接 |
| 相机俯仰连续扫过平视/下俯/俯视 | 海床可见性变化不造成不合理的颜色突跳 |
| 深海、浅滩、海岸、孤岛、湖泊 | 深浅由有效空间数据与光学表现决定；不把 missing 判浅水 |
| 已加载但未构网/未上传、卸载与回头 | 无黑块闪现、无可见水面覆盖空洞 |
| DH 与 FAR-MESH 交接，真实海床与 DH 海底剖面 | 无重复水色、错误遮挡和大范围水面断层，正常几何仍可见 |
| 白天、夜晚、雨天、日落 | 保留既有正确光照与用户认可的日落，夜间无新增亮带 |
| 无光影 / BSL 对应版本，水上与水下 | 透明度及遮挡正确；不可用路径明确标注，不宣称通用兼容 |
| 100 / 250 / 400 m/s 高速飞行、急转和升降 | 帧时间无新增周期尖峰；录制原始逐帧数据及视频 |

比较必须用实际用户 jar/硬件复测；台架截图只作为可重复的补充。颜色误差可先建立固定区域线性 RGB / 亮度与边缘梯度指标，冻结旧正常参考，再确定阈值；不得为了通过而放宽原有无感 LOD 约束。

## 8. 任务拆分

- [ ] WATER-0：在红圈机位分别禁用底色/水面贡献做诊断，核对真实渲染顺序与覆盖，证实重复混合假设。
- [ ] WATER-1：实现 Opus 最小海床补位修法，验证正常海床自然遮挡及水面只着色一次。
- [ ] WATER-2：将 loaded mask 改为可验证的 render-ready / water coverage 状态，解决加载、卸载和高速切换黑块。
- [ ] WATER-3：纳入 DH 水面覆盖与透明路径，统一交接；保持 DH 开启。
- [ ] WATER-4：有效海床深度与材质数据、正确 fallback、光学参数分离；只在有必要时扩展 atlas / 网络。
- [ ] WATER-GATE：真实 GPU 同机位、同航线 A/B；质量及 low FPS 不回归后再合入统一 FAR-MESH 分支。

重点核对源码：`dhground/client/DhGroundMesh.java`、`DhGroundMeshBuild.java`、`DhGroundMeshDh.java`、`DhGroundMeshAfterPack.java`、`DhGroundMeshColours.java`、`DhGroundFrameClock.java`、`DhGroundTile.java`、`DhGroundTruth.java`、far_mesh shader（以实际路径为准）。保留已验证的 stutter 优化及现有 shaderpack 兼容边界。

**核心决策：短期按 Opus 补正确底色，但必须有正确覆盖状态；长期统一水体所有权和真实海床数据，而不是不停添加水色特判。本文只提交设计评审，不代表修复已经实现。**
