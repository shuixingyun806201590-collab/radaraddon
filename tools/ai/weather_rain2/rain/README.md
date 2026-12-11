# WX-RAIN-2：三档雨的可见度

基线：`integrate-20261014@67a2fd3a7b8bd06916bfcb84caee1da5a9f04b3e`。
本组仅修改生产 `precipitation.vert` 和 `precipitation.frag`；没有改 Java、天气物理量、云形、采样范围或降雪。

## 实际修改

旧版小雨同时降低雨层数量、雨线宽长和透明度。例如雨强 0.15 在强度曲线上仍接近一层，片元峰值 alpha 只有约 0.072，淡背景或夜晚难以看见。

- 雨的有效层数从 `1 + 7 × intensity` 改为 `4 + 4 × sqrt(intensity)`。仍只使用原有八层，不新增实例。
- 雨强在 0.01–0.10 之间平滑渐入，之后视觉强度从 0.48 到 1 连续变化。晴空、云边缘、雨停可以归零，不把小雨下限变成永久雨幕。
- 雨线半宽从 0.012–0.035 改为 0.026–0.055，半长从 `0.25 + 0.9 × intensity` 改为 `0.55 + 1.1 × intensity`，原雷暴半长贡献保留。三档密度、宽长及透明度仍连续递增。
- 雨片元 alpha 系数从 0.48 增至 0.62；夜间雨用 0.40 光照底限，日间原颜色不变。雪和地面/水面反馈保持逐像素等价。
- 加长后的最大半长超过旧 1.5 米屋顶余量，因此以实际顶点纵向范围扩大屋顶保护；不能只加长雨线而留下末端穿屋顶。

固定预算仍为 **2048 雨实例 + 128 落点实例、一次 draw、8192 字节 stream**。雨滴真实速度、整数周期、随机落点、已加载块读取和 CPU 预算均未改。更多和更大的可见雨线会增加片元工作，固定实例数不等于实机帧率已验证。

## 实际验证与局限

新增脚本编译并执行真实生产 GLSL，使用与生产 renderer 相同的预乘混合因素和真实场景深度函数；列数据、天空/地面背景、相机由受控夹具提供。不是 Minecraft 或 BSL 截图，也不是人眼可见度或 FPS 保证。

| 640×360 固定夹具、八帧平均 | 旧小雨 | 新小雨 | 旧中雨 | 新中雨 | 旧大雨 | 新大雨 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 白天地面背景清晰像素 | 6.9 | 439.9 | 447.4 | 2746.8 | 2631.9 | 6579.1 |
| 白天天空背景清晰像素 | 0 | 257.8 | 237.8 | 1990.8 | 1933.3 | 5040.0 |
| 夜间背景清晰像素 | 0 | 255.8 | 0 | 1984.8 | 823.9 | 5021.9 |

“清晰像素”定义为输出 RGB 相对于对应背景的最大通道差至少 0.025。它只用于固定夹具前后比较，不能直接称为雨量增加倍数。新小雨在三种背景的每一采样帧均超过 100 个清晰像素；夜间最少 117。所有采样帧均保持小雨 < 中雨 < 大雨。

- 新组 **258 条通过**：日夜/背景/连续帧；转头、俯仰、负坐标和边界坐标；天气渐入归零、屋顶与场景深度；加长后的雨线顶点全部位于屋顶以上，加宽后全部仍在原采样方块内；雪和落点逐像素等价；目标 alpha 保持。
- 精确旧 shader 成功编译运行，同组 **21 条行为断言失败**（可见度不足），exit 1。基线两份 blob 直接写死在脚本，不能用后来 HEAD 冒充旧版。
- 保留原 **1724 条 Java**、**27 条 GLSL**、**1300 条运动/落点 GLSL** 断言，全过，未修改旧断言。实际可见轨迹 1240 条，速度与长轴对齐最小值 1.0；屋顶、过期/缺失/遮挡落点仍为空。
- 调参时夜间底限 0.36 的方案未满足“每帧至少 100 个清晰像素”（最低 75）；保留失败记录 `evidence/tuning-night-floor-036.json`，最终 0.40 通过。
- 当前没有实机主观观感、当前 BSL 包或硬件帧时间证据；完整 Forge/reobf/seal 由根任务单列。

## 复跑

```bash
python3 tools/ai/weather_rain2/rain/visibility_gpu.py --output /tmp/wx-rain2-current
python3 tools/ai/weather_rain2/rain/visibility_gpu.py --candidate baseline --output /tmp/wx-rain2-old
python3 tools/ai/test_regional_precipitation.py
python3 tools/ai/farmesh_cloud_regression/precipitation_probe.py
python3 tools/ai/weather_20261210/rain/gpu_checks.py --output /tmp/wx-rain2-retained
```

第二条预期 exit 1；须有冻结的两个 Git blob。Java 组要求 `javac`/`java` 为 JDK17，本次使用 `/workspace/scratch/723b5641ed0e/weather-build-runtime/jdk-17.0.21.1+2/bin`。GL 组需要 Mesa surfaceless EGL、numpy 和 Pillow。

当前 source 指纹、逐帧数据与全部失败条目在 `evidence/current/results.json` / `evidence/baseline/results.json`；合成夹具对照图在各自 `rain-fixture-comparison.png`。保留组结果在 `evidence/retained-*`。
