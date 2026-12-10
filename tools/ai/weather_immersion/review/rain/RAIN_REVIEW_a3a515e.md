# 雨与表面落点独立子审：a3a515e

审查者：全新独立子审 `/root/weather_independent_review/rain_impact_review`；没有参与实现。

范围：固定验收 1、2，以及雨路径相关的 6、7。候选 `a3a515e727a8413a0397cf2b752d4d67da750d3b`；基线 `8644982798f18b74bed14a4f5e202c7a0d0b6e86`。主审已核对全部 23 个生产 blob 等于远端候选，本子审没有改生产或原证据。结论只覆盖该候选，不是完整 Forge / reobf / seal / 实机通过。

## 结论

**存在一项须修复的中严重度缺陷；验收 2 暂不能记完成。** 实际雨线方向、分层/周期随机与有界调度的复现结果成立，但表面形状查询把 X、Z 参数传反，使非对称楼梯上的水花高度错误。现有大量断言没有覆盖非对称表面。

## RAIN-1：非对称碰撞形状的局部坐标传反

- 严重度：中。雨落点视觉正确性问题，不涉及存档、伤害或加载。
- 位置：`src/main/java/com/yourname/radaraddon/weather/client/RainSurface.java:23`。
- 场景：石楼梯方块位于 Y=63，北向；局部落点 X=0.2、Z=0.8。
- 预期：实际形状低台阶高度 63.5，水花偏移后为 63.512。
- 实际：生产 `RainSurface.read` 返回 64.012，悬空 0.5 格。交换采样点到 X=0.8、Z=0.2 时则低 0.5 格，水花埋入高台阶。
- 原因：官方 MC 1.20.1 的 `VoxelShape.max(Axis, double, double)` 以 `AxisCycle.FORWARD(axis)` 和 `BACKWARD(axis)` 解释两个坐标；对 Y 即 Z、X。当前调用却为 `shape.max(Direction.Axis.Y, px-bx, pz-bz)`。
- 建议：将该调用的两项局部坐标互换，并补四朝向楼梯和其他非对称碰撞形状回归。无需改预算、事件池或渲染器。
- 独立复现：`RainSurfaceReviewProbe.java` 使用真实原版 `BlockState`、`VoxelShape`，调用实际生产 `RainSurface`；用形状 AABB 的 X/Z 覆盖与最高 Y 独立计算预期，没有重复生产 `max(Y, …)` 实现。四方向 × 四点共 16 项，8 项错，实际编译 exit 0、探针 exit 1。
- 原始证据：`asymmetric-a3a515e/result.txt`、`asymmetric-a3a515e/identity.json`；首次相同复现保留在 `surface-probe-result.txt`。

在仓库根目录复现（会重新编译当前的生产 RainSurface / RainSurfaceView）：

```bash
python tools/ai/weather_immersion/review/rain/run_surface_probe.py \
  --output tools/ai/weather_immersion/review/rain/asymmetric-confirm
```

该探针依赖本次已生成的 `review/rain/java/classes` 中世界/区块调度 fixture；实际块、流体、形状 API 来自官方客户端 classpath。它不是完整客户端或 Forge 游戏。

## 实际复核结果

| 验收/路径 | 本次结果 | 依据与限制 |
|---|---|---|
| 1：真实雨 shader 运动、随机性、世界稳定 | 源码专项成立 | `gpu/gpu-results.json`：真实 GLSL transform feedback 与像素测试 1300；1240 条可见轨迹方向一致，最小余弦 1.0；覆盖层/周期变化、相机移动、相位进位、正负世界边缘的采样方块约束。不是实机画质/FPS结论。 |
| 1：旧源码反例 | 实际行为失败已复现 | `old-gpu/trajectory.json`：旧 shader 编译链接成功，1238 条可见轨迹，最小余弦 0.974149942；在方向断言失败，exit 1。旧顶点/片元 blob `b83e7d4f64c748762c4c0690b3eab6819bb89380` / `f953ec10dd157f538eae31f6a1b856c0f3a5324b` 已独立从 GitHub 基线核实等于本地 HEAD 输入。 |
| 2：地水区别、过期、遮挡与未知地形 | 部分成立，RAIN-1 未闭合 | 真实 shader 水环像素 132→342，地面水花 50，过期/未知记录/遮挡均 0；真实 MC surface/cache 检查 14777 通过，但新增非对称楼梯探针 8/16 失败，不能据旧套数量签全表面正确。 |
| 2 / 7：容量、候选、加载边界 | 源码与针对运行支持 | `PrecipitationCache.java:34–89` 每 tick 合计最多 64 列/落点候选、最多 8 新落点尝试；`RainImpactPool` 固定 128 项，8/16 tick 寿命；`RegionalWeatherAccess.loaded` 使用已有 FULL chunk、create=false。`RainSurfaceView` 限本已加载区块，BE 只读已有 map；没有逐滴实体或加载请求。 |
| 6：上游取消与生命周期 | 雨路径专项成立 | `MixinRegionalPrecipitation` 仅在 renderer.active 时取消原版 render/tickRain；Cumulus AFTER_SKY begin/prepare、禁用 suspend、reload release 路径已追踪。实际 renderer 生命周期 15 项覆盖禁用、浸水、换世界、断开、重载、shader 编译失败后原版回退。CloudProgram/状态和 Minecraft 单例为显式边界。 |
| 6：缓冲与状态 | 雨相关代码检查支持 | `RainColumnStream` 固定 8192 byte，上传保存/恢复 ARRAY_BUFFER 与 texture buffer；samplerBuffer 独立 unit 2，draw finally 恢复绑定，外层 Cumulus 保存/恢复总 GL 状态。该子审没有声称全云合成状态或真实驱动验证。 |
| 7：绘制和 CPU 工作上限 | 源码专项成立 | 单 draw 2176 实例（2048 雨 + 128 落点）；upload/revision 与固定池有界。没有每帧资源 IO、全世界扫描或生产同步读回；GL 测试读回只在工具。未测真实 GPU 帧时间。 |

## 测试可信度与剩余门槛

本次重新执行的 Java 组编译使用官方 JDK17 `--release 17` 与实际 MC API；API 编译、表面/cache 运行和 renderer 有边界运行的结果分别保存在 `java/`。实际 API 不是替身。世界/区块调度、Forge/project 服务，以及 renderer 的单例/options/GL 程序状态有明确 fixture，不把它们称为真实游戏。

旧 `test_regional_precipitation.py` 的已有断言没有删减；改动为新增事件依赖及明确拒绝 impact 的旧世界边界。旧 GPU 诊断由所有层中心等同 anchor 改为验证 sampled anchor/hash，新增实际顶点组另测每层随机中心留在同一采样方块；该适配与新增随机落点要求一致。它们没有覆盖此次发现的非对称碰撞形状错误。

完整 reobf/seal 已被根侧实际尝试，但 ForgeGradle 离线插件缓存缺失，未进入发行构建。该子审未运行 Forge 游戏、BSL、多人或用户硬件帧时间；不提供无条件“通过/直接合”结论。
