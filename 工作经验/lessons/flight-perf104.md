# 飞行长帧和累计限流

详见[客户端性能104](../../docs/ai/tasks/2026-12-26-perf104.md)。验收时保留原始 CSV 并运行 tools/ai/perf104/compare.py。

- 全量帧单列 ≥1 秒。1798282662968 的 20 个尖峰都有上下文标记，只筛 context_flags=0 会把这些帧全删掉。无标记 >100 ms、无标记 <100 ms 各有用途。GC 周期时间和暂停时间要分别看，单看计数共现不能归因。
- DhGroundMesh 的 held_total 记录限流事件。实际请求键数看 request_keys_pending，在允许扫描时先回收过期时间戳，保留迟到答案的需求检查。构建看 build_dirty_tiers 和 building_tiers，不能为了清零丢掉 DIRTY。
- 修改采样行布局时同步验证延迟 GPU 查询仍回写原页、环形跨页、满环回卷、CSV 列前缀、异常结束释放。TracePagesCheck、Trace85Check 和 test_flight_gpu_trace.py 覆盖这些路径中的正常写出与跨页行为。
- 未掌握外部 VBO 消费时点时，保留 glBufferData 语义。在拥有绘制范围时才借用持久映射页。相同步长的粒子和 GUI 光照顶点布局仍须分开检查属性顺序。
