# 云体与 HUD 重复工作优化 R2：证据与复现

基线 `94f750f27b5191a3020efe2dfa7c7beefad350cd`；源码 `c945b5982648f32d7b26fc3337516ea9a948bd01`；分支 `integrate-cloud-composite-20261203`。本目录是原生软件 OpenGL 与隔离 Java 验证，未构建 Forge 整包、未部署 JAR、未获得玩家显卡前后 FPS。

## 最终生产结果

| 报告 | 检查及范围 |
|---|---|
| [validation.json](validation.json) | 六个生产文件和四个新探针指纹、前后输入核对、负对照准确失败集及验证边界 |
| [input-diagnostic.json](input-diagnostic.json) | 用户新截图的诊断数字；未经本会话原始采样复现，不能当作优化后成绩 |
| [density.json](density.json) / [density-old-negative.json](density-old-negative.json) | 36/36，密度/光照/完整 trace 差 0；旧代码 10 个预期失败 |
| [hud.json](hud.json) / [hud-old-negative.json](hud-old-negative.json) | 38 场景 500/500；旧代码 195 个当前约束中 110 个预期失败 |
| [resources.json](resources.json) / [resources-old-negative.json](resources-old-negative.json) | 848/848，实际方法及状态类；旧代码 46 个预期失败 |
| [composite.json](composite.json) / [depth.json](depth.json) / [prefix.json](prefix.json) | R1 合成 61/61、深度 13/13、前缀 50/50；最终生产 GLSL |
| [motion-summary.json](motion-summary.json) / [temporal.json](temporal.json) | 19232/19232 Java；21 个历史契约及 1120 个路由字段一致 |
| [advection-before.json](advection-before.json) / [advection-after.json](advection-after.json) | 各自真实 Java fixture，时钟输入相同；输出指标和曲线相同 |

空层判定是覆盖度的保守上界；普通云和雷暴分别决定是否查询 patch，其他层照旧执行。减少的是证明无贡献的读取，不是减少积分步数或删轮廓补算。逻辑读取减少不能等同为实际 GPU 耗时同比下降。

HUD 比较使用 26 个 vanilla 加 7 个附加 overlay：活跃航母/潜望镜完整绘制由 2 次变 1 次，登陆舱查询提前过滤并复用实体。三个生产 HUD 整类编译，控制器方法原样提取；绘制服务、Minecraft 环境及事件派发为隔离输入，不是实际 Forge EventBus。每个保留 pass 的文字、坐标、颜色和顶点相同，累计半透明遮罩由两遍变一遍，不能称最终 framebuffer 等价。特殊 HUD 未活跃的航线不能直接获得对应绘制收益。

资源探针执行真实 `texture/resize/checkFramebuffer/releaseTargets/reload` 和完整 `CloudGlState/CloudPixelUnpack`，外部 GL 是可注入失败的 recorder，不是驱动。抽取方法不等于整类/整包编译；外层事件和异常日志路径不在这个探针范围。

## 撤回的分类试验

[试验归档](../../../../tools/ai/farmesh_cloud_regression/fixtures/cloud_classification_r2/README.md)含候选源码及不利原始计时。最终生产没有分类 shader、附加 FBO、程序或 sampler 单元；`composite.frag` 和 `CloudGlState.java` 与 R1 相同。

归档候选 62/62 图像检查通过，但包含分类和合成的总成本复测为基线的 1.3341/1.2369/2.0137/2.0213 倍。该结果支持本轮撤回决定，不代表其他显卡普遍比例。试验时期 975 项资源和 20865 项 motion 检查不是最终生产验证数，本目录不采用。软件 GL 的异常 elapsed-query 结果也不能作为性能提升证据。

## 复现

需要 Python/numpy、libEGL/Mesa、含 `jdk.compiler` 的 Java。生产纹理资产没有从游戏导出；GL 使用可控归一化夹具。以下从本分支源码根执行，旧代码负对照应退出 1，且准确命中 validation 中的失败名称。

```bash
git worktree add --detach ../render-r2-base 94f750f27b5191a3020efe2dfa7c7beefad350cd
git worktree add --detach ../cloud-r1-base 131bedad24363021bdcfd088a5d2f9dbbe66dd27
mkdir -p build/render-r2 build/weather-tests
python tools/ai/farmesh_cloud_regression/cloud_density_probe.py --baseline-shaders ../render-r2-base/src/main/resources/assets/radaraddon/shaders/cloud --report build/render-r2/density.json
python tools/ai/farmesh_cloud_regression/cloud_density_probe.py --root ../render-r2-base --baseline-shaders ../render-r2-base/src/main/resources/assets/radaraddon/shaders/cloud --report build/render-r2/density-negative.json
python tools/ai/test_hud_render_cost.py --baseline ../render-r2-base --output build/render-r2/hud.json
python tools/ai/test_hud_render_cost.py --root ../render-r2-base --output build/render-r2/hud-negative.json
python tools/ai/farmesh_cloud_regression/cloud_resources_probe.py --report build/render-r2/resources.json
python tools/ai/farmesh_cloud_regression/cloud_resources_probe.py --root ../render-r2-base --report build/render-r2/resources-negative.json
python tools/ai/farmesh_cloud_regression/cloud_motion_probe.py --report build/render-r2/motion.json --summary
python tools/ai/farmesh_cloud_regression/cloud_motion_probe.py --root ../render-r2-base --report build/render-r2/motion-before.json --summary
python tools/ai/farmesh_cloud_regression/cloud_composite_probe.py --baseline-shaders ../cloud-r1-base/src/main/resources/assets/radaraddon/shaders/cloud --report build/render-r2/composite.json
python tools/ai/farmesh_cloud_regression/run.py --report build/render-r2/depth.json
python tools/ai/farmesh_cloud_regression/cloud_prefix_probe.py
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --layer both --phase-fixture build/render-r2/motion.json --routing-fixture build/render-r2/motion.json --report build/render-r2/temporal.json
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --layer advection --phase-fixture build/render-r2/motion.json --report build/render-r2/advection-after.json
python tools/ai/farmesh_cloud_regression/cloud_temporal_probe.py --root ../render-r2-base --layer advection --phase-fixture build/render-r2/motion-before.json --report build/render-r2/advection-before.json
LP_NUM_THREADS=2 python tools/ai/farmesh_cloud_regression/cloud_classification_probe.py --baseline-shaders ../render-r2-base/src/main/resources/assets/radaraddon/shaders/cloud --timings --report build/render-r2/rejected-classification.json
```

完整 motion fixture 约 400 KB，按命令重建；本目录保留双方摘要和完整报告 SHA256。源码临时副本末尾多出的换行已在发布前依据远端 Git blob 清除，HUD 证据重新生成。绝对路径只用于记录本次输入，复现时替换即可。

## 未完成的运行验证

Windows 执行 `reobfJar --offline` 并核对 `sealCores`，完整退出后按项目流程部署。同分辨率/天气/时刻/镜头交替采样天空、山脊/舰船、穿云、高雨雾，以及航母、潜望镜进出和登陆舱视角；核对透明叠加、其他模组 HUD 顺序、reload 和 resize。性能记录总帧时、GPU 分项、1% low 及慢帧分布，不把诊断区间与无诊断帧率混用。

用户截图的绘制前 57.5 ms 慢帧仍缺原始堆栈及对应逐帧记录；已请求完整记录，没有伪造归因或把它计为本轮修复。场景 6.06 ms 已含远景 1.70 ms；绘制后 1.89 ms 含提交/限帧，不能全部视作可省计算。正式包未变。
