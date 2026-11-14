# SHD-2 BSL v8.4 光影兼容精进：盘点、风险排序、首批修复

- 状态：待审（第一批已合 integrate@21c4e0fb；第二批自发光、第三批烟、第四批嵌套渲染诊断已推；#1 的修复只写了方案，未实现）
- 来源：用户 11-14 “修我们的 mod 对光影包的兼容，GPT 做过，需要精进，目标光影 BSL v8.4”
- 执行：Claude Fable 5.2（云会话 SHD-2）；允许替代：无
- 准入：能推送 GitHub；本卡执行环境无完整依赖库（`libs/` 不在仓库），不能整模组编译，不能进游戏
- 审查：整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP；构建负责人：Grok（编译、部署）
- 基线：integrate-20261014@3cfa2e70｜分支名：feat/shd2-bsl-polish
- 部署：本卡不部署；合并整合线后由 Grok 部署
- 相关技术卡：已查，无（渲染相关只有经验条目 [音爆/BSL](../../../工作经验/lessons/sonic-boom-game-scale.md)、[帧序](../../../工作经验/lessons/vs-render-frame-timing.md)）；前卡 [bsl84](bsl84.md)
- 不许碰：Registry ID、NBT、SavedData、网络协议；上轮已验证的不变量（见第 2 段）

## 1 目标与玩家可见结果

开 BSL v8.4（Oculus 1.8.0）时，本模组的世界内绘制不出现颜色错、随视角变亮变暗、被裁掉、投出不该有的影子；不开光影时画面与现在完全一样。

## 2 已证事实

环境与取证方式：BSL v8.4 官方包（1105442 字节，sha512 前 16 位 `f7e9c8af14f674d2`，已核对）、Oculus 1.8.0（Modrinth，sha512 前 16 位 `1bb4ac77400d6684`）、Forge 1.20.1-47.2.0 映射 jar。以下“已证”指读了着色器源码或 `javap` 字节码；**没有任何一项是看着实机画面得出的**，画面后果一律标“推断”。

上轮不变量（不回退，来自 [bsl84](bsl84.md)）：
- Oculus 把 `getPositionTexColorShader` 和 `getPositionColorTexShader` 都换成 TEXTURED_COLOR，按“位置、UV、颜色”读；它裁掉透明度 ≤0.1 的片元。
- 软透明世界标记走实体实心程序（ENTITIES_SOLID_DIFFUSE，无透明度测试），显式 UV、光照、法线。
- 光学后处理在 `GameRenderer.renderLevel` 返回处读合成完的主颜色，只回写颜色；不在主目标上拷深度；阴影阶段不画相机特效。
- 卫星镜头高度按有效视距的 70%，最低 16、最高 200 格。

本轮新查清的落点（Oculus `MixinGameRenderer`、`ShaderKey`、`IrisRenderingPipeline`；BSL `shaders/program/*.glsl`）：

| 原版着色器 / RenderType | Oculus 键（透明度测试） | BSL 程序 | BSL 怎么处理 |
|---|---|---|---|
| PositionColor | BASIC_COLOR（>0.0001） | gbuffers_basic | 受光；透明度被改成 `a*0.5+0.5`（:116），不会低于 50% |
| PositionTex | TEXTURED（>0.0001） | gbuffers_textured | 贴图×颜色，受光，加距离雾（:161） |
| PositionTexColor / PositionColorTex | TEXTURED_COLOR（>0.1） | gbuffers_textured | 同上 |
| 粒子（三种粒子面） | PARTICLES（>0.1） | gbuffers_textured | 同上；按粒子自己的光照值受光 |
| lines | LINES（关） | gbuffers_basic | 受光，透明度下限 50% |
| lightning | LIGHTNING（关） | gbuffers_entities | 受光；无贴图 |
| entitySolid | ENTITIES_SOLID_DIFFUSE（关） | gbuffers_entities | 贴图×颜色，按法线、阴影图、光照图受光（:138-331）；无雾 |
| entityCutout 系 | ENTITIES_CUTOUT_DIFFUSE（>0.1） | gbuffers_entities | 同上 |
| entityTranslucent 系、text | ENTITIES_TRANSLUCENT / TEXT（>0.1） | gbuffers_entities | 同上；软边和淡出在 10% 处被切断 |
| eyes | ENTITIES_EYES（>0.0001） | gbuffers_spidereyes | 不受光，自发光 ×4（:23） |
| entityTranslucentEmissive | ENTITIES_EYES_TRANS（>0.1） | gbuffers_spidereyes | 同上 |
| beaconBeam | BEACON（关） | gbuffers_beaconbeam | 不受光，自发光 ×4 |
| 方块实体批次里的以上各类 | BLOCK_ENTITY* / BE_TRANSLUCENT / TEXT_BE（一律 >0.1） | gbuffers_block | 受光；`eyes` 在这里也变成受光 |
| 阴影阶段的任何实体/方块实体绘制 | SHADOW_*（lightning 为关） | shadow | 只看贴图透明度（<0.01 才丢，:86），**不看顶点透明度** |
| 本模组自带核心着色器 | 不替换 | 无 | 画到主目标上的内容在光影下丢失；画到自有 FBO 不受影响 |

