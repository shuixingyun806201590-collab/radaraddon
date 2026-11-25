# FM-COMP 远景网格统一深度合成（地面遍 G + 水面遍 W）

- 状态：进行中（首版已接线，配置默认关；未编译整包、未运行）
- 来源：门槛卡 `2026-11-24-farmesh-release-gate` V4/V6/V7、执行卡 `2026-11-25-farmesh2-execution`「兜底：统一深度合成」；AIRC 设计 v1 11-25 批准
- 执行：统一深度合成会话（session_01AcTM7Ncg5XZxvMLJZWFRax）；审查：AIRC（session_01AcTM7RwTmU4xiUJQxVQZV1）
- 准入：推 GitHub；整包编译与运行交台架会话（容器无 MC 依赖）
- 基线：`feat/farmesh-after-freeze@6031e333` + 合入 `feat/farmesh-client-stutter-water@e58b98616`｜分支：`feat/farmesh-unified-composite`
- 部署：本卡不部署，不开 PR
- 不许碰：vs2/ 哈希锁定类、Registry/NBT/SavedData、协议；天空/霾带取值（DhGroundMeshSky 的 BAND/HAZE、sunNow、sunsetGlow、V8 glow）归原实现会话；水面/海床着色、far_water.glsl、waterdiag 归水色会话

## 1 目标
网格不再是 AFTER_SKY 画完即清深度的背景：地面（含海床）在原版实心+cutout 与 DH 之后画，水面在原版半透明之后画，逐像素只在「网格比原版与 DH 都近 bias 以上」处保留。去掉：网格海面上的 DH/原版地底侧墙、原版水下透出网格水面（水色两遍、十字格线、已加载区外缘浅色水带）。

## 2 已证事实（读码，除注明外）
- 旧流程：`DhGroundMesh.render` AFTER_SKY 画 tiers→hazeBand→云→`RenderSystem.clear(DEPTH)`；AFTER_SOLID_BLOCKS `dhPass` 用 `FarVanillaSquare` 方阵+DH 深度再画一遍（98a90b9e7、241e58a48）。方阵判定违反设计约束 5，新路径不用。
- DH 2.4.5-b 注入（原实现会话 javap）：solid HEAD `renderLods`（含 transparency=FAKE 的水）、cutout HEAD `renderFadeOpaque`、translucent HEAD 仅光影延迟。故 AFTER_CUTOUT_BLOCKS 时 DH 不透明与淡入都已画完（读码，待台架B 抓帧）。
- 整机台架已验（台架B，bench/fullbench-b-results@a20c80b14 `docs/ai/tasks/img/farmesh/fullbench-b/1-frame-order/`，无光影两态）：旧路径主深度在 AFTER_SKY 末被网格清空；DH 在 AFTER_SKY 后、AFTER_SOLID 事件前画进自有 FBO（深度 32F，FAKE 水第二遍写进 DH 深度），合成进主帧时深度测试关、不写主深度；Embeddium 的 solid+cutout 都在 AFTER_SOLID 事件前画完；Flywheel 在 AFTER_SOLID 事件（最后监听者）中画；原版水在 AFTER_TRANSLUCENT 前画且写主深度；DH 近 18.35 / 远 9216；DH earthCurveRatio=0。⇒ G（AFTER_CUTOUT_BLOCKS）时 min(主深度, DH 深度) 即完整不透明场景（含 Flywheel、DH 水），W 时主深度含原版水：与设计一致。DH 深度 32F、近 18.35，farQuant 按 24 位估算偏保守。VS 船、本模组热成像/遮罩：场景无，未覆盖。补（t2-nooculus-order.txt）：Embeddium 下 AFTER_CUTOUT_MIPPED / AFTER_CUTOUT / AFTER_TRANSLUCENT 三事件均派发；Flywheel 在 AFTER_SOLID/last 之后、AFTER_CUTOUT_MIPPED/first 之前画且写主深度 ⇒ G 时已在深度里。DH FAKE 水写 DH 深度 ⇒ DH 水处 G 的场景是 DH 水面：网格海床不在 DH 水下画（FAKE 水不透明，无需），W 的网格水由竖直间隙让位于 DH 水。
- 光影路径 `DhGroundMeshAfterPack`：AFTER_WEATHER 拷主深度、AFTER_LEVEL 合成，只在场景深度与 DH 深度都为 1 处放网格（`FSH` 第 673–675 行）。
- V7 蓝白纱：冻结版即有，只在 meshWithShaders=after 且网格开时出现（模块台架，原实现会话）。根因未知，见 §7。

