# FAR-MESH 冻结可测版（11-24）

执行：Claude（本会话） · 审查：Fable（渲染 / 协议 / 主线程读取 / 磁盘写入） · 分支 `feat/farmesh-freeze-1124`（已合 integrate 19cb1126c）

## 通道与构建
- 自有通道 `radaraddon:dh_ground` VERSION **6**：v6 在 v5 之上加真值字段。双端须同一 jar。主通道未动。
- 未改 NBT / SavedData / Registry ID。磁盘缓存是新文件 `<存档>/radaraddon_farmesh/<维度>/`，默认关。
- 容器里 Gradle 起不来（JDK 21 对 Gradle 8.1.1），全量 `reobfJar --offline` 交 Windows 侧。dhground 模块已用台架构建编译通过。

## 默认值（`config/radaraddon-dhground.toml`；已有文件里的旧值会保留，测前请核对）
| 键 | 默认 | 依据 |
|---|---|---|
| mesh | false（`/radar_farmesh on` 开启） | 不变 |
| meshArt / meshArtSky / meshArtCloudShadows | true | 台架 r 系列多轮运行已验 |
| meshTextureSlots（每片贴图块 + 边框） | true | 接缝已验 |
| meshFadeSeconds | 1.0 | 有异议：渐变和 35% 过渡带在台架 lod48/sf48/live48 真游戏跑过，0 异常；渐变把 h400 的 >8 跳变降了约 25%；h2000 两边都是 0 |
| 3×3 众数 / quart 缓存 / threads=0（自动） | 开 | stage5/6 已验 |
| meshTruth | **false** | 一致率未过 |
| meshFinalDensity | false | 样本 p95 3.0，未达 ≤2；49 的竖向插值改法待测 |
| meshCornerCurve（新） | false | 50 的角点改法和起伏收敛未上游戏 |
| meshDiskCacheMB | **0** | 重启命中的修复（dc1b6db6f）未复测。开启方法见清单第 5 条（填 1024），stamp 不符的旧文件读到即删，关服最多等 5 s |
| meshClimateLerp | false | t0/t1 已 ≥99.4%，t2 已排除；成本 stage8 未测 |
| meshWithShaders | off | BSL 下的日落、雨天未调 |
| meshClouds | false | 云层直边 bug 未确认修好 |
| prefetchAhead | false | 不变 |
⑨ 曲率 / 天空：meshCurvature、meshSky 沿用已合的实现；天空方案分支未合。

## 已知问题
- 高速低空时近处偏糊；前方 1 km 粗档落后 1.2–1.9 档（台架 0–2 fps，实机待验）。
- 飞行中约 35% 的瓦片在视野内才上屏，靠 1 s 渐变遮掩；台架指标未到 0。
- 网格 − 真实区块 p95：t0 约 5，粗档约 12。原因：格角取平均会削峰，近档还叠加细节起伏。修法 b/c 在开关后面，d 为下一批。
- BSL 下日落和雨天未调；云层直边 bug 未确认修好。
- 近处原版区块加载时露出石头剖面边墙，这是原版行为，不属于 LOD。
- 高空时网格够不到地平线（meshCurvature 维持现状；⑨ 远铺未带入本版）。

## 用户实机清单
1. 进单人存档。先打开 `config/radaraddon-dhground.toml` 核对：meshTruth=false、meshDiskCacheMB=0、meshCornerCurve=false。
2. `/radar_farmesh on`，飞到 400 和 2000 高，四周转一圈。看：远处无缝、无色块、无黑洞；切档时不闪、不突跳。
3. `/radar_farmesh status` 看四处：`wanted` 与 `on screen (live)` 接近；`come -> on screen` 的 median 和 p95；`within 1 km coarser than wanted by` 的 now 和 at most；`texture blocks ... none free` 为 0。`/radar_dhground`（需 OP）看：`failed 0`；`ms of its thread's CPU`（每片 CPU）；`held back`；`disk cache off`。
4. 以 250 m/s 以上低空飞 1 分钟。看：前方是否先粗后细可察觉（主观打分）、帧时有无尖峰。
5. 可选开关逐个试：meshDiskCacheMB=1024（退出再进同一地点，地形应在几秒内齐）、meshCornerCurve=true（山脊更挺，片边无缝）、meshFinalDensity=true（贴地更准，看 CPU）、meshTruth=true（近处颜色更贴真）。
6. 日志里搜 `DhGround`、`Exception`、`tiles failed`，有就贴出来。

## after-freeze 待办 / 待替换（feat/farmesh-after-freeze）
- edgeW（f7aaf6330，日落光照回冻结版的渐入权重）：现在按"相机所在区块 ± 视距"方阵到边缘的距离计算，高速时和实际已渲染集合对不上（只是渐变权重，不致命）。**待替换**：改用统一深度嵌合的"实际边界"来源。
- 0→1 km 渐入在黄昏可能读成一圈亮度坡或光晕：需要 h200 俯视交界并排图确认（AIRC 11-24）。
- 台架整机临时偏差：canary `mixin.chunk.replace_streams=false`。区块票级相关结论都须注明，配置补齐后重跑。
- 黄昏渐入（f7aaf6330）已定，不再调整（AIRC 11-24：暂停观感项）。台架 47afcb49d 测得：远景 h578 为冻结版的 0.98 倍，达标；交界内约 2 km 偏暗（h200 时 1.7 km 处 0.81–0.88 倍、0.9 km 处 0.50–0.82 倍）。这是"与真实区块一致"的取舍，FM2 核心通过后再看。
- FM2-0 基线与逐帧取证在 `test/fm2-0-baseline`（不进 integrate）。给用户的取证 jar 须满足：整机 A/B/C 跑通、无崩溃、自检能出文件；必须用真密钥构建，标为"取证用测试版，不是更新"，附回滚办法，并经用户本人同意后才装。
