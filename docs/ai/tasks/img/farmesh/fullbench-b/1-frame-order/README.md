# 台架B · 1 抓帧定序（GL 实际顺序与写入目标）

**证据等级：整机台架已验**（apitrace 实录 + 游戏内逐阶段读像素；单帧、静止机位）。llvmpipe 软件光栅，帧时间无意义，本页只谈顺序与写入。

## 环境（三态共用）
- jar：`feat/farmesh-client-stutter-water` = `feat/farmesh-unified-composite` @ **00173fd90**（含 d8cb3965a），`reobfJar`+`sealCores`，**BENCHKEY 不可部署**，SHA-256 `bae52ac9…e4ee126`。
- 整合包 `bench/pack-jars` e245836（检出的 166 个文件 SHA 全对）；Forge 47.3.32；DH 2.4.5-b（`e29c5d6a…`）；Embeddium 0.3.31；Oculus 1.8.0。
- 世界：seed -6920831520268182253（`/seed` 已核对），**新建 fbb，不是第一台架 fb2 快照**；预热约 10 分钟（网格关）。
- 偏差：canary `mixin.chunk.replace_streams=false`；`LC_ALL=C.UTF-8`；options 渲染距离 10、模拟距离 5（launch.sh 的台架值）。
- 台架探针 `tools/probe/stagemark`（台架专用，不进模组）：每个 `RenderLevelStageEvent` 阶段的最先/最后监听者处插入 `glDebugMessageInsert("SM>阶段/first|last")`，并可读主帧缓冲与 DH 深度纹理在 7 个点的深度/颜色。
- dhground 配置：用户原文件 `config-dhground-user.toml.txt`；新 jar 首次启动把服务端迁移为 tilesPerSecond 200 / threads 0（与第一台架相同），T1/T2 运行中实际值除 mesh=true、meshWithShaders="off"、meshShaderDiag=false 外同 `config-dhground-T3-run.toml.txt`（T3 为 meshWithShaders="after"、meshShaderDiag=true）；DH 配置：`earthCurveRatio=0`（曲率关）、`transparency=FAKE`、`enableVanillaFog=false`、`overdrawPrevention=-1.0`、`lodChunkRenderDistanceRadius=256`、SSAO 开。
- 读数：DH 深度纹理内部格式 **0x8CAC = GL_DEPTH_COMPONENT32F**；DH `RenderUtil` 近平面 **18.35**（override = -1）、远平面 **9216**（4848,100,-1356 h100）。

## 态 T1：Oculus 装着、未启用光影（用户包原样，`enableShaders=false`）
机位 3860.5,100,-767.5 朝西俯 17°（本 seed 下为红树林沼泽，非深海）。帧 3252（标记后干净帧）。原始：`t1-oculus-off-order.txt`、`t1-oculus-off-programs.txt`、`t1-oculus-off-depth-samples.txt`。

## 态 T2：Oculus 移除（真·无光影；台架临时移走 oculus 与 oculus-flywheel-compat 两个 jar，测完放回）
机位 4848.5,100,-1356.5（deep_ocean）朝西俯 17°。帧 3487。原始：`t2-nooculus-order.txt`、`t2-nooculus-programs.txt`、`t2-nooculus-depth-samples.txt`、`t2-view.png`。

## 实际顺序（T2，T1 相同处不重复）
程序按其 uniform 名辨认（见 programs 文件）：250 = 本模组 far_mesh（FarPass/DhDepth/McDepth…）；3 = DH LOD（uCombinedMatrix…）；288/291 = DH SSAO 与其合成；294/297/300（T2）= DH 淡出 / 拷回 / 合成到主帧（T1 只有一个合成程序 294 `gDhColorTexture gDhDepthTexture`）；305/308/311 = Embeddium 地形 solid / cutout / translucent；320/323（T2）= Flywheel 实例（uTime uViewProjection uBlockAtlas）。主帧缓冲 = fbo 2（颜色 tex 4/6，深度 tex 5/7）。

