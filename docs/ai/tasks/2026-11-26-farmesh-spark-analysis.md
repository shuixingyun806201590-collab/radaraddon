# FAR-MESH Spark 双报告分析交接
状态：待 Claude 读取并回填。用户指定 Claude 分析、GPT 根据结果继续优化；不需额外整机测试，不改游戏代码。
关联任务：[V4e.1 OPT](2026-11-26-farmesh-v4e1-opt.md)，冻结基线 e576983849aba9320e467295204b658587aefc59。报告对应实机版本 SHA 尚未核实，不得自动归到 OPT-1/2/3。

## 原始报告
| ID | 用户报告场景 | 链接 |
|---|---|---|
| A | 画质很好、整体 FPS 略低，优于 Claude 初始版 | https://spark.lucko.me/YWgUV5BEvK |
| B | 高速后减速到正常速度或降落，开始加载区块时掉帧 | https://spark.lucko.me/D5oxLQgFNO |

## Claude 需要提供的证据
1. 各报告的 profiler 类型（CPU/wall/alloc 等，实际为准）、采样时间/时长、线程筛选、MC/Java/模组版本、环境、采样总量；若没有则标未知。报告若不可读，明确说明，不猜数据。
2. 客户端 Render thread/main 及 DH、Embeddium、VS、FAR-MESH worker 的关键调用树（仅报告存在的线程）。各列给完整类/方法路径、inclusive/self 或报告实际指标、单位、分母、样本数/占比；避免父子占比重复相加。若为服务端报告则另列 server thread/MSPT/TPS，不能据此认定客户端 FPS 原因。
3. 重点区分 chunk 接收/生成/编译/上传、GL 调用或等待、FAR-MESH 环/覆盖/颜色/网格/上传调度、DH 数据、VS、GC/分配。若报告支持时间切片，列 B 卡顿窗口及稳态对照；否则标明整段平均不能定位瞬时尖峰。Spark 不能直接证明 GPU shader 耗时。
4. 输出 A 与 B 各自 Top 热点（建议 5–10 项）、可复核调用树证据、是否支持 LAND-STUTTER 假设、对现有 OPT-1 的影响、优先优化建议与证据强弱；比较仅在采样方法、线程、分母可比时做，不是同条件 A/B。
5. 如可导出，附原始 JSON 或调用树截图/文本（排除账号、IP 等不必要私密信息），写清来源与报告 ID。优先摘要与少量关键证据，避免大段无关日志。

## 回填
### A / YWgUV5BEvK
待分析。

### B / D5oxLQgFNO
待分析。

### 综合结论与下一轮优化优先级
待分析。区分已证实热点、待验证推断、无法测量项。回填后提供 GitHub 提交 SHA/链接给 GPT。
