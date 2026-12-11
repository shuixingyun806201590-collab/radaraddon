# WX-VIS-3：云影路径排查

基线 `integrate-20261014@d9bae296ad9dbe427f21bc34760e2275e1f64f1d`。
排查者 `/root/shadow_brightness_audit_v3`，仅写本目录诊断工具/证据，未修改生产或旧测试。

**本范围结论：没有复现正常云影缓存更新、锚点移动或渐入造成的额外短促变亮，不建议本轮调整两 atlas、阴影强度或云形。** 这不排除用户实机还有其他原因，也不是对所有时间/位置、停帧、光影包和天气场的穷尽证明。主任务另查雷暴对全局 sky flash 的影响；本报告不代替那条路径的证据。

## 三个假设与检查

1. **未完成的 back 层污染 front，换代瞬间清空阴影。** 实际 `CloudGroundShadow.prepare/drawLayer` 绑定 `1-front`，只在 `PLAN.complete()` 返回完整八层后交换。真实生产缓存 shader 的七次 back 更新不改变 front 纹素或照明，最后一层才发布新阴影；同内容纹理交换结果逐像素相同。该假设在受控检查中未复现。
2. **正常飞行或 256m 锚点换格使 ready/fade 重置。** 实际 Java 生产计划在 10/15/30/60/144 fps × 0/160/1000m/s 共 15 条各 90 秒轨迹、69,930 帧中，首次完成后没有 ready 丢失、半成品改变 front、或 fade 回退。真实 shader 在锚点平移 256m 后，18 个相同世界接收点结果最大误差为 0。该假设在上述轨迹中未复现。
3. **显式失效导致阴影退出、亮度恢复。** 源码确实存在该路径，且是有意保护：front 超过 80 tick、相对中心超过 6144m、太阳角跳变超过 0.04、海平面变化/时钟回退/夜间，以及关闭/换世界等会使 ready 失效。真实 GLSL 的 `GroundShadowReady=0` 恢复无云影透射，最强阴影的绝对照明因子可由约 0.70 返回 1.00。4 个应失效场景已用实际 Java 检查。它可能解释传送或长停帧后的短暂恢复，不能据此认定用户本次现象发生了这些前提。

## 结果与限度

| 检查 | 结果 | 证据 |
| --- | --- | --- |
| 实际 Java 计划，JDK17 编译并运行 | 15 条连续轨迹、4 个显式失效场景通过 | `schedule/results.json`、`compile.txt`、`run.txt` |
| 实际云影 helper/cache GLSL | 11 项通过 | `gpu-results.json` |
| 相同帧、相同纹理换代 | 32 帧稳定；相同内容换代误差 0 | 同上 |
| 初次渐入 | 17 个强度位置单调变暗，无回亮 | 同上 |
| 缓存边缘 | 513 点连续，最大每 16m 变化 0.00439435 | 同上 |
| 锚点移动 | 18 个相同世界点误差 0 | 同上 |
| 七层 back / 八层发布 | 七层均保持旧光照，第八层才完整改变 | 同上 |

GL 检查使用 Mesa llvmpipe、受控密度/atlas/depth 输入，实际运行生产 `ground_shadow.frag`、`ground_shadow.glsl`。双缓冲测试控制器是显式工具代码；真正 Java 调度另由独立纯 Java 诊断执行。并未运行 Minecraft、VS 实机、音频、BSL 或用户 GPU，也没有测量 FPS。

源码读到的所有权是：`CumulusRenderer.begin` 先拒绝 shadow pass；启用 shader pack 时 `!ShaderPipelineCompat.packInUse()` 不成立，自有云体/云影路径停用。因此若用户确认只在 BSL 下出现，应继续查该包的曝光/原版闪光入口，不能将这里的受控通过外推为 BSL 无问题。

旧 `/workspace/scratch/723b5641ed0e` 依赖在本轮已不存在，初次两次启动均在编译前失败。host Java21 的 `--release 17` 不可用也如实保留在 `initial-host21-*`。父会话恢复当前目录的 JDK17 后，本目录计划检查才实际编译/执行通过。未将旧测试未启动或上轮通过算成本轮通过。

## 复跑

从仓库根目录执行，将 `JDK17_HOME` 替换为已验证 JDK17 根目录：

```sh
python3 tools/ai/weather_vis3/shadow/run_schedule.py --jdk JDK17_HOME --output build/weather-vis3-shadow-schedule
python3 tools/ai/weather_vis3/shadow/probe_gpu.py --report build/weather-vis3-shadow-gpu.json
```

源码保留，上述受控场景没有支持正常缓存换代导致异常变亮的假设；本轮不据此修改阴影算法，实机其他情形仍未排除。没有继续扩测。`publish-manifest.json` 不包含 classes 或其他临时编译产物。
