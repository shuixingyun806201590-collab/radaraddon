# 客户端光照队列与慢帧

海猴 c21a39eb2d60，farmesh-flight-1797186258763 共 7816 帧，321 帧超过 50 ms，其中 259 帧无 GC。65–70 秒有区块输入和光照栈，80–85 秒没有新区块仍约 17 FPS。低帧窗口也有残骸绘制计数为零的情况。慢栈抽样不能确定耗时占比。

326e89f9acf1 在客户端 Deque.poll 前检查时间，每批至少允许两项或初始队列的 5%（向上取整），512 项及以上按原版追赶。预算只覆盖队列回调，不覆盖后续光照引擎或单个慢任务。连续两帧 ≥32 ms 后暂缓动画插值，保留关键帧。暂停、失焦和切换世界清理压力。-Dradaraddon.disableRenderPacing=true 可关闭本轮节流。

Java 17 编译 RenderPacing.java 与 tools/ai/RenderPacingCheck.java 到临时目录，java -ea 运行 RenderPacingCheck，参数为帧 CSV。模拟 FIFO、恢复和开关，按 whole_ms 连续回放，假定窗口持续活跃，1547 帧触发，覆盖 267 个慢帧，关闭后 0。回放不能测实际提升。检查 Forge 47.2.0 映射前后调用点。实机看 [FrameCost] lightPeakUs、lightQueueMax、lightYields、pacedFrames、guiFrames，观察光照延迟和贴图跳变。队列持续为零时勿归因于此。
