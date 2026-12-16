# DH 移窗时迭代器越界与飞行采样

1797456538395 的 QuadTree.getOrSetNode:134 从 getNextChildNodeIterator:547 抛出。DH 2.4.5b 在生成根位置序列后移动中心即可复现，原因是迭代器持有旧窗口位置。只在该迭代点按缺失根处理，保留直接读写的断言。不要全局取消边界检查。用 tools/ai/frame_peaks/DhShiftCheck.java 对原类与织入类各跑 24 次。切换 DH 版本需重新审核两个类指纹。

VS 2.3.0-beta.10 的 transformFromWorldToNearbyShipsAndWorld:198 先消费原始世界盒，之后才查询附近船体。栈中有 VS 不能推出该读数来自船坞。长帧分析需同帧分清单次提交与累计上传，CPU 墙钟含驱动等待。详见[本轮记录](../../docs/ai/tasks/2026-12-17-flight-stalls.md)。
