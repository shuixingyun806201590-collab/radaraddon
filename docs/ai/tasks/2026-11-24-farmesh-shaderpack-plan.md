# FAR-MESH 光影包下能画：方案卡（PL-025 §8 ③，只写方案，不写代码）

- 状态：待 Fable 审方案｜执行：Claude Opus 5.5｜审查：Claude Fable（光影 / GL 状态 / 渲染阶段）｜拍板：用户
- 基线：`feat/farmesh-mergeable@19cac556b`（默认关；现状：`shaderPack()` 为真时整块不画并记一次日志）
- 必读约束：`client/ShaderPipelineCompat` 类头（主画不在 FBO 0；不绑 0、不 resize 主 RT、GUI 开着不 `renderLevel`；动了 FBO 要写回；shadow pass 不画相机空间效果）；[AIRC-VIS-1](2026-11-23-airc-vis-1-shader-mask.md)（容器里 Oculus 1.8.0 + Embeddium 0.3.31 + BSL v8.4.02.2 在 llvmpipe 上能跑，能出截图）；[TK-023](../../../工作经验/tech/TK-023-distant-horizons.md)「FAR-MESH」节

## 1 问题
开 Oculus/Iris + BSL 时，FAR-MESH 现在一张都不画（`DhGroundMesh.onRender` 早退），远处回到“空”或 DH 方块。要找一条不破坏 deferred 管线的画法。

## 2 现状与难点（读代码所得，待 spike 证实的标“推断”）
- 现在的画法：`AFTER_SKY` 用自有核心着色器 `radaraddon:far_mesh`（只写 fragColor 一个输出）、自造投影（远裁剪 1.5×外缘，约 150 km）、画完 `clear(DEPTH)`，之后 DH 与真区块画在它上面。
- 光影下（推断）：`AFTER_SKY` 时绑定的是 Iris 的 gbuffer FBO（多个 colortex）。只写 location 0 → 法线/光照图/材质缓冲留着天空的值，BSL 的 composite 会把这些像素当天空处理（不打光、上天空雾）；`clear(DEPTH)` 清的是 Iris 的 depthtex0，Iris 若在此后拷 depthtex1/2 会拿到被清的值；自造投影与 `gbufferProjection` 不一致，composite 按深度反算位置会错。
- 原版核心着色器被 Iris 替换（推断）：用原版 RenderType / 原版着色器画的东西会被 Iris 换成对应 gbuffers 程序（正确写全部缓冲、吃光影光照），但它用的是游戏的投影与远裁剪（渲染距离），150 km 外的网格会被裁掉。

## 3 方案
**A｜开光影时回退方块模式（DH 画）**
- 玩家看到：开光影时远景是 DH 的方块（7c，只铺航道 + DH 自己的远景），关光影时是网格。DH 2.x 与 Iris 已互相支持（包里有 dh 程序时由光影着色），不碰 Iris 管线。
- 动哪里：`DhGroundMesh`/`DhGroundClient` 的模式选择（`shaderPack()` 时按方块模式走）；协议不变（问片不带颜色位）。
- 代价：小。缺点：开光影时没有网格的满铺远景与颜色贴图；不装 DH 时开光影什么都没有（同现状）。
- 风险：几乎为零；Iris 不支持 DH 的光影包下 DH 方块怎么画由 DH 决定（与现状相同）。

**B｜光影合成之后，只往“天空像素”里补画网格（后贴）**
- 玩家看到：开光影时远处仍是网格（带我们自己的坡度明暗、颜色贴图、雾），近处是光影画的真区块 / DH；网格不吃光影的光照与阴影（与 BSL 的天色/曝光可能不完全一致），但不破坏任何光影效果。
- 动哪里：新阶段——在 Iris 最终合成之后（候选：`RenderLevelStageEvent.AFTER_LEVEL` 或 Iris 的“最终后”钩子，需 spike 确认哪个时点主 RT 已是合成后的颜色）；只画到场景深度 = 远（天空）的像素：用合成前保存的场景深度（Iris 的 depthtex0 句柄，或自己在 `AFTER_WEATHER` 拷一份深度到自有 FBO）做深度比较；网格自带深度在自有 FBO 里画再合成，不清 Iris 的深度。全程走 `ShaderPipelineCompat` 的压栈/写回，不绑 0、不 resize。
- 代价：中（一个自有离屏 FBO、一次深度拷贝、一次全屏合成）。风险：Iris 阶段时点与深度句柄需 spike；HDR/曝光不同可能色差；水下/下界等场景要早退。

**C｜用原版 RenderType 让 Iris 替换着色器（进 gbuffers）**
- 玩家看到：网格吃光影的光照、阴影、雾，和真地形同一观感——最“对”。
- 动哪里：网格改用 BLOCK 顶点格式（含法线、光照图坐标）+ 原版 solid 着色器，贴图当 Sampler0；问题在远裁剪：Iris 程序用游戏投影，150 km 外被裁；要么把网格按深度压缩进渲染距离以内（几何缩放 + 视差错误），要么借 Iris 的 DH 通道（`dh_terrain` 程序与 `dhProjection`，只有 Iris 1.7+ 且光影包写了 dh 程序才有），等于冒充 DH。
- 代价：大，且依赖 Iris/光影包版本；阴影 pass 会把 150 km 的网格画进阴影图（性能）。风险高。

