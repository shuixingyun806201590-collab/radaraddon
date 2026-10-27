# 观战镜头追快速 VS 机体时抽搐：渲染变换的帧时序

来源：[SB-02/OBS-06](../../docs/ai/tasks/2026-10-27-sb02-obs06-boom-camera.md)，2026-10-27。已编译、有结构守卫；游戏待验。

- **症状**：观战镜头跟随高速 VS 机体时，画面里的飞机来回抽动，速度越快越明显，慢船看不出来。
- **根因**：VS 在 `GameRenderer.render` 开头（`MixinGameRenderer.preRender` → `updateRenderTransforms(tickDelta)`）才把每艘船的渲染变换推到本帧的 partialTick。Forge 的 `RenderTickEvent` START 在这一步之前触发。镜头若在 START 用 `pointToWorld(..., true)` 取船位，取到的是**上一帧**的姿态，而船本身按本帧姿态绘制，两者差"速度 × 上一帧帧时"。帧时每帧都在变，所以画面抽动。100 m/s、60 FPS、帧时抖 ±40% 时，帧间跳动约 1.6 格。
- **修法**：读 VS 渲染姿态的镜头，在 `ViewportEvent.ComputeCameraAngles` 里求解。它在 `renderLevel` 里触发，此时 VS 已经更新。观战的武器视角用实体的 partial 位置，留在 START 即可。
- **同类风险（未改，未实测）**：`LaserPodClientController`、`PeriscopeClientController`、`MissileChaseCamController` 也在 `RenderTickEvent` 里读 VS 姿态。挂在高速机体上时如果抖，按同样方法查。
- **按 tick 测速不能用渲染变换**：渲染变换按帧插值，在 tick 时钟上采样会把帧抖动读成速度噪声。用船的 tick 变换（`VS2ReflectionHelper.getTickPositionInWorld`），时钟用 tick 计数，不要用 `System.nanoTime`。一帧里可能连跑好几个 tick，两次采样之间墙钟只差几微秒，位置却没变。
- 无效试法：只加大镜头平滑。平滑只能把抖动抹成拖影，相位差还在。

回归：`test_observer_camera_order.py`（调用点守卫 + 数值模型）。
