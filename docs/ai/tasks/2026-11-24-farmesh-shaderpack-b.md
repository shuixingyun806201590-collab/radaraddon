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

## 6 Fable 11-24 六条与配光：结果（台架 feat/farmesh-bench-pack@91a6d6ccc，图在其 docs/ai/tasks/img/farmesh/）
- 1 视图：AFTER_WEATHER 存当帧 pose/投影（含视角晃动），AFTER_LEVEL 用（f65687be1）。`sp-b-view-spb9.png` 位置无偏、GL 错误 0。行走+晃动：容器 BSL fps≈0，6 趟才拍到且落点在林中看不到网格 → **运行待验（用户实机）**（`sp-b-walk.png`）。
- 2 诊断默认关（meshShaderDiag）；每帧状态一次批量存取（DhGroundGlState）。
- 3 云默认 blend、无硬地平线裁切，地平线上放宽判云、下收紧；三模式保留。
- 4 悬停判定（`sp-b-hover-cmp.png`）：区块稳定后 off→after→off2；只看 off 与 off2 一致的像素，after 差异 平视 0.30%、下45 0.41%（<1%，通过）。直接比“非天空像素”不可行：BSL 水面帧间自身就变（off→off2 34%）。B0 那张“h100 下俯整条带判天空”：悬停时不复现，为飞行中脚下区块未画所致。
- 5 自检“光影开”栏（`sp-b-selfcheck.txt`）：dark/纯黑 0、GUI 开关后 0、GL 错误 0、shadow pass 0。shadow pass 恒 0 的原因：Iris 的阴影 pass 不派发 Forge RenderLevelStageEvent，我们的代码在其中根本不运行（佐证：深度拷贝次数 = 帧数）。
- 6 FBO/纹理随主 RT 尺寸重建，光影关或 meshWithShaders 关时释放（release，status 计数）。
- 关光影画面（`sp-b-off-unchanged.png`）：远处网格逐像素相同；h150 雪山 1.27% 为两次运行之间近档的两种随机状态（同 jar 重跑也在两态间变），与本卡无关。
- 配光（0dbc06314）：`sp-b-light-{noon,sunset,night,rain}.png` 三联（关光影 / 平涂 / 配光）。网格随 BSL 天色变暗、偏色，水面映天色。tone 四系数仍默认 1/1/1/0，**边界配色定默认未做**。
- 已知：① 日落 h400 平涂与配光版海面有弯曲浅色细线（关光影无），疑为 blend 判云把底图混入，待查；② 屏幕中线四象限缝 = 世界 z=0 的瓦片交界（台架相机沿 z=0 飞；z=700 机位无缝；**关光影也有**，属网格原有问题，另开）；③ 关光影时网格夜里不变暗（原有行为）；④ 太阳方向与 BSL sunPathRotation 有夹角，不追求一致。

### §7 待做：按画面曝光与日落色（Fable 11-24 同意，排在 meshArt 定稿后）
- 23-m15 交界（h150）：网格比 DH 暗 38–65%；日落 dH 177（天光取样丢了太阳侧）。
- 计划：合成处自动曝光 = 交界 target/mesh 亮度比；天光按太阳方位加权；SunColour 取太阳方向地平线色。目标 |dL| ≤10%，dH ≤10°。
- 约束：时间常数 ≥2 s，每帧限幅，有效像素不足时保持上一个值；冷启动用五时段离线默认值（1.6–1.9 倍）；目标侧只取地形（排除天空/水面高光）；只用于光影路径，原版路径用 meshArt 固定参数。