| # | 发生位置 | 内容 | 目标 FBO | 深度测试/写 | 混合 |
|---|---|---|---|---|---|
| 1 | AFTER_SKY 之前 | 原版天空（34、49） | 主 fbo2 | 关/关 | 部分 |
| 2 | **AFTER_SKY**（我们的监听） | far_mesh 1 次（不测深度，地平线盘类）+ 带状 37 一次（混合）+ **far_mesh 主遍 46–62 次**（LEQUAL，写深度）+ 37 一次（测深度不写，混合） | 主 fbo2 | 开/开 | 关 |
| 3 | AFTER_SKY 末尾 | **`glClear(DEPTH)` 主 fbo2**：网格写进主深度的值在此全部清掉（探针：AFTER_SKY/last 全部采样点主深度 = 1.0，颜色已是网格色） | 主 fbo2 | — | — |
| 4 | AFTER_SKY/last 之后、AFTER_SOLID_BLOCKS 之前 | **DH renderLods**：先清 DH 自己的 fbo1（颜色 59/61、深度 58/60 = DH 深度纹理），不透明 LOD（prog 3，LESS，写 DH 深度）34–214 次 → SSAO（fbo8）→ SSAO 合回 fbo1 → **FAKE 透明（水）LOD 第二遍**（prog 3，混合开，**写 DH 深度**）→ T2：淡出遍 fbo9 + 拷回 fbo1 → **合成到主 fbo2**（prog 294/300，**深度测试关 ⇒ 不写主深度**） | DH fbo1 → 主 fbo2 | 合成时 关 | 合成时 关 |
| 5 | 同上，紧接 DH 之后 | **Embeddium 原版不透明地形：solid（305）与 cutout（308）各 6 次都在 AFTER_SOLID_BLOCKS 事件之前画完**；AFTER_CUTOUT_MIPPED / AFTER_CUTOUT 两个事件之间没有任何绘制 | 主 fbo2 | 开/开 | 关 |
| 6 | **AFTER_SOLID_BLOCKS**（我们的监听） | **网格第二遍**（DhGroundMeshDh）：绑 fbo14/15 = 主颜色 + **本模组自己的深度纹理 tex 3**，先清该深度，再画 far_mesh 46–62 次（LEQUAL 写自己的深度）；不碰主深度 | fbo14/15 | 开/开（自有深度） | 关 |
| 7 | AFTER_SOLID_BLOCKS/last 之后、AFTER_CUTOUT_MIPPED 之前 | T2：Flywheel 实例 2 次（320/323） | 主 fbo2 | 开/开 | 关 |
| 8 | AFTER_BLOCK_ENTITIES 之后、AFTER_TRANSLUCENT 之前 | **原版半透明（水）**（311/305）2–6 次：混合开，**深度写开**（写主深度） | 主 fbo2 | 开/**开** | 开 |
| 9 | AFTER_TRIPWIRE … AFTER_WEATHER | 本帧无绘制（晴、静止；无粒子；未见原版云的绘制） | — | — | — |
| 10 | AFTER_LEVEL 之后 | 清主深度 → 手/物品、GUI（4、160、49、194、269、264…），小地图等 | 主 fbo2 → fbo0 | — | — |

## 逐像素读数（探针，T2 deep_ocean，帧 511，详见 depth-samples）
- AFTER_SKY/last：7 个点主深度全 1.0（第 3 步清过），颜色已是网格水色 (35,85,118)。
- AFTER_SOLID_BLOCKS/first：画面下半 `bl`、`cDown` 两点颜色变为近黑 **(13,12,10)** 而主深度仍 **1.0**，DH 深度 0.925–0.941 ⇒ 这是 **DH 合成写进主颜色、不写主深度** 的直接证据；此处在已加载区内（原版水第 8 步才盖上去），即 **DH 合成在原版水下面的像素里也写了颜色**；近黑色来自 DH 的哪一部分（海底 LOD、SSAO 还是淡出）本页未判定。
- AFTER_TRANSLUCENT/first：同两点主深度变为 0.9992–0.9995（原版水写深度），颜色 (41,103,144)。
- `cUp`（已加载区外侧）：主深度始终 1.0，颜色来自 DH 合成 (40,93,128)；DH 深度 0.973。
- DH 深度纹理在 AFTER_SKY 时读到的是上一帧的值（DH 本帧还没画），判读时注意。

## 对"地面/水面拆两遍、逐像素比深度"方案的直接含义（读数，不是结论）
1. 主深度在 AFTER_SKY 末被网格自己清空，此后主深度只含原版（不透明 + 半透明水）；DH 不写主深度，只在自己的 32F 深度纹理里。
2. Embeddium 下 cutout 地形在 AFTER_SOLID_BLOCKS 事件**之前**已画完；在 AFTER_SOLID_BLOCKS 画的东西看得到全部原版不透明深度（含 cutout）。
3. 原版水在 AFTER_TRANSLUCENT_BLOCKS 之前画完且写主深度；AFTER_TRANSLUCENT 时主深度 = 水面深度（不是海床），海床深度此后无法从主深度读到。
4. DH 的 FAKE 透明水写进 DH 深度纹理（第二遍混合开、深度写开）。
5. AFTER_CUTOUT_BLOCKS、AFTER_TRANSLUCENT_BLOCKS 在 Embeddium 下照常触发（两态均有标记）。

## 未覆盖
- VS 船体、热成像/遮罩/AIRC 干舱遮罩：本帧场景里没有，未定位（需要现场物体，排在后面）。
- 粒子、天气、云：本帧无绘制。
- 态 T3（BSL）：进行中。