## 3 设计（已实现部分标 ✔）
- ✔ `shaders/include/far_cover.glsl`：唯一判定。`farSceneZ`（原版/DH 深度按各自平面线性化取 min，空=1e30）、`farTopFace`（4 邻深度重建法线，深度跳变 >2% 视为顶面）、`farLimitZ` = 场景距离 − max(floor, rel·d)（顶面开关开时再取顶面 bias）。
- ✔ 深度预填（prime）：`DhGroundComposite.prime` 全屏一遍把 `farLimitZ` 按网格投影写进自有深度（GL_LESS；W 保留 G 的网格深度）。之后网格、霾带、远云都只靠普通深度测试——光影/无光影可共用同一判定（光影路径接入待做）。
- ✔ AFTER_SKY：照旧算 uniform、画雾盘/tint/天空带；`DhGroundComposite.decide` 一次定本帧走新/旧路；新路则不画 tiers/hazeBand/云、不清深度，只记下视图/投影/参数。
- ✔ G（AFTER_CUTOUT_BLOCKS）：bind(清自有深度)→prime(主深度+DH)→`FarPass=1` 画 tiers（片元丢水面）。
- ✔ W（AFTER_TRANSLUCENT_BLOCKS）：bind(保留深度)→prime(主深度，Fabulous 用 translucentTarget 深度)→`FarPass=2` 画 tiers（只水面）→hazeBand→远云。
- ✔ FBO：主颜色纹理 + 自有 DEPTH24 渲染缓冲；主深度/DH 深度只采样。前后 `DhGroundGlState.save/restore/syncCaches`（GlStateManager 纹理/混合/深度函数缓存同步），prime 后 `shader.clear()` 让 ShaderInstance 程序缓存失效。
- ✔ 计时：CPU 进 `DhGroundFrameClock.COMP_G/COMP_W`；GPU `glQueryCounter` 时间戳 4 帧环，可用才读。
- ✔ 回退（status 写原因，`/radar_farmesh composite force <none|off|fabulous|fbo|depth|shader|failed>` 强制）：配置关/着色器或 prime 程序失败/主深度纹理无/FBO 不完整/Fabulous 无 translucentTarget → 整帧旧路径；遍中途异常 → 本帧余下无网格、后 40 帧旧路径。
- ✔ 调参命令：`composite bias <floor> <rel>`、`composite topface <bool>`、`composite topbias <floor> <rel>`；配置 `meshComposite`（默认 false，台架验证后改默认）。
- ✔ AIRC 11-25 收紧：帧中途失败计数 `composite midframe failures`（正常运行须 0，出现即 bug），进 status 与自检文件；每次新/旧路切换记墙钟时间（最近 16 条）；预检覆盖窗口尺寸（主颜色纹理 id/尺寸变化即重建 FBO）、光影包开关（光影下不走合成）、切维度/进出世界（非开阔地世界不进 decide，且 fallBack 释放资源）。
- ✔ 水面归属掩码（调试，默认关，`composite owner <bool>`）：G 后存主深度（R32F），W 前写 R8 码（sampler `FarOwner`：bit0 原版半透明=水/玻璃/冰，bit1 DH 比原版实心近），水色会话在 json 与 far_water.glsl 自行声明使用。
- ✔ 曲率（AIRC 11-25 (1)）：合成帧上曲率从 curveFrom = max(原版视距×16×√2, DH 远平面) 之外才开始（vsh `FarCurveFrom`，下沉 (r−from)²·bend/2R，C¹ 连续），比较范围内网格与原版/DH 一样平；地平线俯角按新形状闭式求（`dipFor`：r²=from²+2hR'，与暴力搜索对 3 组参数差 <1e-8°；from=0 时与旧式完全相同）；远云同形（`DhGroundMeshClouds.curveFrom`）。旧路径帧不变。
- ✔ 深度量化（AIRC (2)）：bias 再加获胜场景源的两步 24 位量化 2z²/(n·2²⁴)；网格自有深度（近 16）量化在 8 km 为 0.24 格 ≪ bias 16 格，prime 写入的已是减过 bias 的值，比较只差一步量化，不叠成双重偏移。
- 待做：AfterPack 改用 prime（替换「场景==1」）；V7 定位后修；FarWaterOwner 调试视图接口（水色会话着色）。
- 明确不做：降距离/降画质/关 DH/加雾；改协议。