其他已证：
- 替换只在“世界渲染中且主目标已绑定”时发生（`IrisRenderingPipeline.shouldOverrideShaders`）。自有 FBO、GUI、HUD、Forge `AFTER_LEVEL`（在 `LevelRenderer.renderLevel` 返回后触发）都用原版着色器。
- Oculus 的 G 缓冲直接用主目标的深度贴图（`IrisRenderingPipeline` 构造处取 `RenderTarget.getDepthTextureId`）。所以光影下读主目标深度拿到的是真实场景深度。
- 法线矩阵 = `transpose(inverse(mat3(ModelViewMat)))`（`ExtendedShader`）；缺法线属性时取 (0,0,1)，缺光照图时取全亮（`VanillaTransformer`）。
- 全亮光照图在 BSL 里不是“自发光”：方块光项约为线性 (1.34, 0.93, 0.53)（`forwardLighting.glsl:93-94` 配默认 `BLOCKLIGHT_*`），白色偏暖、蓝色变暗；白天再叠加太阳光和阴影图。
- 延迟阶段（AO、雾、反射）在半透明地形之前跑。`AFTER_ENTITIES` 及更早阶段画的不写深度的半透明物，雾和 AO 按它**背后**的深度算。
- Oculus 的阴影阶段只重画地形、实体、方块实体，不触发 Forge 的 `RenderLevelStageEvent`（`ShadowRenderer` 无相关调用）。BSL 默认 `SHADOW_ENTITY`、`SHADOW_BLOCK_ENTITY` 开。

## 3 盘点

扫描口径：`src/main/java` 下含绘制调用的 467 个文件。阶段简称：实体后 = `AFTER_ENTITIES`，半透明后 = `AFTER_TRANSLUCENT_BLOCKS`，粒子后 = `AFTER_PARTICLES`，关卡后 = `AFTER_LEVEL`。

### 3.1 世界阶段直绘（自有 buffer）

| 入口 | 阶段 | 顶点格式 → 光影下程序 | 深度写 / 半透明 | 上轮 |
|---|---|---|---|---|
| AESA 波束、AI 锁定告警、机载 PG 标记、机库轮廓、天线绑定线、蓝图复核、激光吊舱光束与锁定框、雷达视频特效、僚机标记、活动载具标记、背面破片特效、声呐回波、光矛/光束点防光柱（`BeamColumnRenderer`） | 半透明后 | POSITION_COLOR → 实体实心程序（`WorldColorBuffer`） | 不写 / 半透明或叠加 | 已处理；本轮修法线 |
| 激光制导线、雷达瞄准具、扫射弹着、RCWS 曳光、常规冲击波、导弹远距尾迹（贴图）、登陆舱舱体 | 粒子后 | 同上（尾迹和核爆烟卡走贴图通道） | 不写 / 半透明 | 已处理；本轮修法线 |
| 核爆景观 `NukeSpectacleRenderer` | 半透明后、粒子后 | POSITION_TEX_COLOR → 实体实心程序 | 不写 / 半透明 | 已处理 |
| 音爆凝结锥 `SonicVapourRenderer` | 粒子后 | NEW_ENTITY，真实法线和光照 | 不写 / 半透明 | 已处理 |
| 水面粒子 `ParticleWaterDepth/Late/Sheet` | 多阶段 | 光影下退回原版不透明粒子面 | — | 已处理 |
| 履带印 `TrackEffects` | 实体后 | 自定义 RenderType（同 entityTranslucent，不写深度）→ gbuffers_entities（>0.1） | 不写 / 半透明 | 未处理 |
| 扫雷索 `LineChargeClientLines` | 实体后 | entityTranslucent（淡出时）/ entityCutoutNoCull | 写 / 淡出时半透明 | 未处理 |
| 战役飞行弹模型、炮镜附件、弹药展示、武器视角代理、幽灵水雷、航母可视化与动捕调试线、AAM 锥调试线 | 实体后（调试线：粒子后） | 实体 cutout / 方块 / lines | 写 / 不透明 | 未处理（普通受光模型） |
| HUD 世界投影 `HudWorldProjector`、ControlCraft 相机兼容 | 实体后 / 天空后 | 只记录矩阵，不绘制 | — | 不涉及 |

