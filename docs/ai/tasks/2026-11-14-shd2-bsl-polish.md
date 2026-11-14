# SHD-2 BSL v8.4 光影兼容精进：盘点、风险排序、首批修复

- 状态：进行中（盘点与风险表已交；首批 2 项修复待审；后续优先级等用户反馈）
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
| 1 | 导弹追踪墙屏、潜望镜墙屏离线抓帧在光影下嵌套 `renderLevel` | 推断：每次抓帧整条延迟管线加阴影图再跑一遍，掉帧；TAA 历史和曝光平滑留下镜头画面，玩家下一帧拖影或亮度跳；潜望镜分支先绑 640×360 自有目标再渲染，画面可能只有一角或是旧帧 | `MissileChaseFeedCapture.java:372,412`、`PeriscopeFeedCapture.java:415,602-631` 都只查 GUI 是否打开，没有查光影；上轮卡只写了潜望镜“实时镜像” | **等用户反馈**。影响最大但必须实机确认；改法是照上轮“借一帧世界渲染”的固定镜头做法 |
| 2 | 世界标记（3.1 前两行，22 条路线）法线是相机的上方向 | 推断：白天标记、光束的亮度和冷暖随抬头低头变化，线性亮度约差 2 到 3 倍；从飞机上俯视地面标记时最明显 | 基线 `WorldColorBuffer.java:56` 写死 `normal(0, 1, 0)`，位置已乘相机旋转而模型视图是单位阵；BSL `gbuffers_entities.glsl:247,253-255,288`、`forwardLighting.glsl:77-78` | **已修**（5.1） |
| 3 | 纯发光几何进了阴影图 | 推断：照明弹光斑（最大 11 格宽）在地面投出一块影子；CIWS 曳光、着舰灯光晕、子母弹标记同理 | `IlluminationShellRenderer.java:83-87`、`CiwsRounds.java:37`、`LandingLensRenderer.java:52`、`ClusterSubRenderer.java:55`；BSL `shadow.glsl:80-86` 只看贴图透明度；Oculus SHADOW_LIGHTNING 透明度测试关 | **已修**（5.2） |
| 4 | 屏幕类被当成受光表面 | 推断：传感器显示屏、操作台 CRT、机载雷达屏白天过亮发白、夜里偏橙、处在影子里变暗；雷达画面颜色不准 | `SensorDisplayRenderer.java:227-315`、`ConsoleCrtRenderer.java:157`、`AirborneRadarBlockEntityRenderer.java:85`，都用 text 类型加全亮光照；方块实体批次里落到 gbuffers_block | 等用户反馈；要改成不受光只能走信标光束程序并反推 ×4，属于 BSL 专调 |
| 5 | 世界标记整体是“受光”而不是“自发光” | 推断：标记和激光白天随日照变、夜里偏暖（白变淡橙、蓝变暗），进影子变暗 | 同 #2；`forwardLighting.glsl:93-94,121` | 需要用户拍板：是否改走不受光的 `eyes` 程序（BSL 下 ×4，需预先反推颜色） |
| 6 | 全亮的烟（20 种彩色尾烟、几种黑灰烟） | 推断：蓝、青、紫、白烟偏橙或变暗，夜里发光 | `bread/` 下 Newtrailsmoke* 等 `getLightColor` 返回 15728880；BSL gbuffers_textured 受光 | 等用户反馈 |
| 7 | 巨幅烟面与火球（核烟最大 40 格宽、Warium 烟与火、音爆扬尘约 110 格宽） | 推断：整块朝向相机的面片逐像素吃阴影图，转动视角时影子边在烟上移动；夜里发黑；远处被雾盖住 | `Nukesmoke2Particle`、`WariumLargeSmokeParticle`、`SonicDustParticle`；BSL `gbuffers_textured.glsl:157-161` | 等用户反馈 |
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
- 没做：#1 和 #4 到 #10，原因见风险表“处置”列。
- 部署影响：只改客户端渲染类，无协议变化；但从 STRIKE-1 起两端须用同一个 jar，所以仍须双端同 jar 全退再进。

## 9 风险与未知

- 5.1 只让法线稳定，没有让标记变成自发光；白天与夜里的亮度、冷暖差异仍在（风险表 #5），要不要改需要用户看过画面后决定。
- 5.1 假设 `RenderSystem.getInverseViewRotationMatrix` 在各世界阶段事件时已由本帧 `renderLevel` 设好；固定镜头抓帧也走 `renderLevel`，应当成立，未实机验证。
- 5.2 依赖 Oculus 的 `isRenderingShadowPass`；API 缺失时 `shadowPass()` 返回假，行为退回修复前。
- 风险表里的亮度倍数是按 BSL 默认设置代公式算的，玩家改过光影设置（方块光颜色、关阴影等）结果会不同。
- 需要问用户：目前在 BSL 下实际看到哪些问题（截图或描述）。尤其想确认：导弹追踪墙屏和潜望镜墙屏开着时是否卡顿、拖影或画面不对；雷达显示屏和操作台屏幕颜色是否正常；世界标记和激光希望“随环境受光”还是“始终自发光”。

## 10 审查结论（审查者填）
