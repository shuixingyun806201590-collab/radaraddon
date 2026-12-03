# 云合成优化的离线证据

源码：`711585b20efeee4d22d5949fccbf9c7646b1afcd`；父基线：`131bedad24363021bdcfd088a5d2f9dbbe66dd27`。这些是 Mesa llvmpipe 原生 GLSL 与隔离 Java 结果，不是 Minecraft 实机帧率。

## 结果入口

| 文件 | 内容 |
|---|---|
| [validation.json](validation.json) | 源码 SHA256/Git blob、通过数、逻辑调用与风动前后摘要 |
| [composite.json](composite.json) | 61/61；真实生产着色器前后图像与独立九点数值参考 |
| [old-code-negative.json](old-code-negative.json) | 旧代码 55 过、六项预期失败；准确失败集合见 validation |
| [depth.json](depth.json) | 13/13；细轮廓、无效重建、前方雾和近景遮挡 |
| [prefix.json](prefix.json) | 50/50；真实计算着色器/透明消费者，解析介质夹具 |
| [motion-summary.json](motion-summary.json) | 19232/19232；真实 Java 时钟、uniform、绘制方法及降雨恢复 |
| [temporal.json](temporal.json) | 21 个历史契约、五条体积序列及 1120 个路由字段对齐；有限值门槛不是艺术验收 |
| [advection-before.json](advection-before.json) / [advection-after.json](advection-after.json) | 同一 Java 风动输入；显示 alpha 最大步进约 0.10116278，前后差约 2.24e-8 |
| [timing-initial.json](timing-initial.json) / [timing-bracketed.json](timing-bracketed.json) | 共享 CPU 软件 GL 探索性计时，保留不利初测及配对复测；不得当作硬件 GPU 时间 |

九点元数据仍读取。只有符合严格条件的区域，颜色逻辑调用从 9 减至 4 或 0；三种深度源开启的补算从重复读取 6 次减为 3 次。四次双线性采样不代表物理显存读取四个 texel。

## 复现

Linux 需要 Python、numpy、libEGL/Mesa 和包含 `jdk.compiler` 的 Java。探针实际编译和执行生产 GLSL；体积纹理为可控夹具，未导入游戏完整纹理资源。以下命令在源码根目录运行，测试不会修改生产源码。

```bash
git worktree add --detach ../cloud-baseline-131bedad 131bedad24363021bdcfd088a5d2f9dbbe66dd27
mkdir -p build/cloud-composite build/weather-tests
python tools/ai/farmesh_cloud_regression/cloud_motion_probe.py --report build/cloud-composite/motion.json --summary
python tools/ai/farmesh_cloud_regression/cloud_composite_probe.py --baseline-shaders ../cloud-baseline-131bedad/src/main/resources/assets/radaraddon/shaders/cloud --report build/cloud-composite/composite.json
python tools/ai/farmesh_cloud_regression/run.py --report build/cloud-composite/depth.json
python tools/ai/farmesh_cloud_regression/cloud_prefix_probe.py
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --layer both --phase-fixture build/cloud-composite/motion.json --routing-fixture build/cloud-composite/motion.json --report build/cloud-composite/temporal.json
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --layer advection --phase-fixture build/cloud-composite/motion.json --report build/cloud-composite/advection-after.json
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --root ../cloud-baseline-131bedad --layer advection --phase-fixture build/cloud-composite/motion.json --report build/cloud-composite/advection-before.json
python tools/ai/farmesh_cloud_regression/cloud_composite_probe.py --root ../cloud-baseline-131bedad --baseline-shaders ../cloud-baseline-131bedad/src/main/resources/assets/radaraddon/shaders/cloud --report build/cloud-composite/negative.json
```

最后一条应退出 1，并准确失败 validation 中列出的六项。负对照是对新透明证书、减少工作量及线性输入前提的检验，不能将任何随机失败视为成功。时钟 fixture 含完整逐帧输入（约 395KB），在本地重新生成；此目录保存其摘要和完整 SHA256。

## 本轮发现并修正的验证环境问题

旧 motion 探针没有新降雨开关接口，编译失败；补齐测试输入并增加 154 个真实绘制方法断言，未改游戏 Java。旧 temporal/depth 探针将合成 Cloud 上传为 NEAREST；生产真实配置为 LINEAR。修复两边对照的设置，并加入高反差错误过滤负对照；各旧断言保持不变。

对最终基线副本逐个核验了 Git blob；验证时所用源码八个文件与发布源码字节一致。测试输出中的绝对工作路径用于溯源，复现时由参数替换。

## 软件计时只排查粗大退化

640×360 输出、320×180 云纹理、RGBA16F/LINEAR、llvmpipe 两线程。初测 11 轮交替顺序，用独立中位数相除时密集细轮廓曾显示 +13.8%；样本有明显调度尖峰。随后 17 轮，每个候选都由旧→新→旧夹测，当前/旧版配对比值中位数：同深度云 0.8093、透明 0.5104、变化平面 0.9473、密集轮廓 0.9446。其他临时变体没有稳定优于当前版，因此未采用。两轮原始数据均保留，不能挑有利值推算玩家 FPS。

## 实机待验

从本候选分支构建 `reobfJar --offline` 并确认 `sealCores`；完整退出游戏后按现有流程部署。保持同分辨率、相同天气/时刻/镜头，交替测至少三对开阔天空、密集船体/山脊、穿云高速、雨雾与核爆特效。GPU 诊断分项和无诊断的正式帧率分开采样。记录总帧时、平均 FPS、1% low、最大慢帧；仍未实测的项目不能写通过。