## 4 验收（不许删改）
- 修前：整机台架复现用户构型（dhsparse × 无光影/BSL × 网格关/开 四态；斜视越界浅色水带、十字格线、边墙），有修前截图与数值。
- V4/V6：DH 与原版边墙在网格地表/海面以下不可见；DH 高于网格部分保留；关网格（及 meshComposite=false）画面与未装本功能一致。
- V3/水：同一像素水面只一个着色责任方（水色会话 water owner 视图证明）；越界斜视有海床，无浅色带、无十字格线。
- V7：BSL+网格开，近处真实区块无任何覆层（先定位根因）。
- V8：hazeBand/云挪动后朝落日逐像素对比冻结版 @777191339 不退步；夜晚无白带、正午无白带。
- bias：岸线被吃 vs 顶面花斑两头逐场景截图；topface 关/开并排图与像素统计；山区如实截图（山脊 C3 p95 8.9）。
- 回退：每条强制触发后画面=旧路径，status 显示原因；无混合帧。
- 性能：G/W 的 CPU 进 status；GPU 计时异步；不引入周期性卡顿。
- 稳定：进出世界/切维度/开关网格各 20 次无泄漏（`releases` 计数）无 GL 错误。

## 5 自检
- [x] 已推送（提交号见交接消息）
- [x] 模块级：`DhGroundComposite`/`DhGroundGlState` 对 LWJGL 3.3.1 + 替身类 javac 通过；`DhGroundMesh`/`DhGroundFrameClock` 仅语法解析通过（无 MC 依赖）
- [x] glslang：far_mesh.fsh、prime（far_cover + main）通过
- [ ] 整包 compileJava / reobfJar（台架）
- [ ] 运行：全部待台架

## 6 台架请求（已发台架B session_01AcTM7QjcLsJSFaMuJHsBPg）
A 各 RenderLevelStage 主深度/DH 深度内容、DH 水是否在 DH 深度、DH 是否写主深度；VS 船体、Flywheel、本模组热成像/遮罩/AIRC 干舱遮罩所在阶段；Embeddium 下 AFTER_CUTOUT_BLOCKS / AFTER_TRANSLUCENT_BLOCKS 是否照常触发。B 修前四态与 V8 基准。C V7 定位（见 §7）。

## 6.1 精度表（读码计算）
| 距离 | 网格深度步长(近16) | bias=max(1.5,0.2%) | DH 步长(近7.5) | DH 步长(近0.5) | 旧曲率下沉(300 km) |
|---|---|---|---|---|---|
| 250 | 0.0002 | 1.5 | 0.000 | 0.01 | 0.1 |
| 1 km | 0.004 | 2.0 | 0.008 | 0.12 | 1.7 |
| 2 km | 0.015 | 4.0 | 0.032 | 0.48 | 6.7 |
| 4 km | 0.060 | 8.0 | 0.127 | 1.91 | 26.7 |
| 8 km | 0.238 | 16.0 | 0.509 | 7.63 | 106.7 |
DH 近平面实际值与 DH 深度纹理格式（24 位/32F）待台架读出；DH 自身曲率设置（用户 config）待台架读出——若开着，比较范围内应按 DH 的公式弯而不是不弯。