### 3.2 实体与方块实体渲染器（129 个命中）

- 99 个是普通模型（entityCutout / entityCutoutNoCull / solid / cutout，真实光照）：含降落伞、减速伞、反推伞、空投箱、绳降锚、吊机各件、阻拦索滑轮、潜望镜、激光吊舱、各类弹体和载具模型。光影下走 gbuffers_entities / gbuffers_block，按普通物体受光、投影，上轮与本轮都不需要处理。
- 10 个是不绘制的包装类。
- 20 个需要关注，见第 4 段（CIWS 曳光与发光层、着舰灯、子母弹标记、照明弹、光矛模块、传感器显示屏、操作台 CRT 与发光件、机载雷达屏、吊机缆绳法线、水雷系留线、手办网格等）。

### 3.3 粒子（124 个类）

全部走原版 `SingleQuadParticle.render`，顶点次序与 PARTICLE 格式一致；没有自绘粒子。粒子面只有原版不透明/半透明两种加上轮处理过的水面粒子面。光影下一律是 gbuffers_textured：按粒子光照值受光、加距离雾、透明度 ≤0.1 丢弃。没有峰值透明度 ≤0.2 的粒子组。

### 3.4 自有 FBO、后处理、相机

| 功能 | 入口 | 读写 | 上轮 |
|---|---|---|---|
| 热像 / FLIR（吊舱、炮镜、RCWS、僚机、导引头共用） | 实体后记矩阵，关卡后画热掩膜，`renderLevel` 返回处合成 | 自有 PostChain；从主目标拷深度（`LaserPodFlirEffects.java:99`）；自带核心着色器画进自有目标 | 合成时机已处理；深度来源本轮核实无问题 |
| 夜视、MITL FPV、Norden | 无光影：关卡后；有光影：`renderLevel` 返回处 | 读写主颜色，不读深度 | 已处理 |
| 冲击波折射 | 粒子后 | 有光影时关闭折射，改粒子环 | 已处理 |
| 指示器/卫星、火控炮管小窗 | 借一帧世界渲染，HUD 前拷颜色 | 自有目标 | 已处理 |
| RCWS、僚机光电、潜望镜实时镜像 | HUD 前拷主颜色 | 自有目标 | 已处理 |
| 潜望镜墙屏离线抓帧 | RenderTick 首尾，直接调 `GameRenderer.renderLevel`（`PeriscopeFeedCapture.java:610/619/630`） | 主目标 → 自有目标 | **未处理** |
| 导弹追踪 / 导引头墙屏 | RenderTick 尾，直接调 `renderLevel`（`MissileChaseFeedCapture.java:412`），再跑 `seeker_preview` 后处理 | 主目标 → 自有目标 | **未处理** |
| 观察 / 回放相机 | 持续切换相机实体；回放界面在 GUI 阶段用原版着色器画 | 不碰 FBO | 无需处理 |
| 窥视相机、舰队图标缓存、蓝图 3D 预览 | 世界渲染之外 | 自有目标 | 无需处理（预览在光影下关掉了 X 光框和装甲层） |

## 4 风险排序

“推断”= 由源码推出，未见实机画面。行号：我们的源码 / BSL 或 Oculus。

