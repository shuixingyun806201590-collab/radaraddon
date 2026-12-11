# WX-RAIN-2 独立子审：雨与雷暴频率

审查者：`/root/weather_independent_review/rain_frequency_review`。2026-12-11（UTC+8）。

**本范围结论：源码通过，未发现阻断或必须返修项。** 这只覆盖固定验收 1、2、4 的雨侧、5 及雨侧预算；雷声和云柱由主审另外核实。整包发行、游戏画面、BSL、多人握手、用户硬件帧时间没有在本子审验证。

- 冻结基线：`67a2fd3a7b8bd06916bfcb84caee1da5a9f04b3e`。
- 已推源码候选：`3780a4af72df62bd1f6db78f8c4776fe6723bf34`；feature head `78745b21e26e7ef78b664cb101c1463d34f545f7` 的后续内容只作任务记录。本子审的五份生产文件均独立计算 Git blob，与候选预期一致，见 `review-manifest.json`。完整远端祖先及路径核验由主审负责，不能把本地稀疏 Git 祖先当远端基线。
- 只写本目录与原测试生成的临时 build 输出；没有修改生产、原测试断言或远端。

## 沿实际入口的审查

`RegionalPrecipitationRenderer.prepare/draw` 仍从原 `PrecipitationCache` 上传列数据，使用真实 `precipitation.vert/.frag`，一次 `glDrawArraysInstanced`，RGB 混合为 `ONE, ONE_MINUS_SRC_ALPHA`，目标 alpha 保留（该类 39–64 行）。本次可见度测试确实编译这两份生产 shader，执行同样混合因素，读取像素和 transform feedback；没有用 Python 雨量公式替代生产实现。

雨顶点的 44–50 行将雨层从 `1 + 7 × intensity` 改成 `4 + 4 × sqrt(intensity)`，视觉强度先在 0.01–0.10 连续渐入，再由 0.48 递增到 1。雪在独立分支仍取原 amount 和两层。67–77 行提高雨线宽、长，并用 `abs(along.y) + abs(right.y * width)` 覆盖整条雨线的屋顶余量；不再依赖不足以容纳最大新雨线的固定 1.5 米。片元 35–40 行只提高雨 alpha 和最低光照，雪与水面/地面反馈保留原计算。

雨 CPU 路径没有生产修改。`PrecipitationLayout` 5–6 行仍为 2048 雨实例、128 落点、8192 字节 stream；`PrecipitationCache` 31–58 行仍限制每 tick 共 64 次列/落点候选读取、最多 8 个落点候选。原测试实际执行高速、传送、世界切换、未知块不创建、屋顶、雪及古老时间案例。更多、更大的可见雨线增加片元工作，固定实例数不能证明 FPS 不变。

`RegionalWeatherField` 6–9、30–36 行和 `volume.glsl` 14–32 行同改 storm formation 区间为 0.74–0.90；普通覆盖/湿度/变化噪声、普通雨曲线、水平尺度 4、384000 空间重复长度没有改。`StormFlashField` 与冻结基线字节相同，原 `CELL=6000, PERIOD=240` 和出生/18 tick 显示周期仍在，降低出现量来自天气场达到条件的区域减少。

`WeatherSnapshotPacket` 仍只同步维度、时间、regional 开关与扰动；没有同步形成门槛，因此同包格式下改双端天气语义仍须区分版本。`WeatherNetwork` 12–15 行的版本已改为 `3`，两边均用 `VERSION::equals`；包号 0、字段、方向未改。此处已审源码拒绝旧版本的谓词，但没有把它称为多人实际握手测试。

## 独立实跑结果

