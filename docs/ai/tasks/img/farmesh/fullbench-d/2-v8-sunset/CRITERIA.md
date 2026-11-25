# 台架D · V8 夕阳/夜晚/正午白带：判据（取数前写死，取数后不改）

口径来自原实现会话（session_01AcTM7PXtsogitpcZEVbi7R，11-25）与统一深度合成会话的请求；脚本原样取自 feat/farmesh-bench-pack 的
`tools/ai/farmesh/horizon.py`、`pixdiff.py`（复制到 tools/ai/fullbench-d/，未改）。

## 版本（三版同一世界、同一点、同一配置，只换 jar）
- F 冻结版 777191339（+ CampaignRuntime 一行编译修补，与远景无关）；A feat/farmesh-after-freeze@6031e333b（meshComposite=false）；U feat/farmesh-unified-composite@f85da94a9（meshComposite=true）。
- 原版参考 V0：同机位同时刻 mesh off（`/radar_farmesh off`，F jar 下拍；U jar 下补拍一张核对与 F 的 V0 一致）。

## 场景
- 无光影（Oculus enableShaders=false）；**主表 NODH**（台架临时移走 DistantHorizons jar，测完放回）；DH 开另列表（时间够再做）。
- 机位 X/Z = 808.5 / -223.5，Y = 578 与 200（绝对高度）；spectator。
- 朝向：west = yaw 90 pitch 0；westd10 = yaw 90 pitch 10（俯）；east = yaw -90 pitch 0；eastd10 = yaw -90 pitch 10。
- 时刻：12500（夕阳）、6000（正午）、18000（午夜）；`/weather clear`，doDaylightCycle/doWeatherCycle false。
- 画面：1280×720，垂直 FOV 70，视角晃动关，FOV 效果 0，原版云关，F1 隐藏 HUD。
- dhground：用户原 toml（新 jar 迁移值照收），只改 mesh=true、meshArtLight=false；U 另设 meshComposite=true。配置全集随结果附。
- 等待硬判据：`/radar_farmesh status` 中 wanted = come = on screen (live)，holes 0；之后转到朝向至少 3 s 且 ≥2 帧再截图。达不到时记录实际数并注明"未到齐"，不当作合格数据。

## 判定
1. 朝落日不退步（硬条件）：west、westd10 @12500，h578 与 h200，A 对 F、U 对 F 各跑 pixdiff（画面顶到几何地平线下 3°）：**p5 ≥ 0.98 且 暗 >2% 占比 ≤ 1%** ⇒ 不退步；否则退步。同时报中位、p95、暗>5%、亮>5%、最大通道差与差异图（亮的方向不判，交审查者肉眼）。
2. 白带比值：horizon.py 的亮带（几何地平线上方 0–3° 的行，线性亮度 Rec.709 均值），比值 = 该版 mesh on ÷ 同机位同时刻 V0 的同一组行：
   - 午夜 18000、正午 6000（west 与 east、h578 与 h200、两种 pitch）：报比值；∈ [0.9, 1.1] 记"合格（实现口径）"，并另列门槛卡 V1 上限 ≤ 1.15 是否满足。
   - 背落日：east/eastd10 @12500，同一比值与同两档。
3. 几何地平线 ≠ 网格地平线（曲率），三版一律按几何地平线取行，报告注明。
