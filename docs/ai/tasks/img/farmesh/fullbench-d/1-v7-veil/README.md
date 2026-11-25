# 台架D · V7 蓝白纱定位：结果

**结论（按取数前写死的 CRITERIA.md）：整机台架未复现。** 3 个机位 × 网格开/关、BSL clouds = cover / horizon / blend、冻结版与 uc 两版，近处真实区块像素 T 中纱像素 V 均 < 0.5%·|T|（判据「未复现」线）；按判据第 3 段"三个机位都未复现则不判假设"。下面给出各假设对应的原始读数（只陈述，不当作判定）。证据等级：整机台架已验（单帧，llvmpipe）。

## 环境
- jar（reobfJar+sealCores，台架密钥，**BENCHKEY 不可部署**）：uc = feat/farmesh-unified-composite@f85da94a9（sha256 6c483b4c…84e4）；freeze = 777191339 + CampaignRuntime 一行编译修补（等同 050a5c846，与远景无关；0430962f…76a8）。
- 整合包 bench/pack-jars e245836（mods 136 SHA 全对）；Forge 47.3.32；DH 2.4.5-b；Embeddium 0.3.31；Oculus 1.8.0；**BSL：Modrinth 正式版 BSL_v8.4.zip（8.4，sha256 f57821c6…1548，与用户 oculus.properties 文件名一致；台架B 用 8.4.02.2）**，无用户光影设置。
- 偏差：canary `mixin.chunk.replace_streams=false`；LC_ALL=C.UTF-8；options renderDistance 10 / simulationDistance 5；FancyMenu show_welcome_screen=false；HUD 用 F1 隐藏。
- 世界 fbd（新建，/seed = -6920831520268182253），正午 6000、晴、doDaylightCycle/doWeatherCycle false，spectator。
- dhground：用户原 toml 经新 jar 迁移 + mesh=true、meshWithShaders="after"、meshShaderClouds 按态、meshShaderDiag=true（cover/horizon/blend 三轮）；全集 `raw/config-dhground-run.toml.txt`（blend 轮的终态）。
- 起始状态：uc 下 BSL+after 时 **wanted 1119 / come 0 / live 0 持续 ≥8 min**（画的是替身/旧档片），见下文「旁证 2」；freeze 下同世界同配置 come = live = 1119。
- 探针：tools/probe/stagemark-d（基于台架B stagemark，加 VeilDump 整帧导出），HIGHEST 与 LOWEST 两端夹住我方 AFTER_LEVEL 监听；我方监听内写主目标的只有 `end()` 的全屏三角（瓦片画进自有 fbo），所以 AFTER_LEVEL first/last 之差 = 合成 pass 前/后。
- 机位：p1 = 3632.5,110(眼 111.6),-363.5 yaw -90 pitch 15（近处丛林+海岸，远处网格）；p2 = 3632,80,-364 yaw -90 pitch 0；p3 = 3700,95,-300 yaw 0 pitch -3（内陆树冠对天）。

## 读数（`raw/*.json`，veil_analyze.py）
| 态 | ε(p99) | V px | V/T | V 中合成前后有变 | V 在合成前已存在 | V 中 scene≥0.99999 | 合成改动 px（全帧） | 其中在 T 内 |
|---|---|---|---|---|---|---|---|---|
| p1 uc blend | 9 | 220 | 0.048% | 0 | 100% | 0 | 57876 | **0** |
| p1 uc blend（diag 轮） | 10 | 165 | 0.036% | 0 | 100% | 0 | 52355 | **0** |
| p1 uc cover | 10 | 178 | 0.038% | 0 | 100% | 0 | 54943 | **0** |
| p1 uc horizon | 10 | 168 | 0.036% | 0 | 100% | 0 | 52781 | **0** |
| p1 freeze blend | 10 | 208 | 0.045% | 0 | 100% | 0 | 54670 | **0** |
| p1 uc blend + broken（S-b） | 8 | 15910 | 3.56%* | 0 | 100% | 0 | 0 | 0 |
| p1 无光影 网格开（N） | 7 | 4542 | 0.98%* | — | — | — | 0 | 0 |
| p2 uc blend | 16（>12，判据：不出结论） | 1032 | 0.22% | 0 | 100% | 0 | 1270 | **0** |
| p3 uc blend | 81（>12，同上） | 5 | 0.001% | 0 | 100% | 0 | 343 | **0** |