## 6.2 追加台架用例（AIRC / 原实现会话 11-25）
- 高空：海拔 2000/5000/10000 × 距离 2/4/8 km 接缝截图；from 内外过渡处的地平线与霾带形状；与冻结版同海拔的地平线俯角对比（V8 地平线带位置不许跳）。看 from=DH 远平面是否把曲率推得太远（高空地平线变平、失去球面感），必要时改按 DH 实际覆盖。
- V8：同机位（808/-223，h578/h200，朝西平视与朝西俯 10°，时间 12500，晴，无 DH）合成路径对冻结版逐像素对比，口径 `feat/farmesh-bench-pack` 的 pixdiff.py，朝西不退步。
- hazeBand（radius=reach×0.5）与近处高山的前后遮挡（r14t 白条）在合成路径与高空下复查。

## 6.2b 竖直间隙（服务端约定 11-25，读码）
样本=顶块方块 y，网格顶点=样本+1（与原版方块顶面共面）；网格水面=sea+0.05，原版水面≈sea−0.11（静水 8/9 高），网格水比原版水高约 0.16。两近水平面之间的竖直差 h 在眼深度上是 h/down（down=视线每单位眼深度的下降），掠射角下无界，按距离的 bias 管不住：例如相机高 10、看 200 格外水面（约 2.9°），0.16 的竖直差在眼深度上 ≈3.2 格 > bias 1.5，旧式会让网格水盖在原版水上。故：W 遍对所有像素加竖直间隙 waterClear（默认 0.5 格，`composite waterclear`）；G 遍顶面开关开时顶面改为竖直间隙 topFloor（默认 4 格，`composite topbias`）。W 遍里网格水是水平面，竖直判定几何上精确（场景点在水面以下 waterClear 以上才画网格水）。

## 6.3 bias 与网格高度误差（服务端 v7，模块台架已测，feat/farmesh-srv-throughput@53d90a24 §3c）
| 档 | 格距 | 环外缘(48 格) | 外缘处 bias(0.2%) | 网格−真实 p95 |
|---|---|---|---|---|
| t0 | 8 | 384 | 1.5 | 3.4（低平 1.9 / 山脊 8.9） |
| t1 | 16 | 768 | 1.5 | 5.8 |
| t2 | 32 | 1.5 km | 3.1 | 9.2 |
| t3 | 64 | 3.1 km | 6.1 | 15.1 |
| t4 | 128 | 6.1 km | 12.3 | 22.3 |
| t5 | 256 | 12.3 km | 24.6 | 38.8 |
高度误差 p95 为外缘 bias 的 1.5–2.3 倍（档内缘处 bias 减半，约 3–4.6 倍），且斜视时竖直误差沿视线放大 1/tanθ。故 bias 不能也不应吸收网格高度误差（AIRC：不许用加大 bias 掩盖）：网格高于真实处会盖住 DH/原版顶面（花斑），低于处侧墙露出约 δh。根治在 FM2-1b（已加载区样本=真实高度）与 L1（DH 数据进网格）；本卡只保证判定逐像素正确，误差的可见后果在台架逐档如实截图。

## 6.4 V7 鉴别进展（整机台架已验，bench/fullbench-b-results@4f57f4709 1-frame-order 态 T3）
- BSL 下 Iris gbuffer FBO 的深度附件就是主 FBO 深度 tex7；AFTER_WEATHER 的 keepDepth 从主 FBO 拷出的深度已含原版地形与水（探针 0.9992–0.9997，均 < 合成判定阈 0.99999）。⇒ 我先前的假设「拷到的深度不含地形」**被否定**；纱的来源另查（等陆地三张截图与 diag 比例）。
- DH 在 Iris 下画进自己的 gbuffer（DH 深度 tex87），不在 tex7。
- Iris 阴影遍也派发 SOLID/CUTOUT/TRANSLUCENT 阶段事件（在 AFTER_SKY 之前）：G/W 已加阴影遍排除，且 W 结束即清本帧合成标志（不带入下一帧 AFTER_SKY 前的事件）。光影下本就不走合成路径，此为防御。