| # | 项 | 推断的症状 | 证据 | 处置 |
|---|---|---|---|---|
| 1 | 导弹追踪墙屏、潜望镜墙屏离线抓帧在光影下嵌套 `renderLevel` | 推断：每次抓帧整条延迟管线加阴影图再跑一遍，掉帧；TAA 历史和曝光平滑留下镜头画面，玩家下一帧拖影或亮度跳；潜望镜分支先绑 640×360 自有目标再渲染，画面可能只有一角或是旧帧 | `MissileChaseFeedCapture.java:372,412`、`PeriscopeFeedCapture.java:415,602-631` 都只查 GUI 是否打开，没有查光影；上轮卡只写了潜望镜“实时镜像” | 第四批加了诊断（5.6），主路径未改；修复方案见 5.6，实机证实后再做 |
| 2 | 世界标记（3.1 前两行，22 条路线）法线是相机的上方向 | 推断：白天标记、光束的亮度和冷暖随抬头低头变化，线性亮度约差 2 到 3 倍；从飞机上俯视地面标记时最明显 | 基线 `WorldColorBuffer.java:56` 写死 `normal(0, 1, 0)`，位置已乘相机旋转而模型视图是单位阵；BSL `gbuffers_entities.glsl:247,253-255,288`、`forwardLighting.glsl:77-78` | **已修**（5.1） |
| 3 | 纯发光几何进了阴影图 | 推断：照明弹光斑（最大 11 格宽）在地面投出一块影子；CIWS 曳光、着舰灯光晕、子母弹标记同理 | `IlluminationShellRenderer.java:83-87`、`CiwsRounds.java:37`、`LandingLensRenderer.java:52`、`ClusterSubRenderer.java:55`；BSL `shadow.glsl:80-86` 只看贴图透明度；Oculus SHADOW_LIGHTNING 透明度测试关 | **已修**（5.2） |
| 4 | 屏幕类被当成受光表面 | 推断：传感器显示屏、操作台 CRT、机载雷达屏白天过亮发白、夜里偏橙、处在影子里变暗；雷达画面颜色不准 | `SensorDisplayRenderer.java:227-315`、`ConsoleCrtRenderer.java:157`、`AirborneRadarBlockEntityRenderer.java:85`，都用 text 类型加全亮光照；方块实体批次里落到 gbuffers_block | **已修**（5.4，第二批） |
| 5 | 世界标记整体是“受光”而不是“自发光” | 推断：标记和激光白天随日照变、夜里偏暖（白变淡橙、蓝变暗），进影子变暗 | 同 #2；`forwardLighting.glsl:93-94,121` | **已修**（5.3，第二批）：16 条信息类路线改自发光；扬尘、烟、舱体、冲击波 6 条仍受光 |
| 6 | 全亮的烟（20 种彩色尾烟、几种黑灰烟） | 推断：蓝、青、紫、白烟偏橙或变暗，夜里发光 | `bread/` 下 Newtrailsmoke* 等 `getLightColor` 返回 15728880；BSL gbuffers_textured 受光 | **已修**（5.5，第三批）：26 种 |
| 7 | 巨幅烟面与火球（核烟最大 40 格宽、Warium 烟与火、音爆扬尘约 110 格宽） | 推断：整块朝向相机的面片逐像素吃阴影图，转动视角时影子边在烟上移动；夜里发黑；远处被雾盖住 | `Nukesmoke2Particle`、`WariumLargeSmokeParticle`、`SonicDustParticle`；BSL `gbuffers_textured.glsl:157-161` | 不改：这是光影对所有粒子的统一处理，从我们这边改不了逐像素阴影；夜里发黑对烟是合理的；没有实机画面证明它“错”。其中全亮的大烟（SmokeParticle、Nukesmoke3）随 5.5 一起改了 |
| 8 | 低透明度被 10% 阈值切断 | 推断：光矛模块镜片、充能条、热鳍片的弱发光在 10% 以下不显示，出现时是跳出来的；吊舱/潜望镜显示屏的 6% 底色消失；履带印、扫雷索、音爆水汽和扬尘淡出末段突然消失 | `LanceModuleRenderer.java:94-95,104,126`、`LaserPodLivePainter.java:37`、`PeriscopeLivePainter.java:57`、`TrackEffects.java:325`、`SonicDustParticle.java:86` | 低；等用户反馈 |
| 9 | 实体后阶段的半透明物在延迟阶段之前 | 推断：履带印、淡出中的扫雷索的雾和 AO 按背后深度算；贴地物体影响小 | `TrackEffects.java:308`、`LineChargeClientLines.java:74,120` | 低 |
| 10 | 僚机光电的 Embeddium 视锥替换没有区分阴影阶段 | 推断：吊舱视角下阴影地形可能被按玩家视锥裁，影子缺块 | `MixinEmbeddiumWingmanEoTerrain.java:24`；是否真的在阴影阶段被调用未核实 | 低，未证实 |
| 11 | 吊机缆绳法线没有乘姿态矩阵 | 推断：缆绳明暗随相机转动变化；原生画面同样存在，不是光影独有 | `CraneCableRenderer.java:438-441` | 不在本卡修（会改原生画面） |

已排除：热像读主目标深度（Oculus 的 G 缓冲用的就是主目标深度贴图，已由字节码核实）；粒子顶点次序；渲染器里的 POSITION_COLOR_TEX；阴影阶段触发世界阶段事件。

## 5 设计（首批，已实现）

