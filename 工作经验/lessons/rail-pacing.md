# 铁路排队与渲染提交

- 现象与证据见[任务卡](../../docs/ai/tasks/2026-12-15-rail-pacing.md)。渲染线程的 spark 不能归因服务端停顿。按时间对齐 TickStall，检查多份栈是否属于同一 tick。
- Create 更新铁路图会同步取区块。只对确认版本的普通平轨 scheduled tick 在入口排队，原版调度负责去重和保存。不能在图更新中途取消，也不能把缺失区块当空气返回。预算只限制新开工，无法限制一次图遍历耗时。
- RenderDispatcher 在静态部件上也可能刷新整批共享缓冲。只在无特殊方块实体、无 actor 且走常规共享渲染的路径转交顶点，保留外层提交。计数表示符合条件的次数，不能当成省下的 GPU 上传次数。
- 复查用 tools/ai/rail/admission.py，另看 [RailBudget] 的 cold、pending、peakUs 和客户端 FrameCost 的 staticPartBatches、c2mePressureWindows。只看均值无法验证长停顿消失。

## 2026-12-17 冷重试和落地回填
- [慢帧卡](../../docs/ai/tasks/2026-12-17-frame-peaks.md) 的 2065 ms 铁路更新含阻塞式取块。排过队只代表已延迟，要重查已加载邻块，保留原始等待起点和永久边界的有界放行。测试同时覆盖边界变暖、持续缺块、批量清空。
- 远景上传尖峰与持续低帧分开看。对齐有效单交换帧、MeshCost、AllocationWindow 和实际完成 tick，分片计时含等待，GC 计数含并发回收。
