# FAR-MESH-SP-B 开光影时网格补进天空像素（合成之后）

- 状态：进行中（Fable 11-24 审 B0 后批准，可边写边做，连 diff 审）
- 来源：PL-025 §8 ②B；用户 11-24“要做 bsl 开启下网格”（最高优先）
- 执行：Claude Opus 5.5；审查：Claude Fable（光影 / GL 状态 / 渲染阶段）
- 基线：`feat/farmesh-sky@bc9d423db`（⑨ 的曲率与地平线下沉角要用）｜分支：`feat/farmesh-shaderpack-b`
- 部署：本卡不部署
- 相关：[方案卡 §7 B0 结论](2026-11-24-farmesh-shaderpack-plan.md)、`client/ShaderPipelineCompat` 类头、TK-023「FAR-MESH」
- 不许碰：主通道、协议（dh_ground v4 不变）、旧 NBT/SavedData 键、②A 默认（开光影仍回退方块）

## 1 目标
开 Oculus/Iris + BSL 且 `meshWithShaders = after` 时，远处网格出现在光影画面的天空像素里；近处光影画面（真区块、DH 地形、天空以外）逐像素不变。默认 `off`（同 ②A），用户实机确认后再改默认。

## 2 已证事实（B0，容器 Oculus 1.8.0 + Embeddium 0.3.31 + BSL v8.4.02.2 + DH 2.4.5）
- Forge `AFTER_LEVEL` 在 Iris `finalizeLevelRendering`（`LevelRenderer.renderLevel` RETURN）之后、手与 GUI 之前；此时画进主 RT 的东西留在最终画面。
- Iris depthtex0 = 主 RT 深度纹理（`RenderTargets.getDepthTexture()`）；AFTER_LEVEL 之后原版清深度；边画主 RT 边采它是反馈环 → 须在 `AFTER_WEATHER` 拷贝。
- DH 深度另存（`pipeline.getDHCompat().getDepthTex()`）；只看场景深度会涂掉 DH 地形。
- BSL 体积云只在颜色里，无深度。
- B 实现中又证（台架 spb-diag…spb7，11-24）：Iris `MixinShaderInstance` 在管线运行时对非 Iris 着色器的 `apply()` 加写锁（`DepthColorStorage.disableDepthColor()`，`clear()` 解锁），`drawWithShader` 一个像素不写（遮挡查询 0）→ 自绘：apply → 反射 `unlockDepthColor()` → draw → clear；AFTER_LEVEL 事件的 pose 已不是相机旋转（首列 0.803 0 0）→ 视图按相机俯仰/偏航自建（不含视角晃动）。
- 关光影后 `glBindFramebuffer(non-gen name)`：不含 spike/B 的 f28f34ef5 同样出现 1 条（MESA_DEBUG，b0-ctl），在关光影、DH 重载着色器之后；不是我们的，自检按该消息文本排除。
- 无效试法：用 `drawWithShader` 画进自有 FBO（Iris 写锁）；用 AFTER_LEVEL 事件的 pose（不是相机）；blend 以“比雾色亮”认云（BSL 雾色与云一样亮，云全被盖）。AFTER_LEVEL 时直接采主 RT 深度（反馈环/已清，全判天空）；`RenderGuiEvent.Pre` 当合成后钩子（隐藏 GUI 时不触发，深度已清）。

## 3 设计（定死）
- 新顶层类 `dhground/client/DhGroundMeshAfterPack`：`keepDepth()`（AFTER_WEATHER，`glCopyTexSubImage2D` 主 RT 深度 → 自有 DEPTH32F 纹理）；`begin()`（AFTER_LEVEL，自有 FBO：RGBA8 + DEPTH32F 渲染缓冲，主 RT 尺寸，清为透明）；`end(view, proj, dip, sky)`（全屏一遍写主 RT：网格覆盖、场景深度为远、DH 深度为远（取不到则只看场景深度）才写）；`status()`。
- `DhGroundMesh.onRender`：光影开且 after 时只响应 AFTER_WEATHER / AFTER_LEVEL；shadow pass 早退并计数；不画雾盘、天顶、空气带（天空归光影）；网格绘制代码与无光影时同一段（同投影、同贴图）。`on()`/`fallBack()` 按 after 不再回退。
- 云（Fable 定 b+c，近似）：`meshShaderClouds = cover | horizon | blend`（默认 blend）。horizon：只在几何地平线以下（⑨ 下沉角 `min(30°, √(2·h·bend/R))`）；blend：horizon + 画面亮度比天空底色（雾色）高出的部分按 smoothstep(0.06, 0.25) 保留原画面（要先拷一份主 RT 颜色）。
- 色调：`meshShaderBrightness` / `meshShaderSaturation`（默认 1，先不调）。
- 状态：存取读 GL 实值后原样写回（FBO 读/写、视口、程序、VAO、纹理单元 0–3、混合/深度/剔除/剪裁、掩码、清屏色）；不绑 0、不 resize 主 RT；任何反射失败只降级（status 写明“scene only (原因)”），不抛。
- 明确不做：网格吃光影光照/阴影（方案 C）；改 ②A 默认；GUI 3D 预览路径。

## 4 验收（不许删改）
1. 开 BSL、after：h100 平视、h400 下俯、云下低空平视、云上下俯各一张；网格只在天空像素出现，真区块与 DH 地形处不被涂（与关网格同机位对比，非天空像素差 < 1%）。
2. cover / horizon / blend 三张同机位给用户挑。
3. 开关聊天 GUI 后不黑（aftergui dark 0%）；光影开时 GL 错误 0（MESA_DEBUG=1 或 KHR_debug）；shadow pass 内不画（计数）。
4. 关光影后的 `glBindFramebuffer(non-gen name)`：先用不含 spike / B 代码的 jar 对照；有则不是我们的，记卡并在自检里按消息文本排除；只在我们代码在时才有则查清再合。
5. 关光影 / after=off：画面与 `feat/farmesh-sky` 相同（自检表无变化）；默认值下开光影仍为 ②A。
6. 无 DH 时 status 写 “scene only (no Distant Horizons)”，网格照画。
7. 自检表加“光影开”一栏：dark/纯黑、GUI 开关后、GL 错误计数、shadow pass 计数。
- 运行待验（用户实机）：真 GPU 上颜色是否偏亮/偏灰（tint 备调）、其他光影包、Iris 非 Oculus。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译通过；test_dh_ground 全过
- [ ] 验收 1–7 结果与图
  - 2：[三种云处理对比](img/farmesh/sp-b-clouds.png)（cover / horizon / blend；h100 平视云在上、h400 下俯云在下；飞行台架机位各趟略有不同）。horizon 会把高出几何地平线的远山削平（h100 图中雪山顶），blend 在云下方以“低饱和且亮”认云并保留。
  - 3：三趟 aftergui dark 0%；光影开时 Mesa GL 错误 0（cover 那趟 1 条在关光影后，即上条已知）；shadow pass 计数 0。
  - 运行中（容器）：飞行台架 250 m/s 时原版区块未加载，近处也是网格；悬停对比与“非天空像素差 < 1%”待做。
