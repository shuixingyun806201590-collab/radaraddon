# 凝结云动画连续性：证据

- 任务：[2026-12-02-vapor-animation](../../tasks/2026-12-02-vapor-animation.md)
- 工具：[执行方式与边界](../../../../tools/ai/vapor_animation_regression/README.md)
- 基线：`fix/farmesh-dh-ownership-cloud-20261202@326c9886df110071e23f0116ba58d47fc8674c26`，完整远端 tree `5df7d008f228f2f14ec0a5606505301d4a7c4693`。
- 本地是部分源码快照；下载内容逐文件按 GitHub Git blob SHA1 校验。[baseline-snapshot.json](baseline-snapshot.json) 记录精确字节、SHA256 与 blob，不是完整构建环境清单。

## 报告

| 文件 | 结果与用途 |
|---|---|
| [vapor-animation-baseline.json](vapor-animation-baseline.json) | 实际 Java 基线：73 项中 41 个明确失败，32 通过 |
| [vapor-animation-candidate.json](vapor-animation-candidate.json) | 候选：73/73；时间、真实粒子顶点、出生/清理、暂停、swap-remove、RNG、局部帧 |
| [vapor-uv-baseline.json](vapor-uv-baseline.json) | 基线：7,722 个数值检查中 4,023 失败，命中预先声明的 12 个失败组 |
| [vapor-uv-candidate.json](vapor-uv-candidate.json) | 候选：7,722/7,722；实际 PreviewMesh 顶点、周期 UV、尾迹中心/相位、体积时间表达式 |

基线运行的 process gate 只确认预期反例完整存在，**不是基线通过修复验收**。候选要求零失败。逐帧/逐顶点断言不应被宣传成同等数量的独立场景。

## 最直接的反例

世界 tick 为 2^24，144 FPS 输入，连续一秒连同起止端点共 145 个样本。受控雾团使用 6 格/秒漂移与固定寿命：

| 指标 | 旧代码 | 候选 |
|---|---:|---:|
| 不同的雾团显示时间 | 12 | 145 |
| 局部位置没有变化的相邻间隔 | 133 | 0 |
| 最大一步位移 | 0.6000004 格 | 0.0416675 格 |
| 相对时间参考的位置最大误差 | 0.5916665 格 | 约 4.2e-7 格 |
| alpha 最大帧间字节变化 | 14 | 1 |

最大 swap-remove 差值检查包含坐标、UV、颜色，旧 shader-pack 路径的数值 48 不能解释成移动了 48 格。候选在两种粒子路径中差值都为 0。尾迹的新点 push/head 显隐检查同样对同一个存活点比较，候选中心差为 0。

## 实际执行边界

- `run.py` 提取实际 `VaporClient` 表达式，编译原样 `VaporPuffs`、`VaporTrail`；外部渲染 API 只记录顶点，VS 位姿来自夹具，矩阵应用由生产 Puffs 执行。
- `uv_probe.py` 编译原样 `VaporPreviewMesh`/Trail/Wing 几何类；体积上传只执行真实调用点和 uniform 的提取表达式，没有编译完整 `VaporClient` 或运行体积着色器。
- 普通纹理四边形和光影三角扇均有顶点覆盖，但没有进行 GPU 绘制或 BSL 运行。周期纹理使用数学样本验证采样等价，不是实际贴图图像验收。
- 完整 Forge 构建、`reobfJar`/`sealCores`、事件注册、真实 VS 插值、游戏/BSL 实机、真实显卡帧时全部未运行。没有 FPS 提升结论。
- 体积模式原有的 1,000 秒包裹仍保留；后台气动场至少 4 tick 的更新周期也保留。该周期不是默认粒子 draw 的帧率。

## 版本对齐

报告内记录每个实际使用源文件与工具的 hash。三个修改的生产文件 SHA256：

- `VaporClient.java`：`bd1ea02717eea053bb6630c9a6558d2972129c7c41fee5a2bf8a693734435238`
- `VaporPuffs.java`：`acf0b0dbdd75a2c0fd48cf4f354b0bfd4ed85b176a93ef390a74f0f9e7c1ba57`
- `VaporPreviewMesh.java`：`5dcf2aa1cc3967a64b9142fdeccf33216d35c5cd92d569488cd606d612aa1bf2`

首次 UV 基线并行运行出现一次 stdout 解析失败，未形成有效报告；补充错误输出诊断后按相同生产源码顺序重跑基线、候选，以上归档为最终成功运行。未把该失败计为通过。
