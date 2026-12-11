# WX-RAIN-2 独立子审：实际雷暴云柱

## 结论与范围

**本范围源码通过，未发现经复现的阻断。** 审查绑定已推候选 `3780a4af72df62bd1f6db78f8c4776fe6723bf34`，不是发行包通过结论。审查者为独立子会话 `/root/weather_independent_review/footprint_review`，未参与实施，未修改生产源码或原专项，未远端推送。

本次覆盖任务固定验收第 3 项中的真实云柱、云内/云上排除，以及第 6 项中的工作量、内存和资源生命周期。声音调度、原版声音旁路、VS 世界位、区域连通、协议、合线与发行由主审负责；不能据此子审单独宣称全部八项完成。

本地被审生产 Git blob：

| 文件 | Git blob |
| --- | --- |
| `StormCloudFootprint.java` | `243ffbdc780a80798684d3729550b96f5510181e` |
| `CumulusRenderer.java` | `7eb8dff2d04fefe2287fd41093aaabe17f1f0b08` |
| `volume.glsl` | `3b7674c05ac4e3d80fab4b20ec103bb8f1af7fe6` |

这些本地 blob 与主审给定候选一致；远端树与分支祖先的独立核对由主审汇总。本目录结果另记录所有参与编译生产类的 SHA256。

## 源码亲核

1. `StormCloudFootprint.java:81-96` 使用相同 `WeatherMotion` 相位、雷暴四倍水平尺度、天气演化和 shape 频率。已逐式对照 `volume.glsl:59-88,93-138` 的 storm body、细节侵蚀和 anvil；普通层不参与雷声云柱见证。normalized shape 对 R 单调增、对 cells 单调减，`142-145` 的上下界方向正确；细节侵蚀随高度会改变单调方向，`118-124` 取两个端点的 min/max，未错误固定其方向。
2. `47-78` 的眼位先用上界排除云内，再从低到高扫描。第一次可能占云处只细化一次，并用下侧边界再减 2m；实际放行还要求下界密度超过 `.01`。上方、非有限输入、缺纹理均拒绝。有限步长可能保守漏听薄云边缘，但没有把低界当作云内排除的错误。
3. 静态上限是一次眼位 + 96 个垂直位置 + 最多一次 6 步细化，即最多 **103 次** density 调用。每个 shape 采样固定八 texel；density 最多读取 body、detail 和 anvil 三次。未发现每查询分配、GL 调用、块读取、文件读写或新增线程。
4. `31-39,47-51` 的 cache key 为整 tick 和眼位的三个 double bits，安装/清除均使缓存失效。helper 的输入只依赖确定性天气场、tick/位置及全局纹理；本实现天气不随 world seed 变化，因此同 tick/同位置跨世界复用数值本身不会改变云柱结论。世界换时旧声音清理仍应由主审核对调度器。
5. `git diff` 证实 `CumulusRenderer` 只有两个生产接点：现有 shape 上传和 mipmap 完成后 `install(data)`；现有 `reload()` 释放时 `clear()`。logout 原已走 reload。数据长度已由 renderer 与 helper 双方验证，保留同一 `8,388,608` 字节数组，没有再读取一份 shape，也没有 GPU 回读。该数组被 helper 留存会增加 8 MiB 常驻 CPU 占用，这不是零成本。

## 实际执行结果

### 原生产 helper 专项，未改断言

实际执行现有 `tools/ai/weather_rain2/footprint/run.py`，使用 JDK 17 和原 authored shape / weather noise。shape SHA256 为 `af5cd13bf0408f6b8e69f2d849fd9c17ce9ca5be508e2af8c7b2f9de62cfb803`；noise SHA256 为 `c5717ef0cba3f171348d3a79659a610ebfd9013163f30815718203434579b32f`，脚本实际校验。

结果见 `rerun/results.json`、`rerun/java-results.json`、`rerun/run.txt`：

- 实际 Java 编译成功，**397 项**检查通过，包括缺失/无效资源、非有限位置、云内/云上、同 tick 资源替换与清理。
- **144 列 / 13,968 高度点**的真实 GLSL：CPU 密度上下界违规 0，CPU 放行而 GPU 空列 0。GPU 占云 96 列，2 个弱前缘保守静音；全部 72 个强 front 列有见证。
- 独立本次微基准 2,048 次调用：未缓存中位 15,087ns、p95 22,997ns；缓存中位 57ns、p95 131ns。这是容器 helper 计时，不是游戏 FPS，不能推导用户硬件帧时间。

### 独立追加高度与相机偏移探针

原专项主要验证地面、云峰和最高位置，GPU 高度也与 CPU 96 步对齐。为避免这个同网格盲区，新增审查专用 `ExtendedFootprintProbe.java` / `extended_probe.py`：重新编译实际生产 helper，使用 **72 列 × 513 高度 = 36,936 点**；间距 6.25m，包含 cloud base 以下和云顶以上。相机与玩家相对 XZ 偏移覆盖 0、约 4m、4km、8km，GPU 使用相机相位 + 真实相对坐标，CPU 使用玩家世界位。

