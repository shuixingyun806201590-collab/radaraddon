# 普通游玩渲染 R3：交付证据

固定基线：`c088a4948d2b110c7bb6b8157166c9f70d392167`，整合线 `integrate-20261014`。

**本轮没有新的云性能优化进入生产。** 四个候选都通过数值对照，但完整成本未满足发布要求，已还原两个生产 shader。可应用的交付是版本明确的 IF 上传兼容工具；本机没有用户的 Windows 游戏实例，正式配置与包均未修改。

## 索引

| 证据 | 内容 |
|---|---|
| [任务卡](../../tasks/2026-12-03-normal-render-work-r3.md) | 固定验收、决策、操作命令、正式审查与合线状态 |
| [upload-author.json](upload-author.json) | 工具作者的实际 20 项输出、命令、运行环境和源码哈希 |
| [upload-independent.json](upload-independent.json) / [日志](upload-independent.log) | root 独立运行 20 项；真实归档配置与未变 motion 输入的哈希 |
| [upload-invocation-error.log](upload-invocation-error.log) | 首次错误使用包式 unittest 的导入失败；没有执行测试，不计通过 |
| [source-manifest.json](source-manifest.json) | 生产恢复、源文件与既有探针的逐字节比较，交付文件 Git blob/SHA256 |
| [正式 IF 审查](formal-if-review.json) / [日志](formal-if-review.log) | 远端独立快照实际运行 20/20；非作者结论与输入来源 |
| [正式 history 归档审查](formal-archive-review.json) / [日志](formal-archive-review.log) | 72 项本次字节、关联、临时组装与装载核验；没有 GL 执行 |
| [正式 composite 入口审查](formal-composite-review.json) | root 非作者执行临时组装/导入及拒绝控制，停止于 GL 之前 |
| [合前核对](premerge-verification.json) / [合后核对](postmerge-verification.json) | 远端交付、review head、同树合并、完整 src 子树与关键文件读回 |
| [合成实验归档](../../../../tools/ai/farmesh_cloud_regression/fixtures/cloud_composite_r3/) | A/B 原始 shader、两轮原始报告、三方轮原 probe、哈希与重放方法 |
| [历史实验归档](../../../../tools/ai/farmesh_cloud_regression/fixtures/cloud_history_r3/) | 两版原始 shader、各自原 probe、362/415 项原始报告、哈希与重放方法 |

合成首轮 178 项的旧 probe 没有单独保存源码版本，只保留了其报告内哈希；A shader 与完整原始报告保留。第二轮的三方 probe 原字节完整保存，可明确选择 A 或 B 重放。不能把重放入口称为首轮原脚本。归档包装入口在还原生产后仅做静态、组装与导入验证，没有另外宣称一轮 GL 实测。

## 本轮结果口径

| 实验 | 检查 | 净成本筛选 | 决定 |
|---|---:|---|---|
| Composite A | 178/178 | 晴空比 0.8882；全云 1.0432；第二轮全云 1.0228、混合 1.0566 | 撤回 |
| Composite B | 182/182 | 晴空比 0.9482；全云 1.0457；混合 1.0489 | 撤回 |
| History array cache | 362/362 | 静止比 1.6821；移动 1.3748 | 撤回 |
| History strict aggregate | 415/415 | 静止比 1.0128；移动 0.9665，移动例读取根本未减少 | 未建立净收益，撤回 |

比值是各实验的候选/基线。Composite 使用配对比值中位数；History 使用两组耗时中位数之比，原始样本完整保留，不能混作同一统计量。旧/候选生产 shader 的直接输出对照差均为 0；独立空间参考最大差为 `6.31324e-7`，仍在原阈值内。这不能代替性能验收。逻辑采样次数不等于硬件显存事务或 cache miss。

成本为 llvmpipe 软件 OpenGL 完整 pass，`LP_NUM_THREADS=2`；不并发其他 GL 计时。历史颜色输入/输出 RGBA16F，颜色 LINEAR，metadata RGBA32F；合成输出是 RGBA32F 测试附件，不是游戏 backbuffer。没有目标 NVIDIA GPU、真实整帧、画面运动观感或 Forge 集成运行。

## 离线工具验证

实际命令（工作目录为仓库根）：

```text
python tools/ai/test_farmesh_upload_compat.py
```

配置来自既有 R7 归档，Git blob `8b8af6ac7d1bd678a268ee3b52d2157983c02604`；测试只在临时目录工作。JAR ZIP/TOML/Manifest 由测试生成，用于验证元数据判断，不能称真实 IF JAR 集成验收。完整版本 `1.2.18+1.20.4` 来自 R7 实际 `latest.log.gz`，工具运行时会重新查安装 JAR。

覆盖默认 dry run、仅一个顶层布尔 token 改动、BOM/CRLF/Unicode/格式保持、嵌套与转义键、精确版本与副本数、备份、原子替换失败、并发修改拒绝、逐字节恢复、恢复不覆盖后改配置。`--game-closed` 是操作者确认，工具明确回执 `processes_checked=false`。

真实 Windows Forge 构建、reobf/seal、游戏配置应用、游戏包部署、当前实机平均帧/1% low/p99/>50ms：**NOT_RUN**。因最终只改工具与文档，遵照 AGENTS 不重建游戏 JAR。已有 R1/R2 和 motion 检查是历史结果，本轮只核验未变输入，不计新通过数。

PR24 已合入整合线，合并提交 `7bbb3c5778c681e607fdd9b8e5ff96d18369c103`。审查 head、合并预览和实际合并的文件树完全相同，后续只补发布记录。GitHub 没有 status/check-run，未宣称 CI 通过；工作区部分检出的 FAIL 与旧预算问题保持原始记录。
