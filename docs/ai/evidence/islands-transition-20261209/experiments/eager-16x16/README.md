# 未采用实验：整16×16预先求顶

此目录保留2026-12-09实验记录，不代表最终生产实现。

候选在构造期按X顺序求完全部256列，成功后发布LRU并丢弃mutable NoiseChunk。独立helper24,301项与integration10,773项通过，故障测试验证半成品不发布；详见 [当时报告](native-cache-review.md)。专属测试源码保存为 [NativeHeightCacheReview.java.txt](NativeHeightCacheReview.java.txt)，source-sha256文件记录当时实际编译指纹。

**最终不采用，原因是性能取舍。**密集真实Maker冷tile从4×4延迟批次约1.824秒降到约1.500秒，约18%；16个分离buffer各查一列时，原生约32/35毫秒变成预计算约261/282毫秒，约8倍。高LOD稀疏请求不能用密集tile收益代替。原始稀疏结果见 [native-columns-full-output.txt](../../../continent-islands-20261209/native-columns-full-output.txt)。

最终已恢复4×4按需批次，与它此前通过测试的冻结SHA相同。最终证据、复现及性能限制见 [正式审查报告](../../native-cache-review.md)。本目录断言不计入最终4×4通过数。
