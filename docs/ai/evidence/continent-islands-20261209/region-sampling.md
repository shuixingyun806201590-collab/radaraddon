# 区域密度与独立高度采样验证

生产文件为 `ContinentRegion`、`ContinentRegionDensity`、`ContinentTransitionSampler`。范围统一为 signed distance `d <= 64` 使用原大陆分支，`d >= 240` 使用原世界分支；中间 SCALAR 与 INITIAL 值平滑混合，只有 FINAL 使用独立两套原生 `getBaseHeight(OCEAN_FLOOR_WG) - 1` 的平滑目标高度，生成单调剖面 `clamp((h + 0.5 - y) * 0.125, -1, 1)`。

两套采样器从原始 settings 与私有大陆 settings 各自建立 generator/RandomState，不拿 live level/chunk 或正在插值的 NoiseChunk。FINAL 高度使用 access-order 缓存，容量 2048；实际原生采样在缓存锁外执行，允许同一冷列并发重复计算。计算绑定同一已发布 snapshot，过期会抛 CancellationException；缓存命中也检查 epoch。`mapAll` 保留两个分支、噪声 visitor 转发与 sampler 身份。

NoiseChunk 会主动求插值/cache marker 输入，因此每个 marker 输入带同一 snapshot 的内部 BranchGate：在另一分支已完全无用且超过 32 格插值裕量时短路，避免全世界计算两套地形。该 gate 与外层 RegionDensity 均为运行时类型，不注册数据包 codec；编码入口保留原 generator settings 字段。

## 命令与结果

```bash
python tools/ai/terr2/check_region.py \
  --runtime /workspace/scratch/9486b68cb995/continent-real-runtime
```

从当前生产源码干净编译，使用真实 Mojang 1.20.1 runtime、保存的 seed 12345 v2 guide，以及实际生产 `ContinentWorldOverlay.combine`。结果：

```text
ENDPOINT_NEIGHBOUR_SAMPLES native_height_pairs=109
MARKER_PREFILL outside_original=196 outside_continent=0 inside_original=0 inside_continent=196
REGION_REVIEW PASS checks=31597 native_endpoint_columns=66 router_parts=15 final_height_pair=1 initial_height_pairs=0
```

覆盖：

- 多边形各边附近 66 条完整 384 高度原生列，与端点应选的原世界/旧大陆逐 BlockState 相等；15 段 router 在五个高度逐双精度 bit 相等。
- 清空 raw ZoneTerrain/ContinentTerrain globals 后，实际 native endpoint 与 marker 仍正确绑定 captured snapshot，scope 不泄漏。
- 在真实 NoiseChunk marker 输入装计数器：外区只算 original，内区只算 continent；重复 `mapAll` 不叠加 gate。
- FINAL 同一过渡列在所有 384 个高度查询，仅增加一个原生高度 pair，剖面单调；INITIAL 的 384 个高度精确等于两套已绑定原生初始密度的廉价混合，不增加 native pair。旧 epoch 的缓存命中与区外 compute 均拒绝，worker 白名单不接受旧 snapshot。

初稿曾让 FINAL 与 INITIAL 都使用 native 高度。其 66 条 endpoint 产生了 616 个邻域 native pair，FarMesh 专项还观察到 cold tile 明显性能退化。最终实现保留 FINAL 单调高度，而让 INITIAL 恢复廉价混合；当前同一专项邻域请求降到 109。精确性能结果由 FarMesh 专项单独记录。

首轮测具曾要求“每条原生 endpoint 列均不触发任何 transition 采样”，该断言失败；完整 endpoint 列/密度当时已全部相等。真实 NoiseChunk 对 final density 包裹 `cacheAllInCell`，会在边界列预填整格，旧 INITIAL 还通过 aquifer 产生额外邻域请求。最终测具只对直接 endpoint compute 要求不采两套高度，仍保留原生整列相等验证，不把合法邻域查询隐藏为零。

这里证明生产区域类的端点与 marker 行为，不代替过渡形态专项，不声称所有种子、用户实际群岛数据包、完整 Forge/Windows 整包或 GPU 已验收。原世界参考使用原版设置，私有资源闭包 codec 的独立证据见 `resources-hooks.md`；更多过渡/不同原始地形验证由独立 reviewer 与 FarMesh 专项提供。