### 5.1 世界标记法线（#2）
- 新增顶层类 `client/WorldUpNormal`：由本帧的逆视图旋转矩阵（`RenderSystem.getInverseViewRotationMatrix`）和绘制用的模型视图矩阵，算出“光影程序乘完法线矩阵后恰好是世界向上”的顶点法线；矩阵未设置或退化时回落 (0,1,0)。
- `WorldColorBuffer.beginMaterial` 在光影路径每批算一次，`endVertex` 写入。原生路径不经过这段代码，格式和数据不变。
- 明确不做：不改程序选择（仍是上轮验证过的实体实心程序）、不改光照值、不改调用方。

### 5.2 纯发光几何不进阴影图（#3）
- 新增顶层类 `client/LightOnlyLayer`（`buffer(source, type)`）和 `client/LightOnlySink`（丢弃顶点的 `VertexConsumer`）。光影阴影阶段返回丢弃器，其余时候返回原 buffer。
- 四处改为经它取 buffer：`CiwsRounds`（曳光与炮口焰）、`LandingLensRenderer`（光晕；灯片本体不变）、`ClusterSubRenderer`（标记光斑）、`IlluminationShellRenderer`（照明弹光斑）。弹体模型照常投影。
- 无光影时 `shadowPass()` 恒为假，路径与原来相同。

### 第二批的取舍来源
整合会话 11-14 转达：用户没有实机反馈，说“按你的思路来吧”，由整合会话定优先级。定下的是：世界标记、激光光束、雷达和 CRT 类屏幕一律“始终自发光”，BSL 下亮度和颜色与原生大致一样，不随昼夜和阴影变，也不发白；反推亮度要有离线依据；不开光影画面不变。之后依次做烟尘（只修证据充分的）和嵌套渲染诊断（不改主路径）。

### 5.3 世界标记自发光（#5）
- BSL 的不受光程序不是“原样输出”：`gbuffers_spidereyes.glsl:23` 输出 `pow(rgb,2.2) × EMISSIVE_INTENSITY(4)`，合成阶段 `composite5.glsl:239,258,378` 再乘 `exp2(2+EXPOSURE)=4`、过 `x/sqrt(x²+1)`、按 1/2.2 编码。原样送颜色会饱和：25% 灰显示成约 80%，50% 灰约 98%（离线算出，回归里有断言）。
- 新增顶层类 `client/PackEmissive`：按上面公式逐通道反推（256 项查表）。上限取线性 0.9（显示约 0.95）：再高，色调映射的白路径会把很亮的通道串到暗通道，纯青在 0.98 时红通道显示 43%，0.9 时约三分之一。
- `ImmediateMeshGuard.worldGlow(name, cap)`：信息类路线显式选用。`WorldColorBuffer` 在“选了 glow、无贴图、光影开、且是 BSL”时改用 `getRendertypeEyesShader`（Oculus → ENTITIES_EYES，透明度阈值 0.0001，仍是实体顶点布局），颜色在写顶点时查表；透明度不动。
- 改为 `worldGlow` 的 16 条：AESA 波束、AI 锁定告警、机载 PG 标记、机库轮廓、天线绑定线、蓝图复核、激光制导虚线、激光吊舱光束、锁定框、雷达馈源预览、雷达瞄准具、僚机标记、活动载具线框、RCWS 曳光、声呐回波、光柱。保持受光的 6 条：扫射扬尘、背面破片、导弹远距尾迹、核爆景观、登陆舱舱体、常规冲击波。
- 只认 BSL：`ShaderPipelineCompat.emissivePack()` 读 Oculus 的 `Iris.getCurrentPackName()`，包名含 “bsl” 才启用，每秒重查。其他光影包和读不到包名时，走上一批的受光通道（读不到时打一次 WARN）。

### 5.4 屏幕自发光（#4）
- 方块实体批次里，文字、实体、`eyes` 各类着色器全部落到受光的 gbuffers_block（`MixinGameRenderer` 里这些重载都查 `isBlockEntities`）。只有信标光束着色器不看阶段，落到不受光的 `gbuffers_beaconbeam`（同样 ×4，且 `:42` 把透明度开方）。
- 新增 `client/ScreenGlowRenderType`（与原版 `text` / `textSeeThrough` 相同的贴图、混合、光照图、深度规则，着色器换成信标光束，顶点布局 BLOCK）、`client/ScreenGlowConsumer`（把文字布局的顶点转成 BLOCK 布局：颜色乘固定系数 0.33、透明度取平方、补法线）、`client/ScreenGlow.buffer(source, texture, seeThrough)`。
- 贴图颜色逐顶点不可知，只能乘一个常数：0.33 接近全范围最小最大误差（中间调约亮 0.08，纯白约暗 0.09，显示刻度）。
- 接入 10 处取 buffer：`SensorDisplayRenderer` 8 处（含边框底板、视频源、HUD 玻璃、导弹追踪画面）、`ConsoleCrtRenderer` 1 处、`AirborneRadarBlockEntityRenderer` 1 处。无光影、阴影阶段、非 BSL 光影下返回的就是原版 `text` / `textSeeThrough` 的 buffer。

