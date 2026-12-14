# 地形和 VS 网格突发
2026-12-14 92ff80215 随海猴 17ba12ac314e 发布。1797227189771 采样均值 59.3，1% low 9.6，加载 4–15 区块时帧中位 31.82ms，无加载时 12.31ms。客户端加载包括重新接收，慢帧也会积累更多包。spark 4f4aQ3OxAa 只采渲染线程，区块查询有明显 DhGroundNearCoverage.sample 路径，near_queries_saved 全零。Embeddium updateChunks / uploadChunks 分别 1224/1620ms（总 126552ms），未证明 TAOV 成形主因。

普通飞行中心 13×13 保留实时查询，外侧仅 null 最多复用 3 帧，按坐标失效，保留原暂停窗口。5×5 未通过突发高度变化回归，已放大。near_coverage_probe.py 195 项通过。Embeddium 0.3.31 的 submitRebuildTasks 在 remove 前检查分帧，按 updateChunks 调用而非整帧计，保留原队列、排序和强制更新。MeshBudgetCheck 通过。test_vs_render_heal.py 重建顺序通过，既有 server/vsr/CruiseCommands 和 ShipChunkGrowthResend 触发 5 项客户端静态规则，未修改。

复验看 FrameCost 与 MeshCost。slowTerrain 和 slowShip 可重叠，slowBoth 是交集，peakWaitUs 包含在 peakUpdateUs 内。ship 为 VS 船坞网格准备次数，不能径直等同 TAOV。注意延迟成形、地形空洞、摄像机快速移动和持续积压。仅实机可确认实际收益。
