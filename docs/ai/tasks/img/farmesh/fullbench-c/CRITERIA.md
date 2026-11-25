# 台架 C · 判据与口径（拍图/取数前写死，之后不改；如需改另起 v2 并注明原因）

三项均为测量项，规划方未给通过线的只报数，不自定"通过/不通过"。证据等级标注见各项结果 README。

## 公共
- 环境：用户整合包（bench/pack-jars，136 mods，SHA 已核），Forge 47.3.32，JDK 17，Xvfb + Mesa llvmpipe（约 1 fps，帧时间不外推），-Xmx6G，LC_ALL=C.UTF-8。canary `mixin.chunk.replace_streams=false` 为台架偏差：**涉及区块加载/DH 生成速度的结论均注明此偏差**。
- DH 用户配置原样（earthCurveRatio 0、transparency FAKE、enableVanillaFog false、lodChunkRenderDistanceRadius 256、HIGH/HIGH、distantGeneratorMode FEATURES、numberOfThreads 16）。无光影（Oculus 装着，shaders 关）。
- 世界 fbc：seed -6920831520268182253，创造/旁观者，doDaylightCycle false、doWeatherCycle false、doMobSpawning false。
- jar：容器构建，台架密钥 sealCores，**BENCHKEY-NOT-DEPLOYABLE**。每个结果写明提交号与 `radaraddon-dhground.toml` 全文。
- 亮度：截图 sRGB 8 bit → 线性化 → Y = 0.2126R + 0.7152G + 0.0722B（与台架 B WATER-0 的"线性亮度"一致），比值用中位数之比。

## ① dhprobe（FM2-1a 卡 §5）
- 三处：山地、海岸、建筑（村庄）。每处选**从未到访、离所有已到访点 ≥4.5 km** 的位置（DH 生成半径 4096 格），保证"刚生成"态真实。
- 两态：
  - 刚生成：传送到达后等原版 RD 区块加载完（F3 C 计数稳定）再 3 分钟，跑 `dhprobe 8`、`dhprobe 512`。
  - 生成完：原地不动，直到 DH 数据库 FullData 行数 10 分钟内增长 <1%，或到达后 60 分钟（先到者为准；写明是哪个），再跑同两条。
- 报：16/64/256 列冷/热耗时（命令原样输出）；与已加载真实区块的顶面差/海床差中位/p95/最大、水面一致率、顶方块一致率（命令原样输出，只对 dhprobe 8 有对照）。
- 文件线程占用迹象：dhprobe 运行期间每 0.5 s jstack 采样，统计 DH 文件/IO 线程处于 RUNNABLE 的比例与 `radaraddon-dh-probe` 线程阻塞在 DH Future.get 的比例；对照 probe 前 30 s 同法采样。
- **找到率随距离**（最关键）：
  - 主数：读 DH 自己的 SQLite（`saves/fbc/data/DistantHorizons.sqlite`，只读打开拷贝），以 64×64 section 为单位，从相机向外每 256 格一档（0–256、256–512…3840–4096，用列心水平距离），每档报：DH 已生成占比（任一 DetailLevel 覆盖该列）、公开 API 可读占比（DetailLevel 0 section 存在；公开 API 只读 detail 0，读码结论）、可读/已生成。
  - 校验：`dhprobe 512`（16×16 网格，间距 512）的 found 数与按数据库预测的同 256 点可读数比较；dhprobe 8/512 各尺寸预测与实测 found 一致才采用数据库口径，不一致如实报差并以命令输出为准。
  - 另报：各档 DetailLevel 0 section 的 ColumnGenerationStep 分布（区分 DH 自生成与真实区块来源，内部字段，仅数据库读出，不经公开 API）。

## ② DH 开的交界亮度表
- jar：冻结版 `feat/farmesh-freeze-1124@777191339` 与 `feat/farmesh-after-freeze` 测试开始时的头（写明提交号）。
- 条件：无光影；DH 开；原版雾按用户配置（DH 的 enableVanillaFog=false）；正午 6000、黄昏 12500、午夜 18000、雨（6000+rain）、雷（6000+thunder）；陆地、水面各一机位。同一机位、同一视角两 jar 共用。
- 机位：高度 h100–h160，俯角使已加载区边界（真实区块外缘）位于画面中部；记录群系、水深（F3 抽查）、该方向 DH LOD 是否已生成（数据库 + 画面）。
- 交界定位：同机位同条件拍"网格开"与"网格关"两张；两张差异 >2/255 的像素 = 网格像素；每列取网格像素区的最下沿为交界行（排除小地图、聊天、准星区域；只取画面中间 60% 列）。
- 条带：交界内侧（向相机一侧）24–40 px 的真实区块像素中位数 Y_real；外侧 8 px（交界向上 1–8 行）网格像素中位数 Y_mesh；比 = Y_mesh / Y_real。目标 0.9–1.1（发布门槛 V2 同带宽口径之外，按本请求口径）。
- 若交界外侧紧邻的是 DH LOD 而非网格（网格开/关无差异的列），该列不计入，报计入列数；全画面无网格交界时报"外侧为 DH，无网格交界"，另报真实区块/DH 的同口径比，不当作网格结果。
- 每格同时报 sRGB 中位色与色相差，供参考，不作判据。

## ③ 高空用例（统一深度合成卡 §6.2）
- jar：`feat/farmesh-unified-composite` 测试开始时的头（写明提交号）与冻结版 777191339（只用于地平线俯角对比）。
- 海拔 2000/5000/10000 × 视线中心落地距离 2/4/8 km（俯角 = atan(h/d)），朝向固定（写明），正午晴；meshComposite false / true 各一组。
- 另每海拔一张"地平线镜头"（同朝向、俯 15°，保证地平线在画面内）：composite false、true、冻结版各一张。
- 截：网格与 DH 接缝、地平线与霾带形状（原图 + 必要时放大裁切）。
- 地平线俯角（地平线镜头）：画面中线列（及 x=320/960 两列）上自上而下第一处"天空→非天空"突变行（相邻行线性 Y 差 > 该列天空段相邻行差中位数的 5 倍，且之后 5 行保持），俯角 = 15° + atan((row − 359.5)/f)，f = 360/tan(FOV/2)，FOV 取 options 实际值。报 composite false/true 与冻结版的差。|Δ| > 0.25° 记为"位置跳动"（只是记录口径，判定归审查者）。
- 不做肉眼"好/坏"结论，只给图与数。