### 5.5 全亮的烟在光影下吃环境光（#6，第三批）
- 证据：BSL 没有粒子专用程序，粒子落到 `gbuffers_textured`，按粒子自己的光照值受光。全亮光照图换算成方块光项是线性 (1.34, 0.93, 0.53)（回归脚本从安装包的 `BLOCKLIGHT_*` 和 `forwardLighting.glsl` 算出并断言），再叠加天空光：蓝、青、白烟偏橙或变暗，夜里像自己在发光。
- 新增顶层类 `client/PackSmokeLight.of(worldLight)`：无光影返回全亮 15728880（原值），有光影返回所在位置的环境光。光影状态每 250 ms 重读一次。
- 26 个烟粒子类的 `getLightColor` 改为调它：17 种 Newtrailsmoke 彩烟、Newblacktrailsmoke、Bluetrailsmokesmall、Whitetrailsmoke1、Autocannontrailsmoke2、Fireballtanshetrailsmoke、Firesurpportsmoke1、Nukesmoke3、SmokeParticle、WariumSmokeShrapnel。火焰、火花、曳光、爆炸火球、照明弹保持全亮。
- 改后与本来就吃环境光的同族烟（Whitetrailsmoke2 等）一致；代价是夜里彩烟会变暗（和其他烟一样）。对所有光影包生效，不限 BSL：全亮光照图被当成强方块光是光影包的通行做法，但只有 BSL 是读源码核实的。
- 明确不改（证据不足，写在风险表）：巨幅烟面的逐像素阴影（#7）；音爆扬尘和水汽淡出末段被 10% 阈值切掉（#8）——切掉时不透明度本来就只剩 10%，推断几乎看不出，只是寿命短了约两成；爆炸闪光类粒子吃环境光、夜里偏暗（原生就是如此）。

### 5.6 嵌套世界渲染的诊断与修复方案（#1，第四批）
- 诊断（已实现，不改抓帧路径）：新增 `client/display/NestedLevelProbe` 和 `NestedLevelStats`。光影开启时，对导弹追踪 / 导引头墙屏和潜望镜离线抓帧，每路每秒最多打一行 INFO，只在该秒有活动时打：
  `[SHD2-NESTED] feed=<名> renders=<嵌套渲染次数> total_ms= max_ms= skipped=<该抓没抓的次数> stale=<渲染了但没有新画面进屏的次数> max_gap_ms=<两次出新画面的最长间隔> window_ms=`
  feed 名：`missile_chase`、`missile_seeker`、`periscope_main`（水中/乘坐，走主目标）、`periscope_direct`（装了 Oculus 的直写分支）、`periscope_plain`。不开光影时不计时、不打日志。
- 采证方法（给 Grok）：BSL 开，分别放一块导弹追踪墙屏和一块潜望镜墙屏，各看 30 秒，再关掉 BSL 重复（此时应没有该前缀的日志）。`grep "SHD2-NESTED"`。判读：`max_ms` 是玩家那一帧多付的时间，超过约 16 ms 就是肉眼可见的卡顿；`stale>0` 说明抓帧抛了异常；`max_gap_ms` 远大于抓帧间隔说明画面停住。同时请目视记录：墙屏画面是否只有一角或是旧画面、玩家视角是否拖影或亮度跳。**`stale` 只能发现“没有拷进屏”，发现不了“拷进去的是错画面”，后者只能目视。**
- 修复方案（未实现）：把这两路改成上轮 `FixedFeedCapture` 的“借一帧世界渲染”——到点时把下一帧玩家世界渲染的相机换成镜头，在 HUD 之前拷走合成好的主颜色，再把上一帧玩家画面贴回，整帧只跑一遍光影管线。导弹追踪每 200–500 ms 抓一次，潜望镜每 700–2800 ms 一次，借帧会让玩家画面在那一帧停住，所以要同时限制借帧频率（建议 ≥500 ms）。实现时放在默认关闭的客户端配置开关后面，诊断日志证实问题、实机确认借帧方案无拖影后再改默认值。导引头灰度后处理改用 `WorldOpticPass` 的只写颜色做法，不再往主目标写深度。