## 4 推荐
先 **A**（一张小卡，开光影时不再“什么都没有”，零风险，立刻可给用户用），同时做 **B 的 spike**（只验三件事：①哪个阶段/钩子拿得到合成后的主 RT 颜色；②那时能否拿到或自存场景深度；③在天空像素里补一块纯色方块，开关 GUI 后不黑屏、无 GL 错误）。spike 过了再写 B 的任务卡；C 不做（依赖面太大，与 DH 的 Iris 支持重叠）。

## 5 拆卡草稿
1. FAR-MESH-SP-A｜开光影时自动按方块模式走（DH 画），`/radar_farmesh status` 显示原因｜Opus / Fable 审｜先做
2. FAR-MESH-SP-B0（spike）｜Iris+BSL 下“合成后、天空像素里补画”可行性：三问 + 截图（容器 llvmpipe，同 AIRC-VIS-1 台架）｜Opus / Fable 审｜与 1 并行
3. FAR-MESH-SP-B｜按 spike 结论实现后贴｜B0 通过后写卡

## 6 验收草案（给 B0）
- 截图：开 BSL，h400 平视 / 下俯，网格出现在原天空像素处，近处光影画面逐像素与关网格时相同（天空以外的像素不变）。
- 进出本模组 GUI 与原版 GUI 各一次不黑屏；日志无 GL 错误（开 GL debug）；shadow pass 中不画（计数）。
- 关光影时现有网格画面不变。

## 7 B0 spike 结论（11-24，容器 Oculus 1.8.0 + Embeddium 0.3.31 + BSL v8.4.02.2 + DH 2.4.5，llvmpipe；分支 `feat/farmesh-b0-spike`，`-Dradaraddon.b0=true`）
图：[四格](img/farmesh/sp-b0-sheet.png)、[h100 平视](img/farmesh/sp-b0-h100.png)。左三分之一绿块 = AFTER_LEVEL 无条件画；中三分之一 = 场景深度且 DH 深度都为远处时洋红，场景远而 DH 有地形时黄；右三分之一 = 只看场景深度为远处时洋红。
1. **合成后的时点**：Forge `RenderLevelStageEvent.AFTER_LEVEL`（Iris `finalizeLevelRendering` 在 `LevelRenderer.renderLevel` RETURN，AFTER_LEVEL 由 GameRenderer 在其后派发）。此时绑主 RT 画进去的绿块在最终截图里 100% 保留——已在合成之后、手与 GUI 之前。`RenderGuiEvent.Pre` 在台架隐藏 GUI 时不触发，且那时深度已被原版清掉（见 2），不选。
2. **场景深度**：Iris 的 depthtex0 = `RenderTargets.getDepthTexture()` = 主 RT 的深度纹理（台架 tex 7，`DEPTH_COMPONENT`）。须在 `AFTER_WEATHER`（或 AFTER_LEVEL 之前）拷到自有纹理（`glCopyTexSubImage2D`，DEPTH_COMPONENT32F）：AFTER_LEVEL 之后原版为手/GUI 清深度；且边画主 RT 边采它是反馈环（第 2 轮右三分之一全被判成天空）。悬停 h100 实测场景深度天空 1.8–7%，与画面一致（原版水/地形处不涂）。
3. **DH 深度不在场景深度里**：Iris 1.8.0 带 DH 兼容，DH 写自己的深度（`pipeline.getDHCompat().getDepthTex()`，DEPTH32F，台架 tex 77–82）。只看场景深度会把 DH 地形当天空涂掉（右三分之一）；两者都为远处才是真天空（中三分之一黄/洋红分界与 DH 地形吻合）。未装 DH 时 `getDHCompat` 不在 → 只用场景深度。
4. **GUI / GL 错误**：开关聊天后 aftergui 截图不黑（dark 0%）；KHR_debug 同步输出开着，光影开着全程 glGetError 0、debug 错误 0；shadow pass 中未触发（计数 0）。关光影后出现 `GL_INVALID_OPERATION in glBindFramebuffer(non-gen name)`（每次 30 条上限），此时 spike 不画任何东西；疑为 DH 仍绑已销毁的 Iris DH 帧缓冲（未证实，留 B 卡复核：去掉 spike 只留 debug 回调对照）。
5. **新发现（影响 B 的观感）**：BSL 的体积云只在颜色里、不写深度 → 天空像素补画会盖掉云（图中云被色块盖住）。B 需定：网格只画在云下（按天空色差混合）或接受盖云；另外原版与 DH 之间的低空空洞（中三分之一底部洋红）会被网格补上，这是想要的。
6. **未解释**：h100 下俯 45° 那张整条带都被涂（场景与 DH 深度都判为远处），画面里也看不到原版方块，疑为该帧脚下区块未画（台架飞行起步时）；B 卡验收加一张悬停下俯图复核，不当成结论。
7. 关光影时 spike 不画，网格画面不变（四格右下）。
**建议 B 的做法**：AFTER_WEATHER 拷场景深度；AFTER_LEVEL 在自有 FBO 用现有 far_mesh 画网格（自有深度），再全屏合成到主 RT：仅当场景深度与 DH 深度都为远处才写；全程存取 FBO/程序/纹理/视口，不绑 0、不 resize；shadow pass 早退；`meshWithShaders=off|after` 默认 off。