| 执行项 | 本次结果 | 证据 |
| --- | --- | --- |
| 当前真实 GLSL 可见度、雪、落点、屋顶顶点、深度、负/边界坐标、天气归零 | 258/258 | `rain-current/results.json`、`checks.json` |
| 精确冻结旧 shader 同组反例 | 两份 shader 成功编译和执行；21 个可见度目标失败，进程 exit 1 | `rain-baseline/results.json` |
| 原 Java 缓存、已加载块、预算、坐标/时间检查 | 1724 通过 | `retained-1724.txt` |
| 原生产 GLSL 与 CPU/GPU 布局组 | 27 通过；1024 列布局最大误差 0 | `retained-27.json` |
| 原真实 GLSL 运动/落点组 | 1300 通过；1240 条可见运动，速度/长轴最小对齐 1.0 | `retained-trajectory/gpu-results.json`、`trajectory.json` |
| 当前/基线真实 Java 天气场 | 各 131072 固定样本；7 项比较通过 | `frequency-current/results.json` |
| 旧 Java 天气场负对照 | 两次实际编译/执行，两个减频断言失败；expect-old 驱动 exit 0 表示负对照命中 | `frequency-old/results.json` |
| 真实天气 GLSL 对 Java oracle | 882 点通过，最大误差 `4.930425233418134e-6`，门槛 `5e-5` | `cpu-gpu-field.json` |

全部八条执行命令、返回码、候选源指纹写入 `review-manifest.json`。原测试与基线副本逐字节比较：三个原雨检查脚本、GL harness、天气场 probe，以及 renderer/cache/layout、闪电类和 snapshot 包，共 11 份均相同（`retained-identity.json`）。原断言没有被放宽或删除。旧源码的失败发生在真实执行后的目标行为断言，不是编译错误。

可见度的八帧平均清晰像素（640×360 合成夹具、阈值为相对背景最大通道差 ≥0.025）独立复现为：

| 背景 | 小雨：旧→新 | 中雨：旧→新 | 大雨：旧→新 |
| --- | ---: | ---: | ---: |
| 白天地面 | 6.9→439.9 | 447.4→2746.8 | 2631.9→6579.1 |
| 白天天空 | 0→257.8 | 237.8→1990.8 | 1933.25→5040.0 |
| 夜间 | 0→255.8 | 0→1984.8 | 823.9→5021.9 |

我另亲自查看了本次生成的 `rain-current/rain-fixture-comparison.png`：三档增强及层级区别可见；这是合成 shader 对照图，不能当游戏截图。新小雨每个采样帧均满足清晰像素目标。雪和落点对比是同帧逐像素比较，屋顶检查读取实际发出的六个顶点，避免只检查中心位置而漏掉加长雨线末端。

场采样覆盖一个 384000×384000 空间周期和一小时演化周期内八个时刻。达到实际闪电条件 `storm >= .65 && rain >= .25` 的点从 **13373 降到 4656，即旧版 34.816%**；满强样本仍有 2827。普通 coverage/humidity/variation/cloudBase 全数组一致，原本无 storm 的普通雨量也逐值一致。负坐标、世界边界、`Long.MIN_VALUE+1`、`Long.MAX_VALUE-1` 在 882 行 CPU/GPU oracle 中实际执行。这里只量化固定场占有率，未声称玩家游戏内随机刷新率的精确百分比。

## 固定验收映射与剩余边界

| 固定项 | 本范围判断 |
| --- | --- |
| 1 三档增强、归零、旧失败 | 完成：真实 GLSL 258 项与冻结旧 21 项失败支持；主观实机观感仍待验。 |
| 2 雪/落点/屋顶/深度/坐标/预算 | 完成：原 1724/27/1300 实跑、像素等价与顶点屋顶检查支持。 |
| 4 原回归和预算 | 雨侧完成：原断言字节未改且实际运行；雷声侧由主审另外签结论。 |
| 5 减频、满强、尺度/节奏、CPU/GPU | 完成：固定生产样本、旧反例、882 点 GLSL 比对，以及未变源文件身份支持。 |
| 6 预算/成本（仅雨侧） | 既有实例/CPU 上限保留。更高片元工作明确保留为实机性能待验，不能作无成本结论。 |

没有发现需交实施者修复的生产问题。所有运行均为 JDK17 与 Mesa llvmpipe/实际 GLSL 的受控回归；它们不代替 Minecraft 启动、玩家听感、BSL、多人和硬件帧时间。完整 Forge/reobf/seal 的既有阻塞也没有在本报告改写为通过。主审仍须完成完整候选身份、雷声/云柱审查和合线后的远端读回。