存档/网络：无改动。主通道与各独立通道协议未变。

## 6 验收（不许删改）

1. 光影路径下世界标记的法线：相机任意俯仰、偏航、滚转，光影程序算出的法线都是世界向上；“相机旋转烘进位置”和“相机旋转在模型视图里”两种调用方式都成立 → `test_bsl_world_normal.py`（真实 `WorldColorBuffer` + 映射 `BufferBuilder`/`RenderSystem`，6 个姿态 × 2 种约定）。
2. 回归能在旧代码上失败：把法线改回常量 (0,1,0) 的变异体必须失败 → 同一脚本内自动执行。
3. 原生路径不变：不开光影时世界标记的顶点格式、字节与基线一致 → `test_bsl_world_colors.py`（原有断言全部保留）。
4. 纯发光层在阴影阶段不产生任何顶点、也不开批；相机阶段照常 → `test_bsl_light_layers.py`；去掉阴影判断的变异体必须失败。
5. 上轮五项回归全部保持通过：`test_bsl_{vapour_material,world_colors,world_fx,optics,fixed_feeds}.py`。
6. 游戏内检查项（交整合卡，Grok 部署后由用户看；全部运行待验）：
   - BSL 开，白天平视与俯视同一个蓝图复核框 / 激光吊舱光束：亮度不随俯仰明显变化。
   - BSL 开，夜间或白天打一发照明弹：地面没有随光斑移动的方形影子；CIWS 开火时曳光不在甲板上投影。
   - BSL 关：以上画面与部署前一致。

第二批追加（7–10）：

7. BSL 下信息类世界标记不受光：选 `eyes` 着色器；送出的颜色经 BSL 的自发光增益和色调映射后，与原色的显示差 < 0.05（灰阶 256 级），饱和色的亮通道差 < 0.06 → `test_bsl_emissive.py`（BSL 响应由脚本从安装包解析常数后在替身里独立重建，不调用 `PackEmissive`）；不做反推的变异体必须失败。
8. 只对“选了自发光、无贴图、BSL”生效：其他光影包、受光类路线、贴图批次、无光影时顶点颜色与原来逐字节相同，软透明度（9/255）保留 → 同脚本；去掉 BSL 判断的变异体必须失败。
9. BSL 下屏幕取到信标布局的类型，顶点为 BLOCK 布局、颜色乘系数、透明度平方、光照图与 UV 不变、带法线；灰阶显示差 < 0.10；无光影、非 BSL、阴影阶段取到的就是原版 `RenderType.text` / `textSeeThrough` 同一个实例 → 同脚本（真实 `RenderType`，已引导原版注册表）；不乘系数、阴影阶段不回原版的两个变异体必须失败。
10. 游戏内检查项（运行待验）：BSL 开，白天、夜里、站在影子里看同一块雷达显示屏 / 操作台 CRT / 蓝图复核框 / 激光吊舱光束，亮度和颜色基本一致，不发白、不偏橙；BSL 关画面与部署前一致；换一个非 BSL 光影包，标记和屏幕仍可见（走受光通道）。

第三、四批追加（11–14）：

11. 无光影时 26 种烟的光照值仍是 15728880；有光影时等于所在位置的环境光（洞里、火把旁、正午露天、全亮四个取值）→ `test_bsl_smoke_light.py`（真实 `PackSmokeLight`）；光影下仍返回全亮的变异体必须失败。同脚本核对 26 个类已接入、抽查的 8 个火焰/火花/曳光类没有接入。
12. 诊断只在光影开启时计数；每路每秒最多一行；行内次数、总耗时、最大耗时、跳过、旧帧、最大间隔与输入一致；一秒内 5000 次抓帧只出一行 → `test_bsl_nested_probe.py`（真实 `NestedLevelProbe`/`NestedLevelStats`，注入时钟和输出）；“无光影也计时”“不节流”两个变异体必须失败。
13. 诊断没有改抓帧行为：两个抓帧类去掉探针行后，渲染、绑定、拷贝、视口、清屏、相机和恢复语句与 21c4e0fb 逐行相同 → 同脚本。
14. 游戏内检查项（运行待验）：BSL 开，彩色尾烟颜色正常、夜里不自发光；按 5.6 的采证方法取 `SHD2-NESTED` 日志并目视墙屏。

## 7 自检