`extended-none/results.json`：密度界违规 0；4,751 个 CPU 放行眼位中，位于实际 GPU 云内的错放 0，没有更高 GPU 云体的错放 0；12,449 个 GPU 云内眼位被纳入检查。该探针实际运行生产 `density()`，不是源码字符串检查，也没有以 CPU 自己的分类作为 GPU 真值。

### 实际天气扰动的边界检查

生产 GLSL 在最终 clamp 前乘 `.08..1.8` 的 `impulseAt().x`，helper 的密度界是扰动前几何；不能只凭“.01 比 .002 大”就声称任意扰动后仍可见。因此额外执行合法扰动：

| GPU 扰动 | 实际范围 | 强 front 放行眼位 | 云内错放 | 无头顶 GPU 云错放 |
| --- | --- | ---: | ---: | ---: |
| 单个 20s、半径 2700、强度 1.5 的清空扰动 | 全列实际 scale `.08` | 2,261 | 0 | 0 |
| 八个 1s、半径 2700、强度 1.5 的同位波环 | 实际 scale `.08..1.8` | 2,261 | 0 | 0 |

见 `extended-clearing/results.json` 和 `extended-ring/results.json`。只把 `storm >= .65` 的 **36 列**计入强雷行为结论，因为生产 `StormThunderCoverage.java:35-36` 会拒绝更弱 front；原 72 列仍全数执行。最小强 front GPU 峰值分别为 `.074209079` 和 `.083566770`，均高于 `.002`。这些样本不依赖 rain 门控帮助拒绝，属于强于实际路径所需的云体检查。

第一次追加扰动探针错误地先把 CPU 饱和上界当作 1，再乘扰动值；生产顺序是先乘、再 clamp，原始 storm body 可达到 3。这造成了**审查脚本的假区间失败，并非生产行为失败**；当时云内/无云错放本来也是 0。修正为饱和上界恢复保守 raw 上限 3 后再缩放，区间违规为 0。初次结果和原因保留在 `initial-impulse-harness-diagnostic.json`，没有删除不利尝试。

## 具体限制

- 所有 GPU 执行使用 llvmpipe，不证明其他 GPU 的每一种过滤实现；3/255 区间与有限样本不是连续空间的形式化证明。
- `.01 * .08 < .002` 的松界事实仍成立；本次合法扰动与实际强 front 样本没有复现违规，不能把这个实证结论写成对任意坐标/资源包的全称数学保证。只有发现实际可达反例才应作为生产阻断，目前没有。
- helper 的有限垂直扫描可保守静音薄云边缘；它不负责为整个 GPU 云场定义唯一云 ID。不同雷暴区域的连通归属由主审检查外层 coverage。
- 未运行 Minecraft、BSL、音频设备、多人或 VS 座椅；无发行 JAR、reobf/seal 或部署结论。完整构建的已知环境阻塞不在此子审重试。

## 可复跑命令

从仓库根目录执行：

```sh
python3 tools/ai/weather_rain2/footprint/run.py \
  --javac /workspace/scratch/723b5641ed0e/weather-build-runtime/jdk-17.0.21.1+2/bin/javac \
  --shape /workspace/scratch/723b5641ed0e/weather-perf-shape-repro/src/main/resources/assets/radaraddon/clouds/shape128.rgba8 \
  --noise /workspace/scratch/723b5641ed0e/weather-perf-real-inputs/weather-noise32.rgba32f \
  --output tools/ai/weather_rain2/review/footprint/rerun

python3 tools/ai/weather_rain2/review/footprint/extended_probe.py \
  --javac /workspace/scratch/723b5641ed0e/weather-build-runtime/jdk-17.0.21.1+2/bin/javac \
  --shape /workspace/scratch/723b5641ed0e/weather-perf-shape-repro/src/main/resources/assets/radaraddon/clouds/shape128.rgba8 \
  --noise /workspace/scratch/723b5641ed0e/weather-perf-real-inputs/weather-noise32.rgba32f \
  --columns tools/ai/weather_rain2/review/footprint/rerun/columns.csv \
  --impulse none \
  --output tools/ai/weather_rain2/review/footprint/extended-none
```

后一个命令分别改 `--impulse clearing` / `ring`，并使用对应输出目录，即复现两组扰动结果。编译/运行日志中的个别 HotSpot perfdata 锁告警来自并行 Java 进程，不影响进程退出 0 或断言执行，日志原文保留。

`publish-manifest.json` 只列建议纳入远端交付的小型报告、脚本、JSON 和日志；不包含本地 classes、CSV 大矩阵、旧中间目录或纹理二进制。所有原始中间结果仍可由所列命令重建。
