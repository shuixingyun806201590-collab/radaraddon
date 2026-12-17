# 开关远景无反应且基础绘制为零

2026-12-18 guard-50。[内存保护与边缘通知复现](../../docs/ai/tasks/2026-12-18-farmesh-reserve.md)。

按同一场景代际比对 asked、answered、tiles、baseDraws 和 FarMeshMemory。请求长期为零且内存压力短暂缓解就恢复时，检查请求和构建两个入口。DH 合成开启并不能证明基础瓦片已到达。新日志 compact=true 且 room=false 表示连基础预算都暂时不足。不要靠关闭整机保护排错。

服务端 Spark 不能说明 GPU 是否出图。破坏结算的源区块即使仍在内存，六向通知也可能越过边界并等待区块。用负坐标、双边拐角、卸载源、事件取消和普通路径分别验证。