- [x] 已推送，提交号见第 8 段
- [ ] 编译通过：**未做**。本环境没有 `libs/`，不能跑 `compileJava`。改动文件已用映射 Forge jar 单独做类型检查（只看自己文件，无报错）；整模组编译由 Grok 做
- [x] 相关测试全跑：新 2 项、旧 5 项，共 7 个脚本全部通过
- [x] 回归测试在旧代码上失败：两个变异体各自失败，输出见第 8 段
- [x] 无吞异常；无新增静态可变状态（`LightOnlySink.INSTANCE` 无状态）
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 与整合线冲突文件：无（基线即整合线头）
- [x] 没有违反上轮不变量

## 8 结果

- 提交：`ca301840`（5.1）、`6e999048`（5.2、本卡、经验）；本行的提交号由随后的文档提交补记。
- 测试通过（离线替身，调用真实生产类）：
  - `test_bsl_world_normal.py`：6 个姿态、两种矩阵约定、未设置帧，最大误差 0.0053；变异体失败信息“pitch 35.0 … pack sees (0,1,0), world up is (0, 0.819, 0.574)”。
  - `test_bsl_light_layers.py`：相机阶段 4 个顶点，阴影阶段 0 个且不开批；变异体失败信息“shadow pass received 4 light-only vertices”。
  - 旧五项全部通过（基线与改后各跑一遍）。
- 编译：整模组未编译。运行：**全部运行待验**，没有任何实机画面。
- 第二批（自发光）：`test_bsl_emissive.py` 通过。标记灰阶最大显示差 0.046，屏幕 0.090，饱和色亮通道 0.043、暗通道最多被抬高 0.252（BSL 色调映射白路径所致，未反推时更高）。四个变异体全部失败。八个脚本（新 3、旧 5）全过。整模组未编译；运行待验。
- 第三批（烟）：`test_bsl_smoke_light.py` 通过，变异体失败。第四批（诊断）：`test_bsl_nested_probe.py` 通过，两个变异体失败。十个脚本（新 5、旧 5）全过。整模组未编译；运行待验。
- 没做：#1 的修复（只有方案和诊断）、#7 到 #11，原因见风险表“处置”列。
- 部署影响：只改客户端渲染类，无协议变化；但从 STRIKE-1 起两端须用同一个 jar，所以仍须双端同 jar 全退再进。

## 9 风险与未知

- 5.1 只让法线稳定，没有让标记变成自发光；白天与夜里的亮度、冷暖差异仍在（风险表 #5），要不要改需要用户看过画面后决定。
- 5.1 假设 `RenderSystem.getInverseViewRotationMatrix` 在各世界阶段事件时已由本帧 `renderLevel` 设好；固定镜头抓帧也走 `renderLevel`，应当成立，未实机验证。
- 5.2 依赖 Oculus 的 `isRenderingShadowPass`；API 缺失时 `shadowPass()` 返回假，行为退回修复前。
- 风险表里的亮度倍数是按 BSL 默认设置代公式算的，玩家改过光影设置（方块光颜色、关阴影等）结果会不同。
- 5.3 / 5.4 的数值按 BSL v8.4 **默认设置**反推（EMISSIVE_INTENSITY 4、EXPOSURE 0、白曲线 2、自动曝光关）。玩家改了这些设置，标记和屏幕会偏亮或偏暗；泛光（默认开）会给亮屏幕加一圈光晕，暗角（默认开）会让画面边缘的标记略暗，都没有补偿。
- 5.4 屏幕在延迟阶段之前写入，BSL 的 AO 和距离雾仍会作用在屏幕像素上（屏幕写深度，按自身深度算）。
- 5.4 透明度：信标程序对“贴图透明度 × 顶点透明度”整体开方，只补偿了顶点一侧；贴图自身半透明的像素（HUD 玻璃 0x99–0xF0）会比原生更实。8 位平方后低于 6% 的透明度表示不了，吊舱/潜望镜屏的 6% 底色会略浓。
- 5.3 光束用叠加混合时，多层重叠处仍会比原生亮（每层各自过色调映射前相加）。
- BSL 包名识别靠文件名含 “bsl”；玩家把包改名就退回受光通道。
- 需要问用户（第一批时提的）：目前在 BSL 下实际看到哪些问题（截图或描述）。尤其想确认：导弹追踪墙屏和潜望镜墙屏开着时是否卡顿、拖影或画面不对；雷达显示屏和操作台屏幕颜色是否正常；世界标记和激光希望“随环境受光”还是“始终自发光”。

## 10 审查结论（审查者填）