\* S-b 与 N 的 V 全在水面（mask 图）：S-b 的 R0 早 ~12 min 拍，BSL 水面反射了已移动的云；N 是无光影路径的网格水/原版水，均不是陆地上的纱。所有 V 都在我方合成之前已存在（=BSL 帧间动画），合成 pass 在每一帧都 **没有改 T 内任何一个像素**。

## 五条假设的读数（未复现，故仅列读数）
1. 合成 pass 改像素：T 内改动 0 px（9 帧全部）；合成写的 5–6 万 px 全在 scene 深度 = 1 的天空区。三种 clouds 模式下 V 都 ≈0.04%（cover/horizon/blend 无差别）。
2. AFTER_SKY 我方绘制：读码 `DhGroundMesh.render` 在 afterPack 时非 AFTER_WEATHER/AFTER_LEVEL 阶段直接 return；台架B 海面帧 apitrace 实数 0。本台架未另抓 apitrace（未复现，抓帧无对象）。
3. 写掩码 / Iris 锁：S 与 R0 在 AFTER_WEATHER/last、AFTER_LEVEL/first、AFTER_LEVEL/last 的颜色写掩码 1111、深度写掩码 false、Iris DepthColorStorage 锁 false、glGetError 0 **全部相同**。**唯一不同：AFTER_LEVEL/last（我方之后）GL_DEPTH_TEST = false，R0 为 true**（uc 与 freeze、三种 clouds 均如此）——见旁证 1。
4. 尺寸：主目标颜色 tex 1280×720 RGBA8、主深度 tex 1280×720 0x8CAD（D32F_S8）、sceneCopy 1280×720 D32F、colourTex（Mesh）1280×720 RGBA8、picCopy 1280×720、Iris DH 深度 1280×720 D32F：全部一致。
5. 纱像素 scene 深度：V 中 scene ≥ 0.99999 的占比 0（p50 0.99961，p99 0.99978）；sceneCopy 与 AFTER_WEATHER 主深度逐像素最大差 0。
- meshShaderDiag 三比例（p1 拍照帧，uc）：cover 轮 mesh covers 66.9% / scene far 49.6% / DH far 75.5% / all three 6.2%；horizon 轮 66.9 / 49.7 / 73.8 / 6.0；blend 轮 66.9 / 49.7 / 73.8 / 5.9。BOUNDARY 行在这些帧为 "too few (0 / 0)"。

## 旁证（与纱无关的读数，交 AIRC/合成会话判定）
1. **我方 AFTER_LEVEL 之后 GL_DEPTH_TEST 被留在关闭**（GL 查询；网格关时同位置为开）。`DhGroundGlState` 读码会保存/恢复 DEPTH_TEST，说明关闭发生在 restore 之后或 save 之前我方别处。后果（手/GUI 是否按无深度测试画、GlStateManager 缓存是否与实际不一致）未验。
2. **uc（f85da94a9）在 BSL + after 下瓦片不到达**：wanted 1119、come 0、live 0、HAVE 187，asked 1513 / answered 1408，持续 ≥8 min（台架B T3 冷启动也是 come 0）；同一世界、同一 toml 换 freeze jar 后 1 min 内 come = live = 1119；uc 无光影时 3 min 内 come 383。原因未查。V7 的 uc 帧因此是"替身+旧档片"状态，纱若依赖真瓦片，本轮可能复现不了——这一点无法排除。
3. 网格开时，已加载海面外缘与网格地平线之间（p1 第 240–285 行）是一条网格远海的浅蓝白带，位于天空像素（scene 深度 = 1）而非陆地上（`p1-blend-S-final.jpg`）。这条带若就是现场所说的"纱"，那它不在近处真实区块上，归 V2 外缘水面一项。

## 未做 / 局限
- 未复现，故未抓 apitrace 复核假设 2。
- BSL 版本与模块台架/用户不同（8.4 vs 8.4.02.2 vs 用户未知设置）；用户光影设置未知；单帧静止；llvmpipe。
- uc 瓦片未到齐（旁证 2）。如需在 uc 真瓦片状态下复测，需要先解决或绕开该问题（例如先无光影让瓦片到齐再热切 BSL）——请 AIRC 定。

## 文件
`*-S-final.jpg`（网格开最终画面）、`*-R0-final.jpg`（网格关）、`*-mask.jpg`（灰 = T，品红 = V，绿 = 合成改动）、`raw/*.json`、`raw/*-meta.txt`（GL 状态/尺寸/相机）、`raw/config-dhground-run.toml.txt`。