## 6.5 V7 下一批假设（未验，按台架读数逐一排除，不先改代码）
1. 合成 pass 的混合/写掩码：`FSH` 输出 `o=vec4(c,1)` 而 blend 关；若 Iris 在 AFTER_LEVEL 后仍对主目标做一次以 alpha 为权的合成，或 Clouds=blend 时 `mix(c,pic,cloud)` 在近处亮灰像素给出部分权重——前/后读数会显示合成 pass 改了该像素。
2. ~~AFTER_SKY 的 tint/天空带/雾盘在光影下仍画~~（台架B 排除：BSL 帧 AFTER_SKY 首尾标记间我方 draw=0，t3-bsl-order.txt 9457509/9457510）（`on()` 为真时 meshSky/tint 的条件是 `!afterPack` 与 `art`）：若某条在 afterPack 下仍执行，会写进 Iris 的天空 gbuffer，被包当作雾/天空色混到近处。核对：光影下 AFTER_SKY 我方 draw call 数应为 0。
3. `DhGroundMeshAfterPack.draw` 解锁 DepthColorStorage 后未复锁：其后 Iris 自己的 pass 写颜色/深度的掩码异常。核对：AFTER_LEVEL 后 GL 颜色/深度写掩码与 Iris 期望值。
4. （部分排除：Scene 拷贝与主目标、AfterPack 视口均 1280×720；Mesh 纹理尺寸待报）合成 pass 的 Scene 采样与 Mesh 纹理尺寸不一致（窗口缩放、Iris 的分辨率倍率）导致 uv 错位：近处地形边缘出现网格色。核对：Scene/Mesh/主目标三者尺寸。
5. 光影路径的网格本身画到近处（自有 FBO 深度清为 1、网格近平面 16）：合成判定只看场景深度阈 0.99999——若纱区像素的场景深度读数 ≥0.99999（远处地形或 Iris 改过投影 near），判定会放行。核对：纱像素的 Scene 读数。

## 6.6 证据与「改默认开」门槛（AIRC 11-25 定）
- ✅ 整机台架已验：WATER-0 B 组，meshComposite=true 时外缘浅色带消失（带内 0.0434 对网格关 0.0432），737 帧 midframe failures 0（单机位、DH 开、深海、无光影）。
- meshComposite 改默认 true 的门槛（全过才改；改后旧路径只作回退，不以关闭状态交付）：

| # | 项 | 台架 | 状态 |
|---|---|---|---|
| 1 | 侧墙三构型（已加载区外缘、高速后零散区块、DH 稀疏段）新旧并排：海面/地表下侧墙不可见，真实与 DH 顶面保留，无新增花斑 | B | 待测 |
| 2 | WATER-0 余组：NODH、浅水、平海床、h60/h140，带内亮度比 0.9–1.1 | B | 待测 |
| 3 | 回退逐条强制：不比现状差、status 明示原因；全部用例 midframe failures=0 | B | 待测 |
| 4 | V8 朝落日逐像素不退步；夜晚/正午无白带 | D | 待测 |
| a | 动态：高速飞行边加载边飞录像，逐帧看未构网空洞的补位/让位有无闪烁、黑块 | B | 待测 |
| b | 动态：进出世界、切维度、开关网格、窗口缩放各若干次（releases、GL 错误） | B | 待测 |

## 7 未证与残余
- ~~DH 比较精度~~：整机台架读得 DH 深度 32F、近平面 18.35，8 km 处步长 <0.3 格（按 24 位上界估算 0.21），远小于 bias；原担心不成立。
- 曲率起点 from 用 DH 远平面，可能远于 DH 实际已生成范围；高空观感待看。
- V7 假设（已被台架否定，见 §6.4）：纱的半透明形态与 AfterPack blend 模式 `mix(c,pic,cloud)` 吻合；网格盖住相机下方 BSL 体积云——都指向 AFTER_WEATHER 拷到的深度不含地形（Iris 自有 depthtex 或 D24S8→D32F 拷贝失败）。鉴别：meshShaderDiag 三比例、拷贝后 glGetError、附件格式与 depthtex0 id、cover/horizon/blend 三张。
- 实体/方块实体在 G 之后画且只测主深度：网格若在其前会被它们盖住（几何上罕见，台架看）。
- 遍中途失败的那一帧网格缺失（AFTER_SKY 已不画，无法回补），已报 AIRC 判定。
- 光影路径：真实水下海床插不到光影包水下（合成在包之后），写进 status。
- edgeW（着色权重）仍用 FarVanillaSquare，归远景主线；交界处须为 0。
